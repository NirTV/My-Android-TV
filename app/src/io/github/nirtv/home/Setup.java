package io.github.nirtv.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import java.util.ArrayList;
import java.util.List;

/**
 * How far the setup of this device got, kept across restarts. What it turned off is on trial until the person
 * says after a restart that all works. Without an answer it comes back by itself, also after a crash or a power cut.
 */
final class Setup {
    enum Step {
        INTRO, DEVELOPER, DEBUGGING, APPROVE, HOME, LIGHTEN, RESTART, CHECK, ORIGINAL, DONE,
        /** Off the usual way: this device does not let the app in, and what was turned off came back. */
        LIMITED, UNDONE
    }

    static final long ANSWER_MS = 2 * 60000;
    /** Right after a start the link may not be there yet. */
    private static final long RETRY_MS = 15000;
    private static final int TRIES = 8;

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static boolean watching;
    private static boolean undoing;

    static Step step(Context context) {
        if (isWaiting(context) && startsSince(context) > 0) {
            return Step.CHECK;
        }
        try {
            Step step = Step.valueOf(prefs(context).getString("step", ""));
            return step == Step.CHECK ? Step.RESTART : step;
        } catch (IllegalArgumentException e) {
            return Step.INTRO;
        }
    }

    static void go(Context context, Step step) {
        SharedPreferences.Editor edit = prefs(context).edit().putString("step", step.name());
        if (step == Step.DONE || step == Step.LIMITED) {
            edit.putBoolean("finished", true);
        }
        edit.commit();
    }

    /** From the beginning, when the person opens it again. What is done already is passed over. */
    static void again(Context context) {
        Step step = step(context);
        if (step == Step.DONE || step == Step.LIMITED || step == Step.UNDONE) {
            go(context, Step.INTRO);
        }
    }

    static boolean isFinished(Context context) {
        return prefs(context).getBoolean("finished", false);
    }

    /** Whether the home screen should open the setup now: once on a new device, and when it has something to ask or say. */
    static boolean isDue(Context context) {
        Step step = step(context);
        if (step == Step.CHECK || step == Step.UNDONE) {
            return true;
        }
        SharedPreferences prefs = prefs(context);
        if (prefs.getBoolean("offered", false) || isFinished(context)) {
            return false;
        }
        prefs.edit().putBoolean("offered", true).apply();
        return true;
    }

    /** Remembers what is about to go off, before it does. */
    static void tryOut(Context context, List<String> apps) {
        prefs(context).edit().putInt("boot", boot(context)).putString("apps", TextUtils.join(",", apps)).commit();
    }

    static boolean isWaiting(Context context) {
        return prefs(context).contains("boot");
    }

    static List<String> onTrial(Context context) {
        List<String> apps = new ArrayList<>();
        for (String app : prefs(context).getString("apps", "").split(",")) {
            if (!app.isEmpty()) {
                apps.add(app);
            }
        }
        return apps;
    }

    private static int startsSince(Context context) {
        int since = boot(context) - prefs(context).getInt("boot", 0);
        return since < 0 ? 2 : since;
    }

    private static int boot(Context context) {
        return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    /** Whether an answer is waited for, or what was on trial is coming back. */
    static boolean isWatching() {
        return watching || undoing;
    }

    static boolean isUndoing() {
        return undoing;
    }

    /** All works. */
    static void accept(Context context) {
        prefs(context).edit().remove("boot").remove("apps").putString("step", Step.ORIGINAL.name()).commit();
    }

    /**
     * Called whenever the app starts. Gives the person two minutes to answer, and does not even ask when an
     * earlier start already ended without an answer.
     */
    static void watch(Context anyContext) {
        final Context context = anyContext.getApplicationContext();
        if (watching || !isWaiting(context) || startsSince(context) == 0) {
            return;
        }
        watching = true;
        HANDLER.postDelayed(new Runnable() {
            @Override
            public void run() {
                watching = false;
                if (isWaiting(context)) {
                    undo(context);
                }
            }
        }, startsSince(context) > 1 ? 0 : ANSWER_MS);
    }

    /** Turns on what was on trial. */
    static void undo(Context context) {
        if (!undoing) {
            undoing = true;
            undo(context.getApplicationContext(), TRIES);
        }
    }

    private static void undo(final Context context, final int tries) {
        final List<String> off = new ArrayList<>();
        List<String> trial = onTrial(context);
        for (Lighten.Item item : Lighten.items(context, false)) {
            if (trial.contains(item.app)) {
                off.add(item.app);
            }
        }
        if (off.isEmpty()) {
            undoing = false;
            prefs(context).edit().remove("boot").remove("apps").putString("step", Step.UNDONE.name())
                    .putBoolean("finished", true).commit();
            return;
        }
        if (tries == 0) {
            undoing = false; // It still waits, so the next start tries again.
            return;
        }
        TvLink.get(context).lighten(true, off, new TvLink.Callback() {
            @Override
            public void done(String error) {
                HANDLER.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        undo(context, tries - 1);
                    }
                }, error == null ? 0 : RETRY_MS);
            }
        });
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("setup", Context.MODE_PRIVATE);
    }

    private Setup() {}
}
