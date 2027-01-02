package local.p26.benchmark;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import com.zinwa.p26touch.GlideDecoder;
import com.zinwa.p26touch.Prefs;
import com.zinwa.p26touch.PassportLayout;
import java.util.Arrays;
import java.util.Locale;

public final class Measure extends Instrumentation {
    private int mask, target, ranking;
    private boolean novel,quick,predictions,audit,fresh,damage,draw,replay,paths,fixed,sections;
    private int layout;
    private boolean emoji,tools,prefixes,localPaths;

    public void onCreate(Bundle args) {
        super.onCreate(args);
        tools = "1".equals(args.getString("tools"));
        emoji = "1".equals(args.getString("emoji"));
        mask = Integer.parseInt(args.getString("mask","1"));
        ranking = Integer.parseInt(args.getString("ranking","-1"));
        layout=Integer.parseInt(args.getString("layout",String.valueOf(PassportLayout.LAYOUT_QWERTZ)));
        fresh="1".equals(args.getString("fresh"));
        damage="1".equals(args.getString("damage"));
        draw="1".equals(args.getString("draw"));
        audit="1".equals(args.getString("audit"));
        sections="1".equals(args.getString("sections"));
        novel="1".equals(args.getString("novel"));
        prefixes = "1".equals(args.getString("prefixes"));
        predictions = prefixes || "1".equals(args.getString("predictions"));
        target = Integer.parseInt(args.getString("target",String.valueOf(mask)));
        if(predictions && (Integer.bitCount(target)!=1 || (target & mask)!=target))
            throw new IllegalArgumentException("Expected one enabled language for the prediction trial");
        quick = "1".equals(args.getString("quick"));
        replay="1".equals(args.getString("replay"));
        paths="1".equals(args.getString("paths"));
        localPaths="1".equals(args.getString("localPaths"));
        fixed="1".equals(args.getString("fixed"));
        start();
    }

