package com.zinwa.p26touch;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 1:1 (1440x1440) Dashboard v2.0 for Zinwa P26:
 *   - Custom P26 logo header + live daemon status
 *   - Real-time 3232x906 5-Finger QWERTZ Capacitive Radar
 *   - Interactive SpeedKeys (A-Z) App & Action Configurator
 *   - Interactive Per-App Touchpad Profile Configurator
 *   - Toggles for Accent Joystick, SpeedKeys, Y<->Z, Edge-Back, Auto-Contractions & Dictionary learning
 */
public final class MainActivity extends Activity implements IpcClient.Listener {
    private AppUpdates updates;
    private TextView statusBadge;
    private Button shizukuButton;
    private RadarView radarView;
    private final Button[] layoutBtns = new Button[3];
    private final Button[] langBtns = new Button[Prefs.LANG_COUNT];
    private final Button[] digitStyleBtns = new Button[3];
    private final Button[] ribbonBtns = new Button[RibbonLayout.values().length];
    private TextView ribbonHint;
    private LinearLayout ribbonChoices;
    private final Button[] modeBtns = new Button[5];
    private Button enterFnBtn;
    private Button pullDigitBtn;
    private Button spaceCursorBtn;
    private Button wordDeleteBtn;
    private Button hideSysImeBtn, hybridRankingBtn;
    private Button speedKeyBtn;
    private Button learnWordsBtn;
    private Button swapYzBtn;
    private Button autoCorrectBtn, motorBtn, phrasesBtn, marksBtn;
    private Button autoContractBtn;
    private EditText testBox;
    private float dp;

    private static final class AppItem {
        final String label;
        final String pkg;
        AppItem(String label, String pkg) { this.label = label; this.pkg = pkg; }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        updates = new AppUpdates(this);
        dp = getResources().getDisplayMetrics().density;
        IpcClient.get().init(this);
        GlideDecoder.get(this).onUserUnlocked(this);
        DaemonLauncher.ensureRunningAsync(this);

        android.widget.FrameLayout outer = new android.widget.FrameLayout(this);
        outer.setBackgroundColor(0xFF0B0E14);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF0B0E14);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        int pad = dpInt(14);
        root.setPadding(pad, dpInt(10), pad, dpInt(22));
        scroll.setClipToPadding(true);
        outer.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            outer.setPadding(0, bars.top, 0, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        scroll.addView(root);
        outer.addView(scroll, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));

