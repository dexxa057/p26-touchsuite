"""Offline v3.7.3 distribution checks, including all mmap address ranges."""
from pathlib import Path
from zipfile import ZipFile, ZIP_STORED
import hashlib, math, re, struct
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[1]
dist=root/'dist'
assets=root/'android/assets'
langs='fr en tr de es it zh ko ja'.split()

def directory(b,pos,bits,n):
    size=(1<<bits)+1
    offsets=struct.unpack_from('>'+str(size)+'I',b,pos)
    assert offsets[0]==0 and offsets[-1]==n and all(a<=z for a,z in zip(offsets,offsets[1:]))
    return offsets,pos+size*4

def u24(b,pos):
    return int.from_bytes(b[pos:pos+3],'big')

def context(b):
    magic,n,base,total,w=struct.unpack_from('>4sIIII',b)
    assert magic==b'CX72' and 0<w<65536 and 0<base<=total and 0<n<=total
    buckets,start=directory(b,20,12,n)
    edge=start+10*(n+1)
    strings=edge+3*total
    pool=strings+3*(w+1)
    assert u24(b,start+7)==0 and u24(b,edge-3)==total
    count=0
    for a,z in zip(buckets,buckets[1:]):
        prior=-1
        for i in range(a,z):
            pos=start+10*i
            aux=int.from_bytes(b[pos:pos+7],'big')
            key,k=aux>>4,aux&15
            length=u24(b,pos+17)-u24(b,pos+7)
            assert key>prior and length>=max(1,k) and length-k<=8
            prior=key
            count+=k
    assert count==base
    for word,score in struct.iter_unpack('>HB',memoryview(b)[edge:strings]):
        assert word<w and score>0
    assert u24(b,strings)==0 and u24(b,pool-3)==len(b)-pool
    for i in range(strings,pool-3,3):
        assert b[pool+u24(b,i):pool+u24(b,i+3)].decode('utf-8')
    return base,total

def lexicon(b):
    magic,n,rich=struct.unpack_from('>4sII',b)
    assert magic==b'TL72' and sum(struct.unpack_from('>64I',b,12))==n
    buckets,offset=directory(b,268,16,n)
    for a,z in zip(buckets,buckets[1:]):
        prior=-1
        for i in range(a,z):
            raw=struct.unpack_from('>Q',b,offset+8*i)[0]
            assert raw>>16>prior and raw&63
            prior=raw>>16
    pos=offset+8*n
    starts,pool=directory(b,pos,16,len(b)-pos-4*65537)
    count=0
    for a,z in zip(starts,starts[1:]):
        while a<z:
            lang,freq,size=struct.unpack_from('>BBB',b,pool+a)
            assert lang<6 and freq>0 and size>0
            b[pool+a+3:pool+a+3+size].decode()
            a+=3+size
            count+=1
        assert a==z
    assert count==rich

def words(b,lang):
    magic,n=struct.unpack_from('>4sI',b)
    assert magic==b'WD73' and 18000<=n<=(36000 if lang<6 else 22000)
    pos=8
    for _ in range(n):
        freq,flags,size=struct.unpack_from('>BBB',b,pos)
        assert freq>0 and size&127
        pos+=3
        word=b[pos:pos+(size&127)].decode().lower()
        pos+=size&127
        if flags&128:
            length=b[pos]
            assert word==b[pos+1:pos+1+length].decode()
            pos+=1+length
        if size&128:
            length=b[pos]
            word=b[pos+1:pos+1+length].decode('ascii')
            pos+=1+length
        assert 1<=len(word)<=24 and word.isascii() and word.isalpha() and word.islower()
    assert pos==len(b)
    return n

def rank(b):
    magic,n,margin=struct.unpack_from('>4sIf',b)
    assert magic==b'GB72' and n==36 and 0<=margin<=1 and len(b)==12+67*n
    for pos in range(12,len(b),67):
        for feature,cut in struct.iter_unpack('>Bf',b[pos:pos+35]):
            assert feature<21 and math.isfinite(cut)
        assert all(math.isfinite(x) for x in struct.unpack_from('>8f',b,pos+35))

def dialogue(b):
    magic,n,p,v=struct.unpack_from('>4sIII',b)
    assert magic==b'DG73' and 0<n<=p<65536 and 0<v<65536
    prior=-1
    count=0
    start=16+11*n
    for k,j,size in struct.iter_unpack('>QHB',memoryview(b)[16:start]):
        assert k>prior and j==count and 1<=size<=12
        prior=k
        count+=size
    assert count==p
    strings=start+3*p
    for word,score in struct.iter_unpack('>HB',memoryview(b)[start:strings]):
        assert word<v and score>0
    pool=strings+3*(v+1)
    assert u24(b,strings)==0 and u24(b,pool-3)==len(b)-pool
    for i in range(strings,pool-3,3):
        assert b[pool+u24(b,i):pool+u24(b,i+3)].decode()

