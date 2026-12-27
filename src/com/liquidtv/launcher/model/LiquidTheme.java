package com.liquidtv.launcher.model;

public final class LiquidTheme {
    public final String id;
    public final String name;
    public final String subtitle;
    public final int baseTop;
    public final int baseBottom;
    public final int orb1;
    public final int orb2;
    public final int orb3;
    public final int orb4;
    public final int glassFill;
    public final int glassHighlight;

    public LiquidTheme(
            String id,
            String name,
            String subtitle,
            int baseTop,
            int baseBottom,
            int orb1,
            int orb2,
            int orb3,
            int orb4,
            int glassFill,
            int glassHighlight) {
        this.id = id;
        this.name = name;
        this.subtitle = subtitle;
        this.baseTop = baseTop;
        this.baseBottom = baseBottom;
        this.orb1 = orb1;
        this.orb2 = orb2;
        this.orb3 = orb3;
        this.orb4 = orb4;
        this.glassFill = glassFill;
        this.glassHighlight = glassHighlight;
    }

    public static final LiquidTheme[] ALL = new LiquidTheme[] {
        new LiquidTheme(
            "obsidian",
            "Liquid Obsidian",
            "Deep midnight glass",
            0xFF06080E, 0xFF0B101D,
            0xFF38BDF8, 0xFF818CF8, 0xFFEC4899, 0xFF2DD4BF,
            0x28FFFFFF, 0xB8FFFFFF
        ),
        new LiquidTheme(
            "prism",
            "Aurora Prism",
            "Icy sapphire refraction",
            0xFF071124, 0xFF0E1330,
            0xFF00D4FF, 0xFF7C3AED, 0xFF34D399, 0xFF60A5FA,
            0x30DCEEFF, 0xD0FFFFFF
        ),
        new LiquidTheme(
            "dawn",
            "Cupertino Dawn",
            "Warm indigo & rose",
            0xFF140D1B, 0xFF201325,
            0xFFF97316, 0xFFEC4899, 0xFF8B5CF6, 0xFFFDE047,
            0x2CFFF4EE, 0xC8FFEFE8
        ),
        new LiquidTheme(
            "ocean",
            "Midnight Ocean",
            "Deep cobalt & cyan",
            0xFF040E18, 0xFF051C2C,
            0xFF06B6D4, 0xFF2563EB, 0xFF10B981, 0xFF38BDF8,
            0x2AD6F5FF, 0xC4E6FAFF
        ),
        new LiquidTheme(
            "graphite",
            "Graphite Pro",
            "Monochrome Apple glass",
            0xFF0A0A0D, 0xFF17181E,
            0xFF94A3B8, 0xFF475569, 0xFFCBD5E1, 0xFF64748B,
            0x24FFFFFF, 0xAEFFFFFF
        )
    };

    public static LiquidTheme byId(String id) {
        if (id != null) {
            for (LiquidTheme t : ALL) {
                if (t.id.equals(id)) {
                    return t;
                }
            }
        }
        return ALL[0];
    }
}
