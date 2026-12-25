"""Run from the temporary build folder. Score exact EditText contents, including whitespace."""
import argparse
import csv
from pathlib import Path
import subprocess
import sys


# name, instrumentation mode, count, pause between presses, hold time on Enter
FR = [('french','french',12,80,50), ('fr','full',60,14,0)]
BOTH = [('right','right',7,85,0), ('enter','enter',10,85,0), ('held','enter',10,85,75),
        ('edits','edits',25,14,0), ('new','new',40,14,0), ('full','full',120,14,0),
        ('actions','actions',4,14,0)]
OTHER = [(code,'multi',300,8,0) for code in ('tr','de','es','it')]
EAST = [(code,'east',4,35,0) for code in ('zh','ja','ko')]
LINES = {
    'salut~':'Salut', 'bonjout~':'Bonjour', 'tu es la~':'Tu es là',
    'bien sur~':'Bien sûr', 'je suis la~':'Je suis là', 'your right~':"You're right",
    'tu es la ~':'Tu es là', 'bonjout ~':'Bonjour ', 'tu es la  ~':'Tu es là. ',
    'bonjout  ~':'Bonjour. ', 'bien sur  ~':'Bien sûr. ',
    'tu aurais du venir~':'Tu aurais dû venir', 'tu aurais du venir ~':'Tu aurais dû venir ',
}

EDIT_TARGETS = [
    "Your right ",
    "You're right about ",
    "Your right about",
    "Your right about ",
    "It's working. ",
    "Its working",
    "Tu aurais du ",
    "Tu aurais dû le faire ",
    "Tu aurais du le faire",
    "Tu aurais du le faire ",
    "À côté ",
    "A cote",
    "A cote ",
    "Bonjout ",
    "Your right about ",
    "They right about ",
    "Bien sûr. ",
    "Tu es là\\n",
    "Merci abi ",
    "Merci abi à demain ",
    "Une update ",
    "Le build ",
    "Qwertzuiop asdfghjkl yxcvbnm ",
    "bonjout ",
    "bonjout "
]


def read_cases():
    cases = {}
    for group in ('phrases','holdout','new','right','multi','east'):
        with open('assets/'+group+'.tsv') as f:
            for row in csv.DictReader(f,delimiter='\t'):
                cases[group,row['frappe']+' '] = row['langue'],row['attendu']+('' if row['langue'] in ('zh','ja') else ' ')
    return cases


def rows(path):
    for line in path.read_text().splitlines():
        if 'stream=ROW\t' in line:
            group,typed,actual,*nums = line.split('stream=ROW\t')[1].split('\t')
            yield group,typed,actual,*map(int,nums)


def check(name, mode, count, pause, hold, serial):
    path = Path(name+'.txt')
    if serial:
        args = ['adb','-s',serial,'shell','am','instrument','-w','-r',
                '-e','mode',mode,'-e','delay',str(pause),'-e','hold',str(hold)]
        if name == 'fr' or mode in ('multi','east'):
            args.extend(['-e','lang',name])
        with path.open('w') as stream:
            subprocess.run(args+['local.p26.validation/.Run'],check=True,stdout=stream)
    log = path.read_text().splitlines()
    data = list(rows(path))
    cases = read_cases()
    if (len(data)!=count or f'INSTRUMENTATION_RESULT: stream=DONE {count}' not in log
            or 'INSTRUMENTATION_CODE: -1' not in log):
        raise RuntimeError(f'{name} incomplete. Inspect {path}')
    if mode in ('full', 'new', 'right', 'multi', 'east'):
        groups = ('phrases', 'holdout') if mode == 'full' else (mode,)
        expected = [(group, typed) for (group, typed), (language, _) in cases.items()
                    if group in groups and (name in ('new','right','full') or language == name)]
        if [(row[0], row[1]) for row in data] != expected:
            raise RuntimeError(f'{name} does not match the ordered input corpus')
    matched = keys = 0
    with path.with_suffix('.tsv').open('w') as out:
        writer = csv.writer(out,delimiter='\t',lineterminator='\n')
        writer.writerow(['lot','frappe','attendu','obtenu','exact','touches','avant_IME',
                         'directes','commits','suppressions','duree_ms'])
        for i,(group,typed,actual,*metrics) in enumerate(data):
            if mode=='edits':
                target = EDIT_TARGETS[i]
            elif mode in ('enter','french','actions'):
                target = LINES[typed]+('' if mode=='actions' else '\\n')
            else:
                lang,target = cases[group,typed]
                if name=='fr' and lang!='fr':
                    raise RuntimeError('Expected French subset')
            ok = actual==target and metrics[3]>0
            keys += metrics[0]
            matched += ok
            writer.writerow([group,typed,target,actual,int(ok),*metrics])
            if not ok:
                print(name,repr(typed),repr(target),'got',repr(actual))
    print(f'{name} {matched}/{count} ({keys} keys)',flush=True)
    return matched==count


if __name__=='__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('group',choices=['fr','both','all']+[s[0] for s in OTHER+EAST])
    parser.add_argument('--serial',help='Inject test input into the test app on this device. Omit for offline scoring.')
    args = parser.parse_args()
    if args.serial and args.group=='all':
        parser.error('Run each group separately with its corresponding dictionaries enabled.')
    suites = {'fr':FR, 'both':BOTH, 'all':FR+BOTH+OTHER+EAST}
    suites.update({s[0]:[s] for s in OTHER+EAST})
    results = [check(*case,args.serial) for case in suites[args.group]]
    sys.exit(0 if all(results) else 1)
