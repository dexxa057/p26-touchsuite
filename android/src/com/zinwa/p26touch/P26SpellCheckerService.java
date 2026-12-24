package com.zinwa.p26touch;

import android.service.textservice.SpellCheckerService;
import android.view.textservice.SentenceSuggestionsInfo;
import android.view.textservice.SuggestionsInfo;
import android.view.textservice.TextInfo;
import java.util.ArrayList;
import java.util.List;

/**
 * Simultaneous Multilingual SpellCheckerService for P26 TouchSuite:
 * Validates text against ALL enabled dictionaries (131k-165k words per language),
 * Personal "Mes Mots" vocabulary, and Protected Chat/Tech Slang simultaneously —
 * eliminating false red underlines when typing in French, English, or bilingual sentences.
 */
public final class P26SpellCheckerService extends SpellCheckerService {
    private static final String[] EMPTY_SUGGESTIONS = new String[0];

    @Override
    public Session createSession() {
        return new MultilingualSession();
    }

    private final class MultilingualSession extends Session {
        private GlideDecoder decoder;

        @Override
        public void onCreate() {
            decoder = GlideDecoder.get(P26SpellCheckerService.this);
        }

        @Override
        public SuggestionsInfo onGetSuggestions(TextInfo textInfo, int suggestionsLimit) {
            if (textInfo == null) {
                return new SuggestionsInfo(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, EMPTY_SUGGESTIONS);
            }
            SuggestionsInfo si = checkSingleToken(textInfo.getText(), Math.max(1, suggestionsLimit));
            si.setCookieAndSequence(textInfo.getCookie(), textInfo.getSequence());
            return si;
        }

        @Override
        public SentenceSuggestionsInfo[] onGetSentenceSuggestionsMultiple(TextInfo[] textInfos, int suggestionsLimit) {
            if (textInfos == null) return new SentenceSuggestionsInfo[0];
            int limit = Math.max(1, Math.min(5, suggestionsLimit));
            SentenceSuggestionsInfo[] results = new SentenceSuggestionsInfo[textInfos.length];

            for (int ti = 0; ti < textInfos.length; ti++) {
                TextInfo info = textInfos[ti];
                String text = (info != null) ? info.getText() : null;
                if (text == null || text.isEmpty()) {
                    results[ti] = new SentenceSuggestionsInfo(new SuggestionsInfo[0], new int[0], new int[0]);
                    continue;
                }

                List<SuggestionsInfo> infos = new ArrayList<>();
                List<Integer> offsets = new ArrayList<>();
                List<Integer> lengths = new ArrayList<>();

                int n = text.length();
                int i = 0;
                while (i < n) {
                    while (i < n && !isTokenStartChar(text.charAt(i))) {
                        i++;
                    }
                    if (i >= n) break;
                    int start = i;
                    while (i < n && isTokenMidChar(text.charAt(i))) {
                        i++;
                    }
                    int end = i;
                    while (end > start && isConnectorChar(text.charAt(end - 1))) {
                        end--;
                    }
                    int len = end - start;
                    if (len >= 1) {
                        String token = text.substring(start, end);
                        SuggestionsInfo si = checkSingleToken(token, limit);
                        si.setCookieAndSequence(info.getCookie(), info.getSequence());
                        infos.add(si);
                        offsets.add(start);
                        lengths.add(len);
                    }
                }

                int sz = infos.size();
                SuggestionsInfo[] siArr = infos.toArray(new SuggestionsInfo[sz]);
                int[] offArr = new int[sz];
                int[] lenArr = new int[sz];
                for (int k = 0; k < sz; k++) {
                    offArr[k] = offsets.get(k);
                    lenArr[k] = lengths.get(k);
                }
                results[ti] = new SentenceSuggestionsInfo(siArr, offArr, lenArr);
            }
            return results;
        }

        private SuggestionsInfo checkSingleToken(String token, int limit) {
            if (decoder == null || decoder.isSpellCheckValidWord(token)) {
                return new SuggestionsInfo(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, EMPTY_SUGGESTIONS);
            }
            String[] cands = decoder.suggestSpellCheck(token, limit);
            int attrs = SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO
                    | ((cands.length > 0) ? SuggestionsInfo.RESULT_ATTR_HAS_RECOMMENDED_SUGGESTIONS : 0);
            return new SuggestionsInfo(attrs, cands);
        }

        private boolean isTokenStartChar(char c) {
            return Character.isLetterOrDigit(c);
        }

        private boolean isConnectorChar(char c) {
            return c == '\'' || c == '’' || c == '-';
        }

        private boolean isTokenMidChar(char c) {
            return Character.isLetterOrDigit(c) || isConnectorChar(c) || c == '.' || c == '@' || c == '/';
        }
    }
}
