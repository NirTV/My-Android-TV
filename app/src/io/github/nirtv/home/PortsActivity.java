package io.github.nirtv.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Which of the TV's HDMI sockets the home screen shows, for what the box cannot find out by itself. */
public final class PortsActivity extends Activity {
    /** More than any TV has. */
    private static final int MOST = 8;
    private static final String[] NAMES = {"מחשב", "קונסולת משחקים", "ממיר", "נגן Blu-ray", "מערכת קול", "שם אחר"};

    private LinearLayout list;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout[] panes = Ui.panes(this, "כניסות HDMI");
        LinearLayout side = panes[0];
        TextView about = Ui.text(this, "הסטרימר מזהה לבד מכשירים שתומכים ב-HDMI-CEC, כמו PlayStation. "
                + "מכשיר אחר, למשל מחשב, מוסיפים כאן. אם יש לך טלוויזיית Hisense, היא יכולה לספר לסטרימר מה דולק.", 16, Ui.DIM);
        about.setLineSpacing(0, 1.3f);
        about.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 8));
        side.addView(about);
        TextView add = button(side, "הוסף כניסה", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                chooseNumber();
            }
        });
        button(side, "חבר לטלוויזיית Hisense", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(PortsActivity.this, InputsActivity.class)
                        .putExtra(InputsActivity.EXTRA_PAIR, true));
            }
        });
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(list);
        panes[1].addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        fill();
        add.requestFocus();
    }

    private TextView button(LinearLayout side, String label, View.OnClickListener listener) {
        TextView button = Ui.button(this, label, listener);
        ((LinearLayout.LayoutParams) button.getLayoutParams()).topMargin = Ui.dp(this, 14);
        side.addView(button);
        return button;
    }

    private void fill() {
        list.removeAllViews();
        List<HdmiPorts.Port> ports = HdmiPorts.choices(this);
        TextView heading = Ui.heading(this, ports.isEmpty() ? "עוד לא נמצא כלום חוץ מהסטרימר" : "מוצגות במסך הבית", 20);
        heading.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 8));
        list.addView(heading);
        for (final HdmiPorts.Port port : ports) {
            String socket = "HDMI " + port.number;
            list.addView(new ToggleRow(this, port.device.isEmpty() ? socket : port.device, socket, Ui.TEXT,
                    HdmiPorts.isShown(this, port.number), new ToggleRow.Listener() {
                @Override
                public void onChange(boolean on) {
                    HdmiPorts.show(PortsActivity.this, port.number, on);
                }
            }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private void chooseNumber() {
        final List<Integer> free = new ArrayList<>();
        for (int number = 1; number <= MOST; number++) {
            free.add(number);
        }
        free.remove((Integer) HdmiPorts.own(this));
        for (HdmiPorts.Port port : HdmiPorts.choices(this)) {
            free.remove((Integer) port.number);
        }
        String[] items = new String[free.size()];
        for (int i = 0; i < items.length; i++) {
            items[i] = "HDMI " + free.get(i);
        }
        new AlertDialog.Builder(this).setTitle("לאיזו כניסה הוא מחובר?")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        chooseName(free.get(which));
                    }
                }).show();
    }

    private void chooseName(final int number) {
        new AlertDialog.Builder(this).setTitle("מה מחובר ל-HDMI " + number + "?")
                .setItems(NAMES, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == NAMES.length - 1) {
                            writeName(number);
                        } else {
                            add(number, NAMES[which]);
                        }
                    }
                }).show();
    }

    private void writeName(final int number) {
        final EditText name = new EditText(this);
        name.setSingleLine();
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        new AlertDialog.Builder(this).setTitle("השם של HDMI " + number).setView(name)
                .setPositiveButton("שמור", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        add(number, name.getText().toString().trim());
                    }
                })
                .setNegativeButton("ביטול", null).show();
    }

    private void add(int number, String name) {
        HdmiPorts.add(this, number, name);
        fill();
    }
}
