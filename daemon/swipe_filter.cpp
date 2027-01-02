// Conservative shortlist for all first-key buckets. The Java scorer
// retains its original visit order, full-precision costs and tie handling.
#include <arm_neon.h>
#include <jni.h>
#include <cmath>
#include <algorithm>
#include <cstdint>

namespace {
struct Row {
    float arc, bonus;
    int ordinal, identity;
    uint32_t languages, letters;
    int16_t xy[32];
};
static_assert(sizeof(Row)==88);
// The component maximum is a lower bound on the Euclidean norm. Sum
// unsigned differences in 32 bits: two signed coordinates can be 65535
// units apart. The query alone is rounded here, by <= 0.5 unit.
struct PathBound {
    int16x8_t x0,x1,y0,y1;
    explicit PathBound(const float* xy) {
        int16_t q[32];
        for(int i=0;i<32;i++)
            q[i]=static_cast<int16_t>(std::lround(std::clamp(xy[i],-2.f,1.9999f)*16384.f));
        x0=vld1q_s16(q); x1=vld1q_s16(q+8);
        y0=vld1q_s16(q+16); y1=vld1q_s16(q+24);
    }
    static uint16x8_t lower(int16x8_t x,int16x8_t y,const int16_t* p) {
        auto dx=vreinterpretq_u16_s16(vabdq_s16(x,vld1q_s16(p)));
        auto dy=vreinterpretq_u16_s16(vabdq_s16(y,vld1q_s16(p+16)));
        return vmaxq_u16(dx,dy);
    }
    bool rejects(const Row& r,float remaining) const {
        auto sums=vpaddlq_u16(lower(x0,y0,r.xy));
        sums=vpadalq_u16(sums,lower(x1,y1,r.xy+8));
        // Include one unit per sample for rounding. The original filter's
        // separate safety margin for the stored template is unchanged.
        return vaddvq_u32(sums)>remaining*(16*16384)+16.f;
    }
};
float distance(const Row& r, const float* xy) {
    auto sum=vdupq_n_f32(0.f);
    for(int k=0;k<16;k+=4) {
        auto x=vcvtq_n_f32_s32(vmovl_s16(vld1_s16(r.xy+k)),14);
        auto y=vcvtq_n_f32_s32(vmovl_s16(vld1_s16(r.xy+k+16)),14);
        auto dx=vsubq_f32(x,vld1q_f32(xy+k)), dy=vsubq_f32(y,vld1q_f32(xy+k+16));
        sum=vaddq_f32(sum,vsqrtq_f32(vmlaq_f32(vmulq_f32(dx,dx),dy,dy)));
    }
    return vaddvq_f32(sum)/16.f;
}
}

