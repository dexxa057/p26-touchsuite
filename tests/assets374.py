"""Offline v3.8.4 distribution checks, including all mmap address ranges."""
from pathlib import Path
from zipfile import ZipFile, ZIP_STORED, ZIP_DEFLATED
import hashlib, math, re, struct, runpy
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[1]
dist=root/'dist'
assets=root/'android/assets'
langs='fr en tr de es it zh ko ja'.split()
codec=runpy.run_path(str(root/'scripts/compact374.py'))

sections=runpy.run_path(str(root/'scripts/sections374.py'))

def directory(b,pos,bits,n):
    size=(1<<bits)+1
    offsets=struct.unpack_from('>'+str(size)+'I',b,pos)
    assert offsets[0]==0 and offsets[-1]==n and all(a<=z for a,z in zip(offsets,offsets[1:]))
    return offsets,pos+size*4

def u24(b,pos):
    return int.from_bytes(b[pos:pos+3],'big')

def context(b):
    plain=codec['unpack_context'](b)
    assert codec['compact_context'](plain)==b
    b=plain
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

def lexicon(b,keys):
    plain=codec['merge_lexicon'](b,keys)
    assert codec['split_lexicon'](plain)==(b,keys)
    b=plain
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

def memory380(b,language):
    magic,rows,length,code=struct.unpack_from('>4sIII',b)
    assert magic==b'DL80' and code==language and 0<rows<=200000
    pool=16+24*rows
    assert pool+length==len(b) and b[pool]==0 and 1<length<1<<24
    offsets=set()
    pos=pool+1
    while pos<len(b):
        offsets.add(pos-pool)
        n=b[pos]
        assert 1<=n<=64 and pos+n<len(b)
        assert b[pos+1:pos+1+n].decode('utf-8').strip()
        pos+=1+n
    last=-1
    for key,count,a,z,first,second in struct.iter_unpack('>QIIIHH',memoryview(b)[16:pool]):
        assert last<key and 0<first<=count and second<=count
        assert (a&0xffffff) in offsets
        assert ((z&0xffffff) in offsets) if second else z==0
        last=key
    return rows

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

def sequence(b):
    assert struct.unpack_from('<4s7I',b)==(b'GR74',9,1536,32,48,8,4096,17920)
    p=32
    for _ in range(9):
        keys=list(struct.iter_unpack('<IH',b[p:p+6*1535]))
        assert sorted(i for k,i in keys)==list(range(1,1536))
        assert all(x[0]<y[0] for x,y in zip(keys,keys[1:]))
        p+=6*1535
    assert b[p:p+2]==bytes(2)
    p+=2
    for n in (17920,13824):
        assert all(0<s<10 for (s,) in struct.iter_unpack('<f',b[p:p+4*n]))
        p+=36*n
    assert len(b)==p+4*(13824+144*(33+49)+32*49)
    assert all(-100<x<100 for (x,) in struct.iter_unpack('<f',b[p:]))


def shortlist(b,expected_width=64):
    magic,width,trees,total=struct.unpack_from('<4sIII',b)
    assert magic==b'SR74' and width==expected_width and 0<trees<=256 and trees<=total<=127*trees
    p=16
    for _ in range(trees):
        size=b[p]
        p+=1
        assert 1<=size<=127
        def walk(i):
            assert 0<=i<size
            column,delta,value=struct.unpack_from('<BBf',b,p+6*i)
            assert math.isfinite(value)
            if column==255:
                assert delta==0
                return i+1
            assert column<width and delta>1
            assert walk(i+1)==i+delta
            return walk(i+delta)
        assert walk(0)==size
        p+=6*size
    assert p==len(b)==16+trees+6*total

