"""Offline release checks for all mapped tables, the ARM64 filter and the daemon."""
import struct
from pathlib import Path
from zipfile import ZipFile, ZIP_STORED

root=Path(__file__).resolve().parents[1]
dist=root/'dist'
assets=root/'android/assets'

def offsets(b,pos,n,maximum):
    last=0
    for i,(value,) in enumerate(struct.iter_unpack('>I',b[pos:pos+4*(n+1)])):
        assert value==0 if i==0 else last<value<=maximum
        last=value
    assert last==maximum

def sorted_keys(b,pos,n):
    last=-(1<<63)-1
    for (value,) in struct.iter_unpack('>q',b[pos:pos+8*n]):
        assert value>last
        last=value

def validate(data):
    b=memoryview(data)
    magic,n,pairs,words=struct.unpack_from('>4sIII',b)
    assert magic==b'NX71' and 0<words<=65535 and n<=pairs
    sorted_keys(b,16,n)
    offsets(b,16+8*n,n,pairs)
    edge=20+12*n
    strings=edge+3*pairs
    for v,w in struct.iter_unpack('>BH',b[edge:strings]):
        assert v and w<words
    pool=strings+4*(words+1)
    offsets(b,strings,words,len(data)-pool)
    data[pool:].decode()
    return pairs

with ZipFile(dist/'P26TouchSuite.apk') as package:
    if 'assets/lexicon.idx' in package.namelist():
        import runpy
        runpy.run_path(str(root/'tests/assets372.py'))
        raise SystemExit(0)

total=0
with ZipFile(dist/'P26TouchSuite.apk') as apk:
    assert apk.testzip() is None
    for f in assets.iterdir():
        if f.suffix not in ('.idx','.bin','.tsv','.txt') and f.name!='p26-touchd': continue
        path='assets/'+f.name
        data=apk.read(path)
        assert f.read_bytes()==data,f.name
        if f.suffix in ('.idx','.bin'): assert apk.getinfo(path).compress_type==ZIP_STORED
        if f.name.startswith('next_'): total+=validate(data)
        if f.name=='tail.idx':
            magic,n,rich=struct.unpack_from('>4sII',data)
            assert magic==b'TL71' and sum(struct.unpack_from('>64I',data,12))==n
            sorted_keys(data,268,n)
            off=268+10*n
            for i in range(rich):
                lang,freq,size=struct.unpack_from('>BBB',data,off)
                assert lang<6 and size>0
                data[off+3:off+3+size].decode()
                off+=3+size
            assert off==len(data)
    assert total==2648679
    so=apk.read('lib/arm64-v8a/libp26swipe.so')
    assert so[:4]==b'\x7fELF' and struct.unpack_from('<H',so,18)[0]==183
    assert b'Java_com_zinwa_p26touch_GlideDecoder_shortlist' in so
    daemon=apk.read('assets/p26-touchd')
    with ZipFile(dist/'P26-TouchSuite-Magisk.zip') as mod:
        assert daemon==(dist/'p26-touchd').read_bytes()==mod.read('system/bin/p26-touchd')
        assert b'version=v3.7.1\nversionCode=16' in mod.read('module.prop')
print('APK assets, offsets, ARM64 and daemon verified, edges',total)
