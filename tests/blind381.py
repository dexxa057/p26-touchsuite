"""One next-token position per MASSIVE dev or test utterance.
Exclude the training streams and historic hash bands. The final test
partition additionally excludes utterances seen in train or dev."""
import argparse
from hashlib import sha256
import json
from pathlib import Path
import sys
import tarfile
import unicodedata

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
from pack_context import HAN
from train_lm import TOKEN

def prepare(archive,train,out,partition='dev'):
    out.mkdir(parents=True,exist_ok=True)
    with tarfile.open(archive,'r|gz') as f:
        for member in f:
            if not member.isfile() or not member.name.endswith('.jsonl'):continue
            code=Path(member.name).stem
            if code not in 'fr-FR en-US tr-TR de-DE es-ES it-IT zh-CN ko-KR ja-JP'.split():continue
            lang=code[:2]
            tokenizer=HAN if lang in ('zh','ja') else TOKEN
            lines={}
            seen=set()
            for raw in f.extractfile(member):
                r=json.loads(raw)
                t=tokenizer.findall(unicodedata.normalize("NFC",r['utt'].replace('’',"'")).lower())
                if not 3<=len(t)<=32:continue
                key=' '.join(t)
                if r['partition']!=partition:
                    if partition=='test':seen.add(key)
                    continue
                h=sha256(key.encode()).digest()
                if h[0]<13:continue
                i=2+int.from_bytes(h[14:18],'big')%(len(t)-2)
                lines[key]='\t'.join([t[i-2],t[i-1],t[i],' '.join(t[max(0,i-8):i])])
            for sentence in seen:lines.pop(sentence,None)
            with (train/f'text_{lang}.txt').open() as records:
                for r in records:lines.pop(r[2:].rstrip('\n'),None)
            assert lines
            (out/f'blind_{lang}.tsv').write_text(''.join(v+'\n' for v in lines.values()))
            print(lang,len(lines),flush=True)
    assert len(list(out.glob("blind_*.tsv")))==9

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    for arg in ['archive','train','out']:parser.add_argument(arg,type=Path)
    parser.add_argument('--partition',choices=['dev','test'],default='dev')
    prepare(**vars(parser.parse_args()))
