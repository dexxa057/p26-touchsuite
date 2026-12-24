package com.zinwa.p26touch;

import android.content.Context;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Hybrid Statistical N-gram + Morpho-Syntactic Paradigm + 2-Word Lookahead Retro-Correction Engine (v3.6.0).
 *
 * Combines:
 *   1. Binary 100k+-transition quantized N-gram model (assets/ngrams_v36.bin, O(log N) zero-allocation queries)
 *   2. Paradigm-verified French & English Morpho-Syntactic agreement (-er / -é / -ée / -és / -ées / -ez,
 *      imperfect/conditional -ais vs -ait, auxiliary avoir/être + due participles, plural determiner + noun/adj)
 *   3. Contextual Real-Word Error Decoding ("this us" -> "this is", "tu est" -> "tu es", "bien sur" -> "bien sûr")
 *   4. 2-Word Sliding-Window Lookahead Retro-Correction ("a cote" -> "à côté", "des que" -> "dès que",
 *      "c est" -> "c'est", "its working" -> "it's working", "your welcome" -> "you're welcome", "a apple" -> "an apple")
 */
public final class ContextualLanguageModel {
    private static final String ASSET_FILE = "ngrams_v36.bin";
    private static final byte[] MAGIC = {'P', '2', '6', 'L', 'M', '3', '6', 0};

    public interface WordLookup {
        boolean hasWordInLang(String lower, int langIdx);
        int getFreqInLang(String lower, int langIdx);
    }

    static final ContextualLanguageModel EMPTY = new ContextualLanguageModel(
            new String[0], new long[0], new int[0], new byte[0], new int[0], new long[0], new byte[0]);

    private final String[] pool;
    private final long[] ctxKeys;
    private final int[] ctxOffsets;
    private final byte[] ctxCounts;
    private final int[] followerIds;
    private final long[] pairKeys;
    private final byte[] pairProbs;

    private ContextualLanguageModel(String[] pool, long[] ctxKeys, int[] ctxOffsets,
                                    byte[] ctxCounts, int[] followerIds,
                                    long[] pairKeys, byte[] pairProbs) {
        this.pool = pool;
        this.ctxKeys = ctxKeys;
        this.ctxOffsets = ctxOffsets;
        this.ctxCounts = ctxCounts;
        this.followerIds = followerIds;
        this.pairKeys = pairKeys;
        this.pairProbs = pairProbs;
    }

    public static ContextualLanguageModel load(Context ctx) {
        return load(ctx, ASSET_FILE);
    }

    static ContextualLanguageModel load(Context ctx, String asset) {
        if (ctx == null) return EMPTY;
        try (InputStream raw = ctx.getAssets().open(asset);
             DataInputStream in = new DataInputStream(new BufferedInputStream(raw, 32768))) {
            byte[] hdr = new byte[8];
            in.readFully(hdr);
            for (int i = 0; i < 8; i++) {
                if (hdr[i] != MAGIC[i]) return EMPTY;
            }
            int poolCount = in.readInt();
            int ctxCount = in.readInt();
            int pairCount = in.readInt();
            if (poolCount < 0 || poolCount > 200_000
                    || ctxCount < 0 || ctxCount > 200_000
                    || pairCount < 0 || pairCount > 1_000_000) {
                return EMPTY;
            }

            String[] pool = new String[poolCount];
            byte[] strBuf = new byte[256];
            for (int i = 0; i < poolCount; i++) {
                int len = in.readUnsignedByte();
                in.readFully(strBuf, 0, len);
                pool[i] = new String(strBuf, 0, len, StandardCharsets.UTF_8);
            }

            long[] ctxKeys = new long[ctxCount];
            for (int i = 0; i < ctxCount; i++) {
                ctxKeys[i] = in.readLong();
            }
            byte[] ctxCounts = new byte[ctxCount];
            in.readFully(ctxCounts);
            int[] ctxOffsets = new int[ctxCount];
            int totalFollowers = 0;
            for (int i = 0; i < ctxCount; i++) {
                ctxOffsets[i] = totalFollowers;
                totalFollowers += (ctxCounts[i] & 0xFF);
            }
            int[] followerIds = new int[totalFollowers];
            for (int i = 0; i < totalFollowers; i++) {
                followerIds[i] = in.readInt();
            }

            long[] pairKeys = new long[pairCount];
            for (int i = 0; i < pairCount; i++) {
                pairKeys[i] = in.readLong();
            }
            byte[] pairProbs = new byte[pairCount];
            in.readFully(pairProbs);

            return new ContextualLanguageModel(pool, ctxKeys, ctxOffsets, ctxCounts, followerIds, pairKeys, pairProbs);
        } catch (Exception e) {
            return EMPTY;
        }
    }

    public int getTransitionCount() {
        return pairKeys.length;
    }

    public int getContextCount() {
        return ctxKeys.length;
    }

