package com.liquidtv.launcher.model;

import android.graphics.drawable.Drawable;

public final class AppItem {
    public final String packageName;
    public final String label;
    public final String category;
    public final Drawable banner;
    public final Drawable icon;
    public final int accentColor;
    public final int secondaryColor;
    public final boolean isSystemApp;
    public final boolean isTvApp;
    public boolean isPinned;
    public boolean isHidden;

    public AppItem(
            String packageName,
            String label,
            String category,
            Drawable banner,
            Drawable icon,
            int accentColor,
            int secondaryColor,
            boolean isSystemApp,
            boolean isTvApp,
            boolean isPinned,
            boolean isHidden) {
        this.packageName = packageName;
        this.label = label;
        this.category = category;
        this.banner = banner;
        this.icon = icon;
        this.accentColor = accentColor;
        this.secondaryColor = secondaryColor;
        this.isSystemApp = isSystemApp;
        this.isTvApp = isTvApp;
        this.isPinned = isPinned;
        this.isHidden = isHidden;
    }
}
