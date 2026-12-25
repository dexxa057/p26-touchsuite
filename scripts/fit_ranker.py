"""Fit a conditional logit on the development partition, using real JVM candidates."""
import math, random, runpy, tempfile, sys
from pathlib import Path
from train_lm import LANGS

def dialogue_dev(folder,lang,code):
    """Unseen Tatoeba examples after the original evaluation block.
    Keep the same sentence split across all data sources."""
    import bz2, unicodedata, re
    from hashlib import sha256
    from train_lm import TOKEN
    seen=set()
    with bz2.open(folder/f'{code}.tsv.bz2','rt') as f:
        for line in f:
            fields=line.rstrip('\n').split('\t')
            if len(fields)!=6 or fields[3] in ('',r'\N') or len(fields[2])>180: continue
            text=unicodedata.normalize("NFC",fields[2].replace("’","'")).lower()
            tokens=re.findall(r'[一-鿿ぁ-ヿ]',text) if lang in ('zh','ja') else TOKEN.findall(text)
            if not 3<=len(tokens)<=22: continue
            h=sha256(' '.join(tokens).encode()).digest()[:12]
            if h[0]>=13 or h in seen: continue
            seen.add(h)
            if len(seen)<=1000 or h[0]>=3: continue
            i=1+int.from_bytes(h[1:4],'big')%(len(tokens)-1)
            yield '\t'.join([tokens[i-2] if i>1 else '',tokens[i-1],tokens[i],' '.join(tokens[max(i-8,0):i])])+'\n'

from itertools import islice
suite=runpy.run_path(str(Path(__file__).with_name('verify_v3_audit.py')))
run=suite['run']
root=Path(sys.argv[1]).resolve()
with tempfile.TemporaryDirectory() as temp:
    work=Path(temp)
    suite['prepare_java'](work)
    cp='out:'+suite['ANDROID_JAR']
    src=work/'NextRanker.java'
    src.write_text(src.read_text().replace('final class NextRanker {','final class NextRanker { static String target;')
        .replace('scores.put(w,score);','System.out.print((w.equals(target)?1:0)+Arrays.toString(f)+";"); scores.put(w,score);')
        .replace('return list;', 'System.out.println(); return list;'))
    probe=work/'Fit.java'
    probe.write_text('''package com.zinwa.p26touch;
import java.nio.file.*;
class Fit {
 public static void main(String[] args) throws Exception {
    int i=Integer.parseInt(args[0]);
    Prefs.scriptMode=i<6 ? 0 : i-5;
    Prefs.learn=false;
    GlideDecoder d=GlideDecoder.get(new android.content.Context());
    for(int j=0;j<2000 && !d.isReady();j++) Thread.sleep(10);
    if(!d.isReady()) throw new AssertionError();
    for(String line: Files.readAllLines(Path.of(args[1]))) {
      String[] r=line.split("\\t",-1);
      NextRanker.target=r[2];
      d.predictNextWords(r[0],r[1],false,r[3],false);
    }
 }
}''')
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(src),str(probe)],work)
    examples=[]
    for i,(lang,code) in enumerate(LANGS):
        dev=work/'dev.tsv'
        dev.write_text((root/f'dev_{lang}.tsv').read_text()+''.join(islice(dialogue_dev(root,lang,code),4500)))
        out=run([suite['JAVA'],'-Xmx512m','-Dmask='+str(1<<i),'-cp',cp,'com.zinwa.p26touch.Fit',
                 str(i),str(dev)],work)
        for line in out.splitlines():
            if '1[' not in line: continue
            row=[(int(f[0]),list(map(float,f[2:-1].split(',')))) for f in line.split(';') if f]
            if len(row)>1: examples.append(row)
        print(lang,len(examples),flush=True)

w=[0.]*11
rng=random.Random(371)
assert len(examples)>3000
for epoch in range(10):
    rng.shuffle(examples)
    for row in examples:
        exp=[math.exp(sum(a*b for a,b in zip(w,x))) for _,x in row]
        total=sum(exp)
        for j in range(len(w)):
            grad=sum((y-v/total)*x[j] for (y,x),v in zip(row,exp))
            w[j]+=.05/(1+epoch)*(grad-.002*w[j])
print(','.join('%.5f'%v for v in w))
