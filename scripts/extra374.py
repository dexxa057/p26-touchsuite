"""Domain adaptation for the Korean, Chinese and Japanese windows.
Repeat complete training sources only, never collect statistics from trials."""
import csv,sys
from pathlib import Path
from hashlib import sha256
from train_context import sentences,HAN,BREAK
from train_lm import TOKEN
import unicodedata
folder=Path(sys.argv[1])
dest=folder/'mixed'
dest.mkdir(exist_ok=True)
def adapt(lang,limit,repeats):
    words=HAN if lang in ('zh','ja') else TOKEN
    seen=set()
    def digest(line):
        return sha256(line.encode()).digest()[:12]
    def fresh(text):
        t=words.findall(unicodedata.normalize("NFC",text.replace("’","'")).lower())
        if not 3<=len(t)<=(60 if words is HAN else 30):return None
        line=' '.join(t)
        h=digest(line)
        if h[0]<13 or h in seen:return None
        seen.add(h)
        return line
    with (dest/f'text_{lang}.txt').open('w') as out:
        for record in (folder/f'text_{lang}.txt').open():
            source,line=record.rstrip().split(' ',1)
            seen.add(digest(line))
            for _ in range(repeats if source!='2' else 1):out.write(record)
        if lang=='ko':
            corpus=folder/'ko_chat.csv'
            assert sha256(corpus.read_bytes()).hexdigest()=='287eb129695b577321c80ad397bb3c2279164d4ca577874d129fd3db5b30afe2'
            with corpus.open() as stream:
                for pair in csv.DictReader(stream):
                    for key in ('Q','A'):
                        line=fresh(pair[key])
                        if line:print(4,line,file=out)
        print(lang,'original',len(seen),flush=True)
        n=0
        for source,doc in sentences(folder,lang):
            for part in BREAK.split(doc):
                if not 3<=len(part)<=240 or '@' in part or 'http' in part or '`' in part:continue
                line=fresh(part)
                if line:
                    print(5,line,file=out)
                    n+=line.count(' ')
            if n>=limit:break
        print(lang,'supplement',len(seen),n,flush=True)
for lang,limit,repeats in [('ko',1150000,6),('zh',1600000,2),('ja',1600000,1)]:
    adapt(lang,limit,repeats)
