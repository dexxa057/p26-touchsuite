package com.zinwa.p26touch;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import java.io.IOException;
import java.util.List;
import java.util.Collections;
import java.util.Locale;
import android.view.KeyEvent;

/** Only an explicit tap on the magnifier redirects physical input to this panel. */
final class EmojiPanel {
    static final int HEIGHT = 214;
    private static final int TAB = 40, ROW = 43;
    private static final int NONE = -1, ABC = 40, PREV = 41, NEXT = 42, SPACE = 43, DEL = 44;
    private static final int GAP = 45;
    private static final long HOLD = 350;
    private final HudCandidateView view;
    private final HudCandidateView.ActionListener listener;
    private final float dp;
    private final int slop;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private EmojiCatalog catalog;
    private boolean loading, searching, indexing, unavailable;
    private EmojiSearch search;
    private String query="";
    private List<String[]> results=Collections.emptyList();
    private int savedPage;

    boolean searching() { return searching; }

    private void loadSearch() {
        if (catalog == null || indexing || search != null || unavailable) return;
        Context app=view.getContext().getApplicationContext();
        int count=catalog.byId.size();
        indexing=true;
        new Thread(() -> {
            try {
                EmojiSearch index=new EmojiSearch(app.getAssets().open("emoji_search.dat"),count);
                view.post(() -> {
                    search=index;
                    indexing=false;
                    if (searching) filter();
                });
            } catch (IOException failure) {
                view.post(() -> { indexing=false; unavailable=true; view.invalidate(); });
            }
        }, "p26-emoji-index").start();
    }
    private void toggleSearch() {
        cancel();
        variants=null;
        query="";
        results=Collections.emptyList();
        searching=!searching;
        if (searching) {
            savedPage=page;
            page=0;
            loadSearch();
        } else {
            page=savedPage;
            if (catalog!=null && homeDirty) refreshHome();
        }
        view.invalidate();
    }
    private int pages() {
        if (searching) return Math.max(1,(results.size()+EmojiCatalog.PAGE-1)/EmojiCatalog.PAGE);
        return catalog==null?0:catalog.pageCount();
    }
    private List<String[]> rows(int index) {
        if (!searching) return index==0?home:catalog.page(index);
        int start=index*EmojiCatalog.PAGE;
        return results.subList(start,Math.min(results.size(),start+EmojiCatalog.PAGE));
    }
    private void filter() {
        cancel();
        variants=null;
        page=0;
        results=search==null?Collections.emptyList():search.lookup(catalog,query);
        view.invalidate();
    }
    void input(int code, char letter, boolean repeated) {
        if (!searching || (repeated && code!=KeyEvent.KEYCODE_DEL)) return;
        if (code==KeyEvent.KEYCODE_BACK) { toggleSearch(); return; }
        if (code==KeyEvent.KEYCODE_ENTER || code==KeyEvent.KEYCODE_NUMPAD_ENTER) {
            insert(10);
            return;
        }
        if (code==KeyEvent.KEYCODE_DEL) {
            if (query.isEmpty()) return;
            query=query.substring(0,query.offsetByCodePoints(query.length(),-1));
        } else if (query.length()<48 && code==KeyEvent.KEYCODE_SPACE
                && !query.isEmpty() && !query.endsWith(" ")) query+=" ";
        else if (query.length()<48 && Character.isLetterOrDigit(letter)) query+=Character.toLowerCase(letter);
        else return;
        filter();
    }
    private void insert(int key) {
        String emoji=value(key);
        if (emoji==null || !listener.onInsertEmoji(emoji)) return;
        if (history!=null) {
            history.edit().putString("recent",catalog.remember(recent(),emoji)).apply();
            homeDirty=true;
        }
        variants=null;
        if (searching) toggleSearch();
        view.invalidate();
    }
    private String hint(boolean empty) {
        switch(Locale.getDefault().getLanguage()){
            case "fr": return empty?"Rechercher un emoji":"Aucun résultat";
            case "tr": return empty?"Emoji ara":"Sonuç yok";
            case "de": return empty?"Emoji suchen":"Keine Treffer";
            case "es": return empty?"Buscar emoji":"Sin resultados";
            case "it": return empty?"Cerca emoji":"Nessun risultato";
            case "zh": return empty?"搜索表情":"无结果";
            case "ko": return empty?"이모티콘 검색":"결과 없음";
            case "ja": return empty?"絵文字を検索":"該当なし";
            default: return empty?"Search emoji":"No results";
        }
    }
    private SharedPreferences history;
    private List<String[]> home;
    private boolean homeDirty;
    private String[] variants;
    private int tab, page, pressed = NONE;
    private float fromX, fromY, offset;
    private boolean paging;
    private final ValueAnimator settle = new ValueAnimator();
    private final Runnable showVariants = this::revealVariants;

