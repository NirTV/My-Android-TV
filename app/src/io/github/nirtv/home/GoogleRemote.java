package io.github.nirtv.home;

import java.io.Closeable;
import java.io.IOException;
import java.math.BigInteger;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Presses keys through the remote service that Google puts in every Android TV, the one that its own phone app
 * talks to. It asks once for a code that it shows on the TV. Until then it does nothing for us, and an app needs
 * no special permission for it. The messages are those of androidtvremote2 (Apache 2.0).
 */
final class GoogleRemote implements Closeable {
    /** The service does not know us, or not any more. */
    static final class NotPairedException extends IOException {
        NotPairedException(Throwable cause) {
            super("not paired", cause);
        }
    }

    interface Store {
        /** @return the certificate of the service, empty when paired but not connected yet, null when not paired */
        byte[] service();

        /** @param certificate null forgets it */
        void service(byte[] certificate);
    }

    static final int PORT = 6466;
    static final int PAIRING_PORT = 6467;
    private static final int CONNECT_MS = 3000;
    private static final int ANSWER_MS = 8000;
    private static final int RETRY_MS = 300;
    /** The service says something every five seconds. */
    private static final int SILENCE_MS = 20000;
    /** An open connection costs a message every few seconds, so it lasts only while somebody uses the phone. */
    private static final long IDLE_NANOS = 180 * 1000000000L;

    private static final int SHORT = 3;
    private static final int LONG_DOWN = 1;
    private static final int LONG_UP = 2;
    /** Answering, keys, typing, power, volume and opening apps. */
    private static final int FEATURES = 1 | 2 | 4 | 32 | 64 | 512;

    private static final int OK = 200;
    private static final int HEXADECIMAL = 3;
    private static final int CODE_LENGTH = 6;
    private static final int INPUT = 1;

    private final String host;
    private final int port;
    private final int pairingPort;
    private final PhoneKeys keys;
    private final Store store;
    private SSLSocket pairing;
    private Line line;

    /** One open connection. */
    private final class Line {
        final SSLSocket socket;
        boolean ready;
        IOException broken;
        int features = FEATURES;
        int appCounter;
        int fieldCounter;
        long used = System.nanoTime();

        Line(SSLSocket socket) {
            this.socket = socket;
        }

        void read() {
            try {
                while (true) {
                    Proto message = Proto.read(socket.getInputStream());
                    synchronized (GoogleRemote.this) {
                        take(message);
                        if (System.nanoTime() - used > IDLE_NANOS) {
                            throw new IOException("idle");
                        }
                    }
                }
            } catch (IOException e) {
                synchronized (GoogleRemote.this) {
                    broken = e;
                    if (line == this) {
                        line = null;
                    }
                    GoogleRemote.this.notifyAll();
                }
                shut(socket);
            }
        }

        private void take(Proto message) throws IOException {
            if (message.has(1)) {
                features = FEATURES & message.message(1).number(1);
                send(new Proto().put(1, new Proto().put(1, features).put(2, new Proto()
                        .put(3, 1).put(4, "1").put(5, "atvremote").put(6, "1.0.0"))));
            } else if (message.has(2)) {
                send(new Proto().put(2, new Proto().put(1, features)));
            } else if (message.has(8)) {
                send(new Proto().put(9, new Proto().put(1, message.message(8).number(1))));
            } else if (message.has(20)) {
                Proto shown = message.message(20);
                appCounter = shown.message(1).number(1);
                fieldCounter = shown.message(2).number(1);
            } else if (message.has(21)) {
                appCounter = message.message(21).number(1);
                fieldCounter = message.message(21).number(2);
            } else if (message.has(22)) {
                fieldCounter = message.message(22).message(2).number(1);
            } else if (message.has(40)) {
                ready = true;
                GoogleRemote.this.notifyAll();
            }
        }

        void send(Proto message) throws IOException {
            message.write(socket.getOutputStream());
        }
    }

