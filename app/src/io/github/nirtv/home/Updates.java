package io.github.nirtv.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * New versions of our own apps, kept on GitHub or on the home computer. Reads updates.json there, downloads an
 * APK, and has it installed only when it is the file the list describes, signed with our key.
 */
final class Updates {
    static final class Update {
        String packageName;
        String name;
        String installed;
        String versionName;
        long versionCode;
        String file;
        String sha256;
        long size;
        final List<String> news = new ArrayList<>();
    }

    interface Checked {
        /** @param error null when the list was read */
        void done(List<Update> updates, String error);
    }

    interface Progress {
        void downloading(Update update, int percent);

        void installing(Update update);

        /** Not called after this app itself was updated, because that ends it. */
        void done(String error);
    }

    /** The list may only name apps of this family, whatever it says. */
    private static final String FAMILY = "io.github.nirtv.";
    private static final int MAX_LIST = 256 * 1024;
    private static final long MAX_APK = 200L * 1024 * 1024;

    private static final long AGAIN_MS = 3600000;
    private static final String READY = "ready";
    private static final String CHECKED = "checked";
    private static final String TRIED = "looked";

    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());

    /** Remembers that the person does not want these versions. Newer ones are offered again. */
    static void decline(Context context, List<Update> updates) {
        SharedPreferences.Editor edit = prefs(context).edit();
        for (Update u : updates) {
            edit.putLong(u.packageName, u.versionCode);
        }
        edit.apply();
    }

    static boolean declined(Context context, Update update) {
        return prefs(context).getLong(update.packageName, 0) >= update.versionCode;
    }

    /** Whether the last check found something that is still not installed, and that was not declined. */
    static boolean isReady(Context context) {
        for (String found : prefs(context).getStringSet(READY, Collections.<String>emptySet())) {
            int colon = found.indexOf(':');
            String app = found.substring(0, colon);
            long code = Long.parseLong(found.substring(colon + 1));
            try {
                if (version(context.getPackageManager().getPackageInfo(app, 0)) < code
                        && prefs(context).getLong(app, 0) < code) {
                    return true;
                }
            } catch (PackageManager.NameNotFoundException e) {
                // Removed since.
            }
        }
        return false;
    }

    /**
     * Looks once on each day that the home screen is seen, and tries again after an hour when nobody answers.
     * It only looks: what it finds shows as a mark on the settings, and is installed when the person says so.
     *
     * @param looked runs only when it did look
     */
    static void daily(Context any, final Runnable looked) {
        Context context = any.getApplicationContext();
        SharedPreferences prefs = prefs(context);
        long now = System.currentTimeMillis();
        if (!Edition.hasUpdates(context)
                || When.midnight(prefs.getLong(CHECKED, 0)) == When.midnight(now)
                || Math.abs(now - prefs.getLong(TRIED, 0)) < AGAIN_MS) {
            return;
        }
        prefs.edit().putLong(TRIED, now).apply();
        check(context, new Checked() {
            @Override
            public void done(List<Update> updates, String error) {
                looked.run();
            }
        });
    }

    private static void remember(Context context, List<Update> updates) {
        Set<String> ready = new HashSet<>();
        for (Update u : updates) {
            ready.add(u.packageName + ":" + u.versionCode);
        }
        prefs(context).edit().putStringSet(READY, ready).putLong(CHECKED, System.currentTimeMillis()).apply();
    }

    static void check(final Context context, final Checked callback) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                List<Update> found = new ArrayList<>();
                String error = null;
                try {
                    byte[] list = read(context, "updates.json");
                    found = list == null ? found : parse(context, new String(list, "UTF-8"));
                    remember(context, found);
                } catch (JSONException e) {
                    error = "רשימת העדכונים לא תקינה.";
                } catch (IOException e) {
                    error = Edition.describe(context, e);
                }
                final List<Update> updates = found;
                final String problem = error;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.done(updates, problem);
                    }
                });
            }
        });
    }

    /** Newer versions of apps that are installed. This app comes last, since updating it ends it. */
    static List<Update> parse(Context context, String json) throws JSONException {
        List<Update> updates = new ArrayList<>();
        Update own = null;
        JSONArray apps = new JSONObject(json).getJSONArray("apps");
        for (int i = 0; i < apps.length(); i++) {
            JSONObject app = apps.getJSONObject(i);
            Update u = new Update();
            u.packageName = app.getString("package");
            u.versionCode = app.getLong("versionCode");
            u.versionName = app.getString("versionName");
            u.name = app.getString("name");
            u.file = app.getString("file");
            u.sha256 = app.getString("sha256");
            u.size = app.getLong("size");
            JSONArray news = app.optJSONArray("news");
            for (int n = 0; news != null && n < news.length(); n++) {
                u.news.add(news.getString(n));
            }
            if (!u.packageName.startsWith(FAMILY) || !u.file.matches("[A-Za-z0-9._-]+")
                    || u.size <= 0 || u.size > MAX_APK) {
                continue;
            }
            try {
                PackageInfo now = context.getPackageManager().getPackageInfo(u.packageName, 0);
                if (version(now) >= u.versionCode) {
                    continue;
                }
                u.installed = now.versionName;
            } catch (PackageManager.NameNotFoundException e) {
                continue;
            }
            if (u.packageName.equals(context.getPackageName())) {
                own = u;
            } else {
                updates.add(u);
            }
        }
        if (own != null) {
            updates.add(own);
        }
        return updates;
    }

    static void install(final Context context, final List<Update> updates, final Progress progress) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                next(context, updates, 0, progress);
            }
        });
    }

    private static void next(final Context context, final List<Update> updates, final int index,
            final Progress progress) {
        if (index == updates.size()) {
            finish(progress, null);
            return;
        }
        final Update update = updates.get(index);
        // The shell that installs can read this folder; other apps cannot.
        final File apk = new File(context.getExternalFilesDir(null), "update.apk");
        try {
            download(context, update, apk, progress);
            verify(context, update, apk);
        } catch (IOException e) {
            apk.delete();
            finish(progress, update.name + ": " + Edition.describe(context, e));
            return;
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                progress.installing(update);
            }
        });
        TvLink.get(context).install(apk, new TvLink.Callback() {
            @Override
            public void done(final String error) {
                worker.execute(new Runnable() {
                    @Override
                    public void run() {
                        apk.delete();
                        if (error != null) {
                            finish(progress, update.name + ": " + error);
                        } else {
                            next(context, updates, index + 1, progress);
                        }
                    }
                });
            }
        });
    }

    private static void finish(final Progress progress, final String error) {
        main.post(new Runnable() {
            @Override
            public void run() {
                progress.done(error);
            }
        });
    }

    private static void download(Context context, final Update update, File target, final Progress progress)
            throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        HttpURLConnection connection = Edition.open(context, update.file);
        if (connection == null) {
            throw new IOException("הקובץ כבר לא שם. בדוק שוב אם יש עדכון.");
        }
        long total = 0;
        try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[64 * 1024];
            int shown = -1;
            int n;
            while ((n = in.read(buffer)) > 0) {
                total += n;
                if (total > update.size) {
                    break;
                }
                out.write(buffer, 0, n);
                digest.update(buffer, 0, n);
                final int percent = (int) (total * 100 / update.size);
                if (percent / 5 != shown) {
                    shown = percent / 5;
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            progress.downloading(update, percent);
                        }
                    });
                }
            }
        } finally {
            connection.disconnect();
        }
        if (total != update.size || !hex(digest.digest()).equalsIgnoreCase(update.sha256)) {
            throw new IOException("הקובץ שירד לא תואם לרשימה, ולכן לא הותקן. אם גרסה חדשה יצאה ממש עכשיו, נסה שוב בעוד כמה דקות.");
        }
    }

    static String hex(byte[] bytes) {
        StringBuilder hex = new StringBuilder();
        for (byte b : bytes) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    private static void verify(Context context, Update update, File apk) throws IOException {
        PackageManager pm = context.getPackageManager();
        PackageInfo info = pm.getPackageArchiveInfo(apk.getPath(), signingFlag());
        try {
            PackageInfo own = pm.getPackageInfo(context.getPackageName(), signingFlag());
            if (info == null || !update.packageName.equals(info.packageName) || version(info) != update.versionCode
                    || signers(own).isEmpty() || !signers(own).equals(signers(info))) {
                throw new IOException("הקובץ לא נחתם במפתח שלנו, ולכן לא הותקן.");
            }
        } catch (PackageManager.NameNotFoundException e) {
            throw new IOException(e);
        }
    }

    private static int signingFlag() {
        // Android 9 and 10 read the certificates of a file only when they are asked for in the old way.
        return PackageManager.GET_SIGNATURES
                | (Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : 0);
    }

    private static Set<Signature> signers(PackageInfo info) {
        Signature[] signers = Build.VERSION.SDK_INT < 28 ? info.signatures
                : info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
        return signers == null ? new HashSet<Signature>() : new HashSet<>(Arrays.asList(signers));
    }

    static long version(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    private static byte[] read(Context context, String file) throws IOException {
        HttpURLConnection connection = Edition.open(context, file);
        if (connection == null) {
            return null;
        }
        try (InputStream in = connection.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0 && out.size() <= MAX_LIST) {
                out.write(buffer, 0, n);
            }
            if (out.size() > MAX_LIST) {
                throw new IOException("רשימת העדכונים ארוכה מדי.");
            }
            return out.toByteArray();
        } finally {
            connection.disconnect();
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("updates", Context.MODE_PRIVATE);
    }

    private Updates() {}
}
