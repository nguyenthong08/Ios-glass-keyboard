package com.liquidglass.keyboard;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class SettingsActivity extends Activity {

    public static final String PREFS_NAME = "ios_glass_prefs";
    public static final String KEY_GLASS_ALPHA = "glass_alpha";
    public static final String KEY_SOUND = "sound_enabled";
    public static final String KEY_HAPTIC = "haptic_enabled";
    private static final int REQ_FONT = 101;

    private TextView fontStatusView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        float d = getResources().getDisplayMetrics().density;
        int pad = Math.round(20 * d);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(18, 20, 26));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("iOS Liquid Glass Keyboard");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22f);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Tùy chỉnh giao diện kính lỏng, âm thanh & font iPhone");
        sub.setTextColor(Color.rgb(160, 170, 190));
        sub.setTextSize(13.5f);
        sub.setPadding(0, Math.round(4 * d), 0, Math.round(18 * d));
        root.addView(sub);

        // 1. Glass opacity slider
        int savedAlpha = prefs.getInt(KEY_GLASS_ALPHA, 215);
        TextView alphaLabel = new TextView(this);
        alphaLabel.setText("Độ đậm kính lỏng: " + Math.round((savedAlpha / 255f) * 100) + "%");
        alphaLabel.setTextColor(Color.WHITE);
        alphaLabel.setTextSize(15f);
        root.addView(alphaLabel);

        SeekBar alphaBar = new SeekBar(this);
        alphaBar.setMax(100);
        alphaBar.setProgress(Math.max(0, Math.min(100, Math.round(((savedAlpha - 140) / 110f) * 100))));
        alphaBar.setPadding(0, Math.round(8 * d), 0, Math.round(16 * d));
        alphaBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int alpha = 140 + Math.round((progress / 100f) * 110);
                alphaLabel.setText("Độ đậm kính lỏng: " + Math.round((alpha / 255f) * 100) + "%");
                prefs.edit().putInt(KEY_GLASS_ALPHA, alpha).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        root.addView(alphaBar);

        // 2. Sound switch
        Switch soundSwitch = new Switch(this);
        soundSwitch.setText("Âm thanh gõ phím");
        soundSwitch.setTextColor(Color.WHITE);
        soundSwitch.setTextSize(15.5f);
        soundSwitch.setChecked(prefs.getBoolean(KEY_SOUND, true));
        soundSwitch.setPadding(0, Math.round(10 * d), 0, Math.round(10 * d));
        soundSwitch.setOnCheckedChangeListener((btn, checked) ->
                prefs.edit().putBoolean(KEY_SOUND, checked).apply());
        root.addView(soundSwitch);

        // 3. Haptic switch
        Switch hapticSwitch = new Switch(this);
        hapticSwitch.setText("Rung nhẹ khi chạm phím");
        hapticSwitch.setTextColor(Color.WHITE);
        hapticSwitch.setTextSize(15.5f);
        hapticSwitch.setChecked(prefs.getBoolean(KEY_HAPTIC, false));
        hapticSwitch.setPadding(0, Math.round(10 * d), 0, Math.round(18 * d));
        hapticSwitch.setOnCheckedChangeListener((btn, checked) ->
                prefs.edit().putBoolean(KEY_HAPTIC, checked).apply());
        root.addView(hapticSwitch);

        // 4. Custom SF Pro font picker
        fontStatusView = new TextView(this);
        updateFontStatus();
        fontStatusView.setTextColor(Color.rgb(140, 200, 255));
        fontStatusView.setTextSize(13.5f);
        fontStatusView.setPadding(0, 0, 0, Math.round(8 * d));
        root.addView(fontStatusView);

        Button pickFontBtn = new Button(this);
        pickFontBtn.setText("Chọn file font SF Pro (.ttf) từ máy");
        pickFontBtn.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_FONT);
        });
        root.addView(pickFontBtn);

        Button resetFontBtn = new Button(this);
        resetFontBtn.setText("Dùng font mặc định hệ thống");
        resetFontBtn.setOnClickListener(v -> {
            File f = new File(getFilesDir(), "custom_font.ttf");
            if (f.exists()) f.delete();
            updateFontStatus();
            Toast.makeText(this, "Đã khôi phục font mặc định", Toast.LENGTH_SHORT).show();
        });
        root.addView(resetFontBtn);

        Button imeSettingsBtn = new Button(this);
        imeSettingsBtn.setText("Mở Cài đặt bật Bàn phím Android");
        imeSettingsBtn.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        root.addView(imeSettingsBtn);

        setContentView(scroll);
    }

    private void updateFontStatus() {
        File f = new File(getFilesDir(), "custom_font.ttf");
        fontStatusView.setText(f.exists()
                ? "Font hiện tại: Đã cài font tùy chỉnh (SF Pro)"
                : "Font hiện tại: Mặc định tinh chỉnh kiểu iOS");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FONT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            File dest = new File(getFilesDir(), "custom_font.ttf");
            try (InputStream is = getContentResolver().openInputStream(uri);
                 FileOutputStream fos = new FileOutputStream(dest)) {
                if (is == null) return;
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) > 0) {
                    fos.write(buf, 0, n);
                }
                updateFontStatus();
                Toast.makeText(this, "Đã cài font mới! Mở lại bàn phím để áp dụng.", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Không đọc được file font", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
