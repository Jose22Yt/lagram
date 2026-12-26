package org.telegram.ui.Components.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Botón Play/Pause con morphing suave círculo <-> squircle (Material 3 Expressive / PearlV4).
 *
 * Usa solución analítica cerrada del oscilador armónico amortiguado (incondicionalmente estable
 * ante cualquier dt o caída de frames — nunca explota ni colapsa a cuadrado de 0dp), con
 * {@link ViewOutlineProvider} dinámico para que la elevación siga exactamente el radio actual.
 */
public class MargyMorphButton extends FrameLayout {

    private static final float STIFFNESS = 520f;
    private static final float DAMPING_RATIO = 0.76f;
    private static final float MIN_CORNER_FRACTION = 0.22f;
    private static final float MAX_CORNER_FRACTION = 0.50f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF borderRect = new RectF();
    private final ImageView icon;

    private float corner = 0.50f;
    private float restCorner = 0.50f;
    private float pressedCorner = 0.24f;
    private float pressScale = 0.93f;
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
            float dt = lastFrameNs == 0L
                    ? (1f / 60f)
                    : Math.max(0.001f, Math.min(0.05f, (frameTimeNanos - lastFrameNs) / 1_000_000_000f));
            lastFrameNs = frameTimeNanos;

            // Solución analítica cerrada para oscilador subamortiguado (0 < zeta < 1):
            // x(t) = target + e^(-zeta*w*t) * (A*cos(wd*t) + B*sin(wd*t))
            // Incondicionalmente estable para cualquier dt (cero divergencia / cero esquinas 0dp).
            double omega = Math.sqrt(STIFFNESS);
            double zeta = DAMPING_RATIO;
            double wd = omega * Math.sqrt(Math.max(0.0001, 1.0 - zeta * zeta));
            double x0 = corner - targetCorner;
            double v0 = velCorner;
            double decay = Math.exp(-zeta * omega * dt);
            double cos = Math.cos(wd * dt);
            double sin = Math.sin(wd * dt);
            double a = x0;
            double b = (v0 + zeta * omega * x0) / wd;

            double nextX = decay * (a * cos + b * sin);
            double nextV = decay * ((b * wd - a * zeta * omega) * cos - (a * wd + b * zeta * omega) * sin);

            corner = clampCorner((float) (targetCorner + nextX));
            velCorner = (float) nextV;
            invalidateOutline();
            invalidate();

            if (Math.abs(corner - targetCorner) < 0.0015f && Math.abs(velCorner) < 0.01f) {
                corner = targetCorner;
                velCorner = 0f;
                springRunning = false;
                lastFrameNs = 0L;
                invalidateOutline();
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

        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int w = view.getWidth();
                int h = view.getHeight();
                if (w > 0 && h > 0) {
                    float r = Math.min(w, h) * clampCorner(corner);
                    outline.setRoundRect(0, 0, w, h, r);
                }
            }
        });

        icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(icon, new LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER));
    }

    private static float clampCorner(float c) {
        return Math.max(MIN_CORNER_FRACTION, Math.min(MAX_CORNER_FRACTION, c));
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

    public void setIconAnimated(android.graphics.drawable.Drawable drawable, boolean animate) {
        icon.animate().cancel();
        icon.setImageDrawable(drawable);
        if (animate && isAttachedToWindow()) {
            icon.setScaleX(0.78f);
            icon.setScaleY(0.78f);
            icon.setAlpha(0.7f);
            icon.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(150L).start();
        } else {
            icon.setScaleX(1f);
            icon.setScaleY(1f);
            icon.setAlpha(1f);
        }
    }

    public void setPressScale(float scale) {
        this.pressScale = scale;
    }

    public void setShape(float restCornerFraction, float pressedCornerFraction, boolean animate) {
        this.pressedCorner = clampCorner(pressedCornerFraction);
        this.restCorner = clampCorner(restCornerFraction);
        float goal = isPressed() ? this.pressedCorner : this.restCorner;
        if (animate && isAttachedToWindow()) {
            springTo(goal);
        } else {
            stopSpring();
            this.corner = goal;
            this.velCorner = 0f;
            invalidateOutline();
            invalidate();
        }
    }

    private void springTo(float goal) {
        targetCorner = clampCorner(goal);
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
                animate().scaleX(pressed ? pressScale : 1f).scaleY(pressed ? pressScale : 1f).setDuration(140L).start();
            } else {
                corner = pressed ? pressedCorner : restCorner;
                setScaleX(pressed ? pressScale : 1f);
                setScaleY(pressed ? pressScale : 1f);
                invalidateOutline();
                invalidate();
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;
        rect.set(0f, 0f, w, h);
        float r = Math.min(w, h) * clampCorner(corner);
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
