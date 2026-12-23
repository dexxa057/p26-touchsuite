package com.zinwa.p26touch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Receives the 256-bit mutual-authentication IPC secret exclusively from p26-touchd
 * (enforced by android.permission.DUMP, held only by uid=0 root and uid=2000 shell).
 */
public final class IpcAuthReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (!"com.zinwa.p26touch.ACTION_IPC_SECRET".equals(intent.getAction())) return;
        String secret = intent.getStringExtra("secret");
        if (secret != null && secret.length() == 64 && isLowerHex(secret)) {
            Prefs.setIpcSecret(context, secret);
            IpcClient.get().init(context);
            IpcClient.get().onSecretUpdated();
        }
    }

    private static boolean isLowerHex(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return false;
        }
        return true;
    }
}
