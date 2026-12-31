package io.github.nirtv.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.TextUtils;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Apps that can be opened, and the ones chosen for the home screen. */
final class Apps {
    static final class App {
        final String packageName;
        final String label;
        final boolean installed;
        private final ActivityInfo activity;
        /** Set by {@link #home()} only, because loading icons is slow. Null when not installed. */
        Drawable icon;

        App(PackageManager pm, ActivityInfo activity) {
            this.activity = activity;
            packageName = activity.packageName;
            Shortcut known = Shortcut.find(packageName);
            label = known != null ? known.label : activity.loadLabel(pm).toString();
            installed = true;
        }

        App(Shortcut missing) {
            activity = null;
            packageName = missing.packageName;
            label = missing.label;
            installed = false;
        }

        /** Opens the app, or its page in the Play Store when it is not installed. */
        Intent openIntent() {
            if (!installed) {
                return new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            return new Intent(Intent.ACTION_MAIN)
                    .setComponent(new ComponentName(activity.packageName, activity.name))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        }
    }

    /** Where new apps come from, so it is on the home screen until the person takes it off. */
    private static final String STORE = "com.android.vending";

    private final Context context;

    Apps(Context context) {
        this.context = context;
    }

    /** Every installed app that can be opened, by package. The TV version of an app wins. */
    private Map<String, ActivityInfo> openable() {
        Map<String, ActivityInfo> found = new LinkedHashMap<>();
        for (String category : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent query = new Intent(Intent.ACTION_MAIN).addCategory(category);
            for (ResolveInfo info : context.getPackageManager().queryIntentActivities(query, 0)) {
                String name = info.activityInfo.packageName;
                if (!name.equals(context.getPackageName()) && !found.containsKey(name)) {
                    found.put(name, info.activityInfo);
                }
            }
        }
        return found;
    }

    /** Installed apps together with the known ones that are missing. */
    List<App> available() {
        Map<String, App> found = new LinkedHashMap<>();
        Map<String, ActivityInfo> installed = openable();
        upToDate(installed);
        for (ActivityInfo activity : installed.values()) {
            found.put(activity.packageName, new App(context.getPackageManager(), activity));
        }
        for (Shortcut s : Shortcut.ALL) {
            if (s.onPlay && !found.containsKey(s.packageName)) {
                found.put(s.packageName, new App(s));
            }
        }
        return sorted(found);
    }

    private static List<App> sorted(Map<String, App> found) {
        List<App> apps = new ArrayList<>(found.values());
        final Collator collator = Collator.getInstance();
        Collections.sort(apps, new Comparator<App>() {
            @Override
            public int compare(App a, App b) {
                return collator.compare(a.label, b.label);
            }
        });
        return apps;
    }

    /** Chosen packages in order, including any that are not installed right now. */
    List<String> chosen() {
        SharedPreferences prefs = prefs();
        String saved = prefs.getString("chosen", "");
        List<String> chosen = split(saved);
        int seen = prefs.getInt("shortcuts", 0);
        if (seen < Shortcut.VERSION) {
            // The first ones follow what was chosen before; anything newer goes in front.
            int front = 0;
            for (Shortcut s : Shortcut.ALL) {
                if (s.since == Shortcut.PAUSED) {
                    chosen.remove(s.packageName);
                } else if (s.since > seen && !chosen.contains(s.packageName)) {
                    if (s.since > 2) {
                        chosen.add(front++, s.packageName);
                    } else {
                        chosen.add(s.packageName);
                    }
                }
            }
            prefs.edit().putInt("shortcuts", Shortcut.VERSION).apply();
            choose(chosen);
        }
        return chosen;
    }

    private static List<String> split(String saved) {
        return new ArrayList<>(saved.isEmpty() ? Collections.<String>emptyList() : Arrays.asList(saved.split(",")));
    }

