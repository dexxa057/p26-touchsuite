package com.zinwa.p26touch;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.concurrent.atomic.AtomicBoolean;

/** Used by the settings activity only. The IME and boot receiver never schedule checks. */
final class AppUpdates {
    private static final long CHECK_INTERVAL = 15 * 60_000L;
    private static final long REMIND_AFTER = 24 * 60 * 60_000L;
    private enum Phase { IDLE, CHECKING, CURRENT, UNAVAILABLE, OFFER, DOWNLOADING, FAILED, INVALID, READY }

    // One foreground operation across activity recreation. All state changes run on the main thread.
    private static final class Job {
        final Handler main = new Handler(Looper.getMainLooper());
        Phase phase = Phase.IDLE;
        UpdateRelease release;
        Runnable listener;
        long checked;
        int progress;
        boolean present, prompt;
        AtomicBoolean cancel;

        void changed() {
            if (listener != null) listener.run();
        }

        void check(Context app, boolean manual) {
            if (phase == Phase.CHECKING || phase == Phase.DOWNLOADING) return;
            if (!manual && phase != Phase.IDLE && phase != Phase.UNAVAILABLE
                    && SystemClock.elapsedRealtime() - checked < CHECK_INTERVAL) return;
            prompt = !manual;
            phase = Phase.CHECKING;
            release = null;
            checked = SystemClock.elapsedRealtime();
            changed();
            new Thread(() -> {
                try {
                    UpdateRelease result = UpdateRelease.latest(UpdateRelease.installed(app).versionName);
                    UpdateRelease.clean(app, result);
                    main.post(() -> {
                        release = result;
                        phase = result == null ? Phase.CURRENT : Phase.OFFER;
                        changed();
                    });
                } catch (Exception e) {
                    main.post(() -> {
                        phase = Phase.UNAVAILABLE;
                        changed();
                    });
                }
            }, "p26-update-check").start();
        }

        void download(Context app) {
            UpdateRelease target = release;
            cancel = new AtomicBoolean();
            phase = Phase.DOWNLOADING;
            progress = 0;
            changed();
            new Thread(() -> {
                Phase result;
                try {
                    target.download(app, cancel, value -> main.post(() -> {
                        progress = value;
                        changed();
                    }));
                    result = Phase.READY;
                } catch (SecurityException e) {
                    result = Phase.INVALID;
                } catch (Exception e) {
                    result = Phase.FAILED;
                }
                Phase done = result;
                main.post(() -> {
                    phase = cancel.get() ? Phase.OFFER : done;
                    changed();
                });
            }, "p26-update-download").start();
        }
    }

    private static final Job job = new Job();
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Runnable render = this::render;
    private AlertDialog dialog;
    private TextView message;
    private ProgressBar bar;
    private boolean returningFromSettings;

    AppUpdates(Activity activity) {
        this.activity = activity;
        prefs = Prefs.storageContext(activity).getSharedPreferences("app_updates", Context.MODE_PRIVATE);
    }

    private boolean automatic() {
        return prefs.getBoolean("auto", true);
    }

    void resume() {
        if (!Prefs.isUserUnlocked(activity)) return;
        job.listener = render;
        if (returningFromSettings) {
            returningFromSettings = false;
            if (job.phase == Phase.READY && allowed()) {
                install();
                return;
            }
        }
        if (automatic() && !job.present) job.check(activity.getApplicationContext(), false);
        render();
    }

    void pause() {
        if (job.listener == render) job.listener = null;
    }

    void destroy() {
        pause();
        if (activity.isFinishing() && job.phase != Phase.DOWNLOADING) job.present = false;
        if (dialog != null) dialog.dismiss();
    }

    void open() {
        if (!Prefs.isUserUnlocked(activity)) return;
        job.present = true;
        render();
    }

    private boolean remind() {
        if (!job.prompt || !automatic() || job.phase != Phase.OFFER) return false;
        long delay = prefs.getLong("remind", 0) - System.currentTimeMillis();
        return !job.release.version.equals(prefs.getString("later", ""))
                || delay <= 0 || delay > REMIND_AFTER;
    }

