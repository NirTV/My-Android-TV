package io.github.nirtv.home;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Which app the person uses now. Asked only before apps are closed, so that it is not one of them. */
final class InUse {
    private static final Pattern FRONT = Pattern.compile("ResumedActivity[:=]\\s*ActivityRecord\\{\\S+ u\\d+ ([\\w.]+)/");

    /** @param activities what "dumpsys activity activities" says. While the device sleeps, nothing is in use. */
    static Set<String> read(List<String> power, List<String> activities) {
        Set<String> apps = new HashSet<>();
        for (String line : power) {
            if (line.trim().equals("mWakefulness=Asleep") || line.trim().equals("mWakefulness=Dozing")) {
                return apps;
            }
        }
        for (String line : activities) {
            Matcher front = FRONT.matcher(line);
            if (front.find()) {
                apps.add(front.group(1));
            }
        }
        return apps;
    }

    private InUse() {}
}
