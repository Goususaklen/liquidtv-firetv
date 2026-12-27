package com.liquidtv.launcher.service;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import com.liquidtv.launcher.MainActivity;
import com.liquidtv.launcher.util.Prefs;

/**
 * Fire OS 6 fallback watcher: Amazon's accessibility manager on Fire OS 6 ignores
 * 3rd-party AccessibilityServices, so if the user grants GET_USAGE_STATS via ADB,
 * this polls foreground events every 450ms and brings LiquidTV right back on Home press.
 */
public final class UsageStatsWatcher {
    private static final String AMAZON_HOME = "com.amazon.tv.launcher";
    private static final String AMAZON_HOME_STARTER = "com.amazon.firehomestarter";

    private final Context ctx;
    private final Prefs prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean running = false;
    private long lastEventTime = System.currentTimeMillis();
    private long lastRedirectMs = 0L;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            try {
                if (prefs.isHomeWatchEnabled() && hasUsageAccess(ctx)) {
                    checkEvents();
                }
            } catch (Throwable ignored) {}
            handler.postDelayed(this, 450L);
        }
    };

    public UsageStatsWatcher(Context ctx, Prefs prefs) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = prefs;
    }

    public static boolean hasUsageAccess(Context ctx) {
        try {
            AppOpsManager appOps = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) return false;
            int mode = appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                ctx.getPackageName()
            );
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public void start() {
        if (running) return;
        running = true;
        lastEventTime = System.currentTimeMillis();
        handler.postDelayed(poll, 700L);
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(poll);
    }

    private void checkEvents() {
        UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) return;
        long now = System.currentTimeMillis();
        UsageEvents events = usm.queryEvents(Math.max(lastEventTime - 1500L, now - 4000L), now);
        if (events == null) return;

        UsageEvents.Event ev = new UsageEvents.Event();
        String latestPkg = null;
        String latestCls = null;
        long latestTs = lastEventTime;

        while (events.hasNextEvent()) {
            events.getNextEvent(ev);
            if (ev.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND && ev.getTimeStamp() > latestTs) {
                latestTs = ev.getTimeStamp();
                latestPkg = ev.getPackageName();
                latestCls = ev.getClassName();
            }
        }
        lastEventTime = latestTs;

        if (latestPkg != null && (AMAZON_HOME.equals(latestPkg) || AMAZON_HOME_STARTER.equals(latestPkg))) {
            String cls = latestCls != null ? latestCls.toLowerCase() : "";
            if (cls.contains("settings") || cls.contains("dialog")) return;
            if (now - lastRedirectMs < 950L) return;
            lastRedirectMs = now;
            Intent launch = new Intent(ctx, MainActivity.class);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            ctx.startActivity(launch);
        }
    }
}
