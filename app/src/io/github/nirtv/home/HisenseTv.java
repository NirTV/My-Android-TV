package io.github.nirtv.home;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.security.GeneralSecurityException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Talks to a Hisense TV over the home network, the way its phone app does: an MQTT 3.1.1 server on
 * the TV. The name and password are the same on every TV; what guards it is a code that the TV
 * shows once for each new device. Protocol notes: https://github.com/Krazy998/mqtt-hisensetv
 */
final class HisenseTv implements Closeable {
    static final class Input {
        final String id;
        final String name;
        /** The number of its HDMI socket, 0 for anything else. */
        int port;
        /** What is connected to it, as far as the TV says. */
        String device = "";
        /** Whether something there is on. Null when the TV does not tell. */
        Boolean signal;

        Input(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private static final Pattern SOCKET = Pattern.compile("(?i)HDMI\\s*(\\d)");
    static final int PORT = 36669;
    private static final String USER = "hisenseservice";
    private static final String PASSWORD = "multimqttservice";
    private static final int CONNECT_MS = 3000;
    private static final int ANSWER_MS = 6000;
    private static final int STATE_MS = 1500;
    private static final int MAX_PACKET = 1 << 20;

    private final Socket socket;
    private final DataInputStream in;
    private final OutputStream out;
    /** How the TV tells its devices apart. It remembers which of them were given the code. */
    private final String device;
    /** Filled by {@link #ask}. */
    final List<Input> inputs = new ArrayList<>();
    /** The input the TV shows now, null when it did not say or shows something else. */
    String current;

    /** Newer TVs encrypt and older ones do not, on the same port. */
    static HisenseTv connect(String host, int port, String device) throws IOException {
        IOException encrypted;
        try {
            return new HisenseTv(secure(host, port), device);
        } catch (IOException e) {
            encrypted = e;
        }
        Socket plain = new Socket();
        try {
            plain.connect(new InetSocketAddress(host, port), CONNECT_MS);
            return new HisenseTv(plain, device);
        } catch (IOException e) {
            plain.close();
            throw new IOException("TLS " + encrypted.getMessage() + " / " + e.getMessage());
        }
    }

    private static Socket secure(String host, int port) throws IOException {
        // Every TV has a certificate of its own making, so there is nothing to compare it with.
        TrustManager any = new X509TrustManager() {
            @Override
            public void checkServerTrusted(X509Certificate[] chain, String type) {}

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String type) {}

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        };
        Socket plain = new Socket();
        try {
            SSLContext tls = SSLContext.getInstance("TLS");
            tls.init(null, new TrustManager[] {any}, null);
            plain.connect(new InetSocketAddress(host, port), CONNECT_MS);
            plain.setSoTimeout(ANSWER_MS);
            SSLSocket socket = (SSLSocket) tls.getSocketFactory().createSocket(plain, host, port, true);
            // TVs of some years know only the older versions.
            socket.setEnabledProtocols(socket.getSupportedProtocols());
            socket.startHandshake();
            return socket;
        } catch (IOException | GeneralSecurityException e) {
            plain.close();
            throw e instanceof IOException ? (IOException) e : new IOException(e);
        }
    }

