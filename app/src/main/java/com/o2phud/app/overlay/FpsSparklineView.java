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

/**
 * Compact FPS-only timeline: fixed 0-120 fps vertical scale, newest sample on the right,
 * clean polyline with a faint area fill and no axes or labels.
 */
public final class FpsSparklineView extends View {
    private static final float MAX_FPS = 120f;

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

        int valid = 0;
        for (float v : samples) {
            if (!Float.isNaN(v)) valid++;
        }
        if (valid < 2) return;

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
            float clamped = Math.max(0f, Math.min(MAX_FPS, v));
            float x = left + (right - left) * i / (n - 1);
            float y = top + (MAX_FPS - clamped) / MAX_FPS * (bottom - top);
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
