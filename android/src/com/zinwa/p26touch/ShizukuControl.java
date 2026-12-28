package com.zinwa.p26touch;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import rikka.shizuku.Shizuku;

/** Single-process controller. Permission prompts only originate from the settings button. */
final class ShizukuControl {
    static final String MANAGER = "moe.shizuku.privileged.api";
    static final String TAG = "P26Shizuku";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int REQUEST = 378;
    private static final int[] RETRY_MS = {1500, 4000, 12000};
    private static Context app;
    private static Runnable observer;
    private static boolean ready, granted, restartPending, failed;
    private static int retries;
    private static long lastConnectedAt;
    private static final Runnable retry = () -> {
        if (allowed()) DaemonLauncher.ensureRunningAsync(app);
    };

    static void install(Context context) {
        app = context.getApplicationContext();
        IpcClient.get().init(app);
        Shizuku.addRequestPermissionResultListener((code,result) -> {
            if (code != REQUEST) return;
            MAIN.post(() -> {
                granted = result == PackageManager.PERMISSION_GRANTED;
                failed = false;
                retries = 0;
                changed();
                if (granted) retry.run();
            });
        });
        Shizuku.addBinderDeadListener(() -> MAIN.post(() -> {
            ready = granted = failed = restartPending = false;
            MAIN.removeCallbacks(retry);
            ShizukuReconnect.schedule(app, false);
            changed();
        }));
        Shizuku.addBinderReceivedListenerSticky(() -> MAIN.post(() -> {
            ShizukuReconnect.cancel();
            ready = true;
            retries = 0;
            failed = false;
            refresh();
            if (granted) retry.run();
        }));
        IpcClient.get().addListener(new IpcClient.Listener() {
            @Override public void onConnected(boolean connected, int w, int h, int mode, int profile, boolean swap) {
                if (connected) {
                    MAIN.removeCallbacks(retry);
                    ShizukuReconnect.cancel();
                    failed = restartPending = false;
                    if (lastConnectedAt == 0) lastConnectedAt = SystemClock.elapsedRealtime();
                } else if (lastConnectedAt > 0) {
                    long duration = SystemClock.elapsedRealtime() - lastConnectedAt;
                    lastConnectedAt = 0;
                    if (duration > 30000 || restartPending) retries = 0;
                    restartPending = false;
                    if (allowed() && retries < RETRY_MS.length) {
                        MAIN.removeCallbacks(retry);
                        MAIN.postDelayed(retry, 500);
                        retries++;
                    } else if (!ready) {
                        ShizukuReconnect.schedule(app, false);
                    }
                }
                changed();
            }
        });
    }

    private static boolean allowed() {
        return ready && granted && Shizuku.pingBinder() && Prefs.isUserUnlocked(app);
    }

    static void refresh() {
        try {
            granted = ready && Shizuku.pingBinder() && Shizuku.getUid() == 2000 &&
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException e) {
            granted = false;
        }
        changed();
    }

    static void observe(Runnable listener) {
        observer = listener;
        if (listener != null) refresh();
    }

    static void changed() {
        if (observer != null) observer.run();
    }

    static boolean canLaunch() { return allowed(); }

    static void finished(boolean attempted) {
        if (attempted && !IpcClient.get().isConnected() && allowed()) {
            failed = true;
            if (retries < RETRY_MS.length) {
                MAIN.removeCallbacks(retry);
                MAIN.postDelayed(retry, RETRY_MS[retries++]);
            }
        }
        changed();
    }

    static int actionLabel() {
        if (!ready || !Shizuku.pingBinder()) {
            return ShizukuReconnect.hasPermission(app) ? R.string.shiz_authorized : R.string.shiz_open;
        }
        if (!granted) return R.string.shiz_grant;
        if (DaemonLauncher.starting() || restartPending) return R.string.shiz_starting;
        if (IpcClient.get().fromShizuku()) return R.string.shiz_restart;
        if (IpcClient.get().isConnected()) return R.string.shiz_standby;
        return failed ? R.string.shiz_retry : R.string.shiz_start;
    }

    static boolean busy() { return restartPending || DaemonLauncher.starting(); }

    static void click(MainActivity activity) {
        try {
            if (!ready || !Shizuku.pingBinder() || Shizuku.getUid() != 2000 ||
                    (!granted && Shizuku.shouldShowRequestPermissionRationale())) {
                Intent intent = activity.getPackageManager().getLaunchIntentForPackage(MANAGER);
                if (intent != null) activity.startActivity(intent);
                return;
            }
            if (!granted) {
                Shizuku.requestPermission(REQUEST);
                return;
            }
            retries = 0;
            failed = false;
            if (IpcClient.get().fromShizuku()) {
                restartPending = IpcClient.get().requestShizukuRestart();
                changed();
                MAIN.postDelayed(() -> { restartPending = false; changed(); }, 4000);
            } else if (!IpcClient.get().isConnected()) {
                MAIN.removeCallbacks(retry);
                retry.run();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Permission request unavailable", e);
            refresh();
        }
    }

    /** Called on a worker. Bind and unbind on the main thread with the SDK callbacks. */
    static boolean start() throws Exception {
        Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(new ComponentName(app, TouchStarter.class))
                .tag("p26.touch").version(23).processNameSuffix("touch_starter").daemon(false);
        CountDownLatch bound = new CountDownLatch(1);
        class Binding implements ServiceConnection {
            volatile ITouchStarter service;
            @Override public void onServiceConnected(ComponentName n, IBinder b) {
                service = ITouchStarter.Stub.asInterface(b);
                bound.countDown();
            }
            @Override public void onServiceDisconnected(ComponentName n) { bound.countDown(); }
        }
        Binding binding = new Binding();
        MAIN.post(() -> {
            try {
                if (!allowed()) { bound.countDown(); return; }
                Shizuku.bindUserService(args, binding);
            } catch (RuntimeException e) {
                Log.w(TAG, "Binding failed", e);
                bound.countDown();
            }
        });
        try {
            if (!bound.await(4, TimeUnit.SECONDS) || binding.service == null) {
                Log.w(TAG, "Touch starter did not bind");
                return false;
            }
            if (IpcClient.get().isConnected()) return true;
            int result = binding.service.startTouch();
            Log.i(TAG, "Touch starter result=" + result);
            return result == 0 || result == 1;
        } finally {
            MAIN.post(() -> {
                try { Shizuku.unbindUserService(args, binding, true); }
                catch (RuntimeException e) { Log.w(TAG, "Helper disconnected during release"); }
            });
        }
    }

    private ShizukuControl() {}
}
