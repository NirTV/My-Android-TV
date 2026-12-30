package io.github.nirtv.home;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Fits the app to a new device on the TV itself, one step on each screen. Each step finds out by itself that it is done. */
public final class SetupActivity extends Activity {
    /** The person opened it, rather than the home screen. */
    static final String EXTRA_ASKED = "asked";

    private static final int LOOK_MS = 1000;
    /** How long the device may take to let the app in after debugging was turned on. */
    private static final long OPENS_MS = 10000;
    private static final long HOME_MS = 5000;
    private static final long RESTART_MS = 45000;
    private static final String[] STAGES = {"גישה למכשיר", "מסך הבית", "הקלה על המכשיר", "הפעלה מחדש ובדיקה",
            "מסך הבית המקורי"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TextView[] stages = new TextView[STAGES.length];
    private LinearLayout pane;
    private LinearLayout buttons;
    /** The screen that shows now. */
    private Setup.Step shown;
    /** Something runs, and its answer will change the screen. */
    private boolean busy;
    private long silentSince;
    private boolean probing;
    private final Runnable look = new Runnable() {
        @Override
        public void run() {
            look();
            handler.postDelayed(this, LOOK_MS);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout[] panes = Ui.panes(this, "הגדרת המכשיר");
        for (int i = 0; i < STAGES.length; i++) {
            stages[i] = Ui.text(this, STAGES[i], 17, Ui.DIM);
            stages[i].setPadding(Ui.dp(this, 16), Ui.dp(this, i == 0 ? 30 : 15), Ui.dp(this, 16), 0);
            panes[0].addView(stages[i]);
        }
        pane = panes[1];
        pane.setPadding(Ui.dp(this, 28), Ui.dp(this, 28), Ui.dp(this, 28), Ui.dp(this, 26));
        if (state == null && getIntent().getBooleanExtra(EXTRA_ASKED, false)) {
            Setup.again(this);
        }
        Setup.watch(this);
        show(Setup.step(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(look);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(look);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        // The question stays until it has an answer.
        if (shown != Setup.Step.CHECK) {
            finish();
        }
    }

    private void go(Setup.Step step) {
        busy = false;
        Setup.go(this, step);
        show(step);
    }

    /** Moves on when the step on the screen was done meanwhile, such as in the system's settings. */
    private void look() {
        if (busy) {
            return;
        }
        Setup.Step now = Setup.step(this);
        if (now != shown) {
            show(now);
            return;
        }
        switch (now) {
            case DEVELOPER:
                if (isSet(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) || isSet(Settings.Global.ADB_ENABLED)) {
                    go(Setup.Step.DEBUGGING);
                }
                break;
            case DEBUGGING:
                if (isSet(Settings.Global.ADB_ENABLED)) {
                    probe();
                } else {
                    silentSince = 0;
                }
                break;
            default:
        }
    }

    private boolean isSet(String setting) {
        return Settings.Global.getInt(getContentResolver(), setting, 0) == 1;
    }

    private void probe() {
        if (probing) {
            return;
        }
        probing = true;
        if (silentSince == 0) {
            silentSince = SystemClock.elapsedRealtime();
        }
        TvLink.get(this).isOpen(new TvLink.Callback() {
            @Override
            public void done(String error) {
                probing = false;
                if (isDestroyed() || shown != Setup.Step.DEBUGGING) {
                    return;
                }
                if (error == null) {
                    go(Setup.Step.APPROVE);
                } else if (silentSince != 0 && SystemClock.elapsedRealtime() - silentSince > OPENS_MS) {
                    go(Setup.Step.LIMITED);
                }
            }
        });
    }

    private void show(Setup.Step step) {
        shown = step;
        int stage = step == Setup.Step.HOME ? 1 : step == Setup.Step.LIGHTEN ? 2
                : step == Setup.Step.RESTART || step == Setup.Step.CHECK || step == Setup.Step.UNDONE ? 3
                : step == Setup.Step.ORIGINAL ? 4 : step == Setup.Step.DONE ? 5 : 0;
        for (int i = 0; i < stages.length; i++) {
            stages[i].setText(i < stage ? STAGES[i] + "  ✓" : STAGES[i]);
            stages[i].setTextColor(i == stage && step != Setup.Step.INTRO ? Ui.TEXT : Ui.DIM);
            stages[i].setTypeface(i == stage && step != Setup.Step.INTRO ? Ui.medium(this)
                    : getResources().getFont(R.font.google_sans_regular));
        }
        switch (step) {
            case INTRO:
                page("נתאים את המסך למכשיר שלך", "זה לוקח כחמש דקות. הכול נשאר במכשיר, ואפשר לבטל כל שינוי.");
                next("בוא נתחיל", Setup.Step.DEVELOPER);
                later();
                break;
            case DEVELOPER:
                page("פתיחת אפשרויות המפתחים", "במסך שייפתח עומדים על ״גרסת Build״ ולוחצים OK שבע פעמים. "
                        + "אחר כך חוזרים לכאן עם כפתור החזרה.\n\nאם נפתח מסך אחר: הגדרות > מערכת > מידע.");
                settings(Settings.ACTION_DEVICE_INFO_SETTINGS);
                later();
                break;
            case DEBUGGING:
                silentSince = 0;
                page("הפעלת ניפוי באגים", "במסך שייפתח מפעילים את ״ניפוי באגים ב-USB״ וחוזרים לכאן. לא צריך כבל.\n\n"
                        + "אם נפתח מסך אחר: הגדרות > מערכת > אפשרויות למפתחים.");
                settings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
                later();
                break;
            case APPROVE:
                approve();
                break;
            case HOME:
                if (HomeWatch.isHome(this)) {
                    go(Setup.Step.LIGHTEN);
                    return;
                }
                page("NirTV יהיה מסך הבית", "הוא ייפתח בכפתור הבית וגם כשהמכשיר נדלק.");
                button("הפעל", new Runnable() {
                    @Override
                    public void run() {
                        takeHome();
                    }
                });
                later();
                break;
            case LIGHTEN:
                lighten();
                break;
            case RESTART:
                if (!Setup.isWaiting(this) && !canTurnOriginalOff()) {
                    go(Setup.Step.DONE);
                    return;
                }
                page("נפעיל מחדש ונבדוק", "המכשיר ייכבה ויידלק. אחרי זה נשאל כאן אם הכול עובד."
                        + (HomeWatch.isHome(this) ? "" : "\n\nאם נפתח מסך הבית המקורי, פתח את NirTV מרשימת האפליקציות."));
                button("הפעל מחדש", new Runnable() {
                    @Override
                    public void run() {
                        restart();
                    }
                });
                later();
                break;
            case CHECK:
                check();
                break;
            case ORIGINAL:
                if (!canTurnOriginalOff()) {
                    go(Setup.Step.DONE);
                    return;
                }
                page("כיבוי מסך הבית המקורי", "זה מפנה זיכרון, וכפתור הבית יפתח את NirTV. אם הוא נשאר דלוק, הכפתור עלול לפתוח אותו. אפשר להחזיר אותו מההגדרות בכל רגע.\n\n"
                        + "לפני שמסירים את האפליקציה חובה לבחור בהגדרות ״החזרה למצב המקורי״. בלי זה המכשיר יישאר בלי מסך בית.");
                button("כבה", new Runnable() {
                    @Override
                    public void run() {
                        turnOriginalOff();
                    }
                });
                next("השאר דלוק", Setup.Step.DONE);
                break;
            case LIMITED:
                page("מסך הבית מוכן, בלי ההתאמות המתקדמות", "המכשיר הזה לא מאפשר אותן לאפליקציה. מסך הבית עובד בלעדיהן.\n\n"
                        + "כדי שכפתור הבית יפתח אותו, בוחרים אותו ברשימה של המכשיר.");
                button("בחירת מסך הבית", new Runnable() {
                    @Override
                    public void run() {
                        open(Settings.ACTION_HOME_SETTINGS);
                    }
                });
                close("סיום");
                break;
            case UNDONE:
                page("מה שכיבינו חזר לעבוד", "לא הייתה תשובה שהכול תקין, ולכן החזרנו את הרכיבים שכובו.\n\n"
                        + "אפשר לכבות אותם אחד אחד, בהגדרות, במסך ״הקלה על הסטרימר״.");
                // Said once.
                Setup.go(this, Setup.Step.DONE);
                shown = Setup.Step.DONE;
                close("למסך הבית");
                break;
            default:
                page("מוכן", "כל מה שנבחר כאן אפשר לשנות בהגדרות, בגלגל השיניים.");
                close("למסך הבית");
        }
    }

    private void approve() {
        busy = true;
        page("רק רגע, בודק את הגישה", "");
        // Without asking, in case it was approved before.
        TvLink.get(this).hello(false, new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (isDestroyed()) {
                    return;
                }
                if (error == null) {
                    go(Setup.Step.HOME);
                } else {
                    askToApprove(null);
                }
            }
        });
    }

    private void askToApprove(String problem) {
        busy = false;
        page("אישור אחד על המסך", "תופיע שאלה של Android. מסמנים ״אפשר תמיד״ ולוחצים ״אישור״."
                + (problem == null ? "" : "\n\nהאישור עוד לא התקבל. " + problem));
        button("המשך", new Runnable() {
            @Override
            public void run() {
                working("מחכה לאישור", "אם השאלה לא מופיעה תוך חצי דקה, חזור לכאן ונסה שוב.");
                TvLink.get(SetupActivity.this).hello(true, new TvLink.Callback() {
                    @Override
                    public void done(String error) {
                        if (isDestroyed()) {
                            return;
                        }
                        if (error == null) {
                            go(Setup.Step.HOME);
                        } else {
                            askToApprove("אפשר לנסות שוב.");
                        }
                    }
                });
            }
        });
        later();
    }

    /** The original stays on until the person says otherwise in a later step. */
    private void takeHome() {
        if (!OriginalHome.isOff(this)) {
            OriginalHome.keep(this, true);
        }
        working("רק רגע, מפעיל", "");
        TvLink.get(this).takeHome(new TvLink.Callback() {
            @Override
            public void done(String error) {
                waitForHome(error, SystemClock.elapsedRealtime() + HOME_MS);
            }
        });
    }

    /** The system may keep the button for its own home screen whatever was set. */
    private void waitForHome(final String error, final long until) {
        if (isDestroyed()) {
            return;
        }
        if (HomeWatch.isHome(this)) {
            go(Setup.Step.LIGHTEN);
            return;
        }
        if (error == null && SystemClock.elapsedRealtime() < until) {
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    waitForHome(null, until);
                }
            }, 500);
            return;
        }
        busy = false;
        if (error != null) {
            page("לא הצלחנו להגדיר את מסך הבית", error);
            button("נסה שוב", new Runnable() {
                @Override
                public void run() {
                    takeHome();
                }
            });
        } else if (canTurnOriginalOff()) {
            page("כפתור הבית עוד פותח את המסך המקורי", "המכשיר הזה שומר לו את הכפתור. בסוף ההגדרה אפשר לכבות את המסך המקורי, "
                    + "ואז הכפתור יפתח את NirTV.");
        } else {
            page("כפתור הבית עוד פותח את המסך המקורי", "אפשר לנסות לבחור את NirTV ברשימה של המכשיר. "
                    + "אם גם זה לא משנה, פותחים אותו מרשימת האפליקציות.");
            button("בחירת מסך הבית", new Runnable() {
                @Override
                public void run() {
                    open(Settings.ACTION_HOME_SETTINGS);
                }
            });
        }
        next("המשך", Setup.Step.LIGHTEN);
    }

    private void lighten() {
        final Map<Lighten.Item, ToggleRow> rows = new LinkedHashMap<>();
        List<Lighten.Item> items = Lighten.items(this, true);
        if (items.isEmpty()) {
            go(Setup.Step.RESTART);
            return;
        }
        page("הקלה על המכשיר", "הרכיבים האלה לא חייבים לעבוד. מה שמומלץ לכבות כבר מסומן באדום, ושום דבר לא נכבה לפני שתאשר.");
        final TextView main = button("", new Runnable() {
            @Override
            public void run() {
                List<String> apps = new ArrayList<>();
                for (Map.Entry<Lighten.Item, ToggleRow> row : rows.entrySet()) {
                    if (!row.getValue().isOn()) {
                        apps.add(row.getKey().app);
                    }
                }
                if (apps.isEmpty()) {
                    go(Setup.Step.RESTART);
                } else {
                    turnOff(apps);
                }
            }
        });
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final ToggleRow.Listener count = new ToggleRow.Listener() {
            @Override
            public void onChange(boolean on) {
                int off = 0;
                for (ToggleRow row : rows.values()) {
                    off += row.isOn() ? 0 : 1;
                }
                main.setText(off == 0 ? "המשך בלי לכבות" : off == 1 ? "כבה רכיב אחד" : "כבה " + off + " רכיבים");
            }
        };
        for (int suggested = 1; suggested >= 0; suggested--) {
            for (Lighten.Item item : items) {
                if (item.suggested == (suggested == 1)) {
                    ToggleRow row = new ToggleRow(this, item.name, item.detail, Ui.TEXT, !item.suggested, count);
                    rows.put(item, row);
                    list.addView(row, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
            }
        }
        count.onChange(true);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setFadingEdgeLength(Ui.dp(this, 32));
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.addView(list);
        LinearLayout.LayoutParams rest = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        rest.bottomMargin = Ui.dp(this, 16);
        pane.addView(scroll, pane.indexOfChild(buttons), rest);
        next("דלג", Setup.Step.RESTART);
    }

    /** Begins with one, since some makers let nothing be turned off, and then there is no point in trying the rest. */
    private void turnOff(final List<String> apps) {
        Setup.tryOut(this, apps);
        working("רק רגע, מכבה", "");
        final List<String> rest = apps.subList(1, apps.size());
        TvLink.get(this).lighten(false, Collections.singletonList(apps.get(0)), new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (isDestroyed()) {
                    return;
                }
                if (error != null && error.contains("SecurityException")) {
                    busy = false;
                    Setup.accept(SetupActivity.this);
                    Setup.go(SetupActivity.this, Setup.Step.RESTART);
                    page("היצרן חוסם כיבוי של רכיבים", "במכשיר הזה אי אפשר לכבות אותם. שום דבר לא השתנה, ומסך הבית עובד כרגיל.");
                    shown = Setup.Step.RESTART;
                    next("המשך", Setup.Step.RESTART);
                } else if (rest.isEmpty()) {
                    turnedOff(apps, error);
                } else {
                    TvLink.get(SetupActivity.this).lighten(false, rest, new TvLink.Callback() {
                        @Override
                        public void done(String error) {
                            turnedOff(apps, error);
                        }
                    });
                }
            }
        });
    }

    private void turnedOff(List<String> apps, String error) {
        Lighten.wentOff(this, apps);
        if (isDestroyed()) {
            return;
        }
        if (error == null) {
            go(Setup.Step.RESTART);
            return;
        }
        busy = false;
        Setup.go(this, Setup.Step.RESTART);
        shown = Setup.Step.RESTART;
        page("לא הכול נכבה", "מה שנשאר דלוק ממשיך לעבוד כרגיל, ואפשר לנסות שוב בהגדרות.\n\n" + error);
        next("המשך", Setup.Step.RESTART);
    }

    private void restart() {
        if (!Setup.isWaiting(this)) {
            Setup.tryOut(this, Collections.<String>emptyList());
        }
        // Android writes down late what is off, so it needs a moment first.
        working("המכשיר ייכבה ויידלק בעוד כחצי דקה", "אל תנתק אותו מהחשמל.");
        TvLink.get(this).restart();
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isDestroyed()) {
                    return;
                }
                busy = false;
                page("המכשיר לא נכבה לבד", "נתק אותו מהחשמל לכמה שניות וחבר שוב. כשיידלק נשאל כאן אם הכול עובד.");
                close("סגירה");
            }
        }, RESTART_MS);
    }

    private void check() {
        if (Setup.isUndoing()) {
            page("רק רגע, מחזיר את מה שכיבינו", "");
            return;
        }
        int back = 0;
        List<String> trial = Setup.onTrial(this);
        for (Lighten.Item item : Lighten.back(this)) {
            back += trial.contains(item.app) ? 1 : 0;
        }
        page("הכול עובד?", "בדוק תמונה, קול, שלט ואינטרנט. "
                + (trial.isEmpty() ? "" : "בלי תשובה תוך שתי דקות נחזיר את מה שכיבינו.")
                + (back == 0 ? "" : "\n\n" + (back == 1 ? "רכיב אחד נדלק" : back + " רכיבים נדלקו")
                + " שוב לבד אחרי ההפעלה. הפרטים במסך ״הקלה על הסטרימר״."));
        button("הכול עובד", new Runnable() {
            @Override
            public void run() {
                Setup.accept(SetupActivity.this);
                show(Setup.Step.ORIGINAL);
            }
        });
        button(trial.isEmpty() ? "משהו לא עובד" : "החזר", new Runnable() {
            @Override
            public void run() {
                Setup.undo(SetupActivity.this);
                page("רק רגע, מחזיר את מה שכיבינו", "");
            }
        });
    }

    /** Only one that is known to be safe to turn off, and that is on. */
    private boolean canTurnOriginalOff() {
        return OriginalHome.find(this) != null && !OriginalHome.isOff(this);
    }

    private void turnOriginalOff() {
        working("רק רגע, מכבה אותו", "");
        OriginalHome.turnOff(this, new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (isDestroyed()) {
                    return;
                }
                if (error == null) {
                    go(Setup.Step.DONE);
                    return;
                }
                busy = false;
                OriginalHome.keep(SetupActivity.this, true);
                boolean wifi = !OriginalHome.wifiNetworks(SetupActivity.this).isEmpty();
                page("מסך הבית המקורי נשאר דלוק", wifi
                        ? "רשת ה-Wi-Fi נשמרה דרכו, וכיבוי שלו היה מנתק את המכשיר. ההסבר איך לפתור את זה בהגדרות, תחת ״מסך הבית של Google״."
                        : error);
                next("המשך", Setup.Step.DONE);
            }
        });
    }

    private void working(String title, String detail) {
        busy = true;
        page(title, detail);
    }

    private void page(String title, String detail) {
        pane.removeAllViews();
        TextView heading = Ui.heading(this, title, 24);
        heading.setPadding(0, 0, 0, Ui.dp(this, 10));
        pane.addView(heading);
        TextView words = Ui.text(this, detail, 17, Ui.DIM);
        words.setLineSpacing(0, 1.3f);
        words.setPadding(0, 0, 0, Ui.dp(this, shown == Setup.Step.LIGHTEN ? 12 : 28));
        pane.addView(words);
        buttons = new LinearLayout(this);
        pane.addView(buttons);
    }

    private TextView button(String label, final Runnable onClick) {
        TextView view = Ui.button(this, label, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClick.run();
            }
        });
        buttons.addView(view);
        if (buttons.getChildCount() == 1) {
            view.requestFocus();
        }
        return view;
    }

    private void next(String label, final Setup.Step step) {
        button(label, new Runnable() {
            @Override
            public void run() {
                go(step);
            }
        });
    }

    private void close(String label) {
        button(label, new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
    }

    private void later() {
        close("אחר כך");
    }

    private void settings(final String action) {
        button("פתח את ההגדרות", new Runnable() {
            @Override
            public void run() {
                open(action);
            }
        });
    }

    private void open(String action) {
        try {
            startActivity(new Intent(action));
        } catch (ActivityNotFoundException | SecurityException e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }
}
