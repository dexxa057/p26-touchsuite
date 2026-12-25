"""Build training streams in a scratch directory. Never consume a test file."""
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
from hashlib import sha256
from pathlib import Path
import bz2, json, sys, unicodedata
from dialogue import partition
from train_lm import LANGS, TOKEN
from pack_context import HAN

def prepare(pair):
    lang, code = pair
    folder = Path(sys.argv[1])
    tokenizer = HAN if lang in ('zh','ja') else TOKEN
    def tokens(text):
        return tokenizer.findall(unicodedata.normalize("NFC", text.replace("’","'")).lower())
    def digest(t):
        return sha256(' '.join(t).encode()).digest()[:12]
    def trial(h, t):
        i=1+int.from_bytes(h[1:4],'big')%(len(t)-1)
        return '\t'.join([t[i-2] if i>1 else '', t[i-1], t[i], ' '.join(t[max(i-8,0):i])])+'\n'
    seen=set()
    counts=Counter()
    writers=set()
    with (folder/f'text_{lang}.txt').open('w') as out:
        def add(source, t, h):
            if h[0]<13 or h in seen:return False
            seen.add(h)
            counts[source]+=1
            print(source,' '.join(t),file=out)
            return True
        with bz2.open(folder/(code+'.tsv.bz2'),'rt') as stream:
            for line in stream:
                fields=line.rstrip('\n').split('\t')
                if len(fields)!=6 or fields[3] in ('',r'\N') or len(fields[2])>180:continue
                t=tokens(fields[2])
                if 3<=len(t)<=22 and add(1,t,digest(t)):writers.add(fields[3])
        (folder/f'authors_{lang}.txt').write_text(', '.join(sorted(writers))+'\n')
        reserved=set()
        held=[]
        with (folder/f'chat_{lang}.txt').open(newline='\n') as stream:
            for line in stream:
                block,text=line.rstrip('\n').split('\t',1)
                t=tokens(text)
                if not 3<=len(t)<=22:continue
                h=digest(t)
                if h in reserved:continue
                reserved.add(h)
                if int(block)<32:
                    if 3<=h[0]<13:held.append(trial(h,t))
                else:add(2,t,h)
        (folder/f'conversation_{lang}.tsv').write_text(''.join(held))
        unique=set()
        tests={'test':[], 'dev':[]}
        with next((folder/'1.1/data').glob(lang+'-*.jsonl')).open() as stream:
            for r in stream:
                item=json.loads(r)
                text=item['utt']
                if not 3<=len(text)<=240 or '@' in text or 'http' in text or '`' in text:continue
                t=tokens(text)
                if not 3<=len(t)<=(60 if tokenizer is HAN else 36):continue
                h=digest(t)
                if h in unique:continue
                unique.add(h)
                if item['partition']=='train':add(3,t,h)
                elif 3<=h[0]<13:tests[item['partition']].append(trial(h,t))
        for name,rows in tests.items():
            (folder/f'assistant_{name}_{lang}.tsv').write_text(''.join(rows))
        print(lang,counts,'conversation',len(held),'assistant',len(tests['test']),flush=True)

if __name__=='__main__':
    partition(Path(sys.argv[1]))
    with ProcessPoolExecutor(4) as pool:
        list(pool.map(prepare,sorted(LANGS,key=lambda x:x[0] not in ('ko','ja','zh','en'))))
