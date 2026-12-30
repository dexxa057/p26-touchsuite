package com.zinwa.p26touch;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.UserManager;

public final class Prefs {
    private static final String NAME = "p26_touchsuite_prefs";

    public static final String ACTION_TORCH   = "ACTION:TORCH";
    public static final String ACTION_BROWSER = "ACTION:BROWSER";
    public static final String ACTION_CAMERA  = "ACTION:CAMERA";

    public static final int DIGIT_BAR_TACTILE = 0;
    public static final int DIGIT_BAR_MICRO   = 1;
    public static final int DIGIT_BAR_HIDDEN  = 2;

    public static final int LANG_COUNT = 9;
    public static final int LANG_FR = 1 << 0;
    public static final int LANG_EN = 1 << 1;
    public static final int LANG_TR = 1 << 2;
    public static final int LANG_DE = 1 << 3;
    public static final int LANG_ES = 1 << 4;
    public static final int LANG_IT = 1 << 5;
    public static final int LANG_ZH = 1 << 6;
    public static final int LANG_KO = 1 << 7;
    public static final int LANG_JA = 1 << 8;
    public static final int LANG_ALL_MASK = (1 << LANG_COUNT) - 1;
    public static final int LANG_CJK_MASK = LANG_ZH | LANG_KO | LANG_JA;
    public static final int LANG_LATIN_MASK = LANG_ALL_MASK & ~LANG_CJK_MASK;

    public static final String[] LANG_CODES = {"fr", "en", "tr", "de", "es", "it", "zh", "ko", "ja"};
    public static final String[] LANG_PILLS = {
        "🇫🇷 FR", "🇬🇧 EN", "🇹🇷 TR", "🇩🇪 DE", "🇪🇸 ES",
        "🇮🇹 IT", "🇨🇳 中文", "🇰🇷 한국", "🇯🇵 日本"
    };

    private static volatile boolean migratedToDeviceProtected = false;

    private Prefs() {}

    /** Device-Protected Storage safe during Direct Boot (LOCKED_BOOT_COMPLETED). */
    public static Context storageContext(Context ctx) {
        if (ctx.isDeviceProtectedStorage()) return ctx;
        Context de = ctx.createDeviceProtectedStorageContext();
        if (de == null) return ctx;
        if (!migratedToDeviceProtected && isUserUnlocked(ctx)) {
            synchronized (Prefs.class) {
                if (!migratedToDeviceProtected) {
                    try {
                        de.moveSharedPreferencesFrom(ctx, NAME);
                    } catch (Exception ignored) {
                    }
                    migratedToDeviceProtected = true;
                }
            }
        }
        return de;
    }

    public static boolean isUserUnlocked(Context ctx) {
        try {
            UserManager um = (UserManager) ctx.getSystemService(Context.USER_SERVICE);
            return um == null || um.isUserUnlocked();
        } catch (Exception e) {
            return true;
        }
    }

