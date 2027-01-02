package com.zinwa.p26touch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import java.lang.ref.WeakReference;
import java.util.List;

/**
 * Ultra-compact bottom HUD bar for the 1440x1440 1:1 display with 3 user-selectable Digit Modes:
 *   0 = DIGIT_BAR_TACTILE : 10 digits and symbols above Q..P, with configurable tap and hold
 *   1 = DIGIT_BAR_MICRO   : Sleek 14 dp 1..0 visual guide aligned above Q..P (also tappable)
 *   2 = DIGIT_BAR_HIDDEN  : Pure 48 dp bar at rest; 1..0 pops up dynamically on Pull-Down or Hold-Enter!
 */
public final class HudCandidateView extends View {
    public interface ActionListener {
        void onPickPrediction(int column, String word);
        default boolean onSwipeAlternatives(){return false;}
        void onPasteClipboard(String fullClip);
        void onToggleShift();
        void onHoldShift();
        void onToggleSymbols();
        void onShowImePicker();
        void onInsertSymbol(String sym);
        boolean onInsertEmoji(String emoji);
        void onEmojiBackspace();
        default void onCycleInputScript() {}
        default void onOpenTools(String hint) {}
    }

    public static final int SHIFT_OFF = 0;
    public static final int SHIFT_ONCE = 1;
    public static final int SHIFT_CAPS = 2;

    private static final String[] DIGITS_10 = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
    private RibbonLayout ribbon;

    private static final float TAB_HEIGHT = 36f, KEY_HEIGHT = 41f;
    private static final int TAB_BASE = 30;
    private static final long SHIFT_HOLD_MS = 350;

    private static volatile WeakReference<HudCandidateView> activeRef;

    public static void notifyDigitModeChanged(Context ctx) {
        WeakReference<HudCandidateView> ref = activeRef;
        HudCandidateView v = (ref != null) ? ref.get() : null;
        if (v != null) {
            int mode = Prefs.getDigitBarMode(ctx);
            boolean hideSys = Prefs.getHideSysImeBar(ctx);
            v.post(() -> v.applyUiPrefs(mode, hideSys));
        }
    }

    private final float dp;
    private final ActionListener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path trailPath = new Path();
    private final RectF tmpRect = new RectF();

    private String[] pressedWords;
    private int pressedAlternate;
    private String pressedWord;
    private String alternateWord;
    private int alternateColumn=-1;
    private String[] candidates = {"", "", ""};
    private int shiftState = SHIFT_OFF;
    private boolean symbolsMode = false;
    private boolean emojiAllowed, rememberEmoji, emojiMode, emojiButtonDown;
    private EmojiPanel emojiPanel;
    private String emojiHint;
    private int rowHeight=48, fontSize=15, theme, centerColor=0xFF182232;
    void hint(String value){
        if(!java.util.Objects.equals(emojiHint,value)){emojiHint=value;invalidate();}
    }
    private void style(Context c){
        rowHeight=Prefs.row(c);
        fontSize=Prefs.typeSize(c);
        theme=Prefs.theme(c);
        centerColor=Prefs.center(c);
        bgPaint.setColor(theme==1?0xFF071C1C:theme==2?0xFF000000:0xFF0E1117);
    }
    private int symbolPage = SymbolPalette.MAIN;
    private int pressedSymbol = -1;
    private PassportLayout.KeySpec[] symbolKeys;
    private int digitBarMode = Prefs.DIGIT_BAR_TACTILE;
    private boolean hideSysImeBar = true;
    private boolean cjkSwitchVisible = false;
    private int inputScriptMode = CjkEngine.SCRIPT_LATIN;

    // Live Pull-Down Digit, Hold-Enter Fn & Hold-Space 2D Cursor Trackpad visual feedback
    private int previewDigitCol = -1; // 0..9 during capacitive Pull-Down
    private boolean fnHoldActive = false;
    private boolean cursorTrackpadActive = false;
    private boolean autoCorrectArmed = false;

    // Tactile 1..0 & ?!# long-press tracking
    private int pressedDigitCol = -1;
    private static final long DIGIT_HOLD_MS = 280;
    private static final float DIGIT_BOTTOM_PAD_DP = 2f;
    // Launcher3 watches a long press within 32 dp of the P26's bottom edge.
    // Keep the number itself 39 dp up and extend the same key to the bezel.
    private static final float EDGE_DIGIT_HEIGHT_DP = 54f;
    private static final long SPACE_GUARD_MS = 175;
    private static final long LETTER_GUARD_MS = 90;
    private long blockDigitsUntil;
    private boolean contactActive;
    private float downX, downY;
    private final int touchSlop;
    private boolean symBtnDown = false;
    private boolean symLongFired = false;
    private final Runnable symLongPressRunnable;

    private String clipPreview = null;
    private String clipFullText = null;

    private boolean accentCompassActive = false;
    private final char[] accentCompassChars = new char[4];
    private int accentCompassDir = -1;

    private final float[] trailNx = new float[256];
    private final float[] trailNy = new float[256];
    private int trailCount = 0;
    private boolean gliding = false;
    private String statusToast = null;
    private long statusToastUntilMs = 0;
    private int bottomNavInsetPx = 0;
    private int bottomTapInsetPx = 0;
    private int bottomCutoutPx = 0;
    private boolean imeNavFrameHidden;

