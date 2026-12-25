"""Lossless packing for the P26 reader. Verify inverse before every write."""
import argparse
from pathlib import Path
import struct

DIR = 4*4097
PREFIX = 268+4*65537
PACKED = 1 << 31


def split_lexicon(b):
    magic,n = struct.unpack_from('>4sI',b)
    assert magic == b'TL72'
    end = PREFIX+8*n
    keys = bytearray(b'TK74'+b[4:8]+bytes(6*n+2))
    masks = bytearray(b'TL74'+b[4:PREFIX]+bytes(2*n))
    for j in range(6):
        keys[8+j:-2:6] = b[PREFIX+j:end:8]
    for j in range(2):
        masks[PREFIX+j::2] = b[PREFIX+j+6:end:8]
    return bytes(masks)+b[end:],bytes(keys)


def merge_lexicon(b,keys):
    magic,n = struct.unpack_from('>4sI',b)
    assert magic==b'TL74' and keys[:8]==b'TK74'+b[4:8]
    assert len(keys)==10+6*n and keys[-2:]==bytes(2)
    result = bytearray(8*n)
    for j in range(6):
        result[j::8] = keys[8+j:-2:6]
    for j in range(2):
        result[j+6::8] = b[PREFIX+j:PREFIX+2*n:2]
    return b'TL72'+b[4:PREFIX]+result+b[PREFIX+2*n:]


def compact_context(b):
    magic,n,base,total = struct.unpack_from('>4sIII',b)
    assert magic==b'CX72'
    start=20+DIR
    def edge(i):
        p=start+10*i+7
        return int.from_bytes(b[p:p+3],'big')
    buckets=struct.unpack_from('>4097I',b,20)
    out=bytearray(b'CX74'+b[4:start])
    out+=struct.pack('>4097I',*(edge(i) for i in buckets))
    for i in range(n):
        pos=start+10*i
        out+=b[pos:pos+7]
        if base!=total:
            extra=edge(i+1)-edge(i)-(b[pos+6]&15)
            assert 0<=extra<=15
            out.append(extra)
    return bytes(out)+b[start+10*(n+1):]


def unpack_context(b):
    magic,n,base,total = struct.unpack_from('>4sIII',b)
    assert magic==b'CX74'
    buckets=struct.unpack_from('>4097I',b,20)
    edges=struct.unpack_from('>4097I',b,20+DIR)
    assert buckets[0]==0 and buckets[-1]==n and edges[-1]==total
    out=bytearray(b'CX72'+b[4:20+DIR])
    pos=20+2*DIR
    count=0
    for a,z,first in zip(buckets,buckets[1:],edges):
        assert a<=z and count==first
        for _ in range(a,z):
            out+=b[pos:pos+7]+count.to_bytes(3,'big')
            count+=b[pos+6]&15
            pos+=7
            if base!=total:
                assert b[pos]<=15
                count+=b[pos]
                pos+=1
    assert count==total
    return bytes(out)+bytes(7)+total.to_bytes(3,'big')+b[pos:]


def compact_prediction(b):
    magic,_,_,n,edges,_,net,_=struct.unpack_from('<4s7I',b)
    assert magic in (b'LM74',b'LQ74') and not net&PACKED
    index=32+net+DIR
    out=bytearray(b[:index])
    struct.pack_into('<I',out,24,net|PACKED)
    checkpoints=bytearray()
    for i in range(n):
        key,meta,_,after=struct.unpack_from('<4I',b,index+8*i)
        first=meta&0xfffff
        length=(after&0xfffff)-first
        assert 1<=length<=4
        if not i%16:
            checkpoints+=first.to_bytes(3,'little')
        out+=struct.pack('<IH',key,(meta>>20)|((length-1)<<12))
    return bytes(out+checkpoints)+struct.pack('<I',edges)+b[index+8*(n+1):]


def unpack_prediction(b):
    magic,_,_,n,edges,_,net,_=struct.unpack_from('<4s7I',b)
    assert magic in (b'LM74',b'LQ74') and net&PACKED
    net^=PACKED
    index=32+net+DIR
    out=bytearray(b[:index])
    struct.pack_into('<I',out,24,net)
    pos=index+6*n
    cursor=0
    for i in range(n):
        if not i%16:
            assert int.from_bytes(b[pos:pos+3],'little')==cursor
            pos+=3
        key,meta=struct.unpack_from('<IH',b,index+6*i)
        assert meta<16384
        out+=struct.pack('<II',key,((meta&4095)<<20)|cursor)
        cursor+=1+(meta>>12)
    assert cursor==edges==struct.unpack_from('<I',b,pos)[0]
    return bytes(out)+struct.pack('<II',0,edges)+b[pos+4:]


def convert(src,dest,restore):
    dest.mkdir(exist_ok=True,parents=True)
    for prefix,pack,unpack in [('predict',compact_prediction,unpack_prediction),
                                ('context',compact_context,unpack_context)]:
        for path in sorted(src.glob(prefix+'_*.idx')):
            b=path.read_bytes()
            packed=b[:4]==b'CX74' if prefix=='context' else bool(b[27]&128)
            if packed==restore:
                data=unpack(b) if restore else pack(b)
                assert (pack(data) if restore else unpack(data))==b
            else:
                data=b
            (dest/path.name).write_bytes(data)
    raw=(src/'lexicon.idx').read_bytes()
    if raw[:4]==b'TL74':
        raw=merge_lexicon(raw,(src/'tailkeys.idx').read_bytes())
    masks,keys=split_lexicon(raw)
    assert merge_lexicon(masks,keys)==raw
    (dest/'lexicon.idx').write_bytes(raw if restore else masks)
    if not restore:
        (dest/'tailkeys.idx').write_bytes(keys)


if __name__=='__main__':
    args=argparse.ArgumentParser(description=__doc__)
    args.add_argument('source',type=Path)
    args.add_argument('destination',type=Path)
    args.add_argument('--restore',action='store_true')
    ns=args.parse_args()
    convert(ns.source,ns.destination,ns.restore)
