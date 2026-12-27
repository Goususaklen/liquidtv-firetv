package com.liquidtv.launcher.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Lightweight vector icons drawn directly via Canvas for razor-sharp rendering on 1080p & 4K TVs.
 */
public final class Icons {
    public static final int CONTROL_CENTER = 1;
    public static final int SETTINGS = 2;
    public static final int WIFI = 3;
    public static final int PHONE = 4;
    public static final int PLAY = 5;
    public static final int PIN = 6;
    public static final int INFO = 7;

    private Icons() {}

    public static Drawable make(final int type, final int color) {
        return new Drawable() {
            private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

            {
                stroke.setColor(color);
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setStrokeCap(Paint.Cap.ROUND);
                stroke.setStrokeJoin(Paint.Join.ROUND);
                fill.setColor(color);
                fill.setStyle(Paint.Style.FILL);
            }

            @Override
            public void draw(Canvas c) {
                Rect b = getBounds();
                float s = Math.min(b.width(), b.height());
                if (s <= 0) return;
                float cx = b.exactCenterX();
                float cy = b.exactCenterY();
                stroke.setStrokeWidth(Math.max(1.8f, s * 0.095f));

                c.save();
                switch (type) {
                    case CONTROL_CENTER: {
                        // Two iOS Control Center toggle capsules
                        float w = s * 0.34f;
                        float h = s * 0.14f;
                        float r = h;
                        c.drawRoundRect(new RectF(cx - w, cy - s * 0.24f, cx + w, cy - s * 0.24f + h * 1.4f), r, r, stroke);
                        c.drawCircle(cx - w * 0.48f, cy - s * 0.24f + h * 0.7f, h * 0.48f, fill);
                        c.drawRoundRect(new RectF(cx - w, cy + s * 0.06f, cx + w, cy + s * 0.06f + h * 1.4f), r, r, stroke);
                        c.drawCircle(cx + w * 0.48f, cy + s * 0.06f + h * 0.7f, h * 0.48f, fill);
                        break;
                    }
                    case SETTINGS: {
                        float rOuter = s * 0.31f;
                        float rInner = s * 0.13f;
                        c.drawCircle(cx, cy, rOuter * 0.72f, stroke);
                        c.drawCircle(cx, cy, rInner * 0.65f, fill);
                        for (int i = 0; i < 8; i++) {
                            double ang = i * Math.PI / 4.0;
                            float x1 = cx + (float) Math.cos(ang) * rOuter * 0.78f;
                            float y1 = cy + (float) Math.sin(ang) * rOuter * 0.78f;
                            float x2 = cx + (float) Math.cos(ang) * rOuter * 1.12f;
                            float y2 = cy + (float) Math.sin(ang) * rOuter * 1.12f;
                            c.drawLine(x1, y1, x2, y2, stroke);
                        }
                        break;
                    }
                    case WIFI: {
                        float by = cy + s * 0.24f;
                        c.drawCircle(cx, by, s * 0.06f, fill);
                        float[] rs = { s * 0.19f, s * 0.32f, s * 0.45f };
                        for (float r : rs) {
                            RectF oval = new RectF(cx - r, by - r, cx + r, by + r);
                            c.drawArc(oval, -135f, 90f, false, stroke);
                        }
                        break;
                    }
                    case PHONE: {
                        float pw = s * 0.24f;
                        float ph = s * 0.37f;
                        c.drawRoundRect(new RectF(cx - pw, cy - ph, cx + pw, cy + ph), s * 0.08f, s * 0.08f, stroke);
                        c.drawLine(cx - pw * 0.35f, cy + ph * 0.62f, cx + pw * 0.35f, cy + ph * 0.62f, stroke);
                        break;
                    }
                    case PLAY: {
                        Path p = new Path();
                        float r = s * 0.28f;
                        p.moveTo(cx - r * 0.55f, cy - r * 0.85f);
                        p.lineTo(cx + r * 0.92f, cy);
                        p.lineTo(cx - r * 0.55f, cy + r * 0.85f);
                        p.close();
                        c.drawPath(p, fill);
                        break;
                    }
                    case PIN: {
                        float r = s * 0.20f;
                        c.drawCircle(cx, cy - s * 0.10f, r, stroke);
                        c.drawLine(cx, cy + s * 0.10f, cx, cy + s * 0.34f, stroke);
                        break;
                    }
                    case INFO: {
                        c.drawCircle(cx, cy, s * 0.34f, stroke);
                        c.drawCircle(cx, cy - s * 0.14f, s * 0.042f, fill);
                        c.drawLine(cx, cy - s * 0.01f, cx, cy + s * 0.19f, stroke);
                        break;
                    }
                    default:
                        break;
                }
                c.restore();
            }

            @Override public void setAlpha(int alpha) { stroke.setAlpha(alpha); fill.setAlpha(alpha); }
            @Override public void setColorFilter(ColorFilter cf) { stroke.setColorFilter(cf); fill.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }
}
