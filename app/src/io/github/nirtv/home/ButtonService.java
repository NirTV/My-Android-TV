package io.github.nirtv.home;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.PowerManager;
import android.os.Looper;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Turns the chosen remote button into a TV input button, and has the home screen waiting whenever
 * the box is turned on.
 */
public final class ButtonService extends AccessibilityService implements ButtonLogic.Tv {
    interface Learner {
        void onLearned();
    }

    private static ButtonService running;
    private static Learner learner;

    /** One press can open more than one window. */
    private static final long SAME_PRESS_MS = 1500;
    /** The box may show its original home screen before this service starts. */
    /** After the box woke, once it has settled down. */
    private static final long KEEP_OFF_MS = 90000;
    private static final long BOOT_MS = 3 * 60000;
    private static final long UPDATE_MS = 2 * 60000;
    /** When to look, after the box woke or the original home screen came up, whether ours is there. */
    private static final long[] LOOK_AGAIN_MS = {1000, 3000, 8000};
    /** For this long after waking, any window of the original home screen is taken for the home screen. */
    private static final long WAKING_MS = 15000;
    /** Longer than the home screen needs to show that it works. */
    private static final long TURN_OFF_MS = CrashGuard.SETTLE_MS + 5000;

    private final ButtonLogic logic = new ButtonLogic(this);
    private String buttonApp = "";
    private long lastOpened;
    private boolean dreaming;
    private boolean asleep;
    private long wokeAt = -WAKING_MS;
    /** The app whose window opened last since the box fell asleep, null when none was seen. */
    private String front;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /**
     * The box can bring up its original home screen after it wakes, and without a window event that
     * could be seen here. An app that something opened on purpose, such as casting, is left alone.
     */
    private final Runnable look = new Runnable() {
        @Override
        public void run() {
            if (!asleep && !visiting && !HomeActivity.inFront && (front == null || OriginalHome.isKnown(front))) {
                openHome();
            }
        }
    };
    /** The box started, and what started with it was not looked at yet. */
    private boolean booted;
    /** Apps that the person opened since then. */
    private final Set<String> opened = new HashSet<>();
    /** Something of the system may have turned on an app that the person turned off. */
    private final Runnable keepOff = new Runnable() {
        @Override
        public void run() {
            Lighten.keepOff(ButtonService.this, null);
            if (booted) {
                booted = false;
                OnDemand.afterBoot(ButtonService.this, opened);
            }
        }
    };
    /** The last code that the Home button sent, 0 when it was not seen. */
    static int homeCode;
    /** The last window of the original home screen that was seen, for finding out why it came up. */
    static String originalWindow = "";
    /** The person opened the original home screen, and has not left it yet. */
    private static boolean visiting;

    private static final String NAME = "io.github.nirtv.home/io.github.nirtv.home.ButtonService";
    /** Shell commands that turn this service off and on, and leave other services as they are. */
    static final String RECONNECT =
            "all=$(settings get secure enabled_accessibility_services); rest=; IFS=:; for s in $all; do"
            + " case $s in null|" + NAME + "|io.github.nirtv.home/.ButtonService) ;; *) rest=$rest$s:;; esac; done; unset IFS;"
            + " if [ -n \"$rest\" ]; then settings put secure enabled_accessibility_services \"${rest%:}\";"
            + " else settings delete secure enabled_accessibility_services; fi; sleep 1;"
            + " settings put secure enabled_accessibility_services \"${rest}" + NAME + "\" &&"
            + " settings put secure accessibility_enabled 1; sleep 2";

    /** Whether the person has it on. The system can still have ended it. */
    static boolean isTurnedOn(Context context) {
        String all = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        for (String name : (all == null ? "" : all).split(":")) {
            if (new ComponentName(context, ButtonService.class).equals(ComponentName.unflattenFromString(name))) {
                return true;
            }
        }
        return false;
    }

