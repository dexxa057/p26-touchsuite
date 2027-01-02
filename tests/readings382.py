"""One reading per complete word, public fixtures only, both rankers."""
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
        cmd([suite['JAVAC'],'--release','11','-encoding','UTF-8','-cp',cp,'-d','out',str(here/'Readings382.java')],w)
        for mask,lang in [(64,'zh'),(256,'ja')]:
            for hybrid in ['false','true']:
                digits=cmd([suite['JAVA'],'-Xmx490m','-Dmask='+str(mask),'-Dhybrid='+hybrid,
                    '-Dcontext384='+str('--context384' in sys.argv).lower(),'-cp',cp,'com.zinwa.p26touch.Readings382'],w).strip()
                assert len(digits)==24 and set(digits)<=set('013')
                result[lang,'stable' if hybrid=='false' else 'hybrid']=digits
    return result
old=run(Path(sys.argv[1]).resolve())
new=run(here.parent)
with Path(sys.argv[2]).open('w') as stream:
    writer=csv.writer(stream,lineterminator='\n')
    header='lang profile n first_381 first_382 trio_381 trio_382 new_hits lost_hits'
    if '--context384' in sys.argv:header=header.replace('382','384').replace('381','383')
    writer.writerow(header.split())
    for k,x in old.items():
        y=new[k]
        writer.writerow([*k,len(x),x.count('1'),y.count('1'),len(x)-x.count('0'),len(y)-y.count('0'),
            sum(i=='0' and j!='0' for i,j in zip(x,y)),sum(j=='0' and i!='0' for i,j in zip(x,y))])
        assert x.count('1')<=y.count('1') and x.count('0')>=y.count('0')
