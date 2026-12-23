package com.zinwa.p26touch;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * LineageOS Quick Settings Tile to cycle P26 Touchpad mode outside text fields.
 * Preserves desired mode when clicked offline and localizes confirmed vs pending state.
 */
public final class P26TileService extends TileService implements IpcClient.Listener {
    private static final int[] MODE_RES_IDS = {
        R.string.mode_auto,
        R.string.mode_scroll,
        R.string.mode_mouse,
        R.string.mode_dpad,
        R.string.mode_media
    };

    public static void requestTileSync(Context ctx) {
        try {
            TileService.requestListeningState(ctx, new ComponentName(ctx, P26TileService.class));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        IpcClient.get().init(this);
        IpcClient.get().addListener(this);
        refreshTile();
    }

    @Override
    public void onStopListening() {
        IpcClient.get().removeListener(this);
        super.onStopListening();
    }

    @Override
    public void onClick() {
        super.onClick();
        IpcClient.get().init(this);
        int base = IpcClient.get().getEffectiveOverrideMode();
        int next = (base + 1) % MODE_RES_IDS.length;
        IpcClient.get().sendOverride(next);
        if (!IpcClient.get().isConnected()) {
            DaemonLauncher.ensureRunningAsync(this);
        }
        updateTileUi(IpcClient.get().isConnected(), next);
    }

    @Override
    public void onConnected(boolean connected, int kbdW, int kbdH, int overrideMode, int profile, boolean swapYz) {
        updateTileUi(connected, overrideMode);
    }

    @Override
    public void onModeChanged(int overrideMode, int profile) {
        updateTileUi(IpcClient.get().isConnected(), overrideMode);
    }

    private void refreshTile() {
        updateTileUi(IpcClient.get().isConnected(), IpcClient.get().getEffectiveOverrideMode());
    }

    private void updateTileUi(boolean connected, int ovr) {
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_qs_tile));
        tile.setLabel(getString(R.string.tile_name));
        String modeName = getString((ovr >= 0 && ovr < MODE_RES_IDS.length) ? MODE_RES_IDS[ovr] : R.string.mode_auto);
        String sub = connected ? modeName : getString(R.string.tile_pending_fmt, modeName);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(sub);
        }
        tile.setState(connected ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }
}
