package io.github.nirtv.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.text.TextUtils;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Apps that came with the box and that a person may not need. Only the ones that
 * were turned off or removed here are turned on or brought back.
 */
final class Lighten {
    static final class Item {
        final String app;
        final String name;
        /** What it does, or what stops working without it. */
        final String detail;
        final boolean suggested;

        private Item(String app, String name, String detail, boolean suggested) {
            this.app = app;
            this.name = name;
            this.detail = detail;
            this.suggested = suggested;
        }
    }

    /** What was turned off here. Kept outside the app, so that a computer finds it too. */
    static final String MEMO = "nirtv_light_off";
    /** The same, for what was removed. */
    static final String REMOVED = "nirtv_light_removed";

    /** For {@link Box#XIAOMI}, and tested on it. */
    private static final Item[] XIAOMI = {
        new Item("com.mitv.tvhome.atv", "Xiaomi TV+\u200e", "שורות התוכן של Xiaomi במסך של Google.", true),
        new Item("com.mitv.tvhome.michannel", "ערוצי Xiaomi", "המלצות תוכן של Xiaomi.", true),
        new Item("com.mitv.tvhome.mitvplus", "ערוצי Xiaomi TV+\u200e", "ערוצים מהאינטרנט של Xiaomi.", true),
        new Item("com.mitv.tvhome.oemtab", "לשונית Xiaomi", "לשונית נוספת במסך של Google.", true),
        new Item("com.xm.webcontent", "תוכן אינטרנט של Xiaomi", "דפים שהאפליקציות של Xiaomi מציגות.", true),
        new Item("com.miui.tv.analytics", "איסוף נתונים של Xiaomi", "שולח נתוני שימוש ל-Xiaomi.", true),
        new Item("com.xiaomi.statistic", "סטטיסטיקה של Xiaomi", "שולח נתוני שימוש ל-Xiaomi.", true),
        new Item("com.xiaomi.tvqs.overseas.y24", "בקרת איכות של Xiaomi", "שולח ל-Xiaomi נתונים על פעולת המכשיר.", true),
        new Item("com.google.android.feedback", "משוב ל-Google", "שולח ל-Google דיווחים על תקלות.", true),
        new Item("com.android.tv.feedbackconsent", "אישור משוב", "החלון שמבקש אישור לשלוח דיווחים.", true),
        new Item("android.autoinstalls.config.soc.amlogic", "התקנות אוטומטיות", "רשימת אפליקציות שמותקנות לבד.", true),
        new Item("com.xiaomi.mi_connect_service", "חיבור לטלפון של Xiaomi", "שליטה מהאפליקציה של Xiaomi בטלפון תפסיק. השלט שלנו בנייד לא תלוי בה.", false),
        new Item("com.xiaomi.mitv.smartshare", "שיתוף מסך", "שיקוף מטלפון Android ומ-Windows יפסיק. Chromecast ממשיך.", false),
        new Item("com.xiaomi.wfdsinkhelperservice", "עזר לשיתוף מסך", "שיקוף מטלפון Android ומ-Windows יפסיק.", false),
        new Item("com.google.android.play.games", "Google Play Games", "הישגים ושמירות של משחקים.", false),
        new Item("com.google.android.youtube.tvmusic", "YouTube Music", "האפליקציה לא תיפתח.", false),
        new Item("com.xiaomi.mimusic2", "נגן המוזיקה של Xiaomi", "ניגון מוזיקה מ-USB.", false),
        new Item("com.xiaomi.mitv.mediaexplorer", "סייר הקבצים של Xiaomi", "פתיחת קבצים מ-USB.", false),
        new Item("com.mitv.videoplayer", "נגן הווידאו של Xiaomi", "ניגון סרטים מ-USB.", false),
        new Item("com.mitv.gallery", "גלריה של Xiaomi", "הצגת תמונות מ-USB.", false),
        new Item("com.android.printspooler", "הדפסה", "הדפסה מהסטרימר.", false),
    };

