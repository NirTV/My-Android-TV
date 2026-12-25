package io.github.nirtv.home;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/** The TV's inputs, chosen on this box's own screen. Opened by the remote's TV+ button. */
public final class InputsActivity extends Activity implements TvInputs.Callback {
    /** Opened only to pair with the TV, and not as what the remote's button does. */
    static final String EXTRA_PAIR = "pair";
    private static final int CODE_LENGTH = 4;
    /** The keys for the code, in dp. */
    private static final int KEY = 56;
    private static final int GAP = 6;

    private TvInputs tv;
    /** Null while the screen for the code is shown. */
    private LinearLayout list;
    private String code = "";
    private TextView typed;
    /** A code was sent and the TV has not said yet whether it is right. */
    private boolean entered;
    /** What the phone's keyboard still holds from a code that was already sent. */
    private String sentByPhone = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        tv = TvInputs.get(this);
        if (isPairing() || tv.known().isEmpty() || InputWay.saved(this) == null) {
            load();
        } else {
            ready();
        }
    }

    private boolean isPairing() {
        return getIntent().getBooleanExtra(EXTRA_PAIR, false);
    }

    private void clear() {
        if (list != null) {
            list.removeAllViews();
            return;
        }
        LinearLayout page = Ui.panelScreen(this, "כניסות הטלוויזיה");
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    }

    @Override
    protected void onDestroy() {
        tv.cancel();
        super.onDestroy();
    }

    private void load() {
        say("מתחבר לטלוויזיה דרך הרשת הביתית", "זה יכול לקחת כמה שניות.");
        tv.load(this);
    }

    private void say(String title, String detail) {
        clear();
        list.addView(Ui.heading(this, title, 24));
        if (detail != null) {
            TextView view = Ui.text(this, detail, 17, Ui.DIM);
            view.setLineSpacing(0, 1.3f);
            view.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 18));
            list.addView(view);
        }
    }

    private TextView button(ViewGroup to, String label, final Runnable onClick) {
        TextView view = Ui.button(this, label, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClick.run();
            }
        });
        to.addView(view);
        return view;
    }

    private void retryButton(String label) {
        button(list, label, new Runnable() {
            @Override
            public void run() {
                load();
            }
        }).requestFocus();
    }

    @Override
    public void ready() {
        if (isDestroyed()) {
            return;
        }
        entered = false;
        String own = tv.own();
        if (!isPairing()) {
            new InputWay(TvInputs.WAY, InputWay.MOVES).save(this);
        } else if (own != null) {
            finish();
            return;
        }
        clear();
        if (own == null) {
            say("באיזו כניסה מחובר הסטרימר?", "כך כפתור הבית בשלט ידע להחזיר את הטלוויזיה לכאן.");
        }
        View first = null;
        for (final HisenseTv.Input input : tv.known()) {
            boolean here = input.id.equals(own);
            TextView row = button(list, here ? input.name + " (הסטרימר)" : input.name, new Runnable() {
                @Override
                public void run() {
                    chosen(input);
                }
            });
            LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wide.bottomMargin = Ui.dp(this, 8);
            row.setLayoutParams(wide);
            if (first == null && !here) {
                first = row;
            }
        }
        button(list, "רענן את הרשימה", new Runnable() {
            @Override
            public void run() {
                load();
            }
        });
        if (first != null) {
            first.requestFocus();
        }
    }

    private void chosen(HisenseTv.Input input) {
        if (tv.own() == null) {
            tv.setOwn(input.id);
            ready();
            return;
        }
        if (input.id.equals(tv.own())) {
            finish();
            return;
        }
        say("עובר אל " + input.name, "כפתור הבית בשלט מחזיר לסטרימר.");
        ButtonService.inputMoved();
        tv.change(input.id, new TvInputs.Callback() {
            @Override
            public void ready() {
                finish();
            }

            @Override
            public void codeNeeded(boolean wrongBefore) {}

            @Override
            public void failed(String error) {
                InputsActivity.this.failed(error);
            }
        });
    }

    @Override
    public void failed(String error) {
        if (isDestroyed()) {
            return;
        }
        if (entered) {
            // Most likely the code's time ran out while it was typed, so the TV is asked for another.
            entered = false;
            load();
            return;
        }
        say("לא הצלחתי לדבר עם הטלוויזיה", "אם זה חוזר, צלם את המסך הזה ושלח לי:\n" + error);
        retryButton("נסה שוב");
    }

    @Override
    public void codeNeeded(boolean wrongBefore) {
        if (isDestroyed()) {
            return;
        }
        entered = false;
        code = "";
        showPad(wrongBefore ? "הקוד לא התקבל. הקלד את הספרות שמופיעות עכשיו" : "הקלד את 4 הספרות מהחלון הכחול");
    }

    /**
     * The TV draws its code in a window of its own over the middle of the screen, about 255 to 705 dp
     * across and 160 to 370 dp down, and nothing here can move it. So the keys stay on its left.
     */
    private void showPad(String title) {
        list = null;
        FrameLayout screen = new FrameLayout(this);
        screen.setBackground(new Backdrop());

        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        words.addView(Ui.heading(this, title, 26));
        TextView how = Ui.text(this, "בוחרים ספרות עם החצים ו-OK, או מקלידים במקלדת של השלט בטלפון.\n"
                + "אחרי הספרה הרביעית זה ממשיך לבד.", 17, Ui.DIM);
        how.setLineSpacing(0, 1.3f);
        how.setPadding(0, Ui.dp(this, 8), 0, 0);
        words.addView(how);
        screen.addView(words, at(Gravity.TOP | Gravity.RIGHT, 0, 44, 48));
        screen.addView(Ui.text(this, "החלון הכחול נעלם? בחר ״קוד חדש״.", 17, Ui.DIM),
                at(Gravity.TOP | Gravity.RIGHT, 0, 410, 48));

        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        typed = Ui.text(this, "", 34, Ui.TEXT);
        typed.setGravity(Gravity.CENTER);
        typed.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout.LayoutParams above = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        above.bottomMargin = Ui.dp(this, 14);
        pad.addView(typed, above);
        View middle = null;
        for (int row = 0; row < 3; row++) {
            LinearLayout keys = new LinearLayout(this);
            for (int i = 1; i <= 3; i++) {
                View key = digitKey(keys, row * 3 + i);
                if (row * 3 + i == 5) {
                    middle = key;
                }
            }
            pad.addView(keys);
        }
        LinearLayout last = new LinearLayout(this);
        key(last, "מחק", new Runnable() {
            @Override
            public void run() {
                code = code.isEmpty() ? "" : code.substring(0, code.length() - 1);
                showTyped();
            }
        });
        digitKey(last, 0);
        pad.addView(last);
        TextView again = key(pad, "קוד חדש", new Runnable() {
            @Override
            public void run() {
                load();
            }
        });
        again.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 3 * KEY + 2 * GAP), Ui.dp(this, 44)));
        screen.addView(pad, at(Gravity.TOP | Gravity.LEFT, 44, 112, 0));
        setContentView(screen);
        showTyped();
        // From here every digit is at most two steps away.
        middle.setFocusedByDefault(true);
        middle.requestFocus();
    }

    private FrameLayout.LayoutParams at(int gravity, int left, int top, int right) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, gravity);
        params.setMargins(Ui.dp(this, left), Ui.dp(this, top), Ui.dp(this, right), 0);
        return params;
    }

    private View digitKey(LinearLayout to, final int digit) {
        return key(to, String.valueOf(digit), new Runnable() {
            @Override
            public void run() {
                type(digit);
            }
        });
    }

    private TextView key(LinearLayout to, String label, Runnable onClick) {
        TextView key = button(to, label, onClick);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(Ui.dp(this, KEY), Ui.dp(this, 44));
        size.setMargins(0, 0, Ui.dp(this, GAP), Ui.dp(this, GAP));
        key.setLayoutParams(size);
        key.setGravity(Gravity.CENTER);
        key.setPadding(0, 0, 0, 0);
        key.setAccessibilityDelegate(phoneKeyboard);
        return key;
    }

    /** The phone remote types into whatever is focused and says that it takes text, so each key says so. */
    private final View.AccessibilityDelegate phoneKeyboard = new View.AccessibilityDelegate() {
        @Override
        public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(host, info);
            info.setEditable(true);
            info.setText(sentByPhone + code);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT);
        }

        @Override
        public boolean performAccessibilityAction(View host, int action, Bundle arguments) {
            if (action != AccessibilityNodeInfo.ACTION_SET_TEXT) {
                return super.performAccessibilityAction(host, action, arguments);
            }
            CharSequence text = arguments == null ? null
                    : arguments.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE);
            fromPhone(text == null ? "" : text.toString());
            return true;
        }
    };

    /** @param text everything in the phone's text box: at each change, or once when it is sent */
    private void fromPhone(String text) {
        if (!text.startsWith(sentByPhone) || text.equals(sentByPhone)) {
            sentByPhone = "";
        }
        String digits = text.substring(sentByPhone.length()).replaceAll("[^0-9]", "");
        code = digits.substring(0, Math.min(CODE_LENGTH, digits.length()));
        if (code.length() == CODE_LENGTH) {
            sentByPhone = text;
        }
        typedMore();
    }

    private void type(int digit) {
        code += digit;
        typedMore();
    }

    private void typedMore() {
        if (code.length() == CODE_LENGTH) {
            entered = true;
            say("בודק את הקוד", null);
            tv.enter(code, this);
        } else {
            showTyped();
        }
    }

    private void showTyped() {
        StringBuilder shown = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            shown.append(i == 0 ? "" : " ").append(i < code.length() ? code.charAt(i) : '–');
        }
        typed.setText(shown);
    }

    /** Remotes with number keys can type the code directly. */
    @Override
    public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
        if (typed != null && typed.isAttachedToWindow() && keyCode >= 7 && keyCode <= 16) {
            type(keyCode - 7);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
