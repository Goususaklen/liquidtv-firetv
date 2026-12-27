package com.liquidtv.launcher.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.liquidtv.launcher.MainActivity;
import com.liquidtv.launcher.util.Prefs;

/**
 * Restarts LiquidTV after boot when Home Watch is enabled.
 */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            Prefs prefs = new Prefs(ctx);
            if (prefs.isHomeWatchEnabled()) {
                Intent launch = new Intent(ctx, MainActivity.class);
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                try {
                    ctx.startActivity(launch);
                } catch (Throwable ignored) {}
            }
        }
    }
}