    /**
     * For {@link Box#GOTV_Y}. Only parts that Google puts in every Android TV: what Skyworth and the importer
     * added is not known yet, so it is not offered.
     */
    private static final Item[] GOTV_Y = {
        new Item("com.google.android.feedback", "משוב ל-Google", "שולח ל-Google דיווחים על תקלות.", true),
        new Item("com.android.tv.feedbackconsent", "אישור משוב", "החלון שמבקש אישור לשלוח דיווחים.", true),
        new Item("com.google.android.tvrecommendations", "המלצות של Google", "שורות ההמלצות במסך הבית של Google.", false),
        new Item("com.google.android.play.games", "Google Play Games", "הישגים ושמירות של משחקים.", false),
        new Item("com.google.android.youtube.tvmusic", "YouTube Music", "האפליקציה לא תיפתח.", false),
        new Item("com.android.printspooler", "הדפסה", "הדפסה מהסטרימר.", false),
    };

    /**
     * For any other box or TV, made from the lists that owners of 562 devices published in CleanYourTV (MIT,
     * Copyright (c) 2026 Gathin). Only what is installed is offered, and what many of them keep is not here:
     * sign-in, voice, Chromecast, the tuner and the inputs.
     */
    private static final Item[] ANY = {
        new Item("com.google.android.feedback", "משוב ל-Google", "שולח ל-Google דיווחים על תקלות.", true),
        new Item("com.android.tv.feedbackconsent", "אישור משוב", "החלון שמבקש אישור לשלוח דיווחים.", true),
        new Item("com.google.android.tv.bugreportsender", "שליחת דוחות תקלה", "דוחות תקלה לא יישלחו ל-Google.", true),
        new Item("com.android.adservices.api", "שירותי פרסום של Android", "פרסומות לא יותאמו אישית דרך המערכת.", true),
        new Item("com.android.ondevicepersonalization.services", "התאמה אישית של פרסומות", "פרסומות לא יותאמו אישית דרך המערכת.", true),
        new Item("com.android.federatedcompute.services", "חישוב נתונים ל-Google", "המכשיר לא ישתתף באיסוף נתונים מסכם.", true),
        new Item("fusion.android.tv.demo", "סרטון הדגמה לחנויות", "מצב ההדגמה של חנויות לא יפעל.", true),
        new Item("android.autoinstalls.config.google.gtvpai", "התקנות אוטומטיות", "רשימת אפליקציות שמותקנות לבד.", true),
        new Item("com.google.android.tvrecommendations", "המלצות של Google", "שורות ההמלצות במסך הבית המקורי.", true),
        new Item("com.google.android.leanbacklauncher.recommendations", "המלצות במסך הישן", "שורות ההמלצות במסך הבית המקורי.", true),
        new Item("com.google.android.play.games", "Google Play Games", "הישגים ושמירות של משחקים.", false),
        new Item("com.google.android.youtube.tvmusic", "YouTube Music", "האפליקציה לא תיפתח.", false),
        new Item("com.google.android.videos", "Google TV / סרטי Google", "סרטים שנקנו ב-Google לא ייפתחו באפליקציה הזאת.", false),
        new Item("com.android.printspooler", "הדפסה", "הדפסה מהמכשיר.", false),
        new Item("com.google.android.syncadapters.calendar", "סנכרון יומן Google", "יומן Google לא יסתנכרן במכשיר.", false),
        new Item("tv.anoki.acr.anokiacroptin", "זיהוי תוכן: אישור", "הטלוויזיה לא תזהה מה צופים בו.", true),
        new Item("tv.anoki.acr.controller", "זיהוי תוכן: הפעלה", "הטלוויזיה לא תזהה מה צופים בו.", true),
        new Item("tv.samba.ssm", "זיהוי תוכן של Samba TV", "הטלוויזיה לא תזהה מה צופים בו.", true),
        new Item("com.miui.tv.analytics", "איסוף נתונים של Xiaomi", "שולח נתוני שימוש ל-Xiaomi.", true),
        new Item("com.xiaomi.statistic", "סטטיסטיקה של Xiaomi", "שולח נתוני שימוש ל-Xiaomi.", true),
        new Item("com.mitv.tvhome.atv", "Xiaomi TV+\u200e", "שורות התוכן של Xiaomi במסך של Google.", true),
        new Item("com.mitv.tvhome.michannel", "ערוצי Xiaomi", "המלצות תוכן של Xiaomi.", true),
        new Item("com.mitv.tvhome.mitvplus", "ערוצי Xiaomi TV+\u200e", "ערוצים מהאינטרנט של Xiaomi.", true),
        new Item("com.xm.webcontent", "תוכן אינטרנט של Xiaomi", "דפים שהאפליקציות של Xiaomi מציגות.", true),
        new Item("com.xiaomi.mitv.tvmanager", "מנהל הטלוויזיה של Xiaomi", "הניקוי וניהול האפליקציות של Xiaomi.", false),
        new Item("com.xiaomi.mimusic2", "נגן המוזיקה של Xiaomi", "ניגון מוזיקה מ-USB.", false),
        new Item("com.mitv.videoplayer", "נגן הווידאו של Xiaomi", "ניגון סרטים מ-USB.", false),
        new Item("com.mitv.gallery", "גלריה של Xiaomi", "הצגת תמונות מ-USB.", false),
        new Item("com.tcl.bi", "איסוף נתונים של TCL", "שולח נתוני שימוש ל-TCL.", true),
        new Item("com.tcl.logkit", "יומני תקלות של TCL", "יומנים לתמיכה של TCL לא ייאספו.", true),
        new Item("com.tcl.esticker", "מדבקת חנות של TCL", "התוויות של מצב תצוגה בחנות.", true),
        new Item("com.tcl.exhibit", "מצב תצוגה של TCL", "מצב ההדגמה של חנויות לא יפעל.", true),
        new Item("com.tcl.messagebox", "הודעות של TCL", "הודעות וקידומים מ-TCL לא יופיעו.", true),
        new Item("com.tcl.waterfall.overseas", "שורות תוכן של TCL", "המלצות התוכן של TCL.", true),
        new Item("com.tcl.tv.tclhome_passive", "TCL Home", "שליטה מהאפליקציה של TCL בטלפון עלולה להפסיק.", true),
        new Item("com.tcl.ocean.instructions", "מדריך של TCL", "ספר ההוראות על המסך.", false),
        new Item("com.tcl.repairguide", "מדריך תיקון של TCL", "עזרת התיקונים על המסך.", false),
        new Item("com.tcl.smartalexa", "Alexa בטלוויזיות TCL", "שליטה דרך Alexa.", false),
        new Item("com.qterics.da.product", "איסוף נתונים בטלוויזיות Sony", "שולח נתוני שימוש לחברה חיצונית.", true),
        new Item("com.sony.dtv.da.service", "איסוף נתונים של Sony", "שולח נתוני שימוש ל-Sony.", true),
        new Item("com.sony.dtv.sonybugreportsys", "דוחות תקלה של Sony", "דוחות תקלה לא יישלחו ל-Sony.", true),
        new Item("com.sony.dtv.demosupport", "הדגמה של Sony", "מצב ההדגמה של חנויות לא יפעל.", true),
        new Item("com.sony.dtv.demosystemsupport", "הדגמה של Sony: מערכת", "מצב ההדגמה של חנויות לא יפעל.", true),
        new Item("com.sony.dtv.demomode", "הדגמה של Sony: מצב", "מצב ההדגמה של חנויות לא יפעל.", false),
        new Item("com.sony.dtv.multiscreendemo", "הדגמה של Sony: כמה מסכים", "מצב ההדגמה של חנויות לא יפעל.", true),
        new Item("com.sony.dtv.sonyselect", "Sony Select", "האפליקציות ש-Sony ממליצה עליהן.", true),
        new Item("com.sony.dtv.promos", "קידומים של Sony", "הודעות קידום של Sony לא יופיעו.", true),
        new Item("com.sony.dtv.smarthelp", "עזרה של Sony", "עזרה על המסך.", false),
        new Item("com.sony.dtv.customersupport", "תמיכה של Sony", "דף התמיכה על המסך.", false),
        new Item("com.sony.dtv.imanual", "מדריך של Sony", "ספר ההוראות על המסך.", false),
        new Item("org.droidtv.candeebug", "איסוף נתונים של Philips", "נתוני שימוש לא יישלחו.", true),
        new Item("org.droidtv.demome", "הדגמה של Philips", "מצב ההדגמה של חנויות לא יפעל.", false),
        new Item("com.smartdevice.recommendation", "המלצות של היצרן", "שורות ההמלצות של היצרן.", true),
        new Item("com.smartdevice.aftersale", "שירות לקוחות של היצרן", "דף השירות על המסך.", false),
        new Item("com.homwee.store", "חנות של היצרן", "חנות האפליקציות של היצרן, לא Google Play.", true),
        new Item("com.homwee.help", "עזרה של היצרן", "עזרה על המסך.", false),
    };