    // Independent of the latency trace. Follow physical key centers, with a
    // second pass offset by a small, reproducible amount at each key.
    private String wordTrials(GlideDecoder decoder,boolean sweep) throws java.io.IOException {
        boolean contextual;
        try {Class.forName("com.zinwa.p26touch.DialogueMemory");contextual=sweep;}
        catch(ClassNotFoundException old){contextual=false;}
        PassportLayout.KeySpec[] centers=new PassportLayout.KeySpec[26];
        for(PassportLayout.KeySpec k:PassportLayout.buildKeys(layout))
            if(k.letter>='a' && k.letter<='z') centers[k.letter-'a']=k;
        java.util.List<String> entries=new java.util.ArrayList<>();
        if(sweep) {
            int lang=Integer.numberOfTrailingZeros(mask);
            String name="sample_dict_"+Prefs.LANG_CODES[lang]+".tsv";
            try(java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(
                    getTargetContext().getAssets().open(name),java.nio.charset.StandardCharsets.UTF_8))) {
                for(int i=0;i<20000;i++) {
                    String line=reader.readLine();
                    if(line==null) break;
                    String[] row=line.split("\t");
                    String keys=lang>=6 ? row[2] : PassportLayout.stripToAsciiLetters(row[0]);
                    if(keys.matches("[a-z]{3,12}")) entries.add(row[0]+"\t"+keys);
                }
            }
            java.util.Collections.shuffle(entries,new java.util.Random(371+mask));
            entries=entries.subList(0,600);
        } else {
            String[] groups={"bonjour merci maison demain clavier ami",
                    "hello thanks house tomorrow keyboard friend",
                    "merhaba güzel bugün yarın okul evde",
                    "hallo danke heute morgen haus freund",
                    "hola gracias casa mañana amigo libro",
                    "ciao grazie casa domani amico libro",
                    "你好:nihao 谢谢:xiexie 我们:women 是:shi 不:bu 你:ni",
                    "안녕하세요:dkssudgktpdy 안녕:dkssud 감사합니다:rkatkgkqslek 고마워:rhakdnj 죄송합니다:whlthdgkqslek 미안해요:aldksgody",
                    "ありがとう:arigatou こんにちは:konnichiwa 私:watashi です:desu 日本:nihon 今日:kyou"};
            for(int lang=0;lang<groups.length;lang++) {
                if((mask & (1<<lang))==0 || lang>=6 && mask==511) continue;
                for(String pair:groups[lang].split(" ")) {
                    String[] item=pair.split(":");
                    entries.add(item[0]+"\t"+(lang>=6 ? item[1] : PassportLayout.stripToAsciiLetters(pair)));
                }
            }
        }
        int n=0, top1=0, top3=0, timed1=0, timed3=0;
        com.zinwa.p26touch.GestureTrace trace=new com.zinwa.p26touch.GestureTrace();
        long[] times=new long[entries.size()*2];
        // Optional independent production trace test. Alternate real language
        // contexts, disable history and include submission to the HUD bitmap.
        String[] local=localPaths ? new String[]{"je tu nous","i you we","ben sen biz",
                "ich du wir","yo tú nosotros","io tu noi","我 你 我们","나는 너는 우리","私 あなた 僕"}
                [Integer.numberOfTrailingZeros(mask)].split(" "):null;
        long[] hudTimes=localPaths?new long[times.length]:null;
        java.util.Random random=new java.util.Random(370);
        for(String entry:entries) {
            String[] parts=entry.split("\t");
            String target=parts[0],letters=parts[1];
            for(int pass=0;pass<2;pass++) {
                int count=letters.length()*5;
                float[] x=new float[count], y=new float[count];
                for(int i=0;i<letters.length();i++) {
                    PassportLayout.KeySpec key=centers[letters.charAt(i)-'a'];
                    float tx=key.cx+pass*(random.nextFloat()-.5f)*.04f;
                    float ty=key.cy+pass*(random.nextFloat()-.5f)*.04f;
                    float ox=i==0 ? tx : x[5*i-1], oy=i==0 ? ty : y[5*i-1];
                    for(int j=0;j<5;j++) {
                        float t=Math.min(1,(j+1)/3f);
                        x[5*i+j]=ox+(tx-ox)*t;
                        y[5*i+j]=oy+(ty-oy)*t;
                    }
                }
                long start=System.nanoTime();
                java.util.List<String> guesses=null;
                if(!localPaths) {
                    guesses=decoder.decodeGlide(x,y,count,"","");
                    if(paths && !guesses.isEmpty())render(guesses,true);
                    times[n]=System.nanoTime()-start;
                }
                n++;
                for(int i=0;i<count;i++) {
                    int px=Math.round(x[i]*3232),py=Math.round(y[i]*3232);
                    float ix=PassportLayout.toIsoX(px,3232),iy=PassportLayout.toIsoY(py,3232,906);
                    if(i==0)trace.start(ix,iy);
                    else if(i==count-1)trace.finish(ix,iy);
                    else trace.move(ix,iy,(n%3==0)?5:(n%3==1?12:21));
                }
                java.util.List<String> timed;
                if(localPaths) {
                    String left=local[(n-1)%local.length];
                    start=System.nanoTime();
                    timed=decoder.decodeTrace(trace,"",left,false);
                    times[n-1]=System.nanoTime()-start;
                    if(!timed.isEmpty())render(timed,true);
                    hudTimes[n-1]=System.nanoTime()-start;
                    guesses=timed;
                } else timed=decoder.decodeTrace(trace,"","",false);
                for(int i=0;i<timed.size();i++) if(target.equalsIgnoreCase(timed.get(i))) {
                    if(i==0)timed1++;
                    timed3++;
                    break;
                }
                if(contextual)com.zinwa.p26touch.ToolsTrials.verifySwipe(decoder,trace,mask);
                for(int i=0; i<guesses.size(); i++) {
                    if(target.equalsIgnoreCase(guesses.get(i))) {
                        if(i==0) top1++;
                        top3++;
                        break;
                    }
                }
            }
        }
        Arrays.sort(times);
        if(localPaths) {
            Arrays.sort(hudTimes);
            return String.format(Locale.ROOT," n=%d top1=%d top3=%d path50=%.3f path95=%.3f hud50=%.3f hud95=%.3f",
                    n,top1,top3,times[n/2-1]/1e6,times[n*95/100-1]/1e6,
                    hudTimes[n/2-1]/1e6,hudTimes[n*95/100-1]/1e6);
        }
        return (sweep ? " SAMPLE" : " WORDS")+" n="+n+" top1="+top1+" top3="+top3
                +" timed1="+timed1+" timed3="+timed3
                +String.format(Locale.ROOT," path50=%.3f path95=%.3f",times[n/2-1]/1e6,times[n*95/100-1]/1e6);
    }

    private String compare(GlideDecoder d,float[] traceX,float[] traceY) throws Exception {
        java.lang.reflect.Field flag;
        try { flag=GlideDecoder.class.getDeclaredField("useNative"); }
        catch(NoSuchFieldException previous) { return ""; }
        flag.setAccessible(true);
        if(!flag.getBoolean(null)) throw new AssertionError("Native library unavailable");
        long[] times=new long[200];
        flag.setBoolean(null,false);
        for(int i=-60;i<times.length;i++) {
            long t=System.nanoTime();
            d.decodeGlide(traceX,traceY,traceX.length,"","je");
            if(i>=0) times[i]=System.nanoTime()-t;
        }
        Arrays.sort(times);
        java.util.Random random=new java.util.Random(371+mask);
        int matched=0;
        for(int j=0;j<2500;j++) {
            int n=2+random.nextInt(20);
            float[] x=new float[n],y=new float[n];
            for(int i=0;i<n;i++) { x[i]=random.nextFloat(); y[i]=.29f*random.nextFloat(); }
            String left=j%2==0 ? "je" : "is";
            flag.setBoolean(null,false);
            java.util.List<String> a=d.decodeGlide(x,y,n,"",left);
            flag.setBoolean(null,true);
            java.util.List<String> b=d.decodeGlide(x,y,n,"",left);
            if(!a.equals(b)) throw new AssertionError(j+" Java="+a+" ARM="+b);
            if(!a.isEmpty()) matched++;
        }
        if(matched<500) throw new AssertionError("Not enough matches");
        return String.format(Locale.ROOT," Java_p50=%.3f exact=2500 nonempty=%d",times[99]/1e6,matched);
    }

    // Measure the production View on the main thread without opening an
    // editor, changing focus or including the display compositor.
    private com.zinwa.p26touch.HudCandidateView hud;
    private android.graphics.Canvas canvas;
    private void render(java.util.List<String> words, boolean swipe) {
        runOnMainSync(()->{
            if(hud==null) {
                hud=new com.zinwa.p26touch.HudCandidateView(getTargetContext(),null);
                int width=1440;
                hud.measure(android.view.View.MeasureSpec.makeMeasureSpec(width,android.view.View.MeasureSpec.EXACTLY),0);
                int height=hud.getMeasuredHeight();
                hud.layout(0,0,width,height);
                canvas=new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(width,height,android.graphics.Bitmap.Config.ARGB_8888));
            }
            if(swipe)hud.setGlideCandidates(words);
            else hud.setCandidates(words);
            hud.draw(canvas);
        });
        if(hud.getCandidateAt(1).isEmpty())throw new AssertionError("Empty HUD");
    }

    public void onStart() {
        Bundle result = new Bundle();
        int rc = Activity.RESULT_CANCELED;
        try {
            Context c = getTargetContext();
            if (tools) {
                result.putString("stream",com.zinwa.p26touch.ToolsTrials.run(c));
                finish(Activity.RESULT_OK,result);
                return;
            }
            if (emoji) {
                android.graphics.Paint glyph = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                java.text.BreakIterator clusters = java.text.BreakIterator.getCharacterInstance(Locale.ROOT);
                int all=0, supported=0, split=0;
                int[] groups = new int[9];
                try (java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(
                        c.getAssets().open("emoji.txt"),java.nio.charset.StandardCharsets.UTF_8))) {
                    for (String line; (line=in.readLine())!=null;) {
                        for (String form:line.substring(2).split(" ")) {
                            all++;
                            if (!glyph.hasGlyph(form)) continue;
                            groups[line.charAt(0)-'1']++;
                            supported++;
                            clusters.setText("x"+form);
                            if (clusters.preceding(form.length()+1)!=1) split++;
                        }
                    }
                }
                for(int n:groups) if(n==0) throw new AssertionError("Empty emoji category");
                if(all!=3944 || split!=0) throw new AssertionError("forms="+all+" split="+split);
                final String[] viewResult = {null};
                final int expected = supported;
                runOnMainSync(() -> {
                    try {
                        viewResult[0]=new com.zinwa.p26touch.EmojiViewTrials(c).run(expected);
                    } catch (Throwable t) {
                        viewResult[0]=android.util.Log.getStackTraceString(t);
                    }
                });
                if(viewResult[0]==null || !viewResult[0].startsWith("EMOJI_VIEW_OK"))
                    throw new AssertionError(viewResult[0]);
                result.putString("stream",viewResult[0]+"GLYPHS_OK supported="+supported+" total="+all+" split="+split+
                        " groups="+Arrays.toString(groups)+"\n");
                finish(Activity.RESULT_OK,result);
                return;
            }
            if(sections) {
                result.putString("stream",com.zinwa.p26touch.PredictionTrials.sections(c));
                finish(Activity.RESULT_OK,result);
                return;
            }
            // The test package owns these preferences. Never access the keyboard's data.
            java.io.File cache=new java.io.File(c.getCacheDir(),"swipe-373.bin");
            if(fresh && cache.exists() && !cache.delete())throw new AssertionError("Cannot clear test cache");
            if(damage) {
                if(cache.length()<32)throw new AssertionError("Test cache missing");
                try(java.io.RandomAccessFile f=new java.io.RandomAccessFile(cache,"rw")) {
                    f.seek(25);
                    int old=f.readUnsignedByte();
                    f.seek(25);
                    f.writeByte(old^1);
                }
            }
            Prefs.setLayout(c,layout);
            // The identical driver also runs against older DEX files without this setting.
            if (ranking >= 0) {
                Prefs.class.getMethod("setHybridRanking", Context.class, boolean.class)
                        .invoke(null, c, ranking == 1);
                boolean enabled = (boolean) Prefs.class.getMethod("getHybridRanking", Context.class)
                        .invoke(null, c);
                if (enabled != (ranking == 1)) throw new AssertionError("Wrong profile");
            }
            Prefs.setEnabledLangsMask(c, mask);
            // A previously selected CJK mode otherwise survives enabling all languages.
            if(predictions)Prefs.setInputScriptMode(c,target==64?1:target==128?2:target==256?3:0);
            else if((mask&63)!=0)Prefs.setInputScriptMode(c,0);
            long start = SystemClock.elapsedRealtime();
            GlideDecoder d = GlideDecoder.get(c);
            long early=0,painted=0;
            try {
                while (!d.areSuggestionsReady() && SystemClock.elapsedRealtime()-start<60000) SystemClock.sleep(1);
                java.util.List<String> first=d.predictNextWords("", "je",false);
                if(first.isEmpty()) throw new AssertionError("Missing early prediction");
                early=SystemClock.elapsedRealtime()-start;
                if(draw) {
                    render(first,false);
                    painted=SystemClock.elapsedRealtime()-start;
                }
            } catch (NoSuchMethodError previous) {
                // Older release DEX files only expose full dictionary readiness.
            }
            while (!d.isReady() && SystemClock.elapsedRealtime()-start < 60000) SystemClock.sleep(10);
            if (!d.isReady() || d.getCoreIndexedWordCount() < (mask>=64 && mask<511 ? 18000 : 30000))
                throw new AssertionError("Dictionary not ready");
            long load = SystemClock.elapsedRealtime()-start;
            if(audit) {
                result.putString("stream",com.zinwa.p26touch.PredictionTrials.audit(c,d));
                finish(Activity.RESULT_OK,result);
                return;
            }
            if(localPaths) {
                result.putString("stream","LOCAL"+wordTrials(d,true)+"\n");
                finish(Activity.RESULT_OK,result);
                return;
            }
            if(replay || paths) {
                result.putString("stream",replay?com.zinwa.p26touch.PredictionTrials.replay(c,d,mask):
                        "DRAW "+wordTrials(d,true)+"\n");
                finish(Activity.RESULT_OK,result);
                return;
            }
            if(prefixes) {
                result.putString("stream",com.zinwa.p26touch.PredictionTrials.prefixes(c,d,target));
                finish(Activity.RESULT_OK,result);
                return;
            }
            if(predictions) {
                result.putString("stream",com.zinwa.p26touch.PredictionTrials.run(c,d,target,novel));
                finish(Activity.RESULT_OK,result);
                return;
            }
            String phases="";
            try { phases=d.dictionaryTimings(); } catch(NoSuchMethodError previous) { }
            if(quick) {
                float[] tx={.15f,.1f,.05f,.24f,.45f,.68f,.85f,.72f,.55f,.45f};
                float[] ty={.14f,.14f,.14f,.14f,.14f,.14f,.14f,.095f,.05f,.05f};
                long first=System.nanoTime();
                java.util.List<String> words=d.decodeGlide(tx,ty,tx.length,"","je");
                if(words.isEmpty())throw new AssertionError("Swipe unavailable");
                long gesture=(System.nanoTime()-first)/1000;
                if(draw) {
                    render(words,true);
                    phases+=" hud_ms="+painted+" swipe_hud_us="+(System.nanoTime()-first)/1000;
                }
                if(damage && !phases.contains("cached=false"))throw new AssertionError("Damaged cache was used");
                // Let the test process finish the asynchronous public cache write after timing.
                if(phases.contains("cached=false") && Integer.bitCount(mask)>=4) SystemClock.sleep(350);
                result.putString("stream","START mask="+mask+" early_ms="+early+" load_ms="+load+phases+" first_swipe_us="+gesture+" cache_bytes="+cache.length()+"\n");
                finish(Activity.RESULT_OK,result);
                return;
            }
            float[] x = {.15f,.1f,.05f,.24f,.45f,.68f,.85f,.72f,.55f,.45f};
            float[] y = {.14f,.14f,.14f,.14f,.14f,.14f,.14f,.095f,.05f,.05f};
            long[] times = new long[200];
            int hits = 0;
            for (int i=-60; i<times.length; i++) {
                long t = System.nanoTime();
                int n = d.decodeGlide(x,y,x.length,"","je").size();
                if (i>=0) {
                    times[i] = System.nanoTime()-t;
                    hits += n;
                }
            }
            Arrays.sort(times);
            if (hits==0) throw new AssertionError("Empty result");
            if(fixed) {
                result.putString("stream",String.format(Locale.ROOT,
                    "FIXED mask=%d hits=%d p50_us=%.2f p95_us=%.2f p99_us=%.2f\n",
                    mask,hits,times[99]/1e3,times[189]/1e3,times[197]/1e3));
                finish(Activity.RESULT_OK,result);
                return;
            }
            result.putString("stream", String.format(Locale.ROOT,
                    "SWIPE mask=%d core=%d early_ms=%d load_ms=%d candidates=%d p50_ms=%.3f p95_ms=%.3f p99_ms=%.3f%s\n",
                    mask,d.getCoreIndexedWordCount(),early,load,hits,times[99]/1e6,times[189]/1e6,times[197]/1e6,wordTrials(d,false)+(Integer.bitCount(mask)==1 ? wordTrials(d,true) : "")+" heapMiB="+
                    ((Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())>>20)+compare(d,x,y)));
            rc = Activity.RESULT_OK;
        } catch (Throwable e) {
            result.putString("stream",android.util.Log.getStackTraceString(e));
        }
        finish(rc,result);
    }
}
