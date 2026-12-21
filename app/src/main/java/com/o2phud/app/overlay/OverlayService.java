package com.o2phud.app.overlay;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Insets;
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
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.animation.DecelerateInterpolator;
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

    private static final int SNAP_MARGIN_DP = 16;
    private static final int MAGNETIC_SNAP_DP = 48;
    private static final long SNAP_GLIDE_MS = 180L;
    private static final String[] SNAP_SLOTS = {
            Prefs.SNAP_TOP_CENTER, Prefs.SNAP_BOTTOM_CENTER,
            Prefs.SNAP_TOP_LEFT, Prefs.SNAP_TOP_RIGHT,
            Prefs.SNAP_BOTTOM_LEFT, Prefs.SNAP_BOTTOM_RIGHT,
            Prefs.SNAP_LEFT_MIDDLE, Prefs.SNAP_RIGHT_MIDDLE,
            Prefs.SNAP_CENTER
    };
    private static final String[] CORNER_SLOTS = {
            Prefs.SNAP_TOP_LEFT, Prefs.SNAP_TOP_RIGHT,
            Prefs.SNAP_BOTTOM_LEFT, Prefs.SNAP_BOTTOM_RIGHT
    };
    private static final String[] WIDE_BAR_ORDER = {
            Prefs.SNAP_TOP_CENTER, Prefs.SNAP_BOTTOM_CENTER,
            Prefs.SNAP_TOP_LEFT, Prefs.SNAP_TOP_RIGHT,
            Prefs.SNAP_BOTTOM_LEFT, Prefs.SNAP_BOTTOM_RIGHT,
            Prefs.SNAP_LEFT_MIDDLE, Prefs.SNAP_RIGHT_MIDDLE,
            Prefs.SNAP_CENTER
    };
    private static final String[] COMPACT_ORDER = {
            Prefs.SNAP_TOP_LEFT, Prefs.SNAP_TOP_RIGHT,
            Prefs.SNAP_BOTTOM_LEFT, Prefs.SNAP_BOTTOM_RIGHT,
            Prefs.SNAP_CENTER, Prefs.SNAP_TOP_CENTER, Prefs.SNAP_BOTTOM_CENTER,
            Prefs.SNAP_LEFT_MIDDLE, Prefs.SNAP_RIGHT_MIDDLE
    };

    private static WeakReference<OverlayService> instance;

    private WindowManager windowManager;
    private OverlayHudView overlayView;
    private SettingsPanelWindow settingsPanel;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable configRefreshRunnable = this::refreshConfig;
    private WindowManager.LayoutParams params;
    private MetricsEngine engine;
    private MetricsSnapshot lastSnapshot;
    private long lastNotificationAt;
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
    private ValueAnimator snapAnimator;
    private String lastShapeClass;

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

    public static void snapIfRunning(Context context) {
        OverlayService s = instance == null ? null : instance.get();
        if (s != null) s.snapHud();
    }

    public static String snapSlotLabel(String slot) {
        if (slot == null) return "Free";
        switch (slot) {
            case Prefs.SNAP_TOP_CENTER: return "Top center";
            case Prefs.SNAP_BOTTOM_CENTER: return "Bottom center";
            case Prefs.SNAP_TOP_LEFT: return "Top left";
            case Prefs.SNAP_TOP_RIGHT: return "Top right";
            case Prefs.SNAP_BOTTOM_LEFT: return "Bottom left";
            case Prefs.SNAP_BOTTOM_RIGHT: return "Bottom right";
            case Prefs.SNAP_LEFT_MIDDLE: return "Left middle";
            case Prefs.SNAP_RIGHT_MIDDLE: return "Right middle";
            case Prefs.SNAP_CENTER: return "Center";
            default: return "Free";
        }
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
            long now = SystemClock.elapsedRealtime();
            if (now - lastNotificationAt >= 5_000L) {
                lastNotificationAt = now;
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
            overlayView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                    onHudLayoutChanged();
                }
            });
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
        overlayView.post(this::onHudLayoutChanged);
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
        if (visible) {
            resumeBurnInIfAllowed();
            overlayView.post(this::onHudLayoutChanged);
        } else {
            pauseBurnIn();
        }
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
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int[] usable = new int[2];
        usableSize(usable);
        int maxWidth = Math.max(dp(90), Math.min(Math.round(dm.widthPixels * 0.92f),
                usable[0] - 2 * dp(SNAP_MARGIN_DP)));
        overlayView.configure(selected, rows, cols, layout, opacity, textOpacity, hudScale,
                Prefs.getGapH(this), Prefs.getGapV(this), maxWidth);
        if (lastSnapshot != null) overlayView.apply(lastSnapshot);

        if (params != null) {
            if ("list".equals(layout)) {
                int baseWidth = Math.round(dm.widthPixels * Math.min(0.92f, 0.34f * hudScale));
                params.width = Math.max(dp(90), Math.min(maxWidth, baseWidth));
            } else {
                // Grid width is content-driven: tight at 0 dp horizontal spacing, and every
                // added dp of spacing becomes a real gap between columns.
                params.width = Math.max(dp(90), Math.min(maxWidth, overlayView.getDesiredWidthPx()));
            }
            applyHudPosition();
            if (Prefs.SNAP_FREE.equals(Prefs.getSnapSlot(this))) {
                lastShapeClass = shapeClassForPrefs();
            }
        }
    }

    /** Applies anchor + burn-in offset (clamped on-screen) to the live overlay window. */
    private void applyHudPosition() {
        if (overlayView == null || params == null) return;
        int[] usable = new int[2];
        usableSize(usable);
        int maxX = Math.max(0, usable[0] - params.width);
        int maxY = Math.max(0, usable[1] - hudHeightPx());
        anchorX = Math.max(0, Math.min(anchorX, maxX));
        anchorY = Math.max(0, Math.min(anchorY, maxY));
        params.x = Math.max(0, Math.min(anchorX + burnInOffsetX, maxX));
        params.y = Math.max(0, Math.min(anchorY + burnInOffsetY, maxY));
        updateViewLayoutSafe();
    }

    private void updateViewLayoutSafe() {
        if (overlayView == null || params == null || windowManager == null) return;
        try {
            windowManager.updateViewLayout(overlayView, params);
        } catch (Throwable ignored) {
            // view may be detached
        }
    }

    private void usableSize(int[] out) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int w = dm.widthPixels;
        int h = dm.heightPixels;
        if (Build.VERSION.SDK_INT >= 30 && windowManager != null) {
            try {
                WindowMetrics metrics = windowManager.getCurrentWindowMetrics();
                Rect bounds = metrics.getBounds();
                WindowInsets wi = metrics.getWindowInsets();
                Insets bars = wi.getInsetsIgnoringVisibility(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                w = Math.max(1, bounds.width() - bars.left - bars.right);
                h = Math.max(1, bounds.height() - bars.top - bars.bottom);
            } catch (Throwable ignored) {
                // fall back to display metrics
            }
        }
        out[0] = w;
        out[1] = h;
    }

    private int hudHeightPx() {
        if (overlayView != null && overlayView.getHeight() > 0) return overlayView.getHeight();
        if (overlayView != null && overlayView.getMeasuredHeight() > 0) return overlayView.getMeasuredHeight();
        if (params != null && params.height > 0) return params.height;
        return dp(80);
    }

    // ---- Natural snapping ----

    private String shapeClassForPrefs() {
        String layout = Prefs.getLayout(this);
        if ("list".equals(layout)) return "tall";
        int capacity = Math.max(1, Prefs.capacity(this));
        int selectedCount = Math.min(Prefs.selectedInOrder(this).size(), capacity);
        if (selectedCount <= 0) selectedCount = 1;
        int cols = Prefs.getCols(this);
        int usedCols = OverlayHudView.usedColumns(cols, selectedCount, layout);
        int usedRows = (int) Math.ceil(selectedCount / (double) usedCols);
        if (usedRows == 1 && usedCols > 1) return "wide";
        if (usedCols == 1 && usedRows > 1) return "tall";
        return "compact";
    }

    private int[] targetForSlot(String slot, int hudW, int hudH, int W, int H) {
        int margin = dp(SNAP_MARGIN_DP);
        int x;
        int y;
        switch (slot) {
            case Prefs.SNAP_TOP_CENTER:
                x = (W - hudW) / 2; y = margin; break;
            case Prefs.SNAP_BOTTOM_CENTER:
                x = (W - hudW) / 2; y = H - margin - hudH; break;
            case Prefs.SNAP_TOP_LEFT:
                x = margin; y = margin; break;
            case Prefs.SNAP_TOP_RIGHT:
                x = W - margin - hudW; y = margin; break;
            case Prefs.SNAP_BOTTOM_LEFT:
                x = margin; y = H - margin - hudH; break;
            case Prefs.SNAP_BOTTOM_RIGHT:
                x = W - margin - hudW; y = H - margin - hudH; break;
            case Prefs.SNAP_LEFT_MIDDLE:
                x = margin; y = (H - hudH) / 2; break;
            case Prefs.SNAP_RIGHT_MIDDLE:
                x = W - margin - hudW; y = (H - hudH) / 2; break;
            case Prefs.SNAP_CENTER:
                x = (W - hudW) / 2; y = (H - hudH) / 2; break;
            default:
                x = margin; y = margin; break;
        }
        x = Math.max(0, Math.min(x, Math.max(0, W - hudW)));
        y = Math.max(0, Math.min(y, Math.max(0, H - hudH)));
        return new int[]{x, y};
    }

    private boolean isSlotEligible(String slot, int hudW, int hudH, int W, int H) {
        int margin = dp(SNAP_MARGIN_DP);
        double freeW = W - hudW;
        double freeH = H - hudH;
        if (freeW < 2 * margin || freeH < 2 * margin) return false;
        switch (slot) {
            case Prefs.SNAP_TOP_CENTER:
            case Prefs.SNAP_BOTTOM_CENTER:
                return (freeH - margin) >= 0.25 * H;
            case Prefs.SNAP_TOP_LEFT:
            case Prefs.SNAP_TOP_RIGHT:
            case Prefs.SNAP_BOTTOM_LEFT:
            case Prefs.SNAP_BOTTOM_RIGHT:
                return (freeW - margin) >= 0.25 * W && (freeH - margin) >= 0.25 * H;
            case Prefs.SNAP_LEFT_MIDDLE:
            case Prefs.SNAP_RIGHT_MIDDLE:
                return (freeW - margin) >= 0.25 * W;
            case Prefs.SNAP_CENTER:
                return freeW >= 0.20 * W && freeH >= 0.20 * H;
            default:
                return false;
        }
    }

    private String preferredSlotForClass(String shapeClass, int hudW, int hudH, int W, int H) {
        if ("wide".equals(shapeClass)) {
            for (String slot : WIDE_BAR_ORDER) {
                if (isSlotEligible(slot, hudW, hudH, W, H)) return slot;
            }
        } else if ("tall".equals(shapeClass)) {
            String lastSide = Prefs.getLastVerticalSide(this);
            String first = "right".equals(lastSide) ? Prefs.SNAP_RIGHT_MIDDLE : Prefs.SNAP_LEFT_MIDDLE;
            String second = "right".equals(lastSide) ? Prefs.SNAP_LEFT_MIDDLE : Prefs.SNAP_RIGHT_MIDDLE;
            String[] tallOrder = {
                    first, second, Prefs.SNAP_TOP_CENTER, Prefs.SNAP_BOTTOM_CENTER,
                    Prefs.SNAP_TOP_LEFT, Prefs.SNAP_TOP_RIGHT,
                    Prefs.SNAP_BOTTOM_LEFT, Prefs.SNAP_BOTTOM_RIGHT, Prefs.SNAP_CENTER
            };
            for (String slot : tallOrder) {
                if (isSlotEligible(slot, hudW, hudH, W, H)) return slot;
            }
        } else {
            String bestCorner = null;
            long bestDist = Long.MAX_VALUE;
            for (String slot : CORNER_SLOTS) {
                if (!isSlotEligible(slot, hudW, hudH, W, H)) continue;
                int[] t = targetForSlot(slot, hudW, hudH, W, H);
                long dx = (long) params.x - t[0];
                long dy = (long) params.y - t[1];
                long dist = dx * dx + dy * dy;
                if (dist < bestDist) {
                    bestDist = dist;
                    bestCorner = slot;
                }
            }
            if (bestCorner != null) return bestCorner;
            if (isSlotEligible(Prefs.SNAP_CENTER, hudW, hudH, W, H)) return Prefs.SNAP_CENTER;
            for (String slot : COMPACT_ORDER) {
                if (isSlotEligible(slot, hudW, hudH, W, H)) return slot;
            }
        }
        return null;
    }

    private String chooseAutoSlot(String current, String shapeClass, int hudW, int hudH, int W, int H) {
        boolean sameShape = lastShapeClass == null || shapeClass.equals(lastShapeClass);
        if (!Prefs.SNAP_FREE.equals(current) && sameShape && isSlotEligible(current, hudW, hudH, W, H)) {
            return current;
        }
        String preferred = preferredSlotForClass(shapeClass, hudW, hudH, W, H);
        if (preferred != null) return preferred;
        if (!Prefs.SNAP_FREE.equals(current) && isSlotEligible(current, hudW, hudH, W, H)) return current;
        return Prefs.SNAP_TOP_LEFT;
    }

    private void onHudLayoutChanged() {
        if (overlayView == null || params == null) return;
        if (snapAnimator != null && snapAnimator.isRunning()) return;
        applyAutoResnapIfNeeded();
    }

    private void applyAutoResnapIfNeeded() {
        if (overlayView == null || params == null) return;
        String current = Prefs.getSnapSlot(this);
        String shapeClass = shapeClassForPrefs();
        if (Prefs.SNAP_FREE.equals(current)) {
            lastShapeClass = shapeClass;
            return;
        }
        int hudW = params.width > 0 ? params.width : overlayView.getWidth();
        int hudH = hudHeightPx();
        if (hudW <= 0 || hudH <= 0) return;
        int[] usable = new int[2];
        usableSize(usable);
        String choice = chooseAutoSlot(current, shapeClass, hudW, hudH, usable[0], usable[1]);
        lastShapeClass = shapeClass;
        if (choice == null) return;
        int[] target = targetForSlot(choice, hudW, hudH, usable[0], usable[1]);
        if (!choice.equals(current)) {
            startSnapGlide(target[0], target[1], choice, true);
        } else if (snapAnimator == null) {
            applySnapAnchored(target[0], target[1], choice);
        }
    }

    private void applySnapAnchored(int x, int y, String slot) {
        if (overlayView == null || params == null) return;
        burnInOffsetX = 0;
        burnInOffsetY = 0;
        burnInStep = 0;
        anchorX = x;
        anchorY = y;
        params.x = x;
        params.y = y;
        updateViewLayoutSafe();
        Prefs.setPosition(this, anchorX, anchorY);
        Prefs.setSnapSlot(this, slot);
        recordLastVerticalSide(slot);
    }

    private void snapHud() {
        if (overlayView == null || params == null) return;
        int hudW = params.width > 0 ? params.width : overlayView.getWidth();
        int hudH = hudHeightPx();
        if (hudW <= 0 || hudH <= 0) return;
        int[] usable = new int[2];
        usableSize(usable);
        String shapeClass = shapeClassForPrefs();
        String slot = preferredSlotForClass(shapeClass, hudW, hudH, usable[0], usable[1]);
        if (slot == null) slot = Prefs.SNAP_TOP_LEFT;
        int[] target = targetForSlot(slot, hudW, hudH, usable[0], usable[1]);
        lastShapeClass = shapeClass;
        startSnapGlide(target[0], target[1], slot, overlayVisible && overlayView.isShown());
    }

    private void startSnapGlide(int targetX, int targetY, String slot, boolean allowAnimate) {
        if (overlayView == null || params == null) return;
        cancelSnapAnimation();
        pauseBurnIn();
        burnInOffsetX = 0;
        burnInOffsetY = 0;
        burnInStep = 0;

        int[] usable = new int[2];
        usableSize(usable);
        int finalX = Math.max(0, Math.min(targetX, Math.max(0, usable[0] - params.width)));
        int finalY = Math.max(0, Math.min(targetY, Math.max(0, usable[1] - hudHeightPx())));
        int startX = params.x;
        int startY = params.y;

        Prefs.setSnapSlot(this, slot);
        recordLastVerticalSide(slot);

        boolean animate = allowAnimate && overlayView.isShown() && (startX != finalX || startY != finalY);
        if (!animate) {
            anchorX = finalX;
            anchorY = finalY;
            params.x = finalX;
            params.y = finalY;
            updateViewLayoutSafe();
            Prefs.setPosition(this, anchorX, anchorY);
            resumeBurnInIfAllowed();
            return;
        }

        final int fx = finalX;
        final int fy = finalY;
        final String targetSlot = slot;
        snapAnimator = ValueAnimator.ofFloat(0f, 1f);
        snapAnimator.setDuration(SNAP_GLIDE_MS);
        snapAnimator.setInterpolator(new DecelerateInterpolator());
        snapAnimator.addUpdateListener(a -> {
            if (overlayView == null || params == null || snapAnimator != a) return;
            float f = (float) a.getAnimatedValue();
            params.x = Math.round(startX + (fx - startX) * f);
            params.y = Math.round(startY + (fy - startY) * f);
            updateViewLayoutSafe();
        });
        snapAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (snapAnimator != animation) return;
                snapAnimator = null;
                if (overlayView != null && params != null) {
                    burnInOffsetX = 0;
                    burnInOffsetY = 0;
                    burnInStep = 0;
                    anchorX = fx;
                    anchorY = fy;
                    params.x = fx;
                    params.y = fy;
                    updateViewLayoutSafe();
                    Prefs.setPosition(OverlayService.this, anchorX, anchorY);
                    Prefs.setSnapSlot(OverlayService.this, targetSlot);
                    recordLastVerticalSide(targetSlot);
                }
                resumeBurnInIfAllowed();
            }
        });
        snapAnimator.start();
    }

    private void cancelSnapAnimation() {
        if (snapAnimator != null) {
            ValueAnimator a = snapAnimator;
            snapAnimator = null;
            a.removeAllUpdateListeners();
            a.removeAllListeners();
            a.cancel();
        }
    }

    private void recordLastVerticalSide(String slot) {
        if (Prefs.SNAP_LEFT_MIDDLE.equals(slot)) Prefs.setLastVerticalSide(this, "left");
        else if (Prefs.SNAP_RIGHT_MIDDLE.equals(slot)) Prefs.setLastVerticalSide(this, "right");
    }

    private boolean tryMagneticSnap() {
        if (overlayView == null || params == null) return false;
        int hudW = params.width > 0 ? params.width : overlayView.getWidth();
        int hudH = hudHeightPx();
        if (hudW <= 0 || hudH <= 0) return false;
        int[] usable = new int[2];
        usableSize(usable);
        long maxDist = dp(MAGNETIC_SNAP_DP);
        long maxDist2 = maxDist * maxDist;
        String best = null;
        int bestX = 0;
        int bestY = 0;
        long bestDist = Long.MAX_VALUE;
        for (String slot : SNAP_SLOTS) {
            if (!isSlotEligible(slot, hudW, hudH, usable[0], usable[1])) continue;
            int[] t = targetForSlot(slot, hudW, hudH, usable[0], usable[1]);
            long dx = (long) params.x - t[0];
            long dy = (long) params.y - t[1];
            long dist = dx * dx + dy * dy;
            if (dist <= maxDist2 && dist < bestDist) {
                bestDist = dist;
                best = slot;
                bestX = t[0];
                bestY = t[1];
            }
        }
        if (best == null) return false;
        lastShapeClass = shapeClassForPrefs();
        startSnapGlide(bestX, bestY, best, true);
        return true;
    }

    // ---- Burn-in protection ----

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
        mainHandler.postDelayed(burnInRunnable, BURN_IN_INTERVAL_MS);
    }

    private void applyScaleLive() {
        configureOverlay();
    }

    private void applyHudAppearanceNow() {
        if (overlayView == null) return;
        overlayView.applyAppearance(Prefs.getOpacity(this), Prefs.getTextOpacity(this));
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
                    if (snapAnimator != null) {
                        cancelSnapAnimation();
                        anchorX = params.x;
                        anchorY = params.y;
                        burnInOffsetX = 0;
                        burnInOffsetY = 0;
                        burnInStep = 0;
                        Prefs.setPosition(OverlayService.this, anchorX, anchorY);
                        Prefs.setSnapSlot(OverlayService.this, Prefs.SNAP_FREE);
                    }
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
                            Prefs.setSnapSlot(OverlayService.this, Prefs.SNAP_FREE);
                        }
                        if (dragging) {
                            int[] usable = new int[2];
                            usableSize(usable);
                            int maxX = Math.max(0, usable[0] - params.width);
                            int maxY = Math.max(0, usable[1] - hudHeightPx());
                            params.x = Math.max(0, Math.min(maxX, startX + (int) dx));
                            params.y = Math.max(0, Math.min(maxY, startY + (int) dy));
                            updateViewLayoutSafe();
                        }
                        return true;
                    case MotionEvent.ACTION_POINTER_UP:
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        boolean cancelled = action == MotionEvent.ACTION_CANCEL;
                        boolean wasDragging = dragging;
                        boolean wasMulti = multiTouch || scaleDetector.isInProgress();
                        dragging = false;
                        multiTouch = false;
                        touchingHud = false;
                        if (wasDragging && !wasMulti) {
                            if (!cancelled && tryMagneticSnap()) {
                                return true;
                            }
                            Prefs.setSnapSlot(OverlayService.this, Prefs.SNAP_FREE);
                            anchorX = params.x;
                            anchorY = params.y;
                            burnInOffsetX = 0;
                            burnInOffsetY = 0;
                            burnInStep = 0;
                            Prefs.setPosition(OverlayService.this, anchorX, anchorY);
                            lastShapeClass = shapeClassForPrefs();
                            resumeBurnInIfAllowed();
                        } else if (wasMulti) {
                            if (Prefs.SNAP_FREE.equals(Prefs.getSnapSlot(OverlayService.this))) {
                                anchorX = params.x;
                                anchorY = params.y;
                                burnInOffsetX = 0;
                                burnInOffsetY = 0;
                                burnInStep = 0;
                                Prefs.setPosition(OverlayService.this, anchorX, anchorY);
                            } else {
                                applyAutoResnapIfNeeded();
                            }
                            resumeBurnInIfAllowed();
                        } else {
                            resumeBurnInIfAllowed();
                        }
                        return true;
                    }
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
        cancelSnapAnimation();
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

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
