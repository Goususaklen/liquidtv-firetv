package com.liquidtv.launcher.util;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import com.liquidtv.launcher.model.AppItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads both Fire TV Leanback apps AND sideloaded standard Android apps,
 * deduplicated by package, with extracted accent colors and smart default dock pinning.
 */
public final class AppLoader {
    // Popular Fire TV / India & Global streaming apps prioritized for initial Dock auto-seed
    private static final List<String> PREFERRED_DOCK = Arrays.asList(
        "com.amazon.firetv.youtube",
        "com.google.android.youtube.tv",
        "org.smarttube.stable",
        "com.teamsmart.videomanager.tv",
        "com.netflix.ninja",
        "com.amazon.avod",
        "com.amazon.amazonvideo.livingroom",
        "in.startv.hotstar",
        "in.startv.hotstar.dplus.tv",
        "com.jio.media.stb.ondemand",
        "com.disney.disneyplus",
        "com.apple.atve.amazon.appletv",
        "com.spotify.tv.android",
        "org.xbmc.kodi",
        "com.plexapp.android",
        "org.videolan.vlc",
        "com.aftvnews.downloader",
        "com.amazon.cloud9"
    );

    private static final Set<String> SKIP_PACKAGES = new java.util.HashSet<>(Arrays.asList(
        "com.amazon.firehomestarter"
    ));

    private AppLoader() {}

    public static List<AppItem> loadAll(Context ctx, Prefs prefs) {
        PackageManager pm = ctx.getPackageManager();
        String selfPkg = ctx.getPackageName();

        Map<String, ResolveInfo> found = new LinkedHashMap<>();
        Map<String, Boolean> isTvMap = new LinkedHashMap<>();

        // 1. Official TV / Leanback apps first (preferred banners & icons)
        Intent leanbackIntent = new Intent(Intent.ACTION_MAIN);
        leanbackIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo ri : safeQuery(pm, leanbackIntent)) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(selfPkg) || SKIP_PACKAGES.contains(pkg)) continue;
            found.put(pkg, ri);
            isTvMap.put(pkg, true);
        }

        // 2. Sideloaded / standard Android apps (Downloader, browsers, utilities, etc.)
        Intent standardIntent = new Intent(Intent.ACTION_MAIN);
        standardIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : safeQuery(pm, standardIntent)) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(selfPkg) || SKIP_PACKAGES.contains(pkg) || found.containsKey(pkg)) continue;
            found.put(pkg, ri);
            isTvMap.put(pkg, false);
        }

        Set<String> hidden = prefs.getHiddenPackages();
        List<String> pinned = prefs.getPinnedPackages();

        // Auto-seed popular Fire TV dock apps on very first launch
        if (!prefs.hasPinnedInit()) {
            List<String> auto = new ArrayList<>();
            for (String prefPkg : PREFERRED_DOCK) {
                if (found.containsKey(prefPkg) && auto.size() < 7) {
                    auto.add(prefPkg);
                }
            }
            if (auto.size() < 6) {
                for (String pkg : found.keySet()) {
                    if (!auto.contains(pkg) && auto.size() < 6) {
                        auto.add(pkg);
                    }
                }
            }
            pinned = auto;
            prefs.setPinnedPackages(pinned);
        }

        List<AppItem> result = new ArrayList<>(found.size());
        for (Map.Entry<String, ResolveInfo> e : found.entrySet()) {
            String pkg = e.getKey();
            ResolveInfo ri = e.getValue();
            CharSequence rawLabel = ri.loadLabel(pm);
            String label = rawLabel != null ? rawLabel.toString().trim() : pkg;
            if (label.isEmpty()) label = pkg;

            Drawable banner = null;
            try {
                banner = ri.activityInfo.loadBanner(pm);
                if (banner == null) banner = pm.getApplicationBanner(pkg);
            } catch (Throwable ignored) {}

            Drawable icon = null;
            try {
                icon = ri.loadIcon(pm);
            } catch (Throwable ignored) {}

            boolean isSystem = (ri.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            boolean isTv = Boolean.TRUE.equals(isTvMap.get(pkg));
            String category = classify(pkg, label, isSystem, isTv);
            int[] palette = ColorUtil.extractPalette(banner != null ? banner : icon, 0xFF38BDF8);

            result.add(new AppItem(
                pkg,
                label,
                category,
                banner,
                icon,
                palette[0],
                palette[1],
                isSystem,
                isTv,
                pinned.contains(pkg),
                hidden.contains(pkg)
            ));
        }

        Collections.sort(result, new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                if (a.isPinned != b.isPinned) return a.isPinned ? -1 : 1;
                if (a.isTvApp != b.isTvApp) return a.isTvApp ? -1 : 1;
                return a.label.compareToIgnoreCase(b.label);
            }
        });

        return result;
    }

    public static Intent getLaunchIntent(PackageManager pm, String pkg) {
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        return i;
    }

    private static List<ResolveInfo> safeQuery(PackageManager pm, Intent intent) {
        try {
            List<ResolveInfo> list = pm.queryIntentActivities(intent, 0);
            return list != null ? list : Collections.<ResolveInfo>emptyList();
        } catch (Throwable ignored) {
            return Collections.emptyList();
        }
    }

    private static String classify(String pkg, String label, boolean isSystem, boolean isTv) {
        String s = (pkg + " " + label).toLowerCase();
        if (s.contains("youtube") || s.contains("netflix") || s.contains("prime") || s.contains("avod")
            || s.contains("hotstar") || s.contains("disney") || s.contains("jio") || s.contains("sonyliv")
            || s.contains("zee5") || s.contains("plex") || s.contains("kodi") || s.contains("vlc")
            || s.contains("appletv") || s.contains("twitch") || s.contains("smarttube") || s.contains("hulu")
            || s.contains("max") || s.contains("video") || s.contains("tv")) {
            return "Streaming & Media";
        }
        if (s.contains("spotify") || s.contains("music") || s.contains("audio") || s.contains("tidal")) {
            return "Music & Audio";
        }
        if (s.contains("browser") || s.contains("silk") || s.contains("cloud9") || s.contains("downloader")
            || s.contains("file") || s.contains("explorer") || s.contains("manager")) {
            return "Utility";
        }
        if (s.contains("game") || s.contains("retroarch") || s.contains("moonlight") || s.contains("steam")) {
            return "Gaming";
        }
        if (isSystem) return "System App";
        return isTv ? "TV App" : "Sideloaded App";
    }
}
