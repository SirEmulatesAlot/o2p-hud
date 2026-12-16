package com.o2phud.app.overlay;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;

import com.o2phud.app.Prefs;
import com.o2phud.app.R;
import com.o2phud.app.ui.SettingsController;

/** Floating settings window shown by long-pressing the HUD while a game stays in front. */
public final class SettingsPanelWindow {
    public interface Listener {
        void onOpenFullSettings(boolean setup);
        void onPanelDismissed();
    }

    private final Context service;
    private final WindowManager windowManager;
    private final Listener listener;
    private View root;
    private View card;
    private View content;
    private SettingsController controller;
    private Rect hudBounds;

    public SettingsPanelWindow(Context service, WindowManager windowManager, Listener listener) {
        this.service = service;
        this.windowManager = windowManager;
        this.listener = listener;
    }

    public boolean isShowing() {
        return root != null;
    }

    public void show(Rect hudBounds) {
        if (root != null) return;
        if (!Settings.canDrawOverlays(service)) return;
        this.hudBounds = new Rect(hudBounds);
        Context themed = new ContextThemeWrapper(service, R.style.Theme_O2PHud_Panel);
        LayoutInflater inflater = LayoutInflater.from(themed);
        View panelRoot = inflater.inflate(R.layout.view_overlay_settings, null);
        LinearLayout panelCard = panelRoot.findViewById(R.id.settingsPanelCard);
        View panelContent = panelRoot.findViewById(R.id.settingsPanelContent);
        root = panelRoot;
        card = panelCard;
        content = panelContent;

        SettingsController.Host host = new SettingsController.Host() {
            @Override
            public void showMessage(String message) {
                Toast.makeText(service, message, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void openOverlayPermission() {
                try {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + service.getPackageName()))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    service.startActivity(intent);
                } catch (Throwable t) {
                    Toast.makeText(service, "Overlay permission settings unavailable", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void openUsageAccessSettings() {
                try {
                    service.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable t) {
                    Toast.makeText(service, "Usage access settings unavailable", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void requestNotificationFlow() {
                dismiss();
                listener.onOpenFullSettings(true);
            }

            @Override
            public void onOverlayToggled(boolean running) {
                if (!running) dismiss();
            }
        };
        controller = new SettingsController(themed, panelRoot, host);

        panelRoot.findViewById(R.id.panelDone).setOnClickListener(v -> dismiss());
        panelRoot.findViewById(R.id.panelFullSettings).setOnClickListener(v -> {
            dismiss();
            listener.onOpenFullSettings(false);
        });
        panelRoot.setOnClickListener(v -> dismiss());
        panelCard.setOnClickListener(v -> {
            // Consume taps on the card so they don't dismiss the panel.
        });
        panelRoot.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) dismiss();
                return true;
            }
            return false;
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                0,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.setTitle("O2P HUD settings");
        try {
            windowManager.addView(panelRoot, lp);
        } catch (Throwable t) {
            root = null;
            card = null;
            content = null;
            controller = null;
            Toast.makeText(service, "Cannot open settings panel", Toast.LENGTH_SHORT).show();
            return;
        }
        applyAppearance();
        panelRoot.post(() -> {
            positionCard();
            if (root != null) {
                root.requestFocus();
            }
        });
    }

    public void dismiss() {
        if (root == null) return;
        View view = root;
        root = null;
        card = null;
        content = null;
        controller = null;
        try {
            windowManager.removeView(view);
        } catch (Throwable ignored) {
            // already detached
        }
        listener.onPanelDismissed();
    }

    public void updateHudBounds(Rect bounds) {
        if (root == null || bounds == null) return;
        hudBounds.set(bounds);
        positionCard();
    }

    public void applyAppearance() {
        if (card == null || content == null) return;
        float container = Prefs.getPanelOpacity(service);
        float text = Prefs.getPanelTextOpacity(service);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(18));
        bg.setColor(ColorUtils.setAlphaComponent(Color.rgb(26, 28, 34), Math.round(255 * container)));
        int strokeAlpha = Math.round(0x33 * container);
        bg.setStroke(Math.max(1, dp(1)), (strokeAlpha << 24) | 0x00FFFFFF);
        card.setBackground(bg);
        content.setAlpha(text);
    }

    private void positionCard() {
        if (root == null || card == null) return;
        int rw = root.getWidth();
        int rh = root.getHeight();
        if (rw <= 0 || rh <= 0) return;
        int[] rootLoc = new int[2];
        root.getLocationOnScreen(rootLoc);
        int hudLeft = hudBounds.left - rootLoc[0];
        int hudTop = hudBounds.top - rootLoc[1];
        int hudRight = hudBounds.right - rootLoc[0];
        int hudBottom = hudBounds.bottom - rootLoc[1];

        int margin = dp(16);
        int gap = dp(12);
        int desiredW = Math.round(rw * 0.74f);
        int minW = Math.min(rw - 2 * margin, dp(460));
        int desiredH = Math.round(rh * 0.86f);
        int minH = Math.round(rh * 0.50f);
        int cardW = Math.min(Math.max(desiredW, minW), rw - 2 * margin);
        int cardH;
        int left;
        int top;

        int below = rh - hudBottom - gap - margin;
        int above = hudTop - gap - margin;
        if (below >= desiredH || (below >= above && below >= minH)) {
            top = Math.max(margin, hudBottom + gap);
            cardH = Math.max(dp(200), Math.min(desiredH, rh - top - margin));
            left = (rw - cardW) / 2;
        } else if (above >= minH) {
            cardH = Math.max(dp(200), Math.min(desiredH, above));
            top = Math.max(margin, hudTop - gap - cardH);
            left = (rw - cardW) / 2;
        } else {
            int leftSpace = hudLeft - gap - margin;
            int rightSpace = rw - hudRight - gap - margin;
            if (Math.max(leftSpace, rightSpace) >= minW) {
                if (rightSpace >= leftSpace) {
                    left = hudRight + gap;
                    cardW = Math.min(desiredW, rw - left - margin);
                } else {
                    cardW = Math.min(desiredW, leftSpace);
                    left = Math.max(margin, hudLeft - gap - cardW);
                }
                cardH = Math.max(dp(200), Math.min(desiredH, rh - 2 * margin));
                top = Math.max(margin, (rh - cardH) / 2);
            } else {
                cardW = Math.min(desiredW, rw - 2 * margin);
                cardH = Math.max(dp(200), Math.min(desiredH, rh - 2 * margin));
                left = (rw - cardW) / 2;
                top = (rh - cardH) / 2;
            }
        }
        left = Math.max(margin, Math.min(left, rw - cardW - margin));
        top = Math.max(margin, Math.min(top, rh - cardH - margin));
        FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) card.getLayoutParams();
        flp.width = cardW;
        flp.height = cardH;
        flp.leftMargin = left;
        flp.topMargin = top;
        flp.gravity = Gravity.TOP | Gravity.START;
        card.setLayoutParams(flp);
    }

    private int dp(int value) {
        DisplayMetrics dm = service.getResources().getDisplayMetrics();
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, dm));
    }
}
