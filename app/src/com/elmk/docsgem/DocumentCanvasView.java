package com.elmk.docsgem;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class DocumentCanvasView extends View {
    public enum Tool {
        PAN, PEN, HIGHLIGHTER, CALLIGRAPHY, ERASER, LASER, SIGNATURE
    }

    public static class Stroke {
        public final Path path = new Path();
        public final int color;
        public final float width;
        public final Tool tool;
        public final long createdAt;

        public Stroke(Path p, int color, float width, Tool tool) {
            this.path.set(p);
            this.color = color;
            this.width = width;
            this.tool = tool;
            this.createdAt = System.currentTimeMillis();
        }
    }

    private final List<Bitmap> pages = new ArrayList<>();
    private final List<List<Stroke>> pageAnnotations = new ArrayList<>();
    private final List<List<Stroke>> pageWhiteboard = new ArrayList<>();
    private final List<Stroke> laserStrokes = new ArrayList<>();

    private int currentPage = 0;
    private boolean twoPageLandscape = false;
    private boolean whiteboardOpen = false;
    private boolean coordinateGrid = false;

    private Tool activeTool = Tool.PAN;
    private int activeColor = Color.parseColor("#0F172A");
    private float activeWidth = 6f;

    private final Matrix viewMatrix = new Matrix();
    private final Matrix inverseMatrix = new Matrix();
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;

    private Stroke currentStroke;
    private long lastStylusTapMs = 0;
    private boolean twoFingerPanning = false;
    private float lastPanX, lastPanY;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable laserDecay = new Runnable() {
        @Override
        public void run() {
            long now = System.currentTimeMillis();
            Iterator<Stroke> it = laserStrokes.iterator();
            while (it.hasNext()) {
                if (now - it.next().createdAt > 1200) it.remove();
            }
            invalidate();
            if (!laserStrokes.isEmpty()) handler.postDelayed(this, 60);
        }
    };

    public DocumentCanvasView(Context ctx) {
        super(ctx);
        scaleDetector = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float factor = detector.getScaleFactor();
                float fx = detector.getFocusX();
                float fy = detector.getFocusY();
                viewMatrix.postScale(factor, factor, fx, fy);
                invalidate();
                return true;
            }
        });
        gestureDetector = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                float fx = e.getX(), fy = e.getY();
                float currentScale = getScale();
                float targetScale = currentScale < 1.8f ? 2.5f : 1.0f;
                float ratio = targetScale / Math.max(0.1f, currentScale);
                viewMatrix.postScale(ratio, ratio, fx, fy);
                invalidate();
                return true;
            }
        });
    }

    public void setPages(List<Bitmap> newPages) {
        pages.clear();
        pageAnnotations.clear();
        pageWhiteboard.clear();
        pages.addAll(newPages);
        for (int i = 0; i < pages.size(); i++) {
            pageAnnotations.add(new ArrayList<Stroke>());
            pageWhiteboard.add(new ArrayList<Stroke>());
        }
        currentPage = 0;
        resetZoom();
    }

    public void addBlankPage() {
        Bitmap b = Bitmap.createBitmap(1240, 1754, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.WHITE);
        pages.add(currentPage + 1, b);
        pageAnnotations.add(currentPage + 1, new ArrayList<Stroke>());
        pageWhiteboard.add(currentPage + 1, new ArrayList<Stroke>());
        currentPage++;
        invalidate();
    }

    public void deleteCurrentPage() {
        if (pages.size() <= 1) return;
        pages.remove(currentPage);
        pageAnnotations.remove(currentPage);
        pageWhiteboard.remove(currentPage);
        if (currentPage >= pages.size()) currentPage = pages.size() - 1;
        invalidate();
    }

    public void rotateCurrentPage() {
        if (pages.isEmpty()) return;
        Bitmap old = pages.get(currentPage);
        Matrix m = new Matrix();
        m.postRotate(90f);
        Bitmap rot = Bitmap.createBitmap(old, 0, 0, old.getWidth(), old.getHeight(), m, true);
        pages.set(currentPage, rot);
        invalidate();
    }

    public int getCurrentPage() { return currentPage; }
    public int getPageCount() { return pages.size(); }

    public void setCurrentPage(int index) {
        if (pages.isEmpty()) return;
        currentPage = Math.max(0, Math.min(pages.size() - 1, index));
        invalidate();
    }

    public void setTwoPageLandscape(boolean enabled) {
        twoPageLandscape = enabled;
        invalidate();
    }

    public void setWhiteboardOpen(boolean open) {
        whiteboardOpen = open;
        invalidate();
    }

    public boolean isWhiteboardOpen() { return whiteboardOpen; }

    public void clearWhiteboard() {
        if (currentPage < pageWhiteboard.size()) {
            pageWhiteboard.get(currentPage).clear();
            invalidate();
        }
    }

    public void setCoordinateGrid(boolean enabled) {
        coordinateGrid = enabled;
        invalidate();
    }

    public void setTool(Tool t) { activeTool = t; }
    public void setColor(int c) { activeColor = c; }
    public void setStrokeWidth(float w) { activeWidth = w; }

    public void resetZoom() {
        viewMatrix.reset();
        if (!pages.isEmpty() && getWidth() > 0) {
            Bitmap b = pages.get(currentPage);
            float scale = (float) getWidth() / Math.max(1, b.getWidth());
            viewMatrix.postScale(scale, scale, 0, 0);
        }
        invalidate();
    }

    public void fitWidth() {
        resetZoom();
    }

    public void undoAnnotation() {
        List<Stroke> list = currentStrokeList();
        if (list != null && !list.isEmpty()) {
            list.remove(list.size() - 1);
            invalidate();
        }
    }

    private List<Stroke> currentStrokeList() {
        if (pages.isEmpty()) return null;
        return whiteboardOpen ? pageWhiteboard.get(currentPage) : pageAnnotations.get(currentPage);
    }

    private float getScale() {
        float[] vals = new float[9];
        viewMatrix.getValues(vals);
        return vals[Matrix.MSCALE_X];
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);

        int action = event.getActionMasked();
        int pointers = event.getPointerCount();

        if (pointers >= 2 || activeTool == Tool.PAN) {
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                twoFingerPanning = true;
                lastPanX = event.getX();
                lastPanY = event.getY();
                return true;
            } else if (action == MotionEvent.ACTION_MOVE && twoFingerPanning) {
                float dx = event.getX() - lastPanX;
                float dy = event.getY() - lastPanY;
                viewMatrix.postTranslate(dx, dy);
                lastPanX = event.getX();
                lastPanY = event.getY();
                invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                twoFingerPanning = false;
                return true;
            }
        }

        boolean isStylus = event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS;
        if (isStylus && action == MotionEvent.ACTION_DOWN) {
            long now = System.currentTimeMillis();
            if (now - lastStylusTapMs < 320) {
                undoAnnotation();
                lastStylusTapMs = 0;
                return true;
            }
            lastStylusTapMs = now;
        }

        PointF docPt = toDocPoint(event.getX(), event.getY());
        if (action == MotionEvent.ACTION_DOWN) {
            if (activeTool == Tool.ERASER) {
                eraseAt(docPt.x, docPt.y);
                return true;
            }
            Path p = new Path();
            p.moveTo(docPt.x, docPt.y);
            currentStroke = new Stroke(p, activeColor, activeWidth, activeTool);
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (activeTool == Tool.ERASER) {
                eraseAt(docPt.x, docPt.y);
                return true;
            }
            if (currentStroke != null) {
                currentStroke.path.lineTo(docPt.x, docPt.y);
                if (activeTool == Tool.LASER) {
                    laserStrokes.add(new Stroke(currentStroke.path, Color.RED, 7f, Tool.LASER));
                    handler.removeCallbacks(laserDecay);
                    handler.postDelayed(laserDecay, 1200);
                }
                invalidate();
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (currentStroke != null) {
                if (activeTool != Tool.LASER) {
                    List<Stroke> list = currentStrokeList();
                    if (list != null) list.add(currentStroke);
                }
                currentStroke = null;
                invalidate();
            }
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void eraseAt(float x, float y) {
        List<Stroke> list = currentStrokeList();
        if (list == null) return;
        RectF hit = new RectF(x - 28f, y - 28f, x + 28f, y + 28f);
        Iterator<Stroke> it = list.iterator();
        while (it.hasNext()) {
            RectF b = new RectF();
            it.next().path.computeBounds(b, true);
            if (RectF.intersects(b, hit)) it.remove();
        }
        invalidate();
    }

    private PointF toDocPoint(float vx, float vy) {
        viewMatrix.invert(inverseMatrix);
        float[] pts = {vx, vy};
        inverseMatrix.mapPoints(pts);
        return new PointF(pts[0], pts[1]);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(ThemeHelper.bgColor(ThemeHelper.isDark(getContext())));
        if (pages.isEmpty()) return;

        canvas.save();
        canvas.concat(viewMatrix);

        Bitmap p1 = pages.get(currentPage);
        canvas.drawBitmap(p1, 0, 0, null);
        if (twoPageLandscape && currentPage + 1 < pages.size()) {
            canvas.drawBitmap(pages.get(currentPage + 1), p1.getWidth() + 32f, 0, null);
        }

        if (currentPage < pageAnnotations.size()) {
            for (Stroke s : pageAnnotations.get(currentPage)) drawStroke(canvas, s);
        }

        if (whiteboardOpen) {
            RectF wb = new RectF(0, p1.getHeight() * 0.45f, p1.getWidth(), p1.getHeight());
            Paint bg = new Paint();
            bg.setColor(Color.WHITE);
            canvas.drawRect(wb, bg);
            if (coordinateGrid) drawCoordinateGrid(canvas, wb);
            if (currentPage < pageWhiteboard.size()) {
                for (Stroke s : pageWhiteboard.get(currentPage)) drawStroke(canvas, s);
            }
        }

        if (currentStroke != null) drawStroke(canvas, currentStroke);
        for (Stroke ls : laserStrokes) drawStroke(canvas, ls);

        canvas.restore();
    }

    private void drawStroke(Canvas canvas, Stroke s) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(s.color);
        p.setStrokeWidth(s.width);
        if (s.tool == Tool.HIGHLIGHTER) {
            p.setAlpha(95);
            p.setStrokeWidth(s.width * 3f);
        } else if (s.tool == Tool.CALLIGRAPHY) {
            p.setStrokeCap(Paint.Cap.SQUARE);
            p.setStrokeWidth(s.width * 1.4f);
        } else if (s.tool == Tool.LASER) {
            p.setColor(Color.parseColor("#FF2A55"));
            p.setMaskFilter(new BlurMaskFilter(10f, BlurMaskFilter.Blur.NORMAL));
        }
        canvas.drawPath(s.path, p);
    }

    private void drawCoordinateGrid(Canvas canvas, RectF area) {
        Paint grid = new Paint();
        grid.setColor(Color.parseColor("#CBD5E1"));
        grid.setStrokeWidth(1.5f);
        float step = 60f;
        float cx = area.centerX();
        float cy = area.centerY();

        for (float x = cx; x <= area.right; x += step) canvas.drawLine(x, area.top, x, area.bottom, grid);
        for (float x = cx; x >= area.left; x -= step) canvas.drawLine(x, area.top, x, area.bottom, grid);
        for (float y = cy; y <= area.bottom; y += step) canvas.drawLine(area.left, y, area.right, y, grid);
        for (float y = cy; y >= area.top; y -= step) canvas.drawLine(area.left, y, area.right, y, grid);

        Paint axis = new Paint(Paint.ANTI_ALIAS_FLAG);
        axis.setColor(Color.parseColor("#0F172A"));
        axis.setStrokeWidth(3.5f);
        canvas.drawLine(area.left, cy, area.right, cy, axis);
        canvas.drawLine(cx, area.top, cx, area.bottom, axis);

        Paint lbl = new Paint(Paint.ANTI_ALIAS_FLAG);
        lbl.setColor(Color.parseColor("#0F172A"));
        lbl.setTextSize(22f);
        int idx = 1;
        for (float x = cx + step; x <= area.right; x += step) canvas.drawText(String.valueOf(idx++), x + 4, cy - 6, lbl);
        idx = 1;
        for (float y = cy - step; y >= area.top; y -= step) canvas.drawText(String.valueOf(idx++), cx + 6, y - 4, lbl);
    }

    public Bitmap renderCurrentPageWithAnnotations() {
        if (pages.isEmpty()) return null;
        Bitmap base = pages.get(currentPage);
        Bitmap out = base.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(out);
        if (currentPage < pageAnnotations.size()) {
            for (Stroke s : pageAnnotations.get(currentPage)) drawStroke(c, s);
        }
        if (whiteboardOpen && currentPage < pageWhiteboard.size()) {
            for (Stroke s : pageWhiteboard.get(currentPage)) drawStroke(c, s);
        }
        return out;
    }

    public List<Bitmap> renderAllPagesWithAnnotations() {
        List<Bitmap> out = new ArrayList<>();
        int prev = currentPage;
        for (int i = 0; i < pages.size(); i++) {
            currentPage = i;
            out.add(renderCurrentPageWithAnnotations());
        }
        currentPage = prev;
        return out;
    }
}
