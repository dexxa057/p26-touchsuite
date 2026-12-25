// Estimate continuation evidence on the training streams only. Keep the
// most informative suffixes under a storage budget. No trial files are read.
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>
#include <unordered_map>
#include <vector>
using namespace std;
using H=uint64_t;
static H token(const string& s) {
    H h=0xcbf29ce484222325ULL;
    for(unsigned char c:s)h=(h^c)*0x100000001b3ULL;
    return h^(h>>32);
}
static H extend(H h,H w) {
    h=(h^w)*0x9e3779b97f4a7c15ULL;
    return h^(h>>29);
}
struct Pair {H key; unsigned word,pos;};
struct Vote {float count=0; unsigned id=0;};
struct Row {H key;float gain,total,reference;unsigned types;array<Vote,4> top;};
static bool better(const Vote& a,const Vote& b) {
    return a.count!=b.count?a.count>b.count:a.id<b.id;
}
int main(int argc,char** argv) {
    if(argc!=4 && argc!=5)return 2;
    bool conversational=argc==5 && string(argv[4])=="--conversation";
    if(argc==5 && !conversational)return 2;
    const unsigned limit=320000;
    vector<string> words(1);
    unordered_map<string,unsigned> id;
    vector<unsigned> stream;
    vector<float> weight;
    vector<int> source;
    vector<unsigned> previousSentence;
    unsigned sentence=0;
    string line,s;
    for(int file=1;file<=2;file++){
        ifstream in(argv[file]);
        if(!in)return 3;
        while(getline(in,line)) {
            istringstream row(line);
            int kind=0;
            row>>kind;
            if(kind<1||kind>5)return 4;
            const float weights[]={0,1,.55,2.1,1,.30};
            // A sequence of near-duplicate training sentences can dominate
            // a word context. Limit its influence without dropping forms.
            sentence++;
            float w=weights[kind];
            if(conversational) {
                if(kind==5)w=.095f;
                if(kind==4)w=.60f;
                if(kind==2)w=.38f;
            }
            stream.push_back(0);
            weight.push_back(0);
            source.push_back(0);
            unsigned repeat=0;
            size_t first=stream.size();
            while(row>>s) {
                unsigned& i=id[s];
                if(!i){i=words.size();words.push_back(s);previousSentence.push_back(0);}
                if(previousSentence[i-1]+1==sentence && sentence>1)repeat++;
                previousSentence[i-1]=sentence;
                stream.push_back(i);
                weight.push_back(w);
                source.push_back(kind);
            }
            if(conversational && kind==1 && repeat>1 && repeat*2>=stream.size()-first) {
                float fraction=float(repeat)/float(stream.size()-first);
                for(size_t p=first;p<stream.size();p++)weight[p]*=1.f-.78f*fraction;
            }
        }
    }
    id.clear();
    vector<H> hashes;
    for(auto& w:words)hashes.push_back(token(w));
    vector<H> context(stream.size());
    vector<Pair> pairs;
    vector<Row> keep;
    // The lower-order posterior is available at the same stream position.
    // Replace a row only when it adds information to a shorter context.
    vector<float> previous(stream.size(),0);
    vector<unsigned> support(stream.size(),~0u);
    vector<float> global(words.size(),0);
    float mass=0;
    for(unsigned i=0;i<stream.size();i++){global[stream[i]]+=weight[i];mass+=weight[i];}
    for(unsigned i=0;i<stream.size();i++)previous[i]=global[stream[i]]/mass;
    H start=token("^");
    pairs.reserve(stream.size());
    for(unsigned k=1;k<=5;k++) {
        pairs.clear();
        unsigned span=0;
        for(unsigned i=0;i<stream.size();i++) {
            if(!stream[i]) {span=0;continue;}
            unsigned available=span++;
            if(!available||available+1<k||support[i]==1)continue;
            context[i]=extend(context[i],available==k-1?start:hashes[stream[i-k]]);
            pairs.push_back({context[i],stream[i],i});
        }
        sort(pairs.begin(),pairs.end(),[](auto& a,auto& b){
            if(a.key!=b.key)return a.key<b.key;
            return a.word!=b.word?a.word<b.word:a.pos<b.pos;
        });
        for(size_t i=0,j;i<pairs.size();i=j) {
            Row row{};
            row.key=pairs[i].key;
            for(j=i;j<pairs.size()&&pairs[j].key==row.key;) {
                unsigned v=pairs[j].word;
                float hits=0;
                do {
                    auto p=pairs[j++].pos;
                    hits+=weight[p];
                    if(source[p]==5)row.reference+=weight[p];
                } while(j<pairs.size()&&pairs[j].key==row.key&&pairs[j].word==v);
                row.total+=hits;
                row.types++;
                Vote x{hits,v};
                for(auto& y:row.top)if(better(x,y))swap(x,y);
            }
            unsigned n=j-i;
            bool redundant=(support[pairs[i].pos]==n);
            float gain=0;
            for(size_t m=i;m<j;m++) {
                unsigned p=pairs[m].pos;
                support[p]=n;
                if(redundant)continue;
                float before=previous[p],hits=0;
                for(auto& x:row.top)if(x.id==pairs[m].word)hits=x.count;
                float after=(hits+row.types*before)/(row.total+row.types);
                if(hits>0)gain+=weight[p]*min(1.f,max(0.f,(after-before)/(after+.008f)));
                previous[p]=after;
            }
            if(redundant || (n==1 && k>1))continue;
            // Do not store long rows made solely of unrelated singletons.
            float top=row.top[0].count;
            row.gain=(gain*.65f+top*.35f)*(.75f+.25f*top/row.total)*
                (k==1?1.8f:1.f)/(1.f+.08f*(k-1));
            if(conversational && k>=2 && top>=1.8f && row.reference<.1f*row.total)
                row.gain*=1.f+.24f*(k-1);
            if(row.gain>.35f)keep.push_back(row);
        }
        auto cmp=[](const Row& a,const Row& b){
            return a.gain==b.gain?a.key<b.key:a.gain>b.gain;
        };
        if(keep.size()>limit){
            nth_element(keep.begin(),keep.begin()+limit,keep.end(),cmp);
            keep.resize(limit);
        }
        if(k==5)sort(keep.begin(),keep.end(),cmp);
    }
    ofstream out(argv[3]);
    for(auto& r:keep) {
        out<<r.key<<" "<<r.total<<" "<<r.types<<" "<<r.reference;
        for(auto& v:r.top)if(v.count)out<<" "<<words[v.id]<<" "<<v.count;
        out<<"\n";
    }
    cerr<<argv[1]<<" tokens "<<stream.size()<<" rows "<<keep.size()<<endl;
    return out.good()?0:5;
}
