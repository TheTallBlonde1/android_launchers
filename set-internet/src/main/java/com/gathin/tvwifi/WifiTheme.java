package com.gathin.tvwifi;

import android.content.Context;
import android.graphics.Color;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Optional look for the Wi-Fi screen, read once at start from theme.json in the app's files folder
 * (/sdcard/Android/data/com.gathin.tvwifi/files/theme.json). Every key is optional; anything missing, unreadable
 * or not a colour keeps the default, so a bad file never breaks the screen.
 * <pre>
 * {
 *   "background": "#05070C",   screen background
 *   "text":       "#F2F5F8",   main text
 *   "muted":      "#9EF2F5F8", labels and secondary text (#AARRGGBB for transparency)
 *   "line":       "#1FFFFFFF", dividers
 *   "good":       "#4ADE80",   connected, strong signal
 *   "warn":       "#FFB454",   fair signal, connecting
 *   "bad":        "#FF5A5F",   weak signal, errors, Forget
 *   "focus":      "#FFFFFF",   the ring around the focused button or row
 *   "button_icons": true,      icons on the buttons at the bottom (false: labels only)
 *   "focus_grow":   true       the focused button grows slightly (false: ring only)
 * }
 * </pre>
 */
final class WifiTheme {
    int background = 0xFF05070C, text = 0xFFF2F5F8, muted = 0x9EF2F5F8, line = 0x1FFFFFFF;
    int good = 0xFF4ADE80, warn = 0xFFFFB454, bad = 0xFFFF5A5F, focus = 0xFFFFFFFF;
    boolean buttonIcons = true, focusGrow = true;

    static final String FILE = "theme.json";

    static WifiTheme load(Context ctx) {
        WifiTheme t = new WifiTheme();
        File dir = ctx.getExternalFilesDir(null);
        File f = dir != null ? new File(dir, FILE) : null;
        if (f == null || !f.isFile() || f.length() > 16 * 1024) return t;
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) f.length()];
            int n = 0;
            while (n < buf.length) {
                int r = in.read(buf, n, buf.length - n);
                if (r < 0) break;
                n += r;
            }
            JSONObject o = new JSONObject(new String(buf, 0, n, StandardCharsets.UTF_8));
            t.background = color(o, "background", t.background);
            t.text = color(o, "text", t.text);
            t.muted = color(o, "muted", t.muted);
            t.line = color(o, "line", t.line);
            t.good = color(o, "good", t.good);
            t.warn = color(o, "warn", t.warn);
            t.bad = color(o, "bad", t.bad);
            t.focus = color(o, "focus", t.focus);
            t.buttonIcons = o.optBoolean("button_icons", t.buttonIcons);
            t.focusGrow = o.optBoolean("focus_grow", t.focusGrow);
        } catch (Exception e) {
            Log.w("WifiTheme", "ignoring " + f + ": " + e.getMessage());
        }
        return t;
    }

    private static int color(JSONObject o, String key, int fallback) {
        String v = o.optString(key, "").trim();
        if (v.isEmpty()) return fallback;
        try {
            int c = Color.parseColor(v);
            // #RRGGBB comes back opaque already; keep an explicit #AARRGGBB as given.
            return c;
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
