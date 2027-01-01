"""Measure one exception and two successive choices after an older habit."""
import csv,runpy,sys,tempfile
from pathlib import Path
here=Path(__file__).resolve().parent
def run(src):
    suite=runpy.run_path(str(src/'scripts/verify_v3_audit.py'))
    cmd=suite['run']
    result={}
    with tempfile.TemporaryDirectory() as work:
        w=Path(work)
        suite['prepare_java'](w)
        cp='out:'+suite['ANDROID_JAR']
        cmd([suite['JAVAC'],'--release','11','-encoding','UTF-8','-cp',cp,'-d','out',str(here/'Adaptation382.java')],w)
        for i,lang in enumerate('fr en tr de es it zh ko ja'.split()):
            data=cmd([suite['JAVA'],'-Xmx490m','-Dmask='+str(1<<i),'-cp',cp,'com.zinwa.p26touch.Adaptation382'],w)
            values=list(map(int,data.strip().split(',')))
            assert len(values)==4 and all(0<=v<=3 for v in values)
            result[lang]=values
    return result
old=run(Path(sys.argv[1]).resolve())
new=run(here.parent)
with Path(sys.argv[2]).open('w') as stream:
    writer=csv.writer(stream,lineterminator='\n')
    writer.writerow(['lang','n']+[k+'_'+v for k in ('initial','switch','exception','both_trio') for v in ('381','382')])
    for lang in old:
        writer.writerow([lang,3,*[n for pair in zip(old[lang],new[lang]) for n in pair]])
        assert all(b>=a for a,b in zip(old[lang],new[lang])), lang
