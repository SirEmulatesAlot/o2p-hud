package com.o2phud.app.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.View;

import androidx.core.graphics.ColorUtils;

/**
 * 12-segment LED tach for the FPS cell: 10 fps per segment, 0-120 fps.
 * The leading segment fills smoothly with the swept FPS value and each newly
 * completed segment gets a brief bright flash; drops simply drain.
 */
public final class FpsLedTachView extends View {
    public static final int SEGMENTS = 12;
    public static final float FPS_PER_SEGMENT = 10f;
    public static final float MAX_FPS = SEGMENTS * FPS_PER_SEGMENT;
    private static final float TRACK_ALPHA = 0.15f;
    private static final float FLASH_TAU_MS = 220f;
    private static final long FRAME_DELAY_MS = 32L;
    private static final float FLASH_SETTLE = 0.01f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float[] flash = new float[SEGMENTS];
    private int accent = Color.rgb(168, 199, 250);
    private float textOpacity = 1f;
    private float fps;
    private int lastLit;
    private boolean hasValue;
    private boolean animating;
    private long lastFrameNs;

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!animating || !isShown()) {
                animating = false;
                lastFrameNs = 0L;
                return;
            }
            long dtNs = lastFrameNs == 0L ? FRAME_DELAY_MS * 1_000_000L : frameTimeNanos - lastFrameNs;
            if (dtNs <= 0L) dtNs = FRAME_DELAY_MS * 1_000_000L;
            if (dtNs > 120_000_000L) dtNs = 120_000_000L;
            lastFrameNs = frameTimeNanos;
            float dtMs = dtNs / 1_000_000f;
            float decay = (float) Math.exp(-dtMs / FLASH_TAU_MS);
            boolean any = false;
            for (int i = 0; i < SEGMENTS; i++) {
                if (flash[i] > 0f) {
                    flash[i] *= decay;
                    if (flash[i] < FLASH_SETTLE) flash[i] = 0f;
                    else any = true;
                }
            }
            invalidate();
            if (!any) {
                animating = false;
                lastFrameNs = 0L;
                return;
            }
            Choreographer.getInstance().postFrameCallbackDelayed(frameCallback, FRAME_DELAY_MS);
        }
    };

    public FpsLedTachView(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    public void setAccent(int color) {
        accent = color;
        invalidate();
    }

    public void setTextOpacity(float opacity) {
        float clamped = Math.max(0f, Math.min(1f, opacity));
        if (Math.abs(clamped - textOpacity) < 0.001f) return;
        textOpacity = clamped;
        invalidate();
    }

    /** Updates the continuous swept FPS; triggers a flash for each newly completed segment. */
    public void setFps(float value) {
        float clamped = Math.max(0f, Math.min(MAX_FPS, value));
        fps = clamped;
        int lit = litCountFor(clamped);
        if (hasValue && isShown() && lit > lastLit) {
            for (int i = lastLit; i < lit; i++) {
                if (i >= 0 && i < SEGMENTS) flash[i] = 1f;
            }
        }
        hasValue = true;
        lastLit = lit;
        invalidate();
        startLoopIfNeeded();
    }

    /** No FPS available: zero lit segments, no animation. */
    public void setUnavailable() {
        fps = 0f;
        lastLit = 0;
        hasValue = false;
        for (int i = 0; i < SEGMENTS; i++) flash[i] = 0f;
        stopLoop();
        invalidate();
    }

    public static int litCountFor(float fps) {
        float clamped = Math.max(0f, Math.min(MAX_FPS, fps));
        return Math.round(clamped / FPS_PER_SEGMENT);
    }

    /** Continuous fill fraction of a segment, 0..1. */
    public static float fillFor(float fps, int segment) {
        float clamped = Math.max(0f, Math.min(MAX_FPS, fps));
        return Math.max(0f, Math.min(1f, (clamped - segment * FPS_PER_SEGMENT) / FPS_PER_SEGMENT));
    }

    private void startLoopIfNeeded() {
        if (animating || !isShown()) return;
        boolean any = false;
        for (int i = 0; i < SEGMENTS; i++) {
            if (flash[i] > 0f) {
                any = true;
                break;
            }
        }
        if (!any) return;
        animating = true;
        lastFrameNs = 0L;
        Choreographer.getInstance().postFrameCallbackDelayed(frameCallback, FRAME_DELAY_MS);
    }

    private void stopLoop() {
        if (animating) {
            Choreographer.getInstance().removeFrameCallback(frameCallback);
        }
        animating = false;
        lastFrameNs = 0L;
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            stopLoop();
        } else {
            startLoopIfNeeded();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopLoop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float gap = Math.max(1f, w / 33f);
        float segW = (w - gap * (SEGMENTS - 1)) / SEGMENTS;
        if (segW <= 0.5f) return;
        float radius = Math.min(segW / 2f, h / 2f);
        int trackAlpha = Math.round(255f * TRACK_ALPHA * textOpacity);
        int fillAlpha = Math.round(255f * textOpacity);

        for (int i = 0; i < SEGMENTS; i++) {
            float left = i * (segW + gap);
            float fill = fillFor(fps, i);
            paint.setColor(Color.argb(trackAlpha, 255, 255, 255));
            rect.set(left, 0f, left + segW, h);
            canvas.drawRoundRect(rect, radius, radius, paint);

            if (fill <= 0.001f) continue;
            float litWidth = segW * fill;
            float f = Math.max(0f, Math.min(1f, flash[i]));
            int color = ColorUtils.blendARGB(accent, Color.WHITE, 0.62f * f);
            paint.setColor(ColorUtils.setAlphaComponent(color, fillAlpha));
            int save = canvas.save();
            canvas.clipRect(left, 0f, left + litWidth, h);
            rect.set(left, 0f, left + segW, h);
            canvas.drawRoundRect(rect, radius, radius, paint);
            canvas.restoreToCount(save);
        }
    }
}