    /** Whether the list was made for this very model. */
    static boolean isKnownModel() {
        return Box.is(Box.XIAOMI) || Box.is(Box.GOTV_Y);
    }

    /** Those that are installed, and are on or off as asked. */
    static List<Item> items(Context context, boolean on) {
        List<String> memo = memo(context, MEMO);
        // On some boxes the TV+ button is only known by the app that it opens.
        String button = ButtonService.prefs(context).getString("app", "");
        List<Item> found = new ArrayList<>();
        for (Item item : all()) {
            try {
                boolean enabled = context.getPackageManager().getApplicationInfo(item.app, 0).enabled;
                if (on ? enabled && !item.app.equals(button) : !enabled && memo.contains(item.app)) {
                    found.add(item);
                }
            } catch (PackageManager.NameNotFoundException e) {
                continue;
            }
        }
        return found;
    }

    /** Those that were removed here and are still missing. */
    static List<Item> removed(Context context) {
        List<String> memo = memo(context, REMOVED);
        List<Item> found = new ArrayList<>();
        for (Item item : all()) {
            if (memo.contains(item.app)) {
                try {
                    context.getPackageManager().getApplicationInfo(item.app, 0);
                } catch (PackageManager.NameNotFoundException e) {
                    found.add(item);
                }
            }
        }
        return found;
    }

