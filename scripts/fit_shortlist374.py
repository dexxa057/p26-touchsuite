"""Learn the order of twelve options with independent calibration utterances.
One record per context, all twelve outcomes. Never load an evaluation target.
"""
from pathlib import Path
import argparse, struct
import numpy as np
from sklearn.ensemble import HistGradientBoostingClassifier
from threadpoolctl import threadpool_limits

LANGS='fr en tr de es it zh ko ja'.split()
record=np.dtype([('domain','<i4'),('hit','<i4'),('x','<f4',(12,64))])

def export(clf,dest):
    # A float32 comparison must route a value above the original double
    # threshold to the right, even when it rounds to the very next float.
    raw=bytearray()
    count=0
    for (tree,) in clf._predictors:
        nodes=tree.nodes
        assert 1<=len(nodes)<=127
        raw.append(len(nodes))
        count+=len(nodes)
        for i,n in enumerate(nodes):
            if n['is_leaf']:
                raw+=struct.pack('<BBf',255,0,float(n['value']))
            else:
                assert n['left']==i+1
                val=n['num_threshold']
                threshold=np.float32(val)
                if float(threshold)>val:threshold=np.nextafter(threshold,np.float32(-np.inf))
                raw+=struct.pack('<BBf',int(n['feature_idx']),int(n['right'])-i,threshold)
    dest.write_bytes(struct.pack('<4sIII',b'SR74',64,len(clf._predictors),count)+raw)

def select(folder,lang):
    path=folder/(lang+'.data')
    if not path.stat().st_size or path.stat().st_size%record.itemsize:
        raise ValueError(f'Truncated {path}')
    return np.memmap(path,mode='r',dtype=record)

def weights(rows):
    # Give equal total influence to each language, and retain specialist
    # coverage without letting reference prose dominate the suggestions.
    kind=rows['domain']
    mass=np.array([0.,.56,.09,.08,.28,.35])
    counts=np.bincount(kind,minlength=6)
    weight=mass[kind]/counts[kind]
    return weight/weight.sum()

def metrics(t,truth,w):
    hit=t==truth[:,None]
    return np.array([hit[:,0]@w,hit[:,:3].any(axis=1)@w,(truth>=0)@w])

def train(args):
    rng=np.random.default_rng(374)
    allrows=[]
    weights_by_language=[]
    dev={}
    for lang in LANGS:
        tables=[select(p,lang) for p in args.models]
        n=len(tables[0])
        assert all(len(t)==n and np.array_equal(t['domain'],tables[0]['domain']) for t in tables)
        # Shared assignment across variants. No row enters twice.
        split=rng.permutation(n)
        d=split[:n//4]
        train=split[n//4:]
        dev[lang]=[t[d] for t in tables]
        picked=rng.integers(len(tables),size=len(train))
        batch=np.empty(len(train),dtype=record)
        for i,t in enumerate(tables):
            mask=picked==i
            batch[mask]=t[train[mask]]
        allrows.append(batch)
        weights_by_language.append(weights(batch))
    rows=np.concatenate(allrows)
    y=(rows['hit'][:,None]==np.arange(12)).reshape(-1).astype(int)
    x=rows['x'].reshape(-1,64)
    assert np.isfinite(x).all()
    w=np.repeat(np.concatenate(weights_by_language),12)
    w/=w.mean()
    w=np.minimum(w,6.)
    print('training',len(x),int(y.sum()),flush=True)
    clf=HistGradientBoostingClassifier(learning_rate=.087,max_iter=112,max_leaf_nodes=15,
        max_depth=5,min_samples_leaf=90,l2_regularization=1.5,random_state=374,early_stopping=False)
    with threadpool_limits(limits=4):
        clf.fit(x,y,sample_weight=w)
        export(clf,args.output)
        total=np.zeros((len(args.models),3))
        for lang,tables in dev.items():
            raw=np.tile(np.arange(12),(len(tables[0]),1))
            for i,t in enumerate(tables):
                v=weights(t)
                truth=t['hit']
                scores=clf.decision_function(t['x'].reshape(-1,64)).reshape(-1,12)
                order=np.argsort(-scores,axis=1,kind='stable')
                before=metrics(raw,truth,v)
                after=metrics(order,truth,v)
                total[i]+=after
                groups=[]
                for domain in (1,5):
                    s=t['domain']==domain
                    if s.any():groups.append(round(100*metrics(order[s],truth[s],np.ones(s.sum())/s.sum())[1],2))
                print(lang,args.models[i].name,*np.round(100*np.r_[before[:2],after],3),groups,flush=True)
        for name,val in zip(args.models,total):print('mean',name.name,*np.round(100*val/9,3))

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('output',type=Path)
    parser.add_argument('models',type=Path,nargs='+')
    train(parser.parse_args())
