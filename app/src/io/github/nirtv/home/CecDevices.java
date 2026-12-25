package io.github.nirtv.home;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The devices that the box met on the HDMI-CEC network, out of the system's own log. The box asks them
 * for their state only when it wakes, and later hears only from one that takes the screen. So one that was
 * off is off until it is heard, as long as the box stays awake to hear it. One that was on may have gone off
 * without a word, and counts only for a while after it was last on the screen.
 */
final class CecDevices {
    static final class Device {
        /** The TV's socket that it is connected to, 0 when it is behind another device or unknown. */
        int port;
        String name = "";
        /** Null when nothing recent tells. */
        Boolean on;
    }

    private static final long FRESH_MS = 15 * 60000;
    private static final Pattern DEVICE = Pattern.compile(
            "^\\s*CEC: logical_address: 0x([0-9A-Fa-f]{2}) .*display_name: (.*?) ?power_status: .*physical_address: 0x([0-9A-Fa-f]{4})");
    private static final Pattern HEARD = Pattern.compile(
            "\\[R\\] time=(\\S+ \\S+) message=<[^>]*> ([0-9A-Fa-f])[0-9A-Fa-f]:(90:([0-9A-Fa-f]{2})|82:)");
    /** Another picture is on the screen: a device takes it, the TV moves to one, or a device gives it up. */
    private static final Pattern MOVED = Pattern.compile(
            "\\[[RS]\\] time=(\\S+ \\S+) message=<[^>]*> ([0-9A-Fa-f])[0-9A-Fa-f]:(82|86|80|9D)(?::|\\b)");
    private static final Pattern OWN = Pattern.compile("mDeviceInfo:.*physical_address: 0x([0-9A-Fa-f]{4})");

    /** By their number on the HDMI-CEC network. The TV is 0. */
    private final Map<Integer, Device> devices = new HashMap<>();
    /** The TV's socket that this box is in, 0 when unknown. */
    int own;
    private final long now;
    private final long awakeSince;
    /** The one that took the screen last, null when something else is there since. */
    private Device onScreen;

    CecDevices(long now, long awakeSince) {
        this.now = now;
        this.awakeSince = awakeSince;
    }

    /** One line of "dumpsys hdmi_control", in their order there. */
    void line(String line) {
        Matcher m = OWN.matcher(line);
        if (m.find()) {
            own = port(m.group(1));
            return;
        }
        m = DEVICE.matcher(line);
        if (m.find()) {
            Device device = new Device();
            device.name = m.group(2).trim();
            device.port = port(m.group(3));
            devices.put(Integer.parseInt(m.group(1), 16), device);
            return;
        }
        m = MOVED.matcher(line);
        if (m.find() && onScreen != null && devices.get(Integer.parseInt(m.group(2), 16)) != onScreen) {
            // Until now it was on, perhaps for hours.
            onScreen.on = counts(m.group(1), true) ? Boolean.TRUE : null;
            onScreen = null;
        }
        m = HEARD.matcher(line);
        if (m.find()) {
            Device device = devices.get(Integer.parseInt(m.group(2), 16));
            if (device != null) {
                // On and turning on, against standby and going to it. A device that takes the screen is on.
                int state = m.group(4) == null ? 0 : Integer.parseInt(m.group(4), 16);
                boolean on = state == 0 || state == 2;
                device.on = counts(m.group(1), on) ? (Boolean) on : null;
                if (m.group(4) == null) {
                    onScreen = device;
                } else if (!on && device == onScreen) {
                    onScreen = null;
                }
            }
        }
    }

    private boolean counts(String time, boolean on) {
        try {
            long at = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(time).getTime();
            return at < now + 60000 && (now - at < FRESH_MS || !on && at >= awakeSince);
        } catch (ParseException e) {
            return false;
        }
    }

    private static int port(String address) {
        // 1000 is a device in the first socket. 1100 is one behind it, and FFFF is none.
        return address.endsWith("000") ? Integer.parseInt(address.substring(0, 1), 16) : 0;
    }

    Collection<Device> all() {
        return devices.values();
    }
}
