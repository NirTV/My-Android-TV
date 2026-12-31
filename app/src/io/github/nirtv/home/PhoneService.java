package io.github.nirtv.home;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Base64;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.Inet4Address;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The remote on the phone: gives the phone its page, and passes its presses to {@link PhoneLink}. It runs only
 * after the person turned it on in {@link PhoneActivity}, and answers only the home network.
 */
public final class PhoneService extends Service implements PhoneTv {
    private static final String TAG = "NirTV";
    private static final String CHANNEL = "phone";
    private static final int NOTIFICATION = 7;
    private static final int KEY_HOME = 3;
    private static final int KEY_CENTER = 23;
    private static final int KEY_POWER = 26;
    private static final int KEY_WAKE = 224;
    private static final int KEY_PASTE = 279;
    /** Until the app has read what was pasted. */
    private static final long PASTED_MS = 1500;
    private static final long LOOK_MS = 4000;
    private static final int ICON_PX = 128;
    private static final Map<String, Integer> KEYS = new HashMap<>();

    static {
        KEYS.put("up", 19);
        KEYS.put("down", 20);
        KEYS.put("left", 21);
        KEYS.put("right", 22);
        KEYS.put("ok", KEY_CENTER);
        KEYS.put("back", 4);
        KEYS.put("play", 85);
        KEYS.put("louder", 24);
        KEYS.put("quieter", 25);
        KEYS.put("mute", 164);
    }

    private static final String NOT_APPROVED = "חסר אישור בטלוויזיה. במסך הבית של NirTV לחץ על סמל הטלפון ועל ״אישור הגישה״.";
    private static final String NO_ANSWER = "הטלוויזיה לא ענתה. נסה שוב.";

    /** Serving phones right now. */
    private static volatile boolean serving;

