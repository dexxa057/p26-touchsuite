// Distil the reliability of morphosyntactic and long-range continuations into
// a byte per context. The phone never loads the teacher or the text corpus.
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
constexpr Key P=1099511628211ULL, SEED=14695981039346656037ULL;
Key token(const string& s){
    Key k=SEED;
    for(unsigned char c:s)k=(k^c)*P;
    return k;
}
// Put the context family in its own three bits. Keep word endings apart
// from the first word's low bits, particularly for single kana.
Key context(int type,Key a,Key b){
    Key word=(a<<21)|(a>>43);
    return (Key(type)<<61)|(((word*P)^b)&((Key(1)<<61)-1));
}
struct Word { string text; Key id,stem,ending; int count=0; };
struct Event {Key key; int next; unsigned char fold;};
struct Row {Key key; int first,hits,second,total,dialog,type; double priority; unsigned char confidence;};
struct Sample {array<double,10> input; double target;};
vector<Word> words;
vector<Row> rows;
vector<Sample> samples;
array<double,10> features(const Row& r){
    double p=double(r.hits)/r.total;
    return {p,double(r.second)/r.total,log1p(r.total)/10,log1p(r.hits)/10,
            log1p(words[r.first].count)/14,double(r.dialog)/r.hits,
            r.type==1?1.:0.,r.type==2?1.:0.,r.type>=4?1.:0.,p*r.hits/(r.hits+3.)};
}
// Three independent small networks learn P(next word | context evidence)
// from the unseen sentence fold. Different initial weights and visit orders.
struct Net {
    double w[16][11],v[17]{};
    explicit Net(int seed){
        for(int i=0;i<16;i++){
            for(int j=0;j<=10;j++)w[i][j]=.29*sin(7*i+11*j+seed);
            v[i]=.22*cos(i+seed);
        }
    }
    double apply(const array<double,10>& x,double step=0,double target=0){
        double h[16],z=v[16];
        for(int i=0;i<16;i++){
            double a=w[i][10];
            for(int j=0;j<10;j++)a+=w[i][j]*x[j];
            h[i]=tanh(a); z+=v[i]*h[i];
        }
        double p=1/(1+exp(-z));
        if(step){
            double d=step*(target-p);
            v[16]+=d;
            for(int i=0;i<16;i++){
                double g=d*v[i]*(1-h[i]*h[i]);
                for(int j=0;j<10;j++)w[i][j]+=g*x[j];
                w[i][10]+=g; v[i]+=d*h[i];
            }
        }
        return p;
    }
};
void collect(vector<Event>& events,int type){
    sort(events.begin(),events.end(),[](auto a,auto b){
        return a.key==b.key?a.next<b.next:a.key<b.key;
    });
    for(size_t i=0;i<events.size();){
        Row row{events[i].key,0,0,0,0,0,type,0,0};
        int valid=0,correct=0;
        do {
            int id=events[i].next, t=0,d=0,h=0;
            do {
                auto src=events[i++].fold;
                if(src=='v')h++;else {t++; if(src!='1')d++;}
            }while(i<events.size()&&events[i].key==row.key&&events[i].next==id);
            valid+=h; row.total+=t;
            if(t>row.hits){
                row.second=row.hits; row.hits=t; row.first=id; row.dialog=d; correct=h;
            }else row.second=max(row.second,t);
        }while(i<events.size()&&events[i].key==row.key);
        if(row.hits<2 || words[row.first].text.size()>60)continue;
        if(valid)samples.push_back({features(row),double(correct)/valid});
        if(row.hits>row.second && row.hits*8>=row.total)rows.push_back(row);
    }
}
void be(ostream& o,Key k,int bytes=4){for(int i=bytes-1;i>=0;i--)o.put(char(k>>(8*i)));}
int main(int argc,char** argv){
    if(argc!=5)return 2;
    int lang=stoi(argv[1]);size_t limit=stoul(argv[2]);
    vector<string> endings;
    istringstream parts(argv[3]);
    for(string s;parts>>s;)endings.push_back(s);
    vector<int> stream;
    unordered_map<string,int> vocab;
    words.push_back({"",0,0,0});
    for(string line;getline(cin,line);){
        stream.push_back(-int(line[0]));
        istringstream fields(line.substr(2));
        for(string s;fields>>s;){
            auto item=vocab.emplace(s,int(words.size()));
            if(item.second){
                Word w{s,token(s),0,0};
                for(auto& suffix:endings){
                    if(s.size()>suffix.size()+1 && !s.compare(s.size()-suffix.size(),suffix.size(),suffix)){
                        w.stem=token(s.substr(0,s.size()-suffix.size())); w.ending=token(suffix); break;
                    }
                }
                // Long German compounds can share a final element.
                if(lang==3 && !w.ending && s.size()>=9){
                    size_t k=s.size()-5;
                    while(k>0 && (s[k]&192)==128)k--;
                    w.ending=token(s.substr(k));
                }
                words.push_back(w);
            }
            int id=item.first->second;
            stream.push_back(id);
            if(line[0]!='v')words[id].count++;
        }
    }
    vector<Event> events;
    events.reserve(stream.size());
    for(int type=1;type<=7;type++){
        if(endings.empty()&&type<=2)continue;
        events.clear();
        unsigned char fold=0;
        size_t start=0;
        for(size_t i=0;i<stream.size();i++){
            if(stream[i]<0){fold=-stream[i]; start=i+1;continue;}
            size_t depth=i-start;
            if(depth<2)continue;
            const auto& last=words[stream[i-1]];
            Key prev=words[stream[i-2]].id;
            Key a=prev,b=last.id;
            if(type==1){if(!last.ending)continue;b=last.ending;}
            if(type==2){if(!last.stem)continue;b=last.stem;}
            if(type==3){if(depth<3)continue;a=words[stream[i-3]].id;}
            if(type==4){if(depth<4)continue;a=words[stream[i-4]].id;}
            if(type==5){if(depth<5)continue;a=words[stream[max(start,i-size_t(5))]].id;}
            if(type==6){if(depth<6)continue;a=words[stream[depth>8?i-8:start]].id;}
            if(type==7){if(depth<3)continue;a=(words[stream[i-3]].id*P)^prev; b=0;}
            events.push_back({context(type,a,b),stream[i],fold});
        }
        collect(events,type);
    }
    if(samples.empty()||rows.empty())return 3;
    Net teacher[]={Net(1),Net(4),Net(9)};
    int epoch=max(2,min(22,120000/int(samples.size())));
    for(int j=0;j<3;j++)for(int e=0;e<epoch;e++)for(size_t i=0;i<samples.size();i++){
        auto& sample=samples[(i+samples.size()/3*j+e*77)%samples.size()];
        teacher[j].apply(sample.input,.026/(1+e*.55),sample.target);
    }
    for(auto& r:rows){
        double p=0;
        for(auto& net:teacher)p+=net.apply(features(r))/3;
        r.confidence=static_cast<unsigned char>(round(p*255));
        r.priority=p*sqrt(log1p(r.hits))*(1+.25*r.dialog/r.hits)*(r.type<=2?1.18:1.);
    }
    sort(rows.begin(),rows.end(),[](auto& a,auto& b){
        return a.priority!=b.priority?a.priority>b.priority:a.key<b.key;
    });
    if(rows.size()>limit)rows.resize(limit);
    sort(rows.begin(),rows.end(),[](auto& a,auto& b){return a.key<b.key;});
    for(size_t i=1;i<rows.size();i++)if(rows[i-1].key==rows[i].key)
        throw runtime_error("ambiguous table row");
    unordered_map<int,int> offsets;
    string pool;
    ofstream output(argv[4],ios::binary);
    output<<"BR81"; be(output,lang); be(output,rows.size()); be(output,string(argv[3]).size());
    output<<argv[3];
    for(auto& r:rows){
        const auto& text=words[r.first].text;
        if(!offsets.count(r.first)){
            offsets[r.first]=pool.size(); pool+=char(text.size());pool+=text;
        }
        if(pool.size()>0xffffff)return 4;
        be(output,r.key,8);be(output,offsets[r.first],3); output.put(char(r.confidence));
        be(output,min(r.hits,65535),2);
    }
    output<<pool;
    output.close();
    if(!output)return 5;
    cout<<lang<<" samples="<<samples.size()<<" rows="<<rows.size()<<" pool="<<pool.size()<<endl;
}