    static void setVisiting(boolean on) {
        visiting = on;
    }
    /**
     * Goes home as the box falls asleep rather than as it wakes: the home screen is then there at
     * once, the app that was open stops, and something that wakes the box to show itself, such as
     * casting, is not covered.
     */
    private final BroadcastReceiver sleep = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                fellAsleep();
                endOriginal();
                openHome();
                turnOriginalOff.run();
                keepOff.run();
                OnDemand.stop(ButtonService.this, Collections.<String>emptySet(), null);
            } else if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                woke();
            } else {
                dreaming = Intent.ACTION_DREAMING_STARTED.equals(intent.getAction());
            }
        }
    };

    /** The original home screen is on only while the person uses it, and as a way out of trouble. */
    private final Runnable turnOriginalOff = new Runnable() {
        @Override
        public void run() {
            if (OriginalHome.isLeftOn(ButtonService.this) && !CrashGuard.isTroubled(ButtonService.this)) {
                OriginalHome.turnOff(ButtonService.this, null);
            }
        }
    };

    /** Using the original home screen ends when the box is turned off. */
    private void endOriginal() {
        visiting = false;
        if (OriginalHome.isVisited(this)) {
            OriginalHome.setVisited(this, false);
        }
        if (OriginalHome.chosen(this)) {
            OriginalHome.choose(this, true);
        }
    }

    private void fellAsleep() {
        asleep = true;
        front = null;
        handler.removeCallbacks(look);
        handler.removeCallbacks(keepOff);
        // The system may end this service during a long sleep.
        prefs(this).edit().putBoolean("asleep", true).apply();
    }

    private void woke() {
        asleep = false;
        dreaming = false;
        wokeAt = SystemClock.elapsedRealtime();
        prefs(this).edit().remove("asleep").apply();
        if (OriginalHome.isKnown(front)) {
            openHome();
        }
        lookAgain();
        turnOffSoon();
        keepOffLater();
    }

    /** The person came back from the original home screen. */
    static void cameBack() {
        if (running != null) {
            running.turnOffSoon();
        }
    }

    private void keepOffLater() {
        handler.removeCallbacks(keepOff);
        handler.postDelayed(keepOff, KEEP_OFF_MS);
    }

    private void turnOffSoon() {
        handler.removeCallbacks(turnOriginalOff);
        handler.postDelayed(turnOriginalOff, TURN_OFF_MS);
    }

    private void lookAgain() {
        handler.removeCallbacks(look);
        for (long delay : LOOK_AGAIN_MS) {
            handler.postDelayed(look, delay);
        }
    }

    /** @return false when the person chose to use the original home screen */
    private boolean openHome() {
        if (OriginalHome.chosen(this)) {
            return false;
        }
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setClass(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }

    static boolean isLearned(Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs.getInt("code", 0) != 0 || prefs.getInt("scan", 0) != 0
                || !prefs.getString("app", "").isEmpty();
    }

    static boolean isRunning() {
        return running != null;
    }

    /** The phone app asked the TV for another input. */
    static void inputOpened(InputWay way) {
        if (running != null) {
            running.logic.inputOpened(reaction(way), SystemClock.uptimeMillis());
        }
    }

    /** The same as pressing the button. @return false when the service is off */
    static boolean openInputList() {
        final ButtonService service = running;
        if (service == null) {
            return false;
        }
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                service.openInput();
            }
        });
        return true;
    }

    private static int reaction(InputWay way) {
        return way.result.equals(InputWay.MENU) ? MENU : way.isFixed() ? FIXED : MOVES;
    }

    /** The TV goes to another input that was chosen here, so Home has to bring it back. */
    static void inputMoved() {
        if (running != null) {
            running.logic.inputOpened(MOVES, SystemClock.uptimeMillis());
        }
    }

    /** How long the box has been awake, in milliseconds. */
    static long sinceWaking() {
        long now = SystemClock.elapsedRealtime();
        return running == null ? now : Math.min(now, now - running.wokeAt);
    }

    static void trying(boolean on) {
        if (running != null) {
            running.logic.trying(on);
        }
    }

    static void learn(Learner l) {
        learner = l;
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("button", Context.MODE_PRIVATE);
    }

    /** @param app the app that the button opens, when the button itself cannot be seen */
    private static void saveButton(ButtonService service, int keyCode, int scanCode, String app) {
        prefs(service).edit().putInt("code", keyCode).putInt("scan", scanCode)
                .putString("app", app).apply();
        service.logic.setButton(keyCode, scanCode);
        service.buttonApp = app;
    }

    @Override
    protected void onServiceConnected() {
        running = this;
        Setup.watch(this);
        SharedPreferences prefs = prefs(this);
        logic.setButton(prefs.getInt("code", 0), prefs.getInt("scan", 0));
        buttonApp = prefs.getString("app", "");
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_DREAMING_STARTED);
        filter.addAction(Intent.ACTION_DREAMING_STOPPED);
        Ui.listen(this, sleep, filter);
        if (!prefs.getBoolean("home always ours", false)) {
            // Up to 3.12, moving to the original gave it the Home button for as long as it was not undone.
            prefs.edit().putBoolean("home always ours", true).apply();
            endOriginal();
        }
        if (!getSystemService(PowerManager.class).isInteractive()) {
            fellAsleep();
        } else {
            boolean wasOff = SystemClock.elapsedRealtime() < BOOT_MS || prefs.getBoolean("asleep", false);
            booted = SystemClock.elapsedRealtime() < BOOT_MS;
            if (wasOff) {
                endOriginal();
            }
            if (justUpdated() || wasOff) {
                openHome();
                woke();
            } else {
                turnOffSoon();
                keepOffLater();
            }
        }
    }

    /** An update closes the home screen, and the system then shows the original one instead. True once for each. */
    private boolean justUpdated() {
        long updated;
        try {
            updated = getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
        SharedPreferences prefs = prefs(this);
        if (updated == prefs.getLong("updated", 0)) {
            return false;
        }
        prefs.edit().putLong("updated", updated).apply();
        return Math.abs(System.currentTimeMillis() - updated) < UPDATE_MS;
    }

    @Override
    public void onDestroy() {
        if (running != null) {
            running = null;
            handler.removeCallbacksAndMessages(null);
            unregisterReceiver(sleep);
        }
        super.onDestroy();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == ButtonLogic.KEY_HOME || code == ButtonLogic.KEY_ALL_APPS) {
            homeCode = code;
        }
        if (learner != null && ButtonLogic.canBeButton(code)) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                Learner l = learner;
                learner = null;
                saveButton(this, code, event.getScanCode(), "");
                l.onLearned();
            }
            return true;
        }
        return logic.onKey(code, event.getScanCode(),
                event.getAction() == KeyEvent.ACTION_DOWN, event.getEventTime());
    }

    @Override
    public void key(int keyCode) {
        TvLink.get(this).key(keyCode, new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (error != null) {
                    toast(error);
                }
            }
        });
    }

    @Override
    public int openInput() {
        InputWay way = InputWay.saved(this);
        if (way == null) {
            if (!ButtonActivity.isOpen()) {
                startActivity(new Intent(this, ButtonActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            return 0;
        }
        if (way.isNetwork()) {
            if (TvInputs.get(this).isAway()) {
                showThisBox();
            }
            startActivity(new Intent(this, InputsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            return 0;
        }
        TvLink.get(this).openInput(way.command, new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (error != null) {
                    toast(error);
                }
            }
        });
        return reaction(way);
    }

    /**
     * The system would open its default home screen, which on Google TV can stay the original one.
     * While the box is asleep or shows its screensaver, the press is needed to wake it.
     */
    @Override
    public boolean goHome() {
        if (dreaming || !getSystemService(PowerManager.class).isInteractive() || !openHome()) {
            return false;
        }
        visiting = false;
        front = null;
        lookAgain();
        if (OriginalHome.isLeftOn(this)) {
            turnOffSoon(); // The Wi-Fi network may have been joined again.
        }
        return true;
    }

    @Override
    public boolean controlsTv() {
        InputWay way = InputWay.saved(this);
        return way != null && !way.isNetwork();
    }

    @Override
    public void showThisBox() {
        InputWay way = InputWay.saved(this);
        if (way != null && way.isNetwork()) {
            TvInputs.get(this).back(new TvInputs.Callback() {
                @Override
                public void ready() {}

                @Override
                public void codeNeeded(boolean wrongBefore) {}

                @Override
                public void failed(String error) {
                    toast(error);
                }
            });
            return;
        }
        TvLink.get(this).showThisBox();
    }

    @Override
    public void controlModeChanged(boolean on) {
        toast(on ? "השלט שולט עכשיו בטלוויזיה. לחיצה על הבית מחזירה לסטרימר."
                : "השלט חזר לשלוט בסטרימר.");
    }

    @Override
    public void offerOriginalHome() {
        startActivity(new Intent(this, OriginalActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    /**
     * Some boxes open the button's app themselves and never report the key. Then the app opening
     * is the press: close it, and do what the button is for.
     */
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || event.getPackageName() == null) {
            return;
        }
        String app = event.getPackageName().toString();
        if (asleep && getSystemService(PowerManager.class).isInteractive()) {
            woke();
        }
        if (OriginalHome.isKnown(app)) {
            originalWindow = String.valueOf(event.getClassName());
            if (visiting) {
                front = app;
                return;
            }
            // It came up without a key press that could be seen here.
            if (asleep) {
                front = app; // Covered when the box wakes.
            } else if (OriginalHome.isHomeWindow(this, event.getClassName())
                    || SystemClock.elapsedRealtime() - wokeAt < WAKING_MS) {
                front = app;
                if (openHome()) {
                    lookAgain();
                    turnOffSoon();
                }
            }
            return;
        }
        if (!(asleep && app.equals(getPackageName())) && !app.equals("android")
                && !app.equals("com.android.systemui")) {
            front = app;
            if (!app.equals(getPackageName())) {
                visiting = false;
                if (booted) {
                    opened.add(app);
                }
                OnDemand.opened(this, app);
            }
        }
        if (learner != null && canBeButtonApp(app)) {
            Learner l = learner;
            learner = null;
            saveButton(this, 0, 0, app);
            lastOpened = event.getEventTime();
            performGlobalAction(GLOBAL_ACTION_BACK);
            l.onLearned();
        } else if (app.equals(buttonApp)) {
            boolean same = event.getEventTime() - lastOpened < SAME_PRESS_MS;
            lastOpened = event.getEventTime();
            if (!same) {
                performGlobalAction(GLOBAL_ACTION_BACK);
                logic.shortPress(event.getEventTime());
            }
        }
    }

    private boolean canBeButtonApp(String app) {
        if (Shortcut.find(app) != null) {
            return false; // It would become impossible to use: opening it would count as the button.
        }
        return !app.equals(getPackageName()) && !app.startsWith("com.android.") && !app.equals("android")
                && !app.startsWith("com.google.android.") && getPackageManager().getLeanbackLaunchIntentForPackage(app) != null
                || app.startsWith("com.xiaomi.") || app.startsWith("com.mitv.");
    }

    @Override
    public void onInterrupt() {}
}
