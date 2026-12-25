"""Independent PyTorch/Java parity and safety checks on exported GR74 (no private text)."""
from pathlib import Path
import runpy
import struct
import sys
import tempfile
import numpy as np
import torch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'scripts'))
from inputs374 import key, pieces, LANGS, PAD, WORDS, V, D, H, STEPS

TEXT = [
    "ça va bien aujourd'hui", "we can go", "konuşmalarımızdan bir haber",
    "das ist gut", "qué tal estás", "ci vediamo qui", "我们明天见",
    "우리들의 학교에서는 잘 지내요", "また会いましょう",
]


def reference(path):
    raw = path.read_bytes()
    dictionaries = []
    pos = 32
    for _ in LANGS:
        dictionaries.append(dict(struct.iter_unpack('<IH', raw[pos:pos+6*(V-1)])))
        pos += 6*(V-1)
    pos += 2

    def read(dtype, *shape):
        nonlocal pos
        data = np.frombuffer(raw, dtype, int(np.prod(shape)), pos).reshape(shape)
        pos += data.nbytes
        return torch.from_numpy(data.copy()).float()

    def quantized(n):
        return read('<f4', n, 1)*read('i1', n, D)

    inp = torch.cat([quantized(PAD), torch.zeros(1, D)])
    head = quantized(WORDS)
    bias = read('<f4', WORDS)
    gru = torch.nn.GRU(D, H, batch_first=True)
    gru.load_state_dict(dict(weight_ih_l0=read('<f4', 3*H, D), bias_ih_l0=read('<f4', 3*H),
                             weight_hh_l0=read('<f4', 3*H, H), bias_hh_l0=read('<f4', 3*H)))
    project = read('<f4', D, H)
    offset = read('<f4', D)
    assert pos == len(raw)
    with torch.no_grad():
        for i, sample in enumerate(TEXT):
            parts = list(sample) if i in (6, 8) else sample.split()
            for n in range(1, STEPS+1):
                tokens = (parts*9)[-n:]
                ids = [[i*V+dictionaries[i].get(key(t), 0), *pieces(i, t)] for t in tokens]
                x = inp[torch.tensor(ids)]
                x = x[:, 0] + .5*x[:, 1:].sum(1)
                state = gru(x[None])[0][0, -1]
                vec = project @ state + offset
                indices = [i*V+(j*127+n)%V for j in range(12)]
                scores = head[indices] @ vec + bias[indices]
                full = head[i*V:(i+1)*V] @ vec + bias[i*V:(i+1)*V]
                yield (i, ('' if i in (6, 8) else ' ').join(tokens),
                       [k for step in reversed(ids) for k in step], indices, scores.tolist(), full.tolist())


