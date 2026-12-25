package io.github.nirtv.home;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What the home screen can tell besides the apps. All are off until the person turns them on, and only then
 * may one of them ask a service on the internet. The last answer is kept, and deleted when it is turned off.
 */
enum Widget {
    WEATHER("weather", "מזג אוויר", R.drawable.sun, 0xFFF08A35, 30, "Open-Meteo.com", "רישיון CC BY 4.0",
            "הטמפרטורה עכשיו, השעות הקרובות ותחזית לעשרה ימים.",
            "פונה ל-Open-Meteo ושולח מיקום מעוגל של העיר שבחרת."),
    RELEASES("releases", "סדרות וסרטים", R.drawable.series, 0xFFB45CF0, 12 * 60, "TVmaze.com ומ-Wikidata.org", "רישיונות CC BY-SA 4.0 ו-CC0",
            "מה יוצא היום, ולוח שנה של סדרות, עונות חדשות וסרטי קולנוע בחמשת השבועות הקרובים.",
            "פונה ל-TVmaze ול-Wikidata, ושולח תאריכים ואת המדינה של העיר שבחרת."),
    SPORT("sport", "ספורט", R.drawable.sport, 0xFF2FA866, 12 * 60, "TheSportsDB.com", "",
            "המשחקים של היום או המשחק הבא, ולוח שנה של הליגות שתבחר.",
            "פונה ל-TheSportsDB ושולח את הליגות שבחרת."),
    DAY("day", "לוח שנה", R.drawable.calendar, 0xFF4C82F7, 0, null, "",
            "התאריך העברי, זריחה ושקיעה, ולוח שנה עם החגים.",
            "מחושב בסטרימר, בלי אינטרנט.");

    static final String DAY_WORD = "{day}";
    static final String TIME_WORD = "{time}";

    /** One line of what a widget knows. */
    static final class Item {
        /** How long a game still counts as going on. */
        private static final long GAME_MS = 3 * 3600000L;

        /** When it begins, or the noon of its day. */
        final long time;
        final String name;
        /** DAY_WORD and TIME_WORD stand here for when it is, since tomorrow is another day by tomorrow. */
        final String detail;
        /** What the calendar's small square has room for. */
        final String label;

        Item(long time, String name, String detail, String label) {
            this.time = time;
            this.name = name;
            this.detail = detail;
            this.label = label;
        }

        boolean isOver(long now) {
            return detail.startsWith(TIME_WORD) ? time + GAME_MS < now : When.days(time, now) < 0;
        }

        /** Without the day, where that is known. */
        String inDay() {
            return detail.replace(DAY_WORD + ", ", "").replace(DAY_WORD, "").replace(TIME_WORD, When.hour(time));
        }

        String detail(long now) {
            return detail.replace(DAY_WORD, When.day(time, now)).replace(TIME_WORD, When.dayAndHour(time, now));
        }
    }

    /** What the home screen shows of a widget. */
    static final class Card {
        final String name;
        final String detail;
        /** Of the weather, -1 for the widget's own picture. */
        final int sky;
        final boolean night;

        Card(String name, String detail, int sky, boolean night) {
            this.name = name;
            this.detail = detail;
            this.sky = sky;
            this.night = night;
        }
    }

    /** A temperature this old is no longer "now". */
    private static final long NOW_MS = 3 * 3600000L;
    /** The answers as last read, by their names in the preferences. */
    private static final Map<String, List<Item>> READ = new HashMap<>();
    private static final Comparator<Item> SOONEST = new Comparator<Item>() {
        @Override
        public int compare(Item a, Item b) {
            return Long.compare(a.time, b.time);
        }
    };

    final String id;
    final String title;
    final int picture;
    final int color;
    /** How long an answer is good for. 0 for what the box works out by itself. */
    final long keepMs;
    /** The service it asks, null for none. */
    final String source;
    final String license;
    final String about;
    final String sends;

    Widget(String id, String title, int picture, int color, int keepMinutes, String source, String license,
            String about, String sends) {
        this.id = id;
        this.title = title;
        this.picture = picture;
        this.color = color;
        this.keepMs = keepMinutes * 60000L;
        this.source = source;
        this.license = license;
        this.about = about;
        this.sends = sends;
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("widgets", Context.MODE_PRIVATE);
    }

    /** Those that this build has. */
    static List<Widget> offered() {
        List<Widget> offered = new ArrayList<>(Arrays.asList(values()));
        if (!Edition.SPORT) {
            offered.remove(SPORT);
        }
        return offered;
    }

    static List<Widget> on(Context context) {
        List<Widget> on = new ArrayList<>();
        if (Light.isOn(context)) {
            return on;
        }
        for (Widget widget : offered()) {
            if (widget.isOn(context)) {
                on.add(widget);
            }
        }
        return on;
    }

    boolean isOn(Context context) {
        return prefs(context).getBoolean("on " + id, false);
    }

    void turn(Context context, boolean on) {
        prefs(context).edit().putBoolean("on " + id, on).apply();
        if (!on) {
            forget(context);
        }
    }

