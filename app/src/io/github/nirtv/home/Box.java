package io.github.nirtv.home;

import android.os.Build;

/** What differs between the boxes that this app was fitted to. */
final class Box {
    /** GOtv Y, by Skyworth. */
    static final String GOTV_Y = "GO710FR";
    /** Xiaomi TV Box S 3rd Gen. */
    static final String XIAOMI = "MiTV-AFMU0";

    /** What is written on the remote's button that changes the TV's input. */
    static String button() {
        return is(GOTV_Y) ? "״כניסה״" : "TV+\u200e";
    }

    /** Where to find that button on the remote. */
    static String whereIsTheButton() {
        return is(GOTV_Y) ? "זה הכפתור עם חץ שנכנס לריבוע, למטה משמאל, ליד הספרה 0."
                : "זה הכפתור העגול שכתוב עליו xiaomi TV+\u200e, ליד כפתור החזרה.";
    }

    static boolean is(String model) {
        return model.equals(Build.MODEL);
    }

    private Box() {}
}
