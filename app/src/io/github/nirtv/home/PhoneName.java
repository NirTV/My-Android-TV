package io.github.nirtv.home;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Answers "who is nirtv-xxxx.local?" on the home network (multicast DNS, RFC 6762), so that the icon
 * on the phone keeps working when the router gives the box a new address.
 */
final class PhoneName implements Closeable {
    private static final int PORT = 5353;
    private static final int TYPE_A = 1;
    private static final int TYPE_NSEC = 47;
    private static final int CLASS_IN = 1;
    private static final int CACHE_FLUSH = 0x8000;
    private static final int TTL_SECONDS = 120;
    private static final int RECHECK_MS = 60000;

    /** Each device has its own, for homes with more than one. */
    private final String name;
    private volatile boolean closed;
    private volatile MulticastSocket socket;

    PhoneName(String name) {
        this.name = name;
    }

    void start() {
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (!closed) {
                    try {
                        answerWhileAddressHolds();
                    } catch (IOException | RuntimeException e) {
                        pause();
                    }
                }
            }
        }, "phone-name");
        thread.setDaemon(true);
        thread.start();
    }

    private static void pause() {
        try {
            Thread.sleep(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void answerWhileAddressHolds() throws IOException {
        Inet4Address address = homeAddress();
        if (address == null) {
            pause();
            return;
        }
        InetAddress group = InetAddress.getByName("224.0.0.251");
        try (MulticastSocket s = new MulticastSocket(null)) {
            s.setReuseAddress(true);
            s.bind(new InetSocketAddress(PORT));
            NetworkInterface network = NetworkInterface.getByInetAddress(address);
            s.setNetworkInterface(network);
            s.joinGroup(new InetSocketAddress(group, PORT), network);
            s.setTimeToLive(255);
            s.setSoTimeout(RECHECK_MS);
            socket = s;
            byte[] announcement = response(0, address.getAddress());
            s.send(new DatagramPacket(announcement, announcement.length, group, PORT));
            long checked = System.nanoTime();
            byte[] buffer = new byte[9000];
            while (!closed) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    s.receive(packet);
                    if (asksForUs(buffer, packet.getLength())) {
                        // Replies go to the asker as well: many routers drop multicast to phones.
                        boolean plainDns = packet.getPort() != PORT;
                        int id = plainDns ? (buffer[0] & 0xff) << 8 | buffer[1] & 0xff : 0;
                        byte[] reply = response(id, address.getAddress());
                        s.send(new DatagramPacket(reply, reply.length, packet.getSocketAddress()));
                        if (!plainDns) {
                            s.send(new DatagramPacket(reply, reply.length, group, PORT));
                        }
                    }
                } catch (SocketTimeoutException e) {
                    // Quiet network. Fall through to the address check.
                }
                if (System.nanoTime() - checked > RECHECK_MS * 1000000L) {
                    checked = System.nanoTime();
                    if (!address.equals(homeAddress())) {
                        return;
                    }
                }
            }
        }
    }

    /** The box's address on the home network, or null when it is not connected. */
    static Inet4Address homeAddress() {
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                String name = network.getName();
                boolean home = name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("en");
                if (!home || !network.isUp()) {
                    continue;
                }
                for (InetAddress address : Collections.list(network.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLinkLocalAddress()) {
                        return (Inet4Address) address;
                    }
                }
            }
        } catch (IOException | NullPointerException e) {
            // Networking is still starting.
        }
        return null;
    }

    boolean asksForUs(byte[] packet, int length) {
        if (length < 12 || (packet[2] & 0x80) != 0) {
            return false;
        }
        int questions = (packet[4] & 0xff) << 8 | packet[5] & 0xff;
        int[] at = {12};
        for (int i = 0; i < questions; i++) {
            String asked = readName(packet, length, at);
            if (asked == null || at[0] + 4 > length) {
                return false;
            }
            at[0] += 4;
            if (asked.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Reads a name, following compression pointers, and moves past it. */
    private static String readName(byte[] packet, int length, int[] at) {
        List<String> labels = new ArrayList<>();
        int position = at[0];
        boolean jumped = false;
        for (int steps = 0; steps < 64; steps++) {
            if (position >= length) {
                return null;
            }
            int size = packet[position] & 0xff;
            if (size == 0) {
                if (!jumped) {
                    at[0] = position + 1;
                }
                return String.join(".", labels).toLowerCase(Locale.ROOT);
            }
            if (size >= 0xc0) {
                if (position + 1 >= length) {
                    return null;
                }
                if (!jumped) {
                    at[0] = position + 2;
                }
                jumped = true;
                position = (size & 0x3f) << 8 | packet[position + 1] & 0xff;
                continue;
            }
            if (position + 1 + size > length) {
                return null;
            }
            labels.add(new String(packet, position + 1, size, StandardCharsets.UTF_8));
            position += 1 + size;
        }
        return null;
    }

    /** The IPv4 address, and a record saying there is no IPv6 one, so that phones don't wait for it. */
    byte[] response(int id, byte[] address) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        two(out, id);
        two(out, 0x8400);
        two(out, 0);
        two(out, 1);
        two(out, 0);
        two(out, 1);
        byte[] encoded = encodedName();
        record(out, encoded, TYPE_A, address);
        byte[] onlyA = new byte[encoded.length + 3];
        System.arraycopy(encoded, 0, onlyA, 0, encoded.length);
        onlyA[encoded.length + 1] = 1;
        onlyA[encoded.length + 2] = 0x40;
        record(out, encoded, TYPE_NSEC, onlyA);
        return out.toByteArray();
    }

    private static void record(ByteArrayOutputStream out, byte[] name, int type, byte[] data) {
        out.write(name, 0, name.length);
        two(out, type);
        two(out, CLASS_IN | CACHE_FLUSH);
        two(out, 0);
        two(out, TTL_SECONDS);
        two(out, data.length);
        out.write(data, 0, data.length);
    }

    private byte[] encodedName() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (String label : name.split("\\.")) {
            out.write(label.length());
            out.write(label.getBytes(StandardCharsets.UTF_8), 0, label.length());
        }
        out.write(0);
        return out.toByteArray();
    }

    private static void two(ByteArrayOutputStream out, int value) {
        out.write(value >> 8);
        out.write(value);
    }

    @Override
    public void close() {
        closed = true;
        MulticastSocket s = socket;
        if (s != null) {
            s.close();
        }
    }
}
