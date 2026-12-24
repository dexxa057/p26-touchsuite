"""Generate small per-language Tatoeba models offline. Input and held-out examples stay outside the APK."""
import bz2
from collections import Counter, defaultdict
from hashlib import sha256
import math
from pathlib import Path
import re
import struct
import sys
import unicodedata

ASSETS = Path(__file__).resolve().parents[1] / "android/assets"
LANGS = [('fr','fra'),('en','eng'),('tr','tur'),('de','deu'),('es','spa'),('it','ita'),('zh','cmn'),('ko','kor'),('ja','jpn')]
TOKEN = re.compile(r"[^\W\d_]+(?:['-][^\W\d_]+)*", re.UNICODE)
MASK = (1 << 64) - 1


def hash64(s):
    # Same UTF-16 code units and signed ordering as ContextualLanguageModel.
    h = 0xcbf29ce484222325
    for (unit,) in struct.iter_unpack('<H', s.encode('utf-16le')):
        h = ((h ^ unit) * 0x100000001b3) & MASK
    for c in (0xff51afd7ed558ccd, 0xc4ceb9fe1a85ec53):
        h = ((h ^ (h >> 33)) * c) & MASK
    h = (h ^ (h >> 33)) or 0x9e3779b97f4a7c15
    return h if h < 1 << 63 else h - (1 << 64)


def discount(counts):
    # Modified Kneser-Ney, separate discounts for 1, 2 and 3+ observations.
    n = Counter(v for v in counts.values() if v <= 4)
    y = n[1] / max(1, n[1]+2*n[2])
    return [0]+[max(.05, min(k-.01, k-(k+1)*y*n[k+1]/max(n[k],1))) for k in (1,2,3)]


def fit(source, lang, test_path, evaluation_only=False):
    cjk = lang in ('zh','ko','ja')
    vocab = {row.split('\t')[0].lower() for row in
             (ASSETS/f'dict_{lang}.tsv').read_text().splitlines()[:40000]}
    if cjk and lang != 'ko':
        vocab = set(''.join(vocab))
    vocab.discard('')
    ids = {w:i for i,w in enumerate(sorted(vocab),1)}
    words = [''] + sorted(vocab)
    triples, pairs = Counter(), Counter()
    authors, seen = set(), set()
    held = []
    # Keep packed integer suffixes for longer histories. Limit to common words
    # to bound memory during training and avoid storing rare phrases.
    common = set(row.split('\t')[0].lower() for row in
                 (ASSETS/f'dict_{lang}.tsv').read_text().splitlines()[:1600])
    common_ids = {ids[w] for w in common if w in ids}
    long_counts = Counter()
    accepted = 0
    with bz2.open(source,'rt',encoding='utf-8') as f:
        for line in f:
            fields = line.rstrip('\n').split('\t')
            if len(fields)!=6 or fields[3] in ('',r'\N') or len(fields[2])>180: continue
            text = unicodedata.normalize("NFC", fields[2].replace("’","'")).lower()
            tokens = TOKEN.findall(text)
            if lang in ('zh','ja'):
                tokens = re.findall(r'[一-鿿ぁ-ヿ]',text)
            if not 3 <= len(tokens) <= 22: continue
            fingerprint = sha256(' '.join(tokens).encode()).digest()[:12]
            if fingerprint in seen: continue
            seen.add(fingerprint)
            if fingerprint[0] < 13:
                # Reserve entire normalized sentences. Sample one next word per example.
                if len(held) < 1000:
                    i = 1+int.from_bytes(fingerprint[1:4],'big')%(len(tokens)-1)
                    held.append((tokens[i-2] if i>1 else '',tokens[i-1],tokens[i],
                                 ' '.join(tokens[max(i-5,0):i])))
                    if evaluation_only and len(held)==1000: break
                continue
            if evaluation_only: continue
            a = b = history = 0
            for token in tokens:
                c = ids.get(token,0)
                if c and b:
                    pairs[(b<<16)|c] += 1
                    triples[(a<<32)|(b<<16)|c] += 1
                if not cjk and c in common_ids:
                    history = ((history << 16) | c) & ((1<<96)-1)
                    for units in (4,5,6):
                        if history < 1 << (16*(units-1)): break
                        long_counts[history & ((1 << (16*units))-1)] += 1
                else:
                    history = 0
                a,b = b,c
            authors.add(fields[3])
            accepted += 1
            if accepted >= 1200000: break
    test_path.write_text(''.join('\t'.join(row)+'\n' for row in held))
    if evaluation_only: return
    outputs = {}
    del seen
    for packed,n in long_counts.most_common(60000):
        if n < 3: break
        ids_back = []
        while packed:
            ids_back.append(packed & 65535)
            packed >>= 16
        ctx = ' '.join(words[i] for i in ids_back[:0:-1])
        row = outputs.setdefault(ctx,[])
        if len(row) < 3: row.append((words[ids_back[0]],n))
    del long_counts
    for ctx,row in outputs.items():
        total = sum(v for _,v in row)
        outputs[ctx] = [(w,round(255 + 24*math.log2(n/(total+4)))) for w,n in row]
    distinct = Counter(k & 0xffffffff for k in triples)
    uni = Counter(k & 65535 for k in distinct)
    backoff = {}
    for order, counts in ((2,distinct),(3,triples)):
        discounts = discount(counts)
        total, freed = Counter(), defaultdict(float)
        for k,v in counts.items():
            total[k>>16] += v
            freed[k>>16] += discounts[min(3,v)]
        rows = defaultdict(list)
        for k,v in counts.items():
            ctx, w = k>>16, k&65535
            if order==3 and (ctx<65536 or v<2): continue
            lower = uni[w]/len(distinct) if order==2 else backoff[k&0xffffffff]
            prob = (v-discounts[min(3,v)]+freed[ctx]*lower)/total[ctx]
            if order==2:
                backoff[k] = prob
                if pairs[k]<2: continue
            rows[ctx].append((prob,w))
        limit = (88000 if order==2 else 76000) if not cjk else 50000
        used = 0
        for ctx in sorted(rows,key=lambda h:(-total[h],h)):
            key = words[ctx] if order==2 else words[ctx>>16]+' '+words[ctx&65535]
            best = sorted(rows[ctx],reverse=True)[:min(6,limit-used)]
            outputs[key] = [(words[w],max(1,min(255,round(255+24*math.log2(p))))) for p,w in best]
            used += len(best)
            if used>=limit: break
    return outputs, authors, accepted


