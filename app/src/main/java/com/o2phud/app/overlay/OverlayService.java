package com.o2phud.app.overlay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.o2phud.app.MainActivity;
import com.o2phud.app.Metric;
import com.o2phud.app.Prefs;
import com.o2phud.app.R;
import com.o2phud.app.tile.PerfTileService;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

public class OverlayService extends Service {
    public static final String ACTION_START = "com.o2phud.app.action.START";
    public static final String ACTION_STOP = "com.o2phud.app.action.STOP";
    public static final String ACTION_REFRESH = "com.o2phud.app.action.REFRESH";
    public static final String ACTION_HIDE = "com.o2phud.app.action.HIDE";
    public static final String ACTION_SHOW = "com.o2phud.app.action.SHOW";

    private static final String CHANNEL_ID = "overlay";
    private static final int NOTIF_ID = 42;
    private static final long BURN_IN_INTERVAL_MS = 30_000L;
    // 5x5 grid in 2dp steps from -4dp to +4dp, starting at the centre and spiralling out.
    private static final int[][] BURN_IN_SPIRAL = {
            {2, 2}, {3, 2}, {3, 3}, {2, 3}, {1, 3}, {1, 2}, {1, 1}, {2, 1}, {3, 1},
            {4, 1}, {4, 2}, {4, 3}, {4, 4}, {3, 4}, {2, 4}, {1, 4}, {0, 4},
            {0, 3}, {0, 2}, {0, 1}, {0, 0}, {1, 0}, {2, 0}, {3, 0}, {4, 0}
    };
    private static final int BURN_IN_CYCLE = (BURN_IN_SPIRAL.length - 1) * 2;
    private static WeakReference<OverlayService> instance;

    private WindowManager windowManager;
    private OverlayHudView overlayView;
    private SettingsPanelWindow settingsPanel;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable configRefreshRunnable = this::refreshConfig;
    private WindowManager.LayoutParams params;
    private MetricsEngine engine;
    private MetricsSnapshot lastSnapshot;
    private int notificationTick;
    private boolean overlayVisible;
    private float hudScale = 1.0f;
    private float scaleTarget = 1.0f;
    private long lastScaleUiAt;
    private boolean longPressBlocked;
    private int anchorX;
    private int anchorY;
    private int burnInOffsetX;
    private int burnInOffsetY;
    private int burnInStep;
    private boolean touchingHud;
    private final Runnable burnInRunnable = this::onBurnInTick;

