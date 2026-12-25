"""Pure host JVM, no personal history. Run on a separate v3.7.3 tree for comparison."""
from pathlib import Path
import runpy,sys,tempfile
here=Path(__file__).resolve().parent
suite=runpy.run_path(str(Path.cwd()/'scripts/verify_v3_audit.py'))
run=suite['run']
with tempfile.TemporaryDirectory() as tmp:
    w=Path(tmp)
    suite['prepare_java'](w)
    cp='out:'+suite['ANDROID_JAR']
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(here/'Score374.java')],w)
    folder=Path(sys.argv[1]).resolve()
    for i,lang in enumerate('fr en tr de es it zh ko ja'.split()):
        if len(sys.argv)>3 and lang not in sys.argv[3:]:continue
        cmd=[suite['JAVA'],'-Xmx650m','-Dmask='+str(1<<i),'-cp',cp,'com.zinwa.p26touch.Score374']
        files=[folder/f'{prefix}_{lang}.tsv' for prefix in ('eval','assistant_test','conversation','assistant_dev','chat_test')]
        if sys.argv[2]=='split':
            groups={}
            for line in (folder/f'held_{lang}.tsv').read_text().splitlines():
                source=line.split('\t')[-1]
                assert source in ('wiki','tatoeba','chat')
                groups.setdefault(source,[]).append(line)
            files=[]
            for name,rows in groups.items():
                sample=w/f'{name}_{lang}.tsv'
                sample.write_text('\n'.join(rows)+'\n')
                files.append(sample)
        elif sys.argv[2]=='new':files=[folder/f'{k}_{lang}.tsv' for k in ('trees','requests','korean')]
        elif sys.argv[2]=='blind':files=[folder/f'unseen_{lang}.tsv']
        elif sys.argv[2]!='-':files+=[Path(sys.argv[2]).resolve()/f'held_{lang}.tsv']
        print(run(cmd+[str(f) for f in files],w).strip(),flush=True)
