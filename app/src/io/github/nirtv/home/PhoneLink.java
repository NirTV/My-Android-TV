package io.github.nirtv.home;

import java.io.Closeable;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Takes the phone's presses to {@link PhoneMain}, through the access to the device that the person approved in the
 * setup. A connection of its own: the work in {@link TvLink} can take a minute, and a press may not wait for it.
 */
final class PhoneLink implements Closeable {
    private static final int ADB_PORT = 5555;
    /** The helper takes memory, so it lasts only while somebody uses the phone. */
    private static final long IDLE_SECONDS = 180;

    private final AdbKey key;
    private final String apk;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private AdbClient client;
    private Future<?> closing;
    private boolean closed;

    /** @param apk the file of this app, in which the device finds the helper */
    PhoneLink(AdbKey key, String apk) {
        this.key = key;
        this.apk = apk;
    }

    /** Starts the helper, so that the first press does not wait for it. */
    void warm() {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    send("hello");
                } catch (IOException e) {
                    // The first press says it to the person.
                }
            }
        });
    }

    /** @param line one of the commands of {@link PhoneMain} */
    synchronized void send(String line) throws IOException {
        if (closed) {
            throw new IOException("closed");
        }
        if (closing != null) {
            closing.cancel(false);
        }
        String reply;
        boolean reused = client != null;
        try {
            reply = exchange(line);
        } catch (IOException e) {
            drop();
            if (!reused) {
                throw e;
            }
            // The old connection had died, for example after sleep.
            try {
                reply = exchange(line);
            } catch (IOException again) {
                drop();
                throw again;
            }
        }
        closing = worker.schedule(new Runnable() {
            @Override
            public void run() {
                synchronized (PhoneLink.this) {
                    drop();
                }
            }
        }, IDLE_SECONDS, TimeUnit.SECONDS);
        if (!reply.equals("ok")) {
            throw new IOException(line.split(" ")[0] + ": " + reply);
        }
    }

    private String exchange(String line) throws IOException {
        if (client == null) {
            client = new AdbClient();
            try {
                client.connect("127.0.0.1", ADB_PORT, key, 0);
            } catch (GeneralSecurityException e) {
                throw new IOException(e);
            }
            client.open("CLASSPATH=" + apk + " exec app_process /system/bin " + PhoneMain.class.getName() + " 2>&1");
            while (!client.readLine().equals("ready")) {
                // Warnings of the system.
            }
        }
        client.writeLine(line);
        return client.readLine();
    }

    private void drop() {
        if (client != null) {
            client.close();
            client = null;
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        worker.shutdownNow();
        drop();
    }
}
