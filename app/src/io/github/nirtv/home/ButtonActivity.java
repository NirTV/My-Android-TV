package io.github.nirtv.home;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Setup of the remote's input button: approve the link, press the button, and then find by trying
 * which command makes this TV change its input.
 */
public final class ButtonActivity extends Activity {
    /** Closes at once when the button is already set up. Used by the installer. */
    static final String EXTRA_IF_NEEDED = "ifneeded";
    /** Only approves the link, for a remote whose own button already changes the TV's input. */
    static final String EXTRA_LINK = "link";

    private TextView step;
    private TextView detail;
    private LinearLayout buttons;
    private String[] commands;
    private CecReport report;
    /** Registering the box anew was already tried. */
    private boolean registered;
    private static boolean open;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getIntent().getBooleanExtra(EXTRA_IF_NEEDED, false) && ButtonService.isLearned(this)) {
            finish();
            return;
        }
        LinearLayout page = Ui.panelScreen(this, "הכפתור " + Box.button() + " בשלט יחליף כניסה בטלוויזיה");
        step = Ui.heading(this, "", 24);
        step.setPadding(0, 0, 0, Ui.dp(this, 10));
        page.addView(step);
        detail = Ui.text(this, "", 17, Ui.DIM);
        detail.setLineSpacing(0, 1.3f);
        detail.setPadding(0, 0, 0, Ui.dp(this, 28));
        page.addView(detail);
        buttons = new LinearLayout(this);
        page.addView(buttons);
        connect();
    }

    @Override
    protected void onDestroy() {
        ButtonService.learn(null);
        if (step != null) {
            ButtonService.trying(false);
        }
        super.onDestroy();
    }

    @Override
    protected void onStart() {
        super.onStart();
        open = true;
    }

    @Override
    protected void onStop() {
        open = false;
        super.onStop();
    }

    static boolean isOpen() {
        return open;
    }

    private void show(String title, String text) {
        step.setText(title);
        detail.setText(text);
        buttons.removeAllViews();
    }

    private void button(String label, final Runnable onClick) {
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
    }

    private void closeButton(String label) {
        button(label, new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
    }

    private void connect() {
        final Runnable retry = new Runnable() {
            @Override
            public void run() {
                connect();
            }
        };
        if (!ButtonService.isRunning()) {
            show("שירות הכפתור כבוי", "הפעל את ״כפתור הכניסה בשלט״ בהגדרות הנגישות, וחזור לכאן.");
            button("פתח הגדרות נגישות", new Runnable() {
                @Override
                public void run() {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    finish();
                }
            });
            return;
        }
        show(getIntent().getBooleanExtra(EXTRA_LINK, false) ? "אשר את החיבור" : "שלב 1 מתוך 2: אשר את החיבור",
                "אם נפתח חלון של ניפוי באגים, סמן ״אפשר תמיד״ ואשר.");
        TvLink.get(this).setUp(new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (isDestroyed()) {
                    return;
                }
                if (error != null) {
                    failed(error, retry);
                } else if (getIntent().getBooleanExtra(EXTRA_LINK, false)) {
                    show("הסטרימר מחובר", "אפשר לחזור למחשב ולהמשיך שם.");
                    closeButton("סיום");
                } else if (ButtonService.isLearned(ButtonActivity.this)) {
                    offerTries();
                } else {
                    learn();
                }
            }
        });
    }

    private void failed(String error, Runnable retry) {
        show("החיבור נכשל", error);
        button("נסה שוב", retry);
    }

    private void learn() {
        show("שלב 2 מתוך 2: לחץ על " + Box.button() + " בשלט",
                Box.whereIsTheButton());
        ButtonService.learn(new ButtonService.Learner() {
            @Override
            public void onLearned() {
                offerTries();
            }
        });
    }

    private void offerTries() {
        if (Box.is(Box.GOTV_Y)) {
            show("הטלוויזיה צריכה להכיר את הכפתור",
                    "ננסה כמה פקודות דרך כבל ה-HDMI, ואחרי כל ניסיון תבחר כאן מה קרה.");
        } else {
            show("איך להגיע לטלוויזיה?",
                    "דרך הרשת הביתית: הכפתור יפתח כאן רשימה של הכניסות. מתאים לטלוויזיית Hisense שמחוברת לאותה רשת. "
                    + "בפעם הראשונה הטלוויזיה מציגה קוד.\n"
                    + "דרך HDMI: ננסה כמה פקודות, ואחרי כל ניסיון תבחר כאן מה קרה.");
        }
        networkButton();
        button("נסה דרך HDMI", new Runnable() {
            @Override
            public void run() {
                commands = InputWay.commands(0);
                registered = false;
                retry();
            }
        });
        button("בחר כפתור אחר בשלט", new Runnable() {
            @Override
            public void run() {
                learn();
            }
        });
    }

    private void attempt(final int index) {
        show(count(index), "שולח פקודה לטלוויזיה. הסתכל על המסך.");
        ButtonService.trying(true);
        TvLink.get(this).openInput(commands[index], new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (isDestroyed()) {
                    return;
                }
                if (error != null) {
                    ButtonService.trying(false);
                    failed(error, new Runnable() {
                        @Override
                        public void run() {
                            attempt(index);
                        }
                    });
                } else if (report == null) {
                    readReport(index);
                } else {
                    askWhatHappened(index);
                }
            }
        });
    }

    private String count(int index) {
        return "ניסיון " + (index + 1) + " מתוך " + commands.length;
    }

    /** After the first command: did it reach the TV at all, and which socket is this box in? */
    private void readReport(final int index) {
        TvLink.get(this).report(new TvLink.Callback() {
            @Override
            public void done(String answer) {
                if (isDestroyed()) {
                    return;
                }
                report = answer != null && answer.startsWith(TvLink.REPORT)
                        ? CecReport.parse(answer.substring(TvLink.REPORT.length())) : new CecReport();
                commands = InputWay.commands(report.own);
                if (report.received()) {
                    askWhatHappened(index);
                } else {
                    noAnswer(index);
                }
            }
        });
    }

    private void noAnswer(final int index) {
        ButtonService.trying(false);
        if (!registered) {
            registered = true;
            show("הטלוויזיה לא ענתה לסטרימר", "רושם את הסטרימר מחדש אצל הטלוויזיה. זה לוקח כ-10 שניות, והמסך יכול להבהב.");
            TvLink.get(this).register(new TvLink.Callback() {
                @Override
                public void done(String error) {
                    if (!isDestroyed()) {
                        retry();
                    }
                }
            });
            return;
        }
        show("הסטרימר לא רשום אצל הטלוויזיה", "נסה לפי הסדר, ואחרי כל שלב בחר ״נסה שוב״:\n"
                + "1. נתק מהחשמל את הטלוויזיה ואת הסטרימר לדקה.\n"
                + "2. חבר את הסטרימר לשקע HDMI אחר בטלוויזיה.\n"
                + "3. החלף את כבל ה-HDMI.\n"
                + "אם זה לא עוזר, צלם את המסך הזה ושלח לי:\n\u200eCEC " + report);
        button("נסה שוב", new Runnable() {
            @Override
            public void run() {
                registered = false;
                retry();
            }
        });
        button("המשך בכל זאת", new Runnable() {
            @Override
            public void run() {
                askWhatHappened(index);
            }
        });
        networkButton();
    }

    private void retry() {
        report = null;
        attempt(0);
    }

    private void askWhatHappened(final int index) {
        show(count(index) + ": מה קרה בטלוויזיה?",
                "תפריט של הטלוויזיה יכול להופיע מעל המסך הזה לכמה שניות.");
        button("לא קרה כלום", new Runnable() {
            @Override
            public void run() {
                ButtonService.trying(false);
                if (index + 1 < commands.length) {
                    attempt(index + 1);
                } else {
                    nothingWorked();
                }
            }
        });
        button("נפתח תפריט", new Runnable() {
            @Override
            public void run() {
                found(index, InputWay.MENU);
            }
        });
        button("עברה לכניסה אחרת", new Runnable() {
            @Override
            public void run() {
                found(index, InputWay.MOVES);
            }
        });
    }

    private void found(int index, String result) {
        ButtonService.trying(false);
        new InputWay(commands[index], result).save(this);
        show("הכפתור " + Box.button() + " מוכן", result.equals(InputWay.MENU)
                ? "לחיצה עליו תפתח את התפריט, והחיצים בשלט ישלטו בו לכמה שניות.\nכפתור הבית מחזיר לסטרימר."
                : "לחיצה עליו תעביר את הטלוויזיה לכניסה האחרת.\nכפתור הבית מחזיר לסטרימר.");
        closeButton("סיום");
    }

    private void nothingWorked() {
        show("הטלוויזיה לא מקבלת פקודה כזאת דרך HDMI", (Box.is(Box.GOTV_Y) ? "את הכניסה מחליפים עם השלט של הטלוויזיה." : "אפשר לנסות דרך הרשת הביתית.") + "\n\u200eCEC " + report
                + " / HOME " + ButtonService.homeCode);
        networkButton();
        closeButton("סיום");
    }

    /** Only for a home with a Hisense TV, the one kind that this way knows. */
    private void networkButton() {
        if (Box.is(Box.GOTV_Y)) {
            return;
        }
        button("התחבר דרך הרשת הביתית", new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(ButtonActivity.this, InputsActivity.class));
                finish();
            }
        });
    }
}
