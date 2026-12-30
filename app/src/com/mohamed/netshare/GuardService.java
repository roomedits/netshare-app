package com.mohamed.netshare;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

public class GuardService extends Service {

    public static final String ACTION_START = "com.mohamed.netshare.action.START";
    public static final String ACTION_STOP = "com.mohamed.netshare.action.STOP";

    private static final String CH_GUARD = "guard";
    private static final String CH_ALERT = "alert";
    private static final int ID_GUARD = 1001;

    private final Handler h = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifiLock;
    private boolean running = false;
    private boolean capAlerted = false;
    private boolean timerAlerted = false;
    private long alertSeq = 5000;

    public static void start(Context c) {
        Intent i = new Intent(c, GuardService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    public static void stop(Context c) {
        Intent i = new Intent(c, GuardService.class).setAction(ACTION_STOP);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private final Runnable loop = new Runnable() {
        @Override public void run() {
            try { tick(); } catch (Throwable ignored) { }
            if (running) h.postDelayed(this, 3000);
        }
    };

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();

        ensureChannels();
        startForeground(ID_GUARD, guardNotification(0L, false));

        if (ACTION_STOP.equals(action)) {
            Prefs.addLog(this, "قفلت المراقبة");
            Prefs.setSessionActive(this, false);
            shutdown();
            return START_NOT_STICKY;
        }

        acquireLocks();
        if (!Prefs.sessionActive(this)) {
            Prefs.setSessionActive(this, true);
            Prefs.setSessionBase(this, HotspotUtils.totalBytes());
            Prefs.setSessionStart(this, System.currentTimeMillis());
            capAlerted = false;
            timerAlerted = false;
            Prefs.addLog(this, "جلسة جديدة · العدّاد من الصفر");
        }
        running = true;
        h.removeCallbacks(loop);
        h.post(loop);
        return START_STICKY;
    }

    private void shutdown() {
        running = false;
        h.removeCallbacks(loop);
        releaseLocks();
        stopForeground(true);
        stopSelf();
    }

    private void acquireLocks() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && wake == null) {
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "netshare:guard");
                wake.setReferenceCounted(false);
            }
            if (wake != null && !wake.isHeld()) wake.acquire();
        } catch (Throwable ignored) { }
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null && wifiLock == null) {
                wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "netshare:wifi");
                wifiLock.setReferenceCounted(false);
            }
            if (wifiLock != null && !wifiLock.isHeld()) wifiLock.acquire();
        } catch (Throwable ignored) { }
    }

    private void releaseLocks() {
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (Throwable ignored) { }
        try { if (wifiLock != null && wifiLock.isHeld()) wifiLock.release(); } catch (Throwable ignored) { }
        wake = null;
        wifiLock = null;
    }

    private void tick() {
        boolean on = HotspotUtils.isHotspotOn();
        boolean wasOn = Prefs.wasOn(this);
        Prefs.setWasOn(this, on);

        long total = HotspotUtils.totalBytes();
        long used = total - Prefs.sessionBase(this);
        if (used < 0) used = 0;

        updateGuardNotification(used, on);

        // session boundary: hotspot came back after being off for more than a minute
        if (!wasOn && on) {
            long offSince = Prefs.sp(this).getLong("off_since", 0L);
            if (offSince > 0 && System.currentTimeMillis() - offSince > 60000L) {
                Prefs.setSessionBase(this, HotspotUtils.totalBytes());
                Prefs.setSessionStart(this, System.currentTimeMillis());
                capAlerted = false;
                timerAlerted = false;
                Prefs.addLog(this, "جلسة جديدة — العدّاد رجع من الصفر");
            }
            Prefs.sp(this).edit().putLong("off_since", 0L).apply();
        }
        if (wasOn && !on) {
            Prefs.sp(this).edit().putLong("off_since", System.currentTimeMillis()).apply();
        }

        long suppressUntil = Prefs.sp(this).getLong("suppress_until", 0L);
        boolean suppressed = System.currentTimeMillis() < suppressUntil;

        // 1) the hotspot went away on its own
        if (wasOn && !on && !suppressed && Prefs.neverOff(this)) {
            Prefs.addLog(this, "النقطة اتقفلت لوحدها");
            int r = HotspotUtils.tryTether(this, true);
            boolean back = HotspotUtils.isHotspotOn();
            if (back) {
                Prefs.addLog(this, "رجّعتها برمجيًا · نجحت");
            } else if (r == HotspotUtils.R_NO_PERMISSION) {
                Prefs.addLog(this, "النظام رفض التشغيل التلقائي (صلاحية نظام) · إشعار اتقرع");
                alert("النقطة قفلت", "أندرويد مش بيسمح للتطبيق يشغّل النقطة لوحده. دوس الزرار وارجّعها في ثانية.");
            } else {
                Prefs.addLog(this, "محاولة التشغيل فشلت · إشعار اتقرع");
                alert("النقطة قفلت", "حاولت أشغّلها ومش راضية. دوس الزرار وارجّعها.");
            }
        }

        // 2) data cap
        long cap = Prefs.capBytes(this);
        if (cap > 0 && used >= cap && on && !capAlerted) {
            capAlerted = true;
            Prefs.addLog(this, "وصلت السقف (" + HotspotUtils.fmtBytes(cap) + ")");
            int r = HotspotUtils.tryTether(this, false);
            if (r != HotspotUtils.R_OK || HotspotUtils.isHotspotOn()) {
                alert("وصلت سقف الداتا", "السقف " + HotspotUtils.fmtBytes(cap) + " ووصلته. اقفل النقطة من اللوحة.");
            }
        }
        if (cap > 0 && used < cap) capAlerted = false;

        // 3) timer
        int minutes = Prefs.timerMin(this);
        long start = Prefs.sp(this).getLong("timer_start", 0L);
        if (minutes > 0 && start > 0) {
            long elapsedMin = (System.currentTimeMillis() - start) / 60000L;
            if (elapsedMin >= minutes && on && !timerAlerted) {
                timerAlerted = true;
                Prefs.addLog(this, "خلص التايمر (" + minutes + " دقيقة)");
                int r = HotspotUtils.tryTether(this, false);
                if (r != HotspotUtils.R_OK || HotspotUtils.isHotspotOn()) {
                    alert("خلص وقت المشاركة", "عدّى " + minutes + " دقيقة. اقفل النقطة من اللوحة.");
                }
            }
        }
    }

    private void ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationChannel guard = new NotificationChannel(CH_GUARD, "مراقبة النقطة", NotificationManager.IMPORTANCE_LOW);
        guard.setDescription("بيبان طول ما المراقبة شغالة");
        guard.setShowBadge(false);
        nm.createNotificationChannel(guard);

        NotificationChannel alert = new NotificationChannel(CH_ALERT, "تنبيهات النقطة", NotificationManager.IMPORTANCE_HIGH);
        alert.setDescription("إشعار بصوت لما النقطة تقفل");
        alert.enableVibration(true);
        alert.setVibrationPattern(new long[]{0, 800, 250, 800, 250, 800});
        alert.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
        alert.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(alert);
    }

    private PendingIntent openApp() {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification guardNotification(long used, boolean on) {
        String title = on ? "النقطة شغالة" : "النقطة مقفولة · بتراقب";
        String body = on ? ("الداتا: " + HotspotUtils.fmtBytes(used)) : "مستني ترجع تشتغل";
        Notification.Builder b = new Notification.Builder(this, CH_GUARD)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(body)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openApp());
        return b.build();
    }

    private void updateGuardNotification(long used, boolean on) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(ID_GUARD, guardNotification(used, on));
        } catch (Throwable ignored) { }
    }

    private void alert(String title, String body) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;

            Intent act = new Intent(this, ActionReceiver.class).setAction(ActionReceiver.ACTION_RESTORE);
            PendingIntent restore = PendingIntent.getBroadcast(this, 2, act, PendingIntent.FLAG_UPDATE_CURRENT);

            Notification.Builder b = new Notification.Builder(this, CH_ALERT)
                    .setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(new Notification.BigTextStyle().bigText(body))
                    .setPriority(Notification.PRIORITY_MAX)
                    .setCategory(Notification.CATEGORY_ALARM)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setAutoCancel(true)
                    .setDefaults(Notification.DEFAULT_VIBRATE)
                    .setContentIntent(openApp())
                    .addAction(new Notification.Action.Builder(null, "رجّع النقطة حالًا", restore).build());
            nm.notify((int) (alertSeq++), b.build());
        } catch (Throwable ignored) { }
    }

    @Override
    public void onDestroy() {
        running = false;
        h.removeCallbacks(loop);
        releaseLocks();
        super.onDestroy();
    }
}
