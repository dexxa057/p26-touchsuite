package com.zinwa.p26touch;

/**
 * Three rows with the same positions as the 26 letter keys. Touch and physical
 * events use this one table, including the swap at Y/Z on the P26.
 */
final class SymbolPalette {
    static final int MAIN = 0, NUMBERS = 1, CODE = 2, MATH = 3, TYPE = 4,
            ACCENTS = 5, LATIN = 6, CJK = 7;
    static final String[] TABS = {"?!#", "123", "\\|~", "€±", "«…»", "éàç", "ñüß", "。、「"};
    static final int SHIFT = 19, SPACE = 24, ABC = 28;
    private static final String[] PAGES = {
        "()[]{}<>=+" + "@#€-_/:;*" + "!?,.'\"&",
        "1234567890" + "@#€-+()/:" + "*\"';!?,",
        "()[]{}<>\\|" + "@#$%&^~\u0060=" + "_-+*/:;",
        "€$£¥₺₹₽₩¢₿" + "±×÷≈≠≤≥∞√" + "π°²³µ‰%",
        "«»“”‘’‹›…•" + "–—§¶©®™№·" + "¡¿†‡✓→←",
        "éèêëàâäçœæ" + "îïôöùûüÿß" + "áíóúñãõ",
        "áàäåæøñßçğ" + "éëıiİşüöù" + "ìíòóúýš",
        "。，、？！：；「」…" + "（）【】《》『』・" + "〜ー￥〈〉—※"
    };

    static int position(int scan, int code, int layout, boolean swapped) {
        int position = PassportLayout.posForScanCode(scan, swapped);
        if (scan != 0) return position;
        char c = PassportLayout.letterForKeyCode(code);
        if (c != 0) {
            for (PassportLayout.KeySpec key : PassportLayout.buildKeys(layout)) {
                if (key.letter == c) return key.pos;
            }
        }
        return -1;
    }

    static boolean letters(int page) { return page == ACCENTS || page == LATIN; }

    static char symbol(int page, int position, boolean upper) {
        if (position < 0 || position >= ABC || position == SHIFT || position == SPACE) return 0;
        int n = position < SHIFT ? position : position < SPACE ? position - 1 : position - 2;
        char c = PAGES[page].charAt(n);
        if (!upper || !letters(page)) return c;
        if (c == 'ß') return 'ẞ';
        if (c == 'i') return 'İ';
        return Character.toUpperCase(c);
    }

    // Two physical columns are occupied by Space.
    static int cell(int row, int col) {
        if (row < 0 || row >= 3 || col < 0 || col >= 10) return -1;
        return row * 10 + col - (row == 2 && col >= 5 ? 1 : 0);
    }

    private SymbolPalette() {}
}
