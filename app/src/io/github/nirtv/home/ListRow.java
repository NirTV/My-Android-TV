package io.github.nirtv.home;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A focusable line of a list: a name, a smaller line below it, and something at the end. */
class ListRow extends LinearLayout {
    private TextView small;

    /** @param detail a smaller line below the name, or null */
    ListRow(Context context, String name, String detail, int color, View end) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
        int above = detail == null ? 0 : Ui.dp(context, 9);
        setPadding(Ui.dp(context, 16), above, Ui.dp(context, 16), above);
        setBackground(Ui.focusable(context, 0, 16));
        setDefaultFocusHighlightEnabled(false);
        setFocusable(true);
        setClickable(true);
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(VERTICAL);
        words.setDuplicateParentStateEnabled(true);
        words.addView(line(context, name, 18, 0xFF1F1F1F, color));
        if (detail != null) {
            small = line(context, detail, 14, 0xFF44474A, Ui.DIM);
            small.setPadding(0, Ui.dp(context, 4), 0, 0);
            words.addView(small);
        }
        addView(words, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (end == null) {
            return;
        }
        LayoutParams beside = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        beside.setMarginStart(Ui.dp(context, 16));
        addView(end, beside);
    }

    /** Changes the smaller line of a row that has one. */
    void detail(String detail) {
        small.setText(detail);
    }

    static TextView line(Context context, String value, int size, int focused, int color) {
        TextView text = Ui.text(context, value, size, color);
        text.setTextColor(Ui.focusColors(focused, color));
        text.setDuplicateParentStateEnabled(true);
        return text;
    }
}
