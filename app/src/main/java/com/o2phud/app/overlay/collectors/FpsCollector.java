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

    private final Context context;
    private final PServerClient shell;
    private final RootLines rootLines;
    private final FpsTracker tracker = new FpsTracker();

    private String foregroundPackage;
    private String layer;
    private List<String> candidates = new ArrayList<>();
    private int candidateIndex;
    private int staleTicks;
    private long lastResolve;
    private Long lastFlips;
    private long lastFlipsAt;

    public FpsCollector(Context context, PServerClient shell, RootLines rootLines) {
        this.context = context.getApplicationContext();
        this.shell = shell;
        this.rootLines = rootLines;
    }

    public Sample sample(boolean enabled) {
        if (!enabled || rootLines == null) return null;
        String pkg = UsageAccess.foregroundPackage(context);
        if (pkg == null) return null;
        String own = context.getPackageName();
        String launcher = UsageAccess.launcherPackage(context);
        if (pkg.equals(own) || pkg.equals(launcher) || "com.android.systemui".equals(pkg)) {
            tracker.clear();
            foregroundPackage = null;
            layer = null;
            candidates.clear();
            return null;
        }

        if (!pkg.equals(foregroundPackage)) {
            foregroundPackage = pkg;
            resolveLayer(pkg);
        }

        if (layer == null && SystemClock.elapsedRealtime() - lastResolve > 5_000L) {
            resolveLayer(pkg);
        }

        if (layer != null) {
            String out = rootLines.run("dumpsys SurfaceFlinger --latency " + RootLines.shellQuote(layer));
            List<Long> presents = parseLatency(out);
            Long before = tracker.newest();
            tracker.add(presents);
            Long after = tracker.newest();
            if (after != null && !after.equals(before)) {
                staleTicks = 0;
                Float fps = tracker.fps();
                if (fps != null) {
                    return new Sample(fps, tracker.frameTimeMs(), tracker.onePercentLow(), layer);
                }
            } else {
                staleTicks++;
                if (staleTicks >= 3) {
                    staleTicks = 0;
                    candidateIndex++;
                    if (candidateIndex >= candidates.size()) {
                        resolveLayer(pkg);
                    } else {
                        layer = candidates.get(candidateIndex);
                        tracker.clear();
                    }
                }
            }
        }

        return pageFlipFallback(pkg);
    }

    private void resolveLayer(String pkg) {
        foregroundPackage = pkg;
        lastResolve = SystemClock.elapsedRealtime();
        candidateIndex = 0;
        staleTicks = 0;
        tracker.clear();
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
