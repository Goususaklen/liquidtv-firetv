package com.liquidtv.launcher.util;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

public final class ColorUtil {
    private ColorUtil() {}

    public static int withAlpha(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00FFFFFF);
    }

    public static int blend(int c1, int c2, float t) {
        t = Math.max(0f, Math.min(1f, t));
        float inv = 1f - t;
        int a = (int) (Color.alpha(c1) * inv + Color.alpha(c2) * t);
        int r = (int) (Color.red(c1) * inv + Color.red(c2) * t);
        int g = (int) (Color.green(c1) * inv + Color.green(c2) * t);
        int b = (int) (Color.blue(c1) * inv + Color.blue(c2) * t);
        return Color.argb(a, r, g, b);
    }

    public static int darken(int color, float factor) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[2] = Math.max(0f, Math.min(1f, hsv[2] * factor));
        return Color.HSVToColor(Color.alpha(color), hsv);
    }

    public static int boostVibrant(int color, float minSat, float minVal) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.max(minSat, Math.min(0.88f, hsv[1]));
        hsv[2] = Math.max(minVal, Math.min(0.95f, hsv[2]));
        return Color.HSVToColor(255, hsv);
    }

    public static int shiftHue(int color, float deg) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[0] = (hsv[0] + deg + 360f) % 360f;
        return Color.HSVToColor(Color.alpha(color), hsv);
    }

    public static Bitmap drawableToBitmap(Drawable drawable, int w, int h) {
        if (drawable == null) return null;
        if (drawable instanceof BitmapDrawable) {
            Bitmap b = ((BitmapDrawable) drawable).getBitmap();
            if (b != null && !b.isRecycled()) {
                return Bitmap.createScaledBitmap(b, w, h, true);
            }
        }
        Bitmap bm = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);
        drawable.setBounds(0, 0, c.getWidth(), c.getHeight());
        drawable.draw(c);
        return bm;
    }

    public static int[] extractPalette(Drawable drawable, int fallback) {
        if (drawable == null) {
            return new int[] { fallback, shiftHue(fallback, 42f) };
        }
        try {
            Bitmap sample = drawableToBitmap(drawable, 20, 20);
            if (sample == null) {
                return new int[] { fallback, shiftHue(fallback, 42f) };
            }
            float bestScore = -1f;
            int bestColor = fallback;
            long rSum = 0, gSum = 0, bSum = 0, count = 0;
            float[] hsv = new float[3];

            for (int y = 0; y < sample.getHeight(); y++) {
                for (int x = 0; x < sample.getWidth(); x++) {
                    int px = sample.getPixel(x, y);
                    int a = Color.alpha(px);
                    if (a < 180) continue;
                    Color.colorToHSV(px, hsv);
                    float sat = hsv[1];
                    float val = hsv[2];
                    if (val < 0.14f) continue;
                    rSum += Color.red(px);
                    gSum += Color.green(px);
                    bSum += Color.blue(px);
                    count++;
                    // Prefer lively mid-bright saturated colors for ambient glass halo
                    float score = sat * 2.2f + (1f - Math.abs(val - 0.65f));
                    if (score > bestScore && sat > 0.18f) {
                        bestScore = score;
                        bestColor = px;
                    }
                }
            }
            sample.recycle();
            if (bestScore < 0f && count > 0) {
                bestColor = Color.rgb((int) (rSum / count), (int) (gSum / count), (int) (bSum / count));
            }
            int primary = boostVibrant(bestColor, 0.42f, 0.72f);
            int secondary = shiftHue(primary, 38f);
            return new int[] { primary, secondary };
        } catch (Throwable ignored) {
            return new int[] { fallback, shiftHue(fallback, 42f) };
        }
    }
}
