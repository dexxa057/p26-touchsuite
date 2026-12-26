"""Export a compact comparison table from the paired Java replays."""
import csv, sys
from pathlib import Path
from measure import LANGS, TARGET

def export(home, dest):
    scores={}
    for file in ('compare.txt','candidate.txt'):
        for line in (home/'logs'/file).read_text().splitlines()[1:]:
            name,mode,group,lang,*counts=line.split()
            n,a,b,c,d,g,l=map(int,counts)
            assert c+g-l==d
            scores[mode,group,lang,name]=(n,a,b,c,d,g,l)
    with dest.open('w',encoding='utf-8-sig',newline='') as stream:
        writer=csv.writer(stream,delimiter=';',lineterminator='\n')
        writer.writerow(['Configuration','Série','Langue','Effectif','Objectif trio','Trio 3.7.4',
                         'Trio partagé','Trio dédié','Trio candidat','Gains','Pertes',
                         'Premier 3.7.4','Premier candidat'])
        for mode,group in [('solo','eval'),('all','eval'),('pair','eval'),('solo','assistant_test'),
                           ('solo','chat_test'),('solo','ko'),('solo','fresh')]:
            for i,lang in enumerate(LANGS+['all']):
                row=mode,group,lang
                n,a,b,c,d,g,l=scores[(*row,'candidate')]
                if n==0:continue
                target=TARGET[i] if lang!='all' and mode=='solo' and group=='eval' else ''
                comparison=[scores[(*row,m)][4] if (*row,m) in scores else '' for m in ['shared','separate']]
                writer.writerow([mode,group,lang,n,target,c,*comparison,d,g,l,a,b])

if __name__=='__main__':export(Path(sys.argv[1]),Path(sys.argv[2]))
