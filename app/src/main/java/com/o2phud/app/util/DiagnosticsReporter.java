package com.o2phud.app.util;

import android.content.Context;
import android.os.Build;
import android.provider.Settings;

import com.o2phud.app.BuildConfig;
import com.o2phud.app.Metric;
import com.o2phud.app.Prefs;
import com.o2phud.app.overlay.collectors.BatteryCollector;
import com.o2phud.app.overlay.collectors.CpuCollector;
import com.o2phud.app.overlay.OverlayService;
import com.o2phud.app.overlay.collectors.FpsCollector;
import com.o2phud.app.overlay.collectors.GpuCollector;
import com.o2phud.app.shell.PServerClient;
import com.o2phud.app.shell.RootLines;

import java.util.List;
import java.util.Locale;

public final class DiagnosticsReporter {
    private DiagnosticsReporter() {}

    public static String report(Context context) {
        StringBuilder b = new StringBuilder();
        try {
            b.append("O2P HUD ").append(BuildConfig.VERSION_NAME).append("\n");
            b.append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                    .append(" · ").append(Build.DEVICE).append("\n");
            b.append("Android ").append(Build.VERSION.RELEASE)
                    .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
            b.append("Build ").append(Build.DISPLAY).append("\n\n");

            boolean overlay = Settings.canDrawOverlays(context);
            boolean usage = UsageAccess.hasAccess(context);
            boolean notif = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled();
            b.append("Overlay permission: ").append(overlay ? "granted" : "missing").append("\n");
            b.append("Usage access: ").append(usage ? "granted" : "missing").append("\n");
            b.append("Notifications: ").append(notif ? "enabled" : "disabled").append("\n");
            b.append("Running: ").append(Prefs.isRunning(context)).append("\n");
            b.append("Burn-in protection: ").append(Prefs.isBurnInProtection(context) ? "on" : "off")
                    .append(" · ").append(OverlayService.burnInState()).append("\n\n");

            PServerClient shell = new PServerClient();
            b.append("PServerBinder: ").append(shell.isAvailable() ? "available" : "not found").append("\n");
            if (shell.isAvailable()) {
                String id = shell.exec("id");
                b.append("  ").append(id == null ? "no output" : id.trim()).append("\n");
                b.append("  test: ").append(shell.test() ? "ok" : "no output").append("\n");
            }
            RootLines root = new RootLines(context, shell);
            String rootCheck = root.run("echo root-lines-ok");
            b.append("RootLines: ").append(rootCheck == null ? "unavailable" : rootCheck.trim()).append("\n\n");

            String pkg = UsageAccess.foregroundPackage(context);
            b.append("Foreground: ").append(pkg == null ? "unknown" : pkg).append("\n");
            if (pkg != null && shell.isAvailable()) {
                String list = root.run("dumpsys SurfaceFlinger --list");
                List<String> layers = FpsCollector.layerCandidates(list, pkg);
                b.append("Layers: ").append(layers.size()).append("\n");
                for (int i = 0; i < Math.min(4, layers.size()); i++) {
                    b.append("  ").append(layers.get(i)).append("\n");
                }
                if (!layers.isEmpty()) {
                    String latency = root.run("dumpsys SurfaceFlinger --latency "
                            + RootLines.shellQuote(layers.get(0)));
                    b.append("Latency rows: ").append(FpsCollector.parseLatency(latency).size()).append("\n");
                }
                String pageFlips = shell.exec("service call SurfaceFlinger 1013");
                b.append("Page flips: ").append(pageFlips == null ? "no output" : pageFlips.trim()).append("\n");
            }
            b.append("\n");

            CpuCollector cpu = new CpuCollector(root);
            CpuCollector.Sample cpuSample = cpu.sample();
            b.append("CPU: ").append(cpuSample.loadPercent == null ? "--" : cpuSample.loadPercent + "%")
                    .append(" · ").append(cpuSample.freqMHz == null ? "--" : cpuSample.freqMHz + " MHz").append("\n");

            GpuCollector gpu = new GpuCollector(root);
            GpuCollector.Sample gpuSample = gpu.sample();
            b.append("GPU: ").append(gpuSample.loadPercent == null ? "--" : gpuSample.loadPercent + "%")
                    .append(" · ").append(gpuSample.freqMHz == null ? "--" : gpuSample.freqMHz + " MHz").append("\n");

            BatteryCollector battery = new BatteryCollector(context, root);
            BatteryCollector.Result batterySample = battery.sample();
            b.append(String.format(Locale.US, "Battery: %d%% · %.2f W · %s\n",
                    batterySample.percent, batterySample.watts, batterySample.timeLabel));
            b.append("Battery raw: ").append(batterySample.currentUa).append(" uA · ")
                    .append(batterySample.voltageMv).append(" mV · ")
                    .append(batterySample.chargeUah).append(" uAh\n\n");

            b.append("Prefs: rows=").append(Prefs.getRows(context))
                    .append(" cols=").append(Prefs.getCols(context))
                    .append(" layout=").append(Prefs.getLayout(context))
                    .append(" opacity=").append(Prefs.getOpacity(context))
                    .append(" textOpacity=").append(Prefs.getTextOpacity(context))
                    .append(" panelOpacity=").append(Prefs.getPanelOpacity(context))
                    .append(" panelTextOpacity=").append(Prefs.getPanelTextOpacity(context))
                    .append(" appearanceMode=").append(Prefs.isAdvancedMode(context) ? "advanced" : "basic")
                    .append(" scale=").append(Prefs.getScale(context))
                    .append(" gapH=").append(Prefs.getGapH(context))
                    .append(" gapV=").append(Prefs.getGapV(context))
                    .append(" snap=").append(Prefs.getSnapSlot(context)).append("\n");
            b.append("Selected: ");
            for (Metric m : Prefs.selectedInOrder(context)) b.append(m.id).append(' ');
            b.append("\nOrder: ");
            for (Metric m : Prefs.getOrder(context)) b.append(m.id).append(' ');
            b.append("\n");
        } catch (Throwable t) {
            b.append("\nDiagnostics error: ").append(t).append("\n");
        }
        return b.toString();
    }
}