    GoogleRemote(String host, int port, int pairingPort, PhoneKeys keys, Store store) {
        this.host = host;
        this.port = port;
        this.pairingPort = pairingPort;
        this.keys = keys;
        this.store = store;
    }

    /** Whether it was paired once. The service may have forgotten it since. */
    boolean isPaired() {
        return store.service() != null;
    }

    /** The service then shows a code on the TV. */
    synchronized void startPairing(String name) throws IOException {
        stopPairing();
        SSLSocket socket = connect(pairingPort, null);
        try {
            socket.setSoTimeout(ANSWER_MS);
            Proto encoding = new Proto().put(1, HEXADECIMAL).put(2, CODE_LENGTH);
            exchange(socket, 10, new Proto().put(1, "atvremote").put(2, name), 11);
            exchange(socket, 20, new Proto().put(1, encoding).put(3, INPUT), 20);
            exchange(socket, 30, new Proto().put(1, encoding).put(2, INPUT), 31);
        } catch (IOException e) {
            shut(socket);
            throw e;
        }
        pairing = socket;
    }

    /** @return false when this is not the code on the TV. Then the service wants to show another one. */
    synchronized boolean finishPairing(String code) throws IOException {
        SSLSocket socket = pairing;
        if (socket == null) {
            return false;
        }
        pairing = null;
        try {
            byte[] secret = secret(code, socket);
            if (secret == null) {
                return false;
            }
            exchange(socket, 40, new Proto().put(1, secret), 41);
            hangUp();
            // The other port may have a certificate of its own. The first one it shows is remembered.
            store.service(new byte[0]);
            return true;
        } finally {
            shut(socket);
        }
    }

    synchronized void stopPairing() {
        if (pairing != null) {
            shut(pairing);
            pairing = null;
        }
    }

    private static void exchange(SSLSocket socket, int field, Proto message, int answer) throws IOException {
        new Proto().put(1, 2).put(2, OK).put(field, message).write(socket.getOutputStream());
        Proto reply = Proto.read(socket.getInputStream());
        if (reply.number(2) != OK || !reply.has(answer)) {
            throw new IOException("pairing refused: " + reply.number(2));
        }
    }

    /** The code proves to each side that nobody stands between them. @return null when the code is wrong */
    private byte[] secret(String code, SSLSocket socket) throws IOException {
        if (!code.matches("[0-9a-fA-F]{6}")) {
            return null;
        }
        byte[] typed = new BigInteger("1" + code, 16).toByteArray();
        MessageDigest hash;
        try {
            hash = MessageDigest.getInstance("SHA-256");
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
        for (java.security.cert.Certificate side : new java.security.cert.Certificate[] {
                keys.certificate, socket.getSession().getPeerCertificates()[0]}) {
            if (!(side.getPublicKey() instanceof RSAPublicKey)) {
                throw new IOException("not an RSA key");
            }
            RSAPublicKey key = (RSAPublicKey) side.getPublicKey();
            hash.update(unsigned(key.getModulus()));
            hash.update(unsigned(key.getPublicExponent()));
        }
        hash.update(typed, 2, 2);
        byte[] secret = hash.digest();
        return secret[0] == typed[1] ? secret : null;
    }

    private static byte[] unsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        return bytes[0] == 0 ? Arrays.copyOfRange(bytes, 1, bytes.length) : bytes;
    }

    void press(int key) throws IOException {
        send(key(key, SHORT));
    }

