package io.github.nirtv.home;

import android.icu.text.SimpleDateFormat;
import android.icu.util.HebrewCalendar;
import android.icu.util.ULocale;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

/** The Hebrew date, the sun and the holidays, worked out on the box. */
final class Day {
    private static final long DAY_MS = 86400000;
    /** Days to look for holidays in, a little over a Hebrew year. */
    private static final int AHEAD = 390;

    private Day() {}

    /** For the home screen: the date, and the holiday or else the sunset. */
    static Widget.Item today(Place place, long now) {
        long[] sun = sun(place, now);
        Calendar noon = noon(now);
        // The Hebrew day changes at sunset.
        if (sun != null && now > sun[1]) {
            noon.add(Calendar.DAY_OF_YEAR, 1);
        }
        String holiday = holiday(noon.getTime(), place.country.equals("IL"));
        return new Widget.Item(now, hebrew(noon.getTime()), holiday != null ? holiday
                : sun == null ? "" : "שקיעה " + When.hour(sun[1]), "");
    }

    /** For a day of the calendar. */
    static Widget.Item about(Place place, long noon) {
        long[] sun = place == null ? null : sun(place, noon);
        return new Widget.Item(noon, format("d בMMMM y", new Date(noon)), sun == null ? ""
                : "זריחה " + When.hour(sun[0]) + ", שקיעה " + When.hour(sun[1]), "");
    }

    static List<Widget.Item> holidays(Place place, long now) {
        List<Widget.Item> items = new ArrayList<>();
        Calendar noon = noon(now);
        for (int ahead = 0; ahead < AHEAD; ahead++) {
            String holiday = holiday(noon.getTime(), place.country.equals("IL"));
            if (holiday != null) {
                items.add(new Widget.Item(noon.getTimeInMillis(), holiday, holiday.startsWith("יום ה") || holiday.startsWith("ל״ג")
                        || holiday.startsWith("ט״ו") ? "" : "מתחיל בערב הקודם", holiday));
            }
            noon.add(Calendar.DAY_OF_YEAR, 1);
        }
        return items;
    }

    private static Calendar noon(long now) {
        Calendar noon = Calendar.getInstance();
        noon.setTimeInMillis(now);
        noon.set(Calendar.HOUR_OF_DAY, 12);
        noon.set(Calendar.MINUTE, 0);
        return noon;
    }

    static String hebrew(Date day) {
        return format("d בMMMM", day);
    }

    static String format(String how, Date day) {
        return new SimpleDateFormat(how, new ULocale("he@calendar=hebrew;numbers=hebr")).format(day);
    }

    /** What begins in the evening before this day, null for an ordinary one. */
    static String holiday(Date date, boolean israel) {
        HebrewCalendar calendar = new HebrewCalendar();
        calendar.setTime(date);
        int day = calendar.get(HebrewCalendar.DAY_OF_MONTH);
        int week = calendar.get(HebrewCalendar.DAY_OF_WEEK);
        switch (calendar.get(HebrewCalendar.MONTH)) {
            case HebrewCalendar.TISHRI:
                return day == 1 ? "ראש השנה" : day == 10 ? "יום כיפור" : day == 15 ? "סוכות"
                        : day == 22 ? israel ? "שמחת תורה" : "שמיני עצרת" : null;
            case HebrewCalendar.KISLEV:
                return day == 25 ? "חנוכה, נר ראשון" : null;
            case HebrewCalendar.SHEVAT:
                return day == 15 ? "ט״ו בשבט" : null;
            case HebrewCalendar.ADAR:
                return day == 14 ? "פורים" : null;
            case HebrewCalendar.NISAN:
                if (day == 15 || day == 21) {
                    return day == 15 ? "פסח" : "שביעי של פסח";
                }
                // Moved away from Friday and from Sunday.
                return day == 27 && week != java.util.Calendar.FRIDAY && week != java.util.Calendar.SUNDAY
                        || day == 26 && week == java.util.Calendar.THURSDAY
                        || day == 28 && week == java.util.Calendar.MONDAY ? "יום השואה" : null;
            case HebrewCalendar.IYAR:
                if (day == 18) {
                    return "ל״ג בעומר";
                }
                return israel && independence(day, week) ? "יום העצמאות"
                        : israel && independence(day + 1, week + 1) ? "יום הזיכרון" : null;
            case HebrewCalendar.SIVAN:
                return day == 6 ? "שבועות" : null;
            case HebrewCalendar.AV:
                return day == 9 && week != java.util.Calendar.SATURDAY
                        || day == 10 && week == java.util.Calendar.SUNDAY ? "תשעה באב" : null;
            default:
                return null;
        }
    }

    /** The fifth of Iyar, moved so that neither it nor the day before it touches a Saturday. */
    private static boolean independence(int day, int week) {
        return week == java.util.Calendar.THURSDAY ? day == 3 || day == 4
                : week == java.util.Calendar.TUESDAY ? day == 6 : week == java.util.Calendar.WEDNESDAY && day == 5;
    }

    /** Sunrise and sunset to about two minutes, null where the sun does neither on that day. */
    static long[] sun(Place place, long now) {
        long offset = TimeZone.getDefault().getOffset(now);
        long midnight = (now + offset) / DAY_MS * DAY_MS;
        // Days since the noon of 1 January 2000.
        double n = Math.round((midnight + DAY_MS / 2 - 946728000000L) / (double) DAY_MS);
        double mean = n - place.longitude / 360;
        double m = Math.toRadians((357.5291 + 0.98560028 * mean) % 360);
        double center = 1.9148 * Math.sin(m) + 0.02 * Math.sin(2 * m) + 0.0003 * Math.sin(3 * m);
        double ecliptic = Math.toRadians((Math.toDegrees(m) + center + 180 + 102.9372) % 360);
        double transit = mean + 0.0053 * Math.sin(m) - 0.0069 * Math.sin(2 * ecliptic);
        double tilt = Math.asin(Math.sin(ecliptic) * Math.sin(Math.toRadians(23.44)));
        double latitude = Math.toRadians(place.latitude);
        double cos = (Math.sin(Math.toRadians(-0.833)) - Math.sin(latitude) * Math.sin(tilt))
                / (Math.cos(latitude) * Math.cos(tilt));
        if (cos < -1 || cos > 1) {
            return null;
        }
        double half = Math.toDegrees(Math.acos(cos)) / 360;
        return new long[] {946728000000L + (long) ((transit - half) * DAY_MS), 946728000000L + (long) ((transit + half) * DAY_MS)};
    }
}
