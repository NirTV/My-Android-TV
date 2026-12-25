package io.github.nirtv.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/**
 * Removes apps. Of those that came with the box, only what was turned off in {@link LightenActivity} is
 * offered, because that is known to be safe, and each can be brought back.
 */
public final class RemoveActivity extends Activity {
    private LinearLayout list;
    private ScrollView scroll;
    private TextView status;
    private boolean working;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout[] panes = Ui.panes(this, "הסרת אפליקציות");
        line(panes[0], "אפליקציה שהתקנת נמחקת לגמרי, ומפנה מקום.", 16);
        line(panes[0], "רכיב שהגיע עם הסטרימר מוסר יחד עם הנתונים שלו. העותק המקורי נשאר באזור שאנדרואיד נועל, "
                + "ולכן אפשר לשחזר אותו מכאן.", 16);
        status = line(panes[0], "", 16);
        status.setTextColor(Ui.TEXT);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFadingEdgeLength(Ui.dp(this, 32));
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.addView(list);
        // The rows are, and it would take the first press from them.
        scroll.setFocusable(false);
        panes[1].addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    }

    /** Also on the way back from Android's own window for removing an app. */
    @Override
    protected void onResume() {
        super.onResume();
        if (!working) {
            show();
        }
    }

    private void show() {
        int focused = Math.max(0, list.indexOfChild(list.getFocusedChild()));
        list.removeAllViews();
        List<Lighten.Item> off = Lighten.items(this, false);
        List<Lighten.Item> removed = Lighten.removed(this);
        heading("רכיבים שכיבית", !off.isEmpty());
        for (final Lighten.Item item : off) {
            row(item.name, item.detail, "הסר", new Runnable() {
                @Override
                public void run() {
                    confirm(item);
                }
            });
        }
        heading("רכיבים שהסרת", !removed.isEmpty());
        for (final Lighten.Item item : removed) {
            row(item.name, item.detail, "שחזר", new Runnable() {
                @Override
                public void run() {
                    change(item, false);
                }
            });
        }
        List<Apps.App> own = new Apps(this).downloaded();
        heading("אפליקציות שהתקנת", !own.isEmpty());
        for (final Apps.App app : own) {
            row(app.label, null, "הסר", new Runnable() {
                @Override
                public void run() {
                    uninstall(app.packageName);
                }
            });
        }
        if (off.isEmpty() && removed.isEmpty() && Lighten.isKnownModel()) {
            line(list, "כדי להסיר רכיב של הסטרימר, מכבים אותו קודם במסך ההקלה.", 15);
        }
        focus(focused);
    }

    /** The row at this place, or the nearest one when the list became shorter or it is a heading. */
    private void focus(int place) {
        for (int i = Math.min(place, list.getChildCount() - 1); i >= 0; i--) {
            if (list.getChildAt(i).requestFocus()) {
                return;
            }
        }
        for (int i = 0; i < list.getChildCount(); i++) {
            if (list.getChildAt(i).requestFocus()) {
                return;
            }
        }
    }

    private void heading(String title, boolean show) {
        if (show) {
            TextView heading = Ui.heading(this, title, 20);
            heading.setPadding(Ui.dp(this, 16), Ui.dp(this, list.getChildCount() == 0 ? 0 : 18), Ui.dp(this, 16), Ui.dp(this, 8));
            list.addView(heading);
        }
    }

    private void row(String name, String detail, String action, final Runnable onClick) {
        ListRow row = new ListRow(this, name, detail, Ui.TEXT, ListRow.line(this, action, 16, 0xFF1F1F1F, Ui.TEXT));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!working) {
                    onClick.run();
                }
            }
        });
        list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                detail == null ? Ui.dp(this, 52) : ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void confirm(final Lighten.Item item) {
        new AlertDialog.Builder(this).setTitle("להסיר את " + item.name + "?")
                .setMessage("הרכיב והנתונים שלו יוסרו, והוא לא יופיע יותר בין האפליקציות של הסטרימר.\n\n"
                        + "העותק המקורי נשאר באזור הנעול של אנדרואיד, ולכן ההסרה מפנה מעט מאוד מקום. "
                        + "זיכרון פעיל כבר התפנה כשכיבית אותו.\n\n"
                        + "אפשר לשחזר אותו מכאן. גם איפוס של הסטרימר יחזיר אותו.")
                .setPositiveButton("הסר", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        change(item, true);
                    }
                })
                .setNegativeButton("ביטול", null).show();
    }

    private void change(final Lighten.Item item, final boolean remove) {
        working = true;
        status.setText((remove ? "מסיר את " : "משחזר את ") + item.name);
        TvLink.get(this).remove(remove, item.app, new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (isDestroyed()) {
                    return;
                }
                working = false;
                status.setText(error != null ? (remove ? "ההסרה לא הצליחה\n" : "השחזור לא הצליח\n") + error
                        : item.name + (remove ? " הוסר" : " שוחזר, והוא דלוק"));
                show();
            }
        });
    }

    private void uninstall(String app) {
        try {
            startActivity(new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app, null)));
        } catch (ActivityNotFoundException e) {
            status.setText("הסטרימר לא פתח את חלון ההסרה");
        }
    }

    private TextView line(LinearLayout to, String text, int sp) {
        TextView view = Ui.text(this, text, sp, Ui.DIM);
        view.setLineSpacing(0, 1.25f);
        view.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), 0);
        to.addView(view);
        return view;
    }
}
