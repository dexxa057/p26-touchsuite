"""Diagnostic only. How far can a much larger word-context model reorder
the twelve candidates? Count unpruned training continuations on the host.
Only context keys, never scored words, select which rows to materialize.
No model or APK is written. Context-dependent counters are not deployable.
"""
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
import heapq,math,runpy,sys,tempfile
here=Path(__file__).resolve().parent
suite=runpy.run_path(str(here.parent/'scripts/verify_v3_audit.py'))
run=suite['run']
languages='fr en tr de es it zh ko ja'.split()

def score(pair):
    i,lang,work,folder,expand,enriched=pair
    contexts=(work/(lang+'.ctx')).read_text().splitlines()
    # Store every training continuation, even an occurrence with count 1.
    wanted={tuple(s.split()[-k:]):Counter() for s in contexts for k in range(1,6)}
    ends={key[-1] for key in wanted}
    freq=Counter()
    source=enriched if enriched is not None else folder
    for line in (source/f'text_{lang}.txt').open():
        if enriched is None and line[0] not in '13':continue
        row=tuple(line.split()[1:])
        freq.update(row)
        for pos in range(1,len(row)):
            if row[pos-1] not in ends:continue
            for n in range(1,min(5,pos)+1):
                group=wanted.get(row[pos-n:pos])
                if group is None:break
                group[row[pos]]+=1
    mass=sum(freq.values())
    frequent=tuple(w for w,n in freq.most_common(12))
    stats={key:(sum(row.values()),len(row)) for key,row in wanted.items()}
    def logp(ctx,w):
        p=freq[w]/mass
        for n in range(1,len(ctx)+1):
            key=ctx[-n:]
            count,diversity=stats[key]
            if not count:break
            p=(wanted[key][w]+diversity*p)/(count+diversity)
        return math.log(max(1.e-10,p))
    rows=(work/(lang+'.pool')).read_text().splitlines()
    out=[]
    for s,row in zip(contexts,rows,strict=True):
        ctx=tuple(s.split()[-5:])
        words=row.split('\t')
        assert len(words)==12 and len(set(words))==12
        full=[logp(ctx,w) for w in words]
        # Fixed rank fusion, no fitted constants or per-language selection.
        merged=[.5*p-math.log(1+j) for j,p in enumerate(full)]
        ranks=[words,sorted(words,key=lambda w:-full[words.index(w)]),
               sorted(words,key=lambda w:-merged[words.index(w)])]
        if expand:
            # Outside the union of observed followers, the context scales
            # every unigram by the same factor. Include its first 12 words.
            choices=dict.fromkeys(frequent)
            for n in range(1,len(ctx)+1):
                choices.update(wanted[ctx[-n:]])
            best=heapq.nlargest(12,choices,key=lambda w:logp(ctx,w))
            # The thirteenth rank is shared by unseen options. Keep ties stable.
            combined=list(dict.fromkeys(words+best))
            penalty={w:math.log1p(j) for j,w in enumerate(words)}
            combined.sort(key=lambda w:penalty.get(w,math.log(13))-.5*logp(ctx,w))
            ranks.extend((best,combined[:12]))
        out.append(ranks)
    # Targets are touched only after fixing all three orders.
    result=[]
    start=0
    for label in ('eval','assistant_test'):
        truth=[line.split('\t')[2] for line in (folder/f'{label}_{lang}.tsv').read_text().splitlines()]
        records=out[start:start+len(truth)]
        start+=len(truth)
        scores=[sum(y in example[column][:3] for example,y in zip(records,truth,strict=True)) for column in range(3)]
        if expand:
            for column,limit in ((0,12),(3,12),(4,12),(3,3),(4,3)):
                scores.append(sum(y in example[column][:limit] for example,y in zip(records,truth,strict=True)))
        result.append((label,lang,len(truth),*scores))
    assert start==len(out)
    return result

def main():
    folder=Path(sys.argv[1]).resolve()
    with tempfile.TemporaryDirectory() as tmp:
        w=Path(tmp)
        suite['prepare_java'](w)
        cp='out:'+suite['ANDROID_JAR']
        (w/'Options.java').write_text(r'''package com.zinwa.p26touch;
import android.content.Context;
import java.nio.file.*;
import java.util.*;
public class Options {
    public static void main(String[] codes) throws Exception {
        for(int i=0;i<codes.length;i++) {
            String code=codes[i];
            NextRanker.Index index=NextRanker.Index.load(new Context(),code);
            List<String> rows=new ArrayList<>();
            for(String s:Files.readAllLines(Path.of(code+".ctx"))) {
                rows.add(String.join("\t",index.window.predict(i,"","",s,12)));
            }
            Files.write(Path.of(code+".pool"),rows);
        }
    }
}''')
        run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out','Options.java'],w)
        for lang in languages:
            with (w/(lang+'.ctx')).open('w') as stream:
                for name in ('eval','assistant_test'):
                    for row in (folder/f'{name}_{lang}.tsv').read_text().splitlines():
                        print(row.split('\t')[3],file=stream)
        run([suite['JAVA'],'-Xmx480m','-cp',cp,'com.zinwa.p26touch.Options',*languages],w)
        expand='--expand' in sys.argv[2:]
        enriched=Path(sys.argv[sys.argv.index('--enriched')+1]).resolve() if '--enriched' in sys.argv[2:] else None
        extra=' deployed12 counts12 expanded12 counts3 expanded3' if expand else ''
        print('split lang count deployed_pool unpruned_only rank_fusion'+extra,flush=True)
        with ProcessPoolExecutor(3) as pool:
            jobs=((i,l,w,folder,expand,enriched) for i,l in enumerate(languages))
            for rows in pool.map(score,jobs):
                for row in rows:print(*row,flush=True)
if __name__=='__main__':main()
