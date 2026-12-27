package com.liquidtv.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import com.liquidtv.launcher.model.LiquidTheme;
import com.liquidtv.launcher.util.ColorUtil;

/**
 * Smooth, low-overhead animated aurora mesh backdrop designed for Fire TV Sticks.
 * Cross-fades smoothly to echo the focused app's dominant accent color.
 */
public final class LiquidBackdropView extends View {
    private LiquidTheme theme = LiquidTheme.ALL[0];
    private int currentAccent;
    private int targetAccent;
    private int currentAccent2;
    private int targetAccent2;
    private int glowLevel = 1; // 0=low, 1=med, 2=high

    private boolean running = false;
    private long startMs = SystemClock.uptimeMillis();

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint vignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int lastW = -1;
    private int lastH = -1;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            currentAccent = ColorUtil.blend(currentAccent, targetAccent, 0.08f);
            currentAccent2 = ColorUtil.blend(currentAccent2, targetAccent2, 0.08f);
            invalidate();
            postDelayed(this, 33L); // silky ~30fps, very gentle on Fire TV Stick GPU
        }
    };

    public LiquidBackdropView(Context ctx) {
        super(ctx);
        this.currentAccent = theme.orb1;
        this.targetAccent = theme.orb1;
        this.currentAccent2 = theme.orb2;
        this.targetAccent2 = theme.orb2;
        setWillNotDraw(false);
    }

    public void setTheme(LiquidTheme theme) {
        this.theme = theme;
        this.targetAccent = theme.orb1;
        this.targetAccent2 = theme.orb2;
        rebuildStaticShaders(getWidth(), getHeight());
        invalidate();
    }

    public void setFocusAccent(int primary, int secondary) {
        this.targetAccent = ColorUtil.blend(theme.orb1, primary, 0.72f);
        this.targetAccent2 = ColorUtil.blend(theme.orb2, secondary, 0.65f);
    }

    public void setGlowLevel(int level) {
        this.glowLevel = Math.max(0, Math.min(2, level));
        invalidate();
    }

    public void start() {
        if (running) return;
        running = true;
        startMs = SystemClock.uptimeMillis();
        removeCallbacks(tick);
        post(tick);
    }

    public void stop() {
        running = false;
        removeCallbacks(tick);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildStaticShaders(w, h);
    }

    private void rebuildStaticShaders(int w, int h) {
        if (w <= 0 || h <= 0) return;
        lastW = w;
        lastH = h;
        bgPaint.setShader(new LinearGradient(
            0, 0, w * 0.4f, h,
            theme.baseTop, theme.baseBottom, Shader.TileMode.CLAMP
        ));
        vignettePaint.setShader(new RadialGradient(
            w * 0.5f, h * 0.46f, Math.max(w, h) * 0.72f,
            0x00000000, 0x8803050A, Shader.TileMode.CLAMP
        ));
    }

    private void drawOrb(Canvas canvas, float cx, float cy, float radius, int color, int alpha) {
        if (alpha <= 0 || radius <= 0) return;
        orbPaint.setShader(new RadialGradient(
            cx, cy, radius,
            new int[] {
                ColorUtil.withAlpha(color, alpha),
                ColorUtil.withAlpha(color, alpha / 3),
                0x00000000
            },
            new float[] { 0f, 0.52f, 1f },
            Shader.TileMode.CLAMP
        ));
        canvas.drawCircle(cx, cy, radius, orbPaint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (w != lastW || h != lastH) {
            rebuildStaticShaders(w, h);
        }

        canvas.drawRect(0, 0, w, h, bgPaint);

        float t = (SystemClock.uptimeMillis() - startMs) * 0.00022f;
        float strength = glowLevel == 0 ? 0.45f : (glowLevel == 1 ? 0.80f : 1.05f);

        // 4 gently drifting liquid aurora spheres
        float x1 = w * (0.20f + 0.07f * (float) Math.sin(t * 1.1));
        float y1 = h * (0.24f + 0.06f * (float) Math.cos(t * 0.9));
        drawOrb(canvas, x1, y1, h * 0.78f, currentAccent, (int) (135 * strength));

        float x2 = w * (0.80f + 0.08f * (float) Math.cos(t * 0.85));
        float y2 = h * (0.22f + 0.07f * (float) Math.sin(t * 1.15));
        drawOrb(canvas, x2, y2, h * 0.74f, currentAccent2, (int) (118 * strength));

        float x3 = w * (0.62f + 0.09f * (float) Math.sin(t * 0.7 + 1.2));
        float y3 = h * (0.86f + 0.05f * (float) Math.cos(t * 1.05));
        drawOrb(canvas, x3, y3, h * 0.68f, theme.orb3, (int) (82 * strength));

        float x4 = w * (0.24f + 0.06f * (float) Math.cos(t * 1.2 + 2.1));
        float y4 = h * (0.82f + 0.05f * (float) Math.sin(t * 0.8));
        drawOrb(canvas, x4, y4, h * 0.56f, theme.orb4, (int) (78 * strength));

        // Soft TV edge vignette so white typography always pops cleanly
        canvas.drawRect(0, 0, w, h, vignettePaint);
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
