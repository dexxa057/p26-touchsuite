// Extra continuations and neural reliability model. Input is prepare374's
// text_LANGUAGE.txt (training partition only), filtered by dialogue380.py.
// Context keys follow tokens from newest to oldest for incremental lookups.
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <fstream>
#include <iostream>
#include <sstream>
#include <stdexcept>
#include <string>
#include <unordered_map>
#include <vector>
using namespace std;
using Key=uint64_t;
constexpr Key seed=14695981039346656037ULL, prime=1099511628211ULL;
Key append(Key hash,const string& token){
    for(unsigned char c:token)hash=(hash^c)*prime;
    return hash*prime;
}
struct Word {string text; int count=0;};
struct Example {Key key; uint32_t target; bool held;};
struct Row {Key key; int n,depth,prefix; int id[2],freq[2];};
struct Sample {array<double,8> x; double label;};
vector<Word> words;
vector<Row> rows;
vector<Sample> samples;
array<double,8> features(const Row& r,int k) {
    double p=double(r.freq[k])/r.n;
    return {p,log1p(r.n)/10,log1p(r.freq[k])/10,r.depth/10.,r.prefix?1.:0.,
            double(r.freq[1-k])/r.n,log1p(words[r.id[k]].count)/14.,max(0.,1.-1./r.freq[k])};
}
// Binary reliability of each continuation, trained on withheld training
// sentences. Fold the output layer into one byte per candidate for the IME.
struct MLP {
    double w[12][9],v[13]{};
    MLP() {
        for(int i=0;i<12;i++){
            for(int j=0;j<9;j++)w[i][j]=.28*sin(23*i+j*11+1);
            v[i]=.2*cos(i);
        }
    }
    double predict(const array<double,8>& x,double step=0,double y=0) {
        double h[12],out=v[12];
        for(int i=0;i<12;i++){
            double z=w[i][8];
            for(int j=0;j<8;j++)z+=w[i][j]*x[j];
            h[i]=tanh(z);
            out+=v[i]*h[i];
        }
        double p=1./(1.+exp(-out));
        if(step){
            double d=(y-p)*step;
            for(int i=0;i<12;i++){
                double g=d*v[i]*(1-h[i]*h[i]);
                for(int j=0;j<8;j++)w[i][j]+=g*x[j];
                w[i][8]+=g;
                v[i]+=d*h[i];
            }
            v[12]+=d;
        }
        return p;
    }
    void train(){
        uint32_t state=380;
        for(int e=0;e<5;e++){
            for(size_t n=samples.size();n>1;n--){
                state=state*1664525u+1013904223u;
                swap(samples[n-1],samples[state%n]);
            }
            for(const auto& s:samples)predict(s.x,.025/(1+e),s.label);
        }
    }
};
void countRows(vector<Example>& events,int depth,bool prefix){
    sort(events.begin(),events.end(),[](auto& a,auto& b){
        return a.key==b.key ? a.target<b.target : a.key<b.key;
    });
    for(size_t i=0,stop;i<events.size();i=stop) {
        Row r{events[i].key,0,depth,prefix,{0,0},{0,0}};
        int hits[2]{},held=0;
        stop=i;
        while(stop<events.size() && events[stop].key==r.key) {
            unsigned id=events[stop].target;
            int n=0,test=0;
            do {
                if(events[stop++].held)test++;else n++;
            } while(stop<events.size()&&events[stop].key==r.key&&events[stop].target==id);
            held+=test; r.n+=n;
            if(n<2 || words[id].count<4 || words[id].text.size()>64)continue;
            if(n>r.freq[1]){
                r.id[1]=id;r.freq[1]=n;hits[1]=test;
                if(n>r.freq[0]){
                    swap(r.id[0],r.id[1]);swap(r.freq[0],r.freq[1]);swap(hits[0],hits[1]);
                }
            }
        }
        if(!r.freq[0])continue;
        if(held)for(int k=0;k<2;k++)if(r.freq[k])
            samples.push_back({features(r,k),double(hits[k])/held});
        rows.push_back(r);
    }
}
int main(int argc,char** argv){
    if(argc!=4)return 2;
    bool latin=stoi(argv[1])<6;
    int limit=stoi(argv[2]);
    vector<int> tokens;
    unordered_map<string,int> ids;
    vector<int> initial;
    words.push_back({"",0});initial.push_back(0);
    for(string line;getline(cin,line);){
        bool held=line.at(0)=='v';
        tokens.push_back(held?-1:0);
        istringstream stream(line.substr(2));
        for(string s;stream>>s;){
            auto pair=ids.emplace(s,words.size());
            if(pair.second){
                words.push_back({s,0});
                initial.push_back(s[0]>='a'&&s[0]<='z'?s[0]:0);
            }
            int id=pair.first->second;
            tokens.push_back(id);if(!held)words[id].count++;
        }
    }
    vector<Key> keys(tokens.size(),seed);
    vector<Example> events;
    events.reserve(tokens.size());
    for(int depth=1;depth<=10;depth++){
        int n=0;bool held=false;
        events.clear();
        for(size_t i=0;i<tokens.size();i++){
            int id=tokens[i];
            if(id<=0){n=0;held=id<0;continue;}
            if(++n<=depth)continue;
            Key key=keys[i]=append(keys[i],words[tokens[i-depth]].text);
            events.push_back({key&0x7fffffffffffffffULL,uint32_t(id),held});
        }
        countRows(events,depth,false);
        if(latin && depth<=6){
            size_t j=0;
            for(auto e:events)if(int c=initial[e.target]){
                e.key=((e.key^c)*prime)|0x8000000000000000ULL;
                events[j++]=e;
            }
            events.resize(j);
            countRows(events,depth,true);
        }
    }
    MLP net;
    if(samples.size()<100)throw runtime_error("insufficient training data");
    net.train();
    auto priority=[](const Row& r){
        return r.freq[0]*(r.depth>=3?3LL:2LL)+(r.depth>=6?5:0);
    };
    sort(rows.begin(),rows.end(),[&](const Row& a,const Row& b){
        return priority(a)==priority(b)?a.key<b.key:priority(a)>priority(b);
    });
    if(int(rows.size())>limit)rows.resize(limit);
    sort(rows.begin(),rows.end(),[](auto& a,auto& b){return a.key<b.key;});
    ofstream out(argv[3],ios::binary);
    auto u32=[&](uint32_t x){for(int i=3;i>=0;i--)out.put(char(x>>(8*i)));};
    string pool(1,0);
    vector<unsigned> offsets(words.size());
    u32(0x444c3830);u32(rows.size());u32(0);u32(stoi(argv[1]));
    int longRows=0,pref=0;
    for(const Row& r:rows){
        if(r.depth>5)longRows++;
        if(r.prefix)pref++;
        u32(r.key>>32);u32(r.key);u32(r.n);
        for(int k=0;k<2;k++){
            int id=r.id[k];
            if(!id){u32(0);continue;}
            if(!offsets[id]){
                offsets[id]=pool.size();
                pool+=char(words[id].text.size());
                pool+=words[id].text;
            }
            unsigned score=lround(255*net.predict(features(r,k)));
            u32((score<<24)|offsets[id]);
        }
        u32((min(65535,r.freq[0])<<16)|min(65535,r.freq[1]));
    }
    if(pool.size()>=1<<24)throw runtime_error("oversize vocabulary");
    out<<pool;out.seekp(8);u32(pool.size());out.close();
    if(!out)throw runtime_error("write error");
    cout<<argv[3]<<" rows="<<rows.size()<<" depth6+="<<longRows<<" prefix="<<pref
        <<" calibration="<<samples.size()<<" pool="<<pool.size()<<endl;
}
