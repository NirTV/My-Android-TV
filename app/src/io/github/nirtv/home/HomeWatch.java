package io.github.nirtv.home;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * What has to happen around the home screen: the original one goes off again after it was used, and what the
 * person turned off stays off. It hears no keys and sees no other app. All it knows is when this home screen
 * shows, and when the device starts, wakes and goes to sleep.
 */
final class HomeWatch {
    static final int KEY_TV_INPUT = 178;
    static final int KEY_BACK = 4;
    static final int KEY_UP = 19;
    static final int KEY_CENTER = 23;

    /** Longer than the home screen needs to show that it works. */
    private static final long SETTLED_MS = CrashGuard.SETTLE_MS + 5000;
    /** After the device woke or started, once it has settled down. */
    private static final long KEEP_OFF_MS = 90000;
    /** While the device stays on, looking more often would only be a load. */
    private static final long KEEP_OFF_AGAIN_MS = 3600000;
    private static final int JOB = 1;

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static Runnable settled;
    private static Runnable keepOff;
    private static long wokeAt;
    private static long keptOffAt = -KEEP_OFF_AGAIN_MS;
    /** The TV was sent to another input from here. */
    private static boolean moved;
    /** Apps that were opened from here since this app started. */
    private static final Set<String> OPENED = new HashSet<>();

    /** With the app itself. As the home screen of the device it stays there. */
    static void start(final Context app) {
        settled = new Runnable() {
            @Override
            public void run() {
                settled(app);
            }
        };
        keepOff = new Runnable() {
            @Override
            public void run() {
                keepOff(app);
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        Ui.listen(app, new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                    fellAsleep(app);
                } else {
                    wokeAt = SystemClock.elapsedRealtime();
                    HANDLER.removeCallbacks(keepOff);
                    HANDLER.postDelayed(keepOff, KEEP_OFF_MS);
                }
            }
        }, filter);
    }

    /** Using the original home screen ends when the device is turned off. */
    private static void fellAsleep(Context app) {
        HANDLER.removeCallbacks(keepOff);
        endOriginal(app);
        if (isHome(app)) {
            // Newer versions of Android may leave this undone, and then the last app is there after waking.
            app.startActivity(new Intent(app, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        turnOriginalOff(app);
        keepOff(app);
        OnDemand.stop(app, Collections.<String>emptySet(), null);
    }

    /** The home screen shows, so the person is no longer in the original one. */
    static void homeShown(Context context) {
        if (OriginalHome.isVisited(context)) {
            OriginalHome.setVisited(context, false);
        }
        PhoneService.startIfOn(context);
        HANDLER.removeCallbacks(settled);
        HANDLER.postDelayed(settled, SETTLED_MS);
    }

    private static void settled(Context app) {
        if (HomeActivity.inFront && !CrashGuard.isTroubled(app)) {
            endOriginal(app);
        }
        turnOriginalOff(app);
        if (SystemClock.elapsedRealtime() - keptOffAt >= KEEP_OFF_AGAIN_MS) {
            keepOff(app);
        }
    }

    private static void endOriginal(Context app) {
        if (OriginalHome.isVisited(app)) {
            OriginalHome.setVisited(app, false);
        }
        if (OriginalHome.chosen(app)) {
            OriginalHome.choose(app, true);
            if (OriginalHome.isKept(app)) {
                TvLink.get(app).takeHome(null);
            }
        }
    }

    private static void turnOriginalOff(Context app) {
        if (OriginalHome.isLeftOn(app) && !CrashGuard.isTroubled(app)) {
            OriginalHome.turnOff(app, null);
        }
    }

    /** Something of the system may have turned on an app that the person turned off. */
    private static void keepOff(Context app) {
        keptOffAt = SystemClock.elapsedRealtime();
        Lighten.keepOff(app, null);
    }

    /** The device started, also when it shows another home screen. */
    static void started(Context context) {
        context.getSystemService(JobScheduler.class).schedule(
                new JobInfo.Builder(JOB, new ComponentName(context, AfterStart.class))
                        .setMinimumLatency(KEEP_OFF_MS).setOverrideDeadline(KEEP_OFF_MS + 30000).build());
    }

    static void afterStart(Context context) {
        keepOff(context);
        OnDemand.afterBoot(context, OPENED);
    }

    /** Whether the system opens this app as the home screen. */
    static boolean isHome(Context context) {
        ResolveInfo home = context.getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
        return home != null && home.activityInfo.packageName.equals(context.getPackageName());
    }

    static void opened(Context context, Intent intent) {
        String app = intent.getComponent() != null ? intent.getComponent().getPackageName() : intent.getPackage();
        if (app != null) {
            OPENED.add(app);
            OnDemand.opened(context, app);
        }
    }

    static void inputMoved() {
        moved = true;
    }

    /** The Home button came here, so the person wants to see this device again. */
    static void homePressed(Context context) {
        if (!moved) {
            return;
        }
        moved = false;
        TvInputs inputs = TvInputs.get(context);
        if (!inputs.isAway()) {
            TvLink.get(context).showThisBox();
            return;
        }
        inputs.back(new TvInputs.Callback() {
            @Override
            public void ready() {}

            @Override
            public void codeNeeded(boolean wrongBefore) {}

            @Override
            public void failed(String error) {}
        });
    }

    /** How long the device has been awake, in milliseconds. */
    static long sinceWaking() {
        return SystemClock.elapsedRealtime() - wokeAt;
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("button", Context.MODE_PRIVATE);
    }

    private HomeWatch() {}
}
