package io.github.nirtv.home;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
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

/** Turns off apps of the box that the person does not need, after they saw and approved the list. */
public final class LightenActivity extends Activity {
    private LinearLayout side;
    private LinearLayout pane;
    private TextView memory;
    private View free;
    private View used;
    private TextView since;
    private TextView turnOff;
    private TextView turnOn;
    private TextView status;
    private final Map<Lighten.Item, ToggleRow> rows = new LinkedHashMap<>();
    /** Changes that the box has not finished yet. */
    private int waiting;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout[] panes = Ui.panes(this, "הקלה על הסטרימר");
        side = panes[0];
        pane = panes[1];
        addMemory();
        turnOff = button("כבה הכול", new Runnable() {
            @Override
            public void run() {
                askToTurnOff();
            }
        });
        turnOn = button("הדלק הכול שוב", new Runnable() {
            @Override
            public void run() {
                askToTurnOn();
            }
        });
        View remove = button("הסרת אפליקציות", new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(LightenActivity.this, RemoveActivity.class));
            }
        });
        status = line(side, "", 15, Ui.DIM, 16);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        startGroup(list);
        group(list, "מומלץ לכבות", true);
        group(list, "אפשר לכבות, אם לא משתמשים", false);
        if (!Lighten.isKnownModel()) {
            if (rows.isEmpty()) {
                line(list, "אין כאן רכיבים שמוכר לנו שאפשר לכבות", 20, Ui.TEXT, 18);
            }
            others(list);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFadingEdgeLength(Ui.dp(this, 32));
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.addView(list);
        pane.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        refresh();
        (turnOff.getVisibility() == View.VISIBLE ? turnOff : turnOn.getVisibility() == View.VISIBLE ? turnOn : remove)
                .requestFocus();
        if (Lighten.keepOff(this, new TvLink.Callback() {
            @Override
            public void done(String error) {
                finished(error, "לא הכול נכבה שוב\n");
            }
        })) {
            waiting++;
            status.setText("חלק מהאפליקציות נדלקו מעצמן. מכבה אותן שוב");
        }
    }

    /** What was removed or brought back meanwhile changes the list. */
    @Override
    protected void onRestart() {
        super.onRestart();
        recreate();
    }

    /** Apps that take memory from the start, also when nobody opens them. */
    private void startGroup(LinearLayout list) {
        List<Apps.App> apps = OnDemand.candidates(this);
        if (!apps.isEmpty()) {
            heading(list, "עולות לבד כשהסטרימר נדלק");
        }
        for (final Apps.App app : apps) {
            final ToggleRow[] row = new ToggleRow[1];
            row[0] = new ToggleRow(this, app.label, OnDemand.describe(this, app.packageName), Ui.TEXT,
                    !OnDemand.chosen(this).contains(app.packageName), new ToggleRow.Listener() {
                @Override
                public void onChange(boolean on) {
                    OnDemand.choose(LightenActivity.this, app.packageName, !on);
                    row[0].detail(OnDemand.describe(LightenActivity.this, app.packageName));
                    if (!on) {
                        OnDemand.stop(LightenActivity.this, Collections.<String>emptySet(), new TvLink.Callback() {
                            @Override
                            public void done(String error) {
                                if (!isDestroyed() && waiting == 0) {
                                    refresh();
                                }
                            }
                        });
                    }
                }
            });
            list.addView(row[0], new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    /** What else the maker put in, once the box has answered. Nobody checked what depends on it, so there is no switch. */
    private void others(final LinearLayout list) {
        TvLink.get(this).packages(new TvLink.Callback() {
            @Override
            public void done(String answer) {
                if (isDestroyed() || answer == null || !answer.startsWith(TvLink.REPORT)) {
                    return;
                }
                boolean first = true;
                for (String app : answer.substring(TvLink.REPORT.length()).split(",")) {
                    if (app.isEmpty() || Lighten.isListed(app)) {
                        continue;
                    }
                    if (first) {
                        heading(list, "עוד רכיבים של היצרן");
                        line(list, "לא ידוע עדיין מה תלוי בהם, ולכן אי אפשר לכבות אותם כאן.", 14, Ui.DIM, 0);
                        first = false;
                    }
                    list.addView(new ListRow(LightenActivity.this, "\u200e" + app, null, Ui.DIM, null), new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(LightenActivity.this, 36)));
                }
            }
        });
    }

    private void heading(LinearLayout list, String title) {
        TextView heading = Ui.heading(this, title, 20);
        heading.setPadding(Ui.dp(this, 16), Ui.dp(this, list.getChildCount() == 0 ? 0 : 18), Ui.dp(this, 16), Ui.dp(this, 8));
        list.addView(heading);
    }

    private void group(LinearLayout list, String title, boolean suggested) {
        List<Lighten.Item> on = Lighten.items(this, true);
        List<Lighten.Item> off = Lighten.items(this, false);
        boolean first = true;
        for (final Lighten.Item item : Lighten.all()) {
            if (item.suggested != suggested || !on.contains(item) && !off.contains(item)) {
                continue;
            }
            if (first) {
                heading(list, title);
                first = false;
            }
            ToggleRow row = new ToggleRow(this, item.name, item.detail, Ui.TEXT, on.contains(item), new ToggleRow.Listener() {
                @Override
                public void onChange(boolean turnedOn) {
                    change(turnedOn, Collections.singletonList(item.app));
                }
            });
            rows.put(item, row);
            list.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    /** Names what stops working, and offers less when some of it is a matter of taste. */
    private void askToTurnOff() {
        StringBuilder lost = new StringBuilder();
        boolean suggested = false;
        for (Map.Entry<Lighten.Item, ToggleRow> row : rows.entrySet()) {
            if (row.getValue().isOn()) {
                if (row.getKey().suggested) {
                    suggested = true;
                } else {
                    lost.append(lost.length() == 0 ? "" : ", ").append(row.getKey().name);
                }
            }
        }
        if (lost.length() == 0) {
            changeAll(false, true);
            return;
        }
        AlertDialog.Builder ask = new AlertDialog.Builder(this).setTitle("לכבות את כל האפליקציות ברשימה?")
                .setMessage("אלה יפסיקו לעבוד: " + lost + ".\n\nהן יישארו כבויות עד שתדליק אותן כאן.")
                .setPositiveButton("כבה הכול", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        changeAll(false, true);
                    }
                })
                .setNegativeButton("ביטול", null);
        if (suggested) {
            ask.setNeutralButton("רק המומלצות", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    changeAll(false, false);
                }
            });
        }
        ask.show();
    }

    /** Asks, because this button takes the place of the other one, and one press too many would undo it all. */
    private void askToTurnOn() {
        new AlertDialog.Builder(this).setTitle("להדליק שוב את כל האפליקציות?")
                .setMessage("הן יחזרו לתפוס זיכרון ולעבוד ברקע.")
                .setPositiveButton("הדלק הכול", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        changeAll(true, true);
                    }
                })
                .setNegativeButton("השאר כבויות", null).show();
    }

    /** @param all also those that are not suggested */
    private void changeAll(boolean on, boolean all) {
        List<String> apps = new ArrayList<>();
        for (Map.Entry<Lighten.Item, ToggleRow> row : rows.entrySet()) {
            if (row.getValue().isOn() != on && (all || row.getKey().suggested)) {
                row.getValue().set(on);
                apps.add(row.getKey().app);
            }
        }
        if (!apps.isEmpty()) {
            change(on, apps);
        }
    }

    private void change(final boolean on, final List<String> apps) {
        // Only from before the first one went off, or every later press would make the gain look smaller.
        final long before = Lighten.items(this, false).isEmpty() ? info().availMem >> 20 : 0;
        waiting++;
        status.setText(on ? "רק רגע, מדליק" : "רק רגע, מכבה");
        TvLink.get(this).lighten(on, apps, new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (!on) {
                    Lighten.wentOff(LightenActivity.this, apps);
                    if (before != 0) {
                        Lighten.prefs(LightenActivity.this).edit().putLong("before first", before)
                                .putLong("at", System.currentTimeMillis()).apply();
                    }
                }
                finished(error, on ? "לא הכול נדלק\n" : "לא הכול נכבה\n");
            }
        });
    }

    private void finished(String error, String failure) {
        if (isDestroyed()) {
            return;
        }
        waiting--;
        if (error != null) {
            status.setText(failure + error);
        } else if (waiting == 0) {
            status.setText("");
        }
        if (waiting == 0) {
            refresh();
        }
    }

    /** Shows what is really on and off, also when a change did not work. */
    private void refresh() {
        List<Lighten.Item> on = Lighten.items(this, true);
        boolean anyOn = false;
        boolean off = false;
        int returned = 0;
        for (Map.Entry<Lighten.Item, ToggleRow> row : rows.entrySet()) {
            boolean isOn = on.contains(row.getKey());
            row.getValue().set(isOn);
            anyOn |= isOn;
            String history = Lighten.history(this, row.getKey().app);
            if (history != null) {
                returned++;
                row.getValue().detail(history + "\n" + row.getKey().detail);
            }
            off |= !isOn;
        }
        // First what appears, so that the focus has where to go.
        turnOn.setVisibility(off ? View.VISIBLE : turnOn.getVisibility());
        showButton(turnOff, anyOn);
        showButton(turnOn, off);
        if (returned > 0 && status.length() == 0) {
            status.setText((returned == 1 ? "אפליקציה אחת נדלקה מעצמה וכובתה שוב." : returned
                    + " אפליקציות נדלקו מעצמן וכובו שוב.") + " הפרטים ברשימה.");
        }

        ActivityManager.MemoryInfo info = info();
        long available = info.availMem >> 20;
        long total = info.totalMem >> 20;
        memory.setText(available + " MB מתוך " + total);
        free.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, available));
        used.setLayoutParams(new LinearLayout.LayoutParams(0, 0, Math.max(0, total - available)));
        long before = Lighten.prefs(this).getLong("before first", 0);
        since.setVisibility(before != 0 && off ? View.VISIBLE : View.GONE);
        since.setText(sinceThen(before));
    }

    private void showButton(View button, boolean show) {
        if (!show && button.isFocused()) {
            // Not to a switch, where one more press would undo the first.
            (button == turnOff ? turnOn : turnOff).requestFocus();
        }
        button.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void addMemory() {
        line(side, "זיכרון פנוי", 16, Ui.DIM, 16);
        memory = line(side, "", 20, Ui.TEXT, 6);
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(Ui.shape(this, Ui.CONTROL, 3));
        free = new View(this);
        free.setBackground(Ui.shape(this, 0xFF34A853, 3));
        bar.addView(free);
        used = new View(this);
        bar.addView(used);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 6));
        size.setMargins(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 4));
        side.addView(bar, size);
        since = line(side, "", 14, Ui.DIM, 8);
    }

    private String sinceThen(long before) {
        boolean restarted = System.currentTimeMillis() - SystemClock.elapsedRealtime() > Lighten.prefs(this).getLong("at", 0);
        return "לפני הכיבוי היו פנויים " + before + " MB."
                + (restarted ? "" : "\nההשוואה מדויקת יותר אחרי הפעלה מחדש של הסטרימר.");
    }

    private ActivityManager.MemoryInfo info() {
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(info);
        return info;
    }

    private TextView button(String label, final Runnable onClick) {
        TextView button = Ui.button(this, label, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClick.run();
            }
        });
        ((LinearLayout.LayoutParams) button.getLayoutParams()).topMargin = Ui.dp(this, 14);
        side.addView(button);
        return button;
    }

    private TextView line(LinearLayout to, String text, int sp, int color, int top) {
        TextView view = Ui.text(this, text, sp, color);
        view.setLineSpacing(0, 1.25f);
        view.setPadding(Ui.dp(this, 16), Ui.dp(this, top), Ui.dp(this, 16), 0);
        to.addView(view, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return view;
    }
}
