package io.github.nirtv.home;

import android.os.IBinder;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Presses keys for {@link PhoneLink}. Runs through app_process as the shell user, as Android's own "input" command
 * does, but stays, because starting it for each press would take a second. Reads one command per line and answers
 * "ok" or "err ...".
 */
public final class PhoneMain {
    /** Do not wait for the app in front to handle the key. */
    private static final int ASYNC = 0;
    /** Until Android calls it a long press, and then a little more. */
    private static final int LONG_MS = 500;
    private static final int LONGER_MS = 200;

    private final Object input;
    private final Method inject;

    /** @param input an android.hardware.input.IInputManager */
    PhoneMain(Object input) throws ReflectiveOperationException {
        this.input = input;
        inject = Class.forName("android.hardware.input.IInputManager")
                .getMethod("injectInputEvent", InputEvent.class, int.class);
    }

    public static void main(String[] args) throws Exception {
        IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class).invoke(null, "input");
        PhoneMain keys = new PhoneMain(Class.forName("android.hardware.input.IInputManager$Stub")
                .getMethod("asInterface", IBinder.class).invoke(null, binder));
        System.out.println("ready");
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        String line;
        while ((line = in.readLine()) != null) {
            System.out.println(keys.answer(line.trim()));
        }
        System.exit(0);
    }

    String answer(String line) {
        try {
            run(line.split(" "));
            return "ok";
        } catch (InvocationTargetException e) {
            return "err " + e.getCause();
        } catch (Exception e) {
            return "err " + e;
        }
    }

    private void run(String[] command) throws Exception {
        switch (command[0]) {
            case "hello":
                break;
            case "key":
                press(Integer.parseInt(command[1]), 0);
                break;
            case "hold":
                hold(Integer.parseInt(command[1]));
                break;
            case "text":
                type(new String(Base64.getDecoder().decode(command[1]), StandardCharsets.US_ASCII));
                break;
            case "start":
                start(command[1]);
                break;
            default:
                throw new IllegalArgumentException(command[0]);
        }
    }

    private void press(int key, int meta) throws Exception {
        long now = SystemClock.uptimeMillis();
        send(now, KeyEvent.ACTION_DOWN, key, 0, meta, 0);
        send(now, KeyEvent.ACTION_UP, key, 0, meta, 0);
    }

    private void hold(int key) throws Exception {
        long down = SystemClock.uptimeMillis();
        send(down, KeyEvent.ACTION_DOWN, key, 0, 0, 0);
        try {
            Thread.sleep(LONG_MS);
            send(down, KeyEvent.ACTION_DOWN, key, 1, 0, KeyEvent.FLAG_LONG_PRESS);
            Thread.sleep(LONGER_MS);
        } finally {
            send(down, KeyEvent.ACTION_UP, key, 0, 0, 0);
        }
    }

    private void type(String text) throws Exception {
        KeyEvent[] events = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray());
        if (events == null) {
            throw new IllegalArgumentException("no keys for this text");
        }
        for (KeyEvent event : events) {
            send(SystemClock.uptimeMillis(), event.getAction(), event.getKeyCode(), 0, event.getMetaState(), 0);
        }
    }

    private void send(long down, int action, int key, int repeat, int meta, int flags) throws Exception {
        KeyEvent event = new KeyEvent(down, SystemClock.uptimeMillis(), action, key, repeat, meta,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags, InputDevice.SOURCE_KEYBOARD);
        if (!(Boolean) inject.invoke(input, event, ASYNC)) {
            throw new IllegalStateException("the key was not accepted");
        }
    }

    private static void start(String component) throws Exception {
        int exit = new ProcessBuilder("am", "start", "--user", "0", "-a", "android.intent.action.MAIN",
                "-c", "android.intent.category.LEANBACK_LAUNCHER", "-n", component)
                .redirectErrorStream(true).redirectOutput(new File("/dev/null")).start().waitFor();
        if (exit != 0) {
            throw new IllegalStateException("am start: " + exit);
        }
    }
}
