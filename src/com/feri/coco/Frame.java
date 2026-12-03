package com.feri.coco;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.nio.ByteBuffer;

/** Screen capture through MediaProjection. Follows rotation: the game runs in landscape. */
final class Frame {

    private final Context ctx;
    private final MediaProjection mp;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private VirtualDisplay vd;
    private ImageReader reader;
    private int w, h;
    private Bitmap last;
    volatile boolean stopped = false;

    Frame(Context ctx, MediaProjection mp) {
        this.ctx = ctx;
        this.mp = mp;
        mp.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                stopped = true;
            }
        }, handler);
    }

    int width() {
        return w;
    }

    int height() {
        return h;
    }

    private void ensureSize() {
        DisplayMetrics dm = new DisplayMetrics();
        ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
        if (reader != null && dm.widthPixels == w && dm.heightPixels == h) return;
        w = dm.widthPixels;
        h = dm.heightPixels;
        ImageReader nr = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
        if (vd == null) {
            vd = mp.createVirtualDisplay("coco", w, h, dm.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, nr.getSurface(), null, handler);
        } else {
            vd.resize(w, h, dm.densityDpi);
            vd.setSurface(nr.getSurface());
        }
        if (reader != null) reader.close();
        reader = nr;
        last = null;
    }

    /** Latest screen picture, or null when none could be read. Call from a worker thread. */
    synchronized Bitmap grab() {
        if (stopped) return null;
        ensureSize();
        Image img = null;
        long end = System.currentTimeMillis() + 1200;
        try {
            while (img == null && System.currentTimeMillis() < end) {
                img = reader.acquireLatestImage();
                if (img == null) Thread.sleep(40);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return last;
        } catch (RuntimeException e) {
            return last;
        }
        if (img == null) return last; // a still screen sends no new frame
        try {
            Image.Plane pl = img.getPlanes()[0];
            ByteBuffer buf = pl.getBuffer();
            int ps = pl.getPixelStride();
            int rs = pl.getRowStride();
            int pad = (rs - ps * w) / ps;
            Bitmap big = Bitmap.createBitmap(w + pad, h, Bitmap.Config.ARGB_8888);
            big.copyPixelsFromBuffer(buf);
            Bitmap out = Bitmap.createBitmap(big, 0, 0, w, h);
            if (out != big) big.recycle();
            last = out;
            return out;
        } finally {
            img.close();
        }
    }

    void release() {
        try {
            if (vd != null) vd.release();
        } catch (RuntimeException ignored) {
        }
        try {
            if (reader != null) reader.close();
        } catch (RuntimeException ignored) {
        }
        try {
            mp.stop();
        } catch (RuntimeException ignored) {
        }
    }
}
