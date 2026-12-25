package io.github.nirtv.home;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import java.util.Arrays;

/** The Google home screen that the box came with: whether it is in use, and moving to it and back. */
final class OriginalHome {
    /**
     * The home screens that are known to be safe to turn off: Google TV's, and that of the older Android TV.
     * Any other one stays on, because nobody checked what the box is without it.
     */
    static final String[] KNOWN = {"com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher"};
    /** The setup app belongs to it, and the installer turns both off. */
    private static final String SETUP = "com.google.android.tungsten.setupwraith";
    /** What was off before the original was turned on. Earlier versions knew the choice only by it. */
    private static final String MEMO = "nirtv_home_off";
    /** When the person last chose the original, in seconds. Kept outside the app for the scripts. */
    private static final String CHOSEN = "nirtv_home_original";
    private static final String MINE = "io.github.nirtv.home/.HomeActivity";

    /** A shell test: not every box has the setup app. */
    private static final String HAS = "pm list packages | grep -qx package:$p";

    /** Shell commands that turn the original on and open it, while this app stays the home screen. */
    static String visit(String home) {
        return "for p in " + home + " " + SETUP + "; do " + HAS + " || continue; pm enable --user 0 $p || exit 1; done;"
            + " h=$(cmd package resolve-activity --brief -a android.intent.action.MAIN"
            + " -c android.intent.category.HOME -p " + home + " | tail -n 1);"
            + " case $h in " + home + "/*) am start -n $h;; *) echo no original home: $h; exit 1;; esac";
    }

    /** Shell commands that turn the original on, make it the home screen and open it. */
    static String toOriginal(String home) {
        return "off=; for p in " + home + " " + SETUP + "; do"
            + " if pm list packages -d | grep -qx package:$p; then"
            + " pm enable --user 0 $p || exit 1; off=$off$p,; fi; done;"
            + " if [ -n \"$off\" ]; then settings put global " + MEMO + " $off; fi;"
            + " h=$(cmd package resolve-activity --brief -a android.intent.action.MAIN"
            + " -c android.intent.category.HOME -p " + home + " | tail -n 1);"
            + " case $h in " + home + "/*) ;; *) echo no original home: $h; exit 1;; esac;"
            + " cmd package set-home-activity $h || exit 1;"
            + " settings put global " + CHOSEN + " $(date +%s); am start -n $h";
    }

    /** Shell commands that make this app the home screen again and open it. The original stays on. */
    static final String TO_MINE = "am start -n " + MINE + " || exit 1;"
            + " cmd package set-home-activity " + MINE + " || exit 1;"
            + " settings delete global " + CHOSEN + "; settings delete global " + MEMO;

    /** The same without opening it. Since Android 10 this is a role, and some versions only take it by that name. */
    static final String BE_DEFAULT = "cmd role add-role-holder android.app.role.HOME io.github.nirtv.home"
            + " || cmd package set-home-activity " + MINE;

    /** Starts the error when turning the original off would disconnect the box. The networks follow. */
    private static final String WIFI = "wifi belongs to the original home: ";

    /**
     * Shell commands that turn the original off. The setup app goes first: alone it would become the
     * home screen, and restarting the box like that can reset it.
     */
    static String turnOff(String home) {
        return "cmd package set-home-activity " + MINE + " || exit 1;"
            + " p=" + SETUP + "; if " + HAS + "; then pm disable-user --user 0 $p || exit 1; fi;"
            + " pm disable-user --user 0 " + home + " || { " + HAS + " && pm enable --user 0 $p; exit 1; }";
    }

    /** Shell commands that turn the original on and leave it on, without opening it. */
    static String giveBack(String home) {
        return "for p in " + home + " " + SETUP + "; do " + HAS + " || continue; pm enable --user 0 $p || exit 1; done;"
            + " settings delete global " + MEMO + "; settings delete global " + CHOSEN;
    }

    /** For the same reason it has to be on for as long as the setup app is. */
    static String leaveOn(String home) {
        return "pm enable --user 0 " + home;
    }

    /**
     * Android deletes a Wi-Fi network together with the app that saved it, and on this box the setup
     * app saves the first one.
     *
     * @return why the original has to stay on, or null
     */
    static String obstacle(WifiOwners owners, boolean onWifi) {
        if (!owners.networks().isEmpty()) {
            return WIFI + TextUtils.join(", ", owners.networks());
        }
        return owners.isKnown() || !onWifi ? null : "cannot tell who saved the wifi network";
    }

    static WifiOwners wifiOwners(String home) {
        return new WifiOwners(home, SETUP);
    }

