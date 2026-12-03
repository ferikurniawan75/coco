package com.feri.coco;

import android.graphics.Bitmap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Template matching on grayscale: a coarse scan at 1/4 size, then a precise check at full size. */
final class Matcher {

    private static final int F = 4;

    static final class Gray {
        int w, h;
        int[] p;
    }

    static Gray gray(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        Gray g = new Gray();
        g.w = w;
        g.h = h;
        g.p = new int[w * h];
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            g.p[i] = (((c >> 16) & 255) * 30 + ((c >> 8) & 255) * 59 + (c & 255) * 11) / 100;
        }
        return g;
    }

    private static Gray down(Gray g, int f) {
        Gray o = new Gray();
        o.w = g.w / f;
        o.h = g.h / f;
        o.p = new int[o.w * o.h];
        for (int y = 0; y < o.h; y++) {
            for (int x = 0; x < o.w; x++) {
                int s = 0;
                for (int dy = 0; dy < f; dy++) {
                    int base = (y * f + dy) * g.w + x * f;
                    for (int dx = 0; dx < f; dx++) s += g.p[base + dx];
                }
                o.p[y * o.w + x] = s / (f * f);
            }
        }
        return o;
    }

    /**
     * Finds the template in the frame. thr = tolerated mean gray difference per pixel (0..255).
     * Returns the centers {x, y} of up to max matches, best first.
     */
    static List<int[]> find(Gray fr, Gray tp, int thr, int max) {
        List<int[]> out = new ArrayList<>();
        if (tp.w < 2 * F || tp.h < 2 * F || fr.w < tp.w || fr.h < tp.h) return out;

        Gray fs = down(fr, F);
        Gray ts = down(tp, F);
        final int n = ts.w * ts.h;
        final long limit = (long) (thr * 1.7) * n;

        // coarse scan
        List<long[]> cand = new ArrayList<>();
        for (int y = 0; y + ts.h <= fs.h; y++) {
            for (int x = 0; x + ts.w <= fs.w; x++) {
                long s = 0;
                boolean ok = true;
                for (int ty = 0; ty < ts.h && ok; ty++) {
                    int fo = (y + ty) * fs.w + x;
                    int to = ty * ts.w;
                    for (int tx = 0; tx < ts.w; tx++) {
                        int d = fs.p[fo + tx] - ts.p[to + tx];
                        s += d < 0 ? -d : d;
                    }
                    if (s > limit) ok = false;
                }
                if (ok) cand.add(new long[]{s, x, y});
            }
        }
        if (cand.isEmpty()) return out;
        Collections.sort(cand, new Comparator<long[]>() {
            @Override
            public int compare(long[] a, long[] b) {
                return Long.compare(a[0], b[0]);
            }
        });

        // keep the best candidates, one per neighborhood
        List<long[]> keep = new ArrayList<>();
        for (long[] c : cand) {
            boolean near = false;
            for (long[] k : keep) {
                if (Math.abs(k[1] - c[1]) < ts.w / 2 + 1 && Math.abs(k[2] - c[2]) < ts.h / 2 + 1) {
                    near = true;
                    break;
                }
            }
            if (!near) keep.add(c);
            if (keep.size() >= 60) break;
        }

        // precise check at full size around each candidate
        final int area = tp.w * tp.h;
        List<long[]> found = new ArrayList<>(); // score, x, y (top-left, full size)
        for (long[] c : keep) {
            long best = Long.MAX_VALUE;
            int bx = 0, by = 0;
            for (int oy = -F; oy <= F; oy++) {
                for (int ox = -F; ox <= F; ox++) {
                    int px = (int) c[1] * F + ox;
                    int py = (int) c[2] * F + oy;
                    if (px < 0 || py < 0 || px + tp.w > fr.w || py + tp.h > fr.h) continue;
                    long s = 0;
                    for (int ty = 0; ty < tp.h; ty++) {
                        int fo = (py + ty) * fr.w + px;
                        int to = ty * tp.w;
                        for (int tx = 0; tx < tp.w; tx++) {
                            int d = fr.p[fo + tx] - tp.p[to + tx];
                            s += d < 0 ? -d : d;
                        }
                        if (s >= best) break;
                    }
                    if (s < best) {
                        best = s;
                        bx = px;
                        by = py;
                    }
                }
            }
            if (best != Long.MAX_VALUE && best / area <= thr) found.add(new long[]{best, bx, by});
        }
        Collections.sort(found, new Comparator<long[]>() {
            @Override
            public int compare(long[] a, long[] b) {
                return Long.compare(a[0], b[0]);
            }
        });
        for (long[] f : found) {
            boolean near = false;
            for (int[] o : out) {
                if (Math.abs(o[0] - (f[1] + tp.w / 2)) < tp.w / 2 && Math.abs(o[1] - (f[2] + tp.h / 2)) < tp.h / 2) {
                    near = true;
                    break;
                }
            }
            if (!near) out.add(new int[]{(int) f[1] + tp.w / 2, (int) f[2] + tp.h / 2});
            if (out.size() >= max) break;
        }
        return out;
    }
}
