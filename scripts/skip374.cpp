// Offline sparse conditional expert. Estimate literal and gapped histories
// separately. A gap always matches exactly one preceding token, never the
// answer. Only normalized training streams are read. No evaluation keys.
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>
#include <unordered_map>
#include <vector>
using namespace std;

using Key = uint64_t;
static Key token(const string& s) {
    Key h = 0xcbf29ce484222325ULL;
    for (unsigned char c : s) h = (h ^ c) * 0x100000001b3ULL;
    return h ^ (h >> 32);
}
static Key extend(Key h, Key w) {
    h = (h ^ w) * 0x9e3779b97f4a7c15ULL;
    return h ^ (h >> 29);
}
struct Pair { Key key; unsigned word, pos; };
struct Edge {
    Key key;
    unsigned word, hits, total, layout;
    float p, prior, gain, utility;
};
static bool better(const Edge& a, const Edge& b) {
    if (a.utility != b.utility) return a.utility > b.utility;
    if (a.key != b.key) return a.key < b.key;
    return a.word < b.word;
}
int main(int argc, char** argv) {
    if (argc != 3) return 2;
    ifstream input(argv[1]);
    if (!input) return 3;
    vector<string> names(1);
    vector<Key> words(1);
    vector<unsigned> stream, count(1);
    unordered_map<string,unsigned> id;
    string s,line;
    while (getline(input,line)) {
        istringstream seq(line);
        unsigned kind = 0;
        seq >> kind;
        if (kind < 1 || kind > 5) return 4;
        stream.push_back(0);
        while (seq >> s) {
            unsigned& w = id[s];
            if (!w) {
                w = names.size();
                names.push_back(s);
                words.push_back(token(s));
                count.push_back(0);
            }
            stream.push_back(w);
            count[w]++;
        }
    }
    id.clear();
    const unsigned tokens = stream.size() - std::count(stream.begin(),stream.end(),0u);
    if (!tokens) return 5;
    vector<Key> hashes(stream.size());
    vector<unsigned> supports(stream.size(),~0u);
    vector<float> prior(stream.size()), unigram(names.size());
    vector<Pair> pairs;
    vector<Edge> keep;
    for (unsigned w=1;w<names.size();w++) unigram[w] = float(count[w])/tokens;
    for (unsigned i=0;i<stream.size();i++) prior[i] = unigram[stream[i]];
    ofstream out(argv[2], ios::binary);
    static_assert(sizeof(Edge) == 40);
    size_t contexts=0;
    for (unsigned group : {0,1}) {
        // Layout low bits give span, high bits the skipped distance from y.
        // 19 = a _ c -> y, 20 = a b _ d -> y, 28 = a _ c d -> y.
        const vector<unsigned> layouts = group ? vector<unsigned>{19,20,28,11} :
                                                  vector<unsigned>{1,2,3,4,5};
        const size_t limit = group ? 400000 : 1150000;
        keep.clear();
        for (unsigned layout : layouts) {
            unsigned k=layout%8, skip=layout/8;
            pairs.clear();
            unsigned span=0;
            for (unsigned i=0;i<stream.size();i++) {
                if (!stream[i]) {span=0; continue;}
                if (span++ < k) continue;
                Key key=0;
                if (!skip) {
                    key=hashes[i]=extend(hashes[i],words[stream[i-k]]);
                } else {
                    for (unsigned j=1;j<=k;j++)
                        key=extend(key, j==skip ? token("*") : words[stream[i-j]]);
                }
                pairs.push_back({key,stream[i],i});
            }
            sort(pairs.begin(),pairs.end(),[](const auto& a,const auto& b){
                if (a.key != b.key) return a.key < b.key;
                return a.word < b.word;
            });
            for (size_t i=0,j;i<pairs.size();i=j) {
                unsigned types=1;
                for (j=i+1;j<pairs.size() && pairs[j].key==pairs[i].key;j++)
                    types+=pairs[j].word!=pairs[j-1].word;
                contexts++;
                const unsigned n=j-i, parent=supports[pairs[i].pos];
                if (skip && (n<3 || n==types)) continue;
                for (size_t a=i;a<j;) {
                    const unsigned v=pairs[a].word;
                    const size_t start=a;
                    while (a<j && pairs[a].word==v) a++;
                    unsigned hits=a-start;
                    float p=skip ? unigram[v] : prior[pairs[start].pos];
                    float posterior=(hits+types*p)/(n+types);
                    if (!skip) {
                        for (size_t t=start;t<a;t++) {
                            unsigned pos=pairs[t].pos;
                            supports[pos]=n;
                            prior[pos]=posterior;
                        }
                        if (parent==n || (hits==1 && (k<2 || count[v]<8))) continue;
                    } else if (hits<2 || (skip==1 && hits<3)) continue;
                    if (count[v]<2 || hits*1000ull < 3ull*n || posterior<.008f) continue;
                    // Expected utility discounts weak contexts and values
                    // already explained by a shorter suffix. For a gap also
                    // discount followers well explained by the last word.
                    const float gain=(posterior-p)/(.025f+posterior);
                    if (gain<.08f) continue;
                    float utility=powf(float(hits),.67f)*(.3f+sqrtf(posterior))*
                                (.15f+gain)*min(1.f,powf(count[v]/30.f,.3f));
                    if (hits==1) utility*=.55f*(.25f+min(.75f,sqrtf(p)*4));
                    if (k==1 || skip==1) utility*=.45f;
                    if (skip) {
                        double predicted=0;
                        for (size_t t=start;t<a;t++) predicted+=prior[pairs[t].pos];
                        utility*=1.f-float(predicted/hits);
                    }
                    if (keep.size()>=limit && utility<keep[limit-1].utility) continue;
                    keep.push_back({pairs[i].key,v,hits,n,layout,posterior,p,gain,utility});
                    if (keep.size()==limit || keep.size()==2*limit) {
                        nth_element(keep.begin(),keep.begin()+limit-1,keep.end(),better);
                        keep.resize(limit);
                    }
                }
            }
            sort(keep.begin(),keep.end(),better);
            if (keep.size()>limit) keep.resize(limit);
        }
        for (const Edge& row : keep) out.write(reinterpret_cast<const char*>(&row),sizeof(row));
    }
    ofstream vocab(string(argv[2])+".vocab");
    for (unsigned v=1;v<names.size();v++) vocab<<names[v]<<"\n";
    cerr<<argv[1]<<" tokens "<<tokens<<" contexts "<<contexts<<endl;
    return out.good() && vocab.good() ? 0 : 6;
}
