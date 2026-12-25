"""Generate the v3.7.2 unified mmap tables. Inputs and exclusions in tests/models-v372.md."""
import bz2, gzip, json, math, re, struct, sys, unicodedata
from collections import Counter, defaultdict
from hashlib import sha256
from pathlib import Path
from train_lm import ASSETS, LANGS, TOKEN, fit, hash64, save

HAN = re.compile('[一-鿿ぁ-ヿ]')
BREAK = re.compile(r'[.!?。！？\n]+')
MASK = (1 << 64) - 1
def key(s):
    return hash64(s) & MASK

def read_supplement(lang):
    b = (ASSETS/f'next_{lang}.idx').read_bytes()
    magic,n,p,w = struct.unpack_from('>4sIII', b)
    assert magic == b'NX71'
    def array(fmt,count,pos):
        return struct.unpack_from('>'+str(count)+fmt,b,pos)
    hashes = array('Q',n,16)
    off = array('I',n+1,16+8*n)
    edges = 20+12*n
    strings = array('I',w+1,edges+3*p)
    pool = b[edges+3*p+4*(w+1):]
    words = [pool[x:y].decode() for x,y in zip(strings,strings[1:])]
    for i,h in enumerate(hashes):
        yield h,[(words[j],v) for v,j in struct.iter_unpack('>BH',b[edges+3*off[i]:edges+3*off[i+1]])]

def segment(text, vocab):
    i = 0
    while i < len(text):
        end = min(i+7,len(text))
        while end>i+1 and text[i:end] not in vocab:
            end -= 1
        yield text[i:end]
        i = end

def dialogue(src,lang):
    file = next((src/'1.1/data').glob(lang+'-*.jsonl'))
    with file.open() as f:
        for line in f:
            r = json.loads(line)
            yield r['partition'],r['utt']
    with gzip.open(src/'oasst.gz','rt') as f:
        for line in f:
            r = json.loads(line)
            if r.get('lang')==lang and not (r.get('deleted') or r.get('synthetic') or r.get('review_result') is False):
                for sentence in BREAK.split(r['text']):
                    yield 'chat',sentence

def extra(src,lang):
    counts=Counter()
    seen=set()
    stats=Counter()
    cjk=lang in ('ja','zh')
    vocab={r.split('\t')[0] for r in (ASSETS/f'dict_{lang}.tsv').read_text().splitlines()} if cjk else set()
    test=[]
    for part,line in dialogue(src,lang):
        if not 3<=len(line)<=240 or '@' in line or 'http' in line or '`' in line: continue
        tokens=(HAN if cjk else TOKEN).findall(unicodedata.normalize("NFC",line.replace("’","'")).lower())
        if not 3<=len(tokens)<=(60 if cjk else 36): continue
        fingerprint=sha256(' '.join(tokens).encode()).digest()
        if fingerprint in seen: continue
        seen.add(fingerprint)
        if part=='test' and 3<=fingerprint[0]<13:
            i=1+int.from_bytes(fingerprint[1:4],'big')%(len(tokens)-1)
            test.append('\t'.join([tokens[i-2] if i>1 else '',tokens[i-1],tokens[i],' '.join(tokens[max(i-8,0):i])]))
        if part not in ('train','chat') or fingerprint[0]<13: continue
        stats[part]+=1
        for seq,prefix in [(tokens,'@')]+([(list(segment(''.join(tokens),vocab)),'#')] if cjk else []):
            for i,w in enumerate(seq):
                if len(w)>20: continue
                for m in range(1,min(3,i)+1):
                    counts[prefix+' '.join(seq[i-m:i]),w]+=1
        if stats['chat']>=25000:break
    (src/f'assistant_{lang}.tsv').write_text('\n'.join(test)+'\n')
    groups=defaultdict(list)
    for (ctx,w),n in counts.most_common(32000):
        if n<3:break
        row=groups[key(ctx)]
        if len(row)<5:row.append((w,n))
    for h,row in groups.items():
        total=4+sum(n for w,n in row)
        groups[h]=[(w,max(1,round(255+24*math.log2(n/total)))) for w,n in row]
    print(lang,dict(stats),'held',len(test),'extra',sum(map(len,groups.values())),flush=True)
    return groups

