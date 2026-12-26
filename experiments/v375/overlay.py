"""Generate disposable Android sources from an unmodified v3.7.4 archive."""
from pathlib import Path
import shutil, subprocess, sys
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[1]
BASE='71ae937ae2077c35b92438f946072072b8bf138a'


def export(home):
    home.mkdir(exist_ok=True,parents=True)
    ref=home/'ref'
    ref.mkdir(exist_ok=True)
    if any(ref.iterdir()):raise ValueError('Use an empty reference folder')
    with subprocess.Popen(['git','archive',BASE,'android','scripts','tests','daemon'],
                          cwd=ROOT,stdout=subprocess.PIPE) as archive:
        subprocess.run(['tar','-x','-C',str(ref)],stdin=archive.stdout,check=True)
        if archive.wait()!=0:raise ValueError('Missing v3.7.4')
    shutil.copytree(ref,home/'candidate')


def overlay(home):
    ref=home/'ref'
    dst=home/'candidate'
    src=Path('android/src/com/zinwa/p26touch')
    def rewrite(path,*pairs):
        before=(ref/path).read_text()
        for marker,replacement in pairs:
            if before.count(marker)!=1:raise ValueError(marker)
            before=before.replace(marker,replacement)
        (dst/path).write_text(before)
    rewrite('android/AndroidManifest.xml',('versionCode="19"','versionCode="20"'),
            ('versionName="3.7.4"','versionName="3.7.5"'))
    rewrite('scripts/build.sh',('APP_VERSION="3.7.4"','APP_VERSION="3.7.5"'),
            ('APP_VERSION_CODE="19"', 'APP_VERSION_CODE="20"'),
            ('sequence.idx,outputs.idx,output_bias.idx}',
                                'sequence.idx,outputs.idx,output_bias.idx,rerank.idx}'))
    rewrite('scripts/verify_v3_audit.py',
            ('"ShortlistRanker","SequenceModel"', '"ShortlistRanker","FinalRanker","SequenceModel"'),
            ('"ShortlistRanker.java", "SequenceModel.java"', '"ShortlistRanker.java", "FinalRanker.java", "SequenceModel.java"'))
    rewrite(src/'ShortlistRanker.java',
            ('ShortlistRanker(ByteBuffer data) {','''ShortlistRanker(ByteBuffer data) { this(data,WIDTH); }
    ShortlistRanker(ByteBuffer data,int expected) {'''),
            ('width!=WIDTH','width!=expected || width>127'),
            ('column>=WIDTH','column>=width'))
    rewrite(src/'WindowModel.java',
        ('private final ShortlistRanker ranker;','''private final ShortlistRanker ranker;
    private FinalRanker second;'''),
        ('private static final class State {','''static final class State {
        final double[][] sources=new double[3][MAX+EXTRA];
        final String[] original=new String[12];
        final float[][] enhanced=new float[12][FinalRanker.WIDTH];
        String last,previous;'''),
        ('return new WindowModel(data,prior,ShortlistRanker.load(c),extra,wb,sk,SequenceModel.load(c));',
         '''WindowModel model=new WindowModel(data,prior,ShortlistRanker.load(c),extra,wb,sk,SequenceModel.load(c));
            model.second=FinalRanker.load(c,lang);
            return model;'''),
        ('w.observed[slot]+=weight*PROB[vote&31]*(level==0?.24:.44+.08*level);',
         '''double amount=weight*PROB[vote&31]*(level==0?.24:.44+.08*level);
                w.observed[slot]+=amount;
                w.sources[2][slot]+=amount;'''),
        ('w.observed[slot]+=PROB[vote&31]*weight;', '''double amount=PROB[vote&31]*weight;
                        w.observed[slot]+=amount;
                        w.sources[1][slot]+=amount;'''),
        ('w.observed[slot]+=MASS[vote&31]*weight;', '''double amount=MASS[vote&31]*weight;
                        w.observed[slot]+=amount;
                        w.sources[0][slot]+=amount;'''),
        ('Arrays.fill(w.observed,0.);','''Arrays.fill(w.observed,0.);
        for(double[] source:w.sources)Arrays.fill(source,0.);
        w.last=last;
        w.previous=penultimate;'''),
        ('if(limit<1 || limit>12)throw new IllegalArgumentException("Invalid prediction count");','''return predict(lang,p2,p1,history,limit,partial,null);
    }

    List<String> predict(int lang,String p2,String p1,String history,int limit,boolean partial,float[][] capture) {
        if(limit<1 || limit>12)throw new IllegalArgumentException("Invalid prediction count");'''),
        ('if(ranker!=null && options.size()==12)ranker.order(','''boolean finalPass=!partial && (second!=null || capture!=null) && ranker!=null
                && sequence!=null && sequence.canGenerate() && options.size()==12 && w.recurrent.length>0;
        if(finalPass)options.toArray(w.original);
        if(ranker!=null && options.size()==12)ranker.order('''),
        ('if(options.size()>limit)options.subList(limit,options.size()).clear();','''if(finalPass) {
            float[][] output=capture!=null?capture:w.enhanced;
            FinalRanker.features(lang,options,w,sequence,output);
            if(capture==null)second.order(options,output);
        } else if(capture!=null)throw new IllegalStateException("Missing ranking inputs");
        if(options.size()>limit)options.subList(limit,options.size()).clear();'''))
    shutil.copyfile(HERE/'FinalRanker.java',dst/src/'FinalRanker.java')


if __name__=='__main__':
    path=Path(sys.argv[1]).resolve()
    if '--export' in sys.argv:export(path)
    overlay(path)
