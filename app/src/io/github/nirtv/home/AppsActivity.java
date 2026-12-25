package io.github.nirtv.home;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.InsetDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The settings of the home screen: a list on the left, and on the right what the chosen line is about. */
public final class AppsActivity extends Activity {
    private static final int BLUE = 0xFF4C82F7;
    private static final int PURPLE = 0xFFB45CF0;
    private static final int TEAL = 0xFF23A6A0;
    private static final int ORANGE = 0xFFF08A35;
    private static final int INDIGO = 0xFF5F6AD8;
    private static final int PINK = 0xFFE0567A;
    private static final int GREEN = 0xFF2FA866;
    private static final int GRAY = 0xFF6B7280;

    /** Stands for words that depend on the state of the button. */
    private static final String HOME_BUTTON = "home button";

    private LinearLayout side;
    private LinearLayout list;
    /** The group that rows are being added to. */
    private LinearLayout group;
    private View homeRow;
    private LinearLayout lightRow;
    /** Its tag is what to say about it. */
    private LinearLayout updateRow;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout screen = new LinearLayout(this);
        screen.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        screen.setBackground(new Backdrop());
        side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(Ui.dp(this, 48), Ui.dp(this, 132), Ui.dp(this, 56), 0);
        screen.addView(side, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.dp(this, 30), 0, Ui.dp(this, 36));
        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFadingEdgeLength(Ui.dp(this, 32));
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.addView(list);
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(
                Ui.dp(this, 488), ViewGroup.LayoutParams.MATCH_PARENT);
        wide.setMargins(Ui.dp(this, 35), 0, 0, 0);
        screen.addView(scroll, wide);
        setContentView(screen);

        group("התוכנה");
        updateRow = row(R.drawable.update, BLUE, "עדכונים", "", "", new Intent(this, UpdatesActivity.class));
        group("מסך הבית");
        row(R.drawable.apps, BLUE, "אפליקציות", null, "בוחרים מה יופיע במסך הבית.",
                new Intent(this, ShownActivity.class));
        row(R.drawable.swap, ORANGE, "סידור האפליקציות", null,
                "בוחרים אפליקציה עם OK, מזיזים אותה עם החצים, ולוחצים שוב OK.",
                new Intent(this, HomeActivity.class).putExtra(HomeActivity.EXTRA_ARRANGE, true));
        row(R.drawable.hdmi, TEAL, "כניסות HDMI", null,
                "במסך הבית מופיעות רק כניסות שמחובר אליהן משהו. כאן מוסיפים כניסה שהסטרימר לא מזהה לבד, או מסתירים אחת.",
                new Intent(this, PortsActivity.class));

