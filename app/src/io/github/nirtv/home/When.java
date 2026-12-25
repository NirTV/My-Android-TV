package io.github.nirtv.home;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Days and hours in words, by the box's clock. */
final class When {
    private static final Locale HEBREW = new Locale("he");

    private When() {}

    /** Today, tomorrow, the day of the week for the next ones, and then the date. */
    static String day(long time, long now) {
        int days = days(time, now);
        return days == 0 ? "היום" : days == 1 ? "מחר"
                : new SimpleDateFormat(days > 1 && days < 7 ? "EEEE" : "EEEE, d בMMMM", HEBREW).format(new Date(time));
    }

    static String dayAndHour(long time, long now) {
        return day(time, now) + ", " + hour(time);
    }

    static String hour(long time) {
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(time));
    }

    static int days(long time, long now) {
        return (int) Math.round((midnight(time) - midnight(now)) / 86400000.0);
    }

    static long midnight(long time) {
        Calendar day = Calendar.getInstance();
        day.setTimeInMillis(time);
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        return day.getTimeInMillis();
    }
}
