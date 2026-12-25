package io.github.nirtv.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.KeyEvent;
import android.view.View;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The weather on one page: now, the next hours, which the arrows move through, and the days ahead. */
final class WeatherView extends View {
    /** Sizes in dp, on a page of 960 by 540. */
    private static final int SIDE = 44;
    private static final int TOP = 32;
    private static final int LEFT_WIDTH = 540;
    private static final int HOURS_HEIGHT = 142;
    private static final int GAP = 14;
    private static final int HOURS_SHOWN = 9;
    private static final int MOST_HOURS = 25;

    private final Pen pen;
    private final Paint fill;
    private final String place;
    private final long updated;
    private final long time;
    private final JSONObject now;
    private final JSONObject hourly;
    private final JSONObject daily;
    /** The clock of that place, as the answer writes it. */
    private final String clock;
    private final int firstHour;
    private final int hours;
    private int skipped;

    WeatherView(Context context, String place, JSONObject answer, long updated, long time) throws JSONException {
        super(context);
        this.place = place;
        this.updated = updated;
        this.time = time;
        pen = new Pen(context);
        fill = pen.fill;
        now = answer.getJSONObject("current");
        hourly = answer.getJSONObject("hourly");
        daily = answer.getJSONObject("daily");
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US);
        iso.setTimeZone(TimeZone.getTimeZone("UTC"));
        clock = iso.format(new Date(time + answer.optLong("utc_offset_seconds") * 1000));
        JSONArray times = hourly.getJSONArray("time");
        int first = 0;
        while (first < times.length() - 1 && times.getString(first).compareTo(clock) < 0) {
            first++;
        }
        firstHour = first;
        hours = Math.min(MOST_HOURS, times.length() - first);
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
        setBackground(new Backdrop());
        setContentDescription(place + ", " + degrees(now, "temperature_2m") + ", " + Sky.name(now.getInt("weather_code")));
    }

    /** For the home screen. */
    static Widget.Card card(JSONObject answer) {
        try {
            JSONObject now = answer.getJSONObject("current");
            JSONObject daily = answer.getJSONObject("daily");
            int code = now.getInt("weather_code");
            return new Widget.Card(degrees(now, "temperature_2m") + " " + Sky.name(code),
                    degrees(daily.getJSONArray("temperature_2m_min"), 0) + " עד " + degrees(daily.getJSONArray("temperature_2m_max"), 0),
                    code, now.getInt("is_day") == 0);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        int by = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? 1 : keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? -1 : 0;
        if (by == 0) {
            return super.onKeyDown(keyCode, event);
        }
        int to = Math.max(0, Math.min(hours - HOURS_SHOWN, skipped + by));
        if (to != skipped) {
            skipped = to;
            invalidate();
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.scale(getWidth() / 960f, getHeight() / 540f);
        try {
            sky(canvas);
            now(canvas);
            hours(canvas);
            days(canvas);
            pen.write(canvas, "עודכן " + When.dayAndHour(updated, time) + ". המידע מ-" + Widget.WEATHER.source + ", "
                    + Widget.WEATHER.license + ".", 960 - SIDE, 526, 11, 0x90FFFFFF, Paint.Align.RIGHT);
        } catch (JSONException | ParseException e) {
            throw new IllegalStateException(e);
        }
        canvas.restore();
    }

    /** The colour of the sky over the dark glass. */
    private void sky(Canvas canvas) throws JSONException {
        int code = now.getInt("weather_code");
        int top = now.getInt("is_day") == 0 ? 0xFF16234A : code <= 2 ? 0xFF2E7BD1 : code <= 48 ? 0xFF5A6B80 : 0xFF3A4E68;
        fill.setShader(new LinearGradient(0, 0, 0, 540, top & 0xFFFFFF | 0xB0000000, top & 0xFFFFFF | 0x10000000,
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, 960, 540, fill);
        fill.setShader(null);
    }

    private void now(Canvas canvas) throws JSONException, ParseException {
        int right = 960 - SIDE;
        int code = now.getInt("weather_code");
        pen.write(canvas, place, right, TOP + 26, 26, Pen.WHITE, Paint.Align.RIGHT);
        String degrees = degrees(now, "temperature_2m");
        float wide = pen.write(canvas, degrees, right, TOP + 116, 88, Pen.WHITE, Paint.Align.RIGHT);
        picture(canvas, code, now.getInt("is_day") == 0, right - wide - 18 - 84, TOP + 42, 84);
        pen.write(canvas, Sky.name(code), right, TOP + 148, 20, Pen.WHITE, Paint.Align.RIGHT);
        pen.write(canvas, "מקסימום " + degrees(daily.getJSONArray("temperature_2m_max"), today())
                + "  מינימום " + degrees(daily.getJSONArray("temperature_2m_min"), today()), right, TOP + 174, 16, Pen.DIM,
                Paint.Align.RIGHT);
        int left = SIDE + LEFT_WIDTH + GAP;
        String[][] tiles = {
            {"מרגיש כמו", degrees(now, "apparent_temperature")},
            {"לחות", Math.round(now.getDouble("relative_humidity_2m")) + "%"},
            {"רוח", Math.round(now.getDouble("wind_speed_10m")) + " קמ״ש"},
            {"סיכוי לגשם היום", rain(today())},
            {"זריחה", hour(daily.getJSONArray("sunrise").getString(today()))},
            {"שקיעה", hour(daily.getJSONArray("sunset").getString(today()))},
        };
        float width = (right - left - GAP) / 2f;
        float height = 78;
        for (int i = 0; i < tiles.length; i++) {
            float x = right - (i % 2) * (width + GAP);
            float y = 540 - TOP - 3 * height - 2 * GAP + (i / 2) * (height + GAP);
            pane(canvas, x - width, y, x, y + height);
            pen.write(canvas, tiles[i][0], x - 16, y + 27, 14, Pen.DIM, Paint.Align.RIGHT);
            pen.write(canvas, tiles[i][1], x - 16, y + 59, 25, Pen.WHITE, Paint.Align.RIGHT);
        }
    }

    private void hours(Canvas canvas) throws JSONException {
        pane(canvas, SIDE, TOP, SIDE + LEFT_WIDTH, TOP + HOURS_HEIGHT);
        float width = (LEFT_WIDTH - 16f) / HOURS_SHOWN;
        for (int i = 0; i < HOURS_SHOWN && skipped + i < hours; i++) {
            int at = firstHour + skipped + i;
            float x = SIDE + LEFT_WIDTH - 8 - width * (i + 0.5f);
            boolean current = skipped + i == 0;
            pen.write(canvas, current ? "עכשיו" : hourly.getJSONArray("time").getString(at).substring(11, 16), x, TOP + 30, 14,
                    current ? Pen.WHITE : Pen.DIM, Paint.Align.CENTER);
            JSONObject from = current ? now : null;
            int code = from != null ? from.getInt("weather_code") : hourly.getJSONArray("weather_code").getInt(at);
            boolean night = (from != null ? from.getInt("is_day") : hourly.getJSONArray("is_day").getInt(at)) == 0;
            picture(canvas, code, night, x - 18, TOP + 43, 36);
            int chance = chance(hourly.getJSONArray("precipitation_probability"), at);
            if (chance >= 20) {
                pen.write(canvas, chance + "%", x, TOP + 95, 12, 0xFF8CCBFF, Paint.Align.CENTER);
            }
            pen.write(canvas, from != null ? degrees(from, "temperature_2m") : degrees(hourly.getJSONArray("temperature_2m"), at),
                    x, TOP + 122, 19, Pen.WHITE, Paint.Align.CENTER);
        }
        // How far along, since there is more than fits.
        float room = LEFT_WIDTH - 60f;
        float part = room * HOURS_SHOWN / Math.max(hours, HOURS_SHOWN);
        float from = SIDE + LEFT_WIDTH - 30 - (hours <= HOURS_SHOWN ? 0 : (room - part) * skipped / (hours - HOURS_SHOWN));
        fill.setColor(0x24FFFFFF);
        canvas.drawRoundRect(SIDE + 30, TOP + HOURS_HEIGHT - 9, SIDE + 30 + room, TOP + HOURS_HEIGHT - 6, 2, 2, fill);
        fill.setColor(isFocused() ? 0xE0FFFFFF : 0x80FFFFFF);
        canvas.drawRoundRect(from - part, TOP + HOURS_HEIGHT - 9, from, TOP + HOURS_HEIGHT - 6, 2, 2, fill);
    }

    /** Each day's range on one scale, so that the warm and the cold ones show at a glance. */
    private void days(Canvas canvas) throws JSONException, ParseException {
        int top = TOP + HOURS_HEIGHT + GAP;
        int bottom = 540 - TOP;
        pane(canvas, SIDE, top, SIDE + LEFT_WIDTH, bottom);
        JSONArray low = daily.getJSONArray("temperature_2m_min");
        JSONArray high = daily.getJSONArray("temperature_2m_max");
        int first = today();
        int count = low.length() - first;
        double least = low.getDouble(first);
        double most = high.getDouble(first);
        for (int i = first; i < low.length(); i++) {
            least = Math.min(least, low.getDouble(i));
            most = Math.max(most, high.getDouble(i));
        }
        float height = (bottom - top - 12f) / count;
        int right = SIDE + LEFT_WIDTH - 20;
        float barFrom = SIDE + 72;
        float barTo = SIDE + 250;
        for (int i = 0; i < count; i++) {
            float middle = top + 6 + height * (i + 0.5f);
            float line = middle + 6;
            if (i > 0) {
                fill.setColor(0x18FFFFFF);
                canvas.drawRect(SIDE + 20, middle - height / 2, right, middle - height / 2 + 1, fill);
            }
            Date day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(daily.getJSONArray("time").getString(first + i));
            pen.write(canvas, i == 0 ? "היום" : new SimpleDateFormat("EEEE", new Locale("he")).format(day), right, line, 16,
                    Pen.WHITE, Paint.Align.RIGHT);
            float size = Math.min(28, height - 3);
            picture(canvas, daily.getJSONArray("weather_code").getInt(first + i), false, right - 146, middle - size / 2, size);
            int chance = chance(daily.getJSONArray("precipitation_probability_max"), first + i);
            if (chance >= 20) {
                pen.write(canvas, chance + "%", right - 158, line, 13, 0xFF8CCBFF, Paint.Align.RIGHT);
            }
            pen.write(canvas, degrees(low, first + i), barTo + 38, line, 16, Pen.DIM, Paint.Align.RIGHT);
            pen.write(canvas, degrees(high, first + i), barFrom - 12, line, 16, Pen.WHITE, Paint.Align.RIGHT);
            fill.setColor(0x30000000);
            canvas.drawRoundRect(barFrom, middle - 2.5f, barTo, middle + 2.5f, 2.5f, 2.5f, fill);
            // From right to left, like the words: the cold at the right.
            double scale = (barTo - barFrom) / Math.max(1, most - least);
            float cold = (float) (barTo - (low.getDouble(first + i) - least) * scale);
            float warm = (float) (barTo - (high.getDouble(first + i) - least) * scale);
            fill.setColor(Pen.WHITE);
            fill.setShader(new LinearGradient((float) (barTo - (0 - least) * scale), 0, (float) (barTo - (35 - least) * scale), 0,
                    new int[] {0xFF5AA9FF, 0xFF58D6C5, 0xFFF7D046, 0xFFFF8A3C}, null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(Math.min(warm, cold - 5), middle - 2.5f, cold, middle + 2.5f, 2.5f, 2.5f, fill);
            fill.setShader(null);
        }
    }

    /** The answer may be from yesterday. */
    private int today() throws JSONException {
        JSONArray days = daily.getJSONArray("time");
        int day = 0;
        while (day < days.length() - 1 && days.getString(day).compareTo(clock.substring(0, 10)) < 0) {
            day++;
        }
        return day;
    }

    private String rain(int day) throws JSONException {
        return chance(daily.getJSONArray("precipitation_probability_max"), day) + "%";
    }

    private static int chance(JSONArray from, int at) {
        return (int) Math.round(from.optDouble(at, 0));
    }

    private static String hour(String time) {
        return time.substring(11, 16);
    }

    private static String degrees(JSONObject from, String key) throws JSONException {
        return Math.round(from.getDouble(key)) + "°";
    }

    private static String degrees(JSONArray from, int at) throws JSONException {
        return Math.round(from.getDouble(at)) + "°";
    }

    private void pane(Canvas canvas, float left, float top, float right, float bottom) {
        pen.pane(canvas, left, top, right, bottom, 20, 0x1CFFFFFF);
    }

    private static void picture(Canvas canvas, int code, boolean night, float left, float top, float size) {
        Sky sky = new Sky(code, night, false);
        canvas.save();
        canvas.translate(left, top);
        canvas.scale(size / 100, size / 100);
        sky.setBounds(0, 0, 100, 100);
        sky.draw(canvas);
        canvas.restore();
    }
}
