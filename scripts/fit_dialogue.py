"""Fit and calibrate a quantized residual ranker with the actual candidate generator."""
import os,struct,sys,runpy,tempfile
from pathlib import Path
import numpy as np
from sklearn.neural_network import MLPClassifier
from threadpoolctl import threadpool_limits
from train_lm import ASSETS,LANGS

suite=runpy.run_path(str(Path(__file__).with_name('verify_v3_audit.py')))
run=suite['run']

def fit(rows,lang):
    x=[];y=[];groups=[];weights=[]
    for line in rows.splitlines():
        if not line.startswith("N;"): continue
        items=[(int(f[0]),np.fromstring(f[2:-1],sep=',')) for f in line.split(';')[2:] if f]
        if len(items)<2 or not any(a for a,_ in items):continue
        groups.append((len(y),len(items)))
        for target,features in items:
            x.append(features); y.append(target); weights.append(3 if line.startswith("N;tatoeba;") else 1)
    x=np.array(x);y=np.array(y);weights=np.array(weights)
    assert x.shape[1]==31 and np.isfinite(x).all()
    split=np.random.default_rng(373).permutation(len(groups))
    cut=len(groups)//4
    idx=np.concatenate([np.arange(groups[i][0],sum(groups[i])) for i in split[cut:]])
    m=MLPClassifier(hidden_layer_sizes=(16,),batch_size=256,learning_rate_init=.008,
                    alpha=.08,max_iter=55,n_iter_no_change=6,random_state=373)
    with threadpool_limits(limits=1):
        m.fit(x[idx],y[idx],sample_weight=weights[idx])
    blob=b''
    def quantize(mat):
        nonlocal blob
        scale=np.float32(np.max(np.abs(mat))/127)
        q=np.rint(mat/scale).astype('i1')
        blob+=struct.pack('>f',scale)+q.tobytes()
        return q.astype(float)*scale
    a,b=[quantize(np.vstack((layer,bias)).T) for layer,bias in zip(m.coefs_,m.intercepts_)]
    with threadpool_limits(limits=1):
        z=np.maximum(x@a[:,:-1].T+a[:,-1],0)
        nn=z@b[0,:-1]+b[0,-1]
    tree=x[:,28]*4
    protection=np.where(x[:,29]>.32,1+(3-1/np.maximum(x[:,29],.01))*.18,0)
    # Choose the mixture on separate context groups and evaluate the exact int8 output.
    best=(-1,0.,0.)
    for mix in (0.,.25,.5,.75,1.):
        for margin in (0,.12,.3,.6,1.,1.5,2.,4.):
            s=tree*(1-mix)+nn*mix+protection*margin
            score=0
            for i in split[:cut]:
                j,n=groups[i]
                winner=np.flatnonzero(y[j:j+n])[0]+j
                k=int(np.count_nonzero(s[j:j+n]>s[winner]))
                score+=int(weights[j])*((k==0)+3*(k<3))
            best=max(best,(score,mix,margin))
    print(lang,len(groups),best,flush=True)
    (ASSETS/f'net_{lang}.idx').write_bytes(struct.pack('>4sIIff',b'NN73',31,16,*best[1:])+blob)

def main():
    folder=Path(sys.argv[1]).resolve()
    with tempfile.TemporaryDirectory() as td:
        w=Path(td)
        suite['prepare_java'](w)
        cp='out:'+suite['ANDROID_JAR']
        src=w/'NextRanker.java'
        text=src.read_text().replace('    void refine(List<String> preferred) {','''    static String target,domain;
    void refine(List<String> preferred) {
        StringBuilder text=new StringBuilder("N;"+domain+";");''')
        text=text.replace('            double value=tree+protect;', '''            text.append(item.getKey().equalsIgnoreCase(target)?1:0).append(Arrays.toString(f)).append(";");
            double value=tree+protect;''')
        text=text.replace('        for(String word:votes.keySet())','        System.out.println(text);\n        for(String word:votes.keySet())')
        src.write_text(text)
        probe=w/'Predictions.java'
        raw=(ASSETS.parents[1]/'tests/Predictions.java').read_text()
        probe.write_text(raw.replace('List<String> guesses =','NextRanker.target=row[2]; NextRanker.domain=row[4]; List<String> guesses =')
                         .replace('if (invalidCount)', 'if (false)'))
        run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(src),str(probe)],w)
        for i,(l,c) in enumerate(LANGS):
            if sys.argv[2:] and l not in sys.argv[2:]:continue
            rows=run([suite['JAVA'],'-Xmx650m','-Dmask='+str(1<<i),'-cp',cp,
                      'com.zinwa.p26touch.Predictions',str(folder/f'rank_{l}.tsv'),'history'],w)
            fit(rows,l)

if __name__=='__main__':main()
