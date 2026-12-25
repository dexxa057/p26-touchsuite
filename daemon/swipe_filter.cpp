// Conservative shortlist for a single first-key bucket. The Java scorer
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

extern "C" JNIEXPORT jboolean JNICALL
Java_com_zinwa_p26touch_GlideDecoder_shortlist(JNIEnv* env,jclass,jobject packed,jintArray cells,
        jfloatArray path,jfloatArray ends,jfloat start,jfloat arc,jfloat ceiling,jfloat bonus,
        jint low,jint high,jlong context,jlongArray output) {
    const auto* rows=static_cast<const Row*>(env->GetDirectBufferAddress(packed));
    if(!rows) return JNI_FALSE;
    float xy[32], last[26];
    int offsets[26*24+1];
    env->GetFloatArrayRegion(path,0,32,xy);
    env->GetFloatArrayRegion(ends,0,26,last);
    env->GetIntArrayRegion(cells,low*26*24,26*24+1,offsets);
    auto* bits=static_cast<jlong*>(env->GetPrimitiveArrayCritical(output,nullptr));
    if(!bits) return JNI_FALSE;
    // Q14 rounding is <= sqrt(2)/32768 per point. Apply margin to both
    // bounds. Three different normalized spellings guarantee three slots.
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
    // The threshold tightens as we visit more cells. Defer the early rows
    // until we know the final bound. Overflow is safe, just less selective.
    struct Pending { int ordinal; float cost; } pending[256];
    int count=0;
    for(int c=0;c<26;c++) {
        if(last[c]>.165f) continue;
        float endpoint=.48f*start+.46f*last[c];
        for(int i=offsets[c*24+(high>>8)];i<offsets[c*24+(high&255)+1];i++) {
            const Row& r=rows[i];
            if(r.arc<arc*.38f || r.arc>arc*2.35f) continue;
            float cost=endpoint+.085f*std::abs(r.arc-arc)-r.bonus;
            if(cost>ceiling+bonus+margin+langBonus+num*.0045f) continue;
            if(r.languages&lang)cost-=langBonus;
            for(int j=0;j<num;j++)if(r.letters&corners[j])cost-=.0045f;
            if(cost>ceiling+bonus+margin) continue;
            cost+=distance(r,xy);
            if(cost>ceiling+bonus+margin) continue;
            if(count<256) pending[count++]={r.ordinal,cost};
            else bits[r.ordinal>>6]|=static_cast<jlong>(1ULL<<(r.ordinal&63));
            if(cost>=best[worst]) continue;
            int slot=worst;
            for(int j=0;j<3;j++) if(ids[j]==r.identity && best[j]<1e8f) slot=j;
            if(cost>=best[slot]) continue;
            ids[slot]=r.identity;
            best[slot]=cost;
            worst=best[0]>best[1]?0:1;
            if(best[2]>best[worst]) worst=2;
            ceiling=std::min(ceiling,best[worst]+margin);
        }
    }
    for(int j=0;j<count;j++) {
        const auto& p=pending[j];
        if(p.cost<=ceiling+bonus+margin)
            bits[p.ordinal>>6]|=static_cast<jlong>(1ULL<<(p.ordinal&63));
    }
    env->ReleasePrimitiveArrayCritical(output,bits,0);
    return JNI_TRUE;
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
