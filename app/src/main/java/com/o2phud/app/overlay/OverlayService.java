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
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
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
    private static WeakReference<OverlayService> instance;

    private WindowManager windowManager;
    private OverlayHudView overlayView;
    private WindowManager.LayoutParams params;
    private MetricsEngine engine;
    private MetricsSnapshot lastSnapshot;
    private int notificationTick;
    private boolean overlayVisible;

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
        if (s != null) s.refreshConfig();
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
    }

    private void setOverlayVisible(boolean visible) {
        if (overlayVisible == visible) {
            if (engine != null) engine.setPaused(!visible);
            return;
        }
        overlayVisible = visible;
        if (overlayView != null) overlayView.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (engine != null) engine.setPaused(!visible);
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
        overlayView.configure(selected, rows, cols, layout, opacity);

        if (params != null) {
            int usedCols = OverlayHudView.usedColumns(cols, selected.size(), layout);
            float fraction = "list".equals(layout) ? 0.34f : Math.min(0.92f, 0.10f + usedCols * 0.13f);
            DisplayMetrics dm = getResources().getDisplayMetrics();
            params.width = Math.max(dp(120), Math.round(dm.widthPixels * fraction));
            if (windowManager != null) {
                try {
                    windowManager.updateViewLayout(overlayView, params);
                } catch (Throwable ignored) {
                    // view may be detached
                }
            }
        }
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
                Intent intent = new Intent(OverlayService.this, MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                try {
                    startActivity(intent);
                } catch (Throwable ignored) {
                    Toast.makeText(OverlayService.this, "Cannot open settings", Toast.LENGTH_SHORT).show();
                }
            }
        });
        overlayView.setOnTouchListener(new View.OnTouchListener() {
            float downX;
            float downY;
            int startX;
            int startY;
            boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                detector.onTouchEvent(event);
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        startX = params.x;
                        startY = params.y;
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - downX;
                        float dy = event.getRawY() - downY;
                        if (!dragging && (Math.abs(dx) > dp(4) || Math.abs(dy) > dp(4))) {
                            dragging = true;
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
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dragging) {
                            Prefs.setPosition(OverlayService.this, params.x, params.y);
                        }
                        dragging = false;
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
