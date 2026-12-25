package io.github.nirtv.home;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the output of "dumpsys wifi", one line at a time, to find the saved networks that Android
 * would delete together with an app: those that the app itself created.
 */
final class WifiOwners {
    private static final String LIST = "WifiConfigManager - Configured networks ";
    private static final Pattern NETWORK = Pattern.compile("\\bID: -?\\d+ SSID: \"?(.*?)\"? PROVIDER-NAME: ");
    private static final Pattern CREATOR = Pattern.compile("\\bcuid=(\\d+)(?: cname=(\\S+))?");
    private static final int SYSTEM = 1000;

    private final List<String> apps;
    private final List<String> networks = new ArrayList<>();
    private boolean inList;
    private boolean found;
    private String network = "";

    WifiOwners(String... apps) {
        this.apps = Arrays.asList(apps);
    }

    void line(String line) {
        // Only this list: elsewhere there are records of networks that are already gone.
        if (line.contains(LIST)) {
            inList = line.contains("Begin");
            found |= inList;
            return;
        }
        if (!inList) {
            return;
        }
        Matcher name = NETWORK.matcher(line);
        if (name.find()) {
            network = name.group(1);
        }
        Matcher creator = CREATOR.matcher(line);
        while (creator.find()) {
            // Without a name Android goes by the number, which does not say here which app it is.
            boolean theirs = creator.group(2) == null ? !creator.group(1).equals(String.valueOf(SYSTEM))
                    : apps.contains(creator.group(2));
            if (theirs && !networks.contains(network)) {
                networks.add(network);
            }
        }
    }

    /** Whether the output had the list at all. */
    boolean isKnown() {
        return found;
    }

    List<String> networks() {
        return networks;
    }
}
