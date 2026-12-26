"""Offline v3.7.5 ranking folds. All samples are normalized public text."""
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
from hashlib import sha256
from pathlib import Path
import bz2, csv, gzip, json, random, sys, tarfile, unicodedata

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'scripts'))
from dialogue import partition
from dialogues374 import extract, BREAK, DIGESTS
from pack_context import HAN
from train_lm import LANGS, TOKEN


def digest(s):
    return sha256(s.encode()).digest()[:12]


def trial(t, i, size=8):
    return '\t'.join([t[i-2] if i>1 else '', t[i-1], t[i], ' '.join(t[max(0,i-size):i])])


def setup(d):
    expected = dict(DIGESTS, **{
        'ko_chat.csv': '287eb129695b577321c80ad397bb3c2279164d4ca577874d129fd3db5b30afe2',
        'massive.tar.gz':'4cba5faa11c71437928e17cb1b9b3d8b8e727e7ea363a3a9a8045e19c0491577'})
    for _, code in LANGS:
        credits=(ROOT/'android/assets/TATOEBA.txt').read_text()
        expected[code+'.tsv.bz2']=credits.split(code+' SHA256 ')[1].split()[0]
    for name, h in expected.items():
        if sha256((d/name).read_bytes()).hexdigest()!=h:
            raise ValueError(f'Unexpected snapshot {name}')
    with tarfile.open(d/'massive.tar.gz') as archive:
        for member in archive:
            path=Path(member.name)
            if (member.isfile() and path.parent==Path('1.1/data') and path.suffix=='.jsonl'
                    and path.name.split('-')[0] in dict(LANGS)):
                (d/path.name).write_bytes(archive.extractfile(member).read())
    streams=d.parent/'streams'
    streams.mkdir(exist_ok=True)
    partition(d)
    extract(d,streams)
    # OASST2 trees withheld in their entirety, without shared OASST1 trees.
    with gzip.open(d/'oasst.gz','rt') as f:
        previous={json.loads(row)['message_tree_id'] for row in f}
    with (streams/'trees.txt').open('w') as stream, gzip.open(d/'oasst2.gz','rt') as f:
        for line in f:
            r=json.loads(line)
            tree=r['message_tree_id']
            if (tree in previous or digest(tree)[0]>=32 or r['lang'] not in dict(LANGS)
                    or r.get('deleted') or r.get('synthetic') or r.get('review_result') is False):
                continue
            for part in BREAK.split(r['text'] or ''):
                if 3<=len(part)<=360 and not any(x in part for x in ('http','@','\t','`')):
                    print(r['lang'],part.replace('\r',' '),file=stream)


