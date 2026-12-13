package com.o2phud.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

import com.o2phud.app.overlay.OverlayService;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)) {
            return;
        }
        try {
            if (Prefs.startOnBoot(context) && Settings.canDrawOverlays(context)) {
                OverlayService.start(context);
            }
        } catch (Throwable ignored) {
            // Android may reject a background FGS start; the tile remains the primary control.
        }
    }
}