    private HisenseTv(Socket socket, String device) throws IOException {
        this.socket = socket;
        this.device = device;
        try {
            socket.setSoTimeout(ANSWER_MS);
            in = new DataInputStream(socket.getInputStream());
            out = socket.getOutputStream();
            ByteArrayOutputStream hello = new ByteArrayOutputStream();
            string(hello, "MQTT");
            hello.write(4); // version 3.1.1
            hello.write(0xC2); // name, password, clean session
            hello.write(0); // no time limit for silence: the person is reading the code
            hello.write(0);
            string(hello, device);
            string(hello, USER);
            string(hello, PASSWORD);
            send(0x10, hello.toByteArray());
            byte[][] answer = receive();
            if (answer[0][0] >> 4 != 2 || answer[1].length < 2 || answer[1][1] != 0) {
                throw new IOException("refused " + (answer[1].length < 2 ? "" : answer[1][1]));
            }
            ByteArrayOutputStream topics = new ByteArrayOutputStream();
            topics.write(0);
            topics.write(1);
            for (String topic : new String[] {"ui_service/data/authentication", "ui_service/data/authenticationcode",
                    "ui_service/data/sourcelist", "ui_service/data/state"}) {
                string(topics, "/remoteapp/mobile/" + device + "/" + topic);
                topics.write(0);
            }
            string(topics, "/remoteapp/mobile/broadcast/ui_service/state");
            topics.write(0);
            send(0x82, topics.toByteArray());
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    /** Asks for the inputs. @return false when the TV shows a code that has to be typed first */
    boolean ask() throws IOException {
        inputs.clear();
        current = null;
        action("gettvstate", "0");
        action("sourcelist", "0");
        long end = now() + ANSWER_MS;
        while (true) {
            String[] message;
            try {
                message = next(end);
            } catch (SocketTimeoutException e) {
                if (inputs.isEmpty()) {
                    throw e;
                }
                return true;
            }
            if (message[0].endsWith("/data/authentication")) {
                return false;
            }
            try {
                if (message[0].endsWith("/data/sourcelist")) {
                    read(new JSONArray(message[1]));
                    end = Math.min(end, now() + STATE_MS);
                } else if (message[0].endsWith("/state")) {
                    JSONObject state = new JSONObject(message[1]);
                    current = state.optString("statetype").equals("sourceswitch") ? state.optString("sourceid", null) : null;
                }
            } catch (JSONException e) {
                throw new IOException("answer " + message[0], e);
            }
            if (!inputs.isEmpty() && current != null) {
                return true;
            }
        }
    }

    private void read(JSONArray list) throws JSONException {
        inputs.clear();
        for (int i = 0; i < list.length(); i++) {
            JSONObject one = list.getJSONObject(i);
            String source = one.optString("sourcename");
            String name = one.optString("displayname");
            Input input = new Input(one.getString("sourceid"), name.isEmpty() ? source : name);
            Matcher socket = SOCKET.matcher(source + " " + name);
            if (socket.find()) {
                input.port = Integer.parseInt(socket.group(1));
                input.device = one.optString("displayname2");
                if (input.device.isEmpty() && !SOCKET.matcher(name).find()) {
                    input.device = name;
                }
            }
            // Some TVs have only the second one, and it can stay 0 for whatever is not on the screen.
            if (one.optInt("has_signal") == 1 || one.optInt("is_signal") == 1) {
                input.signal = true;
            } else if (one.has("has_signal")) {
                input.signal = false;
            }
            inputs.add(input);
        }
    }

    /** @return whether the TV accepted the code that it shows */
    boolean enter(String code) throws IOException {
        action("authenticationcode", "{\"authNum\":\"" + code + "\"}");
        long end = now() + ANSWER_MS;
        while (true) {
            String[] message = next(end);
            if (message[0].endsWith("/data/authenticationcode")) {
                try {
                    return new JSONObject(message[1]).optInt("result") == 1;
                } catch (JSONException e) {
                    throw new IOException("answer " + message[1], e);
                }
            }
        }
    }

    /** @return false when the TV wants its code again */
    boolean change(String id) throws IOException {
        action("changesource", "{\"sourceid\":\"" + id + "\"}");
        long end = now() + STATE_MS;
        while (true) {
            try {
                String topic = next(end)[0];
                if (topic.endsWith("/data/authentication")) {
                    return false;
                }
                if (topic.endsWith("/state")) {
                    return true;
                }
            } catch (SocketTimeoutException e) {
                return true; // Not every TV reports the change.
            }
        }
    }

    private void action(String name, String payload) throws IOException {
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        string(packet, "/remoteapp/tv/ui_service/" + device + "/actions/" + name);
        packet.write(payload.getBytes("UTF-8"));
        send(0x30, packet.toByteArray());
    }

    /** The next message as topic and text. */
    private String[] next(long end) throws IOException {
        while (true) {
            long left = end - now();
            if (left <= 0) {
                throw new SocketTimeoutException("the TV did not answer");
            }
            socket.setSoTimeout((int) left);
            byte[][] packet = receive();
            boolean stored = (packet[0][0] & 1) != 0; // An old message, kept by the server.
            if ((packet[0][0] & 0xF0) != 0x30 || stored) {
                continue;
            }
            byte[] body = packet[1];
            int topic = body.length < 2 ? body.length : (body[0] & 255) << 8 | body[1] & 255;
            int start = 2 + topic + ((packet[0][0] & 6) == 0 ? 0 : 2);
            if (start > body.length) {
                throw new IOException("broken message");
            }
            return new String[] {new String(body, 2, topic, "UTF-8"),
                    new String(body, start, body.length - start, "UTF-8")};
        }
    }

    private byte[][] receive() throws IOException {
        byte type = in.readByte();
        int length = 0;
        for (int shift = 0; ; shift += 7) {
            int b = in.readUnsignedByte();
            length |= (b & 127) << shift;
            if (b < 128) {
                break;
            }
            if (shift == 21) {
                throw new IOException("broken length");
            }
        }
        if (length > MAX_PACKET) {
            throw new IOException("message too long");
        }
        byte[] body = new byte[length];
        in.readFully(body);
        return new byte[][] {{type}, body};
    }

    private void send(int type, byte[] body) throws IOException {
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        packet.write(type);
        int length = body.length;
        do {
            packet.write(length > 127 ? length & 127 | 128 : length);
            length >>= 7;
        } while (length > 0);
        packet.write(body);
        out.write(packet.toByteArray());
        out.flush();
    }

    private static void string(ByteArrayOutputStream to, String text) throws IOException {
        byte[] bytes = text.getBytes("UTF-8");
        to.write(bytes.length >> 8);
        to.write(bytes.length);
        to.write(bytes);
    }

    private static long now() {
        return System.nanoTime() / 1000000;
    }

    @Override
    public void close() {
        try {
            send(0xE0, new byte[0]);
        } catch (IOException e) {
            // Already gone.
        }
        try {
            socket.close();
        } catch (IOException e) {
            // Already gone.
        }
    }
}
