package com.o2phud.app.overlay;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import com.o2phud.app.Metric;
import com.o2phud.app.Prefs;
import com.o2phud.app.R;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

public final class OverlayHudView extends LinearLayout {
    private static final int BASE_COLOR = Color.rgb(26, 28, 34);
    private static final int DIVIDER_ALPHA = 0x14;
    private static final int STROKE_ALPHA = 0x33;

    private final EnumMap<Metric, TextView> valueViews = new EnumMap<>(Metric.class);
    private final EnumMap<Metric, TextView> labelViews = new EnumMap<>(Metric.class);
    private final List<TextView> extraTextViews = new ArrayList<>();
    private final List<View> dividers = new ArrayList<>();
    private final int primary;
    private final int onSurface;
    private final int onSurfaceVariant;
    private FpsSparklineView sparkline;
    private float containerOpacity = Prefs.DEFAULT_CONTAINER_OPACITY;
    private float textOpacity = Prefs.DEFAULT_TEXT_OPACITY;
    private float hudScale = 1f;

    public OverlayHudView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(dp(14), dp(12), dp(14), dp(12));
        setElevation(dp(8));
        setClickable(true);
        setFocusable(false);
        primary = context.getColor(R.color.overlay_primary);
        onSurface = context.getColor(R.color.overlay_on_surface);
        onSurfaceVariant = context.getColor(R.color.overlay_on_surface_variant);
        applyBackground(containerOpacity, hudScale);
    }

    public static int usedColumns(int cols, int count, String layout) {
        if ("list".equals(layout)) return 1;
        return Math.min(cols, Math.max(1, count));
    }

    private int alphaColor(int color, float opacity) {
        int baseAlpha = Color.alpha(color);
        int alpha = Math.round(baseAlpha * Math.max(0f, Math.min(1f, opacity)));
        return ColorUtils.setAlphaComponent(color, alpha);
    }

    public void applyBackground(float opacity, float scale) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(18f * scale));
        float clamped = Math.max(0f, Math.min(1f, opacity));
        bg.setColor(ColorUtils.setAlphaComponent(BASE_COLOR, Math.round(255 * clamped)));
        int strokeAlpha = Math.round(STROKE_ALPHA * clamped);
        bg.setStroke(Math.max(1, dp(scale)), (strokeAlpha << 24) | 0x00FFFFFF);
        setBackground(bg);
    }

    private void applyTextColors() {
        int labelColor = alphaColor(onSurfaceVariant, textOpacity);
        for (TextView v : labelViews.values()) v.setTextColor(labelColor);
        for (TextView v : extraTextViews) v.setTextColor(labelColor);
        for (Metric metric : valueViews.keySet()) {
            TextView v = valueViews.get(metric);
            if (v != null) v.setTextColor(alphaColor(metric.primary ? primary : onSurface, textOpacity));
        }
        int dividerColor = (Math.round(DIVIDER_ALPHA * containerOpacity) << 24) | 0x00FFFFFF;
        for (View divider : dividers) divider.setBackgroundColor(dividerColor);
        if (sparkline != null) {
            sparkline.setLineColor(alphaColor(primary, textOpacity));
        }
    }

    /** Lightweight update used while opacity sliders are dragged; does not rebuild child views. */
    public void applyAppearance(float containerOpacity, float textOpacity) {
        this.containerOpacity = Prefs.clampContainerOpacity(containerOpacity);
        this.textOpacity = Prefs.clampTextOpacity(textOpacity);
        applyBackground(this.containerOpacity, hudScale);
        applyTextColors();
    }

    public void configure(List<Metric> metrics, int rows, int cols, String layout,
                          float containerOpacity, float textOpacity, float scale,
                          boolean showFpsGraph) {
        removeAllViews();
        valueViews.clear();
        labelViews.clear();
        extraTextViews.clear();
        dividers.clear();
        sparkline = null;
        this.containerOpacity = Prefs.clampContainerOpacity(containerOpacity);
        this.textOpacity = Prefs.clampTextOpacity(textOpacity);
        hudScale = Math.max(0.5f, Math.min(1.1f, scale));
        setPadding(dp(14f * hudScale), dp(12f * hudScale), dp(14f * hudScale), dp(12f * hudScale));
        setElevation(dp(8f * hudScale));
        applyBackground(this.containerOpacity, hudScale);
        if (metrics.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setText("Choose stats");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * hudScale);
            empty.setTextColor(onSurfaceVariant);
            extraTextViews.add(empty);
            addView(empty);
            applyTextColors();
            return;
        }

        if ("list".equals(layout)) {
            configureList(metrics);
        } else {
            configureGrid(metrics, rows, cols);
        }
        if (showFpsGraph && metrics.contains(Metric.FPS)) {
            FpsSparklineView graph = new FpsSparklineView(getContext());
            graph.setStrokeWidth(Math.max(1f, dp(1.5f * hudScale)));
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, Math.max(dp(8f), dp(16f * hudScale)));
            gp.topMargin = dp(8f * hudScale);
            addView(graph, gp);
            sparkline = graph;
        }
        applyTextColors();
    }

    private void configureGrid(List<Metric> metrics, int rows, int cols) {
        int usedCols = usedColumns(cols, metrics.size(), "grid");
        int rowCount = (int) Math.ceil(metrics.size() / (double) usedCols);
        for (int r = 0; r < rowCount; r++) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            row.setBaselineAligned(false);
            if (r > 0) {
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                rp.topMargin = dp(10f * hudScale);
                row.setLayoutParams(rp);
            }
            for (int c = 0; c < usedCols; c++) {
                int idx = r * usedCols + c;
                if (idx >= metrics.size()) {
                    Space space = new Space(getContext());
                    LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 1f);
                    space.setLayoutParams(sp);
                    row.addView(space);
                } else {
                    row.addView(makeCell(metrics.get(idx), false),
                            new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
                }
            }
            addView(row);
        }
    }

    private void configureList(List<Metric> metrics) {
        for (int i = 0; i < metrics.size(); i++) {
            View cell = makeCell(metrics.get(i), true);
            addView(cell);
            if (i < metrics.size() - 1) {
                View divider = new View(getContext());
                divider.setBackgroundColor(0x14FFFFFF);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT, Math.max(1, dp(hudScale)));
                lp.topMargin = dp(7f * hudScale);
                lp.bottomMargin = dp(7f * hudScale);
                addView(divider, lp);
                dividers.add(divider);
            }
        }
    }

    private View makeCell(Metric metric, boolean list) {
        if (list) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = makeLabel(metric);
            TextView value = makeValue(metric);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            row.addView(label, lp);
            row.addView(value);
            labelViews.put(metric, label);
            valueViews.put(metric, value);
            return row;
        }

        LinearLayout cell = new LinearLayout(getContext());
        cell.setOrientation(VERTICAL);
        cell.setGravity(Gravity.START);
        TextView label = makeLabel(metric);
        TextView value = makeValue(metric);
        cell.addView(label);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        vp.topMargin = dp(2f * hudScale);
        cell.addView(value, vp);
        labelViews.put(metric, label);
        valueViews.put(metric, value);
        return cell;
    }

    private TextView makeLabel(Metric metric) {
        TextView v = new TextView(getContext());
        v.setText(metric.label);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f * hudScale);
        v.setTextColor(onSurfaceVariant);
        v.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        v.setIncludeFontPadding(false);
        v.setSingleLine(true);
        v.setLetterSpacing(0.02f);
        return v;
    }

    private TextView makeValue(Metric metric) {
        TextView v = new TextView(getContext());
        v.setText("--");
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f * hudScale);
        v.setTextColor(metric.primary ? primary : onSurface);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        v.setIncludeFontPadding(false);
        v.setSingleLine(true);
        v.setFontFeatureSettings("tnum");
        return v;
    }

    public void apply(MetricsSnapshot snapshot) {
        if (snapshot == null) return;
        for (Metric metric : new ArrayList<>(valueViews.keySet())) {
            TextView v = valueViews.get(metric);
            if (v != null) v.setText(snapshot.get(metric));
        }
        if (sparkline != null) {
            sparkline.setData(snapshot.getFpsTimeline());
        }
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
