// Offline teacher for WB74. Input is prepare374's training stream.
// For every observed suffix keep its Witten-Bell posterior and its gain
// over the shorter suffix. Packing never consults evaluation contexts.
#include <algorithm>
#include <array>
#include <cstdint>
#include <cmath>
#include <fstream>
#include <iostream>
#include <sstream>
#include <unordered_map>
#include <vector>
#include <string>
using namespace std;
using Key=uint64_t;
static Key token(const string& s) {
    Key h=0xcbf29ce484222325ULL;
    for(unsigned char c:s)h=(h^c)*0x100000001b3ULL;
    return h^(h>>32);
}
static Key extend(Key h,Key w) {
    h=(h^w)*0x9e3779b97f4a7c15ULL;
    return h^(h>>29);
}
struct Pair { Key key; unsigned word,pos; };

struct Vote {
    Key key;
    unsigned word,n,hits;
    float probability,prior,escape;
    unsigned depth;
    float utility;
};
static bool better(const Vote& a,const Vote& b) {
    if(a.utility!=b.utility)return a.utility>b.utility;
    if(a.key!=b.key)return a.key<b.key;
    return a.word<b.word;
}
int main(int argc,char**argv){
    const bool outputMode=argc==4 && string(argv[3])=="--outputs";
    if(argc!=3 && !outputMode)return 2;
    ifstream input(argv[1]);
    if(!input)return 3;
    vector<string> names(1);
    vector<Key> words(1);
    vector<unsigned> stream;
    vector<unsigned> count(1);
    unordered_map<string,unsigned> id;
    string s,line;
    while(getline(input,line)) {
        istringstream seq(line);
        unsigned kind=0;
        seq>>kind;
        if(kind!=1 && kind!=3 && !(outputMode && kind>=2 && kind<=5))continue;
        stream.push_back(0);
        while(seq>>s) {
            unsigned& w=id[s];
            if(!w) {
                w=names.size();
                names.push_back(s);
                words.push_back(token(s));
                count.push_back(0);
            }
            stream.push_back(w);
            count[w]++;
        }
    }
    id.clear();
    vector<Key> hashes(stream.size());
    vector<unsigned> support(stream.size(),~0u);
    vector<float> prior(stream.size());
    vector<Pair> pairs;
    vector<Vote> keep;
    size_t tokens=0;
    for(unsigned w:stream)tokens+=w!=0;
    if(tokens==0)return 5;
    for(unsigned i=0;i<stream.size();i++)prior[i]=float(count[stream[i]])/tokens;
    constexpr size_t limit=1050000;
    unsigned long long contexts=0,transitions=0;
    for(unsigned k=1;k<=5;k++) {
        pairs.clear();
        unsigned span=0;
        for(unsigned i=0;i<stream.size();i++) {
            if(!stream[i]) {span=0;continue;}
            if(span++<k)continue;
            hashes[i]=extend(hashes[i],words[stream[i-k]]);
            pairs.push_back({hashes[i],stream[i],i});
        }
        sort(pairs.begin(),pairs.end(),[](const auto& a,const auto& b){
            if(a.key!=b.key)return a.key<b.key;
            return a.word<b.word;
        });
        for(size_t i=0,j;i<pairs.size();i=j) {
            unsigned types=1;
            for(j=i+1;j<pairs.size()&&pairs[j].key==pairs[i].key;j++)
                if(pairs[j].word!=pairs[j-1].word)types++;
            contexts++;
            transitions+=types;
            const unsigned n=unsigned(j-i),parent=support[pairs[i].pos];
            float escape=float(types)/(n+types);
            for(size_t a=i;a<j;) {
                unsigned v=pairs[a].word;
                size_t start=a;
                while(a<j && pairs[a].word==v)a++;
                unsigned hits=unsigned(a-start);
                float p=prior[pairs[start].pos];
                float posterior=(hits+types*p)/(n+types);
                for(size_t t=start;t<a;t++) {
                    unsigned pos=pairs[t].pos;
                    support[pos]=n;
                    prior[pos]=posterior;
                }
                // A repetition with the same support cannot add a follower.
                // Keep its probability in the recursion for longer contexts.
                if(parent==n || count[v]<2 || posterior<.006f || hits*1000u<uint64_t(n)*3)continue;
                float relative=posterior/(.012f+p+posterior);
                float relevance=min(1.f,powf(count[v]/40.f,.36f));
                float quality=(.4f+relative)*(.34f+sqrtf(posterior))*(.5f+.5f*relevance);
                float utility=powf(float(hits),.68f)*quality*(1+.11f*(k-1));
                if(k==1)utility*=.62f;
                if(hits==1) {
                    if(k==1 || count[v]<5)continue;
                    utility*=.55f*(.36f+min(.64f,sqrtf(p)*4));
                }
                // Additional evidence for the neural generator. Emphasize
                // information not already present in the shorter suffix.
                // The original WB74 path and its selection remain intact.
                if(outputMode) {
                    if(posterior<.018f || posterior<=p*1.12f)continue;
                    float surprise=logf((.01f+posterior)/(.01f+p));
                    utility=surprise*sqrtf(float(hits)*posterior)*(1+.20f*(k-1));
                    if(hits==1)utility*=.34f;
                }
                if(keep.size()>=limit && utility<keep[limit-1].utility)continue;
                keep.push_back({pairs[i].key,v,n,hits,posterior,p,escape,k,utility});
                if(keep.size()==limit || keep.size()==2*limit) {
                    nth_element(keep.begin(),keep.begin()+limit-1,keep.end(),better);
                    keep.resize(limit);
                }
            }
        }
        sort(keep.begin(),keep.end(),better);
        if(keep.size()>limit)keep.resize(limit);
    }
    ofstream out(argv[2],ios::binary);
    static_assert(sizeof(Vote)==40);
    for(const Vote& row:keep)out.write(reinterpret_cast<const char*>(&row),sizeof(row));
    ofstream vocab(string(argv[2])+".vocab");
    for(size_t v=1;v<names.size();v++)vocab<<names[v]<<" "<<count[v]<<"\n";
    cerr<<argv[1]<<" tokens "<<tokens<<" contexts "<<contexts<<" transitions "<<transitions
        <<" retained "<<keep.size()<<endl;
    return out.good() && vocab.good()?0:4;
}
