package io.github.nirtv.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.text.TextUtils;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Apps that work only from when the person opens them until the box goes to sleep. Android itself does not
 * start an app at boot after it was stopped, until the person opens it again.
 */
final class OnDemand {
    /** The apps that the person allowed to work only when opened. */
    static Set<String> chosen(Context context) {
        SharedPreferences prefs = prefs(context);
        Set<String> chosen = prefs.getStringSet("apps", null);
        if (chosen == null) {
            chosen = new HashSet<>(Edition.onDemand());
            prefs.edit().putStringSet("apps", chosen).apply();
        }
        return chosen;
    }

    static void choose(Context context, String app, boolean onDemand) {
        Set<String> chosen = new HashSet<>(chosen(context));
        if (onDemand) {
            chosen.add(app);
        } else {
            chosen.remove(app);
        }
        prefs(context).edit().putStringSet("apps", chosen).apply();
    }

    /** Apps of the person that ask to start with the box, and those chosen before. */
    static List<Apps.App> candidates(Context context) {
        List<Apps.App> found = new ArrayList<>();
        for (Apps.App app : new Apps(context).persons()) {
            if (chosen(context).contains(app.packageName) || asksToStart(context, app.packageName)) {
                found.add(app);
            }
        }
        return found;
    }

    private static boolean asksToStart(Context context, String app) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(app, PackageManager.GET_PERMISSIONS);
            return info.requestedPermissions != null
                    && Arrays.asList(info.requestedPermissions).contains("android.permission.RECEIVE_BOOT_COMPLETED");
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Whether nothing has started the app since it was last stopped. */
    private static boolean isStopped(Context context, String app) {
        try {
            return (context.getPackageManager().getApplicationInfo(app, 0).flags & ApplicationInfo.FLAG_STOPPED) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return true;
        }
    }

    /** Stops the chosen apps that started since the last time, except those in use and those that play. */
    static void stop(final Context context, Set<String> inUse, final TvLink.Callback callback) {
        final List<String> apps = new ArrayList<>();
        for (String app : chosen(context)) {
            if (!inUse.contains(app) && !isStopped(context, app)) {
                apps.add(app);
            }
        }
        if (apps.isEmpty()) {
            return;
        }
        TvLink.get(context).stop(apps, new TvLink.Callback() {
            @Override
            public void done(String error) {
                SharedPreferences.Editor edit = prefs(context).edit();
                for (String app : apps) {
                    if (isStopped(context, app)) {
                        edit.putBoolean("stopped " + app, true);
                    }
                }
                edit.apply();
                if (callback != null) {
                    callback.done(error);
                }
            }
        });
    }

    /** Once after the box started: stops what started with it, and counts what did so although it was stopped. */
    static void afterBoot(Context context, Set<String> opened) {
        SharedPreferences prefs = prefs(context);
        SharedPreferences.Editor edit = prefs.edit();
        for (String app : chosen(context)) {
            if (prefs.getBoolean("stopped " + app, false) && !opened.contains(app) && !isStopped(context, app)) {
                edit.putInt("times " + app, prefs.getInt("times " + app, 0) + 1)
                        .putLong("last " + app, System.currentTimeMillis()).remove("stopped " + app);
            }
        }
        edit.apply();
        stop(context, opened, null);
    }

    /** The person opened an app, so from now on it does not run by itself. */
    static void opened(Context context, String app) {
        if (prefs(context).getBoolean("stopped " + app, false)) {
            prefs(context).edit().remove("stopped " + app).apply();
        }
    }

    /** What the switch of an app means now, and whether something started it all the same. */
    static String describe(Context context, String app) {
        if (!chosen(context).contains(app)) {
            return "מתחילה לעבוד ברקע כשהסטרימר עולה.";
        }
        SharedPreferences prefs = prefs(context);
        int times = prefs.getInt("times " + app, 0);
        return "עולה רק כשפותחים אותה, ונסגרת כשהסטרימר נכבה."
                + (app.equals("com.spotify.tv.android") ? " הטלפון יראה את הטלוויזיה ב-Spotify רק אחרי הפתיחה." : "")
                + (times == 0 ? "" : "\nמשהו בסטרימר הפעיל אותה בכל זאת " + (times == 1 ? "פעם אחת, ב-" : times
                + " פעמים, לאחרונה ב-") + new SimpleDateFormat("d.M, HH:mm", Locale.US)
                .format(new Date(prefs.getLong("last " + app, 0))) + ". היא נסגרה שוב.");
    }

    /** Reads which apps play now out of "dumpsys media_session". */
    static Set<String> playing(List<String> dump) {
        Set<String> playing = new HashSet<>();
        String app = "";
        for (String line : dump) {
            String text = line.trim();
            if (text.startsWith("package=")) {
                app = text.substring(8);
            } else if (text.startsWith("state=PlaybackState {state=PLAYING") || text.startsWith("state=PlaybackState {state=3,")) {
                playing.add(app);
            }
        }
        return playing;
    }

    /** The shell command that stops these apps, null for none. */
    static String script(List<String> apps, Set<String> playing) {
        List<String> commands = new ArrayList<>();
        for (String app : apps) {
            if (!app.matches("[\\w.]+") || app.startsWith("io.github.nirtv.")) {
                throw new IllegalArgumentException(app);
            }
            if (!playing.contains(app)) {
                commands.add("am force-stop --user 0 " + app);
            }
        }
        return commands.isEmpty() ? null : TextUtils.join("; ", commands);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("on demand", Context.MODE_PRIVATE);
    }

    private OnDemand() {}
}
