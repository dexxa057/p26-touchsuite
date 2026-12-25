package com.zinwa.p26touch;

import java.util.*;

/** Segment a complete reading, keeping the best path to each boundary. */
final class ReadingIndex {
    private final int[] heads, next;
    private final GlideDecoder.WordEntry[] entries;
    private static final Map<String,String> KANA = Map.ofEntries(
            Map.entry("ha","は"),Map.entry("wa","は"),Map.entry("ni","に"),Map.entry("wo","を"),
            Map.entry("ga","が"),Map.entry("de","で"),Map.entry("mo","も"),Map.entry("no","の"),
            Map.entry("desu","です"),Map.entry("deshita","でした"),Map.entry("tabemasu","食べます"),
            Map.entry("tabemashita","食べました"),Map.entry("tabenai","食べない"),Map.entry("ikimasu","行きます"),
            Map.entry("ikimashita","行きました"),Map.entry("mimashita","見ました"),Map.entry("shimasu","します"),
            Map.entry("watashi","私"),Map.entry("ashita","明日"),Map.entry("tokyo","東京"),
            Map.entry("kara","から"),Map.entry("made","まで"),Map.entry("kyou","今日"),
            Map.entry("kaerimasu","帰ります"),Map.entry("desuka","ですか"),Map.entry("arigatougozaimasu","ありがとうございます"));
    private static final Map<String,String> HAN = new HashMap<>(Map.of("wo","我","ni","你","hen","很","hao","好",
            "ma","吗","ai","爱","zhongguo","中国","nihao","你好","women","我们","shi","是"));
    static {
        HAN.putAll(Map.of("jintian","今天","mingtian","明天","zenme","怎么","qu","去",
                "xuexiao","学校","beijing","北京","zaijian","再见","keyi","可以","shenme","什么"));
    }

    private final CompactWords compact;
    ReadingIndex(List<GlideDecoder.WordEntry> words) { this(words,null); }
    ReadingIndex(List<GlideDecoder.WordEntry> words,CompactWords index) {
        compact=index;
        if(index!=null) {
            heads=index.readings;
            next=index.next;
            entries=null;
            return;
        }
        int n=0;
        for(GlideDecoder.WordEntry w:words) if((w.langMask&(Prefs.LANG_ZH|Prefs.LANG_JA))!=0)n++;
        heads=new int[2*Integer.highestOneBit(Math.max(1,n))];
        next=new int[n+1];
        entries=new GlideDecoder.WordEntry[n+1];
        for(int i=words.size()-1;i>=0 && n>0;i--) {
            GlideDecoder.WordEntry w=words.get(i);
            if((w.langMask&(Prefs.LANG_ZH|Prefs.LANG_JA))==0) continue;
            int bucket=w.ascii.hashCode()&(heads.length-1);
            entries[n]=w;
            next[n]=heads[bucket];
            heads[bucket]=n--;
        }
    }

    private static int transition(ContextualLanguageModel model,int lang,String left,String right) {
        if(model==null || left.isEmpty()) return 0;
        String last=left.substring(left.length()-1);
        String previous=left.length()>1 ? left.substring(left.length()-2,left.length()-1) : "";
        return model.getTransitionProb(lang,previous,last,right.substring(0,1))/5;
    }
    String convert(String key,int lang,String left,ContextualLanguageModel model) {
        if(next==null || key.length()<2 || key.length()>42 || (lang!=6 && lang!=8)) return null;
        String[] result=new String[key.length()+1];
        int[] scores=new int[result.length];
        result[0]="";
        Map<String,String> forms=lang==6 ? HAN : KANA;
        for(int i=0;i<key.length();i++) {
            if(result[i]==null) continue;
            String context=i==0 ? left : result[i];
            for(int j=i+1;j<=Math.min(i+18,key.length());j++) {
                String segment=key.substring(i,j);
                String pick=forms.get(segment);
                int score=pick==null ? Integer.MIN_VALUE : 242+transition(model,lang,context,pick);
                for(int k=heads[segment.hashCode()&(heads.length-1)];k!=0;k=next[k]) {
                    GlideDecoder.WordEntry e=compact==null?entries[k]:compact.word(k);
                    if((e.langMask & (1<<lang))==0 || !e.ascii.equals(segment)) continue;
                    int candidate=e.freqIn(lang)+transition(model,lang,context,e.display);
                    if(candidate>score) { pick=e.display; score=candidate; }
                }
                if(pick==null) continue;
                int value=scores[i]+score-300;
                if(result[j]==null || value>scores[j]) {
                    scores[j]=value;
                    result[j]=result[i]+pick;
                }
            }
        }
        return result[key.length()];
    }

    static String continuation(String text,int lang,GlideDecoder.WordMap words,NextRanker.Index index) {
        String previous="",last="";
        for(int i=0;i<text.length();) {
            int end=Math.min(text.length(),i+7);
            while(end>i+1) {
                GlideDecoder.WordEntry word=words.get(text.substring(i,end));
                if(word!=null && (word.langMask&(1<<lang))!=0) break;
                end--;
            }
            previous=last;
            last=text.substring(i,end);
            i=end;
        }
        String pair=previous.isEmpty()?null:index.lexical(previous+" "+last);
        return pair!=null?pair:index.lexical(last);
    }

    private static final String[] ABILITY={"있어","있다","있어요","있습니다","있을까요","없어","없다","없어요","없습니다"};
    static String korean(String text) {
        if(text.length()<3) return null;
        for(String suffix:ABILITY) {
            int i=text.length()-suffix.length()-1;
            if(i<1 || text.charAt(i)!='수' || !text.endsWith(suffix)) continue;
            char verb=text.charAt(i-1);
            if(verb>='가' && verb<='힣' && (verb-'가')%28==8)
                return text.substring(0,i)+" 수 "+suffix;
        }
        if(text.endsWith("로")) {
            int boundary=text.length()-(text.endsWith("으로")?2:1);
            int c=text.charAt(boundary-1)-'가';
            if(c<0 || c>'힣'-'가')return null;
            boolean needsEu=c%28!=0 && c%28!=8;
            if(needsEu!=text.endsWith("으로")) return text.substring(0,boundary)+(needsEu?"으로":"로");
            return null;
        }
        if(text.equals("잘지내세요")) return "잘 지내세요";
        if(text.equals("안녕하세요여러분")) return "안녕하세요 여러분";
        int pos=text.length()-1;
        char particle=text.charAt(pos), before=text.charAt(pos-1);
        if(before<'가'||before>'힣') return null;
        boolean consonant=(before-'가')%28!=0;
        String from=consonant ? "는가를와" : "은이을과";
        String to=consonant ? "은이을과" : "는가를와";
        int index=from.indexOf(particle);
        return index<0 ? null : text.substring(0,pos)+to.charAt(index);
    }
}
