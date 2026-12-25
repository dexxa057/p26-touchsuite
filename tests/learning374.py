"""Round-trip the APK through the Java decoder and exercise the gapped
expert on a novel, synthetic history. Never use a scored answer as input.
"""
from pathlib import Path
import platform
import runpy
import struct
import subprocess
import sys
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'scripts'))
from pack_skip374 import build
from sections374 import pack, unpack

suite = runpy.run_path(str(ROOT/'scripts/verify_v3_audit.py'))
run = suite['run']
with tempfile.TemporaryDirectory() as temp:
    w = Path(temp)
    suite['prepare_java'](w)
    compiler = ['clang++','-std=c++20','-Wall','-Wextra','-Werror']
    if platform.system() == 'Darwin':
        compiler += ['-isysroot',subprocess.check_output(['xcrun','--show-sdk-path'],text=True).strip()]
    run(compiler+[str(ROOT/'scripts/skip374.cpp'),'-o','count'], w)
    # The token between the two anchors differs in every example.
    corpus = [f'{i%5+1} débutqq test{i} finñ réponseø' for i in range(24)]
    corpus += [f'1 autreqq case{i} finñ concurrentø' for i in range(24)]

    # Give the one-token fallback two more frequent continuations.
    # Otherwise the word would also be shown on a plain 'finñ' suffix.
    for j in range(2):
        corpus += [f'1 neutral{j} item{i} finñ common{j}' for i in range(80+j)]

    def train(lines):
        (w/'training').write_text('\n'.join(lines)+'\n')
        run(['./count','training','fr'], w)
        forms = ['']+(w/'fr.vocab').read_text().splitlines()
        edges = [row for row in struct.iter_unpack('<QIIIIffff',(w/'fr').read_bytes())
                 if row[4] == 19 and forms[row[1]] == 'réponseø']
        assert len(edges) == 1 and edges[0][2:4] == (24,24) and edges[0][5] > .95
        build(('fr', w, w))
        return (w/'skip_fr.idx').read_bytes()

    assert train(corpus) == train(reversed(corpus))
    with ZipFile(ROOT/'dist/P26TouchSuite.apk') as apk:
        names = [name for name in apk.namelist() if name.startswith(
            ('assets/predict_','assets/context_','assets/skip_','assets/wb_','assets/phrases_'))]
        assert len(names) == 45
        for name in names:
            blob = apk.read(name)
            plain = (ROOT/'android'/name).read_bytes()
            assert unpack(blob) == plain and unpack(pack(plain)) == plain
            (w/('packed_'+Path(name).name)).write_bytes(blob)
    cp = 'out:'+suite['ANDROID_JAR']
    model = w/'WindowModel.java'
    source = model.read_text()
    # Only expose the constructor in a temporary copy. Everything else,
    # including the compiled Java decoder, is production code.
    model.write_text(source.replace('private WindowModel(ByteBuffer', 'WindowModel(ByteBuffer'))
    (w/'Learning374.java').write_text(r"""package com.zinwa.p26touch;
import java.io.IOException;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import android.content.Context;

public final class Learning374 {
    static void reject(byte[] bytes) throws Exception {
        try {
            ModelData.decode(ByteBuffer.wrap(bytes));
            throw new AssertionError("corrupt SZ74 accepted");
        } catch(IOException expected) { }
    }
    public static void main(String[] args) throws Exception {
        for(String name:args) {
            byte[] expected=Files.readAllBytes(Path.of("android",name));
            byte[] raw=Files.readAllBytes(Path.of("packed_"+Path.of(name).getFileName()));
            ByteBuffer b=ModelData.decode(ByteBuffer.wrap(raw));
            if(!b.isDirect() || !b.isReadOnly() || !b.equals(ByteBuffer.wrap(expected)))
                throw new AssertionError("incorrect section decoding "+name);
            ByteBuffer direct=ByteBuffer.allocateDirect(raw.length);
            direct.put(raw).flip();
            if(!ModelData.decode(direct).equals(b))throw new AssertionError(name);
            if(!ModelData.decode(ByteBuffer.wrap(expected)).equals(b))throw new AssertionError("legacy");
            for(int offset=4;offset<=16;offset+=4) {
                byte[] copy=raw.clone();
                ByteBuffer.wrap(copy).putInt(offset,Integer.MAX_VALUE);
                reject(copy);
            }
            reject(Arrays.copyOf(raw,19));
            reject(Arrays.copyOf(raw,raw.length-8));
            raw[raw.length-1]^=1;
            reject(raw);
        }
        Context c=new Context();
        WindowModel shipped=WindowModel.load(c,"fr");
        ByteBuffer data=ModelData.open(c,"predict_fr.idx");
        ByteBuffer encoded=ByteBuffer.wrap(Files.readAllBytes(Path.of("skip_fr.idx")));
        WindowModel.PhraseIndex extra=new WindowModel.PhraseIndex(encoded,shipped.posterior.words,0x34374b53);
        WindowModel model=new WindowModel(data,null,null,shipped.phrases,shipped.posterior,extra);
        WindowModel plain=new WindowModel(data,null,null,shipped.phrases,shipped.posterior);
        for(int i=0;i<5;i++) {
            String key="débutqq inéditqq finñ";
            if(model.predict(0,"","","finñ",12).contains("réponseø"))
                throw new AssertionError("ambiguous synthetic corpus");
            List<String> picks=model.predict(0,"","",key,12);
            if(picks.size()!=12 || new HashSet<>(picks).size()!=12 || !picks.contains("réponseø"))
                throw new AssertionError("masked continuation "+picks);
            if(!model.predict(0,"","",key,12,true).equals(plain.predict(0,"","",key,12,true)))
                throw new AssertionError("physical prefix changed");
            for(String s:new String[]{"inéditqq","débutqq un deux finñ","xqq yqq zqq"}) {
                if(model.predict(0,"","",s,12).contains("réponseø"))
                    throw new AssertionError("incorrect gap or stale state "+s);
            }
        }
        System.out.println("LEARNING_374_OK files="+args.length);
    }
}""")
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out','Learning374.java','WindowModel.java'], w)
    print(run([suite['JAVA'],'-Xmx490m','-cp',cp,'com.zinwa.p26touch.Learning374',*names], w).strip())
