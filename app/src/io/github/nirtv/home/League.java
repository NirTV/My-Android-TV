package io.github.nirtv.home;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The leagues whose games the home screen can tell, by their number at TheSportsDB. */
final class League {
    static final League[] ALL = {
        new League("4644", "ליגת העל בכדורגל", "ליגת העל", "ישראל"), new League("4474", "ליגת העל בכדורסל", "ליגת הסל", "ישראל"),
        new League("4480", "ליגת האלופות", "אלופות", "אירופה"), new League("4481", "הליגה האירופית", "אירופית", "אירופה"),
        new League("4546", "היורוליג בכדורסל", "יורוליג", "אירופה"),
        new League("4328", "הפרמייר ליג", "פרמייר", "אנגליה"), new League("4335", "לה ליגה", "לה ליגה", "ספרד"),
        new League("4332", "סרייה א'", "סרייה א'", "איטליה"), new League("4331", "בונדסליגה", "בונדסליגה", "גרמניה"),
        new League("4334", "ליג 1", "ליג 1", "צרפת"),
        new League("4387", "NBA", "NBA", "ארצות הברית"), new League("4391", "NFL", "NFL", "ארצות הברית"),
        new League("4424", "MLB", "MLB", "ארצות הברית"), new League("4380", "NHL", "NHL", "ארצות הברית"),
        new League("4370", "פורמולה 1", "פורמולה 1", "עולם"), new League("4443", "UFC", "UFC", "עולם"),
    };
    static final Comparator<String> BY_LABEL = new Comparator<String>() {
        @Override
        public int compare(String a, String b) {
            return place(a) - place(b);
        }

        private int place(String label) {
            int i = 0;
            while (i < ALL.length && !ALL[i].label.equals(label)) {
                i++;
            }
            return i;
        }
    };
    private static final String KEY = "leagues";

    final String id;
    final String name;
    /** Short, for a square of the calendar. */
    final String label;
    final String country;

    private League(String id, String name, String label, String country) {
        this.id = id;
        this.name = name;
        this.label = label;
        this.country = country;
    }

    static List<League> chosen(Context context) {
        Set<String> ids = ids(context);
        List<League> chosen = new ArrayList<>();
        for (League league : ALL) {
            if (ids.contains(league.id)) {
                chosen.add(league);
            }
        }
        return chosen;
    }

    static void choose(Context context, League league, boolean on) {
        Set<String> ids = new HashSet<>(ids(context));
        if (on) {
            ids.add(league.id);
        } else {
            ids.remove(league.id);
        }
        SharedPreferences.Editor edit = Widget.prefs(context).edit().putStringSet(KEY, ids);
        // The others keep their answers. The new one is asked for at once.
        Widget.forget(edit, league.id);
        edit.remove("tried " + Widget.SPORT.id).apply();
    }

    private static Set<String> ids(Context context) {
        return Widget.prefs(context).getStringSet(KEY, Collections.<String>emptySet());
    }
}
