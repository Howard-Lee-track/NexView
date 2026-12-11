package cn.nexview.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Uses the host's cursor type with a separate composited pointer layer. */
final class RemoteCursorSprite extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final Path hand = new Path();
    private final Path lines = new Path();
    private final float density;
    private int shape;

    RemoteCursorSprite(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(INVISIBLE);
        density = getResources().getDisplayMetrics().density;
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        arrow.moveTo(0, 0);
        arrow.lineTo(0, 15);
        arrow.lineTo(4, 11);
        arrow.lineTo(7, 17);
        arrow.lineTo(9, 16);
        arrow.lineTo(6, 10);
        arrow.lineTo(12, 10);
        arrow.close();
        hand.moveTo(-1.5f, 4);
        hand.lineTo(-1.5f, -8);
        hand.quadTo(0, -10, 1.5f, -8);
        hand.lineTo(1.5f, -2);
        hand.lineTo(7, -.5f);
        hand.quadTo(8, 1, 7, 4);
        hand.lineTo(5, 9);
        hand.lineTo(-2, 9);
        hand.lineTo(-6, 3);
        hand.quadTo(-7, 0, -4.5f, 1);
        hand.close();
    }

    int edge() { return Math.round(36 * density); }
    float anchor() { return 12 * density; }

    void setShape(int value) {
        if (value == shape) return;
        shape = value;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        int saved = canvas.save();
        canvas.translate(anchor(), anchor());
        canvas.scale(density, density);
        switch (shape) {
            case 3: case 13: case 14:
                silhouette(canvas, hand);
                break;
            case 4:
                silhouette(canvas, arrow);
                ring(canvas, 14, 3, 4, false);
                break;
            case 5:
                ring(canvas, 0, 0, 6, false);
                break;
            case 6:
                lines.rewind();
                segment(-8, 0, 8, 0);
                segment(0, -8, 0, 8);
                outline(canvas);
                break;
            case 7:
                lines.rewind();
                segment(0, -8, 0, 8);
                segment(-3, -8, 3, -8);
                segment(-3, 8, 3, 8);
                outline(canvas);
                break;
            case 11: case 12:
                ring(canvas, 0, 0, 6, true);
                break;
            case 10:
                resize(canvas, 0, true);
                resize(canvas, 90, true);
                break;
            case 15: case 25:
                resize(canvas, 0, true);
                break;
            case 16: case 26:
                resize(canvas, 90, true);
                break;
            case 17: resize(canvas, -90, false); break;
            case 18: resize(canvas, 0, false); break;
            case 19: resize(canvas, 90, false); break;
            case 20: resize(canvas, 180, false); break;
            case 21: resize(canvas, -45, false); break;
            case 22: resize(canvas, -135, false); break;
            case 23: resize(canvas, 45, false); break;
            case 24: resize(canvas, 135, false); break;
            case 27: resize(canvas, -45, true); break;
            case 28: resize(canvas, 45, true); break;
            default:
                silhouette(canvas, arrow);
                if (shape == 2 || shape == 8 || shape == 9) badge(canvas);
                break;
        }
        canvas.restoreToCount(saved);
    }

    private void segment(float ax, float ay, float bx, float by) {
        lines.moveTo(ax, ay);
        lines.lineTo(bx, by);
    }

    private void resize(Canvas canvas, int angle, boolean bothEnds) {
        int saved = canvas.save();
        canvas.rotate(angle);
        lines.rewind();
        segment(-7, 0, 7, 0);
        segment(3, -4, 7, 0);
        segment(7, 0, 3, 4);
        if (bothEnds) {
            segment(-3, -4, -7, 0);
            segment(-7, 0, -3, 4);
        }
        outline(canvas);
        canvas.restoreToCount(saved);
    }

    private void silhouette(Canvas canvas, Path path) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.BLACK);
        paint.setStrokeWidth(1.2f);
        canvas.drawPath(path, paint);
    }

    private void outline(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.BLACK);
        paint.setStrokeWidth(3.2f);
        canvas.drawPath(lines, paint);
        paint.setColor(Color.WHITE);
        paint.setStrokeWidth(1.35f);
        canvas.drawPath(lines, paint);
    }

    private void ring(Canvas canvas, float x, float y, float radius, boolean prohibited) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3.5f);
        paint.setColor(Color.BLACK);
        canvas.drawCircle(x, y, radius, paint);
        paint.setStrokeWidth(1.9f);
        paint.setColor(prohibited ? 0xFFFF4848 : 0xFF68BCFF);
        canvas.drawCircle(x, y, radius, paint);
        if (prohibited) canvas.drawLine(x - radius * .7f, y + radius * .7f,
                x + radius * .7f, y - radius * .7f, paint);
    }

    private void badge(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.BLACK);
        canvas.drawCircle(13, 13, 6, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(9);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(shape == 2 ? "?" : shape == 8 ? "↗" : "+", 13, 16, paint);
    }
}
