"""Fresh assistant and dialogue evaluations after model freeze. Intersect
with the actual training streams and original encyclopedia fence, without
producing any model files. Reserve complete OASST2 trees outside OASST1."""
from collections import defaultdict
from concurrent.futures import ProcessPoolExecutor
from hashlib import sha256
from pathlib import Path
import bz2,csv,gzip,json,sys,unicodedata
from train_context import BREAK,HAN,sentences
from train_lm import LANGS,TOKEN

def clean(text,tok):
    return tok.findall(unicodedata.normalize("NFC",text.replace("’","'")).lower())

def digest(t):
    return sha256(' '.join(t).encode()).digest()[:12]

def trial(t,h):
    i=1+int.from_bytes(h[1:4],"big")%(len(t)-1)
    return '\t'.join([t[i-2] if i>1 else '', t[i-1], t[i],' '.join(t[max(0,i-8):i])])+'\n'

def split_trees(folder):
    with gzip.open(folder/'oasst.gz','rt') as f:
        previous={json.loads(line)['message_tree_id'] for line in f}
    used=set()
    pool=defaultdict(list)
    with gzip.open(folder/'oasst2.gz','rt') as f:
        for line in f:
            item=json.loads(line)
            lang=item['lang']
            tree=item['message_tree_id']
            if lang not in dict(LANGS) or tree in previous or sha256(tree.encode()).digest()[0]>=32:continue
            if item.get('deleted') or item.get('synthetic') or item.get('review_result') is False:continue
            for part in BREAK.split(item['text']):
                if not 3<=len(part)<=180 or any(s in part for s in ('@','http','`','\t')):continue
                t=clean(part,HAN if lang in ('zh','ja') else TOKEN)
                if not 3<=len(t)<=22:continue
                h=digest(t)
                if h[0]<13:used.add(tree)
                else:pool[tree].append((lang,t))
    with (folder/'reserved_trees.jsonl').open('w') as stream:
        for tree in sorted(pool.keys()-used):
            print(json.dumps(pool[tree][0],ensure_ascii=False),file=stream)

def group(pair):
    lang,code=pair
    folder=Path(sys.argv[1])
    tok=HAN if lang in ('zh','ja') else TOKEN
    pool={}
    with (folder/'reserved_trees.jsonl').open() as stream:
        for line in stream:
            l,t=json.loads(line)
            if l==lang:pool[digest(t)]=('trees',t)
    with next((folder/'1.1/data').glob(lang+'-*.jsonl')).open() as stream:
        for line in stream:
            item=json.loads(line)
            if item['partition']!='test':continue
            t=clean(item['utt'],tok)
            h=digest(t)
            if h[0]>=13 and 3<=len(t)<=(60 if tok is HAN else 36):pool.setdefault(h,('requests',t))
    if lang=='ko':
        with (folder/'ko_chat.csv').open() as stream:
            for pair in csv.DictReader(stream):
                t=clean(pair['Q'],tok)
                h=digest(t)
                if 3<=h[0]<13 and len(t)>=3:pool.setdefault(h,('korean',t))
    for src in (folder/f'text_{lang}.txt',folder/'mixed'/f'text_{lang}.txt'):
        if src.exists():
            with src.open() as stream:
                for line in stream:
                    pool.pop(sha256(line[2:].rstrip().encode()).digest()[:12],None)
    # Also exclude original MASSIVE train, historical Tatoeba and *all*
    # eligible OASST2 training messages even if the encoder filtered them.
    with next((folder/'1.1/data').glob(lang+'-*.jsonl')).open() as stream:
        for line in stream:
            item=json.loads(line)
            if item['partition']=='train':pool.pop(digest(clean(item['utt'],tok)),None)
    with (folder/f'chat_{lang}.txt').open(newline='\n') as stream:
        for line in stream:
            block,text=line.rstrip('\n').split('\t',1)
            if int(block)>=32:pool.pop(digest(clean(text,tok)),None)
    with bz2.open(folder/f'{code}.tsv.bz2','rt') as stream:
        for line in stream:
            v=line.split('\t')
            if len(v)==6:pool.pop(digest(clean(v[2],tok)),None)
    seen=set()
    count=0
    for source,doc in sentences(folder,lang):
        for part in BREAK.split(doc):
            if not 3<=len(part)<=240 or '@' in part or 'http' in part or '`' in part:continue
            t=clean(part,tok)
            if not 3<=len(t)<=(60 if tok is HAN else 36):continue
            h=digest(t)
            pool.pop(h,None)
            if h in seen:continue
            seen.add(h)
            if h[0]>=13 and source=='wiki':count+=1
        if count>=1360000:break
    for group in ('trees','requests','korean'):
        rows=[trial(t,h) for h,(g,t) in pool.items() if group==g]
        (folder/f'{group}_{lang}.tsv').write_text(''.join(rows))
        print(lang,group,len(rows),flush=True)

if __name__=='__main__':
    split_trees(Path(sys.argv[1]))
    with ProcessPoolExecutor(2) as pool:list(pool.map(group,LANGS))
