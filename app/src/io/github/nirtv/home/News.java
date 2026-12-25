package io.github.nirtv.home;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.JsonReader;
import android.util.JsonToken;
import android.util.Log;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Asks the services of the widgets that are on. Runs only when the home screen shows and an answer is old.
 * The requests carry no name, no account and no identifier.
 */
final class News {
    /** For the tests. */
    static String weather = "https://api.open-meteo.com";
    static String series = "https://api.tvmaze.com";
    static String films = "https://query.wikidata.org";
    static String sport = "https://www.thesportsdb.com";

    private static final long AGAIN_MS = 3 * 60000;
    private static final int TIMEOUT_MS = 10000;
    private static final int WEATHER_DAYS = 10;
    private static final int WEATHER_HOURS = 30;
    /** As many as the calendar shows at first. */
    private static final int DAYS = 35;
    /** On TVmaze's scale to 100, what most people have heard of. */
    private static final int FAMOUS = 98;
    private static final int KNOWN = 60;
    private static final int PER_DAY = 6;
    private static final long DAY_MS = 86400000;
    /** Rounds of a league to ask for, with the one now. */
    private static final int ROUNDS = 4;
    /** Of the leagues that play every day and have no rounds. */
    private static final int GAME_DAYS = 7;
    /** TheSportsDB answers 30 requests in a minute, and TVmaze 20 in ten seconds. */
    static long sportGapMs = 2100;
    static long seriesGapMs = 550;
    private static final Map<String, String> HEBREW = new HashMap<>();
    static boolean running;
    private static long lastAsked;

    static {
        String[] words = {"maccabi", "מכבי", "hapoel", "הפועל", "beitar", "בית״ר", "bnei", "בני", "ironi", "עירוני",
            "fc", "", "bc", "", "tel aviv", "תל אביב", "haifa", "חיפה", "jerusalem", "ירושלים", "beer sheva", "באר שבע",
            "netanya", "נתניה", "sakhnin", "סכנין", "kiryat shmona", "קריית שמונה", "tiberias", "טבריה",
            "petah tikva", "פתח תקווה", "petach tikva", "פתח תקווה", "kfar saba", "כפר סבא", "ashdod", "אשדוד",
            "reineh", "ריינה", "raanana", "רעננה", "holon", "חולון", "eilat", "אילת", "galil", "גליל", "gilboa", "גלבוע",
            "elyon", "עליון", "herzliya", "הרצליה", "rishon lezion", "ראשון לציון", "ramat gan", "רמת גן",
            "ness ziona", "נס ציונה", "hadera", "חדרה", "afula", "עפולה", "beer yaakov", "באר יעקב",
            "hapoel haemek", "הפועל העמק", "kiryat ata", "קריית אתא"};
        for (int i = 0; i < words.length; i += 2) {
            HEBREW.put(words[i], words[i + 1]);
        }
    }

    interface Each {
        void one(JSONObject item) throws JSONException;
    }

    private News() {}

