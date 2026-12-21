package com.o2phud.app.overlay;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Choreographer;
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
import java.util.Locale;

public final class OverlayHudView extends LinearLayout {
    private static final int BASE_COLOR = Color.rgb(26, 28, 34);
    private static final int DIVIDER_ALPHA = 0x14;
    private static final int STROKE_ALPHA = 0x33;
    private static final float FPS_TAU_MS = 90f;
    private static final long FPS_FRAME_DELAY_MS = 32L;
    private static final float FPS_SNAP_EPSILON = 0.05f;

    private final EnumMap<Metric, TextView> valueViews = new EnumMap<>(Metric.class);
    private final EnumMap<Metric, TextView> labelViews = new EnumMap<>(Metric.class);
    private final List<TextView> extraTextViews = new ArrayList<>();
    private final List<View> dividers = new ArrayList<>();
    private final int primary;
    private final int onSurface;
    private final int onSurfaceVariant;
    private FpsSparklineView sparkline;
    private TextView fpsValueView;
    private boolean inlineFpsGraph;
    private int graphWidthPx;
    private int graphHeightPx;
    private boolean fpsTargetValid;
    private float fpsTarget;
    private float fpsDisplayed;
    private boolean fpsAnimating;
    private long fpsLastFrameNs;
    private String lastFpsText;
    private float containerOpacity = Prefs.DEFAULT_CONTAINER_OPACITY;
    private float textOpacity = Prefs.DEFAULT_TEXT_OPACITY;
    private float hudScale = 1f;

