// Build an independent list of high-information phrase continuations.
// Input: normalized training streams from prepare374, never scored prompts.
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
struct Option {
    unsigned word,n;
    float prior;
};
struct Row {
    Key key;
    float gain;
    unsigned order,total,types;
    array<Option,4> best;
};
static bool better(const Row& a,const Row& b) {
    return a.gain==b.gain?a.key<b.key:a.gain>b.gain;
}
int main(int argc,char**argv){
    if(argc!=3)return 2;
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
        if(kind!=1 && kind!=3)continue;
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
    const unsigned limit=430000;
    vector<Key> hashes(stream.size());
    vector<unsigned> support(stream.size(),~0u);
    vector<float> prior(stream.size());
    vector<Pair> pairs;
    vector<Row> keep;
    for(unsigned i=0;i<stream.size();i++)prior[i]=float(count[stream[i]])/stream.size();
    for(unsigned k=1;k<=5;k++) {
        pairs.clear();
        unsigned span=0;
        for(unsigned i=0;i<stream.size();i++) {
            if(!stream[i]) {span=0;continue;}
            if(span++<k || support[i]==1)continue;
            hashes[i]=extend(hashes[i],words[stream[i-k]]);
            pairs.push_back({hashes[i],stream[i],i});
        }
        sort(pairs.begin(),pairs.end(),[](auto& a,auto& b){
            if(a.key!=b.key)return a.key<b.key;
            return a.word<b.word;
        });
        for(size_t i=0,j;i<pairs.size();i=j) {
            Row row{};
            row.key=pairs[i].key;
            row.order=k;
            for(j=i;j<pairs.size()&&pairs[j].key==row.key;) {
                unsigned v=pairs[j].word;
                size_t start=j;
                while(j<pairs.size()&&pairs[j].key==row.key&&pairs[j].word==v)j++;
                Option op{v,unsigned(j-start),prior[pairs[start].pos]};
                row.types++;
                for(auto& prev:row.best)
                    if(op.n>prev.n || (op.n==prev.n && op.prior>prev.prior))swap(op,prev);
            }
            const unsigned n=row.total=unsigned(j-i);
            const unsigned parent=support[pairs[i].pos];
            for(size_t a=i;a<j;) {
                unsigned v=pairs[a].word;
                size_t start=a;
                while(a<j && pairs[a].word==v)a++;
                for(size_t t=start;t<a;t++) {
                    unsigned pos=pairs[t].pos;
                    support[pos]=n;
                    prior[pos]=((a-start)+row.types*prior[pos])/(n+row.types);
                }
            }
            if(parent==n || (k==1 && n<2))continue;
            float best=0;
            for(auto& op:row.best)if(op.n){
                const float p=float(op.n)/(n+row.types);
                const float novelty=p/(p+op.prior+.01f);
                const float gain=powf(float(op.n),.65f)*novelty*(.25f+sqrtf(p));
                best=max(best,gain);
            }
            row.gain=best*(1+.14f*(k-1));
            if(n==1)row.gain*=.38f;
            if(keep.size()<limit || row.gain>=keep[limit-1].gain) {
                keep.push_back(row);
                if(keep.size()==limit)nth_element(keep.begin(),keep.end()-1,keep.end(),better);
            }
            if(keep.size()>=2*limit){
                nth_element(keep.begin(),keep.begin()+limit-1,keep.end(),better);
                keep.resize(limit);
            }
        }
        sort(keep.begin(),keep.end(),better);
        if(keep.size()>limit)keep.resize(limit);
    }
    ofstream out(argv[2]);
    for(auto& r:keep){
        out<<r.key<<" "<<r.order<<" "<<r.total<<" "<<r.types<<" "<<r.gain;
        for(auto& opt:r.best)if(opt.n)out<<" "<<names[opt.word]<<" "<<opt.n<<" "<<opt.prior;
        out<<"\n";
    }
    cerr<<argv[1]<<" tokens "<<stream.size()<<" rows "<<keep.size()<<endl;
    return out.good()?0:4;
}