        // Header Row with new App Logo + Title
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView logoView = new ImageView(this);
        logoView.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dpInt(38), dpInt(38));
        logoLp.rightMargin = dpInt(10);
        headerRow.addView(logoView, logoLp);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        try {
            title.setText("P26 TouchSuite v" + UpdateRelease.installed(this).versionName);
        } catch (PackageManager.NameNotFoundException e) {
            title.setText(R.string.app_name);
        }
        title.setTextColor(0xFFF8FAFC);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18.5f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleCol.addView(title);

        TextView subTitle = new TextView(this);
        subTitle.setText(getString(R.string.dashboard_subtitle));
        subTitle.setTextColor(0xFF94A3B8);
        subTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        titleCol.addView(subTitle);
        headerRow.addView(titleCol, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button checkUpdates = actionButton(getString(R.string.update_title), 0xFF151C28, 0xFF34465E,
                v -> updates.open());
        checkUpdates.setMaxWidth(dpInt(116));
        headerRow.addView(checkUpdates);
        root.addView(headerRow);

        statusBadge = new TextView(this);
        statusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        statusBadge.setPadding(dpInt(10), dpInt(6), dpInt(10), dpInt(6));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        badgeLp.topMargin = dpInt(8);
        root.addView(statusBadge, badgeLp);
        updateBadge(false, 3232, 906, 0, 0, Prefs.getSwapYz(this));
        shizukuButton = actionButton("", 0xFF112B42, 0xFF24618B, v -> {
            clearTestFocus(root);
            ShizukuControl.click(this);
        });
        LinearLayout.LayoutParams shizukuLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        shizukuLp.topMargin = dpInt(6);
        root.addView(shizukuButton, shizukuLp);

        // Live 29-key Capacitive Radar (3232 x 906)
        radarView = new RadarView(this);
        LinearLayout.LayoutParams radarLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(126));
        radarLp.topMargin = dpInt(8);
        root.addView(radarView, radarLp);

        // Quick Test Input Box
        testBox = new EditText(this);
        testBox.setHint(getString(R.string.test_box_hint));
        testBox.setHintTextColor(0xFF64748B);
        testBox.setTextColor(0xFFF1F5F9);
        testBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        testBox.setBackground(roundRect(0xFF151C28, 0xFF2B394F, 10));
        testBox.setPadding(dpInt(12), dpInt(9), dpInt(12), dpInt(9));
        LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        testLp.topMargin = dpInt(8);
        root.addView(testBox, testLp);
        root.requestFocus();

        root.addView(actionButton("😊   "+getString(R.string.tools380)+"    ›",0xFF103142,0xFF1E6173,v->{
            clearTestFocus(root);
            ToolsSettings.show(this);
        }));

        // Setup & Customizers Row 1
        LinearLayout setupRow1 = horizRow(dpInt(8));
        setupRow1.addView(actionButton(getString(R.string.btn_my_words), 0xFF064E3B, 0xFF10B981, v -> {
            clearTestFocus(root);
            showMyWordsDialog();
        }), weightLp(1, 0));
        setupRow1.addView(actionButton(getString(R.string.btn_speedkeys), 0xFF0F3452, 0xFF0284C7, v -> {
            clearTestFocus(root);
            showSpeedKeysDialog();
        }), weightLp(1, dpInt(6)));
        setupRow1.addView(actionButton(getString(R.string.btn_app_profiles), 0xFF0F3452, 0xFF0284C7, v -> {
            clearTestFocus(root);
            showPerAppProfilesDialog();
        }), weightLp(1, dpInt(6)));
        root.addView(setupRow1);

        // Setup Row 2 (System permissions & picker)
        LinearLayout setupRow2 = horizRow(dpInt(6));
        setupRow2.addView(actionButton(getString(R.string.btn_pick_ime), 0xFF172554, 0xFF1D4ED8, v -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        }), weightLp(1, 0));
        setupRow2.addView(actionButton(getString(R.string.btn_auto_service), 0xFF172554, 0xFF1D4ED8, v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))), weightLp(1, dpInt(6)));
        setupRow2.addView(actionButton(getString(R.string.btn_touch_mode), 0xFF172554, 0xFF1D4ED8, v -> {
            try {
                startActivity(new Intent("org.lineageos.settings.device.ADVANCED_KEYBOARD_SETTINGS"));
            } catch (Exception ignored) {}
        }), weightLp(0.9f, dpInt(6)));
        root.addView(setupRow2);

        // Section: Layout (QWERTZ / QWERTY / AZERTY)
        root.addView(sectionLabel(getString(R.string.sec_layout)));
        LinearLayout layoutRow = horizRow(dpInt(3));
        String[] layoutNames = {"QWERTZ (P26)", "QWERTY", "AZERTY"};
        for (int i = 0; i < 3; i++) {
            final int lid = i;
            layoutBtns[i] = pillButton(layoutNames[i], v -> {
                clearTestFocus(root);
                Prefs.setLayout(this, lid);
                boolean shouldSwapYz = (lid == PassportLayout.LAYOUT_QWERTZ);
                Prefs.setSwapYz(this, shouldSwapYz);
                Prefs.pushToDaemon(this, true);
                GlideDecoder.get(this).setLayout(lid);
                radarView.setLayoutId(lid);
                refreshLayoutButtons();
                refreshToggleButtons();
            });
            layoutRow.addView(layoutBtns[i], weightLp(1, i == 0 ? 0 : dpInt(6)));
        }
        root.addView(layoutRow);
        refreshLayoutButtons();

        // Section: Multilingual Prediction & CJK Input (9 languages across 2 clean rows!)
        root.addView(sectionLabel(getString(R.string.sec_languages)));
        LinearLayout langRow1 = horizRow(dpInt(3));
        LinearLayout langRow2 = horizRow(dpInt(4));
        for (int i = 0; i < Prefs.LANG_COUNT; i++) {
            final int bit = (1 << i);
            langBtns[i] = pillButton(Prefs.LANG_PILLS[i], v -> {
                int cur = Prefs.getEnabledLangsMask(this);
                int next = ((cur & bit) != 0) ? (cur & ~bit) : (cur | bit);
                if (next == 0) next = bit; // keep at least 1 language active
                Prefs.setEnabledLangsMask(this, next);
                GlideDecoder.get(this).setEnabledLanguages(this, next);
                GlideDecoder.get(this).setActiveScriptMode(Prefs.getInputScriptMode(this));
                P26InputMethodService.notifyUiPrefsChanged(this);
                refreshLangButtons();
            });
            langBtns[i].setPadding(dpInt(4), dpInt(6), dpInt(4), dpInt(6));
            langBtns[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            if (i < 5) {
                langRow1.addView(langBtns[i], weightLp(1, i == 0 ? 0 : dpInt(4)));
            } else {
                langRow2.addView(langBtns[i], weightLp(1, i == 5 ? 0 : dpInt(4)));
            }
        }
        root.addView(langRow1);
        root.addView(langRow2);
        refreshLangButtons();

        // Section: 3 User-Selectable Digit Display Modes (1..0)
        root.addView(sectionLabel(getString(R.string.sec_digits)));
        LinearLayout digitRow = horizRow(dpInt(3));
        String[] digitStyleNames = {
            getString(R.string.digit_tactile),
            getString(R.string.digit_micro),
            getString(R.string.digit_hidden)
        };
        for (int i = 0; i < 3; i++) {
            final int dMode = i;
            digitStyleBtns[i] = pillButton(digitStyleNames[i], v -> {
                Prefs.setDigitBarMode(this, dMode);
                P26InputMethodService.notifyUiPrefsChanged(this);
                refreshDigitStyleButtons();
            });
            digitRow.addView(digitStyleBtns[i], weightLp(1, i == 0 ? 0 : dpInt(5)));
        }
        root.addView(digitRow);
        ribbonHint = sectionLabel(getString(R.string.ribbon_hint));
        root.addView(ribbonHint);
        ribbonChoices = horizRow(dpInt(3));
        for (RibbonLayout layout : RibbonLayout.values()) {
            int i = layout.ordinal();
            Button b = pillButton(layout.tap + "\n" + layout.hold, v -> {
                Prefs.setRibbonLayout(this, layout);
                P26InputMethodService.notifyUiPrefsChanged(this);
                refreshDigitStyleButtons();
            });
            b.setTypeface(Typeface.MONOSPACE);
            b.setTextDirection(View.TEXT_DIRECTION_LTR);
            b.setLetterSpacing(0.10f);
            b.setMinHeight(dpInt(50));
            b.setMinWidth(0);
            LinearLayout.LayoutParams lp = weightLp(1, i == 0 ? 0 : dpInt(5));
            lp.height = LinearLayout.LayoutParams.WRAP_CONTENT;
            ribbonChoices.addView(b, lp);
            ribbonBtns[i] = b;
        }
        root.addView(ribbonChoices);
        refreshDigitStyleButtons();

        // Section: 5 Touchpad Modes (strictly outside text fields!)
        root.addView(sectionLabel(getString(R.string.sec_touchpad_modes)));
        LinearLayout modeRow = horizRow(dpInt(3));
        String[] modeNames = {
            getString(R.string.mode_auto),
            getString(R.string.mode_scroll),
            getString(R.string.mode_mouse),
            getString(R.string.mode_dpad),
            getString(R.string.mode_media)
        };
        for (int i = 0; i < 5; i++) {
            final int mid = i;
            modeBtns[i] = pillButton(modeNames[i], v -> {
                clearTestFocus(root);
                IpcClient.get().sendOverride(mid);
            });
            modeRow.addView(modeBtns[i], weightLp(1, i == 0 ? 0 : dpInt(4)));
        }
        root.addView(modeRow);
        refreshModeButtons(0);

        // Clean, Essential Feature Toggles & Anti-Brush Calibration Card
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundRect(0xFF131924, 0xFF232E40, 12));
        card.setPadding(dpInt(11), dpInt(10), dpInt(11), dpInt(12));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dpInt(10);

        hideSysImeBtn = addTogglePill(card, getString(R.string.toggle_hide_sys_bar),
                () -> Prefs.getHideSysImeBar(this), val -> {
                    Prefs.setHideSysImeBar(this, val);
                    P26InputMethodService.notifyUiPrefsChanged(this);
                });
        enterFnBtn = addTogglePill(card, getString(R.string.toggle_enter_fn),
                () -> Prefs.getEnterFnDigits(this), val -> {
                    clearTestFocus(root);
                    Prefs.setEnterFnDigits(this, val);
                    Prefs.pushToDaemon(this, true);
                });
        pullDigitBtn = addTogglePill(card, getString(R.string.toggle_pull_digits),
                () -> Prefs.getPullDownDigits(this), val -> {
                    clearTestFocus(root);
                    Prefs.setPullDownDigits(this, val);
                    Prefs.pushToDaemon(this, true);
                });
        spaceCursorBtn = addTogglePill(card, getString(R.string.toggle_space_cursor),
                () -> Prefs.getSpaceCursorTrackpad(this), val -> {
                    clearTestFocus(root);
                    Prefs.setSpaceCursorTrackpad(this, val);
                    Prefs.pushToDaemon(this, true);
                });
        wordDeleteBtn = addTogglePill(card, getString(R.string.toggle_word_delete),
                () -> Prefs.getSwipeWordDelete(this), val -> {
                    clearTestFocus(root);
                    Prefs.setSwipeWordDelete(this, val);
                    Prefs.pushToDaemon(this, true);
                });
        autoCorrectBtn = addTogglePill(card, getString(R.string.toggle_auto_correct),
                () -> Prefs.getAutoCorrect(this), val -> {
                    clearTestFocus(root);
                    Prefs.setAutoCorrect(this, val);
                    P26InputMethodService.notifyUiPrefsChanged(this);
                });
        String[] profiles=getResources().getStringArray(R.array.correction_profiles);
        Button profile=actionButton(profiles[Prefs.getProfile(this)],0xFF172554,0xFF1D4ED8,null);
        profile.setOnClickListener(v -> {
            clearTestFocus(root);
            new AlertDialog.Builder(this).setTitle(R.string.correction_level)
                    .setSingleChoiceItems(profiles,Prefs.getProfile(this),(dialog,which)->{
                        Prefs.setProfile(this,which);
                        profile.setText(profiles[which]);
                        P26InputMethodService.notifyUiPrefsChanged(this);
                        dialog.dismiss();
                    }).show();
        });
        card.addView(profile);
        hybridRankingBtn = addTogglePill(card, getString(R.string.hybrid_ranking),
                () -> Prefs.getHybridRanking(this), enabled -> {
                    clearTestFocus(root);
                    Prefs.setHybridRanking(this, enabled);
                    P26InputMethodService.notifyUiPrefsChanged(this);
                });
        card.addView(actionButton(getString(R.string.shortcuts),0xFF172554,0xFF1D4ED8,v -> {
            clearTestFocus(root);
            if(!Prefs.isUserUnlocked(this)) return;
            EditText editor=new EditText(this);
            editor.setSingleLine(false);
            editor.setMinLines(3);
            editor.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            editor.setText(Prefs.getShortcuts(this));
            editor.setHint(R.string.shortcut_example);
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(R.string.shortcuts).setView(editor)
                    .setPositiveButton(android.R.string.ok,null).setNegativeButton(android.R.string.cancel,null).show();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(clicked -> {
                String rules=editor.getText().toString().trim();
                if(!Polyglot.validShortcuts(rules)) { editor.setError(getString(R.string.shortcut_example)); return; }
                Prefs.setShortcuts(this,rules);
                dialog.dismiss();
            });
        }));
        phrasesBtn=addTogglePill(card,getString(R.string.suggest_phrases),
                () -> Prefs.getPhrases(this),val -> {
                    Prefs.setPhrases(this,val);
                    P26InputMethodService.notifyUiPrefsChanged(this);
                });
        motorBtn=addTogglePill(card,getString(R.string.motor_learning),
                () -> Prefs.getAdaptive(this),val -> Prefs.setAdaptive(this,val));
        marksBtn=addTogglePill(card,getString(R.string.spanish_marks),
                () -> Prefs.getSpanishMarks(this),val -> Prefs.setSpanishMarks(this,val));
        autoContractBtn = addTogglePill(card, getString(R.string.toggle_auto_contractions),
                () -> Prefs.getAutoContractions(this), val -> {
                    clearTestFocus(root);
                    Prefs.setAutoContractions(this, val);
                });
        learnWordsBtn = addTogglePill(card, getString(R.string.toggle_learn_words_fmt,
                GlideDecoder.get(this).getLearnedCount(), GlideDecoder.get(this).getLearnedBigramCount()),
                () -> Prefs.getLearnWords(this), val -> {
                    clearTestFocus(root);
                    Prefs.setLearnWords(this, val);
                });
        speedKeyBtn = addTogglePill(card, getString(R.string.toggle_speedkeys),
                () -> Prefs.getSpeedKeyHold(this), val -> {
                    clearTestFocus(root);
                    Prefs.setSpeedKeyHold(this, val);
                    Prefs.pushToDaemon(this, true);
                });
        swapYzBtn = addTogglePill(card, getString(R.string.toggle_swap_yz),
                () -> Prefs.getSwapYz(this), val -> {
                    clearTestFocus(root);
                    Prefs.setSwapYz(this, val);
                    Prefs.pushToDaemon(this, true);
                });
        refreshToggleButtons();

        final TextView lockoutLabel = new TextView(this);
        lockoutLabel.setTextColor(0xFFCBD5E1);
        lockoutLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        lockoutLabel.setPadding(0, dpInt(6), 0, dpInt(2));
        int initLockout = Prefs.getLockoutMs(this);
        lockoutLabel.setText(getString(R.string.seek_lockout_fmt, initLockout));
        card.addView(lockoutLabel);

        SeekBar lockoutSeek = new SeekBar(this);
        lockoutSeek.setMax(550); // 150ms .. 700ms
        lockoutSeek.setProgress(Math.max(0, Math.min(550, initLockout - 150)));
        lockoutSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                int ms = 150 + progress;
                lockoutLabel.setText(getString(R.string.seek_lockout_fmt, ms));
                if (fromUser) {
                    Prefs.setLockoutMs(MainActivity.this, ms);
                    Prefs.pushToDaemon(MainActivity.this, true);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        card.addView(lockoutSeek);

        final TextView gainLabel = new TextView(this);
        gainLabel.setTextColor(0xFFCBD5E1);
        gainLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        gainLabel.setPadding(0, dpInt(6), 0, dpInt(2));
        float initGain = Prefs.getScrollGain(this);
        gainLabel.setText(getString(R.string.seek_scroll_gain_fmt, initGain));
        card.addView(gainLabel);

        SeekBar seek = new SeekBar(this);
        seek.setMax(250);
        seek.setProgress(Math.round((initGain - 0.5f) * 100f));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                float g = 0.5f + (progress / 100f);
                gainLabel.setText(getString(R.string.seek_scroll_gain_fmt, g));
                if (fromUser) {
                    Prefs.setScrollGain(MainActivity.this, g);
                    Prefs.pushToDaemon(MainActivity.this, true);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        card.addView(seek);
        root.addView(card, cardLp);

        setContentView(outer);
    }

    // --- Interactive Dialogs: BlackBerry SpeedKeys (A-Z) & Per-App Touchpad Profiles ---

    private List<AppItem> loadInstalledApps() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN, null);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(main, PackageManager.ResolveInfoFlags.of(0));
        List<AppItem> items = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (ResolveInfo ri : infos) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (seen.contains(pkg)) continue;
            seen.add(pkg);
            CharSequence lbl = ri.loadLabel(pm);
            items.add(new AppItem(lbl != null ? lbl.toString() : pkg, pkg));
        }
        Collections.sort(items, (a, b) -> a.label.compareToIgnoreCase(b.label));
        return items;
    }

    private String describeSpeedTarget(String target, List<AppItem> apps) {
        if (target == null || target.isEmpty()) return getString(R.string.speedkey_none);
        if (Prefs.ACTION_TORCH.equals(target)) return getString(R.string.speedkey_torch);
        if (Prefs.ACTION_BROWSER.equals(target)) return getString(R.string.speedkey_browser);
        if (Prefs.ACTION_CAMERA.equals(target)) return getString(R.string.speedkey_camera);
        for (AppItem a : apps) {
            if (a.pkg.equals(target)) return a.label;
        }
        return target;
    }

    private void showSpeedKeysDialog() {
        final List<AppItem> apps = loadInstalledApps();
        final String[] rows = new String[26];
        for (int i = 0; i < 26; i++) {
            char letter = (char) ('a' + i);
            String target = Prefs.getSpeedKeyTarget(this, letter);
            rows[i] = getString(R.string.speedkey_row_fmt,
                    String.valueOf(Character.toUpperCase(letter)), describeSpeedTarget(target, apps));
        }
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.dlg_speedkeys_title))
                .setItems(rows, (d, which) -> showSpeedKeyTargetPicker((char) ('a' + which), apps))
                .setNegativeButton(getString(R.string.btn_close), null)
                .show();
    }

    private void showSpeedKeyTargetPicker(final char letter, final List<AppItem> apps) {
        final List<String> labels = new ArrayList<>();
        final List<String> values = new ArrayList<>();
        labels.add(getString(R.string.speedkey_none_opt)); values.add("");
        labels.add(getString(R.string.speedkey_torch));    values.add(Prefs.ACTION_TORCH);
        labels.add(getString(R.string.speedkey_browser));  values.add(Prefs.ACTION_BROWSER);
        labels.add(getString(R.string.speedkey_camera));   values.add(Prefs.ACTION_CAMERA);
        for (AppItem a : apps) {
            labels.add("📱 " + a.label);
            values.add(a.pkg);
        }
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.dlg_speedkey_pick_fmt, String.valueOf(Character.toUpperCase(letter))))
                .setItems(labels.toArray(new String[0]), (d, idx) -> {
                    Prefs.setSpeedKeyTarget(this, letter, values.get(idx));
                    showSpeedKeysDialog();
                })
                .setNegativeButton(getString(R.string.btn_back), (d, w) -> showSpeedKeysDialog())
                .show();
    }

    private void showPerAppProfilesDialog() {
        final List<AppItem> apps = loadInstalledApps();
        final String[] profLabels = {
            getString(R.string.mode_auto),
            getString(R.string.prof_scroll_120),
            getString(R.string.prof_wheel),
            getString(R.string.prof_dpad),
            getString(R.string.mode_mouse),
            getString(R.string.prof_pages),
            getString(R.string.prof_media)
        };
        final String[] rows = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            AppItem a = apps.get(i);
            int ovr = Prefs.getAppProfileOverride(this, a.pkg);
            String pName = (ovr < 0) ? profLabels[0] : profLabels[Math.min(profLabels.length - 1, ovr + 1)];
            rows[i] = a.label + "   •   [" + pName + "]";
        }
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.dlg_profiles_title))
                .setItems(rows, (d, which) -> {
                    final AppItem picked = apps.get(which);
                    new AlertDialog.Builder(this)
                            .setTitle(picked.label)
                            .setItems(profLabels, (d2, pIdx) -> {
                                Prefs.setAppProfileOverride(this, picked.pkg, pIdx - 1);
                                showPerAppProfilesDialog();
                            })
                            .show();
                })
                .setNegativeButton(getString(R.string.btn_close), null)
                .show();
    }

    private void updateLearnedButtonLabel() {
        if (learnWordsBtn != null) {
            learnWordsBtn.setTag(new Object[]{
                getString(R.string.toggle_learn_words_fmt,
                        GlideDecoder.get(this).getLearnedCount(),
                        GlideDecoder.get(this).getLearnedBigramCount()),
                (BoolSupplier) () -> Prefs.getLearnWords(this)
            });
            refreshToggleButtons();
        }
    }

    private void showMyWordsDialog() {
        final GlideDecoder dec = GlideDecoder.get(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF111827);
        int p = dpInt(14);
        box.setPadding(p, dpInt(10), p, dpInt(8));

        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);

        final EditText input = new EditText(this);
        input.setHint(getString(R.string.my_words_hint));
        input.setHintTextColor(0xFF64748B);
        input.setTextColor(0xFFF8FAFC);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        input.setSingleLine(true);
        input.setBackground(roundRect(0xFF1E293B, 0xFF334155, 8));
        input.setPadding(dpInt(10), dpInt(8), dpInt(10), dpInt(8));
        addRow.addView(input, weightLp(1f, 0));

        final LinearLayout listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);

        final Runnable rebuildList = new Runnable() {
            @Override
            public void run() {
                listContainer.removeAllViews();
                List<String> words = dec.getPersonalWords();
                if (words.isEmpty()) {
                    TextView empty = new TextView(MainActivity.this);
                    empty.setText(getString(R.string.my_words_empty));
                    empty.setTextColor(0xFF94A3B8);
                    empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                    empty.setPadding(dpInt(4), dpInt(12), dpInt(4), dpInt(12));
                    listContainer.addView(empty);
                    return;
                }
                for (final String w : words) {
                    LinearLayout row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setBackground(roundRect(0xFF182232, 0xFF283548, 8));
                    row.setPadding(dpInt(12), dpInt(6), dpInt(8), dpInt(6));
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    rlp.topMargin = dpInt(5);

                    TextView tv = new TextView(MainActivity.this);
                    tv.setText(w);
                    tv.setTextColor(0xFFF1F5F9);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                    row.addView(tv, weightLp(1f, 0));

                    Button delBtn = actionButton("✕", 0xFF3F1D28, 0xFFBE123C, v -> {
                        dec.removePersonalWord(MainActivity.this, w);
                        updateLearnedButtonLabel();
                        run();
                    });
                    delBtn.setPadding(dpInt(10), dpInt(4), dpInt(10), dpInt(4));
                    row.addView(delBtn, new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                    listContainer.addView(row, rlp);
                }
            }
        };

        Button addBtn = actionButton(getString(R.string.btn_add_word), 0xFF065F46, 0xFF10B981, v -> {
            String raw = input.getText().toString().trim();
            if (!raw.isEmpty()) {
                String[] tokens = raw.split("[,\\s]+");
                boolean any = false;
                for (String tok : tokens) {
                    if (dec.addPersonalWord(this, tok)) any = true;
                }
                if (any) {
                    input.setText("");
                    updateLearnedButtonLabel();
                    rebuildList.run();
                }
            }
        });
        addBtn.setPadding(dpInt(12), dpInt(8), dpInt(12), dpInt(8));
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        abLp.leftMargin = dpInt(6);
        addRow.addView(addBtn, abLp);
        box.addView(addRow);

        ScrollView listScroll = new ScrollView(this);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(220));
        scLp.topMargin = dpInt(8);
        listScroll.addView(listContainer);
        box.addView(listScroll, scLp);

        Button clearAllBtn = actionButton(getString(R.string.btn_clear_learning), 0xFF3F1D28, 0xFFBE123C, v -> {
            new AlertDialog.Builder(this)
                    .setTitle(getString(R.string.dlg_clear_title))
                    .setMessage(getString(R.string.dlg_clear_msg))
                    .setPositiveButton(getString(R.string.btn_clear_confirm), (d2, w2) -> {
                        dec.clearAllLearning(this);
                        updateLearnedButtonLabel();
                        rebuildList.run();
                    })
                    .setNegativeButton(getString(R.string.btn_cancel), null)
                    .show();
        });
        LinearLayout.LayoutParams caLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(36));
        caLp.topMargin = dpInt(8);
        box.addView(clearAllBtn, caLp);

        rebuildList.run();

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.btn_my_words))
                .setView(box)
                .setNegativeButton(getString(R.string.btn_close), null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ShizukuControl.observe(this::refreshShizuku);
        IpcClient.get().addListener(this);
        Prefs.pushToDaemon(this, true);
        updateLearnedButtonLabel();
        updates.resume();
    }

    @Override
    protected void onPause() {
        ShizukuControl.observe(null);
        updates.pause();
        Prefs.pushToDaemon(this, false);
        IpcClient.get().removeListener(this);
        super.onPause();
    }

    private void refreshShizuku() {
        boolean installed = getPackageManager().getLaunchIntentForPackage(ShizukuControl.MANAGER) != null;
        shizukuButton.setVisibility(installed ? View.VISIBLE : View.GONE);
        if (!installed) return;
        int label = ShizukuControl.actionLabel();
        shizukuButton.setText(label);
        shizukuButton.setEnabled(!ShizukuControl.busy() && label != R.string.shiz_standby);
    }

    @Override
    protected void onDestroy() {
        updates.destroy();
        super.onDestroy();
    }

    @Override
    public void onConnected(boolean connected, int kbdW, int kbdH, int overrideMode, int profile, boolean swapYz) {
        updateBadge(connected, kbdW, kbdH, overrideMode, profile, swapYz);
        refreshModeButtons(overrideMode);
        radarView.setMaxDims(kbdW, kbdH);
    }

    @Override
    public void onModeChanged(int overrideMode, int profile) {
        updateBadge(IpcClient.get().isConnected(), IpcClient.get().getKbdW(), IpcClient.get().getKbdH(),
                overrideMode, profile, Prefs.getSwapYz(this));
        refreshModeButtons(overrideMode);
    }

    @Override
    public void onVizTouch(int slot, int x, int y, int major, boolean down) {
        radarView.updateTouch(slot, x, y, major, down);
    }

    @Override
    public void onVizKey(int linuxKeyCode, boolean down) {
        radarView.updateKey(linuxKeyCode, down);
    }

    private void updateBadge(boolean connected, int w, int h, int ovr, int prof, boolean daemonSwapYz) {
        String[] profNames = {
            getString(R.string.prof_scroll_120),
            getString(R.string.prof_wheel),
            getString(R.string.mode_dpad),
            getString(R.string.mode_mouse),
            getString(R.string.prof_pages),
            getString(R.string.mode_media)
        };
        String pName = (prof >= 0 && prof < profNames.length) ? profNames[prof] : getString(R.string.mode_scroll);
        String[] layoutNames = {"QWERTZ", "QWERTY", "AZERTY"};
        int lid = Prefs.getLayout(this);
        String layoutTag = (lid >= 0 && lid < layoutNames.length) ? layoutNames[lid] : (daemonSwapYz ? "QWERTZ" : "QWERTY");
        String accTag = P26AccessibilityService.isRunning() ? getString(R.string.badge_ctx_on) : "";
        if (connected) {
            statusBadge.setText(getString(R.string.badge_connected_fmt, w, h, layoutTag, pName, accTag));
            statusBadge.setTextColor(0xFF4ADE80);
            statusBadge.setBackground(roundRect(0xFF0D2818, 0xFF166534, 8));
        } else {
            statusBadge.setText(getString(R.string.badge_waiting));
            statusBadge.setTextColor(0xFFFBBF24);
            statusBadge.setBackground(roundRect(0xFF2B1F0E, 0xFF854D0E, 8));
        }
    }

    private void refreshLayoutButtons() {
        int cur = Prefs.getLayout(this);
        for (int i = 0; i < 3; i++) {
            boolean sel = (i == cur);
            layoutBtns[i].setBackground(roundRect(sel ? 0xFF0284C7 : 0xFF182232, sel ? 0xFF38BDF8 : 0xFF293548, 8));
            layoutBtns[i].setTextColor(sel ? 0xFFFFFFFF : 0xFF94A3B8);
        }
    }

    private void refreshLangButtons() {
        int mask = Prefs.getEnabledLangsMask(this);
        for (int i = 0; i < Prefs.LANG_COUNT; i++) {
            if (langBtns[i] == null) continue;
            boolean on = (mask & (1 << i)) != 0;
            langBtns[i].setBackground(roundRect(on ? 0xFF065F46 : 0xFF182232, on ? 0xFF10B981 : 0xFF293548, 8));
            langBtns[i].setTextColor(on ? 0xFFFFFFFF : 0xFF94A3B8);
        }
    }

    private void refreshDigitStyleButtons() {
        int cur = Prefs.getDigitBarMode(this);
        for (int i = 0; i < 3; i++) {
            if (digitStyleBtns[i] == null) continue;
            boolean sel = (i == cur);
            digitStyleBtns[i].setBackground(roundRect(sel ? 0xFF0284C7 : 0xFF182232, sel ? 0xFF38BDF8 : 0xFF293548, 8));
            digitStyleBtns[i].setTextColor(sel ? 0xFFFFFFFF : 0xFF94A3B8);
        }
        int visibility = cur == Prefs.DIGIT_BAR_TACTILE ? View.VISIBLE : View.GONE;
        ribbonHint.setVisibility(visibility);
        ribbonChoices.setVisibility(visibility);
        int selected = Prefs.getRibbonLayout(this).ordinal();
        for (int i = 0; i < ribbonBtns.length; i++) {
            boolean on = i == selected;
            Button b = ribbonBtns[i];
            b.setSelected(on);
            b.setBackground(roundRect(on ? 0xFF06476A : 0xFF182232,
                    on ? 0xFF38BDF8 : 0xFF293548, 8));
            b.setTextColor(on ? 0xFFFFFFFF : 0xFFADC0D5);
        }
    }

    private void refreshModeButtons(int ovr) {
        for (int i = 0; i < modeBtns.length; i++) {
            if (modeBtns[i] == null) continue;
            boolean sel = (i == ovr);
            modeBtns[i].setBackground(roundRect(sel ? 0xFF0369A1 : 0xFF182232, sel ? 0xFF38BDF8 : 0xFF293548, 8));
            modeBtns[i].setTextColor(sel ? 0xFFFFFFFF : 0xFF94A3B8);
        }
    }

    private interface BoolSupplier { boolean get(); }
    private interface BoolCallback { void onChanged(boolean v); }

    private void clearTestFocus(View root) {
        if (testBox != null && testBox.hasFocus()) {
            testBox.clearFocus();
            root.requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(testBox.getWindowToken(), 0);
        }
    }

    private Button addTogglePill(LinearLayout parent, String label, BoolSupplier getter, BoolCallback cb) {
        Button btn = new Button(this);
        btn.setAllCaps(false);
        btn.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        btn.setPadding(dpInt(11), dpInt(7), dpInt(11), dpInt(7));
        btn.setTag(new Object[]{label, getter});
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dpInt(5);
        btn.setOnClickListener(v -> {
            boolean next = !getter.get();
            cb.onChanged(next);
            refreshToggleButtons();
            updateBadge(IpcClient.get().isConnected(), IpcClient.get().getKbdW(), IpcClient.get().getKbdH(),
                    IpcClient.get().getOverrideMode(), IpcClient.get().getProfile(), Prefs.getSwapYz(this));
        });
        parent.addView(btn, lp);
        return btn;
    }

    private void refreshToggleButtons() {
        Button[] btns = {
            hideSysImeBtn, hybridRankingBtn, enterFnBtn, pullDigitBtn, spaceCursorBtn,
            wordDeleteBtn, autoCorrectBtn, motorBtn, phrasesBtn, marksBtn, autoContractBtn, learnWordsBtn, speedKeyBtn, swapYzBtn
        };
        for (Button b : btns) {
            if (b == null || !(b.getTag() instanceof Object[])) continue;
            Object[] tag = (Object[]) b.getTag();
            String label = (String) tag[0];
            boolean on = ((BoolSupplier) tag[1]).get();
            b.setText((on ? "✓  " : "○  ") + label);
            b.setTextColor(on ? 0xFFECFDF5 : 0xFF94A3B8);
            b.setBackground(roundRect(on ? 0xFF064E3B : 0xFF1A2230, on ? 0xFF10B981 : 0xFF2D3B4E, 8));
        }
    }

    private TextView sectionLabel(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(0xFF94A3B8);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        tv.setPadding(0, dpInt(9), 0, dpInt(2));
        return tv;
    }

    private Button actionButton(String txt, int fill, int stroke, View.OnClickListener cl) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(txt);
        b.setTextColor(0xFFE0F2FE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        b.setBackground(roundRect(fill, stroke, 8));
        b.setPadding(dpInt(6), dpInt(5), dpInt(6), dpInt(5));
        b.setOnClickListener(cl);
        return b;
    }

    private Button pillButton(String txt, View.OnClickListener cl) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(txt);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        b.setPadding(dpInt(4), dpInt(4), dpInt(4), dpInt(4));
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(cl);
        return b;
    }

    private LinearLayout horizRow(int topMargin) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMargin;
        row.setLayoutParams(lp);
        return row;
    }

    private LinearLayout.LayoutParams weightLp(float w, int leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dpInt(37), w);
        lp.leftMargin = leftMargin;
        return lp;
    }

    private GradientDrawable roundRect(int fill, int stroke, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(radiusDp * dp);
        gd.setStroke(Math.max(1, Math.round(1.1f * dp)), stroke);
        return gd;
    }

    private int dpInt(int v) {
        return Math.round(v * dp);
    }

    private static final class RadarView extends View {
        private PassportLayout.KeySpec[] keys;
        private float maxW = 3232f, maxH = 906f;
        private static final int MAX_SLOTS = 10; // F11 slot numbers may run from 0 to 9.
        private final boolean[] slotDown = new boolean[MAX_SLOTS];
        private final int[] slotX = new int[MAX_SLOTS];
        private final int[] slotY = new int[MAX_SLOTS];
        private final int[] slotMaj = new int[MAX_SLOTS];
        private int lastPressedLinuxKey = -1;

        private final Paint keyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint keyBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint symPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fingerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rc = new RectF();
        private final float dp;

        RadarView(Activity ctx) {
            super(ctx);
            dp = ctx.getResources().getDisplayMetrics().density;
            keys = PassportLayout.buildKeys(Prefs.getLayout(ctx), ctx.getString(R.string.key_space));
            keyBorder.setStyle(Paint.Style.STROKE);
            keyBorder.setStrokeWidth(1.1f * dp);
            keyBorder.setColor(0xFF2D3B4E);
            labelPaint.setTextAlign(Paint.Align.CENTER);
            labelPaint.setColor(0xFFE2E8F0);
            labelPaint.setTextSize(12.2f * dp);
            labelPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            symPaint.setTextAlign(Paint.Align.RIGHT);
            symPaint.setColor(0xFF64748B);
            symPaint.setTextSize(8.5f * dp);
        }

        void setLayoutId(int id) {
            keys = PassportLayout.buildKeys(id, getContext().getString(R.string.key_space));
            invalidate();
        }
        void setMaxDims(int w, int h) { if (w > 100 && h > 100) { maxW = w; maxH = h; } }

        void updateTouch(int slot, int x, int y, int maj, boolean down) {
            if (slot == 0 && !down) {
                java.util.Arrays.fill(slotDown, false);
            } else if (slot >= 0 && slot < MAX_SLOTS) {
                slotDown[slot] = down; slotX[slot] = x; slotY[slot] = y; slotMaj[slot] = maj;
            }
            invalidate();
        }

        void updateKey(int linuxCode, boolean down) {
            lastPressedLinuxKey = down ? linuxCode : -1;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            float aspect = PassportLayout.RAW_H / PassportLayout.RAW_W;
            float pad = 2.5f * dp;

            for (PassportLayout.KeySpec k : keys) {
                float left = k.x0 * w + pad;
                float right = k.x1 * w - pad;
                float top = (k.y0 / aspect) * h + pad;
                float bot = (k.y1 / aspect) * h - pad;
                rc.set(left, top, right, bot);

                boolean active = isLinuxKeyMatch(k, lastPressedLinuxKey);
                keyPaint.setColor(active ? 0xFF0284C7 : 0xFF141B26);
                canvas.drawRoundRect(rc, 5f * dp, 5f * dp, keyPaint);
                canvas.drawRoundRect(rc, 5f * dp, 5f * dp, keyBorder);
                canvas.drawText(k.label, rc.centerX(), rc.centerY() + 4.5f * dp, labelPaint);
                if (k.letter >= 'a' && k.letter <= 'z') {
                    canvas.drawText(String.valueOf(k.symChar), rc.right - 3.5f * dp, rc.top + 9.5f * dp, symPaint);
                }
            }

            int[] colors = {0xCC38BDF8, 0xCC4ADE80, 0xCCF472B6, 0xCCFBBF24, 0xCCA78BFA};
            for (int i = 0; i < MAX_SLOTS; i++) {
                if (!slotDown[i]) continue;
                float fx = (slotX[i] / maxW) * w;
                float fy = (slotY[i] / maxH) * h;
                float rad = Math.max(10f, (4f + slotMaj[i] * 1.5f)) * dp;
                fingerPaint.setColor(colors[i % colors.length]);
                canvas.drawCircle(fx, fy, rad, fingerPaint);
            }
        }

        private boolean isLinuxKeyMatch(PassportLayout.KeySpec k, int kc) {
            if (kc < 0 || k == null) return false;
            int pos = PassportLayout.posForScanCode(kc, IpcClient.get().getDaemonSwapYz());
            return pos >= 0 && k.pos == pos;
        }
    }
}
