package com.gathin.tvwifi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NetRulesTest {
    @Test public void defaultNetworkDecidesWhenItIsPlain() {
        assertEquals(NetRules.ETHERNET, NetRules.choose(true, false, true, true));
        assertEquals(NetRules.WIFI, NetRules.choose(false, true, true, true));
    }

    @Test public void vpnOrNoDefaultPrefersTheCable() {
        assertEquals(NetRules.ETHERNET, NetRules.choose(false, false, true, true));
        assertEquals(NetRules.WIFI, NetRules.choose(false, false, false, true));
        assertEquals(NetRules.NONE, NetRules.choose(false, false, false, false));
    }

    @Test public void staleDefaultDoesNotWinOverWhatIsUp() {
        // Default still says Ethernet for a moment after the cable is pulled.
        assertEquals(NetRules.WIFI, NetRules.choose(true, false, false, true));
        assertEquals(NetRules.NONE, NetRules.choose(false, true, false, false));
    }

    @Test public void ethernetSpeed() {
        assertEquals(1000, NetRules.parseSpeed("1000\n"));
        assertEquals(100, NetRules.parseSpeed(" 100 "));
        assertEquals(-1, NetRules.parseSpeed("-1"));
        assertEquals(-1, NetRules.parseSpeed(""));
        assertEquals(-1, NetRules.parseSpeed(null));
        assertEquals(-1, NetRules.parseSpeed("unknown"));
        assertEquals(-1, NetRules.parseSpeed("4294967295"));
    }

    @Test public void speedText() {
        assertEquals("", NetRules.speedText(-1));
        assertEquals("100 Mbps", NetRules.speedText(100));
        assertEquals("1 Gbps", NetRules.speedText(1000));
        assertEquals("2.5 Gbps", NetRules.speedText(2500));
    }

    @Test public void macAddress() {
        assertTrue(NetRules.realMac("a4:5e:60:c1:22:0f\n"));
        assertFalse(NetRules.realMac("02:00:00:00:00:00"));
        assertFalse(NetRules.realMac("00:00:00:00:00:00"));
        assertFalse(NetRules.realMac(""));
        assertFalse(NetRules.realMac(null));
    }

    @Test public void tvScreensGetTheTvLayout() {
        assertFalse(NetRules.compact(1920, 1080, 2f));      // 1080p TV, 960 x 540 dp
        assertFalse(NetRules.compact(3840, 2160, 4f));      // 4K TV
        assertFalse(NetRules.compact(1280, 720, 1.33f));    // 720p stick, 962 x 541 dp
        assertFalse(NetRules.compact(2560, 1600, 2f));      // tablet on its side
    }

    @Test public void phonesGetTheOneColumnLayout() {
        assertTrue(NetRules.compact(1080, 2400, 2.625f));   // phone upright
        assertTrue(NetRules.compact(2400, 1080, 2.625f));   // phone on its side: 411 dp tall
        assertTrue(NetRules.compact(1600, 2560, 2f));       // tablet upright
    }

    @Test public void scale() {
        assertEquals(1f, NetRules.scale(false, 1920, 1080), 1e-6);
        assertEquals(2f, NetRules.scale(false, 3840, 2160), 1e-6);
        assertEquals(1f, NetRules.scale(false, 2520, 1080), 1e-6);  // wider than 16:9: fit the height
        assertEquals(1.5f, NetRules.scale(true, 1080, 2400), 1e-6);
        assertEquals(1.5f, NetRules.scale(true, 2400, 1080), 1e-6);  // same text size on its side
    }
}
