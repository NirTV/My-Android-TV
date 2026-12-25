package io.github.nirtv.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Sends HDMI-CEC commands to the TV through this box's own ADB port. */
final class TvLink {
    interface Callback {
        /** @param error null on success */
        void done(String error);
    }

    interface DevicesCallback {
        /** @param devices null when the link does not work */
        void done(CecDevices devices);
    }

    private static final String TAG = "NirTV";
    static final String REPORT = "report ";
    private static final String END = "nirtv-end";
    private static final int ADB_PORT = 5555;
    private static final int APPROVAL_MS = 60000;
    /** The TV may ask the person something about the app first. */
    private static final int INSTALL_MS = 300000;
    private static final int REGISTER_MS = 30000;
    /**
     * How long the helper on the other side waits for more. It takes about 40 MB, so it stays only
     * between presses of the remote, which should be answered at once.
     */
    private static final long IDLE_SECONDS = 30;
    private static final long DONE_SECONDS = 2;
    /** For commands that change apps or settings. A busy box can take more than ten seconds for them. */
    private static final int WORK_MS = 60000;
    private static TvLink instance;

    private final Context context;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private AdbClient client;
    private Future<?> closing;

    static synchronized TvLink get(Context context) {
        if (instance == null) {
            instance = new TvLink(context.getApplicationContext());
        }
        return instance;
    }

    private TvLink(Context context) {
        this.context = context;
    }

    void key(int androidKeyCode, Callback callback) {
        send("key " + androidKeyCode, 0, callback);
    }

    /** @param command one of {@link InputWay#commands} */
    void openInput(String command, Callback callback) {
        send(command, 0, callback);
    }

    /** What became of the last key. The answer is {@link #REPORT} and a CecReport, or an error. */
    void report(Callback callback) {
        send("report", 0, callback);
    }

