package io.github.nirtv.home;

import android.app.Activity;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Which apps the home screen shows. */
public final class ShownActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout[] panes = Ui.panes(this, "אפליקציות");
        TextView about = Ui.text(this, "מה יופיע במסך הבית? אפליקציה חדשה שמתקינים מופיעה לבד.", 16, Ui.DIM);
        about.setLineSpacing(0, 1.35f);
        about.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), 0);
        panes[0].addView(about);
        final Apps apps = new Apps(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (final Apps.App app : apps.available()) {
            list.addView(new ToggleRow(this, app.installed ? app.label : app.label + " (לא מותקן)", null,
                    app.installed ? Ui.TEXT : Ui.DIM, apps.isShown(app), new ToggleRow.Listener() {
                        @Override
                        public void onChange(boolean on) {
                            apps.show(app, on);
                        }
                    }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)));
        }
        ScrollView scroll = new ScrollView(this);
        // The rows are, and it would take the first press from them.
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFadingEdgeLength(Ui.dp(this, 32));
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.addView(list);
        panes[1].addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        if (list.getChildCount() > 0) {
            list.getChildAt(0).requestFocus();
        }
    }
}
