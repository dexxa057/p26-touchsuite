package com.zinwa.p26touch;

import android.content.Context;
import android.os.Process;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/** Serialize boot, binder, lifecycle and retry signals. An authenticated IPC session wins. */
public final class DaemonLauncher {
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    private static boolean starting;
    private static boolean pending;
    private static final java.util.List<Runnable> completions = new java.util.ArrayList<>();

    private DaemonLauncher() {}

    static boolean starting() { return starting; }

    public static void ensureRunningAsync(Context ctx) { ensureRunningAsync(ctx, null); }

    public static void ensureRunningAsync(Context ctx, Runnable onComplete) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            MAIN.post(() -> ensureRunningAsync(ctx, onComplete));
            return;
        }
        if (ctx == null || IpcClient.get().isConnected()) {
            if (onComplete != null) onComplete.run();
            return;
        }
        if (onComplete != null) completions.add(onComplete);
        if (starting) { pending = true; return; }
        Context app = ctx.getApplicationContext();
        IpcClient.get().init(app);
        boolean useShizuku = ShizukuControl.canLaunch();
        if (!useShizuku) ShizukuReconnect.schedule(app, false);
        starting = true;
        ShizukuControl.changed();
        Thread t = new Thread(() -> {
            try {
                Thread.sleep(350); // Give an already running USB or Magisk daemon time to answer.
                if (IpcClient.get().isConnected()) return;
                if (useShizuku) {
                    if (ShizukuControl.start()) waitForIpcReady(2500);
                } else if (hasSu()) {
                    startWithSu(app);
                }
            } catch (Exception e) {
                android.util.Log.w(ShizukuControl.TAG, "Touch service unavailable", e);
            } finally {
                MAIN.post(() -> {
                    starting = false;
                    boolean again = pending && !IpcClient.get().isConnected() &&
                            !useShizuku && ShizukuControl.canLaunch();
                    pending = false;
                    ShizukuControl.finished(useShizuku);
                    if (again) { ensureRunningAsync(app); return; }
                    for (Runnable completion : completions) completion.run();
                    completions.clear();
                });
            }
        }, "p26-daemon-starter");
        t.setDaemon(true);
        t.start();
    }

    private static boolean hasSu() {
        String path = System.getenv("PATH");
        if (path == null) return false;
        for (String dir : path.split(":")) if (new File(dir, "su").canExecute()) return true;
        return false;
    }

    private static void startWithSu(Context app) throws InterruptedException {
        File bin = extractBundledBinary(Prefs.storageContext(app));
        if (bin == null) return;
        String rootCmd = "cp \"" + bin.getAbsolutePath() + "\" /data/local/tmp/p26-touchd && "
                + "chmod 755 /data/local/tmp/p26-touchd && "
                + "for dir in /sys/devices/platform/soc/1101a000.i2c/i2c-6/6-0020/input/input*; do "
                + "[ -f \"$dir/key_mode_enable\" ] && [ \"$(cat \"$dir/name\")\" = touch_kbd ] "
                + "&& echo 0 > \"$dir/key_mode_enable\"; done; "
                + "/data/local/tmp/p26-touchd --daemon --no-replace --app-uid " + Process.myUid();
        if (tryExec(new String[]{"su", "-c", rootCmd})) waitForIpcReady(1500);
    }

    private static void waitForIpcReady(long timeoutMs) throws InterruptedException {
        IpcClient.get().onSecretUpdated();
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (!IpcClient.get().isConnected() && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);
        }
    }

    public static File extractBundledBinary(Context deCtx) {
        File out = new File(deCtx.getFilesDir(), "p26-touchd");
        File tmp = new File(deCtx.getFilesDir(), "p26-touchd.tmp");
        try (InputStream is = deCtx.getAssets().open("p26-touchd");
             FileOutputStream fos = new FileOutputStream(tmp)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) > 0) {
                fos.write(buf, 0, n);
            }
            fos.getFD().sync();
        } catch (Exception e) {
            tmp.delete();
            return out.exists() ? out : null;
        }
        if (!tmp.renameTo(out)) {
            tmp.delete();
            return out.exists() ? out : null;
        }
        out.setExecutable(true, false);
        out.setReadable(true, false);
        return out;
    }

    private static boolean tryExec(String[] cmd) {
        try {
            java.lang.Process p = Runtime.getRuntime().exec(cmd);
            boolean done = p.waitFor(3500, TimeUnit.MILLISECONDS);
            if (!done) {
                p.destroyForcibly();
                return false;
            }
            return p.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }
}
