package com.o2phud.app.overlay.collectors;

import com.o2phud.app.shell.RootLines;
import com.o2phud.app.util.Sysfs;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GpuCollector {
    private static final String KGSL = "/sys/class/kgsl/kgsl-3d0";
    private static final Pattern NUMBER = Pattern.compile("(\\d+)");

    private final RootLines rootLines;
    private long lastBusy = -1;
    private long lastTotal = -1;

    public GpuCollector(RootLines rootLines) {
        this.rootLines = rootLines;
    }

    public Sample sample() {
        return new Sample(loadPercent(), clockMHz());
    }

    private Integer loadPercent() {
        String pct = read(KGSL + "/gpu_busy_percentage");
        if (pct != null) {
            Matcher m = NUMBER.matcher(pct);
            if (m.find()) {
                try {
                    return Math.max(0, Math.min(100, Integer.parseInt(m.group(1))));
                } catch (Throwable ignored) {
                    // fall through
                }
            }
        }

        String raw = read(KGSL + "/gpubusy");
        if (raw == null) return null;
        String[] p = raw.trim().split("\\s+");
        if (p.length < 2) return null;
        try {
            long busy = Long.parseLong(p[0]);
            long total = Long.parseLong(p[1]);
            Integer result = null;
            if (lastBusy >= 0 && lastTotal >= 0 && total > lastTotal) {
                long db = busy - lastBusy;
                long dt = total - lastTotal;
                if (dt > 0) result = (int) Math.max(0, Math.min(100, db * 100 / dt));
            }
            lastBusy = busy;
            lastTotal = total;
            return result;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Integer clockMHz() {
        Long hz = readLong(KGSL + "/gpuclk");
        if (hz == null) hz = readLong(KGSL + "/devfreq/cur_freq");
        if (hz == null || hz <= 0) return null;
        return hz.intValue() / 1_000_000;
    }

    private String read(String path) {
        String v = Sysfs.read(path);
        if (v != null) return v;
        return rootLines == null ? null : rootLines.run("cat " + path);
    }

    private Long readLong(String path) {
        String v = read(path);
        if (v == null) return null;
        try {
            return Long.parseLong(v.trim().split("\\s+")[0]);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static final class Sample {
        public final Integer loadPercent;
        public final Integer freqMHz;

        public Sample(Integer loadPercent, Integer freqMHz) {
            this.loadPercent = loadPercent;
            this.freqMHz = freqMHz;
        }
    }
}