    private void revealVariants() {
        String[] family = family(pressed);
        if (variants == null && family != null && family.length > 1) {
            variants = family;
            cancel();
            view.invalidate();
        }
    }

    EmojiPanel(HudCandidateView view, HudCandidateView.ActionListener listener, float dp) {
        this.view = view;
        this.listener = listener;
        this.dp = dp;
        slop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
        paint.setTextAlign(Paint.Align.CENTER);
        settle.setInterpolator(new DecelerateInterpolator(1.5f));
        settle.addUpdateListener(animation -> {
            offset = (float) animation.getAnimatedValue();
            view.invalidate();
        });
    }

    void open(boolean personalize) {
        Context context = view.getContext();
        history = personalize && Prefs.isUserUnlocked(context)
                ? context.getApplicationContext().getSharedPreferences("p26_emoji", Context.MODE_PRIVATE) : null;
        select(0);
        if (catalog != null || loading) return;
        loading = true;
        // Parse and check glyphs only on demand, off the IME's drawing thread.
        Context app = context.getApplicationContext();
        new Thread(() -> {
            Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
            try {
                EmojiCatalog loaded = new EmojiCatalog(app.getAssets().open("emoji.txt"), glyph::hasGlyph);
                view.post(() -> {
                    loading = false;
                    catalog = loaded;
                    if (view.isEmojiMode()) {
                        select(tab);
                        if (searching) { savedPage=page; page=0; }
                        loadSearch();
                    }
                });
            } catch (IOException e) {
                view.post(() -> { loading = false; view.closeEmoji(); });
            }
        }, "p26-emoji").start();
    }

    private String recent() { return history == null ? "" : history.getString("recent", ""); }

    private void refreshHome() {
        home = catalog.home(recent());
        homeDirty = false;
    }

    private void select(int group) {
        cancel();
        variants = null;
        if (catalog != null && catalog.firstPage(group) < 0) group = 0;
        tab = group;
        page = catalog == null ? 0 : catalog.firstPage(group);
        if (catalog != null && (tab == 0 || home == null)) refreshHome();
        view.invalidate();
    }

    void close() {
        cancel();
        searching=false;
        query="";
        results=Collections.emptyList();
        home = null;
        homeDirty = false;
        variants = null;
        history = null;
    }

    void cancel() {
        view.removeCallbacks(showVariants);
        settle.cancel();
        if (pressed != NONE || offset != 0) view.invalidate();
        offset = 0;
        pressed = NONE;
        paging = false;
    }

    private boolean canMove(int direction) {
        return catalog != null && variants == null && page + direction >= 0
                && page + direction < pages();
    }

    private String[] family(int key) {
        if (key < 10 || key >= ABC || catalog == null) return null;
        List<String[]> rows = rows(page);
        return key - 10 < rows.size() ? rows.get(key - 10) : null;
    }

    private String value(int key) {
        if (variants != null) {
            int idx = key - 10;
            return idx >= 0 && idx < variants.length ? variants[idx] : null;
        }
        String[] row = family(key);
        return row == null ? null : row[0];
    }

    // Offset is a fraction of the view width. Commit at release, so a second
    // gesture can immediately interrupt the animation on the destination page.
    private void move(int delta, float drag) {
        if (delta != 0 && canMove(delta)) {
            page += delta;
            if (!searching) tab = catalog.tabForPage(page);
            drag += delta;
        }
        if (drag != 0 && view.isAttachedToWindow() && ValueAnimator.areAnimatorsEnabled()) {
            offset = drag;
            settle.setFloatValues(drag, 0f);
            settle.setDuration(85 + Math.round(90 * Math.abs(drag)));
            settle.start();
        }
        view.invalidate();
    }

