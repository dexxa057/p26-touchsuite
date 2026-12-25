"""Bounded conversation backoff for WD73. Run on a separate training machine."""
from collections import Counter, defaultdict
from concurrent.futures import ProcessPoolExecutor
from hashlib import sha256
from pathlib import Path
import bz2, gzip, json, math, re, struct, sys, unicodedata
from train_lm import ASSETS, LANGS, TOKEN
from pack_context import HAN, BREAK, key

# Group inflections when the exact surface context is sparse. These are
# retrieval hints only. Candidates always come from attested utterances.
ENDINGS=[
    "aient ions ment aux ées és ent ez er é s",
    "n't 're 've 'll 's ing ies ed ly s",
    "iyorum ıyorum uyorum üyorum iyor ıyor uyor üyor ler lar den dan de da ye ya mi mı mu mü",
    "ungen ung chen lich en st er es em e",
    "ando iendo mente ado ada os as ar ir er",
    "ando endo mente ato ata are ere ire di lo la",
    "",
    "습니다 습니까 에서 으로 하고 지만 에게 은 는 이 가 을 를 와 과 도 에 의 로 요 다",
    ""
]
def form(l,w):
    if l in (6,8):return ''
    for s in ENDINGS[l].split():
        if len(w)>len(s)+(0 if l==7 else 1) and w.endswith(s):return s
    return ''

def partition(src):
    # Reject all messages already present in OASST1 and split by tree id.
    with gzip.open(src/'oasst.gz','rt') as f:
        ids={json.loads(row)['message_id'] for row in f}
    streams={l:(src/f'chat_{l}.txt').open('w') for l,c in LANGS}
    with gzip.open(src/'oasst2.gz','rt') as f:
        for line in f:
            r=json.loads(line)
            if r.get('lang') not in streams or r['message_id'] in ids or r.get('deleted') or r.get('synthetic') or r.get('review_result') is False:continue
            block=sha256(r['message_tree_id'].encode()).digest()[0]
            for part in BREAK.split(r['text']):
                if 3<=len(part)<=180 and all(c not in part for c in ('@','http','`','\t')):
                    print(block,part.replace(chr(13),' '),file=streams[r['lang']],sep='\t')
    for f in streams.values():f.close()

def build(pair):
    l,code=pair
    src=Path(sys.argv[1])
    lang=[k for k,_ in LANGS].index(l)
    chars=lang in (6,8)
    def utterances():
        with bz2.open(src/f'{code}.tsv.bz2','rt') as f:
            for line in f:
                p=line.rstrip('\n').split('\t')
                if len(p)==6 and p[3] not in ('',r'\N') and len(p[2])<=180:yield 1,p[2]
        with (src/f'chat_{l}.txt').open(newline=chr(10)) as f:
            for line in f:
                block,text=line.rstrip('\n').split('\t',1)
                yield (2 if int(block)>=32 else 0),text
        with next((src/'1.1/data').glob(l+'-*.jsonl')).open() as f:
            for line in f:
                item=json.loads(line)
                if item['partition']=='train':yield 3,item['utt']
    counts=[Counter() for _ in range(5)]
    words=['']
    ids={}
    tags=[0]
    def ident(w):
        if w not in ids:
            ids[w]=len(words)
            words.append(w)
            tags.append(form(lang,w))
        return ids[w]
    seen=set()
    stats=Counter()
    held=[]
    for part,line in utterances():
        t=(HAN if chars else TOKEN).findall(unicodedata.normalize("NFC",line.replace("’","'")).lower())
        if not 3<=len(t)<=22:continue
        h=sha256(' '.join(t).encode()).digest()[:12]
        if h in seen:continue
        seen.add(h)
        if part==0 and 3<=h[0]<13:
            i=1+int.from_bytes(h[1:4],'big')%(len(t)-1)
            held.append('\t'.join([t[i-2] if i>1 else '', t[i-1], t[i],' '.join(t[max(0,i-5):i])]))
        if part==0 or h[0]<13:continue
        if stats[part]>=1250000:continue
        stats[part]+=1
        seq=[ident(w) for w in t]
        # Single word, pair, morphology, sentence onset, longer history.
        for i in range(1,len(seq)):
            b,w=seq[i-1],seq[i]
            if len(words[w])>19:continue
            counts[0][(b,w)]+=1
            if tags[b]:counts[2][(tags[b],w)]+=1
            if i==1:counts[3][(b,w)]+=1
            if i>=2 and max(b,seq[i-2])<6000:counts[1][(seq[i-2],b,w)]+=1
            if i>=3 and not chars and max(seq[i-3:i])<700:counts[4][tuple(seq[i-3:i+1])]+=1
        if len(seen)%90000==0:
            # Drop singletons from the long-context sketches to bound RAM.
            for k in (1,4):
                if len(counts[k])>240000:
                    counts[k]=Counter({x:n for x,n in counts[k].items() if n>1})
    (src/f'chat_test_{l}.tsv').write_text(''.join(line+'\n' for line in held))
    del seen
    def encode(budget):
        rows={}
        for k,capacity in enumerate((.33,.33,.06,.12,.16)):
            if chars:capacity=(.40,.43,0,.17,0)[k]
            if lang==7:capacity=(.57,.18,.10,.10,.05)[k]
            per=defaultdict(list)
            for ctx,freq in counts[k].most_common(int(capacity*budget*3)):
                if freq<2:break
                name=' '.join(words[j] for j in ctx[:-1]) if k!=2 else ctx[0]
                row=per[name]
                if len(row)<(12 if k==0 else 8):row.append((words[ctx[-1]],freq))
            for name,row in list(per.items())[:int(capacity*budget)]:
                total=sum(n for _,n in row)
                # Retain more alternatives for frequent ambiguous contexts.
                n=min(len(row),max(2,min(12,math.ceil(math.log2(total)))))
                rows[key('wtmsl'[k]+name)]=[(w,max(1,round(255+24*math.log2(v/(total+5))))) for w,v in row[:n]]
        vocab=sorted({w for row in rows.values() for w,_ in row})
        assert len(vocab)<65536
        order={w:i for i,w in enumerate(vocab)}
        index=bytearray()
        edges=bytearray()
        blob=bytearray()
        offsets=bytearray()
        for h,row in sorted(rows.items()):
            assert len(edges)//3<65536
            index+=struct.pack('>QHB',h,len(edges)//3,len(row))
            for w,f in row:edges+=struct.pack('>HB',order[w],f)
        for w in vocab:
            offsets+=len(blob).to_bytes(3,'big')
            blob+=w.encode()
        offsets+=len(blob).to_bytes(3,'big')
        return struct.pack('>4sIII',b'DG73',len(rows),len(edges)//3,len(vocab))+index+edges+offsets+blob,len(rows),len(edges)//3
    budget=9100
    limit=[214000,220000,230000,200000,202000,206000,194000,225000,191000][lang]
    while True:
        data,n,e=encode(budget)
        if len(data)<=limit:break
        budget=int(budget*min(.93,limit/len(data)*.94))
    (ASSETS/f'dialog_{l}.idx').write_bytes(data)
    print(l,stats,'contexts',n,'edges',e,'bytes',len(data),'held',len(held),flush=True)

if __name__=='__main__':
    partition(Path(sys.argv[1]))
    with ProcessPoolExecutor(2) as pool:list(pool.map(build,LANGS))