    /** @param changed runs here, on the main thread, after each answer */
    static void refresh(Context any, final Runnable changed) {
        final Context context = any.getApplicationContext();
        final List<Widget> old = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Widget widget : Widget.on(context)) {
            long tried = Widget.prefs(context).getLong("tried " + widget.id, 0);
            // A clock that was set back counts as old too.
            if (widget.source != null && widget.isReady(context) && isOld(context, widget, now)
                    && Math.abs(now - tried) > AGAIN_MS) {
                old.add(widget);
            }
        }
        if (running || old.isEmpty()) {
            return;
        }
        running = true;
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread("widgets") {
            @Override
            public void run() {
                for (Widget widget : old) {
                    Widget.prefs(context).edit().putLong("tried " + widget.id, System.currentTimeMillis()).apply();
                    if (widget == Widget.SPORT) {
                        sport(context, main, changed);
                    } else {
                        update(context, widget);
                    }
                    main.post(changed);
                }
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        running = false;
                        changed.run();
                    }
                });
            }
        }.start();
    }

    private static boolean isOld(Context context, Widget widget, long now) {
        if (widget != Widget.SPORT) {
            return Math.abs(now - widget.updatedAt(context)) > widget.keepMs;
        }
        for (League league : League.chosen(context)) {
            if (isOld(context, league, now)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOld(Context context, League league, long now) {
        return Math.abs(now - Widget.prefs(context).getLong("when " + league.id, 0)) > Widget.SPORT.keepMs;
    }

    private static void update(Context context, Widget widget) {
        long now = System.currentTimeMillis();
        Place place = Place.chosen(context);
        String data;
        try {
            data = widget == Widget.WEATHER ? weather(place) : Widget.write(releases(place, now));
        } catch (IOException | JSONException | ParseException | RuntimeException e) {
            Log.w("NirTV", widget.id + ": " + e);
            return;
        }
        // Turned off or changed meanwhile, this is an answer to another question.
        if (widget.isOn(context) && Place.chosen(context) == place) {
            Widget.keep(context, widget.id, data, now);
        }
    }

    private static String weather(Place place) throws IOException, JSONException {
        final JSONObject[] answer = new JSONObject[1];
        read(weather + "/v1/forecast?latitude=" + place.latitude + "&longitude=" + place.longitude
                + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code,is_day"
                + "&hourly=temperature_2m,weather_code,is_day,precipitation_probability"
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset"
                + "&timezone=auto&forecast_days=" + WEATHER_DAYS + "&forecast_hours=" + WEATHER_HOURS, 0, new Each() {
            @Override
            public void one(JSONObject item) {
                answer[0] = item;
            }
        });
        // Fails here, and not on the screen, when it is not what was asked for.
        WeatherView.card(answer[0]);
        return answer[0].toString();
    }

    private static List<Widget.Item> releases(Place place, long now) throws IOException, JSONException, ParseException {
        List<Widget.Item> items = new ArrayList<>();
        final String home = place.country;
        final List<String> seen = new ArrayList<>();
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        for (int i = 0; i < DAYS; i++) {
            String date = iso.format(new Date(When.midnight(now) + i * DAY_MS + DAY_MS / 2));
            final List<JSONObject> found = new ArrayList<>();
            Each keep = new Each() {
                @Override
                public void one(JSONObject episode) throws JSONException {
                    JSONObject show = show(episode);
                    // An hour of episodes that come out together is one piece of news.
                    if (show != null && isNews(episode, show, home) && !seen.contains(key(episode, show))) {
                        seen.add(key(episode, show));
                        found.add(episode);
                    }
                }
            };
            // The big streaming services, which belong to no country, and then the channels of this one.
            read(series + "/schedule/web?date=" + date + "&country=", seriesGapMs, keep);
            read(series + "/schedule?country=" + place.country + "&date=" + date, seriesGapMs, keep);
            Collections.sort(found, new Comparator<JSONObject>() {
                @Override
                public int compare(JSONObject a, JSONObject b) {
                    return rank(b) - rank(a);
                }
            });
            for (JSONObject episode : found.subList(0, Math.min(PER_DAY, found.size()))) {
                JSONObject show = show(episode);
                int season = episode.optInt("season");
                int number = episode.optInt("number");
                JSONObject channel = show.optJSONObject("webChannel");
                channel = channel == null ? show.optJSONObject("network") : channel;
                String name = latin(Widget.text(show, "name"));
                items.add(new Widget.Item(noonOf(date), name, Widget.DAY_WORD
                        + (channel == null ? "" : ", " + latin(Widget.text(channel, "name")))
                        + (number != 1 ? ", פרק " + number : season == 1 ? ", סדרה חדשה" : ", עונה " + season), name));
            }
        }
        try {
            films(now, items);
        } catch (IOException e) {
            // The series are worth telling without them.
            Log.w("NirTV", "films: " + e);
        }
        Collections.sort(items, new Comparator<Widget.Item>() {
            @Override
            public int compare(Widget.Item a, Widget.Item b) {
                return Long.compare(a.time, b.time);
            }
        });
        return items;
    }

    private static String key(JSONObject episode, JSONObject show) {
        return Widget.text(show, "name") + " " + Widget.text(episode, "airdate");
    }

    /** Keeps a sign at the end of a name in Latin letters on its right side, also inside a Hebrew line. */
    static String latin(String name) {
        return name.isEmpty() || Pen.isHebrew(name) ? name : "\u200e" + name + "\u200e";
    }

    /** What begins goes before what goes on. */
    private static int rank(JSONObject episode) {
        return show(episode).optInt("weight") + (episode.optInt("number") == 1 ? 1000 : 0);
    }

    /** Films that have a page in at least eight languages of Wikipedia, on the first day they come out anywhere. */
    private static void films(final long now, final List<Widget.Item> items) throws IOException, JSONException {
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        String type = "\"^^xsd:dateTime";
        // In this order, which Wikidata is told to keep, it takes under a second and not a minute.
        String query = "SELECT ?film ?d ?he ?en WHERE { hint:Query hint:optimizer \"None\" . "
                + "?node wikibase:timeValue ?d . hint:Prior hint:rangeSafe true . FILTER(?d >= \""
                + iso.format(new Date(now)) + "T00:00:00Z" + type + " && ?d < \""
                + iso.format(new Date(now + DAYS * DAY_MS)) + "T00:00:00Z" + type + ") "
                + "?node wikibase:timePrecision 11 . ?s psv:P577 ?node . ?film p:P577 ?s . ?film wdt:P31 wd:Q11424 . "
                + "?film wikibase:sitelinks ?links . FILTER(?links >= 8) "
                + "OPTIONAL { ?film rdfs:label ?he FILTER(LANG(?he) = \"he\") } "
                + "OPTIONAL { ?film rdfs:label ?en FILTER(LANG(?en) = \"en\") } } ORDER BY ?d DESC(?links) LIMIT 100";
        final List<String> seen = new ArrayList<>();
        read(films + "/sparql?format=json&query=" + URLEncoder.encode(query, "UTF-8"), 0, new Each() {
            @Override
            public void one(JSONObject answer) throws JSONException {
                JSONArray rows = answer.getJSONObject("results").getJSONArray("bindings");
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.getJSONObject(i);
                    JSONObject name = row.has("he") ? row.getJSONObject("he") : row.optJSONObject("en");
                    String id = row.getJSONObject("film").getString("value");
                    if (name == null || seen.contains(id)) {
                        continue;
                    }
                    seen.add(id);
                    try {
                        // Wikipedia's "(film, 2026)" after the name.
                        String title = latin(name.getString("value").replaceAll("\\s*\\([^)]*(סרט|film)[^)]*\\)$", ""));
                        items.add(new Widget.Item(noonOf(row.getJSONObject("d").getString("value").substring(0, 10)), title,
                                Widget.DAY_WORD + ", סרט בקולנוע", title));
                    } catch (ParseException e) {
                        throw new JSONException(e.toString());
                    }
                }
            }
        });
    }

    private static JSONObject show(JSONObject episode) {
        JSONObject inside = episode.optJSONObject("_embedded");
        return inside == null ? episode.optJSONObject("show") : inside.optJSONObject("show");
    }

    /** The first of a season, or an episode of something famous. Of this country even what few have heard of. */
    private static boolean isNews(JSONObject episode, JSONObject show, String home) {
        JSONObject network = show.optJSONObject("network");
        JSONObject country = network == null ? null : network.optJSONObject("country");
        boolean ours = country != null && Widget.text(country, "code").equals(home);
        String type = Widget.text(show, "type");
        boolean series = type.equals("Scripted") || type.equals("Animation") || type.equals("Documentary")
                || type.equals("Reality");
        return series && episode.optInt("number") > 0
                && (episode.optInt("number") == 1 && (ours || show.optInt("weight") >= KNOWN) || show.optInt("weight") >= FAMOUS);
    }

    /**
     * League by league, each kept as soon as it is known, so that one that fails or is slow hides no other. First the
     * next game of the new ones, which is all that the home screen needs, and then the coming rounds of all.
     */
    private static void sport(Context context, Handler main, Runnable changed) {
        Map<String, List<JSONObject>> next = new HashMap<>();
        for (boolean rounds : new boolean[] {false, true}) {
            for (League league : League.ALL) {
                long now = System.currentTimeMillis();
                if (!isWanted(context, league) || !isOld(context, league, now)
                        || !rounds && Widget.prefs(context).contains("data " + league.id)) {
                    continue;
                }
                try {
                    List<JSONObject> events = next.get(league.id);
                    if (events == null) {
                        events = ask("eventsnextleague.php?id=" + league.id);
                        next.put(league.id, events);
                    }
                    if (rounds) {
                        events = games(league, events, now);
                    }
                    List<Widget.Item> items = items(events, league, now);
                    if (isWanted(context, league)) {
                        Widget.keep(context, league.id, Widget.write(items), rounds ? now : 0);
                        main.post(changed);
                    }
                } catch (IOException | JSONException | RuntimeException e) {
                    Log.w("NirTV", league.id + ": " + e);
                }
            }
        }
    }

    private static boolean isWanted(Context context, League league) {
        return Widget.SPORT.isOn(context) && League.chosen(context).contains(league);
    }

    private static List<JSONObject> ask(String what) throws IOException, JSONException {
        final List<JSONObject> events = new ArrayList<>();
        read(sport + "/api/v1/json/123/" + what, sportGapMs, new Each() {
            @Override
            public void one(JSONObject answer) throws JSONException {
                JSONArray all = answer.optJSONArray("events");
                for (int i = 0; all != null && i < all.length(); i++) {
                    events.add(all.getJSONObject(i));
                }
            }
        });
        return events;
    }

    /** The round of the next game and those after it, or for a league without rounds the coming days. */
    private static List<JSONObject> games(League league, List<JSONObject> next, long now) throws IOException, JSONException {
        List<JSONObject> games = new ArrayList<>(next);
        if (next.isEmpty()) {
            return games;
        }
        JSONObject first = next.get(0);
        int round = first.optInt("intRound");
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        String end = iso.format(new Date(now + DAYS * DAY_MS));
        if (Widget.text(first, "dateEvent").compareTo(end) > 0) {
            return games;
        }
        if (round == 0) {
            for (int i = 0; i < GAME_DAYS; i++) {
                games.addAll(ask("eventsday.php?d=" + iso.format(new Date(now + i * DAY_MS)) + "&l=" + league.id));
            }
            return games;
        }
        for (int i = 0; i < ROUNDS; i++) {
            List<JSONObject> found = ask("eventsround.php?id=" + league.id + "&r=" + (round + i) + "&s="
                    + URLEncoder.encode(Widget.text(first, "strSeason"), "UTF-8"));
            games.addAll(found);
            if (found.isEmpty() || Widget.text(found.get(0), "dateEvent").compareTo(end) > 0) {
                break;
            }
        }
        return games;
    }

    private static List<Widget.Item> items(List<JSONObject> events, League league, long now) {
        List<Widget.Item> items = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        long midnight = When.midnight(now);
        for (JSONObject event : events) {
            Widget.Item game = game(event, league);
            String id = Widget.text(event, "idEvent");
            if (game != null && game.time >= midnight && !seen.contains(id)) {
                seen.add(id);
                items.add(game);
            }
        }
        return items;
    }

    /** Null for one that does not take place. */
    private static Widget.Item game(JSONObject event, League league) {
        String status = Widget.text(event, "strStatus").toUpperCase(Locale.US);
        if (Widget.text(event, "strPostponed").equals("yes") || status.matches("PST|CANC|ABD|AWD|WO|POSTPONED|CANCELLED")) {
            return null;
        }
        String home = Widget.text(event, "strHomeTeam");
        String away = Widget.text(event, "strAwayTeam");
        String name = home.isEmpty() || away.isEmpty() ? latin(Widget.text(event, "strEvent")) : team(home) + " - " + team(away);
        String clock = Widget.text(event, "strTime");
        try {
            if (clock.length() < 5 || clock.startsWith("00:00")) {
                return new Widget.Item(noonOf(Widget.text(event, "dateEvent")), name, Widget.DAY_WORD + ", " + league.name,
                        league.label);
            }
            SimpleDateFormat utc = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
            utc.setTimeZone(TimeZone.getTimeZone("UTC"));
            long start = utc.parse(Widget.text(event, "dateEvent") + " " + clock.substring(0, 5)).getTime();
            return new Widget.Item(start, name, Widget.TIME_WORD + ", " + league.name, league.label);
        } catch (ParseException e) {
            return null;
        }
    }

    /** In Hebrew when all of the name is known, and otherwise as it came. */
    static String team(String name) {
        String[] words = name.toLowerCase(Locale.US).replaceAll("[.'’`-]", " ").replace("be er", "beer")
                .replace("ra anana", "raanana").trim().split("\\s+");
        StringBuilder hebrew = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String two = i + 1 < words.length ? HEBREW.get(words[i] + " " + words[i + 1]) : null;
            String word = two == null ? HEBREW.get(words[i]) : two;
            if (word == null) {
                return latin(name);
            }
            i += two == null ? 0 : 1;
            hebrew.append(word.isEmpty() ? "" : " ").append(word);
        }
        return hebrew.toString().trim();
    }

    /** Of a day like 2026-12-25. */
    private static long noonOf(String date) throws ParseException {
        return new SimpleDateFormat("yyyy-MM-dd HH", Locale.US).parse(date + " 12").getTime();
    }

    /**
     * Tries twice. Hands over one object at a time, since a list can be several megabytes long.
     *
     * @param gapMs to leave after the request before
     */
    private static void read(String address, long gapMs, Each each) throws IOException, JSONException {
        try {
            pause(lastAsked + gapMs - System.currentTimeMillis(), gapMs);
            readOnce(address, each);
        } catch (IOException e) {
            Log.w("NirTV", "again: " + e);
            pause(gapMs * 5, gapMs * 5);
            readOnce(address, each);
        }
    }

    private static void pause(long ms, long most) throws IOException {
        try {
            Thread.sleep(Math.max(0, Math.min(ms, most)));
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
        lastAsked = System.currentTimeMillis();
    }

    private static void readOnce(String address, Each each) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        // Without this Android would tell the exact model.
        connection.setRequestProperty("User-Agent", "TvHomeScreen");
        try (JsonReader json = new JsonReader(new InputStreamReader(connection.getInputStream(), "UTF-8"))) {
            if (json.peek() == JsonToken.BEGIN_ARRAY) {
                json.beginArray();
                while (json.hasNext()) {
                    each.one((JSONObject) value(json));
                }
            } else {
                each.one((JSONObject) value(json));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static Object value(JsonReader json) throws IOException, JSONException {
        switch (json.peek()) {
            case BEGIN_OBJECT:
                JSONObject object = new JSONObject();
                json.beginObject();
                while (json.hasNext()) {
                    String name = json.nextName();
                    object.put(name, value(json));
                }
                json.endObject();
                return object;
            case BEGIN_ARRAY:
                JSONArray array = new JSONArray();
                json.beginArray();
                while (json.hasNext()) {
                    array.put(value(json));
                }
                json.endArray();
                return array;
            case NUMBER:
                return json.nextDouble();
            case BOOLEAN:
                return json.nextBoolean();
            case NULL:
                json.nextNull();
                return JSONObject.NULL;
            default:
                return json.nextString();
        }
    }
}
