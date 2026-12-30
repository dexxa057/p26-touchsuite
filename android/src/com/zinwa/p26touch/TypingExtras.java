package com.zinwa.p26touch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Local suggestions never replace a word or occupy a prediction slot. */
final class TypingExtras {
    private TypingExtras() {}
    private static final String[] ICONS={"🎂","😂","❤️","🙏","☕","🎉","👋","🌙","👍","😊","🍕","✈️"};
    private static final String[] TERMS={
        " anniversaire birthday doğum geburtstag cumpleaños compleanno 生日 생일 誕生日 ",
        " mdr ptdr haha hahaha lol lmao komik witzig jajaja jaja ahah 哈哈 ㅋㅋ 笑 ",
        " amour aime t’aime t'aime love lieben liebe aşk seviyorum amor amo amore 爱 사랑 사랑해 大好き ",
        " merci thanks thank teşekkürler danke gracias grazie 谢谢 감사 감사합니다 ありがとう ",
        " café coffee kahve kaffee caffè 咖啡 커피 コーヒー ",
        " félicitations congrats congratulations tebrikler glückwunsch felicidades auguri 恭喜 축하 おめでとう ",
        " salut bonjour hello hi merhaba hallo hola ciao 你好 안녕 こんにちは ",
        " nuit goodnight night geceler nacht noche notte 晚安 잘자 おやすみ ",
        " ok okay super tamam gut vale bene 好 좋아 はい ",
        " heureux happy mutlu glücklich feliz felice 开心 행복 嬉しい ",
        " pizza 披萨 피자 ピザ ",
        " avion flight uçak flug avión aereo 飞机 비행기 飛行機 "
    };
    static String emoji(String input) {
        if(input==null || input.isEmpty() || input.length()>36)return null;
        String token=input.toLowerCase(Locale.ROOT);
        if(token.indexOf(' ')>=0)return null;
        for(int i=0;i<TERMS.length;i++) if(TERMS[i].contains(" "+token+" "))return ICONS[i];
        return null;
    }

    /** The optional history lives in RAM only. Expiry uses elapsedRealtime. */
    static final class Clips {
        private final ArrayList<String> items=new ArrayList<>();
        private final ArrayList<Long> expires=new ArrayList<>();
        static final long TTL=180000;
        boolean add(String s,long now) {
            if(s==null || s.trim().isEmpty() || s.length()>160 || s.matches("(?s).*\\p{Nd}{4,}.*"))return false;
            int duplicate=items.indexOf(s);
            if(duplicate>=0)remove(duplicate);
            items.add(0,s);expires.add(0,now+TTL);
            if(items.size()>9)remove(9);
            return true;
        }
        private void remove(int i){items.remove(i);expires.remove(i);}
        List<String> current(long now) {
            while(!expires.isEmpty() && expires.get(expires.size()-1)<=now)remove(expires.size()-1);
            return new ArrayList<>(items);
        }
        long remaining(long now){
            if(expires.isEmpty())return 0;
            return Math.max(0,expires.get(expires.size()-1)-now);
        }
        void clear(){items.clear();expires.clear();}
    }

    static final class Cursor {
        private long last;
        private int direction,run;
        void reset(){direction=run=0;last=0;}
        int steps(int delta,long now,boolean enabled) {
            if(!enabled || delta==0) {reset();return delta;}
            int d=Integer.signum(delta);
            run=d==direction && now>=last && now-last<=56?run+1:1;
            direction=d;last=now;
            return run<3?delta:delta+d*Math.min(3,Math.abs(delta));
        }
    }
}
