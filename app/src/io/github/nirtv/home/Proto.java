package io.github.nirtv.home;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/** As much of Google's protocol buffers as the remote service needs: numbers, bytes, and messages in messages. */
final class Proto {
    private static final int MAX_BYTES = 1 << 20;

    private final Map<Integer, Object> fields = new TreeMap<>();

    /** Zero is what a missing number means, so it is not sent. */
    Proto put(int field, int value) {
        if (value != 0) {
            fields.put(field, (long) value);
        }
        return this;
    }

    Proto put(int field, String value) {
        fields.put(field, value.getBytes(StandardCharsets.UTF_8));
        return this;
    }

    Proto put(int field, byte[] value) {
        fields.put(field, value);
        return this;
    }

    Proto put(int field, Proto value) {
        fields.put(field, value.bytes());
        return this;
    }

    boolean has(int field) {
        return fields.containsKey(field);
    }

    int number(int field) {
        Object value = fields.get(field);
        return value instanceof Long ? ((Long) value).intValue() : 0;
    }

    /** @return an empty message when it is missing */
    Proto message(int field) throws IOException {
        Object value = fields.get(field);
        return value instanceof byte[] ? parse((byte[]) value) : new Proto();
    }

    byte[] bytes() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Map.Entry<Integer, Object> field : fields.entrySet()) {
            if (field.getValue() instanceof Long) {
                varint(out, field.getKey() << 3);
                varint(out, (Long) field.getValue());
            } else {
                byte[] value = (byte[]) field.getValue();
                varint(out, field.getKey() << 3 | 2);
                varint(out, value.length);
                out.write(value, 0, value.length);
            }
        }
        return out.toByteArray();
    }

    /** With its length in front, as both ports want it. */
    void write(OutputStream out) throws IOException {
        byte[] message = bytes();
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        varint(all, message.length);
        all.write(message, 0, message.length);
        out.write(all.toByteArray());
        out.flush();
    }

    static Proto read(InputStream in) throws IOException {
        long length = varint(in);
        if (length < 0 || length > MAX_BYTES) {
            throw new IOException("bad length");
        }
        return parse(read(in, (int) length));
    }

    static Proto parse(byte[] bytes) throws IOException {
        Proto message = new Proto();
        InputStream in = new java.io.ByteArrayInputStream(bytes);
        while (in.available() > 0) {
            long tag = varint(in);
            int field = (int) (tag >>> 3);
            switch ((int) tag & 7) {
                case 0:
                    message.fields.put(field, varint(in));
                    break;
                case 1:
                    read(in, 8);
                    break;
                case 2:
                    long length = varint(in);
                    if (length < 0 || length > in.available()) {
                        throw new IOException("bad length");
                    }
                    message.fields.put(field, read(in, (int) length));
                    break;
                case 5:
                    read(in, 4);
                    break;
                default:
                    throw new IOException("bad field");
            }
        }
        return message;
    }

    private static byte[] read(InputStream in, int length) throws IOException {
        byte[] bytes = new byte[length];
        for (int at = 0; at < length; ) {
            int n = in.read(bytes, at, length - at);
            if (n < 0) {
                throw new EOFException();
            }
            at += n;
        }
        return bytes;
    }

    private static long varint(InputStream in) throws IOException {
        long value = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            int b = in.read();
            if (b < 0) {
                throw new EOFException();
            }
            value |= (long) (b & 0x7f) << shift;
            if (b < 0x80) {
                return value;
            }
        }
        throw new IOException("bad number");
    }

    private static void varint(ByteArrayOutputStream out, long value) {
        while ((value & ~0x7fL) != 0) {
            out.write((int) value & 0x7f | 0x80);
            value >>>= 7;
        }
        out.write((int) value);
    }
}
