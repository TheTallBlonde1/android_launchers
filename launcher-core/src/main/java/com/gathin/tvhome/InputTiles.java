package com.gathin.tvhome;

import android.graphics.Color;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * input_tiles (config.xml or a theme): tiles that switch straight to a TV input, "Label|input id|#fill|glyph|caption".
 * A Spotlight home for a set that is mostly a screen for its boxes: the cable box, a console and a streaming stick,
 * each one press away instead of two levels down in the Inputs menu.
 */
final class InputTiles {
    private InputTiles() { }

    static final class Spec {
        final String label, inputId, glyph, caption;
        final int fill;

        Spec(String label, String inputId, int fill, String glyph, String caption) {
            this.label = label;
            this.inputId = inputId;
            this.fill = fill;
            this.glyph = glyph;
            this.caption = caption;
        }
    }

    /** The default tile colour when an entry leaves it out or gives one that does not parse. */
    static final int DEFAULT_FILL = 0xFF2A2F3A;

    /** Parses the entries; one that has no label or no input id is left out, the rest still count. */
    static List<Spec> parse(List<String> entries) {
        if (entries == null || entries.isEmpty()) return Collections.emptyList();
        List<Spec> out = new ArrayList<>();
        for (String raw : entries) {
            Spec s = parseOne(raw);
            if (s != null) out.add(s);
        }
        return out;
    }

    static Spec parseOne(String raw) {
        if (raw == null) return null;
        String[] p = raw.split("\\|", -1);
        if (p.length < 2) return null;
        String label = p[0].trim(), id = p[1].trim();
        if (label.isEmpty() || id.isEmpty()) return null;
        int fill = DEFAULT_FILL;
        if (p.length > 2 && !p[2].trim().isEmpty()) {
            try {
                fill = Color.parseColor(p[2].trim()) | 0xFF000000;
            } catch (IllegalArgumentException ignored) {
                // keep the default
            }
        }
        String glyph = p.length > 3 ? p[3].trim() : "";
        String caption = p.length > 4 ? p[4].trim() : "";
        return new Spec(label, id, fill, glyph, caption);
    }

    /** The glyph drawn on the tile; an unknown name gets the HDMI plug. */
    static int glyphRes(String glyph) {
        switch (glyph == null ? "" : glyph) {
            case "tv": return R.drawable.ic_tile_tv;
            case "gamepad": return R.drawable.ic_tile_gamepad;
            case "stick": return R.drawable.ic_tile_stick;
            case "sun": return R.drawable.ic_tile_sun;
            case "tower": return R.drawable.ic_tile_tower;
            case "tea": return R.drawable.ic_tile_tea;
            default: return R.drawable.ic_input;
        }
    }

    /** "app:<package>" in the input id's place makes the tile open that app instead of switching input. */
    static final String APP_PREFIX = "app:";

    /** The package an "app:<package>" tile opens, or null for an input tile. */
    static String appPackage(String id) {
        if (id == null || !id.startsWith(APP_PREFIX)) return null;
        String pkg = id.substring(APP_PREFIX.length()).trim();
        return pkg.isEmpty() ? null : pkg;
    }

    /** Ink for the glyph and label on this fill: white on dark colours, near-black on light ones (a yellow tile). */
    static int ink(int fill) {
        double r = Color.red(fill) / 255.0, g = Color.green(fill) / 255.0, b = Color.blue(fill) / 255.0;
        double luminance = 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b);
        return luminance > 0.4 ? 0xFF1A1405 : 0xFFFFFFFF;
    }

    private static double lin(double c) {
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** The glow colour: the fill lifted part of the way to its full brightness, so a dark tile still lights the room. */
    static int glow(int fill) {
        float[] hsv = new float[3];
        Color.colorToHSV(fill, hsv);
        hsv[2] = Math.min(1f, hsv[2] + (1f - hsv[2]) * 0.45f);
        return Color.HSVToColor(hsv);
    }
}
