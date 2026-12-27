package com.liquidtv.launcher.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.liquidtv.launcher.model.AppItem;
import com.liquidtv.launcher.util.ColorUtil;

/**
 * tvOS-style Liquid Glass app tile with spring scale, adaptive outer glow,
 * dual specular glass rim, and animated diagonal light sheen on D-pad focus.
 */
public final class AppTileView extends LinearLayout {
    public interface Listener {
        void onTileFocused(AppItem item, AppTileView view);
        void onTileClicked(AppItem item);
        void onTileLongClicked(AppItem item);
    }

    private final AppItem item;
    private final boolean compactDock;
    private final boolean squircle;
    private final CardSurface card;
    private final TextView labelView;
    private final View pinDot;
    private final Listener listener;

    private float sheenProgress = -1f;
    private ValueAnimator sheenAnim;

    public AppTileView(Context ctx, AppItem item, int cardW, int cardH, boolean compactDock, boolean squircle, Listener listener) {
        super(ctx);
        this.item = item;
        this.compactDock = compactDock;
        this.squircle = squircle;
        this.listener = listener;

        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setClipChildren(false);
        setClipToPadding(false);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setClickable(true);
        setLongClickable(true);

        float radius = dp(squircle ? 24f : (compactDock ? 18f : 16f));
        card = new CardSurface(ctx, item, radius, squircle);
        LayoutParams cardLp = new LayoutParams(cardW, cardH);
        addView(card, cardLp);

        // Tiny glowing pinned indicator dot inside top-right corner of card
        pinDot = new View(ctx);
        LiquidGlassDrawable dotBg = new LiquidGlassDrawable(dp(5f), 0xEEFFFFFF, 0xCCFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0f);
        pinDot.setBackground(dotBg);
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dp(7f), dp(7f), Gravity.TOP | Gravity.END);
        dotLp.setMargins(0, dp(9f), dp(9f), 0);
        pinDot.setVisibility(item.isPinned && !compactDock ? VISIBLE : GONE);
        card.addView(pinDot, dotLp);

