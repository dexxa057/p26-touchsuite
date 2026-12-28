package com.zinwa.p26touch;

import android.app.Application;

/** Receive Shizuku even when its provider starts our process after BOOT_COMPLETED. */
public final class TouchApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        ShizukuControl.install(this);
    }
}
