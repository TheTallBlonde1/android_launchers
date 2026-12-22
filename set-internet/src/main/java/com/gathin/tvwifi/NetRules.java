package com.gathin.tvwifi;

import java.util.Locale;

/**
 * The decisions behind the network screen that need no Android classes, so plain JUnit can check them
 * (src/test/.../NetRulesTest.java): which connection the screen shows, how Ethernet's speed reads, and which of the two
 * layouts fits the display.
 */
final class NetRules {
    private NetRules() { }

    static final int NONE = 0, WIFI = 1, ETHERNET = 2;

    /**
     * The connection the screen is about. Android's default network decides when it is plainly Wi-Fi or Ethernet. While
     * a VPN is the default (its transports may not name the link under it) or nothing is default yet, a live cable wins
     * over Wi-Fi, because Android prefers Ethernet whenever both are up.
     */
    static int choose(boolean defaultIsEthernet, boolean defaultIsWifi, boolean ethernetUp, boolean wifiUp) {
        if (defaultIsEthernet && ethernetUp) return ETHERNET;
        if (defaultIsWifi && wifiUp) return WIFI;
        if (ethernetUp) return ETHERNET;
        if (wifiUp) return WIFI;
        return NONE;
    }

    /**
     * Ethernet link speed from /sys/class/net/&lt;iface&gt;/speed: a number of Mbps. The kernel reports -1 (or the
     * read fails) while the cable is out or the driver does not say; those come back as -1.
     */
    static int parseSpeed(String sysfs) {
        if (sysfs == null) return -1;
        try {
            int v = Integer.parseInt(sysfs.trim());
            return v > 0 && v < 1_000_000 ? v : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** "100 Mbps", "1 Gbps", "2.5 Gbps"; empty when unknown. */
    static String speedText(int mbps) {
        if (mbps <= 0) return "";
        if (mbps < 1000) return mbps + " Mbps";
        if (mbps % 1000 == 0) return (mbps / 1000) + " Gbps";
        return String.format(Locale.ROOT, "%.1f Gbps", mbps / 1000.0);
    }

    /** A MAC address worth showing: six hex pairs, not the all-zero placeholder Android hands apps instead. */
    static boolean realMac(String mac) {
        if (mac == null) return false;
        String m = mac.trim().toLowerCase(Locale.ROOT);
        return m.matches("([0-9a-f]{2}:){5}[0-9a-f]{2}") && !m.equals("00:00:00:00:00:00") && !m.equals("02:00:00:00:00:00");
    }

    // ------------------------------------------------------------------ layout

    /** Width of the TV design in its own units; everything on the TV layout is placed on a 1920 x 1080 mock. */
    static final float TV_W = 1920f, TV_H = 1080f;
    /** Width of the one-column (phone) design in its own units. */
    static final float COMPACT_W = 720f;

    /**
     * The one-column layout for a portrait screen or a small one (a phone on its side). The TV layout needs a wide
     * screen at least 480 dp tall: TVs report 540 dp or more, tablets in landscape too.
     */
    static boolean compact(int widthPx, int heightPx, float density) {
        if (widthPx <= 0 || heightPx <= 0) return false;
        float d = density > 0 ? density : 1f;
        float wDp = widthPx / d, hDp = heightPx / d;
        return wDp < hDp * 1.2f || Math.min(wDp, hDp) < 480f;
    }

    /**
     * Pixels per design unit. TV: the 16:9 mock fitted inside the screen (the same as width / 1920 on a 16:9 TV). Compact:
     * the column is 720 units across the screen's short side, so a phone on its side keeps the same text size.
     */
    static float scale(boolean compact, int widthPx, int heightPx) {
        if (compact) return Math.min(widthPx, heightPx) / COMPACT_W;
        return Math.min(widthPx / TV_W, heightPx / TV_H);
    }
}
