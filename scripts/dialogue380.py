"""Rebuild DL80 from the nine normalized training partitions produced by prepare374."""
from hashlib import sha256
from pathlib import Path
import subprocess,sys,tempfile
src,dst=map(Path,sys.argv[1:])
langs='fr en tr de es it zh ko ja'.split()
# Shared byte budget, fewer unique histories in the smaller corpora.
sizes=[87000,115000,77000,82000,70000,77000,43000,17000,47000]
with tempfile.TemporaryDirectory() as work:
    exe=Path(work)/'train'
    subprocess.run(['c++','-O3','-ffp-contract=off','-std=c++17',str(Path(__file__).with_suffix('.cpp')),'-o',exe],check=True)
    for i,lang in enumerate(langs):
        with tempfile.TemporaryFile() as batch:
            for line in (src/f'text_{lang}.txt').open('rb'):
                h=sha256(line[2:].rstrip(b'\n')).digest()
                if h[0]<13 or line[:2] not in (b'1 ',b'2 ',b'3 '):
                    raise ValueError(f'not a training record: {lang}')
                batch.write((b'v' if h[1]<16 else b't')+line[1:])
            batch.seek(0)
            subprocess.run([exe,str(i),str(sizes[i]),dst/f'dialogue_{lang}.idx'],stdin=batch,check=True)
