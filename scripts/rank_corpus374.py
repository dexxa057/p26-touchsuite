"""Make training streams and disjoint development queries for the twelve-way ranker.

Start with prepare374.py. Never load a target from a scored file. The first
1,000 reserved Tatoeba sentences in each language belong to the historical
benchmark, including cells 0..2. Exclude these before drawing development
examples, including any exact copies in the other sources.
"""
import argparse, bz2, csv, hashlib, json, unicodedata
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
from pack_context import HAN
from train_lm import TOKEN, LANGS

def build(job):
    lang,folder,out,wb=job
    tok=HAN if lang in ('zh','ja') else TOKEN
    code=dict(LANGS)[lang]
    def normalize(s):
        return tok.findall(unicodedata.normalize("NFC",s.replace("’","'")).lower())
    def key(line):
        return hashlib.sha256(line.encode()).digest()[:12]
    training=set()
    reserved=set()
    dev={}
    def query(t,h,group):
        if h[0]>=3 or h in dev or h in reserved or h in training:return
        i=1+int.from_bytes(h[1:4],"big")%(len(t)-1)
        dev[h]=(group,' '.join(t[max(0,i-5):i]),t[i])
    with (folder/f'text_{lang}.txt').open() as f:
        for record in f:training.add(key(record.rstrip()[2:]))
    with bz2.open(folder/f'{code}.tsv.bz2','rt') as f:
        for row in f:
            fields=row.rstrip('\n').split('\t')
            if len(fields)!=6 or fields[3] in ('',r'\N') or len(fields[2])>180:continue
            t=normalize(fields[2])
            if not 3<=len(t)<=22:continue
            h=key(' '.join(t))
            if h[0]>=13:continue
            if len(reserved)<1000:reserved.add(h)
            else:query(t,h,1)
            if len(dev)>=4800:break
    with next((folder/'1.1/data').glob(lang+'-*.jsonl')).open() as f:
        for line in f:
            item=json.loads(line)
            if item['partition']!='dev':continue
            t=normalize(item['utt'])
            if 3<=len(t)<=(60 if tok is HAN else 36):
                h=key(' '.join(t))
                query(t,h,3)
    if wb:
        # Same split rules as the original calibration, restricted to the
        # teacher's two sources and the evaluation driver's four columns.
        with (out/f'calibrate_{lang}.tsv').open('w') as f, (out/f'calibrate_{lang}.hashes').open('w') as hashes:
            for h,(_,ctx,y) in dev.items():
                assert h[0]<3 and h not in reserved and h not in training
                words=ctx.split()
                print(words[-2] if len(words)>=2 else '',words[-1],y,ctx,sep='\t',file=f)
                print(h.hex(),file=hashes)
        print(lang,0,len(training),len(dev),flush=True)
        return
    from train_context import BREAK, sentences
    count=0
    with (out/f'nonfiction_{lang}.txt').open('w') as stream:
        if lang=='ko':
            corpus=folder/'ko_chat.csv'
            assert hashlib.sha256(corpus.read_bytes()).hexdigest()=='287eb129695b577321c80ad397bb3c2279164d4ca577874d129fd3db5b30afe2'
            with corpus.open() as f:
                for pair in csv.DictReader(f):
                    for field in ('Q','A'):
                        t=normalize(pair[field])
                        if not 3<=len(t)<=30:continue
                        line=' '.join(t)
                        h=key(line)
                        if h[0]<13:query(t,h,4)
                        elif h not in training:
                            training.add(h)
                            print(4,line,file=stream)
        for source,doc in sentences(folder,lang):
            for part in BREAK.split(doc):
                if not 3<=len(part)<=240 or '@' in part or 'http' in part or '`' in part:continue
                t=normalize(part)
                if not 3<=len(t)<=(60 if tok is HAN else 36):continue
                line=' '.join(t)
                h=key(line)
                if h[0]<13:
                    query(t,h,2 if source=='chat' else 5)
                elif h not in training:
                    training.add(h)
                    print(2 if source=='chat' else 5,line,file=stream)
                    if source=='wiki':count+=len(t)-1
            if count>=6500000:break
    with (out/f'calibrate_{lang}.tsv').open('w') as f, (out/f'calibrate_{lang}.hashes').open('w') as hashes:
        for h,(group,ctx,y) in dev.items():
            assert h[0]<3 and h not in reserved and h not in training
            print(group,ctx,y,sep='\t',file=f)
            print(h.hex(),file=hashes)
    print(lang,count,len(training),len(dev),flush=True)

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('folder',type=Path)
    parser.add_argument('languages',nargs='*')
    parser.add_argument('--output',type=Path)
    parser.add_argument('--wb',action='store_true',help='Only Tatoeba and MASSIVE development inputs')
    args=parser.parse_args()
    out=args.output or args.folder
    out.mkdir(parents=True,exist_ok=True)
    with ProcessPoolExecutor(2) as pool:
        langs=args.languages or 'de zh tr ja fr es it ko en'.split()
        list(pool.map(build,[(lang,args.folder,out,args.wb) for lang in langs]))