    private int hit(float x, float y, int width) {
        int col = (int) (x * EmojiCatalog.COLS / width);
        if (y < TAB * dp) return col;
        if (y < (TAB + 3 * ROW) * dp) return 10 + col + 10 * (int) ((y / dp - TAB) / ROW);
        return col < 2 ? ABC : col == 2 ? PREV : col < 5 ? GAP :
                col == 5 ? NEXT : col < 8 ? SPACE : DEL;
    }

    void touch(MotionEvent e, int width) {
        int action = e.getActionMasked();
        float x = e.getX(), y = e.getY();
        int key = hit(x, y, width);
        if (action == MotionEvent.ACTION_DOWN) {
            cancel();
            // Keep the grid still during repeated taps. Prepare fresh recents
            // before a drag from the first smiley page can reveal them.
            if (page == 1 && homeDirty) refreshHome();
            pressed = key;
            fromX = x;
            fromY = y;
            String[] family = family(key);
            if (variants == null && family != null && family.length > 1) view.postDelayed(showVariants, HOLD);
            view.invalidate();
            return;
        }
        if (pressed == NONE) return;
        float dx = x - fromX, dy = y - fromY;
        boolean horizontal = Math.abs(dx) > Math.abs(dy) * 1.25f;
        if (!paging && pressed >= 10 && pressed < ABC && catalog != null && variants == null) {
            // Allow the initial few pixels to cross a cell boundary. A vertical
            // drag or a cancelled contact must never turn into an insertion.
            if (Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
                if (!horizontal) { cancel(); return; }
                view.removeCallbacks(showVariants);
                paging = true;
            } else if (action == MotionEvent.ACTION_MOVE) return;
        }
        if (paging) {
            int direction = dx < 0 ? 1 : -1;
            offset = dx / width;
            if (!canMove(direction)) offset *= .12f;
            if (action == MotionEvent.ACTION_UP) {
                float drag = offset;
                cancel();
                move(horizontal && Math.abs(dx) >= 30 * dp ? direction : 0, drag);
            } else view.invalidate();
            return;
        }
        if (key != pressed || Math.abs(dy) > 2 * slop || Math.abs(dx) > 2 * slop) { cancel(); return; }
        if (action != MotionEvent.ACTION_UP) return;
        if (e.getEventTime() - e.getDownTime() >= HOLD && variants == null
                && family(key) != null && family(key).length > 1) {
            showVariants.run();
            return;
        }
        cancel();
        if (key < 10) {
            if (!searching) select(key);
            else if (key == 9) toggleSearch();
            return;
        }
        if (searching && (key==SPACE || key==DEL)) {
            input(key==SPACE?KeyEvent.KEYCODE_SPACE:KeyEvent.KEYCODE_DEL,(char)0,false);
            return;
        }
        switch (key) {
            case ABC: view.closeEmoji(); return;
            case PREV:
                if (variants != null) { variants = null; view.invalidate(); }
                else move(-1, 0);
                return;
            case NEXT: move(1, 0); return;
            case SPACE: listener.onInsertSymbol(" "); return;
            case DEL: listener.onEmojiBackspace(); return;
            case GAP: toggleSearch(); return;
            default: insert(key);
        }
    }

    private void tile(Canvas c, int key, String label, int bg, int fg, float size) {
        paint.setColor(pressed == key && !paging ? 0xFF075985 : bg);
        c.drawRoundRect(rect, 7*dp, 7*dp, paint);
        paint.setColor(fg);
        paint.setTextSize(Math.min(size * dp, rect.width() * .76f));
        c.drawText(label, rect.centerX(), rect.centerY() - (paint.ascent()+paint.descent()) / 2f, paint);
    }