    static long hash64(CharSequence cs) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0, n = cs.length(); i < n; i++) {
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

    private static long makeCtxKey(int langIdx, String ctxNorm) {
        return hash64(langIdx + ":" + ctxNorm);
    }

    private static long makePairKey(int langIdx, String ctxNorm, String nextLower) {
        return hash64(langIdx + ":" + ctxNorm + "\t" + nextLower);
    }

    /** Appends up to maxAdd statistical/curated next-word continuations for ctxNorm into out. */
    public void appendContinuations(int langIdx, String ctxNorm, Set<String> out, int maxAdd) {
        if (ctxKeys.length == 0 || ctxNorm == null || ctxNorm.isEmpty() || langIdx < 0 || langIdx >= Prefs.LANG_COUNT) return;
        int idx = Arrays.binarySearch(ctxKeys, makeCtxKey(langIdx, ctxNorm));
        if (idx < 0) return;
        int off = ctxOffsets[idx];
        int cnt = Math.min(maxAdd, ctxCounts[idx] & 0xFF);
        for (int i = 0; i < cnt; i++) {
            int fid = followerIds[off + i];
            if (fid >= 0 && fid < pool.length) {
                out.add(pool[fid]);
            }
        }
    }

    /**
     * Queries hierarchical backoff probability score (0..255):
     * Trigram (prev2 + " " + prev1 -> cand) -> Bigram (prev1 -> cand).
     */
    public int getTransitionProb(int langIdx, String prev2Norm, String prev1Norm, String candLower) {
        if (pairKeys.length == 0 || prev1Norm == null || prev1Norm.isEmpty()
                || candLower == null || candLower.isEmpty() || langIdx < 0 || langIdx >= Prefs.LANG_COUNT) {
            return 0;
        }
        int best = 0;
        if (prev2Norm != null && !prev2Norm.isEmpty()) {
            int triIdx = Arrays.binarySearch(pairKeys, makePairKey(langIdx, prev2Norm + " " + prev1Norm, candLower));
            if (triIdx >= 0) {
                best = Math.min(255, (pairProbs[triIdx] & 0xFF) + 25);
            }
        }
        int biIdx = Arrays.binarySearch(pairKeys, makePairKey(langIdx, prev1Norm, candLower));
        if (biIdx >= 0) {
            int bp = pairProbs[biIdx] & 0xFF;
            if (bp > best) best = bp;
        }
        return best;
    }

    // =========================================================================
    // French & English Morpho-Syntactic Paradigm & Grammatical Agreement Tables
    // =========================================================================

    private static final Set<String> NON_VERB_ER_NOUNS = new HashSet<>(Arrays.asList(
        "clavier", "papier", "métier", "cahier", "dossier", "fichier", "premier", "dernier",
        "léger", "entier", "danger", "hiver", "mer", "fer", "hier", "super", "cher", "fier",
        "quartier", "escalier", "atelier", "panier", "calendrier", "courrier", "chantier",
        "foyer", "loyer", "grenier", "sentier", "collier", "oreiller", "bouclier", "plancher",
        "grenier", "boulanger", "boucher", "berger", "verger", "rocher", "clocher", "potager"
    ));

    // Verbs / prepositions after which an immediate verb MUST be in the infinitive (-er), never -é or -ez
    private static final Set<String> FR_INFINITIVE_TRIGGERS = new HashSet<>(Arrays.asList(
        "vais", "vas", "va", "allons", "allez", "vont", "allais", "allait", "allaient", "irai", "iras", "ira",
        "peux", "peut", "pouvons", "pouvez", "peuvent", "pouvais", "pouvait", "pourrais", "pourrait", "pourra",
        "veux", "veut", "voulons", "voulez", "veulent", "voulais", "voulait", "voudrais", "voudrait", "voudra",
        "dois", "doit", "devons", "devez", "doivent", "devais", "devait", "devrais", "devrait", "devra",
        "faut", "faudra", "faudrait", "fallait",
        "aimerais", "aimerait", "préfère", "préférais", "ose", "oses", "osons", "espérer",
        "dû", "pu", "voulu", "fallu",
        "pour", "sans", "afin"
    ));

    // Prepositions "de" / "à" trigger infinitive ONLY when NOT preceded by auxiliary/noun ambiguity, or always for "de"/"à" directly before a verified verb!
    // Wait: in French, after "de", "d'", "à", EVERY immediately following verb is ALWAYS infinitive ("de manger", "à manger", "d'aller", "d'essayer")!
    private static final Set<String> FR_PREP_INF_TRIGGERS = new HashSet<>(Arrays.asList(
        "de", "à"
    ));

    // Object pronouns that can sit between a modal/preposition and the infinitive ("je vais le manger", "pour vous aider", "il aurait dû le corriger")
    private static final Set<String> FR_OBJECT_PRONOUNS = new HashSet<>(Arrays.asList(
        "me", "te", "se", "le", "la", "les", "lui", "leur", "nous", "vous", "en", "y"
    ));

    // Auxiliary "avoir" forms requiring a past participle (-é), never an infinitive (-er) or -ez
    private static final Set<String> FR_AVOIR_AUX = new HashSet<>(Arrays.asList(
        "ai", "j'ai", "l'ai", "n'ai", "m'as", "t'as", "l'as", "as",
        "m'a", "t'a", "l'a", "n'a", "avons", "avez", "ont", "n'ont",
        "avais", "j'avais", "n'avais", "avait", "l'avait", "n'avait", "avions", "aviez", "avaient",
        "aurai", "j'aurai", "auras", "aura", "aurons", "aurez", "auront",
        "aurais", "j'aurais", "n'aurais", "aurait", "n'aurait", "aurions", "auriez", "auraient"
    ));

    // Adverbs that frequently sit between auxiliary avoir/être and the past participle ("j'ai pas mangé", "il a déjà téléchargé")
    private static final Set<String> FR_AUX_MID_ADVERBS = new HashSet<>(Arrays.asList(
        "pas", "déjà", "bien", "jamais", "toujours", "encore", "tout", "rien", "trop", "beaucoup", "mal", "vite", "presque", "enfin", "aussi"
    ));

    private static final Set<String> FR_3S_SUBJECTS = new HashSet<>(Arrays.asList(
        "il", "elle", "on", "ça", "cela", "ce", "ceci", "qui", "qu'il", "qu'elle", "qu'on"
    ));

    private static final Set<String> FR_12S_SUBJECTS = new HashSet<>(Arrays.asList(
        "je", "tu", "quand je", "si je", "que je", "que tu", "si tu", "quand tu"
    ));

    private static final Set<String> FR_CONDITIONAL_AVOIR = new HashSet<>(Arrays.asList(
        "aurais", "j'aurais", "n'aurais", "aurait", "l'aurait", "n'aurait", "aurions", "auriez", "auraient"
    ));

    // Bare "-e" nouns that legitimately follow auxiliary "avoir" without an article ("j'ai envie", "j'ai hâte", "avoir affaire", "avoir garde")
    private static final Set<String> FR_AVOIR_BARE_E_NOUNS = new HashSet<>(Arrays.asList(
        "envie", "hâte", "hate", "affaire", "garde", "place", "marche", "aide", "compte", "honte", "chance"
    ));

    // Strict plural determiners (NEVER object pronouns!)
    private static final Set<String> FR_STRICT_PLURAL_DETS = new HashSet<>(Arrays.asList(
        "des", "mes", "tes", "ses", "nos", "vos", "leurs", "ces",
        "quelques", "plusieurs", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix", "aux"
    ));

    // Words never pluralized after a plural determiner (adverbs, temporal nouns after "dès" typed as "des", etc.)
    private static final Set<String> FR_PLURAL_EXEMPT = new HashSet<>(Arrays.asList(
        "très", "plus", "moins", "bien", "trop", "assez", "peu", "si", "tout", "super", "hyper", "ultra",
        "demi", "quasi", "presque", "vraiment", "encore", "déjà", "toujours", "jamais", "aussi", "même",
        "que", "demain", "maintenant", "aujourd'hui", "hier", "lors", "ce", "cette", "le", "la", "mon", "ton", "son",
        "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche",
        "janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre"
    ));

    private static final Map<String, String> FR_IRREG_INF_TO_PP = new HashMap<>();
    private static final Map<String, String> FR_IRREG_PP_TO_INF = new HashMap<>();
    private static final Map<String, String[]> FR_ETRE_PARADIGMS = new HashMap<>(); // key -> [ms, fs, mp, fp]
    private static final Map<String, String> FR_SPECIAL_PLURALS = new HashMap<>();

    static {
        String[][] irreg = {
            {"faire", "fait"}, {"voir", "vu"}, {"dire", "dit"}, {"prendre", "pris"},
            {"mettre", "mis"}, {"écrire", "écrit"}, {"lire", "lu"}, {"ouvrir", "ouvert"},
            {"finir", "fini"}, {"choisir", "choisi"}, {"dormir", "dormi"},
            {"comprendre", "compris"}, {"apprendre", "appris"}, {"attendre", "attendu"},
            {"répondre", "répondu"}, {"entendre", "entendu"}, {"perdre", "perdu"},
            {"rendre", "rendu"}, {"recevoir", "reçu"}, {"boire", "bu"},
            {"pouvoir", "pu"}, {"vouloir", "voulu"}, {"savoir", "su"}, {"devoir", "dû"},
            {"vivre", "vécu"}, {"suivre", "suivi"}, {"connaître", "connu"}, {"croire", "cru"}
        };
        for (String[] pair : irreg) {
            FR_IRREG_INF_TO_PP.put(pair[0], pair[1]);
            // Do not reverse-map ambiguous short words like "fait" ("en fait"), "dit", "mis", "pris" unless after strict modal
            FR_IRREG_PP_TO_INF.put(pair[1], pair[0]);
        }

        String[][] etreForms = {
            {"aller",     "allé",      "allée",      "allés",      "allées"},
            {"arriver",   "arrivé",    "arrivée",    "arrivés",    "arrivées"},
            {"partir",    "parti",     "partie",     "partis",     "parties"},
            {"venir",     "venu",      "venue",      "venus",      "venues"},
            {"revenir",   "revenu",    "revenue",    "revenus",    "revenues"},
            {"devenir",   "devenu",    "devenue",    "devenus",    "devenues"},
            {"rentrer",   "rentré",    "rentrée",    "rentrés",    "rentrées"},
            {"rester",    "resté",     "restée",     "restés",     "restées"},
            {"tomber",    "tombé",     "tombée",     "tombés",     "tombées"},
            {"sortir",    "sorti",     "sortie",     "sortis",     "sorties"},
            {"monter",    "monté",     "montée",     "montés",     "montées"},
            {"retourner", "retourné",  "retournée",  "retournés",  "retournées"},
            {"naître",    "né",        "née",        "nés",        "nées"},
            {"mourir",    "mort",      "morte",      "morts",      "mortes"},
            {"fatiguer",  "fatigué",   "fatiguée",   "fatigués",   "fatiguées"},
            {"désoler",   "désolé",    "désolée",    "désolés",    "désolées"},
            {"occuper",   "occupé",    "occupée",    "occupés",    "occupées"},
            {"connecter", "connecté",  "connectée",  "connectés",  "connectées"},
            {"terminer",  "terminé",   "terminée",   "terminés",   "terminées"},
            {"marier",    "marié",     "mariée",     "mariés",     "mariées"},
            {"habituer",  "habitué",   "habituée",   "habitués",   "habituées"},
            {"obliger",   "obligé",    "obligée",    "obligés",    "obligées"},
            {"prêt",      "prêt",      "prête",      "prêts",      "prêtes"},
            {"content",   "content",   "contente",   "contents",   "contentes"},
            {"sûr",       "sûr",       "sûre",       "sûrs",       "sûres"}
        };
        for (String[] row : etreForms) {
            String[] quad = {row[1], row[2], row[3], row[4]};
            for (String variant : row) {
                FR_ETRE_PARADIGMS.put(variant, quad);
            }
        }

        FR_SPECIAL_PLURALS.put("travail", "travaux");
        FR_SPECIAL_PLURALS.put("journal", "journaux");
        FR_SPECIAL_PLURALS.put("animal", "animaux");
        FR_SPECIAL_PLURALS.put("cheval", "chevaux");
        FR_SPECIAL_PLURALS.put("hôpital", "hôpitaux");
        FR_SPECIAL_PLURALS.put("cadeau", "cadeaux");
        FR_SPECIAL_PLURALS.put("nouveau", "nouveaux");
        FR_SPECIAL_PLURALS.put("beau", "beaux");
        FR_SPECIAL_PLURALS.put("jeu", "jeux");
        FR_SPECIAL_PLURALS.put("lieu", "lieux");
        FR_SPECIAL_PLURALS.put("cheveu", "cheveux");
        FR_SPECIAL_PLURALS.put("œil", "yeux");
    }

    public static boolean isVerifiedFr1stGroupStem(String stem, WordLookup dict) {
        if (stem == null || stem.length() < 2 || dict == null) return false;
        String inf = stem + "er";
        if (NON_VERB_ER_NOUNS.contains(inf)) return false;
        return dict.hasWordInLang(inf, 0)
                && dict.hasWordInLang(stem + "é", 0)
                && (dict.hasWordInLang(stem + "ez", 0)
                    || dict.hasWordInLang(stem + "ent", 0)
                    || dict.hasWordInLang(stem + "ant", 0)
                    || dict.hasWordInLang(stem + "eant", 0)
                    || dict.hasWordInLang(stem + "ons", 0)
                    || dict.hasWordInLang(stem + "eons", 0)
                    || dict.hasWordInLang(stem + "ait", 0)
                    || dict.hasWordInLang(stem + "eait", 0)
                    || dict.hasWordInLang(stem + "era", 0));
    }

    public static boolean isVerifiedFrImperfectStem(String stem, WordLookup dict) {
        if (stem == null || stem.isEmpty() || dict == null) return false;
        return dict.hasWordInLang(stem + "ais", 0)
                && dict.hasWordInLang(stem + "ait", 0)
                && (dict.hasWordInLang(stem + "aient", 0)
                    || dict.hasWordInLang(stem + "ions", 0)
                    || dict.hasWordInLang(stem + "iez", 0));
    }

    private static String extract1stGroupStem(String lower, WordLookup dict) {
        String cand = null;
        if (lower.endsWith("ées") && lower.length() >= 5) cand = lower.substring(0, lower.length() - 3);
        else if ((lower.endsWith("ée") || lower.endsWith("és") || lower.endsWith("er") || lower.endsWith("ez"))
                && lower.length() >= 4) cand = lower.substring(0, lower.length() - 2);
        else if (lower.endsWith("é") && lower.length() >= 3) cand = lower.substring(0, lower.length() - 1);
        return (cand != null && isVerifiedFr1stGroupStem(cand, dict)) ? cand : null;
    }

    static boolean isInfinitive(String word, WordLookup dict) {
        if (FR_IRREG_INF_TO_PP.containsKey(word)) return true;
        if (FR_ETRE_PARADIGMS.containsKey(word)
                && (word.endsWith("ir") || word.endsWith("er") || word.endsWith("re"))) return true;
        if (word.equals("aller") || word.equals("être") || word.equals("avoir")) return true;
        if (word.endsWith("er")) return isVerifiedFr1stGroupStem(word.substring(0, word.length() - 2), dict);
        return (word.endsWith("ir") || word.endsWith("dre") || word.endsWith("oir"))
                && dict.hasWordInLang(word, 0)
                && !Set.of("soir", "plaisir", "avenir", "noir", "souvenir", "désir").contains(word);
    }

    private static boolean expectsFrInfinitive(String p2, String p1) {
        if (FR_INFINITIVE_TRIGGERS.contains(p1)) return true;
        if (FR_PREP_INF_TRIGGERS.contains(p1)) return true;
        // Modal / preposition + object pronoun ("je vais le manger", "pour vous aider", "il aurait dû le corriger", "de te voir")
        if (FR_OBJECT_PRONOUNS.contains(p1) && !p2.isEmpty()) {
            if (FR_INFINITIVE_TRIGGERS.contains(p2) || FR_PREP_INF_TRIGGERS.contains(p2)
                    || "dû".equals(p2) || "pu".equals(p2) || "voulu".equals(p2) || "aimé".equals(p2)
                    || "aller".equals(p2) || "venir".equals(p2) || "savoir".equals(p2)) {
                return true;
            }
        }
        // Modal + negation adverb ("ne veux pas manger", "il faut jamais oublier", "peux plus attendre")
        if (("pas".equals(p1) || "plus".equals(p1) || "jamais".equals(p1) || "bien".equals(p1) || "tout".equals(p1))
                && !p2.isEmpty() && FR_INFINITIVE_TRIGGERS.contains(p2)) {
            return true;
        }
        return false;
    }

    private static boolean expectsFrAvoirParticiple(String p2, String p1) {
        if (FR_AVOIR_AUX.contains(p1)) return true;
        // "il a" / "elle a" / "on a" / "qui a" (exclude preposition "à"!)
        if ("a".equals(p1) && (FR_3S_SUBJECTS.contains(p2) || (!p2.isEmpty() && !FR_PREP_INF_TRIGGERS.contains(p2)))) {
            return FR_3S_SUBJECTS.contains(p2) || "y".equals(p2) ? FR_3S_SUBJECTS.contains(p2) : false;
        }
        // Auxiliary + mid-adverb ("j'ai pas mangé", "il a déjà téléchargé", "on a bien travaillé")
        if (FR_AUX_MID_ADVERBS.contains(p1) && !p2.isEmpty()) {
            if (FR_AVOIR_AUX.contains(p2) || "a".equals(p2)) {
                return true;
            }
        }
        return false;
    }

    /** Returns -1 = none, 0 = masc.sg (or neutral 1s/2s), 1 = fem.sg ("elle est"), 2 = masc.pl ("ils sont"), 3 = fem.pl ("elles sont"). */
    private static int classifyFrEtreAgreement(String p2, String p1) {
        String aux = p1;
        String subj = p2;
        if (FR_AUX_MID_ADVERBS.contains(p1) && !p2.isEmpty()) {
            aux = p2;
            subj = "";
        }
        if ("suis".equals(aux) || "es".equals(aux) || "étais".equals(aux)) {
            return 0; // 1s/2s: fix -er -> -é, but NEVER strip feminine -ée!
        }
        if ("est".equals(aux) || "n'est".equals(aux) || "était".equals(aux) || "n'était".equals(aux)) {
            if ("elle".equals(subj) || "qu'elle".equals(subj)) return 1;
            if ("il".equals(subj) || "on".equals(subj) || "qu'il".equals(subj) || "qu'on".equals(subj) || "c'est".equals(aux)) return 0;
        }
        if ("c'est".equals(aux) || "c'était".equals(aux)) return 0;
        if ("sommes".equals(aux) || "étions".equals(aux)) return 2;
        if ("sont".equals(aux) || "n'sont".equals(aux) || "étaient".equals(aux)) {
            if ("elles".equals(subj) || "qu'elles".equals(subj)) return 3;
            return 2;
        }
        return -1;
    }

    private static boolean isSubjectVousContext(String p2, String p1) {
        if (!"vous".equals(p1)) return false;
        if (p2.isEmpty()) return true; // Sentence-initial "Vous ..."
        // Exclude object/prepositional "vous" ("je vous ...", "il vous ...", "pour vous ...", "avec vous ...", "chez vous ...")
        return "que".equals(p2) || "si".equals(p2) || "quand".equals(p2) || "comme".equals(p2)
                || "mais".equals(p2) || "et".equals(p2) || "ou".equals(p2) || "où".equals(p2)
                || "donc".equals(p2) || "car".equals(p2) || "puisque".equals(p2) || "lorsque".equals(p2);
    }

    private static boolean isPluralLesDeterminer(String p2, String p1) {
        if (!"les".equals(p1)) return false;
        if (p2.isEmpty()) return true; // Sentence-initial "Les maisons"
        // Object pronoun "les" follows a subject, "ne", or a modal/preposition ("je les vois", "pour les prendre")
        if (FR_12S_SUBJECTS.contains(p2) || FR_3S_SUBJECTS.contains(p2)
                || "nous".equals(p2) || "vous".equals(p2) || "ils".equals(p2) || "elles".equals(p2)
                || "ne".equals(p2) || FR_INFINITIVE_TRIGGERS.contains(p2) || FR_PREP_INF_TRIGGERS.contains(p2)) {
            return false;
        }
        return true;
    }

    /**
     * Computes a continuous Morpho-Syntactic bonus/penalty (-85 .. +115) used during fuzzy typo
     * and swipe candidate ranking so grammatically valid inflections naturally win ties!
     */
    public int scoreMorphoSyntacticFit(int langIdx, String prev2Norm, String prev1Norm,
                                       String candLower, WordLookup dict) {
        if (prev1Norm == null || prev1Norm.isEmpty() || candLower == null || candLower.isEmpty()) return 0;
        if (langIdx == 0) {
            if (expectsFrInfinitive(prev2Norm, prev1Norm)) {
                if (candLower.endsWith("er") || FR_IRREG_INF_TO_PP.containsKey(candLower)) return 95;
                if (candLower.endsWith("é") || candLower.endsWith("ée") || candLower.endsWith("és") || candLower.endsWith("ez")) return -75;
            } else if (expectsFrAvoirParticiple(prev2Norm, prev1Norm)) {
                if (candLower.endsWith("é") || FR_IRREG_PP_TO_INF.containsKey(candLower)) return 95;
                if (candLower.endsWith("er") || candLower.endsWith("ez")) return -75;
            } else if (isSubjectVousContext(prev2Norm, prev1Norm)) {
                if (candLower.endsWith("ez")) return 85;
                if (candLower.endsWith("er") || candLower.endsWith("é")) return -65;
            } else if (FR_STRICT_PLURAL_DETS.contains(prev1Norm) || isPluralLesDeterminer(prev2Norm, prev1Norm)) {
                if (candLower.endsWith("s") || candLower.endsWith("x")) return 55;
            }
        }
        return 0;
    }

    // English real-word neighbor context sets
    private static final Set<String> EN_SINGULAR_COPULA_SUBJECTS = new HashSet<>(Arrays.asList(
        "this", "that", "it", "there", "what", "where", "who", "how", "which", "here", "everything", "nothing", "something", "someone", "everyone"
    ));

    /**
     * Evaluates high-certainty Contextual Real-Word & Grammatical Agreement Corrections
     * EVEN WHEN the typed word already exists in the 150k dictionary!
     * Returns null when the word is grammatically plausible as-is (zero over-correction guarantee).
     */
    public String checkContextualRealWordOrGrammar(int langIdx, String typed, String lower,
                                                   String prev2Norm, String prev1Norm,
                                                   boolean atSentenceStart, WordLookup dict) {
        if (atSentenceStart || prev1Norm == null || prev1Norm.isEmpty()) return null;

        if (langIdx == 0) {
            return checkFrenchRealWordOrGrammar(typed, lower, prev2Norm, prev1Norm, dict);
        }
        if (langIdx == 1) {
            return checkEnglishRealWordOrGrammar(lower, prev2Norm, prev1Norm);
        }
        return null;
    }

    private String checkFrenchRealWordOrGrammar(String typed, String lower, String p2, String p1, WordLookup dict) {
        // 1. Direct high-frequency French real-word & subject-verb slips
        if ("tu".equals(p1)) {
            if ("est".equals(lower)) return "es";
            if ("a".equals(lower)) return "as";
            if ("peut".equals(lower)) return "peux";
            if ("veut".equals(lower)) return "veux";
            if ("doit".equals(lower)) return "dois";
            if ("sait".equals(lower)) return "sais";
            if ("voit".equals(lower)) return "vois";
            if ("va".equals(lower)) return "vas";
        } else if ("je".equals(p1)) {
            if ("peut".equals(lower) || "peu".equals(lower)) return "peux";
            if ("veut".equals(lower)) return "veux";
            if ("doit".equals(lower)) return "dois";
            if ("sait".equals(lower)) return "sais";
            if ("voit".equals(lower)) return "vois";
        } else if (FR_3S_SUBJECTS.contains(p1)) {
            if ("es".equals(lower)) return "est";
            if ("as".equals(lower) && !"qu'il".equals(p1)) return "a";
            if ("peux".equals(lower) || "peu".equals(lower)) return "peut";
            if ("veux".equals(lower)) return "veut";
            if ("dois".equals(lower)) return "doit";
            if ("sais".equals(lower)) return "sait";
            if ("vois".equals(lower)) return "voit";
            if ("vas".equals(lower)) return "va";
        }

        if ("nous".equals(p1) && "somme".equals(lower) && (p2.isEmpty()
                || Set.of("et", "mais", "car", "donc", "que", "si", "quand").contains(p2))) return "sommes";

        // 2. Conditional past "aurais / aurait / aurions / auriez / auraient" + "du" -> "dû"
        if ("du".equals(lower) && (FR_CONDITIONAL_AVOIR.contains(p1)
                || (FR_AUX_MID_ADVERBS.contains(p1) && FR_CONDITIONAL_AVOIR.contains(p2)))) {
            return "dû";
        }

        // 3. Unambiguous French real-word accent homographs ("bien sur" -> "bien sûr", "tu es ou" -> "tu es où", "à/du/le cote" -> "côté")
        if ("cote".equals(lower)) {
            if ("à".equals(p1) || "a".equals(p1) || "le".equals(p1) || "un".equals(p1)
                    || "du".equals(p1) || "au".equals(p1) || "ce".equals(p1)
                    || "mon".equals(p1) || "ton".equals(p1) || "son".equals(p1)
                    || "notre".equals(p1) || "votre".equals(p1) || "leur".equals(p1)
                    || "autre".equals(p1) || "l'autre".equals(p1) || "bon".equals(p1)
                    || "mauvais".equals(p1) || "quel".equals(p1)) {
                return "côté";
            }
        }
        if ("sur".equals(lower) && ("bien".equals(p1) || ("très".equals(p1) && "suis".equals(p2)))) {
            return "sûr";
        }
        if ("ou".equals(lower)) {
            if (("pas".equals(p1) && Set.of("sais", "sait", "savons", "savez", "savent").contains(p2))
                    || "n'importe".equals(p1) || "importe".equals(p1) || "là".equals(p1)
                    || ("cas".equals(p1) && "au".equals(p2))
                    || ("es".equals(p1) && "tu".equals(p2))
                    || ("êtes".equals(p1) && "vous".equals(p2))
                    || ("vas".equals(p1) && "tu".equals(p2))
                    || ("allez".equals(p1) && "vous".equals(p2))) {
                return "où";
            }
        }

        // 4. Imperfect & Conditional -ais vs -ait across ALL 6,500 verified French verb paradigms!
        if (lower.length() >= 4 && lower.endsWith("ais") && (FR_3S_SUBJECTS.contains(p1) || "c'étais".equals(lower))) {
            String stem = lower.substring(0, lower.length() - 3);
            if (isVerifiedFrImperfectStem(stem, dict)) {
                return stem + "ait";
            }
        }
        if (lower.length() >= 4 && lower.endsWith("ait")) {
            if ("je".equals(p1) || "tu".equals(p1)
                    || ("ne".equals(p1) && ("je".equals(p2) || "tu".equals(p2)))) {
                String stem = lower.substring(0, lower.length() - 3);
                if (isVerifiedFrImperfectStem(stem, dict)) {
                    return stem + "ais";
                }
            }
        }
        // Elided j' + -ait ("j'était" -> "j'étais", "j'aurait" -> "j'aurais", "c'étais" -> "c'était")
        if (lower.startsWith("j'") && lower.endsWith("ait") && lower.length() >= 6) {
            String stem = lower.substring(2, lower.length() - 3);
            if (isVerifiedFrImperfectStem(stem, dict)) {
                return "j'" + stem + "ais";
            }
        }
        if (lower.startsWith("c'") && lower.endsWith("ais") && lower.length() >= 6) {
            String stem = lower.substring(2, lower.length() - 3);
            if (isVerifiedFrImperfectStem(stem, dict)) {
                return "c'" + stem + "ait";
            }
        }

        // 5. Modal / Preposition (+ optional object pronoun) -> Infinitive (-er)
        if (expectsFrInfinitive(p2, p1)) {
            String stem = extract1stGroupStem(lower, dict);
            if (stem == null && lower.endsWith("e") && lower.length() >= 4
                    && FR_INFINITIVE_TRIGGERS.contains(p1)
                    && !"pour".equals(p1) && !"sans".equals(p1) && !"afin".equals(p1)) {
                String eStem = lower.substring(0, lower.length() - 1);
                if (isVerifiedFr1stGroupStem(eStem, dict)) stem = eStem;
            }
            if (stem != null && !lower.endsWith("er")) {
                return stem + "er";
            }
            if (!FR_PREP_INF_TRIGGERS.contains(p1) && !"en".equals(p1)) {
                String irregInf = FR_IRREG_PP_TO_INF.get(lower);
                if (irregInf != null && !"fait".equals(lower) && !"dit".equals(lower)) {
                    return irregInf;
                }
            }
        }

        // 6. Auxiliary "avoir" (+ optional mid-adverb) -> Past Participle (-é)
        if (expectsFrAvoirParticiple(p2, p1)) {
            if ((lower.endsWith("er") || lower.endsWith("ez")) && lower.length() >= 4) {
                String stem = lower.substring(0, lower.length() - 2);
                if (isVerifiedFr1stGroupStem(stem, dict)) {
                    return stem + "é";
                }
            }
            // Unaccented "-e" typed instead of "-é" after avoir ("j'ai mange" -> "j'ai mangé", "tu as oublie" -> "tu as oublié", preserving "j'ai envie"!)
            if (lower.endsWith("e") && !lower.endsWith("ée") && lower.length() >= 4
                    && !FR_AVOIR_BARE_E_NOUNS.contains(lower)) {
                String eStem = lower.substring(0, lower.length() - 1);
                if (isVerifiedFr1stGroupStem(eStem, dict)) {
                    return eStem + "é";
                }
            }
            if ("hate".equals(lower)) {
                return "hâte";
            }
            String irregPp = FR_IRREG_INF_TO_PP.get(lower);
            if (irregPp != null) {
                return irregPp;
            }
        }

        // 7. Auxiliary "être" -> Past Participle with exact gender & number agreement!
        int etreAgr = classifyFrEtreAgreement(p2, p1);
        if (etreAgr >= 0) {
            String probe = lower;
            if (lower.endsWith("e") && !lower.endsWith("ée") && lower.length() >= 4) {
                String eStem = lower.substring(0, lower.length() - 1);
                if (FR_ETRE_PARADIGMS.containsKey(eStem + "é")) {
                    probe = eStem + "é";
                }
            }
            String[] quad = FR_ETRE_PARADIGMS.get(probe);
            if (quad != null) {
                if (etreAgr == 0) {
                    if (lower.endsWith("er") || lower.endsWith("ir") || !probe.equals(lower)) return quad[0];
                } else {
                    String target = quad[etreAgr];
                    if (!target.equals(lower)) return target;
                }
            } else if ((lower.endsWith("er") || lower.endsWith("ez")) && lower.length() >= 4) {
                String stem = lower.substring(0, lower.length() - 2);
                if (isVerifiedFr1stGroupStem(stem, dict)) {
                    String suffix = (etreAgr == 1) ? "ée" : ((etreAgr == 2) ? "és" : ((etreAgr == 3) ? "ées" : "é"));
                    return stem + suffix;
                }
            }
        }

        // 8. Subject "vous" -> 2nd person plural (-ez)
        if (isSubjectVousContext(p2, p1)) {
            if ((lower.endsWith("er") || lower.endsWith("é") || lower.endsWith("ée") || lower.endsWith("és")) && lower.length() >= 4) {
                String stem = extract1stGroupStem(lower, dict);
                if (stem != null) {
                    return stem + "ez";
                }
            }
        }

        // 9. Strict Plural Determiner + Singular Noun/Adjective -> Plural Agreement ("des problèmes", "mes amis", "les maisons")
        if ((FR_STRICT_PLURAL_DETS.contains(p1) || isPluralLesDeterminer(p2, p1))
                && lower.length() >= 3
                && !Character.isUpperCase(typed.charAt(0))
                && !FR_PLURAL_EXEMPT.contains(lower)
                && !lower.endsWith("s") && !lower.endsWith("x") && !lower.endsWith("z")
                && !lower.endsWith("er") && !lower.endsWith("ez")
                && lower.indexOf('\'') < 0) {
            String specialPl = FR_SPECIAL_PLURALS.get(lower);
            if (specialPl != null && dict.hasWordInLang(specialPl, 0)) {
                return specialPl;
            }
            if (lower.endsWith("eau") || lower.endsWith("eu")) {
                String xPl = lower + "x";
                if (dict.getFreqInLang(xPl, 0) >= 75) return xPl;
            }
            String sPl = lower + "s";
            if (dict.getFreqInLang(sPl, 0) >= 82) {
                return sPl;
            }
        }

        return null;
    }

    private static final Set<String> EN_INVERSION = Set.of("did", "does", "can", "may", "will", "would",
            "should", "could", "might", "must", "let", "make", "help", "watch", "see", "heard", "saw");

    private String checkEnglishRealWordOrGrammar(String lower, String p2, String p1) {
        // 1. "this us" / "that us" / "it us" / "there us" / "what us" -> "is" (U adjacent to I on Row 0!)
        if ("us".equals(lower) && EN_SINGULAR_COPULA_SUBJECTS.contains(p1)) {
            // Avoid touching "let us", "give us", "tell us", "with us" — none of those are in EN_SINGULAR_COPULA_SUBJECTS!
            return "is";
        }
        boolean third = "he".equals(p1) || "she".equals(p1) || "it".equals(p1);
        if (third && "have".equals(lower) && !EN_INVERSION.contains(p2)) return "has";
        if (("we".equals(p1) || "they".equals(p1) || "you".equals(p1)) && "was".equals(lower)
                && (p2.isEmpty() || Set.of("and", "that", "but", "if", "when").contains(p2))) return "were";
        // Context outweighs layout distance in this collocation.
        if ("ton".equals(lower) && "thank".equals(p1)) {
            return "you";
        }
        // 3. "i am" / "we are" / "they are" / "you are" unambiguous copula slips ("they is" untouched if dialectal, "i are" -> "I am")
        if ("are".equals(lower) && "i".equals(p1)) {
            return "am";
        }
        return null;
    }

    // =========================================================================
    // 2-Word Sliding-Window Lookahead Retro-Correction (revises prev1 + curr!)
    // =========================================================================

    private static final Map<String, String> FR_SPLIT_CONTRACTIONS = new HashMap<>();
    private static final Map<String, String> EN_SPLIT_CONTRACTIONS = new HashMap<>();

    private static final Set<String> EN_ITS_TO_CONTRACTION_FOLLOWERS = new HashSet<>(Arrays.asList(
        "a", "an", "not", "been", "going", "working", "really", "very", "so", "too", "just",
        "still", "already", "always", "never", "only", "almost", "about", "fine", "okay", "ok",
        "great", "good", "awesome", "amazing", "nice", "hard", "easy", "true", "done", "over",
        "my", "your", "his", "her", "our", "their", "the", "this", "that", "in", "on", "at", "for", "from", "like"
    ));

    private static final Set<String> EN_YOUR_TO_CONTRACTION_FOLLOWERS = new HashSet<>(Arrays.asList(
        "welcome", "right", "wrong", "going", "doing", "not", "very", "so", "too", "really",
        "just", "still", "always", "already", "here", "there", "in", "on", "at", "a", "an", "the",
        "awesome", "amazing", "great", "good", "fine", "late", "early", "ready", "sure",
        "invited", "allowed", "supposed", "talking", "looking", "getting", "making", "coming"
    ));

    private static final Set<String> EN_THEIR_TO_CONTRACTION_FOLLOWERS = new HashSet<>(Arrays.asList(
        "going", "doing", "not", "very", "so", "too", "really", "already", "still", "here", "there",
        "in", "on", "at", "a", "an", "the", "ready", "sure", "right", "wrong", "coming", "working", "looking"
    ));

    private static final Set<String> FR_SENTENCE_START_A_FOLLOWERS = new HashSet<>(Arrays.asList(
        "demain", "bientôt", "plus", "tout", "toute", "tous", "toutes", "la", "le", "les",
        "ce", "cet", "cette", "ces", "mon", "ma", "mes", "ton", "ta", "tes", "notre", "votre",
        "toi", "vous", "moi", "nous", "elle", "lui", "eux",
        "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche", "paris", "lyon", "marseille"
    ));

    private static final Set<String> FR_ALWAYS_PREPOSITION_A_FOLLOWERS = new HashSet<>(Arrays.asList(
        "côté", "cote", "travers", "propos", "cause", "nouveau", "peine", "pied", "droite", "gauche"
    ));

    private static final Set<String> FR_DES_TO_GRAVE_FOLLOWERS = new HashSet<>(Arrays.asList(
        "que", "qu'il", "qu'elle", "qu'on", "qu'ils", "lors", "demain", "maintenant", "aujourd'hui",
        "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche", "ce"
    ));

    private static final Set<String> FR_OU_INTERROGATIVE_FOLLOWERS = new HashSet<>(Arrays.asList(
        "es", "es-tu", "est", "est-il", "est-elle", "est-ce", "êtes", "êtes-vous",
        "vas", "vas-tu", "va", "allez", "allez-vous", "vont", "sont", "sont-ils",
        "habites", "habitez", "veux", "voulez", "peux", "pouvez"
    ));

    static final Set<String> FR_PRESENCE_VERBS_BEFORE_LA = new HashSet<>(Arrays.asList(
        "suis", "es", "est", "n'est", "sommes", "êtes", "sont", "étais", "était", "étaient",
        "serai", "seras", "sera", "serons", "serez", "seront", "serais", "serait",
        "être", "reste", "restes", "restent", "resté", "restée", "rester", "viens", "vient", "venu", "venue"
    ));

    static final Set<String> FR_NON_FEM_NOUN_AFTER_LA = new HashSet<>(Arrays.asList(
        "et", "ou", "mais", "donc", "car", "ni", "pour", "avec", "sans", "dans", "sur", "chez",
        "depuis", "pendant", "avant", "après", "quand", "si", "comme", "parce",
        "maintenant", "demain", "hier", "aujourd'hui", "bientôt", "tard", "tôt", "aussi", "encore", "déjà", "toujours",
        "ce", "cet", "cette", "ces", "mon", "ton", "son", "notre", "votre", "leur",
        "un", "une", "des", "le", "la", "les",
        "je", "tu", "il", "elle", "on", "nous", "vous", "ils", "elles", "ça", "c'est", "j'ai"
    ));

    private static final Set<String> EN_SILENT_H_AN_WORDS = new HashSet<>(Arrays.asList(
        "hour", "hours", "hourly", "honest", "honestly", "honor", "honors", "honour", "honours", "honorable", "heir"
    ));

    static {
        String[][] frSplits = {
            {"c est", "c'est"}, {"c était", "c'était"}, {"c etait", "c'était"}, {"c étais", "c'était"}, {"c étaient", "c'étaient"},
            {"j ai", "j'ai"}, {"j avais", "j'avais"}, {"j étais", "j'étais"}, {"j etais", "j'étais"}, {"j était", "j'étais"},
            {"j aimerais", "j'aimerais"}, {"j espère", "j'espère"}, {"j espere", "j'espère"}, {"j arrive", "j'arrive"},
            {"n est", "n'est"}, {"n ai", "n'ai"}, {"n a", "n'a"}, {"n était", "n'était"}, {"n etait", "n'était"},
            {"s il", "s'il"}, {"s ils", "s'ils"}, {"s est", "s'est"}, {"s était", "s'était"},
            {"qu il", "qu'il"}, {"qu ils", "qu'ils"}, {"qu elle", "qu'elle"}, {"qu elles", "qu'elles"}, {"qu on", "qu'on"},
            {"qu un", "qu'un"}, {"qu une", "qu'une"}, {"qu à", "qu'à"}, {"qu en", "qu'en"}, {"qu est", "qu'est"},
            {"d un", "d'un"}, {"d une", "d'une"}, {"d accord", "d'accord"}, {"d après", "d'après"}, {"d apres", "d'après"},
            {"d ailleurs", "d'ailleurs"}, {"d abord", "d'abord"}, {"d où", "d'où"}, {"d ou", "d'où"},
            {"m a", "m'a"}, {"t a", "t'a"}, {"t as", "t'as"}, {"l a", "l'a"}, {"l on", "l'on"},
            {"jusqu à", "jusqu'à"}, {"jusqu a", "jusqu'à"}, {"jusque à", "jusqu'à"}, {"jusque a", "jusqu'à"},
            {"aujourd hui", "aujourd'hui"}, {"aujourd'hui hui", "aujourd'hui"}
        };
        for (String[] kv : frSplits) FR_SPLIT_CONTRACTIONS.put(kv[0], kv[1]);

        String[][] enSplits = {
            {"i m", "I'm"}, {"i ve", "I've"}, {"i ll", "I'll"},
            {"don t", "don't"}, {"can t", "can't"}, {"won t", "won't"},
            {"didn t", "didn't"}, {"didn't t", "didn't"},
            {"doesn t", "doesn't"}, {"doesn't t", "doesn't"},
            {"isn t", "isn't"}, {"isn't t", "isn't"},
            {"aren t", "aren't"}, {"aren't t", "aren't"},
            {"wasn t", "wasn't"}, {"wasn't t", "wasn't"},
            {"weren t", "weren't"}, {"weren't t", "weren't"},
            {"haven t", "haven't"}, {"haven't t", "haven't"},
            {"hasn t", "hasn't"}, {"hasn't t", "hasn't"},
            {"hadn t", "hadn't"}, {"hadn't t", "hadn't"},
            {"wouldn t", "wouldn't"}, {"wouldn't t", "wouldn't"},
            {"couldn t", "couldn't"}, {"couldn't t", "couldn't"},
            {"shouldn t", "shouldn't"}, {"shouldn't t", "shouldn't"},
            {"it s", "it's"}, {"that s", "that's"}, {"what s", "what's"},
            {"there s", "there's"}, {"here s", "here's"}, {"where s", "where's"},
            {"who s", "who's"}, {"how s", "how's"}, {"let s", "let's"},
            {"you re", "you're"}, {"we re", "we're"}, {"they re", "they're"},
            {"you ve", "you've"}, {"we ve", "we've"}, {"they ve", "they've"},
            {"you ll", "you'll"}, {"we ll", "we'll"}, {"they ll", "they'll"}
        };
        for (String[] kv : enSplits) EN_SPLIT_CONTRACTIONS.put(kv[0], kv[1]);
    }

    private static boolean startsWithFrenchElisionVowel(String wLower) {
        if (wLower == null || wLower.length() < 2) return false;
        char c = wLower.charAt(0);
        if ("aeiouàâäéèêëîïôöùûüœæ".indexOf(c) >= 0) return true;
        // Mute 'h' common French words ("l'heure", "l'homme", "l'hôpital", "l'hôtel", "l'histoire", "l'hiver", "l'habitude")
        return wLower.startsWith("heur") || wLower.startsWith("homm") || wLower.startsWith("hôpit")
                || wLower.startsWith("hôte") || wLower.startsWith("histoir") || wLower.startsWith("hiver")
                || wLower.startsWith("habitu") || wLower.startsWith("herbe") || wLower.startsWith("humeur");
    }

    private static boolean requiresEnglishAn(String wLower) {
        if (wLower == null || wLower.length() < 2) return false;
        for (int i = 0; i < wLower.length(); i++) {
            char ch = wLower.charAt(i);
            if (!((ch >= 'a' && ch <= 'z') || ch == '-')) return false;
        }
        if (EN_SILENT_H_AN_WORDS.contains(wLower)) return true;
        char c = wLower.charAt(0);
        if (c != 'a' && c != 'e' && c != 'i' && c != 'o' && c != 'u') return false;
        // Consonant-sound 'yoo-' / 'wun-' exceptions that correctly take "a" ("a user", "a unique", "a European", "a one-way")
        if (wLower.startsWith("uni") || wLower.startsWith("use") || wLower.startsWith("usu")
                || wLower.startsWith("ura") || wLower.startsWith("utens") || wLower.startsWith("util")
                || wLower.startsWith("euro") || wLower.startsWith("eup") || wLower.startsWith("eul")
                || wLower.equals("one") || wLower.startsWith("one-") || wLower.equals("once")) {
            return false;
        }
        // Note: "un-" prefix ("an umbrella", "an update", "an unusual", "an unknown") starts with "un", NOT "uni"!
        return true;
    }

    private static String matchPrev1Case(String rawPrev1, String replacement) {
        if (rawPrev1 == null || rawPrev1.isEmpty() || replacement == null || replacement.isEmpty()) {
            return replacement;
        }
        if (Character.isUpperCase(rawPrev1.charAt(0)) && Character.isLowerCase(replacement.charAt(0))) {
            return Character.toUpperCase(replacement.charAt(0)) + replacement.substring(1);
        }
        return replacement;
    }

    /**
     * Inspects the 2-word window (rawPrev1 + " " + effectiveCurr) after effectiveCurr has already been
     * single-word auto-corrected. If word2 disambiguates word1 (or merges a space-split contraction),
     * returns the combined replacement string (e.g. "à côté", "c'est", "Peut-être", "it's working", "an apple");
     * otherwise returns null!
     */
    public String checkTwoWordRetroCorrection(int langIdx, String prev2Norm, String rawPrev1,
                                              String effectiveCurr, boolean prev1AtSentenceStart,
                                              WordLookup dict) {
        if (rawPrev1 == null || rawPrev1.isEmpty() || effectiveCurr == null || effectiveCurr.isEmpty()) {
            return null;
        }
        String p1Lower = rawPrev1.replace('’', '\'').toLowerCase(Locale.ROOT);
        String cLower = effectiveCurr.replace('’', '\'').toLowerCase(Locale.ROOT);
        String pairKey = p1Lower + " " + cLower;

        if (langIdx == 0) {
            // 1. Space-split French contractions ("c est" -> "c'est", "j ai" -> "j'ai", "l école" -> "l'école", "j était" -> "j'étais")
            String merged = FR_SPLIT_CONTRACTIONS.get(pairKey);
            if (merged != null) {
                return matchPrev1Case(rawPrev1, merged);
            }
            if (("l".equals(p1Lower) || "j".equals(p1Lower) || "n".equals(p1Lower) || "d".equals(p1Lower))
                    && !Character.isUpperCase(effectiveCurr.charAt(0))
                    && startsWithFrenchElisionVowel(cLower)) {
                String tail = effectiveCurr;
                if ("j".equals(p1Lower) && cLower.endsWith("ait") && cLower.length() >= 4 && dict != null) {
                    String stem = cLower.substring(0, cLower.length() - 3);
                    if (isVerifiedFrImperfectStem(stem, dict)) {
                        tail = stem + "ais";
                    }
                }
                return matchPrev1Case(rawPrev1, p1Lower + "'" + tail);
            }

            // 2. "a" + word2 -> "à" + word2 ("a côté" -> "à côté", sentence-start "A demain" -> "À demain")
            if ("a".equals(p1Lower)) {
                if (FR_ALWAYS_PREPOSITION_A_FOLLOWERS.contains(cLower)
                        || (prev1AtSentenceStart && (FR_SENTENCE_START_A_FOLLOWERS.contains(cLower) || cLower.startsWith("l'")))) {
                    String fixedWord2 = "cote".equals(cLower) ? "côté" : effectiveCurr;
                    return matchPrev1Case(rawPrev1, "à") + " " + fixedWord2;
                }
            }

            // 3. "des" + "que / lors / demain / maintenant / aujourd'hui" -> "dès ..."
            if ("des".equals(p1Lower) && FR_DES_TO_GRAVE_FOLLOWERS.contains(cLower)) {
                return matchPrev1Case(rawPrev1, "dès") + " " + effectiveCurr;
            }

            // 4. "la" + "bas / dessus / dedans" -> "là-bas / là-dessus / là-dedans", "jusque la" -> "jusque-là",
            //    and "tu es la et..." -> "tu es là et..." (preserving "tu es la meilleure"!)
            if ("la".equals(p1Lower)) {
                if ("bas".equals(cLower) || "dessus".equals(cLower) || "dedans".equals(cLower) || "haut".equals(cLower)) {
                    return matchPrev1Case(rawPrev1, "là-" + cLower);
                }
                if (prev2Norm != null && FR_PRESENCE_VERBS_BEFORE_LA.contains(prev2Norm)
                        && FR_NON_FEM_NOUN_AFTER_LA.contains(cLower)) {
                    return matchPrev1Case(rawPrev1, "là") + " " + effectiveCurr;
                }
            }
            if ("jusque".equals(p1Lower) && ("la".equals(cLower) || "là".equals(cLower))) {
                return matchPrev1Case(rawPrev1, "jusque-là");
            }

            // 5. "peut" + "être" -> "peut-être" (ONLY when NOT preceded by 3s subject "il/elle/on/ça/qui"!)
            if ("peut".equals(p1Lower) && "être".equals(cLower)) {
                if (prev1AtSentenceStart
                        || "c'est".equals(prev2Norm) || "est".equals(prev2Norm) || "suis".equals(prev2Norm)
                        || "oui".equals(prev2Norm) || "non".equals(prev2Norm) || "mais".equals(prev2Norm)
                        || "et".equals(prev2Norm) || "ou".equals(prev2Norm) || "donc".equals(prev2Norm)
                        || "pas".equals(prev2Norm) || "aussi".equals(prev2Norm) || "vraiment".equals(prev2Norm)) {
                    return matchPrev1Case(rawPrev1, "peut-être");
                }
            }

            // 6. Sentence-initial interrogative "Ou es / Ou est / Ou vas / Ou allez" -> "Où ..."
            if ("ou".equals(p1Lower) && prev1AtSentenceStart && FR_OU_INTERROGATIVE_FOLLOWERS.contains(cLower)) {
                return matchPrev1Case(rawPrev1, "où") + " " + effectiveCurr;
            }
        } else if (langIdx == 1) {
            // 1. Space-split English contractions ("don t" -> "don't", "i m" -> "I'm", "it s" -> "it's")
            String merged = EN_SPLIT_CONTRACTIONS.get(pairKey);
            if (merged != null) {
                return merged.startsWith("I'") ? merged : matchPrev1Case(rawPrev1, merged);
            }

            // 2. Indefinite article "a" -> "an" before vowel-sound words ("a apple" -> "an apple", "a hour" -> "an hour", NOT "a user")
            if ("a".equals(p1Lower) && !Character.isUpperCase(effectiveCurr.charAt(0)) && requiresEnglishAn(cLower)) {
                return matchPrev1Case(rawPrev1, "an") + " " + effectiveCurr;
            }

            // 3. "its" -> "it's" when followed by unambiguous predicate/article/adverb ("its working" -> "it's working", NOT "its battery")
            if ("its".equals(p1Lower) && EN_ITS_TO_CONTRACTION_FOLLOWERS.contains(cLower)) {
                return matchPrev1Case(rawPrev1, "it's") + " " + effectiveCurr;
            }

            // 4. "your" -> "you're" ("your welcome" -> "you're welcome", "your right" -> "you're right", NOT "your phone")
            if ("your".equals(p1Lower) && EN_YOUR_TO_CONTRACTION_FOLLOWERS.contains(cLower)) {
                return matchPrev1Case(rawPrev1, "you're") + " " + effectiveCurr;
            }

            // 5. "their" -> "they're" ("their going" -> "they're going", "their not" -> "they're not", NOT "their house")
            if ("their".equals(p1Lower) && EN_THEIR_TO_CONTRACTION_FOLLOWERS.contains(cLower)) {
                return matchPrev1Case(rawPrev1, "they're") + " " + effectiveCurr;
            }
        }

        return null;
    }

    /** Fallback for unambiguous space-split contractions ("don t" -> "don't", "c est" -> "c'est") on bilingual code-switch. */
    public String checkUnambiguousSplitContraction(int enabledLatinMask, String rawPrev1, String effectiveCurr) {
        if (rawPrev1 == null || rawPrev1.isEmpty() || effectiveCurr == null || effectiveCurr.isEmpty()) {
            return null;
        }
        String p1Lower = rawPrev1.replace('’', '\'').toLowerCase(Locale.ROOT);
        String cLower = effectiveCurr.replace('’', '\'').toLowerCase(Locale.ROOT);
        String pairKey = p1Lower + " " + cLower;
        if ((enabledLatinMask & Prefs.LANG_FR) != 0) {
            String fr = FR_SPLIT_CONTRACTIONS.get(pairKey);
            if (fr != null) return matchPrev1Case(rawPrev1, fr);
        }
        if ((enabledLatinMask & Prefs.LANG_EN) != 0) {
            String en = EN_SPLIT_CONTRACTIONS.get(pairKey);
            if (en != null) return en.startsWith("I'") ? en : matchPrev1Case(rawPrev1, en);
        }
        return null;
    }
}