    /** Deletes the last answer, which no longer fits. */
    void forget(Context context) {
        SharedPreferences.Editor edit = prefs(context).edit().remove("tried " + id);
        if (this == SPORT) {
            for (League league : League.ALL) {
                forget(edit, league.id);
            }
        }
        forget(edit, id);
        edit.apply();
    }

    static synchronized void forget(SharedPreferences.Editor edit, String key) {
        READ.remove(key);
        // The first two are of 3.22.
        edit.remove("items " + key).remove("at " + key).remove("data " + key).remove("when " + key);
    }

    boolean isReady(Context context) {
        return this == SPORT ? !League.chosen(context).isEmpty() : Place.chosen(context) != null;
    }

    /** When the last answer came, 0 for never. For the sport when its oldest one did. */
    long updatedAt(Context context) {
        if (this != SPORT) {
            return prefs(context).getLong("when " + id, 0);
        }
        long oldest = Long.MAX_VALUE;
        for (League league : League.chosen(context)) {
            oldest = Math.min(oldest, prefs(context).getLong("when " + league.id, 0));
        }
        return oldest == Long.MAX_VALUE ? 0 : oldest;
    }

    /** @param when 0 for an answer of which more is to come */
    static synchronized void keep(Context context, String key, String data, long when) {
        SharedPreferences.Editor edit = prefs(context).edit();
        forget(edit, key);
        edit.putString("data " + key, data).putLong("when " + key, when).apply();
    }

    static String write(List<Item> items) {
        JSONArray all = new JSONArray();
        for (Item item : items) {
            all.put(new JSONArray().put(item.time).put(item.name).put(item.detail).put(item.label));
        }
        return all.toString();
    }

    private static synchronized List<Item> read(Context context, String key) {
        List<Item> items = READ.get(key);
        if (items == null) {
            items = new ArrayList<>();
            try {
                JSONArray all = new JSONArray(prefs(context).getString("data " + key, "[]"));
                for (int i = 0; i < all.length(); i++) {
                    JSONArray item = all.getJSONArray(i);
                    items.add(new Item(item.getLong(0), item.getString(1), item.getString(2), item.getString(3)));
                }
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
            READ.put(key, items);
        }
        return items;
    }

    /** What its calendar holds from today on, the soonest first. */
    List<Item> coming(Context context, long now) {
        List<Item> all = new ArrayList<>();
        if (this == DAY) {
            return isReady(context) ? Day.holidays(Place.chosen(context), now) : all;
        }
        if (this == SPORT) {
            for (League league : League.chosen(context)) {
                all.addAll(read(context, league.id));
            }
            Collections.sort(all, SOONEST);
        } else if (this == RELEASES) {
            all.addAll(read(context, id));
        }
        long midnight = When.midnight(now);
        int past = 0;
        while (past < all.size() && all.get(past).time < midnight) {
            past++;
        }
        return all.subList(past, all.size());
    }

    /** What happens today, or else what comes next, or else why there is nothing to tell. */
    Card card(Context context, long now) {
        if (!isReady(context)) {
            return new Card(title, message(context, false), -1, false);
        }
        if (this == DAY) {
            Item day = Day.today(Place.chosen(context), now);
            return new Card(day.name, day.detail, -1, false);
        }
        if (this == WEATHER) {
            JSONObject answer = weather(context);
            if (answer == null || Math.abs(now - updatedAt(context)) > NOW_MS) {
                return new Card(title, message(context, false), -1, false);
            }
            return WeatherView.card(answer);
        }
        Item first = null;
        int more = 0;
        for (Item item : coming(context, now)) {
            if (item.isOver(now)) {
                continue;
            }
            if (first == null) {
                first = item;
            } else if (When.midnight(item.time) == When.midnight(first.time)) {
                more++;
            } else {
                break;
            }
        }
        if (first == null) {
            return new Card(title, message(context, false), -1, false);
        }
        String detail = first.detail(now);
        // Without its last part, which the calendar tells: the league, the number of the season.
        int end = detail.lastIndexOf(", ");
        return new Card(first.name, (end < 0 ? detail : detail.substring(0, end)) + (more == 0 || this != SPORT ? "" : ", ועוד " + more), -1, false);
    }

    /** Null when there is none. */
    static JSONObject weather(Context context) {
        String data = prefs(context).getString("data " + WEATHER.id, null);
        try {
            return data == null ? null : new JSONObject(data);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Why there is nothing to show. */
    String message(Context context, boolean ofDay) {
        if (!isReady(context)) {
            return this == SPORT ? "צריך לבחור ליגות" : "צריך לבחור עיר";
        }
        if (source == null || this != WEATHER && updatedAt(context) != 0) {
            return ofDay ? "אין אירועים ביום הזה" : "אין אירועים קרובים";
        }
        return News.running ? "טוען…" : "אין תשובה כרגע";
    }

    static String text(JSONObject from, String key) {
        return from.isNull(key) ? "" : from.optString(key).trim();
    }
}
