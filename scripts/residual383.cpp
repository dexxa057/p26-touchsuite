// Distil the value of an additional candidate, conditional on the existing
// three predictions. Only the training stream and frozen teacher are inputs.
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
constexpr K SEED=14695981039346656037ull,P=1099511628211ull;
K token(const string& w){K h=SEED;for(unsigned char c:w)h=(h^c)*P;return h;}
K key(int type,K a,K b){return (((SEED^type)*P^a)*P^b)*P;}
using Tokens=vector<string>;
Tokens split(const string& s){istringstream f(s);string w;Tokens v;while(f>>w)v.push_back(w);return v;}
vector<string> endings;
int lang;
template<class Fn> void contexts(const Tokens& w,Fn visit) {
    vector<K> t;for(auto& part:w)t.push_back(token(part));
    for(int i=1;i<int(t.size());i++) {
        if(w[i].size()>48)continue;
        K last=t[i-1];
        auto send=[&](int k,K x,K y){visit(i,key(k,x,y),k,t[i]);};
        if(i==1){send(0,0,last);continue;}
        K pair=(t[i-2]^last)*P;
        send(1,t[i-2],last);
        if(i>=3){
            send(2,t[i-3],pair);
            send(3,t[i-3],last);
            K topic=t[max(0,i-8)];
            if(i>=4){send(4,topic,last);send(5,topic,pair);send(6,t[i-4],pair);}
            if(i>=5)send(7,t[i-5],last);
        }
        const string& b=w[i-1];
        for(auto& tail:endings)if(b.size()>tail.size() && b.compare(b.size()-tail.size(),tail.size(),tail)==0){
            string base=b.substr(0,b.size()-tail.size());
            if(base.size()<2)continue;
            send(8,t[i-2],token(base));send(9,t[i-2],token(tail));
            break;
        }
        // German compound heads and inflected forms. Never fabricate a surface.
        if(lang==3 && b.size()>=8){
            size_t j=b.size()-5;
            while(j && (b[j]&192)==128)--j;
            send(10,t[i-2],token(b.substr(j)));
        }
    }
}
struct Hit {K form=0;int balance=0,count=0,won=0,lost=0,trials=0,first=0;};
struct Row {int n=0,kind=0,shorts=0,commands=0; Hit c[2];};
struct Sample {vector<K> keys; K answer,top,side,third;};
constexpr int F=15,H=24;
using Features=array<float,F>;
Features features(const Row& r,const Hit& c,int rank) {
    float p=(c.count+.5f)/(r.n+2.f);
    return {p,p*p,log1pf(c.count)/10.f,log1pf(r.n)/10.f,float(r.shorts)/r.n,
        float(r.commands)/r.n,float(rank),float(r.kind==0),float(r.kind==1||r.kind==2),
        float(r.kind==4||r.kind==5),float(r.kind>=8),float(lang==7||lang==2),
        float(lang==6||lang==8),float(r.kind==3||r.kind==7),float(c.count>=6)};
}
struct Net {
    float a[H][F+1],b[H+1]{};
    explicit Net(mt19937& random){
        for(int i=0;i<H;i++){
            for(float& w:a[i])w=(int(random()%1001)-500)*.0007f;
            b[i]=(int(random()%1001)-500)*.0005f;
        }
    }
    float score(const Features& x,float y=0,float rate=0){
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
struct Example {Features x;float y;};
struct Item { K k; string word; int q,n,e;float merit; };
void put(ostream& o,K v,int n){while(n)o.put(char(v>>(8*--n)));}
int main(int argc,char** argv){
    if(argc!=7)return 1;
    lang=stoi(argv[1]);int budget=stoi(argv[2]);
    string line,tail;
    ifstream suffix(argv[4]);while(suffix>>tail)endings.push_back(tail);
    unordered_map<K,Row> index;
    vector<Sample> samples;
    ifstream teacher(argv[5]);if(!teacher)return 2;
    while(getline(teacher,line)){
        size_t pos=line.find('\t'); if(pos==string::npos)return 3;
        auto w=split(line.substr(0,pos)), prior=split(line.substr(pos+1));
        if(w.size()<2||prior.size()!=3)continue;
        Sample sample{{},token(w.back()),token(prior[0]),token(prior[1]),token(prior[2])};
        contexts(w,[&](int i,K k,int kind,K){
            if(i!=int(w.size())-1)return;
            index[k].kind=kind;sample.keys.push_back(k);
        });
        samples.push_back(std::move(sample));
    }
    unordered_map<K,string> forms;
    long long transitions=0,spans=0;
    // Register the command and Korean conversation keys before counting.
    // Creating them partway through pass zero would undercount the
    // denominator when a general conversation appeared earlier in the file.
    {
        ifstream input(argv[3]);if(!input)return 4;
        while(getline(input,line)){
            if(line.size()<4 || (line[0]!='3' && !(lang==7 && line[0]=='5')))continue;
            auto w=split(line.substr(2));
            contexts(w,[&](int,K k,int kind,K){if(kind>=1)index[k].kind=kind;});
        }
    }
    for(int pass=0;pass<2;pass++){
        ifstream input(argv[3]);if(!input)return 4;
        while(getline(input,line)){
            if(line.size()<4||line[0]=='v')continue;
            auto w=split(line.substr(2));
            if(!pass && w.size()>1)transitions+=w.size()-1;
            contexts(w,[&](int i,K k,int,K word) {
                if(!pass)spans++;
                auto at=index.find(k);
                if(at==index.end())return;
                Row& r=at->second;
                if(pass){
                    for(auto& a:r.c)if(a.form==word) {
                        if(++a.count==1)forms.emplace(word,w[i]);
                        break;
                    }
                    return;
                }
                r.n++;r.shorts+=w.size()<=8||line[0]=='4';r.commands+=line[0]=='3';
                for(auto& a:r.c)if(a.form==word){++a.balance;return;}
                for(auto& a:r.c)if(!a.balance){a.form=word;a.balance=1;return;}
                for(auto& a:r.c)--a.balance;
            });
        }
        if(!pass)for(auto i=index.begin();i!=index.end();){
            if(i->second.n<2)i=index.erase(i);else ++i;
        }
    }
    for(auto& kv:index)if(kv.second.c[1].count>kv.second.c[0].count)swap(kv.second.c[1],kv.second.c[0]);
    vector<Example> train;
    for(auto& s:samples)for(auto k:s.keys){
        auto it=index.find(k);if(it==index.end())continue;
        Row& r=it->second;
        for(int i=0;i<2;++i){
            auto& c=r.c[i];if(c.count<2)continue;
            if(c.form==s.top||c.form==s.side||c.form==s.third)continue;
            ++c.trials;c.won+=s.answer==c.form;c.lost+=s.answer==s.third;c.first+=s.answer==s.top;
            train.push_back({features(r,c,i),float(s.answer==c.form)});
        }
    }
    if(train.empty())return 5;
    mt19937 rng(383+lang);Net net(rng);
    for(int e=0;e<10;e++){
        shuffle(train.begin(),train.end(),rng);
        for(auto& x:train)net.score(x.x,x.y,.018f/(1+e*.5f));
    }
    vector<Item> items;
    for(auto& kv:index){
        Row& r=kv.second;
        for(int j=0;j<2;j++){
            auto& c=r.c[j];
            if(c.count>r.n)return 8;
            if(c.count<2 || c.lost>c.won || float(c.count)/r.n<.05f)continue;
            // Shrink the estimated gain toward the empirical continuation
            // probability when too few residual examples were available.
            float neural=net.score(features(r,c,j));
            float reliability=train.size()/(train.size()+9000.f);
            float prior=reliability*neural+(1-reliability)*(c.count+.5f)/(r.n+2.f);
            float p=(c.won+5.f*prior)/(c.trials+5.f);
            p=min(p,(c.count+.5f)/(r.n+1.f));
            if(!(p>=0 && p<=1))return 9;
            int e=min(15,c.won-c.lost);
            if(p<.08f || (!e && c.count<3))continue;
            float merit=p+.035f*log1pf(c.count)+.12f*min(3,e)+.06f*(r.kind>=2);
            items.push_back({kv.first,forms.at(c.form),int(round(255*p)),min(255,c.count),e,merit});
        }
    }
    sort(items.begin(),items.end(),[](auto& a,auto& b){
        if(a.merit!=b.merit)return a.merit>b.merit;
        return a.k!=b.k?a.k<b.k:a.word<b.word;
    });
    if(items.size()>size_t(budget))items.resize(budget);
    sort(items.begin(),items.end(),[](auto& a,auto& b){return a.k!=b.k?a.k<b.k:a.merit>b.merit;});
    ofstream out(argv[6],ios::binary);
    put(out,0x52533833,4);put(out,lang,4);put(out,items.size(),4);
    unordered_map<string,int> offsets;
    string blob;
    int validated=0;
    for(auto& x:items){
        if(!offsets.count(x.word)){offsets[x.word]=int(blob.size());blob+=char(x.word.size());blob+=x.word;}
        if(blob.size()>=1048576)return 6;
        put(out,x.k,8);put(out,x.q,1);put(out,x.n,1);put(out,(x.e<<20)|offsets[x.word],3);
        validated+=x.e>0;
    }
    out<<blob;
    if(!out)return 7;
    cout<<lang<<" positions="<<transitions<<" views="<<spans<<" labels="<<train.size()
        <<" budget="<<items.size()<<" validated="<<validated<<" bytes="<<out.tellp()<<endl;
}
