// Build word-context residuals over ALL training positions. Input: source id
// followed by space-separated NFC tokens. Neither tests nor queries are read.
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
    for(unsigned char c:s) h=(h^c)*0x100000001b3ULL;
    return h^(h>>32);
}
static H extend(H h,H w) {
    h=(h^w)*0x9e3779b97f4a7c15ULL;
    return h^(h>>29);
}
struct Pair {H key; unsigned word;};
struct Vote {unsigned count=0,id=0;};
struct Row {H key; float gain; unsigned total,types; array<Vote,4> top;};
static bool better(const Vote& a,const Vote& b) {
    return a.count!=b.count?a.count>b.count:a.id<b.id;
}
int main(int argc,char** argv) {
    if(argc!=4)return 2;
    ifstream in(argv[1]);
    const unsigned limit=stoul(argv[3]);
    vector<string> words(1);
    unordered_map<string,unsigned> id;
    vector<unsigned> stream;
    string line,s;
    while(getline(in,line)) {
        istringstream row(line);
        row>>s;
        stream.push_back(0);
        while(row>>s) {
            unsigned& i=id[s];
            if(!i){i=words.size();words.push_back(s);}
            stream.push_back(i);
        }
    }
    if(stream.empty())return 3;
    vector<H> hashes;
    for(auto& w:words)hashes.push_back(token(w));
    vector<H> context(stream.size());
    vector<Pair> pairs;
    vector<Row> keep;
    // Remove redundant longer runs where every occurrence of the
    // shorter history has the same predecessor.
    vector<unsigned> previous(stream.size(),~0u);
    for(int k=1;k<=5;k++) {
        pairs.clear();
        unsigned span=0;
        for(unsigned i=0;i<stream.size();i++) {
            if(!stream[i]) {span=0;continue;}
            if(span++<unsigned(k))continue;
            context[i]=extend(context[i],hashes[stream[i-k]]);
            pairs.push_back({context[i],stream[i]});
        }
        sort(pairs.begin(),pairs.end(),[](auto& a,auto& b){
            return a.key==b.key?a.word<b.word:a.key<b.key;
        });
        unordered_map<H,unsigned> sizes;
        for(size_t i=0,j;i<pairs.size();i=j) {
            Row row{};
            row.key=pairs[i].key;
            for(j=i;j<pairs.size()&&pairs[j].key==row.key;) {
                unsigned v=pairs[j].word;
                size_t a=j++;
                while(j<pairs.size()&&pairs[j].key==row.key&&pairs[j].word==v)j++;
                row.types++;
                Vote x{static_cast<unsigned>(j-a),v};
                for(auto& y:row.top)if(better(x,y))swap(x,y);
            }
            unsigned n=row.total=j-i;
            if(n<2&&k>1)continue;
            sizes.emplace(row.key,n);
            // Count gain per encoded byte, rewarding informative, short histories.
            float top=row.top[0].count;
            row.gain=(top+.4f*row.top[1].count+.2f*row.top[2].count)*
                (.65f+.35f*top/n)*(k==1?2.45f:1.f)/(1.f+.17f*(k-1));
            keep.push_back(row);
        }
        // Scores of redundant rows are zeroed before truncation.
        unsigned begin=keep.size()-sizes.size();
        for(size_t i=0;i<stream.size();i++) {
            if(!context[i]||!previous[i])continue;
            auto p=sizes.find(context[i]);
            if(p==sizes.end()){previous[i]=0;continue;}
            if(p->second==previous[i])p->second|=1u<<31;
            previous[i]=p->second&0x7fffffff;
        }
        for(unsigned i=begin;i<keep.size();i++)
            if(sizes.at(keep[i].key)>>31)keep[i].gain=0;
        sort(keep.begin(),keep.end(),[](const auto& a,const auto& b){
            return a.gain==b.gain?a.key<b.key:a.gain>b.gain;
        });
        if(keep.size()>limit)keep.resize(limit);
    }
    ofstream out(argv[2]);
    for(auto& r:keep) {
        if(r.gain==0)break;
        out<<r.key<<" "<<r.total<<" "<<r.types;
        for(auto& v:r.top)if(v.count)out<<" "<<words[v.id]<<" "<<v.count;
        out<<"\n";
    }
    cerr<<argv[1]<<" tokens "<<stream.size()<<" rows "<<keep.size()<<endl;
}
