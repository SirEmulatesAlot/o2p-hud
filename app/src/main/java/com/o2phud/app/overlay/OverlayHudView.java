package com.o2phud.app.overlay;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Paint;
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
    private TextView fpsValueView;
    private FpsLedTachView fpsTachView;
    private boolean fpsTargetValid;
    private float fpsTarget;
    private float fpsDisplayed;
    private boolean fpsAnimating;
    private long fpsLastFrameNs;
    private String lastFpsText;
    private int gapHPx;
    private int gapVPx;
    private int fpsValueWidthPx;
    private int tachHeightPx;
    private int tachTopMarginPx;
    private int[] gridColWidthsPx = new int[0];
    private int gridDesiredWidthPx;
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
        if (fpsTachView != null) fpsTachView.setTextOpacity(textOpacity);
        int dividerColor = (Math.round(DIVIDER_ALPHA * containerOpacity) << 24) | 0x00FFFFFF;
        for (View divider : dividers) divider.setBackgroundColor(dividerColor);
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
                          float gapHdp, float gapVdp, int maxWidthPx) {
        stopFpsAnimation();
        if (fpsTachView != null) fpsTachView.setUnavailable();
        removeAllViews();
        valueViews.clear();
        labelViews.clear();
        extraTextViews.clear();
        dividers.clear();
        fpsValueView = null;
        fpsTachView = null;
        fpsTargetValid = false;
        fpsTarget = 0f;
        fpsDisplayed = 0f;
        fpsLastFrameNs = 0L;
        lastFpsText = null;
        gridColWidthsPx = new int[0];
        gridDesiredWidthPx = 0;
        this.containerOpacity = Prefs.clampContainerOpacity(containerOpacity);
        this.textOpacity = Prefs.clampTextOpacity(textOpacity);
        hudScale = Math.max(0.5f, Math.min(1.1f, scale));
        gapHPx = dp(Math.max(0f, gapHdp) * hudScale);
        gapVPx = dp(Math.max(0f, gapVdp) * hudScale);
        fpsValueWidthPx = measureThreeDigits();
        tachHeightPx = Math.max(2, dp(3.4f * hudScale));
        tachTopMarginPx = Math.max(1, dp(2.6f * hudScale));
        int padH = dp(14f * hudScale);
        int padV = dp(12f * hudScale);
        setPadding(padH, padV, padH, padV);
        setElevation(dp(8f * hudScale));
        applyBackground(this.containerOpacity, hudScale);
        if (metrics.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setText("Choose stats");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * hudScale);
            empty.setTextColor(onSurfaceVariant);
            extraTextViews.add(empty);
            addView(empty);
            gridDesiredWidthPx = 2 * padH + measureText("Choose stats", 12f * hudScale, "sans-serif", 0f)
                    + dp(4f * hudScale);
            applyTextColors();
            return;
        }

        if ("list".equals(layout)) {
            configureList(metrics);
        } else {
            configureGrid(metrics, cols, padH, maxWidthPx);
        }
        applyTextColors();
    }

    /** Desired window width for the configured Grid layout (content-driven, includes item spacing). */
    public int getDesiredWidthPx() {
        return gridDesiredWidthPx;
    }

    private int measureThreeDigits() {
        return measureText("000", 18f * hudScale, "sans-serif-medium", 0f) + Math.max(1, dp(1f));
    }

    private int measureText(String text, float sp, String family, float letterSpacing) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(Typeface.create(family, Typeface.NORMAL));
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
                sp, getResources().getDisplayMetrics()));
        if (letterSpacing != 0f) paint.setLetterSpacing(letterSpacing);
        return (int) Math.ceil(paint.measureText(text));
    }

    /** Widest realistic value for each metric so columns stay stable while numbers tick. */
    private static String valueSample(Metric metric) {
        switch (metric) {
            case FPS: return "000";
            case FRAMETIME: return "99.9 ms";
            case LOW: return "120";
            case CPU:
            case GPU: return "100%";
            case CPUFREQ: return "3.50 GHz";
            case GPUFREQ: return "1200 MHz";
            case POWER: return "99.9 W";
            case BATTERY: return "100%";
            case TIME: return "~12h 34m";
            default: return "000";
        }
    }

    private int naturalCellWidthPx(Metric metric) {
        int labelW = measureText(metric.label, 10f * hudScale, "sans-serif", 0.02f);
        int valueW = measureText(valueSample(metric), 18f * hudScale, "sans-serif-medium", 0f);
        if (metric == Metric.FPS) valueW = Math.max(valueW, fpsValueWidthPx);
        return Math.max(labelW, valueW) + Math.max(1, dp(1.5f * hudScale));
    }

    private void configureGrid(List<Metric> metrics, int cols, int padH, int maxWidthPx) {
        int usedCols = usedColumns(cols, metrics.size(), "grid");
        int rowCount = (int) Math.ceil(metrics.size() / (double) usedCols);

        // Each column is sized to its own widest item, so 0 dp spacing packs items tightly
        // and higher spacing values are true, visible gaps (not swallowed by stretched columns).
        int[] colWidths = new int[usedCols];
        for (int i = 0; i < metrics.size(); i++) {
            int c = i % usedCols;
            colWidths[c] = Math.max(colWidths[c], naturalCellWidthPx(metrics.get(i)));
        }
        int sumCols = 0;
        for (int cw : colWidths) sumCols += cw;

        int gap = gapHPx;
        int cap = Math.max(dp(90), maxWidthPx);
        int availForGaps = cap - 2 * padH - sumCols;
        if (availForGaps < 0) {
            // Extremely narrow screen: shrink columns proportionally so nothing is clipped.
            float factor = Math.max(0.2f, (float) (cap - 2 * padH) / (float) sumCols);
            sumCols = 0;
            for (int c = 0; c < usedCols; c++) {
                colWidths[c] = Math.max(1, Math.round(colWidths[c] * factor));
                sumCols += colWidths[c];
            }
            availForGaps = Math.max(0, cap - 2 * padH - sumCols);
        }
        if (usedCols > 1 && gap * (usedCols - 1) > availForGaps) {
            gap = Math.max(0, availForGaps / (usedCols - 1));
        } else if (usedCols <= 1) {
            gap = 0;
        }
        gridColWidthsPx = colWidths;
        gridDesiredWidthPx = 2 * padH + sumCols + gap * Math.max(0, usedCols - 1);

        for (int r = 0; r < rowCount; r++) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            row.setBaselineAligned(false);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            if (r > 0) rp.topMargin = gapVPx;
            row.setLayoutParams(rp);
            for (int c = 0; c < usedCols; c++) {
                int idx = r * usedCols + c;
                if (idx >= metrics.size()) break;
                if (c > 0 && gap > 0) {
                    Space space = new Space(getContext());
                    row.addView(space, new LinearLayout.LayoutParams(gap, 1));
                }
                row.addView(makeCell(metrics.get(idx), false),
                        new LinearLayout.LayoutParams(colWidths[c], LayoutParams.WRAP_CONTENT));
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
                lp.topMargin = Math.round(gapVPx / 2f);
                lp.bottomMargin = Math.round(gapVPx / 2f);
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
            if (metric == Metric.FPS) {
                LinearLayout stack = new LinearLayout(getContext());
                stack.setOrientation(VERTICAL);
                stack.setGravity(Gravity.END);
                stack.addView(value, new LinearLayout.LayoutParams(
                        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
                FpsLedTachView tach = makeFpsTach();
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(fpsValueWidthPx, tachHeightPx);
                tp.topMargin = tachTopMarginPx;
                stack.addView(tach, tp);
                row.addView(stack);
            } else {
                row.addView(value);
            }
            registerCellViews(metric, label, value, true);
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
        if (metric == Metric.FPS) {
            FpsLedTachView tach = makeFpsTach();
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(fpsValueWidthPx, tachHeightPx);
            tp.topMargin = tachTopMarginPx;
            cell.addView(tach, tp);
        }
        registerCellViews(metric, label, value, false);
        return cell;
    }

    private FpsLedTachView makeFpsTach() {
        FpsLedTachView tach = new FpsLedTachView(getContext());
        tach.setAccent(primary);
        tach.setTextOpacity(textOpacity);
        fpsTachView = tach;
        return tach;
    }

    private void registerCellViews(Metric metric, TextView label, TextView value, boolean list) {
        labelViews.put(metric, label);
        valueViews.put(metric, value);
        if (metric == Metric.FPS) {
            fpsValueView = value;
            value.setMinWidth(fpsValueWidthPx);
            value.setGravity(list ? Gravity.END : Gravity.START);
        }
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
        target = Math.max(0f, Math.min(FpsLedTachView.MAX_FPS, target));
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
        if (fpsTachView != null) fpsTachView.setUnavailable();
    }

    private void setFpsDisplayedText(boolean force) {
        if (fpsValueView == null) return;
        float clamped = Math.max(0f, Math.min(FpsLedTachView.MAX_FPS, fpsDisplayed));
        String text = String.format(Locale.US, "%03d", Math.round(clamped));
        if (force || !text.equals(lastFpsText)) {
            lastFpsText = text;
            fpsValueView.setText(text);
        }
        if (fpsTachView != null) fpsTachView.setFps(clamped);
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
