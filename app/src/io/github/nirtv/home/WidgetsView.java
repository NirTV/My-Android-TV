package io.github.nirtv.home;

import android.content.Context;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What the widgets that are on have to say, in a row on the home screen. OK on one opens all of it. */
final class WidgetsView extends LinearLayout {
    interface Listener {
        void onWidget(Widget widget);
    }

    /** Sizes in dp. */
    private static final int WIDTH = 690;
    private static final int GAP = 10;
    private static final int LONGEST = 240;
    static final int HEIGHT = 76;

    private final Wallpaper wallpaper;
    private final Listener listener;
    private String shown = "";

    WidgetsView(Context context, Wallpaper wallpaper, Listener listener) {
        super(context);
        this.wallpaper = wallpaper;
        this.listener = listener;
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        setClipChildren(false);
    }

    /** Those that need little keep it, and the longer ones share the rest and break their names in two. */
    private void fit() {
        int[] widths = new int[getChildCount()];
        for (int i = 0; i < widths.length; i++) {
            getChildAt(i).measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
            widths[i] = Math.min(getChildAt(i).getMeasuredWidth(), Ui.dp(getContext(), LONGEST));
        }
        int left = Ui.dp(getContext(), WIDTH - GAP * (widths.length - 1));
        int[] sorted = widths.clone();
        Arrays.sort(sorted);
        int most = left;
        for (int i = 0; i < sorted.length; i++) {
            most = left / (sorted.length - i);
            if (sorted[i] > most) {
                break;
            }
            left -= sorted[i];
            most = sorted[i];
        }
        for (int i = 0; i < widths.length; i++) {
            getChildAt(i).getLayoutParams().width = Math.min(widths[i], most);
        }
    }

    /** Draws only what is new. A widget without an answer says why. */
    void show() {
        List<Widget> widgets = new ArrayList<>();
        List<Widget.Card> cards = new ArrayList<>();
        StringBuilder all = new StringBuilder();
        long now = System.currentTimeMillis();
        for (Widget widget : Widget.on(getContext())) {
            Widget.Card card = widget.card(getContext(), now);
            widgets.add(widget);
            cards.add(card);
            all.append(widget.id).append(card.name).append(card.detail).append(card.sky).append(card.night);
        }
        if (all.toString().equals(shown)) {
            return;
        }
        shown = all.toString();
        int focused = indexOfChild(getFocusedChild());
        removeAllViews();
        for (int i = 0; i < widgets.size(); i++) {
            LayoutParams params = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(getContext(), HEIGHT));
            params.setMarginStart(i == 0 ? 0 : Ui.dp(getContext(), GAP));
            addView(card(widgets.get(i), cards.get(i)), params);
        }
        fit();
        if (focused >= 0 && getChildCount() > 0) {
            getChildAt(Math.min(focused, getChildCount() - 1)).requestFocus();
        }
    }

    private View card(final Widget widget, Widget.Card item) {
        Context context = getContext();
        final LinearLayout card = new LinearLayout(context);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(context, 14), 0, Ui.dp(context, 16), 0);
        card.setFocusable(true);
        card.setClickable(true);
        card.setDefaultFocusHighlightEnabled(false);
        card.setBackground(new Glass(wallpaper, card, 18, this));
        ImageView picture = item.sky < 0 ? Ui.icon(context, widget.picture) : sky(item);
        picture.setDuplicateParentStateEnabled(true);
        int side = Ui.dp(context, item.sky < 0 ? 24 : 40);
        LayoutParams size = new LayoutParams(side, side);
        size.setMarginEnd(Ui.dp(context, 12));
        card.addView(picture, size);
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(VERTICAL);
        words.setDuplicateParentStateEnabled(true);
        TextView name = ListRow.line(context, item.name, 15, 0xFF10141C, Ui.TEXT);
        TextView detail = ListRow.line(context, item.detail, 13, 0xFF4A5160, 0xFFAAB1BE);
        for (TextView line : new TextView[] {name, detail}) {
            line.setMaxLines(line == name ? 2 : 1);
            line.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(line);
        }
        card.addView(words);
        card.setContentDescription(widget.title + ". " + item.name + ". " + item.detail);
        card.setOnFocusChangeListener(new OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean focused) {
                card.setBackground(focused ? Ui.shape(getContext(), 0xFFF4F6FA, 18)
                        : new Glass(wallpaper, card, 18, WidgetsView.this));
            }
        });
        card.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onWidget(widget);
            }
        });
        return card;
    }

    private ImageView sky(Widget.Card item) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] {android.R.attr.state_focused}, new Sky(item.sky, item.night, true));
        states.addState(new int[0], new Sky(item.sky, item.night, false));
        ImageView picture = new ImageView(getContext());
        picture.setImageDrawable(states);
        return picture;
    }

    /** The glass moved or changed under the cards. */
    void redraw() {
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).invalidate();
        }
    }

    boolean isIn() {
        return getFocusedChild() != null;
    }

    boolean enter() {
        return getChildCount() > 0 && getChildAt(0).requestFocus();
    }

    /** @param by 1 is to the left */
    void step(int by) {
        View next = getChildAt(indexOfChild(getFocusedChild()) + by);
        if (next != null) {
            next.requestFocus();
        }
    }
}
