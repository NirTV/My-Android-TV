package io.github.nirtv.home;

import android.content.Context;
import android.content.SharedPreferences;

/** One way of asking the TV for another input. TVs differ in which of them they obey. */
final class InputWay {
    /** The TV shows a menu, so the remote's arrows go to it. */
    static final String MENU = "menu";
    /** The TV simply moves to another input. */
    static final String MOVES = "moves";

    /** A line for CecMain: "key 178", "stream 8192" for the HDMI socket with that address, or {@link TvInputs#WAY}. */
    final String command;
    final String result;

    InputWay(String command, String result) {
        this.command = command;
        this.result = result;
    }

    /** Goes to one fixed input, so a second press is better used for coming back. */
    boolean isFixed() {
        return command.startsWith("stream ");
    }

    /** Over the home network, with a list of the inputs on this box's own screen. */
    boolean isNetwork() {
        return command.equals(TvInputs.WAY);
    }

    /**
     * Everything worth trying, the most fitting first.
     *
     * @param own the box's own address on the HDMI network, 0 when unknown
     */
    static String[] commands(int own) {
        String[] all = new String[own >> 12 >= 1 && own >> 12 <= 4 ? 7 : 8];
        int n = 0;
        all[n++] = "key " + ButtonLogic.KEY_TV_INPUT;
        for (int port = 1; port <= 4; port++) {
            if (own >> 12 != port) {
                all[n++] = "stream " + (port << 12);
            }
        }
        all[n++] = "key 176"; // the TV's settings menu
        all[n++] = "key 3"; // its main menu
        all[n] = "key 256"; // its contents menu
        return all;
    }

    /** The way that was seen to work on this TV, or null before that. */
    static InputWay saved(Context context) {
        SharedPreferences prefs = ButtonService.prefs(context);
        String command = prefs.getString("way", "");
        return command.isEmpty() ? null : new InputWay(command, prefs.getString("result", MENU));
    }

    void save(Context context) {
        ButtonService.prefs(context).edit().putString("way", command).putString("result", result).apply();
    }
}
