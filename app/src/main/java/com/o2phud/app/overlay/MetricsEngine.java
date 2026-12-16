package com.o2phud.app.overlay;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;

import com.o2phud.app.Metric;
import com.o2phud.app.Prefs;
import com.o2phud.app.overlay.collectors.BatteryCollector;
import com.o2phud.app.overlay.collectors.CpuCollector;
import com.o2phud.app.overlay.collectors.FpsCollector;
import com.o2phud.app.overlay.collectors.GpuCollector;
import com.o2phud.app.shell.PServerClient;
import com.o2phud.app.shell.RootLines;

import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class MetricsEngine {
    public interface Callback {
        void onSample(MetricsSnapshot snapshot);
    }

    private final Context context;
    private final Callback callback;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread;
    private final Handler handler;
    private final PowerManager powerManager;

    private final PServerClient shell = new PServerClient();
    private final RootLines rootLines;
    private final CpuCollector cpu;
    private final GpuCollector gpu;
    private final BatteryCollector battery;
    private final FpsCollector fps;

    private volatile boolean paused;
    private boolean started;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!started) return;
            if (!paused && (powerManager == null || powerManager.isInteractive())) {
                MetricsSnapshot snapshot = sample();
                main.post(() -> callback.onSample(snapshot));
            }
            handler.postDelayed(this, 1000L);
        }
    };

    public MetricsEngine(Context context, Callback callback) {
        this.context = context.getApplicationContext();
        this.callback = callback;
        this.powerManager = (PowerManager) this.context.getSystemService(Context.POWER_SERVICE);
        this.rootLines = new RootLines(this.context, shell);
        this.cpu = new CpuCollector(rootLines);
        this.gpu = new GpuCollector(rootLines);
        this.battery = new BatteryCollector(this.context, rootLines);
        this.fps = new FpsCollector(this.context, shell, rootLines);
        this.thread = new HandlerThread("o2p-metrics");
        this.thread.start();
        this.handler = new Handler(thread.getLooper());
    }

    public void start() {
        if (started) return;
        started = true;
        handler.post(tick);
    }

    public void stop() {
        started = false;
        handler.removeCallbacksAndMessages(null);
        thread.quitSafely();
    }

    public void setPaused(boolean paused) {
        boolean wasPaused = this.paused;
        this.paused = paused;
        if (wasPaused && !paused) {
            // Returning from HUD settings or another hidden state: re-resolve the foreground
            // layer instead of trusting a layer cached before the app switch.
            fps.requestReset();
        }
    }

    public PServerClient shell() {
        return shell;
    }

    public RootLines rootLines() {
        return rootLines;
    }

    private MetricsSnapshot sample() {
        MetricsSnapshot out = new MetricsSnapshot();
        Set<Metric> selected = Prefs.getSelected(context);
        boolean wantFps = selected.contains(Metric.FPS) || selected.contains(Metric.FRAMETIME) || selected.contains(Metric.LOW);
        boolean wantCpu = selected.contains(Metric.CPU) || selected.contains(Metric.CPUFREQ);
        boolean wantGpu = selected.contains(Metric.GPU) || selected.contains(Metric.GPUFREQ);
        boolean wantBattery = selected.contains(Metric.BATTERY) || selected.contains(Metric.POWER) || selected.contains(Metric.TIME);

        if (wantFps) {
            FpsCollector.Sample s = fps.sample(true);
            if (s != null && s.fps != null) {
                out.put(Metric.FPS, String.format(Locale.US, "%.1f", s.fps));
                out.put(Metric.FRAMETIME, s.frameTimeMs == null ? "--" : String.format(Locale.US, "%.1f ms", s.frameTimeMs));
                out.put(Metric.LOW, s.lowFps == null ? "--" : String.format(Locale.US, "%.0f", s.lowFps));
            } else {
                out.put(Metric.FPS, "--");
                out.put(Metric.FRAMETIME, "--");
                out.put(Metric.LOW, "--");
            }
        }

        if (wantCpu) {
            CpuCollector.Sample s = cpu.sample();
            out.put(Metric.CPU, s.loadPercent == null ? "--" : s.loadPercent + "%");
            out.put(Metric.CPUFREQ, s.freqMHz == null ? "--" : String.format(Locale.US, "%.1f GHz", s.freqMHz / 1000f));
        }

        if (wantGpu) {
            GpuCollector.Sample s = gpu.sample();
            out.put(Metric.GPU, s.loadPercent == null ? "--" : s.loadPercent + "%");
            out.put(Metric.GPUFREQ, s.freqMHz == null ? "--" : s.freqMHz + " MHz");
        }

        if (wantBattery) {
            BatteryCollector.Result s = battery.sample();
            out.put(Metric.BATTERY, s.percent < 0 ? "--" : s.percent + "%");
            out.put(Metric.POWER, Float.isNaN(s.watts) ? "--" : String.format(Locale.US, "%.1f W", s.watts));
            out.put(Metric.TIME, s.timeLabel == null ? "--" : s.timeLabel);
        }

        return out;
    }
}
