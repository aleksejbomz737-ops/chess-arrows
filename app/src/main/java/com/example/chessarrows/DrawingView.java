package com.example.chessarrows;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public class DrawingView extends View {

    public static final int MODE_ARROW = 0;
    public static final int MODE_HIGHLIGHT = 1;
    public static final int MODE_FREEHAND = 2;
    public static final int MODE_ERASE = 3;
    public static final int MODE_CALIBRATE = 4;

    private int mode = MODE_ARROW;
    private int color = Color.RED;

    private final List<Shape> shapes = new ArrayList<>();
    private Shape currentShape;

    private float startX, startY;
    private boolean drawing = false;

    private boolean calibrated = false;
    private float calFL = -1f, calFT = 0f, calFR = 0f, calFB = 0f;
    private int calStep = 0;

    private boolean snapEnabled = false;
    private int anchorRow = -1, anchorCol = -1;

    private CalibrationListener calListener;
    public interface CalibrationListener {
        void onCalibrationStarted();
        void onCalibrationStep(int step);
        void onCalibrationComplete(float l, float t, float r, float b);
    }
    public void setCalibrationListener(CalibrationListener l) { calListener = l; }

    public boolean isCalibrated() { return calibrated; }
    public boolean isSnapEnabled() { return snapEnabled; }
    public void setSnapEnabled(boolean e) { snapEnabled = e; invalidate(); }

    public void setCalibrationFromFractions(float l, float t, float r, float b) {
        calFL = l; calFT = t; calFR = r; calFB = b;
        calibrated = true;
        invalidate();
    }

    public void startCalibration() {
        calStep = 0;
        setMode(MODE_CALIBRATE);
        calibrated = false;
        if (calListener != null) calListener.onCalibrationStarted();
        invalidate();
    }

    public void cancelCalibration() {
        if (mode == MODE_CALIBRATE) {
            calStep = 0;
            setMode(MODE_ARROW);
            invalidate();
        }
    }

    private float calLeft()   { return calFL * getWidth();  }
    private float calTop()    { return calFT * getHeight(); }
    private float calRight()  { return calFR * getWidth();  }
    private float calBottom() { return calFB * getHeight(); }

    private float[] snapToCellCenter(float x, float y) {
        if (!snapEnabled || !calibrated) return new float[]{x, y};
        float l = calLeft(), t = calTop(), r = calRight(), b = calBottom();
        float cw = (r - l) / 8f, ch = (b - t) / 8f;
        int col = (int) Math.floor((x - l) / cw);
        int row = (int) Math.floor((y - t) / ch);
        col = Math.max(0, Math.min(7, col));
        row = Math.max(0, Math.min(7, row));
        return new float[]{l + (col + 0.5f) * cw, t + (row + 0.5f) * ch};
    }

    private int[] cellOf(float x, float y) {
        if (!calibrated) return new int[]{-1, -1};
        float l = calLeft(), t = calTop(), r = calRight(), b = calBottom();
        float cw = (r - l) / 8f, ch = (b - t) / 8f;
        int col = (int) Math.floor((x - l) / cw);
        int row = (int) Math.floor((y - t) / ch);
        if (col < 0 || col > 7 || row < 0 || row > 7) return new int[]{-1, -1};
        return new int[]{row, col};
    }

    private HighlightShape makeCellHighlight(int r1, int r2, int c1, int c2, int color) {
        float l = calLeft(), t = calTop(), r = calRight(), b = calBottom();
        float cw = (r - l) / 8f, ch = (b - t) / 8f;
        int minR = Math.min(r1, r2), maxR = Math.max(r1, r2);
        int minC = Math.min(c1, c2), maxC = Math.max(c1, c2);
        return new HighlightShape(
                l + minC * cw, t + minR * ch,
                (maxC - minC + 1) * cw, (maxR - minR + 1) * ch,
                color);
    }

    private final Paint paint;
    private final Paint highlightPaint;
    private final Paint gridPaint;

    public DrawingView(Context c) { super(c); init(); }
    public DrawingView(Context c, AttributeSet a) { super(c, a); init(); }
    public DrawingView(Context c, AttributeSet a, int d) { super(c, a, d); init(); }

    private void init() {
        paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(10f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);

        highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        highlightPaint.setStyle(Paint.Style.FILL);
        highlightPaint.setAlpha(110);

        gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        gridPaint.setColor(0x55FFFFFF);
        gridPaint.setStrokeWidth(2f);
        gridPaint.setStyle(Paint.Style.STROKE);
    }

    public void setMode(int m) { mode = m; }
    public void setColor(int c) { color = c; }

    public void clear() { shapes.clear(); currentShape = null; invalidate(); }
    public void undo() {
        if (!shapes.isEmpty()) { shapes.remove(shapes.size() - 1); invalidate(); }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();

        if (mode == MODE_CALIBRATE) {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                if (calStep == 0) {
                    calFL = Math.max(0f, Math.min(1f, x / getWidth()));
                    calFT = Math.max(0f, Math.min(1f, y / getHeight()));
                    calStep = 1;
                    if (calListener != null) calListener.onCalibrationStep(1);
                } else if (calStep == 1) {
                    calFR = Math.max(0f, Math.min(1f, x / getWidth()));
                    calFB = Math.max(0f, Math.min(1f, y / getHeight()));
                    if (calFR < calFL) { float t = calFL; calFL = calFR; calFR = t; }
                    if (calFB < calFT) { float t = calFT; calFT = calFB; calFB = t; }
                    calibrated = true;
                    calStep = 0;
                    setMode(MODE_ARROW);
                    if (calListener != null) {
                        calListener.onCalibrationComplete(calFL, calFT, calFR, calFB);
                    }
                }
                invalidate();
            }
            return true;
        }

        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                startX = x; startY = y;
                drawing = true;
                anchorRow = -1; anchorCol = -1;

                if (mode == MODE_FREEHAND) {
                    FreehandShape fs = new FreehandShape(color);
                    fs.points.add(new float[]{x, y});
                    currentShape = fs;

                } else if (mode == MODE_ARROW) {
                    float[] snapped = snapToCellCenter(x, y);
                    startX = snapped[0]; startY = snapped[1];
                    currentShape = new ArrowShape(startX, startY, x, y, color);

                } else if (mode == MODE_HIGHLIGHT) {
                    if (snapEnabled && calibrated) {
                        int[] cell = cellOf(x, y);
                        if (cell[0] >= 0) {
                            anchorRow = cell[0]; anchorCol = cell[1];
                            currentShape = makeCellHighlight(cell[0], cell[0], cell[1], cell[1], color);
                        } else {
                            currentShape = new HighlightShape(x, y, 0, 0, color);
                        }
                    } else {
                        currentShape = new HighlightShape(x, y, 0, 0, color);
                    }

                } else if (mode == MODE_ERASE) {
                    eraseAt(x, y);
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (!drawing) return true;

                if (mode == MODE_FREEHAND && currentShape instanceof FreehandShape) {
                    ((FreehandShape) currentShape).points.add(new float[]{x, y});

                } else if (mode == MODE_ARROW && currentShape instanceof ArrowShape) {
                    float[] snapped = snapToCellCenter(x, y);
                    ((ArrowShape) currentShape).toX = snapped[0];
                    ((ArrowShape) currentShape).toY = snapped[1];

                } else if (mode == MODE_HIGHLIGHT && anchorRow >= 0) {
                    int[] cell = cellOf(x, y);
                    if (cell[0] >= 0) {
                        currentShape = makeCellHighlight(anchorRow, cell[0], anchorCol, cell[1], color);
                    }

                } else if (mode == MODE_HIGHLIGHT && currentShape instanceof HighlightShape) {
                    ((HighlightShape) currentShape).w = x - startX;
                    ((HighlightShape) currentShape).h = y - startY;

                } else if (mode == MODE_ERASE) {
                    eraseAt(x, y);
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
                if (!drawing) return true;
                drawing = false;

                if (mode == MODE_ARROW && currentShape instanceof ArrowShape) {
                    ArrowShape a = (ArrowShape) currentShape;
                    if (Math.abs(a.fromX - a.toX) < 5 && Math.abs(a.fromY - a.toY) < 5) {
                        currentShape = null;
                    } else {
                        shapes.add(currentShape);
                        currentShape = null;
                    }

                } else if (mode == MODE_HIGHLIGHT && currentShape instanceof HighlightShape) {
                    HighlightShape h = (HighlightShape) currentShape;
                    if (anchorRow < 0 && Math.abs(h.w) < 20 && Math.abs(h.h) < 20) {
                        int size = Math.max(getWidth() / 8, 60);
                        h.w = size; h.h = size;
                    }
                    shapes.add(currentShape);
                    currentShape = null;
                    anchorRow = -1; anchorCol = -1;

                } else if (mode == MODE_FREEHAND && currentShape != null) {
                    shapes.add(currentShape);
                    currentShape = null;
                }
                invalidate();
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void eraseAt(float x, float y) {
        for (int i = shapes.size() - 1; i >= 0; i--) {
            if (shapes.get(i).contains(x, y)) shapes.remove(i);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        if (calibrated && snapEnabled && mode != MODE_CALIBRATE) {
            drawGrid(canvas);
        }

        for (Shape s : shapes) drawShape(canvas, s);
        if (currentShape != null) drawShape(canvas, currentShape);

        if (mode == MODE_CALIBRATE && calStep == 1) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.YELLOW);
            p.setStrokeWidth(5f);
            p.setStyle(Paint.Style.STROKE);
            float px = calFL * getWidth();
            float py = calFT * getHeight();
            canvas.drawCircle(px, py, 22, p);
            canvas.drawLine(px - 34, py, px + 34, py, p);
            canvas.drawLine(px, py - 34, px, py + 34, p);
        }
    }

    private void drawGrid(Canvas canvas) {
        float l = calLeft(), t = calTop(), r = calRight(), b = calBottom();
        float cw = (r - l) / 8f, ch = (b - t) / 8f;
        for (int i = 0; i <= 8; i++) {
            canvas.drawLine(l + i * cw, t, l + i * cw, b, gridPaint);
            canvas.drawLine(l, t + i * ch, r, t + i * ch, gridPaint);
        }
    }

    private void drawShape(Canvas canvas, Shape s) {
        if (s instanceof ArrowShape) {
            ArrowShape a = (ArrowShape) s;
            paint.setColor(a.color);
            paint.setStrokeWidth(10f);
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(a.fromX, a.fromY, a.toX, a.toY, paint);

            double angle = Math.atan2(a.toY - a.fromY, a.toX - a.fromX);
            float headLen = 42f;
            float headAngle = (float) Math.toRadians(32);
            float x1 = a.toX - headLen * (float) Math.cos(angle - headAngle);
            float y1 = a.toY - headLen * (float) Math.sin(angle - headAngle);
            float x2 = a.toX - headLen * (float) Math.cos(angle + headAngle);
            float y2 = a.toY - headLen * (float) Math.sin(angle + headAngle);
            Path path = new Path();
            path.moveTo(x1, y1);
            path.lineTo(a.toX, a.toY);
            path.lineTo(x2, y2);
            paint.setStrokeWidth(12f);
            canvas.drawPath(path, paint);

        } else if (s instanceof HighlightShape) {
            HighlightShape h = (HighlightShape) s;
            highlightPaint.setColor(h.color);
            highlightPaint.setAlpha(110);
            float l = Math.min(h.x, h.x + h.w);
            float t = Math.min(h.y, h.y + h.h);
            float r = Math.max(h.x, h.x + h.w);
            float b = Math.max(h.y, h.y + h.h);
            canvas.drawRect(l, t, r, b, highlightPaint);

        } else if (s instanceof FreehandShape) {
            FreehandShape f = (FreehandShape) s;
            paint.setColor(f.color);
            paint.setStrokeWidth(8f);
            paint.setStyle(Paint.Style.STROKE);
            if (f.points.size() > 1) {
                Path path = new Path();
                path.moveTo(f.points.get(0)[0], f.points.get(0)[1]);
                for (int i = 1; i < f.points.size(); i++) {
                    path.lineTo(f.points.get(i)[0], f.points.get(i)[1]);
                }
                canvas.drawPath(path, paint);
            }
        }
    }

    static abstract class Shape { abstract boolean contains(float x, float y); }

    static class ArrowShape extends Shape {
        float fromX, fromY, toX, toY; int color;
        ArrowShape(float fx, float fy, float tx, float ty, int c) {
            fromX=fx; fromY=fy; toX=tx; toY=ty; color=c;
        }
        @Override boolean contains(float x, float y) {
            float dx = toX - fromX, dy = toY - fromY;
            float len2 = dx*dx + dy*dy;
            if (len2 < 1) return false;
            float t = ((x - fromX)*dx + (y - fromY)*dy) / len2;
            t = Math.max(0f, Math.min(1f, t));
            float px = fromX + t*dx, py = fromY + t*dy;
            return Math.hypot(x-px, y-py) < 32f;
        }
    }

    static class HighlightShape extends Shape {
        float x, y, w, h; int color;
        HighlightShape(float x, float y, float w, float h, int c) {
            this.x=x; this.y=y; this.w=w; this.h=h; this.color=c;
        }
        @Override boolean contains(float px, float py) {
            float l = Math.min(x, x+w), t = Math.min(y, y+h);
            float r = Math.max(x, x+w), b = Math.max(y, y+h);
            return px >= l && px <= r && py >= t && py <= b;
        }
    }

    static class FreehandShape extends Shape {
        final List<float[]> points = new ArrayList<>();
        int color;
        FreehandShape(int c) { color = c; }
        @Override boolean contains(float px, float py) {
            for (float[] p : points) {
                if (Math.hypot(p[0]-px, p[1]-py) < 30f) return true;
            }
            return false;
        }
    }
}
