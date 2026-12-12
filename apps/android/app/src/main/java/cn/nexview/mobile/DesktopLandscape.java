package cn.nexview.mobile;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** A non-sensitive placeholder, built once per tile size. */
final class DesktopLandscape extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path far = new Path(), near = new Path();
    private final boolean blue;
    private Shader sky;

    DesktopLandscape(int seed) { blue = (seed & 1) != 0; }

    private void ridge(Path path, float... points) {
        path.reset();
        float w = getBounds().width(), h = getBounds().height();
        path.moveTo(0, h);
        for (int i = 0; i < points.length; i += 2) path.lineTo(points[i] * w, points[i+1] * h);
        path.lineTo(w, h);
        path.close();
    }

    @Override protected void onBoundsChange(Rect bounds) {
        sky = new LinearGradient(0,0,bounds.width(),bounds.height(),
                blue ? 0xff879bb9 : 0xff408c9e, blue ? 0xffd4e7e9 : 0xffd6e6ce, Shader.TileMode.CLAMP);
        ridge(far,0,.33f,.18f,.55f,.32f,.44f,.49f,.68f,.75f,.55f,.9f,.32f,1,.47f);
        ridge(near,0,.6f,.18f,.78f,.43f,.67f,.61f,.81f,.85f,.57f,1,.51f);
    }

    @Override public void draw(Canvas canvas) {
        int save = canvas.save();
        Rect r = getBounds();
        canvas.translate(r.left, r.top);
        if (blue) canvas.scale(-1,1,r.width()*.5f,0);
        paint.setShader(sky);
        canvas.drawRect(0,0,r.width(),r.height(),paint);
        paint.setShader(null);
        paint.setColor(0xffffedbd);
        canvas.drawCircle(r.width()*.66f,r.height()*.4f,r.height()*.135f,paint);
        paint.setColor(blue ? 0xff7487ab : 0xff497f8b);
        canvas.drawPath(far,paint);
        paint.setColor(blue ? 0xff384a69 : 0xff154656);
        canvas.drawPath(near,paint);
        canvas.restoreToCount(save);
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
