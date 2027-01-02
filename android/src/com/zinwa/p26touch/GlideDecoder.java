package com.zinwa.p26touch;

import android.content.Context;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lock-free Multilingual 29-key Passport Glide-Typing, Typo-Tolerant Prefix Completion,
 * Two-Tier 150k+-Word Lexicon & Auto-Correct Engine, Context-Aware Next-Word Prediction
 * (Trigrams + Bigrams), and Atomic Personal Learning Engine.
 *
 * Architecture:
 *   - Tier-1 Core lexicon (up to 36,000 words/lang, 25,000 swipe templates/lang):
 *     mapped numeric index on ARM64, with a Java fallback for the same WD73 rows.
 *   - Tier-2 Extended Lexicon (ranks 36,001..165,000/lang, up to ~900k words across 9 languages):
 *     zero-allocation primitive 64-bit open-addressed hash table + accent/case restoration maps,
 *     eliminating false-positive "corrections" on valid inflected/modern words while keeping RAM low.
 *   - Multi-Stage Physical-Keyboard Auto-Correct:
 *     1) Protected Slang/Tech Set + Personal "Mes Mots" + 1-shot Backspace-undo suppression
 *     2) Priority Whitelist (contractions, common fused phrases, orthographic traps)
 *     3) Intra-word Apostrophe ('s possessives, FR/IT elisions l'/d'/qu'/j') & Hyphen handler
 *     4) Tier-1 + Tier-2 150k+ Exact Validation & Per-Language Canonical Casing (Monday, iPhone, DE nouns)
 *     5) Tier-1 + Tier-2 Missing-Accent Restoration (déjà, cœur, canción, perché, für, çok)
 *     6) Missing-Space & Zinwa P26 V/B-for-Space Fat-Finger Splitter vs Calibrated Distance-1/2 Typo Scorer
 */
public final class GlideDecoder {
    private static final int K = 16;
    private static final int TIER1_LIMIT_PER_LANG = 36_000;
    private static final int SWIPE_LIMIT_PER_LANG = 25_000;
    private static final int MAX_CANDIDATE_SEEN = 1000;
    private static final int MAX_USER_NGRAM_PAIRS = 5000;
    private static final String USER_DICT_FILE = "user_words.tsv";
    private static final String REFUSALS = "refusals.tsv";
    private static final int MAX_REFUSALS = 256;
    // A bounded RAM overlay for accepted transitions. No new persisted
    // histories. Refusal penalties take precedence over recency.
    private static final class RecentTurn {
        final int last;
        final boolean repeated;
        RecentTurn(int time,RecentTurn prior) {
            last=time;
            repeated=prior!=null && time-prior.last>0 && time-prior.last<=8;
        }
    }
    private final LinkedHashMap<String,RecentTurn> recentTurns=new LinkedHashMap<>();
    private int turnClock;
    private final Map<String, Integer> refusals = new LinkedHashMap<>();
    private static final String USER_BIGRAMS_FILE = "user_bigrams.tsv";

    private static final Set<String> PROTECTED_SLANG = new HashSet<>(Arrays.asList(
        "abi", "build", "update",
        // English chat & social abbreviations
        "lol", "lmao", "lmfao", "rofl", "idk", "ikr", "idc", "ily", "imo", "imho",
        "tbh", "btw", "omg", "omw", "brb", "bbl", "gtg", "ngl", "smh", "fyi",
        "afaik", "iirc", "irl", "jk", "np", "nvm", "pls", "plz", "thx", "tysm",
        "ty", "yw", "wtf", "wth", "rn", "af", "dm", "dms", "msg", "msgs",
        "pic", "pics", "vid", "vids", "mins", "hrs", "congrats", "def", "prob", "probs",
        "tho", "thru", "cuz", "gonna", "wanna", "gotta", "kinda", "sorta", "outta",
        "lemme", "gimme", "dunno", "yup", "yep", "nope", "nah", "yeah", "yay",
        "woah", "whoa", "meh", "hmm", "hmmm",
        "ok", "yo", "gg", "ha", "ah", "uh", "um",
        "tv", "pc", "vs", "kg", "km", "cm", "mm", "gb", "mb", "kb", "tb", "pm",
        // French chat & SMS abbreviations
        "cc", "cv", "pk", "pq",
        "mdr", "ptdr", "tkt", "stp", "svp", "bcp", "jsp", "jpp", "askip", "pcq",
        "cad", "rdv", "auj", "dsl", "slt", "bjr", "bsr", "tjr", "tjrs", "tlm",
        "qqn", "qqch", "perso", "sympa", "nickel", "ouais", "nan", "bof",
        // Zinwa P26 / Android / developer terms
        "apk", "apks", "adb", "fastboot", "magisk", "kernelsu", "shizuku", "uinput",
        "ime", "hud", "rtk", "pkb", "qwertz", "qwerty", "azerty", "zinwa", "p26",
        "q25", "bb10", "blackberry", "lineage", "lineageos", "touchsuite", "touchd",
        "retrotype", "usb", "wifi", "vpn", "dns", "ssh", "api", "sdk", "ndk",
        "gpu", "cpu", "ram", "rom", "ota", "gsi", "twrp", "esim", "nfc", "oled",
        "lcd", "fps", "dpi", "url", "urls", "html", "css", "json", "xml", "sql",
        "git", "repo", "dev", "devs", "app", "apps", "sync", "synced", "config",
        "configs", "auth", "sudo", "login", "logout", "signup",
        // Space-split contraction stems preserved for 2-word lookahead ("don t" -> "don't", "didn t" -> "didn't", "qu il" -> "qu'il", "jusqu a" -> "jusqu'à")
        "don", "didn", "doesn", "isn", "aren", "wasn", "weren",
        "haven", "hasn", "hadn", "wouldn", "couldn", "shouldn",
        "qu", "jusqu", "aujourd"
    ));

    private static final Set<String> ELISION_PREFIXES = new HashSet<>(Arrays.asList(
        "l'", "d'", "qu'", "j'", "n'", "s'", "c'", "m'", "t'",
        "jusqu'", "lorsqu'", "puisqu'", "presqu'", "quelqu'",
        "dell'", "nell'", "all'", "sull'", "dall'", "un'"
    ));

    /**
     * French words after which 3rd-person singular verb "a" (avoir) is grammatically impossible,
     * so lowercase typed "a" is unambiguously the preposition "à" (e.g. "Je suis à la maison", "Il est à Paris").
     * Never includes subject/object pronouns ("il", "elle", "on", "qui", "y", "nous", "vous", "lui", "leur").
     */
    private static final Set<String> FR_PREPOSITION_A_TRIGGERS = new HashSet<>(Arrays.asList(
        "suis", "es", "est", "c'est", "n'est", "s'est", "sommes", "êtes", "etes", "sont",
        "étais", "etais", "était", "etait", "c'était", "n'était", "étions", "étiez", "étaient", "etaient",
        "serai", "seras", "sera", "serons", "serez", "seront", "serais", "serait", "sois", "soit", "soyons", "soyez",
        "vais", "vas", "allons", "allez", "vont", "allais", "allait", "allaient", "irai", "iras", "ira",
        "aller", "allé", "allée", "allés", "allées",
        "viens", "vient", "venons", "venez", "viennent", "venu", "venue", "venus", "venues", "venir",
        "pars", "part", "partons", "partez", "partent", "parti", "partie", "partir",
        "arrive", "arrives", "arrivons", "arrivez", "arrivent", "arrivé", "arrivée", "arriver",
        "reste", "restes", "restons", "restez", "restent", "resté", "restée", "rester",
        "habite", "habites", "habitons", "habitez", "habitent", "habité", "habiter",
        "rentre", "rentres", "rentrons", "rentrez", "rentrent", "rentré", "rentrée", "rentrer",
        "passe", "passes", "passons", "passez", "passent", "passé", "passée", "passer",
        "ai", "j'ai", "as", "avons", "avez", "ont", "avais", "avait", "avaient", "aurai", "aurais", "aurait",
        "fais", "faites", "font", "peux", "peut", "peuvent", "veux", "veut", "veulent",
        "dois", "doit", "doivent", "sais", "sait", "savent", "vois", "voit", "voient", "faut",
        "travaille", "travailles", "travaillons", "travaillez", "travaillent", "travaillé", "travailler",
        "commence", "commences", "commençons", "commencez", "commencent", "commencé", "commencer",
        "continue", "continues", "continuons", "continuez", "continuent", "continué", "continuer",
        "pense", "penses", "pensons", "pensez", "pensent", "pensé", "penser",
        "parle", "parles", "parlons", "parlez", "parlent", "parlé", "parler",
        "réponds", "reponds", "répond", "repond", "répondu", "repondu", "répondre",
        "demande", "demandes", "demandé", "demander", "cherche", "cherches", "cherché", "chercher",
        "sert", "servent", "servi", "servir", "joue", "joues", "joué", "jouer", "aide", "aidé", "aider",
        "tiens", "tient", "tenu", "apprends", "apprend", "appris", "réussi", "reussi",
        "prêt", "pret", "prête", "prete", "prêts", "prets", "prêtes", "pretes",
        "habitué", "habitue", "habituée", "obligé", "oblige", "pareil",
        "grâce", "grace", "quant", "face", "suite", "rapport", "contrairement", "conformément", "jusqu",
        "demain", "hier", "aujourd'hui", "bientôt", "bientot", "tard", "tôt", "tot",
        "maintenant", "toujours", "encore", "déjà", "deja", "pas", "plus", "rien", "jamais",
        "merci", "bonjour", "bonsoir", "salut", "coucou", "bravo", "attention", "bienvenue", "rendez-vous"
    ));

    static int computeCharMask(String ascii) {
        int m = 0;
        for (int i = 0, n = ascii.length(); i < n; i++) {
            int bit = ascii.charAt(i) - 'a';
            if (bit >= 0 && bit < 26) m |= (1 << bit);
        }
        return m;
    }

    static final class WordEntry {
        String display;
        String casedDisplay;
        final String lower;
        final String ascii;
        final String collapsed;
        final int charMask;
        int freq;
        int langMask;
        short casedMask;
        final boolean isPersonal;
        // Eight frequency bytes plus the Japanese channel, with no array per word.
        private long frequencies;
        private int japanese;
        int freqIn(int lang) {
            return lang==8 ? japanese : (int)(frequencies >>> (lang*8)) & 255;
        }
        void setFrequency(int lang,int value) {
            if(lang==8) japanese=value;
            else frequencies=(frequencies & ~(255L<<(8*lang))) | ((long)value<<(8*lang));
        }
        float logFreqBonus;
        float arcLen;
        boolean swipe;

        WordEntry(String display, String lower, String ascii, String collapsed,
                  int freq, int langIdx, boolean isPersonal, boolean needsSwipe) {
            this.display = display;
            this.lower = lower;
            this.ascii = ascii;
            this.collapsed = collapsed;
            this.charMask = computeCharMask(ascii);
            this.isPersonal = isPersonal;
            swipe |= needsSwipe || isPersonal;
            boolean hasCase = !display.equals(lower);
            if (hasCase) {
                this.casedDisplay = display;
            }
            if (langIdx >= 0 && langIdx < Prefs.LANG_COUNT) {
                int bit = (1 << langIdx);
                this.langMask = bit;
                if (hasCase && langIdx < 6) {
                    this.casedMask = (short) bit;
                }
                setFrequency(langIdx,Math.min(254,freq));
            } else {
                this.langMask = Prefs.LANG_ALL_MASK;
                if (hasCase) {
                    this.casedMask = (short) Prefs.LANG_LATIN_MASK;
                }
                for (int i = 0; i < Prefs.LANG_COUNT; i++) {
                    setFrequency(i,Math.min(254,freq));
                }
            }
            updateFreq(freq);
        }

        void mergeBaseLang(String disp, int f, int langIdx, boolean needsSwipe) {
            swipe |= needsSwipe || isPersonal;
            boolean hasCase = !disp.equals(this.lower);
            if (langIdx >= 0 && langIdx < Prefs.LANG_COUNT) {
                int bit = (1 << langIdx);
                this.langMask |= bit;
                if (f > this.freqIn(langIdx)) {
                    setFrequency(langIdx,Math.min(254,f));
                }
                if (hasCase && langIdx < 6) {
                    this.casedMask |= (short) bit;
                    if (this.casedDisplay == null || langIdx == 1) {
                        this.casedDisplay = disp;
                    }
                }
            }
            if (f > this.freq) {
                this.display = disp;
                updateFreq(f);
            }
        }

        private static final float[] BONUSES=new float[255];
        static {
            for(int i=1;i<BONUSES.length;i++) BONUSES[i]=(float)(Math.log(Math.max(2,i))*.0185);
        }
        void updateFreq(int newFreq) {
            this.freq = Math.max(1, Math.min(254, newFreq));
            this.logFreqBonus = BONUSES[freq];
        }
    }

    static final class Tier2Accent {
        String display;
        String lower;
        int freq;
        int langMask;

        Tier2Accent(String display, String lower, int freq, int langBit) {
            this.display = display;
            this.lower = lower;
            this.freq = freq;
            this.langMask = langBit;
        }
    }

    /**
     * Compact open-addressed 64-bit hash index for ranks 36,001..165,000 per Latin language.
     * Fast-paths pure lowercase [a-z'-]+ lines directly from the TSV buffer with ZERO allocations.
     */
    static final class Tier2Lexicon {
        static final Tier2Lexicon EMPTY = new Tier2Lexicon(4);

        final long[] keys;
        final short[] masks; // bits 0..5 = langMask, bits 8..13 = casedMask
        final int slotMask;
        final Map<String, String> casedByLower;
        final Map<String, Tier2Accent> accentByAscii;
        private java.nio.ByteBuffer tail, tailKeys;
        private int tailSize, activeMask, rich;
        private static final int HEADER=12+64*4, DIR=65537*4;
        static Tier2Lexicon open(Context ctx,int active,int pop) {
            if(pop==0) return EMPTY;
            try {
                java.nio.ByteBuffer b=ModelData.open(ctx,"lexicon.idx");
                int format=b.getInt();
                if(format!=0x544c3732 && format!=0x544c3734) throw new IllegalArgumentException();
                Tier2Lexicon t=new Tier2Lexicon(16);
                t.tail=b;
                t.tailSize=b.getInt();
                t.activeMask=(active&63)*257;
                if(t.tailSize<1 || b.getInt(HEADER+DIR-4)!=t.tailSize)throw new IllegalArgumentException();
                // TL74 maps the incompressible keys directly. Only the masks
                // and the spelling variants have to be inflated at startup.
                if(format==0x544c3734) {
                    t.tailKeys=ModelData.open(ctx,"tailkeys.idx");
                    if(t.tailKeys.getInt(0)!=0x544b3734 || t.tailKeys.getInt(4)!=t.tailSize ||
                            t.tailKeys.limit()!=10+6L*t.tailSize)throw new IllegalArgumentException();
                }
                t.rich=HEADER+DIR+t.tailSize*(t.tailKeys==null?8:2);
                if(t.rich+DIR+b.getInt(t.rich+DIR-4)!=b.limit()) throw new IllegalArgumentException();
                for(int i=0;i<64;i++) if((active&i)!=0) t.size+=b.getInt(12+4*i);
                return t;
            } catch(Exception e) { return new Tier2Lexicon(pop*115000); }
        }

        // Decode only the spelling variants whose 16-bit bucket matches the requested ASCII key.
        Tier2Accent lookup(String ascii,String exact) {
            if(tail==null) return accentByAscii.get(ascii);
            int k=rich+4*((int)(hash64(ascii,0,ascii.length())>>>16)&65535);
            int pos=rich+DIR+tail.getInt(k),end=rich+DIR+tail.getInt(k+4);
            Tier2Accent best=null;
            while(pos<end) {
                int lang=tail.get(pos)&255,freq=tail.get(pos+1)&255,len=tail.get(pos+2)&255;
                pos+=3;
                if((activeMask&(1<<lang))!=0) {
                    byte[] data=new byte[len];
                    tail.duplicate().position(pos).get(data);
                    String raw=new String(data,StandardCharsets.UTF_8);
                    String lower=raw.toLowerCase(Locale.ROOT);
                    if(exact!=null) {
                        if(lower.equals(exact) && !raw.equals(lower) && freq>=62 && (best==null || lang==1))
                            best=new Tier2Accent(raw,lower,freq,1<<lang);
                    } else if((freq>=70 || lang==2 && lower.length()>=7 && freq>=60)
                            && ascii.length()>=3 && hasNonAsciiLetter(lower)
                            && ascii.equals(PassportLayout.stripToAsciiLetters(lower))) {
                        if(best==null) best=new Tier2Accent(raw,lower,freq,1<<lang);
                        else {
                            best.langMask|=1<<lang;
                            if(freq>best.freq) {best.freq=freq;best.lower=lower;best.display=raw;}
                        }
                    }
                }
                pos+=len;
            }
            return best;
        }
        String cased(String lower) {
            if(tail==null)return casedByLower.get(lower);
            Tier2Accent e=lookup(PassportLayout.stripToAsciiLetters(lower),lower);
            return e==null?null:e.display;
        }
        int size = 0;

        Tier2Lexicon(int expectedEntries) {
            int cap = 16;
            int target = Math.max(16, expectedEntries * 2);
            while (cap < target && cap < (1 << 21)) {
                cap <<= 1;
            }
            this.keys = new long[cap];
            this.masks = new short[cap];
            this.slotMask = cap - 1;
            this.casedByLower = (expectedEntries <= 8) ? Collections.emptyMap() : new HashMap<>(4096);
            this.accentByAscii = (expectedEntries <= 8) ? Collections.emptyMap() : new HashMap<>(8192);
        }

        static long hash64(CharSequence cs, int start, int end) {
            long h = 0xcbf29ce484222325L;
            for (int i = start; i < end; i++) {
                char c = cs.charAt(i);
                if (c == '’') c = '\'';
                h ^= c;
                h *= 0x100000001b3L;
            }
            h ^= (h >>> 33);
            h *= 0xff51afd7ed558ccdL;
            h ^= (h >>> 33);
            h *= 0xc4ceb9fe1a85ec53L;
            h ^= (h >>> 33);
            return (h == 0L) ? 0x9e3779b97f4a7c15L : h;
        }

        void putHash(long h, short maskBits) {
            int idx = ((int) h) & slotMask;
            while (true) {
                long cur = keys[idx];
                if (cur == 0L) {
                    keys[idx] = h;
                    masks[idx] = maskBits;
                    size++;
                    return;
                }
                if (cur == h) {
                    masks[idx] |= maskBits;
                    return;
                }
                idx = (idx + 1) & slotMask;
            }
        }

        short getRawMask(String lower) {
            if (size == 0 || lower == null || lower.isEmpty()) return 0;
            long h = hash64(lower, 0, lower.length());
            if(tail!=null) {
                int slot=HEADER+4*(int)(h>>>48);
                int lo=tail.getInt(slot),hi=tail.getInt(slot+4)-1;
                long key=h&0xffffffffffffL;
                while(lo<=hi) {
                    int m=(lo+hi)>>>1;
                    long v=(tailKeys==null?tail.getLong(HEADER+DIR+8*m):tailKeys.getLong(8+6*m))>>>16;
                    if(v<key) lo=m+1;
                    else if(v>key) hi=m-1;
                    else return (short)(tail.getShort(HEADER+DIR+(tailKeys==null?8*m+6:2*m))&activeMask);
                }
                return 0;
            }
            int idx = ((int) h) & slotMask;
            while (true) {
                long cur = keys[idx];
                if (cur == 0L) return 0;
                if (cur == h) return masks[idx];
                idx = (idx + 1) & slotMask;
            }
        }

        int getLangMask(String lower) {
            return getRawMask(lower) & 0x3F;
        }

        int getCasedMask(String lower) {
            return (getRawMask(lower) >>> 8) & 0x3F;
        }

        void addRichWord(String rawWord, int freq, int langIdx) {
            if (rawWord.isEmpty() || langIdx < 0 || langIdx >= 6) return;
            String lower = rawWord.toLowerCase(Locale.ROOT);
            boolean hasCase = !rawWord.equals(lower);
            int langBit = (1 << langIdx);
            short bits = (short) (langBit | (hasCase ? (langBit << 8) : 0));
            if(tail==null) putHash(hash64(lower, 0, lower.length()), bits);

            if (hasCase && freq >= 62 && !(casedByLower instanceof java.util.AbstractMap && casedByLower.isEmpty() && keys.length <= 16)) {
                if (!casedByLower.containsKey(lower) || langIdx == 1) {
                    casedByLower.put(lower, rawWord);
                }
            }
            // Highly inflected Turkish forms often fall outside the main word list.
            if ((freq >= 70 || (langIdx == 2 && lower.length() >= 7 && freq >= 60)) && hasNonAsciiLetter(lower)) {
                String ascii = PassportLayout.stripToAsciiLetters(lower);
                if (ascii.length() >= 3 && !ascii.equals(lower)) {
                    Tier2Accent prev = accentByAscii.get(ascii);
                    if (prev == null) {
                        accentByAscii.put(ascii, new Tier2Accent(hasCase ? rawWord : lower, lower, freq, langBit));
                    } else {
                        prev.langMask |= langBit;
                        if (freq > prev.freq) {
                            prev.freq = freq;
                            prev.lower = lower;
                            prev.display = hasCase ? rawWord : lower;
                        }
                    }
                }
            }
        }

        private static boolean hasNonAsciiLetter(String s) {
            for (int i = 0, n = s.length(); i < n; i++) {
                if (s.charAt(i) > 0x7F) return true;
            }
            return false;
        }
    }

    /** Posting lists of original bucket indices. Stable traversal preserves tie order. */
    private static boolean loadFilter() {
        try { System.loadLibrary("p26swipe"); return true; }
        catch(UnsatisfiedLinkError e) { return false; }
    }
    private static volatile boolean useNative=loadFilter();
    private static native boolean expandTemplates(java.nio.ByteBuffer rows,float[] cx,float[] cy);
    private static native int shortlist(java.nio.ByteBuffer packed,int[] cells,float[] path,float[] ends,
            float[] starts,float arc,float ceiling,float repeat,int bands,long context,
            int[] predictions,int count,int[] output);

    // A final sample at rest can leave the resampled path unchanged since
    // the last preview. Keep only the public geometry for one such path.
    // Re-evaluate the word context, dwell, raw trajectory and choices on every
    // call. A fresh stroke, a dictionary switch or a private editor cannot
    // borrow a different path's distances.
    private static final class Geometry {
        private final float[] points=new float[2*K],cost=new float[64];
        private final WordEntry[] templates=new WordEntry[cost.length];
        private int size=-1,language;
        private final int[] predictions=new int[64];
        private int predicted;
        private float length;
        private boolean dwell;
        synchronized void clear(){
            size=-1;
            Arrays.fill(points,0f);
            Arrays.fill(templates,null);
            Arrays.fill(predictions,0);
        }
        synchronized int read(float[] path,float arc,int lang,boolean repeat,SwipeWork work){
            if(size<0 || length!=arc || language!=lang || repeat!=dwell || predicted!=work.predictedCount)return -1;
            // Keep the conservative shortlist only while the same bonuses are
            // possible. A collision merely retains an extra public template.
            for(int i=0;i<predicted;i++)if(predictions[i]!=work.predicted[i])return -1;
            for(int i=0;i<points.length;i++)if(points[i]!=path[i])return -1;
            System.arraycopy(templates,0,work.templates,0,size);
            System.arraycopy(cost,0,work.cost,0,size);
            return size;
        }
        synchronized void save(float[] path,float arc,int lang,boolean repeat,SwipeWork work,int n){
            if(n<0 || n>cost.length)return;
            System.arraycopy(work.templates,0,templates,0,n);
            System.arraycopy(work.cost,0,cost,0,n);
            System.arraycopy(path,0,points,0,points.length);
            predicted=work.predictedCount;
            if(predicted>0)System.arraycopy(work.predicted,0,predictions,0,predicted);
            length=arc;language=lang;dwell=repeat;size=n;
        }
    }
    private static final class GlideIndex {
        final Geometry geometry=new Geometry();
        static final int BANDS = 24;
        final int[] offsets = new int[26 * 26 * BANDS + 1];
        final int[] indices;
        final int maxBucket;
        java.nio.ByteBuffer packed;


        static int band(float arc) { return Math.min(BANDS - 1, (int) (arc * 4)); }

        private static int cell(int first, WordEntry w) {
            if (!w.swipe || w.collapsed.length() < 2) return -1;
            int last = w.collapsed.charAt(w.collapsed.length() - 1) - 'a';
            return (first * 26 + last) * BANDS + band(w.arcLen);
        }

        GlideIndex(CompactWords source,float[] cx,float[] cy) {
            System.arraycopy(source.cells,0,offsets,0,offsets.length);
            indices=source.ordinals;
            int max=0;
            for(List<WordEntry> bucket:source.buckets) max=Math.max(max,bucket.size());
            maxBucket=max;
            long key=source.cache==null?0:source.signature(cx,cy);
            packed=source.restore(key);
            if(packed!=null) source.rows=null;
            else if(expandTemplates(source.rows,cx,cy)) {
                packed=source.rows;
                source.save(key);
            }
        }

        GlideIndex(List<WordEntry>[] buckets,float[] cx,float[] cy) {
            int max = 0;
            for (int first = 0; first < 26; first++) {
                max = Math.max(max, buckets[first].size());
                for (WordEntry w : buckets[first]) {
                    int c = cell(first, w);
                    if (c >= 0) offsets[c + 1]++;
                }
            }
            maxBucket = max;
            for (int i = 1; i < offsets.length; i++) offsets[i] += offsets[i - 1];
            indices = new int[offsets[offsets.length - 1]];
            if(useNative && indices.length>0) {
                try { packed=java.nio.ByteBuffer.allocateDirect(indices.length*88).order(java.nio.ByteOrder.nativeOrder()); }
                catch(OutOfMemoryError ignored) { packed=null; }
            }
            int[] cursor = offsets.clone();
            for (int first = 0; first < 26; first++) {
                List<WordEntry> bucket = buckets[first];
                for (int i = 0; i < bucket.size(); i++) {
                    int c = cell(first, bucket.get(i));
                    if(c<0) continue;
                    int slot=cursor[c]++;
                    indices[slot]=i;
                    if(packed!=null) {
                        WordEntry w=bucket.get(i);
                        packed.position(88*slot);
                        packed.putFloat(w.arcLen).putFloat(w.logFreqBonus).putInt(i).putInt(w.lower.hashCode());
                        // Java corner scoring only accepts a first occurrence after position zero.
                        packed.putInt(w.langMask).putInt(w.charMask & ~(1<<first));
                        // Temporarily store the key ordinals in the destination row.
                        // A single native pass expands them in place for this layout.
                        packed.put((byte)w.collapsed.length());
                        for(int k=0;k<w.collapsed.length();k++)packed.put((byte)(w.collapsed.charAt(k)-'a'));
                    }
                }
            }
            if(packed!=null && !expandTemplates(packed,cx,cy)) packed=null;
        }

        void select(int first, float[] ends, float arc, long[] bits) {
            int lo = band(arc * .38f), hi = band(arc * 2.35f);
            for (int last = 0; last < 26; last++) {
                if (ends[last] > .165f) continue;
                int base = (first * 26 + last) * BANDS;
                for (int i = offsets[base + lo]; i < offsets[base + hi + 1]; i++) {
                    int ordinal = indices[i];
                    bits[ordinal >>> 6] |= 1L << (ordinal & 63);
                }
            }
        }
    }

    static final class WordMap {
        private final WordEntry[] slots;
        private final boolean ascii;
        private final CompactWords compact;
        WordMap(CompactWords words,boolean ascii) {
            this.ascii=ascii;
            this.compact=words;
            slots=null;
        }
        WordMap(int count,boolean ascii) {
            compact=null;
            this.ascii=ascii;
            slots=new WordEntry[Integer.highestOneBit(Math.max(2,count*3/2))*2];
        }
        int index(String key) {
            int hash=key.hashCode();
            int i=(hash^(hash>>>16)) & (slots.length-1);
            while(slots[i]!=null && !key.equals(ascii ? slots[i].ascii : slots[i].lower))
                i=(i+1)&(slots.length-1);
            return i;
        }
        WordEntry get(String key) {return compact==null?slots[index(key)]:compact.find(key,ascii);}
        void put(String key,WordEntry e) {slots[index(key)]=e;}
        boolean containsKey(String key) {return get(key)!=null;}
    }

