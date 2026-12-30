package io.github.nirtv.home;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Base64;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.Inet4Address;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The remote on the phone: gives the phone its page, and passes its presses to {@link GoogleRemote}. It runs only
 * after the person turned it on in {@link PhoneActivity}, and answers only the home network.
 */
public final class PhoneService extends Service implements PhoneTv {
    private static final String TAG = "NirTV";
    private static final String CHANNEL = "phone";
    private static final int NOTIFICATION = 7;
    private static final int KEY_HOME = 3;
    private static final int KEY_CENTER = 23;
    private static final long HOLD_MS = 700;
    private static final int KEY_POWER = 26;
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

    private static final String NOT_PAIRED = "צריך לחבר שוב את השלט לטלוויזיה.";
    private static final String NO_SERVICE = "במכשיר הזה לא פועל שירות השלט של Google, ולכן השלט בנייד לא יכול לעבוד בו.";
    private static final String NO_ANSWER = "הטלוויזיה לא ענתה. נסה שוב.";

    /** Serving phones right now. */
    private static volatile boolean serving;

    private GoogleRemote remote;
    private PhoneServer server;
    private PhoneName name;
    private PowerManager.WakeLock awake;
    private WifiManager.MulticastLock multicast;
    private BroadcastReceiver sleep;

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

    private static PhoneKeys keys(Context context) throws GeneralSecurityException {
        SharedPreferences prefs = prefs(context);
        String saved = prefs.getString("keys", null);
        if (saved != null) {
            return PhoneKeys.load(saved);
        }
        PhoneKeys keys = PhoneKeys.generate();
        prefs.edit().putString("keys", keys.save()).commit();
        return keys;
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
        try {
            remote = new GoogleRemote("127.0.0.1", GoogleRemote.PORT, GoogleRemote.PAIRING_PORT, keys(this),
                    new GoogleRemote.Store() {
                        @Override
                        public byte[] service() {
                            String saved = prefs(PhoneService.this).getString("service", null);
                            return saved == null ? null : Base64.decode(saved, Base64.NO_WRAP);
                        }

                        @Override
                        public void service(byte[] certificate) {
                            prefs(PhoneService.this).edit().putString("service", certificate == null ? null
                                    : Base64.encodeToString(certificate, Base64.NO_WRAP)).apply();
                        }
                    });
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
        final GoogleRemote open = remote;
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
    public boolean isPaired() {
        return remote.isPaired();
    }

    private interface Work {
        void run() throws IOException;
    }

    private static String attempt(Work work) {
        try {
            work.run();
            return null;
        } catch (GoogleRemote.NotPairedException e) {
            return NOT_PAIRED;
        } catch (ConnectException e) {
            return NO_SERVICE;
        } catch (IOException e) {
            Log.w(TAG, "phone: " + e);
            return NO_ANSWER;
        }
    }

    @Override
    public String startPairing() {
        wake();
        return attempt(new Work() {
            @Override
            public void run() throws IOException {
                remote.startPairing("NirTV");
            }
        });
    }

    @Override
    public String finishPairing(final String code) {
        final boolean[] right = new boolean[1];
        String problem = attempt(new Work() {
            @Override
            public void run() throws IOException {
                right[0] = remote.finishPairing(code);
            }
        });
        return problem != null || right[0] ? problem : "זה לא הקוד שבטלוויזיה.";
    }

    @Override
    public String press(final String key) {
        if (!isOn()) {
            wake();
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
        return attempt(new Work() {
            @Override
            public void run() throws IOException {
                if (code == null) {
                    remote.hold(KEY_CENTER, HOLD_MS);
                } else {
                    remote.press(code);
                }
            }
        });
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
        return attempt(new Work() {
            @Override
            public void run() throws IOException {
                remote.type(text);
            }
        });
    }

    @Override
    public String open(final String app) {
        Intent intent = getPackageManager().getLeanbackLaunchIntentForPackage(app);
        if (intent == null) {
            return "האפליקציה לא נמצאת בטלוויזיה.";
        }
        wake();
        if (HomeWatch.isHome(this)) {
            // Only the home screen may open others while it does not show.
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            HomeWatch.opened(this, intent);
            return null;
        }
        return attempt(new Work() {
            @Override
            public void run() throws IOException {
                remote.open(app);
            }
        });
    }

    @Override
    public App[] apps() {
        PackageManager packages = getPackageManager();
        List<App> apps = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo info : packages.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
            String id = info.activityInfo.packageName;
            if (!id.equals(getPackageName()) && seen.add(id)) {
                apps.add(new App(id, String.valueOf(info.loadLabel(packages))));
            }
        }
        Collections.sort(apps, new Comparator<App>() {
            @Override
            public int compare(App a, App b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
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