    void hold(int key, long ms) throws IOException {
        send(key(key, LONG_DOWN));
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            send(key(key, LONG_UP));
        }
    }

    private static Proto key(int key, int direction) {
        return new Proto().put(10, new Proto().put(1, key).put(2, direction));
    }

    /** Opens an app through the store's link, for when this app may not open others itself. */
    void open(String app) throws IOException {
        send(new Proto().put(90, new Proto().put(1, "market://launch?id=" + app)));
    }

    /** Types into the text field that is chosen on the TV. The service does not say whether there is one. */
    synchronized void type(String text) throws IOException {
        Line open = line();
        Proto typed = new Proto().put(1, text.length()).put(2, text.length()).put(3, text);
        write(open, new Proto().put(21, new Proto().put(1, open.appCounter).put(2, open.fieldCounter)
                .put(3, new Proto().put(1, 1).put(2, typed))));
    }

    private synchronized void send(Proto message) throws IOException {
        write(line(), message);
    }

    private void write(Line open, Proto message) throws IOException {
        open.used = System.nanoTime();
        try {
            open.send(message);
        } catch (IOException e) {
            shut(open.socket);
            throw e;
        }
    }

    private Line line() throws IOException {
        if (line != null) {
            return line;
        }
        byte[] service = store.service();
        if (service == null) {
            throw new NotPairedException(null);
        }
        try {
            return open(service);
        } catch (ConnectException | SocketTimeoutException e) {
            throw e;
        } catch (IOException e) {
            // It may only be starting. A service that hangs up twice does not know us: how it says so depends on
            // the version of TLS and on who is faster.
            try {
                Thread.sleep(RETRY_MS);
                return open(service);
            } catch (ConnectException | SocketTimeoutException again) {
                throw again;
            } catch (IOException again) {
                store.service(null);
                throw new NotPairedException(again);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw e;
            }
        }
    }

    private Line open(byte[] service) throws IOException {
        final Line fresh = new Line(connect(port, service));
        fresh.socket.setSoTimeout(SILENCE_MS);
        line = fresh;
        Thread reader = new Thread(new Runnable() {
            @Override
            public void run() {
                fresh.read();
            }
        }, "phone-remote");
        reader.setDaemon(true);
        reader.start();
        long until = System.nanoTime() + ANSWER_MS * 1000000L;
        while (!fresh.ready && fresh.broken == null) {
            long left = (until - System.nanoTime()) / 1000000;
            if (left <= 0) {
                line = null;
                shut(fresh.socket);
                throw new SocketTimeoutException("the remote service does not answer");
            }
            try {
                wait(left);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                line = null;
                shut(fresh.socket);
                throw new IOException(e);
            }
        }
        if (fresh.broken != null) {
            throw fresh.broken;
        }
        if (service.length == 0) {
            store.service(encoded((X509Certificate) fresh.socket.getSession().getPeerCertificates()[0]));
        }
        return fresh;
    }

    /** @param service the only certificate to accept, or null or empty for any: pairing is what proves it */
    private SSLSocket connect(int to, final byte[] service) throws IOException {
        SSLSocket socket;
        try {
            SSLContext tls = SSLContext.getInstance("TLS");
            tls.init(new KeyManager[] {keys}, new TrustManager[] {new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
                    throw new CertificateException("not a server");
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
                    if (service != null && service.length > 0 && !Arrays.equals(service, chain[0].getEncoded())) {
                        throw new CertificateException("another service");
                    }
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }}, null);
            socket = (SSLSocket) tls.getSocketFactory().createSocket();
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
        try {
            socket.connect(new InetSocketAddress(host, to), CONNECT_MS);
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(ANSWER_MS);
            socket.startHandshake();
            return socket;
        } catch (IOException e) {
            shut(socket);
            throw e;
        }
    }

    private static byte[] encoded(X509Certificate certificate) throws IOException {
        try {
            return certificate.getEncoded();
        } catch (CertificateException e) {
            throw new IOException(e);
        }
    }

    private static void shut(SSLSocket socket) {
        try {
            socket.close();
        } catch (IOException e) {
            // Nothing left to release.
        }
    }

    private synchronized void hangUp() {
        if (line != null) {
            shut(line.socket);
            line = null;
        }
    }

    @Override
    public synchronized void close() {
        stopPairing();
        hangUp();
    }
}
