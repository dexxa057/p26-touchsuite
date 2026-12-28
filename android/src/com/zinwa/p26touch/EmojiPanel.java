package com.zinwa.p26touch;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import java.io.IOException;
import java.util.List;

/** Touch-only overlay. The hardware keyboard remains available for regular typing. */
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
    private boolean loading;
    private SharedPreferences history;
    private List<String[]> items;
    private String[] variants;
    private int tab, page, pressed = NONE;
    private float fromX, fromY;
    private boolean paging;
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
                    if (view.isEmojiMode()) select(tab);
                });
            } catch (IOException e) {
                view.post(() -> { loading = false; view.closeEmoji(); });
            }
        }, "p26-emoji").start();
    }

    private String recent() { return history == null ? "" : history.getString("recent", ""); }

    private void select(int group) {
        cancel();
        variants = null;
        tab = group;
        page = 0;
        items = catalog == null ? null : group == 0 ? catalog.home(recent()) : catalog.category(group);
        view.invalidate();
    }

    void close() {
        cancel();
        items = null;
        variants = null;
        history = null;
    }

    void cancel() {
        view.removeCallbacks(showVariants);
        if (pressed != NONE) view.invalidate();
        pressed = NONE;
        paging = false;
    }

    private int pages() {
        return items == null ? 1 : Math.max(1, (items.size() + EmojiCatalog.PAGE - 1) / EmojiCatalog.PAGE);
    }

    private String[] family(int key) {
        if (key < 10 || key >= ABC || items == null) return null;
        int idx = page * EmojiCatalog.PAGE + key - 10;
        return idx < items.size() ? items.get(idx) : null;
    }

    private String value(int key) {
        if (variants != null) {
            int idx = key - 10;
            return idx >= 0 && idx < variants.length ? variants[idx] : null;
        }
        String[] row = family(key);
        return row == null ? null : row[0];
    }

    private void move(int delta) {
        if (variants == null) page = Math.max(0, Math.min(pages() - 1, page + delta));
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
        if (pressed >= 10 && pressed < ABC && variants == null && Math.abs(dx) > slop
                && Math.abs(dx) > Math.abs(dy) * 1.4f) {
            view.removeCallbacks(showVariants);
            paging = true;
        }
        if (paging) {
            if (action == MotionEvent.ACTION_UP) {
                cancel();
                if (Math.abs(dx) > 30 * dp && Math.abs(dx) > Math.abs(dy) * 1.4f) move(dx < 0 ? 1 : -1);
            }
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
        if (key < 10) { select(key); return; }
        switch (key) {
            case ABC: view.closeEmoji(); return;
            case PREV:
                if (variants != null) { variants = null; view.invalidate(); }
                else move(-1);
                return;
            case NEXT: move(1); return;
            case SPACE: listener.onInsertSymbol(" "); return;
            case DEL: listener.onEmojiBackspace(); return;
            case GAP: return;
            default:
                String emoji = value(key);
                if (emoji == null) return;
                if (listener.onInsertEmoji(emoji) && history != null) {
                    history.edit().putString("recent", catalog.remember(recent(), emoji)).apply();
                }
                variants = null;
                view.invalidate();
        }
    }

    private void tile(Canvas c, int key, String label, int bg, int fg, float size) {
        paint.setColor(pressed == key && !paging ? 0xFF075985 : bg);
        c.drawRoundRect(rect, 7*dp, 7*dp, paint);
        paint.setColor(fg);
        paint.setTextSize(Math.min(size * dp, rect.width() * .76f));
        c.drawText(label, rect.centerX(), rect.centerY() - (paint.ascent()+paint.descent()) / 2f, paint);
    }

    void draw(Canvas c, int w, int h) {
        float col = w / 10f, gap = 1.6f * dp;
        for (int i = 0; i < EmojiCatalog.COLS; i++) {
            rect.set(i*col+gap, gap, (i+1)*col-gap, TAB*dp-gap);
            tile(c, i, EmojiCatalog.TABS[i], tab == i ? 0xFF164C71 : 0xFF151F2E, 0xFFE2E8F0, 20);
            if (tab == i) {
                paint.setColor(0xFF38BDF8);
                c.drawRoundRect(rect.centerX()-9*dp,rect.bottom-2*dp,rect.centerX()+9*dp,rect.bottom,dp,dp,paint);
            }
        }
        for (int k = 0; k < EmojiCatalog.PAGE; k++) {
            int key = 10 + k;
            String emoji = value(key);
            if (emoji == null) continue;
            float left = k%10 * col, top = (TAB + k/10 * ROW)*dp;
            rect.set(left+gap, top+gap, left+col-gap, top+ROW*dp-gap);
            tile(c, key, emoji, 0xFF141B26, 0xFFF1F5F9, 26);
            if (variants == null && family(key).length > 1) {
                paint.setColor(0xFF7DD3FC);
                c.drawCircle(rect.right - 5*dp, rect.bottom - 5*dp, 1.7f * dp, paint);
            }
        }
        float top = (TAB + ROW*3)*dp + gap;
        rect.set(gap, top, 2*col-gap, h-gap);
        tile(c, ABC, "ABC", 0xFF114363, 0xFFE0F2FE, 15);
        rect.set(2*col+gap, top, 3*col-gap, h-gap);
        tile(c, PREV, variants == null ? "‹" : "↩", 0xFF1A2534,
                page > 0 || variants != null ? 0xFF7DD3FC : 0xFF536171, 24);
        rect.set(3*col+gap, top, 5*col-gap, h-gap);
        tile(c, GAP, items == null ? "…" : variants == null ? (page+1)+" / "+pages() : variants[0],
                0xFF0E1117,0xFFB7CFDF,14);
        rect.set(5*col+gap, top, 6*col-gap, h-gap);
        tile(c, NEXT, "›", 0xFF1A2534, page+1 < pages() && variants == null ? 0xFF7DD3FC : 0xFF536171,24);
        rect.set(6*col+gap, top, 8*col-gap, h-gap);
        tile(c, SPACE, "␣", 0xFF1A2534,0xFFCBD5E1,22);
        rect.set(8*col+gap, top, w-gap, h-gap);
        tile(c, DEL, "⌫", 0xFF1A2534,0xFFCBD5E1,21);
    }
}