    /** What the box knows about the TV's other devices. Without the helper, which is heavier than the question. */
    void devices(final DevicesCallback callback) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                CecDevices found = new CecDevices(System.currentTimeMillis(), System.currentTimeMillis() - ButtonService.sinceWaking());
                try (AdbClient dump = new AdbClient()) {
                    dump.connect("127.0.0.1", ADB_PORT, key(), 0);
                    dump.open("dumpsys hdmi_control; echo; echo " + END);
                    String line = dump.readLine();
                    while (!line.equals(END)) {
                        found.line(line);
                        line = dump.readLine();
                    }
                } catch (IOException | GeneralSecurityException e) {
                    Log.w(TAG, "devices: " + e);
                    found = null;
                }
                final CecDevices result = found;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.done(result);
                    }
                });
            }
        });
    }

    /** Has the box registered on the TV's HDMI-CEC network anew. */
    void register(Callback callback) {
        send("register", 0, callback);
    }

    void showThisBox() {
        send("show", 0, null);
    }

    /** Makes this app the home screen, or the one the box came with. */
    void switchHome(boolean mine, Callback callback) {
        send(mine ? "home mine" : "home original " + OriginalHome.find(context), 0, callback);
    }

    /** Turns off the home screen that the box came with. */
    void turnOriginalOff(Callback callback) {
        send("home off " + OriginalHome.find(context), 0, callback);
    }

    /** Turns the home screen that the box came with on and opens it. */
    void visitOriginal(Callback callback) {
        send("home visit " + OriginalHome.find(context), 0, callback);
    }

    /** Turns the home screen that the box came with on, to stay on. */
    void giveOriginalBack(Callback callback) {
        send("home back " + OriginalHome.find(context), 0, callback);
    }

    /** Has the system start the service that sees the remote's buttons again. */
    void reconnectButtons(Callback callback) {
        send("service", 0, callback);
    }

    /** Turns apps from the list in {@link Lighten} off, or on again. */
    void lighten(boolean on, List<String> apps, Callback callback) {
        send((on ? "light on " : "light off ") + TextUtils.join(",", apps), 0, callback);
    }

    /** Turns off again those of these apps that the person turned off, see {@link Lighten#keepOff}. */
    void keepOff(List<String> apps, Callback callback) {
        send("light again " + TextUtils.join(",", apps), 0, callback);
    }

    /** Removes an app from the list in {@link Lighten}, or brings it back. */
    void remove(boolean remove, String app, Callback callback) {
        send((remove ? "remove " : "restore ") + app, 0, callback);
    }

    /** Measures all processes. The answer is {@link #REPORT} and a {@link Usage#summary}, or an error. */
    void memory(Callback callback) {
        send("memory", 0, callback);
    }

    /** The apps that the maker put in. The answer is {@link #REPORT} and their names, or an error. */
    void packages(Callback callback) {
        send("packages", 0, callback);
    }

    /** Ends an app until it is opened again. */
    void close(String app, Callback callback) {
        send("close " + app, 0, callback);
    }

    /** Ends apps, except any that plays something. */
    void stop(List<String> apps, Callback callback) {
        send("stop " + TextUtils.join(",", apps), 0, callback);
    }

    /** Lets an app keep the network while the box is in standby. */
    void stayReachable(String app, Callback callback) {
        send("awake " + app, 0, callback);
    }

    /** Keeps the approval that all of this rests on for as long as the box has it. Once is enough. */
    void keepApproval() {
        final SharedPreferences prefs = context.getSharedPreferences("adb", Context.MODE_PRIVATE);
        if (prefs.getBoolean("kept", false)) {
            return;
        }
        send("trust", 0, new Callback() {
            @Override
            public void done(String error) {
                if (error == null) {
                    prefs.edit().putBoolean("kept", true).apply();
                }
            }
        });
    }

    /** Installs a new version over an installed app. Large files take a while. */
    void install(final File apk, final Callback callback) {
        freshly();
        send("install " + apk.length() + " " + apk.getPath(), 0, callback);
    }

    /** Whether this device lets the app reach its ADB port at all. */
    void isOpen(final Callback callback) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                String error = null;
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress("127.0.0.1", ADB_PORT), 2000);
                } catch (IOException e) {
                    error = describe(e);
                }
                final String result = error;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.done(result);
                    }
                });
            }
        });
    }

    /** Only connects. Unlike {@link #setUp} it needs nothing of HDMI. @param ask lets the system ask the person */
    void hello(boolean ask, Callback callback) {
        send("hello", ask ? APPROVAL_MS : 0, callback);
    }

    /** Turns on the service that sees the Home button, and makes this app the home screen without opening it. */
    void takeHome(Callback callback) {
        send("service", 0, null);
        send("home default", 0, null);
        send("trust", 0, callback);
    }

    /** Restarts the device after a moment. There is no answer when it works. */
    void restart() {
        freshly();
        send("reboot", 0, null);
    }

    /** Checks the link, letting the system ask the person to approve it the first time. */
    void setUp(Callback callback) {
        send("check", APPROVAL_MS, callback);
    }

    /** On a new connection, because a command that may have run must not be sent twice. */
    private void freshly() {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                drop();
            }
        });
    }

    private void send(final String line, final int approvalMs, final Callback callback) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                if (closing != null) {
                    closing.cancel(false);
                }
                final String error = sendNow(line, approvalMs);
                closing = worker.schedule(new Runnable() {
                    @Override
                    public void run() {
                        drop();
                    }
                }, isPress(line) ? IDLE_SECONDS : DONE_SECONDS, TimeUnit.SECONDS);
                if (error != null) {
                    Log.w(TAG, line + ": " + error);
                }
                if (callback != null) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.done(error);
                        }
                    });
                }
            }
        });
    }

    private static boolean isPress(String line) {
        return line.startsWith("key ") || line.startsWith("stream ") || line.equals("show");
    }

    private String sendNow(String line, int approvalMs) {
        boolean reused = client != null;
        try {
            return exchange(line, approvalMs);
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            drop();
            if (!reused) {
                return describe(e);
            }
        }
        // The old connection had died, for example after sleep. Try once more on a new one.
        try {
            return exchange(line, approvalMs);
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            drop();
            return describe(e);
        }
    }

    private String exchange(String line, int approvalMs) throws IOException, GeneralSecurityException {
        if (client == null) {
            client = new AdbClient();
            client.connect("127.0.0.1", ADB_PORT, key(), approvalMs);
            client.open("CLASSPATH=" + context.getPackageCodePath()
                    + " exec app_process /system/bin " + CecMain.class.getName() + " 2>&1");
            String greeting = client.readLine();
            while (!greeting.equals("ready")) {
                greeting = client.readLine();
            }
        }
        client.writeLine(line);
        client.setReplyTimeout(line.startsWith("install ") ? INSTALL_MS : line.equals("register") ? REGISTER_MS
                : isPress(line) ? 0 : WORK_MS);
        String reply = client.readLine();
        return reply.equals("ok") ? null : reply;
    }

    private void drop() {
        if (client != null) {
            client.close();
            client = null;
        }
    }

    private static String describe(Exception e) {
        if (e instanceof AdbClient.NotApprovedException) {
            return "החיבור לא אושר. לחץ על גלגל השיניים במסך הבית, ובחר הכפתור " + Box.button() + " בשלט.";
        }
        if (e instanceof java.net.ConnectException) {
            return "ניפוי באגים (ADB) כבוי. הפעל אותו באפשרויות למפתחים.";
        }
        return String.valueOf(e.getMessage());
    }

    private AdbKey key() throws GeneralSecurityException {
        SharedPreferences prefs = context.getSharedPreferences("adb", Context.MODE_PRIVATE);
        String saved = prefs.getString("key", null);
        if (saved != null) {
            return AdbKey.load(saved);
        }
        AdbKey key = AdbKey.generate();
        prefs.edit().putString("key", key.save()).commit();
        return key;
    }
}