    private void drawGrid(Canvas c, int index, float left, int w) {
        List<String[]> rows = rows(index);
        int count = variants != null ? variants.length : rows.size();
        float col = w / (float) EmojiCatalog.COLS, gap = 1.6f * dp;
        int save = c.save();
        c.translate(left, 0);
        for (int k = 0; k < count; k++) {
            float x = k % EmojiCatalog.COLS * col;
            if (left + x >= w || left + x + col <= 0) continue;
            float y = (TAB + k / EmojiCatalog.COLS * ROW) * dp;
            rect.set(x+gap, y+gap, x+col-gap, y+ROW*dp-gap);
            String emoji = variants == null ? rows.get(k)[0] : variants[k];
            tile(c, 10+k, emoji, 0xFF141B26, 0xFFF1F5F9, 26);
            if (variants == null && rows.get(k).length > 1) {
                paint.setColor(0xFF7DD3FC);
                c.drawCircle(rect.right - 5*dp, rect.bottom - 5*dp, 1.7f * dp, paint);
            }
        }
        c.restoreToCount(save);
    }

    void draw(Canvas c, int w, int h) {
        float col = w / 10f, gap = 1.6f * dp;
        if (searching) {
            rect.set(gap,gap,9*col-gap,TAB*dp-gap);
            String label=query.isEmpty()?hint(true):query+"│";
            paint.setTextSize(16*dp);
            while(label.length()>1 && paint.measureText(label)>rect.width()-20*dp) label=label.substring(1);
            tile(c,0,label,0xFF132D42,query.isEmpty()?0xFFB7CFDF:0xFFF1FAFF,16);
            rect.set(9*col+gap,gap,w-gap,TAB*dp-gap);
            tile(c,9,"×",0xFF164C71,0xFFE0F2FE,23);
            if (results.isEmpty()) {
                rect.set(gap,(TAB+ROW)*dp,w-gap,(TAB+2*ROW)*dp);
                tile(c,11,unavailable?"⚠":search==null?"…":query.isEmpty()?"☀️   sun  ·  soleil":hint(false),
                        0xFF0E1117,0xFFB7CFDF,16);
            }
        } else for (int i = 0; i < EmojiCatalog.COLS; i++) {
            rect.set(i*col+gap, gap, (i+1)*col-gap, TAB*dp-gap);
            tile(c, i, EmojiCatalog.TABS[i], tab == i ? 0xFF164C71 : 0xFF151F2E, 0xFFE2E8F0, 20);
            if (tab == i) {
                paint.setColor(0xFF38BDF8);
                c.drawRoundRect(rect.centerX()-9*dp,rect.bottom-2*dp,rect.centerX()+9*dp,rect.bottom,dp,dp,paint);
            }
        }
        if (catalog != null) {
            int save = c.save();
            c.clipRect(0, TAB*dp, w, (TAB + 3*ROW)*dp);
            drawGrid(c, page, offset*w, w);
            int neighbor = offset < 0 ? 1 : -1;
            if (offset != 0 && canMove(neighbor))
                drawGrid(c, page+neighbor, (offset+neighbor)*w, w);
            c.restoreToCount(save);
        }
        float top = (TAB + ROW*3)*dp + gap;
        rect.set(gap, top, 2*col-gap, h-gap);
        tile(c, ABC, "ABC", 0xFF114363, 0xFFE0F2FE, 15);
        rect.set(2*col+gap, top, 3*col-gap, h-gap);
        tile(c, PREV, variants == null ? "‹" : "↩", 0xFF1A2534,
                canMove(-1) || variants != null ? 0xFF7DD3FC : 0xFF536171, 24);
        rect.set(3*col+gap, top, 5*col-gap, h-gap);
        tile(c, GAP, searching ? (page+1)+" / "+pages() : "🔎",
                0xFF164C71,0xFFE0F2FE,searching?14:20);
        rect.set(5*col+gap, top, 6*col-gap, h-gap);
        tile(c, NEXT, "›", 0xFF1A2534, canMove(1) ? 0xFF7DD3FC : 0xFF536171,24);
        rect.set(6*col+gap, top, 8*col-gap, h-gap);
        tile(c, SPACE, "␣", 0xFF1A2534,0xFFCBD5E1,22);
        rect.set(8*col+gap, top, w-gap, h-gap);
        tile(c, DEL, "⌫", 0xFF1A2534,0xFFCBD5E1,21);
    }
}
