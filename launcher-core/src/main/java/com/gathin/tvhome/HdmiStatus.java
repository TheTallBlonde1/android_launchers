package com.gathin.tvhome;

import android.content.Context;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the TV knows about an HDMI port and the device on it, from Android's TvInputManager (public API, no permission):
 * <ul>
 * <li>{@link #cable}: something is connected to the port (INPUT_STATE_DISCONNECTED when nothing is there).</li>
 * <li>{@link #power}: ON or STANDBY, for a device that speaks HDMI-CEC. Android makes one more input for each CEC
 * device (Sony: <code>HDMI&lt;physical address&gt;&lt;logical address&gt;</code>, e.g. HDMI100003 for the box on HDMI 1)
 * and its state follows the device's power. A device with CEC off has no such input: its power is {@link #UNKNOWN}
 * and nothing is guessed.</li>
 * <li>{@link #name}, {@link #vendor}, {@link #type}: how the device describes itself over CEC (its OSD name, IEEE
 * vendor id, and device type), for {@link DeviceCatalog}.</li>
 * </ul>
 * There is deliberately no "live picture" value: the TV reports a signal only for the input being shown.
 */
final class HdmiStatus {
    static final int ON = 0, STANDBY = 1, UNKNOWN = -1;

    /** An input id ending in HW&lt;n&gt;: hardware id n is HDMI port n-1 on this TV family. */
    private static final Pattern HARDWARE = Pattern.compile("/HW(\\d+)$");
    /** A CEC device input: HDMI, the physical address (4 digits, 1000 = a device straight on port 1), the logical address. */
    private static final Pattern CEC_DEVICE = Pattern.compile("/HDMI(\\d)000(\\d{2})$");

    final boolean cable;
    final int power;
    /** The device's own name, or "" without CEC. */
    final String name;
    /** The CEC vendor id, or -1 when the TV does not say. */
    final int vendor;
    /** DeviceCatalog.TV / TUNER / PLAYBACK / AUDIO..., or UNKNOWN without CEC. */
    final int type;
    /** The port's own input id (the one a tile switches to). */
    final String portInputId;
    /** The port input's own TvInputManager state: 0 connected, 1 connected and in standby, 2 disconnected. */
    final int portState;
    /** The device's CEC logical address (3 tuner, 4 playback, 8 a second playback...), or -1 without CEC. */
    final int logical;

    HdmiStatus(boolean cable, int power, String name, int vendor, int type, String portInputId, int portState, int logical) {
        this.cable = cable;
        this.power = power;
        this.name = name == null ? "" : name;
        this.vendor = vendor;
        this.type = type;
        this.portInputId = portInputId;
        this.portState = portState;
        this.logical = logical;
    }

    boolean hasDevice() {
        return type != DeviceCatalog.UNKNOWN;
    }

    /** The HDMI port number (1 to 8) an input id stands for, or 0 when it is not a port input. */
    static int portOf(String inputId) {
        if (inputId == null) return 0;
        Matcher m = HARDWARE.matcher(inputId);
        if (!m.find()) return 0;
        int hw = Integer.parseInt(m.group(1));
        return hw >= 2 && hw <= 9 ? hw - 1 : 0;
    }

    /** CEC logical address to device type: 0 TV, 1/2/9 recorder, 3/6/7/10 tuner, 4/8/11 playback, 5 audio system. */
    static int typeOfLogical(int la) {
        switch (la) {
            case 0: return DeviceCatalog.TV;
            case 1: case 2: case 9: return DeviceCatalog.RECORDER;
            case 3: case 6: case 7: case 10: return DeviceCatalog.TUNER;
            case 4: case 8: case 11: return DeviceCatalog.PLAYBACK;
            case 5: return DeviceCatalog.AUDIO;
            default: return DeviceCatalog.UNKNOWN;
        }
    }

    /** Every HDMI port input on the TV, by input id, each with its CEC device when it has one. One pass, a few binder calls. */
    static Map<String, HdmiStatus> scan(Context ctx, TvInputManager tim) {
        Map<String, HdmiStatus> out = new HashMap<>();
        if (tim == null) return out;
        List<TvInputInfo> inputs = tim.getTvInputList();
        // The CEC children first, by port.
        Map<Integer, TvInputInfo> child = new HashMap<>();
        Map<Integer, Integer> logical = new HashMap<>();
        for (TvInputInfo info : inputs) {
            String id = info.getId();
            Matcher m = id == null ? null : CEC_DEVICE.matcher(id);
            if (m == null || !m.find()) continue;
            int port = Integer.parseInt(m.group(1));
            child.put(port, info);
            logical.put(port, Integer.parseInt(m.group(2)));
        }
        for (TvInputInfo info : inputs) {
            String id = info.getId();
            int port = portOf(id);
            if (port == 0 || !info.isPassthroughInput()) continue;
            boolean cable;
            int portState;
            try {
                portState = tim.getInputState(id);
                cable = portState != TvInputManager.INPUT_STATE_DISCONNECTED;
            } catch (RuntimeException e) {
                continue;
            }
            int power = UNKNOWN, vendor = -1, type = DeviceCatalog.UNKNOWN, la = -1;
            String name = "";
            TvInputInfo dev = child.get(port);
            if (dev != null) {
                try {
                    int state = tim.getInputState(dev.getId());
                    if (state == TvInputManager.INPUT_STATE_CONNECTED) power = ON;
                    else if (state == TvInputManager.INPUT_STATE_CONNECTED_STANDBY) power = STANDBY;
                } catch (RuntimeException ignored) {
                    // keep unknown
                }
                CharSequence label = dev.loadLabel(ctx);
                name = label == null ? "" : label.toString();
                vendor = vendorOf(dev);
                la = logical.get(port);
                type = typeOfLogical(la);
                cable = true;   // a device that answers CEC is plainly there, whatever the port's own state says
            }
            out.put(id, new HdmiStatus(cable, power, name, vendor, type, id, portState, la));
        }
        return out;
    }

    /**
     * The device's CEC vendor id. TvInputInfo.getHdmiDeviceInfo() is not in the public SDK, so it is asked for by
     * reflection and the answer is -1 where the TV does not allow it: the name and type still identify the device.
     */
    private static int vendorOf(TvInputInfo info) {
        try {
            Object device = TvInputInfo.class.getMethod("getHdmiDeviceInfo").invoke(info);
            if (device == null) return -1;
            return (Integer) device.getClass().getMethod("getVendorId").invoke(device);
        } catch (Throwable t) {
            return -1;
        }
    }

    /** The same status with a different power state (a hint from a CEC message, until the TV says the same). */
    HdmiStatus withPower(int newPower) {
        return new HdmiStatus(cable, newPower, name, vendor, type, portInputId, portState, logical);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof HdmiStatus)) return false;
        HdmiStatus s = (HdmiStatus) o;
        return s.cable == cable && s.power == power && s.portState == portState && s.vendor == vendor && s.type == type && s.name.equals(name);
    }

    @Override
    public int hashCode() {
        return ((cable ? 1 : 0) * 31 + power) * 31 + name.hashCode();
    }
}
