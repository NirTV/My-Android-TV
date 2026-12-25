package io.github.nirtv.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The look of every menu: dark frosted glass, Google Sans, and a white card on what is focused. */
final class Ui {
    static final int TEXT = 0xFFE8EAED;
    static final int DIM = 0xFFA6ABB0;
    /** A pane of lighter glass, for a list. */
    static final int PANE = 0x16FFFFFF;
    static final int CONTROL = 0x24FFFFFF;
    private static final int LIGHT = 0xFFF4F6FA;
    private static final int ON_LIGHT = 0xFF10141C;
    private static final int[] FOCUSED = {android.R.attr.state_focused};

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static Typeface medium(Context context) {
        return context.getResources().getFont(R.font.google_sans_medium);
    }

    static TextView text(Context context, String value, int sp, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        style(view, sp, color);
        view.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        return view;
    }

    static void style(TextView view, int sp, int color) {
        view.setTypeface(view.getContext().getResources().getFont(R.font.google_sans_regular));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        // The font's own extra room is uneven, and would set every line a little too high.
        view.setIncludeFontPadding(false);
    }

    static TextView heading(Context context, String value, int sp) {
        TextView view = text(context, value, sp, TEXT);
        view.setTypeface(medium(context));
        return view;
    }

    static TextView button(Context context, String label, View.OnClickListener listener) {
        TextView view = text(context, label, 16, TEXT);
        view.setTypeface(medium(context));
        view.setPadding(dp(context, 22), dp(context, 10), dp(context, 22), dp(context, 10));
        makeFocusable(view, CONTROL, 24);
        view.setTextColor(onFocus(TEXT));
        view.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMarginEnd(dp(context, 12));
        view.setLayoutParams(params);
        return view;
    }

    /** A round button with a picture only. The name is for screen readers. */
    static ImageView iconButton(Context context, int picture, String name, View.OnClickListener listener) {
        ImageView view = icon(context, picture);
        view.setPadding(dp(context, 11), dp(context, 11), dp(context, 11), dp(context, 11));
        makeFocusable(view, 0, 24);
        view.setContentDescription(name);
        view.setOnClickListener(listener);
        return view;
    }

    static ImageView icon(Context context, int picture) {
        ImageView view = new ImageView(context);
        view.setImageResource(picture);
        view.setImageTintList(onFocus(TEXT));
        return view;
    }

    private static void makeFocusable(View view, int fill, int corner) {
        view.setBackground(focusable(view.getContext(), fill, corner));
        view.setDefaultFocusHighlightEnabled(false);
        view.setFocusable(true);
        view.setClickable(true);
    }

    /** This colour, and a dark one on the light fill of a focused view. */
    static ColorStateList onFocus(int color) {
        return focusColors(ON_LIGHT, color);
    }

    static ColorStateList focusColors(int focused, int color) {
        return new ColorStateList(new int[][] {FOCUSED, {}}, new int[] {focused, color});
    }

    /** Activated is a choice whose contents are open while the focus is inside them. */
    static StateListDrawable focusable(Context context, int fill, int corner) {
        StateListDrawable states = new StateListDrawable();
        states.addState(FOCUSED, shape(context, LIGHT, corner));
        states.addState(new int[] {android.R.attr.state_activated}, shape(context, CONTROL, corner));
        states.addState(new int[0], shape(context, fill, corner));
        return states;
    }

    static GradientDrawable shape(Context context, int fill, int corner) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(context, corner));
        return shape;
    }

    /** Fills the screen with a title and words about it on the right, and a pane of glass on the left for a list. */
    static LinearLayout[] panes(android.app.Activity activity, String title) {
        LinearLayout screen = new LinearLayout(activity);
        screen.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        screen.setBackground(new Backdrop());
        LinearLayout side = column(activity, 40, 28);
        TextView heading = heading(activity, title, 32);
        heading.setPadding(dp(activity, 16), 0, dp(activity, 16), 0);
        side.addView(heading);
        screen.addView(side, new LinearLayout.LayoutParams(dp(activity, 350), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout pane = column(activity, 0, 0);
        pane.setBackground(shape(activity, PANE, 22));
        pane.setPadding(dp(activity, 9), dp(activity, 16), dp(activity, 9), dp(activity, 9));
        pane.setClipToOutline(true);
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        beside.setMargins(dp(activity, 44), dp(activity, 36), dp(activity, 20), dp(activity, 36));
        screen.addView(pane, beside);
        activity.setContentView(screen);
        return new LinearLayout[] {side, pane};
    }

    private static LinearLayout column(Context context, int start, int end) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.START);
        column.setPaddingRelative(dp(context, start), dp(context, 48), dp(context, end), dp(context, 36));
        return column;
    }

    /** What a chosen row is about: its picture on its colour, and words, the first of them the brightest. */
    static void about(LinearLayout side, int picture, int color, String... words) {
        Context context = side.getContext();
        side.removeAllViews();
        ImageView sign = new ImageView(context);
        sign.setImageResource(picture);
        sign.setColorFilter(0xFFFFFFFF);
        int inside = dp(context, 10);
        sign.setPadding(inside, inside, inside, inside);
        sign.setBackground(shape(context, color, 13));
        side.addView(sign, new LinearLayout.LayoutParams(dp(context, 46), dp(context, 46)));
        for (int i = 0; i < words.length; i++) {
            TextView text = text(context, words[i], 16, i == 0 ? TEXT : DIM);
            text.setLineSpacing(0, 1.35f);
            text.setPadding(0, dp(context, 14), 0, 0);
            side.addView(text);
        }
    }

    /** A screen with one thing to do: returns the pane to put it on. */
    static LinearLayout panelScreen(android.app.Activity activity, String title) {
        LinearLayout pane = panes(activity, title)[1];
        // Words and buttons, unlike rows, do not bring their own room.
        pane.setPadding(dp(activity, 28), dp(activity, 28), dp(activity, 28), dp(activity, 26));
        return pane;
    }

    /** Registers for broadcasts of the system only, as newer Android versions want said outright. */
    static void listen(Context context, BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
    }

    private Ui() {}
}
