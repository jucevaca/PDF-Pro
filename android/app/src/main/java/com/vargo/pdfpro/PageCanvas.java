package com.vargo.pdfpro;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

final class PageCanvas extends View {
    interface Mark { void apply(List<PointF> points); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF display = new RectF();
    private final List<PointF> points = new ArrayList<>();
    private final ScaleGestureDetector scale;
    private Bitmap bitmap;
    private Mark mark;
    private float zoom = 1, panX, panY, lastX, lastY;
    private boolean pinched;
    int inkColor = Color.BLUE;
    float inkWidth = 3;
    int backdrop = Color.rgb(226, 233, 242);

    PageCanvas(Context context) {
        super(context);
        setContentDescription("PDF page. Pinch to zoom.");
        scale = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector event) {
                float before = zoom;
                zoom = Math.max(1, Math.min(6, zoom * event.getScaleFactor()));
                float x = event.getFocusX() - getWidth() / 2f;
                float y = event.getFocusY() - getHeight() / 2f;
                panX = x - (x - panX) * zoom / before;
                panY = y - (y - panY) * zoom / before;
                pinched = true;
                points.clear();
                invalidate();
                return true;
            }
        });
    }

    void setPage(Bitmap value, boolean reset) {
        if (bitmap != null) bitmap.recycle();
        bitmap = value;
        if (reset) { zoom = 1; panX = panY = 0; }
        invalidate();
    }

    void mark(Mark callback) {
        mark = callback;
        points.clear();
        invalidate();
    }

    private void layoutPage() {
        if (bitmap == null) return;
        float fit = Math.min((getWidth() - 20f) / bitmap.getWidth(), (getHeight() - 20f) / bitmap.getHeight());
        float width = bitmap.getWidth() * fit * zoom;
        float height = bitmap.getHeight() * fit * zoom;
        float maxX = Math.max(0, (width - getWidth()) / 2 + 10);
        float maxY = Math.max(0, (height - getHeight()) / 2 + 10);
        panX = Math.max(-maxX, Math.min(maxX, panX));
        panY = Math.max(-maxY, Math.min(maxY, panY));
        float left = (getWidth() - width) / 2 + panX;
        float top = (getHeight() - height) / 2 + panY;
        display.set(left, top, left + width, top + height);
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawColor(backdrop);
        if (bitmap == null) return;
        layoutPage();
        canvas.drawBitmap(bitmap, null, display, paint);
        if (points.size() < 2) return;
        paint.setColor(inkColor);
        paint.setStrokeWidth(inkWidth);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 1; i < points.size(); i++) {
            PointF a = points.get(i - 1);
            PointF b = points.get(i);
            canvas.drawLine(display.left + a.x * display.width(), display.top + a.y * display.height(),
                display.left + b.x * display.width(), display.top + b.y * display.height(), paint);
        }
    }

    @Override public boolean onTouchEvent(android.view.MotionEvent event) {
        if (bitmap == null) return false;
        scale.onTouchEvent(event);
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                lastX = x; lastY = y; pinched = false; points.clear();
                if (mark != null && display.contains(x, y)) points.add(normalized(x, y));
            }
            case MotionEvent.ACTION_MOVE -> {
                if (!scale.isInProgress() && !pinched) {
                    if (mark == null) {
                        panX += x - lastX; panY += y - lastY;
                    } else if (!points.isEmpty()) points.add(normalized(x, y));
                    invalidate();
                }
                lastX = x; lastY = y;
            }
            case MotionEvent.ACTION_UP -> {
                if (mark != null && !pinched && !points.isEmpty()) {
                    points.add(normalized(x, y));
                    mark.apply(new ArrayList<>(points));
                }
                points.clear();
                invalidate();
                performClick();
            }
            case MotionEvent.ACTION_CANCEL -> { points.clear(); invalidate(); }
            default -> { }
        }
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }

    private PointF normalized(float x, float y) {
        return new PointF(clamp((x - display.left) / display.width()),
            clamp((y - display.top) / display.height()));
    }

    private static float clamp(float value) { return Math.max(0, Math.min(1, value)); }
}
