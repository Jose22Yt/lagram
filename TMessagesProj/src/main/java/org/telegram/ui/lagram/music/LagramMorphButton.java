package org.telegram.ui.lagram.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;

/**
 * Botón Play/Pause con morphing elástico (cuadrado redondeado <-> círculo)
 * animado mediante Choreographer con resorte analítico y limpieza garantizada.
 */
public final class LagramMorphButton extends View {

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF boundsRect = new RectF();
    private final Path playPath = new Path();

    private boolean playing = false;
    private boolean pressed = false;
    private boolean attached = false;

    // 0f = pausado (círculo + play), 1f = reproduciendo (squircle + pause)
    private float morph = 0f;
    private float morphVel = 0f;
    private float targetMorph = 0f;

    private float pressScale = 1f;
    private float pressVel = 0f;
    private long lastFrameNs = 0L;

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!attached) return;
            float dt = lastFrameNs == 0L ? 0.016f : Math.min(0.04f, (frameTimeNanos - lastFrameNs) / 1_000_000_000f);
            lastFrameNs = frameTimeNanos;

            // Resorte analítico subamortiguado suave
            float stiffness = 260f;
            float damping = 22f;

            float force = (targetMorph - morph) * stiffness;
            morphVel = (morphVel + force * dt) * Math.max(0f, 1f - damping * dt);
            morph += morphVel * dt;

            float targetScale = pressed ? 0.92f : 1f;
            float sForce = (targetScale - pressScale) * 340f;
            pressVel = (pressVel + sForce * dt) * Math.max(0f, 1f - 26f * dt);
            pressScale += pressVel * dt;

            boolean settled = Math.abs(targetMorph - morph) < 0.002f && Math.abs(morphVel) < 0.005f
                    && Math.abs(targetScale - pressScale) < 0.002f && Math.abs(pressVel) < 0.005f;
            if (settled) {
                morph = targetMorph;
                morphVel = 0f;
                pressScale = targetScale;
                pressVel = 0f;
                invalidate();
                return;
            }
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    public LagramMorphButton(Context context) {
        super(context);
        setClickable(true);
        bgPaint.setStyle(Paint.Style.FILL);
        bgPaint.setColor(0xFFE57373);
        iconPaint.setStyle(Paint.Style.FILL);
        iconPaint.setColor(0xFF0E1117);
    }

    public void setColors(int fillColor, int iconColor) {
        if (bgPaint.getColor() == fillColor && iconPaint.getColor() == iconColor) return;
        bgPaint.setColor(fillColor);
        iconPaint.setColor(iconColor);
        invalidate();
    }

    public void setPlaying(boolean playing, boolean animated) {
        this.playing = playing;
        this.targetMorph = playing ? 1f : 0f;
        if (!animated) {
            morph = targetMorph;
            morphVel = 0f;
            invalidate();
        } else {
            startSpring();
        }
    }

    private void startSpring() {
        if (!attached) return;
        lastFrameNs = 0L;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = true;
                startSpring();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                pressed = false;
                startSpring();
                break;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float clampedMorph = Math.max(0f, Math.min(1f, morph));

        canvas.save();
        canvas.scale(pressScale, pressScale, cx, cy);

        float size = Math.min(w, h);
        float half = size * 0.5f;
        boundsRect.set(cx - half, cy - half, cx + half, cy + half);

        float circleRadius = half;
        float squircleRadius = size * 0.28f;
        float radius = circleRadius + (squircleRadius - circleRadius) * clampedMorph;
        canvas.drawRoundRect(boundsRect, radius, radius, bgPaint);

        // Cross-fade suave entre Play y Pause
        float iconSize = size * 0.34f;
        int pauseAlpha = (int) (255 * clampedMorph);
        int playAlpha = 255 - pauseAlpha;

        if (playAlpha > 4) {
            iconPaint.setAlpha(playAlpha);
            playPath.rewind();
            float offset = iconSize * 0.12f;
            playPath.moveTo(cx - iconSize * 0.42f + offset, cy - iconSize * 0.52f);
            playPath.lineTo(cx + iconSize * 0.58f + offset, cy);
            playPath.lineTo(cx - iconSize * 0.42f + offset, cy + iconSize * 0.52f);
            playPath.close();
            canvas.drawPath(playPath, iconPaint);
        }

        if (pauseAlpha > 4) {
            iconPaint.setAlpha(pauseAlpha);
            float barW = iconSize * 0.28f;
            float barH = iconSize * 0.96f;
            float gap = iconSize * 0.24f;
            float r = AndroidUtilities.dpf2(2.2f);
            canvas.drawRoundRect(
                    cx - gap * 0.5f - barW, cy - barH * 0.5f,
                    cx - gap * 0.5f, cy + barH * 0.5f,
                    r, r, iconPaint
            );
            canvas.drawRoundRect(
                    cx + gap * 0.5f, cy - barH * 0.5f,
                    cx + gap * 0.5f + barW, cy + barH * 0.5f,
                    r, r, iconPaint
            );
        }
        iconPaint.setAlpha(255);
        canvas.restore();
    }
}
