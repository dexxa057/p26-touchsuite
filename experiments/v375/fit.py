"""Fit the top-three shortlist. Only train_*.bin and dev_*.bin are eligible."""
from hashlib import sha256
from pathlib import Path
import json, struct, sys
import numpy as np
from sklearn.ensemble import HistGradientBoostingClassifier
from threadpoolctl import threadpool_limits

LANGS='fr en tr de es it zh ko ja'.split()
WIDTH=112
RECORD=np.dtype([('domain','<i4'),('hit','<i4'),('x','<f4',(12,WIDTH))])
MARGINS=(0.,.20,.40,.65,1.,1.5)


def export(clf):
    # The target runtime uses a float32 comparison. Round splits downward.
    buf=bytearray()
    count=0
    for (tree,) in clf._predictors:
        nodes=tree.nodes
        assert 1<=len(nodes)<=127
        buf.append(len(nodes))
        count+=len(nodes)
        for i,n in enumerate(nodes):
            if n['is_leaf']:
                buf+=struct.pack('<BBf',255,0,float(n['value']))
            else:
                assert n['left']==i+1
                val=n['num_threshold']
                threshold=np.float32(val)
                if float(threshold)>val:threshold=np.nextafter(threshold,np.float32(-np.inf))
                buf+=struct.pack('<BBf',int(n['feature_idx']),int(n['right'])-i,threshold)
    return struct.pack('<4sIII',b'SR74',WIDTH,len(clf._predictors),count)+buf


def pack(models,directory):
    offsets={}
    data=bytearray()
    records=bytearray(struct.pack('<4sI',b'FR75',9))
    for code in LANGS:
        name,margin=directory[code]
        if name not in offsets:
            offsets[name]=116+len(data)
            data+=models[name]
        records+=struct.pack('<IIf',offsets[name],len(models[name]),margin)
    return bytes(records+data)


def samples(folder,split,lang):
    src=folder/f'{split}_{lang}.bin'
    if src.stat().st_size%RECORD.itemsize:raise ValueError(src)
    return np.memmap(src,dtype=RECORD,mode='r')


def eligible(records):
    # The first suggestion is fixed. Other rows with the target outside the
    # list provide no information about the order of the remaining eleven.
    batch=records[records['hit']>0]
    x=batch['x'][:,1:].reshape(-1,WIDTH)
    y=(batch['hit'][:,None]==np.arange(1,12)).ravel().astype(int)
    assert np.isfinite(x).all() and y.sum()==len(batch)
    return x,y


def train(codes,train_rows):
    batches=[eligible(train_rows[lang]) for lang in codes]
    x=np.concatenate([b[0] for b in batches])
    y=np.concatenate([b[1] for b in batches])
    w=np.concatenate([np.full(len(b[1]),len(b[1])**(-.5)) for b in batches])
    w=np.minimum(w/w.mean(),4.)
    leaf=max(15,min(105,len(y)//440))
    clf=HistGradientBoostingClassifier(learning_rate=.075,max_iter=112,max_leaf_nodes=15,
        max_depth=5,min_samples_leaf=leaf,l2_regularization=2.5,random_state=375,
        early_stopping=False)
    clf.fit(x,y,sample_weight=w)
    return clf,int(y.sum())


def inspect(model,rows,margin_values):
    logits=model.decision_function(rows['x'][:,1:].reshape(-1,WIDTH)).reshape(-1,11)
    truth=rows['hit']
    before=(truth>=0)&(truth<3)
    results=[]
    for margin in margin_values:
        order=np.argsort(-(logits+margin*(np.arange(11)<2)),kind='stable',axis=1)
        after=(truth==0)|((order[:,:2]+1)==truth[:,None]).any(axis=1)
        gain=int(np.count_nonzero(~before&after))
        loss=int(np.count_nonzero(before&~after))
        results.append((int(after.sum()),gain,loss))
    return results


def fit(home):
    folder=home/'fits'
    train_rows={l:samples(folder,'train',l) for l in LANGS}
    dev={l:samples(folder,'dev',l) for l in LANGS}
    classifiers={}
    models={}
    for name in ['shared']+LANGS:
        clf,n=train(LANGS if name=='shared' else [name],train_rows)
        classifiers[name]=clf
        models[name]=export(clf)
        (folder/f'{name}.idx').write_bytes(models[name])
        print('fit',name,'recoverable contexts',n,'trees',len(clf._predictors),'bytes',len(models[name]),flush=True)
    policy={}
    with (home/'logs'/'selection.tsv').open('w') as stream:
        print('lang model margin n baseline top3 gains losses',file=stream)
        for lang,d in dev.items():
            ref=int(((d['hit']>=0)&(d['hit']<3)).sum())
            choices=[]
            for name in ('shared',lang):
                for margin,(total,gain,loss) in zip(MARGINS,inspect(classifiers[name],d,MARGINS),strict=True):
                    print(lang,name,margin,len(d),ref,total,gain,loss,file=stream)
                    # Penalize unstable exchanges and break ties conservatively.
                    # Never optimize against release or fresh conversation labels.
                    if gain>loss:
                        choices.append((gain-loss-.5*np.sqrt(gain+loss),-loss,name=='shared',margin,name))
            if choices and max(choices)[0]>0:
                _,_,_,margin,name=max(choices)
            else:
                name,margin='shared',10000.
            policy[lang]=(name,margin)
            print('selection',lang,ref,name,margin,flush=True)
    variants={'shared':{l:('shared',0.) for l in LANGS},
              'separate':{l:(l,0.) for l in LANGS},'candidate':policy}
    for key,directory in variants.items():
        data=pack(models,directory)
        dest=folder/(key+'.fr75')
        dest.write_bytes(data)
        print('frozen',key,len(data),sha256(data).hexdigest())
    (folder/'policy.json').write_text(json.dumps(policy,indent=2)+'\n')
    (home/'candidate/android/assets/rerank.idx').write_bytes((folder/'candidate.fr75').read_bytes())


if __name__=='__main__':
    with threadpool_limits(limits=3):
        fit(Path(sys.argv[1]).resolve())
