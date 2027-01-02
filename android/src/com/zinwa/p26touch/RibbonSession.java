package com.zinwa.p26touch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One editor only. Never serialized. Observations require a committed word:
 * leaving the app, pausing and moving the cursor do not count as refusals. */
final class RibbonSession {
    private static final class Choice {
        String actual, skipped;
        int repeats, ignores;
    }
    private final Map<String,Choice> pairs=new LinkedHashMap<String,Choice>(64,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,Choice> e){return size()>64;}
    };
    private String context="",shown="",prefix="",left="",right="";
    private String centreBefore="",refused="",refusedAfter="",refusedPrefix="";
    private int lifetime;
    private void expire(){refused=refusedAfter=refusedPrefix="";lifetime=0;}
    void clear(){pairs.clear(); expire(); resetDisplay();}
    void reject(String previous,String typed,String picked){
        if(!eligible(previous) || typed==null || picked==null)return;
        String word=picked.split(" ",2)[0];
        if(!eligible(word) || (!typed.isEmpty() && !eligible(typed)))return;
        refused=key(word);refusedAfter=key(previous);refusedPrefix=key(typed);
        lifetime=4;
        resetDisplay();
    }
    private List<String> avoid(String previous,String typed,List<String> words){
        if(lifetime==0 || !refusedAfter.equals(key(previous)) || !refusedPrefix.equals(key(typed))
                || !refused.equals(key(words.get(1))) || refused.equals(key(typed)))return words;
        for(int i=0;i<3;i+=2)if(eligible(words.get(i)) && !refused.equals(key(words.get(i)))){
            List<String> copy=new ArrayList<>(words);
            Collections.swap(copy,1,i);
            return copy;
        }
        return words;
    }
    void resetDisplay(){context=shown=prefix=left=right=centreBefore="";}
    private static String key(String word){
        return word==null?"":word.toLowerCase(Locale.ROOT);
    }
    private static boolean eligible(String word){
        if(word==null || word.isEmpty() || word.length()>24)return false;
        for(int i=0;i<word.length();){
            int c=word.codePointAt(i);
            if(!Character.isLetter(c) && c!='\'' && c!='’' && c!='-' &&
                    Character.getType(c)!=Character.NON_SPACING_MARK)return false;
            i+=Character.charCount(c);
        }
        return true;
    }
    void commit(String previous,String value){
        if(value==null || !eligible(previous)){resetDisplay();return;}
        String p=key(previous);
        for(String word:value.split(" ",4)){
            if(!eligible(word))break;
            String selected=key(word);
            if(lifetime>0 && ((p.equals(refusedAfter) && selected.equals(refused)) || --lifetime==0))expire();
            Choice entry=pairs.computeIfAbsent(p,k->new Choice());
            if(!selected.equals(entry.actual)){
                entry.actual=selected;
                entry.repeats=entry.ignores=0;
                entry.skipped=null;
            }
            entry.repeats=Math.min(8,entry.repeats+1);
            if(context.equals(p) && eligible(shown) && !shown.equals(selected)){
                entry.ignores=shown.equals(entry.skipped)?Math.min(8,entry.ignores+1):1;
                entry.skipped=shown;
            }
            p=selected;
            resetDisplay();
        }
        resetDisplay();
    }
    private String frequent(String word){
        Choice e=pairs.get(word);
        return e!=null && e.repeats>=2?e.actual:null;
    }
    List<String> next(String previous,List<String> words,boolean phrases){
        resetDisplay();
        if(words.size()!=3 || !eligible(previous))return words;
        if(words instanceof NextRanker.Picks){
            if(!phrases)return words;
            NextRanker.Picks old=(NextRanker.Picks)words;
            String pair=words.get(old.slot);
            int space=pair.indexOf(' ');
            if(space<=0 || space!=pair.lastIndexOf(' '))return words;
            String a=key(pair.substring(0,space)),b=key(pair.substring(space+1));
            String c=frequent(b);
            if(!a.equals(frequent(key(previous))) || !b.equals(frequent(a)) || c==null ||
                    c.equals(a) || c.equals(b) || pair.length()+c.length()>=22)return words;
            List<String> copy=new ArrayList<>(words);
            copy.set(old.slot,pair+" "+c);
            return new NextRanker.Picks(copy,old.slot,old.alternate);
        }
        context=key(previous);
        Choice preferred=pairs.get(context);
        String centre=key(words.get(1));
        if(preferred!=null && preferred.ignores>=2 && centre.equals(preferred.skipped)){
            for(int i=0;i<3;i+=2)if(preferred.actual.equals(key(words.get(i)))){
                words=new ArrayList<>(words);
                Collections.swap(words,1,i);
                centre=preferred.actual;
                break;
            }
        }
        words=avoid(previous,"",words);
        shown=key(words.get(1));
        if(!phrases || preferred==null || preferred.repeats<2)return words;
        String first=preferred.actual,second=frequent(first);
        if(second==null || second.equals(first))return words;
        String third=frequent(second);
        if(third==null || third.equals(first) || third.equals(second))return words;
        for(int i=0;i<3;i++)if(first.equals(key(words.get(i)))){
            String phrase=words.get(i)+" "+second+" "+third;
            if(phrase.length()>22)break;
            List<String> copy=new ArrayList<>(words);
            String alt=copy.set(i,phrase);
            return new NextRanker.Picks(copy,i,alt);
        }
        return words;
    }
    List<String> stable(String previous,String raw,List<String> words){
        return stable(previous,raw,words,false);
    }
    List<String> stable(String previous,String raw,List<String> words,boolean locked){
        if(words.size()!=3 || words instanceof NextRanker.Picks){resetDisplay();return words;}
        String p=key(previous);
        if(!p.equals(context))resetDisplay();
        // Stick to an equally plausible completion for one more letter.
        // Never move the literal input, a confirmed correction or a phrase.
        if(!locked && prefix.length()>=2 && raw.startsWith(prefix) && raw.length()==prefix.length()+1
                && eligible(centreBefore) && eligible(words.get(1))
                && key(centreBefore).startsWith(key(raw)) && key(words.get(1)).startsWith(key(raw))
                && Math.abs(centreBefore.length()-words.get(1).length())<=1
                && Math.min(centreBefore.length(),words.get(1).length())>raw.length()){
            int slot=words.indexOf(centreBefore);
            if(slot==0 || slot==2){
                words=new ArrayList<>(words);
                Collections.swap(words,1,slot);
            }
        }
        if(!locked)words=avoid(previous,raw,words);
        if(!prefix.isEmpty() && raw.startsWith(prefix) && raw.length()>prefix.length()
                && ((!left.isEmpty() && left.equals(words.get(2))) ||
                    (!right.isEmpty() && right.equals(words.get(0))))){
            words=new ArrayList<>(words);
            Collections.swap(words,0,2);
        }
        context=p;
        prefix=raw;
        centreBefore=locked?"":words.get(1);
        left=words.get(0);
        right=words.get(2);
        return words;
    }
}