    /** The one of this box: the one that is on, or else the one that was on last. Null when it is not a known one. */
    static String find(Context context) {
        SharedPreferences prefs = prefs(context);
        String last = prefs.getString("package", null);
        String installed = null;
        for (String app : KNOWN) {
            if (!isOff(context, app)) {
                if (!app.equals(last)) {
                    prefs.edit().putString("package", app).apply();
                }
                return app;
            }
            if (installed == null && isInstalled(context, app)) {
                installed = app;
            }
        }
        return last != null && isInstalled(context, last) ? last : installed;
    }

    static boolean isKnown(String app) {
        return Arrays.asList(KNOWN).contains(app);
    }

    private static boolean isInstalled(Context context, String app) {
        try {
            context.getPackageManager().getApplicationInfo(app, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Whether there is nothing to turn off. */
    static boolean isOff(Context context) {
        String home = find(context);
        return home != null && isOff(context, home) && isOff(context, SETUP);
    }

    /** Whether neither it nor its setup app is off. */
    static boolean isFullyOn(Context context) {
        String home = find(context);
        return home != null && !isOff(context, home) && (!isInstalled(context, SETUP) || !isOff(context, SETUP));
    }

    private static boolean isOff(Context context, String app) {
        try {
            return !context.getPackageManager().getApplicationInfo(app, 0).enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return true;
        }
    }

    /** The person wants it on, or was not asked yet. Then only they turn it off. */
    static void keep(Context context, boolean on) {
        prefs(context).edit().putBoolean("keep", on).apply();
    }

    static boolean isKept(Context context) {
        return prefs(context).getBoolean("keep", false);
    }

    static void turnOff(final Context context, final TvLink.Callback callback) {
        keep(context, false);
        TvLink.get(context).turnOriginalOff(new TvLink.Callback() {
            @Override
            public void done(String error) {
                int networks = error == null ? -1 : error.indexOf(WIFI);
                prefs(context).edit().putString("wifi networks",
                        networks < 0 ? "" : error.substring(networks + WIFI.length())).apply();
                if (callback != null) {
                    callback.done(error);
                }
            }
        });
    }

    /** The Wi-Fi networks that the box would lose if it were turned off, or an empty text. */
    static String wifiNetworks(Context context) {
        return isOff(context) ? "" : prefs(context).getString("wifi networks", "");
    }

    /** Whether it is on although nobody asked for it. */
    static boolean isLeftOn(Context context) {
        return find(context) != null && !isKept(context) && !chosen(context) && !isVisited(context) && !isOff(context);
    }

    /**
     * Whether the person moved to the original home screen because this one did not work. Only then does
     * the Home button open the original, until the box is turned off. What the system calls the default
     * does not tell: on Google TV that can stay the original one whatever was set.
     */
    static boolean chosen(Context context) {
        long original = 0;
        try {
            ContentResolver settings = context.getContentResolver();
            original = Settings.Global.getLong(settings, CHOSEN, 0);
            if (original == 0 && !TextUtils.isEmpty(Settings.Global.getString(settings, MEMO))) {
                original = 1; // Turned on by an earlier version, which kept no time.
            }
        } catch (RuntimeException e) {
            Log.w("NirTV", "settings: " + e);
        }
        SharedPreferences prefs = prefs(context);
        return Math.max(original, prefs.getLong("original", 0)) > prefs.getLong("mine", 0);
    }

    /** Records the choice in the app too, so that it holds even when the TV link does not work. */
    static void choose(Context context, boolean mine) {
        long now = System.currentTimeMillis() / 1000;
        prefs(context).edit().putLong("original", mine ? 0 : now).putLong("mine", mine ? now : 0).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("original", Context.MODE_PRIVATE);
    }

    /** Whether the person turned it on to look at it. It then stays on until the box is turned off. */
    static boolean isVisited(Context context) {
        return prefs(context).getBoolean("visited", false);
    }

    static void setVisited(Context context, boolean visited) {
        prefs(context).edit().putBoolean("visited", visited).apply();
    }

    /** Whether this is its home screen itself, and not one of its panels, such as quick settings. */
    static boolean isHomeWindow(Context context, CharSequence className) {
        String home = find(context);
        // The window can carry another name than the activity that the system finds.
        String name = className == null ? "" : className.toString();
        String last = name.substring(name.lastIndexOf('.') + 1);
        if (last.contains("Home") || last.contains("Launcher") || last.equals("MainActivity")) {
            return true;
        }
        ResolveInfo found = home == null ? null
                : context.getPackageManager().resolveActivity(home().setPackage(home), 0);
        return found != null && className != null && (className.toString().equals(found.activityInfo.name)
                || className.toString().equals(found.activityInfo.targetActivity));
    }

    /** Opens it without the TV link. Null while it is turned off. */
    static Intent openIntent(Context context) {
        String home = find(context);
        ResolveInfo found = home == null ? null
                : context.getPackageManager().resolveActivity(home().setPackage(home), 0);
        return found == null ? null : home().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .setComponent(new ComponentName(home, found.activityInfo.name));
    }

    private static Intent home() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
    }

    private OriginalHome() {}
}
