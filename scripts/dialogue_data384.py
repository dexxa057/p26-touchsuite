"""Rebuild the public training stream for the 3.8.4 teacher and student.

Use the same train/v split as turns382, no evaluation inputs. Pack short
clauses from the training conversations, retaining the original author and
licence files. New held-out conversations are scored separately.
"""
import bz2
from hashlib import sha256
from pathlib import Path
import re
import sys
import unicodedata
from dialogue_data383 import supplement, LANGS, HAN, TOKEN

def extend(sources, previous, raw, target, attribution):
    supplement(sources, previous, target)
    credits=['Tatoeba contributors • https://tatoeba.org/en/downloads',
             'CC BY 2.0 FR • https://creativecommons.org/licenses/by/2.0/fr/',
             'Short conversational clauses, segmented, normalized and aggregated.']
    for lang,iso in LANGS:
        out=target/('train_'+lang)
        tokenizer=HAN if lang in ('zh','ja') else TOKEN
        with out.open('rb') as f:
            seen={sha256(line[2:].rstrip()).digest()[:16] for line in f}
        authors=set()
        count=0
        src=raw/(iso+'.tsv.bz2')
        with bz2.open(src,'rt') as stream, out.open('ab') as dst:
            for line in stream:
                item=line.rstrip('\n').split('\t')
                if len(item)!=6 or not item[3] or item[3]==r'\N':continue
                phrase=unicodedata.normalize('NFC',item[2].lower().replace('’',"'"))
                if len(phrase)>240 or any(x in phrase for x in ('@','www','http',chr(96))):continue
                pieces=re.split(r'[,，、:;；：—…!?。！？«»“”"]+',phrase)
                if len(pieces)<2:continue
                parent=sha256(' '.join(tokenizer.findall(phrase)).encode()).digest()
                if parent[0]<13 or parent[2]<32:continue
                for piece in pieces:
                    words=tokenizer.findall(piece)
                    if not 2<=len(words)<=12:continue
                    record=' '.join(words).encode()
                    key=sha256(record).digest()
                    if key[0]<13 or key[2]<32 or key[:16] in seen:continue
                    seen.add(key[:16])
                    dst.write(b'6 '+record+b'\n')
                    authors.add(item[3])
                    count+=1
        credits.extend([iso+' SHA256 '+sha256(src.read_bytes()).hexdigest(),', '.join(sorted(authors))])
        print('clauses',lang,count,flush=True)
    attribution.write_text('\n'.join(credits)+'\n')

if __name__=='__main__':extend(*map(Path,sys.argv[1:]))
