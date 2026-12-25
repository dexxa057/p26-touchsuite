"""Fit compact per-language boosted trees. Only the fingerprint 0..2 split participates."""
import sys, tempfile, struct, runpy
from pathlib import Path
import numpy as np
from sklearn.ensemble import GradientBoostingClassifier
from train_lm import LANGS, ASSETS

suite=runpy.run_path(str(Path(__file__).with_name('verify_v3_audit.py')))
run=suite['run']

def fit(rows,lang):
    x=[]; y=[]; groups=[]; weights=[]
    for line in rows.splitlines():
        if not line.startswith("R;"): continue
        options=[(int(f[0]),int(f[1]),np.fromstring(f[3:-1],sep=',')) for f in line.split(';')[2:] if f]
        if len(options)<2 or not any(a for a,_,_ in options):continue
        groups.append((len(y),len(options),[p for _,p,_ in options]))
        for target,_,features in options:
            x.append(features); y.append(target); weights.append(5 if line.startswith("R;tatoeba;") else 1)
    x=np.array(x);y=np.array(y)
    split=np.random.default_rng(372).permutation(len(groups))
    cut=len(groups)//4
    idx=np.concatenate([np.arange(groups[i][0],sum(groups[i][:2])) for i in split[cut:]])
    m=GradientBoostingClassifier(n_estimators=36,max_depth=3,learning_rate=.13,min_samples_leaf=30,random_state=372)
    m.fit(x[idx],y[idx],sample_weight=np.array(weights)[idx])
    s=m.decision_function(x)
    best=(-1,0)
    for margin in [0,.08,.2,.4,.7,1.,1.5,2.,4.]:
        score=0
        for i in split[:cut]:
            j,n,rank=groups[i]
            adjust=np.array([0 if k>=3 else margin*(1+(2-k)*.18) for k in rank])
            order=np.argsort(-(s[j:j+n]+adjust),kind='stable')
            score+=weights[j]*(int(y[j+order[0]])+3*int(sum(y[j+order[:3]])))
        best=max(best,(score,margin))
    print(lang,len(groups),best,flush=True)
    with (ASSETS/f'rank_{lang}.idx').open('wb') as out:
        out.write(struct.pack('>4sIf',b'GB72',len(m.estimators_),best[1]))
        for item, in m.estimators_:
            tree=item.tree_
            q=[0]
            for i in range(7):
                k=q[i]
                if tree.children_left[k]<0:
                    out.write(struct.pack('>Bf',0,0))
                    q.extend((k,k))
                else:
                    out.write(struct.pack('>Bf',tree.feature[k],tree.threshold[k]))
                    q.extend((tree.children_left[k],tree.children_right[k]))
            for k in q[7:]:out.write(struct.pack('>f',tree.value[k,0,0]*m.learning_rate))

def main():
    folder=Path(sys.argv[1]).resolve()
    with tempfile.TemporaryDirectory() as td:
        w=Path(td)
        suite['prepare_java'](w)
        cp='out:'+suite['ANDROID_JAR']
        # Collect candidates before the Japanese runtime guard decides whether
        # to keep all three original readings. Include both contexts in fitting.
        decoder=w/'GlideDecoder.java'
        text=decoder.read_text()
        assert 'if(!kana)ranker.refine(ranked);' in text
        decoder.write_text(text.replace('if(!kana)ranker.refine(ranked);','ranker.refine(ranked);'))
        src=w/'NextRanker.java'
        src.write_text(src.read_text().replace('    void refine(List<String> preferred) {','''    static String target,domain;
    void refine(List<String> preferred) {
        StringBuilder text=new StringBuilder("R;"+domain+";");
        for(Map.Entry<String,double[]> pair:votes.entrySet()) {
            int k=preferred.indexOf(pair.getKey());
            text.append(pair.getKey().equalsIgnoreCase(target)?1:0).append(k<0?9:Math.min(3,k))
                .append(Arrays.toString(pair.getValue())).append(";");
        }
        System.out.println(text);'''))
        probe=w/'Predictions.java'
        raw=(ASSETS.parents[1]/'tests/Predictions.java').read_text()
        probe.write_text(raw.replace('List<String> guesses =','NextRanker.target=row[2]; NextRanker.domain=row[4]; List<String> guesses =')
                         .replace('if (invalidCount)', 'if (false)'))
        run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(decoder),str(src),str(probe)],w)
        for i,(l,c) in enumerate(LANGS):
            rows=run([suite['JAVA'],'-Xmx650m','-Dmask='+str(1<<i),'-cp',cp,
                      'com.zinwa.p26touch.Predictions',str(folder/f'rank_{l}.tsv'),'history'],w)
            fit(rows,l)

if __name__=='__main__':main()
