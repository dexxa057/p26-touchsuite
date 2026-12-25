"""Transfer the original LM74 embeddings to a mixed-domain vocabulary.
Inputs are exclusively the two training streams. Outputs go to a new folder.
"""
import argparse, time
from pathlib import Path
import numpy as np
import torch
from torch import nn
from learn374 import examples

def sample(folder,out,lang):
    # Deterministic reservoir over utterances. Preserve every utterance of
    # low-resource sources, then cycle these utterances to balance domains.
    rng=np.random.default_rng(374)
    samples={k:[] for k in range(1,6)}
    totals=[0]*6
    capacity=[0,280000,15000,12000,18000,155000]
    for name in ('text','nonfiction'):
        for row in (folder/f'{name}_{lang}.txt').open():
            k=int(row[0])
            sample=samples[k]
            totals[k]+=1
            if len(sample)<capacity[k]:sample.append(row)
            else:
                r=int(rng.integers(totals[k]))
                if r<capacity[k]:sample[r]=row
    with (out/f'text_{lang}.txt').open('w') as stream:
        for k,rows in samples.items():
            desired=[0,1450000,90000,170000,70000,1300000][k]
            target=min(10*len(rows),int(desired*len(rows)/max(1,sum(r.count(' ')-1 for r in rows))))
            for i in range(target):stream.write(rows[i%len(rows)])

def transfer(folder,out,lang,device,epochs):
    start=time.monotonic()
    torch.manual_seed(374)
    rng=np.random.default_rng(374)
    sample(folder,out,lang)
    vocab,n,arr=examples(out,lang)
    old=np.load(folder/f'lm_{lang}.npz')
    ids={word:i for i,word in enumerate(old['vocab'].tolist())}
    model=nn.Sequential(nn.Embedding(len(vocab),40),nn.Flatten(),nn.Linear(280,160),
        nn.ReLU(),nn.Dropout(.18),nn.Linear(160,80),nn.Linear(80,n))
    with torch.no_grad():
        for i,p in enumerate(model.parameters()):
            source=torch.from_numpy(old[f'p{i}'])
            if 1<=i<=4:
                p.copy_(source)
            else:
                if i==0:p.mul_(.22)
                if i==6:p.fill_(-.8)
                for j,word in enumerate(vocab[:len(p)]):
                    idx=ids.get(word)
                    if idx is not None and idx<len(source):p[j].copy_(source[idx])
    model.to(device)
    print(lang,len(arr),round(time.monotonic()-start,1),flush=True)
    opt=torch.optim.AdamW(model.parameters(),lr=.002)
    for epoch in range(epochs):
        opt.param_groups[0]['lr']=.0025*(epochs-epoch)/epochs
        idx=rng.permutation(len(arr))
        loss_sum=[]
        for i in range(0,len(idx),4096):
            batch=torch.from_numpy(arr[idx[i:i+4096]]).to(device)
            opt.zero_grad(set_to_none=True)
            loss=nn.functional.cross_entropy(model(batch[:,:-1].contiguous()),batch[:,-1].long())
            loss.backward()
            opt.step()
            loss_sum.append(loss.detach())
        print(lang,epoch+1,round(torch.stack(loss_sum).mean().item(),4),round(time.monotonic()-start,1),flush=True)
    np.savez(out/f'lm_{lang}.npz',vocab=vocab,**{f'p{i}':p.detach().cpu().numpy() for i,p in enumerate(model.parameters())})

if __name__=='__main__':
    ap=argparse.ArgumentParser()
    ap.add_argument('folder',type=Path)
    ap.add_argument('langs',nargs='+')
    ap.add_argument('--device',default='cpu')
    ap.add_argument('--epochs',type=int,default=3)
    args=ap.parse_args()
    torch.set_num_threads(4)
    out=args.folder/'adapted'
    out.mkdir(exist_ok=True)
    for lang in args.langs:transfer(args.folder,out,lang,args.device,args.epochs)