        lightRow = row(R.drawable.light, GREEN, "מצב קל", null,
                "לסטרימרים ולטלוויזיות עם מעט זיכרון: רקע אחד קבוע, בלי הילות, בלי תנועה ובלי ווידג'טים. במכשיר חלש הוא נדלק לבד.", null);
        final Toggle light = new Toggle(this, Light.isOn(this));
        lightRow.addView(light);
        lightRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Light.set(AppsActivity.this, !light.isOn());
                light.set(Light.isOn(AppsActivity.this));
            }
        });

        group("השלט");
        row(R.drawable.input, PURPLE, "הכפתור " + Box.button(), null,
                "כאן מחברים את הכפתור " + Box.button() + " לטלוויזיה, או בוחרים כפתור אחר בשלט, כדי לעבור בין הכניסות.",
                new Intent(this, ButtonActivity.class));
        homeRow = row(R.drawable.home, INDIGO, "כפתור הבית", null, HOME_BUTTON, null);

        group("הסטרימר");
        row(R.drawable.stats, GREEN, "הקלה על הסטרימר", null,
                "מכבים אפליקציות שלא צריך, ובוחרים אילו לא יעלו לבד.", new Intent(this, LightenActivity.class));
        row(R.drawable.remove, PINK, "הסרת אפליקציות", null,
                "כאן מסירים אפליקציות שהתקנת, ורכיבים של הסטרימר שכיבית במסך ההקלה. רכיב שהוסר אפשר לשחזר.",
                new Intent(this, RemoveActivity.class));
        boolean leftOn = OriginalHome.isLeftOn(this);
        if (OriginalHome.find(this) == null) {
            row(R.drawable.google_home, GRAY, "מסך הבית המקורי", "דלוק",
                    "עוד לא נבדק אם אפשר לכבות את המסך המקורי בדגם הזה. כפתור הבית פותח תמיד את המסך שלך.",
                    new Intent(this, OriginalActivity.class));
        } else {
            row(R.drawable.google_home, GRAY, "מסך הבית של Google",
                    leftOn ? "עדיין דלוק" : OriginalHome.isOff(this) ? "כבוי" : "דלוק",
                    leftOn ? "לחץ OK כדי לכבות אותו, או לראות מה מונע את הכיבוי."
                    : "אפשר להדליק אותו כשצריך. כפתור הבית תמיד מחזיר למסך שלך, ואחרי כיבוי הסטרימר הוא נכבה שוב.",
                    new Intent(this, OriginalActivity.class));
        }
        row(R.drawable.setup, BLUE, "הגדרת המכשיר", null,
                "עוברים שוב על השלבים שמתאימים את המסך למכשיר: הגישה, כפתור הבית וההקלה. מה שכבר מוכן נשאר.",
                new Intent(this, SetupActivity.class).putExtra(SetupActivity.EXTRA_ASKED, true));
        row(R.drawable.restore, PINK, "החזרה למצב המקורי", null,
                "מדליקים שוב את כל מה שכובה, גם את מסך הבית המקורי. חובה לפני שמסירים את האפליקציה הזאת.",
                new Intent(this, RestoreActivity.class));
        row(R.drawable.tune, GRAY, "הגדרות אנדרואיד", null,
                "רשת, תמונה, קול, חשבונות ואפליקציות.", new Intent(Settings.ACTION_SETTINGS));
        row(R.drawable.notices, GRAY, "תודות ורישיונות", null, "העבודה של אחרים שנמצאת בתוך התוכנה.",
                new Intent(this, NoticesActivity.class));
        showUpdate();
        updateRow.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        showUpdate();
    }

    private void showUpdate() {
        boolean ready = Updates.isReady(this);
        Mark.put(updateRow.getChildAt(0), ready, 7);
        ((TextView) updateRow.getChildAt(2)).setText(ready ? "עדכון מוכן" : "גרסה \u2068" + version() + "\u2069");
        updateRow.setTag(ready ? "יש גרסה חדשה. לחץ OK כדי לראות מה חדש בה, ולהחליט אם להתקין."
                : "הסטרימר בודק פעם ביום אם יש גרסה חדשה, ומסמן אותה כאן ועל גלגל השיניים בסימן קריאה. היא מותקנת רק אם תאשר.");
        if (updateRow.isFocused()) {
            say((String) updateRow.getTag());
        }
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private void group(String title) {
        TextView heading = Ui.text(this, title, 14, 0xFFAAB1BE);
        heading.setPadding(Ui.dp(this, 27), Ui.dp(this, list.getChildCount() == 0 ? 6 : 16), Ui.dp(this, 27), Ui.dp(this, 7));
        list.addView(heading);
        group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        // The rows are wider, so that the chosen one stands out on both sides.
        int inset = Ui.dp(this, 9);
        group.setBackground(new InsetDrawable(Ui.shape(this, Ui.PANE, 22), inset, 0, inset, 0));
        group.setPadding(0, 0, 0, 0);
        list.addView(group);
    }

    /** @param opens null when it does its work here */
    private LinearLayout row(final int picture, final int color, final String label, String value, final String detail,
            final Intent opens) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 25), 0, Ui.dp(this, 25), 0);
        row.setBackground(Ui.focusable(this, 0, 16));
        row.setDefaultFocusHighlightEnabled(false);
        row.setFocusable(true);
        row.setClickable(true);
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(Ui.dp(this, 29), Ui.dp(this, 29));
        beside.setMarginEnd(Ui.dp(this, 13));
        row.addView(sign(picture, color, 6, 8), beside);
        TextView text = ListRow.line(this, label, 17, 0xFF10141C, Ui.TEXT);
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (value != null) {
            row.addView(ListRow.line(this, value, 15, 0xFF4A5160, 0xFFAAB1BE));
        }
        row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean focused) {
                if (focused) {
                    explain(picture, color, label);
                    if (detail.equals(HOME_BUTTON)) {
                        showHomeButton();
                    } else {
                        say(view.getTag() == null ? detail : (String) view.getTag());
                    }
                }
            }
        });
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (opens == null) {
                    reconnect();
                } else {
                    startActivity(opens);
                }
            }
        });
        group.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)));
        return row;
    }

    private ImageView sign(int picture, int color, int inside, int corner) {
        ImageView sign = new ImageView(this);
        sign.setImageResource(picture);
        sign.setColorFilter(0xFFFFFFFF);
        sign.setPadding(Ui.dp(this, inside), Ui.dp(this, inside), Ui.dp(this, inside), Ui.dp(this, inside));
        sign.setBackground(Ui.shape(this, color, corner));
        return sign;
    }

    private void explain(int picture, int color, String title) {
        side.removeAllViews();
        side.addView(sign(picture, color, 12, 15), new LinearLayout.LayoutParams(Ui.dp(this, 54), Ui.dp(this, 54)));
        TextView heading = Ui.heading(this, title, 32);
        heading.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 10));
        side.addView(heading);
        TextView words = Ui.text(this, "", 16, 0xFFC4CAD6);
        words.setLineSpacing(0, 1.4f);
        side.addView(words);
    }

    private void say(String words) {
        ((TextView) side.getChildAt(side.getChildCount() - 1)).setText(words);
    }

    private void showHomeButton() {
        boolean on = ButtonService.isRunning();
        String state = !on ? "כפתור הבית לא מחובר, ולכן הוא עלול לפתוח את המסך של Google. לחץ OK כדי לחבר אותו."
                : OriginalHome.chosen(this) ? "בגלל תקלה במסך שלך, כפתור הבית פותח את המסך של Google עד שתכבה את הסטרימר."
                : "כפתור הבית פותח את המסך שלך מכל חלון. אם זה לא קורה, לחץ OK כדי לחבר אותו מחדש, ונסה שוב.";
        // For finding out from a photo what happens on the box.
        String key = ButtonService.homeCode == 0 ? "עוד לא נקלט" : "נקלט, " + ButtonService.homeCode;
        String window = ButtonService.originalWindow;
        say((on ? "מחובר" : "לא מחובר") + "\n" + state + "\n\nהכפתור: " + key + "\nהמסך של Google: "
                + (window.isEmpty() ? "לא נפתח" : "נפתח, " + window.substring(window.lastIndexOf('.') + 1)));
    }

    private void reconnect() {
        say("רק רגע, מחבר");
        TvLink.get(this).reconnectButtons(new TvLink.Callback() {
            @Override
            public void done(String error) {
                if (isDestroyed() || !homeRow.isFocused()) {
                    return;
                }
                if (error == null) {
                    showHomeButton();
                } else {
                    say("החיבור לא הצליח\n" + error);
                }
            }
        });
    }
}