def prediction(b):
    plain=codec['unpack_prediction'](b)
    assert codec['compact_prediction'](plain)==b
    b=plain
    magic,v,n,k,e,w,net,raw=struct.unpack_from('<4s7I',b)
    assert magic in (b'LM74',b'LQ74') and 16<=n<=2048 and n<=v<=16000 and n<=w<=65535
    assert 0<k<=e<=3*k
    ids=list(struct.iter_unpack('<QH',memoryview(b)[32:32+10*v]))
    assert ids==sorted(ids) and len({h for h,i in ids})==v
    assert sorted(i for h,i in ids)==list(range(v))
    p=32+((10*v+3)&~3)
    def scales(pos,size):
        assert all(math.isfinite(x) and x>0 for x in struct.unpack_from('<'+str(size)+'f',b,pos))
    scales(p,v)
    p+=4*v
    assert all(x&15<15 and x>>4<15 for x in memoryview(b)[p:p+20*v])
    p+=20*v
    for width,height in ((280,160),(160,80),(80,n)):
        assert all(math.isfinite(x) for x in struct.unpack_from('<'+str(height)+'f',b,p))
        scales(p+4*height,height)
        p+=(width+8)*height
    assert p==32+net
    dirs=struct.unpack_from('<4097I',b,p)
    assert dirs[0]==0 and dirs[-1]==k
    p+=4*4097
    count=0
    for left,right in zip(dirs,dirs[1:]):
        assert left<=right
        prev=-1
        for i in range(left,right):
            key,meta,_,after=struct.unpack_from('<IIII',b,p+8*i)
            assert key>prev and (meta&0xfffff)==count and 1<=((after&0xfffff)-count)<=3
            assert meta&0xf00000
            prev=key
            count=after&0xfffff
    assert count==e
    p+=8*(k+1)
    for word,score in struct.iter_unpack('<HB',memoryview(b)[p:p+3*e]):
        assert 2<=word<w and score>0
    p+=3*e
    start=p+3*(w+1)
    assert len(b)==start+raw
    off=[int.from_bytes(b[i:i+3],'little') for i in range(p,start,3)]
    assert off[0]==0 and off[-1]==raw
    words=[b[start+l:start+r].decode() for l,r in zip(off,off[1:])]
    assert words[:2]==['','^'] and len(set(words))==w
    return k,e,words

def phrases(b,vocabulary,wb=False,skip=False):
    magic,base,rows,w=struct.unpack_from('<4s3I',b)
    assert magic==(b'SK74' if skip else b'WB74' if wb else b'PC74') and base==len(vocabulary) and base<=w<65536 and 0<rows<=500000
    directory=struct.unpack_from('<4097I',b,16)
    assert directory[0]==0 and directory[-1]==rows
    start=16+4097*4
    for left,right in zip(directory,directory[1:]):
        assert left<=right
        previous=-1
        for i in range(left,right):
            pos=start+6*i
            key=int.from_bytes(b[pos:pos+3],'little')
            word=struct.unpack_from('<H',b,pos+3)[0]
            assert key>=previous and 2<=word<w
            if key!=previous:
                options=set()
                previous=key
            assert word not in options and len(options)<(3 if wb else 2)
            options.add(word)
    offsets=start+6*rows
    raw=offsets+3*(w-base+1)
    positions=[int.from_bytes(b[i:i+3],'little') for i in range(offsets,raw,3)]
    assert positions[0]==0 and positions[-1]==len(b)-raw
    forms=set(vocabulary)
    for a,z in zip(positions,positions[1:]):
        assert a<z
        word=b[raw+a:raw+z].decode()
        assert word and not any(c.isspace() for c in word) and word not in forms
        forms.add(word)
        vocabulary.append(word)
    assert len(forms)==w
    return rows,w-base

def output_tables(data, forms, bias):
    head, languages, size, length = struct.unpack_from('<4s3I',forms)
    assert (head,languages,size)==(b'GO74',9,1536)
    raw=16+3*(languages*size+1)
    offsets=[int.from_bytes(forms[k:k+3],'little') for k in range(16,raw,3)]
    assert offsets[0]==0 and offsets[-1]==length==len(forms)-raw
    header,n,*starts=struct.unpack_from('<4sI10I',bias)
    assert header==b'OB74' and n==9 and starts[0]==48 and starts[-1]==len(bias)
    for l in range(n):
        table=[]
        for i in range(size):
            pos=l*size+i
            a,b=offsets[pos:pos+2]
            assert 0<=b-a<=128 and (a==b)==(i==0)
            word=forms[raw+a:raw+b].decode()
            assert not any(c.isspace() for c in word)
            if not i:continue
            h=2166136261
            for (unit,) in struct.iter_unpack('<H',word.encode('utf-16le')):
                h=((h^unit)*16777619)&0xffffffff
            table.append((h^(h>>16),i))
        p=32+6*l*(size-1)
        assert sorted(table)==list(struct.iter_unpack('<IH',data[p:p+len(table)*6]))
        directory=struct.unpack_from('<4097I',bias,starts[l])
        base=starts[l]+4097*4
        assert directory[0]==0 and base+5*directory[-1]==starts[l+1]
        for a,b in zip(directory,directory[1:]):
            assert a<=b
            last=-1
            for j in range(a,b):
                p=base+5*j
                entry=int.from_bytes(bias[p:p+5],'little')
                tag=entry>>20
                key=entry&0xfffff
                assert key>=last and tag<65536 and 0<(tag&2047)<size
                if key!=last:
                    codes=set()
                    last=key
                assert tag&2047 not in codes and len(codes)<3
                codes.add(tag&2047)

