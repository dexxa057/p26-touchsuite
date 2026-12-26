"""Frozen new assistant contexts and paired JVM release checks against v3.7.4."""
import argparse, csv, hashlib, json, shutil, sys, tarfile, unicodedata
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
sys.path[:0]=[str(ROOT/'scripts'),str(ROOT/'experiments/v375')]
from train_lm import TOKEN
from pack_context import HAN
import measure

LOCALES='fr-FR en-US tr-TR de-DE es-ES it-IT zh-CN ko-KR ja-JP'.split()
DIGEST='4cba5faa11c71437928e17cb1b9b3d8b8e727e7ea363a3a9a8045e19c0491577'

def messages(dest):
    rows={lang:[] for lang in measure.LANGS}
    with (ROOT/'tests/dialogue375.tsv').open() as source:
        for item in csv.DictReader(source, delimiter='\t'):
            context=item['contexte']
            a,b=context.split()[-2:]
            rows[item['langue']].append('\t'.join([a,b,item['suite'],context]))
    for lang,group in rows.items():
        if not group or len(group)!=len(set(group)):
            raise ValueError(f'Bad message list for {lang}')
        (dest/f'messages_{lang}.tsv').write_text('\n'.join(group)+'\n')


def new_cases(archive, prior, dest):
    """Select one previously unused position per unique MASSIVE test utterance."""
    if hashlib.sha256(archive.read_bytes()).hexdigest()!=DIGEST:
        raise ValueError('MASSIVE 1.1 archive differs')
    dest.mkdir(exist_ok=True,parents=True)
    with tarfile.open(archive) as source:
        for locale in LOCALES:
            lang=locale[:2]
            token=HAN if lang in ('zh','ja') else TOKEN
            blocked=set()
            for group in ['eval','train','dev','fresh','chat_test','assistant_test','ko']:
                for row in (prior/f'{group}_{lang}.tsv').read_text().splitlines():
                    blocked.add(tuple(row.split('\t')[3].split()[-5:]))
            other=set()
            trials={}
            for line in source.extractfile(f'1.1/data/{locale}.jsonl'):
                example=json.loads(line)
                raw=example['utt']
                if not 3<=len(raw)<=240 or any(c in raw for c in ('@','http','`')):continue
                t=token.findall(unicodedata.normalize('NFC',raw.replace('’',"'")).lower())
                if not 4<=len(t)<=(60 if token is HAN else 36):continue
                digest=hashlib.sha256(' '.join(t).encode()).digest()
                if example['partition']!='test':
                    other.add(digest)
                    continue
                if digest[0]<3:continue
                original=1+int.from_bytes(digest[1:4],'big')%(len(t)-1)
                blocked.add(tuple(t[max(0,original-5):original]))
                trials[digest]=(t,original)
            rows=[]
            for digest in sorted(set(trials)-other):
                t,old=trials[digest]
                candidates=[i for i in range(2,len(t)) if i!=old]
                start=int.from_bytes(digest[16:20],'big')%len(candidates)
                for i in candidates[start:]+candidates[:start]:
                    key=tuple(t[max(0,i-5):i])
                    if key in blocked:continue
                    blocked.add(key)
                    rows.append('\t'.join([t[i-2],t[i-1],t[i],' '.join(t[max(0,i-8):i])]))
                    break
            if len(rows)<100:raise ValueError('Insufficient test positions')
            content=('\n'.join(rows)+'\n').encode()
            (dest/f'new_{lang}.tsv').write_bytes(content)
            print(lang,len(rows),hashlib.sha256(content).hexdigest(),flush=True)


def evaluate(home, reference, series):
    # Same input, both production decoders, three language masks. No fitting.
    from gate375 import ADDITIONAL, SAMPLES
    groups={'scores':SAMPLES,'extra':ADDITIONAL,'messages':['messages']}[series]
    masks={'scores':['eval','new'],'extra':['eval'],'messages':['messages']}[series]
    trials={}
    for name,src in (('ref',reference),('candidate',ROOT)):
        trials.update(measure.collect(src,home,{name:[]},groups=groups,
                                      multilingual=masks))
    measure.summarize(trials,home/(series+'.txt'))
    failures=[]
    for (name,mode,lang,group),s in sorted(trials.items()):
        if name!='candidate':continue
        before=trials['ref',mode,lang,group]
        if not s:continue
        for label,metric in [('first',lambda t:t.count('1')),('trio',measure.hit)]:
            if metric(s)<metric(before):
                failures.append((lang,mode,group,label,metric(before),metric(s)))
    for error in failures:print('REGRESSION',*error)
    print('Checks with a decline',len(failures))
    return bool(failures)

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('folder',type=Path)
    parser.add_argument('previous',type=Path)
    parser.add_argument('--prepare',action='store_true')
    parser.add_argument('--series',choices=['scores','extra','messages'],default='scores')
    args=parser.parse_args()
    home=args.folder.resolve()
    prev=args.previous.resolve()
    if args.prepare:
        dest=home/'data'
        new_cases(home/'inputs/massive.tar.gz',prev/'data',dest)
        messages(dest)
        for group in measure.TESTS:
            for lang in measure.LANGS:
                shutil.copyfile(prev/'data'/f'{group}_{lang}.tsv',dest/f'{group}_{lang}.tsv')
    else:
        sys.exit(int(evaluate(home,prev/'ref',args.series)))
