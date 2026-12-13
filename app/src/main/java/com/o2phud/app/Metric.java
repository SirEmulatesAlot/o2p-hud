package com.o2phud.app;

import java.util.ArrayList;
import java.util.List;

public enum Metric {
    FPS("fps", "FPS", "Presented frames", true),
    FRAMETIME("frametime", "FRAME", "Average frame time", false),
    LOW("low", "1% LOW", "Frame pacing low", false),
    CPU("cpu", "CPU", "Total CPU load", false),
    CPUFREQ("cpufreq", "CPU CLK", "Highest active cluster", false),
    GPU("gpu", "GPU", "Adreno 740 load", false),
    GPUFREQ("gpufreq", "GPU CLK", "Current GPU clock", false),
    POWER("power", "POWER", "Whole-device draw", false),
    BATTERY("battery", "BATTERY", "Charge remaining", false),
    TIME("time", "LEFT", "Estimated at current draw", false);

    public final String id;
    public final String label;
    public final String description;
    public final boolean primary;

    Metric(String id, String label, String description, boolean primary) {
        this.id = id;
        this.label = label;
        this.description = description;
        this.primary = primary;
    }

    public boolean isFps() {
        return this == FPS || this == FRAMETIME || this == LOW;
    }

    public static Metric fromId(String id) {
        for (Metric m : values()) {
            if (m.id.equals(id)) return m;
        }
        return null;
    }

    public static List<Metric> defaultOrder() {
        List<Metric> list = new ArrayList<>();
        list.add(FPS);
        list.add(CPU);
        list.add(GPU);
        list.add(POWER);
        list.add(BATTERY);
        list.add(TIME);
        list.add(FRAMETIME);
        list.add(LOW);
        list.add(CPUFREQ);
        list.add(GPUFREQ);
        return list;
    }

    public static List<Metric> defaultSelected() {
        List<Metric> list = new ArrayList<>();
        list.add(FPS);
        list.add(CPU);
        list.add(GPU);
        list.add(POWER);
        list.add(BATTERY);
        list.add(TIME);
        return list;
    }
}