    private static SharedPreferences sp(Context ctx) {
        return storageContext(ctx).getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static String getIpcSecret(Context ctx) {
        return (ctx == null) ? "" : sp(ctx).getString("ipc_secret_hex", "");
    }

    public static void setIpcSecret(Context ctx, String secretHex) {
        if (ctx == null) return;
        sp(ctx).edit().putString("ipc_secret_hex", secretHex == null ? "" : secretHex).commit();
    }

    /** Defaults to QWERTZ for DE/FR locales and standard QWERTY internationally on first install. */
    public static int defaultLayoutForDevice() {
        String lang = java.util.Locale.getDefault().getLanguage();
        if (lang != null) {
            String l = lang.toLowerCase(java.util.Locale.ROOT);
            if ("de".equals(l) || "fr".equals(l)) {
                return PassportLayout.LAYOUT_QWERTZ;
            }
        }
        return PassportLayout.LAYOUT_QWERTY;
    }

    public static int getLayout(Context ctx) {
        return sp(ctx).getInt("layout_id", defaultLayoutForDevice());
    }

    public static void setLayout(Context ctx, int layoutId) {
        sp(ctx).edit().putInt("layout_id", layoutId).apply();
    }

    public static boolean getSwapYz(Context ctx) {
        return sp(ctx).getBoolean("swap_yz_qwertz",
                defaultLayoutForDevice() == PassportLayout.LAYOUT_QWERTZ);
    }

    public static void setSwapYz(Context ctx, boolean v) {
        sp(ctx).edit().putBoolean("swap_yz_qwertz", v).apply();
    }

    public static float getScrollGain(Context ctx) {
        return sp(ctx).getFloat("scroll_gain", 1.45f);
    }

    public static void setScrollGain(Context ctx, float g) {
        sp(ctx).edit().putFloat("scroll_gain", g).apply();
    }

    public static int getLockoutMs(Context ctx) {
        return sp(ctx).getInt("lockout_ms_v3", 360);
    }

    public static void setLockoutMs(Context ctx, int ms) {
        sp(ctx).edit().putInt("lockout_ms_v3", Math.max(100, Math.min(750, ms))).apply();
    }

    public static boolean getAutoContractions(Context ctx) {
        return sp(ctx).getBoolean("auto_contractions", true);
    }

    public static void setAutoContractions(Context ctx, boolean v) {
        sp(ctx).edit().putBoolean("auto_contractions", v).apply();
    }

    // Stable is the public v3.7.4 ranking. Enable the extra pass explicitly
    // and publish the setting to running decoders without a dictionary reload.
    private static volatile Boolean hybridRanking;
    public static boolean getHybridRanking(Context ctx) {
        Boolean enabled = hybridRanking;
        if (enabled != null) return enabled;
        synchronized (Prefs.class) {
            if (hybridRanking == null) hybridRanking = sp(ctx).getBoolean("hybrid_ranking", false);
            return hybridRanking;
        }
    }

    public static synchronized void setHybridRanking(Context ctx, boolean enabled) {
        sp(ctx).edit().putBoolean("hybrid_ranking", enabled).apply();
        hybridRanking = enabled;
    }

    public static boolean getAutoCorrect(Context ctx) {
        return sp(ctx).getBoolean("auto_correct_space", true);
    }

    public static void setAutoCorrect(Context ctx, boolean v) {
        sp(ctx).edit().putBoolean("auto_correct_space", v).apply();
    }

    public static boolean getSpeedKeyHold(Context ctx) {
        return sp(ctx).getBoolean("speedkey_hold", true);
    }

    public static void setSpeedKeyHold(Context ctx, boolean v) {
        sp(ctx).edit().putBoolean("speedkey_hold", v).apply();
    }

    public static int getProfile(Context c) { return sp(c).getInt("correction_profile",1); }
    public static void setProfile(Context c,int v) { sp(c).edit().putInt("correction_profile",v).apply(); }
    private static SharedPreferences shortcuts(Context c) {
        return c.getApplicationContext().getSharedPreferences("expansions",Context.MODE_PRIVATE);
    }
    static int option(Context c,String key,int fallback) {
        return sp(c).getInt("tools_"+key,fallback);
    }
    static void optionSave(Context c,String key,int value) {
        sp(c).edit().putInt("tools_"+key,value).apply();
        P26InputMethodService.notifyUiPrefsChanged(c);
    }
    static boolean clipHistory(Context c){return option(c,"clips",0)==1;}
    static boolean fastCursor(Context c){return option(c,"cursorFast",0)==1;}
    static boolean emojiHints(Context c){return option(c,"hints",1)==1;}
    static int theme(Context c){return Math.max(0,Math.min(2,option(c,"theme",0)));}
    static int center(Context c){return theme(c)==1?0xFF075A52:theme(c)==2?0xFF154C9B:0xFF182232;}
    static int typeSize(Context c){return Math.max(13,Math.min(20,option(c,"typeSize",15)));}
    static int row(Context c){return Math.max(44,Math.min(62,option(c,"row",48)));}
    static String getShortcuts(Context c) {
        return isUserUnlocked(c) ? shortcuts(c).getString("rules","") : "";
    }
    static void setShortcuts(Context c,String rules) {
        if(isUserUnlocked(c) && Polyglot.validShortcuts(rules)) shortcuts(c).edit().putString("rules",rules).apply();
    }

    public static boolean getPhrases(Context c) { return sp(c).getBoolean("phrases",true); }
    public static void setPhrases(Context c,boolean v) { sp(c).edit().putBoolean("phrases",v).apply(); }
    public static boolean getAdaptive(Context c) { return sp(c).getBoolean("adaptive_keys",false); }
    public static void setAdaptive(Context c,boolean v) { sp(c).edit().putBoolean("adaptive_keys",v).apply(); }
    public static boolean getSpanishMarks(Context c) { return sp(c).getBoolean("spanish_marks",false); }
    public static void setSpanishMarks(Context c,boolean v) { sp(c).edit().putBoolean("spanish_marks",v).apply(); }

    public static boolean getLearnWords(Context ctx) {
        return sp(ctx).getBoolean("learn_words", true);
    }

    public static void setLearnWords(Context ctx, boolean v) {
        sp(ctx).edit().putBoolean("learn_words", v).apply();
    }

    /** Detects the user's phone language on first install (falls back to English internationally). */
    public static int defaultLangMaskForDevice() {
        String lang = java.util.Locale.getDefault().getLanguage();
        if (lang == null) return LANG_EN;
        switch (lang.toLowerCase(java.util.Locale.ROOT)) {
            case "fr": return LANG_FR;
            case "en": return LANG_EN;
            case "tr": return LANG_TR;
            case "de": return LANG_DE;
            case "es": return LANG_ES;
            case "it": return LANG_IT;
            case "zh": return LANG_ZH;
            case "ko": return LANG_KO;
            case "ja": return LANG_JA;
            default:   return LANG_EN;
        }
    }

    public static int getEnabledLangsMask(Context ctx) {
        SharedPreferences p = sp(ctx);
        int def = defaultLangMaskForDevice();
        if (!p.contains("enabled_langs_mask")) {
            p.edit().putInt("enabled_langs_mask", def).apply();
            return def;
        }
        int m = p.getInt("enabled_langs_mask", def) & LANG_ALL_MASK;
        return (m == 0) ? def : m;
    }

    public static void setEnabledLangsMask(Context ctx, int mask) {
        int clean = mask & LANG_ALL_MASK;
        if (clean == 0) clean = defaultLangMaskForDevice();
        // Resolve the previous mode before changing the mask. Reading it afterwards
        // would hide an invalid persisted choice behind the getter's fallback.
        int curScript = getInputScriptMode(ctx);
        sp(ctx).edit().putInt("enabled_langs_mask", clean).apply();
        if (!isScriptSupportedByMask(curScript, clean)) {
            setInputScriptMode(ctx, defaultScriptForMask(clean));
        } else if ((clean & LANG_LATIN_MASK) == 0 && curScript == CjkEngine.SCRIPT_LATIN) {
            setInputScriptMode(ctx, defaultScriptForMask(clean));
        }
    }

    public static boolean hasAnyCjkEnabled(Context ctx) {
        return (getEnabledLangsMask(ctx) & LANG_CJK_MASK) != 0;
    }

    private static boolean isScriptSupportedByMask(int script, int mask) {
        switch (script) {
            case CjkEngine.SCRIPT_ZH: return (mask & LANG_ZH) != 0;
            case CjkEngine.SCRIPT_KO: return (mask & LANG_KO) != 0;
            case CjkEngine.SCRIPT_JA: return (mask & LANG_JA) != 0;
            default:                  return true; // ABC fallback is always allowed
        }
    }

    private static int defaultScriptForMask(int mask) {
        if ((mask & LANG_LATIN_MASK) != 0) return CjkEngine.SCRIPT_LATIN;
        if ((mask & LANG_KO) != 0) return CjkEngine.SCRIPT_KO;
        if ((mask & LANG_ZH) != 0) return CjkEngine.SCRIPT_ZH;
        if ((mask & LANG_JA) != 0) return CjkEngine.SCRIPT_JA;
        return CjkEngine.SCRIPT_LATIN;
    }

    public static int getInputScriptMode(Context ctx) {
        int mask = getEnabledLangsMask(ctx);
        int s = sp(ctx).getInt("input_script_mode", defaultScriptForMask(mask));
        return isScriptSupportedByMask(s, mask) ? s : defaultScriptForMask(mask);
    }

    public static void setInputScriptMode(Context ctx, int mode) {
        sp(ctx).edit().putInt("input_script_mode", mode).apply();
    }

    public static int cycleInputScriptMode(Context ctx) {
        int mask = getEnabledLangsMask(ctx);
        int cur = getInputScriptMode(ctx);
        int[] order = {CjkEngine.SCRIPT_LATIN, CjkEngine.SCRIPT_ZH, CjkEngine.SCRIPT_KO, CjkEngine.SCRIPT_JA};
        int startIdx = 0;
        for (int i = 0; i < order.length; i++) {
            if (order[i] == cur) { startIdx = i; break; }
        }
        for (int step = 1; step <= order.length; step++) {
            int cand = order[(startIdx + step) % order.length];
            if (isScriptSupportedByMask(cand, mask)) {
                setInputScriptMode(ctx, cand);
                return cand;
            }
        }
        return CjkEngine.SCRIPT_LATIN;
    }

    public static int getDigitBarMode(Context ctx) {
        return sp(ctx).getInt("digit_bar_mode", DIGIT_BAR_TACTILE);
    }

    public static void setDigitBarMode(Context ctx, int mode) {
        sp(ctx).edit().putInt("digit_bar_mode", mode).apply();
    }

    static RibbonLayout getRibbonLayout(Context ctx) {
        return RibbonLayout.from(sp(ctx).getString("ribbon_layout", null));
    }

    static void setRibbonLayout(Context ctx, RibbonLayout layout) {
        sp(ctx).edit().putString("ribbon_layout", layout.name()).apply();
    }

    public static boolean getEnterFnDigits(Context ctx) {
        return sp(ctx).getBoolean("enter_fn_digits", true);
    }

    public static void setEnterFnDigits(Context ctx, boolean v) {
        sp(ctx).edit().putBoolean("enter_fn_digits", v).apply();
    }

    public static boolean getSpaceCursorTrackpad(Context ctx) {
        return sp(ctx).getBoolean("space_cursor_trackpad", true);
    }

    public static void setSpaceCursorTrackpad(Context ctx, boolean v) {
        sp(ctx).edit().putBoolean("space_cursor_trackpad", v).apply();
    }

    public static boolean getPullDownDigits(Context ctx) {
        return sp(ctx).getBoolean("pull_down_digits", true);
    }

    public static void setPullDownDigits(Context ctx, boolean v) {
        sp(ctx).edit().putBoolean("pull_down_digits", v).apply();
    }

    public static boolean getSwipeWordDelete(Context ctx) {
        return sp(ctx).getBoolean("swipe_word_delete", true);
    }

    public static void setSwipeWordDelete(Context ctx, boolean v) {
        sp(ctx).edit().putBoolean("swipe_word_delete", v).apply();
    }

    public static boolean getHideSysImeBar(Context ctx) {
        return sp(ctx).getBoolean("hide_sys_ime_bar", true);
    }

    public static void setHideSysImeBar(Context ctx, boolean v) {
        sp(ctx).edit().putBoolean("hide_sys_ime_bar", v).apply();
    }

    public static int getAppProfileOverride(Context ctx, String packageName) {
        return sp(ctx).getInt("app_prof_" + packageName, -1);
    }

    public static void setAppProfileOverride(Context ctx, String packageName, int profile) {
        SharedPreferences.Editor ed = sp(ctx).edit();
        if (profile < 0) ed.remove("app_prof_" + packageName);
        else ed.putInt("app_prof_" + packageName, profile);
        ed.apply();
    }

    public static String getSpeedKeyTarget(Context ctx, char letter) {
        char k = Character.toLowerCase(letter);
        String def = defaultSpeedKey(k);
        return sp(ctx).getString("speedkey_" + k, def);
    }

    public static void setSpeedKeyTarget(Context ctx, char letter, String target) {
        char k = Character.toLowerCase(letter);
        sp(ctx).edit().putString("speedkey_" + k, target == null ? "" : target).apply();
    }

    private static String defaultSpeedKey(char k) {
        switch (k) {
            case 'l': return ACTION_TORCH;
            case 'b': return ACTION_BROWSER;
            case 'c': return ACTION_CAMERA;
            case 's': return "com.android.settings";
            case 'p': return "com.zinwa.p26touch";
            case 'm': return "org.lineageos.twelve";
            default:  return "";
        }
    }

    public static void pushToDaemon(Context ctx, boolean viz) {
        IpcClient.get().init(ctx);
        IpcClient.get().sendConfig(
                getSwapYz(ctx),
                getScrollGain(ctx),
                getLockoutMs(ctx),
                getSpeedKeyHold(ctx),
                getEnterFnDigits(ctx),
                getSpaceCursorTrackpad(ctx),
                getPullDownDigits(ctx),
                getSwipeWordDelete(ctx),
                viz
        );
    }
}
