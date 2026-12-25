"""Post-build comparison of recurrent logits and the sparse prior, on public text.
Produces aggregate scores only. The new positions must not be used to fit thresholds.
"""
import argparse
import gzip
from hashlib import sha256
import json
from pathlib import Path
import runpy
import sys
import tempfile
import unicodedata

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'scripts'))
from dialogues374 import BREAK, DIGESTS, HAN, LANGS, TOKEN


def reserved(data, target):
    """Select only trees left out of the dialogue stream, deduplicating message ids."""
    seen = set()
    codes = dict(LANGS)
    with target.open('w') as stream:
        for name in ('oasst.gz', 'oasst2.gz'):
            assert sha256((data/name).read_bytes()).hexdigest() == DIGESTS[name]
            with gzip.open(data/name, 'rt') as source:
                for line in source:
                    r = json.loads(line)
                    if r['message_id'] in seen:
                        continue
                    seen.add(r['message_id'])
                    lang = r['lang']
                    if (lang not in codes or r.get('deleted') or r.get('synthetic')
                            or r.get('review_result') is False or not r.get('text') or len(r['text']) > 4000):
                        continue
                    if sha256(r['message_tree_id'].encode()).digest()[0] >= 32:
                        continue
                    token = HAN if lang in ('zh', 'ja') else TOKEN
                    for part in BREAK.split(r['text']):
                        if not 3 <= len(part) <= 360 or any(x in part.lower() for x in ('http','@','`','\t','www.')):
                            continue
                        t = token.findall(unicodedata.normalize("NFC", part.replace("’", "'")).lower())
                        if 3 <= len(t) <= 48 and max(map(len, t)) <= 32:
                            print(lang, *t, file=stream)


def prepare(args, root, lang):
    known = set()
    old = [args.data/f'{p}_{lang}.tsv' for p in
           ('eval','assistant_test','conversation','assistant_dev','chat_test','trees',
            'requests','korean','unseen','calibrate')]
    old += [block/f'held_{lang}.tsv' for block in args.blocks]
    old += [d/f'unseen_{lang}.tsv' for d in (args.reserve, args.long)]
    old += [args.held/f'{p}_{lang}.tsv' for p in ('dialogue', 'aya')]
    for path in old:
        for row in path.read_text().splitlines():
            known.add(tuple(row.split('\t')[3].split()[-5:]))
    with (args.dialogue/f'text_{lang}.txt').open('rb') as trained:
        used = {sha256(row[2:].rstrip(b'\n')).digest()[:12] for row in trained}

    def choose(text, stream):
        digest = sha256(text.encode()).digest()[:12]
        if digest in used or digest[0] < 3:
            return
        used.add(digest)
        words = text.split(' ')
        assert len(words) >= 3
        # The former sample uses bytes 1..3. Draw once from the other positions.
        original = 1 + int.from_bytes(digest[1:4], 'big') % (len(words)-1)
        i = 1 + int.from_bytes(digest[8:12], 'big') % (len(words)-2)
        i += i >= original
        key = tuple(words[max(0, i-5):i])
        if key in known:
            return
        known.add(key)
        print(words[i-2] if i > 1 else '', words[i-1], words[i], ' '.join(words[max(0,i-8):i]),
              sep='\t', file=stream)

    with (root/f'newtree_{lang}.tsv').open('w') as out, (root/'trees').open() as more:
        for line in more:
            if line.startswith(lang+' '):
                choose(line[3:].rstrip('\n'), out)
    with (root/f'newaya_{lang}.tsv').open('w') as out, (args.dialogue/f'parts_{lang}.txt').open() as more:
        for line in more:
            origin, block, text = line.rstrip('\n').split(' ', 2)
            if origin == '8' and int(block) < 32:
                choose(text, out)


def run_trials(args, w):
    suite = runpy.run_path(str(ROOT/'scripts/verify_v3_audit.py'))
    run = suite['run']
    suite['prepare_java'](w)
    cp = 'out:'+suite['ANDROID_JAR']
    reader = w/'SequenceModel.java'
    source = reader.read_text()
    # Leave the usual twelve-way reranking intact in each variant.
    for marker, replacement in [
        ('    void propose(State', '    static int variant;\n    void propose(State'),
        ('if(forms==null || w.length==0)return;', 'if(variant==0 || forms==null || w.length==0)return;'),
        ('if(bias!=null)bias.collect', 'if(variant!=1 && bias!=null)bias.collect'),
        ('        project(w,lang);', '        project(w,lang);\n        if(variant==2)java.util.Arrays.fill(w.head,0);')
    ]:
        assert source.count(marker) == 1
        source = source.replace(marker, replacement)
    reader.write_text(source)
    java = (ROOT/'tests/Score374.java').read_text()
    java = java.replace('for(String file:args) {', '''for(String file:args)for(int mode=0;mode<4;mode++) {
            SequenceModel.variant=mode;
            System.out.print(new String[]{"previous","head","flat","full"}[mode]+" ");''')
    (w/'Score374.java').write_text(java)
    run([suite['JAVAC'], '--release', '11', '-cp', cp, '-d', 'out', reader.name, 'Score374.java'],w)
    for i, (lang, _) in enumerate(LANGS):
        prepare(args,w,lang)
        inputs = [args.data/f'eval_{lang}.tsv',w/f'newtree_{lang}.tsv',w/f'newaya_{lang}.tsv']
        print(run([suite['JAVA'], '-Xmx450m', f'-Dmask={1 << i}', '-cp', cp,
                   'com.zinwa.p26touch.Score374', *map(str,inputs)],w).strip(),flush=True)


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    for name in ('data','dialogue','held','reserve','long'):
        cli.add_argument(name, type=lambda s: Path(s).resolve())
    cli.add_argument('blocks', type=Path, nargs=4)
    args = cli.parse_args()
    with tempfile.TemporaryDirectory() as td:
        w = Path(td)
        reserved(args.data, w/'trees')
        run_trials(args, w)
