package com.o2phud.app.overlay.collectors;

import android.os.SystemClock;

import com.o2phud.app.shell.RootLines;
import com.o2phud.app.util.Sysfs;

import java.io.File;

public final class CpuCollector {
    private static final String CPU_ROOT = "/sys/devices/system/cpu";
    private static final String CPUFREQ = CPU_ROOT + "/cpufreq";

    private final int coreCount = Runtime.getRuntime().availableProcessors();
    private final RootLines rootLines;
    private long lastIdleUs = -1;
    private long lastWallUs = -1;
    private int lastOnline;
    private long lastStatBusy = -1;
    private long lastStatTotal = -1;

    public CpuCollector(RootLines rootLines) {
        this.rootLines = rootLines;
    }

    public Sample sample() {
        Integer load = sampleIdle();
        if (load == null) load = sampleProcStat();
        return new Sample(load, currentMaxFreqMHz());
    }

    private Integer sampleIdle() {
        long idleUs = 0;
        int online = 0;
        for (int cpu = 0; cpu < coreCount; cpu++) {
            String base = CPU_ROOT + "/cpu" + cpu;
            if (cpu > 0 && "0".equals(Sysfs.read(base + "/online"))) continue;
            File[] states = Sysfs.list(base + "/cpuidle");
            if (states == null) continue;
            long sum = 0;
            boolean any = false;
            for (File f : states) {
                if (!f.getName().startsWith("state")) continue;
                Long t = Sysfs.readLong(f.getAbsolutePath() + "/time");
                if (t != null) {
                    sum += t;
                    any = true;
                }
            }
            if (any) {
                idleUs += sum;
                online++;
            }
        }
        if (online == 0) return null;

        long wallUs = SystemClock.elapsedRealtimeNanos() / 1000L;
        Integer result = null;
        if (lastIdleUs >= 0 && lastWallUs >= 0 && lastOnline > 0) {
            long idleDelta = idleUs - lastIdleUs;
            long wallDelta = wallUs - lastWallUs;
            if (idleDelta >= 0 && wallDelta > 0) {
                long capacity = wallDelta * online;
                result = (int) Math.max(0, Math.min(100, 100 - (idleDelta * 100 / Math.max(1, capacity))));
            }
        }
        lastIdleUs = idleUs;
        lastWallUs = wallUs;
        lastOnline = online;
        return result;
    }

    private Integer sampleProcStat() {
        if (rootLines == null) return null;
        String out = rootLines.run("head -n 1 /proc/stat");
        if (out == null || out.isEmpty()) return null;
        String line = out.split("\n", 2)[0].trim();
        String[] p = line.split("\\s+");
        if (p.length < 5 || !"cpu".equals(p[0])) return null;
        long total = 0;
        long idle = 0;
        try {
            for (int i = 1; i < Math.min(p.length, 9); i++) {
                long v = Long.parseLong(p[i]);
                total += v;
                if (i == 4 || i == 5) idle += v; // idle + iowait
            }
        } catch (Throwable ignored) {
            return null;
        }
        Integer result = null;
        long busy = total - idle;
        if (lastStatBusy >= 0 && lastStatTotal >= 0) {
            long db = busy - lastStatBusy;
            long dt = total - lastStatTotal;
            if (dt > 0) result = (int) Math.max(0, Math.min(100, db * 100 / dt));
        }
        lastStatBusy = busy;
        lastStatTotal = total;
        return result;
    }

    private Integer currentMaxFreqMHz() {
        int maxKhz = 0;
        File dir = new File(CPUFREQ);
        File[] policies = dir.listFiles();
        if (policies != null) {
            for (File p : policies) {
                if (!p.getName().startsWith("policy")) continue;
                Long khz = Sysfs.readLong(p.getAbsolutePath() + "/scaling_cur_freq");
                if (khz != null) maxKhz = Math.max(maxKhz, khz.intValue());
            }
        }
        if (maxKhz == 0) {
            for (int cpu = 0; cpu < coreCount; cpu++) {
                Long khz = Sysfs.readLong(CPU_ROOT + "/cpu" + cpu + "/cpufreq/scaling_cur_freq");
                if (khz != null) maxKhz = Math.max(maxKhz, khz.intValue());
            }
        }
        return maxKhz == 0 ? null : maxKhz / 1000;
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
