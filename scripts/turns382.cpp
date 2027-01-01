// Fit a context teacher from training streams only. Its predictions become
// quantized scores next to attested forms. No neural pass on the phone.
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <fstream>
#include <iostream>
#include <random>
#include <sstream>
#include <unordered_map>
#include <vector>
using namespace std;
using K=uint64_t;
constexpr K seed=14695981039346656037ull,P=1099511628211ull;
K token(const string& s){K a=seed;for(unsigned char c:s)a=(a^c)*P;return a;}
constexpr int F=10,H=16;
using X=array<float,F>;
struct Row {
    K winner=0;
    int balance=0,n=0,hits=0,shorts=0,seen=0,correct=0;
    int depth=0;
    X features()const{
        float fraction=float(hits)/n;
        return {fraction,log1pf(n)/9,log1pf(hits)/9,float(shorts)/n,
                float(depth==1),float(depth>=6),min(depth,5)/5.f,
                (hits+.5f)/(n+3.f),fraction*fraction,float(n>=10)};
    }
};
struct Net {
    float a[H][F+1],b[H+1]{};
    explicit Net(mt19937& random){
        for(int i=0;i<H;i++){
            for(float& w:a[i])w=(int(random()%1001)-500)*.0007f;
            b[i]=(int(random()%1001)-500)*.0005f;
        }
    }
    float run(const X& x,float y=0,float rate=0){
        float h[H],s=b[H];
        for(int i=0;i<H;i++){
            float z=a[i][F];for(int j=0;j<F;j++)z+=x[j]*a[i][j];
            h[i]=tanhf(z);s+=b[i]*h[i];
        }
        float p=1.f/(1.f+expf(-s));
        if(rate>0){
            float d=rate*(p-y);b[H]-=d;
            for(int i=0;i<H;i++){
                float r=d*b[i]*(1-h[i]*h[i]);
                b[i]-=d*h[i];a[i][F]-=r;
                for(int j=0;j<F;j++)a[i][j]-=r*x[j];
            }
        }
        return p;
    }
};
struct Example {X x;float y,weight;};
struct Item { K key; string word; int q,support; float merit; };
void put(ostream& o,K v,int n){while(n)o.put(char(v>>(8*--n)));}
int main(int argc,char** argv){
    if(argc!=6)return 1;
    int lang=stoi(argv[1]),budget=stoi(argv[2]);
    vector<string> suffixes;
    ifstream suffix(argv[4]);string suffixWord;
    while(suffix>>suffixWord)suffixes.push_back(suffixWord);
    unordered_map<K,Row> rows;
    unordered_map<K,string> forms;
    constexpr int M=1<<24;
    vector<uint8_t> filter(2*M);
    int floor=lang==7?2:lang==6||lang==8?3:4;
    for(int pass=0;pass<4;pass++){
        ifstream input(argv[3]);
        if(!input)return 2;
        string line;
        while(getline(input,line)){
            if(line.size()<4 || (line[0]=='v')!=(pass==3))continue;
            vector<string> words;
            istringstream stream(line.substr(2));string s;
            while(stream>>s)words.push_back(s);
            vector<K> ids;for(auto& w:words)ids.push_back(token(w));
            for(int i=1;i<int(words.size());i++){
                if(words[i].size()>48)continue;
                auto observe=[&](K k,int depth){
                    auto u=k&(M-1),v=M+((k>>32)&(M-1));
                    if(pass==0){
                        if(filter[u]<255)filter[u]++;
                        if(filter[v]<255)filter[v]++;
                        return;
                    }
                    int need=depth==1?floor+2:floor;
                    if(min(filter[u],filter[v])<need)return;
                    if(pass==1){
                        auto& r=rows[k];
                        r.depth=depth;r.n++;r.shorts+=words.size()<=8||line[0]=='4';
                        if(!r.balance)r.winner=ids[i];
                        r.balance+=r.winner==ids[i]?1:-1;
                        return;
                    }
                    auto it=rows.find(k);
                    if(it==rows.end())return;
                    auto& r=it->second;
                    if(pass==2){
                        if(r.winner==ids[i]){
                            ++r.hits;
                            if(r.hits==1)forms.emplace(ids[i],words[i]);
                        }
                    }else{
                        r.seen++;r.correct+=r.winner==ids[i];
                    }
                };
                K h=seed;
                for(int d=1;d<=min(5,i);d++){
                    h=(h^ids[i-d])*P;
                    if(d>1||i==1)observe(h,d);
                }
                if(i<2)continue;
                const auto& w=words[i-1];
                for(auto& tail:suffixes)if(w.size()>tail.size()+1 && w.compare(w.size()-tail.size(),tail.size(),tail)==0){
                    observe(((seed^ids[i-2])*P^token(tail))*P^0x6d6f7270ULL,6);
                    observe(((seed^ids[i-2])*P^token(w.substr(0,w.size()-tail.size())))*P^0x7374656dULL,7);
                    break;
                }
            }
        }
        if(pass==1){
            for(auto i=rows.begin();i!=rows.end();){
                auto& r=i->second;
                if(r.n<floor || !r.balance)i=rows.erase(i);
                else ++i;
            }
        }
    }
    vector<K> keys;
    for(auto& kv:rows)keys.push_back(kv.first);
    sort(keys.begin(),keys.end());
    vector<Example> train;
    for(auto k:keys){
        auto& r=rows.at(k);
        if(r.seen)train.push_back({r.features(),float(r.correct)/r.seen,min(3.f,sqrtf(r.seen))});
    }
    if(train.empty())return 3;
    mt19937 gen(382+lang);
    Net net(gen);
    for(int epoch=0;epoch<18;epoch++){
        shuffle(train.begin(),train.end(),gen);
        for(auto& e:train)net.run(e.x,e.y,.024f*e.weight/(1+epoch*.25f));
    }
    vector<Item> items;
    for(auto k:keys){
        auto& r=rows.at(k);
        if(r.hits<floor || 2*r.hits<=r.n || (r.depth>=6 && r.hits<5))continue;
        float confidence=net.run(r.features());
        // Limit certainty for rare phrases, even if the calibration fold is tiny.
        float p=min((r.hits+.5f)/(r.n+2.f),confidence);
        if(p<.44f)continue;
        float merit=p+.014f*min(8.f,log1pf(r.hits))+.015f*min(4,r.depth);
        items.push_back({k,forms.at(r.winner),int(round(p*255)),min(255,r.hits),merit});
    }
    sort(items.begin(),items.end(),[](auto& a,auto& b){
        return a.merit==b.merit?a.key<b.key:a.merit>b.merit;
    });
    if(items.size()>size_t(budget))items.resize(budget);
    sort(items.begin(),items.end(),[](auto& a,auto& b){return a.key<b.key;});
    ofstream out(argv[5],ios::binary);
    out.write("TR82",4);put(out,lang,4);put(out,items.size(),4);
    unordered_map<string,int> offsets;
    string blob;
    int confident=0;
    for(auto& x:items){
        if(!offsets.count(x.word)){
            offsets[x.word]=int(blob.size());
            blob+=char(x.word.size());blob+=x.word;
        }
        put(out,x.key,8);put(out,x.q,1);put(out,x.support,1);put(out,offsets[x.word],2);
        confident+=x.q>=184;
    }
    if(blob.size()>65535 || !out || items.empty())return 4;
    out<<blob;
    cout<<lang<<" calibrate="<<train.size()<<" rows="<<items.size()<<" high="<<confident<<" bytes="<<out.tellp()<<endl;
}
