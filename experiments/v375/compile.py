"""Compile the isolated Android experiment through zipalign, without keys or signing."""
from hashlib import sha256
from pathlib import Path
import subprocess, sys, zipfile
from overlay import overlay

def compile_unsigned(home):
    overlay(home)
    source=home/'candidate'
    scripts=source/'scripts'
    start=(scripts/'build.sh').read_text().split('echo "==> [3/4]')[0]
    assert 'zipalign' in start and 'apksigner' not in start and 'keytool' not in start
    # The experimental package never touches the release directory or keys.
    start=start[:start.index('# Keep development keystore')] + start[start.index('echo "==> [1/4]'):]
    dest=source/'dist'/'v375-experimental-unsigned.apk'
    trial=scripts/'unsigned375.sh'
    trial.write_text(start+'cp "$WORK_DIR/aligned.apk" "$DIST_DIR/v375-experimental-unsigned.apk"\n')
    subprocess.run(['bash',str(trial)],cwd=source,check=True)
    with zipfile.ZipFile(dest) as z:
        assert not z.testzip()
        assert z.read('assets/rerank.idx')==(home/'fits'/'candidate.fr75').read_bytes()
        assert b'FinalRanker;' in z.read('classes.dex')
    print(dest.name,dest.stat().st_size,sha256(dest.read_bytes()).hexdigest())

if __name__=='__main__':compile_unsigned(Path(sys.argv[1]).resolve())
