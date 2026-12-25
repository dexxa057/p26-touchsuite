package com.zinwa.p26touch;

import java.util.*;

/** High-confidence forms. An unchanged result vetoes fuzzier dictionary edits. */
final class Polyglot {
    private static final Set<String> TECH = Set.of("android","linux","irfan","github","git","wifi",
            "api","apk","sdk","adb","usb","rom","ssh","json","http","https","html","css","ios",
            "bluetooth","docker","python","debug","java","swift","kotlin","gradle","lineageos",
            "fastboot","magisk","webgpu","opencl","varchar","yaml","nginx","localhost","gitlab","vulkan");
    private static final Map<String,String> TR = Map.ofEntries(
            Map.entry("aksamlar","akşamlar"),Map.entry("tesekkur","teşekkür"),Map.entry("nasilsin","nasılsın"),
            Map.entry("nasilsiniz","nasılsınız"),Map.entry("gunaydin","günaydın"),Map.entry("gorusuruz","görüşürüz"),
            Map.entry("bugun","bugün"),Map.entry("yarin","yarın"),Map.entry("gunler","günler"),
            Map.entry("geliyorum","geliyorum"),Map.entry("merhaba","merhaba"),Map.entry("lutfen","lütfen"),
            Map.entry("simdi","şimdi"),Map.entry("guzel","güzel"),Map.entry("tesekkurler","teşekkürler"),
            Map.entry("arkadasim","arkadaşım"),Map.entry("cok","çok"),Map.entry("gorusmek","görüşmek"));
    private static final Map<String,String> DE = Map.ofEntries(
            Map.entry("grusse","Grüße"),Map.entry("schonheit","Schönheit"),
            Map.entry("grussen","Grüßen"),Map.entry("konnen","können"),
            Map.entry("strasse","Straße"));
    private static final Map<String,String> ES = Map.ofEntries(
            Map.entry("tambien","también"),Map.entry("manana","mañana"),Map.entry("despues","después"),
            Map.entry("dias","días"),Map.entry("aqui","aquí"),Map.entry("rapido","rápido"),
            Map.entry("gracias","gracias"),Map.entry("espanol","español"),Map.entry("adios","adiós"),
            Map.entry("facil","fácil"),Map.entry("cafe","café"),Map.entry("telefono","teléfono"));
    private static final Map<String,String> IT = Map.of("perche","perché","cosi","così","citta","città",
            "piu","più","puo","può","pero","però","gia","già","sara","sarà","lunedi","lunedì");
    private static final Map<String,String> PHRASES = Map.ofEntries(
            Map.entry("0:je suis en","train de"),Map.entry("0:je te rappelle","dans quelques minutes"),
            Map.entry("0:est-ce que tu","peux me dire"),Map.entry("0:je vais","te dire"),
            Map.entry("1:thank you","very much"),Map.entry("1:i will","let you know"),
            Map.entry("1:see you","later today"),Map.entry("2:seni çok","seviyorum"),
            Map.entry("2:seni cok","seviyorum"),Map.entry("2:çok teşekkür","ederim"),
            Map.entry("2:en kısa","zamanda görüşürüz"),Map.entry("3:ich bin","gleich da"),
            Map.entry("3:vielen dank","für deine Hilfe"),Map.entry("4:te llamo","en un momento"),
            Map.entry("4:muchas gracias","por tu ayuda"),Map.entry("5:ti chiamo","tra poco"),
            Map.entry("5:grazie mille","per il tuo aiuto"),
            Map.entry("0:je suis bien","arrivé à la maison"),Map.entry("0:tu peux me","tenir au courant"),
            Map.entry("0:je te tiens","au courant"),Map.entry("0:on se voit","tout à l'heure"),
            Map.entry("1:i'll get","back to you"),Map.entry("1:could you","let me know"),
            Map.entry("1:i'm on","my way"),Map.entry("1:can you","call me back"),
            Map.entry("2:yarın sabah","görüşürüz"),Map.entry("2:birazdan","seni ararım"),
            Map.entry("2:müsait","olunca ara"),Map.entry("2:eve","gelince haber ver"),
            Map.entry("3:ich rufe","dich zurück"),Map.entry("3:ich melde","mich später"),
            Map.entry("3:bis","morgen früh"),Map.entry("3:ich komme","gleich vorbei"),
            Map.entry("4:en cuanto","llegue te aviso"),Map.entry("4:te lo","mando ahora"),
            Map.entry("4:nos vemos","más tarde"),Map.entry("4:estoy","de camino"),
            Map.entry("5:ci vediamo","più tardi"),Map.entry("5:te lo","mando subito"),
            Map.entry("5:sono","per strada"),Map.entry("5:appena arrivo","ti avviso"),
            Map.entry("7:잠시","후에 연락할게요"),Map.entry("7:조금","있다가 만나요"),
            Map.entry("7:내일","다시 연락할게요"),Map.entry("7:집에","도착하면 알려줘"),
            Map.entry("7:시간","될 때 연락해"),Map.entry("7:지금","가는 중이에요"));
    static String phrase(int lang, String text) {
        String s=text.toLowerCase(Locale.ROOT);
        while (!s.isEmpty()) {
            String found=PHRASES.get(lang+":"+s);
            if (found!=null) return found;
            int space=s.indexOf(' ');
            if (space<0) break;
            s=s.substring(space+1);
        }
        return null;
    }
    static boolean protectedToken(String word) {
        if (TECH.contains(word.toLowerCase(Locale.ROOT))) return true;
        for(int i=1;i<word.length();i++) if(Character.isUpperCase(word.charAt(i))) return true;
        return false;
    }
    private static boolean in(String word,String list) {
        return !word.isEmpty() && (" "+list+" ").contains(" "+word+" ");
    }
    // A question suffix agrees with the last vowel of its stem, including person endings.
    private static final java.util.regex.Pattern PROGRESSIVE=java.util.regex.Pattern.compile(
            "(gel|gid|bil|ist|sev|yap|ol|gör|bekl|dön)[iıuü]yor(mu|mi)(sun|sin|sunuz|siniz)?");
    private static boolean present(String stem) {
        return stem.length()>=5 && (stem.endsWith("iyor") || stem.endsWith("ıyor")
                || stem.endsWith("uyor") || stem.endsWith("üyor"));
    }
    private static String question(String w) {
        for (String tail : new String[]{"misiniz","musunuz","misin","musun","miyim","muyum","mi","mu"}) {
            if (!w.endsWith(tail)) continue;
            String stem=w.substring(0,w.length()-tail.length());
            if (!present(stem) && !in(stem,"sen ben o biz siz var yok iyi güzel hazır tamam doğru bugün olur gelir gider ister bilir evde")) continue;
            String vowels="aıeiouöü";
            for(int i=stem.length()-1;i>=0;i--) {
                int k=vowels.indexOf(stem.charAt(i));
                if(k<0) continue;
                char v="ıiuü".charAt(k/2);
                return stem+" "+tail.replace('i',v).replace('u',v);
            }
        }
        return null;
    }
    // Explicit, local shortcuts only. Never expand substrings or recurse.
    static String expand(String lines,String raw) {
        if(lines.isEmpty() || raw.length()<2 || raw.length()>24) return null;
        for(String line:lines.split("\n")) {
            int split=line.indexOf('=');
            if(split<2 || !line.substring(0,split).trim().equalsIgnoreCase(raw)) continue;
            String value=line.substring(split+1).trim();
            if(value.isEmpty() || value.length()>120 || value.equalsIgnoreCase(raw)) return null;
            return capitalize(raw,value);
        }
        return null;
    }
    static boolean validShortcuts(String text) {
        Set<String> seen=new HashSet<>();
        if(text.length()>4096) return false;
        for(String line:text.split("\n")) {
            if(line.trim().isEmpty()) continue;
            int split=line.indexOf('=');
            if(split<2) return false;
            String key=line.substring(0,split).trim().toLowerCase(Locale.ROOT);
            if(!key.matches("[a-z]{2,24}") || !seen.add(key) || expand(line,key)==null) return false;
        }
        return true;
    }
    // Suggest productive forms without silently changing a valid word.
    static String completion(int lang,String prev,String word) {
        if(word.length()<3)return null;
        String p=prev==null?"":prev.toLowerCase(Locale.ROOT);
        switch(lang) {
            case 0:
                if(in(p,"mes tes ses ces les des nos vos leurs") && in(word,"ami amie livre maison photo message minute problème jour heure enfant semaine"))return word+"s";
                if(in(p,"vais pour sans dois peux") && in(word,"mangé parlé arrivé regardé passé demandé"))return word.substring(0,word.length()-1)+"er";
                break;
            case 1:
                if(in(p,"have has had") && in(word,"work help call check ask finish want play watch"))return word+"ed";
                if(in(p,"can could would should") && word.endsWith("ing") && in(word,"working asking calling playing checking"))return word.substring(0,word.length()-3);
                break;
            case 2:
                if(in(word,"kitap çocuk okul araba masa arkadaş kadın gün şehir ülke kedi öğrenci göz kalem")) {
                    for(int i=word.length()-1;i>=0;i--) {
                        char c=word.charAt(i);
                        if("aıou".indexOf(c)>=0)return word+"lar";
                        if("eiöü".indexOf(c)>=0)return word+"ler";
                    }
                }
                break;
            case 3:
                if(in(p,"am zum im") && in(word,"wochen monats jahres"))return Character.toUpperCase(word.charAt(0))+word.substring(1)+"ende";
                if(in(p,"das mein dein ein") && word.equals("handy"))return "Handynetz";
                break;
            case 4:
                if(in(p,"los las unos unas mis tus sus") && in(word,"casa amigo amiga libro mensaje hora niño niña día foto semana"))return word+"s";
                if(in(p,"puedes puedo podrías") && in(word,"enviar mandar pasar contar"))return word+"me";
                break;
            case 5:
                if(in(p,"le delle queste") && in(word,"casa amica ragazza settimana"))return word.equals("amica")?"amiche":word.substring(0,word.length()-1)+"e";
                if(in(p,"puoi potresti vuoi") && in(word,"dare mandare dire chiamare inviare"))return word.substring(0,word.length()-1)+"mi";
                break;
        }
        return null;
    }

