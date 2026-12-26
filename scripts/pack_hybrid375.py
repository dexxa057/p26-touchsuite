"""Install the two frozen SR74 ensembles for the v3.7.5 hybrid."""
from hashlib import sha256
from pathlib import Path
import struct
import sys

DIGESTS = {
    'shared': '8b865a37e7ed2dcac4aae4f04f220244a377a92446ad8b3ac615deba9745c4e8',
    'it': 'dc39549a05c3161f4d8dd0aefb304c30a0f742e458a7a51edf091743c94bf0bc',
}


def validate(name, blob):
    if sha256(blob).hexdigest() != DIGESTS[name]:
        raise ValueError(f'Unexpected model for {name}')
    magic, width, count, nodes = struct.unpack_from('<4sIII', blob)
    if (magic,width,count) != (b'SR74',112,112) or len(blob) != 16+count+6*nodes:
        raise ValueError('Unexpected tree layout')


if __name__ == '__main__':
    source = Path(sys.argv[1])
    target = Path(__file__).resolve().parents[1]/'android/assets'
    models = {k:(source/(k+'.idx')).read_bytes() for k in DIGESTS}
    for name, blob in models.items():
        validate(name,blob)
    for name, blob in models.items():
        (target/f'rerank_{name}.idx').write_bytes(blob)
