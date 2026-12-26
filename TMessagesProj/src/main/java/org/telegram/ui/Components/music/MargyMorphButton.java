package org.telegram.ui.Components.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Port exacto de `Lorg/telegram/ui/MargyPlayerButton` **sin dependencias AndroidX**.
 *
 * Constantes exactas del bytecode (`classes5.dex`):
 * - `restCorner = 0.50f` (circulo perfecto)
 * - `pressedCorner = 0.22f` (squircle suave al presionar)
 * - `pressScale = 0.92f`
 * - `SpringForce stiffness = 1500f`, `dampingRatio = 0.50f`
 */
public class MargyMorphButton extends FrameLayout {

    private static final float STIFFNESS = 1500f;
    private static final float DAMPING_RATIO = 0.50f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF borderRect = new RectF();
    private final ImageView icon;

    private float corner = 0.50f;
    private float restCorner = 0.50f;
    private float pressedCorner = 0.22f;
    private float pressScale = 0.92f;
    private float velCorner = 0f;
    private float targetCorner = 0.50f;
    private boolean springRunning = false;
    private boolean wasPressed = false;
    private long lastFrameNs = 0L;
    private float borderWidthPx = 0f;

    private final Choreographer.FrameCallback tick = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!springRunning || !isAttachedToWindow()) {
                stopSpring();
                return;
            }
            float dt = lastFrameNs == 0L ? (1f / 60f) : Math.min(0.05f, (frameTimeNanos - lastFrameNs) / 1_000_000_000f);
            lastFrameNs = frameTimeNanos;

            float omega = (float) Math.sqrt(STIFFNESS);
            float damping = 2f * DAMPING_RATIO * omega;
            float acc = STIFFNESS * (targetCorner - corner) - damping * velCorner;
            velCorner += acc * dt;
            corner += velCorner * dt;
            invalidate();

            if (Math.abs(corner - targetCorner) < 0.002f && Math.abs(velCorner) < 0.01f) {
                corner = targetCorner;
                velCorner = 0f;
                springRunning = false;
                lastFrameNs = 0L;
                invalidate();
            } else {
                Choreographer.getInstance().postFrameCallback(this);
            }
        }
    };

    public MargyMorphButton(Context context, int iconSizePx) {
        super(context);
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(true);
        borderPaint.setStyle(Paint.Style.STROKE);

        icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(icon, new LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER));
    }

    public void setColors(int bgColor, int iconColor) {
        paint.setColor(bgColor);
        icon.setColorFilter(iconColor);
        invalidate();
    }

    public void setBorder(int borderColor, float widthPx) {
        borderWidthPx = Math.max(0f, widthPx);
        borderPaint.setColor(borderColor);
        borderPaint.setStrokeWidth(borderWidthPx);
        invalidate();
    }

    public void setIcon(android.graphics.drawable.Drawable drawable) {
        icon.setImageDrawable(drawable);
    }

    public void setPressScale(float scale) {
        this.pressScale = scale;
    }

    public void setShape(float restCornerFraction, float pressedCornerFraction, boolean animate) {
        this.pressedCorner = pressedCornerFraction;
        this.restCorner = restCornerFraction;
        float goal = isPressed() ? pressedCorner : restCorner;
        if (animate && isAttachedToWindow()) {
            springTo(goal);
        } else {
            stopSpring();
            this.corner = goal;
            invalidate();
        }
    }

    private void springTo(float goal) {
        targetCorner = goal;
        if (!springRunning) {
            springRunning = true;
            lastFrameNs = 0L;
            Choreographer.getInstance().postFrameCallback(tick);
        }
    }

    private void stopSpring() {
        if (springRunning) {
            springRunning = false;
            lastFrameNs = 0L;
            Choreographer.getInstance().removeFrameCallback(tick);
        }
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        boolean pressed = isPressed();
        if (pressed != wasPressed) {
            wasPressed = pressed;
            if (isAttachedToWindow()) {
                springTo(pressed ? pressedCorner : restCorner);
                animate().scaleX(pressed ? pressScale : 1f).scaleY(pressed ? pressScale : 1f).setDuration(140).start();
            } else {
                corner = pressed ? pressedCorner : restCorner;
                setScaleX(pressed ? pressScale : 1f);
                setScaleY(pressed ? pressScale : 1f);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        rect.set(0f, 0f, w, h);
        float r = Math.min(w, h) * Math.max(0f, Math.min(0.5f, corner));
        canvas.drawRoundRect(rect, r, r, paint);
        if (borderWidthPx > 0f && borderPaint.getAlpha() > 0) {
            float half = borderWidthPx * 0.5f;
            borderRect.set(half, half, w - half, h - half);
            float br = Math.max(0f, r - half);
            canvas.drawRoundRect(borderRect, br, br, borderPaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopSpring();
    }
}
