package io.github.nirtv.home;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

/**
 * What takes the box's memory now. It is measured once when the screen opens and when the person asks
 * again, because measuring is itself work for the box.
 */
public final class UsageActivity extends Activity implements UsageView.Listener {
    private UsageView view;
    private Free free;
    private TextView note;
    private View again;
    private boolean measuring;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout screen = new FrameLayout(this);
        screen.setBackground(new Backdrop());
        screen.setClipChildren(false);

        view = new UsageView(this);
        view.setListener(this);
        FrameLayout.LayoutParams below = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 330));
        below.setMargins(Ui.dp(this, 48), Ui.dp(this, 186), Ui.dp(this, 48), 0);
        screen.addView(view, below);

        LinearLayout title = new LinearLayout(this);
        title.setOrientation(LinearLayout.VERTICAL);
        title.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        title.addView(Ui.heading(this, "סטטיסטיקה", 30));
        TextView explain = Ui.text(this, "הזיכרון של כל אפליקציה שפועלת", 15, Ui.DIM);
        explain.setPadding(0, Ui.dp(this, 8), 0, 0);
        title.addView(explain);
        screen.addView(title, at(Gravity.TOP | Gravity.RIGHT, 56, 56));

        free = new Free(this);
        FrameLayout.LayoutParams middle = new FrameLayout.LayoutParams(
                Ui.dp(this, Free.SIZE), Ui.dp(this, Free.SIZE), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        middle.topMargin = Ui.dp(this, 24);
        screen.addView(free, middle);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        again = Ui.button(this, "רענן", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                measure();
            }
        });
        buttons.addView(again);
        View lighten = Ui.button(this, "הקלה", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openLighten();
            }
        });
        ((LinearLayout.LayoutParams) lighten.getLayoutParams()).setMarginEnd(0);
        buttons.addView(lighten);
        screen.addView(buttons, at(Gravity.TOP | Gravity.LEFT, 56, 56));

        note = Ui.text(this, "", 18, Ui.DIM);
        note.setGravity(Gravity.CENTER);
        note.setLineSpacing(0, 1.3f);
        FrameLayout.LayoutParams center = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        center.setMargins(Ui.dp(this, 120), Ui.dp(this, 290), Ui.dp(this, 120), 0);
        screen.addView(note, center);
        setContentView(screen);
        again.requestFocus();
        measure();
    }

    private FrameLayout.LayoutParams at(int gravity, int side, int top) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, gravity);
        params.setMargins(Ui.dp(this, side), Ui.dp(this, top), Ui.dp(this, side), 0);
        return params;
    }

    private void measure() {
        if (measuring) {
            return;
        }
        measuring = true;
        free.read();
        view.setVisibility(View.INVISIBLE);
        note.setText("מודד את האפליקציות. זה לוקח כמה שניות.");
        TvLink.get(this).memory(new TvLink.Callback() {
            @Override
            public void done(String answer) {
                measuring = false;
                if (!isDestroyed()) {
                    show(answer);
                }
            }
        });
    }

    private void show(String answer) {
        if (answer == null || !answer.startsWith(TvLink.REPORT)) {
            note.setText("המדידה לא הצליחה\n" + answer);
            return;
        }
        List<Usage.App> apps = Usage.read(this, answer.substring(TvLink.REPORT.length()));
        note.setText(apps.isEmpty() ? "הסטרימר לא מסר נתונים." : "");
        view.show(apps);
        view.setVisibility(View.VISIBLE);
        view.requestFocus();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP && view.isFocused()) {
            return again.requestFocus();
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && !view.isFocused() && view.getVisibility() == View.VISIBLE) {
            return view.requestFocus();
        }
        return super.onKeyDown(keyCode, event);
    }

    private void openLighten() {
        startActivity(new Intent(this, LightenActivity.class));
    }

    @Override
    public void onOpen(final Usage.App app) {
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(app.label + ": " + app.megabytes + " MB");
        if (app.closable) {
            dialog.setMessage("סגירה מפנה את הזיכרון לזמן מה. היא לא כיבוי: האפליקציה יכולה להתחיל שוב לבד, למשל אחרי הפעלה מחדש. מה שמתנגן בה ייעצר.")
                    .setPositiveButton("סגור עכשיו", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int which) {
                            close(app);
                        }
                    });
        } else if (app.packageName == null) {
            dialog.setMessage("אנדרואיד עצמו והשירותים שהסטרימר צריך כדי לעבוד. לא סוגרים אותם.");
        } else if (Lighten.isListed(app.packageName)) {
            dialog.setMessage("הגיעה עם הסטרימר. אפשר לכבות אותה לגמרי במסך ההקלה, וגם להדליק שוב.")
                    .setPositiveButton("פתח את ההקלה", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int which) {
                            openLighten();
                        }
                    });
        } else {
            dialog.setMessage("חלק ממה שמפעיל את הסטרימר שלך, ולכן לא סוגרים אותה מכאן.");
        }
        dialog.setNegativeButton("חזרה", null).show();
    }

    private void close(Usage.App app) {
        view.setVisibility(View.INVISIBLE);
        note.setText("סוגר את " + app.label);
        TvLink.get(this).close(app.packageName, new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (isDestroyed()) {
                    return;
                }
                if (error == null) {
                    measure();
                } else {
                    note.setText("הסגירה לא הצליחה\n" + error);
                    again.requestFocus();
                }
            }
        });
    }

    /** The free part of the memory, as one large ring. */
    private static final class Free extends View {
        static final int SIZE = 148;
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final float density = getResources().getDisplayMetrics().density;
        private final Paint ring = UsageView.ring(density, SIZE, false);
        private long available;
        private long total = 1;

        Free(Context context) {
            super(context);
            text.setTextAlign(Paint.Align.CENTER);
        }

        void read() {
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            getContext().getSystemService(ActivityManager.class).getMemoryInfo(info);
            available = info.availMem >> 20;
            total = Math.max(1, info.totalMem >> 20);
            setContentDescription("פנוי " + available + " מתוך " + total + " MB");
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            UsageView.drawRing(canvas, ring, density, SIZE, available / (float) total);
            float middle = getWidth() / 2f;
            line(canvas, "פנוי", 14, Ui.DIM, middle, 48);
            line(canvas, String.valueOf(available), 38, Ui.TEXT, middle, 86);
            line(canvas, "מתוך " + total + " MB", 13, Ui.DIM, middle, 107);
        }

        private void line(Canvas canvas, String value, int size, int color, float middle, int y) {
            text.setTypeface(Ui.medium(getContext()));
            text.setTextSize(size * density);
            text.setColor(color);
            canvas.drawText(value, middle, y * density, text);
        }
    }
}
