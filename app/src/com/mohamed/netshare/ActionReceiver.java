package com.mohamed.netshare;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ActionReceiver extends BroadcastReceiver {

    public static final String ACTION_RESTORE = "com.mohamed.netshare.action.RESTORE";

    @Override
    public void onReceive(Context context, Intent intent) {
        HotspotUtils.tryTether(context, true);
        boolean on = HotspotUtils.isHotspotOn();
        if (on) {
            Prefs.addLog(context, "رجّعتها من زرار الإشعار");
        } else {
            Prefs.addLog(context, "الزرار محتاج ضغطة منك في اللوحة · بفتحها");
            HotspotUtils.openHotspotUi(context);
        }
    }
}
