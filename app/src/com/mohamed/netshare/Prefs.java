package com.mohamed.netshare;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class Prefs {
    private static final String NAME = "netshare";

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    static boolean neverOff(Context c) { return sp(c).getBoolean("never_off", false); }
    static void setNeverOff(Context c, boolean v) { sp(c).edit().putBoolean("never_off", v).apply(); }

    static String ssid(Context c) { return sp(c).getString("ssid", "AndroidAP"); }
    static void setSsid(Context c, String v) { sp(c).edit().putString("ssid", v).apply(); }

    static String pass(Context c) { return sp(c).getString("pass", ""); }
    static void setPass(Context c, String v) { sp(c).edit().putString("pass", v).apply(); }

    static long capBytes(Context c) { return sp(c).getLong("cap_bytes", 0L); }
    static void setCapBytes(Context c, long v) { sp(c).edit().putLong("cap_bytes", v).apply(); }

    static int timerMin(Context c) { return sp(c).getInt("timer_min", 0); }
    static void setTimerMin(Context c, int v) { sp(c).edit().putInt("timer_min", v).apply(); }

    static boolean sessionActive(Context c) { return sp(c).getBoolean("session_active", false); }
    static void setSessionActive(Context c, boolean v) { sp(c).edit().putBoolean("session_active", v).apply(); }

    static long sessionBase(Context c) { return sp(c).getLong("session_base", 0L); }
    static void setSessionBase(Context c, long v) { sp(c).edit().putLong("session_base", v).apply(); }

    static long sessionStart(Context c) { return sp(c).getLong("session_start", 0L); }
    static void setSessionStart(Context c, long v) { sp(c).edit().putLong("session_start", v).apply(); }

    static boolean wasOn(Context c) { return sp(c).getBoolean("was_on", false); }
    static void setWasOn(Context c, boolean v) { sp(c).edit().putBoolean("was_on", v).apply(); }

    static boolean userStopped(Context c) { return sp(c).getBoolean("user_stopped", false); }
    static void setUserStopped(Context c, boolean v) { sp(c).edit().putBoolean("user_stopped", v).apply(); }

    static String log(Context c) { return sp(c).getString("log", ""); }

    static void addLog(Context c, String line) {
        String stamp = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String old = log(c);
        String next = stamp + "  " + line + "\n" + old;
        if (next.length() > 4000) next = next.substring(0, 4000);
        sp(c).edit().putString("log", next).apply();
    }

    static void clearLog(Context c) { sp(c).edit().putString("log", "").apply(); }
}
