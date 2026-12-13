package com.o2phud.app.overlay.collectors;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import com.o2phud.app.shell.RootLines;
import com.o2phud.app.util.Sysfs;

public final class BatteryCollector {
    private static final String BATTERY = "/sys/class/power_supply/battery";

    private final Context context;
    private final RootLines rootLines;
    private double smoothedCurrentUa = -1;

    public BatteryCollector(Context context, RootLines rootLines) {
        this.context = context.getApplicationContext();
        this.rootLines = rootLines;
    }

    public Result sample() {
        BatteryManager bm = context.getSystemService(BatteryManager.class);
        Intent sticky = null;
        try {
            sticky = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        } catch (Throwable ignored) {
            // ignore
        }

        int level = -1;
        int scale = -1;
        int voltageMv = -1;
        int status = -1;
        int plugged = -1;
        float tempC = Float.NaN;
        if (sticky != null) {
            level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            voltageMv = sticky.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
            status = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            plugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1);
            int t = sticky.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
            if (t != Integer.MIN_VALUE) tempC = t / 10f;
        }

        int percent = -1;
        if (level >= 0 && scale > 0) percent = Math.round(level * 100f / scale);
        if (bm != null) {
            int p = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            if (p >= 0 && p <= 100) percent = p;
        }

        long currentUa = Long.MIN_VALUE;
        long chargeUah = Long.MIN_VALUE;
        if (bm != null) {
            try {
                currentUa = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                chargeUah = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
            } catch (Throwable ignored) {
                // unsupported
            }
        }
        if (currentUa == Long.MIN_VALUE || currentUa == 0L) {
            Long v = readBatteryLong("current_now");
            if (v != null) currentUa = normalizeCurrent(v);
        }
        if (chargeUah == Long.MIN_VALUE || chargeUah == 0L) {
            Long v = readBatteryLong("charge_counter");
            if (v != null) chargeUah = normalizeCharge(v);
        }
        if (voltageMv <= 0) {
            Long v = readBatteryLong("voltage_now");
            if (v != null) voltageMv = (int) (v / 1000L);
        }

        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
        boolean pluggedIn = plugged > 0;

        float watts = Float.NaN;
        if (currentUa != Long.MIN_VALUE && currentUa != 0 && voltageMv > 0) {
            double amps = Math.abs(currentUa) / 1_000_000.0;
            watts = (float) (amps * (voltageMv / 1000.0));
        }

        double absCurrent = currentUa == Long.MIN_VALUE ? -1 : Math.abs(currentUa);
        if (absCurrent > 0) {
            smoothedCurrentUa = smoothedCurrentUa < 0 ? absCurrent : smoothedCurrentUa * 0.8 + absCurrent * 0.2;
        }

        String time = null;
        if (!pluggedIn && !charging && smoothedCurrentUa > 0 && percent >= 0) {
            long remainingUah = chargeUah;
            if (remainingUah == Long.MIN_VALUE || remainingUah <= 0) {
                remainingUah = (long) (8000_000L * (percent / 100.0));
            }
            long minutes = Math.round((remainingUah / smoothedCurrentUa) * 60.0);
            if (minutes > 0) time = "~" + formatDuration(minutes);
        } else if (pluggedIn || charging) {
            time = "Charging";
        }

        return new Result(percent, watts, time, charging || pluggedIn, tempC,
                currentUa, chargeUah, voltageMv, status, plugged);
    }

    private Long readBatteryLong(String name) {
        Long v = Sysfs.readLong(BATTERY + "/" + name);
        if (v != null) return v;
        if (rootLines == null) return null;
        String raw = rootLines.run("cat " + BATTERY + "/" + name);
        if (raw == null) return null;
        try {
            return Long.parseLong(raw.trim().split("\\s+")[0]);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static long normalizeCurrent(long raw) {
        long a = Math.abs(raw);
        if (a < 20_000L) return raw * 1000L; // some kernels report mA
        return raw;
    }

    private static long normalizeCharge(long raw) {
        long a = Math.abs(raw);
        if (a < 20_000L) return raw * 1000L; // some kernels report mAh
        return raw;
    }

    private static String formatDuration(long minutes) {
        long h = minutes / 60;
        long m = minutes % 60;
        if (h <= 0) return m + "m";
        return h + "h " + m + "m";
    }

    public static final class Result {
        public final int percent;
        public final float watts;
        public final String timeLabel;
        public final boolean charging;
        public final float tempC;
        public final long currentUa;
        public final long chargeUah;
        public final int voltageMv;
        public final int status;
        public final int plugged;

        Result(int percent, float watts, String timeLabel, boolean charging, float tempC,
               long currentUa, long chargeUah, int voltageMv, int status, int plugged) {
            this.percent = percent;
            this.watts = watts;
            this.timeLabel = timeLabel;
            this.charging = charging;
            this.tempC = tempC;
            this.currentUa = currentUa;
            this.chargeUah = chargeUah;
            this.voltageMv = voltageMv;
            this.status = status;
            this.plugged = plugged;
        }
    }
}
