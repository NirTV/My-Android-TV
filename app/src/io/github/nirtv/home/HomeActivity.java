package io.github.nirtv.home;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/** The home screen: a clock, the chosen apps in a row and the TV's sockets, nothing else. */
public final class HomeActivity extends Activity implements DockView.Listener, PortsView.Listener {
    /** Opens in the mode that changes the order of the apps. */
    static final String EXTRA_ARRANGE = "arrange";
    private static final int PORTS_DELAY_MS = 800;
    private static final int PORTS_BUSY_MS = 120000;
    private static final int PORTS_OFTEN_MS = 10000;
    private static final int PORTS_SELDOM_MS = 60000;
    private static final int SOFT = 0xFFC4CAD6;
    private static final String PHONE_REMOTE = "io.github.nirtv.remote";

    private Apps apps;
    private Wallpaper wallpaper;
    private DockView dock;
    private TextView greeting;
    private View top;
    private TextView hint;
    private View chooseButton;
    private View phoneButton;
    private View statsButton;
    private View widgetsButton;
    private View castButton;
    private WidgetsView widgets;
    private PortsView portsRow;
    private HdmiPorts ports;
    private final Runnable readPorts = new Runnable() {
        @Override
        public void run() {
            if (!resumed) {
                return;
            }
            ports.read(new HdmiPorts.Listener() {
                @Override
                public void onPorts(List<HdmiPorts.Port> found) {
                    if (!isDestroyed()) {
                        portsRow.show(found);
                    }
                }
            });
        }
    };
    /** While the home screen shows: often right after the person did something, and then seldom. */
    private final Runnable followPorts = new Runnable() {
        @Override
        public void run() {
            readPorts.run();
            lookAtWidgets();
            Updates.daily(HomeActivity.this, markUpdate);
            boolean busy = SystemClock.uptimeMillis() - touchedAt < PORTS_BUSY_MS;
            portsRow.postDelayed(this, busy ? PORTS_OFTEN_MS : PORTS_SELDOM_MS);
        }
    };
    private final Runnable markUpdate = new Runnable() {
        @Override
        public void run() {
            boolean ready = Updates.isReady(HomeActivity.this);
            Mark.put(chooseButton, ready, 8);
            chooseButton.setContentDescription(ready ? "הגדרות מסך הבית, יש עדכון" : "הגדרות מסך הבית");
        }
    };
    private long touchedAt;
    private boolean light;
    /** Whether there is a remote for the phone to open or to tell about. */
    private boolean phone;
    private boolean stale = true;
    private boolean resumed;
    /** Whether the person sees the home screen now. */
    static boolean inFront;
    private final Runnable settled = new Runnable() {
        @Override
        public void run() {
            CrashGuard.settled(HomeActivity.this);
            TvLink.get(HomeActivity.this).keepApproval();
            if (inFront && !ButtonService.isRunning() && ButtonService.isTurnedOn(HomeActivity.this)) {
                TvLink.get(HomeActivity.this).reconnectButtons(null);
            }
        }
    };
    private final BroadcastReceiver packageChanges = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            Uri changed = intent.getData();
            if (changed == null || !apps.concerns(changed.getSchemeSpecificPart())) {
                return;
            }
            if (resumed) {
                refresh();
            } else {
                // Not now, while another app needs the box.
                stale = true;
            }
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (CrashGuard.starting(this)) {
            startActivity(new Intent(this, OriginalActivity.class)
                    .putExtra(OriginalActivity.EXTRA_CRASHED, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        light = Light.isOn(this);
        phone = Edition.PHONE_ALWAYS || hasPhoneRemote();
        Setup.watch(this);
        apps = new Apps(this);
        FrameLayout screen = new FrameLayout(this);
        wallpaper = new Wallpaper(this);
        screen.addView(wallpaper);

        dock = new DockView(this, wallpaper);
        dock.setListener(this);

        chooseButton = Ui.iconButton(this, R.drawable.gear, "הגדרות מסך הבית", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                choose();
            }
        });
        phoneButton = Ui.iconButton(this, R.drawable.phone, "שלט בטלפון", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPhoneRemote();
            }
        });
        statsButton = Ui.iconButton(this, R.drawable.stats, "סטטיסטיקה", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, UsageActivity.class));
            }
        });
        widgetsButton = Ui.iconButton(this, R.drawable.widgets, "ווידג'טים", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, WidgetsActivity.class));
            }
        });
        castButton = Ui.iconButton(this, R.drawable.cast, "שידור מהמחשב", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, CastActivity.class));
            }
        });
        final LinearLayout icons = new LinearLayout(this);
        icons.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        for (View button : icons()) {
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
            size.setMargins(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
            icons.addView(button, size);
        }
        icons.setPadding(Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5));
        icons.setBackground(new Glass(wallpaper, icons, 25));
        FrameLayout.LayoutParams corner = wrap(Gravity.TOP | Gravity.LEFT);
        corner.setMargins(Ui.dp(this, 44), Ui.dp(this, 32), 0, 0);
        screen.addView(icons, corner);

        widgets = new WidgetsView(this, wallpaper, new WidgetsView.Listener() {
            @Override
            public void onWidget(Widget widget) {
                startActivity(new Intent(HomeActivity.this, WidgetActivity.class)
                        .putExtra(WidgetActivity.EXTRA_WIDGET, widget.name()));
            }
        });
        FrameLayout.LayoutParams under = wrap(Gravity.TOP | Gravity.LEFT);
        under.setMargins(Ui.dp(this, 44), Ui.dp(this, 98), 0, 0);
        screen.addView(widgets, under);

        LinearLayout time = new LinearLayout(this);
        time.setOrientation(LinearLayout.VERTICAL);
        time.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        greeting = Ui.text(this, "", 16, SOFT);
        time.addView(greeting);
        TextClock clock = clock("HH:mm", 58, 0xFFF2F4F8);
        clock.setLetterSpacing(-0.025f);
        clock.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        time.addView(clock);
        time.addView(clock("EEEE, d בMMMM", 15, SOFT));
        FrameLayout.LayoutParams beside = wrap(Gravity.TOP | Gravity.RIGHT);
        beside.setMargins(0, Ui.dp(this, 32), Ui.dp(this, 44), 0);
        screen.addView(time, beside);
        top = time;

        ports = new HdmiPorts(this);
        portsRow = new PortsView(this);
        portsRow.setListener(this);
        FrameLayout.LayoutParams below = wrap(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        below.topMargin = Ui.dp(this, 450 - PortsView.ROOM);
        screen.addView(portsRow, below);
        // Over the others, since its light reaches them.
        screen.addView(dock);

        // Something to say about what is selected, above its name.
        hint = Ui.text(this, "", 17, SOFT);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams above = wrap(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        above.topMargin = Ui.dp(this, 186);
        screen.addView(hint, above);
        wallpaper.onChange(new Runnable() {
            @Override
            public void run() {
                dock.invalidate();
                icons.invalidate();
                widgets.redraw();
            }
        });
        setContentView(screen);
        rise();
        arrange(getIntent());

        IntentFilter filter = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        Ui.listen(this, packageChanges, filter);
        screen.postDelayed(settled, CrashGuard.SETTLE_MS);
    }

    private TextClock clock(String format, int sp, int color) {
        TextClock clock = new TextClock(this);
        clock.setFormat24Hour(format);
        clock.setFormat12Hour(format);
        Ui.style(clock, sp, color);
        return clock;
    }

    private static FrameLayout.LayoutParams wrap(int gravity) {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, gravity);
    }

    /** Once, when the home screen starts: the apps come up into their place. */
    private void rise() {
        if (light || !ValueAnimator.areAnimatorsEnabled()) {
            return;
        }
        for (View view : new View[] {dock, portsRow, top}) {
            view.setAlpha(0);
            view.setTranslationY(Ui.dp(this, view == top ? -12 : 24));
            view.animate().alpha(1).translationY(0).setDuration(500).setInterpolator(new DecelerateInterpolator(2));
        }
    }

    private static String greeting(int hour) {
        return hour < 5 || hour >= 22 ? "לילה טוב" : hour < 12 ? "בוקר טוב" : hour < 17 ? "צהריים טובים" : "ערב טוב";
    }

    @Override
    protected void onDestroy() {
        if (wallpaper != null) {
            unregisterReceiver(packageChanges);
        }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (light != Light.isOn(this) || !Edition.PHONE_ALWAYS && phone != hasPhoneRemote()) {
            // The other look, chosen in the settings, or another icon.
            recreate();
        } else if (Setup.isDue(this)) {
            startActivity(new Intent(this, SetupActivity.class));
        }
        resumed = true;
        inFront = true;
        greeting.setText(greeting(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)));
        wallpaper.load();
        if (stale) {
            stale = false;
            refresh();
        }
        lookAtPorts();
        widgets.show();
        markUpdate.run();
    }

    private void lookAtWidgets() {
        widgets.show();
        News.refresh(this, new Runnable() {
            @Override
            public void run() {
                if (!isDestroyed()) {
                    widgets.show();
                }
            }
        });
    }

    /** From when the home screen shows until it is left, and once more when the box has just woken and is still asking around. */
    private void lookAtPorts() {
        long again = ports.untilMet(ButtonService.sinceWaking());
        if (again > 0) {
            ports.forget();
            portsRow.show(ports.ports());
            portsRow.postDelayed(readPorts, again);
        }
        // After the first frames, which matter more.
        touchedAt = SystemClock.uptimeMillis();
        portsRow.postDelayed(followPorts, PORTS_DELAY_MS);
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        long before = touchedAt;
        touchedAt = SystemClock.uptimeMillis();
        if (resumed && touchedAt - before > PORTS_BUSY_MS) {
            // Back at the TV: what is shown may be a minute old.
            portsRow.removeCallbacks(followPorts);
            portsRow.post(followPorts);
        }
    }

    @Override
    public void onPortSelected(HdmiPorts.Port port) {
        if (port == null) {
            explain();
        } else {
            say(PortsView.describe(port));
        }
    }

    @Override
    public void onPortOpened(HdmiPorts.Port port) {
        if (!port.own) {
            goTo(port);
        }
    }

    private void goTo(HdmiPorts.Port port) {
        ButtonService.inputMoved();
        if (port.id == null) {
            TvLink.get(this).openInput("stream " + (port.number << 12), new TvLink.Callback() {
                @Override
                public void done(String error) {
                    failedToGo(error);
                }
            });
            return;
        }
        TvInputs.get(this).change(port.id, new TvInputs.Callback() {
            @Override
            public void ready() {}

            @Override
            public void codeNeeded(boolean wrongBefore) {}

            @Override
            public void failed(String error) {
                failedToGo(error);
            }
        });
    }

    private void failedToGo(String error) {
        if (error != null && resumed) {
            Toast.makeText(this, "המעבר לא הצליח. " + error, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onPause() {
        resumed = false;
        inFront = false;
        portsRow.removeCallbacks(readPorts);
        portsRow.removeCallbacks(followPorts);
        super.onPause();
    }

    @Override
    protected void onStop() {
        settled.run();
        super.onStop();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            wallpaper.release();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        dock.arrange(false);
        if (dock.requestFocus()) {
            dock.toStart();
        }
        arrange(intent);
        explain();
    }

    private void arrange(Intent intent) {
        if (intent.getBooleanExtra(EXTRA_ARRANGE, false)) {
            intent.removeExtra(EXTRA_ARRANGE);
            dock.arrange(true);
        }
    }

    @Override
    public void onBackPressed() {
        // There is nothing behind the home screen, only a way out of moving apps.
        if (dock.isHolding()) {
            dock.hold(false);
        } else if (dock.isArranging()) {
            dock.arrange(false);
            explain();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // From the icons at the top to the widgets, the apps, and from there to the sockets.
        View[] icons = icons();
        int icon = icons.length - 1;
        while (icon >= 0 && !icons[icon].isFocused()) {
            icon--;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                return portsRow.isIn() && dock.requestFocus() || icon >= 0
                        || !widgets.isIn() && widgets.enter() || chooseButton.requestFocus();
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (icon >= 0 && widgets.enter() || (icon >= 0 || widgets.isIn()) && dock.requestFocus()) {
                    return true;
                }
                if (!portsRow.isIn() && portsRow.enter()) {
                    // What it said when the screen opened may have changed since.
                    readPorts.run();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (portsRow.isIn()) {
                    portsRow.step(1);
                } else if (widgets.isIn()) {
                    widgets.step(1);
                } else {
                    icons[Math.min(icon + 1, icons.length - 1)].requestFocus();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (portsRow.isIn()) {
                    portsRow.step(-1);
                } else if (widgets.isIn()) {
                    widgets.step(-1);
                } else {
                    icons[Math.max(icon - 1, 0)].requestFocus();
                }
                return true;
            default:
        }
        return super.onKeyDown(keyCode, event);
    }

    /** The light look has no widgets. */
    private View[] icons() {
        List<View> icons = new ArrayList<>(Arrays.asList(chooseButton, phoneButton, statsButton, widgetsButton, castButton));
        if (light) {
            icons.remove(widgetsButton);
        }
        if (!phone) {
            icons.remove(phoneButton);
        }
        return icons.toArray(new View[0]);
    }

    private void refresh() {
        Apps.App selected = dock.selected();
        refresh(selected == null ? null : selected.packageName);
    }

    private void refresh(String selected) {
        boolean hadFocus = dock.isFocused() || getCurrentFocus() == null;
        dock.show(apps.home(), selected);
        if (hadFocus && !dock.requestFocus()) {
            // Without any app, the way to choose some.
            chooseButton.requestFocus();
        }
    }

    @Override
    public void onSelected(Apps.App app) {
        explain();
    }

    /** The line above the apps says what the remote does now, when that is not plain. */
    private void explain() {
        Apps.App app = dock.selected();
        say(dock.isHolding() ? "החצים מזיזים את " + app.label + ". לחץ OK לסיום"
                : app == null ? "אין כאן אפליקציות. בוחרים אותן בגלגל השיניים"
                : dock.isArranging() ? "בחר אפליקציה ולחץ OK כדי להזיז אותה. חזור לסיום"
                : app.installed ? null : "לחץ OK להתקנה מ-Google Play");
    }

    @Override
    public void onHeld(boolean held) {
        explain();
    }

    @Override
    public void onSwapped(Apps.App held, Apps.App other) {
        apps.swap(held.packageName, other.packageName);
    }

    private void say(String text) {
        hint.setText(text);
    }

    @Override
    public void onOpen(Apps.App app, Rect tile) {
        open(app.openIntent(), light ? null : ActivityOptions.makeScaleUpAnimation(
                dock, tile.left, tile.top, tile.width(), tile.height()).toBundle());
    }

    private void choose() {
        ports.forget();
        stale = true;
        open(new Intent(this, AppsActivity.class), null);
    }

    private boolean hasPhoneRemote() {
        // Intent.resolveActivity() would not look whether a named activity is there.
        return getPackageManager().resolveActivity(
                new Intent().setClassName(PHONE_REMOTE, PHONE_REMOTE + ".PairActivity"), 0) != null;
    }

    /** Opens the window with the code that brings the remote to the phone's screen. */
    private void openPhoneRemote() {
        try {
            startActivity(new Intent().setClassName(PHONE_REMOTE, PHONE_REMOTE + ".PairActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "השלט בטלפון לא מותקן", Toast.LENGTH_LONG).show();
        }
    }

    private void open(Intent intent, Bundle animation) {
        try {
            startActivity(intent, animation);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "לא הצלחתי לפתוח", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onMenu(final Apps.App app) {
        String[] items = app.installed
                ? new String[] {"הזז", "הסר ממסך הבית", "פרטי האפליקציה", "הסר התקנה"}
                : new String[] {"הזז", "הסר ממסך הבית"};
        new AlertDialog.Builder(this).setTitle(app.label)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Uri uri = Uri.fromParts("package", app.packageName, null);
                        switch (which) {
                            case 0:
                                dock.hold(true);
                                break;
                            case 1:
                                apps.remove(app.packageName);
                                refresh();
                                break;
                            case 2:
                                open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri), null);
                                break;
                            default:
                                open(new Intent(Intent.ACTION_DELETE, uri), null);
                        }
                    }
                }).show();
    }
}
