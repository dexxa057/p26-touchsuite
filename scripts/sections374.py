"""Lossless APK-only column packing of directories, context keys and votes."""
from pathlib import Path
import struct
import sys
import zlib

HEADER = struct.Struct('>4s4I')


def layout(b):
    if b[:4] == b'CX74':
        n, base, total = struct.unpack_from('>3I', b, 4)
        return 20 + 4097*8 + n*(7+(base!=total)), total, 3
    if b[:4] in (b'LM74', b'LQ74'):
        n, total, _, net = struct.unpack_from('<4I', b, 12)
        assert net >= 1<<31
        return 32 + (net & 0x7fffffff) + 4097*4 + 6*n + 3*((n+15)//16) + 4, total, 3
    if b[:4] in (b'SK74', b'PC74', b'WB74'):
        return 16 + 4097*4, struct.unpack_from('<I', b, 8)[0], 6
    raise ValueError('Unsupported table')


def ranges(b):
    start, count, width = layout(b)
    if width == 6:
        prefix = [(16, 4097, 4)]
    elif b[:4] == b'CX74':
        n, base, total = struct.unpack_from('>3I', b, 4)
        prefix = [(20, 8194, 4), (20+8*4097, n, 7+(base!=total))]
    else:
        directory = 32+(struct.unpack_from('<I', b, 24)[0] & 0x7fffffff)
        n = struct.unpack_from('<I', b, 12)[0]
        prefix = [(directory, 4097, 4), (directory+4*4097, n, 6)]
    return prefix+[(start, count, width)]


def pack(b):
    columns = bytearray(b)
    spans = ranges(b)
    header = struct.pack('>4sII', b'SC74', len(b), len(spans))
    last = 0
    for start, count, width in spans:
        stop = start+count*width
        assert last <= start < stop <= len(b) <= 8*1024*1024
        columns[start:stop] = b''.join(b[start+i:stop:width] for i in range(width))
        header += struct.pack('>III', start, count, width)
        last = stop
    return header+zlib.compress(columns, 9)


def unpack(b):
    if b[:4] == b'SC74':
        size, n = struct.unpack_from('>II', b, 4)
        assert n in (2, 3) and 8 <= size <= 8*1024*1024
        data = zlib.decompress(b[12+12*n:])
        assert len(data) == size
        raw = bytearray(data)
        spans = list(struct.iter_unpack('>III', b[12:12+12*n]))
        last = 0
        for start, count, width in spans:
            stop = start+count*width
            assert last <= start < stop <= size and 3 <= width <= 8
            for i in range(width):
                raw[start+i:stop:width] = data[start+i*count:start+(i+1)*count]
            last = stop
        assert ranges(raw) == spans
        return bytes(raw)
    magic, size, start, count, width = HEADER.unpack_from(b)
    assert magic == b'SZ74' and width in (3,6)
    assert 8 <= start < start+count*width <= size <= 8*1024*1024
    p = HEADER.size + start
    tail = zlib.decompress(b[p:])
    assert len(tail) == size-start
    raw = bytearray(b[HEADER.size:p]+tail)
    for i in range(width):
        raw[start+i:start+count*width:width] = tail[i*count:(i+1)*count]
    assert layout(raw) == (start, count, width)
    return bytes(raw)


if __name__ == '__main__':
    source = Path(__file__).resolve().parents[1]/'android/assets'
    destination = Path(sys.argv[1])
    if destination.resolve() == source.resolve():
        raise ValueError('Write only to the staging directory')
    for prefix in ('context','predict','skip','wb','phrases'):
        saved = 0
        for lang in 'fr en tr de es it zh ko ja'.split():
            filename = f'{prefix}_{lang}.idx'
            plain = (source/filename).read_bytes()
            packed = pack(plain)
            assert unpack(packed) == plain
            (destination/filename).write_bytes(packed)
            saved += len(plain)-len(packed)
        print(prefix, 'saved', saved)
