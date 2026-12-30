package com.elmk.docsgem;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.PointF;

public final class ScannerProcessor {
    public enum ScanMode {
        DOCUMENT("مستند"),
        BOOK("كتاب"),
        WHITEBOARD("سبورة"),
        ID_CARD("كارت أو هوية"),
        EXAM("ورقة امتحان"),
        SLIDES("سلايدات"),
        LARGE_FORMAT("مقاس كبير");

        public final String labelAr;
        ScanMode(String labelAr) { this.labelAr = labelAr; }
    }

    public enum FilterMode {
        WHITE_DOC("مستند أبيض"),
        BW_CRISP("أبيض وأسود ناصع"),
        SOFT_GRAY("رمادي ناعم"),
        ORIGINAL("ملوّن زي ما هو"),
        BRIGHTEN("إضاءة"),
        DESHADOW("إزالة ظل"),
        SHARP_COLOR("نص حاد بألوان محفوظة");

        public final String labelAr;
        FilterMode(String labelAr) { this.labelAr = labelAr; }
    }

    private ScannerProcessor() {}

    public static PointF[] detectAutoBounds(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        float padX = w * 0.06f, padY = h * 0.06f;
        return new PointF[]{
                new PointF(padX, padY),
                new PointF(w - padX, padY),
                new PointF(w - padX, h - padY),
                new PointF(padX, h - padY)
        };
    }

    public static Bitmap cropAndEnhance(Bitmap src, ScanMode mode, FilterMode filter,
                                        boolean removeShadows, boolean denoise, boolean deMoire,
                                        boolean removePencil, boolean restoreOld) {
        Bitmap working = src.copy(Bitmap.Config.ARGB_8888, true);
        if (denoise || deMoire || removePencil || restoreOld) {
            working = applySpatialCleanup(working, denoise, deMoire, removePencil, restoreOld);
        }
        if (removeShadows || mode == ScanMode.WHITEBOARD || mode == ScanMode.EXAM || filter == FilterMode.DESHADOW) {
            working = removeUnevenLighting(working);
        }
        return applyFilter(working, filter == null ? FilterMode.WHITE_DOC : filter);
    }

    private static Bitmap applySpatialCleanup(Bitmap src, boolean denoise, boolean deMoire,
                                              boolean removePencil, boolean restoreOld) {
        int w = src.getWidth(), h = src.getHeight();
        int[] px = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h);
        int[] out = px.clone();

        int radius = deMoire ? 2 : 1;
        for (int y = radius; y < h - radius; y++) {
            for (int x = radius; x < w - radius; x++) {
                int idx = y * w + x;
                int c = px[idx];
                int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
                int lum = (r + g + b) / 3;

                if (removePencil && lum > 130 && lum < 215 && Math.abs(r - b) < 18) {
                    out[idx] = Color.WHITE;
                    continue;
                }
                if (denoise || deMoire || restoreOld) {
                    int sr = 0, sg = 0, sb = 0, cnt = 0;
                    for (int dy = -radius; dy <= radius; dy++) {
                        for (int dx = -radius; dx <= radius; dx++) {
                            int nc = px[(y + dy) * w + (x + dx)];
                            sr += Color.red(nc);
                            sg += Color.green(nc);
                            sb += Color.blue(nc);
                            cnt++;
                        }
                    }
                    int ar = sr / cnt, ag = sg / cnt, ab = sb / cnt;
                    if (restoreOld) {
                        out[idx] = Color.rgb(clamp((int)(r * 1.15f + (r - ar) * 0.4f)),
                                clamp((int)(g * 1.08f + (g - ag) * 0.4f)),
                                clamp((int)(b * 1.05f + (b - ab) * 0.4f)));
                    } else {
                        out[idx] = Color.rgb(clamp((r + ar) / 2), clamp((g + ag) / 2), clamp((b + ab) / 2));
                    }
                }
            }
        }
        Bitmap res = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        res.setPixels(out, 0, w, 0, 0, w, h);
        return res;
    }

    private static Bitmap removeUnevenLighting(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        Bitmap bg = Bitmap.createScaledBitmap(src, Math.max(1, w / 24), Math.max(1, h / 24), true);
        Bitmap bgFull = Bitmap.createScaledBitmap(bg, w, h, true);
        int[] sPx = new int[w * h];
        int[] bPx = new int[w * h];
        src.getPixels(sPx, 0, w, 0, 0, w, h);
        bgFull.getPixels(bPx, 0, w, 0, 0, w, h);

        for (int i = 0; i < sPx.length; i++) {
            int s = sPx[i], b = bPx[i];
            int r = clamp(Color.red(s) * 235 / Math.max(24, Color.red(b)));
            int g = clamp(Color.green(s) * 235 / Math.max(24, Color.green(b)));
            int bl = clamp(Color.blue(s) * 235 / Math.max(24, Color.blue(b)));
            sPx[i] = Color.rgb(r, g, bl);
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(sPx, 0, w, 0, 0, w, h);
        bg.recycle();
        bgFull.recycle();
        return out;
    }

    private static Bitmap applyFilter(Bitmap src, FilterMode filter) {
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        ColorMatrix cm = new ColorMatrix();

        switch (filter) {
            case ORIGINAL:
                c.drawBitmap(src, 0, 0, p);
                return out;
            case SOFT_GRAY:
                cm.setSaturation(0f);
                break;
            case BRIGHTEN:
                cm.set(new float[]{
                        1.15f, 0, 0, 0, 28,
                        0, 1.15f, 0, 0, 28,
                        0, 0, 1.15f, 0, 28,
                        0, 0, 0, 1, 0
                });
                break;
            case SHARP_COLOR:
                cm.setSaturation(1.25f);
                break;
            case BW_CRISP: {
                int w = src.getWidth(), h = src.getHeight();
                int[] px = new int[w * h];
                src.getPixels(px, 0, w, 0, 0, w, h);
                for (int i = 0; i < px.length; i++) {
                    int col = px[i];
                    int lum = (Color.red(col) * 299 + Color.green(col) * 587 + Color.blue(col) * 114) / 1000;
                    px[i] = lum > 168 ? Color.WHITE : Color.BLACK;
                }
                out.setPixels(px, 0, w, 0, 0, w, h);
                return out;
            }
            case DESHADOW:
            case WHITE_DOC:
            default:
                cm.setSaturation(0.25f);
                cm.postConcat(new ColorMatrix(new float[]{
                        1.35f, 0, 0, 0, -35,
                        0, 1.35f, 0, 0, -35,
                        0, 0, 1.35f, 0, -35,
                        0, 0, 0, 1, 0
                }));
                break;
        }
        p.setColorFilter(new ColorMatrixColorFilter(cm));
        c.drawBitmap(src, 0, 0, p);
        return out;
    }

    public static Bitmap stitchFrontBackSideBySide(Bitmap front, Bitmap back) {
        int h = Math.max(front.getHeight(), back.getHeight());
        Bitmap f = Bitmap.createScaledBitmap(front, front.getWidth() * h / Math.max(1, front.getHeight()), h, true);
        Bitmap b = Bitmap.createScaledBitmap(back, back.getWidth() * h / Math.max(1, back.getHeight()), h, true);
        int gap = 24;
        Bitmap out = Bitmap.createBitmap(f.getWidth() + b.getWidth() + gap, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(Color.WHITE);
        canvas.drawBitmap(f, 0, 0, null);
        canvas.drawBitmap(b, f.getWidth() + gap, 0, null);
        return out;
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
