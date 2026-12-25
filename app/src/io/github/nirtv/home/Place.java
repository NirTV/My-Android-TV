package io.github.nirtv.home;

import android.content.Context;

/** The cities to choose from. They come with the app, so that looking for one tells nobody anything. */
final class Place {
    static final Place[] ALL = {
        new Place("jerusalem", "ירושלים", "IL", 31.8, 35.2), new Place("telaviv", "תל אביב", "IL", 32.1, 34.8),
        new Place("haifa", "חיפה", "IL", 32.8, 35.0), new Place("rishon", "ראשון לציון", "IL", 32.0, 34.8),
        new Place("petahtikva", "פתח תקווה", "IL", 32.1, 34.9), new Place("ashdod", "אשדוד", "IL", 31.8, 34.6),
        new Place("ashkelon", "אשקלון", "IL", 31.7, 34.6), new Place("netanya", "נתניה", "IL", 32.3, 34.9),
        new Place("beersheba", "באר שבע", "IL", 31.3, 34.8), new Place("hadera", "חדרה", "IL", 32.4, 34.9),
        new Place("modiin", "מודיעין", "IL", 31.9, 35.0), new Place("rehovot", "רחובות", "IL", 31.9, 34.8),
        new Place("nazareth", "נצרת", "IL", 32.7, 35.3), new Place("afula", "עפולה", "IL", 32.6, 35.3),
        new Place("tiberias", "טבריה", "IL", 32.8, 35.5), new Place("nahariya", "נהריה", "IL", 33.0, 35.1),
        new Place("karmiel", "כרמיאל", "IL", 32.9, 35.3), new Place("kiryatshmona", "קריית שמונה", "IL", 33.2, 35.6),
        new Place("ariel", "אריאל", "IL", 32.1, 35.2), new Place("deadsea", "ים המלח", "IL", 31.2, 35.4),
        new Place("eilat", "אילת", "IL", 29.6, 34.9),
        new Place("london", "לונדון", "GB", 51.5, -0.1), new Place("paris", "פריז", "FR", 48.9, 2.4),
        new Place("berlin", "ברלין", "DE", 52.5, 13.4), new Place("amsterdam", "אמסטרדם", "NL", 52.4, 4.9),
        new Place("madrid", "מדריד", "ES", 40.4, -3.7), new Place("rome", "רומא", "IT", 41.9, 12.5),
        new Place("vienna", "וינה", "AT", 48.2, 16.4), new Place("athens", "אתונה", "GR", 38.0, 23.7),
        new Place("kyiv", "קייב", "UA", 50.5, 30.5), new Place("newyork", "ניו יורק", "US", 40.7, -74.0),
        new Place("miami", "מיאמי", "US", 25.8, -80.2), new Place("chicago", "שיקגו", "US", 41.9, -87.6),
        new Place("losangeles", "לוס אנג'לס", "US", 34.1, -118.2), new Place("toronto", "טורונטו", "CA", 43.7, -79.4),
        new Place("sydney", "סידני", "AU", -33.9, 151.2),
    };

    final String id;
    final String name;
    /** Two letters, ISO 3166-1. */
    final String country;
    /** Rounded to about ten kilometres, which is all that the weather needs to know. */
    final double latitude;
    final double longitude;

    private Place(String id, String name, String country, double latitude, double longitude) {
        this.id = id;
        this.name = name;
        this.country = country;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    /** The chosen one, null before there is one. */
    static Place chosen(Context context) {
        String id = Widget.prefs(context).getString("place", null);
        for (Place place : ALL) {
            if (place.id.equals(id)) {
                return place;
            }
        }
        return null;
    }
}
