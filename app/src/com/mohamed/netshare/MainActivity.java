package com.mohamed.netshare;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.text.InputType;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private final Handler h = new Handler(Looper.getMainLooper());
    private Button btnMain, btnSettings;
    private TextView tvMini, tvCredit;
    private ValueAnimator creditAnim;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        btnMain = findViewById(R.id.btnMain);
        btnSettings = findViewById(R.id.btnSettings);
        tvMini = findViewById(R.id.tvMini);
        tvCredit = findViewById(R.id.tvCredit);

        btnMain.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onBigTap(); }
        });
        btnSettings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });

        startCreditAnimation();

        if (HotspotUtils.isHotspotOn() || (Prefs.neverOff(this) && Prefs.sessionActive(this))) {
            GuardService.start(this);
        }
    }

    @Override protected void onResume() { super.onResume(); h.removeCallbacks(tick); h.post(tick); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }
    @Override protected void onDestroy() { super.onDestroy(); if (creditAnim != null) creditAnim.cancel(); }

    /**
     * First run asks for the network name and password once, then goes straight to the
     * phone's hotspot screen. Every tap after that is one tap, no questions.
     */
    private void onBigTap() {
        boolean known = Prefs.sp(this).getBoolean("setup_done", false)
                || Prefs.sp(this).contains("ssid");
        if (!known) {
            askSetup();
            return;
        }
        doToggle();
    }

    private void askSetup() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);

        final EditText etName = new EditText(this);
        etName.setHint("اسم الشبكة");
        etName.setText(Prefs.ssid(this));
        box.addView(etName);

        final EditText etPass = new EditText(this);
        etPass.setHint("الباسورد");
        etPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        etPass.setText(Prefs.pass(this));
        box.addView(etPass);

        new AlertDialog.Builder(this)
                .setTitle("اسم الشبكة والباسورد")
                .setMessage("هيتحفظوا مرة واحدة، وبعد كده الدوسة توديك على صفحة النقطة على طول.")
                .setView(box)
                .setPositiveButton("حفظ وتشغيل", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String name = etName.getText().toString().trim();
                        if (name.length() == 0) name = "AndroidNet";
                        Prefs.setSsid(MainActivity.this, name);
                        Prefs.setPass(MainActivity.this, etPass.getText().toString().trim());
                        Prefs.sp(MainActivity.this).edit().putBoolean("setup_done", true).apply();
                        doToggle();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /**
     * One tap: try to flip the hotspot ourselves. When the system refuses (it gives that
     * permission to system apps only), go straight to the phone's own hotspot screen so the
     * next tap there is all that is left. No dialog in between.
     */
    private void doToggle() {
        boolean on = HotspotUtils.isHotspotOn();
        boolean opened;

        if (on) {
            Prefs.sp(this).edit().putLong("suppress_until", System.currentTimeMillis() + 90000L).apply();
            HotspotUtils.tryTether(this, false);
            if (HotspotUtils.isHotspotOn()) {
                opened = HotspotUtils.openHotspotUi(this);
            } else {
                opened = true;
            }
        } else {
            Prefs.sp(this).edit().putLong("suppress_until", 0L).apply();
            HotspotUtils.tryTether(this, true);
            if (HotspotUtils.isHotspotOn()) {
                opened = true;
            } else {
                opened = HotspotUtils.openHotspotUi(this);
            }
            GuardService.start(this);
        }

        if (!opened) {
            Toast.makeText(this,
                    "مقدرتش أفتح صفحة النقطة على تليفونك. افتحها بإيدك: الإعدادات ← الشبكة والإنترنت ← نقطة اتصال Wi-Fi.",
                    Toast.LENGTH_LONG).show();
        }
        h.postDelayed(new Runnable() { @Override public void run() { refresh(); } }, 900);
    }

    private void refresh() {
        boolean on = HotspotUtils.isHotspotOn();
        long used = HotspotUtils.totalBytes() - Prefs.sessionBase(this);
        if (used < 0) used = 0;

        btnMain.setText(on ? "اقفل النقطة" : "شغّل النقطة");
        btnMain.setBackgroundResource(on ? R.drawable.btn_circle : R.drawable.btn_circle_off);
        btnMain.setTextColor(on ? 0xFF04121A : 0xFFE8F6FF);

        if (on) {
            tvMini.setText("شغالة · " + HotspotUtils.fmtBytes(used) + " · " + Prefs.ssid(this));
        } else {
            tvMini.setText("مقفولة · دوسة واحدة تشغّل");
        }
    }

    private void startCreditAnimation() {
        creditAnim = ValueAnimator.ofFloat(0f, 1f);
        creditAnim.setDuration(5200);
        creditAnim.setRepeatCount(ValueAnimator.INFINITE);
        creditAnim.setRepeatMode(ValueAnimator.RESTART);
        creditAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                float v = (Float) a.getAnimatedValue();
                int col = Color.HSVToColor(new float[]{(v * 360f) % 360f, 0.85f, 1f});
                tvCredit.setTextColor(col);
                tvCredit.setShadowLayer(20f, 0f, 0f, col);
            }
        });
        creditAnim.start();
    }
}
