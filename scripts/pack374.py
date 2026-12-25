"""Pack the residual model + int8 neural predictor. Source CX72 files are
read from the v3.7.3 checkout, not from the output directory."""
import struct, math, sys, itertools
from pathlib import Path
import numpy as np
from train_lm import ASSETS, LANGS

def core(src,lang):
    name=f'context_{lang}.idx'
    b=(src/name).read_bytes()
    magic,n,c,t,w=struct.unpack_from('>4s4I',b)
    assert magic==b'CX72'
    start=20+4097*4
    edges=start+10*(n+1)
    strings=edges+3*t
    pool=strings+3*(w+1)
    def u24(i):return i.to_bytes(3,'big')
    def off(i):return int.from_bytes(b[i:i+3],'big')
    vocab=[b[pool+off(i):pool+off(i+3)] for i in range(strings,pool-3,3)]
    lexical=[len(s.decode())>1 for s in vocab]
    index,data,words,offsets=bytearray(),bytearray(),bytearray(),bytearray()
    remap={}
    directory=[0]
    for first,last in zip(struct.unpack_from('>4096I',b,20),struct.unpack_from('>4096I',b,24)):
        for i in range(first,last):
            pos=start+10*i
            size=b[pos+6]&15
            a=edges+3*off(pos+7)
            end=a+3*size
            # Keep all core transitions, Korean coverage and lexical CJK.
            if lang=='ko' or (lang in ('ja','zh') and lexical[int.from_bytes(b[a:a+2],'big')]):
                end=edges+3*off(pos+17)
            if end==a:continue
            index+=b[pos:pos+7]+u24(len(data)//3)
            for x,score in struct.iter_unpack('>HB',memoryview(b)[a:end]):
                if x not in remap:
                    remap[x]=len(remap)
                    offsets+=u24(len(words))
                    words+=vocab[x]
                data+=struct.pack('>HB',remap[x],score)
        directory.append(len(index)//10)
    index+=bytes(7)+u24(len(data)//3)
    offsets+=u24(len(words))
    header=struct.pack('>4sIIII4097I',magic,directory[-1],c,len(data)//3,len(remap),*directory)
    result=header+index+data+offsets+words
    (ASSETS/name).write_bytes(result)
    print(lang,'core',len(result),'base',c,'total',len(data)//3,flush=True)
    return len(result)

def token(s):
    h=0xcbf29ce484222325
    for v in s.encode():h=((h^v)*0x100000001b3)&0xffffffffffffffff
    return h^(h>>32)

def quant(p):
    scale=np.maximum(1e-8,np.abs(p).max(axis=1)/127.)
    q=np.round(p/scale[:,None]).clip(-127,127).astype(np.int8)
    return scale.astype('<f4').tobytes()+q.tobytes()

def pack(folder,lang,budget,*,mixed=False,adapted=False,output=None,counts_folder=None):
    model=np.load((folder/'adapted' if adapted else folder)/f'lm_{lang}.npz')
    vocab=model['vocab'].tolist()
    emb,a,b,c,d,e,f=[model['p'+str(i)] for i in range(7)]
    assert a.shape==(160,280) and c.shape==(80,160)
    ids=sorted((token(w)&0x7fffffffffffffff,i) for i,w in enumerate(vocab))
    assert len(set(h for h,i in ids))==len(ids)
    inputs=b''.join(struct.pack('<QH',h,i) for h,i in ids)
    inputs+=bytes(-len(inputs)%4)
    # The seven random-access vectors are unpacked only for a query.
    # Preserve int8 weights in the three dense matrices for NEON.
    scale=np.maximum(1e-8,np.abs(emb).max(axis=1)/7.)
    q=(np.round(emb/scale[:,None]).clip(-7,7)+7).astype(np.uint8)
    network=inputs+scale.astype('<f4').tobytes()+(q[:,::2]|(q[:,1::2]<<4)).tobytes()
    for weight,bias in ((a,b),(c,d),(e,f)):
        network+=bias.astype('<f4').tobytes()+quant(weight)
    # A row shares the high twelve hash bits with its page. Offset (20
    # bits), support (4 bits) and interpolation mass (8 bits) share a word.
    nout=len(f)
    words=vocab[:nout]
    wordid={w:i for i,w in enumerate(words)}
    strings=sum(len(w.encode())+3 for w in words)+3
    rows={}
    occupied=0
    source='evidence' if mixed else 'residual'
    with ((counts_folder or folder)/f'{source}_{lang}.txt').open() as stream:
        stems=(folder/f'stems_{lang}.txt').read_text().splitlines()[:3500] if lang in ('tr','ko') else []
        for line_number,line in enumerate(itertools.chain(stems,stream)):
            h,n,k,*items=line.split()
            h=int(h)&((1<<44)-1)
            if h in rows:continue
            n,k=float(n),int(k)
            scale=n+k
            support=min(15,max(1,int(n).bit_length()))
            if mixed:
                # The top two bits describe how strongly reference prose
                # supports this context. Reserve six bits for backoff.
                share=float(items.pop(0))/n if line_number>=len(stems) else 0
                group=0 if share<.03 else 1 if share<.30 else 2 if share<.80 else 3
                discount=(group<<6)|round(63*k/scale)
            else:
                discount=round(255*k/scale)
            votes=bytearray()
            for slot,(word,count) in enumerate(zip(items[::2],items[1::2])):
                # Drop the weak tail before dropping whole contexts.
                if slot>=3 or (slot>0 and float(count)*6<float(items[1])):break
                if word not in wordid:
                    if len(wordid)==65535:continue
                    strings+=3+len(word.encode())
                    wordid[word]=len(words)
                    words.append(word)
                votes+=struct.pack('<HB',wordid[word],max(1,round(255+19*math.log2(float(count)/scale))))
            if not votes:continue
            occupied+=8+len(votes)
            if 32+len(network)+4097*4+8+occupied+strings>budget:break
            rows[h]=(support<<20|discount<<24,votes)
    index=bytearray()
    edges=bytearray()
    directory=[0]*4097
    for h,(meta,votes) in sorted(rows.items()):
        directory[1+(h>>32)]+=1
        index+=struct.pack('<II',h&0xffffffff,meta|len(edges)//3)
        edges+=votes
    index+=struct.pack('<II',0,len(edges)//3)
    for i in range(4096):directory[i+1]+=directory[i]
    offsets,raw=bytearray(),bytearray()
    for word in words:
        offsets+=len(raw).to_bytes(3,'little')
        raw+=word.encode()
    offsets+=len(raw).to_bytes(3,'little')
    header=struct.pack('<4s7I',b'LQ74' if mixed else b'LM74',len(vocab),nout,len(rows),len(edges)//3,len(words),len(network),len(raw))
    result=header+network+struct.pack('<4097I',*directory)+index+edges+offsets+raw
    ((output or ASSETS)/f'predict_{lang}.idx').write_bytes(result)
    print(lang,'predict',len(result),'net',len(network),'contexts',len(rows),'edges',len(edges)//3,flush=True)

if __name__=='__main__':
    folder=Path(sys.argv[1])
    if sys.argv[2]=='--base':
        print('base bytes',sum(core(Path(sys.argv[3]),l) for l,_ in LANGS))
    else:
        for l,budget in zip([l for l,_ in LANGS],[1900,2100,2080,1790,1770,1760,1650,1200,1640]):
            if l in sys.argv[2:] or '--all' in sys.argv:
                pack(folder,l,budget*1000)