// Keep conservative bounds across all buckets. A hash hit is a possible
// bonus, never a guaranteed one. The final Java pass resolves collisions,
// spelling, duplicate readings, exact geometry and stable tie order.
extern "C" JNIEXPORT jint JNICALL
Java_com_zinwa_p26touch_GlideDecoder_shortlist(JNIEnv* env,jclass,jobject packed,jintArray cells,
        jfloatArray path,jfloatArray ends,jfloatArray starts,jfloat arc,jfloat ceiling,jfloat repeat,
        jint bands,jlong context,jintArray predictions,jint predicted,jintArray output) {
    const auto* rows=static_cast<const Row*>(env->GetDirectBufferAddress(packed));
    if((bands>>8)<0 || (bands&255)>=24 || (bands>>8)>(bands&255))return -1;
    if(!rows || predicted>64 || env->GetArrayLength(output)<1024)return -1;
    float xy[32], last[26], first[26];
    int words[64];
    env->GetFloatArrayRegion(path,0,32,xy);
    env->GetFloatArrayRegion(ends,0,26,last);
    env->GetFloatArrayRegion(starts,0,26,first);
    if(predicted>0)env->GetIntArrayRegion(predictions,0,predicted,words);
    const PathBound bound(xy);
    constexpr float margin=.0002f;
    const float langBonus=(context&512) ? .032f : .0095f;
    const unsigned lang=context&511;
    uint32_t corners[6];
    int num=0;
    for(uint64_t f=static_cast<uint64_t>(context)>>10;f && num<6;f>>=5) {
        const auto key=f&31;
        if(key>=1 && key<=26)corners[num++]=1u<<(key-1);
    }
    float best[3]={1e8f,1e8f,1e8f};
    int ids[3]={0,0,0};
    int worst=0;
    struct Pending { int entry; float lower; } pending[1024];
    int count=0;
    int order[26], n=0, finish[26], mEnds=0;
    for(int k=0;k<26;k++)if(first[k]<=.165f)order[n++]=k;
    for(int k=0;k<26;k++)if(last[k]<=.165f)finish[mEnds++]=k;
    std::sort(order,order+n,[&](int a,int b){return first[a]<first[b];});
    std::sort(finish,finish+mEnds,[&](int a,int b){return last[a]<last[b];});
    // Pin the dictionary directory once per stroke. Do not call JNI
    // or allocate memory until it is released, even on shortlist overflow.
    if(env->GetArrayLength(cells)<26*26*24+1)return -1;
    auto* directory=static_cast<jint*>(env->GetPrimitiveArrayCritical(cells,nullptr));
    if(!directory)return -1;
    bool overflow=false;
    const int low=bands>>8,high=bands&255;
    const int center=std::clamp(int(arc*4),low,high);
    int sortedBands[24],used=0;
    float gaps[24];
    for(int ring=0;ring<=std::max(center-low,high-center);ring++){
        for(int sign=1;sign>=-1;sign-=2){
            if(!ring && sign<0)break;
            const int band=center+sign*ring;
            if(band<low || band>high)continue;
            sortedBands[used]=band;
            gaps[used++]=.085f*(band==23?std::max(0.f,5.75f-arc):
                    std::max({0.f,band*.25f-arc,arc-(band+1)*.25f}));
        }
    }
    const float reduction=langBonus+num*.0045f;
    const float maxContext=predicted==0?0.f:.014f;
    const float minArc=arc*.38f,maxArc=arc*2.35f;
    for(int j=0;j<n;j++) {
        const int start=order[j];
        const jint* offsets=directory+start*26*24;
        for(int k=0;k<mEnds;k++) {
            const int c=finish[k];
            float endpoint=.48f*first[start]+.46f*last[c];
            // Visit lengths nearest to the stroke first. Once three distinct
            // readings are known, an entire range can be rejected by the
            // length penalty alone. The maximum word bonus is .0185*log(254).
            const float floor=endpoint-.103f-langBonus-num*.0045f-repeat-maxContext-margin;
            // finish[] is sorted by rising endpoint cost. All later
            // endpoints are out of range once the bound is too high.
            if(floor>ceiling)break;
            for(int t=0;t<used;t++) {
                    if(floor+gaps[t]>ceiling)continue;
                    const int cell=c*24+sortedBands[t];
                    const int end=offsets[cell+1];
                    for(int i=offsets[cell];i<end;i++) {
                        const Row& r=rows[i];
                        if(r.arc<minArc || r.arc>maxArc)continue;
                        float cost=endpoint+.085f*std::abs(r.arc-arc)-r.bonus;
                        float limit=ceiling+repeat+margin+maxContext;
                        // Most templates are eliminated geometrically. Pay
                        // for the six corner tests only for plausible ones.
                        if(cost>limit+reduction+margin || bound.rejects(r,limit-cost+reduction+margin))continue;
                        if(r.languages&lang)cost-=langBonus;
                        for(int m=0;m<num;m++)if(r.letters&corners[m])cost-=.0045f;
                        if(cost>limit)continue;
                        cost+=distance(r,xy);
                        if(cost>limit)continue;
                        bool possible=predicted<0;
                        for(int m=0;m<predicted;m++)if(words[m]==r.identity){possible=true;break;}
                        float lower=cost-(possible?.014f:0.f)-repeat-margin;
                        if(lower>ceiling)continue;
                        if(count==1024){overflow=true;goto finished;}
                        pending[count++]={(start<<24)|r.ordinal,lower};
                        if(cost>=best[worst])continue;
                        int slot=worst;
                        for(int m=0;m<3;m++)if(ids[m]==r.identity && best[m]<1e8f)slot=m;
                        if(cost>=best[slot])continue;
                        ids[slot]=r.identity;
                        best[slot]=cost;
                        worst=best[0]>best[1]?0:1;
                        if(best[2]>best[worst])worst=2;
                        ceiling=std::min(ceiling,best[worst]+margin);
                    }
            }
        }
    }
finished:
    env->ReleasePrimitiveArrayCritical(cells,directory,JNI_ABORT);
    if(overflow)return -1;
    int entries[1024],size=0;
    for(int i=0;i<count;i++)if(pending[i].lower<=ceiling)entries[size++]=pending[i].entry;
    std::sort(entries,entries+size);
    env->SetIntArrayRegion(output,0,size,entries);
    return size;
}

// Expand the same key sequence on QWERTY, QWERTZ or AZERTY without keeping
// a second, floating-point trajectory for each of the 200k+ dictionary rows.
extern "C" JNIEXPORT jboolean JNICALL
Java_com_zinwa_p26touch_GlideDecoder_expandTemplates(JNIEnv* env,jclass,jobject packed,jfloatArray cx,jfloatArray cy) {
    auto* rows=static_cast<Row*>(env->GetDirectBufferAddress(packed));
    auto bytes=env->GetDirectBufferCapacity(packed);
    if(!rows || bytes<=0 || bytes%sizeof(Row)!=0 || env->GetArrayLength(cx)!=26 || env->GetArrayLength(cy)!=26)
        return JNI_FALSE;
    float x[26],y[26],dist[26][26];
    env->GetFloatArrayRegion(cx,0,26,x);
    env->GetFloatArrayRegion(cy,0,26,y);
    for(int a=0;a<26;a++) for(int b=0;b<26;b++)
        dist[a][b]=static_cast<float>(std::hypot(double(x[a]-x[b]),double(y[a]-y[b])));
    for(size_t i=0;i<static_cast<size_t>(bytes)/sizeof(Row);i++) {
        Row& r=rows[i];
        const auto* src=reinterpret_cast<unsigned char*>(r.xy);
        int n=src[0];
        if(n<2 || n>24)return JNI_FALSE;
        float px[24],py[24],cum[24]={};
        for(int k=0;k<n;k++) {
            if(src[k+1]>=26)return JNI_FALSE;
            px[k]=x[src[k+1]];
            py[k]=y[src[k+1]];
            if(k)cum[k]=cum[k-1]+dist[src[k]][src[k+1]];
        }
        int seg=0;
        for(int k=0;k<16;k++) {
            float target=r.arc*k/15.f;
            while(seg<n-2 && cum[seg+1]<target)seg++;
            float len=cum[seg+1]-cum[seg];
            float t=len>1e-6f?(target-cum[seg])/len:0.f;
            for(int j=0;j<2;j++) {
                const float* p=j?py:px;
                float v=k==15?p[n-1]:p[seg]+t*(p[seg+1]-p[seg]);
                if(!std::isfinite(v) || std::abs(v)>=1.99f)return JNI_FALSE;
                r.xy[j*16+k]=static_cast<int16_t>(std::lround(v*16384.f));
            }
        }
    }
    return JNI_TRUE;
}

