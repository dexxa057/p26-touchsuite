"""Small, deterministic round trip through the phrase counter, packer and Java decoder."""
from pathlib import Path
import platform
import math
import struct
import runpy
import subprocess
import sys
import tempfile

root=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'scripts'))
tools=runpy.run_path(str(root/'scripts/verify_v3_audit.py'))
packer=runpy.run_path(str(root/'scripts/pack_continuations374.py'))
wb=runpy.run_path(str(root/'scripts/pack_wb374.py'))
run=tools['run']
with tempfile.TemporaryDirectory() as td:
    work=Path(td)
    tools['prepare_java'](work)
    compiler=['clang++','-std=c++20','-Wall','-Wextra','-Werror']
    if platform.system()=='Darwin':
        compiler+=['-isysroot',subprocess.check_output(['xcrun','--show-sdk-path'],text=True).strip()]
    run(compiler+[str(root/'scripts/continuations374.cpp'),'-o','count'],work)
    # Both suffix lengths contribute the same rare, multibyte word.
    # A third, excluded data source would dominate if the filter failed.
    corpus=['1 fictqq smplñ xøø','3 fictqq smplñ xøø','1 otherqq smplñ yøø',
            '3 otherqq smplñ yøø']+['2 fictqq smplñ badzz']*12
    (work/'corpus').write_text('\n'.join(corpus)+'\n')
    run(['./count','corpus','counts_ko.txt'],work)
    rows=(work/'counts_ko.txt').read_text().splitlines()
    assert all('badzz' not in row for row in rows)
    assert {row.split()[1] for row in rows if 'xøø' in row}=={'1','2'}
    packer['build'](('ko',work,work))
    packed=(work/'phrases_ko.idx').read_bytes()
    (work/'corpus').write_text('\n'.join(reversed(corpus))+'\n')
    run(['./count','corpus','counts_ko.txt'],work)
    packer['build'](('ko',work,work))
    assert packed==(work/'phrases_ko.idx').read_bytes()
    # Separate WB74 source. The packer chains the actual installed PC74
    # vocabulary, not the synthetic one above. Four samples of each word
    # exercise both the shorter posterior and the recursive longer one.
    run(compiler+[str(root/'scripts/wittenbell374.cpp'),'-o','fit'],work)
    def smooth(lines):
        (work/'corpus').write_text('\n'.join(lines)+'\n')
        run(['./fit','corpus','ko'],work)
        vocab=['']+[r.split()[0] for r in (work/'ko.vocab').read_text().splitlines()]
        assert 'badzz' not in vocab
        values={}
        for _,v,n,hits,p,prior,escape,depth,_ in struct.iter_unpack('<QIIIfffIf',(work/'ko').read_bytes()):
            if vocab[v]=='xøø':
                assert hits==4 and n==(8 if depth==1 else 4)
                assert math.isclose(escape,2/10 if depth==1 else 1/5,rel_tol=1e-6)
                values[depth]=p
        assert set(values)=={1,2}
        assert math.isclose(values[1],(4+2*4/24)/10,rel_tol=1e-6)
        assert math.isclose(values[2],(4+values[1])/5,rel_tol=1e-6)
        wb['build'](('ko',work,work))
        return (work/'wb_ko.idx').read_bytes()
    assert smooth(corpus*2)==smooth(reversed(corpus*2))
    cp='out:'+tools['ANDROID_JAR']
    (work/'Generate.java').write_text(r'''package com.zinwa.p26touch;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
public class Generate {
    public static void main(String[] args) throws Exception {
        ByteBuffer b=ByteBuffer.wrap(Files.readAllBytes(Path.of(args[0]))).order(ByteOrder.LITTLE_ENDIAN);
        WindowModel.PhraseIndex pc=new WindowModel.PhraseIndex(
            ByteBuffer.wrap(Files.readAllBytes(Path.of("phrases_ko.idx"))),b.getInt(20));
        WindowModel plain=new WindowModel(b);
        WindowModel model=new WindowModel(b,null,null,pc);
        WindowModel.PhraseIndex shipped=new WindowModel.PhraseIndex(
            ByteBuffer.wrap(Files.readAllBytes(Path.of(args[1]))),b.getInt(20));
        WindowModel.PhraseIndex wb=new WindowModel.PhraseIndex(
            ByteBuffer.wrap(Files.readAllBytes(Path.of("wb_ko.idx"))),shipped.words,true);
        WindowModel smoothed=new WindowModel(b,null,null,shipped,wb);
        String context="fictqq smplñ";
        if(plain.predict(7,"","",context,12).contains("xøø"))throw new AssertionError("not novel");
        List<String> expected=plain.predict(7,"","","unrelatedqq",12);
        for(int i=0;i<5;i++) {
            List<String> result=model.predict(7,"","",context,12);
            if(result.size()!=12 || new HashSet<>(result).size()!=12 || !result.contains("xøø")
                    || !result.contains("yøø") || result.contains("badzz"))throw new AssertionError(result);
            if(!model.predict(7,"","","unrelatedqq",12).equals(expected))
                throw new AssertionError("stale continuation");
            List<String> additions=smoothed.predict(7,"","",context,12);
            if(!additions.contains("xøø") || additions.contains("badzz") ||
                    new HashSet<>(additions).size()!=12)throw new AssertionError(additions);
            if(!smoothed.predict(7,"","","unrelatedqq",12).equals(expected))
                throw new AssertionError("stale posterior");
        }
        System.out.println("GENERATION_374_OK");
    }
}''')
    run([tools['JAVAC'],'--release','11','-cp',cp,'-d','out','Generate.java'],work)
    print(run([tools['JAVA'],'-cp',cp,'com.zinwa.p26touch.Generate',
               str(root/'android/assets/predict_ko.idx'),str(root/'android/assets/phrases_ko.idx')],work).strip())
