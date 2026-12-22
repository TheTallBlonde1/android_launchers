package com.gathin.tvwifi;

import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.net.Inet4Address;
import java.net.InetAddress;

/**
 * One reading of the device's networks: which one is in use (Wi-Fi, Ethernet or none) and its addresses, plus whether
 * the device has an Ethernet port at all. Needs only ACCESS_NETWORK_STATE. Wi-Fi's own details (signal, name, band)
 * still come from WifiManager in WifiActivity; this class covers what both links share and everything about the cable.
 */
final class Connection {
    /** NetRules.NONE, WIFI or ETHERNET: the link the screen is about. */
    int transport = NetRules.NONE;
    boolean wifiUp, ethernetUp;
    /** The device has an Ethernet port (or a USB adapter is plugged in): show the Ethernet row even with no cable. */
    boolean ethernetPresent;
    /** Addresses of one link; "—" when unknown. */
    static final class Addr {
        String ip = "—", gateway = "—", dns = "—";
    }

    /** The link in {@link #transport}, and the cable's own (filled whenever Ethernet is up, in use or not). */
    final Addr shown = new Addr(), eth = new Addr();
    /** Ethernet only: interface name, MAC address (empty if Android hides it), speed in Mbps (-1 unknown). */
    String ethIface = "", ethMac = "";
    int ethSpeed = -1;
    /** Ethernet only: the address was given by the router (DHCP) or typed in (static). Null when unknown. */
    Boolean ethDhcp;

    static Connection read(Context ctx, ConnectivityManager cm) {
        Connection c = new Connection();
        if (cm == null) return c;
        LinkProperties wifiLp = null, ethLp = null;
        boolean defEth = false, defWifi = false;
        Network active = null;
        try { active = cm.getActiveNetwork(); } catch (SecurityException ignored) { }
        Network[] all;
        try { all = cm.getAllNetworks(); } catch (SecurityException e) { all = new Network[0]; }
        for (Network n : all) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            if (nc == null || nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
            LinkProperties lp = cm.getLinkProperties(n);
            boolean hasAddr = lp != null && !lp.getLinkAddresses().isEmpty();
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                c.ethernetPresent = true;
                if (hasAddr) { c.ethernetUp = true; ethLp = lp; if (n.equals(active)) defEth = true; }
            } else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                if (hasAddr) { c.wifiUp = true; wifiLp = lp; if (n.equals(active)) defWifi = true; }
            }
        }
        c.transport = NetRules.choose(defEth, defWifi, c.ethernetUp, c.wifiUp);
        LinkProperties lp = c.transport == NetRules.ETHERNET ? ethLp : c.transport == NetRules.WIFI ? wifiLp : null;
        if (lp != null) fill(c.shown, lp);
        if (ethLp != null) fill(c.eth, ethLp);

        // The port: a live Ethernet network, the system's own flag, or an Ethernet-looking interface in /sys/class/net
        // (TVs often leave android.hardware.ethernet out of their feature list).
        String iface = ethLp != null && ethLp.getInterfaceName() != null ? ethLp.getInterfaceName() : findEthIface();
        if (!c.ethernetPresent) {
            c.ethernetPresent = !iface.isEmpty()
                    || ctx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_ETHERNET);
        }
        if (c.ethernetPresent) {
            c.ethIface = iface;
            if (!iface.isEmpty()) {
                if (c.ethernetUp) c.ethSpeed = NetRules.parseSpeed(readLine("/sys/class/net/" + iface + "/speed"));
                String mac = readLine("/sys/class/net/" + iface + "/address");
                c.ethMac = NetRules.realMac(mac) ? mac.trim().toUpperCase(java.util.Locale.ROOT) : "";
            }
            if (ethLp != null) c.ethDhcp = dhcp(ethLp);
        }
        return c;
    }

    boolean wired() { return transport == NetRules.ETHERNET; }

    private static void fill(Addr out, LinkProperties lp) {
        String ip = "—", gateway = "—";
        for (LinkAddress a : lp.getLinkAddresses()) {
            if (a.getAddress() instanceof Inet4Address) { ip = a.getAddress().getHostAddress(); break; }
        }
        if ("—".equals(ip)) {
            for (LinkAddress a : lp.getLinkAddresses()) {
                if (!a.getAddress().isLinkLocalAddress()) { ip = a.getAddress().getHostAddress(); break; }
            }
        }
        for (RouteInfo r : lp.getRoutes()) {
            if (r.isDefaultRoute() && r.getGateway() instanceof Inet4Address) { gateway = r.getGateway().getHostAddress(); break; }
        }
        StringBuilder d = new StringBuilder();
        for (InetAddress a : lp.getDnsServers()) { if (d.length() > 0) d.append(", "); d.append(a.getHostAddress()); }
        out.ip = ip;
        out.gateway = gateway;
        if (d.length() > 0) out.dns = d.toString();
    }

    /**
     * DHCP or static: Android 11 and later say it outright (getDhcpServerAddress). Older versions do not tell an app,
     * so the answer there is unknown (null) and the screen leaves the line out.
     */
    private static Boolean dhcp(LinkProperties lp) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            return lp.getDhcpServerAddress() != null;
        }
        return null;
    }

    private static String findEthIface() {
        for (String name : new String[]{"eth0", "eth1"}) {
            if (new File("/sys/class/net/" + name).exists()) return name;
        }
        return "";
    }

    private static String readLine(String path) {
        try (BufferedReader r = new BufferedReader(new FileReader(path))) {
            return r.readLine();
        } catch (Exception e) {
            return null;
        }
    }
}
