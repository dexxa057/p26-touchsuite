"""Verify the Android loader's complete output against the pre-packaging assets."""
from hashlib import sha256
from pathlib import Path
import re
import sys

assets = Path(__file__).resolve().parents[1]/'android/assets'
expected = {p.name: sha256(p.read_bytes()).hexdigest() for prefix in ('context','predict','skip','wb','phrases')
            for p in assets.glob(prefix+'_??.idx')}
report = Path(sys.argv[1]).read_text()
assert 'INSTRUMENTATION_CODE: -1' in report
rows = re.findall(r'SECTION (\w+\.idx) ([a-f0-9]{64})', report)
assert len(rows) == len(dict(rows)) == len(expected) == 45
for name, digest in rows:
    assert digest == expected[name], name
error = float(re.search(r'GR74 scores=6912 max_error=(\S+)', report)[1])
assert 0 <= error < .0002
generated = float(re.search(r'GO74 scores=884736 max_error=(\S+)', report)[1])
assert 0 <= generated < .0002
print('ANDROID_SECTIONS_374_OK files=45 scores=6912 max_error=', error, 'generated=884736 max_error=',generated)
