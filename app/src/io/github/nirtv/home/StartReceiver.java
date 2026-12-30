package io.github.nirtv.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The device started. What was turned off on trial has to come back also when another home screen shows. */
public final class StartReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            HomeWatch.started(context);
            PhoneService.startIfOn(context);
        }
    }
}