        // Crisp title below card (always subtle in grid, brightens on focus)
        labelView = new TextView(ctx);
        labelView.setText(item.label);
        labelView.setTextColor(compactDock ? 0x00FFFFFF : 0xB8FFFFFF);
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, compactDock ? 12.5f : 13f);
        labelView.setSingleLine(true);
        labelView.setEllipsize(TextUtils.TruncateAt.END);
        labelView.setGravity(Gravity.CENTER);
        labelView.setShadowLayer(dp(4f), 0f, dp(1f), 0x99000000);
        LayoutParams lblLp = new LayoutParams(cardW + dp(12f), LayoutParams.WRAP_CONTENT);
        lblLp.topMargin = dp(compactDock ? 8f : 7f);
        addView(labelView, lblLp);

        setOnFocusChangeListener((v, hasFocus) -> applyFocus(hasFocus));
        setOnClickListener(v -> {
            if (listener != null) listener.onTileClicked(item);
        });
        setOnLongClickListener(v -> {
            if (listener != null) listener.onTileLongClicked(item);
            return true;
        });
    }

    public AppItem getItem() {
        return item;
    }

    private void applyFocus(boolean hasFocus) {
        float targetScale = hasFocus ? (compactDock ? 1.15f : 1.10f) : 1.0f;
        float targetTy = hasFocus ? -dp(compactDock ? 7f : 4f) : 0f;
        float targetZ = hasFocus ? dp(24f) : 0f;

        animate().cancel();
        animate()
            .scaleX(targetScale)
            .scaleY(targetScale)
            .translationY(targetTy)
            .translationZ(targetZ)
            .setDuration(hasFocus ? 220L : 170L)
            .setInterpolator(hasFocus ? new OvershootInterpolator(1.35f) : new DecelerateInterpolator())
            .start();

        card.setFocusedState(hasFocus);
        if (hasFocus) {
            labelView.setTextColor(0xFFFFFFFF);
            labelView.animate().alpha(1f).setDuration(160L).start();
            triggerSheen();
            if (listener != null) listener.onTileFocused(item, this);
        } else {
            labelView.setTextColor(compactDock ? 0x00FFFFFF : 0xB8FFFFFF);
            if (sheenAnim != null) sheenAnim.cancel();
            sheenProgress = -1f;
            card.invalidate();
        }
    }

    private void triggerSheen() {
        if (sheenAnim != null) sheenAnim.cancel();
        sheenAnim = ValueAnimator.ofFloat(-0.35f, 1.35f);
        sheenAnim.setDuration(680L);
        sheenAnim.setInterpolator(new DecelerateInterpolator());
        sheenAnim.addUpdateListener(a -> {
            sheenProgress = (float) a.getAnimatedValue();
            card.invalidate();
        });
        sheenAnim.start();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private final class CardSurface extends FrameLayout {
        private final float radius;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clipPath = new Path();
        private final RectF rect = new RectF();
        private boolean focused = false;

        CardSurface(Context ctx, AppItem item, float radius, boolean squircle) {
            super(ctx);
            this.radius = radius;
            setWillNotDraw(false);
            setClipChildren(true);
            setClipToOutline(true);
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });

            ImageView art = new ImageView(ctx);
            Drawable banner = (!squircle && item.banner != null) ? item.banner : null;
            if (banner != null) {
                art.setImageDrawable(banner);
                art.setScaleType(ImageView.ScaleType.CENTER_CROP);
                addView(art, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            } else {
                // Cohesive iOS frosted glass icon card for sideloaded or squircle apps
                int iconSize = squircle ? dp(54f) : dp(50f);
                art.setImageDrawable(item.icon);
                art.setScaleType(ImageView.ScaleType.FIT_CENTER);
                LayoutParams lp = new LayoutParams(iconSize, iconSize, Gravity.CENTER);
                addView(art, lp);
            }

            rimPaint.setStyle(Paint.Style.STROKE);
        }

        void setFocusedState(boolean f) {
            this.focused = f;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            rect.set(0, 0, w, h);
            clipPath.reset();
            clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW);

            int top = ColorUtil.blend(0xD8131A2B, item.accentColor, 0.34f);
            int bot = ColorUtil.blend(0xE80A0F1A, item.secondaryColor, 0.24f);
            bgPaint.setShader(new LinearGradient(0, 0, w, h, top, bot, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            canvas.save();
            canvas.clipPath(clipPath);
            canvas.drawRect(rect, bgPaint);

            // Soft top liquid caustic sheen
            glowPaint.setShader(new LinearGradient(
                0, 0, 0, h * 0.56f,
                focused ? 0x42FFFFFF : 0x22FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
            ));
            canvas.drawRect(0, 0, w, h * 0.56f, glowPaint);
            canvas.restore();
            super.onDraw(canvas);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            canvas.save();
            canvas.clipPath(clipPath);

            // Animated diagonal refraction sweep on focus
            if (sheenProgress >= -0.3f && sheenProgress <= 1.3f) {
                float sx = w * sheenProgress;
                float sw = w * 0.38f;
                sheenPaint.setShader(new LinearGradient(
                    sx - sw, 0, sx + sw, h * 0.7f,
                    new int[] { 0x00FFFFFF, 0x52FFFFFF, 0x00FFFFFF },
                    new float[] { 0f, 0.5f, 1f },
                    Shader.TileMode.CLAMP
                ));
                canvas.drawRect(rect, sheenPaint);
            }
            canvas.restore();

            // Crisp dual-specular Liquid Glass border rim
            float strokeW = focused ? dp(2.6f) : dp(1.1f);
            float half = strokeW * 0.5f;
            RectF rimRect = new RectF(half, half, w - half, h - half);
            rimPaint.setStrokeWidth(strokeW);
            rimPaint.setShader(new LinearGradient(
                0, 0, w, h,
                focused
                    ? new int[] { 0xFFFFFFFF, ColorUtil.withAlpha(item.accentColor, 0xD8), 0xE8FFFFFF }
                    : new int[] { 0x80FFFFFF, 0x18FFFFFF, 0x48FFFFFF },
                new float[] { 0f, 0.5f, 1f },
                Shader.TileMode.CLAMP
            ));
            canvas.drawRoundRect(rimRect, radius - half, radius - half, rimPaint);
        }
    }
}
