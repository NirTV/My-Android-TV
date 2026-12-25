package io.github.nirtv.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

/** The widgets: each with its switch, and on the right what it does, whom it asks and what it tells them. */
public final class WidgetsActivity extends Activity {
    private LinearLayout side;
    private LinearLayout list;
    private ListRow city;
    private ListRow leagues;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout[] panes = Ui.panes(this, "ווידג'טים");
        side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), 0);
        panes[0].addView(side);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        panes[1].addView(list);
        for (final Widget widget : Widget.offered()) {
            final ToggleRow[] row = new ToggleRow[1];
            row[0] = new ToggleRow(this, widget.title, null, Ui.TEXT, widget.isOn(this), new ToggleRow.Listener() {
                @Override
                public void onChange(boolean on) {
                    turn(widget, on);
                }
            });
            explain(row[0], widget.picture, widget.color, widget.about, widget.source == null ? widget.sends
                    : widget.sends + " כמו בכל אתר, השירות רואה גם את כתובת האינטרנט של הבית.\n\n"
                    + "המידע מ-" + widget.source + (widget.license.isEmpty() ? "" : ", " + widget.license) + ".");
            list.addView(row[0], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54)));
        }
        TextView heading = Ui.text(this, "מה להציג", 14, 0xFFAAB1BE);
        heading.setPadding(Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 6));
        list.addView(heading);
        city = choice("העיר", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                chooseCity();
            }
        });
        explain(city, R.drawable.place, 0xFF23A6A0, "העיר קובעת את מזג האוויר, את זמני היום ואת המדינה של ערוצי הטלוויזיה.",
                "הסטרימר לא מחפש את המיקום שלך. רשימת הערים נמצאת בתוך האפליקציה.");
        leagues = choice("הליגות", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(WidgetsActivity.this, LeaguesActivity.class));
            }
        });
        explain(leagues, Widget.SPORT.picture, Widget.SPORT.color, "הליגות של ווידג'ט הספורט, לפי מדינה.", "");
        leagues.setVisibility(Edition.SPORT ? View.VISIBLE : View.GONE);
        list.getChildAt(0).requestFocus();
    }

    private ListRow choice(String name, View.OnClickListener listener) {
        TextView value = ListRow.line(this, "", 15, 0xFF4A5160, 0xFFAAB1BE);
        ListRow row = new ListRow(this, name, null, Ui.TEXT, value);
        row.setTag(value);
        row.setOnClickListener(listener);
        list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54)));
        return row;
    }

    @Override
    protected void onResume() {
        super.onResume();
        tell();
    }

    private void tell() {
        Place place = Place.chosen(this);
        ((TextView) city.getTag()).setText(place == null ? "לא נבחרה" : place.name);
        List<League> chosen = League.chosen(this);
        ((TextView) leagues.getTag()).setText(chosen.isEmpty() ? "לא נבחרו" : chosen.size() == 1 ? chosen.get(0).name
                : chosen.size() + " ליגות");
    }

    private void explain(View row, final int picture, final int color, final String about, final String sends) {
        row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean focused) {
                if (!focused) {
                    return;
                }
                Ui.about(side, picture, color, about, sends);
            }
        });
    }

    /** One that lacks something to go by asks for it at once. */
    private void turn(Widget widget, boolean on) {
        widget.turn(this, on);
        if (on && !widget.isReady(this)) {
            if (widget == Widget.SPORT) {
                startActivity(new Intent(this, LeaguesActivity.class));
            } else {
                chooseCity();
            }
        }
    }

    private void chooseCity() {
        String[] names = new String[Place.ALL.length];
        int now = -1;
        for (int i = 0; i < names.length; i++) {
            names[i] = Place.ALL[i].name;
            now = Place.ALL[i] == Place.chosen(this) ? i : now;
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("באיזו עיר?")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Widget.prefs(WidgetsActivity.this).edit().putString("place", Place.ALL[which].id).apply();
                        Widget.WEATHER.forget(WidgetsActivity.this);
                        Widget.RELEASES.forget(WidgetsActivity.this);
                        tell();
                    }
                }).show();
        if (now >= 0) {
            dialog.getListView().setSelection(now);
        }
    }
}