def verify():
    torch.set_num_threads(1)
    suite = runpy.run_path(str(ROOT/'scripts/verify_v3_audit.py'))
    run = suite['run']
    with tempfile.TemporaryDirectory() as td:
        w = Path(td)
        suite['prepare_java'](w)
        cp = 'out:'+suite['ANDROID_JAR']
        with (w/'fixtures').open('w') as stream:
            for i, text, ids, output, scores, full in reference(ROOT/'android/assets/sequence.idx'):
                print(i, text, *ids, *output, *scores, *full, file=stream, sep='\t')
        (w/'Sequence374.java').write_text(r"""package com.zinwa.p26touch;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import android.content.Context;

public final class Sequence374 {
    static void reject(ByteBuffer b) {
        try {
            new SequenceModel(b);
            throw new AssertionError("invalid GR74 accepted");
        } catch(IllegalArgumentException expected) { }
    }
    public static void main(String[] args) throws Exception {
        Context c=new Context();
        SequenceModel model=SequenceModel.load(c);
        if(model==null || model!=SequenceModel.load(c))throw new AssertionError("not shared");
        ByteBuffer b=ModelData.open(c,"sequence.idx");
        reject(b.duplicate().limit(b.limit()-1));
        for(int p=0;p<32;p+=4) {
            ByteBuffer bad=ByteBuffer.allocate(b.limit());
            bad.put(b.duplicate()).flip();
            bad.putInt(p,-1);
            reject(bad);
        }
        if(!model.canGenerate())throw new AssertionError("Missing outputs");
        for(int lang=0;lang<9;lang++) {
            Set<String> seen=new HashSet<>();
            if(model.word(lang,0)!=null)throw new AssertionError("unknown class exposed");
            for(int j=1;j<1536;j++) {
                String form=model.word(lang,j);
                if(form==null || form.isEmpty() || !seen.add(form))throw new AssertionError("bad class");
            }
        }
        int count=0,total=0;
        float max=0,maxHead=0;
        SequenceModel.State w=new SequenceModel.State();
        for(String row:Files.readAllLines(Path.of("fixtures"))) {
            String[] t=row.split("\\t");
            int lang=Integer.parseInt(t[0]);
            model.encode(w,lang,t[1],lang==6 || lang==8);
            int k=2,steps=(t.length-k-24-1536)/4;
            if(w.length!=steps)throw new AssertionError("wrong number of inputs");
            for(int i=0;i<4*steps;i++)if(Integer.parseInt(t[k++])!=w.ids[i])
                throw new AssertionError("encoding mismatch "+lang);
            for(int i=32;i<44;i++)w.ids[i]=Integer.parseInt(t[k++]);
            model.infer(w);
            for(int i=0;i<12;i++) {
                max=Math.max(max,Math.abs(w.scores[i]-Float.parseFloat(t[k++])));
                count++;
            }
            model.project(w,lang);
            for(int i=0;i<1536;i++) {
                maxHead=Math.max(maxHead,Math.abs(w.head[i]-Float.parseFloat(t[k++])));
                total++;
            }
        }
        if(!(max<.0002f) || count!=864)throw new AssertionError("GR74 "+count+" "+max);
        if(!(maxHead<.0002f) || total!=110592)throw new AssertionError("GO74 "+total+" "+maxHead);
        System.out.println("OUTPUTS_374_OK scores="+total+" max_error="+maxHead);
        model.encode(w,2,"bir iki üç dört beş altı yedi sekiz dokuz",false);
        int[] previous=w.ids.clone();
        model.encode(w,2,"iki üç dört beş altı yedi sekiz dokuz",false);
        if(w.length!=8 || !Arrays.equals(previous,w.ids))throw new AssertionError("truncation");
        for(int l:new int[]{2,7}) {
            String base=l==2?"zzxöl": "뛟쀍";
            model.encode(w,l,base+(l==2?"dan":"에서"),false);
            previous=w.ids.clone();
            model.encode(w,l,base+(l==2?"lar":"에게"),false);
            if(w.ids[0]!=l*1536 || previous[0]!=w.ids[0] || previous[1]!=w.ids[1] ||
                previous[3]==w.ids[3])throw new AssertionError("unseen endings "+l);
        }
        for(int l=0;l<9;l++) {
            WindowModel m=WindowModel.load(c,Prefs.LANG_CODES[l]);
            if(m==null || m.sequence!=model)throw new AssertionError("inactive language "+l);
            String input="foo bar baz";
            List<String> options=m.predict(l,"","",input,12);
            m.predict(l,"","","",12);
            if(!m.predict(l,"","",input,12).equals(options) || !m.predict(l,"","","",12).isEmpty())
                throw new AssertionError("history leaked "+l);
        }
        System.out.println("SEQUENCE_374_OK scores="+count+" max_error="+max);
    }
}""")
        run([suite['JAVAC'], '--release', '11', '-cp', cp, '-d', 'out', 'Sequence374.java'], w)
        print(run([suite['JAVA'], '-Xmx512m', '-cp', cp, 'com.zinwa.p26touch.Sequence374'], w).strip())


if __name__ == '__main__':
    verify()
