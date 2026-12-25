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
 *   0 = DIGIT_BAR_TACTILE : 10 touchable 1..0 buttons aligned above Q..P (short tap = 1..0, long-press = @#€%&-+()/)
 *   1 = DIGIT_BAR_MICRO   : Sleek 14 dp 1..0 visual guide aligned above Q..P (also tappable)
 *   2 = DIGIT_BAR_HIDDEN  : Pure 48 dp bar at rest; 1..0 pops up dynamically on Pull-Down or Hold-Enter!
 */
public final class HudCandidateView extends View {
    public interface ActionListener {
        void onPickPrediction(int column, String word);
        void onPasteClipboard(String fullClip);
        void onToggleShift();
        void onToggleSymbols();
        void onShowImePicker();
        void onInsertSymbol(String sym);
        default void onCycleInputScript() {}
    }

    public static final int SHIFT_OFF = 0;
    public static final int SHIFT_ONCE = 1;
    public static final int SHIFT_CAPS = 2;

    private static final String[] DIGITS_10 = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
    private static final String[] DIGIT_LONG_SYMS = {"@", "#", "€", "%", "&", "-", "+", "(", ")", "/"};

    private static final String[] SYM_ROW_1 = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "@", "€"};
    private static final String[] SYM_ROW_2_PUNCT = {".", ",", "?", "!", "'", "\"", "-", "_", "/", ":", "éàç", "ABC"};
    private static final String[] SYM_ROW_2_ACCENT = {"é", "è", "ê", "à", "â", "ç", "ù", "ô", "î", "œ", "?!#", "ABC"};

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
    private boolean accentsPage = false;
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
    private boolean digitLongFired = false;
    private final Runnable digitLongPressRunnable;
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

    public HudCandidateView(Context context, ActionListener listener) {
        super(context);
        this.listener = listener;
        this.digitLongPressRunnable = () -> {
            if (pressedDigitCol >= 0 && pressedDigitCol < 10 && !digitLongFired) {
                digitLongFired = true;
                this.listener.onInsertSymbol(DIGIT_LONG_SYMS[pressedDigitCol]);
                pressedDigitCol = -1;
                invalidate();
            }
        };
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
        this.hideSysImeBar = Prefs.getHideSysImeBar(context);
        activeRef = new WeakReference<>(this);

        setOnApplyWindowInsetsListener((v, insets) -> {
            int navBottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
            if (navBottom != bottomNavInsetPx) {
                bottomNavInsetPx = navBottom;
                requestLayout();
                invalidate();
            }
            return insets;
        });

        bgPaint.setColor(0xFF0E1117);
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
        handler.removeCallbacksAndMessages(null);
        pressedDigitCol = -1;
        digitLongFired = false;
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
        if (this.digitBarMode != mode || this.hideSysImeBar != hideSys) {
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

    public void setSymbolsMode(boolean enabled) {
        if (this.symbolsMode != enabled) {
            this.symbolsMode = enabled;
            if (!enabled) accentsPage = false;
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
        if (symbolsMode) return 0;
        if (digitBarMode == Prefs.DIGIT_BAR_TACTILE) return Math.round(30f * dp);
        if (digitBarMode == Prefs.DIGIT_BAR_MICRO) return Math.round(15f * dp);
        return 0;
    }

    private int bottomSystemDockPx() {
        if (hideSysImeBar) return 0;
        return Math.max(bottomNavInsetPx, Math.round(34f * dp));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int predH = Math.round((symbolsMode ? 96f : 48f) * dp);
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

    /** Draws the 10 digits 1..0 aligned 1:1 with the 10 physical columns Q W E R T Z U I O P right below! */
    private void drawAlignedDigitStrip(Canvas canvas, int w, float y0, float y1, boolean tactileButtons) {
        float colW = w / 10f;
        float pad = tactileButtons ? 2.2f * dp : 1f * dp;

        for (int i = 0; i < 10; i++) {
            boolean highlighted = (i == previewDigitCol) || (i == pressedDigitCol) || fnHoldActive;
            tmpRect.set(i * colW + pad, y0 + 1f * dp, (i + 1) * colW - pad, y1 - 2f * dp);

            if (tactileButtons || highlighted) {
                pillPaint.setColor((i == previewDigitCol || i == pressedDigitCol)
                        ? 0xFF0284C7 : (fnHoldActive ? 0xFF0F3452 : 0xFF161E2B));
                canvas.drawRoundRect(tmpRect, 5.5f * dp, 5.5f * dp, pillPaint);
            }

            if (tactileButtons) {
                textPaint.setColor(highlighted ? 0xFFFFFFFF : 0xFFE2E8F0);
                textPaint.setTextSize((i == previewDigitCol ? 16f : 14f) * dp);
                canvas.drawText(DIGITS_10[i], tmpRect.centerX() - 2f * dp, tmpRect.centerY() + 5f * dp, textPaint);

                subTextPaint.setColor(0xFF64748B);
                subTextPaint.setTextSize(8.5f * dp);
                canvas.drawText(DIGIT_LONG_SYMS[i], tmpRect.right - 5.5f * dp, tmpRect.top + 9.5f * dp, subTextPaint);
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

        pillPaint.setColor(shiftState == SHIFT_CAPS ? 0xFF0284C7 : (shiftState == SHIFT_ONCE ? 0xFF1E3A5F : 0xFF1A212D));
        tmpRect.set(pad, pad, sideW, h - pad);
        canvas.drawRoundRect(tmpRect, 8f * dp, 8f * dp, pillPaint);
        textPaint.setTextSize(15f * dp);
        textPaint.setColor(shiftState == SHIFT_OFF ? 0xFF94A3B8 : 0xFFFFFFFF);
        canvas.drawText(shiftState == SHIFT_CAPS ? "⇪" : "⇧", tmpRect.centerX(), h * 0.61f, textPaint);

        if (cjkSwitchVisible) {
            boolean cjkActive = (inputScriptMode != CjkEngine.SCRIPT_LATIN);
            pillPaint.setColor(cjkActive ? 0xFF065F46 : 0xFF1A212D);
            tmpRect.set(w - sideW - scriptW, pad, w - sideW - 2f * dp, h - pad);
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
        canvas.drawText("?!#", tmpRect.centerX(), h * 0.60f, textPaint);

        float midStart = sideW + pad;
        float midEnd = w - sideW - scriptW - pad;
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

            if (i == 0 && hasClipboardChip()) {
                pillPaint.setColor(0xFF064E3B);
                canvas.drawRoundRect(tmpRect, 8f * dp, 8f * dp, pillPaint);
                textPaint.setColor(0xFF6EE7B7);
                textPaint.setTextSize(12.8f * dp);
                canvas.drawText("📋 " + ellipsize(clipPreview, 10), tmpRect.centerX(), h * 0.60f, textPaint);
                canvas.drawText(getContext().getString(R.string.hud_paste_hint), tmpRect.centerX(), 10.5f * dp, subTextPaint);
                continue;
            }

            if (i == 1) {
                pillPaint.setColor(gliding ? 0xFF0C4A6E : (autoCorrectArmed ? 0xFF1E3A5F : 0xFF182232));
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
                textPaint.setTextSize(15f * dp);
            } else {
                textPaint.setColor(0xFFCBD5E1);
                textPaint.setTextSize(13.8f * dp);
            }
            String word = pressedWords!=null?pressedWords[i]:physicalWords!=null?physicalWords[i]:getCandidateAt(i);
            int slot=pressedWords==null?alternateColumn:pressedAlternate;
            String alt=pressedWords==null?alternateWord:pressedWord;
            if (!word.isEmpty()) {
                canvas.drawText(ellipsize(word, 13), tmpRect.centerX(), h * 0.60f, textPaint);
                canvas.drawText(i==slot ? "↑   ⏱ "+ellipsize(alt,10) : "↑",
                        tmpRect.centerX(), 10.5f * dp, subTextPaint);
            }
        }
    }

    private void drawSymbolsBar(Canvas canvas, int w, int h) {
        float rowH = h / 2f;
        float pad = 2.5f * dp;
        String[] row2 = accentsPage ? SYM_ROW_2_ACCENT : SYM_ROW_2_PUNCT;
        drawKeyRow(canvas, SYM_ROW_1, 0, rowH, w, pad);
        drawKeyRow(canvas, row2, rowH, h, w, pad);
    }

    private void drawKeyRow(Canvas canvas, String[] keys, float y0, float y1, int totalW, float pad) {
        float kw = (float) totalW / keys.length;
        for (int i = 0; i < keys.length; i++) {
            String label = keys[i];
            boolean special = label.length() > 1;
            pillPaint.setColor(special ? 0xFF0F3452 : 0xFF1A2230);
            tmpRect.set(i * kw + pad, y0 + pad, (i + 1) * kw - pad, y1 - pad);
            canvas.drawRoundRect(tmpRect, 6f * dp, 6f * dp, pillPaint);
            textPaint.setColor(special ? 0xFF38BDF8 : 0xFFF8FAFC);
            textPaint.setTextSize((special ? 11.5f : 15.5f) * dp);
            canvas.drawText(label, tmpRect.centerX(), tmpRect.centerY() + 5.2f * dp, textPaint);
        }
    }

    private String ellipsize(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        int w = Math.max(1, getWidth());
        int contentH = Math.max(1, getHeight() - bottomSystemDockPx());
        int dStripH = digitStripHeightPx();
        int predH = contentH - dStripH;

        int action = event.getActionMasked();
        // Pin the displayed words while a finger is down. Resolve the same
        // alternate even if a background dictionary finishes in the meantime.
        String[] pinned=pressedWords;
        if(action==MotionEvent.ACTION_DOWN) {
            pressedWords=!symbolsMode && y<predH ? candidates : null;
            pressedAlternate=alternateColumn;
            pressedWord=alternateWord;
        } else if(action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_UP) {
            pressedWords=null;
            invalidate();
        }

        // Handle touch on the bottom aligned 1..0 strip (short tap = digit, long press = symbol!)
        if (!symbolsMode && dStripH > 0 && y >= predH && y <= contentH) {
            int col = Math.min(9, Math.max(0, (int) ((x / w) * 10f)));
            if (action == MotionEvent.ACTION_DOWN) {
                pressedDigitCol = col;
                digitLongFired = false;
                handler.removeCallbacks(digitLongPressRunnable);
                if (digitBarMode == Prefs.DIGIT_BAR_TACTILE) {
                    handler.postDelayed(digitLongPressRunnable, 280);
                }
                invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (col != pressedDigitCol) {
                    handler.removeCallbacks(digitLongPressRunnable);
                    pressedDigitCol = col;
                    invalidate();
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                handler.removeCallbacks(digitLongPressRunnable);
                if (action == MotionEvent.ACTION_UP && !digitLongFired && pressedDigitCol >= 0) {
                    listener.onInsertSymbol(DIGITS_10[pressedDigitCol]);
                }
                pressedDigitCol = -1;
                digitLongFired = false;
                invalidate();
                return true;
            }
        }

        float sideW = 50f * dp;
        float scriptW = cjkSwitchVisible ? (44f * dp) : 0f;
        if (!symbolsMode && x >= w - sideW && y >= 0 && y < predH) {
            if (action == MotionEvent.ACTION_DOWN) {
                symBtnDown = true;
                symLongFired = false;
                handler.removeCallbacks(symLongPressRunnable);
                handler.postDelayed(symLongPressRunnable, 380);
                return true;
            } else if (action == MotionEvent.ACTION_UP) {
                handler.removeCallbacks(symLongPressRunnable);
                boolean alreadyFired = symLongFired;
                symBtnDown = false;
                symLongFired = false;
                if (!alreadyFired) listener.onToggleSymbols();
                return true;
            }
        } else if (action == MotionEvent.ACTION_MOVE && symBtnDown && (x < w - sideW || y >= predH)) {
            handler.removeCallbacks(symLongPressRunnable);
            symBtnDown = false;
        }

        if (action == MotionEvent.ACTION_CANCEL) {
            handler.removeCallbacks(digitLongPressRunnable);
            handler.removeCallbacks(symLongPressRunnable);
            pressedDigitCol = -1;
            symBtnDown = false;
            symLongFired = false;
            invalidate();
            return true;
        }
        if (action != MotionEvent.ACTION_UP) return true;
        handler.removeCallbacks(digitLongPressRunnable);
        handler.removeCallbacks(symLongPressRunnable);
        pressedDigitCol = -1;
        symBtnDown = false;
        if (y > contentH) return true;

        if (symbolsMode) {
            int row = (y < contentH * 0.5f) ? 0 : 1;
            String[] arr = (row == 0) ? SYM_ROW_1 : (accentsPage ? SYM_ROW_2_ACCENT : SYM_ROW_2_PUNCT);
            int idx = Math.min(arr.length - 1, Math.max(0, (int) ((x / w) * arr.length)));
            String picked = arr[idx];
            if ("ABC".equals(picked)) listener.onToggleSymbols();
            else if ("éàç".equals(picked) || "?!#".equals(picked)) { accentsPage = !accentsPage; invalidate(); }
            else listener.onInsertSymbol(picked);
            return true;
        }

        if (x <= sideW) {
            listener.onToggleShift();
        } else if (x >= w - sideW) {
            listener.onToggleSymbols();
        } else if (cjkSwitchVisible && x >= w - sideW - scriptW) {
            listener.onCycleInputScript();
        } else {
            float midW = w - 2f * sideW - scriptW;
            int col = Math.min(2, Math.max(0, (int) (((x - sideW) / midW) * 3f)));
            if (col == 0 && hasClipboardChip()) {
                listener.onPasteClipboard(clipFullText);
                return true;
            }
            boolean held=event.getEventTime()-event.getDownTime()>=android.view.ViewConfiguration.getLongPressTimeout();
            if(pinned==null)return true;
            String word=held && col==pressedAlternate ? pressedWord : pinned[col];
            if (!word.isEmpty()) listener.onPickPrediction(col, word);
        }
        return true;
    }
}