assert 50_000_000 <= (dist/'P26TouchSuite.apk').stat().st_size < 100_000_000
with ZipFile(dist/'P26TouchSuite.apk') as apk:
    assert apk.testzip() is None and len(apk.namelist())==len(set(apk.namelist()))
    filenames={f'{part}_{lang}.idx' for lang in langs for part in ('context','words','rank','net','dialog','dialogue','predict','phrases','wb','skip')}
    dialogue383=runpy.run_path(str(root/'scripts/dialogue383.py'))
    for i,lang in enumerate(langs):
        subword='subword_'+lang+'.idx'
        filenames.add(subword)
        table=apk.read('assets/'+subword)
        magic,l,count=struct.unpack_from('>4sII',table)
        assert magic==b'SW84' and l==i and 0<count<=128000
        dirs,begin=directory(table,12,12,count)
        pool=begin+count*15
        offsets=set()
        pos=pool
        while pos<len(table):
            offsets.add(pos-pool)
            assert 0<table[pos]<=48
            table[pos+1:pos+1+table[pos]].decode()
            pos+=table[pos]+1
        assert pos==len(table)
        last=-1
        for row,(key,off,q,n,wins) in enumerate(struct.iter_unpack('>QIBBB',table[begin:pool])):
            slot=key>>52
            assert last<=key and dirs[slot]<=row<dirs[slot+1] and off in offsets and q and n>=2
            last=key
        name='residual_'+lang+'.idx'
        filenames.add(name)
        data=apk.read('assets/'+name)
        magic,l,count=struct.unpack_from('>4sII',data)
        assert magic==b'RS83' and l==i and 0<count<=32768
        base=12+count*13
        assert base<len(data)<base+1048576
        prev=-1
        for p in range(12,base,13):
            key,score,support=struct.unpack_from('>QBB',data,p)
            assert prev<=key and score and support>=2
            prev=key
            offset=base+(int.from_bytes(data[p+10:p+13],'big')&0xfffff)
            n=data[offset]
            assert 0<n<=48 and offset+1+n<=len(data)
            word=data[offset+1:offset+1+n].decode('utf-8')
            assert word.isprintable() and len(word.split())==1
    filenames.update({'tailkeys.idx','bridge_rank.idx','route.idx'})
    filenames.update('bridge_'+lang+'.idx' for lang in langs)
    for i,lang in enumerate(langs):
        fn=f'turns_{lang}.idx'
        filenames.add(fn)
        turns=apk.read('assets/'+fn)
        magic,l,n=struct.unpack_from('>4sII',turns)
        assert magic==b'TR82' and i==l and 0<n<=16000
        blob=12+12*n
        assert blob<len(turns)<=blob+65535
        last=-1
        for pos in range(12,blob,12):
            key,score,support,off=struct.unpack_from('>QBBH',turns,pos)
            assert last<key and support>=2 and score>=112
            last=key
            length=turns[blob+off]
            assert 0<length<=48 and blob+off+1+length<=len(turns)
            assert not any(c.isspace() for c in turns[blob+off+1:blob+off+1+length].decode())
    route=apk.read('assets/route.idx')
    magic,n=struct.unpack_from('>4sI',route)
    assert magic==b'LI81' and 0<n<=60000 and len(route)==8+14*n
    keys=[struct.unpack_from('>Q',route,8+14*i)[0] for i in range(n)]
    assert keys==sorted(set(keys))
    raw=apk.read('assets/bridge_rank.idx')
    assert struct.unpack_from('<4sII',raw)==(b'BR81',24,12)
    weights=struct.unpack('<313f',raw[12:])
    assert all(math.isfinite(v) and abs(v)<=100 for v in weights)
    for i,lang in enumerate(langs):
        table=apk.read('assets/bridge_'+lang+'.idx')
        magic,language,n,header=struct.unpack_from('>4sIII',table)
        assert magic==b'BR81' and i==language and 0<n<=100000 and header<=2048
        start=16+header
        table[16:start].decode('utf-8')
        pool=start+14*n
        prev=-1
        for offset in range(start,pool,14):
            key,packed,support=struct.unpack_from('>QIH',table,offset)
            assert prev<key and support>=2
            prev=key
            word=pool+(packed>>8)
            assert word<len(table) and 0<table[word]<=60 and word+table[word]+1<=len(table)
            assert table[word+1:word+1+table[word]].decode('utf-8').isprintable()

    hybrid=(assets/'rerank_shared.idx').exists()
    assert hybrid
    if hybrid:
        packer=runpy.run_path(str(root/'scripts/pack_hybrid375.py'))
        for code in ('shared','it'):
            key=f'rerank_{code}.idx'
            filenames.add(key)
            blob=apk.read('assets/'+key)
            packer['validate'](code,blob)
            shortlist(blob,112)
    filenames.update({'shortlist.idx','sequence.idx','outputs.idx','output_bias.idx'})
    output_tables(*(apk.read('assets/'+name+'.idx') for name in ('sequence','outputs','output_bias')))
    sequence(apk.read('assets/sequence.idx'))
    shortlist(apk.read('assets/shortlist.idx'))
    filenames.update({'p26-touchd','bigrams_multilang.tsv','ngrams_v36.bin','lexicon.idx'})
    assert b'UNICODE LICENSE V3' in apk.read('assets/UNICODE-LICENSE.txt')
    filenames.add('emoji_search.dat')
    assert struct.unpack_from('>4sI',apk.read('assets/emoji_search.dat'))==(b'EM84',1926)
    emoji = apk.read('assets/emoji.txt').decode('utf-8').splitlines()
    assert len(emoji) == 1926 and {line.split('\t')[0] for line in emoji} == set("123456789")
    forms = [form for line in emoji for form in line.split('\t')[1].split(' ')]
    assert len(forms) == len(set(forms)) == 3944 and '' not in forms
    filenames.update(f.name for f in assets.glob('*.txt'))
    assert {name[7:] for name in apk.namelist() if name.startswith('assets/')}==filenames
    for name in filenames:
        path='assets/'+name
        encoded=apk.read(path)
        if name.startswith(('context_', 'predict_', 'skip_', 'wb_', 'phrases_')):
            plain=sections['unpack'](encoded)
        elif name.startswith('dialogue_'):
            plain=dialogue383['unpack'](encoded)
        else:
            plain=encoded
        assert (assets/name).read_bytes()==plain
        if name.endswith(('.idx','.bin')):
            method=ZIP_DEFLATED if name.startswith('words_') or name=='lexicon.idx' or (hybrid and name=='outputs.idx') else ZIP_STORED
            assert apk.getinfo(path).compress_type==method,name
    lexicon(apk.read('assets/lexicon.idx'),apk.read('assets/tailkeys.idx'))
    base=total=memories=0
    for i,lang in enumerate(langs):
        net(apk.read('assets/net_'+lang+'.idx'))
        memories+=memory380(dialogue383['unpack'](apk.read('assets/dialogue_'+lang+'.idx')),i)
        dialogue(apk.read('assets/dialog_'+lang+'.idx'))
        rank(apk.read('assets/rank_'+lang+'.idx'))
        n=words(apk.read('assets/words_'+lang+'.idx'),i)
        a,b=context(sections['unpack'](apk.read('assets/context_'+lang+'.idx')))
        rows,votes,vocabulary=prediction(sections['unpack'](apk.read('assets/predict_'+lang+'.idx')))
        extra,forms=phrases(sections['unpack'](apk.read('assets/phrases_'+lang+'.idx')),vocabulary)
        added,novel=phrases(sections['unpack'](apk.read('assets/wb_'+lang+'.idx')),vocabulary,True)
        gapped,oov=phrases(sections['unpack'](apk.read('assets/skip_'+lang+'.idx')),vocabulary,skip=True)
        print(lang,n,a,b,rows,votes,extra,forms,added,novel,gapped,oov,flush=True)
        base+=a
        total+=b
    assert base==1041637 and memories==603004
    voice=apk.read('lib/arm64-v8a/libp26dictation.so')
    assert voice[:4]==b'\x7fELF' and struct.unpack_from('<H',voice,18)[0]==183
    assert b'Java_com_zinwa_p26touch_OfflineVoice_decode' in voice
    assert b'/Users/' not in voice and bytes(root) not in voice
    assert 'assets/WHISPER-LICENSE.txt' in apk.namelist()
    so=apk.read('lib/arm64-v8a/libp26swipe.so')
    assert so[:4]==b'\x7fELF' and struct.unpack_from('<H',so,18)[0]==183
    assert b'Java_com_zinwa_p26touch_ModelData_expand' in so
    assert b'Java_com_zinwa_p26touch_ModelData_expandColumns' in so
    assert b'Java_com_zinwa_p26touch_SequenceModel_evaluate' in so
    assert b'Java_com_zinwa_p26touch_WindowModel_logits' in so
    assert b'Java_com_zinwa_p26touch_CompactWords_build' in so
    assert b'Java_com_zinwa_p26touch_CompactWords_compatible' in so
    for method in ('shortlist','expandTemplates'):
        assert ('Java_com_zinwa_p26touch_GlideDecoder_'+method).encode() in so
    with ZipFile(dist/'P26-TouchSuite-Magisk.zip') as mod:
        assert apk.read('assets/p26-touchd')==(dist/'p26-touchd').read_bytes()==mod.read('system/bin/p26-touchd')
        assert b'version=v3.8.4\nversionCode=31' in mod.read('module.prop')
    for line in (dist/'SHA256SUMS.txt').read_text().splitlines():
        digest,name=line.split()
        assert hashlib.sha256((dist/name).read_bytes()).hexdigest()==digest
    print('APK, UTF-8, offsets, trees, ARM64, daemon and checksums verified. Edges',total)

