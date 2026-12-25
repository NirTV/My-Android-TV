package io.github.nirtv.home;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The ways to show the computer's screen on the TV. All of them stay inside the home network. */
public final class CastActivity extends Activity {
    /** What receives the screen of Windows on a Xiaomi box. Both can be turned off in {@link Lighten}. */
    private static final List<String> MIRROR = Arrays.asList("com.xiaomi.mitv.smartshare", "com.xiaomi.wfdsinkhelperservice");
    private static final String CHROMECAST = "com.google.android.apps.mediashell";
    private static final String MOONLIGHT = "com.limelight";

    private LinearLayout side;
    private LinearLayout list;
    private TextView mirrorState;
    private TextView moonlightState;
    private boolean busy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout[] panes = Ui.panes(this, "שידור מהמחשב");
        side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), 0);
        panes[0].addView(side);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        panes[1].addView(list);
        final String name = name();
        if (isOn(CHROMECAST)) {
            way("סרטון או לשונית, עם Chrome", "הכי פשוט", R.drawable.web, 0xFF4C82F7, new Runnable() {
                @Override
                public void run() {
                    say(R.drawable.web, 0xFF4C82F7,
                            "במחשב, בדפדפן Chrome: שלוש הנקודות למעלה, ״העברה, שמירה ושיתוף״ (Cast, save, and share), ואז ״העברה״ (Cast).",
                            "בוחרים את " + name + ". אין מה להתקין, והקול נשמע בטלוויזיה.\n\n"
                            + "כדי להראות את כל המסך, בוחרים שם Sources ואז Cast screen. אז הקול יכול להישאר במחשב.");
                }
            }, null);
        }
        if (isInstalled(MIRROR.get(0))) {
            mirrorState = way("כל המסך של Windows", "", R.drawable.computer, 0xFF23A6A0, new Runnable() {
                @Override
                public void run() {
                    tellMirror();
                }
            }, new Runnable() {
                @Override
                public void run() {
                    turnMirrorOn();
                }
            });
        }
        moonlightState = way("משחקים ותמונה חלקה, עם Moonlight", "", R.drawable.moonlight, 0xFF5F6AD8, new Runnable() {
            @Override
            public void run() {
                say(R.drawable.moonlight, 0xFF5F6AD8,
                        "פעם אחת מתקינים במחשב את Sunshine, מ-app.lizardbyte.dev, וכאן את Moonlight. "
                        + "Moonlight מוצא את המחשב לבד ומראה קוד, ומקלידים אותו במחשב ב-Sunshine.",
                        "אחרי זה פותחים כאן את Moonlight ובוחרים Desktop. " + (Box.is(Box.XIAOMI)
                        ? "בסטרימר הזה בוחרים בהגדרות של Moonlight את הקידוד H.264, כי באחר המסך עלול להישאר שחור.\n\n" : "\n\n")
                        + (isInstalled(MOONLIGHT) ? "OK פותח את Moonlight." : "OK פותח את Moonlight בחנות של Google."));
            }
        }, new Runnable() {
            @Override
            public void run() {
                openMoonlight();
            }
        });
        list.getChildAt(0).requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        show();
    }

    private void show() {
        moonlightState.setText(isInstalled(MOONLIGHT) ? "מותקן" : "לא מותקן");
        if (mirrorState != null) {
            mirrorState.setText(busy ? "רק רגע" : isMirrorOn() ? "מוכן" : "כבוי");
        }
        View focused = list.getFocusedChild();
        if (focused != null) {
            ((Runnable) focused.getTag()).run();
        }
    }

    /** @param opens null for a way that needs nothing from the box */
    private TextView way(String name, String value, int picture, int color, final Runnable tell, final Runnable opens) {
        TextView end = ListRow.line(this, value, 15, 0xFF4A5160, 0xFFAAB1BE);
        ListRow row = new ListRow(this, name, null, Ui.TEXT, end);
        row.setTag(tell);
        row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean focused) {
                if (focused) {
                    tell.run();
                }
            }
        });
        if (opens == null) {
            row.setClickable(false);
        } else {
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    opens.run();
                }
            });
        }
        list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54)));
        return end;
    }

    private void say(int picture, int color, String... words) {
        Ui.about(side, picture, color, words);
    }

    private void tellMirror() {
        String how = "במחשב לוחצים על מקש Windows יחד עם K, ובוחרים את " + name() + ". הקול עובר לטלוויזיה.";
        say(R.drawable.computer, 0xFF23A6A0, isMirrorOn() ? how
                : "שיתוף המסך של הסטרימר כבוי, כי הוא נכלל ב״הקלה על הסטרימר״. לחץ OK כדי להדליק אותו.",
                isMirrorOn() ? "אין מה להתקין, אבל המחשב צריך Wi-Fi. כשלא צריך את זה יותר, אפשר לכבות שוב ב״הקלה על הסטרימר״." : how);
    }

    private void turnMirrorOn() {
        if (busy || isMirrorOn()) {
            return;
        }
        List<String> off = new ArrayList<>();
        for (String app : MIRROR) {
            if (isInstalled(app) && !isOn(app)) {
                off.add(app);
            }
        }
        busy = true;
        show();
        TvLink.get(this).lighten(true, off, new TvLink.Callback() {
            @Override
            public void done(String error) {
                busy = false;
                if (isDestroyed()) {
                    return;
                }
                show();
                if (error != null) {
                    say(R.drawable.computer, 0xFF23A6A0, "ההדלקה לא הצליחה.", error);
                }
            }
        });
    }

    private void openMoonlight() {
        Intent open = getPackageManager().getLeanbackLaunchIntentForPackage(MOONLIGHT);
        if (open == null) {
            open = getPackageManager().getLaunchIntentForPackage(MOONLIGHT);
        }
        try {
            startActivity(open != null ? open
                    : new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + MOONLIGHT)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "אין כאן חנות אפליקציות", Toast.LENGTH_LONG).show();
        }
    }

    /** As the computer shows it in its list. */
    private String name() {
        String name = Settings.Global.getString(getContentResolver(), "device_name");
        return name == null || name.isEmpty() ? "הסטרימר" : "״" + name + "״";
    }

    private boolean isMirrorOn() {
        for (String app : MIRROR) {
            if (isInstalled(app) && !isOn(app)) {
                return false;
            }
        }
        return true;
    }

    private boolean isInstalled(String app) {
        try {
            getPackageManager().getApplicationInfo(app, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private boolean isOn(String app) {
        try {
            return getPackageManager().getApplicationInfo(app, 0).enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }
}
