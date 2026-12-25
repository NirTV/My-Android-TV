package io.github.nirtv.home;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Moves to the box's original home screen and back. It also opens when the home screen keeps
 * crashing, so it is drawn plainly and shares no pictures or fonts with it.
 */
public final class OriginalActivity extends Activity {
    static final String EXTRA_CRASHED = "crashed";

    private TextView title;
    private TextView detail;
    private LinearLayout buttons;
    private boolean working;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        page.setGravity(Gravity.CENTER_VERTICAL);
        page.setPadding(Ui.dp(this, 160), 0, Ui.dp(this, 160), 0);
        page.setBackground(new Backdrop());
        title = text(28, Ui.TEXT);
        page.addView(title);
        detail = text(18, Ui.DIM);
        detail.setLineSpacing(0, 1.3f);
        detail.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 28));
        page.addView(detail);
        buttons = new LinearLayout(this);
        page.addView(buttons, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(page);
        ask();
    }

    /** Also on the way back from the network settings. */
    @Override
    protected void onResume() {
        super.onResume();
        if (!working && !getIntent().getBooleanExtra(EXTRA_CRASHED, false) && OriginalHome.isLeftOn(this)) {
            turnOff();
        }
    }

    private TextView text(int sp, int color) {
        TextView view = new TextView(this);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        return view;
    }

    private void show(String heading, String text) {
        title.setText(heading);
        detail.setText(text);
        buttons.removeAllViews();
    }

    private void button(String label, final Runnable onClick) {
        TextView view = text(18, Ui.TEXT);
        view.setText(label);
        view.setPadding(Ui.dp(this, 22), Ui.dp(this, 11), Ui.dp(this, 22), Ui.dp(this, 11));
        view.setTextColor(Ui.onFocus(Ui.TEXT));
        view.setBackground(Ui.focusable(this, Ui.CONTROL, 24));
        view.setDefaultFocusHighlightEnabled(false);
        view.setFocusable(true);
        view.setClickable(true);
        view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClick.run();
            }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginEnd(Ui.dp(this, 14));
        buttons.addView(view, params);
        if (buttons.getChildCount() == 1) {
            view.requestFocus();
        }
    }

    /** Shows whether the original home screen is on. OK turns it over, which also opens it when it goes on. */
    private void toggle(final boolean on) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 22), 0, Ui.dp(this, 18), 0);
        row.setBackground(Ui.focusable(this, Ui.CONTROL, 24));
        row.setDefaultFocusHighlightEnabled(false);
        row.setFocusable(true);
        row.setClickable(true);
        TextView label = text(18, Ui.TEXT);
        label.setText(on ? "דלוק" : "כבוי");
        label.setTextColor(Ui.onFocus(Ui.TEXT));
        label.setDuplicateParentStateEnabled(true);
        label.setPadding(0, Ui.dp(this, 11), 0, Ui.dp(this, 11));
        row.addView(label);
        final Toggle toggle = new Toggle(this, on);
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        beside.setMarginStart(Ui.dp(this, 14));
        row.addView(toggle, beside);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (toggle.isOn() != on) {
                    return;
                }
                toggle.set(!on);
                toggle.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (on) {
                            turnOff();
                        } else {
                            visit();
                        }
                    }
                }, Toggle.MOVE_MS + 100);
            }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginEnd(Ui.dp(this, 14));
        buttons.addView(row, params);
        if (buttons.getChildCount() == 1) {
            row.requestFocus();
        }
    }

    private void ask() {
        if (getIntent().getBooleanExtra(EXTRA_CRASHED, false)) {
            boolean known = OriginalHome.find(this) != null;
            show("מסך הבית נתקל בבעיה", "אפשר לנסות לפתוח אותו שוב, או " + (known
                    ? "להדליק את מסך הבית של Google עד הכיבוי הבא של הסטרימר." : "לבחור את מסך הבית המקורי."));
            button("נסה שוב", new Runnable() {
                @Override
                public void run() {
                    CrashGuard.tryAgain(OriginalActivity.this);
                    startActivity(new Intent(OriginalActivity.this, HomeActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    finish();
                }
            });
            if (known) {
                toOriginalButton();
            } else {
                openButton("בחירת מסך הבית", new Intent(Settings.ACTION_HOME_SETTINGS));
            }
        } else if (OriginalHome.find(this) == null) {
            show("מסך הבית המקורי נשאר דלוק", "עוד לא נבדק אם אפשר לכבות אותו בדגם הזה. כפתור הבית פותח תמיד את המסך שלך.");
            openButton("בחירת מסך הבית", new Intent(Settings.ACTION_HOME_SETTINGS));
            closeButton();
        } else if (OriginalHome.chosen(this)) {
            show("מסך הבית של Google דלוק", "הוא ייכבה, והמסך שלך יחזור, כשתלחץ על חזרה או כשתכבה את הסטרימר.");
            button("חזרה למסך הבית שלי", new Runnable() {
                @Override
                public void run() {
                    CrashGuard.tryAgain(OriginalActivity.this);
                    go(true);
                }
            });
            closeButton();
        } else if (!OriginalHome.isOff(this)) {
            String networks = OriginalHome.wifiNetworks(this);
            boolean wifi = !networks.isEmpty() && !OriginalHome.isVisited(this);
            show("מסך הבית של Google " + (wifi ? "עדיין דלוק" : "דלוק"), !wifi
                    ? OriginalHome.isKept(this) ? "הוא תופס זיכרון גם כשלא משתמשים בו. אפשר לכבות אותו עם המתג. כפתור הבית פותח תמיד את המסך שלך."
                    : "הוא ייכבה כשתכבה את הסטרימר, או עכשיו, עם המתג. כפתור הבית פותח תמיד את המסך שלך."
                    : "כיבוי שלו היה מוחק רשת Wi-Fi שנשמרה בהתקנה הראשונה, ומנתק את הסטרימר: \u2068" + networks + "\u2069.\n"
                    + "פתח את הגדרות הרשת, בחר בה, ״שכח רשת״, והתחבר אליה שוב עם הסיסמה. כשתחזור לכאן הוא ייכבה לבד.");
            if (wifi) {
                openButton("הגדרות הרשת", new Intent(Settings.ACTION_WIFI_SETTINGS));
            }
            toggle(true);
            button("עבור אליו", new Runnable() {
                @Override
                public void run() {
                    visit();
                }
            });
            closeButton();
            return;
        } else {
            show("מסך הבית של Google כבוי", "הוא לא ייפתח במקום המסך שלך ולא תופס זיכרון.\n"
                    + "אם תדליק אותו, הוא ייפתח עכשיו. כפתור הבית יחזיר אותך למסך שלך, וכשתכבה את הסטרימר הוא ייכבה שוב.");
            toggle(false);
            closeButton();
        }
        button("הגדרות הסטרימר", new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            }
        });
    }

    private void toOriginalButton() {
        button("הדלק ועבור אליו", new Runnable() {
            @Override
            public void run() {
                go(false);
            }
        });
    }

    /** Opens it like any app: the Home button still opens the person's own home screen. */
    private void visit() {
        show("רק רגע, פותח אותו", "");
        working = true;
        ButtonService.setVisiting(true);
        TvLink.get(this).visitOriginal(new TvLink.Callback() {
            @Override
            public void done(String error) {
                working = false;
                if (error == null) {
                    OriginalHome.setVisited(OriginalActivity.this, true);
                } else {
                    ButtonService.setVisiting(false);
                }
                if (isDestroyed()) {
                    return;
                }
                if (error == null) {
                    finish();
                } else {
                    failed(false, error);
                }
            }
        });
    }

    private void turnOff() {
        OriginalHome.setVisited(this, false);
        working = true;
        show("רק רגע, מכבה אותו", "");
        OriginalHome.turnOff(this, new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (isDestroyed()) {
                    return;
                }
                working = false;
                if (error == null || !OriginalHome.wifiNetworks(OriginalActivity.this).isEmpty()) {
                    ask();
                    return;
                }
                show("הכיבוי לא הצליח", error);
                button("נסה שוב", new Runnable() {
                    @Override
                    public void run() {
                        turnOff();
                    }
                });
                closeButton();
            }
        });
    }

    private void closeButton() {
        button("ביטול", new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
    }

    private void go(final boolean mine) {
        if (mine) {
            OriginalHome.choose(this, true);
        }
        show("רק רגע, עובר מסך בית", "");
        TvLink.get(this).switchHome(mine, new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (isDestroyed()) {
                    return;
                }
                if (error == null) {
                    OriginalHome.choose(OriginalActivity.this, mine);
                    if (mine) {
                        ButtonService.cameBack();
                    }
                    finish();
                } else {
                    failed(mine, error);
                }
            }
        });
    }

    /** Without the link, the person can still do it by hand on the system's own screens. */
    private void failed(final boolean mine, String error) {
        final Intent original = mine ? null : OriginalHome.openIntent(this);
        show("המעבר האוטומטי לא הצליח", error + "\n" + (mine
                ? "אפשר לבחור את ״" + getString(R.string.app_name) + "״ בהגדרות, תחת אפליקציית הבית."
                : original != null ? "מסך הבית של Google דלוק, ואפשר לפתוח אותו עכשיו."
                : "אפשר להדליק ידנית: פתח את דף האפליקציה, בחר ״הפעלה״, וחזור לכאן."));
        if (mine) {
            openButton("בחירת מסך הבית", new Intent(Settings.ACTION_HOME_SETTINGS));
        } else if (original != null) {
            button("פתח את המקורי", new Runnable() {
                @Override
                public void run() {
                    if (getIntent().getBooleanExtra(EXTRA_CRASHED, false)) {
                        OriginalHome.choose(OriginalActivity.this, false);
                    } else {
                        OriginalHome.setVisited(OriginalActivity.this, true);
                        ButtonService.setVisiting(true);
                    }
                    startActivity(original);
                }
            });
        } else {
            openButton("פתח את דף האפליקציה", new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", OriginalHome.find(this), null)));
        }
        button("נסה שוב", new Runnable() {
            @Override
            public void run() {
                if (mine || getIntent().getBooleanExtra(EXTRA_CRASHED, false)) {
                    go(mine);
                } else {
                    visit();
                }
            }
        });
    }

    private void openButton(String label, final Intent intent) {
        button(label, new Runnable() {
            @Override
            public void run() {
                try {
                    startActivity(intent);
                } catch (android.content.ActivityNotFoundException e) {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                }
            }
        });
    }
}
