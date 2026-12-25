package io.github.nirtv.home;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONException;
import org.json.JSONObject;

/** All that one widget knows: the weather, or a calendar of the releases, the games or the holidays. */
public final class WidgetActivity extends Activity {
    static final String EXTRA_WIDGET = "widget";
    private static final long LOOK_MS = 3000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable look = new Runnable() {
        @Override
        public void run() {
            // While answers are still coming in, there may be more to show.
            if (News.running) {
                waiting = true;
                main.postDelayed(this, LOOK_MS);
            }
            if (waiting) {
                show();
            }
        }
    };
    private Widget widget;
    private CalendarView calendar;
    private boolean waiting;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        widget = Widget.valueOf(getIntent().getStringExtra(EXTRA_WIDGET));
        show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        main.post(look);
    }

    @Override
    protected void onStop() {
        super.onStop();
        main.removeCallbacks(look);
    }

    private void show() {
        long now = System.currentTimeMillis();
        if (widget == Widget.WEATHER && widget.isReady(this)) {
            JSONObject answer = Widget.weather(this);
            if (answer != null) {
                waiting = false;
                try {
                    fill(new WeatherView(this, Place.chosen(this).name, answer, widget.updatedAt(this), now));
                } catch (JSONException e) {
                    throw new IllegalStateException(e);
                }
                return;
            }
        } else if (widget.isReady(this)) {
            if (calendar == null) {
                calendar = new CalendarView(this, widget, now);
                fill(calendar);
            } else {
                calendar.update();
            }
            return;
        }
        LinearLayout[] panes = Ui.panes(this, widget.title);
        TextView message = Ui.text(this, widget.message(this, false), 20, Ui.TEXT);
        message.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), 0);
        panes[0].addView(message);
    }

    private void fill(View view) {
        setContentView(view);
        view.requestFocus();
    }
}