    private final Choreographer.FrameCallback fpsFrameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!fpsAnimating || !fpsTargetValid || fpsValueView == null || !isShown()) {
                fpsAnimating = false;
                fpsLastFrameNs = 0L;
                return;
            }
            long dtNs = fpsLastFrameNs == 0L ? 33_000_000L : frameTimeNanos - fpsLastFrameNs;
            if (dtNs <= 0L) dtNs = 33_000_000L;
            if (dtNs > 120_000_000L) dtNs = 120_000_000L;
            fpsLastFrameNs = frameTimeNanos;
            float dtMs = dtNs / 1_000_000f;
            float alpha = 1f - (float) Math.exp(-dtMs / FPS_TAU_MS);
            fpsDisplayed += (fpsTarget - fpsDisplayed) * alpha;
            if (Math.abs(fpsTarget - fpsDisplayed) < FPS_SNAP_EPSILON) {
                fpsDisplayed = fpsTarget;
                setFpsDisplayedText(true);
                fpsAnimating = false;
                fpsLastFrameNs = 0L;
                return;
            }
            setFpsDisplayedText(false);
            Choreographer.getInstance().postFrameCallbackDelayed(fpsFrameCallback, FPS_FRAME_DELAY_MS);
        }
    };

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
        stopFpsAnimation();
        removeAllViews();
        valueViews.clear();
        labelViews.clear();
        extraTextViews.clear();
        dividers.clear();
        sparkline = null;
        fpsValueView = null;
        fpsTargetValid = false;
        fpsTarget = 0f;
        fpsDisplayed = 0f;
        fpsLastFrameNs = 0L;
        lastFpsText = null;
        this.containerOpacity = Prefs.clampContainerOpacity(containerOpacity);
        this.textOpacity = Prefs.clampTextOpacity(textOpacity);
        hudScale = Math.max(0.5f, Math.min(1.1f, scale));
        inlineFpsGraph = showFpsGraph && metrics.contains(Metric.FPS);
        graphWidthPx = Math.max(dp(26f), dp(40f * hudScale));
        graphHeightPx = Math.max(dp(14f), dp(22f * hudScale));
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
            registerCellViews(metric, label, value);
            if (metric == Metric.FPS && inlineFpsGraph) {
                LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(graphWidthPx, graphHeightPx);
                gp.setMarginEnd(dp(6f * hudScale));
                addInlineSparkline(row, gp);
            }
            row.addView(value);
            return row;
        }

        LinearLayout cell = new LinearLayout(getContext());
        cell.setOrientation(VERTICAL);
        cell.setGravity(Gravity.START);
        TextView label = makeLabel(metric);
        TextView value = makeValue(metric);
        cell.addView(label);
        registerCellViews(metric, label, value);

        LinearLayout valueRow = new LinearLayout(getContext());
        valueRow.setOrientation(HORIZONTAL);
        valueRow.setGravity(Gravity.CENTER_VERTICAL);
        valueRow.addView(value);
        if (metric == Metric.FPS && inlineFpsGraph) {
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(graphWidthPx, graphHeightPx);
            gp.leftMargin = dp(5f * hudScale);
            addInlineSparkline(valueRow, gp);
        }
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        vp.topMargin = dp(2f * hudScale);
        cell.addView(valueRow, vp);
        return cell;
    }

    private void registerCellViews(Metric metric, TextView label, TextView value) {
        labelViews.put(metric, label);
        valueViews.put(metric, value);
        if (metric == Metric.FPS) fpsValueView = value;
    }

    private void addInlineSparkline(LinearLayout parent, LinearLayout.LayoutParams lp) {
        FpsSparklineView graph = new FpsSparklineView(getContext());
        graph.setStrokeWidth(Math.max(1f, dp(1.25f * hudScale)));
        parent.addView(graph, lp);
        sparkline = graph;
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
            if (metric == Metric.FPS) continue;
            TextView v = valueViews.get(metric);
            if (v != null) v.setText(snapshot.get(metric));
        }
        if (sparkline != null) {
            sparkline.setData(snapshot.getFpsTimeline());
        }
        updateFpsTarget(snapshot.get(Metric.FPS));
    }

    private void updateFpsTarget(String text) {
        if (fpsValueView == null) return;
        if (text == null || "--".equals(text)) {
            showFpsUnavailable();
            return;
        }
        float target;
        try {
            target = Float.parseFloat(text);
        } catch (Throwable ignored) {
            showFpsUnavailable();
            return;
        }
        if (Float.isNaN(target)) {
            showFpsUnavailable();
            return;
        }
        if (!fpsTargetValid) {
            fpsTargetValid = true;
            fpsTarget = target;
            fpsDisplayed = target;
            setFpsDisplayedText(true);
            return;
        }
        fpsTarget = target;
        if (Math.abs(fpsTarget - fpsDisplayed) < FPS_SNAP_EPSILON) {
            fpsDisplayed = fpsTarget;
            setFpsDisplayedText(true);
            stopFpsAnimation();
        } else if (!fpsAnimating) {
            startFpsAnimation();
        }
    }

    private void showFpsUnavailable() {
        stopFpsAnimation();
        fpsTargetValid = false;
        fpsTarget = 0f;
        fpsDisplayed = 0f;
        lastFpsText = "--";
        fpsValueView.setText("--");
    }

    private void setFpsDisplayedText(boolean force) {
        if (fpsValueView == null) return;
        String text = String.format(Locale.US, "%.1f", fpsDisplayed);
        if (force || !text.equals(lastFpsText)) {
            lastFpsText = text;
            fpsValueView.setText(text);
        }
    }

    private void startFpsAnimation() {
        if (fpsAnimating || !fpsTargetValid || fpsValueView == null || !isShown()) return;
        fpsAnimating = true;
        fpsLastFrameNs = 0L;
        Choreographer.getInstance().postFrameCallback(fpsFrameCallback);
    }

    private void stopFpsAnimation() {
        if (fpsAnimating) {
            Choreographer.getInstance().removeFrameCallback(fpsFrameCallback);
            fpsAnimating = false;
        }
        fpsLastFrameNs = 0L;
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            stopFpsAnimation();
        } else if (fpsTargetValid && fpsValueView != null && !fpsAnimating
                && Math.abs(fpsTarget - fpsDisplayed) >= FPS_SNAP_EPSILON) {
            startFpsAnimation();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopFpsAnimation();
        super.onDetachedFromWindow();
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