def save(path, idx, outputs):
    pool = sorted({w for row in outputs.values() for w,_ in row})
    ids = {w:i for i,w in enumerate(pool)}
    contexts, pairs = [], []
    for ctx,row in outputs.items():
        key = str(idx)+':'+ctx
        contexts.append((hash64(key),[ids[w] for w,_ in row]))
        pairs.extend((hash64(key+'\t'+w),v) for w,v in row)
    contexts.sort()
    pairs.sort()
    with path.open('wb') as f:
        def put(fmt,*v): f.write(struct.pack('>'+fmt,*v))
        put('8sIII',b'P26LM36\0',len(pool),len(contexts),len(pairs))
        for w in pool:
            b=w.encode()
            put('B',len(b))
            f.write(b)
        for k,_ in contexts: put('q',k)
        for _,row in contexts: put('B',len(row))
        for _,row in contexts:
            for i in row: put('I',i)
        for k,_ in pairs: put('q',k)
        for _,v in pairs: put('B',v)
    return len(pairs)


def main(folder):
    credits = ['Tatoeba contributors • https://tatoeba.org/ • https://tatoeba.org/en/downloads',
        'CC BY 2.0 FR • https://creativecommons.org/licenses/by/2.0/fr/',
        'Changes: tokenisation, filtering and aggregation into quantized 2–6 gram models.',
        'Source: https://downloads.tatoeba.org/exports/per_language/{code}/{code}_sentences_detailed.tsv.bz2']
    for i,(lang,code) in enumerate(LANGS):
        src = folder/f'{code}.tsv.bz2'
        out,owners,n = fit(src,lang,folder/f'eval_{lang}.tsv')
        m = save(ASSETS/f'lm_{lang}.bin',i,out)
        print(lang,n,len(out),m,len(owners),flush=True)
        credits.extend(['',code+' SHA256 '+sha256(src.read_bytes()).hexdigest(),
                        f'{n} sentences, {m} transitions. Contributors:',', '.join(sorted(owners))])
    (ASSETS/'TATOEBA.txt').write_text('\n'.join(credits)+'\n')


if __name__=='__main__':
    folder=Path(sys.argv[1])
    if '--eval-only' in sys.argv:
        for lang,code in LANGS:
            fit(folder/f'{code}.tsv.bz2',lang,folder/f'eval_{lang}.tsv',True)
    else:
        main(folder)
