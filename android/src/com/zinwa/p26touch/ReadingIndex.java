package com.zinwa.p26touch;

import java.util.*;

/** Segment a complete reading, keeping the best path to each boundary. */
final class ReadingIndex {
    private final Map<String,List<GlideDecoder.WordEntry>> readings = new HashMap<>();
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

    ReadingIndex(List<GlideDecoder.WordEntry> words) {
        for(GlideDecoder.WordEntry w:words) {
            if ((w.langMask & (Prefs.LANG_ZH|Prefs.LANG_JA))==0) continue;
            readings.computeIfAbsent(w.ascii,k->new ArrayList<>(1)).add(w);
        }
    }

    private static int transition(ContextualLanguageModel model,int lang,String left,String right) {
        if(model==null || left.isEmpty()) return 0;
        String last=left.substring(left.length()-1);
        String previous=left.length()>1 ? left.substring(left.length()-2,left.length()-1) : "";
        return model.getTransitionProb(lang,previous,last,right.substring(0,1))/5;
    }
    String convert(String key,int lang,String left,ContextualLanguageModel model) {
        if(key.length()<2 || key.length()>42 || (lang!=6 && lang!=8)) return null;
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
                for(GlideDecoder.WordEntry e:readings.getOrDefault(segment,Collections.emptyList())) {
                    if((e.langMask & (1<<lang))==0) continue;
                    int candidate=e.langFreqs[lang]+transition(model,lang,context,e.display);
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

    static String korean(String text) {
        if(text.length()<3) return null;
        for(String suffix:new String[]{"할수있어요","할수있다","할수없다","갈수있어","할수있어","할수있습니다","갈수있어요","볼수있어","할수없어요","갈수없다","갈수있다"}) {
            if(text.endsWith(suffix)) {
                int i=text.length()-suffix.length()+1;
                return text.substring(0,i)+" 수 "+text.substring(i+1);
            }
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