#include <string_view>
#include <vector>
#include <cstring>

namespace {
// WD73 stores folded UTF-8 once for capitalized words. Match String.hashCode
// (including surrogate pairs) so lookups never have to allocate a key.
struct Key {
    std::string_view text;
    uint32_t hash=0;
    int first=-1;
    explicit Key(std::string_view s):text(s) {
        auto unit=[&](uint32_t c) {
            if(first<0) first=c;
            hash=31*hash+c;
        };
        for(size_t i=0;i<s.size();) {
            uint32_t c=uint8_t(s[i++]);
            if(c>=128) {
                int n=c>=240 ? 3 : c>=224 ? 2 : 1;
                c&=127>>(n+1);
                if(i+n>s.size()) { first=-1; return; }
                while(n--) c=c*64+(uint8_t(s[i++])&63);
                if(c>=65536) {
                    c-=65536;
                    unit(0xd800+(c>>10));
                    c=0xdc00+(c&1023);
                }
            }
            unit(c);
        }
    }
};
struct Source {
    std::string_view lower,ascii;
    int freq,flags,tail,alternate;
};
constexpr int cells=26*26*24, width=8;
}

// All ids are one-based. The Java owner keeps the mapped assets, numeric
// indexes and Q14 buffer alive together. No native pointer escapes this call.
extern "C" JNIEXPORT jint JNICALL
Java_com_zinwa_p26touch_CompactWords_build(JNIEnv* env,jclass,jobjectArray files,
        jintArray metadata,jintArray tables,jintArray order,jintArray bounds,
        jintArray cellsOut,jintArray ordinals,jobject packed,jfloatArray distances,jfloatArray bonuses) {
    if(env->GetArrayLength(files)!=9 || env->GetArrayLength(bounds)!=29 ||
       env->GetArrayLength(cellsOut)!=cells+1 || env->GetArrayLength(distances)!=676 ||
       env->GetArrayLength(bonuses)!=255) return 0;
    int cap=env->GetArrayLength(ordinals), slots=env->GetArrayLength(tables)/2;
    auto* out=static_cast<Row*>(env->GetDirectBufferAddress(packed));
    if(cap<=0 || cap>282000 || slots<=cap || (slots&(slots-1)) || !out ||
       env->GetDirectBufferCapacity(packed)<cap*88 || env->GetArrayLength(order)!=2*cap ||
       env->GetArrayLength(metadata)!=width*(cap+1)) return 0;
    float dist[676],bonus[255];
    env->GetFloatArrayRegion(distances,0,676,dist);
    env->GetFloatArrayRegion(bonuses,0,255,bonus);
    std::vector<Source> src(cap+1);
    std::vector<int> meta((cap+1)*width),map(slots*2),ids(cap*2),cell(cap+1,-1);
    int limits[29]={}, offsets[cells+1]={};
    int used=0,n=0,overlap=0,active=0;
    for(int l=0;l<9;l++) {
        auto file=env->GetObjectArrayElement(files,l);
        if(!file) continue;
        active|=1<<l;
        const auto* data=static_cast<const uint8_t*>(env->GetDirectBufferAddress(file));
        auto size=env->GetDirectBufferCapacity(file);
        if(!data || size<8 || size>=1<<24 || std::memcmp(data,"WD73",4)!=0) return 0;
        uint32_t count=0;
        for(int k=4;k<8;k++)count=count*256+data[k];
        if(count>unsigned(cap-used)) return 0;
        int pos=8;
        auto read=[&](int length)->std::string_view {
            if(length<1 || pos+length>size)return {};
            pos+=length;
            return {reinterpret_cast<const char*>(data+pos-length),size_t(length)};
        };
        while(count--) {
            if(pos+3>size) return 0;
            int id=++used, start=pos;
            int freq=std::clamp(int(data[pos++]),1,254), flags=data[pos++],len=data[pos++];
            auto lower=read(len&127);
            if(lower.empty())return 0;
            if(flags&128) {
                if(pos>=size)return 0;
                lower=read(data[pos++]);
            }
            auto ascii=lower;
            if(len&128) {
                if(pos>=size)return 0;
                ascii=read(data[pos++]);
            }
            if(lower.empty() || ascii.empty() || ascii.size()>24) return 0;
            Key a(lower),b(ascii);
            if(a.first<0)return 0;
            int* m=meta.data()+id*width;
            m[0]=(l<<24)|start;
            src[id]={lower,ascii,freq,flags,id,0};
            uint32_t ah=a.hash*0x9e3779b9u;
            int slot=(ah^(ah>>16))&(slots-1);
            while(map[slot] && src[map[slot]].lower!=lower)slot=(slot+1)&(slots-1);
            int other=map[slot], prior=other;
            if(l>=6) {
                while(prior && src[prior].ascii!=ascii)prior=src[prior].alternate;
            }
            if(prior) {
                Source& p=src[prior];
                meta[p.tail*width+1]=id;
                p.tail=id;
                p.freq=std::max(freq,p.freq);
                p.flags|=flags&64;
                meta[prior*width+3]|=1<<l;
                continue;
            }
            if(!other || freq>src[other].freq) {
                src[id].alternate=other;
                map[slot]=id;
            } else {
                src[id].alternate=src[other].alternate;
                src[other].alternate=id;
            }
            if(l<6) {
                uint32_t bh=b.hash*0x9e3779b9u;
                int k=(bh^(bh>>16))&(slots-1);
                while(map[slots+k] && src[map[slots+k]].ascii!=ascii)k=(k+1)&(slots-1);
                int& best=map[slots+k];
                if(!best || freq>src[best].freq)best=id;
            }
            ids[n++]=id;
            m[3]=(1<<l)|(int(ascii.size())<<16);
            m[5]=b.hash;
            for(size_t k=0;k<ascii.size();k++) {
                int c=ascii[k]-'a';
                if(c<0 || c>=26)return 0;
                m[4]|=1<<c;
                if(k<3)m[6]|=ascii[k]<<(k*8);
            }
            m[7]=a.first;
            limits[ascii[0]-'a'+1]++;
        }
        if(pos!=size)return 0;
        env->DeleteLocalRef(file);
    }
    if(used!=cap || n==0)return 0;
    for(int i=1;i<=26;i++)limits[i]+=limits[i-1];
    int cursor[26];
    std::copy_n(limits,26,cursor);
    for(int i=0;i<n;i++) {
        int id=ids[i],*m=meta.data()+id*width;
        const auto& w=src[id];
        int first=w.ascii.front()-'a';
        ids[cap+cursor[first]++]=id;
        if(w.flags&active&63)overlap++;
        m[3]|=uint32_t(w.freq)<<24;
        if(!(w.flags&64))continue;
        float arc=0;
        int last=first;
        for(char key:w.ascii) {
            int k=key-'a';
            arc+=dist[last*26+k];
            last=k;
        }
        std::memcpy(&m[2],&arc,4);
        if(arc<=0)continue;
        int c=(first*26+last)*24+std::min(23,int(arc*4));
        cell[id]=c;
        offsets[c+1]++;
    }
    for(int i=1;i<=cells;i++)offsets[i]+=offsets[i-1];
    std::vector<int> insert(offsets,offsets+cells),index(offsets[cells]);
    for(int first=0;first<26;first++)for(int i=limits[first];i<limits[first+1];i++) {
        int id=ids[cap+i],c=cell[id];
        if(c<0)continue;
        int slot=insert[c]++,*m=meta.data()+id*width;
        const auto& w=src[id];
        auto& row=out[slot];
        std::memcpy(&row.arc,&m[2],4);
        row.bonus=bonus[w.freq];
        row.ordinal=index[slot]=i-limits[first];
        row.identity=Key(w.lower).hash;
        row.languages=m[3]&511;
        row.letters=m[4]&~(1u<<first);
        auto* keys=reinterpret_cast<unsigned char*>(row.xy);
        int count=0,last=-1;
        for(char k:w.ascii) if(k!=last) { keys[++count]=k-'a'; last=k; }
        keys[0]=count;
    }
    limits[27]=overlap;
    limits[28]=offsets[cells];
    env->SetIntArrayRegion(metadata,0,meta.size(),meta.data());
    env->SetIntArrayRegion(tables,0,map.size(),map.data());
    env->SetIntArrayRegion(order,0,ids.size(),ids.data());
    env->SetIntArrayRegion(bounds,0,29,limits);
    env->SetIntArrayRegion(cellsOut,0,cells+1,offsets);
    env->SetIntArrayRegion(ordinals,0,index.size(),index.data());
    return n;
}

