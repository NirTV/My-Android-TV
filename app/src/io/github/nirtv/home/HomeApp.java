package io.github.nirtv.home;

import android.app.Activity;
import android.app.Application;
import android.content.res.Configuration;
import android.os.Bundle;
import java.util.Locale;

public final class HomeApp extends Application implements Application.ActivityLifecycleCallbacks {
    @Override
    public void onCreate() {
        super.onCreate();
        CrashGuard.watch(this);
        HomeWatch.start(this);
        registerActivityLifecycleCallbacks(this);
        speakHebrew();
    }

    /** All words here are Hebrew, so the names of days and months are too, whatever the language of the device. */
    private static void speakHebrew() {
        Locale.setDefault(new Locale("he", "IL"));
    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        speakHebrew();
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle state) {
        speakHebrew();
    }

    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityResumed(Activity activity) {}
    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