    public HudCandidateView(Context context, ActionListener listener) {
        super(context);
        this.listener = listener;
        this.touchSlop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
        this.symLongPressRunnable = () -> {
            if (symBtnDown && !symLongFired) {
                symLongFired = true;
                symBtnDown = false;
                this.listener.onShowImePicker();
                invalidate();
            }
        };
        this.dp = context.getResources().getDisplayMetrics().density;
        this.digitBarMode = Prefs.getDigitBarMode(context);
        this.ribbon = Prefs.getRibbonLayout(context);
        this.hideSysImeBar = Prefs.getHideSysImeBar(context);
        activeRef = new WeakReference<>(this);

        setOnApplyWindowInsetsListener((v, insets) -> {
            int oldDock = bottomSystemDockPx();
            bottomNavInsetPx = insets.getInsets(WindowInsets.Type.navigationBars()
                    | WindowInsets.Type.mandatorySystemGestures()).bottom;
            bottomTapInsetPx = insets.getInsets(WindowInsets.Type.tappableElement()
                    | WindowInsets.Type.displayCutout()).bottom;
            bottomCutoutPx = insets.getInsets(WindowInsets.Type.displayCutout()).bottom;
            updateDock(oldDock);
            return insets;
        });

        style(context);
        borderPaint.setColor(0xFF283244);
        borderPaint.setStrokeWidth(1.2f * dp);

        textPaint.setColor(0xFFF1F5F9);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        subTextPaint.setColor(0xFF64748B);
        subTextPaint.setTextAlign(Paint.Align.CENTER);
        subTextPaint.setTextSize(9.5f * dp);

        trailPaint.setColor(0xCC38BDF8);
        trailPaint.setStyle(Paint.Style.STROKE);
        trailPaint.setStrokeWidth(2.6f * dp);
        trailPaint.setStrokeCap(Paint.Cap.ROUND);
        trailPaint.setStrokeJoin(Paint.Join.ROUND);

        dotPaint.setColor(0xFF38BDF8);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        activeRef = new WeakReference<>(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        closeEmoji();
        handler.removeCallbacksAndMessages(null);
        pressedDigitCol = -1;
        contactActive = false;
        symBtnDown = false;
        symLongFired = false;
        cursorTrackpadActive = false;
        autoCorrectArmed = false;
        clipPreview = null;
        clipFullText = null;
        WeakReference<HudCandidateView> ref = activeRef;
        if (ref != null && ref.get() == this) {
            activeRef = null;
        }
        super.onDetachedFromWindow();
    }

    public void applyUiPrefs(int mode, boolean hideSys) {
        int previousHeight=rowHeight;
        style(getContext());
        if(previousHeight!=rowHeight){cancelContact();requestLayout();}
        invalidate();
        RibbonLayout layout = Prefs.getRibbonLayout(getContext());
        if (this.digitBarMode != mode || this.hideSysImeBar != hideSys || ribbon != layout) {
            cancelContact();
            ribbon = layout;
            this.digitBarMode = mode;
            this.hideSysImeBar = hideSys;
            requestLayout();
            invalidate();
        }
    }

    public void setScriptState(boolean visible, int scriptMode) {
        if (this.cjkSwitchVisible != visible || this.inputScriptMode != scriptMode) {
            this.cjkSwitchVisible = visible;
            this.inputScriptMode = scriptMode;
            invalidate();
        }
    }

    public void setDigitBarMode(int mode) {
        applyUiPrefs(mode, Prefs.getHideSysImeBar(getContext()));
    }

    public void setPreviewDigitCol(int col) {
        if (this.previewDigitCol != col) {
            this.previewDigitCol = col;
            invalidate();
        }
    }

    public void setFnHoldActive(boolean active) {
        if (this.fnHoldActive != active) {
            this.fnHoldActive = active;
            invalidate();
        }
    }

    public void setCursorTrackpadActive(boolean active) {
        if (this.cursorTrackpadActive != active) {
            this.cursorTrackpadActive = active;
            if (active) {
                this.gliding = false;
                this.trailCount = 0;
            }
            invalidate();
        }
    }

    public void setAutoCorrectArmed(boolean armed) {
        if (this.autoCorrectArmed != armed) {
            this.autoCorrectArmed = armed;
            invalidate();
        }
    }

    public void setClipboardChip(String preview, String fullText) {
        this.clipPreview = preview;
        this.clipFullText = fullText;
        invalidate();
    }

    public void clearClipboardChip() {
        this.clipPreview = null;
        this.clipFullText = null;
        invalidate();
    }

    public boolean hasClipboardChip() {
        return clipPreview != null && clipFullText != null && !gliding;
    }

    public String getClipboardFullText() { return clipFullText; }

    public void showAccentCompass(char[] fourDirs, int activeDir) {
        if (fourDirs != null && fourDirs.length == 4) {
            System.arraycopy(fourDirs, 0, accentCompassChars, 0, 4);
            accentCompassDir = activeDir;
            accentCompassActive = true;
            invalidate();
        }
    }

    public void hideAccentCompass() {
        if (accentCompassActive) {
            accentCompassActive = false;
            accentCompassDir = -1;
            invalidate();
        }
    }

    private String[] physicalWords;
    private final Runnable unpin=()->pinPhysicalWords(null);
    void pinPhysicalWords(String[] words) {
        removeCallbacks(unpin);
        physicalWords=words;
        if(words!=null)postDelayed(unpin,400);
        invalidate();
    }

    public void setCandidates(List<String> list) {
        alternateColumn=-1;
        alternateWord=null;
        if(list instanceof NextRanker.Picks) {
            NextRanker.Picks picks=(NextRanker.Picks)list;
            alternateColumn=picks.slot;
            alternateWord=applyCase(picks.alternate);
        }
        if (list == null || list.isEmpty()) {
            pressedWords=null;
            candidates = new String[]{"", "", ""};
        } else if (list.size() == 1) {
            candidates = new String[]{"", applyCase(list.get(0)), ""};
        } else if (list.size() == 2) {
            candidates = new String[]{applyCase(list.get(1)), applyCase(list.get(0)), ""};
        } else {
            candidates = new String[]{
                applyCase(list.get(0)),
                applyCase(list.get(1)),
                applyCase(list.get(2))
            };
        }
        invalidate();
    }

    private boolean postSwipe;
    public void setPostSwipe(boolean enabled) {
        if(postSwipe!=enabled){postSwipe=enabled;invalidate();}
    }
    public void setGlideCandidates(List<String> top3) {
        if (top3 == null || top3.isEmpty()) return;
        alternateColumn=-1;
        alternateWord=null;
        String c1 = top3.get(0);
        String c0 = top3.size() >= 2 ? top3.get(1) : "";
        String c2 = top3.size() >= 3 ? top3.get(2) : "";
        pinPhysicalWords(null);
        candidates = new String[]{applyCase(c0), applyCase(c1), applyCase(c2)};
        invalidate();
    }

    public String getCandidateAt(int col) {
        if (col < 0 || col > 2) return "";
        return candidates[col] != null ? candidates[col] : "";
    }

    private String applyCase(String w) {
        if (w == null || w.isEmpty()) return "";
        if (CjkEngine.containsCjkOrHangul(w)) return w;
        if (shiftState == SHIFT_CAPS) return w.toUpperCase();
        if (shiftState == SHIFT_ONCE) {
            return Character.toUpperCase(w.charAt(0)) + w.substring(1);
        }
        return w;
    }

    public void setShiftState(int state) { this.shiftState = state; invalidate(); }
    public int getShiftState() { return shiftState; }
    public boolean isSymbolsMode() { return symbolsMode; }
    boolean isEmojiSearch() { return emojiMode && emojiPanel != null && emojiPanel.searching(); }
    void emojiSearchKey(int code, char letter, boolean repeat) {
        if (isEmojiSearch()) emojiPanel.input(code,letter,repeat);
    }
    boolean isEmojiMode() { return emojiMode; }

    void setEmojiPolicy(boolean allowed, boolean remember) {
        hint(null);
        if (allowed == emojiAllowed && remember == rememberEmoji) return;
        cancelContact();
        closeEmoji();
        emojiAllowed = allowed;
        rememberEmoji = remember;
        invalidate();
    }

    private void openEmoji() {
        if (!emojiAllowed || symbolsMode || emojiMode) return;
        cancelContact();
        if (emojiPanel == null) emojiPanel = new EmojiPanel(this, listener, dp);
        emojiMode = true;
        emojiPanel.open(rememberEmoji);
        requestLayout();
        invalidate();
    }

    void closeEmoji() {
        if (!emojiMode) return;
        cancelContact();
        emojiMode = false;
        emojiPanel.close();
        requestLayout();
        invalidate();
    }

    private float emojiWidth() { return emojiAllowed ? 48f * dp : 0f; }
    int getSymbolPage() { return symbolPage; }

    void setSymbolPage(int page) {
        cancelContact();
        symbolPage = page;
        invalidate();
    }

    public void setSymbolsMode(boolean enabled) {
        closeEmoji();
        if (this.symbolsMode != enabled) {
            cancelContact();
            this.symbolsMode = enabled;
            symbolPage = SymbolPalette.MAIN;
            if (enabled) symbolKeys = PassportLayout.buildKeys(Prefs.getLayout(getContext()));
            requestLayout();
            invalidate();
        }
    }

    public void showToastPill(String msg, long durationMs) {
        this.statusToast = msg;
        this.statusToastUntilMs = System.currentTimeMillis() + durationMs;
        invalidate();
        postDelayed(this::invalidate, durationMs + 30);
    }

    public void beginTrail(float nx, float ny) {
        gliding = true;
        trailCount = 1;
        trailNx[0] = nx;
        trailNy[0] = ny;
        invalidate();
    }

    public void addTrailPoint(float nx, float ny) {
        gliding = true;
        if (trailCount < trailNx.length) {
            trailNx[trailCount] = nx;
            trailNy[trailCount] = ny;
            trailCount++;
        } else {
            System.arraycopy(trailNx, 1, trailNx, 0, trailNx.length - 1);
            System.arraycopy(trailNy, 1, trailNy, 0, trailNy.length - 1);
            trailNx[trailNx.length - 1] = nx;
            trailNy[trailNy.length - 1] = ny;
        }
        invalidate();
    }

    public void clearTrail() {
        gliding = false;
        trailCount = 0;
        invalidate();
    }

    private int digitStripHeightPx() {
        if (symbolsMode || emojiMode) return 0;
        if (digitBarMode == Prefs.DIGIT_BAR_TACTILE) {
            return Math.round((bottomSystemDockPx() == 0 ? EDGE_DIGIT_HEIGHT_DP : 30f) * dp);
        }
        if (digitBarMode == Prefs.DIGIT_BAR_MICRO) return Math.round(15f * dp);
        return 0;
    }

    boolean setImeNavFrameHidden(boolean hidden) {
        if (imeNavFrameHidden == hidden) return false;
        int oldDock = bottomSystemDockPx();
        imeNavFrameHidden = hidden;
        return updateDock(oldDock);
    }

    private boolean updateDock(int oldDock) {
        if (oldDock == bottomSystemDockPx()) return false;
        cancelContact();
        requestLayout();
        invalidate();
        return true;
    }

    private int bottomSystemDockPx() {
        // On P26 the IME still receives a 48 dp inset after its own button
        // frame is hidden. Respect system-owned navigation and cutouts.
        if (hideSysImeBar) return imeNavFrameHidden ? bottomCutoutPx : bottomTapInsetPx;
        return Math.max(bottomTapInsetPx, Math.max(bottomNavInsetPx, Math.round(34f * dp)));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int predH = Math.round((emojiMode ? EmojiPanel.HEIGHT : symbolsMode ? TAB_HEIGHT + 3f * KEY_HEIGHT : rowHeight) * dp);
        setMeasuredDimension(w, predH + digitStripHeightPx() + bottomSystemDockPx());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int fullH = getHeight();
        int dockPx = bottomSystemDockPx();
        int contentH = Math.max(1, fullH - dockPx);
        canvas.drawRect(0, 0, w, fullH, bgPaint);
        canvas.drawLine(0, 0, w, 0, borderPaint);

        if (emojiMode) {
            emojiPanel.draw(canvas, w, contentH);
            return;
        }

        if (accentCompassActive) {
            drawAccentCompass(canvas, w, contentH);
            return;
        }

        if (cursorTrackpadActive) {
            int dStripH = symbolsMode ? 0 : digitStripHeightPx();
            int predH = Math.max(1, contentH - dStripH);
            drawCursorTrackpadOverlay(canvas, w, predH);
            if (dStripH > 0) {
                drawAlignedDigitStrip(canvas, w, predH, contentH, digitBarMode == Prefs.DIGIT_BAR_TACTILE);
            }
            return;
        }

        // Dynamic full-bar overlay when Pull-Down Digit or Hold-Enter Fn is active in Hidden mode!
        if (!symbolsMode && digitBarMode == Prefs.DIGIT_BAR_HIDDEN && (previewDigitCol >= 0 || fnHoldActive)) {
            drawLiveDigitOverlay(canvas, w, contentH);
            return;
        }

        if (symbolsMode) {
            drawSymbolsBar(canvas, w, contentH);
            return;
        }

        int dStripH = digitStripHeightPx();
        int predH = contentH - dStripH;

        if ((fnHoldActive || previewDigitCol >= 0) && digitBarMode != Prefs.DIGIT_BAR_TACTILE) {
            drawLiveDigitOverlay(canvas, w, predH);
        } else {
            drawPredictionBar(canvas, w, predH);
        }

        if (dStripH > 0) {
            drawAlignedDigitStrip(canvas, w, predH, contentH, digitBarMode == Prefs.DIGIT_BAR_TACTILE);
        }

        if (gliding && trailCount >= 1) {
            float padX = 56f * dp;
            float usableW = Math.max(10f, w - 2f * padX);
            trailPath.reset();
            for (int i = 0; i < trailCount; i++) {
                float px = padX + trailNx[i] * usableW;
                float py = (4f * dp) + trailNy[i] * (predH - 8f * dp);
                if (i == 0) trailPath.moveTo(px, py);
                else trailPath.lineTo(px, py);
            }
            if (trailCount >= 2) canvas.drawPath(trailPath, trailPaint);
            float lx = padX + trailNx[trailCount - 1] * usableW;
            float ly = (4f * dp) + trailNy[trailCount - 1] * (predH - 8f * dp);
            canvas.drawCircle(lx, ly, 4.2f * dp, dotPaint);
        }
    }

    /** The compact guide and the physical shortcuts always represent digits. */
    private void drawAlignedDigitStrip(Canvas canvas, int w, float y0, float y1, boolean tactileButtons) {
        float colW = w / 10f;
        float pad = tactileButtons ? 2.2f * dp : 1f * dp;
        boolean atEdge = tactileButtons && bottomSystemDockPx() == 0;

        for (int i = 0; i < 10; i++) {
            boolean highlighted = (i == previewDigitCol) || (i == pressedDigitCol) || fnHoldActive;
            tmpRect.set(i * colW + pad, y0 + 1f * dp, (i + 1) * colW - pad,
                    y1 - DIGIT_BOTTOM_PAD_DP * dp);

            if (tactileButtons || highlighted) {
                pillPaint.setColor((i == previewDigitCol || i == pressedDigitCol)
                        ? 0xFF0284C7 : (fnHoldActive ? 0xFF0F3452 : theme==1?0xFF103733:theme==2?0xFF283343:0xFF161E2B));
                canvas.drawRoundRect(tmpRect, 5.5f * dp, 5.5f * dp, pillPaint);
            }

            if (tactileButtons) {
                textPaint.setColor(highlighted ? 0xFFFFFFFF : 0xFFE2E8F0);
                textPaint.setTextSize(((atEdge ? 17f : 14f) + (i == previewDigitCol ? 2f : 0f)) * dp);
                float cx = tmpRect.centerX();
                canvas.drawText(ribbon.tap, i, i + 1, atEdge ? cx : cx - 2f * dp,
                        atEdge ? y0 + 21f * dp : tmpRect.centerY() + 5f * dp, textPaint);

                boolean digitHint = ribbon == RibbonLayout.SYMBOLS && (fnHoldActive || i == previewDigitCol);
                subTextPaint.setColor(digitHint ? 0xFFFFFFFF : atEdge ? 0xFFA8BBD1 : 0xFF64748B);
                subTextPaint.setTextSize((atEdge ? 12f : 8.5f) * dp);
                canvas.drawText(ribbon.hold, i, i + 1, atEdge ? cx : tmpRect.right - 5.5f * dp,
                        atEdge ? y1 - 11f * dp : tmpRect.top + 9.5f * dp, subTextPaint);
                subTextPaint.setColor(0xFF64748B);
                subTextPaint.setTextSize(9.5f * dp);
            } else {
                // Sleek 15 dp Micro-Frise aligned above Q..P
                textPaint.setColor(highlighted ? 0xFFFFFFFF : 0xFF94A3B8);
                textPaint.setTextSize((i == previewDigitCol ? 12.5f : 10.5f) * dp);
                canvas.drawText(DIGITS_10[i], tmpRect.centerX(), y1 - 3.2f * dp, textPaint);
            }
        }
    }

    /** Full-height 1..0 banner shown dynamically during Pull-Down or Hold-Enter in Hidden/Micro mode. */
    private void drawLiveDigitOverlay(Canvas canvas, int w, int h) {
        float colW = w / 10f;
        float pad = 2.5f * dp;
        for (int i = 0; i < 10; i++) {
            boolean sel = (i == previewDigitCol);
            pillPaint.setColor(sel ? 0xFF0284C7 : 0xFF17253A);
            tmpRect.set(i * colW + pad, 4f * dp, (i + 1) * colW - pad, h - 4f * dp);
            canvas.drawRoundRect(tmpRect, 7f * dp, 7f * dp, pillPaint);
            textPaint.setColor(sel ? 0xFFFFFFFF : 0xFF93C5FD);
            textPaint.setTextSize((sel ? 19f : 15.5f) * dp);
            canvas.drawText(DIGITS_10[i], tmpRect.centerX(), h * 0.62f, textPaint);
        }
    }

    /** Sleek cyan-emerald HUD banner displayed while Hold-SPACE 2D Cursor Trackpad is active. */
    private void drawCursorTrackpadOverlay(Canvas canvas, int w, int h) {
        float padX = 6f * dp;
        float padY = 3.5f * dp;
        tmpRect.set(padX, padY, w - padX, h - padY);
        pillPaint.setColor(0xFF083344);
        canvas.drawRoundRect(tmpRect, 9f * dp, 9f * dp, pillPaint);

        int oldBorderColor = borderPaint.getColor();
        Paint.Style oldStyle = borderPaint.getStyle();
        borderPaint.setColor(0xFF06B6D4);
        borderPaint.setStyle(Paint.Style.STROKE);
        canvas.drawRoundRect(tmpRect, 9f * dp, 9f * dp, borderPaint);
        borderPaint.setColor(oldBorderColor);
        borderPaint.setStyle(oldStyle);

        textPaint.setColor(0xFF67E8F9);
        textPaint.setTextSize(13.5f * dp);
        String label = "◄  ▲   " + getContext().getString(R.string.hud_cursor_trackpad) + "   ▼  ►";
        canvas.drawText(label, tmpRect.centerX(), tmpRect.centerY() + 4.8f * dp, textPaint);
    }

    private void drawAccentCompass(Canvas canvas, int w, int h) {
        String[] arrows = {"← ", "↑ ", "→ ", "↓ "};
        float pad = 4f * dp;
        float slotW = (w - 2f * pad) / 4f;
        for (int i = 0; i < 4; i++) {
            boolean sel = (i == accentCompassDir);
            pillPaint.setColor(sel ? 0xFF0284C7 : 0xFF182232);
            tmpRect.set(pad + i * slotW + 2f * dp, pad, pad + (i + 1) * slotW - 2f * dp, h - pad);
            canvas.drawRoundRect(tmpRect, 8f * dp, 8f * dp, pillPaint);
            textPaint.setColor(sel ? 0xFFFFFFFF : 0xFFCBD5E1);
            textPaint.setTextSize((sel ? 17f : 15f) * dp);
            canvas.drawText(arrows[i] + accentCompassChars[i], tmpRect.centerX(), h * 0.61f, textPaint);
        }
    }

    private void drawPredictionBar(Canvas canvas, int w, int h) {
        float sideW = 50f * dp;
        float scriptW = cjkSwitchVisible ? (44f * dp) : 0f;
        float pad = 3.5f * dp;

        tmpRect.set(pad, pad, sideW, h - pad);
        drawShift(canvas);

        if (cjkSwitchVisible) {
            boolean cjkActive = (inputScriptMode != CjkEngine.SCRIPT_LATIN);
            pillPaint.setColor(cjkActive ? 0xFF065F46 : 0xFF1A212D);
            tmpRect.set(w - sideW - emojiWidth() - scriptW, pad, w - sideW - emojiWidth() - 2f * dp, h - pad);
            canvas.drawRoundRect(tmpRect, 8f * dp, 8f * dp, pillPaint);
            textPaint.setTextSize((cjkActive ? 13.5f : 11f) * dp);
            textPaint.setColor(cjkActive ? 0xFF6EE7B7 : 0xFF94A3B8);
            canvas.drawText(CjkEngine.scriptShortBadge(inputScriptMode), tmpRect.centerX(), h * 0.60f, textPaint);
        }

        pillPaint.setColor(0xFF1A212D);
        tmpRect.set(w - sideW, pad, w - pad, h - pad);
        canvas.drawRoundRect(tmpRect, 8f * dp, 8f * dp, pillPaint);
        textPaint.setTextSize(12f * dp);
        textPaint.setColor(0xFF38BDF8);
        canvas.drawText("?!#", tmpRect.centerX(), h * 0.46f, textPaint);
        textPaint.setTextSize(10f * dp);
        textPaint.setColor(0xFFB7CFDF);
        canvas.drawText("{ }", tmpRect.centerX(), h * 0.75f, textPaint);

        if (emojiAllowed) {
            tmpRect.set(w - sideW - emojiWidth(), pad, w - sideW - 2f * dp, h - pad);
            pillPaint.setColor(emojiButtonDown ? 0xFF075985 : 0xFF1A2534);
            canvas.drawRoundRect(tmpRect, 8f * dp, 8f * dp, pillPaint);
            textPaint.setTextSize(22f * dp);
            canvas.drawText(emojiHint==null?"😊":emojiHint, tmpRect.centerX(), tmpRect.centerY() -
                    (textPaint.ascent() + textPaint.descent()) * .5f, textPaint);
        }
        float midStart = sideW + pad;
        float midEnd = w - sideW - scriptW - emojiWidth() - pad;
        float slotW = (midEnd - midStart) / 3f;

        if (statusToast != null && System.currentTimeMillis() < statusToastUntilMs) {
            pillPaint.setColor(0xFF172554);
            tmpRect.set(midStart + 8f * dp, pad, midEnd - 8f * dp, h - pad);
            canvas.drawRoundRect(tmpRect, 8f * dp, 8f * dp, pillPaint);
            textPaint.setColor(0xFF7DD3FC);
            textPaint.setTextSize(13f * dp);
            canvas.drawText(statusToast, tmpRect.centerX(), h * 0.60f, textPaint);
            return;
        }

        for (int i = 0; i < 3; i++) {
            float sx0 = midStart + i * slotW + 2f * dp;
            float sx1 = midStart + (i + 1) * slotW - 2f * dp;
            tmpRect.set(sx0, pad, sx1, h - pad);
            float available = Math.max(1f, tmpRect.width() - 8f * dp);

            if (i == 0 && hasClipboardChip()) {
                pillPaint.setColor(0xFF064E3B);
                canvas.drawRoundRect(tmpRect, 8f * dp, 8f * dp, pillPaint);
                textPaint.setColor(0xFF6EE7B7);
                textPaint.setTextSize(12.8f * dp);
                drawFitted(canvas, "📋 " + ellipsize(clipPreview, 10), h * 0.60f, available, textPaint);
                canvas.drawText(getContext().getString(R.string.hud_paste_hint), tmpRect.centerX(), 10.5f * dp, subTextPaint);
                continue;
            }

            if (i == 1) {
                pillPaint.setColor(gliding ? 0xFF0C4A6E : (autoCorrectArmed ? 0xFF1E3A5F : centerColor));
                canvas.drawRoundRect(tmpRect, 8f * dp, 8f * dp, pillPaint);
                if (autoCorrectArmed && !gliding) {
                    int oldColor = borderPaint.getColor();
                    Paint.Style oldStyle = borderPaint.getStyle();
                    borderPaint.setColor(0xFF38BDF8);
                    borderPaint.setStyle(Paint.Style.STROKE);
                    canvas.drawRoundRect(tmpRect, 8f * dp, 8f * dp, borderPaint);
                    borderPaint.setColor(oldColor);
                    borderPaint.setStyle(oldStyle);
                }
                textPaint.setColor(0xFFFFFFFF);
                textPaint.setTextSize(fontSize * dp);
            } else {
                textPaint.setColor(theme==2?0xFFFFFFFF:0xFFCBD5E1);
                textPaint.setTextSize((fontSize-1.2f) * dp);
            }
            String word = pressedWords!=null?pressedWords[i]:physicalWords!=null?physicalWords[i]:getCandidateAt(i);
            int slot=pressedWords==null?alternateColumn:pressedAlternate;
            String alt=pressedWords==null?alternateWord:pressedWord;
            if (!word.isEmpty()) {
                drawFitted(canvas, ellipsize(word, 13), h * 0.60f, available, textPaint);
                drawFitted(canvas, i==1 && postSwipe ? "↑   ⏱ ↶" : i==slot ? "↑   ⏱ "+ellipsize(alt,10) : "↑",
                        10.5f * dp, available, subTextPaint);
            }
        }
    }

    private void drawFitted(Canvas canvas, String label, float baseline, float width, Paint p) {
        float size = p.getTextSize();
        float measured = p.measureText(label);
        if (measured > width) p.setTextSize(size * width / measured);
        canvas.drawText(label, tmpRect.centerX(), baseline, p);
        if (measured > width) p.setTextSize(size);
    }

    private void drawShift(Canvas canvas) {
        boolean locked = shiftState == SHIFT_CAPS;
        boolean lower = shiftState == SHIFT_OFF;
        pillPaint.setColor(locked ? 0xFF0369A1 : lower ? 0xFF1A2534 : 0xFF19456C);
        canvas.drawRoundRect(tmpRect, 7f * dp, 7f * dp, pillPaint);
        textPaint.setColor(lower ? 0xFFCAD7E8 : 0xFFFFFFFF);
        textPaint.setTextSize(Math.min(14f * dp, tmpRect.width() * .40f));
        canvas.drawText(locked ? "⇪ A" : lower ? "⇧ a" : "⇧ A",
                tmpRect.centerX(), tmpRect.centerY() + 4.5f * dp, textPaint);
    }

    private void drawSymbolsBar(Canvas canvas, int w, int h) {
        float bar = TAB_HEIGHT * dp, rowH = (h - bar) / 3f;
        float pad = 1.8f * dp, kw = w / 10f, tw = (float) w / SymbolPalette.TABS.length;
        for (int i = 0; i < SymbolPalette.TABS.length; i++) {
            boolean active = i == symbolPage;
            tmpRect.set(i * tw + pad, pad, (i + 1) * tw - pad, bar - pad);
            pillPaint.setColor(active ? 0xFF0369A1 : 0xFF142133);
            canvas.drawRoundRect(tmpRect, 6f * dp, 6f * dp, pillPaint);
            textPaint.setColor(active ? 0xFFFFFFFF : 0xFFBAD8F4);
            textPaint.setTextSize(Math.min(12f * dp, tw * .27f));
            canvas.drawText(SymbolPalette.TABS[i], tmpRect.centerX(), bar * .62f, textPaint);
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 10; col++) {
                int pos = SymbolPalette.cell(row, col);
                boolean space = pos == SymbolPalette.SPACE;
                float y = bar + row * rowH;
                tmpRect.set(col * kw + pad, y + pad, (col + (space ? 2 : 1)) * kw - pad, y + rowH - pad);
                if (space) col++;
                if (pos == SymbolPalette.SHIFT) {
                    drawShift(canvas);
                    continue;
                }
                boolean abc = pos == SymbolPalette.ABC;
                char glyph = SymbolPalette.symbol(symbolPage, pos, shiftState != SHIFT_OFF);
                boolean brace = glyph == '{' || glyph == '}';
                pillPaint.setColor(pressedSymbol == pos ? 0xFF0369A1 : abc ? 0xFF114363
                        : brace ? 0xFF183D46 : 0xFF1B2533);
                canvas.drawRoundRect(tmpRect, 6f * dp, 6f * dp, pillPaint);
                if (!abc && !space) {
                    subTextPaint.setTextSize(9f * dp);
                    subTextPaint.setColor(0xFFA8BBD1);
                    canvas.drawText(symbolKeys[pos].label, tmpRect.left + 6.5f * dp,
                            tmpRect.top + 10f * dp, subTextPaint);
                }
                textPaint.setTextSize(Math.min((abc ? 12 : 18) * dp, kw * (abc ? .32f : .52f)));
                textPaint.setColor(brace ? 0xFF83F3DB : 0xFFF8FAFC);
                String label = abc ? "ABC" : space ? "␣" : String.valueOf(glyph);
                canvas.drawText(label, tmpRect.centerX(), tmpRect.centerY() + (abc ? 4 : 8) * dp, textPaint);
            }
        }
    }

