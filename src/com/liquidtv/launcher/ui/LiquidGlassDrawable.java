package com.liquidtv.launcher.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import com.liquidtv.launcher.util.ColorUtil;

/**
 * Authentic iOS 26 Liquid Glass rounded surface with layered translucent fill,
 * top inner caustic sheen, and directional dual-specular refraction rim.
 */
public final class LiquidGlassDrawable extends Drawable {
    private final float cornerRadius;
    private int fillTop;
    private int fillBottom;
    private int rimStart;
    private int rimMid;
    private int rimEnd;
    private float rimWidth;
    private boolean innerSheen;
    private int tintColor;
    private float tintAlpha;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF sheenRect = new RectF();

    public LiquidGlassDrawable(float cornerRadius, int fillTop, int fillBottom, int rimStart, int rimEnd, float rimWidth) {
        this.cornerRadius = cornerRadius;
        this.fillTop = fillTop;
        this.fillBottom = fillBottom;
        this.rimStart = rimStart;
        this.rimMid = ColorUtil.withAlpha(0xFFFFFFFF, 0x24);
        this.rimEnd = rimEnd;
        this.rimWidth = rimWidth;
        this.innerSheen = true;
        this.rimPaint.setStyle(Paint.Style.STROKE);
        this.rimPaint.setStrokeWidth(rimWidth);
    }

    public static LiquidGlassDrawable pill(float radius, boolean active, int accentColor) {
        if (active) {
            return new LiquidGlassDrawable(
                radius,
                ColorUtil.blend(0x52FFFFFF, accentColor, 0.25f),
                ColorUtil.blend(0x28FFFFFF, accentColor, 0.18f),
                0xE6FFFFFF,
                ColorUtil.withAlpha(accentColor, 0xB0),
                2.0f
            );
        }
        return new LiquidGlassDrawable(
            radius,
            0x28FFFFFF,
            0x12FFFFFF,
            0x88FFFFFF,
            0x32FFFFFF,
            1.25f
        );
    }

    public static LiquidGlassDrawable dock(float radius) {
        LiquidGlassDrawable d = new LiquidGlassDrawable(
            radius,
            0x2FFFFFFF,
            0x140E1624,
            0x9CFFFFFF,
            0x44C8E8FF,
            1.6f
        );
        d.rimMid = 0x20FFFFFF;
        return d;
    }

    public static LiquidGlassDrawable panel(float radius) {
        LiquidGlassDrawable d = new LiquidGlassDrawable(
            radius,
            0xE0131826,
            0xE80A0E17,
            0x9AFFFFFF,
            0x48FFFFFF,
            1.6f
        );
        d.rimMid = 0x22FFFFFF;
        return d;
    }

    public void setInnerSheen(boolean enabled) {
        this.innerSheen = enabled;
        invalidateSelf();
    }

    public void setTint(int color, float alpha) {
        this.tintColor = color;
        this.tintAlpha = Math.max(0f, Math.min(1f, alpha));
        invalidateSelf();
    }

    public void updateStyle(int fillTop, int fillBottom, int rimStart, int rimEnd, float rimWidth) {
        this.fillTop = fillTop;
        this.fillBottom = fillBottom;
        this.rimStart = rimStart;
        this.rimEnd = rimEnd;
        this.rimWidth = rimWidth;
        this.rimPaint.setStrokeWidth(rimWidth);
        rebuildShaders(getBounds());
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        super.onBoundsChange(bounds);
        rebuildShaders(bounds);
    }

    private void rebuildShaders(Rect bounds) {
        if (bounds.width() <= 0 || bounds.height() <= 0) return;
        float half = rimWidth * 0.5f;
        rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half);
        sheenRect.set(rect.left + 1f, rect.top + 1f, rect.right - 1f, rect.top + rect.height() * 0.48f);

        fillPaint.setShader(new LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            fillTop, fillBottom, Shader.TileMode.CLAMP
        ));

        sheenPaint.setShader(new LinearGradient(
            sheenRect.left, sheenRect.top, sheenRect.left, sheenRect.bottom,
            0x2CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
        ));

        rimPaint.setShader(new LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            new int[] { rimStart, rimMid, rimEnd },
            new float[] { 0f, 0.46f, 1f },
            Shader.TileMode.CLAMP
        ));
    }

    @Override
    public void draw(Canvas canvas) {
        if (rect.width() <= 0 || rect.height() <= 0) return;
        float r = Math.min(cornerRadius, Math.min(rect.width(), rect.height()) * 0.5f);

        canvas.drawRoundRect(rect, r, r, fillPaint);

        if (tintAlpha > 0.005f) {
            tintPaint.setColor(ColorUtil.withAlpha(tintColor, (int) (tintAlpha * 255f)));
            canvas.drawRoundRect(rect, r, r, tintPaint);
        }

        if (innerSheen) {
            canvas.save();
            canvas.drawRoundRect(sheenRect, r, r * 0.72f, sheenPaint);
            canvas.restore();
        }

        if (rimWidth > 0f) {
            canvas.drawRoundRect(rect, r, r, rimPaint);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        fillPaint.setAlpha(alpha);
        rimPaint.setAlpha(alpha);
        sheenPaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        fillPaint.setColorFilter(colorFilter);
        rimPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