    /** Immutable snapshot of the active base language dictionaries & templates. */
    private static final class DictSnapshot {
        // A bounded memo of public dictionary continuations. Only dictionary
        // objects are keys. User transitions and private sessions bypass it.
        final java.util.concurrent.atomic.AtomicReferenceArray<Followers> followers=
                new java.util.concurrent.atomic.AtomicReferenceArray<>(64);
        final int langMask;
        final int layoutId;
        final float[] keyCx;
        final float[] keyCy;
        final List<WordEntry> allWords;
        final List<WordEntry>[] byFirstLetter;
        final WordMap byLower;
        final WordMap bestByAscii;
        final Tier2Lexicon tier2;
        final int totalLexiconCount;
        final GlideIndex glide;
        final ReadingIndex readings;
        final ContextualLanguageModel[] languageModels;

        DictSnapshot(int langMask, int layoutId, float[] keyCx, float[] keyCy,
                     List<WordEntry> allWords, List<WordEntry>[] byFirstLetter,
                     WordMap byLower, WordMap bestByAscii,
                     Tier2Lexicon tier2, int totalLexiconCount, ContextualLanguageModel[] models) {
            this.langMask = langMask;
            this.layoutId = layoutId;
            this.keyCx = keyCx;
            this.keyCy = keyCy;
            this.allWords = allWords;
            this.byFirstLetter = byFirstLetter;
            this.byLower = byLower;
            this.bestByAscii = bestByAscii;
            this.tier2 = tier2;
            this.totalLexiconCount = totalLexiconCount;
            this.glide = byLower.compact==null ? new GlideIndex(byFirstLetter,keyCx,keyCy)
                    : new GlideIndex(byLower.compact,keyCx,keyCy);
            this.readings = (langMask & Prefs.LANG_CJK_MASK)==0 ? null : new ReadingIndex(allWords,byLower.compact);
            this.languageModels = models;
        }
    }

    final MotorProfile motor = new MotorProfile();
    private final ThreadLocal<Boolean> useMotor = new ThreadLocal<>();

    void saveMotor(Context ctx) {
        File dir = resolvePrivateLearningDir(ctx);
        if (dir != null) ioExecutor.execute(() -> motor.save(dir));
    }

    String correctForEditor(String word,String prev2,String prev1,boolean start,boolean consume,boolean adaptive) {
        if (!adaptive) return autoCorrectWord(word,prev2,prev1,start,consume);
        useMotor.set(true);
        try { return autoCorrectWord(word,prev2,prev1,start,consume); }
        finally { useMotor.remove(); }
    }

    public List<String> decodeTrace(GestureTrace trace,String p2,String p1,boolean adaptive) {
        return decodeTrace(trace,p2,p1,adaptive,adaptive);
    }
    List<String> decodeTrace(GestureTrace trace,String p2,String p1,boolean adaptive,boolean personal) {
        SwipeWork work=swipeWork.get();
        work.allowHistory=personal;
        work.timing=trace;
        try { return adaptiveGlide(trace.x,trace.y,trace.count,p2,p1,adaptive); }
        finally { work.timing=null; work.allowHistory=true; }
    }

    // Context may resolve a near tie, but must never increase the geometric
    // confidence used by the post-keystroke gesture guard.
    List<String> decodeInContext(GestureTrace t,String p2,String p1,String history,boolean adjust,boolean personal) {
        List<String> result=decodeTrace(t,p2,p1,adjust,personal);
        if(result.size()!=3)return result;
        SwipeWork work=swipeWork.get();
        float[] distances=work.scores;
        String previous=normalizeContextKey(p1==null?"":p1);
        boolean hasContext=history!=null && !history.isEmpty();
        if(personal && distances[1]-distances[0]<=.023f) {
            String longKey=hasContext?personalKey(history,normalizeContextKey(p2),previous):"";
            String pair=normalizeContextKey(p2)+" "+previous;
            int[] votes=new int[3];
            synchronized(personalLock) {
                Map<String,Integer> row=longKey.isEmpty()?null:userNgrams.get(longKey);
                if(row==null)row=userNgrams.get(pair);
                if(row==null)row=userNgrams.get(previous);
                if(row!=null)for(int i=0;i<3;i++)votes[i]=row.getOrDefault(normalizeContextKey(result.get(i)),0);
            }
            if(hasRefusals())for(int i=0;i<3;i++)
                votes[i]-=refusalPenalty(refusalKey(previous,"~swipe",result.get(i)));
            int best=0;
            for(int i=1;i<3;i++)if(distances[i]-distances[0]<=.023f && votes[i]>votes[best])best=i;
            if(votes[best]>=2 || (votes[0]<0 && votes[best]>votes[0])) {
                if(best!=0 && votes[best]-votes[0]>=2) {
                    work.guardWinner(best);
                    Collections.swap(result,0,best);
                }
                return result;
            }
        }
        if(!hasContext)return result;
        DictSnapshot snap=snapshot;
        int lang=detectContextLangIdx(snap,p2,p1,history);
        ContextualLanguageModel lm=snap.languageModels[lang];
        if(lm==null || lm.supplement==null || lm.supplement.window==null)return result;
        DialogueMemory m=lm.supplement.window.memory;
        String text=lang==6 || lang==8?history.replace(" ",""):history;
        DialogueMemory.Match vote=m==null?null:m.best(text,"");
        if(vote==null || vote.depth<2 || vote.confidence<90)return result;
        int slot=-1;
        for(int i=0;i<3;i++)if(vote.word.equalsIgnoreCase(result.get(i))){slot=i;break;}
        // A character-level continuation may share the reading of a complete
        // word. Resolve ambiguity inside the trio without evicting any word.
        if(slot<=0)return result;
        WordEntry first=work.finalists[0];
        boolean unspaced=lang==6 || lang==8;
        boolean strong=vote.count>=3 && vote.confidence>=(unspaced?120:150);
        boolean same=first.ascii.equals(work.finalists[slot].ascii);
        if(strong && distances[slot]-distances[0]<=(same?.022f:.007f)) {
            work.guardWinner(slot);
            Collections.swap(result,0,slot);
        } else if(slot==2 && distances[2]-distances[1]<=.012f)Collections.swap(result,1,2);
        return result;
    }

    // Read on the decoding thread, before reusing its scratch space. Low
    // confidence can expose alternatives without changing the editor.
    boolean clearGlide() {
        SwipeWork work=swipeWork.get();
        return work.geometryBest<.060f && work.geometryMargin>.018f
                && work.finalists[0]!=null && work.scores[1]-work.scores[0]>.018f;
    }

    boolean confidentGlide() {
        SwipeWork work=swipeWork.get();
        return work.geometryBest<.115f && (work.geometryBest<.042f || work.geometryMargin>=.004f);
    }

    List<String> adaptiveGlide(float[] x,float[] y,int n,String p2,String p1,boolean adaptive) {
        if (!adaptive || n<2) return decodeGlide(x,y,n,p2,p1);
        DictSnapshot snap=snapshot;
        int layout=snap.layoutId;
        int key=nearestKey(x[0],y[0],snap.keyCx,snap.keyCy);
        boolean right=x[n-1]>=x[0];
        float dx=motor.offset(layout,key,x[0],right,0), dy=motor.offset(layout,key,x[0],right,1);
        int end=nearestKey(x[n-1],y[n-1],snap.keyCx,snap.keyCy);
        float ex=motor.endOffset(layout,end,right,0,dx),ey=motor.endOffset(layout,end,right,1,dy);
        if(dx==0 && dy==0 && ex==0 && ey==0)return decodeGlide(x,y,n,p2,p1);
        float[] xx=new float[n],yy=new float[n];
        for(int i=0;i<n;i++){
            float fraction=i/(float)(n-1);
            xx[i]=x[i]+dx+(ex-dx)*fraction;
            yy[i]=y[i]+dy+(ey-dy)*fraction;
        }
        return decodeGlide(xx,yy,n,p2,p1);
    }

    void confirmTrace(Context ctx,String word,float x,float y,boolean right) {
        confirmTrace(ctx,word,x,y,right,Float.NaN,Float.NaN);
    }

    void confirmTrace(Context ctx,String word,float x,float y,boolean right,float ex,float ey) {
        DictSnapshot snap=snapshot;
        WordEntry entry=snap.byLower.get(word.toLowerCase(Locale.ROOT));
        if(entry==null || entry.collapsed.isEmpty()) return;
        int idx=entry.collapsed.charAt(0)-'a';
        if(motor.trace(snap.layoutId,idx,x,right,snap.keyCx[idx]-x,snap.keyCy[idx]-y)){
            int end=entry.collapsed.charAt(entry.collapsed.length()-1)-'a';
            motor.acceptEnd(snap.layoutId,end,right,snap.keyCx[end]-ex,snap.keyCy[end]-ey);
            saveMotor(ctx);
        }
    }

    private static GlideDecoder instance;

    public static synchronized GlideDecoder get(Context ctx) {
        if (instance == null) {
            instance = new GlideDecoder(ctx.getApplicationContext());
        }
        return instance;
    }

