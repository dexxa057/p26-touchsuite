"""Fresh OASST2 positions. Reserve entire new discussion trees and exclude
all existing short dialogue trials. Use the same hash fence as LM74."""
from pathlib import Path
from hashlib import sha256
from collections import Counter
import unicodedata,sys,gzip,json
from train_lm import LANGS,TOKEN
from pack_context import BREAK,HAN

def build(folder):
    with gzip.open(folder/'oasst.gz','rt') as f:
        previous={json.loads(row)['message_tree_id'] for row in f}
    known=set()
    out={lang:[] for lang,_ in LANGS}
    trees=Counter()
    excluded=set()
    with gzip.open(folder/'oasst2.gz','rt') as f:
        for line in f:
            message=json.loads(line)
            lang=message['lang']
            tree=message['message_tree_id']
            if lang not in out or tree in previous or sha256(tree.encode()).digest()[0]>=32:continue
            if message.get('deleted') or message.get('synthetic') or message.get('review_result') is False:continue
            tokenizer=HAN if lang in ('zh','ja') else TOKEN
            for part in BREAK.split(message['text']):
                if not 3<=len(part)<=240 or any(s in part for s in ('@','http','`','\t')):continue
                t=tokenizer.findall(unicodedata.normalize("NFC",part.replace("’","'")).lower())
                if not 3<=len(t)<=(60 if tokenizer is HAN else 36):continue
                h=sha256(' '.join(t).encode()).digest()[:12]
                if not 3<=h[0]<13:continue
                if len(t)<=22 and len(part)<=180:
                    excluded.add(tree)
                    continue
                if h in known:continue
                known.add(h)
                i=1+int.from_bytes(h[1:4],'big')%(len(t)-1)
                out[lang].append((tree,'\t'.join([t[i-2] if i>1 else '', t[i-1], t[i],
                    ' '.join(t[max(0,i-8):i])])+'\n'))
    for lang in out:
        lines=[]
        for tree,s in out[lang]:
            if tree in excluded or tree in trees:continue
            trees[tree]+=1
            lines.append(s)
        (folder/f'unseen_{lang}.tsv').write_text(''.join(lines))
        print(lang,len(lines),flush=True)
if __name__=='__main__':build(Path(sys.argv[1]))
