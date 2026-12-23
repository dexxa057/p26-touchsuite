package com.zinwa.p26touch;

import android.view.KeyEvent;

/**
 * Unified 29-position physical & capacitive geometry of the Zinwa P26 (BlackBerry Passport housing).
 * All typing, Fn digits/symbols, Radar highlights, and Swipe-to-Type templates derive from
 * the exact same 29 physical key positions (0..28) across QWERTZ, QWERTY, and AZERTY.
 *
 * Row 0 (pos 0..9):   10 letter keys  (Fn: 1 2 3 4 5 6 7 8 9 0)
 * Row 1 (pos 10..19): 9 letter keys + [DEL] (Fn: @ # € - + ( ) / :)
 * Row 2 (pos 20..28): 4 letter keys + [SPACE] + 3 letter keys + [ENTER] (Fn: * " ' ; ! ? ,)
 */
public final class PassportLayout {
    public static final int LAYOUT_QWERTZ = 0;
    public static final int LAYOUT_QWERTY = 1;
    public static final int LAYOUT_AZERTY = 2;

    public static final float RAW_W = 3232.0f;
    public static final float RAW_H = 906.0f;

    public static final class KeySpec {
        public final int pos;
        public final char letter;
        public final char symChar;
        public final String label;
        public final float x0, y0, x1, y1;
        public final float cx, cy;

        public KeySpec(int pos, char letter, char symChar, String label, float col0, float col1, int row) {
            this.pos = pos;
            this.letter = letter;
            this.symChar = symChar;
            this.label = label;
            float rowH = (RAW_H / RAW_W) / 3.0f;
            this.x0 = col0 * 0.10f;
            this.x1 = col1 * 0.10f;
            this.y0 = row * rowH;
            this.y1 = (row + 1) * rowH;
            this.cx = 0.5f * (this.x0 + this.x1);
            this.cy = 0.5f * (this.y0 + this.y1);
        }
    }

    public static KeySpec[] buildKeys(int layoutId) {
        return buildKeys(layoutId, "SPACE");
    }

    public static KeySpec[] buildKeys(int layoutId, String spaceLabel) {
        String r0, r1, r2Left, r2Right;
        if (layoutId == LAYOUT_AZERTY) {
            r0 = "azertyuiop";
            r1 = "qsdfghjkl";
            r2Left = "wxcv";
            r2Right = "bnm";
        } else if (layoutId == LAYOUT_QWERTY) {
            r0 = "qwertyuiop";
            r1 = "asdfghjkl";
            r2Left = "zxcv";
            r2Right = "bnm";
        } else {
            r0 = "qwertzuiop";
            r1 = "asdfghjkl";
            r2Left = "yxcv";
            r2Right = "bnm";
        }

        String sym0 = "1234567890";
        String sym1 = "@#€-+()/:";
        String sym2L = "*\"';";
        String sym2R = "!?,";

        KeySpec[] keys = new KeySpec[29];
        int idx = 0;
        for (int c = 0; c < 10; c++) {
            char ch = r0.charAt(c);
            keys[idx] = new KeySpec(idx, ch, sym0.charAt(c), String.valueOf(Character.toUpperCase(ch)), c, c + 1, 0);
            idx++;
        }
        for (int c = 0; c < 9; c++) {
            char ch = r1.charAt(c);
            keys[idx] = new KeySpec(idx, ch, sym1.charAt(c), String.valueOf(Character.toUpperCase(ch)), c, c + 1, 1);
            idx++;
        }
        keys[idx] = new KeySpec(idx, '\b', '\b', "⌫", 9, 10, 1);
        idx++;

        for (int c = 0; c < 4; c++) {
            char ch = r2Left.charAt(c);
            keys[idx] = new KeySpec(idx, ch, sym2L.charAt(c), String.valueOf(Character.toUpperCase(ch)), c, c + 1, 2);
            idx++;
        }
        keys[idx] = new KeySpec(idx, ' ', ' ', (spaceLabel != null && !spaceLabel.isEmpty()) ? spaceLabel : "SPACE", 4, 6, 2);
        idx++;
        for (int c = 0; c < 3; c++) {
            char ch = r2Right.charAt(c);
            keys[idx] = new KeySpec(idx, ch, sym2R.charAt(c), String.valueOf(Character.toUpperCase(ch)), 6 + c, 7 + c, 2);
            idx++;
        }
        keys[idx] = new KeySpec(idx, '\n', '\n', "↵", 9, 10, 2);
        return keys;
    }

