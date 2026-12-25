package io.github.nirtv.home;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** How much memory each running app takes, as Android itself counts it. */
final class Usage {
    static final class App {
        /** Null for everything that is not an app that a person knows. */
        final String packageName;
        final String label;
        final Drawable icon;
        /** Whether it may be closed. Our own apps and parts of the box may not. */
        final boolean closable;
        final int megabytes;

        private App(String packageName, String label, Drawable icon, boolean closable, int megabytes) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
            this.closable = closable;
            this.megabytes = megabytes;
        }
    }

    private static final String LIST = "Total PSS by process:";
    private static final Pattern PROCESS = Pattern.compile("^\\s*([\\d,]+)K: (\\S+) \\(pid \\d+");
    private static final int SMALLEST_MB = 3;

    private Usage() {}

    /** Adds up the processes of each app in the output of "dumpsys meminfo", as one line of name=kilobytes. */
    static String summary(List<String> dump) {
        Map<String, Integer> apps = new LinkedHashMap<>();
        boolean inList = false;
        for (String line : dump) {
            if (line.trim().equals(LIST)) {
                inList = true;
                continue;
            }
            Matcher m = PROCESS.matcher(line);
            if (inList && m.find()) {
                String app = m.group(2).split(":")[0];
                int size = Integer.parseInt(m.group(1).replace(",", ""));
                apps.put(app, (apps.containsKey(app) ? apps.get(app) : 0) + size);
            } else if (inList) {
                break;
            }
        }
        StringBuilder all = new StringBuilder();
        for (Map.Entry<String, Integer> app : apps.entrySet()) {
            all.append(all.length() == 0 ? "" : ";").append(app.getKey()).append('=').append(app.getValue());
        }
        return all.toString();
    }

    /** The apps in a summary, heaviest first, and the rest of the system as the last one. */
    static List<App> read(Context context, String summary) {
        PackageManager pm = context.getPackageManager();
        Set<String> openable = openable(pm);
        Map<String, String> parts = parts();
        List<App> apps = new ArrayList<>();
        int system = 0;
        for (String entry : summary.split(";")) {
            int split = entry.lastIndexOf('=');
            if (split < 0) {
                continue;
            }
            String name = entry.substring(0, split);
            int size = Integer.parseInt(entry.substring(split + 1));
            boolean part = parts.containsKey(name);
            ApplicationInfo info = part || openable.contains(name) ? info(pm, name) : null;
            if (info == null || size >> 10 < SMALLEST_MB) {
                system += size;
                continue;
            }
            Shortcut known = Shortcut.find(name);
            String label = part ? parts.get(name) : known != null ? known.label : info.loadLabel(pm).toString();
            apps.add(new App(name, label, info.loadIcon(pm), !part, size >> 10));
        }
        Collections.sort(apps, new Comparator<App>() {
            @Override
            public int compare(App a, App b) {
                return b.megabytes - a.megabytes;
            }
        });
        if (system > 0) {
            apps.add(new App(null, "המערכת", null, false, system >> 10));
        }
        return apps;
    }

    private static ApplicationInfo info(PackageManager pm, String name) {
        try {
            return pm.getApplicationInfo(name, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private static Set<String> openable(PackageManager pm) {
        Set<String> found = new HashSet<>();
        for (String category : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            for (ResolveInfo app : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0)) {
                found.add(app.activityInfo.packageName);
            }
        }
        return found;
    }

    /** Known by name, but not to be closed from here. */
    private static Map<String, String> parts() {
        Map<String, String> parts = new HashMap<>();
        for (Lighten.Item item : Lighten.all()) {
            parts.put(item.app, item.name);
        }
        parts.put("io.github.nirtv.home", "מסך הבית שלך");
        parts.put("io.github.nirtv.remote", "השלט בנייד");
        for (String home : OriginalHome.KNOWN) {
            parts.put(home, "המסך של Google");
        }
        parts.put("com.android.tv.settings", "הגדרות");
        parts.put("com.android.vending", "Google Play");
        return parts;
    }
}
