package io.github.nirtv.home;

/** An app that has a place on the home screen even before it is installed. */
final class Shortcut {
    /** Raised whenever shortcuts are added, so that an update shows the new ones once. */
    static final int VERSION = 4;

    /** Not put on the home screen, and taken off once. It can still be chosen when it is installed. */
    static final int PAUSED = 0;

    static final Shortcut[] ALL = {
        new Shortcut("com.phlox.tvwebbrowser", "דפדפן", 3, true),
        new Shortcut("com.stremio.one", "Stremio", 2, true),
        new Shortcut("com.netflix.ninja", "Netflix", 2, true),
        new Shortcut("com.google.android.youtube.tv", "YouTube", 2, true),
        new Shortcut("tv.freetv.androidtv", "Free TV", 2, true),
        new Shortcut("com.keshet.mako.VODAndroidTV", "ערוץ 12", 2, true),
        new Shortcut("com.applicaster.il.ch1", "כאן 11", 2, true),
        new Shortcut("com.disney.disneyplus", "Disney+\u200e", 2, true),
        new Shortcut("com.amazon.amazonvideo.livingroom", "Prime Video", 2, true),
        new Shortcut("com.apple.atve.androidtv.appletv", "Apple TV", 2, true),
        new Shortcut("com.spotify.tv.android", "Spotify", 2, true),
    };

    final String packageName;
    final String label;
    /** The {@link #VERSION} that added it, or {@link #PAUSED}. */
    final int since;
    /** Whether it can be installed from Google Play. When it cannot, it is hidden while missing. */
    final boolean onPlay;

    private Shortcut(String packageName, String label, int since, boolean onPlay) {
        this.packageName = packageName;
        this.label = label;
        this.since = since;
        this.onPlay = onPlay;
    }

    static Shortcut find(String packageName) {
        for (Shortcut s : ALL) {
            if (s.packageName.equals(packageName)) {
                return s;
            }
        }
        return null;
    }
}
