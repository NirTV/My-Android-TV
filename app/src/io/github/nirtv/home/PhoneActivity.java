package io.github.nirtv.home;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.net.Inet4Address;

/** Brings the remote to a phone: scan the code with its camera. */
public final class PhoneActivity extends Activity {
    private static final int REFRESH_MS = 1000;
    /** How long the service may take before something must be wrong. */
    private static final int PATIENCE = 8;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView words;
    private ImageView code;
    private TextView turn;
    private TextView approve;
    /** Whether the device lets us press keys. Null until it is known. */
    private Boolean approved;
    private String shown;
    private int waited;
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            show();
            handler.postDelayed(this, REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout[] panes = Ui.panes(this, "שלט בנייד");
        words = Ui.text(this, "", 16, 0xFFC4CAD6);
        words.setLineSpacing(0, 1.35f);
        words.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 20));
        panes[0].addView(words);
        turn = Ui.button(this, "", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                waited = 0;
                if (PhoneService.isTurnedOn(PhoneActivity.this)) {
                    PhoneService.turnOff(PhoneActivity.this);
                } else {
                    PhoneService.turnOn(PhoneActivity.this);
                    check(true);
                }
                show();
            }
        });
        ((LinearLayout.LayoutParams) turn.getLayoutParams()).setMarginStart(Ui.dp(this, 16));
        panes[0].addView(turn);
        approve = Ui.button(this, "אישור הגישה", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                check(true);
            }
        });
        ((LinearLayout.LayoutParams) approve.getLayoutParams()).setMarginStart(Ui.dp(this, 16));
        ((LinearLayout.LayoutParams) approve.getLayoutParams()).bottomMargin = Ui.dp(this, 10);
        panes[0].addView(approve, panes[0].indexOfChild(turn));
        code = new ImageView(this);
        code.setBackground(Ui.shape(this, Color.WHITE, 24));
        int inside = Ui.dp(this, 10);
        code.setPadding(inside, inside, inside, inside);
        code.setContentDescription("קוד לסריקה עם המצלמה של הטלפון");
        panes[1].setGravity(Gravity.CENTER);
        panes[1].addView(code, new LinearLayout.LayoutParams(Ui.dp(this, 320), Ui.dp(this, 320)));
        turn.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        PhoneService.startIfOn(this);
        check(false);
        refresh.run();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    /** The presses go through the access that the setup asks for. @param ask what is missing, now */
    private void check(final boolean ask) {
        if (!PhoneService.isTurnedOn(this)) {
            return;
        }
        final TvLink link = TvLink.get(this);
        link.isOpen(new TvLink.Callback() {
            @Override
            public void done(String closed) {
                if (isDestroyed()) {
                    return;
                }
                if (closed != null) {
                    approved = false;
                    show();
                    if (ask && !isDebuggingOn()) {
                        startActivity(new Intent(PhoneActivity.this, SetupActivity.class)
                                .putExtra(SetupActivity.EXTRA_ASKED, true));
                    }
                    return;
                }
                link.hello(ask, new TvLink.Callback() {
                    @Override
                    public void done(String error) {
                        approved = error == null;
                        if (!isDestroyed()) {
                            show();
                        }
                    }
                });
            }
        });
    }

    private boolean isDebuggingOn() {
        return Settings.Global.getInt(getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1;
    }

    private void show() {
        boolean on = PhoneService.isTurnedOn(this);
        Inet4Address address = PhoneName.homeAddress();
        boolean refused = on && Boolean.FALSE.equals(approved);
        String link = !on || refused || address == null || !PhoneService.isServing() ? null
                : "http://" + address.getHostAddress() + ":" + PhoneServer.PORT + "/?k=" + PhoneService.secret(this);
        turn.setText(on ? "כיבוי וניתוק הטלפונים" : "הדלקת השלט בנייד");
        if (!on) {
            words.setText("הטלפון יכול להחליף את השלט: חיצים, עוצמת קול, הקלדה ופתיחת אפליקציות.\n\n"
                    + "הכול נשאר ברשת הביתית. כשהשלט בנייד דלוק, המכשיר נשאר זמין לטלפון גם במצב שינה, "
                    + "וזה צורך מעט יותר חשמל.");
        } else if (refused) {
            waited = 0;
            words.setText(!isDebuggingOn() ? "כדי שהטלפון ישלוט בטלוויזיה צריך להפעיל פעם אחת את הגישה למכשיר. לחץ על ״אישור הגישה״ ופעל לפי ההסבר."
                    : "צריך אישור אחד על המסך. לחץ על ״אישור הגישה״. כשתופיע שאלה של Android, סמן ״אפשר תמיד״ ולחץ ״אישור״.\n\n"
                    + "אם שום שאלה לא מופיעה, המכשיר הזה לא מאפשר את הגישה, והשלט בנייד לא יכול לעבוד בו.");
        } else if (address == null) {
            words.setText("המכשיר לא מחובר לרשת. חבר אותו ל-Wi-Fi של הבית.");
        } else if (link != null) {
            waited = 0;
            words.setText("1. חבר את הטלפון ל-Wi-Fi של הבית.\n"
                    + "2. סרוק את הקוד עם המצלמה ולחץ על הקישור.\n"
                    + "3. בטלפון יופיע הסבר איך להוסיף סמל למסך הבית. מאז השלט נפתח ממנו כמו אפליקציה.\n\n"
                    + "זה הכול. כל מי שברשת הביתית יכול לסרוק את הקוד ולהשתמש בשלט.");
        } else {
            words.setText(waited++ < PATIENCE ? "רק רגע." : "השלט לא הצליח לעלות. כבה אותו, הדלק שוב, ואם זה לא עוזר הפעל מחדש את המכשיר.");
        }
        approve.setVisibility(refused ? View.VISIBLE : View.GONE);
        code.setVisibility(link == null ? View.INVISIBLE : View.VISIBLE);
        if (link != null && !link.equals(shown)) {
            BitmapDrawable drawable = new BitmapDrawable(getResources(), draw(link));
            drawable.setFilterBitmap(false);
            code.setImageDrawable(drawable);
        }
        shown = link;
    }

    static Bitmap draw(String link) {
        QrCode qr = QrCode.encodeText(link, QrCode.Ecc.MEDIUM);
        int border = 3;
        int scale = 12;
        int size = (qr.size + border * 2) * scale;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                boolean dark = qr.getModule(x / scale - border, y / scale - border);
                bitmap.setPixel(x, y, dark ? Color.BLACK : Color.WHITE);
            }
        }
        return bitmap;
    }
}
