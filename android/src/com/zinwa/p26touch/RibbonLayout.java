package com.zinwa.p26touch;

/** Short and long presses always use the same columns that the ribbon draws. */
enum RibbonLayout {
    CLASSIC("1234567890", "@#€%&-+()/"),
    DIGITS("1234567890", "@.-_!$*:/?"),
    SYMBOLS("@.-_!$*:/?", "1234567890");

    final String tap;
    final String hold;

    RibbonLayout(String tap, String hold) {
        this.tap = tap;
        this.hold = hold;
    }

    static RibbonLayout from(String id) {
        if (SYMBOLS.name().equals(id)) return SYMBOLS;
        if (DIGITS.name().equals(id)) return DIGITS;
        return CLASSIC;
    }

    String key(int column, boolean held) {
        return (held ? hold : tap).substring(column, column + 1);
    }
}