    private int symbolAt(float x, float y, int width, int height) {
        float bar = TAB_HEIGHT * dp;
        if (y < bar) return TAB_BASE + Math.min(SymbolPalette.TABS.length - 1,
                (int) (x * SymbolPalette.TABS.length / width));
        return SymbolPalette.cell((int) ((y - bar) * 3 / (height - bar)), (int) (x * 10 / width));
    }

    private String ellipsize(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private void cancelContact() {
        handler.removeCallbacks(symLongPressRunnable);
        if (emojiMode) emojiPanel.cancel();
        boolean redraw = pressedDigitCol >= 0 || pressedWords != null || pressedSymbol >= 0 || emojiButtonDown;
        emojiButtonDown = false;
        pressedSymbol = -1;
        pressedWords = null;
        pressedWord = null;
        pressedDigitCol = -1;
        symBtnDown = false;
        symLongFired = false;
        contactActive = false;
        if (redraw) invalidate();
    }

    void resetContact() {
        closeEmoji();
        cancelContact();
        blockDigitsUntil = 0;
    }

    // A thumb can land on the display before or after a mechanical key.
    // Cancel a live contact even after the long-press threshold. The short
    // post-key guard affects the digit ribbon only, never candidate taps.
    void onPhysicalKey(boolean space) {
        if (contactActive) cancelContact();
        long guard = space ? SPACE_GUARD_MS : LETTER_GUARD_MS;
        blockDigitsUntil = Math.max(blockDigitsUntil, android.os.SystemClock.uptimeMillis() + guard);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // An unclaimed keyboard sensor may reach the ribbon as either
        // touchscreen or touchpad input, depending on the ROM's IDC.
        if (P26Hardware.isKeyboardPad(event.getDevice())) {
            cancelContact();
            return true;
        }
        float x = event.getX(), y = event.getY();
        int w = Math.max(1, getWidth());
        int contentH = Math.max(1, getHeight() - bottomSystemDockPx());
        int dStripH = digitStripHeightPx();
        int predH = contentH - dStripH;
        int action = event.getActionMasked();
        boolean digit = !symbolsMode && dStripH > 0 && y >= predH;
        int column = Math.min(9, Math.max(0, (int) (x * 10f / w)));
        boolean down = action == MotionEvent.ACTION_DOWN;
        if (down) cancelContact();
        if (action == MotionEvent.ACTION_CANCEL || event.getPointerCount() != 1
                || x < 0 || x >= w || y < 0 || y >= contentH
                || (digit && y >= contentH - DIGIT_BOTTOM_PAD_DP * dp)) {
            cancelContact();
            return true;
        }

        if (emojiMode) {
            if (down) contactActive = true;
            if (contactActive) emojiPanel.touch(event, w);
            if (action == MotionEvent.ACTION_UP) contactActive = false;
            return true;
        }
        float sideW = 50f * dp;
        float scriptW = cjkSwitchVisible ? (44f * dp) : 0f;
        boolean emojiButton = emojiAllowed && !symbolsMode && !digit &&
                x >= w - sideW - emojiWidth() && x < w - sideW;
        if (down) {
            if (digit && event.getDownTime() < blockDigitsUntil) return true;
            contactActive = true;
            downX = x;
            downY = y;
            if (symbolsMode) {
                pressedSymbol = symbolAt(x, y, w, contentH);
                invalidate();
            } else if (digit) {
                pressedDigitCol = column;
                invalidate();
            } else if (!symbolsMode && x >= w - sideW) {
                symBtnDown = true;
                handler.postDelayed(symLongPressRunnable, 380);
            } else if (emojiButton) {
                emojiButtonDown = true;
                invalidate();
            } else if (!symbolsMode) {
                pressedWords = candidates;
                pressedAlternate = alternateColumn;
                pressedWord = alternateWord;
            }
            return true;
        }
        if (!contactActive) return true;

        // A slide across the boundary, a second pointer or a cancelled Android
        // navigation gesture must never turn into a different button on UP.
        if ((symbolsMode && symbolAt(x, y, w, contentH) != pressedSymbol)
                || emojiButton != emojiButtonDown
                || digit != (pressedDigitCol >= 0)
                || (digit && (column != pressedDigitCol || Math.abs(x - downX) > touchSlop
                    || Math.abs(y - downY) > touchSlop))
                || (!digit && (Math.abs(x - downX) > 2 * touchSlop || Math.abs(y - downY) > 2 * touchSlop))) {
            cancelContact();
            return true;
        }
        if (action != MotionEvent.ACTION_UP) return true;
        String[] pinned = pressedWords;
        String heldWord = pressedWord;
        int heldColumn = pressedAlternate;
        boolean toggle = symBtnDown && !symLongFired;
        boolean symbolButton = symBtnDown || symLongFired;
        int picked = pressedSymbol;
        boolean heldShift = event.getEventTime() - event.getDownTime() >= SHIFT_HOLD_MS;
        cancelContact();
        if (emojiButton) {
            if(event.getEventTime()-event.getDownTime()>=android.view.ViewConfiguration.getLongPressTimeout()){
                listener.onOpenTools(emojiHint);
                return true;
            }
            openEmoji();
            return true;
        }
        if (digit) {
            boolean held = digitBarMode == Prefs.DIGIT_BAR_TACTILE
                    && event.getEventTime() - event.getDownTime() >= DIGIT_HOLD_MS;
            listener.onInsertSymbol(digitBarMode == Prefs.DIGIT_BAR_TACTILE
                    ? ribbon.key(column, held) : DIGITS_10[column]);
            return true;
        }
        if (symbolButton) {
            if (toggle && x >= w - sideW) listener.onToggleSymbols();
            return true;
        }
        if (!symbolsMode && x >= w - sideW) return true;

        if (symbolsMode) {
            if (picked >= TAB_BASE) setSymbolPage(picked - TAB_BASE);
            else if (picked == SymbolPalette.ABC) listener.onToggleSymbols();
            else if (picked == SymbolPalette.SHIFT) {
                if (heldShift) listener.onHoldShift(); else listener.onToggleShift();
            } else if (picked == SymbolPalette.SPACE) listener.onInsertSymbol(" ");
            else if (picked >= 0) listener.onInsertSymbol(String.valueOf(
                    SymbolPalette.symbol(symbolPage, picked, shiftState != SHIFT_OFF)));
            return true;
        }

        if (x <= sideW) {
            if (downX <= sideW) {
                if (heldShift) listener.onHoldShift(); else listener.onToggleShift();
            }
        } else if (cjkSwitchVisible && x >= w - sideW - emojiWidth() - scriptW) {
            listener.onCycleInputScript();
        } else {
            float midW = Math.max(1f, w - 2f * sideW - emojiWidth() - scriptW);
            int col = Math.min(2, Math.max(0, (int) (((x - sideW) / midW) * 3f)));
            if (col == 0 && hasClipboardChip()) {
                listener.onPasteClipboard(clipFullText);
                return true;
            }
            boolean held=event.getEventTime()-event.getDownTime()>=android.view.ViewConfiguration.getLongPressTimeout();
            if(pinned==null)return true;
            if(held && col==1 && postSwipe && listener.onSwipeAlternatives())return true;
            String word=held && col==heldColumn ? heldWord : pinned[col];
            if (!word.isEmpty()) listener.onPickPrediction(col, word);
        }
        return true;
    }
}
