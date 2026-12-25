package io.github.nirtv.home;

import android.os.IBinder;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Runs through app_process as the shell user, which holds the HDMI_CEC permission that an
 * ordinary app cannot get. Reads one command per line and answers "ok" or "err ...".
 */
public final class CecMain {
    private static final int DEVICE_PLAYBACK = 4;

    public static void main(String[] args) throws Exception {
        System.out.println("ready");
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        String line;
        while ((line = in.readLine()) != null) {
            try {
                if (line.trim().equals("report")) {
                    System.out.println(TvLink.REPORT + report());
                    continue;
                }
                if (line.trim().equals("memory")) {
                    System.out.println(TvLink.REPORT + Usage.summary(output("dumpsys", "-t", "50", "meminfo")));
                    continue;
                }
                if (line.trim().equals("packages")) {
                    System.out.println(TvLink.REPORT + Lighten.makers(output("pm", "list", "packages", "-s", "-e")));
                    continue;
                }
                run(line.trim().split(" "));
                System.out.println("ok");
            } catch (InvocationTargetException e) {
                System.out.println("err " + e.getCause());
            } catch (Exception e) {
                System.out.println("err " + e);
            }
        }
        System.exit(0);
    }

    private static void run(String[] command) throws Exception {
        switch (command[0]) {
            case "hello":
                break;
            case "check":
                service();
                break;
            case "key":
                int key = Integer.parseInt(command[1]);
                sendKey(key, true);
                sendKey(key, false);
                break;
            case "stream":
                Class.forName("android.hardware.hdmi.IHdmiControlService")
                        .getMethod("askRemoteDeviceToBecomeActiveSource", int.class)
                        .invoke(service(), Integer.parseInt(command[1]));
                break;
            case "register":
                // Turning CEC off and on makes the box ask for a place on the HDMI network again.
                shell("cmd hdmi_control cec_setting set hdmi_cec_enabled 0; sleep 2;"
                        + " cmd hdmi_control cec_setting set hdmi_cec_enabled 1 || exit 1; sleep 5;"
                        + " cmd hdmi_control onetouchplay; sleep 1");
                break;
            case "show":
                // Brings the TV back to this box.
                Process p = new ProcessBuilder("cmd", "hdmi_control", "onetouchplay")
                        .redirectErrorStream(true).redirectOutput(new java.io.File("/dev/null")).start();
                if (p.waitFor() != 0) {
                    throw new IllegalStateException("onetouchplay failed");
                }
                break;
            case "home":
                if (command[1].equals("default")) {
                    shell(OriginalHome.BE_DEFAULT);
                    break;
                }
                if (!command[1].equals("mine") && !OriginalHome.isKnown(command[2])) {
                    throw new IllegalArgumentException("not a known home screen: " + command[2]);
                }
                if (command[1].equals("off")) {
                    checkWifi(command[2]);
                }
                shell(command[1].equals("mine") ? OriginalHome.TO_MINE : homeScript(command[1], command[2]));
                break;
            case "close":
                if (!command[1].matches("[\\w.]+") || command[1].startsWith("io.github.nirtv.")) {
                    throw new IllegalArgumentException(command[1]);
                }
                shell("am force-stop --user 0 " + command[1]);
                break;
            case "stop":
                stop(Arrays.asList(command[1].split(",")));
                break;
            case "light":
                shell(command[1].equals("again") ? Lighten.again(command[2])
                        : Lighten.script(command[1].equals("on"), command[2]));
                break;
            case "remove":
            case "restore":
                shell(Lighten.removal(command[0].equals("remove"), command[1]));
                break;
            case "service":
                shell(ButtonService.RECONNECT);
                break;
            case "awake":
                keepAwake(service("power", "android.os.IPowerManager"), command[1]);
                break;
            case "trust":
                // Android forgets an approval that was not used for a week, such as after a holiday, and then the
                // Google home, the turned-off apps and the remote's keys would wait for a computer or a "yes".
                shell("settings put global adb_allowed_connection_time 0");
                break;
            case "reboot":
                // Android writes down only after a while which apps are off.
                shell("sleep 15; sync; svc power reboot || reboot");
                break;
            case "install":
                shell(installScript(Long.parseLong(command[1]), command[2]));
                break;
            default:
                throw new IllegalArgumentException(command[0]);
        }
    }

    private static void stop(List<String> apps) throws Exception {
        Set<String> playing = OnDemand.playing(output("dumpsys", "media_session"));
        if (!Collections.disjoint(playing, apps)) {
            // The box may just be going to sleep, which takes a moment to pause a film.
            Thread.sleep(6000);
            playing = OnDemand.playing(output("dumpsys", "media_session"));
        }
        String script = OnDemand.script(apps, playing);
        if (script != null) {
            shell(script);
        }
    }

