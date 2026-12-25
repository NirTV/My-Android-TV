package io.github.nirtv.home;

import android.content.Context;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.List;

/** What may differ between builds of this app. */
final class Edition {
    /** Whether the sport widget is there. It waits for a source that may be used by an app for everyone. */
    static final boolean SPORT = false;

    /** The newest release. It is public, so the app sends no key and says nothing about the device. */
    static String releases = "https://github.com/NirTV/My-Android-TV/releases/latest/download/";

    /** Whether the icon of the phone remote shows before that app is installed. */
    static final boolean PHONE_ALWAYS = false;

    /** Apps that are chosen in advance to run only when opened: none, the person chooses. */
    static List<String> onDemand() {
        return Collections.emptyList();
    }

    static boolean hasUpdates(Context context) {
        return true;
    }

    /** @throws IOException with words for the person when it is not there. Null when there is nothing new. */
    static HttpURLConnection open(Context context, String file) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(releases + file).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        connection.setUseCaches(false);
        connection.setRequestProperty("User-Agent", "NirTV");
        int code = connection.getResponseCode();
        if (code == 200) {
            return connection;
        }
        connection.disconnect();
        if (code == 404) {
            return null; // No release yet.
        }
        throw new IOException(code == 403 || code == 429 ? "GitHub לא מאשר כרגע את ההורדה. נסה שוב מאוחר יותר."
                : "GitHub ענה " + code + ".");
    }

    static String describe(Context context, IOException e) {
        return e instanceof java.net.UnknownHostException || e instanceof java.net.SocketException
                || e instanceof java.net.SocketTimeoutException || e instanceof javax.net.ssl.SSLException
                ? "אין חיבור ל-GitHub. בדוק שהאינטרנט עובד ונסה שוב." : String.valueOf(e.getMessage());
    }

    private Edition() {}
}
