"""Train a bounded-window, quantization-friendly next-token network offline."""
from collections import Counter
import argparse, time
from pathlib import Path
import numpy as np
import torch
from torch import nn

def examples(folder,lang):
    src=folder/f'text_{lang}.txt'
    words=Counter()
    for line in src.open():words.update(line.split()[1:])
    # Two learned subword inputs, including productive endings for OOV words.
    suffix=Counter()
    for w,n in words.items():
        for k in (1,2):
            if len(w)>k:suffix[w[-k:]]+=n
    vocab=['','^']+[w for w,n in words.most_common(10238) if n>=2]
    base=len(vocab)
    vocab+=['~'+w for w,n in suffix.most_common(1024) if n>=3]
    ids={w:i for i,w in enumerate(vocab)}
    size=min(2048,base)
    ends=np.zeros((len(words)+2,2),np.int32)
    for i,w in enumerate(words,2):
        for j,k in enumerate((1,2)):
            if len(w)>k:ends[i,j]=ids.get('~'+w[-k:],0)
    arr=np.zeros((sum(words.values()),8),np.int32)
    lookup={w:(ids.get(w,0),i) for i,w in enumerate(words,2)}
    pos=0
    for line in src.open():
        a=b=c=d=1
        seq=line.split()[1:]
        e,r=lookup[seq[0]]
        for w in seq[1:]:
            y,s=lookup[w]
            arr[pos]=(a,b,c,d,e,ends[r,0],ends[r,1],y if y<size else 0)
            a,b,c,d,e,r=b,c,d,e,y,s
            pos+=1
    return vocab,size,arr[:pos]

def train(lang,args):
    start=time.monotonic()
    torch.manual_seed(374)
    rng=np.random.default_rng(374)
    vocab,n,arr=examples(args.folder,lang)
    print(lang,'examples',len(arr),'setup',round(time.monotonic()-start,1),flush=True)
    dim=40
    model=nn.Sequential(nn.Embedding(len(vocab),dim),nn.Flatten(),nn.Linear(7*dim,160),
        nn.ReLU(),nn.Dropout(.23),nn.Linear(160,80),nn.Linear(80,n)).to(args.device)
    opt=torch.optim.AdamW(model.parameters(),lr=.004)
    epoch=args.epochs or (16 if len(arr)<200000 else 8 if len(arr)<2000000 else 5)
    batch=4096 if len(arr)>500000 else 768
    for e in range(epoch):
        opt.param_groups[0]['lr']=.005*min(1.,(epoch-e)/3)
        idx=rng.permutation(len(arr))
        losses=[]
        for i in range(0,len(arr),batch):
            data=torch.from_numpy(arr[idx[i:i+batch]]).to(args.device)
            opt.zero_grad(set_to_none=True)
            logits=model(data[:,:-1].contiguous())
            loss=nn.functional.cross_entropy(logits,data[:,-1].long())
            loss.backward()
            opt.step()
            losses.append(loss.detach())
        print(lang,e+1,round(torch.stack(losses).mean().item(),4),round(time.monotonic()-start,1),flush=True)
        np.savez(args.folder/f'lm_{lang}.npz',vocab=vocab,**{f'p{i}':p.detach().cpu().numpy() for i,p in enumerate(model.parameters())})

if __name__=='__main__':
    ap=argparse.ArgumentParser()
    ap.add_argument('folder',type=Path)
    ap.add_argument('langs',nargs='+')
    ap.add_argument('--device',default='cpu')
    ap.add_argument('--epochs',type=int)
    args=ap.parse_args()
    torch.set_num_threads(4)
    for lang in args.langs:train(lang,args)
