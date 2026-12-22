package com.gathin.tvhome;

import android.graphics.Color;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What a device on an HDMI port looks like on Home: its name, a glyph and a brand colour, worked out from what the
 * device says about itself over HDMI-CEC. Three hash tables, tried in this order (each lookup is O(1) per word):
 * <ol>
 * <li>{@link #NAMES}: a word in the device's CEC name ("XBOX", "PS5", "Fire TV Stick"). Most devices put the product
 * in the name, so this is the most accurate and the only one that tells a PlayStation from a Blu-ray player.</li>
 * <li>{@link #VENDORS}: the CEC vendor id, an IEEE OUI. It names the maker, so it gives the colour for devices with a
 * bland name ("Playback 1"). Ids marked "observed" were read from a real TV; the rest are the ones libcec publishes
 * and have not been checked on hardware here.</li>
 * <li>{@link #TYPES}: the CEC device type (tuner, playback), for a device that says nothing else.</li>
 * </ol>
 * Adding a brand is one line in a table.
 */
final class DeviceCatalog {
    private DeviceCatalog() { }

    /** CEC device types, as the launcher uses them (from the logical address when the TV does not say). */
    static final int TV = 0, RECORDER = 1, TUNER = 3, PLAYBACK = 4, AUDIO = 5, UNKNOWN = -1;

    static final class Look {
        final String name, glyph;
        /** The brand colour as it should appear on the black home screen (the tile outline). */
        final int brand;

        Look(String name, String glyph, int brand) {
            this.name = name;
            this.glyph = glyph;
            this.brand = brand;
        }

        /** The tile's fill: the colour that InputTiles.glow lifts back to the brand colour. */
        int fill() {
            return fillFor(brand);
        }
    }

    /** The tile fill whose InputTiles.glow is this colour. */
    static int fillFor(int brand) {
        float[] hsv = new float[3];
        Color.colorToHSV(brand, hsv);
        hsv[2] = Math.max(0.25f, Math.min(1f, (hsv[2] - 0.45f) / 0.55f));
        return Color.HSVToColor(hsv);
    }

    /** The maker for a CEC vendor id, or null when it is not in the table. */
    static String makerOf(int vendor) {
        Look l = VENDORS.get(vendor);
        return l == null ? null : l.name;
    }

    private static final Map<String, Look> NAMES = new HashMap<>();
    private static final Map<Integer, Look> VENDORS = new HashMap<>();
    private static final Map<Integer, Look> TYPES = new HashMap<>();

    private static void name(Look look, String... words) {
        for (String w : words) NAMES.put(w, look);
    }

    static {
        // ---- consoles
        name(new Look("Xbox", "gamepad", 0xFF1FB82E), "xbox", "xboxone", "xboxseries", "xboxseriesx", "xboxseriess");
        name(new Look("PlayStation 5", "gamepad", 0xFF2F8CFF), "ps5", "playstation5");
        name(new Look("PlayStation 4", "gamepad", 0xFF2F8CFF), "ps4", "playstation4");
        name(new Look("PlayStation 3", "gamepad", 0xFF2F8CFF), "ps3", "playstation3");
        name(new Look("PlayStation", "gamepad", 0xFF2F8CFF), "playstation", "ps2");
        name(new Look("Switch 2", "gamepad", 0xFFFF3B4E), "switch2", "nintendoswitch2");
        name(new Look("Nintendo Switch", "gamepad", 0xFFFF3B4E), "switch", "nintendo", "nintendoswitch", "wiiu", "wii");
        name(new Look("Steam Deck", "gamepad", 0xFF66C0F4), "steamdeck", "steam");
        // ---- streaming sticks and boxes
        name(new Look("Fire TV", "stick", 0xFFFF9900), "firetv", "fire", "amazon", "firetvstick", "aftmm", "afts");
        name(new Look("Chromecast", "stick", 0xFF4A90FF), "chromecast", "chromecastwithgoogletv", "googletv", "googlecast");
        name(new Look("Android TV", "stick", 0xFF3DDC84), "androidtv", "androidbox", "tvbox");
        name(new Look("Roku", "stick", 0xFFB070E8), "roku", "rokuultra", "rokustick");
        name(new Look("Apple TV", "tower", 0xFFC7CDD6), "appletv", "apple");
        name(new Look("Shield", "tower", 0xFF76B900), "shield", "nvidiashield", "nvidia");
        // A Mi TV Stick reports itself as "MiBox" over CEC (read from one), so that name means the stick.
        name(new Look("MiTV Stick", "stick", 0xFFFF6900), "mitv", "mistick", "mitvstick", "xiaomi", "mibox");
        name(new Look("Kodi", "tower", 0xFF17B2E7), "kodi", "libreelec", "osmc", "coreelec", "raspberrypi", "pulseeight", "pulse8");
        // ---- set-top boxes and players
        name(new Look("Virgin Media TV", "tv", 0xFFD9263F), "virgin", "virginmedia", "virgintv");
        name(new Look("Sky", "tv", 0xFF2F9BFF), "sky", "skyq", "skyglass", "skystream");
        name(new Look("BT TV", "tv", 0xFFA24BFF), "bt", "btvision", "bttv");
        name(new Look("TiVo", "tv", 0xFF47B6D6), "tivo");
        name(new Look("Freeview", "tv", 0xFF7BC043), "freeview", "freesat", "youview", "humax");
        name(new Look("Blu-ray", "tower", 0xFF8892A6), "bluray", "bdp", "bd", "dvd", "ultrahd");
    }

    static {
        // IEEE OUIs. "observed": read from a real TV in this repo's owner's home; the others are libcec's published list.
        VENDORS.put(0x080046, new Look("Sony", "tower", 0xFF8FA3C9));        // observed (the TV and its soundbar)
        VENDORS.put(0x0003FF, new Look("Xbox", "gamepad", 0xFF1FB82E));      // observed (an Xbox reports 1023)
        VENDORS.put(0x0000F0, new Look("Samsung", "tower", 0xFF4466FF));
        VENDORS.put(0x00E091, new Look("LG", "tower", 0xFFD4285A));
        VENDORS.put(0x00903E, new Look("Philips", "tower", 0xFF2E8BFF));
        VENDORS.put(0x008045, new Look("Panasonic", "tower", 0xFF3F7BFF));
        VENDORS.put(0x08001F, new Look("Sharp", "tower", 0xFFE5322D));
        VENDORS.put(0x000039, new Look("Toshiba", "tower", 0xFFE60012));
        VENDORS.put(0x000CE7, new Look("Toshiba", "tower", 0xFFE60012));
        VENDORS.put(0x0010FA, new Look("Apple TV", "tower", 0xFFC7CDD6));
        VENDORS.put(0x001A11, new Look("Google", "stick", 0xFF4A90FF));
        VENDORS.put(0x001582, new Look("Kodi", "tower", 0xFF17B2E7));         // Pulse-Eight
        VENDORS.put(0x6B746D, new Look("Vizio", "tower", 0xFF3F8CFF));
        VENDORS.put(0x000982, new Look("Loewe", "tower", 0xFFC0C7D1));
        VENDORS.put(0x000CB8, new Look("Medion", "tower", 0xFF3FA9F5));
        VENDORS.put(0x002467, new Look("AOC", "tower", 0xFFE5322D));
        VENDORS.put(0x0020C7, new Look("Akai", "tower", 0xFFE5322D));
        VENDORS.put(0x00E036, new Look("Daewoo", "tower", 0xFF3F7BFF));
        VENDORS.put(0x8065E9, new Look("BenQ", "tower", 0xFF7B3FE4));
        VENDORS.put(0x18C086, new Look("Set-top box", "tv", 0xFF8892A6));    // Broadcom, inside many boxes
    }

    static {
        TYPES.put(TUNER, new Look("Set-top box", "tv", 0xFF8892A6));
        TYPES.put(RECORDER, new Look("Recorder", "tv", 0xFF8892A6));
        TYPES.put(PLAYBACK, new Look("Player", "tower", 0xFF9AA3B2));
        TYPES.put(UNKNOWN, new Look("HDMI device", "tower", 0xFF9AA3B2));
    }

    /**
     * The look for a device. {@code cecName} is what the device calls itself ("XBOX", "Virgin TV"); it is shown as it
     * is when no table knows the product, and the catalog name replaces it when one does ("PS5" becomes "PlayStation 5").
     */
    static Look lookup(String cecName, int vendor, int type) {
        String clean = cecName == null ? "" : cecName.trim();
        Look hit = null;
        // Words first ("Fire TV Stick" -> fire, tv, stick, firetv, fire tv stick as a whole too), then the whole name.
        String squashed = squash(clean);
        hit = NAMES.get(squashed);
        if (hit == null) {
            for (String word : clean.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
                if (word.isEmpty()) continue;
                hit = NAMES.get(word);
                if (hit != null) break;
            }
        }
        if (hit == null && squashed.length() > 3) {
            // "Xbox One X" style names: any key that begins the name.
            for (Map.Entry<String, Look> e : NAMES.entrySet()) {
                if (e.getKey().length() > 3 && squashed.startsWith(e.getKey())) {
                    hit = e.getValue();
                    break;
                }
            }
        }
        if (hit != null) return hit;
        Look byVendor = VENDORS.get(vendor);
        Look byType = TYPES.containsKey(type) ? TYPES.get(type) : TYPES.get(UNKNOWN);
        // The device's own name when it gave one, with the maker's colour (or the type's) and the type's glyph.
        String shown = clean.isEmpty() ? (byVendor != null ? byVendor.name : byType.name) : pretty(clean);
        String glyph = byVendor != null && type != TUNER ? (byVendor.glyph.equals("tower") ? byType.glyph : byVendor.glyph) : byType.glyph;
        int colour = byVendor != null ? byVendor.brand : byType.brand;
        return new Look(shown, glyph, colour);
    }

    /** Catalog looks whose devices run Android and take the TV's remote over HDMI-CEC. */
    private static final java.util.Set<String> ANDROID_LOOKS = new java.util.HashSet<>(
            java.util.Arrays.asList("MiTV Stick", "Android TV", "Chromecast", "Google", "Shield", "Fire TV"));

    /**
     * True for an Android TV stick or box (Mi TV Stick, Chromecast with Google TV, Shield, Fire TV...): a playback
     * device that answered over CEC and that the catalog knows as an Android product. Consoles, set-top boxes,
     * soundbars and non-Android streamers (Roku, Apple TV) are not: the TV remote does not drive an Android UI there.
     */
    static boolean isAndroidStick(String cecName, int vendor, int type) {
        if (type != PLAYBACK) return false;
        return ANDROID_LOOKS.contains(lookup(cecName, vendor, type).name);
    }

    /** Lower case letters and digits only: "Fire TV-Stick" -> "firetvstick". */
    private static String squash(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** CEC names are often all capitals ("HT-SF150"): title-case a name that has no lower case letters and no digits. */
    private static String pretty(String name) {
        boolean shout = name.equals(name.toUpperCase(Locale.ROOT)) && !name.matches(".*\\d.*");
        if (!shout) return name;
        StringBuilder out = new StringBuilder();
        for (String part : name.toLowerCase(Locale.ROOT).split(" ")) {
            if (part.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }
}
