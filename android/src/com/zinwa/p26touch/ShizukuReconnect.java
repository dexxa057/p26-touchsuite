package com.zinwa.p26touch;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;
import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuProvider;

/**
 * Android 17, Shizuku 13.6 (RikkaApps/Shizuku#1988): an IME already running when
 * the server starts can miss the initial provider delivery. Ask the manager for
 * the same binder using its explicit REQUEST_BINDER receiver. No UI or command.
 * The SDK still attaches this package and the server still checks authorization.
 */
final class ShizukuReconnect implements Runnable {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int[] DELAYS_MS = {1000, 2000, 4000, 6000, 8000, 12000, 15000, 20000, 25000, 30000};
    private static ShizukuReconnect active;
    private static long nextWindowCheck;
    private final Context app;
    private final boolean single;
    private int attempt;

    private ShizukuReconnect(Context context, boolean single) {
        this.app = context.getApplicationContext();
        this.single = single;
    }

    static boolean hasPermission(Context app) {
        return app.checkSelfPermission(ShizukuProvider.PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    // Main thread. Boot signals coalesce. Later keyboard openings get a single, rate-limited check.
    static void schedule(Context context, boolean single) {
        if (Build.VERSION.SDK_INT < 37 || active != null || IpcClient.get().isConnected()) return;
        if (single && SystemClock.elapsedRealtime() < nextWindowCheck) return;
        if (!Prefs.isUserUnlocked(context) || !hasPermission(context) || Shizuku.pingBinder()) return;
        active = new ShizukuReconnect(context, single);
        MAIN.postDelayed(active, single ? 150 : DELAYS_MS[0]);
    }

    static void cancel() {
        if (active != null) MAIN.removeCallbacks(active);
        active = null;
    }

    private boolean needed() {
        return active == this && !IpcClient.get().isConnected() && !Shizuku.pingBinder()
                && Prefs.isUserUnlocked(app) && hasPermission(app);
    }

    @Override public void run() {
        if (active != this) return;
        if (!needed() || attempt >= (single ? 1 : DELAYS_MS.length)) {
            cancel();
            return;
        }
        nextWindowCheck = SystemClock.elapsedRealtime() + 30000;
        try {
            String manager = ShizukuControl.MANAGER;
            int uid = app.getPackageManager().getPackageUid(manager, PackageManager.PackageInfoFlags.of(0));
            Bundle data = new Bundle();
            data.putBinder("binder", new Reply(uid));
            Intent intent = new Intent("rikka.shizuku.intent.action.REQUEST_BINDER")
                    .setClassName(manager, "moe.shizuku.manager.receiver.ShizukuReceiver")
                    .putExtra("data", data);
            app.sendBroadcast(intent);
            attempt++;
            // Keep the final reply valid for a short time, then drop the callback.
            MAIN.postDelayed(this, !single && attempt < DELAYS_MS.length ? DELAYS_MS[attempt] : 4000);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            cancel();
            Log.w(ShizukuControl.TAG, "Manager unavailable for reconnect");
        }
    }

    private final class Reply extends Binder {
        private final int managerUid;

        Reply(int uid) { managerUid = uid; }

        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code != IBinder.FIRST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags);
            if (Binder.getCallingUid() != managerUid) return false;
            IBinder server = data.readStrongBinder();
            if (server != null) MAIN.post(() -> {
                if (!needed() || !server.pingBinder()) return;
                Log.i(ShizukuControl.TAG, "Manager returned service binder on attempt " + attempt);
                Shizuku.onBinderReceived(server, app.getPackageName());
            });
            return true;
        }
    }
}
