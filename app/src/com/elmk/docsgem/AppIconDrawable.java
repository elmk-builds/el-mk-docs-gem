package com.elmk.docsgem;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

public class AppIconDrawable extends Drawable {
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pagePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public AppIconDrawable() {
        pagePaint.setColor(Color.WHITE);
        pagePaint.setStyle(Paint.Style.FILL);

        strokePaint.setColor(Color.parseColor("#0F172A"));
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);

        textPaint.setColor(Color.parseColor("#0F172A"));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float w = bounds.width();
        float h = bounds.height();
        if (w <= 0 || h <= 0) return;

        Shader gradient = new LinearGradient(
                0f, 0f, w, h,
                new int[]{
                        Color.parseColor("#1D4ED8"),
                        Color.parseColor("#16A34A"),
                        Color.parseColor("#FACC15")
                },
                new float[]{0f, 0.52f, 1f},
                Shader.TileMode.CLAMP
        );
        bgPaint.setShader(gradient);

        RectF bgRect = new RectF(bounds);
        float radius = Math.min(w, h) * 0.22f;
        canvas.drawRoundRect(bgRect, radius, radius, bgPaint);

        float left = w * 0.14f;
        float right = w * 0.86f;
        float top = h * 0.26f;
        float bottom = h * 0.78f;
        float midX = (left + right) * 0.5f;
        float dipY = top + (bottom - top) * 0.14f;

        Path leftPage = new Path();
        leftPage.moveTo(midX, dipY);
        leftPage.quadTo((left + midX) * 0.5f, top - h * 0.04f, left, top);
        leftPage.lineTo(left, bottom);
        leftPage.quadTo((left + midX) * 0.5f, bottom - h * 0.04f, midX, bottom);
        leftPage.close();

        Path rightPage = new Path();
        rightPage.moveTo(midX, dipY);
        rightPage.quadTo((right + midX) * 0.5f, top - h * 0.04f, right, top);
        rightPage.lineTo(right, bottom);
        rightPage.quadTo((right + midX) * 0.5f, bottom - h * 0.04f, midX, bottom);
        rightPage.close();

        strokePaint.setStrokeWidth(Math.max(2f, Math.min(w, h) * 0.032f));
        canvas.drawPath(leftPage, pagePaint);
        canvas.drawPath(rightPage, pagePaint);
        canvas.drawPath(leftPage, strokePaint);
        canvas.drawPath(rightPage, strokePaint);
        canvas.drawLine(midX, dipY, midX, bottom, strokePaint);

        textPaint.setTextSize(Math.max(12f, Math.min(w, h) * 0.17f));
        float textY = (top + bottom) * 0.58f;
        canvas.drawText("EL MK", midX, textY, textPaint);
    }

    @Override
    public void setAlpha(int alpha) {
        bgPaint.setAlpha(alpha);
        pagePaint.setAlpha(alpha);
        strokePaint.setAlpha(alpha);
        textPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        bgPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
