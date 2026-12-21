package com.o2phud.app.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

import androidx.core.graphics.ColorUtils;

/** Tiny FPS-only timeline drawn as an antialiased polyline with a faint area fill. */
public final class FpsSparklineView extends View {
    private static final float MIN_SPAN_FPS = 15f;

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path linePath = new Path();
    private final Path fillPath = new Path();
    private float[] samples = new float[0];
    private int fillColor = 0x38A8C7FA;

    public FpsSparklineView(Context context) {
        super(context);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setColor(0xFFA8C7FA);
        fillPaint.setStyle(Paint.Style.FILL);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setLineColor(int color) {
        linePaint.setColor(color);
        fillColor = ColorUtils.setAlphaComponent(color, Math.round(Color.alpha(color) * 0.22f));
        updateFillShader();
        invalidate();
    }

    public void setStrokeWidth(float width) {
        linePaint.setStrokeWidth(width);
        invalidate();
    }

    public void setData(float[] newSamples) {
        samples = newSamples == null ? new float[0] : newSamples;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateFillShader();
    }

    private void updateFillShader() {
        int h = getHeight();
        if (h <= 0) {
            fillPaint.setShader(null);
            return;
        }
        fillPaint.setShader(new LinearGradient(0f, 0f, 0f, h, fillColor, Color.TRANSPARENT, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        int n = samples.length;
        if (w <= 0f || h <= 0f || n < 2) return;

        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        int valid = 0;
        for (float v : samples) {
            if (Float.isNaN(v)) continue;
            if (v < min) min = v;
            if (v > max) max = v;
            valid++;
        }
        if (valid < 2) return;

        float lo = min;
        float hi = max;
        if (hi - lo < MIN_SPAN_FPS) {
            float mid = (lo + hi) * 0.5f;
            lo = mid - MIN_SPAN_FPS * 0.5f;
            hi = mid + MIN_SPAN_FPS * 0.5f;
            if (lo < 0f) {
                hi += -lo;
                lo = 0f;
            }
        }
        float pad = (hi - lo) * 0.08f;
        lo = Math.max(0f, lo - pad);
        hi = hi + pad;
        if (hi <= lo) hi = lo + 1f;

        float sw = Math.max(1f, linePaint.getStrokeWidth());
        float top = sw;
        float bottom = Math.max(top + 1f, h - sw);
        float left = sw;
        float right = Math.max(left + 1f, w - sw);

        linePath.reset();
        fillPath.reset();
        boolean inRun = false;
        float lastX = 0f;

        for (int i = 0; i < n; i++) {
            float v = samples[i];
            if (Float.isNaN(v)) {
                if (inRun) {
                    fillPath.lineTo(lastX, h);
                    fillPath.close();
                    inRun = false;
                }
                continue;
            }
            float x = left + (right - left) * i / (n - 1);
            float y = top + (hi - v) / (hi - lo) * (bottom - top);
            y = Math.max(top, Math.min(bottom, y));
            if (!inRun) {
                linePath.moveTo(x, y);
                fillPath.moveTo(x, h);
                fillPath.lineTo(x, y);
                inRun = true;
            } else {
                linePath.lineTo(x, y);
                fillPath.lineTo(x, y);
            }
            lastX = x;
        }
        if (inRun) {
            fillPath.lineTo(lastX, h);
            fillPath.close();
        }

        canvas.drawPath(fillPath, fillPaint);
        canvas.drawPath(linePath, linePaint);
    }
}
