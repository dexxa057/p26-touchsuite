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
    int16_t xy[32];
};
static_assert(sizeof(Row)==80);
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
        jint low,jint high,jlongArray output) {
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
    float best[3]={1e8f,1e8f,1e8f};
    int ids[3]={0,0,0};
    int worst=0;
    for(int c=0;c<26;c++) {
        if(last[c]>.165f) continue;
        float endpoint=.48f*start+.46f*last[c];
        for(int i=offsets[c*24+(high>>8)];i<offsets[c*24+(high&255)+1];i++) {
            const Row& r=rows[i];
            if(r.arc<arc*.38f || r.arc>arc*2.35f) continue;
            float cost=endpoint+.085f*std::abs(r.arc-arc)-r.bonus;
            if(cost>ceiling+bonus+margin) continue;
            cost+=distance(r,xy);
            if(cost>ceiling+bonus+margin) continue;
            bits[r.ordinal>>6]|=static_cast<jlong>(1ULL<<(r.ordinal&63));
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
    env->ReleasePrimitiveArrayCritical(output,bits,0);
    return JNI_TRUE;
}
