package com.dsh.pet;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** 对话气泡的玻璃质感背景：淡蓝白渐变 + 柔和高光描边 + 下方轻投影。 */
public class BubbleBg extends Drawable {
    private final float density;
    private final float radius;
    private final float marginX;
    private final float marginTop;
    private final float marginBottom;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private int alpha = 255;

    public BubbleBg(Context ctx) {
        density = ctx.getResources().getDisplayMetrics().density;
        radius = 18f * density;
        marginX = 2f * density;
        marginTop = 2f * density;
        marginBottom = 5f * density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Math.max(1f, 1.1f * density));
    }

    private static int withAlpha(int color, int a) {
        int aa = (((color >>> 24) * a) / 255);
        return (color & 0x00FFFFFF) | (aa << 24);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        float l = b.left + marginX;
        float t = b.top + marginTop;
        float rr = b.right - marginX;
        float bt = b.bottom - marginBottom;
        if (rr <= l || bt <= t) return;

        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);

        // 轻投影（两层）
        r.set(l - 0.6f * density, t + 1.2f * density, rr + 0.6f * density, bt + 2.2f * density);
        paint.setColor(withAlpha(0x1F1B2A4A, alpha));
        canvas.drawRoundRect(r, radius + 0.6f * density, radius + 0.6f * density, paint);
        r.set(l, t + 1.6f * density, rr, bt + 2.6f * density);
        paint.setColor(withAlpha(0x14203050, alpha));
        canvas.drawRoundRect(r, radius, radius, paint);

        // 玻璃渐变（暖白到淡蓝）
        // 先把 Paint 的颜色 alpha 复位：上面画投影时会把 Paint 的 alpha 改成 ~0.1，
        // setShader 不会重置它，不重置的话整块渐变会被乘成半透明。
        paint.setColor(0xFFFFFFFF);
        r.set(l, t, rr, bt);
        LinearGradient shader = new LinearGradient(l, t, l, bt,
                new int[]{
                        withAlpha(0xFFFFFFFF, alpha),
                        withAlpha(0xFFFBFDFF, alpha),
                        withAlpha(0xFFF3F8FF, alpha)
                }, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        paint.setShader(shader);
        canvas.drawRoundRect(r, radius, radius, paint);
        paint.setShader(null);

        // 高光描边
        stroke.setColor(withAlpha(0xB8D7E4F2, alpha));
        canvas.drawRoundRect(r, radius, radius, stroke);
    }

    @Override
    public void setAlpha(int a) {
        alpha = a;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        paint.setColorFilter(cf);
        stroke.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
