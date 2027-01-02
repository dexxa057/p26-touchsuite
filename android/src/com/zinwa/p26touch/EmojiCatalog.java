package com.zinwa.p26touch;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Groups from Unicode Emoji 17.0, rendered by the installed Android font. */
final class EmojiCatalog {
    static final int COLS = 10, PAGE = 30;
    static final String[] TABS = {"🕘","😀","👋","🐻","🍔","🚗","⚽","💡","❤️","🏳️"};
    static final String[] COMMON = ("😂 ❤️ 👍 😊 😍 🙏 🔥 😘 🤣 😅 " +
            "😎 🥰 👋 😭 🤔 😁 🎉 😜 👏 🥹 " +
            "😉 💪 😢 💯 🤗 😋 😇 👀 👌 ✅").split(" ");
    final List<String[]> byId = new ArrayList<>();
    private final List<List<String[]>> groups = new ArrayList<>();
    private final Map<String,String[]> families = new HashMap<>();
    private final List<List<String[]>> pages = new ArrayList<>();
    private final int[] first = new int[TABS.length];

    EmojiCatalog(InputStream source, Predicate<String> supported) throws IOException {
        for (int i = 0; i < TABS.length; i++) groups.add(new ArrayList<>());
        try (BufferedReader in = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null;) {
                int group = line.charAt(0) - '0';
                String[] forms = line.substring(2).split(" ");
                int kept = 0;
                for (String form : forms) if (supported.test(form)) forms[kept++] = form;
                if (kept == 0) { byId.add(null); continue; }
                if (kept != forms.length) forms = Arrays.copyOf(forms, kept);
                byId.add(forms);
                groups.get(group).add(forms);
                for (String form : forms) families.put(form, forms);
            }
        }
        // Page zero is a per-editor snapshot. Never store personal choices here.
        pages.add(Collections.emptyList());
        for (int tab = 1; tab < groups.size(); tab++) {
            List<String[]> rows = groups.get(tab);
            first[tab] = rows.isEmpty() ? -1 : pages.size();
            for (int start = 0; start < rows.size(); start += PAGE) {
                pages.add(rows.subList(start, Math.min(start + PAGE, rows.size())));
            }
        }
    }

    List<String[]> category(int tab) { return groups.get(tab); }
    int pageCount() { return pages.size(); }
    int firstPage(int tab) { return first[tab]; }
    List<String[]> page(int index) { return pages.get(index); }

    int tabForPage(int index) {
        for (int i = first.length - 1; i > 0; i--) {
            if (first[i] >= 0 && first[i] <= index) return i;
        }
        return 0;
    }

    // Snapshot the first page so repeated taps do not move the key under a thumb.
    List<String[]> home(String history) {
        List<String[]> page = new ArrayList<>(PAGE);
        for (String form : (history + " " + String.join(" ", COMMON)).split(" ")) {
            String[] family = families.get(form);
            if (family == null) continue;
            boolean found = false;
            for (String[] row : page) if (family == families.get(row[0])) { found = true; break; }
            if (found) continue;
            if (!family[0].equals(form)) {
                family = family.clone();
                int index = Arrays.asList(family).indexOf(form);
                family[index] = family[0];
                family[0] = form;
            }
            page.add(family);
            if (page.size() == PAGE) break;
        }
        return page;
    }

    String remember(String history, String form) {
        if (!families.containsKey(form)) return history;
        List<String> picked = new ArrayList<>(PAGE);
        picked.add(form);
        for (String prev : history.split(" ")) {
            if (families.containsKey(prev) && families.get(prev) != families.get(form)) picked.add(prev);
            if (picked.size() == PAGE) break;
        }
        return String.join(" ", picked);
    }
}
