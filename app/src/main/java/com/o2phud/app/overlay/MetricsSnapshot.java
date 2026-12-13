package com.o2phud.app.overlay;

import com.o2phud.app.Metric;

import java.util.EnumMap;

public final class MetricsSnapshot {
    private final EnumMap<Metric, String> values = new EnumMap<>(Metric.class);

    public void put(Metric metric, String value) {
        values.put(metric, value == null ? "--" : value);
    }

    public String get(Metric metric) {
        String v = values.get(metric);
        return v == null ? "--" : v;
    }

    public boolean has(Metric metric) {
        return values.containsKey(metric);
    }
}
