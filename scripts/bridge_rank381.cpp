// Train on the independent v375 training split only. A 24x12 ReLU net scores
// each suggestion. We include the "not in pool" outcome in the softmax.
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <iostream>
#include <random>
#include <stdexcept>
#include <string>
#include <vector>
using namespace std;
constexpr int W=24, H=12, K=32, N=H*(W+2)+1;
struct Example { uint8_t label, data[K][W]; };
static_assert(sizeof(Example)==769);
using Weights=array<float,N>;
struct Net {
    Weights param{}, grad{}, m{}, v{};
    Net(){
        for(int i=0;i<N-1;i++)param[i]=.32f*sin(67.39f*i+4);
        param[N-1]=-4;
    }
    void update(float lr){
        for(int i=0;i<N;i++){
            float g=grad[i]/64+.000025f*param[i];
            m[i]=.9f*m[i]+.1f*g;
            v[i]=.999f*v[i]+.001f*g*g;
            param[i]-=lr*m[i]/(sqrt(v[i])+1e-7f);
            grad[i]=0;
        }
    }
    float step(const Example& r,bool train,int& changes,int& correct){
        float score[K+1]={}, hidden[K][H];
        for(int j=0;j<K;j++){
            float z=param.back();
            for(int i=0;i<H;i++){
                auto a=param.data()+i*(W+2);
                float y=a[0];
                for(int k=0;k<W;k++)y+=a[1+k]*(r.data[j][k]/128.f);
                hidden[j][i]=max(y,0.f);
                z+=a[W+1]*hidden[j][i];
            }
            score[j]=z;
        }
        int best=int(max_element(score+3,score+K)-score);
        if(score[best]>score[2]+.6f){
            changes++;correct+=int(r.label==best)-int(r.label==2);
        }
        float top=*max_element(score,score+K+1),total=0;
        for(float& z:score){z=exp(z-top);total+=z;}
        if(train)for(int j=0;j<K;j++){
            float delta=score[j]/total-(j==r.label);
            grad.back()+=delta;
            for(int i=0;i<H;i++){
                if(hidden[j][i]==0)continue;
                int a=i*(W+2);
                float d=delta*param[a+W+1];
                grad[a]+=d;
                for(int k=0;k<W;k++)grad[a+1+k]+=d*(r.data[j][k]/128.f);
                grad[a+W+1]+=delta*hidden[j][i];
            }
        }
        return -log(max(score[r.label]/total,1e-15f));
    }
};
int main(int argc,char** argv){
    if(argc!=3)return 2;
    Net net;
    vector<Example> train,dev;
    for(string lang:{"fr","en","tr","de","es","it","zh","ko","ja"}){
        for(bool val:{false,true}){
            ifstream f(string(argv[1])+(val?"/dev_":"/train_")+lang+".tsv.records",ios::binary);
            if(!f)return 3;
            Example example;
            while(f.read(reinterpret_cast<char*>(&example),sizeof(example))){
                if(example.label>K)return 4;
                (val?dev:train).push_back(example);
            }
            if(f.gcount()!=0)return 5;
        }
    }
    if(train.empty()||dev.empty())return 6;
    mt19937 rng(381);
    float best=1e9;
    Weights selected{};
    for(int epoch=0;epoch<12;epoch++){
        for(unsigned i=train.size();i>1;i--)swap(train[i-1],train[rng()%i]);
        int n=0,changes=0,correct=0;
        for(auto& example:train){
            net.step(example,true,changes,correct);
            if(++n%64==0)net.update(.004f/(1+epoch*.25f));
        }
        if(n%64)net.update(.001f);
        double loss=0; changes=correct=0;
        for(auto& example:dev)loss+=net.step(example,false,changes,correct);
        loss/=dev.size();
        cout<<epoch<<" train="<<n<<" dev="<<dev.size()<<" loss="<<loss<<" changes="<<changes<<" net="<<correct<<endl;
        if(!isfinite(loss))return 7;
        if(loss>=best)continue;
        best=loss;
        selected=net.param;
    }
    // Install only the final selected weights. Never truncate a mapped index.
    string tmp=string(argv[2])+".XXXXXX";
    int fd=mkstemp(tmp.data());
    if(fd<0)return 8;
    FILE* out=fdopen(fd,"wb");
    const uint32_t header[]={0x31385242,W,H};
    bool ok=out && fwrite(header,sizeof(header),1,out)==1 &&
            fwrite(selected.data(),sizeof(selected),1,out)==1;
    if(out && fclose(out)!=0)ok=false;
    if(!ok || rename(tmp.c_str(),argv[2])!=0){
        remove(tmp.c_str());
        return 9;
    }
}