    public static float toIsoX(float rawX, float maxW) {
        float w = (maxW > 100f) ? maxW : RAW_W;
        float v = rawX / w;
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    public static float toIsoY(float rawY, float maxW, float maxH) {
        float h = (maxH > 100f) ? maxH : RAW_H;
        float aspect = RAW_H / RAW_W;
        float v = (rawY / h) * aspect;
        return v < 0f ? 0f : (v > aspect ? aspect : v);
    }

    /**
     * Maps a Linux EV_KEY scanCode emitted by p26-virtual-kbd to its exact physical key index (0..28).
     * Accounts for whether p26-touchd swapped scancodes 21 (Y) and 44 (Z).
     */
    public static int posForScanCode(int scanCode, boolean daemonSwappedYz) {
        switch (scanCode) {
            case 16: return 0;
            case 17: return 1;
            case 18: return 2;
            case 19: return 3;
            case 20: return 4;
            case 21: return daemonSwappedYz ? 20 : 5;
            case 22: return 6;
            case 23: return 7;
            case 24: return 8;
            case 25: return 9;
            case 30: return 10;
            case 31: return 11;
            case 32: return 12;
            case 33: return 13;
            case 34: return 14;
            case 35: return 15;
            case 36: return 16;
            case 37: return 17;
            case 38: return 18;
            case 14: return 19; // Backspace
            case 44: return daemonSwappedYz ? 5 : 20;
            case 45: return 21;
            case 46: return 22;
            case 47: return 23;
            case 57: return 24; // Space
            case 48: return 25;
            case 49: return 26;
            case 50: return 27;
            case 28: return 28; // Enter
            default: return -1;
        }
    }

    /** Resolves the character for a physical key press in the user's chosen layout (QWERTZ / QWERTY / AZERTY). */
    public static char letterForScanCode(int scanCode, int fallbackKeyCode, int layoutId, boolean daemonSwappedYz) {
        int pos = posForScanCode(scanCode, daemonSwappedYz);
        if (pos >= 0 && pos < 29) {
            char c = buildKeys(layoutId)[pos].letter;
            return (c >= 'a' && c <= 'z') ? c : 0;
        }
        return (scanCode == 0) ? letterForKeyCode(fallbackKeyCode) : 0;
    }

    public static char letterForScanCode(int scanCode, int fallbackKeyCode) {
        return letterForScanCode(scanCode, fallbackKeyCode, LAYOUT_QWERTZ, true);
    }

    /** Resolves the Fn/SYM digit or punctuation character for a physical key position (Row 0 always 1..0!). */
    public static char symForKeyEvent(KeyEvent event, int layoutId, boolean daemonSwappedYz) {
        return symForScanCode(event.getScanCode(), event.getKeyCode(), layoutId, daemonSwappedYz);
    }

    public static char symForScanCode(int scanCode, int fallbackKeyCode, int layoutId, boolean daemonSwappedYz) {
        int pos = posForScanCode(scanCode, daemonSwappedYz);
        if (pos >= 0 && pos < 29) {
            KeySpec spec = buildKeys(layoutId)[pos];
            return (spec.letter >= 'a' && spec.letter <= 'z') ? spec.symChar : 0;
        }
        if (scanCode == 0) {
            char fb = letterForKeyCode(fallbackKeyCode);
            if (fb != 0) {
                for (KeySpec k : buildKeys(layoutId)) {
                    if (k.letter == fb) return k.symChar;
                }
            }
        }
        return 0;
    }

    public static char symForScanCode(int scanCode, int fallbackKeyCode, int layoutId) {
        return symForScanCode(scanCode, fallbackKeyCode, layoutId, layoutId == LAYOUT_QWERTZ);
    }

    public static char letterForKeyCode(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) {
            return (char) ('a' + (keyCode - KeyEvent.KEYCODE_A));
        }
        return 0;
    }

    /** Normalize accented Latin letters (FR, EN, TR, DE, ES, IT) to base 'a'..'z' keys for swipe/prefix matching. */
    public static String stripToAsciiLetters(String word) {
        StringBuilder sb = new StringBuilder(word.length() + 2);
        for (int i = 0; i < word.length(); i++) {
            char raw = word.charAt(i);
            if (raw == 'İ' || raw == 'ı') {
                sb.append('i');
                continue;
            }
            char c = Character.toLowerCase(raw);
            switch (c) {
                case 'é': case 'è': case 'ê': case 'ë':                     sb.append('e'); break;
                case 'à': case 'á': case 'â': case 'ä': case 'ã': case 'å': sb.append('a'); break;
                case 'ù': case 'ú': case 'û': case 'ü':                     sb.append('u'); break;
                case 'î': case 'ï': case 'í': case 'ì': case 'ı':           sb.append('i'); break;
                case 'ô': case 'ö': case 'ó': case 'ò': case 'õ': case 'ø': sb.append('o'); break;
                case 'ç': case 'ć': case 'č':                               sb.append('c'); break;
                case 'ñ': case 'ń':                                         sb.append('n'); break;
                case 'ğ':                                                   sb.append('g'); break;
                case 'ş': case 'ś':                                         sb.append('s'); break;
                case 'ß':                                                   sb.append("ss"); break;
                case 'œ':                                                   sb.append("oe"); break;
                case 'æ':                                                   sb.append("ae"); break;
                case 'ÿ': case 'ý':                                         sb.append('y'); break;
                case 'ž': case 'ź': case 'ż':                               sb.append('z'); break;
                default:
                    if (c >= 'a' && c <= 'z') sb.append(c);
                    break;
            }
        }
        return sb.toString();
    }
}
