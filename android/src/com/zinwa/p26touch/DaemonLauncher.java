package com.zinwa.p26touch;

import android.content.Context;
import android.os.Process;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/**
 * Direct-Boot-safe launcher that extracts p26-touchd into Device-Protected storage
 * and starts it via Root (su) or Shizuku (rish), waiting for confirmed daemon readiness.
 */
public final class DaemonLauncher {
    private static volatile boolean starting = false;

    private DaemonLauncher() {}

    public static void ensureRunningAsync(Context ctx) {
        ensureRunningAsync(ctx, null);
    }

    public static void ensureRunningAsync(Context ctx, final Runnable onComplete) {
        if (ctx == null) {
            if (onComplete != null) onComplete.run();
            return;
        }
        IpcClient.get().init(ctx);
        if (IpcClient.get().isConnected() || starting) {
            if (onComplete != null) onComplete.run();
            return;
        }
        final Context deCtx = Prefs.storageContext(ctx.getApplicationContext());
        final int myUid = Process.myUid();
        starting = true;
        Thread t = new Thread(() -> {
            try {
                Thread.sleep(300);
                if (IpcClient.get().isConnected()) return;
                File bin = extractBundledBinary(deCtx);
                if (bin == null) return;
                String binPath = bin.getAbsolutePath();
                String uidArg = " --app-uid " + myUid;

                String rootCmd = "cp \"" + binPath + "\" /data/local/tmp/p26-touchd && "
                        + "chmod 755 /data/local/tmp/p26-touchd && "
                        + "for f in /sys/devices/platform/soc/1101a000.i2c/i2c-6/6-0020/input/input*/key_mode_enable; do echo 0 > \"$f\" 2>/dev/null; done; "
                        + "/data/local/tmp/p26-touchd --daemon" + uidArg;
                if (tryExec(new String[]{"su", "-c", rootCmd})) {
                    waitForIpcReady(1500);
                    return;
                }

                String shizukuCmd = "cp \"" + binPath + "\" /data/local/tmp/p26-touchd 2>/dev/null; "
                        + "chmod 755 /data/local/tmp/p26-touchd && /data/local/tmp/p26-touchd --daemon" + uidArg;
                if (new File("/data/local/tmp/rish").canExecute()) {
                    if (tryExec(new String[]{"/data/local/tmp/rish", "-c", shizukuCmd})) {
                        waitForIpcReady(1500);
                        return;
                    }
                }
                if (tryExec(new String[]{"rish", "-c", shizukuCmd})) {
                    waitForIpcReady(1500);
                }
            } catch (Exception ignored) {
            } finally {
                starting = false;
                if (onComplete != null) {
                    try { onComplete.run(); } catch (Exception ignored) {}
                }
            }
        }, "p26-daemon-starter");
        t.setDaemon(true);
        t.start();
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