    private static void checkWifi(String home) throws Exception {
        WifiOwners owners = OriginalHome.wifiOwners(home);
        for (String line : output("dumpsys", "wifi")) {
            owners.line(line);
        }
        boolean onWifi = false;
        for (String line : output("cmd", "wifi", "status")) {
            onWifi |= line.contains("is connected to");
        }
        String obstacle = OriginalHome.obstacle(owners, onWifi);
        if (obstacle != null) {
            shell(OriginalHome.leaveOn(home));
            throw new IllegalStateException(obstacle);
        }
    }

    private static List<String> output(String... command) throws Exception {
        Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
        BufferedReader out = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
        List<String> lines = new ArrayList<>();
        String line;
        while ((line = out.readLine()) != null) {
            lines.add(line);
        }
        p.waitFor();
        return lines;
    }

    private static String homeScript(String to, String home) {
        switch (to) {
            case "original":
                return OriginalHome.toOriginal(home);
            case "back":
                return OriginalHome.giveBack(home);
            case "visit":
                return OriginalHome.visit(home);
            case "off":
                return OriginalHome.turnOff(home);
            default:
                throw new IllegalArgumentException(to);
        }
    }

    /**
     * Minutes after the box is turned off, Low Power Standby cuts the network of every app that its
     * policy does not exempt. Adds one app to the policy and leaves the rest of it as it is.
     */
    static void keepAwake(Object power, String app) throws Exception {
        Class<?> api = Class.forName("android.os.IPowerManager");
        Object policy = api.getMethod("getLowPowerStandbyPolicy").invoke(power);
        if (policy == null) {
            return; // This box does not have it.
        }
        List<String> exempt = exempt(policy);
        if (exempt.contains(app)) {
            return;
        }
        exempt.add(app);
        policy.getClass().getField("exemptPackages").set(policy, exempt);
        api.getMethod("setLowPowerStandbyPolicy", policy.getClass()).invoke(power, policy);
        // The system can be set to ignore any policy but its own, and then says nothing.
        if (!exempt(api.getMethod("getLowPowerStandbyPolicy").invoke(power)).contains(app)) {
            throw new IllegalStateException("policy not accepted");
        }
    }

    private static List<String> exempt(Object policy) throws Exception {
        List<String> exempt = new ArrayList<>();
        List<?> now = policy == null ? null : (List<?>) policy.getClass().getField("exemptPackages").get(policy);
        if (now != null) {
            for (Object app : now) {
                exempt.add((String) app);
            }
        }
        return exempt;
    }

    /**
     * The package service is not allowed to touch a file in the app's folder, not even one that is
     * already open: the call then ends in "Failed transaction". So it gets a copy in the shell's own
     * folder, and if that does not work, the contents through a pipe.
     */
    static String installScript(long size, String apk) {
        String copy = "/data/local/tmp/nirtv-update.apk";
        return "cp '" + apk + "' " + copy + " && pm install -r " + copy + "; result=$?; rm -f " + copy + ";"
                + " [ $result = 0 ] || cat '" + apk + "' | pm install -r -S " + size;
    }

    private static CecReport report() throws Exception {
        // The key is sent in the background, and a TV that refuses it needs a moment to say so.
        Thread.sleep(1000);
        Process p = new ProcessBuilder("dumpsys", "hdmi_control").redirectErrorStream(true).start();
        BufferedReader out = new BufferedReader(new InputStreamReader(p.getInputStream()));
        CecReport report = new CecReport();
        String line;
        while ((line = out.readLine()) != null) {
            report.line(line);
        }
        return report;
    }

    private static void shell(String script) throws Exception {
        Process p = new ProcessBuilder("sh", "-c", script).redirectErrorStream(true).start();
        BufferedReader out = new BufferedReader(new InputStreamReader(p.getInputStream()));
        String last = "";
        String refused = "";
        String line;
        while ((line = out.readLine()) != null) {
            last = line;
            if (line.contains("SecurityException")) {
                refused = " (" + line.trim() + ")";
            }
        }
        if (p.waitFor() != 0) {
            throw new IllegalStateException(last.contains("SecurityException") ? last : last + refused);
        }
    }

    private static Object service() throws Exception {
        return service("hdmi_control", "android.hardware.hdmi.IHdmiControlService");
    }

    private static Object service(String name, String api) throws Exception {
        IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class).invoke(null, name);
        if (binder == null) {
            throw new IllegalStateException("no " + name + " service");
        }
        return Class.forName(api + "$Stub")
                .getMethod("asInterface", IBinder.class).invoke(null, binder);
    }

    private static void sendKey(int key, boolean pressed) throws Exception {
        Class.forName("android.hardware.hdmi.IHdmiControlService")
                .getMethod("sendKeyEvent", int.class, int.class, boolean.class)
                .invoke(service(), DEVICE_PLAYBACK, key, pressed);
    }
}
