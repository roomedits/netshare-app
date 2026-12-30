package com.mohamed.netshare;

import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.FileReader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.lang.reflect.Method;

public class HotspotUtils {

    public static final int R_OK = 0;
    public static final int R_NO_PERMISSION = 1;
    public static final int R_FAILED = 2;

    private static boolean isApName(String n) {
        return n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("softap")
                || n.startsWith("wlan1") || n.startsWith("rndis") || n.startsWith("bt-pan");
    }

    /** IPv4 address of the sharing interface, or null when nothing is being shared. */
    public static String hotspotIp() {
        try {
            Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
            if (all == null) return null;
            while (all.hasMoreElements()) {
                NetworkInterface ni = all.nextElement();
                if (!ni.isUp()) continue;
                String name = ni.getName() == null ? "" : ni.getName().toLowerCase(Locale.US);
                if (!isApName(name)) continue;
                List<InterfaceAddress> addrs = ni.getInterfaceAddresses();
                if (addrs == null) continue;
                for (InterfaceAddress ia : addrs) {
                    InetAddress a = ia.getAddress();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static boolean isHotspotOn() {
        return hotspotIp() != null;
    }

    public static String hotspotInterface() {
        try {
            Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
            if (all == null) return null;
            while (all.hasMoreElements()) {
                NetworkInterface ni = all.nextElement();
                if (!ni.isUp()) continue;
                String name = ni.getName() == null ? "" : ni.getName().toLowerCase(Locale.US);
                if (!isApName(name)) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    if (ia.getAddress() instanceof Inet4Address && !ia.getAddress().isLoopbackAddress()) {
                        return name;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Subnet prefix such as "192.168.43." or null. */
    public static String subnetPrefix() {
        String ip = hotspotIp();
        if (ip == null) return null;
        int cut = ip.lastIndexOf('.');
        return cut > 0 ? ip.substring(0, cut + 1) : null;
    }

    /**
     * Devices seen on the sharing interface, read from the kernel ARP table.
     * Returns rows of {ip, mac}. Empty list means nothing readable right now.
     */
    public static List<String[]> connectedDevices() {
        List<String[]> out = new ArrayList<>();
        String iface = hotspotInterface();
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/net/arp"));
            String line;
            boolean first = true;
            while ((line = br.readLine()) != null) {
                if (first) { first = false; continue; }
                String[] f = line.trim().split("\\s+");
                if (f.length < 6) continue;
                String ip = f[0];
                String flags = f[2];
                String mac = f[3];
                String dev = f[5];
                if ("00:00:00:00:00:00".equals(mac)) continue;
                if (!flags.toLowerCase(Locale.US).contains("0x2")) continue;
                if (iface != null && !dev.equalsIgnoreCase(iface)) continue;
                if (iface == null && !isApName(dev.toLowerCase(Locale.US))) continue;
                out.add(new String[]{ip, mac});
            }
        } catch (Throwable ignored) {
        } finally {
            if (br != null) try { br.close(); } catch (Throwable ignored) { }
        }
        return out;
    }

    public static long totalBytes() {
        long rx = TrafficStats.getTotalRxBytes();
        long tx = TrafficStats.getTotalTxBytes();
        if (rx < 0 || tx < 0) return 0L;
        return rx + tx;
    }

    /**
     * Ask the system to start or stop Wi-Fi tethering.
     *
     * The public SDK has no API for this: startTethering/stopTethering are @SystemApi and
     * guarded by TETHER_PRIVILEGED, which only system apps hold. They are reached through
     * reflection, and on Android 9+ the non-SDK interface filter usually blocks them, so a
     * normal app gets R_NO_PERMISSION. Starting is never invoked even when the method is
     * visible, because its callback type cannot be built without the hidden class and a null
     * callback would crash later. Nothing here pretends the hotspot can be created by a
     * normal app; the caller falls back to opening the system panel.
     */
    public static int tryTether(Context c, boolean on) {
        if (Build.VERSION.SDK_INT < 26) return R_NO_PERMISSION;
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return R_FAILED;
        try {
            if (on) {
                ConnectivityManager.class.getMethod("startTethering", int.class, boolean.class,
                        Class.forName("android.net.ConnectivityManager$OnStartTetheringCallback"),
                        Handler.class);
                return R_NO_PERMISSION;
            }
            java.lang.reflect.Method stop = ConnectivityManager.class.getMethod("stopTethering", int.class);
            stop.invoke(cm, 0);
            return R_OK;
        } catch (SecurityException se) {
            return R_NO_PERMISSION;
        } catch (NoSuchMethodException nsme) {
            return R_NO_PERMISSION;
        } catch (Throwable t) {
            return R_NO_PERMISSION;
        }
    }

    /** Best-effort write of the system hotspot auto-off setting. Needs WRITE_SETTINGS. */
    public static boolean tryDisableAutoOff(Context c) {
        try {
            if (!Settings.System.canWrite(c)) return false;
            android.content.ContentResolver cr = c.getContentResolver();
            boolean touched = false;
            try { Settings.System.putInt(cr, "hotspot_auto_off_timeout", 0); touched = true; } catch (Throwable ignored) { }
            try { Settings.Secure.putInt(cr, "hotspot_auto_off", 0); touched = true; } catch (Throwable ignored) { }
            try { Settings.Global.putInt(cr, "hotspot_auto_off_timeout", 0); touched = true; } catch (Throwable ignored) { }
            return touched;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Open the phone's own hotspot screen. OEM builds name these screens differently,
     * so try each one in turn and only give up when none of them resolves.
     * Returns true when a screen was actually opened.
     */
    public static boolean openHotspotUi(Context c) {
        String[] actions = new String[]{
                "android.settings.TETHER_SETTINGS",
                "android.settings.TETHER_PROVISIONING",
                Settings.ACTION_WIRELESS_SETTINGS,
                Settings.ACTION_SETTINGS
        };
        for (String action : actions) {
            try {
                Intent intent = new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (c.getPackageManager().resolveActivity(intent, 0) == null) continue;
                c.startActivity(intent);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    public static String fmtBytes(long b) {
        if (b < 1024) return b + " بايت";
        double kb = b / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.0f كيلو", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.1f ميجا", mb);
        return String.format(Locale.US, "%.2f جيجا", mb / 1024.0);
    }

    public static String fmtDuration(long ms) {
        long s = ms / 1000;
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, sec);
        return String.format(Locale.US, "%02d:%02d", m, sec);
    }

    public static String wifiQrPayload(String ssid, String pass) {
        String s = esc(ssid);
        if (pass == null || pass.length() == 0) {
            return "WIFI:T:nopass;S:" + s + ";;";
        }
        return "WIFI:T:WPA;S:" + s + ";P:" + esc(pass) + ";;";
    }

    private static String esc(String v) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length(); i++) {
            char ch = v.charAt(i);
            if (ch == '\\' || ch == ';' || ch == ',' || ch == ':' || ch == '"') b.append('\\');
            b.append(ch);
        }
        return b.toString();
    }
}