    private final Object personalLock = new Object();
    private final Object reloadLock = new Object();
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "p26-learning-io");
        t.setDaemon(true);
        return t;
    });
    private volatile boolean rebuildingTemplates;
    void endGestureSession(){
        DictSnapshot snap=snapshot;
        if(snap!=null && snap.glide!=null){
            snap.glide.geometry.clear();
            for(int i=0;i<snap.followers.length();i++)snap.followers.set(i,null);
        }
    }
    private final AtomicInteger glideGeneration = new AtomicInteger(0);

    // Personal learning state (guarded by personalLock; completely separate from base DictSnapshot!)
    private final Map<String, WordEntry> personalEntries = new HashMap<>();
    private final Map<String, Integer> personalFreqBoosts = new HashMap<>();
    private final LinkedHashMap<String, Integer> candidateSeenCounts = new LinkedHashMap<String, Integer>(128, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
            return size() > MAX_CANDIDATE_SEEN;
        }
    };
    private final Map<String, Map<String, Integer>> userNgrams = new HashMap<>();
    private volatile boolean userHistoryLoaded = false;

    // Built-in multilingual N-gram continuations per language index (0..8)
    @SuppressWarnings("unchecked")
    private final Map<String, String[]>[] seedNgrams = new Map[Prefs.LANG_COUNT];
    private final Map<String, String> frContractions = new HashMap<>();
    private final Map<String, String> enContractions = new HashMap<>();
    private final Map<String, String> frWhitelist = new HashMap<>();
    private final Map<String, String> enWhitelist = new HashMap<>();

    private volatile DictSnapshot snapshot;
    private volatile ContextualLanguageModel contextLm = ContextualLanguageModel.EMPTY;
    private volatile boolean ready = false;
    private volatile boolean suggestionsReady;
    public boolean areSuggestionsReady() {return suggestionsReady;}
    private final Context appContext;
    private volatile int desiredLayoutId;
    private volatile int desiredLangsMask;
    private volatile int activeScriptMode = CjkEngine.SCRIPT_LATIN;
    private volatile int lastDetectedLangIdx = 0;
    private volatile int learnedCount = 0;
    private int transitionsSinceDecay;
    private volatile int learnedBigramCount = 0;
    private volatile String suppressedAutoCorrectLower = null;
    private volatile String suppressedPairLower = null;

    @SuppressWarnings("unchecked")
    private GlideDecoder(Context ctx) {
        this.appContext=ctx;
        for (int i = 0; i < Prefs.LANG_COUNT; i++) seedNgrams[i] = new HashMap<>();
        initContractionsAndWhitelists();
        this.desiredLayoutId = Prefs.getLayout(ctx);
        this.desiredLangsMask = Prefs.getEnabledLangsMask(ctx);
        this.activeScriptMode = Prefs.getInputScriptMode(ctx);
        this.lastDetectedLangIdx = firstEnabledLangIdx(this.desiredLangsMask);

        float[] initCx = new float[26];
        float[] initCy = new float[26];
        computeKeyCenters(this.desiredLayoutId, initCx, initCy);
        List<WordEntry>[] emptyBuckets = new List[26];
        for (int i = 0; i < 26; i++) emptyBuckets[i] = Collections.emptyList();
        this.snapshot = new DictSnapshot(this.desiredLangsMask, this.desiredLayoutId,
                initCx, initCy, Collections.emptyList(), emptyBuckets,
                new WordMap(1,false), new WordMap(1,true), Tier2Lexicon.EMPTY, 0, new ContextualLanguageModel[Prefs.LANG_COUNT]);

        Thread loader = new Thread(() -> {
            reloadDictionariesInternal(ctx);
            ready = true;
            P26InputMethodService.notifyUiPrefsChanged(ctx);
        }, "p26-dict-loader");
        loader.setDaemon(true);
        loader.start();
    }

    /** Loads private learning files only once Credential-Encrypted storage is unlocked (Direct Boot safe). */
    public void onUserUnlocked(Context ctx) {
        if (ctx == null || userHistoryLoaded || !Prefs.isUserUnlocked(ctx)) return;
        synchronized (personalLock) {
            if (userHistoryLoaded || !Prefs.isUserUnlocked(ctx)) return;
            File dir = resolvePrivateLearningDir(ctx);
            if (dir == null) return;
            migrateLegacyFileIfPresent(ctx, dir, USER_DICT_FILE);
            migrateLegacyFileIfPresent(ctx, dir, USER_BIGRAMS_FILE);
            motor.load(dir);
            loadUserDictionaryLocked(dir);
            loadUserBigramsLocked(dir);
            File file = new File(dir, REFUSALS);
            if (file.isFile()) {
                try (BufferedReader in = new BufferedReader(new InputStreamReader(
                        new FileInputStream(file), StandardCharsets.UTF_8))) {
                    String line;
                    while (refusals.size() < MAX_REFUSALS && (line = in.readLine()) != null) {
                        if (line.matches("[0-9a-f]{64}\t[1-3]")) {
                            refusals.put(line.substring(0, 64), line.charAt(65) - '0');
                        }
                    }
                } catch (java.io.IOException ignored) { /* Optional history. */ }
            }
            userHistoryLoaded = true;
        }
        P26InputMethodService.notifyUiPrefsChanged(ctx);
    }

    private static File resolvePrivateLearningDir(Context ctx) {
        try {
            File nb = ctx.getNoBackupFilesDir();
            if (nb != null) {
                if (!nb.exists()) nb.mkdirs();
                return nb;
            }
        } catch (Throwable ignored) {
        }
        File fb = ctx.getFilesDir();
        if (fb != null && !fb.exists()) fb.mkdirs();
        return fb;
    }

    private static void migrateLegacyFileIfPresent(Context ctx, File targetDir, String fileName) {
        try {
            File oldDir = ctx.getFilesDir();
            if (oldDir == null || oldDir.equals(targetDir)) return;
            File oldFile = new File(oldDir, fileName);
            File newFile = new File(targetDir, fileName);
            if (oldFile.exists()) {
                if (!newFile.exists()) {
                    try (FileInputStream fis = new FileInputStream(oldFile);
                         FileOutputStream fos = new FileOutputStream(newFile)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = fis.read(buf)) > 0) fos.write(buf, 0, n);
                        fos.getFD().sync();
                    }
                }
                oldFile.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    private static int firstEnabledLangIdx(int mask) {
        for (int i = 0; i < Prefs.LANG_COUNT; i++) {
            if ((mask & (1 << i)) != 0) return i;
        }
        return 0;
    }

    private static int langCodeToIdx(String code) {
        for (int i = 0; i < Prefs.LANG_COUNT; i++) {
            if (Prefs.LANG_CODES[i].equalsIgnoreCase(code)) return i;
        }
        return -1;
    }

    private static void putPairs(Map<String, String> target, String... kv) {
        for (int i = 0; i + 1 < kv.length; i += 2) {
            target.put(kv[i], kv[i + 1]);
        }
    }

    private void initContractionsAndWhitelists() {
        // 1. Strictly UNAMBIGUOUS missing-apostrophe forms (active even when Auto-Correct is OFF if Auto-Contractions is ON)
        // Never include real words like "lune" (la lune), "dune" (une dune), "quelle", "well", "were", "ill", "its", "shed"!
        putPairs(frContractions,
            "cest", "c'est", "jai", "j'ai", "nest", "n'est", "quil", "qu'il",
            "quils", "qu'ils", "quon", "qu'on", "sil", "s'il", "sils", "s'ils",
            "dun", "d'un", "aujourdhui", "aujourd'hui", "peutetre", "peut-être",
            "rendezvous", "rendez-vous", "quelquun", "quelqu'un", "jetais", "j'étais",
            "cetait", "c'était", "netait", "n'était", "javais", "j'avais",
            "navais", "n'avais", "daccord", "d'accord", "dailleurs", "d'ailleurs",
            "dabord", "d'abord", "dapres", "d'après", "jusqua", "jusqu'à",
            "jaimerais", "j'aimerais", "jespere", "j'espère"
        );

        putPairs(enContractions,
            "dont", "don't", "cant", "can't", "didnt", "didn't", "doesnt", "doesn't",
            "isnt", "isn't", "wasnt", "wasn't", "arent", "aren't", "werent", "weren't",
            "hasnt", "hasn't", "havent", "haven't", "hadnt", "hadn't",
            "wouldnt", "wouldn't", "couldnt", "couldn't", "shouldnt", "shouldn't",
            "mustnt", "mustn't", "thats", "that's", "whats", "what's",
            "heres", "here's", "theres", "there's", "wheres", "where's",
            "whos", "who's", "hows", "how's", "whens", "when's", "whys", "why's",
            "youre", "you're", "theyre", "they're", "youve", "you've",
            "theyve", "they've", "weve", "we've", "couldve", "could've",
            "wouldve", "would've", "shouldve", "should've", "youll", "you'll",
            "theyll", "they'll", "youd", "you'd", "theyd", "they'd",
            "itll", "it'll", "thatll", "that'll", "ive", "I've", "im", "I'm",
            "yall", "y'all", "aint", "ain't", "maam", "ma'am", "oclock", "o'clock"
        );

        // 2. Full Priority Whitelists (active when Force Auto-Correct is ON — deterministic O(1) resolution!)
        frWhitelist.putAll(frContractions);
        putPairs(frWhitelist,
            // Ligatures (œ) & diacritics
            "coeur", "cœur", "coeurs", "cœurs", "soeur", "sœur", "soeurs", "sœurs",
            "oeuvre", "œuvre", "oeuvres", "œuvres", "oeil", "œil", "oeuf", "œuf",
            "oeufs", "œufs", "boeuf", "bœuf", "voeu", "vœu", "voeux", "vœux",
            "noeud", "nœud", "noeuds", "nœuds", "manoeuvre", "manœuvre",
            // Fused everyday French expressions
            "parceque", "parce que", "cava", "ça va", "cestpas", "c'est pas",
            "jaipas", "j'ai pas", "jenai", "j'en ai", "jesuis", "je suis",
            "jevais", "je vais", "jeveux", "je veux", "jepeux", "je peux",
            "ilest", "il est", "elleest", "elle est", "onest", "on est",
            "toutle", "tout le", "unpeu", "un peu", "silteplait", "s'il te plaît",
            "silvousplait", "s'il vous plaît", "aplus", "à plus", "abientot", "à bientôt",
            // High-frequency French typos (including 2-letter physical neighbor slips like cq/cs/xa -> ça)
            "ca", "ça", "cq", "ça", "cs", "ça", "xa", "ça",
            "dou", "d'où", "d'ou", "d'où", "jusqu'ou", "jusqu'où",
            "palce", "place", "plcae", "place",
            "bonjout", "bonjour", "bonjur", "bonjour", "mreci", "merci", "mercii", "merci",
            "bientot", "bientôt", "plutot", "plutôt", "deja", "déjà", "tres", "très",
            "apres", "après", "probleme", "problème", "problemes", "problèmes",
            "telephone", "téléphone", "developpement", "développement",
            "toujour", "toujours", "toujorus", "toujours", "jamasi", "jamais",
            "maintenat", "maintenant", "maintenent", "maintenant",
            "vraimnet", "vraiment", "vriament", "vraiment"
        );

        enWhitelist.putAll(enContractions);
        putPairs(enWhitelist,
            // Context-heavy contractions & fused everyday phrases
            "wont", "won't", "lets", "let's", "hed", "he'd",
            "idont", "I don't", "icant", "I can't", "iwont", "I won't",
            "ididnt", "I didn't", "imnot", "I'm not", "ihave", "I have",
            "ithink", "I think", "iknow", "I know", "ineed", "I need",
            "iwant", "I want", "iwill", "I will", "iam", "I am",
            "iwas", "I was", "ivebeen", "I've been", "illbe", "I'll be",
            "alot", "a lot", "alittle", "a little", "thankyou", "thank you",
            "thanksfor", "thanks for", "ofcourse", "of course", "atleast", "at least",
            "aswell", "as well", "rightnow", "right now", "eachother", "each other",
            "noone", "no one", "incase", "in case", "infact", "in fact",
            "goodmorning", "good morning", "goodnight", "good night", "seeyou", "see you",
            "thisis", "this is", "thatis", "that is", "thereis", "there is",
            "whatis", "what is", "itwas", "it was", "isnot", "is not",
            "arenot", "are not", "goingto", "going to", "wantto", "want to",
            "needto", "need to", "haveto", "have to", "usedto", "used to",
            "tryingto", "trying to", "ableto", "able to", "letme", "let me",
            "tothe", "to the", "inthe", "in the", "onthe", "on the",
            "forthe", "for the", "ofthe", "of the", "atthe", "at the",
            "andthe", "and the", "fromthe", "from the", "withthe", "with the",
            // High-frequency 2-thumb rollover transpositions & neighbor fat-fingers
            "teh", "the", "hte", "the", "thw", "the", "tge", "the", "thr", "the",
            "adn", "and", "nad", "and", "amd", "and", "ans", "and",
            "taht", "that", "thta", "that", "thst", "that",
            "wiht", "with", "wtih", "with", "woth", "with", "wirh", "with",
            "waht", "what", "hwat", "what", "whst", "what",
            "jsut", "just", "jusr", "just", "juat", "just",
            "ahve", "have", "hvae", "have", "hsve", "have",
            "konw", "know", "knwo", "know", "knoe", "know",
            "abotu", "about", "baout", "about", "abiut", "about",
            "fomr", "from", "frim", "from",
            "tihs", "this", "thsi", "this", "thia", "this",
            "yoru", "your", "yuor", "your", "yoir", "your",
            "yuo", "you", "ypu", "you", "yoi", "you",
            "cna", "can", "csn", "can", "nto", "not", "npt", "not",
            "fro", "for", "fpr", "for", "aer", "are", "sre", "are",
            "btu", "but", "godo", "good", "giid", "good",
            "liek", "like", "lile", "like", "tiem", "time",
            "soem", "some", "sime", "some", "amke", "make", "mkae", "make",
            "wokr", "work", "wirk", "work", "bakc", "back", "bsck", "back",
            "wehn", "when", "whrn", "when", "tehy", "they", "thry", "they", "thwy", "they",
            "iwll", "will", "wlil", "will", "mroe", "more",
            "laso", "also", "slso", "also", "onyl", "only", "inly", "only",
            "veyr", "very", "vwry", "very", "mcuh", "much",
            "nede", "need", "watn", "want", "wsnt", "want",
            "ehre", "here", "hwre", "here", "tehre", "there", "thrre", "there", "theer", "there",
            "wehre", "where", "whwre", "where", "shoudl", "should", "shuold", "should",
            "woudl", "would", "wuold", "would", "coudl", "could", "cuold", "could",
            "thign", "thing", "hting", "thing", "thigns", "things",
            "oen", "one", "otehr", "other", "toher", "other",
            "peopel", "people", "poeple", "people", "peolpe", "people",
            "thnik", "think", "htink", "think", "tihnk", "think",
            "stnad", "stand", "frist", "first", "fisrt", "first",
            "workign", "working", "goign", "going", "doign", "doing", "makign", "making",
            // Classic orthographic, ie/ei, double-letter & multi-edit misspellings
            "autocrrect", "autocorrect", "autocorect", "autocorrect",
            "autocrret", "autocorrect", "auotcorrect", "autocorrect", "autocorret", "autocorrect",
            "dictionry", "dictionary", "dictonary", "dictionary", "dictionay", "dictionary",
            "keybaord", "keyboard", "keybord", "keyboard", "keboard", "keyboard", "keyvoard", "keyboard",
            "touchapd", "touchpad", "toucpad", "touchpad",
            "typnig", "typing", "typinf", "typing", "tpying", "typing",
            "awsome", "awesome", "awesom", "awesome",
            "wierd", "weird", "wierdly", "weirdly",
            "recieve", "receive", "recieved", "received", "recieving", "receiving",
            "beleive", "believe", "belive", "believe", "beleived", "believed",
            "acheive", "achieve", "achive", "achieve",
            "thier", "their", "thiers", "theirs",
            "freind", "friend", "freinds", "friends",
            "definately", "definitely", "definitly", "definitely",
            "definetly", "definitely", "definitley", "definitely",
            "seperate", "separate", "seperated", "separated", "seperately", "separately",
            "tommorow", "tomorrow", "tomorow", "tomorrow", "tommorrow", "tomorrow",
            "untill", "until",
            "occured", "occurred", "occuring", "occurring", "occurence", "occurrence",
            "begining", "beginning", "comming", "coming", "runing", "running",
            "stoped", "stopped", "droped", "dropped",
            "happend", "happened", "hapened", "happened",
            "becuase", "because", "beacuse", "because", "becasue", "because", "becuse", "because",
            "accomodate", "accommodate", "acommodate", "accommodate",
            "adress", "address", "adresses", "addresses",
            "alreayd", "already", "alredy", "already", "allready", "already",
            "basicly", "basically", "basicaly", "basically",
            "buisness", "business", "busines", "business",
            "calender", "calendar", "collegue", "colleague", "colleage", "colleague",
            "commited", "committed", "comitted", "committed",
            "completly", "completely", "concious", "conscious",
            "disapoint", "disappoint", "disapointed", "disappointed",
            "embarass", "embarrass", "embarassed", "embarrassed",
            "enviroment", "environment", "existance", "existence",
            "familar", "familiar", "finaly", "finally",
            "foriegn", "foreign", "fourty", "forty", "foward", "forward",
            "goverment", "government", "govornment", "government", "govrenment", "government",
            "grammer", "grammar",
            "garantee", "guarantee", "gaurantee", "guarantee", "guarentee", "guarantee",
            "immediatly", "immediately", "imediatly", "immediately",
            "independant", "independent",
            "intresting", "interesting", "intersting", "interesting",
            "knowlege", "knowledge", "liason", "liaison", "libary", "library",
            "maintenence", "maintenance", "maintainance", "maintenance",
            "mispell", "misspell", "mispelled", "misspelled",
            "neccessary", "necessary", "necesary", "necessary",
            "noticable", "noticeable", "ocassion", "occasion", "occassion", "occasion",
            "oficial", "official", "oportunity", "opportunity", "oppurtunity", "opportunity",
            "persistant", "persistent", "posession", "possession", "possesion", "possession",
            "prefered", "preferred", "priviledge", "privilege", "privelege", "privilege",
            "probaly", "probably", "proably", "probably", "probly", "probably",
            "profesional", "professional", "proffesional", "professional",
            "publically", "publicly", "realy", "really", "relly", "really",
            "recomend", "recommend", "reccomend", "recommend", "recomended", "recommended",
            "refered", "referred", "rember", "remember", "remeber", "remember", "remmeber", "remember",
            "responsability", "responsibility", "rythm", "rhythm",
            "succesful", "successful", "successfull", "successful", "sucessful", "successful",
            "suprise", "surprise", "suprised", "surprised",
            "temperture", "temperature", "therefor", "therefore",
            "tounge", "tongue", "truely", "truly",
            "unfortunatly", "unfortunately", "unforunately", "unfortunately",
            "unneccessary", "unnecessary", "usefull", "useful", "usualy", "usually",
            "wich", "which", "whcih", "which", "writting", "writing",
            "beutiful", "beautiful", "beautifull", "beautiful", "beutifull", "beautiful",
            "improtant", "important", "importnat", "important",
            "diffrent", "different", "diferent", "different",
            "palce", "place", "plcae", "place",
            "mesage", "message", "mesages", "messages", "awsomeness", "awesomeness"
        );
    }

    public boolean isReady() { return ready; }
    public int getLearnedCount() { return learnedCount; }
    public int getLearnedBigramCount() { return learnedBigramCount; }
    public int getIndexedWordCount() { return snapshot.totalLexiconCount; }
    private volatile long templatesReady, modelsReady;
    private final long loadingStarted=System.nanoTime();
    public String dictionaryTimings() {
        CompactWords w=snapshot.byLower.compact;
        if(w==null)return " Java";
        return " cached="+w.cached+" models_ms="+(modelsReady-loadingStarted)/1000000+" alloc_ms="+(w.allocated-w.opened)/1000000+" index_ms="+(w.indexed-w.allocated)/1000000+
                " reading_ms="+(w.ready-w.indexed)/1000000+" paths_ms="+(templatesReady-w.ready)/1000000;
    }
    public int getCoreIndexedWordCount() { return snapshot.allWords.size(); }
    public int getContextualTransitionCount() { return contextLm.getTransitionCount(); }

    private static ContextualLanguageModel.WordLookup makeLookup(final DictSnapshot snap) {
        return new ContextualLanguageModel.WordLookup() {
            @Override
            public boolean hasWordInLang(String lower, int langIdx) {
                if (langIdx < 0 || langIdx >= 6) return false;
                int bit = (1 << langIdx);
                WordEntry e = snap.byLower.get(lower);
                if (e != null && (e.langMask & bit) != 0) return true;
                return (snap.tier2.getLangMask(lower) & bit) != 0;
            }

            @Override
            public int getFreqInLang(String lower, int langIdx) {
                if (langIdx < 0 || langIdx >= 6) return 0;
                int bit = (1 << langIdx);
                WordEntry e = snap.byLower.get(lower);
                if (e != null && (e.langMask & bit) != 0) return e.freqIn(langIdx);
                return ((snap.tier2.getLangMask(lower) & bit) != 0) ? 55 : 0;
            }
        };
    }

    public void setEnabledLanguages(Context ctx, int newMask) {
        final int cleanMask = (newMask & Prefs.LANG_ALL_MASK) == 0 ? Prefs.LANG_FR : (newMask & Prefs.LANG_ALL_MASK);
        this.desiredLangsMask = cleanMask;
        if (cleanMask == this.snapshot.langMask && ready) return;
        final Context appCtx = ctx.getApplicationContext();
        Thread t = new Thread(() -> {
            reloadDictionariesInternal(appCtx);
            P26InputMethodService.notifyUiPrefsChanged(appCtx);
        }, "p26-lang-reloader");
        t.setDaemon(true);
        t.start();
    }

    public void setLayout(int layoutId) {
        if (layoutId == this.desiredLayoutId && layoutId == this.snapshot.layoutId) return;
        this.desiredLayoutId = layoutId;
        Thread t = new Thread(() -> rebuildLayoutSnapshot(layoutId), "p26-layout-rebuilder");
        t.setDaemon(true);
        t.start();
    }

    private void rebuildLayoutSnapshot(int layoutId) {
        synchronized (reloadLock) {
            if (layoutId != desiredLayoutId) return;
            // Do not score a mixture of new templates and the previous layout's index.
            rebuildingTemplates = true;
            glideGeneration.incrementAndGet();
            try {
                updateLayoutTemplates(layoutId);
            } finally {
                rebuildingTemplates = false;
            }
        }
    }

    private void updateLayoutTemplates(int layoutId) {
        DictSnapshot cur = this.snapshot;
        float[] cx = new float[26];
        float[] cy = new float[26];
        computeKeyCenters(layoutId, cx, cy);
        float[] distances=keyDistances(cx,cy);
        if(cur.byLower.compact!=null) {
            reloadDictionariesInternal(appContext);
            return;
        }
        for (WordEntry e : cur.allWords) {
            computeArc(e,distances);
        }
        synchronized (personalLock) {
            for (WordEntry pe : personalEntries.values()) {
                computeArc(pe,distances);
            }
        }
        this.snapshot = new DictSnapshot(cur.langMask, layoutId, cx, cy,
                cur.allWords, cur.byFirstLetter, cur.byLower, cur.bestByAscii,
                cur.tier2, cur.totalLexiconCount, cur.languageModels);
    }

    public void setActiveScriptMode(int scriptMode) {
        this.activeScriptMode = scriptMode;
    }

    public int getActiveScriptMode() {
        return this.activeScriptMode;
    }

    private static int parsePositiveIntFast(String s, int start, int end) {
        int val = 0;
        boolean any = false;
        for (int i = start; i < end; i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                val = val * 10 + (c - '0');
                any = true;
            }
        }
        return any ? val : 50;
    }

    private static boolean isPureLowerAsciiToken(String line, int end) {
        if (end <= 0) return false;
        for (int i = 0; i < end; i++) {
            char c = line.charAt(i);
            if (!((c >= 'a' && c <= 'z') || c == '\'' || c == '-')) {
                return false;
            }
        }
        return true;
    }

    private static final class CoreWords {
        final WordEntry[] entries;
        final byte[] overlaps;
        CoreWords(java.nio.ByteBuffer binary,int lang,float[] distances) {
            if(binary.getInt()!=0x57443733) throw new IllegalArgumentException();
            int count=binary.getInt();
            if(count<=0 || count>(lang<6 ? 36000 : 22000))throw new IllegalArgumentException();
            entries=new WordEntry[count];
            overlaps=new byte[count];
            byte[] data=new byte[binary.remaining()];
            binary.get(data);
            int pos=0;
            for(int i=0;i<count;i++) {
                int freq=data[pos++]&255, flags=data[pos++]&255, len=data[pos++]&255;
                String display=new String(data,pos,len&127,StandardCharsets.UTF_8);
                pos+=len&127;
                String lower=display;
                if((flags&128)!=0) {
                    int n=data[pos++]&255;
                    lower=new String(data,pos,n,StandardCharsets.UTF_8);
                    pos+=n;
                }
                String ascii=lower;
                if((len&128)!=0) {
                    int n=data[pos++]&255;
                    ascii=new String(data,pos,n,StandardCharsets.US_ASCII);
                    pos+=n;
                }
                entries[i]=new WordEntry(display,lower,ascii,collapse(ascii),freq,lang,false,(flags&64)!=0);
                computeArc(entries[i],distances);
                // Prime the two indexes on the worker that just decoded the word.
                lower.hashCode();
                if(lang<6 && ascii!=lower)ascii.hashCode();
                overlaps[i]=(byte)(flags&63);
            }
        }
        static CoreWords read(Context ctx,int lang,float[] distances) {
            try {
                return new CoreWords(ModelData.open(ctx,"words_"+Prefs.LANG_CODES[lang]+".idx"),lang,distances);
            } catch(Exception e) {return null;}
        }
    }

    private void publishSuggestions(Context ctx,int mask,int layoutId,float[] cx,float[] cy,
                                    ContextualLanguageModel[] models) {
        DictSnapshot empty=snapshot;
        snapshot=new DictSnapshot(mask,layoutId,cx,cy,empty.allWords,empty.byFirstLetter,
                empty.byLower,empty.bestByAscii,Tier2Lexicon.EMPTY,0,models);
        suggestionsReady=true;
        P26InputMethodService.notifyUiPrefsChanged(ctx);
    }

    /** Builds a brand-new Two-Tier DictSnapshot off-lock and publishes it atomically (never blocks UI predictions!). */
    @SuppressWarnings("unchecked")
    private void reloadDictionariesInternal(Context ctx) {
        synchronized (reloadLock) {
            int layoutId = desiredLayoutId;
            int mask = desiredLangsMask;
            float[] cx = new float[26];
            float[] cy = new float[26];
            computeKeyCenters(layoutId, cx, cy);

            ContextualLanguageModel[] models = new ContextualLanguageModel[Prefs.LANG_COUNT];
            int missing=0;
            for(int i=0;i<models.length;i++)if((mask&(1<<i))!=0) {
                models[i]=snapshot.languageModels[i];
                if(models[i]==null)missing++;
            }
            // On a cold start, make the current script's primary language
            // usable while the remaining language models load. On a settings
            // change keep the previous complete snapshot until its replacement
            // is ready. A published array must never be mutated by a worker.
            boolean cold=!suggestionsReady && snapshot.allWords.isEmpty();
            int script=activeScriptMode;
            int preferred=script==CjkEngine.SCRIPT_ZH?6:script==CjkEngine.SCRIPT_KO?7:
                    script==CjkEngine.SCRIPT_JA?8:lastDetectedLangIdx;
            int first=(mask&(1<<preferred))!=0?preferred:firstEnabledLangIdx(mask);
            float[] distances=keyDistances(cx,cy);
            // The public WD73 index needs the layout and mask only. Let it
            // overlap the secondary models once the first list is available.
            FutureTask<CompactWords> primaryTask=useNative?new FutureTask<>(()->{
                try { return new CompactWords(ctx,mask,distances,WordEntry.BONUSES); }
                catch(java.io.IOException | UnsatisfiedLinkError unavailable) { return null; }
            }):null;
            boolean overlapIndex=cold && missing>=4 && primaryTask!=null;
            ExecutorService readers=missing>1?Executors.newFixedThreadPool(Math.min(missing,5)):null;
            Future<ContextualLanguageModel>[] jobs=(Future<ContextualLanguageModel>[])new Future<?>[models.length];
            try {
                for(int k=0;k<models.length;k++) {
                    int i=(first+k)%models.length;
                    if((mask&(1<<i))==0 || models[i]!=null)continue;
                    String asset="lm_"+Prefs.LANG_CODES[i]+".bin";
                    if(readers==null)models[i]=ContextualLanguageModel.load(ctx,asset);
                    else {
                        WindowModel.Tables prepared=cold && i==first
                                ?new WindowModel.Tables(ctx,Prefs.LANG_CODES[i],readers):null;
                        jobs[i]=readers.submit(()->ContextualLanguageModel.load(ctx,asset,prepared));
                    }
                }
                if(cold) {
                    loadBuiltInBigrams(ctx);
                    contextLm=ContextualLanguageModel.load(ctx);
                    if(jobs[first]!=null) {
                        models[first]=jobs[first].get();
                        jobs[first]=null;
                    }
                    if(missing>1 && mask==desiredLangsMask && models[first].supplement!=null) {
                        ContextualLanguageModel[] primary=new ContextualLanguageModel[models.length];
                        primary[first]=models[first];
                        publishSuggestions(ctx,1<<first,layoutId,cx,cy,primary);
                    }
                    if(overlapIndex)new Thread(primaryTask,"P26-primary-index").start();
                }
                for(int i=0;i<models.length;i++)if(jobs[i]!=null)models[i]=jobs[i].get();
            } catch(InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            } catch(java.util.concurrent.ExecutionException failure) {
                throw new IllegalStateException("Language model unavailable",failure.getCause());
            } finally {
                if(readers!=null)readers.shutdown();
            }
            if(cold) {
                modelsReady=System.nanoTime();
                publishSuggestions(ctx,mask,layoutId,cx,cy,models);
            }
            onUserUnlocked(ctx);
            int popCount = Integer.bitCount(mask);
            int latinPop = Integer.bitCount(mask & Prefs.LANG_LATIN_MASK);
            // The extended lexicon and the primary word lists are independent.
            // Join both reads before publishing any complete snapshot.
            FutureTask<Tier2Lexicon> extended=new FutureTask<>(()->Tier2Lexicon.open(ctx,mask,latinPop));
            if(useNative && latinPop>0)new Thread(extended,"P26-lexicon").start();
            else extended.run();
            CompactWords primary=null;
            Tier2Lexicon tier2;
            try {
                if(primaryTask!=null) {
                    if(!overlapIndex)primaryTask.run();
                    primary=primaryTask.get();
                }
                tier2=extended.get();
            } catch(InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            } catch(java.util.concurrent.ExecutionException failure) {
                throw new IllegalStateException("Extended dictionary unavailable",failure.getCause());
            }
            if(primary!=null && (latinPop==0 || tier2.tail!=null)) {
                CompactWords index=primary;
                DictSnapshot full=new DictSnapshot(mask,layoutId,cx,cy,index.all,index.buckets,
                        new WordMap(index,false),new WordMap(index,true),tier2,
                        index.count+Math.max(0,tier2.size-index.limits[27]),models);
                synchronized(personalLock) {
                    for(WordEntry pe:personalEntries.values())computeArc(pe,distances);
                }
                if((mask&(1<<lastDetectedLangIdx))==0)lastDetectedLangIdx=firstEnabledLangIdx(mask);
                templatesReady=System.nanoTime();
                snapshot=full;
                return;
            }
            int estCap = 36000*latinPop+22000*(popCount-latinPop);
            List<WordEntry> words = new ArrayList<>(estCap);
            List<WordEntry>[] buckets = new List[26];
            for (int i = 0; i < 26; i++) buckets[i] = new ArrayList<>(estCap / 20);
            WordMap map = new WordMap(estCap,false);
            WordMap bestByAscii = new WordMap(36000*latinPop,true);
            Map<String, WordEntry> dedupPairs = new HashMap<>();


            int overlap=0;
            boolean packed=true;
            // Decode in parallel, merge in fixed language/rank order to preserve score ties.
            Future<CoreWords>[] loaders=(Future<CoreWords>[])new Future<?>[Prefs.LANG_COUNT];
            if(popCount>=2) {
                ExecutorService pool=Executors.newFixedThreadPool(Math.min(popCount,3));
                try {
                    for(int i=0;i<loaders.length;i++) if((mask&(1<<i))!=0) {
                        final int index=i;
                        loaders[i]=pool.submit(()->CoreWords.read(ctx,index,distances));
                    }
                } finally {pool.shutdown();}
            }
            for (int langIdx = 0; langIdx < Prefs.LANG_COUNT; langIdx++) {
                if ((mask & (1 << langIdx)) == 0) continue;
                boolean isLatinLang = (langIdx < 6);
                int langRank = 0;
                CoreWords core=null;
                if(!isLatinLang || tier2.tail!=null) {
                    try {
                        core=loaders[langIdx]==null?CoreWords.read(ctx,langIdx,distances):loaders[langIdx].get();
                    } catch(InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        return;
                    } catch(java.util.concurrent.ExecutionException ex) {
                        throw new IllegalStateException(ex.getCause());
                    }
                }
                loaders[langIdx]=null;
                if(core!=null) {
                    for(int i=0;i<core.entries.length;i++) {
                        WordEntry entry=core.entries[i];
                        String lower=entry.lower,ascii=entry.ascii;
                        int slot=map.index(lower);
                        WordEntry other=map.slots[slot];
                        WordEntry prior=other;
                        if(!isLatinLang) {
                            if(other!=null && !other.ascii.equals(ascii)) {
                                // Only polyphonic forms need a secondary lookup.
                                dedupPairs.putIfAbsent(lower+"\0"+other.ascii,other);
                                prior=dedupPairs.putIfAbsent(lower+"\0"+ascii,entry);
                            }
                        }
                        if(prior!=null) {
                            if(!prior.swipe && entry.swipe)prior.arcLen=entry.arcLen;
                            prior.mergeBaseLang(entry.display,entry.freq,langIdx,entry.swipe);
                            continue;
                        }
                        if((core.overlaps[i]&mask)!=0)overlap++;
                        words.add(entry);
                        if(other==null || entry.freq>other.freq)map.slots[slot]=entry;
                        if(isLatinLang) {
                            int pos=bestByAscii.index(ascii);
                            WordEntry best=bestByAscii.slots[pos];
                            if(best==null || entry.freq>best.freq) bestByAscii.slots[pos]=entry;
                        }
                        buckets[ascii.charAt(0)-'a'].add(entry);
                    }
                    continue;
                }
                packed=false;
                String assetName = "dict_" + Prefs.LANG_CODES[langIdx] + ".tsv";
                try (InputStream is = ctx.getAssets().open(assetName);
                     BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if(isLatinLang && langRank>=TIER1_LIMIT_PER_LANG && tier2.tail!=null) break;
                        int tab1 = line.indexOf('\t');
                        if (tab1 <= 0) continue;
                        int len = line.length();
                        int tab2 = line.indexOf('\t', tab1 + 1);
                        int freq = parsePositiveIntFast(line, tab1 + 1, (tab2 > tab1) ? tab2 : len);

                        if (isLatinLang && langRank >= TIER1_LIMIT_PER_LANG && tab2 < 0) {
                            if (isPureLowerAsciiToken(line, tab1)) {
                                tier2.putHash(Tier2Lexicon.hash64(line, 0, tab1), (short) (1 << langIdx));
                            } else {
                                tier2.addRichWord(line.substring(0, tab1).trim(), freq, langIdx);
                            }
                            langRank++;
                            continue;
                        }

                        String w = line.substring(0, tab1).trim();
                        String explicitKey = (tab2 > tab1) ? line.substring(tab2 + 1).trim() : null;
                        boolean needsSwipe = !isLatinLang || (langRank < SWIPE_LIMIT_PER_LANG);
                        addBaseWord(w, explicitKey, freq, langIdx, needsSwipe,
                                words, buckets, map, bestByAscii, dedupPairs);
                        langRank++;
                    }
                } catch (Exception ignored) {
                }
            }

            if(!packed)overlap=0;
            if(!packed) for (int i = 0, sz = words.size(); i < sz; i++) {
                WordEntry e = words.get(i);
                computeArc(e,distances);
                if (tier2.size > 0 && tier2.getRawMask(e.lower) != 0) {
                    overlap++;
                }
            }
            synchronized (personalLock) {
                for (WordEntry pe : personalEntries.values()) {
                    computeArc(pe,distances);
                }
            }

            if ((mask & (1 << lastDetectedLangIdx)) == 0) {
                lastDetectedLangIdx = firstEnabledLangIdx(mask);
            }
            int totalUnique = words.size() + Math.max(0, tier2.size - overlap);
            this.snapshot = new DictSnapshot(mask, layoutId, cx, cy,
                    words, buckets, map, bestByAscii, tier2, totalUnique, models);
        }
    }

    private static void computeKeyCenters(int layoutId, float[] outCx, float[] outCy) {
        PassportLayout.KeySpec[] specs = PassportLayout.buildKeys(layoutId);
        for (PassportLayout.KeySpec k : specs) {
            if (k.letter >= 'a' && k.letter <= 'z') {
                int idx = k.letter - 'a';
                outCx[idx] = k.cx;
                outCy[idx] = k.cy;
            }
        }
    }

    private static void computeArc(WordEntry e, float[] distances) {
        if (!e.swipe) return;
        float arc=0;
        for(int i=1;i<e.collapsed.length();i++) {
            int a=e.collapsed.charAt(i-1)-'a',b=e.collapsed.charAt(i)-'a';
            arc+=distances[a*26+b];
        }
        e.arcLen=arc;
    }

    private static float[] keyDistances(float[] cx,float[] cy) {
        float[] result=new float[676];
        for(int a=0;a<26;a++)for(int b=0;b<26;b++)
            result[a*26+b]=(float)Math.hypot(cx[a]-cx[b],cy[a]-cy[b]);
        return result;
    }

    static String collapse(String s) {
        for(int i=1;i<s.length();i++) if(s.charAt(i)==s.charAt(i-1)) {
            StringBuilder t=new StringBuilder(s.substring(0,i));
            for(int k=i+1;k<s.length();k++)if(s.charAt(k)!=s.charAt(k-1)) t.append(s.charAt(k));
            return t.toString();
        }
        return s;
    }

    private static WordEntry buildEntry(String display, int freq, int langIdx, boolean isPersonal) {
        return buildEntry(display, null, freq, langIdx, isPersonal, true);
    }

    private static WordEntry buildEntry(String display, String explicitKey, int freq,
                                        int langIdx, boolean isPersonal) {
        return buildEntry(display, explicitKey, freq, langIdx, isPersonal, true);
    }

    private static WordEntry buildEntry(String display, String explicitKey, int freq,
                                        int langIdx, boolean isPersonal, boolean needsSwipe) {
        if (display == null || display.isEmpty()) return null;
        String lower = display.toLowerCase(Locale.ROOT);
        String ascii;
        if (explicitKey != null && !explicitKey.isEmpty()) {
            ascii = PassportLayout.stripToAsciiLetters(explicitKey);
        } else if (CjkEngine.containsHangul(display)) {
            ascii = CjkEngine.hangulTo2Bulsik(display);
        } else {
            ascii = PassportLayout.stripToAsciiLetters(lower);
        }
        if (ascii.isEmpty()) {
            if (isPersonal && CjkEngine.containsCjkOrHangul(display)) {
                return new WordEntry(display, lower, "", "", freq, langIdx, true, true);
            }
            return null;
        }
        if (ascii.length() > 24) return null;

        StringBuilder col = new StringBuilder(ascii.length());
        char prev = 0;
        for (int i = 0; i < ascii.length(); i++) {
            char c = ascii.charAt(i);
            if (c != prev) { col.append(c); prev = c; }
        }
        return new WordEntry(display, lower, ascii, col.toString(), freq, langIdx, isPersonal, needsSwipe);
    }

    private static void addBaseWord(String display, String explicitKey, int freq, int langIdx,
                                    boolean needsSwipe, List<WordEntry> words, List<WordEntry>[] buckets,
                                    WordMap map, WordMap bestByAscii,
                                    Map<String, WordEntry> dedupPairs) {
        if (display.isEmpty()) return;
        String lower = display.toLowerCase(Locale.ROOT);
        String dedupKey = (explicitKey == null || explicitKey.isEmpty())
                ? lower
                : (lower + "\0" + explicitKey.toLowerCase(Locale.ROOT));
        WordEntry existing = dedupPairs.get(dedupKey);
        if (existing != null) {
            existing.mergeBaseLang(display, freq, langIdx, needsSwipe);
            return;
        }
        WordEntry entry = buildEntry(display, explicitKey, freq, langIdx, false, needsSwipe);
        if (entry == null || entry.collapsed.isEmpty()) return;
        words.add(entry);
        dedupPairs.put(dedupKey, entry);
        WordEntry prevByLower = map.get(lower);
        if (prevByLower == null || freq > prevByLower.freq) {
            map.put(lower, entry);
        }
        if (langIdx < 6 && !entry.ascii.isEmpty()) {
            WordEntry prevByAscii = bestByAscii.get(entry.ascii);
            if (prevByAscii == null || freq > prevByAscii.freq) {
                bestByAscii.put(entry.ascii, entry);
            }
        }
        int first = entry.collapsed.charAt(0) - 'a';
        if (first >= 0 && first < 26) {
            buckets[first].add(entry);
        }
    }

    private void loadBuiltInBigrams(Context ctx) {
        try (InputStream is = ctx.getAssets().open("bigrams_multilang.tsv");
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String[] parts = line.split("\t");
                if (parts.length < 3) continue;
                int lIdx = langCodeToIdx(parts[0].trim());
                if (lIdx < 0) continue;
                String key = normalizeContextKey(parts[1]);
                String[] vals = parts[2].trim().split(",");
                if (!key.isEmpty() && vals.length > 0) {
                    seedNgrams[lIdx].put(key, vals);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void loadUserDictionaryLocked(File dir) {
        personalEntries.clear(); personalGlide=null;
        File f = new File(dir, USER_DICT_FILE);
        if (!f.exists()) {
            learnedCount = 0;
            return;
        }
        DictSnapshot snap = this.snapshot;
        float[] distances=keyDistances(snap.keyCx,snap.keyCy);
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                int tab = trimmed.indexOf('\t');
                String w = (tab > 0) ? trimmed.substring(0, tab).trim() : trimmed;
                String key = (tab > 0) ? trimmed.substring(tab + 1).trim() : null;
                WordEntry pe = buildEntry(w, key, 224, -1, true);
                if (pe != null) {
                    computeArc(pe,distances);
                    personalEntries.put(pe.lower, pe); personalGlide=null;
                }
            }
        } catch (Exception ignored) {
        }
        learnedCount = personalEntries.size();
    }

    private void loadUserBigramsLocked(File dir) {
        userNgrams.clear();
        recentTurns.clear();
        turnClock=0;
        transitionsSinceDecay=0;
        File f = new File(dir, USER_BIGRAMS_FILE);
        if (!f.exists()) {
            learnedBigramCount = 0;
            return;
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String[] parts = line.split("\t");
                if (parts.length==2 && parts[0].equals("#age")) {
                    transitionsSinceDecay=Integer.parseInt(parts[1])&1023;
                    continue;
                }
                if (parts.length < 3) continue;
                String key = normalizeContextKey(parts[0]);
                String next = parts[1].trim();
                int cnt = Integer.parseInt(parts[2].trim());
                if (!key.isEmpty() && !next.isEmpty() && cnt > 0) {
                    Map<String, Integer> m = userNgrams.computeIfAbsent(key, k -> new HashMap<>());
                    m.put(next, m.getOrDefault(next, 0) + cnt);
                }
            }
        } catch (Exception ignored) {
        }
        enforceUserNgramCapLocked();
        learnedBigramCount = countDistinctUserNgramPairsLocked();
    }

    private int countDistinctUserNgramPairsLocked() {
        int total = 0;
        for (Map<String, Integer> m : userNgrams.values()) {
            total += m.size();
        }
        return total;
    }

    private void ageTransitionsLocked() {
        for(Map<String,Integer> row:userNgrams.values()) {
            row.replaceAll((word,n)->n/2);
            row.values().removeIf(n->n==0);
        }
        userNgrams.values().removeIf(Map::isEmpty);
    }

    private void enforceUserNgramCapLocked() {
        int total = countDistinctUserNgramPairsLocked();
        if (total <= MAX_USER_NGRAM_PAIRS) return;
        Iterator<Map.Entry<String, Map<String, Integer>>> cit = userNgrams.entrySet().iterator();
        while (cit.hasNext() && total > MAX_USER_NGRAM_PAIRS) {
            Map<String, Integer> m = cit.next().getValue();
            Iterator<Map.Entry<String, Integer>> fit = m.entrySet().iterator();
            while (fit.hasNext() && total > MAX_USER_NGRAM_PAIRS) {
                if (fit.next().getValue() <= 1) {
                    fit.remove();
                    total--;
                }
            }
            if (m.isEmpty()) cit.remove();
        }
        while(total>MAX_USER_NGRAM_PAIRS) {
            ageTransitionsLocked();
            total=countDistinctUserNgramPairsLocked();
        }
    }

    private void schedulePersistPersonalData(final Context ctx, final boolean writeWords, final boolean writeBigrams) {
        if (ctx == null || !Prefs.isUserUnlocked(ctx)) return;
        final File dir = resolvePrivateLearningDir(ctx);
        if (dir == null) return;

        final List<String> wordsSnapshot;
        final List<String> bigramsSnapshot;
        synchronized (personalLock) {
            if (writeWords) {
                wordsSnapshot = new ArrayList<>(personalEntries.size());
                for (WordEntry pe : personalEntries.values()) {
                    if (CjkEngine.containsCjkOrHangul(pe.display) && !pe.ascii.isEmpty() && !CjkEngine.containsHangul(pe.display)) {
                        wordsSnapshot.add(pe.display + "\t" + pe.ascii);
                    } else {
                        wordsSnapshot.add(pe.display);
                    }
                }
                wordsSnapshot.sort(String::compareToIgnoreCase);
            } else {
                wordsSnapshot = null;
            }
            if (writeBigrams) {
                bigramsSnapshot = new ArrayList<>();
                if(!userNgrams.isEmpty())bigramsSnapshot.add("#age\t"+transitionsSinceDecay);
                List<String> keys = new ArrayList<>(userNgrams.keySet());
                Collections.sort(keys);
                for (String k : keys) {
                    Map<String, Integer> m = userNgrams.get(k);
                    if (m == null || m.isEmpty()) continue;
                    for (Map.Entry<String, Integer> e : m.entrySet()) {
                        if (e.getValue() > 0) {
                            bigramsSnapshot.add(k + "\t" + e.getKey() + "\t" + e.getValue());
                        }
                    }
                }
            } else {
                bigramsSnapshot = null;
            }
        }

        ioExecutor.execute(() -> {
            if (wordsSnapshot != null) {
                writeLinesAtomically(new File(dir, USER_DICT_FILE), wordsSnapshot);
            }
            if (bigramsSnapshot != null) {
                writeLinesAtomically(new File(dir, USER_BIGRAMS_FILE), bigramsSnapshot);
            }
        });
    }

    private static void writeLinesAtomically(File target, List<String> lines) {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp, false)) {
            StringBuilder chunk = new StringBuilder(4096);
            for (int i = 0; i < lines.size(); i++) {
                chunk.append(lines.get(i)).append('\n');
                if (chunk.length() >= 3500) {
                    fos.write(chunk.toString().getBytes(StandardCharsets.UTF_8));
                    chunk.setLength(0);
                }
            }
            if (chunk.length() > 0) {
                fos.write(chunk.toString().getBytes(StandardCharsets.UTF_8));
            }
            fos.getFD().sync();
        } catch (Exception e) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(target)) {
            tmp.delete();
        }
    }

    /** Waits for any queued background persistence tasks to complete (used in deterministic tests). */
    public void flushPendingIo() {
        try {
            Future<?> f = ioExecutor.submit(() -> {});
            f.get(3, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    private static String normalizeContextKey(String s) {
        if (s == null) return "";
        String t = s.trim().replace('’', '\'');
        if ("__START__".equals(t) || "__MID__".equals(t)) return t;
        return t.toLowerCase(Locale.ROOT);
    }

    private static boolean contextContainsToken(String ctxKey, String targetLower) {
        if (ctxKey.equals(targetLower)) return true;
        return (" "+ctxKey+" ").contains(" "+targetLower+" ");
    }

    /** Manually adds a word (supporting Latin & CJK, plus optional "mot:lecture" for Hanzi/Kanji) to "Mes Mots". */
    public boolean addPersonalWord(Context ctx, String rawWord) {
        if (rawWord == null || ctx == null || !Prefs.isUserUnlocked(ctx)) return false;
        onUserUnlocked(ctx);
        String trimmed = rawWord.trim().replace('’', '\'');
        String explicitKey = null;
        int colon = trimmed.indexOf(':');
        if (colon > 0 && colon < trimmed.length() - 1) {
            explicitKey = trimmed.substring(colon + 1).trim();
            trimmed = trimmed.substring(0, colon).trim();
        }
        boolean cjk = CjkEngine.containsCjkOrHangul(trimmed);
        int minLen = cjk ? 1 : 2;
        if (trimmed.length() < minLen || trimmed.length() > 24) return false;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (!Character.isLetter(c) && c != '\'' && c != '-') return false;
        }
        WordEntry pe = buildEntry(trimmed, explicitKey, 228, -1, true);
        if (pe == null) return false;
        DictSnapshot snap = this.snapshot;
        computeArc(pe,keyDistances(snap.keyCx,snap.keyCy));

        synchronized (personalLock) {
            personalEntries.put(pe.lower, pe); personalGlide=null;
            learnedCount = personalEntries.size();
        }
        schedulePersistPersonalData(ctx, true, false);
        P26InputMethodService.notifyUiPrefsChanged(ctx);
        return true;
    }

    /**
     * Purges a word from "Mes Mots", candidate counters, AND every personal N-gram context
     * and follower both in memory and on disk (so deleted words never reappear after restart!).
     */
    public void removePersonalWord(Context ctx, String rawWord) {
        if (rawWord == null || ctx == null) return;
        onUserUnlocked(ctx);
        String lower = rawWord.trim().replace('’', '\'').toLowerCase(Locale.ROOT);
        if (lower.isEmpty()) return;

        boolean changedWords = false;
        boolean changedBigrams = false;
        synchronized (personalLock) {
            if (personalEntries.remove(lower) != null) { changedWords = true; personalGlide=null; }
            personalFreqBoosts.remove(lower);
            candidateSeenCounts.remove(lower);

            Iterator<Map.Entry<String, Map<String, Integer>>> cit = userNgrams.entrySet().iterator();
            while (cit.hasNext()) {
                Map.Entry<String, Map<String, Integer>> entry = cit.next();
                if (contextContainsToken(entry.getKey(), lower)) {
                    cit.remove();
                    changedBigrams = true;
                    continue;
                }
                Map<String, Integer> followers = entry.getValue();
                if (followers.entrySet().removeIf(fe -> fe.getKey().equalsIgnoreCase(lower))) {
                    changedBigrams = true;
                    if (followers.isEmpty()) {
                        cit.remove();
                    }
                }
            }
            learnedCount = personalEntries.size();
            learnedBigramCount = countDistinctUserNgramPairsLocked();
        }
        if (changedWords || changedBigrams) {
            schedulePersistPersonalData(ctx, changedWords, changedBigrams);
            P26InputMethodService.notifyUiPrefsChanged(ctx);
        }
    }

    // A fingerprint avoids storing an additional copy of the user's phrases.
    static String refusalKey(String left, String raw, String proposal) {
        String text = normalizeContextKey(left) + "\n" + normalizeContextKey(raw)
                + "\n" + normalizeContextKey(proposal);
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder(64);
            for (byte b : digest) {
                key.append(Character.forDigit((b & 255) >>> 4, 16)).append(Character.forDigit(b & 15, 16));
            }
            return key.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return null;
        }
    }

    boolean hasRefusals() {
        synchronized (personalLock) { return !refusals.isEmpty(); }
    }

    int refusalPenalty(String key) {
        synchronized (personalLock) { return 2 * refusals.getOrDefault(key, 0); }
    }

    void updateRefusal(Context ctx, String key, boolean rejected) {
        if (key == null || !Prefs.getLearnWords(ctx) || !Prefs.isUserUnlocked(ctx)) return;
        File dir = resolvePrivateLearningDir(ctx);
        if (dir == null) return;
        synchronized (personalLock) {
            if (!userHistoryLoaded) return;
            int previous = refusals.getOrDefault(key, 0);
            refusals.remove(key);
            if (rejected) refusals.put(key, Math.min(3, previous + 1));
            else if (previous == 0) return; // Explicit HUD acceptance restores default behaviour.
            if (refusals.size() > MAX_REFUSALS) refusals.remove(refusals.keySet().iterator().next());
            List<String> lines = new ArrayList<>(refusals.size());
            refusals.forEach((k, v) -> lines.add(k + "\t" + v));
            ioExecutor.execute(() -> writeLinesAtomically(new File(dir, REFUSALS), lines));
        }
    }

    /** Completely wipes 100% of learned personal words, counters, and N-gram phrase history. */
    public void clearAllLearning(Context ctx) {
        if (ctx == null) return;
        synchronized (personalLock) {
            personalEntries.clear(); personalGlide=null;
            personalFreqBoosts.clear();
            refusals.clear();
            motor.clear();
            candidateSeenCounts.clear();
            userNgrams.clear();
            recentTurns.clear();
            turnClock=0;
            transitionsSinceDecay=0;
            learnedCount = 0;
            learnedBigramCount = 0;
        }
        final File dir = resolvePrivateLearningDir(ctx);
        if (dir != null) {
            ioExecutor.execute(() -> {
                new File(dir, MotorProfile.FILE).delete();
                new File(dir, MotorProfile.FILE + ".tmp").delete();
                new File(dir, REFUSALS).delete();
                new File(dir, REFUSALS + ".tmp").delete();
                new File(dir, USER_DICT_FILE).delete();
                new File(dir, USER_BIGRAMS_FILE).delete();
                new File(dir, USER_DICT_FILE + ".tmp").delete();
                new File(dir, USER_BIGRAMS_FILE + ".tmp").delete();
            });
        }
        P26InputMethodService.notifyUiPrefsChanged(ctx);
    }

    public List<String> getPersonalWords() {
        List<String> list;
        synchronized (personalLock) {
            list = new ArrayList<>(personalEntries.size());
            for (WordEntry pe : personalEntries.values()) list.add(pe.display);
        }
        list.sort(String::compareToIgnoreCase);
        return list;
    }

    /** Auto-learns user-typed custom vocabulary after 2 occurrences (only called when learningAllowed == true!). */
    public void recordTypedWord(Context ctx, String rawWord) {
        if (!ready || rawWord == null || ctx == null || !Prefs.getLearnWords(ctx) || !Prefs.isUserUnlocked(ctx)) {
            return;
        }
        onUserUnlocked(ctx);
        String clean = rawWord.trim().replace('’', '\'');
        int minLen = CjkEngine.containsCjkOrHangul(clean) ? 2 : 3;
        if (clean.length() < minLen || clean.length() > 22) return;
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if (!Character.isLetter(c) && c != '\'' && c != '-') return;
        }
        String lower = clean.toLowerCase(Locale.ROOT);
        DictSnapshot snap = this.snapshot;

        boolean persistWords = false;
        synchronized (personalLock) {
            WordEntry pe = personalEntries.get(lower);
            if (pe != null) {
                pe.updateFreq(pe.freq + 2);
                return;
            }
            if (snap.byLower.containsKey(lower) || snap.tier2.getLangMask(lower) != 0) {
                int curBoost = personalFreqBoosts.getOrDefault(lower, 0);
                if (curBoost < 30) personalFreqBoosts.put(lower, curBoost + 2);
                return;
            }
            int seen = candidateSeenCounts.getOrDefault(lower, 0) + 1;
            candidateSeenCounts.put(lower, seen);
            if (seen >= 2) {
                candidateSeenCounts.remove(lower);
                if (personalEntries.size() < 2000) {
                    WordEntry added = buildEntry(clean, 218, -1, true);
                    if (added != null) {
                        computeArc(added,keyDistances(snap.keyCx,snap.keyCy));
                        personalEntries.put(lower, added); personalGlide=null;
                        learnedCount = personalEntries.size();
                        persistWords = true;
                    }
                }
            }
        }
        if (persistWords) {
            schedulePersistPersonalData(ctx, true, false);
        }
    }

    // Keep at most three contiguous preceding words. Never persist the input buffer.
    private static String personalKey(String history,String p2,String p1) {
        if(p2.isEmpty() || p1.isEmpty() || history==null || history.isEmpty())return "";
        String h=normalizeContextKey(history), tail=" "+p2+" "+p1;
        if(!h.endsWith(tail))return "";
        int end=h.length()-tail.length();
        String first=h.substring(h.lastIndexOf(' ',end-1)+1,end);
        if(first.isEmpty() || first.length()>24)return "";
        for(int i=0;i<first.length();i++) {
            char c=first.charAt(i);
            if(!Character.isLetter(c) && c!='\'')return "";
        }
        return first+tail;
    }

    public void recordWordTransition(Context ctx, String prev2, String prev1, String rawWord) {
        recordWordTransition(ctx,prev2,prev1,rawWord,"");
    }
    void recordWordTransition(Context ctx,String prev2,String prev1,String rawWord,String history) {
        if (rawWord == null || ctx == null || !Prefs.getLearnWords(ctx) || !Prefs.isUserUnlocked(ctx)) {
            return;
        }
        onUserUnlocked(ctx);
        String w = cleanToken(rawWord);
        String p1 = normalizeContextKey(cleanToken(prev1));
        String p2 = normalizeContextKey(cleanToken(prev2));
        if (w.isEmpty() || p1.isEmpty()) return;

        String lowerW = w.toLowerCase(Locale.ROOT);
        DictSnapshot snap = this.snapshot;
        synchronized (personalLock) {
            WordEntry pe = personalEntries.get(lowerW);
            WordEntry be = snap.byLower.get(lowerW);
            String storedNext;
            if (pe != null) {
                storedNext = pe.display;
            } else if ("i".equals(lowerW) && (snap.langMask & Prefs.LANG_EN) != 0) {
                storedNext = "I";
            } else if (be != null && be.casedDisplay != null && !w.equals(lowerW)) {
                storedNext = be.casedDisplay;
            } else {
                storedNext = lowerW;
            }

            if(++transitionsSinceDecay>=1024) {
                ageTransitionsLocked();
                transitionsSinceDecay=0;
            }
            turnClock++;
            String key=personalKey(history,p2,p1);
            if(!key.isEmpty()) incrementUserNgramLocked(key,storedNext);
            incrementUserNgramLocked(p1, storedNext);
            if (!p2.isEmpty()) {
                incrementUserNgramLocked(p2 + " " + p1, storedNext);
            }
            enforceUserNgramCapLocked();
            learnedBigramCount = countDistinctUserNgramPairsLocked();
        }
        schedulePersistPersonalData(ctx, false, true);
    }

    private void incrementUserNgramLocked(String contextKey, String nextWord) {
        Map<String, Integer> followers = userNgrams.computeIfAbsent(contextKey, k -> new HashMap<>());
        followers.put(nextWord, Math.min(255,followers.getOrDefault(nextWord, 0) + 1));
        String mark=refusalKey(contextKey,"~recent",nextWord);
        if(mark!=null) {
            RecentTurn prior=recentTurns.remove(mark);
            recentTurns.put(mark,new RecentTurn(turnClock,prior));
            if(recentTurns.size()>96)recentTurns.remove(recentTurns.keySet().iterator().next());
        }
    }

    private static String cleanToken(String s) {
        if (s == null) return "";
        int start = 0, end = s.length();
        while (start < end && !Character.isLetter(s.charAt(start))) start++;
        while (end > start && !Character.isLetter(s.charAt(end - 1)) && s.charAt(end - 1) != '\'') end--;
        return (start < end) ? s.substring(start, end).replace('’', '\'') : "";
    }

    private int detectContextLangIdx(DictSnapshot snap, String prev2, String prev1) {
        return detectContextLangIdx(snap,prev2,prev1,"");
    }
    private int detectContextLangIdx(DictSnapshot snap,String prev2,String prev1,String history) {
        int mask = snap.langMask;
        int script = this.activeScriptMode;
        if (script == CjkEngine.SCRIPT_ZH && (mask & Prefs.LANG_ZH) != 0) {
            lastDetectedLangIdx = 6;
            return 6;
        }
        if (script == CjkEngine.SCRIPT_KO && (mask & Prefs.LANG_KO) != 0) {
            lastDetectedLangIdx = 7;
            return 7;
        }
        if (script == CjkEngine.SCRIPT_JA && (mask & Prefs.LANG_JA) != 0) {
            lastDetectedLangIdx = 8;
            return 8;
        }
        if ((mask & (mask - 1)) == 0) {
            return firstEnabledLangIdx(mask);
        }
        String p1 = normalizeContextKey(cleanToken(prev1));
        String p2 = normalizeContextKey(cleanToken(prev2));
        if (!p1.isEmpty()) {
            if (CjkEngine.containsHangul(p1) && (mask & Prefs.LANG_KO) != 0) {
                lastDetectedLangIdx = 7;
                return 7;
            }
            if (CjkEngine.containsKana(p1) && (mask & Prefs.LANG_JA) != 0) {
                lastDetectedLangIdx = 8;
                return 8;
            }
            if (CjkEngine.containsHanzi(p1)) {
                if ((mask & Prefs.LANG_ZH) != 0 && (mask & Prefs.LANG_JA) == 0) {
                    lastDetectedLangIdx = 6;
                    return 6;
                }
                if ((mask & Prefs.LANG_JA) != 0 && (mask & Prefs.LANG_ZH) == 0) {
                    lastDetectedLangIdx = 8;
                    return 8;
                }
            }
        }
        if (p1.isEmpty() && p2.isEmpty()) {
            return ((mask & (1 << lastDetectedLangIdx)) != 0) ? lastDetectedLangIdx : firstEnabledLangIdx(mask);
        }

        // The last two tokens remain dominant. Decaying evidence from six
        // earlier words resolves shared or unknown words after a language switch.
        int[] prior=null;
        if(history!=null && !history.isEmpty() && Integer.bitCount(mask&63)>1) {
            String[] tokens=normalizeContextKey(history).split(" ");
            prior=new int[6];
            for(int j=tokens.length-3, weight=16;j>=0 && weight>1;j--,weight=weight*3/4) {
                WordEntry e=snap.byLower.get(tokens[j]);
                if(e==null) continue;
                for(int l=0;l<6;l++) prior[l]+=weight*e.freqIn(l)/255;
            }
        }
        WordEntry latest=p1.isEmpty()?null:snap.byLower.get(p1);
        // Strong exclusive evidence resets the prior immediately on a language switch.
        if(latest!=null && latest.freq>=110 && Integer.bitCount(latest.langMask&mask&63)==1
                && ((snap.tier2.getLangMask(p1)&mask&63)&~latest.langMask)==0 && p1.length()>=4) {
            lastDetectedLangIdx=Integer.numberOfTrailingZeros(latest.langMask&mask&63);
            return lastDetectedLangIdx;
        }
        int bestLang = lastDetectedLangIdx;
        int bestScore = -1;
        String tri = (!p2.isEmpty() && !p1.isEmpty()) ? (p2 + " " + p1) : "";
        int t2Mask1 = p1.isEmpty() ? 0 : snap.tier2.getLangMask(p1);
        int t2Mask2 = p2.isEmpty() ? 0 : snap.tier2.getLangMask(p2);

        for (int i = 0; i < Prefs.LANG_COUNT; i++) {
            if ((mask & (1 << i)) == 0) continue;
            int score = (i == lastDetectedLangIdx) ? 12 : 0;
            if(prior!=null && i<6) {
                score+=prior[i];
                ContextualLanguageModel candidate=snap.languageModels[i];
                if(candidate!=null && candidate.supplement!=null && candidate.supplement.window!=null)
                    score+=candidate.supplement.window.contextEvidence(p2,p1);
            }
            if (i<6 && !tri.isEmpty() && snap.languageModels[i]!=null) {
                score += snap.languageModels[i].getTransitionProb(i,"",p2,p1)/3;
            }
            if (!tri.isEmpty() && seedNgrams[i].containsKey(tri)) score += 160;
            if (!p1.isEmpty() && seedNgrams[i].containsKey(p1)) score += 65;
            if (i < 6 && !p2.isEmpty() && !p1.isEmpty()) {
                int lmP = contextLm.getTransitionProb(i, "", p2, p1);
                if (lmP > 0) score += (lmP / 2);
            }

            if (!p1.isEmpty()) {
                WordEntry e1 = latest;
                if (e1 != null && e1.freqIn(i) > 0) score += e1.freqIn(i);
                else if ((t2Mask1 & (1 << i)) != 0) score += 55;
            }
            if (!p2.isEmpty()) {
                WordEntry e2 = snap.byLower.get(p2);
                if (e2 != null && e2.freqIn(i) > 0) score += (e2.freqIn(i) / 2);
                else if ((t2Mask2 & (1 << i)) != 0) score += 25;
            }
            if (score > bestScore) {
                bestScore = score;
                bestLang = i;
            }
        }
        if (bestScore > 20) {
            lastDetectedLangIdx = bestLang;
        }
        return bestLang;
    }

    private List<String> collectExpectedContinuations(DictSnapshot snap,String prev2,String prev1,int langIdx) {
        return collectExpectedContinuations(snap,prev2,prev1,langIdx,true);
    }
    private List<String> collectExpectedContinuations(DictSnapshot snap,String prev2,String prev1,int langIdx,boolean personal) {
        String p1 = normalizeContextKey(cleanToken(prev1));
        String p2 = normalizeContextKey(cleanToken(prev2));
        Set<String> ordered = new LinkedHashSet<>();

        if(personal) synchronized (personalLock) {
            if (!p2.isEmpty() && !p1.isEmpty()) {
                appendTopUserFollowersLocked(ordered, p2 + " " + p1, 5);
            }
            if (!p1.isEmpty()) {
                appendTopUserFollowersLocked(ordered, p1, 6);
            }
        }
        int personalCount = ordered.size();
        if (!p2.isEmpty() && !p1.isEmpty()) {
            String[] tri = seedNgrams[langIdx].get(p2 + " " + p1);
            if (tri != null) Collections.addAll(ordered, tri);
            contextLm.appendContinuations(langIdx, p2 + " " + p1, ordered, (tri != null) ? 3 : 5);
        }
        if (!p1.isEmpty()) {
            String[] bi = seedNgrams[langIdx].get(p1);
            if (bi != null) {
                Collections.addAll(ordered, bi);
            }
            contextLm.appendContinuations(langIdx, p1, ordered, (bi != null) ? 2 : 5);
            if (ordered.isEmpty()) {
                for (int i = 0; i < Prefs.LANG_COUNT; i++) {
                    if (i != langIdx && (snap.langMask & (1 << i)) != 0) {
                        String[] alt = seedNgrams[i].get(p1);
                        if (alt != null) {
                            Collections.addAll(ordered, alt);
                            break;
                        }
                        contextLm.appendContinuations(i, p1, ordered, 4);
                        if (!ordered.isEmpty()) break;
                    }
                }
            }
        }
        ContextualLanguageModel model = snap.languageModels[langIdx];
        if (langIdx>=6 && model!=null && !p1.isEmpty()) {
            String last=p1, prior=p2;
            if(langIdx!=7 && p1.length()>=2) {
                last=p1.substring(p1.length()-1);
                prior=p1.substring(p1.length()-2,p1.length()-1);
            }
            if(!prior.isEmpty()) model.appendContinuations(langIdx,prior+" "+last,ordered,4);
            model.appendContinuations(langIdx,last,ordered,4);
            return new ArrayList<>(ordered);
        }
        if (p1.isEmpty() || model == null || model.getTransitionCount() == 0) return new ArrayList<>(ordered);
        // Keep personal trigrams and bigrams first. Rank the other sources together.
        Set<String> corpus = new LinkedHashSet<>();
        if (!p2.isEmpty()) model.appendContinuations(langIdx, p2 + " " + p1, corpus, 6);
        model.appendContinuations(langIdx, p1, corpus, 6);
        if (corpus.isEmpty()) return new ArrayList<>(ordered);
        int curated = ordered.size() - personalCount;
        ordered.addAll(corpus);
        List<String> merged = new ArrayList<>(ordered);
        Map<String,Integer> scores = new HashMap<>();
        for (int i = personalCount; i < merged.size(); i++) {
            String w = merged.get(i);
            int rank = i - personalCount;
            int prior = rank < curated ? Math.max(12, 129 - 23 * rank) : 0;
            int empirical = model.getTransitionProb(langIdx, p2, p1, w);
            int grammar = contextLm.getTransitionProb(langIdx, p2, p1, w);
            scores.put(w, Math.max(prior, empirical) + Math.min(prior, empirical) / 3 + grammar / 7);
        }
        merged.subList(personalCount, merged.size()).sort((a,b) -> Integer.compare(scores.get(b), scores.get(a)));
        return merged.subList(0, Math.min(merged.size(), Math.max(6, personalCount + curated)));
    }

    private int recentWeight(String key, String word) {
        if(recentTurns.isEmpty())return 0;
        // An isolated exception must not dislodge a repeated habit.
        RecentTurn hit=recentTurns.get(refusalKey(key,"~recent",word));
        if(hit==null || !hit.repeated)return 0;
        int age=turnClock-hit.last;
        return age<8?3:age<24?1:0;
    }

    private void appendTopUserFollowersLocked(Set<String> out, String key, int maxItems) {
        Map<String, Integer> m = userNgrams.get(key);
        if (m == null || m.isEmpty()) return;
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(m.entrySet());
        Map<String,Integer> weights=new HashMap<>();
        if(entries.size()>1)for(Map.Entry<String,Integer> e:entries)
            weights.put(e.getKey(),2*e.getValue()+recentWeight(key,e.getKey()));
        entries.sort((a,b)->Integer.compare(weights.get(b.getKey()),weights.get(a.getKey())));
        for (int i = 0; i < Math.min(maxItems, entries.size()); i++) {
            out.add(entries.get(i).getKey());
        }
    }

    private static final String[][] LANG_DEFAULTS = {
        {"je", "c'est", "merci"},
        {"I", "the", "thanks"},
        {"ben", "merhaba", "teşekkürler"},
        {"ich", "hallo", "danke"},
        {"hola", "yo", "gracias"},
        {"ciao", "io", "grazie"},
        {"你好", "我", "谢谢"},
        {"안녕하세요", "오늘", "감사합니다"},
        {"こんにちは", "私", "ありがとう"}
    };

    public List<String> predictNextWords(String prev2, String prev1, boolean atSentenceStart) {
        return predictNextWords(prev2,prev1,atSentenceStart,"",false);
    }

    List<String> predictNextWords(String prev2,String prev1,boolean atSentenceStart,String history,boolean phrases) {
        return predictNextWords(prev2,prev1,atSentenceStart,history,phrases,true);
    }
    List<String> predictNextWords(String prev2,String prev1,boolean atSentenceStart,String history,boolean phrases,boolean personal) {
        final DictSnapshot snap = this.snapshot;
        int langIdx = detectContextLangIdx(snap, prev2, prev1,atSentenceStart ? "" : history);
        String p1 = atSentenceStart ? "" : normalizeContextKey(cleanToken(prev1));
        String p2 = atSentenceStart ? "" : normalizeContextKey(cleanToken(prev2));

        if(!p2.isEmpty() && !p1.isEmpty() && langIdx<6) {
            int alternative=ContextBridge.alternative(langIdx,snap.langMask,history);
            if(alternative!=langIdx) {
                ContextualLanguageModel first=snap.languageModels[langIdx],other=snap.languageModels[alternative];
                if(other!=null && other.supplement!=null && other.supplement.window!=null &&
                        first!=null && first.supplement!=null && first.supplement.window!=null) {
                    int a=first.supplement.window.contextEvidence(p2,p1);
                    int b=other.supplement.window.contextEvidence(p2,p1);
                    if(b>a && b>=16)langIdx=alternative;
                }
            }
        }
        Set<String> picks = new LinkedHashSet<>();
        String personalPhrase=null;
        boolean predicted=false;
        if (!p1.isEmpty()) {
            String key=personal?personalKey(history,p2,p1):"";
            if(!key.isEmpty()) synchronized(personalLock) {
                appendTopUserFollowersLocked(picks,key,3);
                if(phrases && !picks.isEmpty() && langIdx!=6 && langIdx!=8) {
                    String first=picks.iterator().next();
                    String after=p2+" "+p1+" "+normalizeContextKey(first);
                    Map<String,Integer> row=userNgrams.get(after);
                    if(userNgrams.get(key).get(first)>=2 && row!=null) {
                        String second=Collections.max(row.entrySet(),Map.Entry.comparingByValue()).getKey();
                        if(row.get(second)>=2) personalPhrase=first+" "+second;
                    }
                }
            }
            List<String> base;
            ContextualLanguageModel lm=snap.languageModels[langIdx];
            if(lm!=null && lm.supplement!=null && lm.supplement.window!=null) {
                if(personal) synchronized(personalLock) {
                    if(!p2.isEmpty())appendTopUserFollowersLocked(picks,p2+" "+p1,3);
                    appendTopUserFollowersLocked(picks,p1,3);
                }
                base=lm.supplement.window.predict(langIdx,p2,p1,history,12);
                predicted=true;
                // Preserve conventional replies to a standalone expression.
                // Inside a sentence, let the longer history decide.
                if(langIdx>=6 && (history.isEmpty() || history.equals(p1))) {
                    String[] seed=seedNgrams[langIdx].get(p1);
                    if(seed!=null && seed.length>0) {
                        base.remove(seed[0]);
                        base.add(0,seed[0]);
                    }
                }
                // Keep agreement when a definite plural subject is unambiguous.
                if(p1.endsWith("s") && !p1.endsWith("ss")) {
                    if(langIdx==0 && ("les".equals(p2)||"ces".equals(p2))) {
                        base.remove("est");
                        if(base.indexOf("sont")<0 || base.indexOf("sont")>2)base.add(2,"sont");
                    } else if(langIdx==1 && "the".equals(p2) && !p1.endsWith("us") && !p1.endsWith("is")) {
                        base.remove("is");
                        if(base.indexOf("are")<0 || base.indexOf("are")>2)base.add(2,"are");
                    }
                }
            } else {
                base=collectExpectedContinuations(snap,p2,p1,langIdx,personal);
                if(lm!=null && lm.supplement!=null) {
                    NextRanker ranker=new NextRanker();
                    String a=p2, b=p1;
                    if((langIdx==6 || langIdx==8) && b.length()>1) {
                        a=b.substring(b.length()-2,b.length()-1);
                        b=b.substring(b.length()-1);
                    }
                    ranker.vote(lm,langIdx,a,b,history,base,1);
                    if(langIdx<6 && Integer.bitCount(snap.langMask & 63)>1) {
                        WordEntry w=snap.byLower.get(b);
                        int primary=w==null ? 0 : w.freqIn(langIdx);
                        int alt=-1, strength=0;
                        for(int i=0;i<6;i++) {
                            if(i==langIdx || snap.languageModels[i]==null) continue;
                            int score=w==null ? 0 : w.freqIn(i);
                            if(!a.isEmpty()) score+=snap.languageModels[i].getTransitionProb(i,"",a,b);
                            if(score>strength) { alt=i; strength=score; }
                        }
                        if(alt>=0 && strength>Math.max(60,primary*.65)) {
                            double share=Math.min(.83,strength/(double)(primary+strength+20));
                            ranker.vote(snap.languageModels[alt],alt,a,b,history,
                                    collectExpectedContinuations(snap,a,b,alt,personal),share);
                        }
                    }
                    if(personal) synchronized(personalLock) {
                        if(!p2.isEmpty()) appendTopUserFollowersLocked(picks,p2+" "+p1,3);
                        appendTopUserFollowersLocked(picks,p1,3);
                    }
                    // Retain attested conversational completions. A second domain
                    // can fill empty slots without pushing them out of the HUD.
                    List<String> ranked=ranker.rank(langIdx,a,b,contextLm,snap.byLower);
                    List<String> kept=new ArrayList<>(3);
                    for(String w:base) {
                        if(lm.getTransitionProb(langIdx,a,b,w)>0 || contextLm.getTransitionProb(langIdx,a,b,w)>0)
                            kept.add(w);
                        if(kept.size()==3) break;
                    }
                    if(kept.size()==3) {
                        ranked.retainAll(kept);
                        // Preserve the established first reading in character mode.
                        if(langIdx==6 || langIdx==8) {
                            ranked.remove(kept.get(0));
                            ranked.add(0,kept.get(0));
                        }
                    } else {
                        ranked.removeAll(kept);
                        ranked.addAll(0,kept);
                    }
                    // Keep a full conversational kana shortlist. For kanji contexts
                    // the supplemental corpus can replace the two secondary options.
                    boolean kana=langIdx==8 && kept.size()==3 && CjkEngine.containsKana(a+b);
                    if(!kana)ranker.refine(ranked);
                    if(!kana && langIdx==8 && kept.size()==3) {
                        ranked.remove(kept.get(0));
                        ranked.add(0,kept.get(0));
                    }
                    if(langIdx>=6) {
                        // Preserve the most frequent conversational reading of a known prompt.
                        String[] seed=seedNgrams[langIdx].get(p1);
                        if(seed!=null && seed.length>0) {
                            ranked.remove(seed[0]);
                            ranked.add(0,seed[0]);
                        }
                    }
                    base=ranked;
                }
            }
            boolean replaceRefused=personal && hasRefusals();
            for(String exp:base) {
                if(picks.size()>=(replaceRefused?6:3))break;
                picks.add(formatDisplayForLang(snap,exp,langIdx,personal));
            }
        }

        String phrase=null;
        if(!atSentenceStart && langIdx<6 && !history.isEmpty() && (!predicted || phrases)) {
            String suffix=history.toLowerCase(Locale.ROOT);
            ContextualLanguageModel model=snap.languageModels[langIdx];
            if(model!=null) {
                while(suffix.indexOf(' ')!=suffix.lastIndexOf(' ')) {
                    Set<String> deep=new LinkedHashSet<>();
                    model.appendContinuations(langIdx,suffix,deep,3);
                    if(!deep.isEmpty()) {
                        String best=deep.iterator().next();
                        Set<String> tail=new LinkedHashSet<>();
                        model.appendContinuations(langIdx,p2+" "+p1+" "+best,tail,1);
                        if(phrases && !tail.isEmpty()) phrase=best+" "+tail.iterator().next();
                        synchronized(personalLock) {
                            if(!predicted && (!personal || (!userNgrams.containsKey(p1) && !userNgrams.containsKey(p2+" "+p1)))) {
                                for(String word:picks) if(deep.size()<3) deep.add(word);
                                picks=deep;
                            }
                        }
                        break;
                    }
                    suffix=suffix.substring(suffix.indexOf(' ')+1);
                }
            }
            if(phrases) {
                String fixed=Polyglot.phrase(langIdx,history);
                if(fixed!=null) phrase=fixed;
            }
        }
        if(phrases && langIdx==7 && !atSentenceStart)phrase=Polyglot.phrase(7,history);
        if(personalPhrase!=null) phrase=personalPhrase;
        boolean lexical=phrases && (langIdx==6 || langIdx==8) && !p1.isEmpty();
        if(lexical) {
            ContextualLanguageModel model=snap.languageModels[langIdx];
            if(model!=null && model.supplement!=null)
                phrase=ReadingIndex.continuation(history.isEmpty()?p1:history,langIdx,snap.byLower,model.supplement);
        }
        String fallbackKey = (atSentenceStart || p1.isEmpty()) ? "__START__" : "__MID__";
        String[] fallbacks = seedNgrams[langIdx].get(fallbackKey);
        if (fallbacks != null) {
            for (String fb : fallbacks) {
                if (picks.size() >= 3) break;
                if (!fb.equalsIgnoreCase(p1)) picks.add(formatDisplayForLang(snap, fb, langIdx));
            }
        }

        if(personal && hasRefusals()) {
            List<String> demote=new ArrayList<>(3);
            // A second explicit undo removes the word from this context
            // when a replacement is available. The dictionary is untouched.
            List<String> avoid=new ArrayList<>(3);
            for(String w:picks) {
                int penalty=refusalPenalty(refusalKey(p1,"",w));
                if(penalty>=4)avoid.add(w);
                else if(penalty>0)demote.add(w);
            }
            picks.removeAll(demote);
            picks.removeAll(avoid);
            picks.addAll(demote);
            if(picks.size()<3)picks.addAll(avoid);
        }
        List<String> list = new ArrayList<>(3);
        for (String w : picks) {
            if (list.size() >= 3) break;
            list.add(w);
        }
        String[] def = (langIdx >= 0 && langIdx < LANG_DEFAULTS.length)
                ? LANG_DEFAULTS[langIdx] : LANG_DEFAULTS[1];
        while (list.size() < 3) {
            list.add(def[list.size()]);
        }
        if(phrase!=null && !list.contains(phrase)) {
            int space=phrase.indexOf(' ');
            String first=space<0 ? phrase : phrase.substring(0,space);
            int slot=list.indexOf(first);
            if(slot<0 && (lexical || Polyglot.phrase(langIdx,history)!=null)) slot=2;
            if(slot>=0) {
                String alternate=list.set(slot,phrase);
                return new NextRanker.Picks(Arrays.asList(list.get(1),list.get(0),list.get(2)),
                        slot==2 ? 2 : 1-slot,alternate);
            }
        }
        return Arrays.asList(list.get(1), list.get(0), list.get(2));
    }

    /** Formats a WordEntry according to the active language's capitalization rules (prevents DE noun leaks into EN!). */
    private String formatEntryForLang(DictSnapshot snap, WordEntry e, int langIdx) {
        if (e.isPersonal || langIdx >= 6) return e.display;
        if (langIdx == 1 && ("i".equals(e.lower) || e.lower.startsWith("i'"))) {
            return "I" + e.lower.substring(1);
        }
        int bit = (1 << langIdx);
        if ((e.langMask & bit) != 0) {
            return ((e.casedMask & bit) != 0 && e.casedDisplay != null) ? e.casedDisplay : e.lower;
        }
        int activeNonDeCased = e.casedMask & snap.langMask & ~Prefs.LANG_DE;
        if (activeNonDeCased != 0 && e.casedDisplay != null) {
            return e.casedDisplay;
        }
        if (e.langMask == Prefs.LANG_DE && (e.casedMask & Prefs.LANG_DE) != 0 && e.casedDisplay != null) {
            return e.casedDisplay;
        }
        return e.lower;
    }

    private String formatDisplayForLang(DictSnapshot snap,String word,int langIdx) {
        return formatDisplayForLang(snap,word,langIdx,true);
    }
    private String formatDisplayForLang(DictSnapshot snap,String word,int langIdx,boolean personal) {
        if (word == null || word.isEmpty()) return word;
        if (langIdx == 1) {
            if ("i".equalsIgnoreCase(word)) return "I";
            if (word.length() >= 3 && (word.startsWith("i'") || word.startsWith("I'"))) {
                return "I" + word.substring(1);
            }
        }
        String lower = word.toLowerCase(Locale.ROOT);
        if(personal) synchronized (personalLock) {
            WordEntry pe = personalEntries.get(lower);
            if (pe != null) return pe.display;
        }
        WordEntry e = snap.byLower.get(lower);
        if (e != null) {
            return formatEntryForLang(snap, e, langIdx);
        }
        if (langIdx >= 0 && langIdx < 6 && (snap.tier2.getCasedMask(lower) & (1 << langIdx)) != 0) {
            String cased = snap.tier2.cased(lower);
            if (cased != null) return cased;
        }
        return word;
    }

    private static final ThreadLocal<float[]> cumulative=ThreadLocal.withInitial(()->new float[128]);
    // The normalized coordinates are floats. Their squared differences
    // are safely representable in double even for subnormal floats.
    private static float glideDistance(double x,double y) {
        return (float)Math.sqrt(x*x+y*y);
    }

    private static float resamplePolylinePacked(float[] px, float[] py, int n, float[] outXY) {
        if (n <= 0) return 0f;
        if (n == 1) {
            for (int k = 0; k < K; k++) { outXY[k] = px[0]; outXY[K + k] = py[0]; }
            return 0f;
        }
        float[] cum = cumulative.get();
        if (n>cum.length) cumulative.set(cum=new float[n]);
        cum[0] = 0f;
        for (int i = 1; i < n; i++) {
            cum[i] = cum[i - 1] + glideDistance(px[i] - px[i - 1], py[i] - py[i - 1]);
        }
        float total = cum[n - 1];
        if (total < 1e-5f) {
            for (int k = 0; k < K; k++) { outXY[k] = px[0]; outXY[K + k] = py[0]; }
            return 0f;
        }
        outXY[0] = px[0];
        outXY[K] = py[0];
        outXY[K - 1] = px[n - 1];
        outXY[2 * K - 1] = py[n - 1];

        int seg = 0;
        for (int k = 1; k < K - 1; k++) {
            float target = (total * k) / (K - 1);
            while (seg < n - 2 && cum[seg + 1] < target) seg++;
            float segLen = cum[seg + 1] - cum[seg];
            float t = (segLen > 1e-6f) ? ((target - cum[seg]) / segLen) : 0f;
            outXY[k] = px[seg] + t * (px[seg + 1] - px[seg]);
            outXY[K + k] = py[seg] + t * (py[seg + 1] - py[seg]);
        }
        // Four sums of four points. Triangle inequality gives a lower
        // bound on the full distance, without changing its final score.
        for(int i=0;i<8;i++) {
            int k=4*i;
            outXY[2*K+i]=(outXY[k]+outXY[k+1])+(outXY[k+2]+outXY[k+3]);
        }
        return total;
    }

    private static final class SwipeWork {
        float[] x=new float[128], y=new float[128];
        final float[] tx=new float[24],ty=new float[24],template=new float[K*2+8];
        final float[] path=new float[K*2+8], starts=new float[26], ends=new float[26], scores=new float[3];
        final int[] corners=new int[6];
        final String[] words=new String[3];
        final WordEntry[] finalists=new WordEntry[3];
        final float[] originalCost=new float[3];
        final float[] rawShape=new float[K*2+8];
        float geometryBest,geometryMargin;
        boolean smoothed;
        final boolean[] coveredPath=new boolean[3];

        void guardWinner(int index) {
            geometryBest=Math.max(geometryBest,originalCost[index]);
        }

        private final char[] stops=new char[24];
        private final int[] waits=new int[24],sorted=new int[24];

        // A deliberate slow-down at each letter resolves paths that cross
        // several neighbouring keys on a straight line. Require at least three
        // distinct stops. A long pause relative to this trace may mark a double.
        private int landmarks(DictSnapshot snap,float[] xs,float[] ys,int count) {
            int n=0;
            int limit=timing==null?count:timing.stopCount;
            if(timing!=null && limit<3)return 0;
            for(int slot=0;slot<limit && n<stops.length;slot++) {
                int i=timing==null?slot:timing.stops[slot];
                int ms;
                if(timing!=null)ms=timing.pause[i];
                else {
                    int j=i;
                    while(j+1<count && Math.abs(xs[j+1]-xs[i])<.009f && Math.abs(ys[j+1]-ys[i])<.009f)j++;
                    ms=(j-i)*12;
                    slot=i=j;
                }
                if(ms<10)continue;
                int key=nearestKey(xs[i],ys[i],snap.keyCx,snap.keyCy);
                if(key<0 || Math.abs(xs[i]-snap.keyCx[key])>.041f ||
                        Math.abs(ys[i]-snap.keyCy[key])>.041f)continue;
                char letter=(char)('a'+key);
                if(n>0 && stops[n-1]==letter)waits[n-1]+=ms;
                else { stops[n]=letter; waits[n++]=ms; }
            }
            if(n<3)return 0;
            System.arraycopy(waits,0,sorted,0,n);
            Arrays.sort(sorted,0,n);
            return n;
        }
        // A complete set of deliberate stops is an independent spelling.
        // Only accept it if the full, unsmoothed trace visits the keys in
        // order. Never increase confidence for automatic insertion.
        private final char[] spelling=new char[48];
        private int recognized;
        WordEntry spelling(DictSnapshot snap,int lang,float[] xs,float[] ys,int count){
            int n=recognized;
            if(n<3 || n>=stops.length || words[0]==null || sorted[0]<10)return null;
            int k=0;
            for(int i=0;i<n;i++){
                spelling[k++]=stops[i];
                if(waits[i]>=Math.max(28,sorted[n/2]*2.2f))spelling[k++]=stops[i];
            }
            String best=finalists[0].ascii;
            if(best.length()==k){
                int j=0;
                while(j<k && best.charAt(j)==spelling[j])j++;
                if(j==k)return null;
            }
            // Do not infer missing letters from a partially observed pause list.
            if(n<finalists[0].collapsed.length() && follows(finalists[0].collapsed,snap,xs,ys,count))return null;
            String keys=new String(spelling,0,k);
            // If that spelling is already represented, let refinePath
            // resolve ambiguity (including homophones and script readings).
            for(int i=1;i<3 && words[i]!=null;i++)
                if(keys.equals(finalists[i].ascii))return null;
            WordEntry e=snap.bestByAscii.get(keys);
            if(e==null || !e.swipe || e.isPersonal || (e.langMask&(1<<lang))==0 ||
                    !e.ascii.equals(keys) || !follows(e.collapsed,snap,xs,ys,count))return null;
            return e;
        }
        void promote(WordEntry entry,String display,boolean coveredLeader){
            int slot=2;
            for(int i=0;i<3;i++)if(display.equals(words[i]))slot=i;
            if(slot!=2 || display.equals(words[2]))return;
            // Preserve a plausible winner. Identical paths with different
            // surfaces are common for readings and accented words.
            if(coveredLeader || finalists[0].collapsed.equals(entry.collapsed)){
                words[slot]=display;
                finalists[slot]=entry;
                originalCost[slot]=scores[slot]=Math.max(.115f,scores[slot]);
                return;
            }
            if(words[slot]==null)slot=1;
            float cost=scores[0];
            float certainty=geometryMargin;
            float original=originalCost[0];
            if(words[slot]!=null)original=Math.max(original,originalCost[slot]);
            for(int j=slot;j>0;j--)swap(j,j-1);
            words[0]=display;
            finalists[0]=entry;
            scores[0]=cost-.008f;
            originalCost[0]=original;
            geometryMargin=Math.min(certainty,.008f);
            guardWinner(0);
        }
        private float stopBonus(WordEntry entry,int n) {
            if(n==0 || entry.collapsed.length()!=n)return 0;
            for(int i=0;i<n;i++)if(entry.collapsed.charAt(i)!=stops[i])return 0;
            int k=0;
            boolean agrees=true;
            for(int i=0;i<n;i++){
                int begin=k;
                while(k<entry.ascii.length() && entry.ascii.charAt(k)==stops[i])k++;
                boolean doubled=waits[i]>=Math.max(28,sorted[n/2]*2.2f);
                if((k-begin>1)!=doubled)agrees=false;
            }
            return agrees?.045f:.020f;
        }

        // Verify that the finger visited each distinct key in order and stayed
        // near the line between them. The 16-point resampling alone can cut a
        // corner or make a shortcut across an unvisited key look plausible.
        private boolean follows(String keys,DictSnapshot snap,float[] xs,float[] ys,int count) {
            final float radius2=.043f*.043f;
            int next=0;
            float ax=0,ay=0,bx=snap.keyCx[keys.charAt(0)-'a'],by=snap.keyCy[keys.charAt(0)-'a'];
            float dx=0,dy=0,norm=0;
            for(int j=0;j<count;j++){
                float x=xs[j],y=ys[j],ex=x-bx,ey=y-by;
                if(ex*ex+ey*ey<=radius2){
                    if(next==keys.length())continue;
                    if(++next==keys.length())continue;
                    int k=keys.charAt(next)-'a';
                    ax=bx;ay=by;bx=snap.keyCx[k];by=snap.keyCy[k];
                    dx=bx-ax;dy=by-ay;
                    norm=1f/Math.max(1e-8f,dx*dx+dy*dy);
                }else{
                    if(next==0 || next==keys.length())return false;
                    float t=Math.max(0,Math.min(1,((x-ax)*dx+(y-ay)*dy)*norm));
                    ex=x-ax-t*dx;ey=y-ay-t*dy;
                    if(ex*ex+ey*ey>radius2)return false;
                }
            }
            return next==keys.length();
        }

        // Smoothing reduces sensor noise but rounds sharp corners. Rescore
        // close finalists on the unsmoothed path, sharing work for homophones.
        void refinePath(DictSnapshot snap,float[] xs,float[] ys,int count) {
            System.arraycopy(scores,0,originalCost,0,3);
            geometryBest=scores[0];
            geometryMargin=scores[1]-scores[0];
            recognized=0;
            if(words[1]==null || count<3)return;
            int points=recognized=landmarks(snap,xs,ys,count);
            if(geometryMargin>.065f)return;
            String leader=finalists[0].collapsed;
            boolean fits=follows(leader,snap,xs,ys,count);
            // Partial pauses alone cannot displace a fully explained trace.
            if(fits && points<leader.length())return;
            // The smoothed path is identical when no interior point moved.
            // Avoid rebuilding the raw template unless a genuine rival fits.
            coveredPath[0]=fits;
            boolean compareShape=false;
            for(int i=1;i<3 && words[i]!=null;i++) {
                String keys=finalists[i].collapsed;
                boolean same=keys.equals(leader);
                coveredPath[i]=same?fits:follows(keys,snap,xs,ys,count);
                if(!same && coveredPath[i])compareShape=true;
            }
            if(!compareShape && !fits)return;
            float[] raw=smoothed?rawShape:path;
            if(compareShape && smoothed)resamplePolylinePacked(xs,ys,count,raw);
            float prior=0;
            for(int i=0;i<3 && words[i]!=null;i++){
                WordEntry e=finalists[i];
                boolean same=e.collapsed.equals(leader);
                boolean covered=coveredPath[i];
                if(i>0 && !covered)continue;
                float penalty=0;
                if(!compareShape || (i>0 && same))penalty=prior;
                else {
                    float[] t=shape(e,snap,true);
                    for(int j=0;j<K;j++){
                        float x=t[j]-raw[j],y=t[j+K]-raw[j+K];
                        penalty+=x*x+y*y;
                    }
                    penalty=Math.min(.09f,(float)Math.sqrt(penalty/K));
                }
                if(i==0)prior=penalty;
                if(covered)scores[i]+=2.5f*(penalty-prior)-stopBonus(e,points);
            }
            for(int i=1;i<3 && words[i]!=null;i++)
                for(int j=i;j>0 && scores[j]<scores[j-1];j--)swap(j,j-1);
            guardWinner(0);
        }
        void swap(int a,int b) {
            float f=scores[a]; scores[a]=scores[b];scores[b]=f;
            f=originalCost[a];originalCost[a]=originalCost[b];originalCost[b]=f;
            WordEntry e=finalists[a];finalists[a]=finalists[b];finalists[b]=e;
            String word=words[a];words[a]=words[b];words[b]=word;
        }
        long[] bits=new long[0];
        final int[] matched=new int[1024], predicted=new int[64];
        int predictedCount;
        final WordEntry[] templates=new WordEntry[64];
        final float[] cost=new float[64];
        // Full precision shapes of public dictionary entries only. Never
        // store the user's traced points or a learned spelling in this cache.
        final String[] shapes=new String[1024];
        final float[][] samples=new float[shapes.length][];
        float[] layoutX,layoutY;
        float[] shape(WordEntry entry,DictSnapshot snap,boolean cache) {
            String keys=entry.collapsed;
            int slot=0;
            float[] output=template;
            if(cache && !entry.isPersonal) {
                if(layoutX!=snap.keyCx || layoutY!=snap.keyCy) {
                    Arrays.fill(shapes,null);
                    layoutX=snap.keyCx;
                    layoutY=snap.keyCy;
                }
                slot=keys.hashCode()&(shapes.length-1);
                if(keys.equals(shapes[slot]))return samples[slot];
                if(samples[slot]==null)samples[slot]=new float[K*2+8];
                output=samples[slot];
            }
            for(int i=0;i<keys.length();i++) {
                int c=keys.charAt(i)-'a';
                tx[i]=snap.keyCx[c];
                ty[i]=snap.keyCy[c];
            }
            resamplePolylinePacked(tx,ty,keys.length(),output);
            if(output!=template)shapes[slot]=keys;
            return output;
        }
        boolean allowHistory=true;
        GestureTrace timing;
        int heldKeys;
        // A short dwell near a key distinguishes e.g. "diner" from "dinner".
        // Never penalise a repeated letter drawn in one continuous pass.
        void dwell(float[] x,float[] y,int n,float[] cx,float[] cy) {
            heldKeys=0;
            int limit=timing==null?n:timing.stopCount;
            for(int slot=0;slot<limit;slot++) {
                int i=timing==null?slot:timing.stops[slot];
                if(timing!=null) {
                    if(timing.pause[i]<65)continue;
                } else {
                    if(i<3)continue;
                    double dx=x[i]-x[i-3],dy=y[i]-y[i-3];
                    if(dx*dx+dy*dy>.0255*.0255)continue;
                }
                int c=nearestKey(x[i],y[i],cx,cy);
                if(c>=0 && Math.abs(x[i]-cx[c])<.046f && Math.abs(y[i]-cy[c])<.046f)
                    heldKeys|=1<<c;
            }
        }
        float repeatBonus(WordEntry w) {
            if(heldKeys!=0 && w.ascii.length()!=w.collapsed.length()) {
                for(int i=1;i<w.ascii.length();i++) {
                    char c=w.ascii.charAt(i);
                    if(c==w.ascii.charAt(i-1) && (heldKeys & (1<<(c-'a')))!=0) return .006f;
                }
            }
            return 0;
        }
        void smooth(float[] a,float[] b,int n) {
            smoothed=false;
            if(x.length<n) { x=new float[n]; y=new float[n]; }
            x[0]=a[0]; y[0]=b[0]; x[n-1]=a[n-1]; y[n-1]=b[n-1];
            // Symmetric, distance-weighted smoothing has no sample lag.
            // Preserve a corner or a sparse segment exactly.
            for(int i=1;i<n-1;i++) {
                x[i]=a[i]; y[i]=b[i];
                float dx=a[i]-a[i-1],dy=b[i]-b[i-1],ex=a[i+1]-a[i],ey=b[i+1]-b[i];
                float u=dx*dx+dy*dy,v=ex*ex+ey*ey,dot=dx*ex+dy*ey;
                if(u<1e-8f || v<1e-8f || u>.0016f || v>.0016f)continue;
                float left=(float)Math.sqrt(u),right=(float)Math.sqrt(v);
                if(dot<.70f*left*right && Math.max(u,v)>.00025f)continue;
                float dt=timing==null?16:Math.max(1,timing.time[i+1]-timing.time[i-1]);
                float amount=.45f/(1+150*(left+right)/dt);
                smoothed=true;
                x[i]+=amount*(left*ex-right*dx)/(left+right);
                y[i]+=amount*(left*ey-right*dy)/(left+right);
            }
        }
    }
    private final ThreadLocal<SwipeWork> swipeWork=ThreadLocal.withInitial(SwipeWork::new);
    private List<List<WordEntry>> personalGlide;
    private List<List<WordEntry>> personalBuckets() {
        synchronized(personalLock) {
            if(personalGlide==null) {
                List<List<WordEntry>> groups=new ArrayList<>(26);
                for(int i=0;i<26;i++) groups.add(new ArrayList<>());
                for(WordEntry w:personalEntries.values()) if(w.collapsed.length()>=2)
                    groups.get(w.collapsed.charAt(0)-'a').add(w);
                personalGlide=groups;
            }
            return personalGlide;
        }
    }

    private static final class Followers {
        // A visible sentence can contain words absent from this language's
        // dictionary. Do not retain those strings after the editor releases
        // them. Only dictionary continuations can enter the cache.
        final java.lang.ref.WeakReference<String> first,second;
        final int lang;
        final Set<String> words;
        Followers(String a,String b,int l,Set<String> words) {
            first=new java.lang.ref.WeakReference<>(a);
            second=new java.lang.ref.WeakReference<>(b);
            lang=l;this.words=words;
        }
    }

    private Set<String> glideFollowers(DictSnapshot snap,String p2,String p1,int lang,boolean personal) {
        if(p1==null || p1.isEmpty())return Collections.emptySet();
        boolean cache=personal && p2!=null;
        if(cache)synchronized(personalLock){
            // Normalisation could turn "John" into an existing personal key.
            // In that case compute the entire ordering from scratch.
            cache=userNgrams.isEmpty() || (p1.equals(normalizeContextKey(cleanToken(p1))) &&
                    p2.equals(normalizeContextKey(cleanToken(p2))) && !userNgrams.containsKey(p1)
                    && (p2.isEmpty() || !userNgrams.containsKey(p2+" "+p1)));
        }
        int slot=cache?(31*p1.hashCode()+p2.hashCode()+lang)&63:0;
        if(cache) {
            Followers hit=snap.followers.get(slot);
            if(hit!=null && hit.lang==lang && p1.equals(hit.second.get()) && p2.equals(hit.first.get()))
                return hit.words;
        }
        Set<String> words=new LinkedHashSet<>(collectExpectedContinuations(snap,p2,p1,lang,personal && !cache));
        if(lang==6 || lang==8) {
            ContextualLanguageModel lm=snap.languageModels[lang];
            if(lm!=null && lm.supplement!=null) {
                String following=lm.supplement.lexical(p1);
                if(following!=null)words.add(following);
            }
        }
        if(cache)snap.followers.set(slot,new Followers(p2,p1,lang,words));
        return words;
    }

    public List<String> decodeGlide(float[] traceX, float[] traceY, int count) {
        return decodeGlide(traceX, traceY, count, "", "");
    }

    public List<String> decodeGlide(float[] traceX, float[] traceY, int count, String prev2, String prev1) {
        final int gen = glideGeneration.get();
        SwipeWork work=swipeWork.get();
        work.geometryBest=Float.POSITIVE_INFINITY;
        Arrays.fill(work.finalists,null);
        if (rebuildingTemplates) return Collections.emptyList();
        final DictSnapshot snap = this.snapshot;
        if (!ready || count < 2 || snap.allWords.isEmpty()) return Collections.emptyList();

        int ctxLangIdx = detectContextLangIdx(snap, prev2, prev1);
        int ctxLangBit = (1 << ctxLangIdx);
        Set<String> expectedSet=glideFollowers(snap,prev2,prev1,ctxLangIdx,work.allowHistory);

        work.smooth(traceX,traceY,count);
        work.dwell(traceX,traceY,count,snap.keyCx,snap.keyCy);
        float[] sxy=work.path;
        float swipeArc=resamplePolylinePacked(work.x,work.y,count,sxy);
        if (swipeArc < 0.065f) return Collections.emptyList();

        String[] bestWords=work.words;
        float[] bestScores=work.scores;
        Arrays.fill(bestWords,null);
        Arrays.fill(bestScores,1e9f);
        int langFlags=ctxLangBit;
        if(ctxLangIdx>=6 && activeScriptMode!=CjkEngine.SCRIPT_LATIN)langFlags|=512;
        Geometry geometry=snap.glide.geometry;
        boolean hold=work.heldKeys!=0;
        // Tighten the native distance bound for every context, including
        // sentence starts. On overflow keep all potential context bonuses.
        work.predictedCount=0;
        if(!expectedSet.isEmpty() && useNative){
            for(String predicted:expectedSet) {
                if(work.predictedCount==work.predicted.length){work.predictedCount=-1;break;}
                work.predicted[work.predictedCount++]=predicted.hashCode();
            }
        }
        int previous=useNative && work.allowHistory?geometry.read(sxy,swipeArc,langFlags,hold,work):-1;
        if(previous>=0 && work.allowHistory) {
            synchronized(personalLock){if(!personalEntries.isEmpty())previous=-1;}
        }
        if(previous>=0){
            for(int i=0;i<previous;i++){
                WordEntry e=work.templates[i];
                float total=work.cost[i]-(expectedSet.contains(e.lower)?.014f:0f)-work.repeatBonus(e);
                offerSwipe(e,snap,ctxLangIdx,work,total);
            }
            return finishSwipe(work,snap,ctxLangIdx,traceX,traceY,count,gen);
        }

        float[] kCx = snap.keyCx;
        float[] kCy = snap.keyCy;

        int[] cornerChars = work.corners;
        int cornerCount = 0;
        for (int k = 2; k < K - 2 && cornerCount < 6; k++) {
            float vx1 = sxy[k] - sxy[k - 2], vy1 = sxy[K + k] - sxy[K + k - 2];
            float vx2 = sxy[k + 2] - sxy[k], vy2 = sxy[K + k + 2] - sxy[K + k];
            float n1 = glideDistance(vx1, vy1), n2 = glideDistance(vx2, vy2);
            if (n1 > 0.015f && n2 > 0.015f) {
                float cos = (vx1 * vx2 + vy1 * vy2) / (n1 * n2);
                if (cos < 0.62f) {
                    int nearest = nearestKey(sxy[k], sxy[K + k], kCx, kCy);
                    if (nearest >= 0) cornerChars[cornerCount++] = nearest;
                }
            }
        }

        float startX = sxy[0], startY = sxy[K];
        float endX = sxy[K - 1], endY = sxy[2 * K - 1];
        float endX1 = sxy[K - 2], endY1 = sxy[2 * K - 2];
        float endX2 = sxy[K - 3], endY2 = sxy[2 * K - 3];

        float[] starts=work.starts, ends=work.ends;
        for (int c = 0; c < 26; c++) {
            starts[c] = glideDistance(startX - kCx[c], startY - kCy[c]);
            ends[c] = Math.min(glideDistance(endX - kCx[c], endY - kCy[c]),
                    Math.min(glideDistance(endX1 - kCx[c], endY1 - kCy[c]) + .006f,
                             glideDistance(endX2 - kCx[c], endY2 - kCy[c]) + .012f));
        }

        List<List<WordEntry>> personal=work.allowHistory?personalBuckets():null;
        for(int i=0;i<26;i++) {
            if(starts[i]>.165f) continue;
            if(personal!=null)for(WordEntry w:personal.get(i)) scoreGlideEntry(w,snap,ctxLangIdx,ctxLangBit,expectedSet,
                    sxy,swipeArc,starts,ends,cornerChars,cornerCount,bestWords,bestScores,false);
        }
        long context=langFlags;
        for(int i=0;i<cornerCount;i++)context|=(long)(1+cornerChars[i])<<(10+5*i);
        int matchesCount=-1;
        if(useNative && snap.glide.packed!=null) {
            matchesCount=shortlist(snap.glide.packed,snap.glide.offsets,sxy,ends,starts,swipeArc,bestScores[2],
                    hold?.006f:0f,(GlideIndex.band(swipeArc*.38f)<<8)|GlideIndex.band(swipeArc*2.35f),
                    context,work.predicted,work.predictedCount,work.matched);
        }
        if(matchesCount>=0) {
            boolean save=work.allowHistory && bestWords[0]==null && matchesCount<=work.cost.length;
            for(int j=0;j<matchesCount;j++) {
                int entry=work.matched[j];
                WordEntry w=snap.byFirstLetter[entry>>>24].get(entry&0xffffff);
                if(save){
                    work.templates[j]=w;
                    work.cost[j]=publicCost(w,snap,work,swipeArc,cornerCount,langFlags);
                    float total=work.cost[j]-(expectedSet.contains(w.lower)?.014f:0f)-work.repeatBonus(w);
                    offerSwipe(w,snap,ctxLangIdx,work,total);
                } else scoreGlideEntry(w,snap,ctxLangIdx,ctxLangBit,expectedSet,sxy,swipeArc,starts,ends,
                        cornerChars,cornerCount,bestWords,bestScores,true);
            }
            if(save)geometry.save(sxy,swipeArc,langFlags,hold,work,matchesCount);
        } else {
            int size=(snap.glide.maxBucket+63)>>>6;
            if(work.bits.length<size)work.bits=new long[size];
            Arrays.fill(work.bits,0L);
            for (int first = 0; first < 26; first++) {
                long[] bits=work.bits;
                if (glideGeneration.get() != gen) return Collections.emptyList();
                if (starts[first] > .165f) continue;
                List<WordEntry> bucket = snap.byFirstLetter[first];
                snap.glide.select(first, ends, swipeArc, bits);
                for (int block = 0; block < bits.length; block++) {
                    long matches = bits[block];
                    bits[block] = 0;
                    while (matches != 0) {
                        int i = (block << 6) + Long.numberOfTrailingZeros(matches);
                        matches &= matches - 1;
                        scoreGlideEntry(bucket.get(i), snap, ctxLangIdx, ctxLangBit, expectedSet,
                                sxy, swipeArc, starts, ends, cornerChars, cornerCount, bestWords, bestScores,false);
                    }
                }
            }
        }

        return finishSwipe(work,snap,ctxLangIdx,traceX,traceY,count,gen);
    }

    private List<String> finishSwipe(SwipeWork work,DictSnapshot snap,int ctxLangIdx,
                                    float[] traceX,float[] traceY,int count,int gen) {
        String[] bestWords=work.words;
        List<String> out = new ArrayList<>(3);
        if (glideGeneration.get() != gen) return Collections.emptyList();
        work.refinePath(snap,traceX,traceY,count);
        WordEntry inferred=work.spelling(snap,ctxLangIdx,traceX,traceY,count);
        if(inferred!=null)work.promote(inferred,formatEntryForLang(snap,inferred,ctxLangIdx),
                work.follows(work.finalists[0].collapsed,snap,traceX,traceY,count));
        for (String bw : bestWords) {
            if (bw != null) out.add(bw);
        }
        return out;
    }

    private void scoreGlideEntry(WordEntry e, DictSnapshot snap, int ctxLangIdx, int ctxLangBit,
                                 Set<String> expectedSet, float[] sxy, float swipeArc,
                                 float[] starts, float[] ends, int[] cornerChars, int cornerCount,
                                 String[] bestWords, float[] bestScores, boolean shortlisted) {
        if (!e.swipe || e.collapsed.length() < 2) return;
        float dStart = starts[e.collapsed.charAt(0) - 'a'];
        float dEnd = ends[e.collapsed.charAt(e.collapsed.length() - 1) - 'a'];
        if (dStart > .165f || dEnd > .165f) return;
        if (e.arcLen < swipeArc * 0.38f || e.arcLen > swipeArc * 2.35f) return;

        SwipeWork work=swipeWork.get();
        float shapeSum = 0f;
        float langCoherenceBonus = ((e.langMask & ctxLangBit) != 0)
                ? ((ctxLangIdx >= 6 && activeScriptMode != CjkEngine.SCRIPT_LATIN) ? 0.032f : 0.0095f)
                : 0f;
        float repeatBonus=work.repeatBonus(e);
        float ceiling=(bestScores[2] + .014f + repeatBonus + langCoherenceBonus + cornerCount*.0045f + e.logFreqBonus
                - .48f*dStart - .46f*dEnd - Math.abs(e.arcLen-swipeArc)*.085f + .00001f)*K;
        if(ceiling<0) return;
        float[] txy=work.shape(e,snap,shortlisted);
        float bound=0;
        for(int i=2*K;i<2*K+4;i++) {
            float x=Math.abs(sxy[i]-txy[i]), y=Math.abs(sxy[i+4]-txy[i+4]);
            bound+=Math.max(x,y);
        }
        if(bound>ceiling) return;
        for (int k = 0; k < K; k++) {
            double dx = sxy[k] - txy[k], dy = sxy[K + k] - txy[K + k];
            shapeSum += (float) Math.sqrt(dx * dx + dy * dy);
            if ((k & 3)==3 && shapeSum>ceiling) return;
        }
        float meanShape = shapeSum / K;
        float lenPenalty = Math.abs(e.arcLen - swipeArc) * 0.085f;
        float cornerBonus = 0f;
        for (int ci = 0; ci < cornerCount; ci++) {
            char cc = (char) ('a' + cornerChars[ci]);
            if (e.collapsed.indexOf(cc) > 0) cornerBonus += 0.0045f;
        }

        float bigramBonus = expectedSet.contains(e.lower) ? 0.014f : 0f;

        float totalCost = meanShape + 0.48f * dStart + 0.46f * dEnd
                + lenPenalty - cornerBonus - e.logFreqBonus - langCoherenceBonus - bigramBonus - repeatBonus;

        offerSwipe(e,snap,ctxLangIdx,work,totalCost);
    }

    private static float publicCost(WordEntry e,DictSnapshot snap,SwipeWork w,float arc,int corners,int langFlags){
        float[] template=w.shape(e,snap,true);
        float sum=0;
        for(int i=0;i<K;i++){
            double dx=w.path[i]-template[i],dy=w.path[i+K]-template[i+K];
            sum+=(float)Math.sqrt(dx*dx+dy*dy);
        }
        String k=e.collapsed;
        float start=w.starts[k.charAt(0)-'a'],end=w.ends[k.charAt(k.length()-1)-'a'];
        float bonus=0;
        for(int i=0;i<corners;i++)if(k.indexOf('a'+w.corners[i])>0)bonus+=.0045f;
        float language=(e.langMask&(langFlags&511))==0?0f:(langFlags&512)!=0?.032f:.0095f;
        return sum/K+.48f*start+.46f*end+Math.abs(e.arcLen-arc)*.085f-bonus-e.logFreqBonus-language;
    }

    private void offerSwipe(WordEntry e,DictSnapshot snap,int ctxLangIdx,SwipeWork work,float totalCost) {
        float[] bestScores=work.scores;
        String[] bestWords=work.words;
        if (totalCost < bestScores[2]) {
            String cand = formatEntryForLang(snap, e, ctxLangIdx);
            // The same display may be reached via several readings, e.g.
            // Korean 2-Bulsik and romanization. Keep its cheapest path even
            // when the first reading already occupies the center or left slot.
            // This also makes the shortlist bound independent of visit order.
            int pos=2;
            if(cand.equals(bestWords[0])) pos=0;
            else if(cand.equals(bestWords[1])) pos=1;
            if(totalCost>=bestScores[pos]) return;
            while(pos>0 && totalCost<bestScores[pos-1]) {
                bestScores[pos]=bestScores[pos-1];
                bestWords[pos]=bestWords[pos-1];
                work.finalists[pos]=work.finalists[pos-1];
                pos--;
            }
            bestScores[pos]=totalCost;
            bestWords[pos]=cand;
            work.finalists[pos]=e;
        }
    }

    private static int nearestKey(float x, float y, float[] kCx, float[] kCy) {
        int best = -1;
        float bestD = 0.14f;
        for (int i = 0; i < 26; i++) {
            float dx=x-kCx[i],dy=y-kCy[i];
            if(Math.abs(dx)>=bestD || Math.abs(dy)>=bestD)continue;
            float d=glideDistance(dx,dy);
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    public List<String> predictPrefix(String rawPrefix) {
        return predictPrefix(rawPrefix, "", "", true);
    }

    /**
     * Lock-free O(N) Top-3 context-aware prefix completion with Typo-Tolerant Mid-Word Completion!
     */
    public List<String> predictPrefix(String rawPrefix, String prev2, String prev1, boolean atSentenceStart) {
        return predictPrefix(rawPrefix,prev2,prev1,atSentenceStart,true);
    }
    List<String> predictPrefix(String rawPrefix,String prev2,String prev1,boolean atSentenceStart,boolean personal) {
        return predictPrefix(rawPrefix,prev2,prev1,atSentenceStart,personal,"");
    }
    List<String> predictPrefix(String rawPrefix,String prev2,String prev1,boolean atSentenceStart,
                               boolean personal,String history) {
        if (!ready || rawPrefix == null || rawPrefix.isEmpty()) {
            return predictNextWords(prev2,prev1,atSentenceStart,"",false,personal);
        }
        final DictSnapshot snap = this.snapshot;
        int ctxLangIdx = detectContextLangIdx(snap,prev2,prev1,history);
        int ctxLangBit = (1 << ctxLangIdx);
        List<String> expectedNext = atSentenceStart
                ? Collections.emptyList()
                : collectExpectedContinuations(snap,prev2,prev1,ctxLangIdx,personal);
        // For a short prefix, promote attested continuations from the
        // same window, without displacing an explicitly learned spelling.
        if(!atSentenceStart && !prev1.isEmpty() && rawPrefix.length()<=2 && ctxLangIdx<6) {
            ContextualLanguageModel lm=snap.languageModels[ctxLangIdx];
            if(lm!=null && lm.supplement!=null && lm.supplement.window!=null) {
                String p1=normalizeContextKey(prev1),p2=normalizeContextKey(prev2);
                Set<String> combined=new LinkedHashSet<>();
                if(personal) synchronized(personalLock) {
                    String match=personalKey(history,p2,p1);
                    if(!match.isEmpty())appendTopUserFollowersLocked(combined,match,3);
                    if(!p2.isEmpty())appendTopUserFollowersLocked(combined,p2+" "+p1,3);
                    appendTopUserFollowersLocked(combined,p1,3);
                }
                combined.addAll(lm.supplement.window.predict(ctxLangIdx,p2,p1,history,12,true));
                combined.addAll(expectedNext);
                expectedNext=new ArrayList<>(combined);
            }
        }
        Set<String> expectedSet = expectedNext.isEmpty() ? Collections.emptySet() : new LinkedHashSet<>(expectedNext);

        String lower = rawPrefix.replace('’', '\'').toLowerCase(Locale.ROOT);

        // Native Hangul / CJK prefix completion (e.g. live Korean 2-Bulsik syllable typing)
        if (CjkEngine.containsCjkOrHangul(rawPrefix)) {
            Set<String> cjkPicks = new LinkedHashSet<>();
            if(ctxLangIdx==7) {
                String spaced=ReadingIndex.korean(rawPrefix);
                if(spaced!=null) cjkPicks.add(spaced);
            }
            for (String exp : expectedNext) {
                if (exp.startsWith(rawPrefix)) {
                    cjkPicks.add(exp);
                    if (cjkPicks.size() >= 2) break;
                }
            }
            String[] topDisp = new String[3];
            int[] topScore = {-1, -1, -1};
            if(personal) synchronized (personalLock) {
                for (WordEntry pe : personalEntries.values()) {
                    if (pe.display.startsWith(rawPrefix)) {
                        int sc = pe.freq + 140 + (pe.display.equals(rawPrefix) ? 30 : 0);
                        insertTop3(pe.display, sc, cjkPicks, topDisp, topScore);
                    }
                }
            }
            String k2 = CjkEngine.containsHangul(rawPrefix) ? CjkEngine.hangulTo2Bulsik(rawPrefix) : "";
            if (!k2.isEmpty() && k2.charAt(0) >= 'a' && k2.charAt(0) <= 'z') {
                List<WordEntry> bucket = snap.byFirstLetter[k2.charAt(0) - 'a'];
                for (int i = 0, sz = bucket.size(); i < sz; i++) {
                    if(bucket instanceof CompactWords.Slice && !((CompactWords.Slice)bucket).typo(i,Prefs.LANG_KO,1,24,0,26))continue;
                    WordEntry e = bucket.get(i);
                    if ((e.langMask & Prefs.LANG_KO) == 0) continue;
                    boolean surfMatch = e.display.startsWith(rawPrefix);
                    if (!surfMatch && !e.ascii.startsWith(k2)) continue;
                    int sc = e.freqIn(7) + (surfMatch ? 80 : 20)
                            + (e.ascii.equals(k2) ? 45 : 0)
                            + (expectedSet.contains(e.lower) ? 140 : 0);
                    insertTop3(e.display, sc, cjkPicks, topDisp, topScore);
                }
            } else {
                for (int i = 0, sz = snap.allWords.size(); i < sz; i++) {
                    if(snap.byLower.compact!=null && !snap.byLower.compact.all.surface(i,rawPrefix.charAt(0)))continue;
                    WordEntry e = snap.allWords.get(i);
                    if ((e.langMask & Prefs.LANG_CJK_MASK) != 0 && e.display.startsWith(rawPrefix)) {
                        int sc = e.freq + (expectedSet.contains(e.lower) ? 140 : 0);
                        insertTop3(e.display, sc, cjkPicks, topDisp, topScore);
                    }
                }
            }
            for (String td : topDisp) {
                if (cjkPicks.size() >= 3) break;
                if (td != null) cjkPicks.add(td);
            }
            List<String> list = new ArrayList<>(cjkPicks);
            while (list.size() < 3) {
                list.add(list.isEmpty() ? rawPrefix : "");
            }
            return Arrays.asList(list.get(1), list.get(0), list.get(2));
        }

        String ascii = PassportLayout.stripToAsciiLetters(lower);
        if (ascii.isEmpty()) return predictNextWords(prev2,prev1,atSentenceStart,"",false,personal);

        Set<String> picks = new LinkedHashSet<>();

        if(snap.readings!=null && (activeScriptMode==CjkEngine.SCRIPT_ZH || activeScriptMode==CjkEngine.SCRIPT_JA)) {
            String converted=snap.readings.convert(ascii,ctxLangIdx,prev1,snap.languageModels[ctxLangIdx]);
            if(converted!=null) picks.add(converted);
        }
        // 1. Expected next-word continuations matching the typed prefix
        for (String exp : expectedNext) {
            String expAscii = PassportLayout.stripToAsciiLetters(exp);
            if (exp.toLowerCase(Locale.ROOT).startsWith(lower) || (!expAscii.isEmpty() && expAscii.startsWith(ascii))) {
                picks.add(applyTypedCase(rawPrefix, formatDisplayForLang(snap,exp,ctxLangIdx,personal)));
                if (picks.size() >= 2) break;
            }
        }

        // 2. Priority whitelist / unambiguous contraction + safe non-destructive apostrophe suggestions
        String wl = lookupWhitelist(lower, ctxLangIdx, snap.langMask & Prefs.LANG_LATIN_MASK,
                knownWordMask(snap, lower) != 0);
        if (wl != null && picks.size() < 3) {
            picks.add(applyTypedCase(rawPrefix, wl));
        } else if (ctxLangIdx == 0 && picks.size() < 3) {
            if ("dune".equals(ascii)) picks.add(applyTypedCase(rawPrefix, "d'une"));
            else if ("lune".equals(ascii)) picks.add(applyTypedCase(rawPrefix, "l'une"));
            else if ("lun".equals(ascii)) picks.add(applyTypedCase(rawPrefix, "l'un"));
        }

        // 3. Single-letter accented / pronoun shortcuts (Latin languages)
        if (ctxLangIdx < 6 && lower.length() == 1 && picks.size() < 2) {
            if (ctxLangIdx == 0) {
                if (lower.charAt(0) == 'a' && !atSentenceStart) picks.add("à");
                else if (lower.charAt(0) == 'e' && picks.isEmpty()) { picks.add("est"); picks.add("é"); }
                else if (lower.charAt(0) == 'c' && picks.isEmpty()) { picks.add("c'est"); picks.add("ça"); }
            } else if (ctxLangIdx == 1 && lower.charAt(0) == 'i') {
                picks.add("I");
            } else if (ctxLangIdx == 2 && lower.charAt(0) == 'c') {
                picks.add("çok");
            }
        }

        // Context-conditioned initial completions can take the dictionary
        // fallback slot. Keep shortcuts, personal entries and the center intact.
        DialogueMemory.Match completion=null;
        if(ctxLangIdx<6 && activeScriptMode==CjkEngine.SCRIPT_LATIN && ascii.length()<=3 &&
                !atSentenceStart && picks.size()<3 && !prev1.isEmpty()) {
            ContextualLanguageModel model=snap.languageModels[ctxLangIdx];
            if(model!=null && model.supplement!=null && model.supplement.window!=null) {
                DialogueMemory memory=model.supplement.window.memory;
                if(memory!=null)completion=memory.best(history.isEmpty()?prev1:history,ascii);
            }
        }

        // 4. O(N) Top-3 scan across personal entries + base bucket
        String[] topDisp = new String[3];
        int[] topScore = {-1, -1, -1};
        String exactAccent1 = null, exactAccent2 = null;

        if(personal) synchronized (personalLock) {
            for (WordEntry pe : personalEntries.values()) {
                if (!pe.ascii.isEmpty() && pe.ascii.startsWith(ascii)) {
                    int sc = pe.freq + 90 + (pe.ascii.length() == ascii.length() ? 70 : 0)
                            + (expectedSet.contains(pe.lower) ? 160 : 0);
                    insertTop3(pe.display, sc, picks, topDisp, topScore);
                }
            }
        }

        char first = ascii.charAt(0);
        if (first >= 'a' && first <= 'z') {
            List<WordEntry> bucket = snap.byFirstLetter[first - 'a'];
            int bits=CompactWords.prefixBits(ascii),mask=CompactWords.prefixMask(ascii);
            for (int i = 0, sz = bucket.size(); i < sz; i++) {
                if(bucket instanceof CompactWords.Slice && !((CompactWords.Slice)bucket).prefix(i,bits,mask,ascii.length(),24))continue;
                WordEntry e = bucket.get(i);
                if (!e.ascii.startsWith(ascii)) continue;
                boolean isCjkEntry = (e.langMask & Prefs.LANG_CJK_MASK) != 0;
                if (!isCjkEntry && e.ascii.length() == ascii.length()
                        && !e.lower.equals(lower) && (e.langMask & ctxLangBit) != 0) {
                    String formatted = formatEntryForLang(snap, e, ctxLangIdx);
                    if (exactAccent1 == null) exactAccent1 = formatted;
                    else if (exactAccent2 == null && !formatted.equals(exactAccent1)) exactAccent2 = formatted;
                } else {
                    boolean activeCjkTarget = (ctxLangIdx >= 6) && ((e.langMask & ctxLangBit) != 0);
                    int baseF = ((e.langMask & ctxLangBit) != 0)
                            ? (e.freqIn(ctxLangIdx) + (activeCjkTarget ? 190 : 45))
                            : e.freq;
                    int exactReadBonus = (isCjkEntry && e.ascii.length() == ascii.length()) ? 95 : 0;
                    int exactWordBonus = (!isCjkEntry && e.ascii.length() == ascii.length()) ? 35 : 0;
                    // A confident longer completion can save several physical presses.
                    int saving=!isCjkEntry && e.freqIn(ctxLangIdx)>=110 ?
                            Math.min(10,Math.max(0,e.ascii.length()-ascii.length()-1)*2) : 0;
                    int sc = baseF + saving + exactReadBonus + exactWordBonus + (expectedSet.contains(e.lower) ? 160 : 0);
                    String cand = isCjkEntry
                            ? e.display
                            : applyTypedCase(rawPrefix, formatEntryForLang(snap, e, ctxLangIdx));
                    insertTop3(cand, sc, picks, topDisp, topScore);
                }
            }
        }

        // 5. Deterministic Japanese Romaji -> Hiragana / Katakana fallback
        if ((snap.langMask & Prefs.LANG_JA) != 0
                && (ctxLangIdx == 8 || activeScriptMode == CjkEngine.SCRIPT_JA)) {
            String hira = CjkEngine.romajiToHiragana(ascii);
            if (!hira.isEmpty()) {
                if(picks.size()<2) picks.add(hira);
                insertTop3(hira, 230, picks, topDisp, topScore);
                if (hira.length() >= 2) {
                    insertTop3(CjkEngine.hiraganaToKatakana(hira), 212, picks, topDisp, topScore);
                }
            }
        }

        if(ctxLangIdx<6 && picks.size()<2) {
            String alternative=Polyglot.completion(ctxLangIdx,prev1,lower);
            if(alternative!=null)picks.add(applyTypedCase(rawPrefix,alternative));
        }
        if (exactAccent1 != null && picks.size() < 2) picks.add(applyTypedCase(rawPrefix, exactAccent1));
        if (exactAccent2 != null && picks.size() < 2) picks.add(applyTypedCase(rawPrefix, exactAccent2));
        // After three letters the dictionary already has a precise prefix.
        // Require independent support from a longer phrase before replacing a slot.
        if(completion!=null && completion.confidence>=38 && (ascii.length()<3 || completion.depth>=2)
                && picks.size()<3 && !picks.isEmpty()
                && (!personal || topDisp[0]==null || !isPersonal(topDisp[0]))) {
            String candidate=applyTypedCase(rawPrefix,formatDisplayForLang(snap,completion.word,ctxLangIdx,personal));
            if(!candidate.isEmpty() && (!personal || refusalPenalty(refusalKey(prev1,rawPrefix,candidate))==0))
                picks.add(candidate);
        }
        for (String td : topDisp) {
            if (picks.size() >= 3) break;
            if (td != null) picks.add(td);
        }

        // 6. Typo-Tolerant Mid-Word Prefix & Full-Word Recovery when exact completions are sparse (< 2)
        int enabledLatin = snap.langMask & Prefs.LANG_LATIN_MASK;
        if (picks.size() < 2 && activeScriptMode == CjkEngine.SCRIPT_LATIN
                && enabledLatin != 0 && ascii.length() >= 2) {
            TypoPick fullTypo = findBestTypoCandidate(snap, lower, ascii, ctxLangIdx, ctxLangBit,
                    enabledLatin, expectedSet);
            if (fullTypo != null) {
                picks.add(applyTypedCase(rawPrefix, fullTypo.word));
            }
            if (picks.size() < 3 && ascii.length() >= 4) {
                appendFuzzyPrefixCompletions(snap, rawPrefix, ascii, ctxLangIdx, ctxLangBit,
                        enabledLatin, expectedSet, picks);
            }
        }

        if(!picks.isEmpty() && picks.size()<3 && !atSentenceStart && ascii.length()>=2 &&
                ctxLangIdx<6 && activeScriptMode==CjkEngine.SCRIPT_LATIN){
            ContextualLanguageModel lm=snap.languageModels[ctxLangIdx];
            WindowModel window=lm==null || lm.supplement==null?null:lm.supplement.window;
            if(window!=null && window.bridge!=null){
                String extra=window.bridge.completion(history.isEmpty()?prev1:history,ascii);
                if(extra!=null && (!personal || refusalPenalty(refusalKey(prev1,rawPrefix,extra))==0))
                    picks.add(applyTypedCase(rawPrefix,formatDisplayForLang(snap,extra,ctxLangIdx,personal)));
            }
        }
        List<String> list = new ArrayList<>(picks);
        while (list.size() < 3) {
            list.add(list.isEmpty() ? rawPrefix : "");
        }
        return Arrays.asList(list.get(1), list.get(0), list.get(2));
    }

    /** Surfaces 1-edit (neighbor-key or transposition) mid-word prefix completions (e.g. "keyvo" -> "keyboard"). */
    private void appendFuzzyPrefixCompletions(DictSnapshot snap, String rawPrefix, String ascii,
                                              int ctxLangIdx, int ctxLangBit, int enabledLatinMask,
                                              Set<String> expectedSet, Set<String> picks) {
        int L = ascii.length();
        int firstIdx = ascii.charAt(0) - 'a';
        if (firstIdx < 0 || firstIdx >= 26) return;

        float[] kCx = snap.keyCx;
        float[] kCy = snap.keyCy;
        boolean[] scan = new boolean[26];
        scan[firstIdx] = true;
        int sec = ascii.charAt(1) - 'a';
        if (sec >= 0 && sec < 26) scan[sec] = true;
        if (picks.isEmpty()) {
            for (int b = 0; b < 26; b++) {
                if (!scan[b] && Math.hypot(kCx[b] - kCx[firstIdx], kCy[b] - kCy[firstIdx]) <= 0.145f) {
                    scan[b] = true;
                }
            }
        }

        String[] topDisp = new String[2];
        int[] topScore = {155, 155};
        int[] diffIdx = new int[1];

        for (int b = 0; b < 26; b++) {
            if (!scan[b]) continue;
            List<WordEntry> bucket = snap.byFirstLetter[b];
            for (int i = 0, sz = bucket.size(); i < sz; i++) {
                if(bucket instanceof CompactWords.Slice && !((CompactWords.Slice)bucket).typo(i,enabledLatinMask,L+1,L+7,0,26))continue;
                WordEntry e = bucket.get(i);
                if ((e.langMask & enabledLatinMask) == 0) continue;
                int eLen = e.ascii.length();
                if (eLen <= L || eLen > L + 7) continue;
                boolean inCtx = (e.langMask & ctxLangBit) != 0;
                int baseF = inCtx ? e.freqIn(ctxLangIdx) : e.freq;
                if (baseF < 92) continue;

                int kind = classifyPrefixEdit(ascii, e.ascii, L, diffIdx);
                int bonus;
                if (kind == 1) {
                    bonus = 78;
                } else if (kind == 2) {
                    int p = diffIdx[0];
                    char ch1 = ascii.charAt(p);
                    char ch2 = e.ascii.charAt(p);
                    int c1 = ch1 - 'a';
                    int c2 = ch2 - 'a';
                    if (c1 < 0 || c1 >= 26 || c2 < 0 || c2 >= 26) continue;
                    float dist = physicalKeyDistance(c1, c2, kCx, kCy);
                    if (dist <= 0.165f) {
                        bonus = 46 + Math.round((0.165f - dist) * 320f);
                    } else if (p > 0 && isOrthographicPair(ch1, ch2)) {
                        bonus = 38;
                    } else {
                        continue;
                    }
                } else {
                    continue;
                }
                int sc = baseF + bonus + (inCtx ? 36 : 0)
                        + (expectedSet.contains(e.lower) ? 120 : 0)
                        - (eLen - L) * 4;
                String cand = applyTypedCase(rawPrefix, formatEntryForLang(snap, e, ctxLangIdx));
                if (picks.contains(cand) || cand.equals(topDisp[0]) || cand.equals(topDisp[1])) continue;
                if (sc > topScore[0]) {
                    topScore[1] = topScore[0]; topDisp[1] = topDisp[0];
                    topScore[0] = sc;          topDisp[0] = cand;
                } else if (sc > topScore[1]) {
                    topScore[1] = sc;          topDisp[1] = cand;
                }
            }
        }
        for (String td : topDisp) {
            if (picks.size() >= 3) break;
            if (td != null) picks.add(td);
        }
    }

    private static int classifyPrefixEdit(String prefix, String target, int L, int[] outDiffIdx) {
        int diff1 = -1;
        for (int i = 0; i < L; i++) {
            if (prefix.charAt(i) != target.charAt(i)) {
                diff1 = i;
                break;
            }
        }
        if (diff1 < 0) return 0;
        boolean allRest = true;
        for (int i = diff1 + 1; i < L; i++) {
            if (prefix.charAt(i) != target.charAt(i)) {
                allRest = false;
                break;
            }
        }
        if (allRest) {
            outDiffIdx[0] = diff1;
            return 2;
        }
        if (diff1 + 1 < L
                && prefix.charAt(diff1) == target.charAt(diff1 + 1)
                && prefix.charAt(diff1 + 1) == target.charAt(diff1)) {
            for (int i = diff1 + 2; i < L; i++) {
                if (prefix.charAt(i) != target.charAt(i)) return -1;
            }
            outDiffIdx[0] = diff1;
            return 1;
        }
        return -1;
    }

    private static void insertTop3(String cand, int score, Set<String> alreadyPicked, String[] topDisp, int[] topScore) {
        if (alreadyPicked.contains(cand)) return;
        if (cand.equals(topDisp[0]) || cand.equals(topDisp[1]) || cand.equals(topDisp[2])) return;
        if (score > topScore[0]) {
            topScore[2] = topScore[1]; topDisp[2] = topDisp[1];
            topScore[1] = topScore[0]; topDisp[1] = topDisp[0];
            topScore[0] = score;       topDisp[0] = cand;
        } else if (score > topScore[1]) {
            topScore[2] = topScore[1]; topDisp[2] = topDisp[1];
            topScore[1] = score;       topDisp[1] = cand;
        } else if (score > topScore[2]) {
            topScore[2] = score;       topDisp[2] = cand;
        }
    }

    public String autoFixContraction(String typed, String prev2, String prev1) {
        if (typed == null || typed.length() < 2) return null;
        final DictSnapshot snap = this.snapshot;
        int ctxLangIdx = detectContextLangIdx(snap, prev2, prev1);
        String key = typed.replace('’', '\'').toLowerCase(Locale.ROOT);
        if (ctxLangIdx == 0 && (snap.langMask & Prefs.LANG_FR) != 0) {
            return frContractions.get(key);
        }
        if (ctxLangIdx == 1 && (snap.langMask & Prefs.LANG_EN) != 0) {
            return enContractions.get(key);
        }
        return null;
    }

    private String lookupWhitelist(String lowerKey, int ctxLangIdx, int enabledLatinMask, boolean isKnownInAnyEnabled) {
        if (ctxLangIdx == 1 && (enabledLatinMask & Prefs.LANG_EN) != 0) {
            String v = enWhitelist.get(lowerKey);
            if (v != null) return v;
        } else if (ctxLangIdx == 0 && (enabledLatinMask & Prefs.LANG_FR) != 0) {
            String v = frWhitelist.get(lowerKey);
            if (v != null) return v;
        }
        if (!isKnownInAnyEnabled) {
            if ((enabledLatinMask & Prefs.LANG_EN) != 0 && ctxLangIdx != 1) {
                String v = enWhitelist.get(lowerKey);
                if (v != null) return v;
            }
            if ((enabledLatinMask & Prefs.LANG_FR) != 0 && ctxLangIdx != 0) {
                String v = frWhitelist.get(lowerKey);
                if (v != null) return v;
            }
        }
        return null;
    }

    private static int knownWordMask(DictSnapshot snap, String lower) {
        WordEntry e = snap.byLower.get(lower);
        int m = (e != null) ? (e.langMask & Prefs.LANG_LATIN_MASK) : 0;
        return m | snap.tier2.getLangMask(lower);
    }

    boolean allowShortcut(String typed,boolean consume) {
        if(!normalizeContextKey(typed).equals(suppressedAutoCorrectLower)) return true;
        if(consume) suppressedAutoCorrectLower=null;
        return false;
    }

    public void suppressAutoCorrectOnce(String rawWord) {
        if (rawWord == null) {
            this.suppressedAutoCorrectLower = null;
            this.suppressedPairLower = null;
            return;
        }
        String norm = rawWord.replace('’', '\'').toLowerCase(Locale.ROOT);
        int sp = norm.lastIndexOf(' ');
        if (sp >= 0) {
            this.suppressedPairLower = norm;
            this.suppressedAutoCorrectLower = norm.substring(sp + 1);
        } else {
            this.suppressedPairLower = null;
            this.suppressedAutoCorrectLower = norm;
        }
    }

    private static String applyTypedCase(String typed, String replacement) {
        if (replacement == null || replacement.isEmpty() || typed == null || typed.isEmpty()) {
            return replacement;
        }
        if (Character.isUpperCase(typed.charAt(0)) && Character.isLowerCase(replacement.charAt(0))) {
            // Preserve camelCase brands starting with lowercase ('iPhone', 'iPad', 'iOS', 'eBay', 'macOS')
            for (int i = 1; i < replacement.length(); i++) {
                if (Character.isUpperCase(replacement.charAt(i))) {
                    return replacement;
                }
            }
            // Preserve a dotted capital that the user or IME already supplied.
            // Locale-independent uppercasing would turn "İyi" into "Iyi" at Space.
            char initial = typed.charAt(0) == 'İ' && replacement.charAt(0) == 'i'
                    ? 'İ' : Character.toUpperCase(replacement.charAt(0));
            return initial + replacement.substring(1);
        }
        return replacement;
    }

    private static boolean isOneDeletion(String shorter, String longer) {
        int n = shorter.length();
        if (longer.length() != n + 1) return false;
        int i = 0;
        while (i < n && shorter.charAt(i) == longer.charAt(i)) {
            i++;
        }
        while (i < n && shorter.charAt(i) == longer.charAt(i + 1)) {
            i++;
        }
        return i == n;
    }

    private static boolean hasDoubleAtDeletion(String shorter, String longer) {
        int n = shorter.length();
        int i = 0;
        while (i < n && shorter.charAt(i) == longer.charAt(i)) i++;
        return (i > 0 && longer.charAt(i) == longer.charAt(i - 1))
                || (i + 1 <= n && longer.charAt(i) == longer.charAt(i + 1));
    }

    private static int classifySameLengthEdit(String s1, String s2, int[] outDiffIdx) {
        int n = s1.length();
        if (s2.length() != n) return -1;
        int diff1 = -1;
        for (int i = 0; i < n; i++) {
            if (s1.charAt(i) != s2.charAt(i)) {
                diff1 = i;
                break;
            }
        }
        if (diff1 < 0) return 0;

        boolean allRestMatch = true;
        for (int i = diff1 + 1; i < n; i++) {
            if (s1.charAt(i) != s2.charAt(i)) {
                allRestMatch = false;
                break;
            }
        }
        if (allRestMatch) {
            outDiffIdx[0] = diff1;
            return 2;
        }

        if (diff1 + 1 < n
                && s1.charAt(diff1) == s2.charAt(diff1 + 1)
                && s1.charAt(diff1 + 1) == s2.charAt(diff1)) {
            for (int i = diff1 + 2; i < n; i++) {
                if (s1.charAt(i) != s2.charAt(i)) return -1;
            }
            outDiffIdx[0] = diff1;
            return 1;
        }
        return -1;
    }

    /** Physical 29-key distance on Zinwa P26, accounting for Row-2 V and B flanking the 2-col Spacebar. */
    private static float physicalKeyDistance(int c1, int c2, float[] kCx, float[] kCy) {
        float dx = Math.abs(kCx[c1] - kCx[c2]);
        float dy = Math.abs(kCy[c1] - kCy[c2]);
        // On Row 2 (cy > 0.18), V (cx=0.35) and B (cx=0.65) sit immediately left/right of SPACE
        if (kCy[c1] > 0.18f && kCy[c2] > 0.18f && dx > 0.25f && dx < 0.35f) {
            dx = 0.135f;
        }
        return (float) Math.hypot(dx, dy);
    }

    private static boolean isVowel(char c) {
        return c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u' || c == 'y';
    }

    private static boolean isOrthographicPair(char a, char b) {
        if (isVowel(a) && isVowel(b)) return true;
        if (a > b) { char t = a; a = b; b = t; }
        return (a == 'c' && (b == 'k' || b == 's'))
                || (a == 's' && b == 'z')
                || (a == 'f' && b == 'v')
                || (a == 'g' && b == 'j')
                || (a == 'm' && b == 'n')
                || (a == 'b' && b == 'p')
                || (a == 'd' && b == 't');
    }

    /** Bounded Levenshtein + Damerau transposition distance returning 0, 1, 2, or 3 (>2). */
    private static int boundedEditDistance2(String a, String b) {
        int n = a.length(), m = b.length();
        if (Math.abs(n - m) > 2) return 3;
        int[] prev2 = new int[m + 1];
        int[] prev = new int[m + 1];
        int[] curr = new int[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;

        for (int i = 1; i <= n; i++) {
            curr[0] = i;
            int rowMin = curr[0];
            char ca = a.charAt(i - 1);
            int jMin = Math.max(1, i - 3);
            int jMax = Math.min(m, i + 3);
            if (jMin > 1) curr[jMin - 1] = 3;
            for (int j = jMin; j <= jMax; j++) {
                char cb = b.charAt(j - 1);
                int cost = (ca == cb) ? 0 : 1;
                int v = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
                if (i > 1 && j > 1 && ca == b.charAt(j - 2) && a.charAt(i - 2) == cb) {
                    v = Math.min(v, prev2[j - 2] + 1);
                }
                curr[j] = v;
                if (v < rowMin) rowMin = v;
            }
            if (jMax < m) curr[jMax + 1] = 3;
            if (rowMin > 2) return 3;
            int[] tmp = prev2;
            prev2 = prev;
            prev = curr;
            curr = tmp;
        }
        return Math.min(3, prev[m]);
    }

    private static final class TypoPick {
        final String word;
        final int score;
        final boolean determinerSplit;
        TypoPick(String word, int score) {
            this(word, score, false);
        }
        TypoPick(String word, int score, boolean determinerSplit) {
            this.word = word;
            this.score = score;
            this.determinerSplit = determinerSplit;
        }
    }

    private static int scoreTypoCandidate(WordEntry e, String ascii, int L, boolean userTypedAccents,
                                          int ctxLangIdx, int ctxLangBit, int enabledLatinMask,
                                          Set<String> expectedSet, ContextualLanguageModel lm,
                                          String p2Norm, String p1Norm,
                                          ContextualLanguageModel.WordLookup dict,
                                          float[] kCx, float[] kCy, int[] diffIdx) {
        if (!e.isPersonal && (e.langMask & enabledLatinMask) == 0) return -1;
        int eLen = e.ascii.length();
        if (L == 2) {
            if (eLen != 2 || e.lower.indexOf('\'') >= 0) return -1;
        } else if (eLen < 3 || eLen < L - 1 || eLen > L + 1) {
            return -1;
        }
        if (userTypedAccents && e.ascii.equals(e.lower)) return -1;

        boolean inCtx = e.isPersonal || ((e.langMask & ctxLangBit) != 0);
        int baseFreq = e.isPersonal ? (e.freq + 85) : (inCtx ? e.freqIn(ctxLangIdx) : e.freq);
        boolean isExpected = expectedSet.contains(e.lower);
        int lmProb = (!p1Norm.isEmpty() && inCtx && lm != null)
                ? lm.getTransitionProb(ctxLangIdx, p2Norm, p1Norm, e.lower) : 0;
        int morphFit = (!p1Norm.isEmpty() && inCtx && lm != null)
                ? lm.scoreMorphoSyntacticFit(ctxLangIdx, p2Norm, p1Norm, e.lower, dict) : 0;
        int minFreq = (L <= 2) ? 135 : ((L == 3) ? 128 : ((L == 4) ? 96 : ((L == 5) ? 78 : 64)));
        if (!e.isPersonal && !isExpected && !(lmProb >= 155 && baseFreq >= 65) && baseFreq < minFreq) return -1;

        int editBonus;
        if (eLen == L) {
            int kind = classifySameLengthEdit(ascii, e.ascii, diffIdx);
            if (kind == 1) {
                editBonus = (diffIdx[0] == 0) ? 76 : 96;
            } else if (kind == 2) {
                int p = diffIdx[0];
                char ch1 = ascii.charAt(p);
                char ch2 = e.ascii.charAt(p);
                int c1 = ch1 - 'a';
                int c2 = ch2 - 'a';
                if (c1 < 0 || c1 >= 26 || c2 < 0 || c2 >= 26) return -1;
                float dist = physicalKeyDistance(c1, c2, kCx, kCy);
                float maxNeighborDist = (L == 2) ? 0.150f : 0.175f;
                if (dist <= maxNeighborDist) {
                    int neighborBonus = Math.round((0.175f - dist) * 390f);
                    editBonus = ((p == 0) ? 34 : 54) + neighborBonus;
                } else if (L >= 5 && p > 0 && isOrthographicPair(ch1, ch2)) {
                    editBonus = 48;
                } else if (L >= 5) {
                    editBonus = 18;
                } else {
                    return -1;
                }
            } else {
                return -1;
            }
        } else if (eLen == L + 1) {
            if ((L < 4 && !isExpected && lmProb < 175) || !isOneDeletion(ascii, e.ascii)) return -1;
            boolean doubleTarget = hasDoubleAtDeletion(ascii, e.ascii);
            editBonus = ((e.ascii.charAt(0) == ascii.charAt(0)) ? 56 : 28) + (doubleTarget ? 18 : 0);
        } else if (eLen == L - 1) {
            if (L < 4 || !isOneDeletion(e.ascii, ascii)) return -1;
            boolean doubleTyped = hasDoubleAtDeletion(e.ascii, ascii);
            editBonus = (doubleTyped ? 78 : 48) - (e.ascii.charAt(0) == ascii.charAt(0) ? 0 : 18);
        } else {
            return -1;
        }

        int lmBonus = (lmProb > 0) ? Math.min(130, (lmProb * 130) / 245) : 0;
        int expBonus = isExpected ? 120 : 0;
        int ctxBonus = Math.max(expBonus, lmBonus) + ((isExpected && lmProb >= 185) ? 28 : 0);
        return baseFreq + editBonus + (inCtx ? 42 : 0) + ctxBonus + morphFit;
    }

    private TypoPick findBestTypoCandidate(DictSnapshot snap, String lower, String ascii,
                                           int ctxLangIdx, int ctxLangBit, int enabledLatinMask,
                                           Set<String> expectedSet) {
        return findBestTypoCandidate(snap, lower, ascii, ctxLangIdx, ctxLangBit, enabledLatinMask,
                expectedSet, "", "");
    }

    private TypoPick findBestTypoCandidate(DictSnapshot snap, String lower, String ascii,
                                           int ctxLangIdx, int ctxLangBit, int enabledLatinMask,
                                           Set<String> expectedSet, String p2Norm, String p1Norm) {
        int L = ascii.length();
        if (L < 2 || L > 22 || enabledLatinMask == 0) return null;
        int firstIdx = ascii.charAt(0) - 'a';
        if (firstIdx < 0 || firstIdx >= 26) return null;

        boolean userTypedAccents = !ascii.equals(lower);
        float[] kCx = snap.keyCx;
        float[] kCy = snap.keyCy;
        ContextualLanguageModel lm = this.contextLm;
        ContextualLanguageModel.WordLookup lookup = makeLookup(snap);

        boolean[] scanBuckets = new boolean[26];
        scanBuckets[firstIdx] = true;
        int secondIdx = ascii.charAt(1) - 'a';
        if (secondIdx >= 0 && secondIdx < 26) {
            scanBuckets[secondIdx] = true;
        }
        for (int b = 0; b < 26; b++) {
            if (!scanBuckets[b]) {
                float d0 = physicalKeyDistance(b, firstIdx, kCx, kCy);
                if (d0 <= 0.165f) scanBuckets[b] = true;
            }
        }

        int inputMask=computeCharMask(ascii);
        String bestTypo = null;
        boolean adaptive=Boolean.TRUE.equals(useMotor.get());
        int bestTypoScore = (L == 2) ? 215 : ((L == 3) ? 195 : ((L == 4) ? 168 : 145));
        int[] diffIdx = new int[1];

        List<WordEntry> pList;
        synchronized (personalLock) {
            pList = new ArrayList<>(personalEntries.values());
        }
        for (int i = 0; i < pList.size(); i++) {
            WordEntry pe = pList.get(i);
            int sc = scoreTypoCandidate(pe, ascii, L, userTypedAccents, ctxLangIdx, ctxLangBit,
                    enabledLatinMask, expectedSet, lm, p2Norm, p1Norm, lookup, kCx, kCy, diffIdx);
            if (sc > bestTypoScore) {
                bestTypoScore = sc;
                bestTypo = pe.display;
            }
        }

        for (int b = 0; b < 26; b++) {
            if (!scanBuckets[b]) continue;
            List<WordEntry> bucket = snap.byFirstLetter[b];
            for (int i = 0, sz = bucket.size(); i < sz; i++) {
                if(bucket instanceof CompactWords.Slice && !((CompactWords.Slice)bucket).typo(i,enabledLatinMask,L-1,L+1,inputMask,2))continue;
                WordEntry e = bucket.get(i);
                if ((e.langMask & enabledLatinMask) == 0) continue;
                int eLen = e.ascii.length();
                if (eLen < L - 1 || eLen > L + 1) continue;
                int sc = scoreTypoCandidate(e, ascii, L, userTypedAccents, ctxLangIdx, ctxLangBit,
                        enabledLatinMask, expectedSet, lm, p2Norm, p1Norm, lookup, kCx, kCy, diffIdx);
                if (adaptive && sc>bestTypoScore-25) sc+=motor.bonus(snap.layoutId,ascii,e.ascii);
                if (sc > bestTypoScore) {
                    bestTypoScore = sc;
                    bestTypo = formatEntryForLang(snap, e, ctxLangIdx);
                }
            }
        }

        // Bounded Distance-2 fallback on longer words (L >= 6) when no confident Distance-1 match exists
        if (L >= 6 && bestTypoScore < 185) {
            int typedMask = computeCharMask(ascii);
            int bestD2Score = Math.max(bestTypoScore, 162);
            for (int b = 0; b < 26; b++) {
                if (!scanBuckets[b]) continue;
                List<WordEntry> bucket = snap.byFirstLetter[b];
                for (int i = 0, sz = bucket.size(); i < sz; i++) {
                    if(bucket instanceof CompactWords.Slice && !((CompactWords.Slice)bucket).typo(i,enabledLatinMask,Math.max(5,L-2),L+2,typedMask,4))continue;
                    WordEntry e = bucket.get(i);
                    if ((e.langMask & enabledLatinMask) == 0) continue;
                    int eLen = e.ascii.length();
                    if (eLen < L - 2 || eLen > L + 2 || eLen < 5) continue;
                    if (Integer.bitCount(typedMask ^ e.charMask) > 4) continue;
                    boolean inCtx = (e.langMask & ctxLangBit) != 0;
                    int baseFreq = inCtx ? e.freqIn(ctxLangIdx) : e.freq;
                    boolean isExpected = expectedSet.contains(e.lower);
                    if (!isExpected && baseFreq < 88) continue;
                    if (boundedEditDistance2(ascii, e.ascii) == 2) {
                        int sc = baseFreq + 28 + (inCtx ? 38 : 0)
                                + (e.ascii.charAt(0) == ascii.charAt(0) ? 16 : 0)
                                + (isExpected ? 130 : 0);
                        if (sc > bestD2Score) {
                            bestD2Score = sc;
                            bestTypoScore = sc;
                            bestTypo = formatEntryForLang(snap, e, ctxLangIdx);
                        }
                    }
                }
            }
        }

        return (bestTypo != null) ? new TypoPick(bestTypo, bestTypoScore) : null;
    }

    private boolean isSeedBigramPair(int langIdx, String w1Lower, String w2Lower) {
        if (langIdx < 0 || langIdx >= Prefs.LANG_COUNT) return false;
        String[] nexts = seedNgrams[langIdx].get(w1Lower);
        if (nexts != null) {
            for (String n : nexts) {
                if (n.equalsIgnoreCase(w2Lower)
                        || PassportLayout.stripToAsciiLetters(n).equals(w2Lower)) {
                    return true;
                }
            }
        }
        return langIdx < 6 && contextLm.getTransitionProb(langIdx, "", w1Lower, w2Lower) >= 135;
    }

    private WordEntry lookupSplitPart(DictSnapshot snap, String partAscii, int ctxLangBit) {
        WordEntry exact = snap.byLower.get(partAscii);
        if (exact != null && (exact.langMask & ctxLangBit) != 0) {
            // Check if a higher-frequency accented version exists in ctxLang (e.g. "tres" -> "très")
            WordEntry acc = snap.bestByAscii.get(partAscii);
            if (acc != null && (acc.langMask & ctxLangBit) != 0
                    && acc.freqIn(firstEnabledLangIdx(ctxLangBit)) > exact.freqIn(firstEnabledLangIdx(ctxLangBit)) + 10) {
                return acc;
            }
            return exact;
        }
        WordEntry acc = snap.bestByAscii.get(partAscii);
        if (acc != null && (acc.langMask & ctxLangBit) != 0) {
            return acc;
        }
        return null;
    }

    // Productive beginnings of noun phrases. The word after a determiner
    // need not be frequent enough to appear in the small seed bigram list.
    private static boolean startsNounPhrase(int lang, String first) {
        switch (lang) {
            case 0: return "un".equals(first) || "une".equals(first) || "mon".equals(first)
                    || "ton".equals(first) || "cette".equals(first) || "votre".equals(first);
            case 1: return "the".equals(first) || "my".equals(first) || "your".equals(first)
                    || "this".equals(first) || "our".equals(first);
            case 2: return "bir".equals(first) || "bu".equals(first);
            case 3: return "ein".equals(first) || "eine".equals(first) || "mein".equals(first)
                    || "dein".equals(first);
            case 4: return "un".equals(first) || "una".equals(first) || "este".equals(first)
                    || "mi".equals(first);
            case 5: return "un".equals(first) || "una".equals(first) || "questo".equals(first)
                    || "questa".equals(first);
            default: return false;
        }
    }

    /**
     * Detects missed spaces ("thisis" -> "this is") AND Zinwa P26 V/B-for-SPACE fat-finger splits
     * ("thevbest" -> "the best", "isvnot" -> "is not", "thankbyou" -> "thank you").
     */
    private TypoPick findBestSpaceSplit(DictSnapshot snap, String ascii, int ctxLangIdx, int ctxLangBit,
                                        boolean allowDeterminer) {
        int L = ascii.length();
        if (L < 4 || L > 19 || ctxLangIdx < 0 || ctxLangIdx >= 6) return null;

        String bestSplit = null;
        int bestScore = 195;
        boolean determiner = false;
        int nextScore = 0;

        // 1. Direct missed-space split: left + right
        for (int i = 1; i < L; i++) {
            int len2 = L - i;
            String left = ascii.substring(0, i);
            String right = ascii.substring(i);
            boolean oneCharPart = (i == 1 || len2 == 1);
            if (oneCharPart) {
                if (!isSeedBigramPair(ctxLangIdx, left, right)) continue;
            }
            WordEntry e1 = lookupSplitPart(snap, left, ctxLangBit);
            if (e1 == null) continue;
            WordEntry e2 = lookupSplitPart(snap, right, ctxLangBit);
            if (e2 == null) continue;

            int f1 = e1.freqIn(ctxLangIdx);
            int f2 = e2.freqIn(ctxLangIdx);
            boolean isBi = isSeedBigramPair(ctxLangIdx, e1.lower, e2.lower)
                    || isSeedBigramPair(ctxLangIdx, left, right);
            // Only admit exact, independent words. Never strip accents, fix
            // spelling or change a mixed-case identifier to force this split.
            boolean phrase = allowDeterminer && !isBi && len2 >= 4
                    && f1 >= 155 && f2 >= 115 && left.equals(e1.lower) && right.equals(e2.lower)
                    && startsNounPhrase(ctxLangIdx, left);
            if (isBi) {
                if (f1 < 105 || f2 < 105) continue;
            } else if (!phrase) {
                if (L < 6 || i < 2 || len2 < 2 || (i == 2 && len2 == 2)) continue;
                if (f1 < 138 || f2 < 138) continue;
            }
            int sc = ((f1 + f2) / 2) + (isBi ? 135 : phrase ? 86 : 42);
            if (sc > bestScore) {
                nextScore = bestScore;
                determiner = phrase;
                bestScore = sc;
                bestSplit = formatEntryForLang(snap, e1, ctxLangIdx) + " "
                        + formatEntryForLang(snap, e2, ctxLangIdx);
            } else nextScore = Math.max(nextScore, sc);
        }

        // 2. Zinwa P26 Row-2 V / B (flanking the narrow 2-key SPACEbar!) pressed instead of SPACE
        if (L >= 5) {
            for (int i = 1; i <= L - 2; i++) {
                char mid = ascii.charAt(i);
                if (mid != 'v' && mid != 'b') continue;
                int len2 = L - 1 - i;
                String left = ascii.substring(0, i);
                String right = ascii.substring(i + 1);
                if (i == 1 && !(ctxLangIdx == 1 && "i".equals(left))) continue;
                if (len2 < 2) continue;

                WordEntry e1 = lookupSplitPart(snap, left, ctxLangBit);
                if (e1 == null) continue;
                WordEntry e2 = lookupSplitPart(snap, right, ctxLangBit);
                if (e2 == null) continue;

                int f1 = e1.freqIn(ctxLangIdx);
                int f2 = e2.freqIn(ctxLangIdx);
                boolean isBi = isSeedBigramPair(ctxLangIdx, e1.lower, e2.lower)
                        || isSeedBigramPair(ctxLangIdx, left, right);
                if (isBi) {
                    if (f1 < 105 || f2 < 105) continue;
                } else {
                    if (i < 2 || len2 < 3) continue;
                    if (f1 < 142 || f2 < 135) continue;
                }
                int sc = ((f1 + f2) / 2) + (isBi ? 128 : 48);
                if (sc > bestScore) {
                    nextScore = bestScore;
                    determiner = false;
                    bestScore = sc;
                    bestSplit = formatEntryForLang(snap, e1, ctxLangIdx) + " "
                            + formatEntryForLang(snap, e2, ctxLangIdx);
                } else nextScore = Math.max(nextScore, sc);
            }
        }

        if (determiner && bestScore - nextScore < 15) return new TypoPick(null, bestScore, true);
        return (bestSplit != null) ? new TypoPick(bestSplit, bestScore, determiner) : null;
    }

    /**
     * Fast (<0.3 ms) Physical-Keyboard Auto-Correct triggered on Space / Punctuation when enabled.
     */
    // Intensive mode can complete a nearly finished long word if the context
    // and a one-edit spelling match agree. Never replace a known word here.
    String extraCorrection(String typed,String p2,String p1,boolean start) {
        if(start || typed.length()<5 || !typed.matches("[a-z]+") || p1.isEmpty()
                || knownWordMask(snapshot,typed)!=0 || typed.equals(suppressedAutoCorrectLower)) return null;
        DictSnapshot snap=snapshot;
        int language=detectContextLangIdx(snap,p2,p1);
        for(String expected:collectExpectedContinuations(snap,p2,p1,language)) {
            String ascii=PassportLayout.stripToAsciiLetters(expected);
            if(ascii.length()>4 && ascii.startsWith(typed.substring(0,2)) && boundedEditDistance2(typed,ascii)==1)
                return expected;
        }
        return null;
    }

    public String autoCorrectWord(String typed, String prev2, String prev1, boolean atSentenceStart) {
        return autoCorrectWord(typed, prev2, prev1, atSentenceStart, true);
    }

    public String autoCorrectWord(String typed, String prev2, String prev1,
                                  boolean atSentenceStart, boolean consumeSuppression) {
        String result=spelling(typed,prev2,prev1,atSentenceStart,consumeSuppression);
        if(result==null || isPersonal(typed))return result;
        // A cross-language homograph can still need accents, punctuation
        // or case. Only veto an actual change of letters.
        if(ContextBridge.protectForeign(snapshot.langMask,prev2,prev1,typed) &&
                !PassportLayout.stripToAsciiLetters(typed.toLowerCase(Locale.ROOT)).equals(
                 PassportLayout.stripToAsciiLetters(result.toLowerCase(Locale.ROOT))))return null;
        return result;
    }

    private String spelling(String typed,String prev2,String prev1,boolean atSentenceStart,boolean consumeSuppression) {
        if (!ready || typed == null || typed.isEmpty()) return null;
        if (activeScriptMode != CjkEngine.SCRIPT_LATIN || CjkEngine.containsCjkOrHangul(typed)) return null;

        final DictSnapshot snap = this.snapshot;
        int enabledLatinMask = snap.langMask & Prefs.LANG_LATIN_MASK;
        if (enabledLatinMask == 0) return null;

        int letterCount = 0;
        boolean allUpper = true;
        for (int i = 0; i < typed.length(); i++) {
            char ch = typed.charAt(i);
            if (Character.isLetter(ch)) {
                letterCount++;
                if (!Character.isUpperCase(ch)) allUpper = false;
            } else if (ch == '\'' || ch == '’' || ch == '-') {
                if (i == 0 || i == typed.length() - 1) return null;
            } else {
                return null;
            }
        }
        if (letterCount == 0 || (letterCount >= 2 && allUpper)) return null;

        String normTyped = typed.replace('’', '\'');
        String lower = normTyped.toLowerCase(Locale.ROOT);
        String sup = this.suppressedAutoCorrectLower;
        if (sup != null && sup.equals(lower)) {
            if (consumeSuppression) this.suppressedAutoCorrectLower = null;
            return null;
        } else if (consumeSuppression && sup != null) {
            this.suppressedAutoCorrectLower = null;
        }

        int ctxLangIdx = detectContextLangIdx(snap, prev2, prev1);
        if (ctxLangIdx >= 6 || (enabledLatinMask & (1 << ctxLangIdx)) == 0) {
            ctxLangIdx = firstEnabledLangIdx(enabledLatinMask);
        }
        int ctxLangBit = (1 << ctxLangIdx);

        if (Polyglot.protectedToken(typed) || isPersonal(typed) && normTyped.length()==1) return null;
        if (!isPersonal(typed)) {
            String form=Polyglot.word(ctxLangIdx, enabledLatinMask, prev1==null?"":prev1, lower);
            if(form!=null) {
                String target=applyTypedCase(typed,form);
                if(ctxLangIdx==2 && typed.startsWith("I") && form.startsWith("i")) target="İ"+form.substring(1);
                return target.equals(typed) ? null : target;
            }
        }
        if (normTyped.length() == 1) {
            if ("i".equals(normTyped) && (enabledLatinMask & Prefs.LANG_EN) != 0
                    && (ctxLangIdx == 1 || enabledLatinMask == Prefs.LANG_EN)) {
                return "I";
            }
            if ("a".equals(normTyped) && !atSentenceStart && ctxLangIdx == 0
                    && (enabledLatinMask & Prefs.LANG_FR) != 0) {
                String p1 = normalizeContextKey(cleanToken(prev1));
                if (!p1.isEmpty()) {
                    if ("tu".equals(p1)) {
                        return "as";
                    }
                    if (FR_PREPOSITION_A_TRIGGERS.contains(p1)) {
                        return "à";
                    }
                    List<String> exp = collectExpectedContinuations(snap, prev2, prev1, 0);
                    if (exp.contains("à") && !exp.contains("a")) {
                        return "à";
                    }
                }
            }
            return null;
        }

        // 1. User's personal "Mes Mots" dictionary always wins
        synchronized (personalLock) {
            WordEntry peExact = personalEntries.get(lower);
            if (peExact != null) {
                return peExact.display.equals(typed) ? null : applyTypedCase(typed, peExact.display);
            }
        }

        // 2. Protected slang / tech abbreviations (never mangled!)
        if (PROTECTED_SLANG.contains(lower)) {
            return null;
        }

        if (!atSentenceStart && (enabledLatinMask & Prefs.LANG_EN) != 0) {
            String subject = normalizeContextKey(prev1);
            // Y is far from T on QWERTZ. Don't discard this strong continuation by geometry.
            if ("thank".equals(subject) && "tou".equals(lower)) return applyTypedCase(typed, "you");
            if (("dont".equals(lower) || "don't".equals(lower))
                    && ("he".equals(subject) || "she".equals(subject) || "it".equals(subject))) {
                return applyTypedCase(typed, "doesn't");
            }
        }

        // 3. Priority Whitelist (contractions, common fused words, notorious spelling traps)
        int knownMask = knownWordMask(snap, lower);
        String wl = lookupWhitelist(lower, ctxLangIdx, enabledLatinMask, knownMask != 0);
        if (wl != null) {
            if (!atSentenceStart && wl.indexOf(' ') < 0 && wl.indexOf('\'') < 0) {
                String p1Wl = normalizeContextKey(cleanToken(prev1));
                if (!p1Wl.isEmpty()) {
                    String p2Wl = normalizeContextKey(cleanToken(prev2));
                    String wlLow = wl.toLowerCase(Locale.ROOT);
                    String postGram = contextLm.checkContextualRealWordOrGrammar(
                            ctxLangIdx, wl, wlLow, p2Wl, p1Wl, false, makeLookup(snap));
                    if (postGram != null && !postGram.isEmpty()) {
                        wl = postGram;
                    }
                }
            }
            String out = applyTypedCase(typed, wl);
            return out.equals(typed) ? null : out;
        }

        // 4. Intra-word apostrophes ('s possessives & FR/IT elisions l'/d'/qu'/j') and hyphens
        int aposIdx = lower.indexOf('\'');
        if (aposIdx > 0 && aposIdx < lower.length() - 1) {
            if ((knownMask & ctxLangBit) != 0) {
                if ("i'".equals(lower.substring(0, 2)) && Character.isLowerCase(typed.charAt(0))
                        && (enabledLatinMask & Prefs.LANG_EN) != 0) {
                    return "I" + typed.substring(1);
                }
                return null;
            }
            // English possessive "'s" (e.g. "friend's" valid, "freind's" -> "friend's", "monday's" -> "Monday's")
            if (lower.endsWith("'s") && lower.length() >= 4 && (enabledLatinMask & Prefs.LANG_EN) != 0) {
                String rawStem = typed.substring(0, typed.length() - 2);
                String rawSuffix = typed.substring(typed.length() - 2);
                String stemLower = lower.substring(0, lower.length() - 2);
                if ((knownWordMask(snap, stemLower) & enabledLatinMask) != 0) {
                    String casedStem = formatDisplayForLang(snap, stemLower, ctxLangIdx);
                    String finalStem = applyTypedCase(rawStem, casedStem);
                    return finalStem.equals(rawStem) ? null : (finalStem + rawSuffix);
                }
                if (!atSentenceStart && Character.isUpperCase(rawStem.charAt(0))) {
                    return null; // Proper name possessive like "Irfan's"
                }
                String fixedStem = autoCorrectWord(rawStem, prev2, prev1, atSentenceStart, false);
                if (fixedStem != null && fixedStem.indexOf(' ') < 0) {
                    return fixedStem + rawSuffix;
                }
                return null;
            }
            // French / Italian elision prefix ("l'ecole" -> "l'école", "d'apres" -> "d'après", "l'ami" -> valid)
            String headLower = lower.substring(0, aposIdx + 1);
            if (ELISION_PREFIXES.contains(headLower)) {
                String rawHead = typed.substring(0, aposIdx + 1);
                String rawTail = typed.substring(aposIdx + 1);
                String fixedTail = autoCorrectWord(rawTail, prev1, headLower, false, false);
                if (fixedTail != null && fixedTail.indexOf(' ') < 0) {
                    return rawHead + fixedTail;
                }
                return null;
            }
            return null;
        }

        int hyphIdx = lower.indexOf('-');
        if (hyphIdx > 0 && hyphIdx < lower.length() - 1) {
            if ((knownMask & enabledLatinMask) != 0) return null;
            if (lower.indexOf('-', hyphIdx + 1) < 0) {
                String p1 = typed.substring(0, hyphIdx);
                String p2 = typed.substring(hyphIdx + 1);
                String f1 = autoCorrectWord(p1, prev2, prev1, atSentenceStart, false);
                String f2 = autoCorrectWord(p2, prev1, p1, false, false);
                if ((f1 != null && f1.indexOf(' ') < 0) || (f2 != null && f2.indexOf(' ') < 0)) {
                    String out = ((f1 != null && f1.indexOf(' ') < 0) ? f1 : p1)
                            + "-" + ((f2 != null && f2.indexOf(' ') < 0) ? f2 : p2);
                    return out.equals(typed) ? null : out;
                }
            }
            return null;
        }

        String ascii = PassportLayout.stripToAsciiLetters(lower);
        int L = ascii.length();
        if (L < 2 || L > 22) return null;

        // 5. Full 150k+ Tier-1 + Tier-2 Validity Check + Contextual Real-Word / Morpho-Syntactic Agreement + Casing
        String p1Norm = atSentenceStart ? "" : normalizeContextKey(cleanToken(prev1));
        String p2Norm = atSentenceStart ? "" : normalizeContextKey(cleanToken(prev2));
        WordEntry existing = snap.byLower.get(lower);
        if ((knownMask & ctxLangBit) != 0) {
            if (!atSentenceStart && !p1Norm.isEmpty()) {
                String gramFix = contextLm.checkContextualRealWordOrGrammar(
                        ctxLangIdx, typed, lower, p2Norm, p1Norm, false, makeLookup(snap));
                if (gramFix != null && !gramFix.equalsIgnoreCase(typed)) {
                    String out = applyTypedCase(typed, gramFix);
                    if (!out.equals(typed)) return out;
                }
            }
            if (existing != null) {
                String canonical = formatEntryForLang(snap, existing, ctxLangIdx);
                if (!canonical.equals(lower) && typed.equals(lower)) {
                    return canonical; // e.g. "monday" -> "Monday", "iphone" -> "iPhone", DE "haus" -> "Haus"
                }
            } else if ((snap.tier2.getCasedMask(lower) & ctxLangBit) != 0 && typed.equals(lower)) {
                String cased = snap.tier2.cased(lower);
                if (cased != null) return cased;
            }
            return null;
        }

        // Keep function words across switches after foreign nouns, greetings and borrowed terms.
        if ((knownMask & enabledLatinMask & Prefs.LANG_FR) != 0
                && Set.of("le", "la", "les", "ce", "ces", "des", "un", "une", "du", "je", "on", "il").contains(lower)) return null;
        // An unknown token after a greeting is often a name. Avoid fuzzy substitution.
        if (knownMask == 0 && L >= 3 && Set.of("hello", "hi", "thanks", "merci", "salut", "bonjour",
                "hey", "merhaba").contains(p1Norm)) return null;
        List<String> expectedNext = atSentenceStart
                ? Collections.emptyList()
                : collectExpectedContinuations(snap, prev2, prev1, ctxLangIdx);
        Set<String> expectedSet = expectedNext.isEmpty() ? Collections.emptySet() : new LinkedHashSet<>(expectedNext);

        int firstIdx = ascii.charAt(0) - 'a';
        if (firstIdx < 0 || firstIdx >= 26) return null;

        // 6. Missing-Accent Restoration across Personal + Tier-1 + Tier-2
        String bestAccent = null;
        int bestAccentScore = -1;
        synchronized (personalLock) {
            for (WordEntry pe : personalEntries.values()) {
                if (pe.ascii.equals(ascii) && !pe.lower.equals(lower)) {
                    int sc = pe.freq + 260 + (expectedSet.contains(pe.lower) ? 140 : 0);
                    if (sc > bestAccentScore) {
                        bestAccentScore = sc;
                        bestAccent = pe.display;
                    }
                }
            }
        }
        ContextualLanguageModel.WordLookup lookup = makeLookup(snap);
        List<WordEntry> primaryBucket = snap.byFirstLetter[firstIdx];
        int accentBits=CompactWords.prefixBits(ascii),accentMask=CompactWords.prefixMask(ascii);
        for (int i = 0, sz = primaryBucket.size(); i < sz; i++) {
            if(primaryBucket instanceof CompactWords.Slice && !((CompactWords.Slice)primaryBucket)
                    .prefix(i,accentBits,accentMask,L,L))continue;
            WordEntry e = primaryBucket.get(i);
            if ((e.langMask & enabledLatinMask) == 0 || !e.ascii.equals(ascii) || e.lower.equals(lower)) continue;
            boolean inCtxLang = (e.langMask & ctxLangBit) != 0;
            if (knownMask != 0 && !inCtxLang) continue;
            int f = inCtxLang ? e.freqIn(ctxLangIdx) : e.freq;
            if (f < 72 && !(inCtxLang && ctxLangIdx == 2 && L >= 7 && f >= 60)) continue;
            if (existing != null && f <= existing.freq) continue;
            int morphBonus = (!atSentenceStart && !p1Norm.isEmpty() && inCtxLang)
                    ? contextLm.scoreMorphoSyntacticFit(ctxLangIdx, p2Norm, p1Norm, e.lower, lookup) : 0;
            int sc = f + (inCtxLang ? 95 : 0) + (expectedSet.contains(e.lower) ? 150 : 0) + morphBonus;
            if (sc > bestAccentScore) {
                bestAccentScore = sc;
                bestAccent = formatEntryForLang(snap, e, ctxLangIdx);
            }
        }
        if (bestAccent == null) {
            Tier2Accent t2a = snap.tier2.lookup(ascii,null);
            if (t2a != null && (t2a.langMask & enabledLatinMask) != 0) {
                boolean inCtx = (t2a.langMask & ctxLangBit) != 0;
                if ((knownMask == 0 || inCtx) && (t2a.freq >= 70 || (ctxLangIdx == 2 && inCtx && knownMask == 0))) {
                    bestAccent = t2a.display;
                }
            }
        }
        if (bestAccent != null) {
            if (!atSentenceStart && !p1Norm.isEmpty() && bestAccent.indexOf(' ') < 0) {
                String aLow = bestAccent.replace('’', '\'').toLowerCase(Locale.ROOT);
                String postGram = contextLm.checkContextualRealWordOrGrammar(
                        ctxLangIdx, bestAccent, aLow, p2Norm, p1Norm, false, lookup);
                if (postGram != null && !postGram.isEmpty()) {
                    bestAccent = postGram;
                }
            }
            String out = applyTypedCase(typed, bestAccent);
            return out.equals(typed) ? null : out;
        }

        // Valid word in another enabled Latin language -> preserve bilingual code-switching on content words (L >= 4)
        // and at sentence start, while still fixing 2-3 char mid-sentence slips ("this si" -> "this is", "je be" -> "je ne")!
        if ((knownMask & enabledLatinMask) != 0) {
            if (!atSentenceStart && L <= 3 && prev1 != null && !prev1.trim().isEmpty()) {
                TypoPick intraCtx = findBestTypoCandidate(snap, lower, ascii, ctxLangIdx, ctxLangBit,
                        ctxLangBit, expectedSet, p2Norm, p1Norm);
                if (intraCtx != null && intraCtx.score >= 275 && !intraCtx.word.equalsIgnoreCase(typed)) {
                    String out = applyTypedCase(typed, intraCtx.word);
                    if (!out.equals(typed)) return out;
                }
            }
            if (existing != null && typed.equals(lower)) {
                String canonical = formatEntryForLang(snap, existing, ctxLangIdx);
                if (!canonical.equals(lower)) return canonical;
            }
            return null;
        }

        // Do not fuzz-substitute words intentionally capitalized mid-sentence (likely Proper Nouns / Names!)
        if (!atSentenceStart && Character.isUpperCase(typed.charAt(0))) {
            return null;
        }

        // 7. Compare Missing-Space / V-B-for-Space Split against Calibrated Distance-1/2 + Morpho-Syntactic Typo Candidate
        boolean simpleCase = ascii.equals(lower) &&
                typed.regionMatches(1, lower, 1, typed.length() - 1);
        TypoPick splitPick = findBestSpaceSplit(snap, ascii, ctxLangIdx, ctxLangBit, simpleCase);
        if (splitPick != null && splitPick.word == null) return null;
        TypoPick typoPick = findBestTypoCandidate(snap, lower, ascii, ctxLangIdx, ctxLangBit,
                enabledLatinMask, expectedSet, p2Norm, p1Norm);

        String winner = null;
        if (splitPick != null && typoPick != null) {
            int splitBonus=Boolean.TRUE.equals(useMotor.get()) ? motor.bonus(snap.layoutId,ascii,splitPick.word) : 0;
            // If spelling and a newly inferred word boundary are equally
            // plausible, keep the literal input instead of guessing on Space.
            if (splitPick.determinerSplit && Math.abs(typoPick.score - splitPick.score - splitBonus) < 15)
                return null;
            winner = (typoPick.score >= splitPick.score + splitBonus - 15) ? typoPick.word : splitPick.word;
        } else if (typoPick != null) {
            winner = typoPick.word;
        } else if (splitPick != null) {
            winner = splitPick.word;
        }

        if (winner != null && !winner.equalsIgnoreCase(typed)) {
            // Also apply morpho-syntactic inflection agreement if winner itself is a verb/noun stem needing agreement!
            if (!atSentenceStart && !p1Norm.isEmpty() && winner.indexOf(' ') < 0) {
                String wLow = winner.replace('’', '\'').toLowerCase(Locale.ROOT);
                String postGram = contextLm.checkContextualRealWordOrGrammar(
                        ctxLangIdx, winner, wLow, p2Norm, p1Norm, false, makeLookup(snap));
                if (postGram != null && !postGram.isEmpty()) {
                    winner = postGram;
                }
            }
            String out = applyTypedCase(typed, winner);
            return out.equals(typed) ? null : out;
        }
        return null;
    }

    /**
     * 2-Word Sliding-Window Lookahead Retro-Correction:
     * Revises (rawPrev1 + " " + effectiveCurr) once the second word resolves ambiguity
     * (e.g. "a côté" -> "à côté", "des que" -> "dès que", "c est" -> "c'est",
     * "its working" -> "it's working", "your welcome" -> "you're welcome", "a apple" -> "an apple").
     */
    public String retroCorrectTwoWords(String prev2, String rawPrev1, String effectiveCurr, boolean prev1AtSentenceStart) {
        return retroCorrectTwoWords(prev2, rawPrev1, effectiveCurr, prev1AtSentenceStart, true);
    }

    public String retroCorrectTwoWords(String prev2, String rawPrev1, String effectiveCurr,
                                       boolean prev1AtSentenceStart, boolean consumeSuppression) {
        if (!ready || rawPrev1 == null || rawPrev1.isEmpty() || effectiveCurr == null || effectiveCurr.isEmpty()) {
            return null;
        }
        if (activeScriptMode != CjkEngine.SCRIPT_LATIN) return null;
        final DictSnapshot snap = this.snapshot;
        int enabledLatinMask = snap.langMask & Prefs.LANG_LATIN_MASK;
        if (enabledLatinMask == 0) return null;

        String p1Lower = rawPrev1.replace('’', '\'').toLowerCase(Locale.ROOT);
        String cLower = effectiveCurr.replace('’', '\'').toLowerCase(Locale.ROOT);
        String pairLower = p1Lower + " " + cLower;
        String supPair = this.suppressedPairLower;
        if (supPair != null && supPair.equals(pairLower)) {
            if (consumeSuppression) this.suppressedPairLower = null;
            return null;
        } else if (consumeSuppression && supPair != null) {
            this.suppressedPairLower = null;
        }
        synchronized (personalLock) {
            if (personalEntries.containsKey(p1Lower) || personalEntries.containsKey(cLower)) return null;
        }

        int ctxLangIdx = detectContextLangIdx(snap,
                (prev2 != null && !prev2.isEmpty()) ? prev2 : rawPrev1, effectiveCurr);
        if (ctxLangIdx >= 6 || (enabledLatinMask & (1 << ctxLangIdx)) == 0) {
            ctxLangIdx = firstEnabledLangIdx(enabledLatinMask);
        }
        String p2Norm = normalizeContextKey(cleanToken(prev2));
        if((enabledLatinMask & Prefs.LANG_FR)!=0 && p1Lower.equals("a")
                && (cLower.equals("demain") || cLower.equals("bientôt"))
                && Set.of("merci","salut","ok","abi","bro","team","ciao","bye").contains(p2Norm))
            return Polyglot.capitalize(rawPrev1,"à")+" "+effectiveCurr;
        String local=Polyglot.pair(ctxLangIdx,p2Norm,rawPrev1,effectiveCurr);
        if(local!=null) return local;
        String res = contextLm.checkTwoWordRetroCorrection(
                ctxLangIdx, p2Norm, rawPrev1, effectiveCurr, prev1AtSentenceStart, makeLookup(snap));
        if (res == null) {
            res = contextLm.checkUnambiguousSplitContraction(enabledLatinMask, rawPrev1, effectiveCurr);
        }
        return res;
    }

    boolean plausibleInfinitiveEdit(String typed, String proposal) {
        ContextualLanguageModel.WordLookup lex = makeLookup(snapshot);
        String raw = normalizeContextKey(typed);
        String inf = normalizeContextKey(proposal);
        // Under a hypothetical auxiliary, a common noun must beat a rare derived infinitive.
        return ContextualLanguageModel.isInfinitive(inf, lex)
                && lex.getFreqInLang(inf, 0) >= lex.getFreqInLang(raw, 0);
    }

    boolean isFrenchInfinitive(String word) {
        return ContextualLanguageModel.isInfinitive(normalizeContextKey(word), makeLookup(snapshot));
    }

    boolean isPersonal(String word) {
        synchronized (personalLock) { return personalEntries.containsKey(normalizeContextKey(word)); }
    }

    /** Upgrades clause-final words where a following noun is impossible (e.g. "Tu es la?" / "Il est la." -> "là"). */
    public String checkClauseFinalUpgrade(String effectiveWord, String prev2, String prev1) {
        if (!ready || effectiveWord == null || !"la".equalsIgnoreCase(effectiveWord)) return null;
        final DictSnapshot snap = this.snapshot;
        if ((snap.langMask & Prefs.LANG_FR) == 0) return null;
        int ctxLangIdx = detectContextLangIdx(snap, prev2, prev1);
        if (ctxLangIdx != 0) return null;
        String p1Norm = normalizeContextKey(cleanToken(prev1));
        if (ContextualLanguageModel.FR_PRESENCE_VERBS_BEFORE_LA.contains(p1Norm)) {
            return applyTypedCase(effectiveWord, "là");
        }
        return null;
    }

    /** Returns the best active language index (0..8) to advertise to Android's InputMethodSubtype / SpellChecker. */
    public int getPreferredSpellLangIdx(Context ctx) {
        int mask = snapshot.langMask;
        if (mask == 0) mask = Prefs.getEnabledLangsMask(ctx);
        int last = this.lastDetectedLangIdx;
        if (last >= 0 && last < Prefs.LANG_COUNT && (mask & (1 << last)) != 0) {
            return last;
        }
        String sysLang = Locale.getDefault().getLanguage();
        if (sysLang != null) {
            int sysIdx = langCodeToIdx(sysLang);
            if (sysIdx >= 0 && (mask & (1 << sysIdx)) != 0) {
                return sysIdx;
            }
        }
        return firstEnabledLangIdx(mask);
    }

    /**
     * Simultaneous multilingual word validator for P26SpellCheckerService:
     * Recognizes words across ALL user-enabled dictionaries (131k-165k/lang), personal "Mes Mots",
     * contractions/elisions, compound hyphens, and protected chat/tech slang without false red underlines.
     */
    public boolean isSpellCheckValidWord(String rawWord) {
        if (!ready || rawWord == null || rawWord.length() <= 1) return true;
        if (CjkEngine.containsCjkOrHangul(rawWord)) return true;

        int letters = 0;
        boolean allUpper = true;
        for (int i = 0, n = rawWord.length(); i < n; i++) {
            char c = rawWord.charAt(i);
            if (Character.isDigit(c) || c == '@' || c == '/' || c == '.') return true;
            if (Character.isLetter(c)) {
                letters++;
                if (!Character.isUpperCase(c)) allUpper = false;
            } else if (c != '\'' && c != '’' && c != '-') {
                return true;
            }
        }
        if (letters <= 1 || allUpper) return true;

        final DictSnapshot snap = this.snapshot;
        int activeLatin = snap.langMask & Prefs.LANG_LATIN_MASK;
        if (activeLatin == 0) return true;

        String norm = rawWord.replace('’', '\'');
        String lower = norm.toLowerCase(Locale.ROOT);

        synchronized (personalLock) {
            if (personalEntries.containsKey(lower)) return true;
        }
        if (PROTECTED_SLANG.contains(lower)) return true;
        if ((knownWordMask(snap, lower) & activeLatin) != 0) return true;

        int apos = lower.indexOf('\'');
        if (apos > 0 && apos < lower.length() - 1) {
            if (lower.endsWith("'s") && lower.length() >= 4 && (activeLatin & Prefs.LANG_EN) != 0) {
                String stem = lower.substring(0, lower.length() - 2);
                if ((knownWordMask(snap, stem) & activeLatin) != 0
                        || Character.isUpperCase(norm.charAt(0))) {
                    return true;
                }
            }
            String head = lower.substring(0, apos + 1);
            if (ELISION_PREFIXES.contains(head)) {
                String tail = lower.substring(apos + 1);
                if (isSpellCheckValidWord(tail)) return true;
            }
        }

        int hyph = lower.indexOf('-');
        if (hyph > 0 && hyph < lower.length() - 1) {
            String[] parts = norm.split("-");
            boolean allValid = true;
            for (String p : parts) {
                if (!p.isEmpty() && !isSpellCheckValidWord(p)) {
                    allValid = false;
                    break;
                }
            }
            if (allValid) return true;
        }
        return false;
    }

    /** Produces up to maxSuggestions replacement candidates for Android's tap-to-correct spellchecker popup. */
    public String[] suggestSpellCheck(String rawWord, int maxSuggestions) {
        if (!ready || rawWord == null || rawWord.isEmpty() || maxSuggestions <= 0) {
            return new String[0];
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String direct = autoCorrectWord(rawWord, "", "", false, false);
        if (direct != null && !direct.isEmpty() && !direct.equals(rawWord)) {
            out.add(direct);
        }
        if (out.size() < maxSuggestions) {
            List<String> prefs = predictPrefix(rawWord, "", "", false);
            int[] order = {1, 0, 2};
            for (int idx : order) {
                if (out.size() >= maxSuggestions) break;
                if (idx < prefs.size()) {
                    String c = prefs.get(idx);
                    if (c != null && !c.isEmpty() && !c.equals(rawWord)) {
                        out.add(c);
                    }
                }
            }
        }
        return out.toArray(new String[0]);
    }

    public String getActiveLangsSummary() {
        StringBuilder sb = new StringBuilder();
        int m = snapshot.langMask;
        for (int i = 0; i < Prefs.LANG_COUNT; i++) {
            if ((m & (1 << i)) != 0) {
                if (sb.length() > 0) sb.append("+");
                sb.append(Prefs.LANG_CODES[i].toUpperCase(Locale.ROOT));
            }
        }
        return sb.length() > 0 ? sb.toString() : "FR";
    }
}
