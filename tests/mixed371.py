"""Diagnostic code switching, 1,000 distinct combinations, three active language masks."""
import csv, tempfile, runpy, sys
from pathlib import Path
from collections import Counter

here=Path(__file__).resolve().parent
suite=runpy.run_path(str(here.parent/'scripts/verify_v3_audit.py'))
run=suite['run']

def cases():
    # Keep whole messages grammatical when changing addressee or time.
    for prefix in ('salut bro','merci abi','merci team','hello team','hello bro',
                   'bonjour team','salut team','merhaba abi','hey bro','ok team'):
        for stem in ('je vais faire le build','on teste le clavier','on regarde le replay',
                     'je teste le wifi','je vais faire une update','on fait un call',
                     'je regarde le code','on teste le build','on va faire un test','on fait le point'):
            for end in ('demain','ce soir','demain matin','demain soir','ce matin'):
                text=f'{prefix} {stem} {end}'
                yield 'mix','conserver',text,text.capitalize()
        for stem in ('please check the build','please check the code','please check the apk',
                     'please test the keyboard','please check the update'):
            for end in ('today','tomorrow','tonight','next week','this week'):
                text=f'{prefix} {stem} {end}'
                yield 'mix','conserver',text,text.capitalize()
        for stem,correct in [('a demain','à demain'),('a bientot','à bientôt'),('nasilsin','nasılsın'),
                             ('gunaydin','günaydın'),('tesekkur ederim','teşekkür ederim')]:
            for interjection in ('merci','ok','abi','bro','team'):
                text=f'{prefix} {interjection} '
                yield 'mix','corriger',text+stem,text.capitalize()+correct

with tempfile.TemporaryDirectory() as temp:
    work=Path(temp)
    data=list(cases())
    assert len(set(data))==len(data)==1000
    suite['prepare_java'](work)
    cp='out:'+suite['ANDROID_JAR']
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(here/'Probe.java')],work)
    (work/'empty').touch()
    with (work/'input.tsv').open('w') as f:
        csv.writer(f,delimiter='\t',lineterminator='\n').writerows(data)
    for mask in [7,63,511]:
        lines=run([suite['JAVA'],'-Xmx512m',f'-Dmask={mask}','-cp',cp,
                   'com.zinwa.p26touch.Probe','empty','mix','101081','input.tsv'],work)
        totals=Counter()
        for line in lines.splitlines():
            group,kind,raw,expected,actual=line.split('\t')
            totals[kind]+=1
            if expected!=actual:
                totals['miss-'+kind]+=1
                if '--verbose' in sys.argv or totals['miss-'+kind]<=5: print(mask,raw,expected,actual,flush=True)
        assert sum(totals[k] for k in ('corriger','conserver'))==1000
        print(mask,dict(totals),flush=True)
