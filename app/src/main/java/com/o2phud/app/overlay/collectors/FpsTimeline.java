package com.o2phud.app.overlay.collectors;

import android.os.SystemClock;

import java.util.Arrays;

/**
 * Rolling FPS history for the optional HUD sparkline. At the 10 Hz FPS cadence, 100 slots
 * cover 10 seconds. NaN entries mark missing FPS or paused gaps so the graph breaks cleanly.
 */
public final class FpsTimeline {
    public static final int CAPACITY = 100;
    private static final long GAP_MS = 350L;

    private final float[] ring = new float[CAPACITY];
    private int next;
    private int filled;
    private long lastAppendAt;

    public FpsTimeline() {
        Arrays.fill(ring, Float.NaN);
    }

    public void add(Float fps) {
        long now = SystemClock.elapsedRealtime();
        if (lastAppendAt > 0L && now - lastAppendAt > GAP_MS) {
            push(Float.NaN);
        }
        lastAppendAt = now;
        push(fps == null ? Float.NaN : fps);
    }

    private void push(float value) {
        ring[next] = value;
        next = (next + 1) % CAPACITY;
        if (filled < CAPACITY) filled++;
    }

    public void clear() {
        if (filled == 0) return;
        Arrays.fill(ring, Float.NaN);
        next = 0;
        filled = 0;
        lastAppendAt = 0L;
    }

    public float[] snapshot() {
        float[] out = new float[CAPACITY];
        Arrays.fill(out, Float.NaN);
        if (filled == 0) return out;
        int startOut = CAPACITY - filled;
        int oldest = (next - filled + CAPACITY) % CAPACITY;
        for (int i = 0; i < filled; i++) {
            out[startOut + i] = ring[(oldest + i) % CAPACITY];
        }
        return out;
    }
}
