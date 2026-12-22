package com.gathin.tvhome;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hears HDMI-CEC messages from the devices the moment they are sent, so Home can show a device switched on or off at
 * the device without waiting for the TV to find out.
 *
 * Why: Android's CEC service only updates a device's power state when the device answers a status poll, and it polls
 * once a minute. A device that is switched off tells the TV at once (an Xbox sends "Inactive Source"), but the TV keeps
 * showing it on until the next poll: up to 60 seconds. The messages are written to the system log by HdmiCecController,
 * which an app can read with android.permission.READ_LOGS. That permission is not grantable by the user: it is given
 * once over ADB (<code>pm grant com.gathin.tvhome android.permission.READ_LOGS</code>). Without it the log holds only
 * this app's own lines, no event arrives, and Home falls back to its few-second rescan, so nothing breaks.
 *
 * Only two messages are used, both from a device to everyone:
 * <ul>
 * <li>Inactive Source ("I am no longer the picture"), sent as a device switches off or goes to standby;</li>
 * <li>Active Source ("I am the picture"), sent as it wakes up or the person starts it.</li>
 * </ul>
 * Home treats them as hints (see MainActivity.applyCecHints) that the TV's own state replaces as soon as the TV learns
 * the same thing, and only while Home is on screen: a device also stops being the active source when the TV switches
 * to another input, and that is not a power change.
 */
final class CecEvents {
    interface Listener {
        /** A CEC message from the device at this logical address (main thread). */
        void onDeviceMessage(int logicalAddress, boolean active);
    }

    private static final String TAG = "CecEvents";
    /** "I/HdmiCecController( 2224): [R]:<InActive Source> 40:9D:20:00": a message received from a device. */
    private static final Pattern LINE = Pattern.compile("\\[R\\]:<(InActive Source|Active Source)> ([0-9A-F])([0-9A-F]):");

    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private Process process;
    private Thread thread;

    CecEvents(Listener listener) {
        this.listener = listener;
    }

    void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::read, "cec-events");
        thread.setDaemon(true);
        thread.start();
    }

    void stop() {
        running = false;
        Process p = process;
        if (p != null) p.destroy();
        process = null;
        thread = null;
    }

    private void read() {
        try {
            // -T 1: nothing from before now, only what comes next. *:S silences every other tag.
            Process p = new ProcessBuilder("logcat", "-b", "system", "-v", "brief", "-T", "1", "HdmiCecController:I", "*:S")
                    .redirectErrorStream(true).start();
            process = p;
            try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while (running && (line = in.readLine()) != null) {
                    Matcher m = LINE.matcher(line);
                    if (!m.find()) continue;
                    final boolean active = "Active Source".equals(m.group(1));
                    final int from = Integer.parseInt(m.group(2), 16);
                    // From the TV itself (0) or a broadcast sender: not a device.
                    if (from == 0 || from == 15) continue;
                    main.post(() -> {
                        if (running) listener.onDeviceMessage(from, active);
                    });
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "cannot read CEC messages: " + e);
        } finally {
            Process p = process;
            if (p != null) p.destroy();
        }
    }
}
