package com.liquidtv.launcher.util;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public final class Prefs {
    private static final String NAME = "liquidtv_prefs";
    private static final String KEY_THEME = "theme_id";
    private static final String KEY_CLOCK_24H = "clock_24h";
    private static final String KEY_TILE_STYLE = "tile_style"; // "card" or "squircle"
    private static final String KEY_GLOW = "glow_level"; // 0=low, 1=med, 2=high
    private static final String KEY_PINNED = "pinned_pkgs";
    private static final String KEY_HIDDEN = "hidden_pkgs";
    private static final String KEY_HOME_WATCH = "home_watch_enabled";
    private static final String KEY_REMOTE_PIN = "remote_pin";
    private static final String KEY_PIN_REQUIRED = "remote_pin_required";

    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        this.sp = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public String getThemeId() {
        return sp.getString(KEY_THEME, "obsidian");
    }

    public void setThemeId(String id) {
        sp.edit().putString(KEY_THEME, id).apply();
    }

    public boolean isClock24h() {
        return sp.getBoolean(KEY_CLOCK_24H, false);
    }

    public void setClock24h(boolean v) {
        sp.edit().putBoolean(KEY_CLOCK_24H, v).apply();
    }

    public String getTileStyle() {
        return sp.getString(KEY_TILE_STYLE, "card");
    }

    public void setTileStyle(String style) {
        sp.edit().putString(KEY_TILE_STYLE, style).apply();
    }

    public int getGlowLevel() {
        return sp.getInt(KEY_GLOW, 1);
    }

    public void setGlowLevel(int level) {
        sp.edit().putInt(KEY_GLOW, Math.max(0, Math.min(2, level))).apply();
    }

    public boolean isHomeWatchEnabled() {
        return sp.getBoolean(KEY_HOME_WATCH, false);
    }

    public void setHomeWatchEnabled(boolean enabled) {
        sp.edit().putBoolean(KEY_HOME_WATCH, enabled).apply();
    }

    public boolean hasPinnedInit() {
        return sp.contains(KEY_PINNED);
    }

    public List<String> getPinnedPackages() {
        String raw = sp.getString(KEY_PINNED, "");
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.trim().isEmpty()) {
            for (String p : raw.split(",")) {
                String s = p.trim();
                if (!s.isEmpty() && !out.contains(s)) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    public void setPinnedPackages(List<String> pkgs) {
        StringBuilder sb = new StringBuilder();
        Set<String> unique = new LinkedHashSet<>(pkgs);
        for (String p : unique) {
            if (p == null || p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(p);
        }
        sp.edit().putString(KEY_PINNED, sb.toString()).apply();
    }

    public Set<String> getHiddenPackages() {
        String raw = sp.getString(KEY_HIDDEN, "");
        Set<String> out = new LinkedHashSet<>();
        if (raw != null && !raw.trim().isEmpty()) {
            out.addAll(Arrays.asList(raw.split(",")));
            out.remove("");
        }
        return out;
    }

    public void setHiddenPackages(Set<String> pkgs) {
        StringBuilder sb = new StringBuilder();
        for (String p : pkgs) {
            if (p == null || p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(p);
        }
        sp.edit().putString(KEY_HIDDEN, sb.toString()).apply();
    }

    public String getRemotePin() {
        String pin = sp.getString(KEY_REMOTE_PIN, null);
        if (pin == null || pin.length() != 6) {
            pin = generatePin();
            sp.edit().putString(KEY_REMOTE_PIN, pin).apply();
        }
        return pin;
    }

    public String regenerateRemotePin() {
        String pin = generatePin();
        sp.edit().putString(KEY_REMOTE_PIN, pin).apply();
        return pin;
    }

    public boolean isPinRequired() {
        return sp.getBoolean(KEY_PIN_REQUIRED, false);
    }

    public void setPinRequired(boolean req) {
        sp.edit().putBoolean(KEY_PIN_REQUIRED, req).apply();
    }

    public void resetLayout() {
        sp.edit().remove(KEY_PINNED).remove(KEY_HIDDEN).apply();
    }

    private static String generatePin() {
        int num = new Random().nextInt(900000) + 100000;
        return String.valueOf(num);
    }
}