# Compare named format arguments in every translation before shipping an update dialog.
translations=sorted((root/'android/res').glob('values*/updates.xml'))
assert len(translations)==9
reference=None
tools_names=None
for resource in translations:
    tools={node.attrib['name']:node.text for node in ET.parse(resource.with_name('tools.xml')).getroot().findall('string')}
    if tools_names is None: tools_names=set(tools)
    assert set(tools)==tools_names and all(v.strip() for v in tools.values()),resource
    assert len(tools['tasks380'].split(' · '))==4 and len(tools['themes380'].split(' · '))==3,resource
    profile=ET.parse(resource.with_name('strings.xml')).getroot().findall("string[@name='hybrid_ranking']")
    assert len(profile)==1 and profile[0].text.endswith('(TR · DE · ES · IT)'),resource
    entries=ET.parse(resource).getroot().findall('string')
    fields={node.attrib['name']:sorted(re.findall(r'%\d+\$[a-z]',node.text)) for node in entries}
    assert len(entries)==len(fields) and all(node.text.strip() for node in entries)
    if reference is None: reference=fields
    assert fields==reference,resource
manifest=ET.parse(root/'android/AndroidManifest.xml').getroot()
attr='{http://schemas.android.com/apk/res/android}'
assert (manifest.get(attr+'versionName'),manifest.get(attr+'versionCode'))==('3.8.4','31')
permissions={p.get(attr+'name') for p in manifest.findall('uses-permission')}
assert {'android.permission.INTERNET','android.permission.REQUEST_INSTALL_PACKAGES'}<=permissions
provider,=[p for p in manifest.findall('application/provider') if p.get(attr+'name')=='.UpdateApkProvider']
assert provider.get(attr+'exported')=='false' and provider.get(attr+'grantUriPermissions')=='true'
assert provider.get(attr+'authorities')=='com.zinwa.p26touch.updates'
assert 'moe.shizuku.manager.permission.API_V23' in permissions
assert 'android.permission.INTERACT_ACROSS_USERS_FULL' not in permissions
assert manifest.find('application').get(attr+'name')=='.TouchApplication'
shizuku,=[p for p in manifest.findall('application/provider') if p.get(attr+'name')=='rikka.shizuku.ShizukuProvider']
assert shizuku.get(attr+'permission')=='android.permission.INTERACT_ACROSS_USERS_FULL'
assert shizuku.get(attr+'authorities')=='com.zinwa.p26touch.shizuku'
assert shizuku.get(attr+'exported')=='true' and shizuku.get(attr+'multiprocess')=='false'
assert not any(s.get(attr+'name','').endswith('TouchStarter') for s in manifest.findall('application/service'))
for path in translations:
    labels=ET.parse(path.with_name('strings.xml')).getroot().findall("string")
    assert {s.get('name') for s in labels if s.text and 'Shizuku' in s.text and s.get('name').startswith('shiz_')}=={
        'shiz_'+k for k in ('open','authorized','grant','starting','restart','standby','retry','start')},path
with ZipFile(dist/'P26TouchSuite.apk') as apk:
    dex=apk.read('classes.dex')
    for symbol in (b'Lrikka/shizuku/ShizukuProvider;',b'Lrikka/shizuku/Shizuku;',
                   b'Lcom/zinwa/p26touch/TouchStarter;',b'Lcom/zinwa/p26touch/ShizukuControl;',
                   b'Lcom/zinwa/p26touch/ShizukuReconnect;',b'rikka.shizuku.intent.action.REQUEST_BINDER'):
        assert symbol in dex,symbol
    assert b'/data/local/tmp/rish' not in dex
    assert apk.getinfo('assets/p26-touchd').compress_type==ZIP_DEFLATED
    assert b'RikkaW' in apk.read('assets/SHIZUKU-LICENSE.txt')
print('Shizuku provider, binder classes, launcher and localized controls verified')
print('Update permissions, provider and nine locales verified')