// Do not trust any ordinal, bucket or scoring metadata from the file.
// Only the coordinates may differ from the newly built input rows.
extern "C" JNIEXPORT jboolean JNICALL
Java_com_zinwa_p26touch_CompactWords_compatible(JNIEnv* env,jclass,jobject source,jobject cache) {
    auto bytes=env->GetDirectBufferCapacity(source);
    if(bytes<=0 || bytes%sizeof(Row) || bytes!=env->GetDirectBufferCapacity(cache))return false;
    auto* a=static_cast<const Row*>(env->GetDirectBufferAddress(source));
    auto* b=static_cast<const Row*>(env->GetDirectBufferAddress(cache));
    if(!a || !b)return false;
    for(size_t i=0;i<size_t(bytes)/sizeof(Row);i++)
        if(std::memcmp(&a[i],&b[i],24)!=0)return false;
    return true;
}

// LM74. Repack signed bytes into half precision on first use. Neither
// rounding nor saturation is possible for these integral weights. Reuse
// each eight-value input across four output rows, in the old FMA order.
namespace {
template<int width>
const uint8_t* expand(const uint8_t* src,int n,float16_t*& out) {
    auto in=reinterpret_cast<const int8_t*>(src+8*n);
    for(int row=0;row<n;row+=4) {
        const int group=std::min(4,n-row);
        for(int j=0;j<width;j+=8)for(int r=0;r<group;r++) {
            auto a=vmovl_s8(vld1_s8(in+width*(row+r)+j));
            auto lo=vcvtq_f32_s32(vmovl_s16(vget_low_s16(a)));
            auto hi=vcvtq_f32_s32(vmovl_high_s16(a));
            vst1q_f16(out,vcombine_f16(vcvt_f16_f32(lo),vcvt_f16_f32(hi)));
            out+=8;
        }
    }
    return src+(8+width)*n;
}
// Two lanes of exp(x) for the normalized LM head, x <= 0. Reduce to
// [-ln(2)/2,ln(2)/2] and evaluate degree 13 as two independent chains.
// Fall back for subnormals and near a float midpoint. This keeps the old
// float rounding, and the sum below still runs in dictionary order.
inline float32x2_t exponentPair(float64x2_t x) {
    auto power=vrndnq_f64(vmulq_n_f64(x,1.4426950408889634));
    auto r=vfmsq_n_f64(x,power,.6931471803691238);
    r=vfmsq_n_f64(r,power,1.9082149292705877e-10);
    auto rr=vmulq_f64(r,r);
    auto even=vdupq_n_f64(1./479001600.),odd=vdupq_n_f64(1./6227020800.);
    even=vfmaq_f64(vdupq_n_f64(1./3628800.),rr,even);
    odd=vfmaq_f64(vdupq_n_f64(1./39916800.),rr,odd);
    even=vfmaq_f64(vdupq_n_f64(1./40320.),rr,even);
    odd=vfmaq_f64(vdupq_n_f64(1./362880.),rr,odd);
    even=vfmaq_f64(vdupq_n_f64(1./720.),rr,even);
    odd=vfmaq_f64(vdupq_n_f64(1./5040.),rr,odd);
    even=vfmaq_f64(vdupq_n_f64(1./24.),rr,even);
    odd=vfmaq_f64(vdupq_n_f64(1./120.),rr,odd);
    even=vfmaq_f64(vdupq_n_f64(.5),rr,even);
    odd=vfmaq_f64(vdupq_n_f64(1./6.),rr,odd);
    even=vfmaq_f64(vdupq_n_f64(1.),rr,even);
    odd=vfmaq_f64(vdupq_n_f64(1.),rr,odd);
    auto scale=vshlq_n_s64(vaddq_s64(vcvtq_s64_f64(power),vdupq_n_s64(1023)),52);
    auto value=vmulq_f64(vfmaq_f64(even,r,odd),vreinterpretq_f64_s64(scale));
    auto tail=vandq_u64(vreinterpretq_u64_f64(value),vdupq_n_u64((1u<<29)-1));
    auto near=vcleq_u64(vsubq_u64(tail,vdupq_n_u64((1u<<28)-256)),vdupq_n_u64(512));
    auto slow=vorrq_u64(near,vcltq_f64(x,vdupq_n_f64(-85.)));
    if(__builtin_expect(vmaxvq_u32(vreinterpretq_u32_u64(slow))!=0,0)){
        value[0]=std::exp(x[0]);
        value[1]=std::exp(x[1]);
    }
    return vcvt_f32_f64(value);
}
static double normalizeHead(float* scores,int n,double peak) {
    int i=0;
    auto maximum=vdupq_n_f64(peak);
    for(;i+4<=n;i+=4){
        auto v=vld1q_f32(scores+i);
        auto a=vmulq_n_f64(vsubq_f64(vcvt_f64_f32(vget_low_f32(v)),maximum),.92);
        auto b=vmulq_n_f64(vsubq_f64(vcvt_high_f64_f32(v),maximum),.92);
        vst1q_f32(scores+i,vcombine_f32(exponentPair(a),exponentPair(b)));
    }
    for(;i<n;i++)scores[i]=float(std::exp((scores[i]-peak)*.92));
    double sum=0;
    for(int k=0;k<n;k++)sum+=scores[k];
    return sum;
}
template<int width,int group>
inline void groupDot(const float16_t*& w,const float* input,const float* bias,const float* scale,
                     float* out,bool relu) {
    float32x4_t a[group]={}, b[group]={};
    for(int j=0;j<width;j+=8) {
        const auto x=vld1q_f32(input+j), y=vld1q_f32(input+j+4);
        for(int r=0;r<group;r++) {
            auto v=vld1q_f16(w);
            w+=8;
            a[r]=vfmaq_f32(a[r],vcvt_f32_f16(vget_low_f16(v)),x);
            b[r]=vfmaq_f32(b[r],vcvt_high_f32_f16(v),y);
        }
    }
    if constexpr(group==4){
        auto lo=vpaddq_f32(vaddq_f32(a[0],b[0]),vaddq_f32(a[1],b[1]));
        auto hi=vpaddq_f32(vaddq_f32(a[2],b[2]),vaddq_f32(a[3],b[3]));
        auto result=vfmaq_f32(vld1q_f32(bias),vpaddq_f32(lo,hi),vld1q_f32(scale));
        vst1q_f32(out,relu?vmaxq_f32(result,vdupq_n_f32(0.f)):result);
    }else{
        for(int r=0;r<group;r++){
            float s=bias[r]+vaddvq_f32(vaddq_f32(a[r],b[r]))*scale[r];
            out[r]=relu?std::max(0.f,s):s;
        }
    }
}
template<int width>
const uint8_t* dense(const uint8_t* src,const float* input,float* output,int n,bool relu,const float16_t*& w) {
    auto bias=reinterpret_cast<const float*>(src);
    int row=0;
    for(;row+4<=n;row+=4)groupDot<width,4>(w,input,bias+row,bias+n+row,output+row,relu);
    switch(n-row) {
        case 3:groupDot<width,3>(w,input,bias+row,bias+n+row,output+row,relu);break;
        case 2:groupDot<width,2>(w,input,bias+row,bias+n+row,output+row,relu);break;
        case 1:groupDot<width,1>(w,input,bias+row,bias+n+row,output+row,relu);break;
    }
    return src+n*(8+width);
}
}
extern "C" JNIEXPORT jboolean JNICALL
Java_com_zinwa_p26touch_WindowModel_expandWeights(JNIEnv* env,jclass,jobject model,jint start,
        jint vocab,jint n,jobject out) {
    auto base=static_cast<const uint8_t*>(env->GetDirectBufferAddress(model));
    auto dest=static_cast<float16_t*>(env->GetDirectBufferAddress(out));
    if(!base || !dest || start<32 || start%4 || vocab<3 || vocab>16000 || n<16 || n>2048 ||
       env->GetDirectBufferCapacity(out)!=2*(160*280+80*160+n*80) ||
       env->GetDirectBufferCapacity(model)<jlong(start)+24*vocab+160*288+80*168+n*88)return JNI_FALSE;
    auto next=expand<280>(base+start+24*vocab,160,dest);
    next=expand<160>(next,80,dest);
    expand<80>(next,n,dest);
    return JNI_TRUE;
}
extern "C" JNIEXPORT jdouble JNICALL
Java_com_zinwa_p26touch_WindowModel_logits(JNIEnv* env,jclass,jobject model,jint start,
        jint vocab,jint n,jintArray ids,jfloatArray result,jobject out) {
    if(!out || env->GetDirectBufferCapacity(out)!=2*(160*280+80*160+jlong(n)*80))return 0.;
    auto wide=static_cast<const float16_t*>(env->GetDirectBufferAddress(out));
    if(!wide)return 0.;
    auto base=static_cast<const uint8_t*>(env->GetDirectBufferAddress(model));
    if(!base || start<32 || start%4 || vocab<3 || vocab>16000 || n<16 || n>2048 ||
       env->GetArrayLength(ids)!=7 || env->GetArrayLength(result)<n ||
       env->GetDirectBufferCapacity(model)<jlong(start)+24*vocab+160*288+80*168+n*88)return 0.;
    float input[280],hidden[160],projection[80],scores[2048];
    jint keys[7];
    env->GetIntArrayRegion(ids,0,7,keys);
    auto scales=reinterpret_cast<const float*>(base+start);
    auto emb=reinterpret_cast<const uint8_t*>(scales+vocab);
    for(int i=0;i<7;i++) {
        int id=keys[i];
        if(id<0 || id>=vocab)return 0.;
        for(int j=0;j<20;j++) {
            int v=emb[20*id+j];
            input[40*i+2*j]=((v&15)-7)*scales[id];
            input[40*i+2*j+1]=((v>>4)-7)*scales[id];
        }
    }
    auto next=dense<280>(base+start+24*vocab,input,hidden,160,true,wide);
    next=dense<160>(next,hidden,projection,80,false,wide);
    dense<80>(next,projection,scores,n,false,wide);
    // Match the Java fallback, including float rounding before each
    // double-precision addition. Keep the 2,048 raw logits in L1.
    double peak=scores[0],sum=0;
    for(int i=1;i<n;i++)peak=std::max(peak,double(scores[i]));
    sum=normalizeHead(scores,n,peak);
    env->SetFloatArrayRegion(result,0,n,scores);
    return sum;
}

