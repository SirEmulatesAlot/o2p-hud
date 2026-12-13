package com.o2phud.app.util;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;

import java.util.List;

public final class UsageAccess {
    private UsageAccess() {}

    public static boolean hasAccess(Context context) {
        try {
            AppOpsManager ops = context.getSystemService(AppOpsManager.class);
            if (ops == null) return false;
            int mode = ops.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Returns the most recent resumed package, or null if usage access is unavailable. */
    public static String foregroundPackage(Context context) {
        try {
            UsageStatsManager usm = context.getSystemService(UsageStatsManager.class);
            if (usm == null) return null;
            long now = System.currentTimeMillis();
            UsageEvents events = usm.queryEvents(now - 20_000L, now);
            if (events != null) {
                UsageEvents.Event event = new UsageEvents.Event();
                String last = null;
                long lastTime = 0L;
                while (events.hasNextEvent()) {
                    events.getNextEvent(event);
                    int type = event.getEventType();
                    if (type == UsageEvents.Event.ACTIVITY_RESUMED) {
                        if (event.getTimeStamp() >= lastTime) {
                            lastTime = event.getTimeStamp();
                            last = event.getPackageName();
                        }
                    }
                }
                if (last != null) return last;
            }

            List<UsageStats> stats = usm.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY, now - 120_000L, now);
            if (stats != null) {
                UsageStats best = null;
                for (UsageStats s : stats) {
                    if (best == null || s.getLastTimeUsed() > best.getLastTimeUsed()) best = s;
                }
                if (best != null) return best.getPackageName();
            }
        } catch (Throwable ignored) {
            // Permission missing or OEM restriction.
        }
        return null;
    }

    public static String launcherPackage(Context context) {
        try {
            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_MAIN);
            intent.addCategory(android.content.Intent.CATEGORY_HOME);
            android.content.pm.ResolveInfo info = context.getPackageManager().resolveActivity(intent, 0);
            return info == null ? null : info.activityInfo.packageName;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