def prepare(job):
    d,(lang,code)=job
    rng=random.Random(375)
    tok=HAN if lang in ('zh','ja') else TOKEN
    streams=d.parent/'streams'
    def normalize(s):
        return tok.findall(unicodedata.normalize('NFC',s.replace('’',"'")).lower())
    def original(t,h):
        return 1+int.from_bytes(h[1:4],'big')%(len(t)-1)
    def write(name,rows):
        (d/f'{name}_{lang}.tsv').write_text(''.join(row+'\n' for row in rows))

    reserved,history,known=set(),[],set()
    reservoir={k:[] for k in ('tatoeba','dialogue','massive','korean')}
    fitted=set()
    def add(t,h,domain):
        # The v374 language models used bytes 13..255. Bytes 3..12 are
        # reserved for tests. The first historical sentences override both.
        if h[0]>=3 or h in reserved or h in fitted or len(t)<3:
            return
        fitted.add(h)
        # One sentence belongs to exactly one fold. Keep at most three positions.
        split='dev' if h[4]<48 else 'train'
        for i in sorted(rng.sample(range(1,len(t)),min(3,len(t)-1))):
            reservoir[domain].append((split,trial(t,i),h))
    with bz2.open(d/(code+'.tsv.bz2'),'rt') as f:
        for row in f:
            r=row.rstrip('\n').split('\t')
            if len(r)!=6 or r[3] in ('',r'\N') or len(r[2])>180:
                continue
            t=normalize(r[2])
            if not 3<=len(t)<=22:continue
            h=digest(' '.join(t))
            if h[0]>=13 or h in known:continue
            known.add(h)
            if len(history)<1000:
                reserved.add(h)
                history.append(trial(t,original(t,h),5))
            else:
                add(t,h,'tatoeba')
    assert len(history)==(664 if lang=='ko' else 1000)
    target=d/f'eval_{lang}.tsv'
    if target.exists():
        assert history==target.read_text().splitlines()
    write('eval',history)
    chat=[]
    with (d/f'chat_{lang}.txt').open(newline='\n') as f:
        for row in f:
            block,s=row.rstrip('\n').split('\t',1)
            t=normalize(s)
            h=digest(' '.join(t))
            if not 3<=len(t)<=22 or h in known:continue
            known.add(h)
            if int(block)<32 and 3<=h[0]<13:
                chat.append(trial(t,original(t,h),5))
    write('chat_test',chat)

    seen,req=set(),[]
    # MASSIVE ships separate mainland and Taiwan files.
    assistant=d/'zh-CN.jsonl' if lang=='zh' else next(d.glob(lang+'-*.jsonl'))
    with assistant.open() as f:
        for row in f:
            r=json.loads(row)
            text=r['utt']
            if not 3<=len(text)<=240 or any(x in text for x in ('@','http','`')):continue
            t=normalize(text)
            if not 3<=len(t)<=(60 if tok is HAN else 36):continue
            h=digest(' '.join(t))
            if h in seen:continue
            seen.add(h)
            if r['partition']=='test':
                if 3<=h[0]<13:req.append(trial(t,original(t,h)))
            else:add(t,h,'massive')
    write('assistant_test',req)
    ko=[]
    if lang=='ko':
        with (d/'ko_chat.csv').open() as f:
            for pair in csv.DictReader(f):
                for key in ('Q','A'):
                    t=normalize(pair[key])
                    h=digest(' '.join(t))
                    if not 3<=len(t)<=30:continue
                    if 3<=h[0]<13 and key=='Q':ko.append(trial(t,original(t,h)))
                    add(t,h,'korean')
    write('ko',list(dict.fromkeys(ko)))

    blind={}
    with (streams/f'parts_{lang}.txt').open() as f:
        for line in f:
            source,block,s=line.rstrip('\n').split(' ',2)
            h=digest(s)
            if int(block)>=32:add(s.split(),h,'dialogue')
            elif source=='8' and 3<=h[0]<13:blind[h]=s.split()
    with (streams/'trees.txt').open() as f:
        for line in f:
            if not line.startswith(lang+' '):continue
            t=normalize(line[3:])
            h=digest(' '.join(t))
            if 3<=h[0]<13 and 4<=len(t)<=48:blind[h]=t

    rows={'train':[],'dev':[]}
    hashes={name:set() for name in rows}
    counts=Counter()
    for source,samples in reservoir.items():
        rng.shuffle(samples)
        for group,row,h in samples[:18000 if source=='tatoeba' else 5000]:
            counts[source]+=1
            hashes[group].add(h)
            rows[group].append(row+'\t'+source)
    assert not hashes['train'] & hashes['dev']
    assert not fitted & (reserved | set(blind))
    for k in rows:write(k,rows[k])
    # Draw a new position, excluding both sampling rules used by the
    # published evaluation. Also exclude exact contexts of the new fit.
    queried={tuple(r.split('\t')[3].split()[-8:]) for r in
             history+chat+req+ko+rows['train']+rows['dev']}
    fresh=[]
    for h,t in sorted(blind.items()):
        if h in reserved or len(t)<4:continue
        old=original(t,h)
        alt=1+int.from_bytes(h[8:12],'big')%(len(t)-2)
        alt+=alt>=old
        choices=[j for j in range(2,len(t)) if j not in (old,alt)]
        rng.shuffle(choices)
        for i in choices:
            key=tuple(t[max(0,i-8):i])
            if key not in queried:
                queried.add(key)
                fresh.append(trial(t,i))
                break
    write('fresh',fresh)
    return lang,len(history),len(rows['train']),len(rows['dev']),len(fresh),len(req),len(chat),len(ko),dict(counts)


if __name__=='__main__':
    data=Path(sys.argv[1]).resolve()
    setup(data)
    print('lang historical train dev fresh assistant chat ko sampled',flush=True)
    with ProcessPoolExecutor(3) as pool:
        for result in pool.map(prepare,[(data,l) for l in LANGS]):print(*result,flush=True)
