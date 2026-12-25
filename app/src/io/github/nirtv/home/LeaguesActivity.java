package io.github.nirtv.home;

import android.app.Activity;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Which leagues the sports widget follows, by country. */
public final class LeaguesActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout[] panes = Ui.panes(this, "ליגות");
        TextView about = Ui.text(this, "מכל ליגה מוצג המשחק הבא. שמות הקבוצות בעברית כשהם מוכרים, והשאר באנגלית.", 16, Ui.DIM);
        about.setLineSpacing(0, 1.35f);
        about.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), 0);
        panes[0].addView(about);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        String country = "";
        ToggleRow first = null;
        for (final League league : League.ALL) {
            if (!league.country.equals(country)) {
                country = league.country;
                TextView heading = Ui.text(this, country, 14, 0xFFAAB1BE);
                heading.setPadding(Ui.dp(this, 16), Ui.dp(this, first == null ? 0 : 14), Ui.dp(this, 16), Ui.dp(this, 4));
                list.addView(heading);
            }
            ToggleRow row = new ToggleRow(this, league.name, null, Ui.TEXT, League.chosen(this).contains(league),
                    new ToggleRow.Listener() {
                        @Override
                        public void onChange(boolean on) {
                            League.choose(LeaguesActivity.this, league, on);
                        }
                    });
            first = first == null ? row : first;
            list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFadingEdgeLength(Ui.dp(this, 32));
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.addView(list);
        panes[1].addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        first.requestFocus();
    }
}
