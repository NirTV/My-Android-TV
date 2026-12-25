package io.github.nirtv.home;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * Gives the device back as it was: all that was turned off or removed here, and the original home screen last
 * checked. Without that, a device whose original home is off would be left with none once this app is gone.
 */
public final class RestoreActivity extends Activity {
    private TextView title;
    private TextView detail;
    private LinearLayout buttons;
    private boolean busy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = Ui.panelScreen(this, "החזרה למצב המקורי");
        title = Ui.heading(this, "", 24);
        title.setPadding(0, 0, 0, Ui.dp(this, 10));
        page.addView(title);
        detail = Ui.text(this, "", 17, Ui.DIM);
        detail.setLineSpacing(0, 1.3f);
        detail.setPadding(0, 0, 0, Ui.dp(this, 28));
        page.addView(detail);
        buttons = new LinearLayout(this);
        page.addView(buttons);
        if (isAsItWas()) {
            restored();
            return;
        }
        show("להדליק שוב את כל מה שכובה?", "כל הרכיבים שכובו או הוסרו כאן יחזרו, וגם מסך הבית המקורי.\n"
                + "חובה לעשות את זה לפני שמסירים את האפליקציה. בלי זה המכשיר עלול להישאר בלי מסך בית.");
        button("החזר הכול", new Runnable() {
            @Override
            public void run() {
                restore();
            }
        });
        button("ביטול", new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (!busy) {
            super.onBackPressed();
        }
    }

    private void show(String heading, String text) {
        title.setText(heading);
        detail.setText(text);
        buttons.removeAllViews();
    }

    private void button(String label, final Runnable onClick) {
        TextView view = Ui.button(this, label, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClick.run();
            }
        });
        buttons.addView(view);
        if (buttons.getChildCount() == 1) {
            view.requestFocus();
        }
    }

    private boolean isAsItWas() {
        return Lighten.items(this, false).isEmpty() && Lighten.removed(this).isEmpty()
                && (OriginalHome.find(this) == null || OriginalHome.isFullyOn(this));
    }

    private void restore() {
        busy = true;
        show("רק רגע, מחזיר הכול", "אל תכבה את המכשיר.");
        // From here on nothing turns the original off by itself, even if the next step fails.
        OriginalHome.keep(this, true);
        final TvLink link = TvLink.get(this);
        if (OriginalHome.find(this) != null) {
            link.giveOriginalBack(null);
        }
        for (Lighten.Item item : Lighten.removed(this)) {
            link.remove(false, item.app, null);
        }
        List<String> off = new ArrayList<>();
        for (Lighten.Item item : Lighten.items(this, false)) {
            off.add(item.app);
        }
        TvLink.Callback done = new TvLink.Callback() {
            @Override
            public void done(String error) {
                busy = false;
                if (isDestroyed()) {
                    return;
                }
                if (isAsItWas()) {
                    restored();
                } else {
                    failed(error);
                }
            }
        };
        if (off.isEmpty()) {
            link.hello(false, done);
        } else {
            link.lighten(true, off, done);
        }
    }

    private void failed(String error) {
        show("לא הכול חזר", (error == null ? "חלק מהרכיבים עדיין כבויים." : error) + "\nלא כדאי להסיר את האפליקציה לפני שזה מצליח.");
        button("נסה שוב", new Runnable() {
            @Override
            public void run() {
                restore();
            }
        });
    }

    private void restored() {
        OriginalHome.keep(this, true);
        show("הכול דלוק", "המכשיר כמו שהיה לפני שהותאם כאן. מסך הבית המקורי יישאר דלוק עד שתבחר לכבות אותו.\n"
                + "עכשיו אפשר להסיר את האפליקציה, או להמשיך להשתמש בה.");
        button("סיום", new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
        button("הסרת האפליקציה", new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", getPackageName(), null)));
            }
        });
    }
}
