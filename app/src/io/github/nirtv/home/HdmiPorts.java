package io.github.nirtv.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The TV's HDMI sockets that have something in them, and what is known about each. A box cannot see the other sockets of its TV. It
 * learns about them from devices that speak HDMI-CEC, and, once paired, from a Hisense TV itself.
 */
final class HdmiPorts {
    static final class Port {
        final int number;
        /** What the TV calls it over the network, null when it was not asked. */
        String id;
        /** Empty when unknown. */
        String device = "";
        /** Null when unknown. */
        Boolean on;
        /** Whether this box is in it. */
        boolean own;
        /** Whether the device was met on the HDMI-CEC network, and so may take the screen when asked. */
        boolean speaks;

        Port(int number) {
            this.number = number;
        }
    }

    interface Listener {
        void onPorts(List<Port> ports);
    }

    /** What was in a socket, what the person wrote for it, and whether they took it off the home screen. */
    private static final String NAME = "name ";
    private static final String ADDED = "added ";
    private static final String HIDDEN = "hidden ";
    /** The socket that this box was in last. */
    private static final String OWN = "own";
    private static final long KEEP_MS = 5000;
    /** The box asks the other devices one by one after waking, which takes about this long. */
    private static final long MEETING_MS = 40000;

    private final Context context;
    private final SharedPreferences prefs;
    private List<Port> ports = new ArrayList<>();
    private long readAt = -KEEP_MS;
    private boolean reading;

    HdmiPorts(Context context) {
        this.context = context.getApplicationContext();
        prefs = context.getSharedPreferences("hdmi", Context.MODE_PRIVATE);
    }

    /** What was known last. Empty when this box is not in a socket that it can tell. */
    List<Port> ports() {
        return ports;
    }

    /** How long to wait before asking again, 0 when nothing more is expected. */
    long untilMet(long sinceWaking) {
        return sinceWaking < MEETING_MS ? MEETING_MS - sinceWaking + 1000 : 0;
    }

    /** After standby nothing that was known before counts. */
    void forget() {
        for (Port port : ports) {
            port.on = port.own ? Boolean.TRUE : null;
        }
        readAt = -KEEP_MS;
    }

    void read(final Listener listener) {
        if (reading || SystemClock.elapsedRealtime() - readAt < KEEP_MS) {
            return;
        }
        reading = true;
        TvLink.get(context).devices(new TvLink.DevicesCallback() {
            @Override
            public void done(final CecDevices devices) {
                final TvInputs tv = TvInputs.get(context);
                if (tv.known().isEmpty()) {
                    finish(devices, new ArrayList<HisenseTv.Input>(), listener);
                    return;
                }
                tv.peek(new TvInputs.ListCallback() {
                    @Override
                    public void done(List<HisenseTv.Input> inputs) {
                        finish(devices, inputs, listener);
                    }
                });
            }
        });
    }

    private void finish(CecDevices devices, List<HisenseTv.Input> inputs, Listener listener) {
        reading = false;
        readAt = SystemClock.elapsedRealtime();
        ports = merge(devices, inputs, TvInputs.get(context).own());
        listener.onPorts(ports);
    }

