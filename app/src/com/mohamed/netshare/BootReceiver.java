package com.mohamed.netshare;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Prefs.neverOff(context)) {
            Prefs.addLog(context, "التليفون اتفتح · المراقبة رجعت");
            GuardService.start(context);
        }
    }
}
