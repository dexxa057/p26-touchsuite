// Build this executable on arm64 with the same compiler flags as the JNI library.
#include "../daemon/swipe_filter.cpp"
#include <random>
#include <cstdio>
int main() {
    std::mt19937 rng(383);
    int total=0;
    for(int pass=0;pass<5000;pass++) {
        float scores[2048],expected[2048];
        int n=2048-pass%11;
        double peak=-1e9,ref=0;
        for(int i=0;i<n;i++){
            scores[i]=std::uniform_real_distribution<float>(pass%3?-25.f:-150.f,5.f)(rng);
            peak=std::max(peak,double(scores[i]));
        }
        for(int i=0;i<n;i++){
            expected[i]=float(std::exp((scores[i]-peak)*.92));
            ref+=expected[i];
        }
        double value=normalizeHead(scores,n,peak);
        for(int i=0;i<n;i++)if(scores[i]!=expected[i])return 1;
        if(value!=ref)return 2;
        total+=n;
    }
    std::printf("Normalizations identical: %d\n",total);
}
