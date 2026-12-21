package com.o2phud.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class Prefs {
    private static final String FILE = "o2p_hud";
    private static final String KEY_ORDER = "order";
    private static final String KEY_SELECTED = "selected";
    private static final String KEY_ROWS = "rows";
    private static final String KEY_COLS = "cols";
    private static final String KEY_LAYOUT = "layout";
    private static final String KEY_OPACITY = "opacity";
    private static final String KEY_TEXT_OPACITY = "text_opacity";
    private static final String KEY_PANEL_OPACITY = "panel_opacity";
    private static final String KEY_PANEL_TEXT_OPACITY = "panel_text_opacity";
    private static final String KEY_APPEARANCE_MODE = "appearance_mode";
    private static final String KEY_RUNNING = "running";
    private static final String KEY_START_BOOT = "start_boot";
    private static final String KEY_BURN_IN = "burn_in_protection";
    private static final String KEY_GAP_H = "hud_gap_h";
    private static final String KEY_GAP_V = "hud_gap_v";
    private static final String KEY_SNAP_SLOT = "snap_slot";
    private static final String KEY_LAST_VERTICAL_SIDE = "last_vertical_side";
    private static final String KEY_X = "x";
    private static final String KEY_Y = "y";
    private static final String KEY_SCALE = "hud_scale";

    public static final float MIN_SCALE = 0.60f;
    public static final float MAX_SCALE = 1.00f;
    public static final float MIN_CONTAINER_OPACITY = 0.00f;
    public static final float MIN_TEXT_OPACITY = 0.10f;
    public static final float MAX_OPACITY = 1.00f;
    public static final float DEFAULT_CONTAINER_OPACITY = 0.94f;
    public static final float DEFAULT_TEXT_OPACITY = 1.00f;
    public static final String MODE_BASIC = "basic";
    public static final String MODE_ADVANCED = "advanced";
    public static final float MAX_GAP_DP = 32f;
    public static final float DEFAULT_GAP_H_DP = 0f;
    public static final float DEFAULT_GAP_V_DP = 10f;
    public static final String SNAP_FREE = "free";
    public static final String SNAP_TOP_CENTER = "top_center";
    public static final String SNAP_BOTTOM_CENTER = "bottom_center";
    public static final String SNAP_TOP_LEFT = "top_left";
    public static final String SNAP_TOP_RIGHT = "top_right";
    public static final String SNAP_BOTTOM_LEFT = "bottom_left";
    public static final String SNAP_BOTTOM_RIGHT = "bottom_right";
    public static final String SNAP_LEFT_MIDDLE = "left_middle";
    public static final String SNAP_RIGHT_MIDDLE = "right_middle";
    public static final String SNAP_CENTER = "center";

    private Prefs() {}

    public static SharedPreferences sp(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static List<Metric> getOrder(Context context) {
        String raw = sp(context).getString(KEY_ORDER, null);
        List<Metric> out = new ArrayList<>();
        Set<Metric> seen = new LinkedHashSet<>();
        if (raw != null) {
            for (String part : raw.split(",")) {
                Metric m = Metric.fromId(part.trim());
                if (m != null && seen.add(m)) out.add(m);
            }
        }
        for (Metric m : Metric.defaultOrder()) {
            if (seen.add(m)) out.add(m);
        }
        return out;
    }

    public static void setOrder(Context context, List<Metric> order) {
        StringBuilder b = new StringBuilder();
        for (Metric m : order) {
            if (b.length() > 0) b.append(',');
            b.append(m.id);
        }
        sp(context).edit().putString(KEY_ORDER, b.toString()).apply();
    }

    public static Set<Metric> getSelected(Context context) {
        SharedPreferences p = sp(context);
        Set<Metric> out = new LinkedHashSet<>();
        if (!p.contains(KEY_SELECTED)) {
            out.addAll(Metric.defaultSelected());
            return out;
        }
        String raw = p.getString(KEY_SELECTED, "");
        if (raw != null) {
            for (String part : raw.split(",")) {
                Metric m = Metric.fromId(part.trim());
                if (m != null) out.add(m);
            }
        }
        return out;
    }

    public static void setSelected(Context context, Set<Metric> selected) {
        StringBuilder b = new StringBuilder();
        for (Metric m : getOrder(context)) {
            if (selected.contains(m)) {
                if (b.length() > 0) b.append(',');
                b.append(m.id);
            }
        }
        sp(context).edit().putString(KEY_SELECTED, b.toString()).apply();
    }

    public static List<Metric> selectedInOrder(Context context) {
        Set<Metric> selected = getSelected(context);
        List<Metric> out = new ArrayList<>();
        for (Metric m : getOrder(context)) {
            if (selected.contains(m)) out.add(m);
        }
        return out;
    }

    public static int getRows(Context context) {
        return Math.max(1, Math.min(5, sp(context).getInt(KEY_ROWS, 2)));
    }

    public static int getCols(Context context) {
        return Math.max(1, Math.min(6, sp(context).getInt(KEY_COLS, 3)));
    }

    public static void setGrid(Context context, int rows, int cols) {
        sp(context).edit()
                .putInt(KEY_ROWS, Math.max(1, Math.min(5, rows)))
                .putInt(KEY_COLS, Math.max(1, Math.min(6, cols)))
                .apply();
    }

    public static int capacity(Context context) {
        return getRows(context) * getCols(context);
    }

    /** Drops selected metrics beyond the slot capacity, keeping order. Returns how many were removed. */
    public static int trimToCapacity(Context context) {
        int cap = capacity(context);
        List<Metric> selected = selectedInOrder(context);
        if (selected.size() <= cap) return 0;
        int removed = selected.size() - cap;
        Set<Metric> keep = new LinkedHashSet<>();
        for (int i = 0; i < cap; i++) keep.add(selected.get(i));
        setSelected(context, keep);
        return removed;
    }

    public static String getLayout(Context context) {
        String v = sp(context).getString(KEY_LAYOUT, "grid");
        return "list".equals(v) ? "list" : "grid";
    }

    public static void setLayout(Context context, String layout) {
        sp(context).edit().putString(KEY_LAYOUT, "list".equals(layout) ? "list" : "grid").apply();
    }

    public static float clampContainerOpacity(float value) {
        return Math.max(MIN_CONTAINER_OPACITY, Math.min(MAX_OPACITY, value));
    }

    public static float clampTextOpacity(float value) {
        return Math.max(MIN_TEXT_OPACITY, Math.min(MAX_OPACITY, value));
    }

    public static float getOpacity(Context context) {
        return clampContainerOpacity(sp(context).getFloat(KEY_OPACITY, DEFAULT_CONTAINER_OPACITY));
    }

    public static void setOpacity(Context context, float value) {
        sp(context).edit().putFloat(KEY_OPACITY, clampContainerOpacity(value)).apply();
    }

    public static float getTextOpacity(Context context) {
        return clampTextOpacity(sp(context).getFloat(KEY_TEXT_OPACITY, DEFAULT_TEXT_OPACITY));
    }

    public static void setTextOpacity(Context context, float value) {
        sp(context).edit().putFloat(KEY_TEXT_OPACITY, clampTextOpacity(value)).apply();
    }

    public static float getPanelOpacity(Context context) {
        return clampContainerOpacity(sp(context).getFloat(KEY_PANEL_OPACITY, DEFAULT_CONTAINER_OPACITY));
    }

    public static void setPanelOpacity(Context context, float value) {
        sp(context).edit().putFloat(KEY_PANEL_OPACITY, clampContainerOpacity(value)).apply();
    }

    public static float getPanelTextOpacity(Context context) {
        return clampTextOpacity(sp(context).getFloat(KEY_PANEL_TEXT_OPACITY, DEFAULT_TEXT_OPACITY));
    }

    public static void setPanelTextOpacity(Context context, float value) {
        sp(context).edit().putFloat(KEY_PANEL_TEXT_OPACITY, clampTextOpacity(value)).apply();
    }

    public static boolean isAdvancedMode(Context context) {
        return MODE_ADVANCED.equals(sp(context).getString(KEY_APPEARANCE_MODE, MODE_BASIC));
    }

    public static void setAdvancedMode(Context context, boolean advanced) {
        sp(context).edit().putString(KEY_APPEARANCE_MODE, advanced ? MODE_ADVANCED : MODE_BASIC).apply();
    }

    public static boolean isRunning(Context context) {
        return sp(context).getBoolean(KEY_RUNNING, false);
    }

    public static void setRunning(Context context, boolean running) {
        sp(context).edit().putBoolean(KEY_RUNNING, running).apply();
    }

    public static boolean startOnBoot(Context context) {
        return sp(context).getBoolean(KEY_START_BOOT, false);
    }

    public static void setStartOnBoot(Context context, boolean value) {
        sp(context).edit().putBoolean(KEY_START_BOOT, value).apply();
    }

    public static boolean isBurnInProtection(Context context) {
        return sp(context).getBoolean(KEY_BURN_IN, true);
    }

    public static void setBurnInProtection(Context context, boolean value) {
        sp(context).edit().putBoolean(KEY_BURN_IN, value).apply();
    }

    public static float clampGap(float value) {
        return Math.max(0f, Math.min(MAX_GAP_DP, value));
    }

    public static float getGapH(Context context) {
        return clampGap(sp(context).getFloat(KEY_GAP_H, DEFAULT_GAP_H_DP));
    }

    public static void setGapH(Context context, float value) {
        sp(context).edit().putFloat(KEY_GAP_H, clampGap(value)).apply();
    }

    public static float getGapV(Context context) {
        return clampGap(sp(context).getFloat(KEY_GAP_V, DEFAULT_GAP_V_DP));
    }

    public static void setGapV(Context context, float value) {
        sp(context).edit().putFloat(KEY_GAP_V, clampGap(value)).apply();
    }

    public static String getSnapSlot(Context context) {
        return sp(context).getString(KEY_SNAP_SLOT, SNAP_FREE);
    }

    public static void setSnapSlot(Context context, String slot) {
        sp(context).edit().putString(KEY_SNAP_SLOT, slot == null ? SNAP_FREE : slot).apply();
    }

    public static String getLastVerticalSide(Context context) {
        return sp(context).getString(KEY_LAST_VERTICAL_SIDE, "");
    }

    public static void setLastVerticalSide(Context context, String side) {
        sp(context).edit().putString(KEY_LAST_VERTICAL_SIDE, side == null ? "" : side).apply();
    }

    public static int getX(Context context) {
        return sp(context).getInt(KEY_X, -1);
    }

    public static int getY(Context context) {
        return sp(context).getInt(KEY_Y, -1);
    }

    public static void setPosition(Context context, int x, int y) {
        sp(context).edit().putInt(KEY_X, x).putInt(KEY_Y, y).apply();
    }

    public static float clampScale(float scale) {
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale));
    }

    public static float getScale(Context context) {
        return clampScale(sp(context).getFloat(KEY_SCALE, 1.0f));
    }

    public static void setScale(Context context, float scale) {
        sp(context).edit().putFloat(KEY_SCALE, clampScale(scale)).apply();
    }
}
