"""Append licensed conversational turns, deduplicating on the normalized train text.
Retain the tree split, the historical hash reservation and the TR82 teacher fold.
"""
import csv,gzip,json,sys,unicodedata
from hashlib import sha256
from pathlib import Path
from train_lm import LANGS,TOKEN
from pack_context import HAN,BREAK

def supplement(src,base,dest):
    dest.mkdir(exist_ok=True,parents=True)
    records={lang:set() for lang,_ in LANGS}
    def add(lang,text):
        for part in BREAK.split(text):
            if not 3<=len(part)<=200 or any(w in part for w in ('@','http','www.','`')):continue
            t=(HAN if lang in ('zh','ja') else TOKEN).findall(unicodedata.normalize("NFC",part.lower().replace("’","'")))
            if 2<=len(t)<=32:records[lang].add(' '.join(t).encode())
    raw=src/'oasst.gz'
    if sha256(raw.read_bytes()).hexdigest()!='286a6e9a5a413b3272ae9c0b5a20d327983dea1c24342ae28cb244a6da65185c':raise ValueError('OASST1 hash')
    with gzip.open(raw,'rt') as f:
        for line in f:
            r=json.loads(line)
            if r.get('lang') not in records or r.get('deleted') or r.get('synthetic') or r.get('review_result') is False:continue
            if sha256(r['message_tree_id'].encode()).digest()[0]<32:continue
            add(r['lang'],r['text'])
    chat=src/'ko_chat.csv'
    if sha256(chat.read_bytes()).hexdigest()!='287eb129695b577321c80ad397bb3c2279164d4ca577874d129fd3db5b30afe2':raise ValueError('ChatbotData hash')
    with chat.open() as f:
        for row in csv.DictReader(f):
            for side in ('Q','A'):add('ko',row[side])
    for lang,items in records.items():
        name='train_'+lang
        if (base/name).resolve()==(dest/name).resolve():raise ValueError('Separate output directory required')
        with (dest/name).open('wb') as out,(base/name).open('rb') as f:
            for line in f:
                items.discard(line[2:].rstrip(b'\n'))
                out.write(line)
            n=0
            for phrase in sorted(items):
                h=sha256(phrase).digest()
                if h[0]<13 or h[2]<32:continue
                out.write(b'5 '+phrase+b'\n')
                n+=1
        suffix='suffix_'+lang
        (dest/suffix).write_bytes((base/suffix).read_bytes())
        print(lang,n,flush=True)
if __name__=='__main__':supplement(*map(Path,sys.argv[1:]))
