package com.o2phud.app.overlay.collectors;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FpsTracker {
    private static final long WINDOW_NS = 30_000_000_000L;
    private static final long FPS_WINDOW_NS = 500_000_000L;
    private static final long FPS_FALLBACK_WINDOW_NS = 1_000_000_000L;
    private final ArrayDeque<Long> presents = new ArrayDeque<>();

    public void add(List<Long> values) {
        if (values == null || values.isEmpty()) return;
        long last = presents.isEmpty() ? Long.MIN_VALUE : presents.peekLast();
        List<Long> fresh = new ArrayList<>();
        for (long v : values) {
            if (v > last) fresh.add(v);
        }
        Collections.sort(fresh);
        for (long v : fresh) {
            if (presents.isEmpty() || v > presents.peekLast()) presents.addLast(v);
        }
        Long newest = presents.peekLast();
        if (newest == null) return;
        while (!presents.isEmpty() && newest - presents.peekFirst() > WINDOW_NS) {
            presents.removeFirst();
        }
    }

    public Long newest() {
        return presents.peekLast();
    }

    public void clear() {
        presents.clear();
    }

    public Float fps() {
        Long newest = presents.peekLast();
        if (newest == null) return null;
        Float fast = fpsInWindow(newest, FPS_WINDOW_NS);
        if (fast != null) return fast;
        return fpsInWindow(newest, FPS_FALLBACK_WINDOW_NS);
    }

    private Float fpsInWindow(long newest, long windowNs) {
        long count = 0;
        long first = 0;
        long last = 0;
        for (long p : presents) {
            if (newest - p <= windowNs) {
                if (count == 0) first = p;
                last = p;
                count++;
            }
        }
        if (count < 2 || last <= first) return null;
        return (count - 1) * 1_000_000_000f / (last - first);
    }

    public Float frameTimeMs() {
        Float fps = fps();
        return fps == null || fps <= 0 ? null : 1000f / fps;
    }

    public Float onePercentLow() {
        if (presents.size() < 31) return null;
        List<Long> gaps = new ArrayList<>();
        Long prev = null;
        for (long p : presents) {
            if (prev != null && p > prev) gaps.add(p - prev);
            prev = p;
        }
        if (gaps.isEmpty()) return null;
        Collections.sort(gaps);
        long p99 = gaps.get(Math.min(gaps.size() - 1, (int) ((gaps.size() - 1) * 0.99)));
        return p99 <= 0 ? null : 1_000_000_000f / p99;
    }
}
