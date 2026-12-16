package com.o2phud.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import com.google.android.material.snackbar.Snackbar;
import com.o2phud.app.overlay.OverlayService;
import com.o2phud.app.ui.SettingsController;

public class MainActivity extends AppCompatActivity implements SettingsController.Host {
    private static final int REQ_NOTIFICATIONS = 41;
    private SettingsController controller;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        View root = findViewById(android.R.id.content);
        controller = new SettingsController(this, root, this);
        if (getIntent().getBooleanExtra("setup", false)) {
            controller.selectSetupSection();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("setup", false) && controller != null) {
            controller.selectSetupSection();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (controller != null) controller.onResume();
        if (Prefs.isRunning(this)) OverlayService.hideIfRunning(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (Prefs.isRunning(this)) OverlayService.showIfRunning(this);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATIONS && controller != null) controller.onResume();
    }

    @Override
    public void showMessage(String message) {
        View anchor = findViewById(R.id.content);
        if (anchor != null) {
            Snackbar.make(anchor, message, Snackbar.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void openOverlayPermission() {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Throwable t) {
            Toast.makeText(this, "Overlay permission settings unavailable", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void openUsageAccessSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        } catch (Throwable t) {
            Toast.makeText(this, "Usage access settings unavailable", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void requestNotificationFlow() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        } else {
            try {
                Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                startActivity(i);
            } catch (Throwable ignored) {
                Toast.makeText(this, "Notification settings unavailable", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onOverlayToggled(boolean running) {
        if (running) {
            getWindow().getDecorView().postDelayed(() -> OverlayService.hideIfRunning(this), 350L);
        }
    }
}
