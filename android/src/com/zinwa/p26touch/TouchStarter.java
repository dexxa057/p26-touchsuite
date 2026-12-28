package com.zinwa.p26touch;

import android.content.Context;
import android.os.Binder;
import android.os.Process;
import android.system.Os;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/** Short-lived Shizuku UserService. The only payload is the installed APK's own asset. */
public final class TouchStarter extends ITouchStarter.Stub {
    private static final String APP = "com.zinwa.p26touch";
    private static final File DIR = new File("/data/local/tmp");
    private final Context context;

    public TouchStarter(Context context) {
        this.context = context;
    }

    @Override public synchronized int startTouch() {
        int owner = context.getApplicationInfo().uid;
        if (!APP.equals(context.getPackageName()) || owner < 10000 || Binder.getCallingUid() != owner
                || Process.myUid() != 2000) throw new SecurityException("Invalid touch service owner");
        long token = Binder.clearCallingIdentity();
        File tmp = null;
        try {
            // Do not grab the hardware twice or replace a working USB or Magisk service.
            java.lang.Process probe = new ProcessBuilder("/system/bin/pidof", "p26-touchd").start();
            if (!probe.waitFor(1, TimeUnit.SECONDS)) {
                probe.destroyForcibly();
                return 2;
            }
            if (probe.exitValue() == 0) return 1;
            tmp = File.createTempFile("p26-touchd.", ".new", DIR);
            try (InputStream in = context.getAssets().open("p26-touchd");
                 FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) != -1;) out.write(buf, 0, n);
                out.getFD().sync();
            }
            Os.chmod(tmp.getPath(), 0700);
            File executable = new File(DIR, "p26-touchd");
            Os.rename(tmp.getPath(), executable.getPath());
            tmp = null;
            java.lang.Process child = new ProcessBuilder(executable.getPath(), "--daemon", "--no-replace",
                    "--shizuku", "--app-uid", Integer.toString(owner)).start();
            if (!child.waitFor(4, TimeUnit.SECONDS)) {
                child.destroyForcibly();
                return 3;
            }
            return child.exitValue() == 0 ? 0 : 4;
        } catch (Exception e) {
            Log.e("P26Shizuku", "Could not start bundled touch service", e);
            return 5;
        } finally {
            if (tmp != null) tmp.delete();
            Binder.restoreCallingIdentity(token);
        }
    }

    @Override public void destroy() {
        // The helper is private to this binding. The touch service owns its own session.
        if (Process.myUid() == 2000) System.exit(0);
    }
}
