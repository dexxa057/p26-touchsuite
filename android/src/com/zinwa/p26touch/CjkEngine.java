package com.zinwa.p26touch;

import java.util.HashMap;
import java.util.Map;

/**
 * Native CJK Input Engine for physical 29-key keyboards (Zinwa P26 / BlackBerry Passport):
 *   1. Korean 2-Bulsik (두벌식) real-time Hangul syllable automaton (U+AC00..U+D7A3) + Jamo backspace
 *   2. Japanese Hepburn / Kunrei-shiki Romaji -> Hiragana & Katakana deterministic converter
 *   3. CJK script classification & space-suppression rules (Chinese Hanzi & Japanese Kana/Kanji)
 */
public final class CjkEngine {

    // Active physical-keyboard input script modes
    public static final int SCRIPT_LATIN = 0; // ABC (Multilingual Latin + Pinyin/Romaji/Korean swipe & predictions)
    public static final int SCRIPT_ZH    = 1; // 拼  (Chinese Pinyin: Space commits top Hanzi candidate)
    public static final int SCRIPT_KO    = 2; // 한  (Korean 2-Bulsik: live Hangul Jamo composition)
    public static final int SCRIPT_JA    = 3; // あ  (Japanese Romaji: live Kana/Kanji + Space commits candidate)

    private CjkEngine() {}

    public static String scriptShortBadge(int scriptMode) {
        switch (scriptMode) {
            case SCRIPT_ZH: return "拼";
            case SCRIPT_KO: return "한";
            case SCRIPT_JA: return "あ";
            default:        return "ABC";
        }
    }

    public static String scriptToastLabel(android.content.Context ctx, int scriptMode) {
        if (ctx != null) {
            switch (scriptMode) {
                case SCRIPT_ZH: return ctx.getString(R.string.toast_script_zh);
                case SCRIPT_KO: return ctx.getString(R.string.toast_script_ko);
                case SCRIPT_JA: return ctx.getString(R.string.toast_script_ja);
                default:        return ctx.getString(R.string.toast_script_latin);
            }
        }
        return scriptToastLabel(scriptMode);
    }

    public static String scriptToastLabel(int scriptMode) {
        switch (scriptMode) {
            case SCRIPT_ZH: return "Saisie : 🇨🇳 Pinyin (中文)";
            case SCRIPT_KO: return "Saisie : 🇰🇷 Hangul 2-Bulsik (한국어)";
            case SCRIPT_JA: return "Saisie : 🇯🇵 Romaji → Kana/Kanji (日本語)";
            default:        return "Saisie : ABC Multilingue";
        }
    }

    public static boolean isHanzi(int cp) {
        return (cp >= 0x4E00 && cp <= 0x9FFF) || (cp >= 0x3400 && cp <= 0x4DBF);
    }

    public static boolean isKana(int cp) {
        return (cp >= 0x3040 && cp <= 0x309F) || (cp >= 0x30A0 && cp <= 0x30FF);
    }

    public static boolean isHangul(int cp) {
        return (cp >= 0xAC00 && cp <= 0xD7A3) || (cp >= 0x3131 && cp <= 0x3163);
    }