def linguistic(src,lang):
    # Same Tatoeba attribution and exclusions as train_lm. Learn complete next
    # lexical units for CJK and back off to productive endings for TR/KO.
    cjk=lang in ('ja','zh')
    if not cjk and lang not in ('ko','tr'):return {}
    vocab={r.split('\t')[0] for r in (ASSETS/f'dict_{lang}.tsv').read_text().splitlines()} if cjk else set()
    seen=set()
    counts=Counter()
    with bz2.open(src/(dict(LANGS)[lang]+'.tsv.bz2'),'rt') as f:
        for line in f:
            fields=line.rstrip('\n').split('\t')
            if len(fields)!=6 or fields[3] in ('',r'\N') or len(fields[2])>180:continue
            t=(HAN if cjk else TOKEN).findall(unicodedata.normalize("NFC",fields[2].replace("’","'")).lower())
            if not 3<=len(t)<=22:continue
            h=sha256(' '.join(t).encode()).digest()[:12]
            if h[0]<13 or h in seen:continue
            seen.add(h)
            if cjk:
                terms=list(segment(''.join(t),vocab))
                for i in range(1,len(terms)):
                    if len(terms[i])>=2:
                        counts['#'+terms[i-1],terms[i]]+=1
                        if i>=2:counts['#'+' '.join(terms[i-2:i]),terms[i]]+=1
            else:
                for a,b in zip(t,t[1:]):
                    if len(b)>16:continue
                    for n in ((1,2) if lang=='ko' else (2,3)):
                        if len(a)>n:counts['~'+a[-n:],b]+=1
                    if lang=='ko':counts['@'+a,b]+=1
    groups=defaultdict(list)
    for (ctx,w),n in counts.most_common(22000):
        if n<2:break
        row=groups[key(ctx)]
        if len(row)<5:row.append((w,n))
    for h,row in groups.items():
        total=4+sum(n for _,n in row)
        groups[h]=[(w,max(1,round(255+24*math.log2(n/total)))) for w,n in row]
    return groups

def write(src,lang,base):
    rows={key(ctx):(row,[]) for ctx,row in base.items()}
    assert len(rows)==len(base)
    for h,row in read_supplement(lang):
        first=rows.get(h,([],[]))[0]
        if len(row)==1 and row[0][1]<=207 and not first:continue
        rows[h]=first,row[:8]
    additional=extra(src,lang)
    additional.update(linguistic(src,lang))
    for h,row in additional.items():
        assert h not in rows
        rows[h]=[],row
    words=sorted({w for a,b in rows.values() for w,v in a+b})
    assert len(words)<65536
    ids={w:i for i,w in enumerate(words)}
    index,edges,strings,pool=bytearray(),bytearray(),bytearray(),bytearray()
    buckets=[0]*4096
    def u24(i):return i.to_bytes(3,'big')
    for h,(a,b) in sorted(rows.items()):
        buckets[h>>52]+=1
        # The directory encodes the high 12 bits. Keep all remaining 52 bits.
        index+=(((h & ((1<<52)-1))<<4)|len(a)).to_bytes(7,'big')+u24(len(edges)//3)
        for w,v in a+b:edges+=struct.pack('>HB',ids[w],v)
    index+=bytes(7)+u24(len(edges)//3)
    for w in words:
        strings+=u24(len(pool))
        pool+=w.encode()
    strings+=u24(len(pool))
    directory=[0]
    for n in buckets: directory.append(directory[-1]+n)
    path=ASSETS/f'context_{lang}.idx'
    with path.open('wb') as out:
        out.write(struct.pack('>4sIIII4097I',b'CX72',len(rows),sum(map(len,base.values())),len(edges)//3,len(words),*directory))
        for block in (index,edges,strings,pool):out.write(block)
    print(lang,len(words),len(rows),len(edges)//3,path.stat().st_size,flush=True)

if __name__=='__main__':
    folder=Path(sys.argv[1])
    for i,(l,c) in enumerate(LANGS):
        base,_,_=fit(folder/f'{c}.tsv.bz2',l,folder/f'eval_{l}.tsv')
        ref=folder/f'rebuilt_{l}.bin'
        save(ref,i,base)
        assert ref.read_bytes()==(ASSETS/f'lm_{l}.bin').read_bytes()
        write(folder,l,base)