    private PhoneLink remote;
    private PhoneServer server;
    private PhoneName name;
    private PowerManager.WakeLock awake;
    private WifiManager.MulticastLock multicast;
    private BroadcastReceiver sleep;
    private BroadcastReceiver installs;
    /** Grows whenever the home screen may show other apps. Begins with the time, so that a phone sees a restart too. */
    private final AtomicLong changes = new AtomicLong(System.currentTimeMillis());
    /** Kept here, because the preferences would let go of it. */
    private final SharedPreferences.OnSharedPreferenceChangeListener choice =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
                    changes.incrementAndGet();
                }
            };

    static boolean isServing() {
        return serving;
    }

    static boolean isTurnedOn(Context context) {
        return prefs(context).getBoolean("on", false);
    }

    static void turnOn(Context context) {
        prefs(context).edit().putBoolean("on", true).apply();
        start(context);
    }

    /** With a new secret for the next time, so that no phone that was connected can come back by itself. */
    static void turnOff(Context context) {
        prefs(context).edit().remove("on").remove("secret").apply();
        context.stopService(new Intent(context, PhoneService.class));
    }

    /** Where the person turned it on. After a start of the device, or when the system had ended it. */
    static void startIfOn(Context context) {
        if (isTurnedOn(context) && !serving) {
            start(context);
        }
    }

    private static void start(Context context) {
        try {
            context.startForegroundService(new Intent(context, PhoneService.class));
        } catch (IllegalStateException e) {
            // Newer versions of Android forbid it while no window of this app shows. The home screen tries again.
            Log.w(TAG, "phone: " + e);
        }
    }

    /** What the phone shows that it scanned the code on this TV. */
    static synchronized String secret(Context context) {
        SharedPreferences prefs = prefs(context);
        String secret = prefs.getString("secret", null);
        if (secret == null) {
            byte[] random = new byte[18];
            new SecureRandom().nextBytes(random);
            secret = Base64.encodeToString(random, Base64.URL_SAFE | Base64.NO_WRAP);
            prefs.edit().putString("secret", secret).commit();
        }
        return secret;
    }

    private static synchronized String name(Context context) {
        SharedPreferences prefs = prefs(context);
        String name = prefs.getString("name", null);
        if (name == null) {
            name = "nirtv-" + Integer.toString(36 * 36 * 36 + new SecureRandom().nextInt(35 * 36 * 36 * 36), 36) + ".local";
            prefs.edit().putString("name", name).commit();
        }
        return name;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("phone", Context.MODE_PRIVATE);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            startForeground(NOTIFICATION, notification());
        } catch (IllegalStateException e) {
            // The system brought it back at a time when it does not allow this. The home screen tries again.
            Log.w(TAG, "phone: " + e);
            stopSelf();
            return;
        }
        if (!isTurnedOn(this)) {
            stopSelf();
            return;
        }
        // Left by 1.0-beta3.
        prefs(this).edit().remove("keys").remove("service").apply();
        try {
            remote = new PhoneLink(TvLink.get(this).key(), getPackageCodePath());
            server = new PhoneServer(this, secret(this), PhoneServer.PORT);
        } catch (IOException | GeneralSecurityException e) {
            Log.w(TAG, "phone: " + e);
            stopSelf();
            return;
        }
        server.start();
        name = new PhoneName(name());
        name.start();
        // Without these the phone could not turn the device on: it would sleep too deeply to hear it.
        awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nirtv:phone");
        awake.acquire();
        multicast = getApplicationContext().getSystemService(WifiManager.class).createMulticastLock("nirtv:phone");
        multicast.acquire();
        sleep = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                stayReachable();
            }
        };
        Ui.listen(this, sleep, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        installs = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                changes.incrementAndGet();
            }
        };
        IntentFilter packages = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        packages.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packages.addAction(Intent.ACTION_PACKAGE_CHANGED);
        packages.addDataScheme("package");
        Ui.listen(this, installs, packages);
        getSharedPreferences("home", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(choice);
        stayReachable();
        serving = true;
    }

    /** Newer versions cut the network of a sleeping device for every app that is not on their list. */
    private void stayReachable() {
        if (Build.VERSION.SDK_INT >= 34 && !getSystemService(PowerManager.class).isExemptFromLowPowerStandby()) {
            TvLink.get(this).stayReachable(getPackageName(), null);
        }
    }

    private Notification notification() {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "שלט בנייד", NotificationManager.IMPORTANCE_MIN));
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.phone)
                .setContentTitle("השלט בנייד פועל")
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, PhoneActivity.class),
                        PendingIntent.FLAG_IMMUTABLE))
                .build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        return isTurnedOn(this) ? START_STICKY : START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        serving = false;
        if (sleep != null) {
            unregisterReceiver(sleep);
            unregisterReceiver(installs);
            getSharedPreferences("home", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(choice);
        }
        if (server != null) {
            server.close();
        }
        if (name != null) {
            name.close();
        }
        if (multicast != null) {
            multicast.release();
            awake.release();
        }
        final PhoneLink open = remote;
        if (open != null) {
            // Closing says goodbye over the network, which the main thread may not do.
            new Thread(new Runnable() {
                @Override
                public void run() {
                    open.close();
                }
            }).start();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public String name() {
        return name(this);
    }

    @Override
    public String address() {
        Inet4Address address = PhoneName.homeAddress();
        return address == null ? null : address.getHostAddress();
    }

    @Override
    public boolean isOn() {
        return getSystemService(PowerManager.class).isInteractive();
    }

    @Override
    public void warm() {
        remote.warm();
    }

    private String send(String line) {
        try {
            remote.send(line);
            return null;
        } catch (AdbClient.NotApprovedException | ConnectException e) {
            return NOT_APPROVED;
        } catch (IOException e) {
            Log.w(TAG, "phone: " + e);
            return NO_ANSWER;
        }
    }

    @Override
    public String press(final String key) {
        if (!isOn()) {
            wake();
            send("key " + KEY_WAKE);
            return null;
        }
        if (key.equals("home") && HomeWatch.isHome(this)) {
            startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return null;
        }
        final Integer code = key.equals("home") ? Integer.valueOf(KEY_HOME) : key.equals("power")
                ? Integer.valueOf(KEY_POWER) : KEYS.get(key);
        if (code == null && !key.equals("hold")) {
            return "הכפתור הזה לא מוכר.";
        }
        return send(code == null ? "hold " + KEY_CENTER : "key " + code);
    }

    @SuppressWarnings("deprecation") // Nothing else turns a screen on without a window.
    private void wake() {
        getSystemService(PowerManager.class).newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "nirtv:wake").acquire(3000);
    }

    @Override
    public String type(final String text) {
        if (text.isEmpty()) {
            return null;
        }
        if (text.matches("[ -~]+")) {
            return send("text " + Base64.encodeToString(text.getBytes(StandardCharsets.US_ASCII), Base64.NO_WRAP));
        }
        // There are no keys for other letters, but a text field takes them all from the clipboard.
        final ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("", text));
        String problem = send("key " + KEY_PASTE);
        if (Build.VERSION.SDK_INT >= 28) {
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    clipboard.clearPrimaryClip();
                }
            }, PASTED_MS);
        }
        return problem;
    }

    /** The apps on the home screen that are installed, in its order. Only the main thread changes what it shows. */
    private List<Apps.App> shown() {
        FutureTask<List<Apps.App>> look = new FutureTask<>(new Callable<List<Apps.App>>() {
            @Override
            public List<Apps.App> call() {
                List<Apps.App> shown = new ArrayList<>();
                for (Apps.App app : new Apps(PhoneService.this).visible()) {
                    if (app.installed) {
                        shown.add(app);
                    }
                }
                return shown;
            }
        });
        new Handler(Looper.getMainLooper()).post(look);
        try {
            return look.get(LOOK_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException | ExecutionException | TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String open(String id) {
        Intent intent = null;
        for (Apps.App app : shown()) {
            if (app.packageName.equals(id)) {
                intent = app.openIntent();
            }
        }
        if (intent == null) {
            return "האפליקציה כבר לא במסך הבית.";
        }
        wake();
        if (HomeWatch.isHome(this)) {
            // Only the home screen may open others while it does not show.
            startActivity(intent);
            HomeWatch.opened(this, intent);
            return null;
        }
        return send("start " + intent.getComponent().flattenToString());
    }

    @Override
    public long changes() {
        return changes.get();
    }

    @Override
    public App[] apps() {
        List<App> apps = new ArrayList<>();
        for (Apps.App app : shown()) {
            apps.add(new App(app.packageName, app.label));
        }
        return apps.toArray(new App[0]);
    }

    @Override
    public byte[] icon(String app) {
        Drawable drawable;
        try {
            drawable = getPackageManager().getApplicationIcon(app);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
        Bitmap bitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, ICON_PX, ICON_PX);
        drawable.draw(new Canvas(bitmap));
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, png);
        return png.toByteArray();
    }

    @Override
    public byte[] asset(String file) {
        try (InputStream in = file.equals("regular.ttf") ? getResources().openRawResource(R.font.google_sans_regular)
                : file.equals("medium.ttf") ? getResources().openRawResource(R.font.google_sans_medium)
                : getAssets().open("phone/" + file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[8192];
            int n;
            while ((n = in.read(part)) > 0) {
                out.write(part, 0, n);
            }
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }
}
