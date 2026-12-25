"""Attested follow-ups shared by multiple inflected forms of a stem."""
from collections import Counter,defaultdict
from pathlib import Path
import sys
from pack374 import token

MASK=(1<<64)-1
ENDINGS={
'ko':"에게서 에서는 으로는 에게는 에서 으로 하고 보다 까지 부터 에게 은 는 이 가 을 를 와 과 도 에 의 로 만",
'tr':"lardan lerden ların lerin ları leri lar ler iyorum ıyorum uyorum üyorum iyor ıyor uyor üyor daki deki tan ten dan den nın nin nun nün yı yi yu yü ın in un ün ya ye da de ta te"}
def prepare(src,lang):
    endings=ENDINGS[lang].split()
    counter=Counter()
    first={}
    shared=set()
    for line in (src/f'text_{lang}.txt').open():
        terms=line.split()[1:]
        for w,y in zip(terms,terms[1:]):
            for ending in endings:
                if len(w)>=len(ending)+(2 if lang=='ko' else 3) and w.endswith(ending):
                    stem=w[:-len(ending)]
                    if first.setdefault(stem,ending)!=ending:shared.add(stem)
                    counter[stem,y]+=1
                    break
    groups=defaultdict(Counter)
    for (stem,y),n in counter.items():
        if stem in shared:groups[stem][y]+=n
    with (src/f'stems_{lang}.txt').open('w') as stream:
        for stem,row in sorted(groups.items(),key=lambda z:-max(z[1].values())):
            if max(row.values())<2:break
            key=(token('~'+stem)*0x9e3779b97f4a7c15)&MASK
            key^=key>>29
            print(key,sum(row.values()),len(row),*(v for pair in row.most_common(3) for v in pair),file=stream)

if __name__=='__main__':
    for lang in ('ko','tr'):prepare(Path(sys.argv[1]),lang)
