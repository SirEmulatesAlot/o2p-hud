package com.o2phud.app.overlay.collectors;

import android.content.Context;
import android.os.SystemClock;

import com.o2phud.app.shell.PServerClient;
import com.o2phud.app.shell.RootLines;
import com.o2phud.app.util.UsageAccess;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class FpsCollector {
    private static final Pattern PAGE_FLIPS = Pattern.compile("Parcel\\(\\s*([0-9a-fA-F]{8})");
    private static final long RESOLVE_RETRY_MS = 1_500L;
    private static final long BAD_LAYER_TIMEOUT_MS = 1_000L;
    private static final long PACKAGE_QUERY_INTERVAL_MS = 900L;
    private static final long LOW_FPS_INTERVAL_MS = 1_000L;

    private final Context context;
    private final PServerClient shell;
    private final RootLines rootLines;
    private final FpsTracker tracker = new FpsTracker();
    private final String ownPackage;
    private final String launcherPackage;

    private String foregroundPackage;
    private String cachedQueriedPackage;
    private long lastPackageQuery;
    private String layer;
    private List<String> candidates = new ArrayList<>();
    private int candidateIndex;
    private long badSince;
    private long lastResolve;
    private long lastPackageAt;
    private Float cachedLowFps;
    private long lowComputedAt;
    private Long lastFlips;
    private long lastFlipsAt;
    private Sample lastSample;
    private long lastSampleAt;
    private volatile boolean resetRequested;

    public FpsCollector(Context context, PServerClient shell, RootLines rootLines) {
        this.context = context.getApplicationContext();
        this.shell = shell;
        this.rootLines = rootLines;
        this.ownPackage = this.context.getPackageName();
        this.launcherPackage = UsageAccess.launcherPackage(this.context);
    }

    /**
     * Drop cached foreground/layer state before the next sample. Called when the overlay is
     * shown again (for example after closing HUD settings), because the streaming app may
     * have recreated its SurfaceView while the overlay was hidden.
     */
    public void requestReset() {
        resetRequested = true;
    }

    public Sample sample(boolean enabled) {
        if (!enabled || rootLines == null) return null;
        long now = SystemClock.elapsedRealtime();
        if (resetRequested) {
            resetRequested = false;
            resetAll();
            lastPackageQuery = 0L;
            cachedQueriedPackage = null;
        }

        String pkg = queriedForegroundPackage(now);

        // UsageStats can briefly return null during activity transitions. Keep the last
        // foreground package for a few seconds instead of blanking FPS.
        if (pkg == null) {
            if (foregroundPackage != null && now - lastPackageAt <= 5_000L) {
                pkg = foregroundPackage;
            } else {
                return cachedIfRecent(now);
            }
        }

        if (isIgnoredPackage(pkg)) {
            resetAll();
            return null;
        }

        if (!pkg.equals(foregroundPackage)) {
            foregroundPackage = pkg;
            lastPackageAt = now;
            lastSample = null;
            lastSampleAt = 0L;
            resolveLayer(pkg, now);
        } else {
            lastPackageAt = now;
            if (layer == null && now - lastResolve >= RESOLVE_RETRY_MS) {
                resolveLayer(pkg, now);
            }
        }

        if (layer != null) {
            Sample fresh = pollLayer(now);
            if (fresh != null) {
                badSince = 0L;
                return cache(fresh, now);
            }

            // A layer can keep emitting the odd timestamp without producing enough frames
            // for an FPS value. Treat a full second without usable FPS as unhealthy, so a
            // half-dead layer cannot pin the HUD to "--" forever, regardless of poll rate.
            if (badSince == 0L) badSince = now;
            if (now - badSince >= BAD_LAYER_TIMEOUT_MS) {
                badSince = 0L;
                if (advanceOrResolve(pkg, now)) {
                    fresh = pollLayer(now);
                    if (fresh != null) {
                        return cache(fresh, now);
                    }
                }
            }
        }

        // A valid sample stays visible briefly while the layer/command is being re-resolved.
        Sample cached = cachedIfRecent(now);
        if (cached != null) return cached;

        if (layer == null && candidates.isEmpty()) {
            Sample pageFlips = pageFlipFallback(pkg);
            return pageFlips == null ? null : cache(pageFlips, now);
        }
        return null;
    }

    private boolean isIgnoredPackage(String pkg) {
        return pkg.equals(ownPackage)
                || (launcherPackage != null && pkg.equals(launcherPackage))
                || "com.android.systemui".equals(pkg);
    }

    /** UsageStats is comparatively expensive; at 10 Hz polling query it about once per second. */
    private String queriedForegroundPackage(long now) {
        if (lastPackageQuery == 0L || now - lastPackageQuery >= PACKAGE_QUERY_INTERVAL_MS) {
            lastPackageQuery = now;
            cachedQueriedPackage = UsageAccess.foregroundPackage(context);
        }
        return cachedQueriedPackage;
    }

    private Sample pollLayer(long now) {
        if (layer == null) return null;
        String out = rootLines.run("dumpsys SurfaceFlinger --latency " + RootLines.shellQuote(layer));
        List<Long> presents = parseLatency(out);
        if (presents.isEmpty()) return null;
        Long before = tracker.newest();
        tracker.add(presents);
        Long after = tracker.newest();
        if (after == null || after.equals(before)) return null;
        Float fps = tracker.fps();
        if (fps == null) return null;
        // 1% low uses up to 30 s of history; recomputing it at 1 Hz is plenty.
        if (lowComputedAt == 0L || now - lowComputedAt >= LOW_FPS_INTERVAL_MS) {
            cachedLowFps = tracker.onePercentLow();
            lowComputedAt = now;
        }
        return new Sample(fps, tracker.frameTimeMs(), cachedLowFps, layer);
    }

    private boolean advanceOrResolve(String pkg, long now) {
        candidateIndex++;
        if (candidateIndex < candidates.size()) {
            layer = candidates.get(candidateIndex);
            tracker.clear();
            cachedLowFps = null;
            lowComputedAt = 0L;
            return true;
        }
        // Re-list SurfaceFlinger layers instead of trusting a stale candidate list. The
        // foreground app often destroys and recreates its SurfaceView across app switches.
        resolveLayer(pkg, now);
        return layer != null;
    }

    private Sample cache(Sample sample, long now) {
        lastSample = sample;
        lastSampleAt = now;
        return sample;
    }

    private Sample cachedIfRecent(long now) {
        if (lastSample != null && now - lastSampleAt <= 3_000L) return lastSample;
        return null;
    }

    private void resetAll() {
        tracker.clear();
        foregroundPackage = null;
        layer = null;
        candidates.clear();
        candidateIndex = 0;
        badSince = 0L;
        lastSample = null;
        lastSampleAt = 0L;
        lastPackageAt = 0L;
        lastResolve = 0L;
        lastFlips = null;
        lastFlipsAt = 0L;
        cachedLowFps = null;
        lowComputedAt = 0L;
    }

    private void resolveLayer(String pkg, long now) {
        foregroundPackage = pkg;
        lastResolve = now;
        candidateIndex = 0;
        badSince = 0L;
        tracker.clear();
        cachedLowFps = null;
        lowComputedAt = 0L;
        String list = rootLines.run("dumpsys SurfaceFlinger --list");
        candidates = layerCandidates(list, pkg);
        layer = candidates.isEmpty() ? null : candidates.get(0);
    }

    private Sample pageFlipFallback(String pkg) {
        if (shell == null) return null;
        String out = shell.exec("service call SurfaceFlinger 1013");
        Long flips = parsePageFlips(out);
        long now = SystemClock.elapsedRealtime();
        Sample r = null;
        if (flips != null && lastFlips != null && now > lastFlipsAt) {
            long delta = flips - lastFlips;
            if (delta >= 0) {
                float fps = delta * 1000f / (now - lastFlipsAt);
                r = new Sample(fps, fps > 0 ? 1000f / fps : null, null, "display page flips");
            }
        }
        if (flips != null) {
            lastFlips = flips;
            lastFlipsAt = now;
        }
        return r;
    }

    public static List<Long> parseLatency(String output) {
        if (output == null) return Collections.emptyList();
        String[] lines = output.split("\n");
        List<Long> out = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            String[] p = line.split("\\s+");
            if (p.length < 3) continue;
            try {
                long present = Long.parseLong(p[1]);
                if (present > 0 && present != Long.MAX_VALUE) out.add(present);
            } catch (Throwable ignored) {
                // skip malformed line
            }
        }
        Collections.sort(out);
        return out;
    }

    public static List<String> layerCandidates(String output, String pkg) {
        List<String> out = new ArrayList<>();
        if (output == null || pkg == null) return out;
        String[] lines = output.split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (!line.contains(pkg)) continue;
            String name = line;
            if (name.startsWith("RequestedLayerState{")) {
                name = name.substring("RequestedLayerState{".length());
                int cut = name.indexOf(" parentId=");
                if (cut < 0) cut = name.indexOf(" z=");
                if (cut > 0) name = name.substring(0, cut);
                if (name.endsWith("}")) name = name.substring(0, name.length() - 1);
            }
            if (name.contains("ActivityRecordInputSink")
                    || name.contains("Background for SurfaceView")
                    || name.contains("ActivityRecord{")
                    || name.contains("Bounds for -")
                    || name.contains("Splash Screen")
                    || name.contains("WindowToken")) {
                continue;
            }
            if (!out.contains(name)) out.add(name);
        }
        Collections.sort(out, (a, b) -> score(a) - score(b));
        return out;
    }

    private static int score(String n) {
        if (n.startsWith("SurfaceView[") && n.contains("(BLAST)")) return 0;
        if (n.startsWith("SurfaceView")) return 1;
        if (n.contains("#")) return 2;
        return 3;
    }

    public static Long parsePageFlips(String output) {
        if (output == null || output.isEmpty()) return null;
        Matcher m = PAGE_FLIPS.matcher(output);
        if (!m.find()) return null;
        try {
            return Long.parseLong(m.group(1), 16);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static final class Sample {
        public final Float fps;
        public final Float frameTimeMs;
        public final Float lowFps;
        public final String source;

        public Sample(Float fps, Float frameTimeMs, Float lowFps, String source) {
            this.fps = fps;
            this.frameTimeMs = frameTimeMs;
            this.lowFps = lowFps;
            this.source = source;
        }
    }
}