def net(b):
    magic,n,w,mix,margin=struct.unpack_from('>4sIIff',b)
    assert magic==b'NN73' and n==31 and w==16 and 0<=mix<=1 and 0<=margin<=4
    pos=20
    for count in (w*(n+1),w+1):
        scale=struct.unpack_from('>f',b,pos)[0]
        assert math.isfinite(scale) and scale>0
        pos+=4+count
    assert pos==len(b)

assert (dist/'P26TouchSuite.apk').stat().st_size<40000000
with ZipFile(dist/'P26TouchSuite.apk') as apk:
    assert apk.testzip() is None and len(apk.namelist())==len(set(apk.namelist()))
    filenames={f'{part}_{lang}.idx' for lang in langs for part in ('context','words','rank','net','dialog')}
    filenames.update({'p26-touchd','bigrams_multilang.tsv','ngrams_v36.bin','lexicon.idx'})
    filenames.update(f.name for f in assets.glob('*.txt'))
    assert {name[7:] for name in apk.namelist() if name.startswith('assets/')}==filenames
    for name in filenames:
        path='assets/'+name
        assert (assets/name).read_bytes()==apk.read(path)
        if name.endswith(('.idx','.bin')): assert apk.getinfo(path).compress_type==ZIP_STORED
    lexicon(apk.read('assets/lexicon.idx'))
    base=total=0
    for i,lang in enumerate(langs):
        net(apk.read('assets/net_'+lang+'.idx'))
        dialogue(apk.read('assets/dialog_'+lang+'.idx'))
        rank(apk.read('assets/rank_'+lang+'.idx'))
        n=words(apk.read('assets/words_'+lang+'.idx'),i)
        a,b=context(apk.read('assets/context_'+lang+'.idx'))
        print(lang,n,a,b,flush=True)
        base+=a
        total+=b
    assert base==1041637
    so=apk.read('lib/arm64-v8a/libp26swipe.so')
    assert so[:4]==b'\x7fELF' and struct.unpack_from('<H',so,18)[0]==183
    assert b'Java_com_zinwa_p26touch_CompactWords_build' in so
    assert b'Java_com_zinwa_p26touch_CompactWords_compatible' in so
    for method in ('shortlist','expandTemplates'):
        assert ('Java_com_zinwa_p26touch_GlideDecoder_'+method).encode() in so
    with ZipFile(dist/'P26-TouchSuite-Magisk.zip') as mod:
        assert apk.read('assets/p26-touchd')==(dist/'p26-touchd').read_bytes()==mod.read('system/bin/p26-touchd')
        assert b'version=v3.7.3\nversionCode=18' in mod.read('module.prop')
    for line in (dist/'SHA256SUMS.txt').read_text().splitlines():
        digest,name=line.split()
        assert hashlib.sha256((dist/name).read_bytes()).hexdigest()==digest
    print('APK, UTF-8, offsets, trees, ARM64, daemon and checksums verified. Edges',total)

# Compare named format arguments in every translation before shipping an update dialog.
translations=sorted((root/'android/res').glob('values*/updates.xml'))
assert len(translations)==9
reference=None
for resource in translations:
    entries=ET.parse(resource).getroot().findall('string')
    fields={node.attrib['name']:sorted(re.findall(r'%\d+\$[a-z]',node.text)) for node in entries}
    assert len(entries)==len(fields) and all(node.text.strip() for node in entries)
    if reference is None: reference=fields
    assert fields==reference,resource
manifest=ET.parse(root/'android/AndroidManifest.xml').getroot()
attr='{http://schemas.android.com/apk/res/android}'
assert manifest.get(attr+'versionName')=='3.7.3' and manifest.get(attr+'versionCode')=='18'
permissions={p.get(attr+'name') for p in manifest.findall('uses-permission')}
assert {'android.permission.INTERNET','android.permission.REQUEST_INSTALL_PACKAGES'}<=permissions
provider,=[p for p in manifest.findall('application/provider') if p.get(attr+'name')=='.UpdateApkProvider']
assert provider.get(attr+'exported')=='false' and provider.get(attr+'grantUriPermissions')=='true'
assert provider.get(attr+'authorities')=='com.zinwa.p26touch.updates'
print('Update permissions, provider and nine locales verified')
