"""Export anonymised features from an isolated JVM copy. Inputs are v375 train/dev only."""
from pathlib import Path
import runpy,sys,tempfile
from concurrent.futures import ThreadPoolExecutor

src=Path(__file__).resolve().parents[1]
suite=runpy.run_path(str(src/'scripts/verify_v3_audit.py'))
run=suite['run']
data,out=[Path(p).resolve() for p in sys.argv[1:]]
out.mkdir(exist_ok=True,parents=True)
with tempfile.TemporaryDirectory() as work:
    w=Path(work)
    suite['prepare_java'](w)
    cp='out:'+suite['ANDROID_JAR']
    bridge=w/'ContextBridge.java'
    s=bridge.read_text()
    s=s.replace('ModelData.open(c,"bridge_rank.idx")','ByteBuffer.allocate(12+4*(HIDDEN*(WIDTH+2)+1)).order(ByteOrder.LITTLE_ENDIAN).putInt(0x31385242).putInt(WIDTH).putInt(HIDDEN).rewind()')
    s=s.replace('        choose(s,base);','        BridgeSamples381.state=s;')
    # Export all candidates as in 3.8.1. The on-device early exits
    # intentionally omit rows that are still needed as training negatives.
    s=s.replace('if(eligible==s.size)return;', '')
    s=s.replace('if(depth<2)return false;', 'if(depth<2)return true;')
    start=s.index('        for(int i=0;i<s.votes.n;i++)if(s.votes.prob[i]>=51)')
    stop=s.index('\n    }',start)
    s=s[:start]+'        return true;'+s[stop:]
    s=s.replace('        if(!possible)return;', '        evaluate(s,w,1);')
    bridge.write_text(s)
    driver=(src/'tests/Score374.java').read_text()
    driver=driver.replace('public final class Score374 {','public final class BridgeSamples381 { static ContextBridge.State state;')
    driver=driver.replace('for(String file:args) {','''for(String file:args)try(java.io.BufferedOutputStream out=new java.io.BufferedOutputStream(
                new java.io.FileOutputStream(Path.of(file).getFileName()+".records"))) {''')
    driver=driver.replace('List<String> result=', 'state=null; List<String> result=')
    driver=driver[:driver.index('                n++;')]+'''
                if(state==null){ n++; continue; }
                int y=32;
                for(int i=0;i<state.size;i++)if(r[2].equalsIgnoreCase(state.words[i]))y=i;
                out.write(y);
                for(float[] row:state.input)for(float x:row)out.write(Math.max(0,Math.min(255,Math.round(128*x))));
            }
        }
    }
}
'''
    (w/'BridgeSamples381.java').write_text(driver)
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out','BridgeSamples381.java','ContextBridge.java'],w)
    def one(lang):
        i='fr en tr de es it zh ko ja'.split().index(lang)
        files=[data/f'{group}_{lang}.tsv' for group in ('train','dev')]
        run([suite['JAVA'],'-Xmx490m','-Dmask='+str(1<<i),'-cp',cp,
             'com.zinwa.p26touch.BridgeSamples381',*map(str,files)],w)
        for f in files:
            records=w/(f.name+'.records')
            total=len(f.read_text().splitlines())
            size=records.stat().st_size
            assert size%769==0 and 0<=total-size//769<=max(1,total//1000),(lang,total,size//769)
            print(f.name, total-size//769, "contexts skipped by IME")
            records.replace(out/records.name)
        print(lang,flush=True)
    with ThreadPoolExecutor(3) as pool:list(pool.map(one,'fr en tr de es it zh ko ja'.split()))