    static String word(int lang, int mask, String prev, String w) {
        String p=prev.toLowerCase(Locale.ROOT);
        if ((mask & Prefs.LANG_TR)!=0 && (lang==2 || TR.containsKey(w) && w.length()>=6 || w.startsWith("arkadas") || w.startsWith("tesekkur") || w.indexOf("yorm")>0 && PROGRESSIVE.matcher(w).matches())) {
            if(w.startsWith("arkadas") && in(w.substring(7),"lar larim im iz larimiz larimla"))
                return "arkadaş"+w.substring(7).replace('i','ı');
            if(w.startsWith("tesekkur") && in(w.substring(8),"ler lerim lerimi lerimiz")) return "teşekkür"+w.substring(8);
            if(w.equals("aksam")) return in(p,"mekanik teknik metal") ? w : "akşam";
            if(w.equals("iyi") && p.isEmpty()) return "iyi";
            if(TR.containsKey(w)) return TR.get(w);
            String q=question(w);
            if(q!=null) return q;
        }
        switch(lang) {
            case 1:
                if(w.equals("si") && in(p,"think hope believe suppose guess expect say")) return "so";
                break;
            case 2:
                if(in(w,"bende sende bizde sizde")) return w;
                if(w.endsWith("ler") && in(w.substring(0,w.length()-3),"kitap okul araba çocuk masa kapı kadın"))
                    return w.substring(0,w.length()-3)+"lar";
                if(w.endsWith("lar") && in(w.substring(0,w.length()-3),"ev gün şehir ülke öğrenci göz kedi"))
                    return w.substring(0,w.length()-3)+"ler";
                break;
            case 3:
                if(w.equals("seit") && p.equals("ihr")) return "seid";
                if(w.equals("morgen")) return in(p,"guten der den ein einem am heute gestern jeden frühen") ? "Morgen" : w;
                if(w.equals("kommen") && in(p,"wir sie zu können wollen sollen")) return w;
                if(w.equals("dank") && in(p,"vielen besten herzlichen großen")) return "Dank";
                if(w.equals("das") && in(p,"hoffe denke glaube weiß weiss finde möchte")) return w;
                if(in(w,"wurde mochte musste")) return w;
                if(w.equals("fur")) return "für"; // past tense or noun is possible
                if(w.equals("auto") && in(p,"mein das ein dein unser sein")) return "Auto";
                return DE.get(w);
            case 4:
                if(in(w,"perro perros perra perras")) return w;
                if(w.equals("estas") && in(p,"como cómo tu tú donde dónde")) return "estás";
                if(w.equals("esta") && in(p,"donde dónde el él ella usted")) return "está";
                if(w.equals("si") && in(p,"que dijo dice")) return w;
                if(in(w,"tu el mi si como donde que")) return w;
                return ES.get(w);
            case 5:
                if(in(w,"e a anno la da si un")) return w;
                if(w.equals("sara") && !in(p,"domani non forse ci")) return w;
                return IT.get(w);
            default: break;
        }
        return null;
    }
    // The following token resolves ambiguous valid words. Reuse IME anchoring and atomic undo.
    static String pair(int lang, String prev, String first, String second) {
        String p=prev.toLowerCase(Locale.ROOT), a=first.toLowerCase(Locale.ROOT), b=second.toLowerCase(Locale.ROOT);
        String changed=null;
        if(lang==0 && a.equals("avez") && p.equals("vous") && in(b,"manger parler trouver regarder terminer oublier demander")) {
            return first+" "+b.substring(0,b.length()-2)+"é";
        } else if(lang==1 && a.equals("dont") && in(p,"he she it") && in(b,"know work matter need want have seem fit")) {
            changed="doesn't";
        } else if(lang==0 && a.equals("etes") && p.equals("vous") && in(b,"ici disponible disponibles prêt prêts là")) {
            changed="êtes";
        } else if(lang==1 && a.equals("of") && in(p,"should would could might")
                && in(b,"been gone done known seen heard taken said told made")) {
            // Wait for a participle so "should of course" survives.
            changed="have";
        } else if(lang==2 && in(a,"bende sende bizde sizde") &&
                in(b,"geliyorum geliyorsun geliyoruz geliyorsunuz istiyorum seviyorum gidiyorum gelirim geldim hazırım")) {
            changed=a.substring(0,a.length()-2)+" de";
        } else if(lang==3) {
            if(a.equals("seid") && in(p,"schon erst") && in(b,"gestern heute montag jahren wochen monaten")) changed="seit";
            if(a.equals("das") && in(p,"hoffe denke glaube weiß weiss finde möchte") &&
                    in(b,"ich du er sie es wir ihr alles")) changed="dass";
            if(a.equals("seid") && p.isEmpty() && in(b,"gestern heute morgen montag dienstag mittwoch donnerstag freitag samstag sonntag jahren wochen monaten")) changed="seit";
            if(a.equals("seit") && b.equals("ihr") && p.isEmpty()) changed="seid";
            if(in(a+b,"bahnhof wochenende haustür hausaufgaben arbeitszeit geburtstag bundesliga arbeitsplatz haustier bahnsteig hauptbahnhof sonnenbrille handyvertrag flughafen krankenhaus"))
                return Character.toUpperCase(a.charAt(0))+a.substring(1)+b;
        } else if(lang==4) {
            if(a.equals("cuando") && p.isEmpty() && in(b,"vienes llegas vuelves sales empiezas")) changed="cuándo";
            if(a.equals("tu") && in(b,"eres tienes quieres puedes sabes vienes haces estás estas vas dices hablas")) changed="tú";
            if(a.equals("el") && in(b,"es tiene quiere puede sabe viene hace está esta va dice habla")) changed="él";
            if(a.equals("mi") && in(p,"para por sin de hacia sobre") && in(b,"es fue eres también mismo misma")) changed="mí";
            if(a.equals("si") && in(b,"claro gracias señor señora")) changed="sí";
            if(a.equals("como") && in(b,"estás estas está te se puedo podemos")) changed="cómo";
            if(a.equals("donde") && in(b,"estás estas está esta queda vives vas")) changed="dónde";
            if(a.equals("que") && p.isEmpty() && in(b,"hora tal haces pasa quieres necesitas piensas buscas opinas")) changed="qué";
        } else if(lang==5) {
            if(a.equals("o") && p.equals("io") && in(b,"fatto visto detto preso chiamato scritto")) changed="ho";
            if(a.equals("e") && in(b,"vero possibile importante necessario pronto pronta qui lì tardi bello bella")
                    && (p.isEmpty() || in(p,"non lui lei questo questa tutto oggi come cosa"))) changed="è";
            if(a.equals("a") && in(p,"lui lei non marco chi si") && in(b,"fatto detto visto finito mangiato preso scritto parlato chiamato comprato")) changed="ha";
            if(a.equals("anno") && in(b,"fatto detto visto finito mangiato preso scritto parlato chiamato comprato")) changed="hanno";
            if(a.equals("un") && in(b,"amica idea ora altra isola occasione auto esperienza emozione")) return capitalize(first,"un'"+b);
            if(a.equals("gli") && in(b,"amico studente")) return capitalize(first,"gli "+b.substring(0,b.length()-1)+"i");
        }
        return changed==null ? null : capitalize(first,changed)+" "+second;
    }
    static String capitalize(String original,String result) {
        return Character.isUpperCase(original.charAt(0)) ?
                Character.toUpperCase(result.charAt(0))+result.substring(1) : result;
    }
}
