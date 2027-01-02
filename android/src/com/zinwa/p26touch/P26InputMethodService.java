package com.zinwa.p26touch;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.SurroundingText;
import java.util.Locale;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * Hardened Zinwa P26 InputMethodService v3.0.0:
 *   - Unified 29-key QWERTZ / QWERTY / AZERTY physical position mapping (typing, Fn, SYM, swipe)
 *   - Strict isolation of password (text, visible, web, PIN) & incognito (IME_FLAG_NO_PERSONALIZED_LEARNING) fields
 *   - Multilingual Swipe-to-Type + N-gram Next-Word Prediction + Personal Vocabulary (NoBackup / Direct-Boot safe)
 *   - Monotonic-clock 3-minute Smart Clipboard Chip honoring ClipDescription.EXTRA_IS_SENSITIVE
 *   - Tracked cursor selection & suffix verification + UTF-16 code-point safe word deletion
 */
public final class P26InputMethodService extends InputMethodService
        implements IpcClient.Listener, HudCandidateView.ActionListener {

    private final KeyboardTools tools=new KeyboardTools();
    static void eraseCopies(){
        P26InputMethodService service=activeServiceRef.get();
        if(service!=null){service.tools.clear();service.clearCachedClipboard();}
    }

    @Override public void onOpenTools(String hint) {
        InputConnection original=getCurrentInputConnection();
        if(!editorActive || !emojiAllowed || !shortcutsAllowed || isSensitiveField ||
                original==null || hudView==null || !Prefs.isUserUnlocked(this))return;
        int position=expectedSelEnd;
        tools.open(hudView,hint,decoder.getPreferredSpellLangIdx(this),text->{
            if(!editorActive || !emojiAllowed || !shortcutsAllowed || isSensitiveField ||
                    getCurrentInputConnection()!=original || expectedSelEnd!=position ||
                    text==null || text.isEmpty() || !isInputViewShown())return;
            if(commitTextTracked(original,text))finishEmojiEdit();
        });
    }

    private static final long CLIP_TTL_MS = 180_000L;
    private static final SentenceCtx EMPTY_CTX = new SentenceCtx("", "", true, true, false);

    private static volatile WeakReference<P26InputMethodService> activeServiceRef = new WeakReference<>(null);

    public static void notifyUiPrefsChanged(Context ctx) {
        HudCandidateView.notifyDigitModeChanged(ctx);
        P26InputMethodService svc = activeServiceRef.get();
        if (svc != null && svc.hudView != null) {
            svc.hudView.post(() -> {
                svc.syncScriptState();
                svc.syncImeSubtypeIfIdle();
                svc.refreshImeWindowChrome();
                svc.refreshPredictions();
            });
        }
    }

    private HudCandidateView hudView;
    private View watchedDecorView;
    private int preDrawCancelStreak = 0;
    private GlideDecoder decoder;
    private Vibrator vibrator;
    private ClipboardManager clipboardManager;

    private final Handler clipHandler = new Handler(Looper.getMainLooper());
    private final Runnable clipExpiryRunnable = this::clearCachedClipboard;
    private final TypingExtras.Cursor cursorPace=new TypingExtras.Cursor();

    private final StringBuilder currentWord = new StringBuilder();
    private final CjkEngine.HangulComposer hangulComposer = new CjkEngine.HangulComposer();
    private final GestureTrace gestureTrace=new GestureTrace();
    private int glideCount = 0;
    private long lastLiveDecodeMs;
    private boolean previewRequested;
    private final Runnable previewFrame=this::previewOnFrame;
    // Spacing and the span eligible for an alternative are independent.
    // Han and Kana accept alternatives but never get an automatic space.
    private String swipeWord,swipeAnchor,swipeChoice;
    private List<String> swipeOriginal;
    private SentenceCtx swipeFollowing;
    private boolean undoSwipe;
    private SentenceCtx swipeSentence;
    private int swipePosition;
    private InputConnection swipeEditor;
    private volatile int activeGlideSeq;
    private volatile int previewTicket;
    private final java.util.concurrent.ThreadPoolExecutor previews=new java.util.concurrent.ThreadPoolExecutor(
            1,1,10,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.ArrayBlockingQueue<>(1),
            r->{Thread t=new Thread(r,"p26-preview");t.setDaemon(true);return t;},
            new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
    private final GestureTrace liveTrace=new GestureTrace();
    private final GestureTrace queuedTrace=new GestureTrace();
    private SentenceCtx strokeContext;
    private int strokePosition;
    private String strokePrefix,strokeAnchor;
    private InputConnection strokeEditor;


    private final Deque<CharSequence> deletedChunks = new ArrayDeque<>();

    private boolean editorActive = false;
    private boolean isSensitiveField = false;
    private boolean isNumericOnly = false;
    private boolean isUriOrEmail = false;
    private boolean isMultiLineField = false;
    private boolean spanishStart;
    private boolean consumedEnter;
    private long lastLetterAt;
    private int keyInterval;
    private boolean confirmableTrace,traceRight;
    private int liveCount;
    private float traceStartX, traceStartY, traceEndX, traceEndY;
    private int enterAction;
    private boolean enterInsertsLine;
    private boolean predictionsAllowed = false;
    private boolean transformsAllowed = false;
    private boolean emojiAllowed, consumedEmojiBack;
    private final java.util.BitSet emojiSearchDown = new java.util.BitSet();
    private boolean learningAllowed = false, shortcutsAllowed;
    private boolean glideAllowed = false;

    private int expectedSelEnd = -1;
    private long lastSpaceKeyUpMs = 0;
    private static final long CAPITAL_HOLD_MS = 350;
    private int heldLetterId = -1, heldLetterEnd, heldDevice;
    private long heldLetterTime, lastShiftTapAt;
    private char heldLetter;
    private boolean lastInsertWasAutoGlide = false;
    private String lastAutoCorrectedRaw = null;
    private String lastAutoCorrectedCommitted = null;

    private ContextDecision pendingDecision;
    private Edit hudEdit;
    private final Runnable expireFlick=this::cancelFlick;
    private int flickId,flickPosition;
    private String[] flickWords;
    private String flickPrefix,flickClip;
    private Edit flickEdit;
    private boolean flickSymbols;
    private long flickDeadline;
    private String previousWord = "", undoAnchor = "", lastRefusalKey, learnTarget;
    private boolean explicitPick;
    private SentenceCtx learnAfterEdit;
    private int previousEnd = -1;

    // Smart Clipboard tracking (monotonic elapsedRealtime, valid for 3 minutes, cleared on replace/expiry)
    private String recentClipText = null;
    private long recentClipElapsedMs = 0L;

    private final ClipboardManager.OnPrimaryClipChangedListener clipListener = this::handlePrimaryClipChanged;

    void handlePrimaryClipChanged() {
        // Always wipe both service & HUD copies BEFORE inspecting the new clipboard state!
        clearCachedClipboard();
        if (clipboardManager == null || !clipboardManager.hasPrimaryClip()) return;
        ClipData cd = clipboardManager.getPrimaryClip();
        if (cd == null || cd.getItemCount() <= 0) return;

        ClipDescription desc = cd.getDescription();
        if (desc != null && desc.getExtras() != null
                && desc.getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)) {
            return;
        }

        CharSequence cs = cd.getItemAt(0).getText();
        if (cs != null) {
            String trimmed = cs.toString().trim();
            if (!trimmed.isEmpty() && trimmed.length() <= 160) {
                if(editorActive && shortcutsAllowed && Prefs.clipHistory(this) && Prefs.isUserUnlocked(this))
                    tools.copy(trimmed);
                recentClipText = trimmed;
                recentClipElapsedMs = SystemClock.elapsedRealtime();
                clipHandler.postDelayed(clipExpiryRunnable, CLIP_TTL_MS);
                updateClipboardChip();
            }
        }
    }

    void clearCachedClipboard() {
        clipHandler.removeCallbacks(clipExpiryRunnable);
        recentClipText = null;
        recentClipElapsedMs = 0L;
        if (hudView != null) {
            hudView.clearClipboardChip();
        }
    }

    private boolean isCachedClipboardValid() {
        if (recentClipText == null || recentClipText.isEmpty() || recentClipElapsedMs <= 0L) {
            return false;
        }
        long age = SystemClock.elapsedRealtime() - recentClipElapsedMs;
        if (age < 0L || age >= CLIP_TTL_MS) {
            clearCachedClipboard();
            return false;
        }
        return true;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        activeServiceRef = new WeakReference<>(this);
        IpcClient.get().init(this);
        decoder = GlideDecoder.get(this);
        VibratorManager vm = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
        vibrator = (vm != null) ? vm.getDefaultVibrator() : null;
        clipboardManager = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboardManager != null) {
            clipboardManager.addPrimaryClipChangedListener(clipListener);
        }
        DaemonLauncher.ensureRunningAsync(this);
        Prefs.pushToDaemon(this, false);
        IpcClient.get().addListener(this);
    }

    @Override
    public void onDestroy() {
        clipHandler.removeCallbacks(checkTouchService);
        invalidateStroke();
        previews.shutdownNow();
        P26InputMethodService cur = activeServiceRef.get();
        if (cur == this) {
            activeServiceRef.clear();
        }
        if (clipboardManager != null) {
            clipboardManager.removePrimaryClipChangedListener(clipListener);
        }
        clearCachedClipboard();
        currentWord.setLength(0);
        hangulComposer.reset();
        deletedChunks.clear();
        clearAutoCorrectUndo();
        IpcClient.get().sendImeState(false, false, false);
        IpcClient.get().removeListener(this);
        tools.clear();
        super.onDestroy();
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public boolean onEvaluateInputViewShown() {
        super.onEvaluateInputViewShown();
        return true;
    }

    @Override
    public View onCreateInputView() {
        hudView = new HudCandidateView(this, this);
        hudView.setEmojiPolicy(emojiAllowed, learningAllowed);
        hudView.post(this::refreshImeWindowChrome);
        return hudView;
    }

    @Override
    public void onConfigureWindow(Window win, boolean isFullscreen, boolean isCandidatesOnly) {
        super.onConfigureWindow(win, isFullscreen, isCandidatesOnly);
        refreshImeWindowChrome();
    }

    private boolean offlineNoticeShown;
    private final Runnable checkTouchService = () -> {
        if (offlineNoticeShown || !editorActive || isSensitiveField || !isInputViewShown()
                || !Prefs.isUserUnlocked(this) || IpcClient.get().isConnected()) return;
        android.hardware.input.InputManager inputs =
                getSystemService(android.hardware.input.InputManager.class);
        if (inputs == null) return;
        for (int id : inputs.getInputDeviceIds()) {
            android.view.InputDevice device = inputs.getInputDevice(id);
            if (P26Hardware.hasPadMotion(device)) {
                offlineNoticeShown = true;
                android.widget.Toast.makeText(this, R.string.touch_offline_notice,
                        android.widget.Toast.LENGTH_LONG).show();
                return;
            }
        }
    };

    private void updateTouchNotice(boolean connected) {
        clipHandler.removeCallbacks(checkTouchService);
        if (connected) offlineNoticeShown = false;
        else if (!offlineNoticeShown && isInputViewShown())
            clipHandler.postDelayed(checkTouchService, 3000);
    }

    @Override
    public void onConnected(boolean connected, int w, int h, int mode, int profile, boolean swap) {
        updateTouchNotice(connected);
    }

    @Override
    public void onWindowShown() {
        super.onWindowShown();
        refreshImeWindowChrome();
        ShizukuReconnect.schedule(this, true);
        updateTouchNotice(IpcClient.get().isConnected());
    }

    @Override
    public void onWindowHidden() {
        heldLetterId = -1;
        if (hudView != null) hudView.closeEmoji();
        clipHandler.removeCallbacks(checkTouchService);
        tools.close();
        super.onWindowHidden();
    }

    @Override
    public void onComputeInsets(InputMethodService.Insets outInsets) {
        super.onComputeInsets(outInsets);
        if (hudView != null && hudView.isShown()) {
            Dialog dlg = getWindow();
            Window win = (dlg != null) ? dlg.getWindow() : null;
            View decor = (win != null) ? win.getDecorView() : null;
            if (decor != null && decor.getHeight() > 0 && hudView.getHeight() > 0) {
                int top = Math.max(0, decor.getHeight() - hudView.getHeight());
                outInsets.contentTopInsets = top;
                outInsets.visibleTopInsets = top;
                outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_CONTENT;
            }
        }
    }

    /**
     * Suppresses (or cleanly docks) Android 15+'s injected NavigationBarFrame (⌄ hide & 🌐 globe)
     * inside our SoftInputWindow DecorView, and anchors the IME content container to Gravity.BOTTOM
     * so there is never a 5px transparent gap at the bottom of the 1440x1440 display.
     */
    private void refreshImeWindowChrome() {
        Dialog dlg = getWindow();
        if (dlg == null) return;
        Window win = dlg.getWindow();
        if (win == null) return;
        final View decor = win.getDecorView();
        if (decor == null) return;

        if (watchedDecorView != decor) {
            watchedDecorView = decor;
            decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    if (watchedDecorView != decor) {
                        decor.getViewTreeObserver().removeOnPreDrawListener(this);
                        return true;
                    }
                    boolean proceed = enforceNavBarFrameState(decor);
                    if (!proceed && preDrawCancelStreak < 2) {
                        preDrawCancelStreak++;
                        return false;
                    }
                    preDrawCancelStreak = 0;
                    return true;
                }
            });
        }
        if (hudView != null) {
            hudView.applyUiPrefs(Prefs.getDigitBarMode(this), Prefs.getHideSysImeBar(this));
        }
        enforceNavBarFrameState(decor);
        decor.requestLayout();
    }

    private boolean enforceNavBarFrameState(View decor) {
        if (!(decor instanceof ViewGroup)) return true;
        boolean hideSys = Prefs.getHideSysImeBar(this);
        float dp = getResources().getDisplayMetrics().density;
        int dockH = Math.round(34f * dp);
        boolean changedLayout = false;

        ViewGroup rootVg = (ViewGroup) decor;
        for (int i = 0; i < rootVg.getChildCount(); i++) {
            View child = rootVg.getChildAt(i);
            String cls = child.getClass().getName();
            if (!cls.endsWith("NavigationBarFrame")) {
                ViewGroup.LayoutParams clp = child.getLayoutParams();
                if (clp instanceof FrameLayout.LayoutParams) {
                    FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) clp;
                    if ((flp.gravity & Gravity.VERTICAL_GRAVITY_MASK) != Gravity.BOTTOM) {
                        flp.gravity = Gravity.BOTTOM;
                        child.setLayoutParams(flp);
                        changedLayout = true;
                    }
                }
            }
        }

        View navFrame = findNavBarFrame(rootVg);
        if (hudView != null && hudView.setImeNavFrameHidden(navFrame != null && hideSys)) {
            changedLayout = true;
        }
        if (navFrame != null) {
            ViewGroup.LayoutParams lp = navFrame.getLayoutParams();
            if (hideSys) {
                if (navFrame.getVisibility() != View.GONE) {
                    navFrame.setVisibility(View.GONE);
                    changedLayout = true;
                }
                if (navFrame.getAlpha() != 0f) navFrame.setAlpha(0f);
                if (lp != null && (lp.height != 0 || lp.width != 0)) {
                    lp.height = 0;
                    lp.width = 0;
                    navFrame.setLayoutParams(lp);
                    changedLayout = true;
                }
                if (navFrame instanceof ViewGroup) {
                    ViewGroup nvg = (ViewGroup) navFrame;
                    for (int i = 0; i < nvg.getChildCount(); i++) {
                        View c = nvg.getChildAt(i);
                        if (c.getVisibility() != View.GONE) c.setVisibility(View.GONE);
                    }
                }
            } else {
                if (navFrame.getVisibility() != View.VISIBLE) {
                    navFrame.setVisibility(View.VISIBLE);
                    changedLayout = true;
                }
                if (navFrame.getAlpha() != 1f) navFrame.setAlpha(1f);
                if (lp != null && (lp.height != dockH || lp.width != ViewGroup.LayoutParams.MATCH_PARENT)) {
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                    lp.height = dockH;
                    if (lp instanceof FrameLayout.LayoutParams) {
                        ((FrameLayout.LayoutParams) lp).gravity = Gravity.BOTTOM;
                    }
                    navFrame.setLayoutParams(lp);
                    changedLayout = true;
                }
                if (navFrame instanceof ViewGroup) {
                    ViewGroup nvg = (ViewGroup) navFrame;
                    for (int i = 0; i < nvg.getChildCount(); i++) {
                        View c = nvg.getChildAt(i);
                        if (c.getVisibility() != View.VISIBLE) c.setVisibility(View.VISIBLE);
                    }
                }
            }
        }
        return !changedLayout;
    }

    private View findNavBarFrame(ViewGroup parent) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View c = parent.getChildAt(i);
            if (c.getClass().getName().endsWith("NavigationBarFrame")) return c;
            if (c instanceof ViewGroup) {
                View found = findNavBarFrame((ViewGroup) c);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Computes distinct permissions for prediction, text transforms, swipe, and personalized learning. */
    private void applyInputPolicy(EditorInfo attribute) {
        int inputType = (attribute != null) ? attribute.inputType : 0;
        int imeOptions = (attribute != null) ? attribute.imeOptions : 0;
        int cls = inputType & InputType.TYPE_MASK_CLASS;
        int variation = inputType & InputType.TYPE_MASK_VARIATION;

        editorActive = (cls != InputType.TYPE_NULL);
        isSensitiveField = (cls == InputType.TYPE_CLASS_TEXT && (
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
                || (cls == InputType.TYPE_CLASS_NUMBER
                && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD);

        isNumericOnly = (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE);
        isUriOrEmail = (cls == InputType.TYPE_CLASS_TEXT && (
                variation == InputType.TYPE_TEXT_VARIATION_URI
                || variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS));
        isMultiLineField = (cls == InputType.TYPE_CLASS_TEXT
                && (inputType & (InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE)) != 0);

        boolean noAction = (imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
        int action = imeOptions & EditorInfo.IME_MASK_ACTION;
        enterAction = noAction || action == EditorInfo.IME_ACTION_NONE ? 0 : action;
        if (!noAction && attribute != null && attribute.actionLabel != null && attribute.actionId != 0) {
            enterAction = attribute.actionId;
        }
        enterInsertsLine = (inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0 && enterAction == 0;
        boolean incognito = (imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0;

        predictionsAllowed = editorActive && !isSensitiveField && !isNumericOnly;
        transformsAllowed = predictionsAllowed && !isUriOrEmail;
        shortcutsAllowed=transformsAllowed && !incognito && (inputType & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)==0;
        learningAllowed = transformsAllowed && !incognito && Prefs.getLearnWords(this);
        emojiAllowed = cls == InputType.TYPE_CLASS_TEXT && transformsAllowed;
        if (hudView != null) hudView.setEmojiPolicy(emojiAllowed, learningAllowed);
        glideAllowed = transformsAllowed;
    }

    private final RibbonSession ribbon=new RibbonSession();

    @Override
    public void onStartInput(EditorInfo attribute, boolean restarting) {
        super.onStartInput(attribute, restarting);
        ribbon.clear();
        if(decoder!=null)decoder.endGestureSession();
        WindowModel.forgetFrame();
        if(decoder!=null)decoder.motor.forgetEnds();
        tools.close();
        cursorPace.reset();
        if (hudView != null) hudView.resetContact();
        cancelFlick();
        spanishStart=attribute!=null && attribute.initialSelStart==0 && attribute.initialSelEnd==0;
        lastLetterAt=0;
        keyInterval=0;
        confirmableTrace=false;
        decoder.suppressAutoCorrectOnce(null);
        decoder.onUserUnlocked(this);
        decoder.setLayout(Prefs.getLayout(this));

        currentWord.setLength(0);
        hangulComposer.reset();
        deletedChunks.clear();
        clearAutoCorrectUndo();
        lastSpaceKeyUpMs = 0;
        consumedEmojiBack = false;
        emojiSearchDown.clear();
        invalidateStroke();
        lastInsertWasAutoGlide = false;
        heldLetterId = -1;
        lastShiftTapAt = 0;

        if (attribute != null && attribute.initialSelStart >= 0
                && attribute.initialSelStart == attribute.initialSelEnd) {
            expectedSelEnd = attribute.initialSelEnd;
        } else {
            expectedSelEnd = -1;
        }

        applyInputPolicy(attribute);
        syncScriptState();
        syncImeSubtypeIfIdle();
        IpcClient.get().sendImeState(editorActive, glideAllowed, isSensitiveField);

        if (hudView != null) {
            hudView.applyUiPrefs(Prefs.getDigitBarMode(this), Prefs.getHideSysImeBar(this));
            hudView.clearTrail();
            hudView.setPreviewDigitCol(-1);
            hudView.setFnHoldActive(false);
            hudView.setCursorTrackpadActive(false);
            hudView.setAutoCorrectArmed(false);
            hudView.hideAccentCompass();
            if (isSensitiveField) {
                hudView.setSymbolsMode(false);
                hudView.setShiftState(HudCandidateView.SHIFT_OFF);
                IpcClient.get().sendShift(false);
                hudView.clearClipboardChip();
                hudView.setCandidates(Collections.emptyList());
            } else if (isNumericOnly) {
                hudView.setSymbolsMode(true);
                hudView.setSymbolPage(SymbolPalette.NUMBERS);
                hudView.clearClipboardChip();
                hudView.setCandidates(Collections.emptyList());
            } else {
                hudView.setSymbolsMode(false);
                updateAutoShiftFromCursor();
                updateClipboardChip();
                refreshPredictions();
            }
        }
        refreshImeWindowChrome();
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        applyInputPolicy(info);
        syncScriptState();
        if (editorActive) {
            if (hudView != null) {
                hudView.applyUiPrefs(Prefs.getDigitBarMode(this), Prefs.getHideSysImeBar(this));
                if (isNumericOnly && !hudView.isSymbolsMode()) {
                    hudView.setSymbolsMode(true);
                    hudView.setSymbolPage(SymbolPalette.NUMBERS);
                }
            }
            showWindow(true);
            refreshImeWindowChrome();
            IpcClient.get().sendImeState(true, glideAllowed, isSensitiveField);
            if (isSensitiveField) {
                if (hudView != null) {
                    hudView.setShiftState(HudCandidateView.SHIFT_OFF);
                    hudView.clearClipboardChip();
                    hudView.setCandidates(Collections.emptyList());
                }
            } else {
                updateAutoShiftFromCursor();
                updateClipboardChip();
                refreshPredictions();
            }
        }
    }

    @Override
    public void onFinishInput() {
        ribbon.clear();
        if(decoder!=null)decoder.endGestureSession();
        WindowModel.forgetFrame();
        if(decoder!=null)decoder.motor.forgetEnds();
        heldLetterId = -1;
        if (hudView != null) hudView.resetContact();
        cancelFlick();
        editorActive = false;
        isSensitiveField = false;
        predictionsAllowed = false;
        transformsAllowed = false;
        learningAllowed = false;
        glideAllowed = false;
        expectedSelEnd = -1;
        currentWord.setLength(0);
        hangulComposer.reset();
        deletedChunks.clear();
        clearAutoCorrectUndo();
        lastSpaceKeyUpMs = 0;
        invalidateStroke();
        lastInsertWasAutoGlide = false;
        IpcClient.get().sendImeState(false, false, false);
        if (hudView != null) {
            hudView.clearTrail();
            hudView.hideAccentCompass();
            hudView.setPreviewDigitCol(-1);
            hudView.setFnHoldActive(false);
            hudView.setCursorTrackpadActive(false);
            hudView.setAutoCorrectArmed(false);
            hudView.setCandidates(Collections.emptyList());
        }
        tools.close();
        super.onFinishInput();
    }

    @Override
    public void onUpdateSelection(int oldSelStart, int oldSelEnd,
                                  int newSelStart, int newSelEnd,
                                  int candidatesStart, int candidatesEnd) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd);
        if (!editorActive) return;

        if(oldSelStart!=newSelStart || oldSelEnd!=newSelEnd)tools.close();
        boolean hasRange = (newSelStart != newSelEnd);
        boolean unexpectedMove = (expectedSelEnd >= 0 && newSelStart != expectedSelEnd);
        if (hasRange || unexpectedMove || newSelStart == 0) {
            ribbon.resetDisplay();
            heldLetterId = -1;
            if(glideCount>0)onGlideCancel();
            cancelFlick();
            confirmableTrace=false;
            if(hasRange || unexpectedMove) spanishStart=false;
            currentWord.setLength(0);
            deletedChunks.clear();
            clearAutoCorrectUndo();
            lastInsertWasAutoGlide = false;
            expectedSelEnd = hasRange ? -1 : newSelEnd;
            updateAutoShiftFromCursor();
            updateClipboardChip();
            refreshPredictions();
        } else if (expectedSelEnd < 0) {
            expectedSelEnd = newSelEnd;
        }
    }

    private boolean commitTextTracked(InputConnection ic, CharSequence text) {
        if (ic == null || text == null) return false;
        if (!ic.commitText(text, 1)) {
            expectedSelEnd = -1;
            clearAutoCorrectUndo();
            return false;
        }
        if (expectedSelEnd >= 0) {
            expectedSelEnd += text.length();
        }
        return true;
    }

    private void deleteBeforeCursorTracked(InputConnection ic, int beforeLen) {
        if (ic == null || beforeLen <= 0) return;
        if (!ic.deleteSurroundingText(beforeLen, 0)) {
            expectedSelEnd = -1;
            clearAutoCorrectUndo();
            return;
        }
        if (expectedSelEnd >= 0) {
            expectedSelEnd = Math.max(0, expectedSelEnd - beforeLen);
        }
    }

    /** Verifies the suffix immediately before the cursor still matches expectedWord before deleting it. */
    private boolean replaceMatchingCurrentWordBeforeCursor(InputConnection ic, String expectedWord) {
        if (ic == null || expectedWord == null || expectedWord.isEmpty()) return false;
        int len = expectedWord.length();
        CharSequence actual = ic.getTextBeforeCursor(len, 0);
        if (actual != null && actual.length() == len && actual.toString().equalsIgnoreCase(expectedWord)) {
            deleteBeforeCursorTracked(ic, len);
            return true;
        }
        return false;
    }

    /** Centralized gate for all personal vocabulary & N-gram recording (RAM and disk). */
    private void recordLearningIfAllowed(SentenceCtx ctx, String word) {
        if (!learningAllowed || isSensitiveField || word == null || word.isEmpty()) return;
        if (!mayLearn()) {ribbon.clear();return;}
        if (ctx!=null && !ctx.atSentenceStart && Prefs.getAdaptive(this))
            ribbon.commit(ctx.prev1,word);
        else ribbon.resetDisplay();
        if (word.indexOf(' ') > 0) {
            String[] parts = word.trim().split("\\s+");
            String p2 = (ctx != null && !ctx.atSentenceStart) ? ctx.prev2 : "";
            String p1 = (ctx != null && !ctx.atSentenceStart) ? ctx.prev1 : "";
            String history=ctx==null || ctx.atSentenceStart ? "" : ctx.history;
            for (String part : parts) {
                if (part.isEmpty()) continue;
                decoder.recordTypedWord(this, part);
                if (!p1.isEmpty()) {
                    decoder.recordWordTransition(this, p2, p1, part, history);
                }
                history=history.isEmpty()?p1+" "+part:history+" "+part;
                p2 = p1;
                p1 = part;
            }
            return;
        }
        decoder.recordTypedWord(this, word);
        if (ctx != null && !ctx.atSentenceStart) {
            decoder.recordWordTransition(this, ctx.prev2, ctx.prev1, word,ctx.history);
        }
    }

    private void syncScriptState() {
        int script = isSensitiveField ? CjkEngine.SCRIPT_LATIN : Prefs.getInputScriptMode(this);
        decoder.setActiveScriptMode(script);
        if (script != CjkEngine.SCRIPT_KO) {
            hangulComposer.reset();
        }
        if (hudView != null) {
            boolean showBtn = predictionsAllowed && !isSensitiveField && Prefs.hasAnyCjkEnabled(this);
            hudView.setScriptState(showBtn, script);
        }
    }

    @Override
    public void onCycleInputScript() {
        cancelFlick();
        if (!editorActive || isSensitiveField || !Prefs.hasAnyCjkEnabled(this)) return;
        hangulComposer.reset();
        currentWord.setLength(0);
        lastInsertWasAutoGlide = false;
        clearAutoCorrectUndo();
        int next = Prefs.cycleInputScriptMode(this);
        syncScriptState();
        updateAutoShiftFromCursor();
        refreshPredictions();
        if (hudView != null) {
            hudView.showToastPill(CjkEngine.scriptToastLabel(this, next), 1100);
        }
        hapticTick(14);
    }

    private void updateClipboardChip() {
        if (hudView == null) return;
        if (!predictionsAllowed || isSensitiveField) {
            hudView.clearClipboardChip();
            return;
        }
        if (isCachedClipboardValid() && currentWord.length() == 0) {
            String oneLine = recentClipText.replace('\n', ' ').trim();
            hudView.setClipboardChip(oneLine, recentClipText);
        } else {
            hudView.clearClipboardChip();
        }
    }

    private void cancelRevision() {
        pendingDecision = null;
        hudEdit = null;
        previousEnd = -1;
        previousWord = "";
    }

    private void forgetSwipe() {
        swipeWord=swipeAnchor=swipeChoice=null;
        swipeOriginal=null;
        swipeFollowing=null;
        if(hudView!=null)hudView.setPostSwipe(false);
        swipeEditor=null;
        swipeSentence=null;
        confirmableTrace=false;
    }

    private void acceptSwipe(InputConnection ic,boolean accepted) {
        if(swipeWord==null)return;
        String word=swipeChoice==null?swipeWord:swipeChoice;
        String written=swipeChoice==null?word:lastAutoCorrectedCommitted;
        if(accepted && mayLearn() && ic==swipeEditor && swipePosition==expectedSelEnd &&
                written!=null && matchesEditor(ic,swipeAnchor+written)) {
            if(swipeChoice!=null) {
                if(!swipeWord.equalsIgnoreCase(word))
                    decoder.updateRefusal(this,GlideDecoder.refusalKey(swipeSentence.prev1,"~swipe",swipeWord),true);
                decoder.updateRefusal(this,GlideDecoder.refusalKey(swipeSentence.prev1,"~swipe",word),false);
            }
            recordLearningIfAllowed(swipeSentence,word);
            if(confirmableTrace && adaptive())decoder.confirmTrace(this,word,traceStartX,traceStartY,traceRight,traceEndX,traceEndY);
        }
        if(accepted && swipeChoice!=null)forgetUndo();
        forgetSwipe();
    }

    private void clearAutoCorrectUndo() {
        forgetSwipe();
        cancelRevision();
        forgetUndo();
    }

    private void forgetUndo() {
        undoSwipe=false;
        explicitPick = false;
        lastRefusalKey = null;
        undoAnchor = "";
        learnAfterEdit = null;
        learnTarget = null;
        lastAutoCorrectedRaw = null;
        lastAutoCorrectedCommitted = null;
    }

    /** Computes auto-replacement for typed word on Space / Punctuation according to user preferences. */
    private String resolveAutoReplacement(String typed, SentenceCtx ctx, boolean consumeSuppression) {
        if (!transformsAllowed || isSensitiveField || typed == null || typed.isEmpty()) return null;
        if (Prefs.getAutoCorrect(this)) {
            return decoder.correctForEditor(typed,ctx.prev2,ctx.prev1,ctx.atSentenceStart,
                    consumeSuppression,adaptive());
        }
        if (typed.length() >= 2 && Prefs.getAutoContractions(this)) {
            String fixed = decoder.autoFixContraction(typed, ctx.prev2, ctx.prev1);
            if (fixed != null && !fixed.equalsIgnoreCase(typed)) {
                if (Character.isUpperCase(typed.charAt(0)) && Character.isLowerCase(fixed.charAt(0))) {
                    fixed = Character.toUpperCase(fixed.charAt(0)) + fixed.substring(1);
                }
                return fixed;
            }
        }
        return null;
    }

    // --- Physical Mechanical Key Handling ---

    private static int letterId(int keyCode, KeyEvent event) {
        return event.getScanCode() != 0 ? event.getScanCode() : 0x10000 + keyCode;
    }

    private char capital(char c) {
        return c == 'i' && Prefs.getEnabledLangsMask(this) == Prefs.LANG_TR
                ? 'İ' : Character.toUpperCase(c);
    }

    // Both the Android repeat and a release without repeats can finish a hold.
    // Only the most recent, still unedited letter belongs to this key.
    private boolean finishLetterHold(int keyCode, KeyEvent event) {
        if (heldLetterId != letterId(keyCode, event) || event.getDeviceId() != heldDevice
                || event.getDownTime() != heldLetterTime) return false;
        long duration = event.getEventTime() - heldLetterTime;
        if (duration < CAPITAL_HOLD_MS && event.getRepeatCount() > 0) return true;
        heldLetterId = -1;
        if (duration < CAPITAL_HOLD_MS || event.isCanceled() || !editorActive || isSensitiveField
                || heldLetterEnd != expectedSelEnd || (hudView != null && hudView.isSymbolsMode())) return true;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return true;
        char upper = capital(heldLetter);
        Edit edit = new Edit(String.valueOf(heldLetter), String.valueOf(upper), null, "", false, null);
        if (applyEdit(ic, edit, "", false)) {
            int last = currentWord.length() - 1;
            if (last >= 0 && currentWord.charAt(last) == heldLetter) currentWord.setCharAt(last, upper);
            hapticTick(18);
            refreshPredictions();
        }
        return true;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (event.getRepeatCount() == 0) {
            heldLetterId = -1;
            lastShiftTapAt = 0;
        }
        if(glideCount>0)onGlideCancel();
        cancelFlick();
        if (!editorActive) return super.onKeyDown(keyCode, event);
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return super.onKeyDown(keyCode, event);

        tools.close();
        if (keyCode>=0 && keyCode<=KeyEvent.getMaxKeyCode()) {
            if (event.getRepeatCount()==0) emojiSearchDown.clear(keyCode);
            if (emojiSearchDown.get(keyCode) && (hudView==null || !hudView.isEmojiSearch())) return true;
            if (hudView!=null && hudView.isEmojiSearch()) {
                char letter=PassportLayout.letterForScanCode(event.getScanCode(),keyCode,
                        Prefs.getLayout(this),IpcClient.get().getDaemonSwapYz());
                if (letter==0 && keyCode>=KeyEvent.KEYCODE_A && keyCode<=KeyEvent.KEYCODE_Z)
                    letter=(char)('a'+keyCode-KeyEvent.KEYCODE_A);
                if (letter!=0 || event.isPrintingKey() || keyCode==KeyEvent.KEYCODE_SPACE ||
                        keyCode==KeyEvent.KEYCODE_DEL || keyCode==KeyEvent.KEYCODE_FORWARD_DEL ||
                        keyCode==KeyEvent.KEYCODE_BACK || keyCode==KeyEvent.KEYCODE_ENTER ||
                        keyCode==KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode==KeyEvent.KEYCODE_TAB) {
                    if (letter==0 && event.isPrintingKey()) letter=(char)event.getUnicodeChar();
                    emojiSearchDown.set(keyCode);
                    hudView.emojiSearchKey(keyCode,letter,event.getRepeatCount()!=0);
                    return true;
                }
                return super.onKeyDown(keyCode,event);
            }
        }
        if (hudView != null) hudView.onPhysicalKey(keyCode == KeyEvent.KEYCODE_SPACE);
        if (hudView != null && hudView.isEmojiMode() && keyCode != KeyEvent.KEYCODE_DEL) {
            hudView.closeEmoji();
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                consumedEmojiBack = true;
                return true;
            }
        }
        acceptSwipe(ic,keyCode!=KeyEvent.KEYCODE_DEL && keyCode!=KeyEvent.KEYCODE_BACK);
        // Any physical key interaction terminates any prior swipe-delete undo stack
        deletedChunks.clear();
        confirmableTrace=false;
        if (keyCode != KeyEvent.KEYCODE_DEL) {
            if(lastAutoCorrectedCommitted!=null && adaptive() && matchesEditor(ic,lastAutoCorrectedCommitted))
                confirmMotor(lastAutoCorrectedRaw,lastAutoCorrectedCommitted.trim());
            if (learnTarget != null && lastAutoCorrectedCommitted!=null &&
                    matchesEditor(ic,lastAutoCorrectedCommitted)) recordLearningIfAllowed(learnAfterEdit,learnTarget);
            if (explicitPick && mayLearn()) decoder.updateRefusal(this, lastRefusalKey, false);
            forgetUndo();
        } else cancelRevision();

        int layoutId = Prefs.getLayout(this);
        boolean daemonSwapYz = IpcClient.get().getDaemonSwapYz();
        char mappedLetter = PassportLayout.letterForScanCode(event.getScanCode(), keyCode, layoutId, daemonSwapYz);
        int activeScript = (!isSensitiveField && predictionsAllowed) ? Prefs.getInputScriptMode(this) : CjkEngine.SCRIPT_LATIN;

        // Shift + Space shortcut toggles Latin <-> Pinyin (中文) <-> Hangul (한국어) <-> Romaji (日本語)!
        if (keyCode == KeyEvent.KEYCODE_SPACE && event.getRepeatCount() == 0
                && event.isShiftPressed() && !isSensitiveField && Prefs.hasAnyCjkEnabled(this)) {
            onCycleInputScript();
            return true;
        }

        // Korean 2-Bulsik (두벌식) live Hangul syllable composition on physical 29-key matrix
        if (activeScript == CjkEngine.SCRIPT_KO && (hudView == null || !hudView.isSymbolsMode()) && mappedLetter != 0) {
            if (event.getRepeatCount() >= 1) return true;
            int pos = PassportLayout.posForScanCode(event.getScanCode(), daemonSwapYz);
            if (pos < 0) {
                PassportLayout.KeySpec[] ks = PassportLayout.buildKeys(layoutId);
                for (PassportLayout.KeySpec k : ks) {
                    if (k.letter == mappedLetter) { pos = k.pos; break; }
                }
            }
            int shift = (hudView != null) ? hudView.getShiftState() : HudCandidateView.SHIFT_OFF;
            boolean shifted = (shift != HudCandidateView.SHIFT_OFF) || event.isShiftPressed();
            char jamo = CjkEngine.jamoForPhysicalPos(pos, shifted);
            if (jamo != 0) {
                if (shift == HudCandidateView.SHIFT_ONCE && hudView != null) {
                    hudView.setShiftState(HudCandidateView.SHIFT_OFF);
                    IpcClient.get().sendShift(false);
                }
                if (lastInsertWasAutoGlide) {
                    commitTextTracked(ic, " ");
                    lastInsertWasAutoGlide = false;
                }
                CjkEngine.HangulComposer.StepResult step = hangulComposer.feedJamo(jamo);
                if (step != null) {
                    ic.beginBatchEdit();
                    if (step.deleteBefore > 0) {
                        deleteBeforeCursorTracked(ic, step.deleteBefore);
                        if (currentWord.length() >= step.deleteBefore) {
                            currentWord.setLength(currentWord.length() - step.deleteBefore);
                        } else {
                            currentWord.setLength(0);
                        }
                    }
                    commitTextTracked(ic, step.commit);
                    ic.endBatchEdit();
                    currentWord.append(step.commit);
                    if (hudView != null) hudView.clearClipboardChip();
                    refreshPredictions();
                    return true;
                }
            }
        }

        if (mappedLetter != 0 && event.getRepeatCount() >= 1) {
            finishLetterHold(keyCode, event);
            return true;
        }

        // The displayed page and the physical keys always use the same positions.
        if (hudView != null && hudView.isSymbolsMode() && event.getRepeatCount() == 0 && mappedLetter != 0) {
            int pos = SymbolPalette.position(event.getScanCode(), keyCode, layoutId, daemonSwapYz);
            char sym = SymbolPalette.symbol(hudView.getSymbolPage(), pos,
                    hudView.getShiftState() != HudCandidateView.SHIFT_OFF || event.isShiftPressed());
            if (sym != 0) onInsertSymbol(String.valueOf(sym));
            return true;
        }

        // 3. Normal physical letter tracking via unified 29-position table
        if (mappedLetter != 0 && event.getRepeatCount() == 0) {
            if(adaptive()) {
                long time=SystemClock.uptimeMillis();
                long dt=time-lastLetterAt;
                if(lastLetterAt!=0 && dt>=20 && dt<=500) keyInterval=(int)dt;
                lastLetterAt=time;
            }
            char c = mappedLetter;
            int shift = (hudView != null) ? hudView.getShiftState() : HudCandidateView.SHIFT_OFF;
            if (shift != HudCandidateView.SHIFT_OFF || event.isShiftPressed()) {
                c = capital(c);
                if (shift == HudCandidateView.SHIFT_ONCE && hudView != null) {
                    hudView.setShiftState(HudCandidateView.SHIFT_OFF);
                    IpcClient.get().sendShift(false);
                }
            }
            if (lastInsertWasAutoGlide) {
                commitTextTracked(ic, " ");
                lastInsertWasAutoGlide = false;
            }
            commitTextTracked(ic, String.valueOf(c));
            if (!isSensitiveField && activeScript == CjkEngine.SCRIPT_LATIN
                    && Character.isLowerCase(c) && expectedSelEnd > 0) {
                heldLetterId = letterId(keyCode, event);
                heldLetter = c;
                heldLetterEnd = expectedSelEnd;
                heldLetterTime = event.getDownTime();
                heldDevice = event.getDeviceId();
            }
            if (predictionsAllowed && !isSensitiveField) {
                currentWord.append(c);
            } else {
                currentWord.setLength(0);
            }
            if (hudView != null) hudView.clearClipboardChip();
            refreshPredictions();
            return true;
        }

        if (keyCode == KeyEvent.KEYCODE_DEL) {
            lastInsertWasAutoGlide = false;
            if (lastAutoCorrectedRaw != null && lastAutoCorrectedCommitted != null) {
                String rawToRestore = lastAutoCorrectedRaw;
                String committedToUndo = lastAutoCorrectedCommitted;
                String key = lastRefusalKey;
                boolean restoreSwipe=undoSwipe;
                String rejectLeft=explicitPick && !restoreSwipe && learnAfterEdit!=null && adaptive()
                        ?learnAfterEdit.prev1:null;
                String rejectWord=learnTarget;
                Edit restore = new Edit(committedToUndo, rawToRestore, null, undoAnchor, false, null);
                clearAutoCorrectUndo();
                if (applyEdit(ic, restore, "", false)) {
                    if (mayLearn()) {
                        decoder.updateRefusal(this, key, true);
                        if(rejectLeft!=null)ribbon.reject(rejectLeft,rawToRestore,rejectWord);
                    }
                    int lastSp = rawToRestore.lastIndexOf(' ');
                    currentWord.setLength(0);
                    if(restoreSwipe)lastInsertWasAutoGlide=CjkEngine.needsTrailingSpace(rawToRestore);
                    else {
                        currentWord.append(lastSp >= 0 ? rawToRestore.substring(lastSp + 1) : rawToRestore);
                        decoder.suppressAutoCorrectOnce(rawToRestore);
                    }
                    hapticTick(12);
                    updateClipboardChip();
                    refreshPredictions();
                    return true;
                }
            }
            if (activeScript == CjkEngine.SCRIPT_KO && hangulComposer.isComposing()) {
                CjkEngine.HangulComposer.StepResult bs = hangulComposer.backspace();
                if (bs != null) {
                    ic.beginBatchEdit();
                    if (bs.deleteBefore > 0) {
                        deleteBeforeCursorTracked(ic, bs.deleteBefore);
                        if (currentWord.length() >= bs.deleteBefore) {
                            currentWord.setLength(currentWord.length() - bs.deleteBefore);
                        } else {
                            currentWord.setLength(0);
                        }
                    }
                    if (!bs.commit.isEmpty()) {
                        commitTextTracked(ic, bs.commit);
                        currentWord.append(bs.commit);
                    }
                    ic.endBatchEdit();
                    updateClipboardChip();
                    refreshPredictions();
                    return true;
                }
            }
            if (emojiAllowed && currentWord.length() == 0 && deleteCluster(ic, false)) return true;
            if (predictionsAllowed && currentWord.length() > 0) {
                currentWord.setLength(currentWord.length() - 1);
                if (expectedSelEnd > 0) expectedSelEnd -= 1;
            } else {
                currentWord.setLength(0);
                expectedSelEnd = -1;
            }
            updateClipboardChip();
            refreshPredictions();
            return super.onKeyDown(keyCode, event);
        }

        if (keyCode == KeyEvent.KEYCODE_SPACE && event.getRepeatCount() == 0) {
            hangulComposer.reset();
            // In Chinese Pinyin (拼) or Japanese Romaji (あ) mode, Space commits the top candidate directly!
            if ((activeScript == CjkEngine.SCRIPT_ZH || activeScript == CjkEngine.SCRIPT_JA)
                    && predictionsAllowed && !isSensitiveField && currentWord.length() > 0
                    && !CjkEngine.containsCjkOrHangul(currentWord) && hudView != null) {
                String topCand = hudView.getCandidateAt(1);
                if (topCand != null && !topCand.isEmpty()) {
                    onPickPrediction(1, topCand);
                    return true;
                }
            }
            long now = SystemClock.elapsedRealtime();
            if (hudView != null && hudView.isSymbolsMode() && !isNumericOnly) {
                hudView.setSymbolsMode(false);
            }
            if (transformsAllowed && currentWord.length() == 0 && lastSpaceKeyUpMs > 0 && (now - lastSpaceKeyUpMs) < 310) {
                CharSequence before = ic.getTextBeforeCursor(2, 0);
                if (before != null && before.length() == 2
                        && Character.isLetterOrDigit(before.charAt(0)) && before.charAt(1) == ' ') {
                    if (!finishPendingClause(ic, ". ")) {
                        cancelRevision();
                        ic.beginBatchEdit();
                        deleteBeforeCursorTracked(ic, 1);
                        commitTextTracked(ic, ". ");
                        ic.endBatchEdit();
                    }
                    lastSpaceKeyUpMs = 0;
                    setOneShotShift();
                    refreshPredictions();
                    return true;
                }
            }
            if (predictionsAllowed && !isSensitiveField && currentWord.length() >= 1) {
                SentenceCtx ctx = readSentenceContext();
                String typed = currentWord.toString();
                if (commitAutoCorrectedBoundary(ic, ctx, typed, " ")) {
                    currentWord.setLength(0);
                    lastSpaceKeyUpMs = now;
                    lastInsertWasAutoGlide = false;
                    syncImeSubtypeIfIdle();
                    refreshPredictions();
                    return true;
                }
                recordLearningIfAllowed(ctx, typed);
            }
            if (currentWord.length() == 0) cancelRevision();
            commitTextTracked(ic, " ");
            currentWord.setLength(0);
            lastSpaceKeyUpMs = transformsAllowed ? now : 0;
            lastInsertWasAutoGlide = false;
            syncImeSubtypeIfIdle();
            refreshPredictions();
            return true;
        }

        if (keyCode == KeyEvent.KEYCODE_ENTER) {
            if (event.getRepeatCount() > 0 && consumedEnter) return true;
            consumedEnter = false;
            // Do not race an editor-dispatched Enter against asynchronous delete/commit
            // calls. A corrected word and its newline go in the same commitText.
            boolean edited = false;
            String delimiter = enterInsertsLine ? "\n" : "";
            if (currentWord.length() == 0) {
                edited = finishPendingClause(ic, delimiter);
            } else if (predictionsAllowed && !isSensitiveField) {
                SentenceCtx ctx = readSentenceContext();
                String typed = currentWord.toString();
                edited = commitAutoCorrectedBoundary(ic, ctx, typed, delimiter);
                if (!edited) recordLearningIfAllowed(ctx, typed);
            }
            currentWord.setLength(0);
            lastInsertWasAutoGlide = false;
            cancelRevision();
            setOneShotShift();
            if (edited) {
                consumedEnter = true;
                if (!enterInsertsLine) {
                    expectedSelEnd = -1;
                    // Submit on the same connection, after the corrected text. Preserve
                    // the physical key for editors without a declared action.
                    if (enterAction == 0 || !ic.performEditorAction(enterAction)) {
                        ic.sendKeyEvent(event);
                        ic.sendKeyEvent(KeyEvent.changeAction(event, KeyEvent.ACTION_UP));
                    }
                } else {
                    refreshPredictions();
                }
                return true;
            }
            expectedSelEnd = -1;
        }

        cancelRevision();
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if(keyCode>=0 && emojiSearchDown.get(keyCode)) {
            emojiSearchDown.clear(keyCode);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && consumedEmojiBack) {
            consumedEmojiBack = false;
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_ENTER && consumedEnter) {
            consumedEnter = false;
            return true;
        }
        if (finishLetterHold(keyCode, event)) return true;
        return super.onKeyUp(keyCode, event);
    }

    // --- Hold-SPACE iPhone-Style 2D Cursor Trackpad ---

    @Override
    public void onCursorTrackpadMode(boolean active) {
        cursorPace.reset();
        if (!editorActive && active) return;
        currentWord.setLength(0);
        hangulComposer.reset();
        deletedChunks.clear();
        clearAutoCorrectUndo();
        lastInsertWasAutoGlide = false;
        if (hudView != null) {
            hudView.setCursorTrackpadActive(active);
        }
        if (active) {
            hapticClick();
        } else if (editorActive && !isSensitiveField) {
            updateAutoShiftFromCursor();
            updateClipboardChip();
            refreshPredictions();
        }
    }

    private static int stepCodePointsClamped(CharSequence text, int offset, int cpDelta) {
        int len = text.length();
        int pos = Math.max(0, Math.min(len, offset));
        if (cpDelta > 0) {
            for (int k = 0; k < cpDelta && pos < len; k++) {
                int cp = Character.codePointAt(text, pos);
                pos = Math.min(len, pos + Character.charCount(cp));
            }
        } else if (cpDelta < 0) {
            for (int k = 0; k < -cpDelta && pos > 0; k++) {
                int cp = Character.codePointBefore(text, pos);
                pos = Math.max(0, pos - Character.charCount(cp));
            }
        }
        return pos;
    }

    private static int clampSurrogateSafe(CharSequence text, int pos, int minPos) {
        int len = text.length();
        int p = Math.max(minPos, Math.min(len, pos));
        if (p > minPos && p < len && Character.isLowSurrogate(text.charAt(p))
                && Character.isHighSurrogate(text.charAt(p - 1))) {
            p--;
        }
        return p;
    }

    @Override
    public void onCursorStep(int dxSteps, int dySteps, boolean select) {
        if (!editorActive || (dxSteps == 0 && dySteps == 0)) return;
        dxSteps=cursorPace.steps(dxSteps,SystemClock.elapsedRealtime(),
                !select && dySteps==0 && !isSensitiveField && Prefs.fastCursor(this));
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;

        currentWord.setLength(0);
        hangulComposer.reset();
        deletedChunks.clear();
        clearAutoCorrectUndo();
        lastInsertWasAutoGlide = false;

        ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
        if (et != null && et.text != null && et.selectionStart >= 0 && et.selectionEnd >= 0) {
            CharSequence text = et.text;
            int len = text.length();
            int base = Math.max(0, et.startOffset);
            int anchor = Math.max(0, Math.min(len, et.selectionStart));
            int cursor = Math.max(0, Math.min(len, et.selectionEnd));

            int remX = dxSteps;
            if (!select && anchor != cursor && remX != 0) {
                cursor = (remX < 0) ? Math.min(anchor, cursor) : Math.max(anchor, cursor);
                anchor = cursor;
                remX += (remX < 0) ? 1 : -1;
            }
            if (remX != 0) {
                cursor = stepCodePointsClamped(text, cursor, remX);
            }

            if (dySteps != 0) {
                if (!isMultiLineField) {
                    cursor = (dySteps < 0) ? 0 : len;
                } else {
                    String s = text.toString();
                    int steps = Math.abs(dySteps);
                    int dir = (dySteps < 0) ? -1 : 1;
                    for (int st = 0; st < steps; st++) {
                        int lineStart = (cursor > 0) ? (s.lastIndexOf('\n', cursor - 1) + 1) : 0;
                        int nlAfter = s.indexOf('\n', cursor);
                        int lineEnd = (nlAfter >= 0) ? nlAfter : len;
                        int colCp = Character.codePointCount(text, lineStart, cursor);
                        if (dir < 0) {
                            if (colCp >= 42) {
                                cursor = stepCodePointsClamped(text, cursor, -40);
                            } else if (lineStart > 0) {
                                int prevEnd = lineStart - 1;
                                int prevStart = (prevEnd > 0) ? (s.lastIndexOf('\n', prevEnd - 1) + 1) : 0;
                                int target = stepCodePointsClamped(text, prevStart, colCp);
                                cursor = clampSurrogateSafe(text, Math.min(target, prevEnd), prevStart);
                            } else {
                                cursor = 0;
                            }
                        } else {
                            int remCp = Character.codePointCount(text, cursor, lineEnd);
                            if (remCp >= 42) {
                                cursor = stepCodePointsClamped(text, cursor, 40);
                            } else if (lineEnd < len) {
                                int nextStart = lineEnd + 1;
                                int nextNl = s.indexOf('\n', nextStart);
                                int nextEnd = (nextNl >= 0) ? nextNl : len;
                                int target = stepCodePointsClamped(text, nextStart, colCp);
                                cursor = clampSurrogateSafe(text, Math.min(target, nextEnd), nextStart);
                            } else {
                                cursor = len;
                            }
                        }
                    }
                }
            }

            int newStart = select ? (base + anchor) : (base + cursor);
            int newEnd = base + cursor;
            ic.setSelection(newStart, newEnd);
            expectedSelEnd = select ? -1 : newEnd;
            if (!isSensitiveField) {
                updateAutoShiftFromCursor();
                refreshPredictions();
            }
            return;
        }

        int meta = select ? KeyEvent.META_SHIFT_ON : 0;
        while (dxSteps < 0) {
            dxSteps++;
            if (!select) {
                CharSequence b = ic.getTextBeforeCursor(1, 0);
                if (b != null && b.length() == 0) break;
            }
            sendGuardedDpadKey(ic, KeyEvent.KEYCODE_DPAD_LEFT, meta);
        }
        while (dxSteps > 0) {
            dxSteps--;
            if (!select) {
                CharSequence a = ic.getTextAfterCursor(1, 0);
                if (a != null && a.length() == 0) break;
            }
            sendGuardedDpadKey(ic, KeyEvent.KEYCODE_DPAD_RIGHT, meta);
        }
        if (isMultiLineField) {
            while (dySteps < 0) {
                dySteps++;
                sendGuardedDpadKey(ic, KeyEvent.KEYCODE_DPAD_UP, meta);
            }
            while (dySteps > 0) {
                dySteps--;
                sendGuardedDpadKey(ic, KeyEvent.KEYCODE_DPAD_DOWN, meta);
            }
        }
        expectedSelEnd = -1;
    }

    private void sendGuardedDpadKey(InputConnection ic, int keyCode, int metaState) {
        long now = SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState));
        ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, metaState));
    }

    // --- Capacitive Top-Row (Q..P) Pull-Down 1..0 Digits ---

    @Override
    public void onPullDigitPreview(int col) {
        if (hudView == null) return;
        if (!editorActive || isSensitiveField || col < 0 || col > 9) {
            hudView.setPreviewDigitCol(-1);
        } else {
            hudView.setPreviewDigitCol(col);
        }
    }

    @Override
    public void onPullDigitCommit(int col) {
        if (hudView != null) {
            hudView.setPreviewDigitCol(-1);
        }
        if (!editorActive || col < 0 || col > 9) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;

        deletedChunks.clear();
        clearAutoCorrectUndo();
        hangulComposer.reset();
        String digit = (col == 9) ? "0" : String.valueOf(col + 1);
        if (lastInsertWasAutoGlide) {
            commitTextTracked(ic, " ");
            lastInsertWasAutoGlide = false;
        }
        commitTextTracked(ic, digit);
        currentWord.setLength(0);
        hapticTick(10);
        refreshPredictions();
    }

    // --- Hold-Enter Mechanical Fn Layer ---

    @Override
    public void onFnHoldChanged(boolean active) {
        if (hudView != null) hudView.setFnHoldActive(active);
        if (active) hapticTick(10);
    }

    private static boolean isIntraWordConnector(char c) {
        return c == '\'' || c == '’' || c == '-';
    }

    private static boolean isAutoCorrectPunctuation(String s) {
        if (s == null || s.length() != 1) return false;
        char c = s.charAt(0);
        return c == '.' || c == ',' || c == '?' || c == '!' || c == ';' || c == ':';
    }

    /** One candidate competes with the literal suffix. Preview and commit use the same decision. */
    private static final class Edit {
        final String raw, target, key, anchor;
        final boolean automatic;
        final ContextDecision hold;

        Edit(String raw, String target, String key, String anchor, boolean automatic, ContextDecision hold) {
            this.raw = raw;
            this.target = target;
            this.key = key;
            this.anchor = anchor;
            this.automatic = automatic;
            this.hold = hold;
        }
    }

    private boolean mayLearn() {
        return learningAllowed && !isSensitiveField && Prefs.getLearnWords(this) && Prefs.isUserUnlocked(this);
    }

    private boolean adaptive() {
        return mayLearn() && Prefs.getAdaptive(this);
    }

    private void confirmMotor(String raw,String chosen) {
        if(raw!=null && chosen!=null && adaptive()
                && decoder.motor.observe(Prefs.getLayout(this),raw,chosen,keyInterval)) decoder.saveMotor(this);
    }

    private boolean matchesEditor(InputConnection ic, String suffix) {
        if (expectedSelEnd < suffix.length()) return false;
        SurroundingText text = ic.getSurroundingText(suffix.length(), 0, 0);
        if (text == null || text.getSelectionStart() != text.getSelectionEnd()) return false;
        int end = text.getSelectionStart();
        if (text.getOffset() >= 0 && text.getOffset() + end != expectedSelEnd) return false;
        return end >= suffix.length() && text.getText().subSequence(end - suffix.length(), end).toString().equals(suffix);
    }

    private Edit candidate(String left, String raw, String target, String anchor, ContextDecision hold,
                           boolean auto, boolean preview) {
        if (target == null || raw.equals(target)) return null;
        String key = mayLearn() && (!preview || decoder.hasRefusals())
                ? GlideDecoder.refusalKey(left, raw, target) : null;
        int penalty = key == null ? 0 : decoder.refusalPenalty(key);
        // One refusal changes automatic replacement to a suggestion. Repeated refusals
        // also stop promoting the suggestion, until the user resets learning.
        if (penalty >= 4) return null;
        return new Edit(raw, target, key, anchor, auto && penalty == 0 && Prefs.getProfile(this)!=0, hold);
    }

    private Edit decide(SentenceCtx ctx, String typed, boolean end, boolean preview) {
        if(Prefs.getInputScriptMode(this)!=CjkEngine.SCRIPT_LATIN) return null;
        boolean enabled = transformsAllowed && !isSensitiveField && Prefs.getAutoCorrect(this);
        if(enabled && shortcutsAllowed && Prefs.isUserUnlocked(this) && typed.length()>=2) {
            String expansion=Polyglot.expand(Prefs.getShortcuts(this),typed);
            if(expansion!=null && !decoder.isPersonal(typed)) {
                if(!decoder.allowShortcut(typed,!preview)) return null;
                return new Edit(typed,expansion,null,"",Prefs.getProfile(this)!=0,null);
            }
        }
        String fix = resolveAutoReplacement(typed, ctx, !preview);
        if (!enabled) return fix == null ? null : new Edit(typed, fix, null, "", true, null);
        String current = fix == null ? typed : fix;
        ContextDecision pending = pendingDecision;
        if (pending != null && !decoder.isPersonal(typed)
                && pending.position + typed.length() == expectedSelEnd && ctx.singleSpaceBeforeCurrent) {
            String group = pending.raw + " " + typed;
            if (!end && pending.canExtend(typed)) {
                ContextDecision extended = pending.extend(typed);
                return candidate(pending.left, group, extended.alternative, pending.anchor, extended, false, preview);
            }
            boolean inf = false;
            if (pending.wantsInfinitive()) {
                // Check the morphologically plausible reading under the alternative auxiliary.
                String form = pending.isAuxiliary() ? decoder.autoCorrectWord(typed, pending.extended ? "dû" : ctx.prev2,
                        pending.extended ? ctx.prev1 : "dû", false, false) : null;
                if (form != null && decoder.plausibleInfinitiveEdit(typed, form)) current = form;
                inf = decoder.isFrenchInfinitive(current);
            }
            if (pending.wins(current, false, inf)) {
                return candidate(pending.left, group, pending.alternative + " " + current,
                        pending.anchor, null, true, preview);
            }
        }
        // Only revisit a previous token physically entered in this uninterrupted editing session.
        boolean pair = ctx.singleSpaceBeforeCurrent && !ctx.prev1.isEmpty()
                && previousEnd >= 0 && previousEnd + typed.length() == expectedSelEnd
                && ctx.prev1.equals(previousWord) && current.indexOf(' ') < 0;
        if (pair) {
            String retro = decoder.retroCorrectTwoWords(ctx.prev2, ctx.prev1, current, ctx.prev1AtSentenceStart, !preview);
            if (retro != null) {
                String raw = ctx.prev1 + " " + typed;
                String first = ctx.prev1.toLowerCase(Locale.ROOT);
                if (first.equals("your") || first.equals("its") || first.equals("their")) {
                    String anchor = ctx.prev2.isEmpty() ? "" : ctx.prev2 + " ";
                    ContextDecision d = new ContextDecision(raw, retro, ctx.prev2, expectedSelEnd + 1, anchor);
                    return candidate(ctx.prev2, raw, retro, anchor, end ? null : d, d.wins("", end, false), preview);
                }
                return candidate(ctx.prev2, raw, retro, "", null, true, preview);
            }
        }
        if (fix == null && "la".equalsIgnoreCase(typed) && !decoder.isPersonal(typed)) {
            fix = decoder.checkClauseFinalUpgrade(typed, ctx.prev2, ctx.prev1);
        }
        if(fix==null && Prefs.getProfile(this)==2 && !decoder.isPersonal(typed)
                && !Polyglot.protectedToken(typed)) {
            fix=decoder.extraCorrection(typed,ctx.prev2,ctx.prev1,ctx.atSentenceStart);
        }
        if (fix == null || fix.equals(typed)) return null;
        boolean ambiguous = ("du".equalsIgnoreCase(typed) && "dû".equalsIgnoreCase(fix))
                || ("sur".equalsIgnoreCase(typed) && "sûr".equalsIgnoreCase(fix) && !"oui".equalsIgnoreCase(ctx.prev2))
                || ("la".equalsIgnoreCase(typed) && "là".equalsIgnoreCase(fix))
                || ("ou".equalsIgnoreCase(typed) && "où".equalsIgnoreCase(fix) && "pas".equalsIgnoreCase(ctx.prev1));
        String left = (ctx.prev2 + " " + ctx.prev1).trim();
        if (ambiguous) {
            String anchor = left + " ";
            ContextDecision d = new ContextDecision(typed, fix, left, expectedSelEnd + 1, anchor);
            return candidate(left, typed, fix, anchor, end ? null : d, d.wins("", end, false), preview);
        }
        return candidate(left, typed, fix, "", null, true, preview);
    }

    private boolean applyEdit(InputConnection ic, Edit edit, String delimiter, boolean explicit) {
        ic.beginBatchEdit();
        try {
            if (!matchesEditor(ic, edit.anchor + edit.raw)) return false;
            if (!ic.deleteSurroundingText(edit.raw.length(), 0)) return false;
            expectedSelEnd -= edit.raw.length();
            String committed = edit.target + delimiter;
            if (!ic.commitText(committed, 1)) {
                commitTextTracked(ic, edit.raw);
                return false;
            }
            expectedSelEnd += committed.length();
            if (!delimiter.isEmpty() && Prefs.getAutoCorrect(this)) {
                lastAutoCorrectedRaw = edit.raw;
                lastAutoCorrectedCommitted = committed;
                undoAnchor = edit.anchor;
                lastRefusalKey = edit.key;
            }
            explicitPick = explicit;
            return true;
        } finally {
            ic.endBatchEdit();
        }
    }

    private boolean commitAutoCorrectedBoundary(InputConnection ic, SentenceCtx ctx, String typed, String delimiter) {
        Edit edit = decide(ctx, typed, !" ".equals(delimiter), false);
        pendingDecision = null;
        previousEnd = -1;
        previousWord = "";
        if (edit != null && edit.automatic && applyEdit(ic, edit, delimiter, false)) {
            if (" ".equals(delimiter)) {
                previousEnd = expectedSelEnd;
                previousWord = edit.target.substring(edit.target.lastIndexOf(' ') + 1);
            }
            SentenceCtx base = ctx;
            if (edit.raw.indexOf(' ') >= 0) {
                base = new SentenceCtx("", edit.raw.indexOf(' ') == edit.raw.lastIndexOf(' ') ? ctx.prev2 : "",
                        ctx.prev1AtSentenceStart, true, false);
            }
            if (lastAutoCorrectedRaw != null) {
                learnAfterEdit = base;
                learnTarget = edit.target;
            } else recordLearningIfAllowed(base, edit.target);
            return true;
        }
        if (" ".equals(delimiter) && expectedSelEnd >= 0) {
            previousEnd = expectedSelEnd + 1;
            previousWord = typed;
            if (edit != null && edit.hold != null && matchesEditor(ic, edit.anchor + edit.raw)) {
                pendingDecision = edit.hold;
                commitTextTracked(ic, delimiter);
                return true; // Don't learn an unresolved reading.
            }
        }
        return false;
    }

    /** Punctuation or double-space immediately after an unresolved word. */
    private boolean finishPendingClause(InputConnection ic, String delimiter) {
        ContextDecision d = pendingDecision;
        if (d == null || d.position != expectedSelEnd || !transformsAllowed || isSensitiveField
                || !Prefs.getAutoCorrect(this) || !d.wins("", true, false)) return false;
        Edit edit = candidate(d.left, d.raw, d.alternative, d.anchor, null, true, false);
        if (edit == null || !edit.automatic) return false;
        Edit spaced = new Edit(d.raw + " ", d.alternative, edit.key, d.anchor, true, null);
        cancelRevision();
        if (!applyEdit(ic, spaced, delimiter, false)) return false;
        if (!delimiter.isEmpty()) lastAutoCorrectedRaw = d.raw;
        return true;
    }

    private void commitPunctuationWithOptionalAutoCorrect(InputConnection ic, String sym) {
        boolean spanish=(!isSensitiveField && transformsAllowed && Prefs.getSpanishMarks(this)
                && Prefs.getEnabledLangsMask(this)==Prefs.LANG_ES && (sym.equals("?") || sym.equals("!"))
                && spanishStart && expectedSelEnd>0 && expectedSelEnd<120);
        commitPunctuationBody(ic,sym);
        if(spanish && expectedSelEnd>1) {
            CharSequence full=ic.getTextBeforeCursor(expectedSelEnd,0);
            if(full!=null && full.length()==expectedSelEnd && full.toString().endsWith(sym)
                    && full.subSequence(0,full.length()-1).toString().matches("[\\p{L} ,'-]+")) {
                String raw=full.toString();
                String open=sym.equals("?") ? "¿" : "¡";
                String original=raw.substring(0,raw.length()-1);
                if(lastAutoCorrectedCommitted!=null && raw.endsWith(lastAutoCorrectedCommitted))
                    original=raw.substring(0,raw.length()-lastAutoCorrectedCommitted.length())+lastAutoCorrectedRaw;
                if(applyEdit(ic,new Edit(raw,open+raw,null,"",false,null),"",false)) {
                    lastAutoCorrectedRaw=original;
                    lastAutoCorrectedCommitted=open+raw;
                    undoAnchor="";
                }
            }
        }
        spanishStart=false;
    }

    private void commitPunctuationBody(InputConnection ic,String sym) {
        forgetUndo();
        if (currentWord.length() == 0 && isAutoCorrectPunctuation(sym) && finishPendingClause(ic, sym)) return;
        // Remove only the separator this IME just emitted, never pasted whitespace.
        if(currentWord.length()==0 && transformsAllowed && !isSensitiveField && previousEnd==expectedSelEnd
                && previousEnd>0 && !previousWord.isEmpty() && (",".equals(sym) || ".".equals(sym))
                && matchesEditor(ic,previousWord+" ")) {
            Edit punctuation=new Edit(" ",sym,null,previousWord,false,null);
            if(applyEdit(ic,punctuation,"",false)) {
                cancelRevision();
                lastInsertWasAutoGlide=false;
                return;
            }
        }
        if (sym != null && sym.length() == 1 && isIntraWordConnector(sym.charAt(0))
                && predictionsAllowed && !isSensitiveField && currentWord.length() > 0) {
            commitTextTracked(ic, sym);
            currentWord.append(sym.charAt(0));
            lastInsertWasAutoGlide = false;
            return;
        }
        if (Prefs.getAutoCorrect(this) && transformsAllowed && !isSensitiveField
                && currentWord.length() >= 1 && isAutoCorrectPunctuation(sym)) {
            SentenceCtx ctx = readSentenceContext();
            String typed = currentWord.toString();
            if (commitAutoCorrectedBoundary(ic, ctx, typed, sym)) {
                currentWord.setLength(0);
                lastInsertWasAutoGlide = false;
                return;
            }
            recordLearningIfAllowed(ctx, typed);
        }
        cancelRevision();
        commitTextTracked(ic, sym);
        currentWord.setLength(0);
        lastInsertWasAutoGlide = false;
    }

    @Override
    public void onFnKey(int linuxScanCode) {
        if (!editorActive) return;
        deletedChunks.clear();
        forgetUndo();
        char sym = PassportLayout.symForScanCode(
                linuxScanCode, 0, Prefs.getLayout(this), IpcClient.get().getDaemonSwapYz());
        if (sym == 0) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) {
            if (lastInsertWasAutoGlide && Character.isDigit(sym)) {
                commitTextTracked(ic, " ");
            }
            lastInsertWasAutoGlide = false;
            commitPunctuationWithOptionalAutoCorrect(ic, String.valueOf(sym));
            hapticTick(8);
            refreshPredictions();
        }
    }

    // --- Side Mute Button Ctrl Shortcuts (Mute + C/V/X/A/Z/Y) ---

    @Override
    public void onCtrlAction(char key) {
        if (!editorActive) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;

        int actionId = 0;
        int toastRes = 0;
        switch (key) {
            case 'c': actionId = android.R.id.copy;      toastRes = R.string.toast_copied; break;
            case 'v': actionId = android.R.id.paste;     toastRes = R.string.toast_pasted; break;
            case 'x': actionId = android.R.id.cut;       toastRes = R.string.toast_cut; break;
            case 'a': actionId = android.R.id.selectAll; toastRes = R.string.toast_select_all; break;
            case 'z': actionId = android.R.id.undo;      toastRes = R.string.toast_undo; break;
            case 'y': actionId = android.R.id.redo;      toastRes = R.string.toast_redo; break;
        }
        if (actionId != 0) {
            clearAutoCorrectUndo();
            ic.performContextMenuAction(actionId);
            currentWord.setLength(0);
            deletedChunks.clear();
            expectedSelEnd = -1;
            lastInsertWasAutoGlide = false;
            hapticTick(14);
            if (hudView != null && toastRes != 0) {
                hudView.showToastPill(getString(toastRes), 1000);
            }
        }
    }

    @Override
    public void onSpeedKey(char key, boolean fromHold) {
        if (editorActive) return;
        if (!P26AccessibilityService.isRunning()) {
            SpeedKeyRunner.execute(this, key);
        }
    }

    // --- Glide & BB10 Gestures ---
    private void invalidateStroke() {
        activeGlideSeq++;
        previews.getQueue().clear();
        if(previewRequested && hudView!=null)hudView.removeCallbacks(previewFrame);
        previewRequested=false;
        glideCount=0;
        strokeContext=null;
        strokeEditor=null;
        strokePrefix=strokeAnchor=null;
    }
    private boolean strokeValid() {
        return editorActive && glideAllowed && !isSensitiveField && glideCount>0 &&
                strokeEditor!=null && strokeEditor==getCurrentInputConnection() &&
                strokePosition==expectedSelEnd && strokePrefix.contentEquals(currentWord);
    }


    @Override
    public void onGlideStart(int x, int y) {
        if (hudView!=null && hudView.isEmojiSearch())return;
        if (!editorActive || !glideAllowed || isSensitiveField) return;
        deletedChunks.clear();
        int kw = IpcClient.get().getKbdW();
        int kh = IpcClient.get().getKbdH();
        invalidateStroke();
        strokeEditor=getCurrentInputConnection();
        if(strokeEditor==null)return;
        acceptSwipe(strokeEditor,true);
        lastLiveDecodeMs=0;
        strokePrefix=currentWord.toString();
        strokePosition=expectedSelEnd;
        CharSequence prior=strokeEditor.getTextBeforeCursor(Math.max(72,strokePrefix.length()),0);
        if(prior==null || !prior.toString().endsWith(strokePrefix)) {invalidateStroke();return;}
        int keep=Math.max(24,strokePrefix.length());
        strokeAnchor=prior.subSequence(Math.max(0,prior.length()-keep),prior.length()).toString();
        strokeContext=predictionsAllowed?sentenceContext(prior,true):EMPTY_CTX;
        glideCount = 1;
        liveCount=0;
        gestureTrace.start(PassportLayout.toIsoX(x,kw),PassportLayout.toIsoY(y,kw,kh));
        if (hudView != null) {
            hudView.setSymbolsMode(false);
            hudView.beginTrail(x / (float) Math.max(1, kw), y / (float) Math.max(1, kh));
        }
    }

    @Override
    public void onGlideMove(int x, int y, int dtMs) {
        if (!editorActive || !glideAllowed || isSensitiveField || glideCount <= 0) return;
        int kw = IpcClient.get().getKbdW();
        int kh = IpcClient.get().getKbdH();
        float ix = PassportLayout.toIsoX(x, kw);
        float iy = PassportLayout.toIsoY(y, kw, kh);

        gestureTrace.move(ix,iy,dtMs);
        glideCount=gestureTrace.count;
        if (hudView != null) {
            hudView.addTrailPoint(x / (float) Math.max(1, kw), y / (float) Math.max(1, kh));
            if(glideCount>=5 && liveCount!=glideCount && !previewRequested){
                previewRequested=true;
                hudView.postOnAnimation(previewFrame);
            }
        }
    }

    private void previewOnFrame() {
        previewRequested=false;
        if(!strokeValid() || hudView==null || glideCount==liveCount)return;
        long now=SystemClock.elapsedRealtime();
        if(now-lastLiveDecodeMs<14){
            previewRequested=true;
            hudView.postOnAnimation(previewFrame);
            return;
        }
        lastLiveDecodeMs=now;
        liveCount=glideCount;
        final int seq=activeGlideSeq,ticket=++previewTicket;
        final SentenceCtx ctx=strokeContext;
        final boolean adjust=adaptive(), personal=mayLearn();
        synchronized(queuedTrace){queuedTrace.copyFrom(gestureTrace);}
        previews.execute(()->{
            synchronized(queuedTrace){
                if(seq!=activeGlideSeq || ticket!=previewTicket)return;
                liveTrace.copyFrom(queuedTrace);
            }
            List<String> live=decoder.decodeInContext(liveTrace,ctx.prev2,ctx.prev1,ctx.history,adjust,personal);
            if(!live.isEmpty() && seq==activeGlideSeq && ticket==previewTicket)
                clipHandler.post(()->{
                    if(seq==activeGlideSeq && ticket==previewTicket && strokeValid() && hudView!=null)
                        hudView.setGlideCandidates(live);
                });
        });
    }

    @Override
    public void onGlideEnd(int x, int y) { onGlideEnd(x,y,false); }

    @Override
    public void onGlideEnd(int x,int y,boolean guarded) {
        // Final decoding takes priority and never waits behind preview work.
        if(!strokeValid() || !matchesEditor(strokeEditor,strokeAnchor)) {
            onGlideCancel();
            return;
        }
        int kw=IpcClient.get().getKbdW(),kh=IpcClient.get().getKbdH();
        gestureTrace.finish(PassportLayout.toIsoX(x,kw),PassportLayout.toIsoY(y,kw,kh));
        SentenceCtx ctx=strokeContext;
        boolean partial=!strokePrefix.isEmpty();
        String anchor=strokeAnchor.substring(0,strokeAnchor.length()-strokePrefix.length());
        invalidateStroke();
        List<String> top3=decoder.decodeInContext(gestureTrace,ctx.prev2,ctx.prev1,ctx.history,adaptive(),mayLearn());
        if(hudView!=null)hudView.clearTrail();
        confirmableTrace=false;
        if(top3.isEmpty() || (guarded && (partial || !decoder.confidentGlide()))) {
            refreshPredictions();
            return;
        }
        cancelFlick();
        if(hudView!=null)hudView.setGlideCandidates(top3);
        String best=hudView!=null?hudView.getCandidateAt(1):top3.get(0);
        if(!commitGlidedWord(best,ctx,anchor)) {refreshPredictions();return;}
        if(predictionsAllowed && learningAllowed && top3.size()==3 && decoder.clearGlide())
            offerFollowing(ctx,best,top3);
        confirmableTrace=adaptive();
        if(confirmableTrace) {
            traceRight=gestureTrace.x[gestureTrace.count-1]>=gestureTrace.x[0];
            traceStartX=gestureTrace.x[0];
            traceStartY=gestureTrace.y[0];
            traceEndX=gestureTrace.x[gestureTrace.count-1];
            traceEndY=gestureTrace.y[gestureTrace.count-1];
        }
        hapticTick(10);
    }

    @Override
    public void onGlideCancel() {
        invalidateStroke();
        if(hudView!=null) {
            hudView.clearTrail();
            if(editorActive && !isSensitiveField)refreshPredictions();
        }
    }

    private void cancelFlick() {
        clipHandler.removeCallbacks(expireFlick);
        if(flickWords!=null && hudView!=null)hudView.pinPhysicalWords(null);
        flickWords=null;
        flickEdit=null;
        flickPrefix=flickClip=null;
        flickId=0;
    }

    @Override
    public void onFlickStart(int token) {
        cancelFlick();
        if(token<=0 || !editorActive || isSensitiveField || hudView==null)return;
        flickId=token;
        clipHandler.postDelayed(expireFlick,500);
        flickDeadline=SystemClock.elapsedRealtime()+500;
        flickPrefix=currentWord.toString();
        flickPosition=expectedSelEnd;
        flickSymbols=hudView.isSymbolsMode() || hudView.isEmojiMode();
        flickClip=hudView.hasClipboardChip()?hudView.getClipboardFullText():null;
        flickEdit=hudEdit;
        flickWords=new String[]{hudView.getCandidateAt(0),hudView.getCandidateAt(1),hudView.getCandidateAt(2)};
        hudView.pinPhysicalWords(flickWords);
    }

    @Override
    public void onFlickEnd(int token,int column) {
        if(token!=flickId || flickWords==null)return;
        try {
            if(!editorActive || isSensitiveField || hudView==null || column<0 || column>2 ||
                    SystemClock.elapsedRealtime()>flickDeadline || expectedSelEnd!=flickPosition ||
                    !flickPrefix.contentEquals(currentWord) ||
                    flickSymbols!=(hudView.isSymbolsMode() || hudView.isEmojiMode()))return;
            if(flickSymbols) {onFlickUp(column);return;}
            if(!predictionsAllowed)return;
            InputConnection ic=getCurrentInputConnection();
            if(ic==null || !matchesEditor(ic,flickPrefix))return;
            if(column==0 && (flickClip!=null || hudView.hasClipboardChip())) {
                if(flickClip!=null && flickClip.equals(hudView.getClipboardFullText()))
                    onPasteClipboard(flickClip);
                return;
            }
            hudEdit=flickEdit;
            onPickPrediction(column,flickWords[column]);
        } finally {cancelFlick();}
    }

    @Override
    public void onFlickUp(int column) {
        if (!editorActive || hudView == null || column<0 || column>2) return;
        if (hudView.isEmojiMode() || (hudView.isSymbolsMode() && !isNumericOnly)) {
            hudView.setSymbolsMode(false);
            hapticTick(10);
            return;
        }
        if (isSensitiveField || !predictionsAllowed) return;
        if (column == 0 && hudView.hasClipboardChip()) {
            onPasteClipboard(hudView.getClipboardFullText());
            return;
        }
        String picked = hudView.getCandidateAt(column);
        if (!picked.isEmpty()) {
            onPickPrediction(column, picked);
        }
    }

    @Override
    public void onPasteClipboard(String ignoredViewCopy) {
        if (!editorActive || isSensitiveField || !isCachedClipboardValid()) {
            clearCachedClipboard();
            return;
        }
        String toPaste = recentClipText;
        clearCachedClipboard();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || toPaste == null || toPaste.isEmpty()) return;
        commitTextTracked(ic, toPaste);
        currentWord.setLength(0);
        hangulComposer.reset();
        deletedChunks.clear();
        clearAutoCorrectUndo();
        lastInsertWasAutoGlide = false;
        if (hudView != null) {
            hudView.showToastPill(getString(R.string.toast_pasted_clip), 900);
        }
        hapticTick(14);
        refreshPredictions();
    }

    @Override
    public void onToggleSymbols() {
        if (!editorActive || hudView == null) return;
        heldLetterId = -1;
        lastShiftTapAt = 0;
        hudView.setSymbolsMode(!hudView.isSymbolsMode());
        if (isNumericOnly && hudView.isSymbolsMode()) hudView.setSymbolPage(SymbolPalette.NUMBERS);
        hapticTick(14);
    }

    @Override
    public void onWordDeleteStep(int delta) {
        clearAutoCorrectUndo();
        if (!editorActive) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;

        if (delta < 0) {
            CharSequence before = ic.getTextBeforeCursor(64, 0);
            if (before == null || before.length() == 0) return;
            int len = before.length();
            int i = len;
            while (i > 0) {
                int cp = Character.codePointBefore(before, i);
                if (!Character.isWhitespace(cp)) break;
                i -= Character.charCount(cp);
            }
            if (i > 0) {
                int firstCp = Character.codePointBefore(before, i);
                if (CjkEngine.isHanzi(firstCp) || CjkEngine.isKana(firstCp)) {
                    // Unspaced Chinese/Japanese: delete up to 2 characters (~1 compound word) per step
                    int cjkDeleted = 0;
                    while (i > 0 && cjkDeleted < 2) {
                        int cp = Character.codePointBefore(before, i);
                        if (CjkEngine.isHanzi(cp) || CjkEngine.isKana(cp)) {
                            i -= Character.charCount(cp);
                            cjkDeleted++;
                        } else {
                            break;
                        }
                    }
                } else if (Character.isLetterOrDigit(firstCp)) {
                    while (i > 0) {
                        int cp = Character.codePointBefore(before, i);
                        if ((Character.isLetterOrDigit(cp) && !CjkEngine.isHanzi(cp) && !CjkEngine.isKana(cp))
                                || cp == '\'' || cp == '’') {
                            i -= Character.charCount(cp);
                        } else {
                            break;
                        }
                    }
                } else {
                    i -= clusterLength(before, i);
                }
            }
            int delCount = len - i;
            if (delCount > 0) {
                CharSequence chunk = before.subSequence(i, len);
                if (!isSensitiveField) {
                    deletedChunks.push(chunk);
                } else {
                    deletedChunks.clear();
                }
                deleteBeforeCursorTracked(ic, delCount);
                currentWord.setLength(0);
                lastInsertWasAutoGlide = false;
                hapticTick(15);
                updateAutoShiftFromCursor();
                refreshPredictions();
            }
        } else if (delta > 0 && !isSensitiveField && !deletedChunks.isEmpty()) {
            CharSequence restore = deletedChunks.pop();
            commitTextTracked(ic, restore);
            hapticTick(10);
            refreshPredictions();
        }
    }

    @Override
    public void onWordDeleteEnd() {
        deletedChunks.clear();
    }

    @Override
    public void onModeChanged(int overrideMode, int profile) {
        P26TileService.requestTileSync(this);
        if (hudView != null) {
            int[] resIds = {
                R.string.toast_mode_auto,
                R.string.toast_mode_scroll,
                R.string.toast_mode_mouse,
                R.string.toast_mode_dpad,
                R.string.toast_mode_media
            };
            String label = getString((overrideMode >= 0 && overrideMode < resIds.length)
                    ? resIds[overrideMode] : R.string.toast_mode_updated);
            hudView.showToastPill(label, 1400);
        }
    }

    @Override
    public void onPickPrediction(int column, String word) {
        if (!editorActive || !predictionsAllowed || isSensitiveField) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || word == null || word.isEmpty()) return;

        String replaced=currentWord.toString();
        if(swipeOriginal!=null){appendAfterSwipe(ic,word);return;}
        if(swipeChoice!=null)acceptSwipe(ic,true);
        if(swipeWord!=null) {
            pickSwipe(ic,word);
            return;
        }
        confirmableTrace=false;
        if (column == 1 && hudEdit != null && word.equalsIgnoreCase(hudEdit.target)) {
            Edit chosen = hudEdit;
            boolean afterSpace = currentWord.length() == 0;
            clearAutoCorrectUndo();
            if (afterSpace) chosen = new Edit(chosen.raw + " ", chosen.target, chosen.key, chosen.anchor, false, null);
            if (transformsAllowed && Prefs.getAutoCorrect(this) && applyEdit(ic, chosen, " ", true)) {
                if (afterSpace) lastAutoCorrectedRaw = chosen.raw.substring(0, chosen.raw.length() - 1);
                currentWord.setLength(0);
                consumeOneShotShift();
                hapticTick(12);
            }
            refreshPredictions();
            return;
        }
        deletedChunks.clear();
        clearAutoCorrectUndo();
        ic.beginBatchEdit();
        if (currentWord.length() > 0) {
            String expected = currentWord.toString();
            currentWord.setLength(0);
            if (!replaceMatchingCurrentWordBeforeCursor(ic, expected)) {
                ic.endBatchEdit();
                expectedSelEnd = -1;
                refreshPredictions();
                return;
            }
        }
        SentenceCtx ctx = readSentenceContext();
        boolean addSpace = CjkEngine.needsTrailingSpace(word);
        commitTextTracked(ic, addSpace ? (word + " ") : word);
        ic.endBatchEdit();

        hangulComposer.reset();
        if(transformsAllowed) {
            lastAutoCorrectedCommitted=word+(addSpace ? " " : "");
            lastAutoCorrectedRaw=replaced;
            undoAnchor="";
            lastRefusalKey=mayLearn() ? GlideDecoder.refusalKey(ctx.prev1,replaced,word) : null;
            learnAfterEdit=ctx;
            learnTarget=word;
            explicitPick=true;
        } else recordLearningIfAllowed(ctx,word);

        lastInsertWasAutoGlide = false;
        consumeOneShotShift();
        hapticTick(12);
        refreshPredictions();
    }

    // Build the next context from the verified stroke anchor. No extra
    // InputConnection round trip at lift. Keep both choices reversible.
    private void offerFollowing(SentenceCtx ctx,String best,List<String> top3) {
        if(hudView==null || best.isEmpty() || best.indexOf(' ')>=0)return;
        SentenceCtx next=new SentenceCtx(ctx.atSentenceStart?"":ctx.prev1,best,false,ctx.atSentenceStart,true);
        next.history=ctx.atSentenceStart||ctx.history.isEmpty()?best:ctx.history+" "+best;
        List<String> following=decoder.predictNextWords(next.prev2,next.prev1,false,next.history,false,mayLearn());
        if(following.size()!=3)return;
        swipeOriginal=new java.util.ArrayList<>(top3);
        swipeFollowing=next;
        hudEdit=null;
        hudView.setAutoCorrectArmed(false);
        hudView.setCandidates(following);
        hudView.setPostSwipe(true);
    }

    @Override public boolean onSwipeAlternatives() {
        if(swipeOriginal==null)return false;
        if(hudView==null || flickWords!=null || !editorActive || isSensitiveField ||
                !predictionsAllowed || swipeEditor!=getCurrentInputConnection() ||
                swipePosition!=expectedSelEnd || !matchesEditor(swipeEditor,swipeAnchor+swipeWord)) {
            forgetSwipe();
            return true;
        }
        hudView.setPostSwipe(false);
        hudView.setGlideCandidates(swipeOriginal);
        swipeOriginal=null;
        swipeFollowing=null;
        hapticTick(8);
        return true;
    }

    private void appendAfterSwipe(InputConnection ic,String word) {
        String priorWord=swipeWord,priorAnchor=swipeAnchor;
        String anchor=priorAnchor+priorWord;
        if(ic!=swipeEditor || swipePosition!=expectedSelEnd || currentWord.length()!=0
                || !matchesEditor(ic,anchor)) {
            forgetSwipe();
            refreshPredictions();
            return;
        }
        SentenceCtx context=swipeFollowing;
        String suffix=(lastInsertWasAutoGlide?" ":"")+word+(CjkEngine.needsTrailingSpace(word)?" ":"");
        acceptSwipe(ic,true);
        clearAutoCorrectUndo();
        if(!commitTextTracked(ic,suffix)){refreshPredictions();return;}
        if(transformsAllowed) {
            lastAutoCorrectedCommitted=priorWord+suffix;
            lastAutoCorrectedRaw=priorWord;
            undoAnchor=priorAnchor;
            learnAfterEdit=context;
            learnTarget=word;
            lastRefusalKey=mayLearn()?GlideDecoder.refusalKey(context.prev1,"",word):null;
            explicitPick=true;
            undoSwipe=true;
        }
        lastInsertWasAutoGlide=false;
        consumeOneShotShift();
        hapticTick(10);
        refreshPredictions();
    }

    private void pickSwipe(InputConnection ic,String word) {
        String old=swipeWord,anchor=swipeAnchor;
        SentenceCtx ctx=swipeSentence;
        boolean valid=ic==swipeEditor && expectedSelEnd==swipePosition && currentWord.length()==0;
        boolean motor=confirmableTrace && adaptive();
        clearAutoCorrectUndo();
        lastInsertWasAutoGlide=false;
        String suffix=CjkEngine.needsTrailingSpace(word)?" ":"";
        if(!valid || !applyEdit(ic,new Edit(old,word,null,anchor,false,null),suffix,true)) {
            refreshPredictions();
            return;
        }
        // Defer both positive and negative feedback. An immediate Backspace
        // cancels the choice, including the motor and language observations.
        swipeWord=old;
        swipeAnchor=anchor;
        swipeSentence=ctx;
        swipeEditor=ic;
        swipeChoice=word;
        swipePosition=expectedSelEnd;
        confirmableTrace=motor;
        undoSwipe=true;
        lastAutoCorrectedRaw=old;
        lastAutoCorrectedCommitted=word+suffix;
        lastRefusalKey=null;
        undoAnchor=anchor;
        hangulComposer.reset();
        consumeOneShotShift();
        hapticTick(12);
        refreshPredictions();
    }

    private boolean commitGlidedWord(String word,SentenceCtx ctx,String before) {
        if (!editorActive || !glideAllowed || isSensitiveField) return false;
        InputConnection ic=getCurrentInputConnection();
        if(ic==null || word==null || word.isEmpty())return false;
        deletedChunks.clear();
        clearAutoCorrectUndo();
        boolean space=CjkEngine.needsTrailingSpace(word);
        boolean leading=false;
        if(space && !before.isEmpty()) {
            int cp=before.codePointBefore(before.length());
            leading=!Character.isWhitespace(cp) && !CjkEngine.isHanzi(cp) && !CjkEngine.isKana(cp)
                    && cp!=39 && cp!='’' && cp!='(' && cp!='[' && cp!='-';
        }
        String inserted=(leading?" ":"")+word;
        if(currentWord.length()>0) {
            String prefix=currentWord.toString();
            if(!applyEdit(ic,new Edit(prefix,inserted,null,before,false,null),"",false))return false;
            currentWord.setLength(0);
        } else if(!commitTextTracked(ic,inserted))return false;
        // The editor and cursor were checked at lift. Reuse the pre-stroke
        // text instead of asking the application twice more on the UI thread.
        swipeWord=word;
        swipeAnchor=before+(leading?" ":"");
        swipePosition=expectedSelEnd;
        swipeEditor=ic;
        swipeSentence=ctx;
        if(hudView!=null)hudView.clearClipboardChip();
        lastInsertWasAutoGlide=space;
        consumeOneShotShift();
        return true;
    }

    @Override
    public void onToggleShift() {
        if (hudView == null) return;
        long now = SystemClock.uptimeMillis();
        boolean twice = lastShiftTapAt != 0 && now - lastShiftTapAt <= 400;
        boolean locked = hudView.getShiftState() == HudCandidateView.SHIFT_CAPS;
        lastShiftTapAt = (twice || locked) ? 0 : now;
        setManualShift(twice ? HudCandidateView.SHIFT_CAPS :
                hudView.getShiftState() == HudCandidateView.SHIFT_OFF
                        ? HudCandidateView.SHIFT_ONCE : HudCandidateView.SHIFT_OFF);
    }

    @Override
    public void onHoldShift() {
        if (hudView == null) return;
        lastShiftTapAt = 0;
        setManualShift(hudView.getShiftState() == HudCandidateView.SHIFT_CAPS
                ? HudCandidateView.SHIFT_OFF : HudCandidateView.SHIFT_CAPS);
    }

    private void setManualShift(int next) {
        heldLetterId = -1;
        hudView.setShiftState(next);
        IpcClient.get().sendShift(next != HudCandidateView.SHIFT_OFF);
        IpcClient.get().sendLed(next == HudCandidateView.SHIFT_CAPS ? 220 : 60);
        refreshPredictions();
        hapticTick(10);
    }

    @Override
    public void onShowImePicker() {
        hapticTick(20);
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showInputMethodPicker();
    }

    // Both Android and the host JDK use extended grapheme boundaries for
    // flags, skin tone modifiers, variation selectors and ZWJ sequences.
    private static int clusterLength(CharSequence s, int end) {
        if (end == 0) return 0;
        if (s.charAt(end - 1) < 128) return 1;
        java.text.BreakIterator it = java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT);
        it.setText(s.subSequence(0, end).toString());
        int start = it.preceding(end);
        return start < 0 ? Character.charCount(Character.codePointBefore(s, end)) : end - start;
    }

    private boolean deleteCluster(InputConnection ic, boolean fromPalette) {
        CharSequence before = ic.getTextBeforeCursor(64, 0);
        if (!fromPalette && (before == null || before.length() == 0
                || before.charAt(before.length()-1) < 0x2000)) return false;
        CharSequence selected = ic.getSelectedText(0);
        boolean hasSelection = selected != null && selected.length() != 0;
        if (!fromPalette && hasSelection) return false;
        if (!hasSelection && (before == null || before.length() == 0)) return false;
        int length = hasSelection ? 0 : clusterLength(before, before.length());
        if (!fromPalette && length < 2) return false;
        if (hasSelection) {
            if (!commitTextTracked(ic, "")) return false;
            expectedSelEnd = -1;
        } else {
            if (!ic.deleteSurroundingText(length, 0)) return false;
            if (expectedSelEnd >= 0) expectedSelEnd = Math.max(0, expectedSelEnd - length);
        }
        finishEmojiEdit();
        return true;
    }

    @Override
    public void onEmojiBackspace() {
        InputConnection ic = getCurrentInputConnection();
        if (editorActive && emojiAllowed && ic != null) deleteCluster(ic, true);
    }

    @Override
    public boolean onInsertEmoji(String emoji) {
        if (!editorActive || !emojiAllowed || emoji == null || emoji.isEmpty()) return false;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || !commitTextTracked(ic, emoji)) return false;
        finishEmojiEdit();
        return true;
    }

    private void finishEmojiEdit() {
        heldLetterId = -1;
        lastShiftTapAt = lastSpaceKeyUpMs = 0;
        confirmableTrace = lastInsertWasAutoGlide = false;
        currentWord.setLength(0);
        hangulComposer.reset();
        deletedChunks.clear();
        cancelFlick();
        clearAutoCorrectUndo();
        updateAutoShiftFromCursor();
        refreshPredictions();
        hapticTick(8);
    }

    @Override
    public void onInsertSymbol(String sym) {
        InputConnection ic = getCurrentInputConnection();
        if (!editorActive || ic == null || sym == null || sym.isEmpty()) return;
        heldLetterId = -1;
        lastShiftTapAt = 0;
        deletedChunks.clear();
        int page = hudView != null && hudView.isSymbolsMode() ? hudView.getSymbolPage() : -1;
        if (page >= 0) hangulComposer.reset();
        boolean letter = SymbolPalette.letters(page) && Character.isLetter(sym.charAt(0));
        if (letter || page == SymbolPalette.CODE) {
            clearAutoCorrectUndo();
            if (letter && lastInsertWasAutoGlide) commitTextTracked(ic, " ");
            commitTextTracked(ic, sym);
            lastInsertWasAutoGlide = false;
            if (letter && predictionsAllowed && !isSensitiveField) currentWord.append(sym);
            else currentWord.setLength(0);
            if (letter) consumeOneShotShift();
        } else {
            commitPunctuationWithOptionalAutoCorrect(ic, sym);
        }
        if (page >= 0 && " ".equals(sym) && !isNumericOnly) hudView.setSymbolsMode(false);
        hapticTick(8);
        refreshPredictions();
    }

    private void consumeOneShotShift() {
        if (hudView != null && hudView.getShiftState() == HudCandidateView.SHIFT_ONCE) {
            hudView.setShiftState(HudCandidateView.SHIFT_OFF);
            IpcClient.get().sendShift(false);
        }
    }

    private void setOneShotShift() {
        if (!transformsAllowed || isSensitiveField) return;
        if (hudView != null && hudView.getShiftState() == HudCandidateView.SHIFT_OFF) {
            hudView.setShiftState(HudCandidateView.SHIFT_ONCE);
        }
    }

    private void updateAutoShiftFromCursor() {
        if (hudView == null || hudView.getShiftState() == HudCandidateView.SHIFT_CAPS) return;
        int activeScript = (!isSensitiveField && predictionsAllowed) ? Prefs.getInputScriptMode(this) : CjkEngine.SCRIPT_LATIN;
        if (!transformsAllowed || isSensitiveField || activeScript != CjkEngine.SCRIPT_LATIN) {
            if (hudView.getShiftState() == HudCandidateView.SHIFT_ONCE) {
                hudView.setShiftState(HudCandidateView.SHIFT_OFF);
                IpcClient.get().sendShift(false);
            }
            return;
        }
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence before = ic.getTextBeforeCursor(3, 0);
        if (before == null || before.length() == 0) {
            hudView.setShiftState(HudCandidateView.SHIFT_ONCE);
            return;
        }
        int i = before.length() - 1;
        while (i >= 0 && before.charAt(i) == ' ') i--;
        if (i < 0) {
            hudView.setShiftState(HudCandidateView.SHIFT_ONCE);
        } else {
            char last = before.charAt(i);
            if (last == '.' || last == '!' || last == '?' || last == '\n') {
                hudView.setShiftState(HudCandidateView.SHIFT_ONCE);
            }
        }
    }

    private static final class SentenceCtx {
        String history="";
        final String prev2;
        final String prev1;
        final boolean atSentenceStart;
        final boolean prev1AtSentenceStart;
        final boolean singleSpaceBeforeCurrent;

        SentenceCtx(String prev2, String prev1, boolean atSentenceStart,
                    boolean prev1AtSentenceStart, boolean singleSpaceBeforeCurrent) {
            this.prev2 = prev2;
            this.prev1 = prev1;
            this.atSentenceStart = atSentenceStart;
            this.prev1AtSentenceStart = prev1AtSentenceStart;
            this.singleSpaceBeforeCurrent = singleSpaceBeforeCurrent;
        }
    }

    private static boolean isWordTokenChar(char c) {
        return Character.isLetterOrDigit(c) || c == '\'' || c == '’' || c == '-';
    }

    private static boolean isSentenceBoundary(char c) {
        return c == '.' || c == '!' || c == '?' || c == '\n' || c == ';' || c == ':'
                || c == '。' || c == '！' || c == '？' || c == '；';
    }

    private SentenceCtx readSentenceContext() {
        if (!predictionsAllowed || isSensitiveField) return EMPTY_CTX;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return EMPTY_CTX;
        return sentenceContext(ic.getTextBeforeCursor(72,0),false);
    }

    // Typing uses up to eight tokens. Swipe shares the initial editor
    // snapshot with the anchor check and can use up to ten tokens.
    private SentenceCtx sentenceContext(CharSequence before,boolean swipe) {
        if (before == null || before.length() == 0) return EMPTY_CTX;

        int end = before.length();
        int cwLen = currentWord.length();
        if (cwLen > 0 && end >= cwLen) {
            String tail = before.subSequence(end - cwLen, end).toString();
            if (tail.equalsIgnoreCase(currentWord.toString())) {
                end -= cwLen;
            }
        }

        int afterPrev1Pos = end;
        while (end > 0 && (before.charAt(end - 1) == ' ' || before.charAt(end - 1) == '\t')) {
            end--;
        }
        boolean exactOneSpace = (afterPrev1Pos - end == 1) && (before.charAt(end) == ' ');
        if (end <= 0 || isSentenceBoundary(before.charAt(end - 1))) {
            return EMPTY_CTX;
        }

        // Unspaced Chinese / Japanese context: check last 2 chars or last 1 char so N-grams ("我" -> "们/是", "私" -> "は/の") fire!
        int lastCp = Character.codePointBefore(before, end);
        if (CjkEngine.isHanzi(lastCp) || CjkEngine.isKana(lastCp)) {
            int p1CharLen = Character.charCount(lastCp);
            if (end >= p1CharLen + 1) {
                int prevCp = Character.codePointBefore(before, end - p1CharLen);
                if (CjkEngine.isHanzi(prevCp) || CjkEngine.isKana(prevCp)) {
                    String twoChar = before.subSequence(end - p1CharLen - Character.charCount(prevCp), end).toString();
                    String oneChar = before.subSequence(end - p1CharLen, end).toString();
                    SentenceCtx result=new SentenceCtx(oneChar,twoChar,false,false,false);
                    int start=end;
                    for(int i=0;i<14 && start>0;i++) {
                        int cp=Character.codePointBefore(before,start);
                        if(!CjkEngine.isHanzi(cp) && !CjkEngine.isKana(cp))break;
                        start-=Character.charCount(cp);
                    }
                    result.history=before.subSequence(start,end).toString();
                    return result;
                }
            }
            return new SentenceCtx("", before.subSequence(end - p1CharLen, end).toString(), false, false, false);
        }

        int w1End = end;
        while (end > 0 && isWordTokenChar(before.charAt(end - 1))) {
            end--;
        }
        String prev1 = (end < w1End) ? before.subSequence(end, w1End).toString() : "";
        if (prev1.isEmpty()) return new SentenceCtx("", "", false, false, false);

        while (end > 0 && (before.charAt(end - 1) == ' ' || before.charAt(end - 1) == '\t')) {
            end--;
        }
        if (end <= 0 || isSentenceBoundary(before.charAt(end - 1))) {
            return new SentenceCtx("", prev1, false, true, exactOneSpace);
        }
        int w2End = end;
        while (end > 0 && isWordTokenChar(before.charAt(end - 1))) {
            end--;
        }
        String prev2 = (end < w2End) ? before.subSequence(end, w2End).toString() : "";
        SentenceCtx result=new SentenceCtx(prev2,prev1,false,false,exactOneSpace);
        int start=end;
        for(int i=0;i<(swipe?8:6) && start>0 && before.charAt(start-1)==' ';i++) {
            start--;
            while(start>0 && isWordTokenChar(before.charAt(start-1))) start--;
        }
        result.history=before.subSequence(start,w1End).toString().trim();
        return result;
    }

    private void refreshPredictions() {
        hudEdit = null;
        if (hudView == null) return;
        if (!predictionsAllowed || isSensitiveField) {
            hudView.hint(null);
            hudView.setAutoCorrectArmed(false);
            hudView.setCandidates(Collections.emptyList());
            return;
        }
        SentenceCtx ctx = readSentenceContext();
        boolean session=adaptive();
        if(!session)ribbon.clear();
        hudView.hint(emojiAllowed && shortcutsAllowed && Prefs.emojiHints(this)
                ?TypingExtras.emoji(currentWord.length()>0?currentWord.toString():ctx.prev1):null);
        if (currentWord.length() > 0) {
            String typed = currentWord.toString();
            List<String> preds = decoder.predictPrefix(
                    typed,ctx.prev2,ctx.prev1,ctx.atSentenceStart,mayLearn(),ctx.history);
            if(mayLearn() && decoder.hasRefusals() && preds.size()==3 &&
                    decoder.refusalPenalty(GlideDecoder.refusalKey(ctx.prev1,typed,preds.get(1)))>0) {
                int other=preds.get(0).isEmpty()?2:0;
                if(!preds.get(other).isEmpty()) {
                    preds=new ArrayList<>(preds);
                    Collections.swap(preds,1,other);
                }
            }
            if (Prefs.getAutoCorrect(this) && transformsAllowed) {
                Edit preview = decide(ctx, typed, false, true);
                if (preview != null) {
                    hudEdit = preview;
                    String center = preview.target;
                    List<String> merged = new ArrayList<>(3);
                    String left = (preds.size() >= 1 && !preds.get(0).equalsIgnoreCase(center))
                            ? preds.get(0) : ((preds.size() >= 2 && !preds.get(1).equalsIgnoreCase(center)) ? preds.get(1) : typed);
                    String right = (preds.size() >= 3 && !preds.get(2).equalsIgnoreCase(center) && !preds.get(2).equalsIgnoreCase(left))
                            ? preds.get(2) : typed;
                    merged.add(left);
                    merged.add(center);
                    merged.add(right);
                    hudView.setAutoCorrectArmed(preview.automatic);
                    hudView.setCandidates(session?ribbon.stable(ctx.prev1,typed,merged,true):merged);
                    return;
                }
            }
            hudView.setAutoCorrectArmed(false);
            hudView.setCandidates(session?ribbon.stable(ctx.prev1,typed,preds):preds);
        } else {
            hudView.setAutoCorrectArmed(false);
            List<String> next = decoder.predictNextWords(ctx.prev2,ctx.prev1,ctx.atSentenceStart,
                    ctx.history,Prefs.getPhrases(this),mayLearn());
            if(next instanceof NextRanker.Picks && mayLearn() && decoder.hasRefusals()) {
                NextRanker.Picks words=(NextRanker.Picks)next;
                if(decoder.refusalPenalty(GlideDecoder.refusalKey(ctx.prev1,"",words.get(words.slot)))>0) {
                    next=new java.util.ArrayList<>(words);
                    next.set(words.slot,words.alternate);
                }
            }
            if (pendingDecision != null && transformsAllowed && Prefs.getAutoCorrect(this)) {
                ContextDecision d = pendingDecision;
                hudEdit = candidate(d.left, d.raw, d.alternative, d.anchor, d, false, false);
                hudView.setCandidates(java.util.Arrays.asList(next.isEmpty() ? "" : next.get(0),
                        d.alternative, next.size() < 2 ? "" : next.get(1)));
            } else {
                if(session && !ctx.atSentenceStart) {
                    boolean phrases=Prefs.getPhrases(this) && ctx.prev1.codePoints().noneMatch(c->
                            Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN ||
                            Character.UnicodeScript.of(c)==Character.UnicodeScript.HIRAGANA ||
                            Character.UnicodeScript.of(c)==Character.UnicodeScript.KATAKANA);
                    List<String> personalized=ribbon.next(ctx.prev1,next,phrases);
                    if(!(personalized instanceof NextRanker.Picks) ||
                            decoder.refusalPenalty(GlideDecoder.refusalKey(ctx.prev1,"",
                                    personalized.get(((NextRanker.Picks)personalized).slot)))==0)
                        next=personalized;
                } else ribbon.resetDisplay();
                hudView.setCandidates(next);
            }
        }
    }

    private void hapticClick() {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        try {
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK));
        } catch (Exception ignored) {
            hapticTick(18);
        }
    }

    /**
     * Keeps Android's active InputMethodSubtype locale synced with the user's active P26 TouchSuite
     * language (e.g. fr_FR when typing French, en_US when typing English) so Android's system spellchecker
     * never underlines valid words in the wrong language.
     */
    void syncImeSubtypeIfIdle() {
        if (!editorActive || isSensitiveField || currentWord.length() > 0 || decoder == null) return;
        try {
            int langIdx = decoder.getPreferredSpellLangIdx(this);
            if (langIdx < 0 || langIdx >= Prefs.LANG_CODES.length) return;
            String targetLang = Prefs.LANG_CODES[langIdx];

            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm == null) return;
            InputMethodSubtype cur = imm.getCurrentInputMethodSubtype();
            if (cur != null && subtypeMatchesLang(cur, targetLang)) {
                return;
            }
            String myPkg = getPackageName();
            for (InputMethodInfo imi : imm.getEnabledInputMethodList()) {
                if (myPkg.equals(imi.getPackageName())) {
                    for (int i = 0, n = imi.getSubtypeCount(); i < n; i++) {
                        InputMethodSubtype sub = imi.getSubtypeAt(i);
                        if (subtypeMatchesLang(sub, targetLang)) {
                            switchInputMethod(imi.getId(), sub);
                            return;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean subtypeMatchesLang(InputMethodSubtype sub, String langCode) {
        if (sub == null || langCode == null) return false;
        String tag = sub.getLanguageTag();
        if (tag != null && !tag.isEmpty()) {
            String low = tag.toLowerCase(java.util.Locale.ROOT);
            if (low.equals(langCode) || low.startsWith(langCode + "-") || low.startsWith(langCode + "_")) {
                return true;
            }
        }
        @SuppressWarnings("deprecation")
        String loc = sub.getLocale();
        if (loc != null && !loc.isEmpty()) {
            String low = loc.toLowerCase(java.util.Locale.ROOT);
            return low.equals(langCode) || low.startsWith(langCode + "_");
        }
        return false;
    }

    private void hapticTick(int ms) {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        try {
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
        } catch (Exception ignored) {
            try {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } catch (Exception ignored2) {
            }
        }
    }
}
