package io.github.nirtv.home;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;

/**
 * The light look, for a device with little memory: one still picture, flat panels, nothing that moves and no
 * widgets. It turns on by itself on such a device, and the switch in the settings decides over that.
 */
final class Light {
    /** A choice and not a measurement. Boxes that are sold with 2 GB show about 1.9 and keep the full look. */
    private static final long LITTLE = 1536L << 20;

    static boolean isOn(Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs.contains("on") ? prefs.getBoolean("on", false) : isWeak(context);
    }

    static void set(Context context, boolean on) {
        prefs(context).edit().putBoolean("on", on).apply();
        // The menus would go on showing the glass of the other look.
        Wallpaper.blurred = null;
    }

    private static boolean isWeak(Context context) {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        return manager.isLowRamDevice() || info.totalMem > 0 && info.totalMem < LITTLE;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("light", Context.MODE_PRIVATE);
    }

    private Light() {}
}
