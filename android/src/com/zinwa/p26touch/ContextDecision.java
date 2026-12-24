package com.zinwa.p26touch;

import java.util.Locale;
import java.util.Set;

/** Compare the literal and proposed readings. Weights are margins, not probabilities. */
final class ContextDecision {
    private static final Set<String> MODIFIERS = Set.of("le", "la", "les", "me", "te", "se",
            "lui", "leur", "nous", "vous", "en", "y", "bien", "aussi", "déjà", "encore", "plutôt");
    private static final Set<String> PREDICATE_TAIL = Set.of("well", "again", "now", "today",
            "tonight", "tomorrow", "yesterday", "already", "here", "there", "too", "indeed",
            "together", "slowly", "quickly", "perfectly", "fine", "better", "great", "correctly");
    private static final Set<String> DEGREE = Set.of("very", "really", "so", "too", "quite");
    private static final Set<String> ADJECTIVES = Set.of("late", "early", "cold", "hot", "good",
            "nice", "happy", "easy", "hard", "important", "difficult", "different", "fast", "slow");
    private static final Set<String> CLAUSE_START = Set.of("and", "but", "because", "that", "think",
            "know", "guess", "sure", "maybe", "if", "when", "yes", "no", "hope", "said", "say");
    // A following verb may also name a right ("vote", "choose"). Keep those
    // readings literal and offer the contraction on the HUD at the third word.
    private static final Set<String> RIGHT_TO_PREDICATES = Set.of("ask", "think", "suspect",
            "wonder", "worry", "doubt", "assume", "point", "question", "say", "notice", "hesitate");
    private static final int MARGIN = 4;
    final String raw, alternative, left;
    final int position;
    final String anchor;
    private final String head, predicate;
    final boolean extended;

    ContextDecision(String raw, String alternative, String left, int position, String anchor) {
        this(raw, alternative, left, position, anchor, false);
    }

    private ContextDecision(String raw, String alternative, String left, int position, String anchor, boolean extended) {
        this.raw = raw;
        this.alternative = alternative;
        this.left = left;
        this.position = position;
        this.anchor = anchor;
        this.extended = extended;
        String[] parts = raw.toLowerCase(Locale.ROOT).split(" ");
        head = parts[0];
        predicate = parts.length > 1 ? parts[1] : "";
    }

    boolean canExtend(String next) {
        if (!extended && head.equals("your") && predicate.equals("right") && next.equalsIgnoreCase("to")) {
            return true;
        }
        return !extended && (head.equals("du") || head.equals("ou"))
                && MODIFIERS.contains(next.toLowerCase(Locale.ROOT));
    }

    ContextDecision extend(String next) {
        return new ContextDecision(raw + " " + next, alternative + " " + next,
                left, position + next.length() + 1, anchor, true);
    }

    boolean isAuxiliary() { return head.equals("du"); }

    boolean wantsInfinitive() { return head.equals("du") || head.equals("ou"); }

    boolean wins(String next, boolean end, boolean infinitive) {
        String n = next.toLowerCase(Locale.ROOT);
        int literal = 2; // Prefer the typed spelling in a tie.
        int proposed = 0;
        if (wantsInfinitive()) {
            if (infinitive) proposed += 7;
            // Nominalised infinitives often follow a partitive.
            if (isAuxiliary() && !extended && Set.of("pouvoir", "savoir", "vouloir", "devoir", "manger").contains(n)) literal += 5;
            if (head.equals("ou") && Set.of("je", "tu", "il", "elle", "on", "nous", "vous", "ils", "elles").contains(n)) proposed += 6;
            if (end && !extended) proposed += 6;
        } else if (head.equals("la")) {
            if (end || ContextualLanguageModel.FR_NON_FEM_NOUN_AFTER_LA.contains(n)) proposed += 6;
        } else if (head.equals("sur")) {
            if (end || Set.of("que", "qu'il", "qu'elle", "mais", "je", "tu", "nous", "vous").contains(n)) proposed += 6;
        } else {
            // Possessives inside a noun phrase are much more likely after verbs/prepositions.
            if (!left.isEmpty() && !CLAUSE_START.contains(left.toLowerCase(Locale.ROOT))) literal += 6;
            if (end && !extended && !DEGREE.contains(predicate) && !predicate.equals("only")) proposed += 6;
            if (predicate.equals("right") && (extended ? RIGHT_TO_PREDICATES.contains(n)
                    : n.equals("about") || n.equals("that"))) proposed += 7;
            if (predicate.equals("welcome") && Set.of("my", "to", "back", "here").contains(n)) proposed += 7;
            if (predicate.endsWith("ing")) {
                if (PREDICATE_TAIL.contains(n)) proposed += 6;
                if ((predicate.equals("coming") || predicate.equals("going"))
                        && Set.of("home", "to", "out", "back", "away").contains(n)) proposed += 7;
            }
            if (DEGREE.contains(predicate) && ADJECTIVES.contains(n)) proposed += 6;
            if (Set.of("not", "a", "an", "been").contains(predicate) && !n.isEmpty()) proposed += 6;
        }
        return proposed - literal >= MARGIN;
    }
}