    /** Those that the person turned off or removed here, and that something else turned on or installed since. */
    static List<Item> back(Context context) {
        List<String> memo = new ArrayList<>(memo(context, MEMO));
        memo.addAll(memo(context, REMOVED));
        List<Item> found = new ArrayList<>();
        for (Item item : items(context, true)) {
            if (memo.contains(item.app)) {
                found.add(item);
            }
        }
        return found;
    }

    /**
     * Turns off again whatever came back, since only the person turns these on. Looks at the few apps on the
     * list and does nothing more when all is well.
     *
     * @param callback called only when something came back. May be null.
     */
    static boolean keepOff(final Context context, final TvLink.Callback callback) {
        List<Item> back = back(context);
        if (back.isEmpty()) {
            return false;
        }
        final List<String> apps = new ArrayList<>();
        for (Item item : back) {
            apps.add(item.app);
        }
        TvLink.get(context).keepOff(apps, new TvLink.Callback() {
            @Override
            public void done(String error) {
                // Counted by what is off now, because some may have worked and others not.
                for (String app : apps) {
                    if (!isOn(context, app)) {
                        note(context, app);
                    }
                }
                if (callback != null) {
                    callback.done(error);
                }
            }
        });
        return true;
    }

    private static boolean isOn(Context context, String app) {
        try {
            return context.getPackageManager().getApplicationInfo(app, 0).enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Remembers when an app went off, which tells later whether an update of it brought it back. */
    static void wentOff(Context context, List<String> apps) {
        SharedPreferences.Editor edit = prefs(context).edit();
        for (String app : apps) {
            edit.putLong("off " + app, System.currentTimeMillis());
        }
        edit.apply();
    }

    private static void note(Context context, String app) {
        SharedPreferences prefs = prefs(context);
        long off = prefs.getLong("off " + app, 0);
        boolean updated = false;
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(app, 0);
            updated = off != 0 && info.lastUpdateTime > off;
        } catch (PackageManager.NameNotFoundException e) {
            // Removed meanwhile.
        }
        long now = System.currentTimeMillis();
        prefs.edit().putInt("times " + app, prefs.getInt("times " + app, 0) + 1).putLong("back " + app, now)
                .putBoolean("updated " + app, updated).putLong("off " + app, now).apply();
    }

    /** How often an app came back, when last, and whether an update did it. Null for one that never did. */
    static String history(Context context, String app) {
        SharedPreferences prefs = prefs(context);
        int times = prefs.getInt("times " + app, 0);
        if (times == 0) {
            return null;
        }
        return "נדלק מעצמו וכובה שוב " + (times == 1 ? "פעם אחת, ב-" : times + " פעמים, לאחרונה ב-")
                + new SimpleDateFormat("d.M, HH:mm", Locale.US).format(new Date(prefs.getLong("back " + app, 0)))
                + (prefs.getBoolean("updated " + app, false) ? ", אחרי עדכון של האפליקציה." : ".");
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("lighten", Context.MODE_PRIVATE);
    }

    private static List<String> memo(Context context, String name) {
        String memo = Settings.Global.getString(context.getContentResolver(), name);
        return Arrays.asList((memo == null ? "" : memo).split(","));
    }

    /**
     * Shell commands that turn apps off or on. Each is written down before it goes off, so that it can
     * always be found again.
     *
     * @param apps separated by commas
     */
    static String script(boolean on, String apps) {
        return forEach(apps, on
                ? "if pm enable --user 0 $p; then " + forget(MEMO) + " else failed=\"$failed $p\"; fi;"
                : remember(MEMO) + " pm disable-user --user 0 $p || { failed=\"$failed $p\"; " + forget(MEMO) + " };");
    }

    /**
     * Shell commands that turn off again what is still written down when they run. One that fails stays
     * written down, for the next time.
     */
    static String again(String apps) {
        return forEach(apps, read(MEMO) + " off=$memo;" + read(REMOVED) + " case ,$off$memo in *,$p,*)"
                + " if pm disable-user --user 0 $p; then" + remember(MEMO) + " else failed=\"$failed $p\"; fi;; esac;");
    }

    /**
     * Shell commands that remove apps for the box's user, or bring them back from the copy that Android
     * keeps in its own partition. They come back turned on.
     */
    static String removal(boolean remove, String apps) {
        return forEach(apps, remove
                ? remember(REMOVED) + " if pm uninstall --user 0 $p; then " + forget(MEMO)
                + " else failed=\"$failed $p\"; " + forget(REMOVED) + " fi;"
                : "if pm install-existing --user 0 $p && pm enable --user 0 $p; then " + forget(REMOVED) + forget(MEMO)
                + " else failed=\"$failed $p\"; fi;");
    }

    /** The rest go on when one fails, and the last line names those that did. */
    private static String forEach(String apps, String each) {
        StringBuilder names = new StringBuilder();
        for (String app : apps.split(",")) {
            if (!isListed(app)) {
                throw new IllegalArgumentException("not in the list: " + app);
            }
            names.append(' ').append(app);
        }
        return "failed=; for p in" + names + "; do " + each + " done;"
                + " [ -z \"$failed\" ] || { echo \"failed:$failed\"; exit 1; }";
    }

    private static String read(String memo) {
        return " memo=$(settings get global " + memo + "); [ \"$memo\" = null ] && memo=;";
    }

    private static String remember(String memo) {
        return read(memo) + " case ,$memo in *,$p,*) ;; *) settings put global " + memo + " $memo$p,;; esac;";
    }

    private static String forget(String memo) {
        return read(memo) + " left=; IFS=,; for m in $memo; do [ $m = $p ] || left=$left$m,; done; unset IFS;"
                + " if [ -n \"$left\" ]; then settings put global " + memo + " $left;"
                + " else settings delete global " + memo + "; fi;";
    }

    /** The list of this box. */
    static Item[] all() {
        return Box.is(Box.XIAOMI) ? XIAOMI : Box.is(Box.GOTV_Y) ? GOTV_Y : ANY;
    }

    /** From a list of all system apps, those that are neither Android's nor Google's, separated by commas. */
    static String makers(List<String> lines) {
        List<String> found = new ArrayList<>();
        for (String line : lines) {
            String app = line.startsWith("package:") ? line.substring(8).trim() : "";
            if (app.contains(".") && !app.matches("(com\\.android|com\\.google|android|androidx|io\\.github\\.nirtv)\\..*")
                    && !app.contains("overlay") && !app.contains("auto_generated")) {
                found.add(app);
            }
        }
        Collections.sort(found);
        return TextUtils.join(",", found);
    }

    static boolean isListed(String app) {
        for (Item item : all()) {
            if (item.app.equals(app)) {
                return true;
            }
        }
        return false;
    }

    private Lighten() {}
}
