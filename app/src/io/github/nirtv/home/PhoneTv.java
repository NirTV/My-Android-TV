package io.github.nirtv.home;

/** What the phone can ask of the device. Free of Android types, so that the server can be tested alone. */
interface PhoneTv {
    final class App {
        final String id;
        final String name;

        App(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    /** The device's name on the home network. */
    String name();

    /** Its address on the home network, or null. */
    String address();

    boolean isOn();

    /** Gets ready for presses, because a phone has opened the remote. */
    void warm();

    /** This and all below return null when it worked, otherwise what to tell the person. */
    String press(String key);

    String open(String app);

    String type(String text);

    /** The apps that the home screen shows, in its order. */
    App[] apps();

    /** Another number whenever {@link #apps} may give something else. */
    long changes();

    /** @return a PNG, or null when there is no such app */
    byte[] icon(String app);

    /** @return null when there is no such file */
    byte[] asset(String name);
}
