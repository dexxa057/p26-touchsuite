"""Offline v3.7.1 supplementary model. Requires duckdb and local snapshots, see tests/validation-v371.md."""
from collections import Counter, defaultdict
from concurrent.futures import ProcessPoolExecutor
from hashlib import sha256
import gzip, json, math, re, struct, sys, unicodedata
from pathlib import Path
import duckdb
from train_lm import ASSETS, LANGS, TOKEN, hash64

BREAK = re.compile(r'[.!?。！？\n]+')
HAN = re.compile('[一-鿿ぁ-ヿ]')


def sentences(folder, lang):
    with gzip.open(folder/'oasst.gz','rt') as f:
        for line in f:
            r = json.loads(line)
            if r.get('lang') == lang and not (r.get('deleted') or r.get('synthetic') or r.get('review_result') is False):
                yield 'chat', r['text']
    with duckdb.connect(config={'threads':1, 'memory_limit':'512MB'}) as db:
        cursor = db.execute('select text from read_parquet(?)', [str(folder/(lang+'.parquet'))])
        while rows := cursor.fetchmany(128):
            for (text,) in rows:
                yield 'wiki', text


def write_index(lang, rows):
    # Signed, sorted 64-bit contexts, parallel offsets, 8-bit log scores
    # and 16-bit dictionary IDs. No sentence strings or account metadata.
    words = sorted({w for row in rows.values() for w,_ in row})
    ids = {w:i for i,w in enumerate(words)}
    index = sorted((hash64(ctx),row) for ctx,row in rows.items())
    assert len(set(h for h,_ in index)) == len(index)
    edges = bytearray()
    strings = bytearray()
    with (ASSETS/f'next_{lang}.idx').open('wb') as f:
        def put(fmt,*v): f.write(struct.pack('>'+fmt,*v))
        put('4sIII',b'NX71',len(index),sum(map(len,rows.values())),len(words))
        for h,_ in index: put('q',h)
        for _,row in index:
            put('I',len(edges)//3)
            total = 6 + sum(v for _,v in row)
            for w,n in row:
                edges.extend(struct.pack('>BH',max(1,round(255+24*math.log2(n/total))),ids[w]))
        put('I',len(edges)//3)
        f.write(edges)
        for w in words:
            put('I',len(strings))
            strings.extend(w.encode())
        put('I',len(strings))
        f.write(strings)
    return len(edges)//3


def train(lang):
    folder = Path(sys.argv[1])
    chars = lang in ('zh','ja')
    vocab = [r.split('\t')[0].lower() for r in (ASSETS/f'dict_{lang}.tsv').read_text().splitlines()[:55000]]
    if chars: vocab = list(''.join(vocab))
    words = [''] + list(dict.fromkeys(vocab))
    ids = {w:i for i,w in enumerate(words)}
    assert len(ids)<65536
    counts = [Counter() for _ in range(3)]
    seen, totals = set(), Counter()
    held, dev = [], []
    for source,doc in sentences(folder,lang):
        for line in BREAK.split(doc):
            if not 3<=len(line)<=240 or '@' in line or 'http' in line or '`' in line: continue
            text = unicodedata.normalize("NFC",line.replace("’","'")).lower()
            tokens = (HAN if chars else TOKEN).findall(text)
            if not 3<=len(tokens)<= (60 if chars else 36): continue
            fingerprint = sha256(' '.join(tokens).encode()).digest()[:12]
            if fingerprint in seen: continue
            seen.add(fingerprint)
            if fingerprint[0] < 13:
                target = dev if fingerprint[0]<3 else held
                if len(target)<(2500 if target is dev else 10000):
                    i = 1+int.from_bytes(fingerprint[1:4],'big')%(len(tokens)-1)
                    target.append('\t'.join([tokens[i-2] if i>1 else '',tokens[i-1],tokens[i],
                                    ' '.join(tokens[max(i-8,0):i]),source])+'\n')
                continue
            weight = 5 if source=='chat' else 1
            totals[source]+=1
            a = b = hist = 0
            pairs, triples, long = counts
            for w in tokens:
                c = ids.get(w,0)
                if c and b:
                    pairs[b<<16|c]+=weight
                    if a and (b<=3500 or c<=2000):
                        triples[a<<32|b<<16|c]+=weight
                if 0<c<=500:
                    hist = (hist<<16 | c) & ((1<<144)-1)
                    if hist>=1<<48:
                        long[hist & ((1<<64)-1)] += weight
                        if hist>=1<<64: long[hist] += weight
                else: hist=0
                a,b=b,c
            if totals[source]%100000==0:
                for i, counter in enumerate(counts):
                    if len(counter)>900000:
                        counts[i]=Counter({k:v for k,v in counter.items() if v>=2})
            if totals['wiki']>=1360000: break
        if totals['wiki']>=1360000: break
    (folder/f'held_{lang}.tsv').write_text(''.join(held))
    (folder/f'dev_{lang}.tsv').write_text(''.join(dev))
    rows=defaultdict(list)
    for count,budget in zip(counts,[180000,155000,45000]):
        for key,v in count.most_common(budget*2):
            if v<2 or budget==0: break
            nxt=words[key&65535]
            ctx=[]
            while key:=key>>16: ctx.append(words[key&65535])
            row=rows[' '.join(reversed(ctx))]
            if len(row)<16:
                row.append((nxt,v))
                budget-=1
    n=write_index(lang,rows)
    print(lang,dict(totals),len(held),len(dev),n,flush=True)


if __name__=='__main__':
    with ProcessPoolExecutor(max_workers=3) as pool:
        list(pool.map(train,sys.argv[2:] or [lang for lang,_ in LANGS]))
