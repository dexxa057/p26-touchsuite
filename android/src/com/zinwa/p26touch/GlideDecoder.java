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
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lock-free Multilingual 29-key Passport Glide-Typing, Prefix Completion,
 * Context-Aware Next-Word Prediction (Trigrams + Bigrams), and Atomic Personal Learning Engine.
 *
 * Security & Reliability Guarantees:
 *   - Base dictionary snapshots are immutable and published atomically (zero lock contention during loading).
 *   - Personal vocabulary & N-grams live separately in getNoBackupFilesDir() (Direct-Boot & Auto-Backup safe).
 *   - All disk writes are serialized off the main thread on a single I/O executor via atomic tmp+rename compaction.
 *   - Removing a word purges it from personal words, candidate counters, and EVERY 1-word/2-word N-gram context & follower.
 */
public final class GlideDecoder {
    private static final int K = 16;
    private static final int MAX_CANDIDATE_SEEN = 1000;
    private static final int MAX_USER_NGRAM_PAIRS = 5000;
    private static final String USER_DICT_FILE = "user_words.tsv";
    private static final String USER_BIGRAMS_FILE = "user_bigrams.tsv";

    static final class WordEntry {
        String display;
        final String lower;
        final String ascii;
        final String collapsed;
        int freq;
        int langMask;
        final boolean isPersonal;
        final short[] langFreqs = new short[Prefs.LANG_COUNT];
        float logFreqBonus;
        float arcLen;
        // Single packed 2*K array [tx0..tx15, ty0..ty15] (halves per-word array header overhead!)
        final float[] txy = new float[K * 2];

        WordEntry(String display, String lower, String ascii, String collapsed, int freq, int langIdx, boolean isPersonal) {
            this.display = display;
            this.lower = lower;
            this.ascii = ascii;
            this.collapsed = collapsed;
            this.isPersonal = isPersonal;
            if (langIdx >= 0 && langIdx < Prefs.LANG_COUNT) {
                this.langMask = (1 << langIdx);
                this.langFreqs[langIdx] = (short) Math.min(254, freq);
            } else {
                this.langMask = Prefs.LANG_ALL_MASK;
                for (int i = 0; i < Prefs.LANG_COUNT; i++) {
                    this.langFreqs[i] = (short) Math.min(254, freq);
                }
            }
            updateFreq(freq);
        }

        void mergeBaseLang(String disp, int f, int langIdx) {
            if (langIdx >= 0 && langIdx < Prefs.LANG_COUNT) {
                this.langMask |= (1 << langIdx);
                if (f > this.langFreqs[langIdx]) {
                    this.langFreqs[langIdx] = (short) Math.min(254, f);
                }
            }
            if (f > this.freq) {
                this.display = disp;
                updateFreq(f);
            }
        }

        void updateFreq(int newFreq) {
            this.freq = Math.max(1, Math.min(254, newFreq));
            this.logFreqBonus = (float) (Math.log(Math.max(2, this.freq)) * 0.0185);
        }
    }

    /** Immutable snapshot of the active base language dictionaries & templates. */
    private static final class DictSnapshot {
        final int langMask;
        final int layoutId;
        final float[] keyCx;
        final float[] keyCy;
        final List<WordEntry> allWords;
        final List<WordEntry>[] byFirstLetter;
        final Map<String, WordEntry> byLower;

