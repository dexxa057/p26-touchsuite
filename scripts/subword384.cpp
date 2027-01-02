// Public train split only. A 16-unit hidden layer combines a learned pair of
// subword embeddings with context counts. Compare against the frozen trio on
// the disjoint v split. Ship only quantized scores, counts and attested forms.
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <fstream>
#include <iostream>
#include <random>
#include <sstream>
#include <unordered_map>
#include <vector>
using namespace std;
using K=uint64_t;
constexpr K B=14695981039346656037ull,P=1099511628211ull;
K hashWord(string_view s){K h=B;for(unsigned char c:s)h=(h^c)*P;return h;}
K edge(int kind,K x,K y){return (((B^kind)*P^x)*P^y)*P;}
int lang;
vector<string> suffixes;
struct Word {string text;K id,tail,stem,head;int freq=0;};
vector<Word> words;
unordered_map<string,int> ids;
int lookup(const string& s){
    auto [it,ok]=ids.try_emplace(s,int(words.size()));
    if(!ok)return it->second;
    size_t i=s.size(),j=0;
    for(int k=0;k<2&&i;k++){--i;while(i&&(s[i]&192)==128)--i;}
    for(int k=0;k<2&&j<s.size();k++){++j;while(j<s.size()&&(s[j]&192)==128)++j;}
    K stem=0;
    for(auto& f:suffixes)if(s.size()>f.size()+1&&!s.compare(s.size()-f.size(),f.size(),f)){
        stem=hashWord(string_view(s).substr(0,s.size()-f.size()));break;
    }
    words.push_back({s,hashWord(s),hashWord(string_view(s).substr(i)),stem,hashWord(string_view(s).substr(0,j))});
    return it->second;
}
template<class F> void keys(const int* p,int depth,F visit){
    const Word& last=words[p[-1]];
    K a=last.id;
    if(depth==1){visit(0,edge(0,0,a));return;}
    K b=words[p[-2]].id;
    visit(1,edge(1,b,a));
    visit(2,edge(2,b,last.tail));
    if(last.stem)visit(3,edge(3,b,last.stem));
    if(lang==3||lang==2||lang==7)visit(4,edge(4,words[p[-2]].tail,last.tail));
    if(depth>=3){
        K c=words[p[-3]].id;
        visit(5,edge(5,c,(b^a)*P));
        visit(6,edge(6,c,a));
        if(depth>=4)visit(7,edge(7,words[p[-4]].id,((c^b)*P^a)*P));
    }
}
struct Option {int id=-1,n=0,win=0,loss=0;};
struct Row {int count=0,kind=0,shorts=0;array<Option,3> candidates;};
constexpr int H=16,F=12,D=512;
using Input=array<float,F>;
struct Example{Input x;int a,b;float label;};
Example features(const Row& r,const Option& o,int j,int last){
    auto& w=words[o.id];
    float q=float(o.n)/r.count;
    return {{1.f,q,q*q,log1pf(o.n)*.12f,log1pf(r.count)*.12f,
        log1pf(w.freq)*.08f,float(j)*.5f,float(r.shorts)/r.count,
        float(r.kind==1||r.kind>=5),float(r.kind==5||r.kind==7),
        float(w.text.size())/24.f,float(w.tail==words[last].tail)},
        int((words[last].tail^(w.tail*P))%D),int((words[last].head^(w.head*P))%D),0};
}
struct Net{
    float h[H][F],u[D][H]{},v[D][H]{},y[H]{},intercept=-1;
    Net(mt19937& rng){
        for(int i=0;i<H;i++){
            y[i]=(int(rng()%1000)-500)*.0005f;
            for(float& w:h[i])w=(int(rng()%1000)-500)*.0008f;
        }
    }
    float score(const Example& e,float step=0){
        float z[H],logit=intercept;
        for(int i=0;i<H;i++){
            float s=u[e.a][i]+v[e.b][i];
            for(int j=0;j<F;j++)s+=e.x[j]*h[i][j];
            z[i]=tanhf(s);logit+=z[i]*y[i];
        }
        float p=1.f/(1.f+expf(-logit));
        if(step){
            float delta=step*(p-e.label);intercept-=delta;
            for(int i=0;i<H;i++){
                float g=delta*y[i]*(1-z[i]*z[i]);
                y[i]-=delta*z[i];u[e.a][i]-=.3f*g;v[e.b][i]-=.3f*g;
                for(int j=0;j<F;j++)h[i][j]-=e.x[j]*g;
            }
        }
        return p;
    }
};
void put(ostream& o,K v,int n){while(n)o.put(char(v>>(8*--n)));}
int main(int argc,char** argv){
    if(argc!=7)return 1;
    lang=stoi(argv[1]);int budget=stoi(argv[2]);
    string word,line;
    ifstream suffix(argv[4]);while(suffix>>word)suffixes.push_back(word);
    ifstream f(argv[3]),teacher(argv[5]);if(!f||!teacher)return 2;
    vector<int> stream;
    while(getline(f,line)){
        if(line.size()<4||line[0]=='v')continue;
        istringstream input(line.substr(2));
        while(input>>word){int id=lookup(word);stream.push_back(id);words[id].freq++;}
        stream.push_back(-1);
    }
    // Count-Min sketch limits peak memory. Recount shortlisted keys exactly.
    constexpr int M=1<<23;
    vector<uint8_t> lo(M),hi(M);
    auto each=[&](auto callback){
        int depth=0;
        for(int& id:stream){
            if(id<0){depth=0;continue;}
            if(depth&&words[id].text.size()<=48)
                keys(&id,depth,[&](int kind,K k){callback(k,kind,id,*(&id-1),depth);});
            depth++;
        }
    };
    each([&](K k,int,int,int,int){auto& a=lo[k%M];auto& b=hi[(k>>32)%M];if(a<255)a++;if(b<255)b++;});
    struct Entry {Row r;int last;};
    unordered_map<K,Entry> table;
    int floor=lang==1?10:lang==7?2:5;
    each([&](K k,int kind,int id,int last,int depth){
        if(min(lo[k%M],hi[(k>>32)%M])<floor)return;
        auto& entry=table[k];entry.last=last;
        auto& r=entry.r;
        r.kind=kind;r.count++;r.shorts+=depth<=4;
        for(auto& c:r.candidates)if(c.id==id){++c.n;return;}
        for(auto& c:r.candidates)if(!c.n){c={id,1};return;}
        for(auto& c:r.candidates)--c.n;
    });
    for(auto it=table.begin();it!=table.end();){
        if(it->second.r.count<floor)it=table.erase(it);
        else{for(auto& c:it->second.r.candidates)c.n=0;++it;}
    }
    each([&](K k,int,int id,int,int){
        if(min(lo[k%M],hi[(k>>32)%M])<floor)return;
        auto it=table.find(k);if(it==table.end())return;
        for(auto& c:it->second.r.candidates)if(c.id==id){++c.n;return;}
    });
    for(auto& e:table){auto& a=e.second.r.candidates;
        stable_sort(a.begin(),a.end(),[](auto& x,auto& y){return x.n>y.n;});}
    vector<Example> train;
    while(getline(teacher,line)){
        auto sep=line.find('\t');if(sep==string::npos)continue;
        istringstream l(line.substr(0,sep)),r(line.substr(sep+1));
        vector<int> context;while(l>>word)context.push_back(lookup(word));
        string top,left,right;
        if(context.size()<2||!(r>>top>>left>>right))continue;
        int target=context.back();context.pop_back();
        keys(context.data()+context.size(),context.size(),[&](int,K k){
            auto it=table.find(k);if(it==table.end())return;
            Row& row=it->second.r;
            for(int j=0;j<3;j++){
                auto& c=row.candidates[j];if(c.n<2)continue;
                auto& surface=words[c.id].text;
                auto e=features(row,c,j,context.back());e.label=float(c.id==target);
                train.push_back(e);
                if(top==surface||left==surface||right==surface)continue;
                if(c.id==target)c.win++;
                if(words[target].text==right)c.loss++;
            }
        });
    }
    if(train.empty())return 3;
    mt19937 rng(384+lang);Net model(rng);
    for(int i=0;i<4;i++){
        shuffle(train.begin(),train.end(),rng);
        for(auto& e:train)model.score(e,.016f/(1+i));
    }
    struct Result {K key;int id,quality,count,votes;float merit;};
    vector<Result> list;
    for(auto& pair:table){
        Row& r=pair.second.r;
        for(int j=0;j<3;j++){
            auto& o=r.candidates[j];
            if(o.n<2||o.loss>o.win||o.n*20<r.count)continue;
            auto example=features(r,o,j,pair.second.last);
            // Disable the final scalar feature for keys that pool different forms.
            if(r.kind==2||r.kind==3||r.kind==4)example.x[11]=0;
            float prior=(o.n+.5f)/(r.count+2.f);
            float score=.65f*model.score(example)+.35f*prior;
            float merit=score+.11f*min(4,o.win-o.loss)+.05f*log1pf(o.n)+.012f*r.kind;
            list.push_back({pair.first,o.id,clamp(int(round(255*score)),1,255),min(o.n,255),min(255,o.win-o.loss),merit});
        }
    }
    sort(list.begin(),list.end(),[](auto& a,auto& b){return a.merit!=b.merit?a.merit>b.merit:
        a.key!=b.key?a.key<b.key:a.id<b.id;});
    if(list.size()>size_t(budget))list.resize(budget);
    sort(list.begin(),list.end(),[](auto& a,auto& b){return a.key!=b.key?a.key<b.key:a.merit>b.merit;});
    ofstream out(argv[6],ios::binary);
    put(out,0x53573834,4);put(out,lang,4);put(out,list.size(),4);
    int pos=0;
    for(int i=0;i<=4096;i++){while(pos<int(list.size())&&int(list[pos].key>>52)<i)++pos;put(out,pos,4);}
    string text;unordered_map<int,int> pool;
    for(auto& item:list){
        auto [it,added]=pool.try_emplace(item.id,text.size());
        if(added){auto& s=words[item.id].text;text+=char(s.size());text+=s;}
        put(out,item.key,8);put(out,it->second,4);put(out,item.quality,1);put(out,item.count,1);put(out,item.votes,1);
    }
    out.write(text.data(),text.size());
    cout<<lang<<" samples="<<train.size()<<" candidates="<<list.size()<<" bytes="<<out.tellp()<<endl;
    return !out;
}
