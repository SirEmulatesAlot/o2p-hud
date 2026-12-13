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
import com.o2phud.app.R;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

public final class OverlayHudView extends LinearLayout {
    private final EnumMap<Metric, TextView> valueViews = new EnumMap<>(Metric.class);
    private final int primary;
    private final int onSurface;
    private final int onSurfaceVariant;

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
        applyBackground(0.94f);
    }

    public static int usedColumns(int cols, int count, String layout) {
        if ("list".equals(layout)) return 1;
        return Math.min(cols, Math.max(1, count));
    }

    public void applyBackground(float opacity) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(18));
        int base = Color.rgb(26, 28, 34);
        int alpha = Math.round(255 * Math.max(0.6f, Math.min(1f, opacity)));
        bg.setColor(ColorUtils.setAlphaComponent(base, alpha));
        bg.setStroke(dp(1), 0x33FFFFFF);
        setBackground(bg);
    }

    public void configure(List<Metric> metrics, int rows, int cols, String layout, float opacity) {
        removeAllViews();
        valueViews.clear();
        applyBackground(opacity);
        if (metrics.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setText("Choose stats");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setTextColor(onSurfaceVariant);
            addView(empty);
            return;
        }

        if ("list".equals(layout)) {
            configureList(metrics);
        } else {
            configureGrid(metrics, rows, cols);
        }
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
                rp.topMargin = dp(10);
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
                        LayoutParams.MATCH_PARENT, dp(1));
                lp.topMargin = dp(7);
                lp.bottomMargin = dp(7);
                addView(divider, lp);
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
        vp.topMargin = dp(2);
        cell.addView(value, vp);
        valueViews.put(metric, value);
        return cell;
    }

    private TextView makeLabel(Metric metric) {
        TextView v = new TextView(getContext());
        v.setText(metric.label);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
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
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        v.setTextColor(metric.primary ? primary : onSurface);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        v.setIncludeFontPadding(false);
        v.setSingleLine(true);
        v.setFontFeatureSettings("tnum");
        return v;
    }

    public void apply(MetricsSnapshot snapshot) {
        for (Metric metric : new ArrayList<>(valueViews.keySet())) {
            TextView v = valueViews.get(metric);
            if (v != null) v.setText(snapshot.get(metric));
        }
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
