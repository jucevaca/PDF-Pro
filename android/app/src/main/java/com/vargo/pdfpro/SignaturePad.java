package com.vargo.pdfpro;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

final class SignaturePad extends View {
    private final List<PointF> points = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    SignaturePad(Context context) {
        super(context);
        setContentDescription("Signature drawing area");
        paint.setColor(0xff10294a);
        paint.setStrokeWidth(4);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override protected void onMeasure(int width, int height) {
        setMeasuredDimension(MeasureSpec.getSize(width),
            resolveSize((int) (190 * getResources().getDisplayMetrics().density), height));
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawColor(Color.WHITE);
        PointF previous = null;
        for (PointF point : points) {
            if (point != null && previous != null) canvas.drawLine(previous.x, previous.y, point.x, point.y, paint);
            previous = point;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                if (!points.isEmpty()) points.add(null);
                points.add(new PointF(event.getX(), event.getY()));
            }
            case MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> points.add(new PointF(event.getX(), event.getY()));
            default -> { return true; }
        }
        invalidate();
        if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }

    List<PointF> normalized() {
        if (points.isEmpty()) return new ArrayList<>();
        RectF bounds = new RectF(points.get(0).x, points.get(0).y, points.get(0).x, points.get(0).y);
        for (PointF point : points) {
            if (point == null) continue;
            bounds.left = Math.min(bounds.left, point.x);
            bounds.top = Math.min(bounds.top, point.y);
            bounds.right = Math.max(bounds.right, point.x);
            bounds.bottom = Math.max(bounds.bottom, point.y);
        }
        List<PointF> normalized = new ArrayList<>();
        if (bounds.width() < 4 || bounds.height() < 2) return normalized;
        for (PointF point : points) normalized.add(point == null ? null :
            new PointF((point.x - bounds.left) / bounds.width(), (point.y - bounds.top) / bounds.height()));
        return normalized;
    }
}