    private void close() {
        job.prompt = false;
        if (job.phase == Phase.DOWNLOADING) job.cancel.set(true);
        if (job.release != null) {
            prefs.edit().putString("later", job.release.version)
                    .putLong("remind", System.currentTimeMillis() + REMIND_AFTER).apply();
        }
        job.present = false;
        if (dialog != null) dialog.dismiss();
    }

    private void show() {
        int pad = Math.round(activity.getResources().getDisplayMetrics().density * 22);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        message = new TextView(activity);
        message.setTextSize(16);
        message.setTextColor(0xFFF1F5F9);
        box.addView(message);
        bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        box.addView(bar);
        CheckBox auto = new CheckBox(activity);
        auto.setText(R.string.update_auto);
        auto.setChecked(automatic());
        auto.setPadding(pad / 3, pad / 2, 0, pad / 3);
        auto.setOnCheckedChangeListener((b, enabled) -> prefs.edit().putBoolean("auto", enabled).apply());
        box.addView(auto);
        dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.update_title)
                .setView(box)
                .setPositiveButton(R.string.update_check, null)
                .setNegativeButton(R.string.btn_close, null)
                .setOnCancelListener(d -> close())
                .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> close());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> act());
    }

    private void render() {
        if (activity.isFinishing() || activity.isDestroyed() || job.listener != render) return;
        if (!job.present && !remind()) return;
        job.present = true;
        if (dialog == null || !dialog.isShowing()) show();
        int positive = R.string.update_check;
        int negative = R.string.btn_close;
        String text;
        boolean downloading = job.phase == Phase.DOWNLOADING;
        bar.setVisibility(downloading || job.phase == Phase.CHECKING ? View.VISIBLE : View.GONE);
        bar.setIndeterminate(!downloading);
        if (downloading) bar.setProgress(job.progress);
        switch (job.phase) {
            case OFFER:
                text = activity.getString(R.string.update_offer, job.release.version,
                        Formatter.formatShortFileSize(activity, job.release.bytes));
                positive = R.string.update_download;
                negative = R.string.update_later;
                break;
            case DOWNLOADING:
                text = activity.getString(R.string.update_progress, job.release.version, job.progress);
                negative = android.R.string.cancel;
                break;
            case READY:
                boolean canInstall = allowed();
                text = activity.getString(canInstall ? R.string.update_ready : R.string.update_permission,
                        job.release.version);
                positive = canInstall ? R.string.update_install : R.string.update_settings;
                negative = R.string.update_later;
                break;
            case FAILED:
                text = activity.getString(R.string.update_failed);
                positive = R.string.update_download;
                negative = R.string.update_later;
                break;
            case INVALID: text = activity.getString(R.string.update_invalid); break;
            case UNAVAILABLE: text = activity.getString(R.string.update_unavailable); break;
            case CURRENT: text = activity.getString(R.string.update_current); break;
            case CHECKING: text = activity.getString(R.string.update_checking); break;
            default: text = activity.getString(R.string.update_info);
        }
        message.setText(text);
        Button primary = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        primary.setVisibility(downloading || job.phase == Phase.CHECKING ? View.GONE : View.VISIBLE);
        primary.setText(positive);
        primary.setAllCaps(false);
        Button secondary = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        secondary.setText(negative);
        secondary.setAllCaps(false);
    }

    private void act() {
        switch (job.phase) {
            case OFFER:
            case FAILED: job.download(activity.getApplicationContext()); break;
            case READY: install(); break;
            case CHECKING:
            case DOWNLOADING: break;
            default: job.check(activity.getApplicationContext(), true);
        }
    }

    private boolean allowed() {
        return activity.getPackageManager().canRequestPackageInstalls();
    }

    private void install() {
        if (!job.release.file(activity).isFile()) {
            job.phase = Phase.FAILED;
            render();
            return;
        }
        try {
            if (!allowed()) {
                returningFromSettings = true;
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName())));
                return;
            }
            Uri uri = new Uri.Builder().scheme("content").authority(UpdateApkProvider.AUTHORITY)
                    .appendPath(job.release.file(activity).getName()).build();
            activity.startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, UpdateApkProvider.MIME)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (RuntimeException e) {
            returningFromSettings = false;
            Toast.makeText(activity, R.string.update_blocked, Toast.LENGTH_LONG).show();
        }
    }
}
