package com.mohamed.netshare;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.PowerManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class SettingsActivity extends Activity {

    private final Handler h = new Handler(Looper.getMainLooper());
    private int ticks = 0;

    private TextView tvStatus, tvStateHint, tvUsed, tvSession, tvCapState, tvTimerState,
            tvDevices, tvLog, tvCredit, tvQrHint;
    private Button btnToggle, btnAutoOff, btnGenQr, btnRefresh, btnSetCap, btnSetTimer, btnBattery;
    private Switch swNever;
    private EditText etSsid, etPass, etCap, etTimer;
    private ImageView ivQr;
    private ValueAnimator creditAnim;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            if (++ticks % 4 == 0) refreshDevices();
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        tvStatus = findViewById(R.id.tvStatus);
        tvStateHint = findViewById(R.id.tvStateHint);
        tvUsed = findViewById(R.id.tvUsed);
        tvSession = findViewById(R.id.tvSession);
        tvCapState = findViewById(R.id.tvCapState);
        tvTimerState = findViewById(R.id.tvTimerState);
        tvDevices = findViewById(R.id.tvDevices);
        tvLog = findViewById(R.id.tvLog);
        tvCredit = findViewById(R.id.tvCredit);
        tvQrHint = findViewById(R.id.tvQrHint);
        btnToggle = findViewById(R.id.btnToggle);
        btnAutoOff = findViewById(R.id.btnAutoOff);
        btnGenQr = findViewById(R.id.btnGenQr);
        btnRefresh = findViewById(R.id.btnRefresh);
        btnSetCap = findViewById(R.id.btnSetCap);
        btnSetTimer = findViewById(R.id.btnSetTimer);
        btnBattery = findViewById(R.id.btnBattery);
        swNever = findViewById(R.id.swNever);
        etSsid = findViewById(R.id.etSsid);
        etPass = findViewById(R.id.etPass);
        etCap = findViewById(R.id.etCap);
        etTimer = findViewById(R.id.etTimer);
        ivQr = findViewById(R.id.ivQr);

        etSsid.setText(Prefs.ssid(this));
        etPass.setText(Prefs.pass(this));
        long cap = Prefs.capBytes(this);
        if (cap > 0) etCap.setText(String.valueOf(cap / (1024 * 1024)));
        int tm = Prefs.timerMin(this);
        if (tm > 0) etTimer.setText(String.valueOf(tm));
        swNever.setChecked(Prefs.neverOff(this));

        wire();
        startCreditAnimation();
        generateQr();
        refreshDevices();

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        }
        if (HotspotUtils.isHotspotOn() || (Prefs.neverOff(this) && Prefs.sessionActive(this))) {
            GuardService.start(this);
        }
    }

    @Override protected void onResume() { super.onResume(); h.removeCallbacks(tick); h.post(tick); }

    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }

    @Override protected void onDestroy() { super.onDestroy(); if (creditAnim != null) creditAnim.cancel(); }

    private void wire() {
        btnToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleHotspot(); }
        });

        swNever.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.setNeverOff(SettingsActivity.this, checked);
                if (checked) {
                    GuardService.start(SettingsActivity.this);
                    boolean ok = HotspotUtils.tryDisableAutoOff(SettingsActivity.this);
                    Prefs.addLog(SettingsActivity.this, ok
                            ? "حاولت ألغي الإيقاف التلقائي من النظام"
                            : "النظام مش سامح ألغي الإيقاف التلقائي · من الإعدادات");
                    Toast.makeText(SettingsActivity.this,
                            "المراقبة شغالة. البطارية هتتسحب أكتر وهي شغالة، لأن التليفون مش بينام.",
                            Toast.LENGTH_LONG).show();
                } else {
                    GuardService.stop(SettingsActivity.this);
                    Toast.makeText(SettingsActivity.this, "المراقبة وقفت.", Toast.LENGTH_SHORT).show();
                }
                refresh();
            }
        });

        btnAutoOff.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(SettingsActivity.this,
                        "في الصفحة اللي هتفتح: دوس على «نقطة اتصال Wi-Fi» وبعدين شيل علامة «إيقاف النقطة تلقائيًا» لو موجودة. مرة واحدة بس.",
                        Toast.LENGTH_LONG).show();
                HotspotUtils.openHotspotUi(SettingsActivity.this);
            }
        });

        btnBattery.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { batteryExempt(); }
        });

        btnGenQr.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { generateQr(); }
        });

        btnRefresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { refreshDevices(); }
        });

        btnSetCap.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String raw = etCap.getText().toString().trim();
                if (raw.length() == 0) {
                    Prefs.setCapBytes(SettingsActivity.this, 0L);
                    Toast.makeText(SettingsActivity.this, "شلت السقف.", Toast.LENGTH_SHORT).show();
                } else {
                    try {
                        long mb = Long.parseLong(raw);
                        Prefs.setCapBytes(SettingsActivity.this, mb * 1024L * 1024L);
                        Toast.makeText(SettingsActivity.this, "السقف: " + mb + " ميجا.", Toast.LENGTH_SHORT).show();
                    } catch (Throwable t) {
                        Toast.makeText(SettingsActivity.this, "اكتب رقم صحيح.", Toast.LENGTH_SHORT).show();
                    }
                }
                refresh();
            }
        });

        btnSetTimer.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String raw = etTimer.getText().toString().trim();
                if (raw.length() == 0) {
                    Prefs.setTimerMin(SettingsActivity.this, 0);
                    Toast.makeText(SettingsActivity.this, "شلت التايمر.", Toast.LENGTH_SHORT).show();
                } else {
                    try {
                        int m = Integer.parseInt(raw);
                        Prefs.setTimerMin(SettingsActivity.this, m);
                        Prefs.sp(SettingsActivity.this).edit()
                                .putLong("timer_start", System.currentTimeMillis()).apply();
                        Toast.makeText(SettingsActivity.this, "هيقفل بعد " + m + " دقيقة.", Toast.LENGTH_SHORT).show();
                    } catch (Throwable t) {
                        Toast.makeText(SettingsActivity.this, "اكتب رقم صحيح.", Toast.LENGTH_SHORT).show();
                    }
                }
                refresh();
            }
        });
    }

    private void batteryExempt() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
            Toast.makeText(this,
                    "النظام مسموح له يسيب الخدمة شغالة. لو لسه بيقفلها، افتح إعدادات realme وخلّي «التشغيل التلقائي» للتطبيق مسموح.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable ignored) { }
        }
        Toast.makeText(this,
                "وافق على السماح. وبعدها من إعدادات realme خلّي «التشغيل التلقائي» للتطبيق مسموح، وإلا النظام هيقفل الخدمة.",
                Toast.LENGTH_LONG).show();
    }

    private void toggleHotspot() {
        boolean on = HotspotUtils.isHotspotOn();
        if (on) {
            Prefs.sp(this).edit().putLong("suppress_until", System.currentTimeMillis() + 90000L).apply();
            int r = HotspotUtils.tryTether(this, false);
            if (r != HotspotUtils.R_OK) {
                Toast.makeText(this,
                        "تليفونك مش بيسمح لتطبيق عادي يقفل النقطة لوحده. فتحتلك اللوحة · دوس عليها.",
                        Toast.LENGTH_LONG).show();
                HotspotUtils.openHotspotUi(this);
            }
        } else {
            Prefs.sp(this).edit().putLong("suppress_until", 0L).apply();
            int r = HotspotUtils.tryTether(this, true);
            if (r == HotspotUtils.R_OK && HotspotUtils.isHotspotOn()) {
                GuardService.start(this);
            } else {
                Toast.makeText(this,
                        "أندرويد بيدي تشغيل النقطة لتطبيقات النظام بس. فتحتلك لوحة النت · دوس على النقطة وهتشتغل.",
                        Toast.LENGTH_LONG).show();
                HotspotUtils.openHotspotUi(this);
                GuardService.start(this);
            }
        }
        h.postDelayed(new Runnable() { @Override public void run() { refresh(); } }, 900);
    }

    private void generateQr() {
        String ssid = etSsid.getText().toString().trim();
        if (ssid.length() == 0) ssid = "AndroidAP";
        String pass = etPass.getText().toString().trim();
        Prefs.setSsid(this, ssid);
        Prefs.setPass(this, pass);

        String payload = HotspotUtils.wifiQrPayload(ssid, pass);
        Bitmap bmp = QrHelper.make(payload, 640);
        if (bmp == null) {
            ivQr.setImageBitmap(null);
            tvQrHint.setText("مقدرتش أعمل الكود. اكتب اسم الشبكة والباسورد تاني.");
            return;
        }
        ivQr.setImageBitmap(bmp);
        tvQrHint.setText(payload);
    }

    private void refreshDevices() {
        if (!HotspotUtils.isHotspotOn()) {
            tvDevices.setText("النقطة مقفولة · مفيش أجهزة.");
            return;
        }
        List<String[]> list = HotspotUtils.connectedDevices();
        if (list.isEmpty()) {
            tvDevices.setText("مفيش جهاز ظاهر في القايمة دلوقتي.\nلو في جهاز متصل فعلًا، تليفونك بيخفي القايمة عن التطبيقات العادية · دي حاجة من النظام مش من التطبيق.");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (String[] row : list) {
            sb.append("• ").append(row[0]).append("    ").append(row[1]).append("\n");
        }
        tvDevices.setText(sb.toString().trim());
    }

    private void refresh() {
        boolean on = HotspotUtils.isHotspotOn();
        String ip = HotspotUtils.hotspotIp();
        boolean never = Prefs.neverOff(this);

        tvStatus.setText(on ? "النقطة شغالة" : "النقطة مقفولة");
        tvStatus.setTextColor(on ? 0xFF00E5FF : 0xFFFF8A65);

        if (on) {
            tvStateHint.setText("عنوان المشاركة: " + ip + (never ? "  ·  المراقبة شغالة" : "  ·  المراقبة مقفولة"));
        } else {
            tvStateHint.setText(never
                    ? "المراقبة شغالة · أول ما النقطة تشتغل هتفضل وراها"
                    : "شغّلها الأول، وبعدين فعّل «متقفلش أبداً» لو عايزها تفضل");
        }
        btnToggle.setText(on ? "اقفل النقطة" : "شغّل النقطة");

        long used = HotspotUtils.totalBytes() - Prefs.sessionBase(this);
        if (used < 0) used = 0;
        tvUsed.setText(HotspotUtils.fmtBytes(used));

        long start = Prefs.sessionStart(this);
        if (start > 0) {
            String t = new SimpleDateFormat("HH:mm", Locale.US).format(new Date(start));
            tvSession.setText("الجلسة بدأت " + t + "  ·  مدة " + HotspotUtils.fmtDuration(System.currentTimeMillis() - start)
                    + "  ·  " + (Prefs.sessionActive(this) ? "العدّاد شغال" : "العدّاد واقف"));
        } else {
            tvSession.setText("مفيش جلسة لسه · العدّاد بيبدأ أول ما المراقبة تشتغل.");
        }

        long cap = Prefs.capBytes(this);
        tvCapState.setText(cap > 0
                ? ("السقف: " + HotspotUtils.fmtBytes(cap) + (used >= cap ? "  ·  وصلته" : "  ·  باقي " + HotspotUtils.fmtBytes(cap - used)))
                : "مفيش سقف متحدد.");

        int tm = Prefs.timerMin(this);
        long tstart = Prefs.sp(this).getLong("timer_start", 0L);
        if (tm > 0 && tstart > 0) {
            long left = tm * 60000L - (System.currentTimeMillis() - tstart);
            tvTimerState.setText(left > 0
                    ? ("هيقفل بعد " + HotspotUtils.fmtDuration(left))
                    : "خلص التايمر · المفروض النقطة تكون قفلت.");
        } else {
            tvTimerState.setText("مفيش تايمر.");
        }

        String log = Prefs.log(this);
        tvLog.setText(log == null || log.length() == 0 ? "مفيش أحداث لسه." : log);
    }

    private void startCreditAnimation() {
        creditAnim = ValueAnimator.ofFloat(0f, 1f);
        creditAnim.setDuration(5200);
        creditAnim.setRepeatCount(ValueAnimator.INFINITE);
        creditAnim.setRepeatMode(ValueAnimator.RESTART);
        creditAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                float v = (Float) a.getAnimatedValue();
                float hue = (v * 360f) % 360f;
                int col = Color.HSVToColor(new float[]{hue, 0.85f, 1f});
                tvCredit.setTextColor(col);
                tvCredit.setShadowLayer(20f, 0f, 0f, col);
            }
        });
        creditAnim.start();
    }
}
