package org.telegram.ui.lagram.music;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;
import org.telegram.messenger.LagramThermalController;

/** Static artwork gradient. Only crossfade when the palette changes. */
public final class LagramAmbientGlowView extends View {
    private final Paint base = new Paint(Paint.DITHER_FLAG);
    private final Paint incoming = new Paint(Paint.DITHER_FLAG);
    private int top, bottom;
    private ValueAnimator transition;

    public LagramAmbientGlowView(Context context) {
        super(context);
    }

    void setPalette(LagramArtworkPipeline.CoverPalette palette) {
        if (top == palette.bgTint && bottom == palette.bgBase) return;
        boolean fade = top != 0 && bottom == palette.bgBase && isShown()
                && getHeight() > 0 && !LagramThermalController.isHot();
        finishTransition();
        top = palette.bgTint;
        bottom = palette.bgBase;
        if (!fade) {
            base.setShader(gradient());
            invalidate();
            return;
        }
        incoming.setShader(gradient());
        incoming.setAlpha(0);
        transition = ValueAnimator.ofInt(0, 255);
        transition.setDuration(260);
        transition.addUpdateListener(anim -> {
            incoming.setAlpha((int) anim.getAnimatedValue());
            if (anim.getAnimatedFraction() >= 1f) {
                base.setShader(incoming.getShader());
                transition = null;
            }
            invalidate();
        });
        transition.start();
    }

    private Shader gradient() {
        return new LinearGradient(0, 0, 0, Math.max(1, getHeight()), top, bottom, Shader.TileMode.CLAMP);
    }

    private void finishTransition() {
        if (transition == null) return;
        transition.cancel();
        transition = null;
        base.setShader(incoming.getShader());
    }

    @Override protected void onDetachedFromWindow() {
        finishTransition();
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        finishTransition();
        base.setShader(gradient());
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawRect(0, 0, getWidth(), getHeight(), base);
        if (transition != null) canvas.drawRect(0, 0, getWidth(), getHeight(), incoming);
    }
}
