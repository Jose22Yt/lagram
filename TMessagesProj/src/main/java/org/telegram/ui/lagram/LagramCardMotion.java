package org.telegram.ui.lagram;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.view.View;
import org.telegram.ui.Components.blur3.drawable.LagramMotion;

import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;

/** Visual transform only. RecyclerView keeps ownership of touch and item translations. */
public final class LagramCardMotion {
    private final View view;
    private ValueAnimator animator;
    private float pressure;

    public LagramCardMotion(View view) {
        this.view = view;
    }

    public void press(boolean pressed) {
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
            if (pressure != 0f || animator != null) reset();
            return;
        }
        if (animator != null) animator.cancel();
        if (LagramMaterial3Expressive.getAnimationScale(view.getContext()) <= .01f) {
            reset();
            return;
        }
        animator = ValueAnimator.ofFloat(pressure, pressed ? 1f : 0f);
        animator.setDuration(pressed ? 95 : 265);
        animator.setInterpolator(pressed ? LagramMotion.surfaceEffects() : LagramMotion.controlSpring());
        animator.addUpdateListener(a -> {
            pressure = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    public void reset() {
        if (animator != null) animator.cancel();
        animator = null;
        pressure = 0f;
        invalidate();
    }

    private void invalidate() {
        view.invalidate();
        // The list draws the mosaic background separately from the row content.
        if (view.getParent() instanceof View) ((View) view.getParent()).invalidate();
    }

    public float scale(float translation) {
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
            return 1f;
        }
        float drag = 0f;
        if (translation != 0f && LagramMaterial3Expressive.getAnimationScale(view.getContext()) > .01f) {
            drag = Math.min(1f, Math.abs(translation) / Math.max(1f, view.getWidth() * .45f));
        }
        return 1f - Math.max(.022f * pressure, .035f * drag);
    }

    public void transform(Canvas canvas, float translation) {
        float scale = scale(translation);
        canvas.scale(scale, scale, view.getWidth() * .5f, view.getHeight() * .5f);
    }
}
