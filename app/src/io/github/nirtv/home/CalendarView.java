package io.github.nirtv.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.KeyEvent;
import android.view.View;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Five weeks as a table. The arrows move between the days, and below the last row to later weeks. The chosen day is
 * told in full at the side; OK moves there when it has more than fits.
 */
final class CalendarView extends View {
    private static final Locale HEBREW = new Locale("he");
    private static final String[] WEEK = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};
    private static final int ROWS = 5;
    private static final long DAY_MS = 86400000;
    /** On the page of the pen. */
    private static final int SIDE = 44;
    private static final int TOP = 32;
    private static final int BOTTOM = 504;
    private static final int PANEL = 264;
    private static final int GRID_LEFT = SIDE + PANEL + 16;
    private static final int GRID_RIGHT = 960 - SIDE;
    private static final int GRID_TOP = 106;
    private static final int GAP = 4;
    private static final int LIST_TOP = TOP + 58;
    private static final int LIST_BOTTOM = BOTTOM - 30;
    private static final int INK = 0xFF10141C;

    private final Pen pen;
    private final Widget widget;
    private final long now;
    private final int today;
    private final Map<Integer, List<Widget.Item>> days = new HashMap<>();
    private int lastWeek;
    /** Days are counted from 1 January 1970, and weeks by their Sunday. */
    private int chosen;
    private int firstWeek;
    private boolean reading;
    private int skipped;
    private boolean more;

    CalendarView(Context context, Widget widget, long now) {
        super(context);
        this.widget = widget;
        this.now = now;
        pen = new Pen(context);
        today = number(now);
        chosen = today;
        firstWeek = sunday(today);
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
        setBackground(new Backdrop());
        update();
    }

    /** Reads again what is known, which can grow while this shows. */
    void update() {
        days.clear();
        lastWeek = sunday(today) + 7 * (ROWS - 1);
        for (Widget.Item item : widget.coming(getContext(), now)) {
            int day = number(item.time);
            List<Widget.Item> of = days.get(day);
            if (of == null) {
                of = new ArrayList<>();
                days.put(day, of);
            }
            of.add(item);
            lastWeek = Math.max(lastWeek, sunday(day));
        }
        tell();
    }

    static int number(long time) {
        return (int) Math.floorDiv(time + Calendar.getInstance().getTimeZone().getOffset(time), DAY_MS);
    }

    private static int sunday(int day) {
        return day - (day + 4) % 7;
    }

    /** Its noon. */
    private static Date date(int day) {
        Calendar date = Calendar.getInstance();
        date.clear();
        date.set(1970, Calendar.JANUARY, 1, 12, 0);
        date.add(Calendar.DAY_OF_YEAR, day);
        return date.getTime();
    }

    private static String format(String how, int day) {
        return new SimpleDateFormat(how, HEBREW).format(date(day));
    }

    private List<Widget.Item> of(int day) {
        List<Widget.Item> of = days.get(day);
        return of == null ? Collections.<Widget.Item>emptyList() : of;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (reading) {
            return read(keyCode) || super.onKeyDown(keyCode, event);
        }
        int by = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? 1 : keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? -1
                : keyCode == KeyEvent.KEYCODE_DPAD_DOWN ? 7 : keyCode == KeyEvent.KEYCODE_DPAD_UP ? -7 : 0;
        if (by == 0) {
            if (keyCode != KeyEvent.KEYCODE_DPAD_CENTER && keyCode != KeyEvent.KEYCODE_ENTER) {
                return super.onKeyDown(keyCode, event);
            }
            reading = more;
            invalidate();
            return true;
        }
        int to = chosen + by;
        if (to >= sunday(today) && to < lastWeek + 7) {
            chosen = to;
            skipped = 0;
            int week = sunday(to);
            firstWeek = Math.max(week - 7 * (ROWS - 1), Math.min(week, firstWeek));
            tell();
        }
        return true;
    }

    private boolean read(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_DOWN:
                skipped += more ? 1 : 0;
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                skipped = Math.max(0, skipped - 1);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                reading = false;
                skipped = 0;
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                break;
            default:
                return false;
        }
        invalidate();
        return true;
    }

    private void tell() {
        StringBuilder all = new StringBuilder(format("EEEE, d בMMMM", chosen));
        for (Widget.Item item : of(chosen)) {
            all.append(". ").append(item.name).append(". ").append(item.inDay());
        }
        setContentDescription(all);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.scale(getWidth() / (float) Pen.WIDTH, getHeight() / (float) Pen.HEIGHT);
        pen.write(canvas, widget.title, GRID_RIGHT, TOP + 24, 26, Pen.WHITE, Paint.Align.RIGHT);
        int last = firstWeek + 7 * ROWS - 1;
        String from = format("MMMM", firstWeek);
        String to = format("MMMM yyyy", last);
        pen.write(canvas, to.startsWith(from) ? to : from + " עד " + to, GRID_LEFT, TOP + 24, 18, Pen.DIM, Paint.Align.LEFT);
        float width = (GRID_RIGHT - GRID_LEFT - 6 * GAP) / 7f;
        float height = (BOTTOM - GRID_TOP - (ROWS - 1) * GAP) / (float) ROWS;
        for (int i = 0; i < 7; i++) {
            pen.write(canvas, WEEK[i], GRID_RIGHT - i * (width + GAP) - width / 2, GRID_TOP - 12, 14, Pen.DIM, Paint.Align.CENTER);
        }
        for (int i = 0; i < 7 * ROWS; i++) {
            float right = GRID_RIGHT - (i % 7) * (width + GAP);
            float top = GRID_TOP + (i / 7) * (height + GAP);
            day(canvas, firstWeek + i, right - width, top, right, top + height);
        }
        panel(canvas);
        pen.write(canvas, credit(), GRID_RIGHT, 524, 11, 0x90FFFFFF, Paint.Align.RIGHT);
        canvas.restore();
    }

    private String credit() {
        long at = widget.updatedAt(getContext());
        return widget.source == null ? widget.sends : (at == 0 ? "" : "עודכן " + When.dayAndHour(at, now) + ". ")
                + "המידע מ-" + widget.source + (widget.license.isEmpty() ? "" : ", " + widget.license) + ".";
    }

    private void day(Canvas canvas, int day, float left, float top, float right, float bottom) {
        boolean here = day == chosen;
        boolean past = day < today;
        List<Widget.Item> items = of(day);
        pen.pane(canvas, left, top, right, bottom, 12, here ? reading ? 0x50FFFFFF : 0xFFF4F6FA
                : past ? 0x08FFFFFF : items.isEmpty() ? 0x12FFFFFF : 0x24FFFFFF);
        boolean dark = here && !reading;
        int ink = dark ? INK : past ? 0x60FFFFFF : Pen.WHITE;
        if (day == today) {
            pen.fill.setColor(widget.color);
            canvas.drawCircle(right - 17, top + 16, 12, pen.fill);
            ink = Pen.WHITE;
        }
        pen.write(canvas, format("d", day), right - 17, top + 21, 15, ink, Paint.Align.CENTER);
        ink = dark ? INK : Pen.WHITE;
        float room = right - left - 14;
        if (widget == Widget.DAY) {
            pen.write(canvas, Day.format("d", date(day)), left + 8, top + 21, 13, dark ? 0xFF4A5160 : past ? 0x60FFFFFF : Pen.DIM,
                    Paint.Align.LEFT);
        }
        // Each league once, however many games it has.
        List<String> labels = new ArrayList<>();
        for (Widget.Item item : items) {
            if (!labels.contains(item.label)) {
                labels.add(item.label);
            }
        }
        if (widget == Widget.SPORT) {
            // In the order of the list, the ones from home first.
            Collections.sort(labels, League.BY_LABEL);
        }
        int fits = labels.size() <= 3 ? labels.size() : 2;
        for (int i = 0; i < fits; i++) {
            pen.write(canvas, labels.get(i), right - 7, top + 39 + 16 * i, 12, ink, Paint.Align.RIGHT, room);
        }
        if (fits < labels.size()) {
            pen.write(canvas, "ועוד " + (labels.size() - fits), right - 7, top + 71, 12, dark ? 0xFF4A5160 : Pen.DIM,
                    Paint.Align.RIGHT, room);
        }
    }

    private void panel(Canvas canvas) {
        pen.pane(canvas, SIDE, TOP, SIDE + PANEL, BOTTOM, 20, reading ? 0x3CFFFFFF : 0x1CFFFFFF);
        float right = SIDE + PANEL - 18;
        float room = PANEL - 36;
        pen.write(canvas, format("EEEE, d בMMMM", chosen), right, TOP + 34, 19, Pen.WHITE, Paint.Align.RIGHT, room);
        List<Widget.Item> items = new ArrayList<>();
        if (widget == Widget.DAY) {
            items.add(Day.about(Place.chosen(getContext()), date(chosen).getTime()));
        }
        items.addAll(of(chosen));
        if (items.isEmpty()) {
            pen.write(canvas, chosen < today ? "היום הזה כבר עבר" : widget.message(getContext(), true), right, LIST_TOP + 18, 15,
                    Pen.DIM, Paint.Align.RIGHT, room);
        }
        float y = LIST_TOP;
        int shown = skipped;
        for (; shown < items.size(); shown++) {
            Widget.Item item = items.get(shown);
            int cut = pen.fits(item.name, 17, room);
            float height = cut < item.name.length() ? 66 : 46;
            if (y + height > LIST_BOTTOM) {
                break;
            }
            pen.write(canvas, item.name.substring(0, cut), right, y + 16, 17, Pen.WHITE, Paint.Align.RIGHT, room + 4);
            if (cut < item.name.length()) {
                pen.write(canvas, item.name.substring(cut).trim(), right, y + 36, 17, Pen.WHITE, Paint.Align.RIGHT, room);
            }
            pen.write(canvas, item.inDay(), right, y + height - 11, 14, Pen.DIM, Paint.Align.RIGHT, room);
            y += height + 10;
        }
        more = shown < items.size();
        if (more) {
            String rest = "עוד " + (items.size() - shown);
            pen.write(canvas, reading ? rest + " למטה" : rest + ", OK לגלילה", right, BOTTOM - 13, 13, Pen.DIM, Paint.Align.RIGHT);
        }
    }
}
