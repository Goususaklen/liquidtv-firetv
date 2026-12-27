package com.liquidtv.launcher.service;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

import com.liquidtv.launcher.MainActivity;
import com.liquidtv.launcher.util.Prefs;

/**
 * Optional Fire OS 7/8 Home-button watcher.
 * When enabled in Accessibility Settings and toggled ON inside LiquidTV Control Center,
 * detects when Amazon's Fire TV launcher takes focus and brings LiquidTV right back.
 * Reads ONLY the foreground package name — no window content or keystrokes.
 */
public final class LiquidHomeWatchService extends AccessibilityService {
    private static final String AMAZON_HOME = "com.amazon.tv.launcher";
    private static final String AMAZON_HOME_STARTER = "com.amazon.firehomestarter";

    private long lastRedirectMs = 0L;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return;
        }
        Prefs prefs = new Prefs(this);
        if (!prefs.isHomeWatchEnabled()) return;

        CharSequence pkgSeq = event.getPackageName();
        if (pkgSeq == null) return;
        String pkg = pkgSeq.toString();
        if (!AMAZON_HOME.equals(pkg) && !AMAZON_HOME_STARTER.equals(pkg)) return;

        // Avoid interfering with Fire TV's built-in Settings dialogs hosted under launcher
        CharSequence clsSeq = event.getClassName();
        String cls = clsSeq != null ? clsSeq.toString().toLowerCase() : "";
        if (cls.contains("settings") || cls.contains("dialog") || cls.contains("hud")) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastRedirectMs < 900L) return;
        lastRedirectMs = now;

        Intent launch = new Intent(this, MainActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivity(launch);
        } catch (Throwable ignored) {}
    }

    @Override
    public void onInterrupt() {}
}