    public static boolean containsCjkOrHangul(CharSequence s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); ) {
            int cp = Character.codePointAt(s, i);
            if (isHanzi(cp) || isKana(cp) || isHangul(cp)) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    public static boolean containsHangul(CharSequence s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); ) {
            int cp = Character.codePointAt(s, i);
            if (isHangul(cp)) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    public static boolean containsKana(CharSequence s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); ) {
            int cp = Character.codePointAt(s, i);
            if (isKana(cp)) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    public static boolean containsHanzi(CharSequence s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); ) {
            int cp = Character.codePointAt(s, i);
            if (isHanzi(cp)) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    /** Chinese & Japanese do not insert spaces after words; Latin & Korean do. */
    public static boolean needsTrailingSpace(String word) {
        if (word == null || word.isEmpty()) return true;
        if (word.endsWith("'") || word.endsWith("’")) return false;
        int lastCp = Character.codePointBefore(word, word.length());
        if (isHanzi(lastCp) || isKana(lastCp)) return false;
        return true;
    }

    // =========================================================================
    // 1. JAPANESE ROMAJI -> HIRAGANA / KATAKANA DETERMINISTIC CONVERTER
    // =========================================================================

    private static final Map<String, String> ROMAJI_TABLE = new HashMap<>(180);
    static {
        String[][] pairs = {
            {"a","あ"},{"i","い"},{"u","う"},{"e","え"},{"o","お"},
            {"ka","か"},{"ki","き"},{"ku","く"},{"ke","け"},{"ko","こ"},
            {"kya","きゃ"},{"kyu","きゅ"},{"kyo","きょ"},
            {"sa","さ"},{"shi","し"},{"si","し"},{"su","す"},{"se","せ"},{"so","そ"},
            {"sha","しゃ"},{"shu","しゅ"},{"sho","しょ"},{"sya","しゃ"},{"syu","しゅ"},{"syo","しょ"},
            {"ta","た"},{"chi","ち"},{"ti","ち"},{"tsu","つ"},{"tu","つ"},{"te","て"},{"to","と"},
            {"cha","ちゃ"},{"chu","ちゅ"},{"cho","ちょ"},{"tya","ちゃ"},{"tyu","ちゅ"},{"tyo","ちょ"},
            {"tsa","つぁ"},{"tsi","つぃ"},{"tse","つぇ"},{"tso","つぉ"},{"thi","てぃ"},
            {"na","な"},{"ni","に"},{"nu","ぬ"},{"ne","ね"},{"no","の"},
            {"nya","にゃ"},{"nyu","にゅ"},{"nyo","にょ"},
            {"ha","は"},{"hi","ひ"},{"fu","ふ"},{"hu","ふ"},{"he","へ"},{"ho","ほ"},
            {"hya","ひゃ"},{"hyu","ひゅ"},{"hyo","ひょ"},
            {"fa","ふぁ"},{"fi","ふぃ"},{"fe","ふぇ"},{"fo","ふぉ"},
            {"ma","ま"},{"mi","み"},{"mu","む"},{"me","め"},{"mo","も"},
            {"mya","みゃ"},{"myu","みゅ"},{"myo","みょ"},
            {"ya","や"},{"yu","ゆ"},{"yo","よ"},
            {"ra","ら"},{"ri","り"},{"ru","る"},{"re","れ"},{"ro","ろ"},
            {"rya","りゃ"},{"ryu","りゅ"},{"ryo","りょ"},
            {"la","ら"},{"li","り"},{"lu","る"},{"le","れ"},{"lo","ろ"},
            {"wa","わ"},{"wi","うぃ"},{"we","うぇ"},{"wo","を"},
            {"ga","が"},{"gi","ぎ"},{"gu","ぐ"},{"ge","げ"},{"go","ご"},
            {"gya","ぎゃ"},{"gyu","ぎゅ"},{"gyo","ぎょ"},
            {"za","ざ"},{"ji","じ"},{"zi","じ"},{"zu","ず"},{"ze","ぜ"},{"zo","ぞ"},
            {"ja","じゃ"},{"ju","じゅ"},{"jo","じょ"},{"jya","じゃ"},{"jyu","じゅ"},{"jyo","じょ"},
            {"zya","じゃ"},{"zyu","じゅ"},{"zyo","じょ"},
            {"da","だ"},{"di","ぢ"},{"du","づ"},{"de","で"},{"do","ど"},{"dhi","でぃ"},
            {"ba","ば"},{"bi","び"},{"bu","ぶ"},{"be","べ"},{"bo","ぼ"},
            {"bya","びゃ"},{"byu","びゅ"},{"byo","びょ"},
            {"pa","ぱ"},{"pi","ぴ"},{"pu","ぷ"},{"pe","ぺ"},{"po","ぽ"},
            {"pya","ぴゃ"},{"pyu","ぴゅ"},{"pyo","ぴょ"},
            {"va","ゔぁ"},{"vi","ゔぃ"},{"vu","ゔ"},{"ve","ゔぇ"},{"vo","ゔぉ"},
            {"xa","ぁ"},{"xi","ぃ"},{"xu","ぅ"},{"xe","ぇ"},{"xo","ぉ"},
            {"xya","ゃ"},{"xyu","ゅ"},{"xyo","ょ"},{"xtu","っ"},{"xtsu","っ"}
        };
        for (String[] p : pairs) ROMAJI_TABLE.put(p[0], p[1]);
    }

    private static boolean isAsciiVowel(char c) {
        return c == 'a' || c == 'i' || c == 'u' || c == 'e' || c == 'o';
    }

    /**
     * Converts Hepburn / Kunrei Romaji into Hiragana (e.g. "konbanwa" -> "こんばんは", "gakkou" -> "がっこう").
     * Returns empty string if the input is not plausible Romaji.
     */
    public static String romajiToHiragana(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String s = raw.toLowerCase();
        StringBuilder out = new StringBuilder(s.length());
        int n = s.length();
        int i = 0;
        while (i < n) {
            char c = s.charAt(i);
            if (c == '-') {
                out.append('ー');
                i++;
                continue;
            }
            if (c < 'a' || c > 'z') return "";

            // Handle 'n' -> ん (nn, n at end of word, or n before consonant other than y)
            if (c == 'n') {
                if (i + 1 == n) {
                    out.append('ん');
                    i++;
                    continue;
                }
                char next = s.charAt(i + 1);
                if (next == 'n') {
                    out.append('ん');
                    i += 2;
                    continue;
                }
                if (!isAsciiVowel(next) && next != 'y') {
                    out.append('ん');
                    i++;
                    continue;
                }
            }
            // Colloquial 'm' before b/p/m (e.g. "shinbun" / "shimbun", "sanpo" / "sampo")
            if (c == 'm' && i + 1 < n) {
                char next = s.charAt(i + 1);
                if (next == 'b' || next == 'p' || next == 'm') {
                    out.append('ん');
                    i++;
                    continue;
                }
            }
            // Double consonant -> っ (sokuon), e.g. kk, ss, tt, pp, cch
            if (i + 1 < n && c == s.charAt(i + 1) && !isAsciiVowel(c) && c != 'n') {
                out.append('っ');
                i++;
                continue;
            }
            if (c == 't' && i + 2 < n && s.charAt(i + 1) == 'c' && s.charAt(i + 2) == 'h') {
                out.append('っ');
                i++;
                continue;
            }

            String matched = null;
            int step = 0;
            for (int len = Math.min(4, n - i); len >= 1; len--) {
                String sub = s.substring(i, i + len);
                String h = ROMAJI_TABLE.get(sub);
                if (h != null) {
                    matched = h;
                    step = len;
                    break;
                }
            }
            if (matched != null) {
                out.append(matched);
                i += step;
            } else {
                // Allow a trailing unfinished 1-2 consonant cluster at the very end while user is mid-syllable
                if (n - i <= 2 && out.length() > 0) {
                    break;
                }
                return "";
            }
        }
        return out.toString();
    }

    public static String hiraganaToKatakana(String hira) {
        if (hira == null || hira.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(hira.length());
        for (int i = 0; i < hira.length(); i++) {
            char c = hira.charAt(i);
            if (c >= 0x3041 && c <= 0x3096) {
                sb.append((char) (c + 0x60));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    // =========================================================================
    // 2. KOREAN 2-BULSIK (두벌식) HANGUL JAMO AUTOMATON & DECOMPOSITION
    // =========================================================================

    private static final char[] CHO_COMPAT = {
        0x3131,0x3132,0x3134,0x3137,0x3138,0x3139,0x3141,0x3142,0x3143,0x3145,
        0x3146,0x3147,0x3148,0x3149,0x314A,0x314B,0x314C,0x314D,0x314E
    };
    private static final char[] JUNG_COMPAT = {
        0x314F,0x3150,0x3151,0x3152,0x3153,0x3154,0x3155,0x3156,0x3157,0x3158,
        0x3159,0x315A,0x315B,0x315C,0x315D,0x315E,0x315F,0x3160,0x3161,0x3162,0x3163
    };
    private static final char[] JONG_COMPAT = {
        0,0x3131,0x3132,0x3133,0x3134,0x3135,0x3136,0x3137,0x3139,0x313A,0x313B,
        0x313C,0x313D,0x313E,0x313F,0x3140,0x3141,0x3142,0x3144,0x3145,0x3146,
        0x3147,0x3148,0x314A,0x314B,0x314C,0x314D,0x314E
    };

    private static final String[] CHO_2B = {
        "r","r","s","e","e","f","a","q","q","t","t","d","w","w","c","z","x","v","g"
    };
    private static final String[] JUNG_2B = {
        "k","o","i","o","j","p","u","p","h","hk","ho","hl","y","n","nj","np","nl","b","m","ml","l"
    };
    private static final String[] JONG_2B = {
        "","r","r","rt","s","sw","sg","e","f","fr","fa","fq","ft","fx","fv","fg",
        "a","q","qt","t","t","d","w","c","z","x","v","g"
    };

    /** Decomposes a composed Korean Hangul word into its 2-Bulsik physical key sequence (for Swipe & prefix). */
    public static String hangulTo2Bulsik(String word) {
        if (word == null || word.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(word.length() * 3);
        for (int i = 0; i < word.length(); i++) {
            char ch = word.charAt(i);
            if (ch >= 0xAC00 && ch <= 0xD7A3) {
                int s = ch - 0xAC00;
                int c = s / 588;
                int v = (s % 588) / 28;
                int j = s % 28;
                sb.append(CHO_2B[c]).append(JUNG_2B[v]).append(JONG_2B[j]);
            } else if (ch >= 'a' && ch <= 'z') {
                sb.append(ch);
            } else if (ch >= 'A' && ch <= 'Z') {
                sb.append((char) (ch + 32));
            }
        }
        return sb.toString();
    }

    /** Maps physical 29-key position (0..27) + Shift to Compatibility Jamo (U+3131..U+3163) on standard 2-Bulsik. */
    public static char jamoForPhysicalPos(int pos, boolean shift) {
        switch (pos) {
            // Row 0: Q W E R T Y U I O P -> ㅂ ㅈ ㄷ ㄱ ㅅ ㅛ ㅕ ㅑ ㅐ ㅔ
            case 0: return shift ? (char) 0x3143 : (char) 0x3142; // ㅂ / ㅃ
            case 1: return shift ? (char) 0x3149 : (char) 0x3148; // ㅈ / ㅉ
            case 2: return shift ? (char) 0x3138 : (char) 0x3137; // ㄷ / ㄸ
            case 3: return shift ? (char) 0x3132 : (char) 0x3131; // ㄱ / ㄲ
            case 4: return shift ? (char) 0x3146 : (char) 0x3145; // ㅅ / ㅆ
            case 5: return 0x315B; // ㅛ
            case 6: return 0x3155; // ㅕ
            case 7: return 0x3151; // ㅑ
            case 8: return shift ? (char) 0x3152 : (char) 0x3150; // ㅐ / ㅒ
            case 9: return shift ? (char) 0x3156 : (char) 0x3154; // ㅔ / ㅖ
            // Row 1: A S D F G H J K L -> ㅁ ㄴ ㅇ ㄹ ㅎ ㅗ ㅓ ㅏ ㅣ
            case 10: return 0x3141; // ㅁ
            case 11: return 0x3134; // ㄴ
            case 12: return 0x3147; // ㅇ
            case 13: return 0x3139; // ㄹ
            case 14: return 0x314E; // ㅎ
            case 15: return 0x3157; // ㅗ
            case 16: return 0x3153; // ㅓ
            case 17: return 0x314F; // ㅏ
            case 18: return 0x3163; // ㅣ
            // Row 2: Z X C V [SPACE=24] B N M -> ㅋ ㅌ ㅊ ㅍ | ㅠ ㅜ ㅡ
            case 20: return 0x314B; // ㅋ
            case 21: return 0x314C; // ㅌ
            case 22: return 0x314A; // ㅊ
            case 23: return 0x314D; // ㅍ
            case 25: return 0x3160; // ㅠ
            case 26: return 0x315C; // ㅜ
            case 27: return 0x3161; // ㅡ
            default: return 0;
        }
    }

    private static int choIdx(char jamo) {
        for (int i = 0; i < CHO_COMPAT.length; i++) if (CHO_COMPAT[i] == jamo) return i;
        return -1;
    }

    private static int jungIdx(char jamo) {
        for (int i = 0; i < JUNG_COMPAT.length; i++) if (JUNG_COMPAT[i] == jamo) return i;
        return -1;
    }

    private static int jongIdx(char jamo) {
        for (int i = 1; i < JONG_COMPAT.length; i++) if (JONG_COMPAT[i] == jamo) return i;
        return -1;
    }

    private static int combineJung(int v1, int v2) {
        if (v1 == 8 && v2 == 0)  return 9;  // ㅗ + ㅏ = ㅘ
        if (v1 == 8 && v2 == 1)  return 10; // ㅗ + ㅐ = ㅙ
        if (v1 == 8 && v2 == 20) return 11; // ㅗ + ㅣ = ㅚ
        if (v1 == 13 && v2 == 4) return 14; // ㅜ + ㅓ = ㅝ
        if (v1 == 13 && v2 == 5) return 15; // ㅜ + ㅔ = ㅞ
        if (v1 == 13 && v2 == 20) return 16;// ㅜ + ㅣ = ㅟ
        if (v1 == 18 && v2 == 20) return 19;// ㅡ + ㅣ = ㅢ
        return -1;
    }

    private static int splitCompoundJungFirst(int v) {
        switch (v) {
            case 9: case 10: case 11: return 8;  // ㅘ/ㅙ/ㅚ -> ㅗ
            case 14: case 15: case 16: return 13;// ㅝ/ㅞ/ㅟ -> ㅜ
            case 19: return 18;                  // ㅢ -> ㅡ
            default: return -1;
        }
    }

    private static int combineJong(int j1, char c2) {
        if (j1 == 1 && c2 == 0x3145)  return 3;  // ㄱ+ㅅ=ㄳ
        if (j1 == 4 && c2 == 0x3148)  return 5;  // ㄴ+ㅈ=ㄵ
        if (j1 == 4 && c2 == 0x314E)  return 6;  // ㄴ+ㅎ=ㄶ
        if (j1 == 8 && c2 == 0x3131)  return 9;  // ㄹ+ㄱ=ㄺ
        if (j1 == 8 && c2 == 0x3141)  return 10; // ㄹ+ㅁ=ㄻ
        if (j1 == 8 && c2 == 0x3142)  return 11; // ㄹ+ㅂ=ㄼ
        if (j1 == 8 && c2 == 0x3145)  return 12; // ㄹ+ㅅ=ㄽ
        if (j1 == 8 && c2 == 0x314C)  return 13; // ㄹ+ㅌ=ㄾ
        if (j1 == 8 && c2 == 0x314D)  return 14; // ㄹ+ㅍ=ㄿ
        if (j1 == 8 && c2 == 0x314E)  return 15; // ㄹ+ㅎ=ㅀ
        if (j1 == 17 && c2 == 0x3145) return 18; // ㅂ+ㅅ=ㅄ
        return -1;
    }

    /** Returns {remainingSingleJongIdx, spilledCompatJamo} for double jongseong, or null if single jongseong. */
    private static int[] splitDoubleJong(int jong) {
        switch (jong) {
            case 3:  return new int[]{1, 0x3145};  // ㄳ -> ㄱ, ㅅ
            case 5:  return new int[]{4, 0x3148};  // ㄵ -> ㄴ, ㅈ
            case 6:  return new int[]{4, 0x314E};  // ㄶ -> ㄴ, ㅎ
            case 9:  return new int[]{8, 0x3131};  // ㄺ -> ㄹ, ㄱ
            case 10: return new int[]{8, 0x3141};  // ㄻ -> ㄹ, ㅁ
            case 11: return new int[]{8, 0x3142};  // ㄼ -> ㄹ, ㅂ
            case 12: return new int[]{8, 0x3145};  // ㄽ -> ㄹ, ㅅ
            case 13: return new int[]{8, 0x314C};  // ㄾ -> ㄹ, ㅌ
            case 14: return new int[]{8, 0x314D};  // ㄿ -> ㄹ, ㅍ
            case 15: return new int[]{8, 0x314E};  // ㅀ -> ㄹ, ㅎ
            case 18: return new int[]{17, 0x3145}; // ㅄ -> ㅂ, ㅅ
            default: return null;
        }
    }

    /** Real-time 2-Bulsik syllable state machine tracking the active Hangul syllable at the cursor. */
    public static final class HangulComposer {
        public static final class StepResult {
            public final int deleteBefore; // 0 or 1 UTF-16 char to replace at cursor
            public final String commit;    // 1 or 2 chars to insert

            StepResult(int deleteBefore, String commit) {
                this.deleteBefore = deleteBefore;
                this.commit = commit;
            }
        }

        private int cho = -1;
        private int jung = -1;
        private int jong = 0;

        public boolean isComposing() {
            return cho >= 0 || jung >= 0;
        }

        public void reset() {
            cho = -1;
            jung = -1;
            jong = 0;
        }

        public char currentChar() {
            if (cho >= 0 && jung >= 0) {
                return (char) (0xAC00 + (cho * 21 + jung) * 28 + jong);
            }
            if (cho >= 0) return CHO_COMPAT[cho];
            if (jung >= 0) return JUNG_COMPAT[jung];
            return 0;
        }

        public StepResult feedJamo(char jamo) {
            boolean isVowel = (jungIdx(jamo) >= 0);
            if (!isVowel) {
                int cIdx = choIdx(jamo);
                if (cIdx < 0) return null;
                if (!isComposing()) {
                    cho = cIdx;
                    return new StepResult(0, String.valueOf(currentChar()));
                }
                if (cho >= 0 && jung < 0) {
                    // Consonant followed by consonant -> finalize previous standalone consonant, start new cho
                    cho = cIdx;
                    return new StepResult(0, String.valueOf(currentChar()));
                }
                if (cho >= 0 && jung >= 0 && jong == 0) {
                    int jIdx = jongIdx(jamo);
                    if (jIdx > 0) {
                        jong = jIdx;
                        return new StepResult(1, String.valueOf(currentChar()));
                    } else {
                        // ㄸ, ㅃ, ㅉ cannot be batchim -> start new syllable
                        cho = cIdx;
                        jung = -1;
                        jong = 0;
                        return new StepResult(0, String.valueOf(currentChar()));
                    }
                }
                if (cho >= 0 && jung >= 0 && jong > 0) {
                    int combJ = combineJong(jong, jamo);
                    if (combJ > 0) {
                        jong = combJ;
                        return new StepResult(1, String.valueOf(currentChar()));
                    }
                    cho = cIdx;
                    jung = -1;
                    jong = 0;
                    return new StepResult(0, String.valueOf(currentChar()));
                }
                // Vowel-only state followed by consonant -> start new syllable
                cho = cIdx;
                jung = -1;
                jong = 0;
                return new StepResult(0, String.valueOf(currentChar()));
            } else {
                int vIdx = jungIdx(jamo);
                if (!isComposing()) {
                    jung = vIdx;
                    return new StepResult(0, String.valueOf(currentChar()));
                }
                if (cho >= 0 && jung < 0) {
                    jung = vIdx;
                    return new StepResult(1, String.valueOf(currentChar()));
                }
                if (cho < 0 && jung >= 0) {
                    int combV = combineJung(jung, vIdx);
                    if (combV >= 0) {
                        jung = combV;
                        return new StepResult(1, String.valueOf(currentChar()));
                    }
                    jung = vIdx;
                    return new StepResult(0, String.valueOf(currentChar()));
                }
                if (cho >= 0 && jung >= 0 && jong == 0) {
                    int combV = combineJung(jung, vIdx);
                    if (combV >= 0) {
                        jung = combV;
                        return new StepResult(1, String.valueOf(currentChar()));
                    }
                    cho = -1;
                    jung = vIdx;
                    return new StepResult(0, String.valueOf(currentChar()));
                }
                // Liaison rollover: syllable has batchim (jong > 0) and a vowel arrives!
                int[] split = splitDoubleJong(jong);
                if (split != null) {
                    jong = split[0];
                    char prevSyl = currentChar();
                    cho = choIdx((char) split[1]);
                    jung = vIdx;
                    jong = 0;
                    return new StepResult(1, "" + prevSyl + currentChar());
                } else {
                    char movedJamo = JONG_COMPAT[jong];
                    jong = 0;
                    char prevSyl = currentChar();
                    cho = choIdx(movedJamo);
                    jung = vIdx;
                    jong = 0;
                    return new StepResult(1, "" + prevSyl + currentChar());
                }
            }
        }

        /** Decomposes the active syllable by 1 Jamo on Backspace; returns null if nothing is actively composing. */
        public StepResult backspace() {
            if (!isComposing()) return null;
            if (cho >= 0 && jung >= 0 && jong > 0) {
                int[] split = splitDoubleJong(jong);
                jong = (split != null) ? split[0] : 0;
                return new StepResult(1, String.valueOf(currentChar()));
            }
            if (cho >= 0 && jung >= 0) {
                int prevV = splitCompoundJungFirst(jung);
                if (prevV >= 0) {
                    jung = prevV;
                    return new StepResult(1, String.valueOf(currentChar()));
                }
                jung = -1;
                return new StepResult(1, String.valueOf(currentChar()));
            }
            if (cho < 0 && jung >= 0) {
                int prevV = splitCompoundJungFirst(jung);
                if (prevV >= 0) {
                    jung = prevV;
                    return new StepResult(1, String.valueOf(currentChar()));
                }
            }
            reset();
            return new StepResult(1, "");
        }
    }
}
