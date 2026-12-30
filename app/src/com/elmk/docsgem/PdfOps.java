package com.elmk.docsgem;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

public final class PdfOps {
    private PdfOps() {}

    public static List<Bitmap> renderAllPages(File pdfFile, int maxDim) {
        List<Bitmap> pages = new ArrayList<>();
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd)) {
            for (int i = 0; i < renderer.getPageCount(); i++) {
                PdfRenderer.Page page = renderer.openPage(i);
                float scale = Math.min(1f, (float) maxDim / Math.max(page.getWidth(), page.getHeight()));
                int w = Math.max(1, Math.round(page.getWidth() * scale));
                int h = Math.max(1, Math.round(page.getHeight() * scale));
                Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                bmp.eraseColor(Color.WHITE);
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                pages.add(bmp);
                page.close();
            }
        } catch (Exception ignored) {}
        return pages;
    }

    public static File writeBitmapsToPdf(List<Bitmap> bitmaps, File outFile, int jpegQuality,
                                         String watermark, boolean twoUpLandscape) {
        if (bitmaps == null || bitmaps.isEmpty()) return null;
        if (outFile.getParentFile() != null && !outFile.getParentFile().exists()) outFile.getParentFile().mkdirs();

        PdfDocument doc = new PdfDocument();
        try {
            if (twoUpLandscape) {
                int pageNum = 1;
                for (int i = 0; i < bitmaps.size(); i += 2) {
                    int pageW = 1684, pageH = 1190; // A4 landscape @ ~144dpi
                    PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create();
                    PdfDocument.Page page = doc.startPage(info);
                    Canvas c = page.getCanvas();
                    c.drawColor(Color.WHITE);
                    drawFitted(c, bitmaps.get(i), new Rect(24, 24, pageW / 2 - 12, pageH - 24), jpegQuality);
                    if (i + 1 < bitmaps.size()) {
                        drawFitted(c, bitmaps.get(i + 1), new Rect(pageW / 2 + 12, 24, pageW - 24, pageH - 24), jpegQuality);
                    }
                    drawWatermark(c, pageW, pageH, watermark);
                    doc.finishPage(page);
                }
            } else {
                for (int i = 0; i < bitmaps.size(); i++) {
                    Bitmap bmp = bitmaps.get(i);
                    int pageW = 1240, pageH = 1754; // A4 portrait
                    PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create();
                    PdfDocument.Page page = doc.startPage(info);
                    Canvas c = page.getCanvas();
                    c.drawColor(Color.WHITE);
                    drawFitted(c, bmp, new Rect(0, 0, pageW, pageH), jpegQuality);
                    drawWatermark(c, pageW, pageH, watermark);
                    doc.finishPage(page);
                }
            }
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                doc.writeTo(fos);
                fos.flush();
            }
            return outFile;
        } catch (Exception e) {
            return null;
        } finally {
            doc.close();
        }
    }

    private static void drawFitted(Canvas c, Bitmap bmp, Rect box, int quality) {
        if (bmp == null) return;
        float sx = (float) box.width() / Math.max(1, bmp.getWidth());
        float sy = (float) box.height() / Math.max(1, bmp.getHeight());
        float s = Math.min(sx, sy);
        int dw = Math.round(bmp.getWidth() * s);
        int dh = Math.round(bmp.getHeight() * s);
        int left = box.left + (box.width() - dw) / 2;
        int top = box.top + (box.height() - dh) / 2;
        Rect dst = new Rect(left, top, left + dw, top + dh);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(bmp, null, dst, p);
    }

    private static void drawWatermark(Canvas c, int w, int h, String watermark) {
        if (watermark == null || watermark.trim().isEmpty()) return;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.argb(45, 100, 116, 139));
        p.setTextSize(56f);
        p.setTextAlign(Paint.Align.CENTER);
        c.save();
        c.rotate(-30f, w / 2f, h / 2f);
        c.drawText(watermark, w / 2f, h / 2f, p);
        c.restore();
    }

    public static File mergePdfs(Context ctx, List<File> sources, String outName) {
        List<Bitmap> all = new ArrayList<>();
        for (File f : sources) {
            all.addAll(renderAllPages(f, 1400));
        }
        File out = new File(LibraryStore.getRootDir(ctx), outName + ".pdf");
        return writeBitmapsToPdf(all, out, 85, null, false);
    }

    public static List<File> splitPdf(Context ctx, File src, String prefix) {
        List<File> created = new ArrayList<>();
        List<Bitmap> pages = renderAllPages(src, 1400);
        for (int i = 0; i < pages.size(); i++) {
            List<Bitmap> single = new ArrayList<>();
            single.add(pages.get(i));
            File out = new File(LibraryStore.getRootDir(ctx), prefix + "_p" + (i + 1) + ".pdf");
            if (writeBitmapsToPdf(single, out, 85, null, false) != null) created.add(out);
        }
        return created;
    }

    public static File exportPagePng(Context ctx, Bitmap bmp, String name) {
        File out = new File(LibraryStore.getRootDir(ctx), name + ".png");
        try (FileOutputStream fos = new FileOutputStream(out)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.flush();
            return out;
        } catch (Exception e) {
            return null;
        }
    }
}
