"""End-to-end C++ routing, Java ranking and post-key confidence gate on synthetic traces."""
import gzip,runpy,subprocess,tempfile,sys
from pathlib import Path
from collections import Counter
root=Path.cwd()
tool=runpy.run_path('scripts/verify_v3_audit.py')
run=tool['run']
with tempfile.TemporaryDirectory() as td:
    w=Path(td)
    tool['prepare_java'](w)
    tool['build_and_run_cpp_tests'](w)
    cpp=(w/'check_v3.cpp').read_text().split('int main() {')[0]
    cpp=cpp.replace('tick += 9000;', 'tick += step_us;').replace('static void touch(', 'static int step_us=9000;\nstatic void touch(')
    mode="production"
    cpp+=r"""
#include <sstream>
int main() {
    int count,dt,x[512],y[512];
    while(scanf("%d %d",&count,&dt)==2) {
        for(int i=0;i<count;i++)if(scanf("%d %d",&x[i],&y[i])!=2)return 2;
        for(int gap:{500,300,200,100,50}) {
            tick+=1000000; client_tx.clear(); trace.clear();
            P26Daemon d;
            d.clients.push_back(make_authed_client(1));
            d.handle_client_line("IME 1 1 0",&d.clients[0]);
            d.handle_client_line("F_TRACK 1",&d.clients[0]);
            step_us=dt*1000;
            d.last_mech_key_us=tick+step_us-gap*1000;
            for(int i=0;i<count;i++)touch(d,x[i],y[i]);
            touch(d,x[count-1],y[count-1],false);
            auto text=client_tx[1];
            std::string kind="other";
            for(const auto& tag: {"PULL_DIGIT","G_CANCEL","WDEL","FLICK","G_END"})
                if(text.find(tag)!=std::string::npos)kind=tag;
            printf("%d %s",gap,kind.c_str());
            if(kind=="G_END") {
                std::istringstream input(text);
                std::string line;
                int a,b,c;
                while(std::getline(input,line)) {
                    if(sscanf(line.c_str(),"G_START %d %d",&a,&b)==2) printf(" %d %d 0",a,b);
                    if(sscanf(line.c_str(),"G_MOVE %d %d %d",&a,&b,&c)==3)printf(" %d %d %d",a,b,c);
                    if(sscanf(line.c_str(),"G_END %d %d",&a,&b)==2)printf(" %d %d 0",a,b);
                }
            }
            printf("\n");
        }
    }
}
"""
    (w/'replay.cpp').write_text(cpp)
    run(['clang++','-std=c++20','-O2','-isysroot',subprocess.check_output(['xcrun','--show-sdk-path'],text=True).strip(),'replay.cpp','-o','replay'],w)
    # Hand-constructed counterexamples, not a population of measured thumb movements.
    brushes=[]
    for height in (150,453,755):
        for span in (390,550,810):
            for direction in (-1,1):
                for steps in (10,12,15):
                    for tilt in (0,-85,85):
                        points=[(int(1550+span*direction*i/(steps-1)),int(height+tilt*i/(steps-1))) for i in range(steps)]
                        brushes.append(str(steps)+' 10 '+' '.join(str(x)+' '+str(y) for x,y in points))
    sim=subprocess.check_output(['./replay'],cwd=w,text=True,input='\n'.join(brushes)+'\n')
    for testgap in [500,300,200,100,50]:
        stats=Counter(r.split()[1] for r in sim.splitlines() if int(r.split()[0])==testgap)
        assert sum(stats.values())==162
        if testgap<360: assert stats['G_END']==stats['WDEL']==0,stats
        print('CONTROL',mode,testgap,dict(stats),flush=True)
    # QWERTZ. P, O, U, R are aligned on the top row. A real word with a straight route.
    xs=[3070,2747,2101,1131]
    straight=[(round(xs[max(0,i-1)]+(x-xs[max(0,i-1)])*min(1,(j+1)/3)),151) for i,x in enumerate(xs) for j in range(5)]
    # A small hooked brush that returns in the other direction. No intent ground truth.
    hook=[(1300+i*80,453) for i in range(7)]+[(1780-i*65,453+i*20) for i in range(1,7)]
    for name,points in [('pour',straight),('hook',hook)]:
        sample=str(len(points))+' 10 '+' '.join(str(x)+' '+str(y) for x,y in points)
        sim=subprocess.check_output(['./replay'],cwd=w,text=True,input=sample+'\n')
        if name=='pour':assert all('G_END' in line for line in sim.splitlines() if not line.startswith('50 '))
        if name=='hook':assert all('G_END' not in line for line in sim.splitlines() if not line.startswith('500 '))
        print('PROBE',mode,name,[(row.split()[0],row.split()[1]) for row in sim.splitlines()],flush=True)
    if '--control' in sys.argv:sys.exit(0)
    m=Path('tests/device/bench/Measure.java').read_text()
    trials=m[m.index('    private String wordTrials'):m.index('                long start=System.nanoTime();')]
    trials=trials.replace('private String wordTrials','static void wordTrials').replace('sample_dict_', 'dict_').replace('getTargetContext().getAssets().open(name)','new java.io.FileInputStream("android/assets/"+name)')
    src="""package com.zinwa.p26touch;
import java.util.*;
import java.nio.file.*;
import android.content.Context;
public class Replay {
    static int mask,layout=0;
    static ArrayList<String> targets=new ArrayList<>();
    static StringBuilder input=new StringBuilder();
    static ArrayList<String> routes=new ArrayList<>();
"""+trials+r"""
                n++;
                targets.add(target);routes.add(letters);
                input.append(count+" "+(n%3==0?5:n%3==1?12:21));
                for(int i=0;i<count;i++)input.append(" "+Math.round(x[i]*3232)+" "+Math.round(y[i]*3232));
                input.append("\n");
            }
        }
    }
    public static void main(String[] args) throws Exception {
        mask=Integer.getInteger("mask");
        Prefs.learn=false;
        Prefs.scriptMode=mask==64?1:mask==128?2:mask==256?3:0;
        GlideDecoder decoder=GlideDecoder.get(new Context());
        for(int i=0;i<2000 && !decoder.isReady();i++)Thread.sleep(10);
        if(!decoder.isReady())throw new AssertionError("not loaded");
        wordTrials(decoder,true);
        if(targets.size()!=1200)throw new AssertionError();
        Files.write(Path.of("targets"),targets);
        Files.writeString(Path.of("paths"),input.toString());
        if(new ProcessBuilder("./replay").redirectInput(new java.io.File("paths"))
                .redirectOutput(new java.io.File("outputs")).start().waitFor()!=0) throw new AssertionError();
        List<String> rows=Files.readAllLines(Path.of("outputs"));
        if(rows.size()!=6000)throw new AssertionError();
        int i=0;
        String old="";
        List<String> results=null;
        for(String row:rows) {
            String[] t=row.split(" ");
            String target=targets.get(i/5);
            int rank=0;
            if(t[1].equals("G_END")) {
                String sequence=row.substring(row.indexOf(' '));
                if(!sequence.equals(old)) {
                    GestureTrace path=new GestureTrace();
                    for(int j=2;j<t.length;j+=3) {
                        float x=PassportLayout.toIsoX(Integer.parseInt(t[j]),3232);
                        float y=PassportLayout.toIsoY(Integer.parseInt(t[j+1]),3232,906);
                        if(j==2)path.start(x,y);
                        else if(j==t.length-3)path.finish(x,y);
                        else path.move(x,y,Integer.parseInt(t[j+2]));
                    }
                    results=decoder.decodeTrace(path,"","",false);
                    old=sequence;
                }
                if(Integer.parseInt(t[0])>=360 || decoder.confidentGlide()) {
                    for(int j=0;j<results.size();j++)if(target.equalsIgnoreCase(results.get(j)))rank=j+1;
                }
            }
            System.out.printf("%s %s %d %d %d%n",t[0],t[1],rank,(t.length-2)/3,5*routes.get(i/5).length());
            i++;
        }
        System.exit(0);
    }
}
"""
    (w/'Replay.java').write_text(src)
    cp='out:'+tool['ANDROID_JAR']
    run([tool['JAVAC'],'--release','11','-cp',cp,'-d','out','Replay.java'],w)
    totals={k:Counter() for k in (500,300,200,100,50)}
    for index,code in enumerate('fr en tr de es it zh ko ja'.split()):
        cmd=[tool['JAVA'],'-Xmx650m','-Dmask='+str(1<<index),'-cp',cp,'com.zinwa.p26touch.Replay']
        current={k:Counter() for k in totals}
        lines=run(cmd,w).splitlines()
        assert len(lines)==6000
        if '--export' in sys.argv:
            target=Path(sys.argv[sys.argv.index('--export')+1])
            target.mkdir(exist_ok=True)
            labels=(w/'targets').read_text().splitlines()
            frames=(w/'outputs').read_text().splitlines()
            assert len(labels)==1200 and len(frames)==6000
            with gzip.open(target/f'strokes_{code}.gz','wt') as stream:
                for idx,frame in enumerate(frames):print(labels[idx//5],frame,file=stream)
        for line in lines:
            gap,kind,rank,sent,points=line.split()
            r=current[int(gap)]
            r['n']+=1
            r[kind]+=1
            r['top1']+=rank=='1'
            r['top3']+=rank!='0'
            r['shortened']+=kind=='G_END' and int(sent)<int(points)+1
        for gap,r in current.items():
            totals[gap].update(r)
            print(code,gap,dict(r),flush=True)
    for k,v in totals.items():print('all',k,dict(v))
    assert all(v["n"]==10800 for v in totals.values())
    for k in (100,200):
        assert totals[500]['top3']-totals[k]['top3']<=216
