"""Train an 8-step GRU shared across all nine languages. Export inference weights only."""
import argparse
from hashlib import sha256
from pathlib import Path
import struct
import time
import numpy as np
import torch
from torch import nn
from inputs374 import V, D, H, PAD, BUCKETS, LANGS, STEPS


class Model(nn.Module):
    def __init__(self):
        super().__init__()
        self.inp = nn.Embedding(PAD+1, D, padding_idx=PAD)
        self.rnn = nn.GRU(D, H, batch_first=True)
        self.reduce = nn.Linear(H, D)
        self.heads = nn.ModuleList(nn.Linear(D, V) for _ in LANGS)
        self.dropout = nn.Dropout(.12)

    def forward(self, lang, rows):
        x = self.inp(rows[:, :, 0])
        if lang in (2, 7):
            x = x + .5*self.inp(rows[:, :, 1:4]).sum(2)
        hidden, _ = self.rnn(self.dropout(x))
        return self.heads[lang](self.reduce(self.dropout(hidden)))


def export(path, net):
    dest = path/'sequence.idx'
    def array(t):
        return t.detach().cpu().numpy().astype('<f4')
    with dest.open('wb') as f:
        f.write(struct.pack('<4s7I', b'GR74', len(LANGS), V, D, H, STEPS, BUCKETS, PAD))
        for lang, _ in LANGS:
            table = np.load(path/f'words_{lang}.npy')
            for k, i in sorted((int(k), i) for i, k in enumerate(table) if i):
                f.write(struct.pack('<IH', k, i))
        f.write(b'\0\0')  # float alignment after nine directories
        # Per-row symmetric int8 word and subword vectors. The small shared
        # transforms stay float32 and are evaluated only for the current text.
        for weights in (array(net.inp.weight)[:-1], np.vstack([array(h.weight) for h in net.heads])):
            scales = np.maximum(1e-8, np.abs(weights).max(axis=1))/127.
            scales.astype('<f4').tofile(f)
            np.rint(weights/scales[:, None]).clip(-127, 127).astype(np.int8).tofile(f)
        np.vstack([array(h.bias) for h in net.heads]).tofile(f)
        for t in (net.rnn.weight_ih_l0, net.rnn.bias_ih_l0, net.rnn.weight_hh_l0,
                  net.rnn.bias_hh_l0, net.reduce.weight, net.reduce.bias):
            array(t).tofile(f)
    print('GR74', dest.stat().st_size, sha256(dest.read_bytes()).hexdigest(), flush=True)


def train(args):
    torch.manual_seed(374)
    torch.set_num_threads(4)
    rng = np.random.default_rng(374)
    net = Model().to(args.device)
    opt = torch.optim.AdamW(net.parameters(), lr=.007)
    data = [np.load(args.path/f'x_{lang}.npy') for lang, _ in LANGS]
    if args.words_only:
        # Ablation only. The matching test reader must suppress the three
        # extra inputs too. Never overwrite the production training run.
        if (args.path/'weights.pt').exists():
            raise ValueError('Use a clean scratch directory for the ablation')
        for i in (2,7):
            data[i][:,:,1:4] = PAD
    print('runtime', torch.__version__, args.device, 'rows', list(map(len, data)), flush=True)
    start = time.monotonic()
    for epoch in range(args.epochs):
        opt.param_groups[0]['lr'] = .007*min(1., (args.epochs-epoch)/3.)
        order = []
        for lang, rows in enumerate(data):
            permutation = rng.permutation(len(rows))
            if lang == 7:
                permutation = np.concatenate((permutation, rng.permutation(len(rows))))
            for i in range(0, len(permutation), args.batch):
                ids = permutation[i:i+args.batch]
                if len(ids) < args.batch:
                    ids = np.concatenate([ids, permutation[:args.batch-len(ids)]])
                order.append((lang, ids))
        rng.shuffle(order)
        losses = []
        for j, (lang, indices) in enumerate(order):
            rows = torch.from_numpy(data[lang][indices].astype(np.int32)).to(args.device)
            opt.zero_grad(set_to_none=True)
            logits = net(lang, rows)
            loss = nn.functional.cross_entropy(logits.reshape(-1, V), rows[:, :, 4].reshape(-1).long(),
                                              ignore_index=V)
            loss.backward()
            opt.step()
            losses.append(loss.detach())
            if j == 49 or (j+1) % 500 == 0 or j+1 == len(order):
                print(epoch+1, j+1, len(order), round(torch.stack(losses).mean().item(), 5),
                      round(time.monotonic()-start, 1), flush=True)
        export(args.path, net)
        torch.save(net.state_dict(), args.path/'weights.pt')


if __name__ == '__main__':
    cli = argparse.ArgumentParser()
    cli.add_argument('path', type=Path)
    cli.add_argument('--device', default='cpu')
    cli.add_argument('--epochs', type=int, default=5)
    cli.add_argument('--batch', type=int, default=1024)
    cli.add_argument('--export-only', action='store_true')
    cli.add_argument('--words-only', action='store_true')
    args = cli.parse_args()
    if args.export_only:
        net = Model()
        net.load_state_dict(torch.load(args.path/'weights.pt', map_location='cpu', weights_only=True))
        export(args.path, net)
    else:
        train(args)
