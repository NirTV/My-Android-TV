package io.github.nirtv.home;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Shows what is new in our apps, and installs it or not, as the person decides. */
public final class UpdatesActivity extends Activity implements Updates.Progress {
    private LinearLayout list;
    private TextView action;
    private TextView refuse;
    private boolean busy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = Ui.panelScreen(this, "עדכונים");
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setPadding(0, 0, 0, Ui.dp(this, 16));
        scroll.addView(list);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        action = Ui.button(this, "", null);
        refuse = Ui.button(this, "לא מעוניין", null);
        refuse.setVisibility(View.GONE);
        LinearLayout buttons = new LinearLayout(this);
        buttons.addView(action);
        buttons.addView(refuse);
        page.addView(buttons);
        check();
    }

    private void say(String title, String detail) {
        list.removeAllViews();
        line(title, 22, Ui.TEXT, 0);
        if (detail != null) {
            line(detail, 17, Ui.DIM, 8);
        }
    }

    private void line(String text, int sp, int color, int top) {
        TextView view = Ui.text(this, text, sp, color);
        view.setLineSpacing(0, 1.2f);
        view.setPadding(0, Ui.dp(this, top), 0, 0);
        list.addView(view, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void offer(String label, final Runnable onClick) {
        refuse.setVisibility(View.GONE);
        action.setVisibility(label == null ? View.GONE : View.VISIBLE);
        action.setText(label);
        action.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClick.run();
            }
        });
        if (label != null) {
            action.requestFocus();
        }
    }

    private void check() {
        say("בודק אם יש גרסה חדשה", null);
        offer(null, null);
        Updates.check(getApplicationContext(), new Updates.Checked() {
            @Override
            public void done(List<Updates.Update> updates, String error) {
                if (isDestroyed()) {
                    return;
                }
                if (error != null) {
                    say("הבדיקה לא הצליחה", error);
                    offerCheck();
                } else if (updates.isEmpty()) {
                    say("הכול מעודכן", null);
                    offerCheck();
                } else {
                    List<Updates.Update> wanted = new ArrayList<>();
                    for (Updates.Update u : updates) {
                        if (!Updates.declined(UpdatesActivity.this, u)) {
                            wanted.add(u);
                        }
                    }
                    if (wanted.isEmpty()) {
                        showDeclined(updates);
                    } else {
                        show(wanted);
                    }
                }
            }
        });
    }

    private void offerCheck() {
        offer("בדוק שוב", new Runnable() {
            @Override
            public void run() {
                check();
            }
        });
    }

    private void showDeclined(final List<Updates.Update> updates) {
        say("אין עדכון חדש", "יש עדכון שבחרת לא להתקין. אפשר לחזור אליו בכל זמן.");
        offer("הצג את העדכון שדחיתי", new Runnable() {
            @Override
            public void run() {
                show(updates);
            }
        });
    }

    private void show(final List<Updates.Update> updates) {
        list.removeAllViews();
        for (Updates.Update u : updates) {
            line(u.name, 22, Ui.TEXT, list.getChildCount() == 0 ? 0 : 22);
            line("גרסה \u2068" + u.versionName + "\u2069 במקום \u2068" + u.installed + "\u2069", 16, Ui.DIM, 2);
            for (String news : u.news) {
                line("• " + news, 17, Ui.TEXT, 6);
            }
        }
        offer("עדכן עכשיו", new Runnable() {
            @Override
            public void run() {
                busy = true;
                offer(null, null);
                say("מתחיל", null);
                Updates.install(getApplicationContext(), updates, UpdatesActivity.this);
            }
        });
        refuse.setVisibility(View.VISIBLE);
        refuse.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Updates.decline(UpdatesActivity.this, updates);
                finish();
            }
        });
    }

    @Override
    public void downloading(Updates.Update update, int percent) {
        say("מוריד את " + update.name, percent + "%");
    }

    @Override
    public void installing(Updates.Update update) {
        say("מתקין את " + update.name, update.packageName.equals(getPackageName())
                ? "מסך הבית ייסגר לרגע וייפתח מחדש. אל תכבה את הסטרימר."
                : "אל תכבה את הסטרימר.");
    }

    @Override
    public void done(String error) {
        busy = false;
        if (isDestroyed()) {
            return;
        }
        if (error == null) {
            say("העדכון הותקן", null);
        } else {
            say("העדכון לא הושלם", error + "\nהגרסה הקודמת ממשיכה לעבוד.");
        }
        offerCheck();
    }

    @Override
    public void onBackPressed() {
        if (!busy) {
            super.onBackPressed();
        }
    }
}
