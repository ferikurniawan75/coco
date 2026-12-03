package com.feri.coco;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_CAPTURE = 1;

    private EditText etLoop, etThr;
    private TextView tvInfo;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Auto CoC");
        title.setTextSize(24);
        root.addView(title);

        tvInfo = new TextView(this);
        tvInfo.setTextSize(14);
        root.addView(tvInfo);

        root.addView(button("1. Izinkan tampil di atas aplikasi lain", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            }
        }));
        root.addView(button("2. Aktifkan Aksesibilitas (Auto CoC)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        }));

        etLoop = number("Jeda antar putaran (detik)", Flow.intPref(this, "loop", 10));
        root.addView(label("Jeda antar putaran (detik)"));
        root.addView(etLoop);
        etThr = number("Toleransi gambar", Flow.intPref(this, "thr", 22));
        root.addView(label("Toleransi pengenalan gambar (kecil = ketat, 22 = bawaan)"));
        root.addView(etThr);

        root.addView(button("3. Mulai (tampilkan panel di game)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                start();
            }
        }));
        root.addView(button("Hentikan", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, BotService.class));
                Toast.makeText(MainActivity.this, "Dihentikan", Toast.LENGTH_SHORT).show();
            }
        }));

        TextView help = new TextView(this);
        help.setTextSize(13);
        help.setText("\nCara pakai:\n"
                + "1. Buka Clash of Clans (mode landscape), lalu panel Auto CoC muncul.\n"
                + "2. Pilih nomor Tugas (◀ ▶). Satu tugas = satu rangkaian langkah, misalnya Tugas 1 kumpulkan resource.\n"
                + "3. Tekan Pair, ketuk objek yang mau dikenali, pilih jenis langkahnya. Lalu lakukan aksi itu di game, dan Pair lagi untuk langkah berikutnya.\n"
                + "4. Tekan Jalan. Semua tugas yang berisi dijalankan berurutan, lalu diulang.\n"
                + "5. Gunakan akun cadangan: bot melanggar aturan game dan akun bisa diblokir.");
        root.addView(help);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
    }

    @Override
    protected void onResume() {
        super.onResume();
        StringBuilder sb = new StringBuilder();
        sb.append(Settings.canDrawOverlays(this) ? "✔ Overlay aktif\n" : "✘ Overlay belum diizinkan\n");
        sb.append(TapService.inst != null ? "✔ Aksesibilitas aktif\n" : "✘ Aksesibilitas belum aktif\n");
        sb.append(BotService.inst != null ? "✔ Panel berjalan\n" : "• Panel belum berjalan\n");
        sb.append("Langkah per tugas: ");
        for (int i = 0; i < Flow.SLOTS; i++) sb.append(Flow.load(this, i).size()).append(i < Flow.SLOTS - 1 ? " / " : "");
        tvInfo.setText(sb.toString());
    }

    private TextView label(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(13);
        v.setPadding(0, 16, 0, 0);
        return v;
    }

    private EditText number(String hint, int val) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setText(String.valueOf(val));
        e.setHint(hint);
        return e;
    }

    private Button button(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private int intOf(EditText e, int def, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(e.getText().toString().trim())));
        } catch (NumberFormatException x) {
            return def;
        }
    }

    private void start() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izinkan tampil di atas aplikasi lain dulu", Toast.LENGTH_LONG).show();
            return;
        }
        if (TapService.inst == null) {
            Toast.makeText(this, "Aktifkan Aksesibilitas Auto CoC dulu", Toast.LENGTH_LONG).show();
            return;
        }
        Flow.setIntPref(this, "loop", intOf(etLoop, 10, 0, 3600));
        Flow.setIntPref(this, "thr", intOf(etThr, 22, 5, 80));
        MediaProjectionManager m = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(m.createScreenCaptureIntent(), REQ_CAPTURE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_CAPTURE && res == RESULT_OK && data != null) {
            Intent i = new Intent(this, BotService.class).putExtra("rc", res).putExtra("data", data);
            startForegroundService(i);
            Toast.makeText(this, "Buka Clash of Clans. Panel Auto CoC ada di layar.", Toast.LENGTH_LONG).show();
            moveTaskToBack(true);
        }
    }
}
