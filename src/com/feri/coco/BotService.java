package com.feri.coco;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;

/** Holds the screen capture, the floating panel (pairing) and the run loop. */
public class BotService extends Service {

    private static final int TPL = 64; // template size in pixels

    static volatile BotService inst;

    private WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Frame frame;
    private LinearLayout panel;
    private WindowManager.LayoutParams panelLp;
    private TextView tvStatus, tvSlot;
    private Button bRun;
    private View pickRoot;
    private int slot = 0;
    private volatile boolean running = false;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startFg();
        if (frame == null) {
            Intent data = intent.getParcelableExtra("data");
            int rc = intent.getIntExtra("rc", 0);
            MediaProjectionManager m = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            MediaProjection mp = data == null ? null : m.getMediaProjection(rc, data);
            if (mp == null) {
                stopSelf();
                return START_NOT_STICKY;
            }
            frame = new Frame(this, mp);
            wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            buildPanel();
            inst = this;
        }
        return START_NOT_STICKY;
    }

    private void startFg() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("coco", "Auto CoC", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "coco")
                .setContentTitle("Auto CoC aktif")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(1, n);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private Button btn(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setOnClickListener(l);
        return b;
    }

    private GradientDrawable bg() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xE6101820);
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), 0x66FFFFFF);
        return g;
    }

    private int curW() {
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return dm.widthPixels;
    }

    private int curH() {
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return dm.heightPixels;
    }

    private void status(final String s) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (tvStatus != null) tvStatus.setText(s);
            }
        });
    }

    private void updateSlotLabel() {
        if (tvSlot != null) tvSlot.setText("Tugas " + (slot + 1) + " (" + Flow.load(this, slot).size() + ")");
    }

    // ---------------------------------------------------------------- panel

    private void buildPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(10), dp(8), dp(10), dp(8));
        panel.setBackground(bg());

        tvStatus = new TextView(this);
        tvStatus.setTextColor(Color.WHITE);
        tvStatus.setTextSize(12);
        tvStatus.setText("Siap. Seret di sini untuk memindahkan.");
        tvStatus.setMaxWidth(dp(260));
        panel.addView(tvStatus);

        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.setGravity(Gravity.CENTER_VERTICAL);
        r1.addView(btn("◀", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                slot = (slot + Flow.SLOTS - 1) % Flow.SLOTS;
                updateSlotLabel();
            }
        }));
        tvSlot = new TextView(this);
        tvSlot.setTextColor(Color.WHITE);
        tvSlot.setTextSize(13);
        tvSlot.setGravity(Gravity.CENTER);
        tvSlot.setPadding(dp(8), 0, dp(8), 0);
        r1.addView(tvSlot);
        r1.addView(btn("▶", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                slot = (slot + 1) % Flow.SLOTS;
                updateSlotLabel();
            }
        }));
        panel.addView(r1);

        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.addView(btn("Pair", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pair();
            }
        }));
        bRun = btn("Jalan", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (running) stopRun();
                else startRun();
            }
        });
        r2.addView(bRun);
        r2.addView(btn("Hapus", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Flow.clear(BotService.this, slot);
                updateSlotLabel();
                status("Tugas " + (slot + 1) + " dikosongkan");
            }
        }));
        r2.addView(btn("✕", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopSelf();
            }
        }));
        panel.addView(r2);

        panelLp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        panelLp.gravity = Gravity.TOP | Gravity.START;
        panelLp.x = dp(12);
        panelLp.y = dp(40);

        final int[] st = new int[4];
        tvStatus.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    st[0] = panelLp.x;
                    st[1] = panelLp.y;
                    st[2] = (int) e.getRawX();
                    st[3] = (int) e.getRawY();
                } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    panelLp.x = st[0] + (int) e.getRawX() - st[2];
                    panelLp.y = st[1] + (int) e.getRawY() - st[3];
                    try {
                        wm.updateViewLayout(panel, panelLp);
                    } catch (RuntimeException ignored) {
                    }
                }
                return true;
            }
        });

        updateSlotLabel();
        wm.addView(panel, panelLp);
    }

    // -------------------------------------------------------------- pairing

    private void pair() {
        if (running) stopRun();
        if (pickRoot != null) return;
        panel.setVisibility(View.INVISIBLE);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(350);
                } catch (InterruptedException ignored) {
                }
                final Bitmap shot = frame.grab();
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (shot == null) {
                            panel.setVisibility(View.VISIBLE);
                            status("Gagal mengambil layar");
                        } else {
                            showPick(shot);
                        }
                    }
                });
            }
        }).start();
    }

    private void closePick() {
        if (pickRoot != null) {
            try {
                wm.removeView(pickRoot);
            } catch (RuntimeException ignored) {
            }
            pickRoot = null;
        }
        panel.setVisibility(View.VISIBLE);
        updateSlotLabel();
    }

    private void showPick(final Bitmap shot) {
        final FrameLayout root = new FrameLayout(this);
        final PickView pv = new PickView(this, shot);
        root.addView(pv, new FrameLayout.LayoutParams(-1, -1));

        final TextView hint = new TextView(this);
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(13);
        hint.setBackgroundColor(0xCC000000);
        hint.setPadding(dp(10), dp(6), dp(10), dp(6));
        hint.setText("Ketuk objek yang mau dikenali. Atau geser jari untuk langkah geser.");
        root.addView(hint, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        final LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));
        bar.setBackgroundColor(0xE6101820);

        final Button[] pointBtns = new Button[5];
        LinearLayout a = new LinearLayout(this);
        a.setOrientation(LinearLayout.HORIZONTAL);
        pointBtns[0] = btn("Tap jika ada", stepClick(pv, shot, Flow.TAP, false));
        pointBtns[1] = btn("Tap WAJIB ada", stepClick(pv, shot, Flow.TAP, true));
        pointBtns[2] = btn("Tap semua", stepClick(pv, shot, Flow.TAP_ALL, false));
        pointBtns[3] = btn("Tunggu muncul", stepClick(pv, shot, Flow.WAIT_TPL, true));
        pointBtns[4] = btn("Titik tetap", stepClick(pv, shot, Flow.XY, false));
        for (Button b : pointBtns) a.addView(b);
        bar.addView(a);

        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        final Button bSwipe = btn("Simpan geser", stepClick(pv, shot, Flow.SWIPE, false));
        c.addView(bSwipe);
        c.addView(btn("+ Tunggu 2 dtk", stepClick(pv, shot, Flow.WAIT, false)));
        c.addView(btn("Batal", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closePick();
                status("Pairing dibatalkan");
            }
        }));
        bar.addView(c);
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        pv.listener = new Runnable() {
            @Override
            public void run() {
                for (Button b : pointBtns) {
                    b.setEnabled(pv.mode == 1);
                    b.setAlpha(pv.mode == 1 ? 1f : 0.4f);
                }
                bSwipe.setEnabled(pv.mode == 2);
                bSwipe.setAlpha(pv.mode == 2 ? 1f : 0.4f);
            }
        };
        pv.listener.run();

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        pickRoot = root;
        wm.addView(root, lp);
    }

    private View.OnClickListener stepClick(final PickView pv, final Bitmap shot, final String type, final boolean must) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Flow.Step s = new Flow.Step();
                s.type = type;
                s.must = must;
                s.sw = shot.getWidth();
                s.sh = shot.getHeight();
                float sx = shot.getWidth() / (float) Math.max(1, pv.getWidth());
                float sy = shot.getHeight() / (float) Math.max(1, pv.getHeight());
                int px = Math.round(pv.x1 * sx), py = Math.round(pv.y1 * sy);
                if (type.equals(Flow.TAP) || type.equals(Flow.TAP_ALL) || type.equals(Flow.WAIT_TPL)) {
                    int left = Math.max(0, Math.min(shot.getWidth() - TPL, px - TPL / 2));
                    int top = Math.max(0, Math.min(shot.getHeight() - TPL, py - TPL / 2));
                    Bitmap crop = Bitmap.createBitmap(shot, left, top, TPL, TPL);
                    String name = "s" + slot + "_" + System.currentTimeMillis();
                    try {
                        FileOutputStream fo = new FileOutputStream(Flow.tplFile(BotService.this, name));
                        crop.compress(Bitmap.CompressFormat.PNG, 100, fo);
                        fo.close();
                    } catch (Exception e) {
                        status("Gagal menyimpan gambar");
                        closePick();
                        return;
                    }
                    s.tpl = name;
                    s.x = px - (left + TPL / 2); // where to tap, relative to the template center
                    s.y = py - (top + TPL / 2);
                } else if (type.equals(Flow.XY)) {
                    s.x = px;
                    s.y = py;
                } else if (type.equals(Flow.SWIPE)) {
                    s.x = Math.round(pv.x0 * sx);
                    s.y = Math.round(pv.y0 * sy);
                    s.x2 = px;
                    s.y2 = py;
                    s.ms = 400;
                } else if (type.equals(Flow.WAIT)) {
                    s.ms = 2000;
                }
                Flow.add(BotService.this, slot, s);
                int n = Flow.load(BotService.this, slot).size();
                closePick();
                status("Langkah " + n + " tersimpan di Tugas " + (slot + 1) + ". Lakukan aksinya di game, lalu Pair lagi.");
            }
        };
    }

    /** The frozen screenshot; tap marks an object, drag marks a swipe. */
    private static final class PickView extends View {
        final Bitmap shot;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float x0, y0, x1, y1;
        int mode = 0; // 0 nothing, 1 point, 2 swipe
        Runnable listener;
        private final float slop;

        PickView(android.content.Context c, Bitmap shot) {
            super(c);
            this.shot = shot;
            this.slop = 40 * c.getResources().getDisplayMetrics().density;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = x1 = e.getX();
                    y0 = y1 = e.getY();
                    mode = 1;
                    break;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    x1 = e.getX();
                    y1 = e.getY();
                    mode = Math.hypot(x1 - x0, y1 - y0) < slop ? 1 : 2;
                    if (mode == 1) {
                        x0 = x1;
                        y0 = y1;
                    }
                    break;
                default:
                    return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_UP && listener != null) listener.run();
            invalidate();
            return true;
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawBitmap(shot, null, new Rect(0, 0, getWidth(), getHeight()), null);
            if (mode == 0) return;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(4);
            p.setColor(0xFF00E676);
            if (mode == 1) {
                float half = TPL / 2f * getWidth() / Math.max(1f, shot.getWidth());
                c.drawRect(x1 - half, y1 - half, x1 + half, y1 + half, p);
            } else {
                c.drawLine(x0, y0, x1, y1, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(x0, y0, 14, p);
                c.drawCircle(x1, y1, 14, p);
            }
        }
    }

    // ------------------------------------------------------------------ run

    private void startRun() {
        if (running) return;
        if (TapService.inst == null) {
            status("Aktifkan Aksesibilitas Auto CoC dulu");
            return;
        }
        running = true;
        bRun.setText("Berhenti");
        new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "coco-run").start();
    }

    private void stopRun() {
        running = false;
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (bRun != null) bRun.setText("Jalan");
            }
        });
    }

    private void sleepRun(long ms) {
        long end = System.currentTimeMillis() + ms;
        while (running && System.currentTimeMillis() < end) {
            try {
                Thread.sleep(Math.min(100, Math.max(1, end - System.currentTimeMillis())));
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void loop() {
        int thr = Flow.intPref(this, "thr", 22);
        while (running) {
            boolean any = false;
            for (int s = 0; s < Flow.SLOTS && running; s++) {
                List<Flow.Step> st = Flow.load(this, s);
                if (st.isEmpty()) continue;
                any = true;
                status("Tugas " + (s + 1) + " berjalan");
                runSlot(s, st, thr);
            }
            if (!any) {
                status("Belum ada langkah. Pair dulu.");
                stopRun();
                return;
            }
            int delay = Flow.intPref(this, "loop", 10);
            status("Jeda " + delay + " dtk");
            sleepRun(delay * 1000L);
        }
        status("Berhenti");
        stopRun();
    }

    private void runSlot(int s, List<Flow.Step> steps, int thr) {
        for (int i = 0; i < steps.size() && running; i++) {
            Flow.Step p = steps.get(i);
            TapService t = TapService.inst;
            if (t == null) {
                status("Aksesibilitas mati. Aktifkan lagi.");
                stopRun();
                return;
            }
            if (p.type.equals(Flow.WAIT)) {
                sleepRun(p.ms);
            } else if (p.type.equals(Flow.XY)) {
                t.tap(scale(p.x, curW(), p.sw), scale(p.y, curH(), p.sh));
                sleepRun(400);
            } else if (p.type.equals(Flow.SWIPE)) {
                t.swipe(scale(p.x, curW(), p.sw), scale(p.y, curH(), p.sh),
                        scale(p.x2, curW(), p.sw), scale(p.y2, curH(), p.sh), p.ms);
                sleepRun(500);
            } else {
                boolean ok = runTemplate(t, p, thr);
                if (!ok && p.must) {
                    status("Tugas " + (s + 1) + ": langkah " + (i + 1) + " tidak ketemu, dilewati");
                    return;
                }
            }
        }
    }

    private static int scale(int v, int cur, int then) {
        return then > 0 ? Math.round(v * (cur / (float) then)) : v;
    }

    private boolean runTemplate(TapService t, Flow.Step p, int thr) {
        if (p.sw > 0 && (curW() != p.sw || curH() != p.sh)) {
            status("Ukuran layar beda dari saat pairing (" + p.sw + "x" + p.sh + ")");
            return false;
        }
        File f = Flow.tplFile(this, p.tpl);
        Bitmap tb = BitmapFactory.decodeFile(f.getPath());
        if (tb == null) return false;
        Matcher.Gray tg = Matcher.gray(tb);
        tb.recycle();

        boolean wait = p.type.equals(Flow.WAIT_TPL);
        long end = System.currentTimeMillis() + (wait ? 20000 : 4000);
        List<int[]> m = null;
        while (running) {
            Bitmap fr = frame.grab();
            if (fr != null) {
                m = Matcher.find(Matcher.gray(fr), tg, thr, p.type.equals(Flow.TAP_ALL) ? 12 : 1);
                if (!m.isEmpty()) break;
            }
            if (System.currentTimeMillis() > end) break;
            sleepRun(300);
        }
        if (m == null || m.isEmpty()) return false;
        if (wait) return true;
        for (int[] c : m) {
            if (!running) break;
            t.tap(c[0] + p.x, c[1] + p.y);
            sleepRun(350);
        }
        return true;
    }

    @Override
    public void onDestroy() {
        running = false;
        inst = null;
        try {
            if (pickRoot != null) wm.removeView(pickRoot);
        } catch (RuntimeException ignored) {
        }
        try {
            if (panel != null) wm.removeView(panel);
        } catch (RuntimeException ignored) {
        }
        if (frame != null) frame.release();
        super.onDestroy();
    }
}