    public static void start(Context context) {
        Intent intent = new Intent(context, OverlayService.class).setAction(ACTION_START);
        ContextCompat.startForegroundService(context, intent);
        Prefs.setRunning(context, true);
        PerfTileService.requestUpdate(context);
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, OverlayService.class));
        Prefs.setRunning(context, false);
        PerfTileService.requestUpdate(context);
    }

    public static void refreshIfRunning(Context context) {
        OverlayService s = instance == null ? null : instance.get();
        if (s != null) s.scheduleConfigRefresh();
    }

    public static void refreshHudAppearanceIfRunning(Context context) {
        OverlayService s = instance == null ? null : instance.get();
        if (s != null) s.applyHudAppearanceNow();
    }

    public static void refreshPanelAppearanceIfRunning(Context context) {
        OverlayService s = instance == null ? null : instance.get();
        if (s != null) s.applyPanelAppearanceNow();
    }

    public static void refreshBurnInIfRunning(Context context) {
        OverlayService s = instance == null ? null : instance.get();
        if (s != null) s.onBurnInSettingChanged();
    }

    public static String burnInState() {
        OverlayService s = instance == null ? null : instance.get();
        if (s == null) return "service not running";
        return (Prefs.isBurnInProtection(s) ? "on" : "off")
                + " · offset=" + s.burnInOffsetX + "," + s.burnInOffsetY
                + " · step=" + s.burnInStep;
    }

    private void scheduleConfigRefresh() {
        mainHandler.removeCallbacks(configRefreshRunnable);
        mainHandler.post(configRefreshRunnable);
    }

    public static void hideIfRunning(Context context) {
        OverlayService s = instance == null ? null : instance.get();
        if (s != null) s.setOverlayVisible(false);
    }

    public static void showIfRunning(Context context) {
        OverlayService s = instance == null ? null : instance.get();
        if (s != null) s.setOverlayVisible(true);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = new WeakReference<>(this);
        createChannel();
        startForegroundCompat(buildNotification("Starting…"));
        Prefs.setRunning(this, true);
        PerfTileService.requestUpdate(this);

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        settingsPanel = new SettingsPanelWindow(this, windowManager, new SettingsPanelWindow.Listener() {
            @Override
            public void onOpenFullSettings(boolean setup) {
                Intent intent = new Intent(OverlayService.this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                if (setup) intent.putExtra("setup", true);
                try {
                    startActivity(intent);
                } catch (Throwable ignored) {
                    Toast.makeText(OverlayService.this, "Cannot open settings", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onPanelDismissed() {
                // The HUD takes touches again as soon as the panel window is removed.
                resumeBurnInIfAllowed();
            }
        });
        engine = new MetricsEngine(this, snapshot -> {
            lastSnapshot = snapshot;
            if (overlayView != null) overlayView.apply(snapshot);
            notificationTick++;
            if (notificationTick % 5 == 0) {
                Notification n = buildNotification(notificationText(snapshot));
                NotificationManager nm = getSystemService(NotificationManager.class);
                if (nm != null) nm.notify(NOTIF_ID, n);
            }
        });
        engine.start();
        hudScale = Prefs.getScale(this);

        if (!Settings.canDrawOverlays(this)) {
            Prefs.setRunning(this, false);
            PerfTileService.requestUpdate(this);
            stopSelf();
            return;
        }
        showOverlay();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_HIDE.equals(action)) {
            setOverlayVisible(false);
            return START_STICKY;
        }
        if (ACTION_SHOW.equals(action)) {
            setOverlayVisible(true);
            return START_STICKY;
        }
        if (ACTION_REFRESH.equals(action)) {
            refreshConfig();
            return START_STICKY;
        }
        showOverlay();
        refreshConfig();
        return START_STICKY;
    }

    private void showOverlay() {
        if (windowManager == null) return;
        if (overlayView == null) {
            overlayView = new OverlayHudView(this);
            params = baseParams();
            anchorX = params.x;
            anchorY = params.y;
            burnInOffsetX = 0;
            burnInOffsetY = 0;
            burnInStep = 0;
            configureOverlay();
            attachDrag();
            try {
                windowManager.addView(overlayView, params);
            } catch (Throwable t) {
                // Permission can disappear while the service is alive.
                overlayView = null;
                stopSelf();
                return;
            }
        }
        overlayVisible = true;
        overlayView.setVisibility(View.VISIBLE);
        if (engine != null) engine.setPaused(false);
        resumeBurnInIfAllowed();
    }

    private void setOverlayVisible(boolean visible) {
        if (!visible && settingsPanel != null) settingsPanel.dismiss();
        if (overlayVisible == visible) {
            if (engine != null) engine.setPaused(!visible);
            if (visible) resumeBurnInIfAllowed(); else pauseBurnIn();
            return;
        }
        overlayVisible = visible;
        if (overlayView != null) overlayView.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (engine != null) engine.setPaused(!visible);
        if (visible) resumeBurnInIfAllowed(); else pauseBurnIn();
    }

    private WindowManager.LayoutParams baseParams() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int width = Math.round(dm.widthPixels * 0.49f);
        int x = Prefs.getX(this);
        int y = Prefs.getY(this);
        if (x < 0) x = dp(16);
        if (y < 0) y = dp(16);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                width,
                WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        p.x = x;
        p.y = y;
        return p;
    }

    private void refreshConfig() {
        if (overlayView == null) return;
        hudScale = Prefs.getScale(this);
        configureOverlay();
    }

    private void configureOverlay() {
        if (overlayView == null) return;
        List<Metric> selected = Prefs.selectedInOrder(this);
        int capacity = Math.max(1, Prefs.capacity(this));
        if (selected.size() > capacity) selected = new ArrayList<>(selected.subList(0, capacity));
        int rows = Prefs.getRows(this);
        int cols = Prefs.getCols(this);
        String layout = Prefs.getLayout(this);
        float opacity = Prefs.getOpacity(this);
        float textOpacity = Prefs.getTextOpacity(this);
        overlayView.configure(selected, rows, cols, layout, opacity, textOpacity, hudScale);
        if (lastSnapshot != null) overlayView.apply(lastSnapshot);

        if (params != null) {
            int usedCols = OverlayHudView.usedColumns(cols, selected.size(), layout);
            float base = "list".equals(layout) ? 0.34f : 0.10f + usedCols * 0.13f;
            float fraction = Math.min(0.92f, base * hudScale);
            DisplayMetrics dm = getResources().getDisplayMetrics();
            params.width = Math.max(dp(90), Math.round(dm.widthPixels * fraction));
            // Keep the anchor inside the screen after resizing, then apply the current burn-in offset.
            applyHudPosition();
            refreshPanelPlacement();
        }
    }

    /** Applies anchor + burn-in offset (clamped on-screen) to the live overlay window. */
    private void applyHudPosition() {
        if (overlayView == null || params == null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int maxX = Math.max(0, dm.widthPixels - params.width);
        int maxY = Math.max(0, dm.heightPixels - dp(60));
        anchorX = Math.max(0, Math.min(anchorX, maxX));
        anchorY = Math.max(0, Math.min(anchorY, maxY));
        params.x = Math.max(0, Math.min(anchorX + burnInOffsetX, maxX));
        params.y = Math.max(0, Math.min(anchorY + burnInOffsetY, maxY));
        if (windowManager != null) {
            try {
                windowManager.updateViewLayout(overlayView, params);
            } catch (Throwable ignored) {
                // view may be detached
            }
        }
    }

    private boolean burnInAllowedNow() {
        if (overlayView == null || params == null || !overlayVisible) return false;
        if (touchingHud || (settingsPanel != null && settingsPanel.isShowing())) return false;
        if (!Prefs.isBurnInProtection(this)) return false;
        PowerManager pm = getSystemService(PowerManager.class);
        return pm == null || pm.isInteractive();
    }

    private void pauseBurnIn() {
        mainHandler.removeCallbacks(burnInRunnable);
    }

    private void resumeBurnInIfAllowed() {
        mainHandler.removeCallbacks(burnInRunnable);
        if (burnInAllowedNow()) {
            mainHandler.postDelayed(burnInRunnable, BURN_IN_INTERVAL_MS);
        }
    }

    private void onBurnInSettingChanged() {
        if (!Prefs.isBurnInProtection(this)) {
            pauseBurnIn();
            if (burnInOffsetX != 0 || burnInOffsetY != 0 || burnInStep != 0) {
                burnInOffsetX = 0;
                burnInOffsetY = 0;
                burnInStep = 0;
                applyHudPosition();
                refreshPanelPlacement();
            }
        } else {
            resumeBurnInIfAllowed();
        }
    }

    private void onBurnInTick() {
        if (!burnInAllowedNow()) {
            PowerManager pm = getSystemService(PowerManager.class);
            boolean screenWasOff = pm != null && !pm.isInteractive();
            if (screenWasOff && overlayVisible && !touchingHud
                    && settingsPanel != null && !settingsPanel.isShowing()
                    && Prefs.isBurnInProtection(this)) {
                // No wakelock: the delay simply resumes after the panel wakes.
                mainHandler.postDelayed(burnInRunnable, BURN_IN_INTERVAL_MS);
            }
            return;
        }
        burnInStep = (burnInStep + 1) % BURN_IN_CYCLE;
        int[] grid = BURN_IN_SPIRAL[burnInStep < BURN_IN_SPIRAL.length
                ? burnInStep : BURN_IN_CYCLE - burnInStep];
        burnInOffsetX = dp((grid[0] - 2) * 2);
        burnInOffsetY = dp((grid[1] - 2) * 2);
        applyHudPosition();
        refreshPanelPlacement();
        mainHandler.postDelayed(burnInRunnable, BURN_IN_INTERVAL_MS);
    }

    private void applyScaleLive() {
        configureOverlay();
    }

    private void applyHudAppearanceNow() {
        if (overlayView == null) return;
        overlayView.applyAppearance(Prefs.getOpacity(this), Prefs.getTextOpacity(this));
        refreshPanelPlacement();
    }

    private void applyPanelAppearanceNow() {
        if (settingsPanel != null) settingsPanel.applyAppearance();
    }

    private void showSettingsPanel() {
        if (settingsPanel == null || overlayView == null || settingsPanel.isShowing()) return;
        Rect bounds = hudBounds();
        if (bounds == null) return;
        pauseBurnIn();
        settingsPanel.show(bounds);
        if (!settingsPanel.isShowing()) resumeBurnInIfAllowed();
    }

    private Rect hudBounds() {
        if (overlayView == null) return null;
        int[] loc = new int[2];
        overlayView.getLocationOnScreen(loc);
        int w = overlayView.getWidth();
        int h = overlayView.getHeight();
        if (w <= 0 || h <= 0) {
            if (params == null) return null;
            int fallbackH = dp(80);
            return new Rect(params.x, params.y, params.x + params.width, params.y + fallbackH);
        }
        return new Rect(loc[0], loc[1], loc[0] + w, loc[1] + h);
    }

    private void refreshPanelPlacement() {
        if (settingsPanel == null || !settingsPanel.isShowing() || overlayView == null) return;
        overlayView.post(() -> {
            if (settingsPanel == null || !settingsPanel.isShowing()) return;
            Rect bounds = overlayView.isAttachedToWindow() ? hudBounds() : null;
            if (bounds != null) settingsPanel.updateHudBounds(bounds);
        });
    }

    private void attachDrag() {
        if (overlayView == null) return;

        final GestureDetector detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (longPressBlocked) return;
                showSettingsPanel();
            }
        });

        final ScaleGestureDetector scaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector d) {
                        longPressBlocked = true;
                        scaleTarget = hudScale;
                        lastScaleUiAt = 0L;
                        return true;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        scaleTarget = Prefs.clampScale(scaleTarget * d.getScaleFactor());
                        long now = SystemClock.uptimeMillis();
                        if (now - lastScaleUiAt >= 40L) {
                            lastScaleUiAt = now;
                            if (Math.abs(scaleTarget - hudScale) > 0.001f) {
                                hudScale = scaleTarget;
                                applyScaleLive();
                            }
                        }
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector d) {
                        if (Math.abs(scaleTarget - hudScale) > 0.001f) {
                            hudScale = scaleTarget;
                            applyScaleLive();
                        }
                        Prefs.setScale(OverlayService.this, hudScale);
                        scaleTarget = hudScale;
                        lastScaleUiAt = 0L;
                        longPressBlocked = true;
                    }
                });

        overlayView.setOnTouchListener(new View.OnTouchListener() {
            float downX;
            float downY;
            int startX;
            int startY;
            boolean dragging;
            boolean multiTouch;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                scaleDetector.onTouchEvent(event);
                final int action = event.getActionMasked();

                if (action == MotionEvent.ACTION_DOWN) {
                    longPressBlocked = false;
                    multiTouch = false;
                    dragging = false;
                    touchingHud = true;
                    pauseBurnIn();
                    downX = event.getRawX();
                    downY = event.getRawY();
                    startX = params.x;
                    startY = params.y;
                } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
                    multiTouch = true;
                    dragging = false;
                    longPressBlocked = true;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    if (event.getPointerCount() > 1 || scaleDetector.isInProgress() || multiTouch) {
                        multiTouch = true;
                        dragging = false;
                        longPressBlocked = true;
                    }
                }

                if (!multiTouch && !scaleDetector.isInProgress()) {
                    detector.onTouchEvent(event);
                }

                switch (action) {
                    case MotionEvent.ACTION_DOWN:
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (multiTouch || event.getPointerCount() > 1 || scaleDetector.isInProgress()) {
                            return true;
                        }
                        float dx = event.getRawX() - downX;
                        float dy = event.getRawY() - downY;
                        if (!dragging && (Math.abs(dx) > dp(4) || Math.abs(dy) > dp(4))) {
                            dragging = true;
                            longPressBlocked = true;
                        }
                        if (dragging) {
                            DisplayMetrics dm = getResources().getDisplayMetrics();
                            params.x = Math.max(0, Math.min(dm.widthPixels - params.width, startX + (int) dx));
                            params.y = Math.max(0, Math.min(dm.heightPixels - dp(60), startY + (int) dy));
                            try {
                                windowManager.updateViewLayout(overlayView, params);
                            } catch (Throwable ignored) {
                                // ignore
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_POINTER_UP:
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dragging || multiTouch || scaleDetector.isInProgress()) {
                            // Rebase the anchor on the drop/resize position with no visual jump.
                            anchorX = params.x;
                            anchorY = params.y;
                            burnInOffsetX = 0;
                            burnInOffsetY = 0;
                            burnInStep = 0;
                            Prefs.setPosition(OverlayService.this, anchorX, anchorY);
                        }
                        dragging = false;
                        multiTouch = false;
                        touchingHud = false;
                        resumeBurnInIfAllowed();
                        return true;
                }
                return false;
            }
        });
    }

    private void createChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "Performance overlay", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Ongoing performance overlay service");
        channel.setShowBadge(false);
        channel.setSound(null, null);
        channel.enableVibration(false);
        nm.createNotificationChannel(channel);
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, notification);
        }
    }

    private Notification buildNotification(String text) {
        Intent settings = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent settingsPi = PendingIntent.getActivity(
                this, 1, settings, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, OverlayService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(
                this, 2, stop, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_perf)
                .setContentTitle("Performance overlay")
                .setContentText(text)
                .setContentIntent(settingsPi)
                .setOngoing(true)
                .setSilent(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(0, "Settings", settingsPi)
                .addAction(0, "Stop", stopPi)
                .build();
    }

    private String notificationText(MetricsSnapshot s) {
        if (s == null) return "Running";
        String fps = s.get(Metric.FPS);
        String power = s.get(Metric.POWER);
        StringBuilder b = new StringBuilder("Running");
        if (!"--".equals(fps)) b.append(" · ").append(fps).append(" FPS");
        if (!"--".equals(power)) b.append(" · ").append(power);
        return b.toString();
    }

    @Override
    public void onDestroy() {
        mainHandler.removeCallbacks(configRefreshRunnable);
        pauseBurnIn();
        if (settingsPanel != null) settingsPanel.dismiss();
        if (engine != null) engine.stop();
        if (overlayView != null && windowManager != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (Throwable ignored) {
                // already detached
            }
        }
        overlayView = null;
        Prefs.setRunning(this, false);
        PerfTileService.requestUpdate(this);
        instance = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