// APK-only SZ74 sections. Android has already verified the package. Bounds
// are checked again here because the output is a direct, writable buffer.
#include <zlib.h>
#include <memory>
#include <cstring>
#include <new>
template<unsigned Width>
static void interleave_votes(uint8_t* dst, const uint8_t* columns, unsigned count) {
    for (unsigned i=0; i<count; ++i)
        for (unsigned k=0; k<Width; ++k)
            dst[i*Width+k]=columns[k*count+i];
}
extern "C" JNIEXPORT jboolean JNICALL
Java_com_zinwa_p26touch_ModelData_expand(JNIEnv* env, jclass, jobject input, jobject output,
                                        jint start, jint count, jint width) {
    auto* src=static_cast<const uint8_t*>(env->GetDirectBufferAddress(input));
    auto* dst=static_cast<uint8_t*>(env->GetDirectBufferAddress(output));
    jlong size=env->GetDirectBufferCapacity(output);
    jlong bytes=env->GetDirectBufferCapacity(input);
    if (!src || !dst || (width!=3 && width!=6) || start<8 || count<1 || size>8*1024*1024 ||
        start>=size || count>(size-start)/width || bytes<=20LL+start || bytes>9*1024*1024)
        return JNI_FALSE;
    uLongf tail=size-start;
    std::unique_ptr<uint8_t[]> tmp(new(std::nothrow) uint8_t[tail]);
    if (!tmp || uncompress(tmp.get(),&tail,src+20+start,bytes-20-start)!=Z_OK ||
        tail!=static_cast<uLongf>(size-start)) return JNI_FALSE;
    std::memcpy(dst,src+20,start);
    if (width==3) interleave_votes<3>(dst+start,tmp.get(),count);
    else interleave_votes<6>(dst+start,tmp.get(),count);
    unsigned n=count*width;
    std::memcpy(dst+start+n,tmp.get()+n,tail-n);
    return JNI_TRUE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_zinwa_p26touch_ModelData_expandColumns(JNIEnv* env,jclass,jobject input,jobject output,
                                                jintArray layout) {
    const auto* src=static_cast<const uint8_t*>(env->GetDirectBufferAddress(input));
    auto* dst=static_cast<uint8_t*>(env->GetDirectBufferAddress(output));
    const jlong size=env->GetDirectBufferCapacity(output),bytes=env->GetDirectBufferCapacity(input);
    const int n=env->GetArrayLength(layout);
    if(!src || !dst || (n!=6 && n!=9) || size<8 || size>8*1024*1024 ||
       bytes<=12+4*n || bytes>9*1024*1024)return JNI_FALSE;
    jint spans[9];
    env->GetIntArrayRegion(layout,0,n,spans);
    uLongf len=size;
    const int header=12+4*n;
    std::unique_ptr<uint8_t[]> tmp(new(std::nothrow) uint8_t[size]);
    if(!tmp || uncompress(tmp.get(),&len,src+header,bytes-header)!=Z_OK ||
       len!=static_cast<uLongf>(size))return JNI_FALSE;
    int end=0;
    for(int i=0;i<n;i+=3) {
        int start=spans[i],count=spans[i+1],width=spans[i+2];
        if(start<end || start>=size || width<3 || width>8 || count<1 || count>(size-start)/width)
            return JNI_FALSE;
        std::memcpy(dst+end,tmp.get()+end,start-end);
        // Constant widths let the compiler vectorize row reconstruction.
        // Restore a complete row while its cache line is hot.
        auto* columns=tmp.get()+start;
        switch(width) {
            case 3: interleave_votes<3>(dst+start,columns,count); break;
            case 4: interleave_votes<4>(dst+start,columns,count); break;
            case 5: interleave_votes<5>(dst+start,columns,count); break;
            case 6: interleave_votes<6>(dst+start,columns,count); break;
            case 7: interleave_votes<7>(dst+start,columns,count); break;
            case 8: interleave_votes<8>(dst+start,columns,count); break;
        }
        end=start+count*width;
    }
    std::memcpy(dst+end,tmp.get()+end,size-end);
    return JNI_TRUE;
}

// GR74. Either score a given list or project the complete language head.
// Both paths use the same recurrent core. No per-keyboard native state.
namespace {
template<int width,int rows>
const float* recurrentLinear(const float* matrix,const float* input,float* out) {
    auto bias=matrix+width*rows;
    static_assert(rows%4==0);
    for(int i=0;i<rows;i+=4) {
        float32x4_t a[4]={},b[4]={};
        for(int j=0;j<width;j+=8){
            auto u=vld1q_f32(input+j),v=vld1q_f32(input+j+4);
            for(int lane=0;lane<4;lane++){
                auto w=matrix+lane*width+j;
                a[lane]=vfmaq_f32(a[lane],u,vld1q_f32(w));
                b[lane]=vfmaq_f32(b[lane],v,vld1q_f32(w+4));
            }
        }
        // Pairwise additions preserve the former vaddvq order per row.
        auto l=vpaddq_f32(vaddq_f32(a[0],b[0]),vaddq_f32(a[1],b[1]));
        auto h=vpaddq_f32(vaddq_f32(a[2],b[2]),vaddq_f32(a[3],b[3]));
        vst1q_f32(out+i,vaddq_f32(vld1q_f32(bias+i),vpaddq_f32(l,h)));
        matrix+=4*width;
    }
    return bias+rows;
}
float logistic(float x) { return 1.f/(1.f+std::exp(-x)); }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_zinwa_p26touch_SequenceModel_evaluate(JNIEnv* env,jclass,jobject model,jintArray ids,
        jint count,jfloatArray result) {
    constexpr int words=9*1536,pad=words+4096,dim=32,hidden=48,gates=3*hidden,steps=8;
    constexpr int input=32+6*9*1535+2,output=input+(4+dim)*pad,bias=output+(4+dim)*words;
    constexpr int core=bias+4*words,bytes=core+4*(gates*(dim+hidden+2)+dim*(hidden+1));
    auto base=static_cast<const uint8_t*>(env->GetDirectBufferAddress(model));
    const int size=env->GetArrayLength(result);
    if(!base || reinterpret_cast<uintptr_t>(base)%4 || env->GetDirectBufferCapacity(model)!=bytes ||
       count<1 || count>steps || env->GetArrayLength(ids)!=steps*4+12 ||
       (size!=12 && size!=1536))return JNI_FALSE;
    jint keys[steps*4+12];
    env->GetIntArrayRegion(ids,0,steps*4+12,keys);
    const int start=keys[steps*4];
    if(size==1536 && (start<0 || start>words-size || start%size!=0))return JNI_FALSE;
    const auto* scales=reinterpret_cast<const float*>(base+input);
    const auto* emb=reinterpret_cast<const int8_t*>(scales+pad);
    const auto* weights=reinterpret_cast<const float*>(base+core);
    const auto* reduce=weights+gates*(dim+hidden+2);
    float h[hidden]={},x[dim],g[gates],r[gates],scores[1536];
    for(int t=count-1;t>=0;t--) {
        for(int j=0;j<4;j++) {
            int id=keys[4*t+j];
            if(j && id==pad)continue;
            if(id<0 || id>=pad)return JNI_FALSE;
            float scale=scales[id]*(j?.5f:1.f);
            for(int i=0;i<dim;i++)x[i]=(j?x[i]:0.f)+scale*emb[dim*id+i];
        }
        auto recurrent=recurrentLinear<dim,gates>(weights,x,g);
        recurrentLinear<hidden,gates>(recurrent,h,r);
        for(int i=0;i<hidden;i++) {
            float reset=logistic(g[i]+r[i]),z=logistic(g[hidden+i]+r[hidden+i]);
            float v=std::tanh(g[2*hidden+i]+reset*r[2*hidden+i]);
            h[i]=v+z*(h[i]-v);
        }
    }
    recurrentLinear<hidden,dim>(reduce,h,x);
    const auto* factors=reinterpret_cast<const float*>(base+output);
    const auto* head=reinterpret_cast<const int8_t*>(factors+words);
    const auto* offsets=reinterpret_cast<const float*>(base+bias);
    for(int j=0;j<size;j++) {
        int id=size==12?keys[steps*4+j]:start+j;
        if(id<0 || id>=words)return JNI_FALSE;
        auto a=vdupq_n_f32(0.f), b=a;
        for(int i=0;i<dim;i+=8) {
            int16x8_t pair=vmovl_s8(vld1_s8(head+id*dim+i));
            a=vfmaq_f32(a,vld1q_f32(x+i),vcvtq_f32_s32(vmovl_s16(vget_low_s16(pair))));
            b=vfmaq_f32(b,vld1q_f32(x+i+4),vcvtq_f32_s32(vmovl_high_s16(pair)));
        }
        scores[j]=offsets[id]+factors[id]*vaddvq_f32(vaddq_f32(a,b));
    }
    env->SetFloatArrayRegion(result,0,size,scores);
    return JNI_TRUE;
}

// SR74 trees. Preserve the Java per-row float summation order. Walk one
// tree at a time for all candidates so the current nodes stay in L1.
extern "C" JNIEXPORT jboolean JNICALL
Java_com_zinwa_p26touch_ShortlistRanker_evaluateTrees(JNIEnv* env,jclass,jobject packed,
        jobjectArray rows,jint first,jfloatArray result) {
    auto data=static_cast<const uint8_t*>(env->GetDirectBufferAddress(packed));
    auto size=env->GetDirectBufferCapacity(packed);
    if(!data || size<16 || (first!=0 && first!=1) ||
       env->GetArrayLength(rows)!=12 || env->GetArrayLength(result)!=12)return JNI_FALSE;
    uint32_t header[4];
    std::memcpy(header,data,16);
    const auto width=header[1],count=header[2],n=header[3];
    if(header[0]!=0x34375253 || (width!=112 && width!=64) || !count || count>256 ||
       n<count || n>count*127 || size!=16+count+6*n)return JNI_FALSE;
    float features[12][112],scores[12]={};
    for(int i=first;i<12;i++){
        auto row=static_cast<jfloatArray>(env->GetObjectArrayElement(rows,i));
        if(!row || env->GetArrayLength(row)!=static_cast<jsize>(width))return JNI_FALSE;
        env->GetFloatArrayRegion(row,0,width,features[i]);
        env->DeleteLocalRef(row);
    }
    const auto* p=data+16;
    const auto* end=data+size;
    for(unsigned t=0;t<count;t++){
        if(p>=end)return JNI_FALSE;
        const int length=*p++;
        if(!length || length>127 || end-p<6*length)return JNI_FALSE;
        for(int i=first;i<12;i++){
            int node=0;
            for(;;){
                const auto* split=p+6*node;
                const unsigned f=split[0];
                float value;
                std::memcpy(&value,split+2,4);
                if(f==255){scores[i]+=value;break;}
                if(f>=width || split[1]<2)return JNI_FALSE;
                node+=features[i][f]>value ? split[1] : 1;
                if(node>=length)return JNI_FALSE;
            }
        }
        p+=6*length;
    }
    if(p!=end)return JNI_FALSE;
    env->SetFloatArrayRegion(result,first,12-first,scores+first);
    return JNI_TRUE;
}

// Stable top-k selection for the two neural heads. Index 0 is unknown
// and LM74 also reserves 1. Equal scores retain the smaller word id.
namespace {
template<typename T>
int bestIndices(const T* values, int first, int count, int limit, jint* best) {
    int size=0;
    for(int i=first;i<count;i++) {
        T x=values[i];
        if(size==limit && x<=values[best[size-1]])continue;
        int k=std::min(size,limit-1);
        while(k>0 && x>values[best[k-1]]) {best[k]=best[k-1];--k;}
        best[k]=i;
        if(size<limit)++size;
    }
    return size;
}
}
extern "C" JNIEXPORT jboolean JNICALL
Java_com_zinwa_p26touch_SequenceModel_selectHead(JNIEnv* env,jclass,jfloatArray scores,jintArray indices) {
    if(env->GetArrayLength(scores)!=1536 || env->GetArrayLength(indices)!=13)return JNI_FALSE;
    float x[1536];
    jint best[13];
    env->GetFloatArrayRegion(scores,0,1536,x);
    bestIndices(x,1,1536,13,best);
    env->SetIntArrayRegion(indices,0,13,best);
    return JNI_TRUE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_zinwa_p26touch_WindowModel_selectBest(JNIEnv* env,jclass,jdoubleArray observed,
        jfloatArray scores,jdoubleArray combined,jintArray indices,jint n,jint limit,jdouble blend,jdouble factor) {
    // Match Java's two rounded multiplies followed by a double addition.
    #pragma clang fp contract(off)
    constexpr int maxCount=2048+61;
    if((limit!=12 && limit!=32 && limit!=64) || n<3 || n>maxCount || env->GetArrayLength(observed)<n ||
       env->GetArrayLength(scores)<n || env->GetArrayLength(combined)<n ||
       env->GetArrayLength(indices)<limit)return 0;
    double x[maxCount];
    float logits[maxCount];
    jint best[64];
    env->GetDoubleArrayRegion(observed,0,n,x);
    env->GetFloatArrayRegion(scores,0,n,logits);
    for(int i=2;i<n;i++)x[i]=x[i]*blend+logits[i]*factor;
    int size=bestIndices(x,2,n,limit,best);
    env->SetDoubleArrayRegion(combined,2,n-2,x+2);
    env->SetIntArrayRegion(indices,0,size,best);
    return size;
}
