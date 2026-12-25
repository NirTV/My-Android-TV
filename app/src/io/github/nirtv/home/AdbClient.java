package io.github.nirtv.home;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;

/** Minimal ADB client: one connection running one command, spoken to line by line. */
final class AdbClient implements Closeable {
    private static final int CNXN = 0x4e584e43;
    private static final int AUTH = 0x48545541;
    private static final int OPEN = 0x4e45504f;
    private static final int OKAY = 0x59414b4f;
    private static final int WRTE = 0x45545257;
    private static final int CLSE = 0x45534c43;
    private static final int AUTH_TOKEN = 1;
    private static final int AUTH_SIGNATURE = 2;
    private static final int AUTH_PUBLIC_KEY = 3;
    private static final int VERSION = 0x01000000;
    private static final int MAX_DATA = 4096;
    private static final int LOCAL_ID = 1;
    private static final int REPLY_TIMEOUT_MS = 8000;

    private final Socket socket = new Socket();
    private DataInputStream in;
    private OutputStream out;
    private int remoteId;
    private final StringBuilder received = new StringBuilder();

    private static final class Message {
        int command;
        int arg0;
        int arg1;
        byte[] data;
    }

    /** @param approvalMs how long to wait for the person to approve the key; 0 means don't ask. */
    void connect(String host, int port, AdbKey key, int approvalMs)
            throws IOException, GeneralSecurityException {
        socket.connect(new InetSocketAddress(host, port), 3000);
        socket.setTcpNoDelay(true);
        socket.setSoTimeout(REPLY_TIMEOUT_MS);
        in = new DataInputStream(socket.getInputStream());
        out = socket.getOutputStream();
        send(CNXN, VERSION, MAX_DATA, bytes("host::\0"));
        boolean signed = false;
        while (true) {
            Message m = read();
            if (m.command == CNXN) {
                socket.setSoTimeout(REPLY_TIMEOUT_MS);
                return;
            }
            if (m.command != AUTH || m.arg0 != AUTH_TOKEN) {
                throw new IOException("unexpected ADB reply 0x" + Integer.toHexString(m.command));
            }
            if (!signed) {
                signed = true;
                send(AUTH, AUTH_SIGNATURE, 0, key.sign(m.data));
            } else if (approvalMs > 0) {
                socket.setSoTimeout(approvalMs);
                send(AUTH, AUTH_PUBLIC_KEY, 0, bytes(key.publicKey() + " tv-home\0"));
            } else {
                throw new NotApprovedException();
            }
        }
    }

    static final class NotApprovedException extends IOException {
        NotApprovedException() {
            super("ADB key not approved");
        }
    }

    void open(String command) throws IOException {
        send(OPEN, LOCAL_ID, 0, bytes("exec:" + command + "\0"));
        Message m = read();
        if (m.command != OKAY) {
            throw new IOException("command refused");
        }
        remoteId = m.arg0;
    }

    /** @param ms 0 for the usual one */
    void setReplyTimeout(int ms) throws IOException {
        socket.setSoTimeout(ms == 0 ? REPLY_TIMEOUT_MS : ms);
    }

    void writeLine(String line) throws IOException {
        send(WRTE, LOCAL_ID, remoteId, bytes(line + "\n"));
    }

    String readLine() throws IOException {
        while (true) {
            int end = received.indexOf("\n");
            if (end >= 0) {
                String line = received.substring(0, end).trim();
                received.delete(0, end + 1);
                return line;
            }
            Message m = read();
            if (m.command == WRTE) {
                received.append(new String(m.data, StandardCharsets.UTF_8));
                send(OKAY, LOCAL_ID, remoteId, new byte[0]);
            } else if (m.command == CLSE) {
                throw new IOException("command ended: " + received.toString().trim());
            }
        }
    }

    private void send(int command, int arg0, int arg1, byte[] data) throws IOException {
        int sum = 0;
        for (byte b : data) {
            sum += b & 0xff;
        }
        ByteBuffer packet = ByteBuffer.allocate(24 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        packet.putInt(command).putInt(arg0).putInt(arg1).putInt(data.length).putInt(sum).putInt(~command);
        packet.put(data);
        out.write(packet.array());
        out.flush();
    }

    private Message read() throws IOException {
        byte[] header = new byte[24];
        in.readFully(header);
        ByteBuffer buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        Message m = new Message();
        m.command = buffer.getInt();
        m.arg0 = buffer.getInt();
        m.arg1 = buffer.getInt();
        int length = buffer.getInt();
        if (length < 0 || length > 1 << 20) {
            throw new IOException("bad ADB packet");
        }
        m.data = new byte[length];
        in.readFully(m.data);
        return m;
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // Nothing left to release.
        }
    }
}
