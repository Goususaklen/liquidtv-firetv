package com.liquidtv.launcher.util;

import android.app.ActivityManager;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Environment;
import android.os.StatFs;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Locale;

public final class SystemInfo {
    private SystemInfo() {}

    public static String getLocalIp() {
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            if (ifaces == null) return null;
            for (NetworkInterface ni : Collections.list(ifaces)) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName().toLowerCase(Locale.US);
                if (name.contains("tun") || name.contains("rmnet") || name.contains("dummy")) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (!addr.isLoopbackAddress() && addr instanceof Inet4Address) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static String getNetworkLabel(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "Offline";
            Network net = cm.getActiveNetwork();
            if (net == null) return "Offline";
            NetworkCapabilities nc = cm.getNetworkCapabilities(net);
            if (nc == null) return "Offline";
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet";
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
            return "Online";
        } catch (Throwable ignored) {
            return "Connected";
        }
    }

    public static String getFreeStorage() {
        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
            long availBytes = sf.getAvailableBytes();
            double gb = availBytes / (1024.0 * 1024.0 * 1024.0);
            return String.format(Locale.US, "%.1f GB free", gb);
        } catch (Throwable ignored) {
            return "—";
        }
    }

    public static String getFreeRam(Context ctx) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return "—";
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            long mb = mi.availMem / (1024L * 1024L);
            return mb + " MB free";
        } catch (Throwable ignored) {
            return "—";
        }
    }
}
