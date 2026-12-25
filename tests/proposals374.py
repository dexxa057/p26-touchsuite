"""Measure new neural outputs separately from reranking and display rules.
Only the aggregate counters leave the private host JVM. Projecting an
unconditional head *after* prediction is diagnostic and cannot change the HUD.
"""
from concurrent.futures import ThreadPoolExecutor
import argparse
from pathlib import Path
import runpy
import tempfile

root = Path(__file__).resolve().parents[1]
suite = runpy.run_path(str(root/'scripts/verify_v3_audit.py'))
run = suite['run']
languages = 'fr en tr de es it zh ko ja'.split()


def measure(data, without_bias=False):
    with tempfile.TemporaryDirectory() as td:
        w = Path(td)
        suite['prepare_java'](w)
        cp = 'out:'+suite['ANDROID_JAR']
        window = w/'WindowModel.java'
        reader = w/'SequenceModel.java'
        marker = 'sequence.propose(w.recurrent,lang,options,w.ranks,w.features,w.keys);'
        model = window.read_text()
        assert model.count(marker) == 1
        window.write_text(model.replace(marker, '''{
                OutputTrial.initial=new ArrayList<>(options);
                '''+marker+'''
                OutputTrial.after=new ArrayList<>(options);
                OutputTrial.state=w.recurrent;
                OutputTrial.model=sequence;
                OutputTrial.language=lang;
            }'''))
        seq = reader.read_text()
        if without_bias:
            load = 'loadForms(c),loadBias(c)'
            assert seq.count(load) == 1
            seq = seq.replace(load, 'loadForms(c),null')
        marker = '        project(w,lang);'
        assert seq.count(marker) == 1
        reader.write_text(seq.replace(marker, marker+' OutputTrial.called=true;'))
        driver = (root/'tests/Score374.java').read_text()
        driver = driver.replace('public final class Score374 {', '''public final class OutputTrial {
    static boolean called;
    static List<String> initial,after;
    static SequenceModel model;
    static SequenceModel.State state;
    static int language;

    static boolean has(List<String> list,String s) {
        return list.stream().anyMatch(s::equalsIgnoreCase);
    }''')
        driver = driver.replace('            int n=0,', '''            int invoked=0,replaced=0,visible=0,correct=0,missed=0;
            int extra=0,unknown=0,neural=0,raw=0,joined=0;
            int n=0,''')
        driver = driver.replace('                List<String> result=', '''                called=false;
                initial=after=null;
                List<String> result=''')
        driver = driver[:driver.index('                n++;')]+r'''                n++;
                if(initial==null)continue;
                if(language!=Integer.numberOfTrailingZeros(mask) || after.size()!=12 ||
                        !initial.get(0).equals(after.get(0)) || new HashSet<>(after).size()!=12)
                    throw new AssertionError("Invalid proposal");
                if(called)invoked++;
                List<String> added=new ArrayList<>(after);
                added.removeAll(initial);
                if(added.size()>1 || (!called && !initial.equals(after)))
                    throw new AssertionError("More than one replacement or stale outputs");
                if(!added.isEmpty()) {
                    replaced++;
                    String fresh=added.get(0);
                    if(has(result,fresh))visible++;
                    if(fresh.equalsIgnoreCase(r[2])) {
                        extra++;
                        if(has(result,fresh))correct++;
                    }
                }
                if(has(initial,r[2]) && !has(after,r[2]))missed++;
                if(state.length==0)continue;
                // The independent, unconditioned head is evaluated here
                // only after the actual displayed strings have been saved.
                if(!called)model.project(state,language);
                SequenceModel.select(state);
                boolean hit=false;
                for(int j=0;j<12;j++) {
                    int id=state.winners[j];
                    String token=model.word(language,id);
                    if(token==null || id==0)throw new AssertionError("missing output");
                    if(token.equalsIgnoreCase(r[2]))hit=true;
                }
                if(model.id(language,r[2])==0)unknown++;
                if(hit)neural++;
                if(!has(initial,r[2]) && hit)raw++;
                if(has(initial,r[2]) || hit)joined++;
            }
            System.out.printf("%s n=%d projected=%d new=%d visible=%d added_hits=%d visible_hits=%d lost=%d outside_vocab=%d head12=%d extra_head=%d union=%d%n",
                Path.of(file).getFileName(),n,invoked,replaced,visible,extra,correct,missed,unknown,neural,raw,joined);
        }
    }
}'''
        reader.write_text(reader.read_text().replace('private int id(', 'int id('))
        (w/'OutputTrial.java').write_text(driver)
        run([suite['JAVAC'], '--release', '11', '-cp', cp, '-d', 'out',
             'OutputTrial.java', reader.name, window.name], w)

        def score(i):
            return run([suite['JAVA'], '-Xmx420m', f'-Dmask={1 << i}', '-cp', cp,
                        'com.zinwa.p26touch.OutputTrial', str(data/f'eval_{languages[i]}.tsv')],w)

        with ThreadPoolExecutor(3) as pool:
            for rows in pool.map(score, range(len(languages))):
                print(rows.strip(),flush=True)


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('data', type=Path)
    cli.add_argument('--without-bias', action='store_true',
                     help='Keep the GR74 head and spellings but disable OB74 in the temporary JVM')
    args = cli.parse_args()
    measure(args.data.resolve(), args.without_bias)
