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
