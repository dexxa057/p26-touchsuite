"""Reproduce the two held-out next-token series and the physical-prefix series.
Usage: python3 tests/language380.py path-to-source path-to-eval-dir out.csv
"""
import csv,runpy,sys,tempfile
from pathlib import Path
src,data,out=[Path(p).resolve() for p in sys.argv[1:]]
suite=runpy.run_path(str(src/'scripts/verify_v3_audit.py'))
run=suite['run']
with tempfile.TemporaryDirectory() as work:
    w=Path(work)
    suite['prepare_java'](w)
    cp='out:'+suite['ANDROID_JAR']
    driver = Path(__file__).with_name('Language380.java').resolve()
    run([suite['JAVAC'], '--release', '11', '-cp', cp, '-d', 'out', str(driver)], w)
    with out.open('w',newline='') as f:
        writer=csv.writer(f)
        writer.writerow(['profile','language','series','letters','n','first','trio','first_bitmap','trio_bitmap'])
        for hybrid in ('false','true'):
            for i,lang in enumerate('fr en tr de es it zh ko ja'.split()):
                logs=run([suite['JAVA'],'-Xmx490m','-Dmask='+str(1<<i),'-Dhybrid='+hybrid,'-cp',cp,
                       'com.zinwa.p26touch.Language380',str(data/f'eval_{lang}.tsv'),str(data/f'new_{lang}.tsv')],w)
                lines=[line[5:].split(',') for line in logs.splitlines() if line.startswith('LANG ')]
                assert len(lines)==(8 if i<6 else 2)
                for key,*values in lines:
                    writer.writerow(['hybrid' if hybrid=='true' else 'stable',lang,key.split('_')[0],*values])
                print(lang,hybrid,lines[0][:5],flush=True)
                f.flush()
