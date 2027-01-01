"""Rebuild compact context tables. Only accept the train partition of prepare374."""
from hashlib import sha256
from pathlib import Path
import argparse
import subprocess
import tempfile

LANGS = 'fr en tr de es it zh ko ja'.split()
# Observed forms only. The suffixes select a conditioning class, never an edit.
SUFFIXES = [
    "aient ions eront ées ent ant és er ez es ai é s",
    "n't 're 've 'll 's ing ies ed ly s",
    "ıyorum iyorum uyorum üyorum ların lerin lardan lerden yordu yor mak mek miş mış den dan tan ten lar ler de da te ta",
    "ungen lich keit chen heit schaft ung ist en er es te st e",
    "ando iendo ado ido mos an en ar er ir os as es s",
    "ando endo ato ito are ere ire iamo ano ono o i a e",
    "",
    "에게서 에서는 에서 으로 부터 까지 하고 에게 합니다 습니다 해요 은 는 이 가 을 를 도 에 의 로 와 과 요",
    ""
]
ROWS = [35000, 39000, 35500, 32000, 30500, 32000, 20000, 15000, 23500]


def train(src, dst, languages):
    dst.mkdir(parents=True, exist_ok=True)
    # Readers map the index. Replacing a complete file keeps their previous
    # mapping valid, whereas truncating the mapped file can crash the JVM.
    with tempfile.TemporaryDirectory() as work, tempfile.TemporaryDirectory(dir=dst) as stage:
        exe = Path(work)/'train'
        subprocess.run(['c++','-O3','-ffp-contract=off','-std=c++17',
                        str(Path(__file__).with_suffix('.cpp')),'-o',exe],check=True)
        for lang in languages:
            i = LANGS.index(lang)
            with tempfile.TemporaryFile() as batch:
                for line in (src/f'text_{lang}.txt').open('rb'):
                    h = sha256(line[2:].rstrip(b'\n')).digest()
                    if h[0] < 13 or line[:2] not in (b'1 ', b'2 ', b'3 '):
                        raise ValueError(f'not a training record: {lang}')
                    # Sentence split. Keep the last fold out of the counting model.
                    batch.write((b'v' if h[1]<26 else line[:1])+line[1:])
                batch.seek(0)
                table=Path(stage)/f'bridge_{lang}.idx'
                subprocess.run([exe,str(i),str(ROWS[i]),SUFFIXES[i],table],
                               stdin=batch,check=True)
        for table in Path(stage).glob('bridge_*.idx'):
            table.replace(dst/table.name)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('train',type=Path)
    parser.add_argument('output',type=Path)
    parser.add_argument('--languages',nargs='+',choices=LANGS,default=LANGS)
    args = parser.parse_args()
    train(args.train,args.output,args.languages)
