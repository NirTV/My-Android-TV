package io.github.nirtv.home;

import java.util.HashSet;
import java.util.Set;

/** Decides what each remote key does. Free of Android services so that it can be tested alone. */
final class ButtonLogic {
    interface Tv {
        /** The remote's Input button shows a menu of the TV: it needs the arrows. */
        int MENU = 1;
        /** The TV moves on to another input with every press. */
        int MOVES = 2;
        /** The TV goes to one fixed input, so the next press comes back. */
        int FIXED = 3;

        void key(int keyCode);

        /** @return how the TV reacts, or 0 when it is not known yet and nothing was sent */
        int openInput();

        void showThisBox();

        /** @return true when it opened the home screen, false to leave it to the system */
        boolean goHome();

        /** Whether the TV was seen to obey this box. */
        boolean controlsTv();

        void controlModeChanged(boolean on);

        void offerOriginalHome();
    }

    static final int KEY_HOME = 3;
    static final int KEY_BACK = 4;
    static final int KEY_UP = 19;
    static final int KEY_DOWN = 20;
    static final int KEY_LEFT = 21;
    static final int KEY_RIGHT = 22;
    static final int KEY_CENTER = 23;
    static final int KEY_ENTER = 66;
    static final int KEY_CHANNEL_UP = 166;
    static final int KEY_CHANNEL_DOWN = 167;
    static final int KEY_TV_INPUT = 178;
    /** What the Home button of some Xiaomi remotes sends. */
    static final int KEY_ALL_APPS = 284;
    /** After Input is pressed, arrows go to the TV's own input menu for this long. */
    static final long MENU_MS = 8000;
    static final long HOLD_MS = 700;
    /** Holding Back this long is the way out when the home screen itself is of no use. */
    static final long RESCUE_MS = 5000;

    private final Tv tv;
    private final Set<Integer> swallowed = new HashSet<>();
    private int buttonCode;
    private int buttonScan;
    private boolean pressed;
    private boolean held;
    private boolean locked;
    private long pressedAt;
    private long menuUntil;
    private boolean away;
    private boolean fixed;
    private boolean trying;
    private boolean backHeld;
    private long backAt;

    ButtonLogic(Tv tv) {
        this.tv = tv;
    }

    void setButton(int keyCode, int scanCode) {
        buttonCode = keyCode;
        buttonScan = scanCode;
    }

    /** Keys the box cannot do without, so they can never become the Input button. */
    static boolean canBeButton(int keyCode) {
        switch (keyCode) {
            case KEY_HOME:
            case KEY_BACK:
            case KEY_UP:
            case KEY_DOWN:
            case KEY_LEFT:
            case KEY_RIGHT:
            case KEY_CENTER:
            case KEY_ENTER:
            case 24: // volume up
            case 25: // volume down
            case 26: // power
            case KEY_ALL_APPS:
                return false;
            default:
                return true;
        }
    }

    /** @return true when the key must not reach the box */
    boolean onKey(int keyCode, int scanCode, boolean down, long now) {
        if (isButton(keyCode, scanCode)) {
            onButton(down, now);
            return true;
        }
        if (keyCode == KEY_BACK) {
            // Only the press and the release arrive here, without repeats in between.
            if (down && !backHeld) {
                backAt = now;
            } else if (!down && backHeld && now - backAt >= RESCUE_MS) {
                tv.offerOriginalHome();
            }
            backHeld = down;
        }
        if (!down) {
            return swallowed.remove(keyCode);
        }
        if (keyCode == KEY_HOME || keyCode == KEY_ALL_APPS) {
            if (swallowed.contains(keyCode)) {
                return true;
            }
            boolean stay = away && trying;
            if (away) {
                tv.showThisBox();
            }
            away = false;
            trying = false;
            menuUntil = 0;
            setLocked(false);
            if (stay || tv.goHome()) {
                swallowed.add(keyCode);
                return true;
            }
            return false;
        }
        int tvKey = tvKey(keyCode);
        if (tvKey == 0 || !(locked || now < menuUntil)) {
            return false;
        }
        swallowed.add(keyCode);
        tv.key(tvKey);
        boolean closesMenu = keyCode == KEY_CENTER || keyCode == KEY_ENTER || keyCode == KEY_BACK;
        menuUntil = closesMenu ? 0 : now + MENU_MS;
        return true;
    }

    private boolean isButton(int keyCode, int scanCode) {
        if (buttonCode == 0 && buttonScan == 0) {
            return false;
        }
        return keyCode == buttonCode && scanCode == buttonScan;
    }

    private void onButton(boolean down, long now) {
        if (down) {
            if (!pressed) {
                pressed = true;
                held = false;
                pressedAt = now;
            } else if (!held && now - pressedAt >= HOLD_MS) {
                hold();
            }
            return;
        }
        if (!pressed) {
            return;
        }
        pressed = false;
        if (held) {
            return;
        }
        if (now - pressedAt >= HOLD_MS) {
            hold();
            return;
        }
        shortPress(now);
    }

    void shortPress(long now) {
        if (away && fixed) {
            away = false;
            tv.showThisBox();
            return;
        }
        inputOpened(tv.openInput(), now);
    }

    /**
     * The TV was asked for another input, whoever asked for it. Its menu gets the arrows for a
     * moment, but only when it is known to show one: otherwise the box would seem frozen.
     */
    void inputOpened(int reaction, long now) {
        if (reaction == 0) {
            return;
        }
        away = true;
        trying = false;
        fixed = reaction == Tv.FIXED;
        menuUntil = reaction == Tv.MENU ? now + MENU_MS : 0;
    }

    /** The setup is trying something on the TV. Home then comes back to the setup itself. */
    void trying(boolean on) {
        away = on;
        trying = on;
        fixed = false;
        menuUntil = 0;
    }

    private void hold() {
        held = true;
        if (!locked && !tv.controlsTv()) {
            tv.openInput();
            return;
        }
        away = true;
        setLocked(!locked);
    }

    private void setLocked(boolean on) {
        if (locked != on) {
            locked = on;
            if (!on) {
                menuUntil = 0;
            }
            tv.controlModeChanged(on);
        }
    }

    private static int tvKey(int keyCode) {
        switch (keyCode) {
            case KEY_UP:
            case KEY_DOWN:
            case KEY_LEFT:
            case KEY_RIGHT:
            case KEY_CENTER:
            case KEY_BACK:
            case KEY_CHANNEL_UP:
            case KEY_CHANNEL_DOWN:
                return keyCode;
            case KEY_ENTER:
                return KEY_CENTER;
            default:
                return 0;
        }
    }
}
