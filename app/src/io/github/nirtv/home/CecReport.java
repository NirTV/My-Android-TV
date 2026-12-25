package io.github.nirtv.home;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the system's HDMI-CEC log says about the last key that was sent to the TV. */
final class CecReport {
    private static final Pattern OWN =
            Pattern.compile("mDeviceInfo:.*logical_address: 0x([0-9A-Fa-f]{2}).*physical_address: 0x([0-9A-Fa-f]{4})");
    private static final Pattern SENT =
            Pattern.compile("\\[S\\].*<User Control Pressed>.*\\(([A-Z, ]+)\\)\\s*$");
    private static final Pattern REFUSED =
            Pattern.compile("\\[R\\].*<Feature Abort> 0[0-9A-Fa-f]:00:44:([0-9A-Fa-f]{2})");

    /** The box's own address on the HDMI network, 0 when unknown. */
    int own;
    /** The number the box got on the HDMI network, 0 when it has none and so is not registered. */
    int number;
    /** ACK when the TV received it, "-" when nothing was sent, otherwise what went wrong. */
    String sent = "-";
    /** The TV's reason for refusing, "-" when it did not refuse. */
    String refused = "-";

    void line(String line) {
        Matcher m = OWN.matcher(line);
        if (m.find()) {
            number = Integer.parseInt(m.group(1), 16);
            own = Integer.parseInt(m.group(2), 16);
        }
        m = SENT.matcher(line);
        if (m.find()) {
            String[] tries = m.group(1).split(", ");
            sent = tries[tries.length - 1];
            refused = "-";
        }
        m = REFUSED.matcher(line);
        if (m.find()) {
            refused = m.group(1);
        }
    }

    boolean received() {
        return sent.equals("ACK");
    }

    @Override
    public String toString() {
        return own + " " + number + " " + sent + " " + refused;
    }

    static CecReport parse(String text) {
        CecReport report = new CecReport();
        String[] parts = text.split(" ");
        report.own = Integer.parseInt(parts[0]);
        report.number = Integer.parseInt(parts[1]);
        report.sent = parts[2];
        report.refused = parts[3];
        return report;
    }
}
