package io.github.nirtv.home;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Scanner;

/** Whose work is inside the app, and where the widgets ask. */
public final class NoticesActivity extends Activity {
    private static final String[][] NOTICES = {
        {"CleanYourTV", "רשימות הרכיבים שאפשר לכבות מבוססות עליו.\n\u200eMIT License. Copyright (c) 2026 Gathin"},
        {"Google Sans", "גופן האותיות.\n\u200eSIL Open Font License 1.1"},
        {"Material Icons", "הסמלים, של Google.\n\u200eApache License 2.0"},
        {"QR Code generator", "הקוד לסריקה עם הטלפון.\n\u200eMIT License. Copyright (c) Project Nayuki"},
        {"androidtvremote2", "השפה של שירות השלט, שלפיה נכתב השלט בנייד.\n\u200eApache License 2.0. tronikos"},
        {"Open-Meteo", "מזג האוויר.\n\u200eopen-meteo.com, CC BY 4.0"},
        {"TVmaze", "פרקים חדשים.\n\u200etvmaze.com, CC BY-SA 4.0"},
        {"TheSportsDB", "אירועי ספורט.\n\u200ethesportsdb.com"},
        {"Wikidata", "סרטים חדשים.\n\u200ewikidata.org, CC0"},
    };
    private static final String MIT = "\u200ePermission is hereby granted, free of charge, to any person obtaining a copy "
            + "of this software and associated documentation files (the \"Software\"), to deal in the Software without "
            + "restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, "
            + "sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to "
            + "do so, subject to the following conditions: The above copyright notice and this permission notice shall be "
            + "included in all copies or substantial portions of the Software.\n"
            + "\u200eTHE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT "
            + "LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO "
            + "EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER "
            + "IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE "
            + "USE OR OTHER DEALINGS IN THE SOFTWARE.";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout pane = Ui.panes(this, "תודות ורישיונות")[1];
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (String[] notice : NOTICES) {
            if (notice[0].equals("TheSportsDB") && !Edition.SPORT) {
                continue;
            }
            // Rows, so that the arrows scroll through them.
            list.addView(new ListRow(this, notice[0], notice[1], Ui.TEXT, null), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        licence(list, "NirTV is free software: you can redistribute it and/or modify it under the terms of the GNU General "
                + "Public License as published by the Free Software Foundation, either version 3 of the License, or (at "
                + "your option) any later version. It comes WITHOUT ANY WARRANTY. Source and licence: github.com/NirTV/My-Android-TV");
        licence(list, MIT);
        for (int text : new int[] {R.raw.ofl, R.raw.apache}) {
            for (String part : read(text).split("\n\\s*\n")) {
                if (!part.trim().isEmpty()) {
                    licence(list, "\u200e" + part.trim().replaceAll("\\s*\n\\s*", " "));
                }
            }
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(list);
        pane.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        list.getChildAt(0).requestFocus();
    }

    /** One paragraph, which the arrows can reach. */
    private void licence(LinearLayout list, String words) {
        TextView view = Ui.text(this, words, 12, Ui.DIM);
        view.setTextDirection(View.TEXT_DIRECTION_LTR);
        view.setPadding(Ui.dp(this, 16), Ui.dp(this, 7), Ui.dp(this, 16), Ui.dp(this, 7));
        view.setFocusable(true);
        view.setTextColor(Ui.onFocus(Ui.DIM));
        view.setBackground(Ui.focusable(this, 0, 12));
        view.setDefaultFocusHighlightEnabled(false);
        list.addView(view, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private String read(int text) {
        try (Scanner in = new Scanner(getResources().openRawResource(text), "UTF-8")) {
            return in.useDelimiter("\\A").next();
        }
    }
}
