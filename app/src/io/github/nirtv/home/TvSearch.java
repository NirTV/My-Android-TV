package io.github.nirtv.home;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Looks on the home network for a Hisense TV that takes commands over Wi-Fi instead of HDMI. */
final class TvSearch {
    private static final int ANSWER_MS = 700;

    /** @return its address, or null when none answered */
    static String search(int port) {
        final String[] found = new String[1];
        ExecutorService pool = Executors.newFixedThreadPool(32);
        try {
            for (NetworkInterface net : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InetAddress address : Collections.list(net.getInetAddresses())) {
                    if (address instanceof Inet4Address && address.isSiteLocalAddress()) {
                        String own = address.getHostAddress();
                        String network = own.substring(0, own.lastIndexOf('.') + 1);
                        for (int n = 1; n < 255; n++) {
                            tryOne(pool, network + n, port, found);
                        }
                    }
                }
            }
            pool.shutdown();
            pool.awaitTermination(15, TimeUnit.SECONDS);
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdownNow();
        }
        synchronized (found) {
            return found[0];
        }
    }

    private static void tryOne(ExecutorService pool, final String address, final int port, final String[] found) {
        pool.execute(new Runnable() {
            @Override
            public void run() {
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress(address, port), ANSWER_MS);
                    synchronized (found) {
                        found[0] = address;
                    }
                } catch (IOException e) {
                    // Not this one.
                }
            }
        });
    }

    private TvSearch() {}
}
