"""Post-freeze check on long Tatoeba sentences outside the WB74 training length.
Write only public test inputs to a scratch directory. Do not feed them to a packer.
"""
from pathlib import Path
import bz2
from hashlib import sha256
import sys
import unicodedata

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
from train_lm import LANGS,TOKEN
from pack_context import HAN


def collect(folder,output,lang,code,blocks):
    tokenizer=HAN if lang in ('zh','ja') else TOKEN
    prior=set()
    files=[folder/f'{prefix}_{lang}.tsv' for prefix in
           ('eval','assistant_test','conversation','assistant_dev','chat_test','trees',
            'requests','korean','unseen','calibrate')]
    files.extend(block/f'held_{lang}.tsv' for block in blocks)
    for path in files:
        for record in path.read_text().splitlines():
            fields=record.split('\t')
            prior.add((' '.join(fields[3].split()[-5:]),fields[2]))
    seen=set()
    samples=[]
    with bz2.open(folder/f'{code}.tsv.bz2','rt') as stream:
        for line in stream:
            fields=line.rstrip('\n').split('\t')
            if len(fields)!=6 or fields[3] in ('',r'\N') or len(fields[2])>240:
                continue
            t=tokenizer.findall(unicodedata.normalize('NFC',fields[2].replace('’',"'")).lower())
            if not 23<=len(t)<=36:
                continue
            h=sha256(' '.join(t).encode()).digest()[:12]
            if not 3<=h[0]<13 or h in seen:
                continue
            seen.add(h)
            for i in range(5,len(t)):
                key=(' '.join(t[i-5:i]),t[i])
                if key in prior:
                    continue
                prior.add(key)
                samples.append('\t'.join([t[i-2],t[i-1],t[i],' '.join(t[max(0,i-8):i])]))
            if len(seen)==500:
                break
    (output/f'unseen_{lang}.tsv').write_text(''.join(row+'\n' for row in samples))
    print(lang,len(seen),len(samples),flush=True)


if __name__=='__main__':
    data,out,*previous=map(Path,sys.argv[1:])
    if len(previous)!=4 or out.exists():
        raise ValueError('Specify data, a new output directory and all four existing evaluation blocks')
    out.mkdir()
    for lang,code in LANGS:
        collect(data,out,lang,code,previous)
