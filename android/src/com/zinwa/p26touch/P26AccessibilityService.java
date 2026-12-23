package com.zinwa.p26touch;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/**
 * Per-App Touchpad Profile & Global SpeedKey Accessibility Service for Zinwa P26.
 * Window content inspection is disabled (canRetrieveWindowContent=false).
 */
public final class P26AccessibilityService extends AccessibilityService implements IpcClient.Listener {
    private static volatile boolean running = false;
    private String lastPkg = "";

    public static boolean isRunning() {
        return running;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        running = true;
        IpcClient.get().init(this);
        DaemonLauncher.ensureRunningAsync(this);
        Prefs.pushToDaemon(this, false);
        IpcClient.get().addListener(this);
    }

    @Override
    public void onDestroy() {
        running = false;
        IpcClient.get().removeListener(this);
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkgCs = event.getPackageName();
        if (pkgCs == null) return;
        String pkg = pkgCs.toString();

        if (pkg.equals(lastPkg)
                || pkg.equals("com.android.systemui")
                || pkg.equals("com.zinwa.p26touch")
                || pkg.contains("inputmethod")) {
            return;
        }
        lastPkg = pkg;
        int custom = Prefs.getAppProfileOverride(this, pkg);
        int profile = (custom >= 0) ? custom : classifyPackage(pkg);
        IpcClient.get().sendProfile(profile);
    }

    @Override
    public void onSpeedKey(char key, boolean fromHold) {
        SpeedKeyRunner.execute(this, key);
    }

    private int classifyPackage(String pkg) {
        String p = pkg.toLowerCase();
        if (p.contains("termux") || p.contains("juicessh") || p.contains("connectbot")
                || p.contains("termius") || p.contains("acode") || p.contains("vim")) {
            return 2; // PROF_DPAD_TERM
        }
        if (p.contains("moonlight") || p.contains("parsec") || p.contains("rdclient")
                || p.contains("vnc") || p.contains("anydesk") || p.contains("teamviewer")
                || p.contains("steamlink")) {
            return 3; // PROF_POINTER_1TO1
        }
        if (p.contains("koreader") || p.contains("moonreader") || p.contains("librera")
                || p.contains("mihon") || p.contains("tachiyomi") || p.contains("kindle")
                || p.contains("readera")) {
            return 4; // PROF_DISCRETE_PAGE
        }
        if (p.contains("vlc") || p.contains("mpv") || p.contains("mxtech")
                || p.contains("iptv") || p.contains("salontv") || p.contains("tivimate")
                || p.contains("jellyfin") || p.contains("plex") || p.contains("kodi")
                || p.contains("newpipe")) {
            return 5; // PROF_MEDIA_SCRUB
        }
        return 0; // PROF_TOUCH_SCROLL
    }

    @Override
    public void onInterrupt() {
    }
}
