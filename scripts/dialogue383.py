"""Lossless DL80 to DL83 packing for memory mapping. Keep old source assets."""
from pathlib import Path
import struct
import sys
import bisect

row=struct.Struct('>QIIIHH')
directory=struct.Struct('>4097I')

def varint(x):
    b=bytearray()
    while x>=128:
        b.append(128|(x&127))
        x>>=7
    b.append(x)
    return b

def pack(data):
    magic,n,length,language=struct.unpack_from('>4sIII',data)
    assert magic==b'DL80' and 0<n<=200000 and 16+n*24+length==len(data)
    entries,values,keys=bytearray(),bytearray(),[]
    for key,count,a,b,hits,second in row.iter_unpack(memoryview(data)[16:16+n*24]):
        keys.append(key)
        entries.extend((key&((1<<56)-1)).to_bytes(7,'big'))
        entries.extend(len(values).to_bytes(3,'big'))
        values+=varint(count)+varint(hits)+varint(second)+a.to_bytes(4,'big')
        if second:values+=b.to_bytes(4,'big')
        else:assert b==0
    limits=directory.pack(*(bisect.bisect_left(keys,i<<52) for i in range(4097)))
    return b'DL83'+data[4:16]+limits+entries+values+data[-length:]

def unpack(data):
    magic,n,length,language=struct.unpack_from('>4sIII',data)
    assert magic==b'DL83' and 0<n<=200000
    d=directory.unpack_from(data,16)
    assert d[0]==0 and d[-1]==n and list(d)==sorted(d)
    base=16+directory.size
    start=p=base+n*10
    result=bytearray(b'DL80'+data[4:16])
    def number():
        nonlocal p
        x=0
        for shift in range(0,35,7):
            octet=data[p]
            p+=1
            x|=(octet&127)<<shift
            if octet<128:return x
        raise ValueError('DL83 count')
    for i in range(4096):
        for j in range(d[i],d[i+1]):
            offset=base+10*j
            key=(i<<52)|int.from_bytes(data[offset:offset+7],'big')
            assert key>>52==i and int.from_bytes(data[offset+7:offset+10],'big')==p-start
            count,a,b=number(),number(),number()
            x=struct.unpack_from('>I',data,p)[0]
            y=struct.unpack_from('>I',data,p+4)[0] if b else 0
            p+=8 if b else 4
            result+=row.pack(key,count,x,y,a,b)
    assert p+length==len(data)
    return bytes(result)+data[p:]

if __name__=='__main__':
    dest=Path(sys.argv[1]).resolve()
    src=Path(__file__).resolve().parents[1]/'android/assets'
    assert src.resolve()!=dest
    saved=0
    for code in 'fr en tr de es it zh ko ja'.split():
        name=f'dialogue_{code}.idx'
        raw=(src/name).read_bytes()
        encoded=pack(raw)
        assert unpack(encoded)==raw
        (dest/name).write_bytes(encoded)
        saved+=len(raw)-len(encoded)
    print("DL83 saved",saved)
