package io.github.nirtv.home;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Notices that the home screen keeps failing. Android gives up on an app that crashes twice within
 * two minutes, so the way out has to be offered already after the first crash.
 */
final class CrashGuard {
    static final long SETTLE_MS = 10000;
    private static final long RECENT_MS = 2 * 60000;
    /** Starts that ended with neither a crash report nor a working screen, such as a freeze. */
    private static final int FAILED_STARTS = 2;

    static void watch(final Context context) {
        final Thread.UncaughtExceptionHandler system = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable error) {
                try {
                    crashed(context);
                } finally {
                    if (system != null) {
                        system.uncaughtException(thread, error);
                    }
                }
            }
        });
    }

    /** Written at once, because the process is about to end. */
    static void crashed(Context context) {
        prefs(context).edit().putLong("crash", System.currentTimeMillis()).commit();
    }

    /** @return true when the home screen should not even try to start */
    static boolean starting(Context context) {
        SharedPreferences prefs = prefs(context);
        long since = System.currentTimeMillis() - prefs.getLong("crash", 0);
        int starts = prefs.getInt("starts", 0);
        if (since >= 0 && since < RECENT_MS || starts >= FAILED_STARTS) {
            return true;
        }
        prefs.edit().putInt("starts", starts + 1).commit();
        return false;
    }

    static void settled(Context context) {
        if (prefs(context).getInt("starts", 0) != 0) {
            prefs(context).edit().putInt("starts", 0).apply();
        }
    }

    /** @return true while it is not sure that the home screen works, so the way out has to stay ready */
    static boolean isTroubled(Context context) {
        SharedPreferences prefs = prefs(context);
        long since = System.currentTimeMillis() - prefs.getLong("crash", 0);
        return since >= 0 && since < RECENT_MS || prefs.getInt("starts", 0) != 0;
    }

    static void tryAgain(Context context) {
        prefs(context).edit().clear().commit();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("crash", Context.MODE_PRIVATE);
    }

    private CrashGuard() {}
}
