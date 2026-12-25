package com.zinwa.p26touch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Direct-Boot-aware receiver: uses goAsync() so the system keeps the process alive until
 * DaemonLauncher finishes probing root/Shizuku, and loads personal learning data on USER_UNLOCKED.
 */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_USER_UNLOCKED.equals(action)) {
            GlideDecoder.get(context).onUserUnlocked(context);
        }
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action) && Prefs.isUserUnlocked(context)) {
            // Drop the installed APK even when automatic release checks are disabled.
            UpdateRelease.clean(context, null);
        }
        final PendingResult pr = goAsync();
        DaemonLauncher.ensureRunningAsync(context, pr::finish);
    }
}