    /**
     * Only sockets with something in them: this box, what answers now, what was there before and may be off,
     * and what the person added.
     *
     * @param devices null when the box's own link is off
     */
    private List<Port> merge(CecDevices devices, List<HisenseTv.Input> inputs, String ownId) {
        TreeMap<Integer, Port> found = new TreeMap<>();
        SharedPreferences.Editor names = prefs.edit();
        int own = devices == null ? 0 : devices.own;
        for (HisenseTv.Input input : inputs) {
            if (input.port > 0) {
                Port port = new Port(input.port);
                port.id = input.id;
                port.device = input.device;
                port.on = input.signal;
                port.own = own > 0 ? input.port == own : input.id.equals(ownId);
                if (port.own || port.on != null && port.on || prefs.contains(NAME + port.number)) {
                    found.put(port.number, port);
                    names.putString(NAME + port.number, port.device);
                }
            }
        }
        if (own > 0 && !found.containsKey(own)) {
            found.put(own, new Port(own));
            found.get(own).own = true;
        }
        if (devices != null) {
            for (CecDevices.Device device : devices.all()) {
                if (device.port == 0 || device.port == own) {
                    continue;
                }
                Port port = found.get(device.port);
                if (port == null) {
                    port = new Port(device.port);
                    found.put(device.port, port);
                }
                port.speaks = true;
                port.device = device.name.isEmpty() ? port.device : device.name;
                port.on = port.on == null ? device.on : port.on;
                names.putString(NAME + port.number, port.device);
            }
        }
        for (int number : remembered(prefs)) {
            String name = prefs.getString(NAME + number, "");
            Port port = found.get(number);
            boolean added = prefs.contains(ADDED + number);
            if (port == null && (added || !found.isEmpty() && !moved(name, found))) {
                // Not answering now can mean off, unplugged, or not asked yet.
                port = new Port(number);
                found.put(number, port);
            } else if (port == null) {
                if (!found.isEmpty()) {
                    names.remove(NAME + number);
                }
                continue;
            }
            // What the person wrote goes before what a device calls itself.
            port.device = added ? prefs.getString(ADDED + number, "")
                    : port.device.isEmpty() ? name : port.device;
        }
        List<Port> shown = new ArrayList<>();
        for (Port port : found.values()) {
            if (port.own) {
                port.device = "הסטרימר";
                port.on = true;
                names.remove(NAME + port.number).remove(ADDED + port.number);
            }
            if (!prefs.getBoolean(HIDDEN + port.number, false)) {
                shown.add(port);
            }
        }
        if (own > 0) {
            names.putInt(OWN, own);
        }
        names.apply();
        return shown;
    }

    /** Whether a device that was in one socket is in another one now. */
    private static boolean moved(String name, Map<Integer, Port> found) {
        for (Port port : found.values()) {
            if (!name.isEmpty() && port.device.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** The sockets that had something in them, or that the person added, without this box. */
    private static List<Integer> remembered(SharedPreferences prefs) {
        TreeSet<Integer> numbers = new TreeSet<>();
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith(NAME) || key.startsWith(ADDED)) {
                numbers.add(Integer.parseInt(key.substring(key.indexOf(' ') + 1)));
            }
        }
        return new ArrayList<>(numbers);
    }

    /** For the settings: every socket but this box's, also those that are hidden. */
    static List<Port> choices(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("hdmi", Context.MODE_PRIVATE);
        List<Port> ports = new ArrayList<>();
        for (int number : remembered(prefs)) {
            Port port = new Port(number);
            port.device = prefs.getString(ADDED + number, prefs.getString(NAME + number, ""));
            ports.add(port);
        }
        return ports;
    }

    /** The socket of this box as far as known, 0 when it is not. */
    static int own(Context context) {
        return context.getSharedPreferences("hdmi", Context.MODE_PRIVATE).getInt(OWN, 0);
    }

    static boolean isShown(Context context, int number) {
        return !context.getSharedPreferences("hdmi", Context.MODE_PRIVATE).getBoolean(HIDDEN + number, false);
    }

    static void show(Context context, int number, boolean show) {
        SharedPreferences.Editor edit = context.getSharedPreferences("hdmi", Context.MODE_PRIVATE).edit();
        (show ? edit.remove(HIDDEN + number) : edit.putBoolean(HIDDEN + number, true)).apply();
    }

    /** Adds a socket whose device the box cannot meet by itself, or gives one another name. */
    static void add(Context context, int number, String name) {
        context.getSharedPreferences("hdmi", Context.MODE_PRIVATE).edit()
                .putString(ADDED + number, name).remove(HIDDEN + number).apply();
    }
}