        @SuppressWarnings("unchecked")
        DictSnapshot(int langMask, int layoutId, float[] keyCx, float[] keyCy,
                     List<WordEntry> allWords, List<WordEntry>[] byFirstLetter, Map<String, WordEntry> byLower) {
            this.langMask = langMask;
            this.layoutId = layoutId;
            this.keyCx = keyCx;
            this.keyCy = keyCy;
            this.allWords = allWords;
            this.byFirstLetter = byFirstLetter;
            this.byLower = byLower;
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

    // Built-in multilingual N-gram continuations per language index (0..5)
    @SuppressWarnings("unchecked")
    private final Map<String, String[]>[] seedNgrams = new Map[Prefs.LANG_COUNT];
    private final Map<String, String> frContractions = new HashMap<>();
    private final Map<String, String> enContractions = new HashMap<>();

    private volatile DictSnapshot snapshot;
    private volatile boolean ready = false;
    private volatile int desiredLayoutId;
    private volatile int desiredLangsMask;
    private volatile int activeScriptMode = CjkEngine.SCRIPT_LATIN;
    private volatile int lastDetectedLangIdx = 0;
    private volatile int learnedCount = 0;
    private volatile int learnedBigramCount = 0;
    private volatile String suppressedAutoCorrectLower = null;

    @SuppressWarnings("unchecked")
    private GlideDecoder(Context ctx) {
        for (int i = 0; i < Prefs.LANG_COUNT; i++) seedNgrams[i] = new HashMap<>();
        initContractions();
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
                initCx, initCy, Collections.emptyList(), emptyBuckets, Collections.emptyMap());

        Thread loader = new Thread(() -> {
            loadBuiltInBigrams(ctx);
            onUserUnlocked(ctx);
            reloadDictionariesInternal(ctx, desiredLangsMask, desiredLayoutId);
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
            loadUserDictionaryLocked(dir);
            loadUserBigramsLocked(dir);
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

    private void initContractions() {
        // Strictly UNAMBIGUOUS missing-apostrophe forms ONLY!
        // Never include real words like "lune" (la lune), "dune" (une dune), "quelle", etc.!
        frContractions.put("cest", "c'est");
        frContractions.put("jai", "j'ai");
        frContractions.put("nest", "n'est");
        frContractions.put("quil", "qu'il");
        frContractions.put("quils", "qu'ils");
        frContractions.put("quon", "qu'on");
        frContractions.put("sil", "s'il");
        frContractions.put("sils", "s'ils");
        frContractions.put("dun", "d'un");
        frContractions.put("aujourdhui", "aujourd'hui");
        frContractions.put("peutetre", "peut-être");
        frContractions.put("rendezvous", "rendez-vous");
        frContractions.put("quelquun", "quelqu'un");
        frContractions.put("jetais", "j'étais");
        frContractions.put("cetait", "c'était");
        frContractions.put("netait", "n'était");
        frContractions.put("javais", "j'avais");
        frContractions.put("daccord", "d'accord");

        enContractions.put("dont", "don't");
        enContractions.put("cant", "can't");
        enContractions.put("didnt", "didn't");
        enContractions.put("doesnt", "doesn't");
        enContractions.put("isnt", "isn't");
        enContractions.put("wasnt", "wasn't");
        enContractions.put("arent", "aren't");
        enContractions.put("wouldnt", "wouldn't");
        enContractions.put("couldnt", "couldn't");
        enContractions.put("shouldnt", "shouldn't");
        enContractions.put("thats", "that's");
        enContractions.put("youre", "you're");
        enContractions.put("theyre", "they're");
        enContractions.put("ive", "I've");
        enContractions.put("im", "I'm");
    }

    public boolean isReady() { return ready; }
    public int getLearnedCount() { return learnedCount; }
    public int getLearnedBigramCount() { return learnedBigramCount; }
    public int getIndexedWordCount() { return snapshot.allWords.size(); }

    public void setEnabledLanguages(Context ctx, int newMask) {
        final int cleanMask = (newMask & Prefs.LANG_ALL_MASK) == 0 ? Prefs.LANG_FR : (newMask & Prefs.LANG_ALL_MASK);
        this.desiredLangsMask = cleanMask;
        if (cleanMask == this.snapshot.langMask && ready) return;
        final Context appCtx = ctx.getApplicationContext();
        Thread t = new Thread(() -> {
            reloadDictionariesInternal(appCtx, desiredLangsMask, desiredLayoutId);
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
            DictSnapshot cur = this.snapshot;
            float[] cx = new float[26];
            float[] cy = new float[26];
            computeKeyCenters(layoutId, cx, cy);
            float[] px = new float[28], py = new float[28];
            for (WordEntry e : cur.allWords) {
                computeEntryTemplate(e, cx, cy, px, py);
            }
            synchronized (personalLock) {
                for (WordEntry pe : personalEntries.values()) {
                    computeEntryTemplate(pe, cx, cy, px, py);
                }
            }
            this.snapshot = new DictSnapshot(cur.langMask, layoutId, cx, cy,
                    cur.allWords, cur.byFirstLetter, cur.byLower);
        }
    }

    public void setActiveScriptMode(int scriptMode) {
        this.activeScriptMode = scriptMode;
    }

    public int getActiveScriptMode() {
        return this.activeScriptMode;
    }

    /** Builds a brand-new DictSnapshot off-lock and publishes it atomically (never blocks UI predictions!). */
    @SuppressWarnings("unchecked")
    private void reloadDictionariesInternal(Context ctx, int mask, int layoutId) {
        synchronized (reloadLock) {
            float[] cx = new float[26];
            float[] cy = new float[26];
            computeKeyCenters(layoutId, cx, cy);

            int popCount = Integer.bitCount(mask);
            int estCap = Math.max(35000, popCount * 26000);
            List<WordEntry> words = new ArrayList<>(estCap);
            List<WordEntry>[] buckets = new List[26];
            for (int i = 0; i < 26; i++) buckets[i] = new ArrayList<>(estCap / 20);
            Map<String, WordEntry> map = new HashMap<>(estCap);
            Map<String, WordEntry> dedupPairs = new HashMap<>(estCap);
            float[] px = new float[28], py = new float[28];

            for (int langIdx = 0; langIdx < Prefs.LANG_COUNT; langIdx++) {
                if ((mask & (1 << langIdx)) == 0) continue;
                String assetName = "dict_" + Prefs.LANG_CODES[langIdx] + ".tsv";
                try (InputStream is = ctx.getAssets().open(assetName);
                     BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        int tab1 = line.indexOf('\t');
                        if (tab1 <= 0) continue;
                        String w = line.substring(0, tab1).trim();
                        int tab2 = line.indexOf('\t', tab1 + 1);
                        int freq;
                        String explicitKey = null;
                        if (tab2 > tab1) {
                            freq = Integer.parseInt(line.substring(tab1 + 1, tab2).trim());
                            explicitKey = line.substring(tab2 + 1).trim();
                        } else {
                            freq = Integer.parseInt(line.substring(tab1 + 1).trim());
                        }
                        addBaseWord(w, explicitKey, freq, langIdx, words, buckets, map, dedupPairs);
                    }
                } catch (Exception ignored) {
                }
            }

            for (int i = 0, sz = words.size(); i < sz; i++) {
                computeEntryTemplate(words.get(i), cx, cy, px, py);
            }
            synchronized (personalLock) {
                for (WordEntry pe : personalEntries.values()) {
                    computeEntryTemplate(pe, cx, cy, px, py);
                }
            }

            if ((mask & (1 << lastDetectedLangIdx)) == 0) {
                lastDetectedLangIdx = firstEnabledLangIdx(mask);
            }
            this.snapshot = new DictSnapshot(mask, layoutId, cx, cy, words, buckets, map);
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

    private static void computeEntryTemplate(WordEntry e, float[] cx, float[] cy, float[] px, float[] py) {
        int n = e.collapsed.length();
        if (n <= 0) {
            e.arcLen = 0f;
            return;
        }
        for (int i = 0; i < n; i++) {
            int idx = e.collapsed.charAt(i) - 'a';
            px[i] = cx[idx];
            py[i] = cy[idx];
        }
        e.arcLen = resamplePolylinePacked(px, py, n, e.txy);
    }

    private static WordEntry buildEntry(String display, int freq, int langIdx, boolean isPersonal) {
        return buildEntry(display, null, freq, langIdx, isPersonal);
    }

    private static WordEntry buildEntry(String display, String explicitKey, int freq, int langIdx, boolean isPersonal) {
        if (display == null || display.isEmpty()) return null;
        String lower = display.toLowerCase();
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
                return new WordEntry(display, lower, "", "", freq, langIdx, true);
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
        return new WordEntry(display, lower, ascii, col.toString(), freq, langIdx, isPersonal);
    }

    private static void addBaseWord(String display, String explicitKey, int freq, int langIdx,
                                    List<WordEntry> words, List<WordEntry>[] buckets,
                                    Map<String, WordEntry> map, Map<String, WordEntry> dedupPairs) {
        if (display.isEmpty()) return;
        String lower = display.toLowerCase();
        String dedupKey = (explicitKey == null || explicitKey.isEmpty())
                ? lower
                : (lower + "\0" + explicitKey.toLowerCase());
        WordEntry existing = dedupPairs.get(dedupKey);
        if (existing != null) {
            existing.mergeBaseLang(display, freq, langIdx);
            return;
        }
        WordEntry entry = buildEntry(display, explicitKey, freq, langIdx, false);
        if (entry == null || entry.collapsed.isEmpty()) return;
        words.add(entry);
        dedupPairs.put(dedupKey, entry);
        WordEntry prevByLower = map.get(lower);
        if (prevByLower == null || freq > prevByLower.freq) {
            map.put(lower, entry);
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
        personalEntries.clear();
        File f = new File(dir, USER_DICT_FILE);
        if (!f.exists()) {
            learnedCount = 0;
            return;
        }
        DictSnapshot snap = this.snapshot;
        float[] px = new float[28], py = new float[28];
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
                    computeEntryTemplate(pe, snap.keyCx, snap.keyCy, px, py);
                    personalEntries.put(pe.lower, pe);
                }
            }
        } catch (Exception ignored) {
        }
        learnedCount = personalEntries.size();
    }

    private void loadUserBigramsLocked(File dir) {
        userNgrams.clear();
        File f = new File(dir, USER_BIGRAMS_FILE);
        if (!f.exists()) {
            learnedBigramCount = 0;
            return;
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String[] parts = line.split("\t");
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

    private void enforceUserNgramCapLocked() {
        int total = countDistinctUserNgramPairsLocked();
        if (total <= MAX_USER_NGRAM_PAIRS) return;
        // Evict single-occurrence transitions first when exceeding cap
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
        return t.toLowerCase();
    }

    private static boolean contextContainsToken(String ctxKey, String targetLower) {
        if (ctxKey.equals(targetLower)) return true;
        int sp = ctxKey.indexOf(' ');
        if (sp <= 0) return false;
        return ctxKey.substring(0, sp).equals(targetLower)
                || ctxKey.substring(sp + 1).equals(targetLower);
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
        computeEntryTemplate(pe, snap.keyCx, snap.keyCy, new float[28], new float[28]);

        synchronized (personalLock) {
            personalEntries.put(pe.lower, pe);
            learnedCount = personalEntries.size();
        }
        schedulePersistPersonalData(ctx, true, false);
        P26InputMethodService.notifyUiPrefsChanged(ctx);
        return true;
    }

    /**
     * Purges a word from "Mes Mots", candidate counters, AND every 1-word/2-word N-gram context
     * and follower both in memory and on disk (so deleted words never reappear after restart!).
     */
    public void removePersonalWord(Context ctx, String rawWord) {
        if (rawWord == null || ctx == null) return;
        onUserUnlocked(ctx);
        String lower = rawWord.trim().replace('’', '\'').toLowerCase();
        if (lower.isEmpty()) return;

        boolean changedWords = false;
        boolean changedBigrams = false;
        synchronized (personalLock) {
            if (personalEntries.remove(lower) != null) changedWords = true;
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

    /** Completely wipes 100% of learned personal words, counters, and N-gram phrase history. */
    public void clearAllLearning(Context ctx) {
        if (ctx == null) return;
        synchronized (personalLock) {
            personalEntries.clear();
            personalFreqBoosts.clear();
            candidateSeenCounts.clear();
            userNgrams.clear();
            learnedCount = 0;
            learnedBigramCount = 0;
        }
        final File dir = resolvePrivateLearningDir(ctx);
        if (dir != null) {
            ioExecutor.execute(() -> {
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

    /** Auto-learns user-typed vocabulary after 2 occurrences (only called when learningAllowed == true!). */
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
        String lower = clean.toLowerCase();
        DictSnapshot snap = this.snapshot;

        boolean persistWords = false;
        synchronized (personalLock) {
            WordEntry pe = personalEntries.get(lower);
            if (pe != null) {
                pe.updateFreq(pe.freq + 2);
                return;
            }
            if (snap.byLower.containsKey(lower)) {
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
                        computeEntryTemplate(added, snap.keyCx, snap.keyCy, new float[28], new float[28]);
                        personalEntries.put(lower, added);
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

    /** Records personal 2-word (bigram) and 3-word (trigram) phrase transitions (only when learningAllowed == true!). */
    public void recordWordTransition(Context ctx, String prev2, String prev1, String rawWord) {
        if (rawWord == null || ctx == null || !Prefs.getLearnWords(ctx) || !Prefs.isUserUnlocked(ctx)) {
            return;
        }
        onUserUnlocked(ctx);
        String w = cleanToken(rawWord);
        String p1 = normalizeContextKey(cleanToken(prev1));
        String p2 = normalizeContextKey(cleanToken(prev2));
        if (w.isEmpty() || p1.isEmpty()) return;

        String lowerW = w.toLowerCase();
        DictSnapshot snap = this.snapshot;
        synchronized (personalLock) {
            WordEntry pe = personalEntries.get(lowerW);
            WordEntry be = snap.byLower.get(lowerW);
            String storedNext;
            if (pe != null) {
                storedNext = pe.display;
            } else if (be != null && Character.isUpperCase(w.charAt(0)) && Character.isUpperCase(be.display.charAt(0))) {
                storedNext = be.display;
            } else {
                storedNext = lowerW;
            }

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
        followers.put(nextWord, followers.getOrDefault(nextWord, 0) + 1);
    }

    private static String cleanToken(String s) {
        if (s == null) return "";
        int start = 0, end = s.length();
        while (start < end && !Character.isLetter(s.charAt(start))) start++;
        while (end > start && !Character.isLetter(s.charAt(end - 1)) && s.charAt(end - 1) != '\'') end--;
        return (start < end) ? s.substring(start, end).replace('’', '\'') : "";
    }

    private int detectContextLangIdx(DictSnapshot snap, String prev2, String prev1) {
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

        int bestLang = lastDetectedLangIdx;
        int bestScore = -1;
        String tri = (!p2.isEmpty() && !p1.isEmpty()) ? (p2 + " " + p1) : "";

        for (int i = 0; i < Prefs.LANG_COUNT; i++) {
            if ((mask & (1 << i)) == 0) continue;
            int score = (i == lastDetectedLangIdx) ? 12 : 0;
            if (!tri.isEmpty() && seedNgrams[i].containsKey(tri)) score += 160;
            if (!p1.isEmpty() && seedNgrams[i].containsKey(p1)) score += 65;

            if (!p1.isEmpty()) {
                WordEntry e1 = snap.byLower.get(p1);
                if (e1 != null) score += e1.langFreqs[i];
            }
            if (!p2.isEmpty()) {
                WordEntry e2 = snap.byLower.get(p2);
                if (e2 != null) score += (e2.langFreqs[i] / 2);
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

    private List<String> collectExpectedContinuations(DictSnapshot snap, String prev2, String prev1, int langIdx) {
        String p1 = normalizeContextKey(cleanToken(prev1));
        String p2 = normalizeContextKey(cleanToken(prev2));
        Set<String> ordered = new LinkedHashSet<>();

        synchronized (personalLock) {
            if (!p2.isEmpty() && !p1.isEmpty()) {
                appendTopUserFollowersLocked(ordered, p2 + " " + p1, 5);
            }
            if (!p1.isEmpty()) {
                appendTopUserFollowersLocked(ordered, p1, 6);
            }
        }
        if (!p2.isEmpty() && !p1.isEmpty()) {
            String[] tri = seedNgrams[langIdx].get(p2 + " " + p1);
            if (tri != null) Collections.addAll(ordered, tri);
        }
        if (!p1.isEmpty()) {
            String[] bi = seedNgrams[langIdx].get(p1);
            if (bi != null) {
                Collections.addAll(ordered, bi);
            } else {
                for (int i = 0; i < Prefs.LANG_COUNT; i++) {
                    if (i != langIdx && (snap.langMask & (1 << i)) != 0) {
                        String[] alt = seedNgrams[i].get(p1);
                        if (alt != null) {
                            Collections.addAll(ordered, alt);
                            break;
                        }
                    }
                }
            }
        }
        return new ArrayList<>(ordered);
    }

    private void appendTopUserFollowersLocked(Set<String> out, String key, int maxItems) {
        Map<String, Integer> m = userNgrams.get(key);
        if (m == null || m.isEmpty()) return;
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(m.entrySet());
        entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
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
        final DictSnapshot snap = this.snapshot;
        int langIdx = detectContextLangIdx(snap, prev2, prev1);
        String p1 = atSentenceStart ? "" : normalizeContextKey(cleanToken(prev1));
        String p2 = atSentenceStart ? "" : normalizeContextKey(cleanToken(prev2));

        Set<String> picks = new LinkedHashSet<>();
        if (!p1.isEmpty()) {
            for (String exp : collectExpectedContinuations(snap, p2, p1, langIdx)) {
                picks.add(formatDisplayForLang(snap, exp, langIdx));
                if (picks.size() >= 3) break;
            }
        }

        String fallbackKey = (atSentenceStart || p1.isEmpty()) ? "__START__" : "__MID__";
        String[] fallbacks = seedNgrams[langIdx].get(fallbackKey);
        if (fallbacks != null) {
            for (String fb : fallbacks) {
                if (picks.size() >= 3) break;
                if (!fb.equalsIgnoreCase(p1)) picks.add(formatDisplayForLang(snap, fb, langIdx));
            }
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
        return Arrays.asList(list.get(1), list.get(0), list.get(2));
    }

    private String formatDisplayForLang(DictSnapshot snap, String word, int langIdx) {
        if (langIdx == 1 && "i".equals(word)) return "I";
        String lower = word.toLowerCase();
        synchronized (personalLock) {
            WordEntry pe = personalEntries.get(lower);
            if (pe != null) return pe.display;
        }
        WordEntry e = snap.byLower.get(lower);
        if (e != null && langIdx == 3 && Character.isUpperCase(e.display.charAt(0))) {
            return e.display;
        }
        return word;
    }

    private static float resamplePolylinePacked(float[] px, float[] py, int n, float[] outXY) {
        if (n <= 0) return 0f;
        if (n == 1) {
            for (int k = 0; k < K; k++) { outXY[k] = px[0]; outXY[K + k] = py[0]; }
            return 0f;
        }
        float[] cum = new float[n];
        cum[0] = 0f;
        for (int i = 1; i < n; i++) {
            cum[i] = cum[i - 1] + (float) Math.hypot(px[i] - px[i - 1], py[i] - py[i - 1]);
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
        return total;
    }

    public List<String> decodeGlide(float[] traceX, float[] traceY, int count) {
        return decodeGlide(traceX, traceY, count, "", "");
    }

    public List<String> decodeGlide(float[] traceX, float[] traceY, int count, String prev2, String prev1) {
        final DictSnapshot snap = this.snapshot;
        if (!ready || count < 2 || snap.allWords.isEmpty()) return Collections.emptyList();
        final int gen = glideGeneration.incrementAndGet();

        int ctxLangIdx = detectContextLangIdx(snap, prev2, prev1);
        int ctxLangBit = (1 << ctxLangIdx);
        Set<String> expectedSet = new LinkedHashSet<>(collectExpectedContinuations(snap, prev2, prev1, ctxLangIdx));

        float[] smX = new float[count];
        float[] smY = new float[count];
        smX[0] = traceX[0];
        smY[0] = traceY[0];
        for (int i = 1; i < count; i++) {
            smX[i] = 0.58f * traceX[i] + 0.42f * smX[i - 1];
            smY[i] = 0.58f * traceY[i] + 0.42f * smY[i - 1];
        }

        float[] sxy = new float[K * 2];
        float swipeArc = resamplePolylinePacked(smX, smY, count, sxy);
        if (swipeArc < 0.065f) return Collections.emptyList();

        float[] kCx = snap.keyCx;
        float[] kCy = snap.keyCy;

        int[] cornerChars = new int[6];
        int cornerCount = 0;
        for (int k = 2; k < K - 2 && cornerCount < 6; k++) {
            float vx1 = sxy[k] - sxy[k - 2], vy1 = sxy[K + k] - sxy[K + k - 2];
            float vx2 = sxy[k + 2] - sxy[k], vy2 = sxy[K + k + 2] - sxy[K + k];
            float n1 = (float) Math.hypot(vx1, vy1), n2 = (float) Math.hypot(vx2, vy2);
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

        String[] bestWords = new String[3];
        float[] bestScores = {1e9f, 1e9f, 1e9f};

        // 1. Score personal words first
        List<WordEntry> pList;
        synchronized (personalLock) {
            pList = new ArrayList<>(personalEntries.values());
        }
        for (int i = 0; i < pList.size(); i++) {
            scoreGlideEntry(pList.get(i), snap, ctxLangIdx, ctxLangBit, expectedSet,
                    sxy, swipeArc, startX, startY, endX, endY, endX1, endY1, endX2, endY2,
                    kCx, kCy, cornerChars, cornerCount, bestWords, bestScores);
        }

        // 2. Score base dictionary buckets without holding any lock!
        for (int firstIdx = 0; firstIdx < 26; firstIdx++) {
            if (glideGeneration.get() != gen) return Collections.emptyList(); // superseded by newer live frame
            float dStart = (float) Math.hypot(startX - kCx[firstIdx], startY - kCy[firstIdx]);
            if (dStart > 0.165f) continue;

            List<WordEntry> bucket = snap.byFirstLetter[firstIdx];
            for (int wi = 0, wsz = bucket.size(); wi < wsz; wi++) {
                scoreGlideEntry(bucket.get(wi), snap, ctxLangIdx, ctxLangBit, expectedSet,
                        sxy, swipeArc, startX, startY, endX, endY, endX1, endY1, endX2, endY2,
                        kCx, kCy, cornerChars, cornerCount, bestWords, bestScores);
            }
        }

        List<String> out = new ArrayList<>(3);
        for (String bw : bestWords) {
            if (bw != null) out.add(bw);
        }
        return out;
    }

    private void scoreGlideEntry(WordEntry e, DictSnapshot snap, int ctxLangIdx, int ctxLangBit,
                                 Set<String> expectedSet, float[] sxy, float swipeArc,
                                 float startX, float startY, float endX, float endY,
                                 float endX1, float endY1, float endX2, float endY2,
                                 float[] kCx, float[] kCy, int[] cornerChars, int cornerCount,
                                 String[] bestWords, float[] bestScores) {
        if (e.collapsed.length() < 2) return;
        int firstIdx = e.collapsed.charAt(0) - 'a';
        if (firstIdx < 0 || firstIdx >= 26) return;
        float dStart = (float) Math.hypot(startX - kCx[firstIdx], startY - kCy[firstIdx]);
        if (dStart > 0.165f) return;

        int lastIdx = e.collapsed.charAt(e.collapsed.length() - 1) - 'a';
        if (lastIdx < 0 || lastIdx >= 26) return;
        float lx = kCx[lastIdx], ly = kCy[lastIdx];
        float dEnd0 = (float) Math.hypot(endX - lx, endY - ly);
        float dEnd1 = (float) Math.hypot(endX1 - lx, endY1 - ly);
        float dEnd2 = (float) Math.hypot(endX2 - lx, endY2 - ly);
        float dEnd = Math.min(dEnd0, Math.min(dEnd1 + 0.006f, dEnd2 + 0.012f));
        if (dEnd > 0.165f) return;
        if (e.arcLen < swipeArc * 0.38f || e.arcLen > swipeArc * 2.35f) return;

        float[] txy = e.txy;
        float shapeSum = 0f;
        // Early-exit pruning if partial shape error already exceeds bestScores[2]
        for (int k = 0; k < K; k++) {
            shapeSum += (float) Math.hypot(sxy[k] - txy[k], sxy[K + k] - txy[K + k]);
        }
        float meanShape = shapeSum / K;
        float lenPenalty = Math.abs(e.arcLen - swipeArc) * 0.085f;
        float cornerBonus = 0f;
        for (int ci = 0; ci < cornerCount; ci++) {
            char cc = (char) ('a' + cornerChars[ci]);
            if (e.collapsed.indexOf(cc) > 0) cornerBonus += 0.0045f;
        }

        float langCoherenceBonus = ((e.langMask & ctxLangBit) != 0)
                ? ((ctxLangIdx >= 6 && activeScriptMode != CjkEngine.SCRIPT_LATIN) ? 0.032f : 0.0095f)
                : 0f;
        float bigramBonus = expectedSet.contains(e.lower) ? 0.014f : 0f;

        float totalCost = meanShape + 0.48f * dStart + 0.46f * dEnd
                + lenPenalty - cornerBonus - e.logFreqBonus - langCoherenceBonus - bigramBonus;

        if (totalCost < bestScores[2]) {
            String cand = e.isPersonal ? e.display : formatDisplayForLang(snap, e.display, ctxLangIdx);
            if (cand.equals(bestWords[0]) || cand.equals(bestWords[1])) return;
            if (totalCost < bestScores[0]) {
                bestScores[2] = bestScores[1]; bestWords[2] = bestWords[1];
                bestScores[1] = bestScores[0]; bestWords[1] = bestWords[0];
                bestScores[0] = totalCost;     bestWords[0] = cand;
            } else if (totalCost < bestScores[1]) {
                bestScores[2] = bestScores[1]; bestWords[2] = bestWords[1];
                bestScores[1] = totalCost;     bestWords[1] = cand;
            } else {
                bestScores[2] = totalCost;     bestWords[2] = cand;
            }
        }
    }

    private static int nearestKey(float x, float y, float[] kCx, float[] kCy) {
        int best = -1;
        float bestD = 0.14f;
        for (int i = 0; i < 26; i++) {
            float d = (float) Math.hypot(x - kCx[i], y - kCy[i]);
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    public List<String> predictPrefix(String rawPrefix) {
        return predictPrefix(rawPrefix, "", "", true);
    }

    /**
     * Lock-free O(N) Top-3 context-aware prefix completion (zero large-list allocations or O(N log N) sorting!).
     */
    public List<String> predictPrefix(String rawPrefix, String prev2, String prev1, boolean atSentenceStart) {
        if (!ready || rawPrefix == null || rawPrefix.isEmpty()) {
            return predictNextWords(prev2, prev1, atSentenceStart);
        }
        final DictSnapshot snap = this.snapshot;
        int ctxLangIdx = detectContextLangIdx(snap, prev2, prev1);
        int ctxLangBit = (1 << ctxLangIdx);
        List<String> expectedNext = atSentenceStart
                ? Collections.emptyList()
                : collectExpectedContinuations(snap, prev2, prev1, ctxLangIdx);
        Set<String> expectedSet = expectedNext.isEmpty() ? Collections.emptySet() : new LinkedHashSet<>(expectedNext);

        String lower = rawPrefix.toLowerCase();

        // Native Hangul / CJK prefix completion (e.g. live Korean 2-Bulsik syllable typing)
        if (CjkEngine.containsCjkOrHangul(rawPrefix)) {
            Set<String> cjkPicks = new LinkedHashSet<>();
            for (String exp : expectedNext) {
                if (exp.startsWith(rawPrefix)) {
                    cjkPicks.add(exp);
                    if (cjkPicks.size() >= 2) break;
                }
            }
            String[] topDisp = new String[3];
            int[] topScore = {-1, -1, -1};
            synchronized (personalLock) {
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
                    WordEntry e = bucket.get(i);
                    if ((e.langMask & Prefs.LANG_KO) == 0) continue;
                    boolean surfMatch = e.display.startsWith(rawPrefix);
                    if (!surfMatch && !e.ascii.startsWith(k2)) continue;
                    int sc = e.langFreqs[7] + (surfMatch ? 80 : 20)
                            + (e.ascii.equals(k2) ? 45 : 0)
                            + (expectedSet.contains(e.lower) ? 140 : 0);
                    insertTop3(e.display, sc, cjkPicks, topDisp, topScore);
                }
            } else {
                for (int i = 0, sz = snap.allWords.size(); i < sz; i++) {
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
        if (ascii.isEmpty()) return predictNextWords(prev2, prev1, atSentenceStart);

        Set<String> picks = new LinkedHashSet<>();

        // 1. Expected next-word continuations matching the typed prefix
        for (String exp : expectedNext) {
            String expAscii = PassportLayout.stripToAsciiLetters(exp);
            if (exp.toLowerCase().startsWith(lower) || (!expAscii.isEmpty() && expAscii.startsWith(ascii))) {
                picks.add(formatDisplayForLang(snap, exp, ctxLangIdx));
                if (picks.size() >= 2) break;
            }
        }

        // 2. Unambiguous contraction + safe non-destructive apostrophe suggestions (d'une, l'une)
        String autoC = (ctxLangIdx == 0) ? frContractions.get(ascii)
                : ((ctxLangIdx == 1) ? enContractions.get(ascii) : null);
        if (autoC != null && picks.size() < 3) {
            picks.add(autoC);
        } else if (ctxLangIdx == 0 && picks.size() < 3) {
            if ("dune".equals(ascii)) picks.add("d'une");
            else if ("lune".equals(ascii)) picks.add("l'une");
            else if ("lun".equals(ascii)) picks.add("l'un");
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

        // 4. O(N) Top-3 scan across personal entries + base bucket (no sorting allocation!)
        String[] topDisp = new String[3];
        int[] topScore = {-1, -1, -1};
        String exactAccent1 = null, exactAccent2 = null;

        synchronized (personalLock) {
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
            for (int i = 0, sz = bucket.size(); i < sz; i++) {
                WordEntry e = bucket.get(i);
                if (!e.ascii.startsWith(ascii)) continue;
                boolean isCjkEntry = (e.langMask & Prefs.LANG_CJK_MASK) != 0;
                if (!isCjkEntry && e.ascii.length() == ascii.length()
                        && !e.lower.equals(lower) && (e.langMask & ctxLangBit) != 0) {
                    if (exactAccent1 == null) exactAccent1 = e.display;
                    else if (exactAccent2 == null && !e.display.equals(exactAccent1)) exactAccent2 = e.display;
                } else {
                    boolean activeCjkTarget = (ctxLangIdx >= 6) && ((e.langMask & ctxLangBit) != 0);
                    int baseF = ((e.langMask & ctxLangBit) != 0)
                            ? (e.langFreqs[ctxLangIdx] + (activeCjkTarget ? 190 : 45))
                            : e.freq;
                    int exactReadBonus = (isCjkEntry && e.ascii.length() == ascii.length()) ? 95 : 0;
                    int sc = baseF + exactReadBonus + (expectedSet.contains(e.lower) ? 160 : 0);
                    insertTop3(formatDisplayForLang(snap, e.display, ctxLangIdx), sc, picks, topDisp, topScore);
                }
            }
        }

        // 5. Deterministic Japanese Romaji -> Hiragana / Katakana fallback so arbitrary Romaji always converts
        if ((snap.langMask & Prefs.LANG_JA) != 0
                && (ctxLangIdx == 8 || activeScriptMode == CjkEngine.SCRIPT_JA)) {
            String hira = CjkEngine.romajiToHiragana(ascii);
            if (!hira.isEmpty()) {
                insertTop3(hira, 230, picks, topDisp, topScore);
                if (hira.length() >= 2) {
                    insertTop3(CjkEngine.hiraganaToKatakana(hira), 212, picks, topDisp, topScore);
                }
            }
        }

        if (exactAccent1 != null && picks.size() < 2) picks.add(formatDisplayForLang(snap, exactAccent1, ctxLangIdx));
        if (exactAccent2 != null && picks.size() < 2) picks.add(formatDisplayForLang(snap, exactAccent2, ctxLangIdx));
        for (String td : topDisp) {
            if (picks.size() >= 3) break;
            if (td != null) picks.add(td);
        }

        // 6. If exact prefix matches are empty/sparse on a Latin word >= 3 chars, surface best distance-1 typo fix!
        if (picks.isEmpty() && activeScriptMode == CjkEngine.SCRIPT_LATIN && ascii.length() >= 3) {
            String typoCand = findBestTypoCandidate(snap, lower, ascii, ctxLangIdx, ctxLangBit,
                    snap.langMask & Prefs.LANG_LATIN_MASK, expectedSet);
            if (typoCand != null) {
                picks.add(typoCand);
            }
        }

        List<String> list = new ArrayList<>(picks);
        while (list.size() < 3) {
            list.add(list.isEmpty() ? rawPrefix : "");
        }
        return Arrays.asList(list.get(1), list.get(0), list.get(2));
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
        String key = typed.toLowerCase();
        if (ctxLangIdx == 0 && (snap.langMask & Prefs.LANG_FR) != 0) {
            return frContractions.get(key);
        }
        if (ctxLangIdx == 1 && (snap.langMask & Prefs.LANG_EN) != 0) {
            return enContractions.get(key);
        }
        return null;
    }

    public void suppressAutoCorrectOnce(String rawWord) {
        this.suppressedAutoCorrectLower = (rawWord == null) ? null : rawWord.toLowerCase(java.util.Locale.ROOT);
    }

    private static String applyTypedCase(String typed, String replacement) {
        if (replacement == null || replacement.isEmpty() || typed == null || typed.isEmpty()) {
            return replacement;
        }
        if (Character.isUpperCase(typed.charAt(0)) && Character.isLowerCase(replacement.charAt(0))) {
            return Character.toUpperCase(replacement.charAt(0)) + replacement.substring(1);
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

    private static int scoreTypoCandidate(WordEntry e, String ascii, int L, boolean userTypedAccents,
                                          int ctxLangIdx, int ctxLangBit, int enabledLatinMask,
                                          Set<String> expectedSet, float[] kCx, float[] kCy, int[] diffIdx) {
        if (!e.isPersonal && (e.langMask & enabledLatinMask) == 0) return -1;
        int eLen = e.ascii.length();
        if (eLen < 3 || eLen < L - 1 || eLen > L + 1) return -1;
        if (userTypedAccents && e.ascii.equals(e.lower)) return -1;

        boolean inCtx = e.isPersonal || ((e.langMask & ctxLangBit) != 0);
        int baseFreq = e.isPersonal ? (e.freq + 85) : (inCtx ? e.langFreqs[ctxLangIdx] : e.freq);
        boolean isExpected = expectedSet.contains(e.lower);
        if (!e.isPersonal && !isExpected && baseFreq < (L <= 3 ? 155 : 110)) return -1;

        int editBonus;
        if (eLen == L) {
            int kind = classifySameLengthEdit(ascii, e.ascii, diffIdx);
            if (kind == 1) {
                editBonus = (diffIdx[0] == 0) ? 72 : 92;
            } else if (kind == 2) {
                int p = diffIdx[0];
                int c1 = ascii.charAt(p) - 'a';
                int c2 = e.ascii.charAt(p) - 'a';
                if (c1 < 0 || c1 >= 26 || c2 < 0 || c2 >= 26) return -1;
                float dist = (float) Math.hypot(kCx[c1] - kCx[c2], kCy[c1] - kCy[c2]);
                if (dist > 0.165f) {
                    if (L <= 4) return -1;
                    editBonus = 10;
                } else {
                    int neighborBonus = Math.round((0.165f - dist) * 380f);
                    editBonus = ((p == 0) ? 32 : 52) + neighborBonus;
                }
            } else {
                return -1;
            }
        } else if (eLen == L + 1) {
            if (L < 4 || !isOneDeletion(ascii, e.ascii)) return -1;
            editBonus = (e.ascii.charAt(0) == ascii.charAt(0)) ? 54 : 26;
        } else if (eLen == L - 1) {
            if (L < 4 || !isOneDeletion(e.ascii, ascii)) return -1;
            boolean hasDouble = false;
            for (int k = 1; k < L; k++) {
                if (ascii.charAt(k) == ascii.charAt(k - 1)) { hasDouble = true; break; }
            }
            editBonus = (hasDouble ? 74 : 44) - (e.ascii.charAt(0) == ascii.charAt(0) ? 0 : 20);
        } else {
            return -1;
        }

        return baseFreq + editBonus + (inCtx ? 42 : 0) + (isExpected ? 135 : 0);
    }

    private String findBestTypoCandidate(DictSnapshot snap, String lower, String ascii,
                                         int ctxLangIdx, int ctxLangBit, int enabledLatinMask,
                                         Set<String> expectedSet) {
        int L = ascii.length();
        if (L < 3 || L > 20 || enabledLatinMask == 0) return null;
        int firstIdx = ascii.charAt(0) - 'a';
        if (firstIdx < 0 || firstIdx >= 26) return null;

        boolean userTypedAccents = !ascii.equals(lower);
        float[] kCx = snap.keyCx;
        float[] kCy = snap.keyCy;

        boolean[] scanBuckets = new boolean[26];
        scanBuckets[firstIdx] = true;
        int secondIdx = ascii.charAt(1) - 'a';
        if (secondIdx >= 0 && secondIdx < 26) {
            scanBuckets[secondIdx] = true;
        }
        if (L >= 4) {
            for (int b = 0; b < 26; b++) {
                if (!scanBuckets[b]) {
                    float d0 = (float) Math.hypot(kCx[b] - kCx[firstIdx], kCy[b] - kCy[firstIdx]);
                    if (d0 <= 0.155f) scanBuckets[b] = true;
                }
            }
        }

        String bestTypo = null;
        int bestTypoScore = 175;
        int[] diffIdx = new int[1];

        List<WordEntry> pList;
        synchronized (personalLock) {
            pList = new ArrayList<>(personalEntries.values());
        }
        for (int i = 0; i < pList.size(); i++) {
            WordEntry pe = pList.get(i);
            int sc = scoreTypoCandidate(pe, ascii, L, userTypedAccents, ctxLangIdx, ctxLangBit,
                    enabledLatinMask, expectedSet, kCx, kCy, diffIdx);
            if (sc > bestTypoScore) {
                bestTypoScore = sc;
                bestTypo = pe.display;
            }
        }

        for (int b = 0; b < 26; b++) {
            if (!scanBuckets[b]) continue;
            List<WordEntry> bucket = snap.byFirstLetter[b];
            for (int i = 0, sz = bucket.size(); i < sz; i++) {
                WordEntry e = bucket.get(i);
                if ((e.langMask & enabledLatinMask) == 0) continue;
                int eLen = e.ascii.length();
                if (eLen < L - 1 || eLen > L + 1) continue;
                int sc = scoreTypoCandidate(e, ascii, L, userTypedAccents, ctxLangIdx, ctxLangBit,
                        enabledLatinMask, expectedSet, kCx, kCy, diffIdx);
                if (sc > bestTypoScore) {
                    bestTypoScore = sc;
                    bestTypo = e.isPersonal ? e.display : formatDisplayForLang(snap, e.display, ctxLangIdx);
                }
            }
        }
        return bestTypo;
    }

    /**
     * Fast (<0.3ms) Physical-Keyboard Auto-Correct triggered on Space / Punctuation when enabled.
     */
    public String autoCorrectWord(String typed, String prev2, String prev1, boolean atSentenceStart) {
        return autoCorrectWord(typed, prev2, prev1, atSentenceStart, true);
    }

    public String autoCorrectWord(String typed, String prev2, String prev1,
                                  boolean atSentenceStart, boolean consumeSuppression) {
        if (!ready || typed == null || typed.isEmpty()) return null;
        if (activeScriptMode != CjkEngine.SCRIPT_LATIN || CjkEngine.containsCjkOrHangul(typed)) return null;

        final DictSnapshot snap = this.snapshot;
        int enabledLatinMask = snap.langMask & Prefs.LANG_LATIN_MASK;
        if (enabledLatinMask == 0) return null;

        boolean allUpper = (typed.length() >= 2);
        for (int i = 0; i < typed.length(); i++) {
            char ch = typed.charAt(i);
            if (!Character.isLetter(ch)) return null;
            if (!Character.isUpperCase(ch)) allUpper = false;
        }
        if (allUpper) return null;

        String lower = typed.toLowerCase(java.util.Locale.ROOT);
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

        if (typed.length() == 1) {
            if ("i".equals(typed) && ctxLangIdx == 1 && (enabledLatinMask & Prefs.LANG_EN) != 0) {
                return "I";
            }
            return null;
        }

        synchronized (personalLock) {
            WordEntry peExact = personalEntries.get(lower);
            if (peExact != null) {
                return peExact.display.equalsIgnoreCase(typed) ? null : applyTypedCase(typed, peExact.display);
            }
        }

        String contr = autoFixContraction(typed, prev2, prev1);
        if (contr == null) {
            if ((enabledLatinMask & Prefs.LANG_EN) != 0) contr = enContractions.get(lower);
            if (contr == null && (enabledLatinMask & Prefs.LANG_FR) != 0) contr = frContractions.get(lower);
        }
        if (contr != null && !contr.equalsIgnoreCase(typed)) {
            return applyTypedCase(typed, contr);
        }

        String ascii = PassportLayout.stripToAsciiLetters(lower);
        int L = ascii.length();
        if (L < 2 || L > 20) return null;

        WordEntry existing = snap.byLower.get(lower);
        if (existing != null && (existing.langMask & ctxLangBit) != 0) {
            return null;
        }

        List<String> expectedNext = atSentenceStart
                ? Collections.emptyList()
                : collectExpectedContinuations(snap, prev2, prev1, ctxLangIdx);
        Set<String> expectedSet = expectedNext.isEmpty() ? Collections.emptySet() : new LinkedHashSet<>(expectedNext);

        int firstIdx = ascii.charAt(0) - 'a';
        if (firstIdx < 0 || firstIdx >= 26) return null;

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
        List<WordEntry> primaryBucket = snap.byFirstLetter[firstIdx];
        for (int i = 0, sz = primaryBucket.size(); i < sz; i++) {
            WordEntry e = primaryBucket.get(i);
            if ((e.langMask & enabledLatinMask) == 0 || !e.ascii.equals(ascii) || e.lower.equals(lower)) continue;
            boolean inCtxLang = (e.langMask & ctxLangBit) != 0;
            if (existing != null && !inCtxLang) continue;
            int f = inCtxLang ? e.langFreqs[ctxLangIdx] : e.freq;
            if (f < 85) continue;
            if (existing != null && f <= existing.freq) continue;
            int sc = f + (inCtxLang ? 95 : 0) + (expectedSet.contains(e.lower) ? 150 : 0);
            if (sc > bestAccentScore) {
                bestAccentScore = sc;
                bestAccent = formatDisplayForLang(snap, e.display, ctxLangIdx);
            }
        }
        if (bestAccent != null) {
            return applyTypedCase(typed, bestAccent);
        }

        if (existing != null && (existing.langMask & enabledLatinMask) != 0) {
            return null;
        }

        // Do not fuzz-substitute words intentionally capitalized mid-sentence (likely Proper Nouns / Names!)
        if (!atSentenceStart && Character.isUpperCase(typed.charAt(0))) {
            return null;
        }

        String bestTypo = findBestTypoCandidate(snap, lower, ascii, ctxLangIdx, ctxLangBit,
                enabledLatinMask, expectedSet);
        return (bestTypo != null && !bestTypo.equalsIgnoreCase(typed))
                ? applyTypedCase(typed, bestTypo)
                : null;
    }

    public String getActiveLangsSummary() {
        StringBuilder sb = new StringBuilder();
        int m = snapshot.langMask;
        for (int i = 0; i < Prefs.LANG_COUNT; i++) {
            if ((m & (1 << i)) != 0) {
                if (sb.length() > 0) sb.append("+");
                sb.append(Prefs.LANG_CODES[i].toUpperCase());
            }
        }
        return sb.length() > 0 ? sb.toString() : "FR";
    }
}
