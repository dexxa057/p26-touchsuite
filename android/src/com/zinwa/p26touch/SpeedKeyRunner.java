package com.zinwa.p26touch;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.MediaStore;
import android.widget.Toast;

/**
 * Executes BlackBerry-style physical keyboard SpeedKeys outside text fields.
 */
public final class SpeedKeyRunner {
    private static volatile boolean torchOn = false;
    private static volatile boolean torchRegistered = false;

    private SpeedKeyRunner() {}

    public static void execute(Context ctx, char rawKey) {
        char key = Character.toLowerCase(rawKey);
        String target = Prefs.getSpeedKeyTarget(ctx, key);
        if (target == null || target.isEmpty()) return;

        haptic(ctx);

        try {
            if (Prefs.ACTION_TORCH.equals(target)) {
                toggleTorch(ctx);
                return;
            }
            Intent launch;
            if (Prefs.ACTION_BROWSER.equals(target)) {
                // Open user's default browser cleanly without transmitting any hardcoded external URL!
                launch = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER);
            } else if (Prefs.ACTION_CAMERA.equals(target)) {
                launch = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            } else {
                PackageManager pm = ctx.getPackageManager();
                launch = pm.getLaunchIntentForPackage(target);
            }
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                ctx.startActivity(launch);
            }
        } catch (Exception ignored) {
        }
    }

    private static void toggleTorch(Context ctx) {
        CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        if (cm == null) return;
        try {
            if (!torchRegistered) {
                torchRegistered = true;
                cm.registerTorchCallback(new CameraManager.TorchCallback() {
                    @Override
                    public void onTorchModeChanged(String cameraId, boolean enabled) {
                        torchOn = enabled;
                    }
                }, new Handler(Looper.getMainLooper()));
            }
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Boolean hasFlash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(hasFlash) &&
                        (facing == null || facing == CameraCharacteristics.LENS_FACING_BACK)) {
                    boolean next = !torchOn;
                    cm.setTorchMode(id, next);
                    torchOn = next;
                    Toast.makeText(ctx, ctx.getString(next ? R.string.toast_torch_on : R.string.toast_torch_off),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void haptic(Context ctx) {
        try {
            VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            Vibrator vib = (vm != null) ? vm.getDefaultVibrator() : null;
            if (vib != null && vib.hasVibrator()) {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK));
            }
        } catch (Exception ignored) {
        }
    }
}