    /**
     * Brings the choice up to date with what is on the box. The first time, the home screen gets the apps
     * that its person has. Later each app that arrives is added at the end, once: one that was taken
     * off the home screen does not return by itself.
     */
    private List<String> upToDate(Map<String, ActivityInfo> installed) {
        SharedPreferences prefs = prefs();
        if (!prefs.contains("chosen")) {
            List<String> first = new ArrayList<>();
            for (Shortcut s : Shortcut.ALL) {
                if (installed.containsKey(s.packageName) && isPersons(installed.get(s.packageName))) {
                    first.add(s.packageName);
                }
            }
            for (ActivityInfo app : installed.values()) {
                if (isPersons(app) && !first.contains(app.packageName)) {
                    first.add(app.packageName);
                }
            }
            if (installed.containsKey(STORE)) {
                first.add(STORE);
            }
            prefs.edit().putInt("shortcuts", Shortcut.VERSION).putString("known", TextUtils.join(",", installed.keySet())).apply();
            choose(first);
            return first;
        }
        List<String> chosen = chosen();
        List<String> known = known();
        boolean counted = prefs.contains("known");
        boolean added = false;
        boolean changed = !counted;
        for (ActivityInfo app : installed.values()) {
            if (known.contains(app.packageName)) {
                continue;
            }
            known.add(app.packageName);
            changed = true;
            // An earlier version did not count, so what is not chosen may have been taken off.
            if (counted && isPersons(app) && !chosen.contains(app.packageName)) {
                chosen.add(app.packageName);
                added = true;
            }
        }
        if (changed) {
            prefs.edit().putString("known", TextUtils.join(",", known)).apply();
        }
        if (added) {
            choose(chosen);
        }
        return chosen;
    }

    /** Every app that was on the box since the home screen came. */
    private List<String> known() {
        return split(prefs().getString("known", ""));
    }

    /** Whether the person brought this app, or it is a service that people know, rather than a part of the box. */
    private static boolean isPersons(ActivityInfo app) {
        Shortcut known = Shortcut.find(app.packageName);
        return !app.packageName.startsWith("io.github.nirtv.")
                && (known != null || (app.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0);
    }

    /** Apps that can be uninstalled for good, except our own. */
    List<App> downloaded() {
        Map<String, App> found = new LinkedHashMap<>();
        for (ActivityInfo app : openable().values()) {
            if (!app.packageName.startsWith("io.github.nirtv.") && (app.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                found.put(app.packageName, new App(context.getPackageManager(), app));
            }
        }
        return sorted(found);
    }

    /** The apps that {@link #isPersons} counts, installed ones only. */
    List<App> persons() {
        Map<String, App> found = new LinkedHashMap<>();
        for (ActivityInfo app : openable().values()) {
            if (isPersons(app)) {
                found.put(app.packageName, new App(context.getPackageManager(), app));
            }
        }
        return sorted(found);
    }

    /** Whether the home screen shows it. An app that was removed keeps its place, unseen, in case it returns. */
    boolean isShown(App app) {
        return chosen().contains(app.packageName) && (app.installed || !known().contains(app.packageName));
    }

    /** Shows an app on the home screen, also as an offer to install it, or takes it off. */
    void show(App app, boolean show) {
        List<String> chosen = chosen();
        if (!show) {
            chosen.remove(app.packageName);
        } else if (!chosen.contains(app.packageName)) {
            chosen.add(app.packageName);
        }
        if (show && !app.installed) {
            List<String> known = known();
            known.remove(app.packageName);
            prefs().edit().putString("known", TextUtils.join(",", known)).apply();
        }
        choose(chosen);
    }

    /** Whether a change of this package may change the home screen. */
    boolean concerns(String packageName) {
        return chosen().contains(packageName) || !known().contains(packageName);
    }

    void choose(List<String> packages) {
        prefs().edit().putString("chosen", TextUtils.join(",", packages)).apply();
    }

    /** What the home screen shows, with icons loaded. */
    List<App> home() {
        List<App> home = visible();
        for (App app : home) {
            if (app.installed) {
                app.icon = app.activity.loadIcon(context.getPackageManager());
            }
        }
        return home;
    }

    /** What the home screen shows, without icons. */
    List<App> visible() {
        // Reading an app's name opens its files, so only the chosen ones are read.
        Map<String, ActivityInfo> installed = openable();
        List<App> visible = new ArrayList<>();
        List<String> chosen = upToDate(installed);
        List<String> seen = known();
        for (String name : chosen) {
            Shortcut known = Shortcut.find(name);
            if (installed.containsKey(name)) {
                visible.add(new App(context.getPackageManager(), installed.get(name)));
            } else if (known != null && known.onPlay && !seen.contains(name)) {
                visible.add(new App(known));
            }
        }
        return visible;
    }

    /** Has two chosen apps change places. */
    void swap(String one, String other) {
        List<String> all = chosen();
        int from = all.indexOf(one);
        int to = all.indexOf(other);
        if (from >= 0 && to >= 0) {
            Collections.swap(all, from, to);
            choose(all);
        }
    }

    void remove(String packageName) {
        List<String> all = chosen();
        all.remove(packageName);
        choose(all);
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("home", Context.MODE_PRIVATE);
    }
}
