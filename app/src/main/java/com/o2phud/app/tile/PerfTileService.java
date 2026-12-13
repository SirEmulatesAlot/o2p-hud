package com.o2phud.app.tile;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import androidx.annotation.RequiresApi;

import com.o2phud.app.MainActivity;
import com.o2phud.app.Prefs;
import com.o2phud.app.overlay.OverlayService;

@RequiresApi(24)
public class PerfTileService extends TileService {
    private static final String EXTRA_SETUP = "setup";

    public static void requestUpdate(Context context) {
        try {
            TileService.requestListeningState(context,
                    new ComponentName(context, PerfTileService.class));
        } catch (Throwable ignored) {
            // SystemUI may not be ready.
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (Prefs.isRunning(this)) {
            OverlayService.stop(this);
        } else if (!Settings.canDrawOverlays(this)) {
            openSetup();
        } else {
            OverlayService.start(this);
        }
        updateTile();
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean running = Prefs.isRunning(this);
        boolean overlay = Settings.canDrawOverlays(this);
        tile.setState(running ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel("Perf overlay");
        if (Build.VERSION.SDK_INT >= 29) {
            if (!overlay) {
                tile.setSubtitle("Setup required");
            } else {
                tile.setSubtitle(running ? "On" : "Off");
            }
        }
        tile.updateTile();
    }

    private void openSetup() {
        Intent intent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_SETUP, true);
        PendingIntent pi = PendingIntent.getActivity(
                this, 10, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(pi);
            } else {
                startActivity(intent);
            }
        } catch (Throwable ignored) {
            try {
                startActivity(intent);
            } catch (Throwable ignored2) {
                // ignore
            }
        }
    }
}
