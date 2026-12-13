package com.vetra.browser;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;
import android.view.Window;

/**
 * 液态玻璃底层：抓当前窗口画面 → 缩小 → 快速高斯近似模糊 → 交给面板当背景。
 * 抓到的是窗口合成后的真实画面，所以网页内容也会被真正磨砂，不是假的半透明色块。
 */
public final class Glass {

    public interface Callback {
        void onGlass(Bitmap bmp);
    }

    private static final Handler UI = new Handler(Looper.getMainLooper());

    private Glass() {
    }

    /** 抓窗口并裁出指定区域（view 的窗口坐标），回调在主线程。失败回调 null。 */
    public static void captureRegion(final Activity act, final View region, final int divisor,
                                     final Callback cb) {
        if (act == null || region == null || Build.VERSION.SDK_INT < 24) {
            if (cb != null) cb.onGlass(null);
            return;
        }
        try {
            final Window win = act.getWindow();
            final View decor = win.getDecorView();
            int dw = decor.getWidth();
            int dh = decor.getHeight();
            if (dw <= 0 || dh <= 0 || region.getWidth() <= 0 || region.getHeight() <= 0) {
                if (cb != null) cb.onGlass(null);
                return;
            }
            final int sw = Math.max(1, dw / divisor);
            final int sh = Math.max(1, dh / divisor);

            final int[] loc = new int[2];
            region.getLocationInWindow(loc);
            final float sx = sw / (float) dw;
            final float sy = sh / (float) dh;
            final Rect cut = new Rect(
                    Math.max(0, Math.round(loc[0] * sx)),
                    Math.max(0, Math.round(loc[1] * sy)),
                    Math.min(sw, Math.round((loc[0] + region.getWidth()) * sx)),
                    Math.min(sh, Math.round((loc[1] + region.getHeight()) * sy)));
            if (cut.width() < 4 || cut.height() < 4) {
                if (cb != null) cb.onGlass(null);
                return;
            }

            final Bitmap shot = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            PixelCopy.request(win, shot, new PixelCopy.OnPixelCopyFinishedListener() {
                @Override
                public void onPixelCopyFinished(int result) {
                    Bitmap out = null;
                    try {
                        if (result == PixelCopy.SUCCESS) {
                            out = Bitmap.createBitmap(shot, cut.left, cut.top, cut.width(), cut.height());
                        }
                    } catch (Throwable ignored) {
                    }
                    try {
                        if (!shot.isRecycled()) shot.recycle();
                    } catch (Throwable ignored) {
                    }
                    final Bitmap res = out;
                    UI.post(new Runnable() {
                        public void run() {
                            if (cb != null) cb.onGlass(res);
                        }
                    });
                }
            }, UI);
        } catch (Throwable t) {
            if (cb != null) cb.onGlass(null);
        }
    }

    /** 三遍盒式模糊近似高斯，strength 0~100。返回新图，原图不动。 */
    public static Bitmap blur(Bitmap src, int strength) {
        if (src == null || src.isRecycled()) return null;
        int w = src.getWidth();
        int h = src.getHeight();
        if (w < 2 || h < 2) return src;
        int s = Math.max(0, Math.min(100, strength));
        if (s == 0) return src.copy(Bitmap.Config.ARGB_8888, false);

        int radius = Math.max(1, Math.round(s / 100f * Math.min(w, h) * 0.22f));
        radius = Math.min(radius, Math.max(1, Math.min(w, h) / 3));
        try {
            int[] pix = new int[w * h];
            src.getPixels(pix, 0, w, 0, 0, w, h);
            int[] tmp = new int[w * h];
            for (int pass = 0; pass < 3; pass++) {
                blurH(pix, tmp, w, h, radius);
                blurV(tmp, pix, w, h, radius);
            }
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            out.setPixels(pix, 0, w, 0, 0, w, h);
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    private static void blurH(int[] src, int[] dst, int w, int h, int r) {
        int d = r + r + 1;
        for (int y = 0; y < h; y++) {
            int base = y * w;
            int tr = 0, tg = 0, tb = 0;
            for (int x = -r; x <= r; x++) {
                int c = src[base + clamp(x, w)];
                tr += (c >> 16) & 0xff;
                tg += (c >> 8) & 0xff;
                tb += c & 0xff;
            }
            for (int x = 0; x < w; x++) {
                dst[base + x] = 0xff000000 | ((tr / d) << 16) | ((tg / d) << 8) | (tb / d);
                int add = src[base + clamp(x + r + 1, w)];
                int sub = src[base + clamp(x - r, w)];
                tr += ((add >> 16) & 0xff) - ((sub >> 16) & 0xff);
                tg += ((add >> 8) & 0xff) - ((sub >> 8) & 0xff);
                tb += (add & 0xff) - (sub & 0xff);
            }
        }
    }

    private static void blurV(int[] src, int[] dst, int w, int h, int r) {
        int d = r + r + 1;
        for (int x = 0; x < w; x++) {
            int tr = 0, tg = 0, tb = 0;
            for (int y = -r; y <= r; y++) {
                int c = src[clamp(y, h) * w + x];
                tr += (c >> 16) & 0xff;
                tg += (c >> 8) & 0xff;
                tb += c & 0xff;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = 0xff000000 | ((tr / d) << 16) | ((tg / d) << 8) | (tb / d);
                int add = src[clamp(y + r + 1, h) * w + x];
                int sub = src[clamp(y - r, h) * w + x];
                tr += ((add >> 16) & 0xff) - ((sub >> 16) & 0xff);
                tg += ((add >> 8) & 0xff) - ((sub >> 8) & 0xff);
                tb += (add & 0xff) - (sub & 0xff);
            }
        }
    }

    private static int clamp(int v, int max) {
        if (v < 0) return 0;
        if (v >= max) return max - 1;
        return v;
    }
}
