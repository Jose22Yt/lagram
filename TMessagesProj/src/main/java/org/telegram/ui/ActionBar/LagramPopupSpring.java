package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;

import org.telegram.messenger.LagramThermalController;
import org.telegram.messenger.R;

/**
 * Self-contained, 100% autonomous GPU spring engine for Lagram 3-dot menus and option cards
 * (01 · Liquid Jelly).
 *
 * Runs exclusively on AndroidX SpringAnimation (Choreographer VSYNC):
 * - Zero WindowAnimation dependency
 * - Zero Animator duration scale dependency (no ObjectAnimator / ViewPropertyAnimator)
 * - Zero invalidate(), zero clipPath(), zero saveLayerAlpha(), zero child animators
 * - Fully interruptible & redirectable mid-flight with live velocity preservation
 */
public final class LagramPopupSpring {

    public static final float OPEN_SX = 0.22f;
    public static final float OPEN_SY = 0.14f;
    public static final float HOT_S = 0.86f;

    public static final float STIFFNESS_X = 300f;
    // PopupWindow surface has ~8dp 9-patch margin: ζ=0.72 caps peak overshoot to ~3% (~6dp) = zero edge clipping
    public static final float DAMPING_X_POPUP = 0.72f;
    public static final float DAMPING_X_OVERLAY = 0.56f;

    public static final float STIFFNESS_Y = 480f;
    public static final float DAMPING_Y_POPUP = 0.74f;
    public static final float DAMPING_Y_OVERLAY = 0.62f;

    public static final float STIFFNESS_HOT = 900f;
    public static final float DAMPING_HOT = 1.0f;

    public static final float STIFFNESS_CLOSE = 820f;
    public static final float DAMPING_CLOSE = 0.96f;

    // Critically-damped alpha springs (no overshoot, ~90ms open / ~110ms close, immune to system animator scale)
    public static final float ALPHA_OPEN_STIFFNESS = 1400f;
    public static final float ALPHA_HOT_STIFFNESS = 1800f;
    public static final float ALPHA_CLOSE_STIFFNESS = 1250f;

    private static final class Holder {
        final SpringAnimation sx;
        final SpringAnimation sy;
        final SpringAnimation tx;
        final SpringAnimation ty;
        final SpringAnimation alpha;
        @Nullable View dimView;
        float dimMaxAlpha;
        @Nullable Runnable pendingEndAction;

        Holder(@NonNull View target) {
            sx = new SpringAnimation(target, DynamicAnimation.SCALE_X, 1f).setMinimumVisibleChange(0.002f);
            sy = new SpringAnimation(target, DynamicAnimation.SCALE_Y, 1f).setMinimumVisibleChange(0.002f);
            tx = new SpringAnimation(target, DynamicAnimation.TRANSLATION_X, 0f).setMinimumVisibleChange(0.5f);
            ty = new SpringAnimation(target, DynamicAnimation.TRANSLATION_Y, 0f).setMinimumVisibleChange(0.5f);
            alpha = new SpringAnimation(target, DynamicAnimation.ALPHA, 1f).setMinimumVisibleChange(0.004f);

            alpha.addUpdateListener((animation, value, velocity) -> {
                if (dimView != null) {
                    float clamped = value < 0f ? 0f : (value > 1f ? 1f : value);
                    dimView.setAlpha(clamped * dimMaxAlpha);
                }
            });
            alpha.addEndListener((animation, canceled, value, velocity) -> {
                if (canceled) {
                    return;
                }
                if (dimView != null) {
                    float clamped = value < 0f ? 0f : (value > 1f ? 1f : value);
                    dimView.setAlpha(clamped * dimMaxAlpha);
                    dimView = null;
                }
                final Runnable r = pendingEndAction;
                pendingEndAction = null;
                if (r != null) {
                    r.run();
                }
            });
        }

        void cancelAll() {
            pendingEndAction = null;
            dimView = null;
            if (sx.isRunning()) sx.cancel();
            if (sy.isRunning()) sy.cancel();
            if (tx.isRunning()) tx.cancel();
            if (ty.isRunning()) ty.cancel();
            if (alpha.isRunning()) alpha.cancel();
        }
    }

    private LagramPopupSpring() {
    }

    private static Holder ensure(@NonNull View target) {
        Object tag = target.getTag(R.id.lagram_jelly_springs_tag);
        if (tag instanceof Holder) {
            return (Holder) tag;
        }
        Holder h = new Holder(target);
        target.setTag(R.id.lagram_jelly_springs_tag, h);
        return h;
    }

    public static void open(
            @NonNull View target,
            boolean anchorRight,
            boolean fromBottom,
            boolean isOverlay,
            @Nullable View dimView,
            float dimMaxAlpha,
            @Nullable Runnable onAlphaSettled
    ) {
        final boolean hot = LagramThermalController.isHot();
        final Holder h = ensure(target);
        h.dimView = dimView;
        h.dimMaxAlpha = dimMaxAlpha;
        h.pendingEndAction = onAlphaSettled;

        final float sx0 = hot ? HOT_S : OPEN_SX;
        final float sy0 = hot ? HOT_S : OPEN_SY;
        final float tx0 = hot ? 0f : dp(anchorRight ? 10 : -10);
        final float ty0 = dp(fromBottom ? (hot ? 6 : 16) : (hot ? -6 : -16));

        final float kx = hot ? STIFFNESS_HOT : STIFFNESS_X;
        final float zx = hot ? DAMPING_HOT : (isOverlay ? DAMPING_X_OVERLAY : DAMPING_X_POPUP);
        final float ky = hot ? STIFFNESS_HOT : STIFFNESS_Y;
        final float zy = hot ? DAMPING_HOT : (isOverlay ? DAMPING_Y_OVERLAY : DAMPING_Y_POPUP);
        final float ka = hot ? ALPHA_HOT_STIFFNESS : ALPHA_OPEN_STIFFNESS;

        if (!h.sx.isRunning()) {
            target.setScaleX(sx0);
            target.setScaleY(sy0);
            target.setTranslationX(tx0);
            target.setTranslationY(ty0);
            target.setAlpha(0f);
            if (dimView != null) {
                dimView.setAlpha(0f);
            }
        }

        h.sx.getSpring().setStiffness(kx).setDampingRatio(zx).setFinalPosition(1f);
        h.sy.getSpring().setStiffness(ky).setDampingRatio(zy).setFinalPosition(1f);
        h.tx.getSpring().setStiffness(kx).setDampingRatio(zx).setFinalPosition(0f);
        h.ty.getSpring().setStiffness(ky).setDampingRatio(zy).setFinalPosition(0f);
        h.alpha.getSpring().setStiffness(ka).setDampingRatio(1.0f).setFinalPosition(1f);

        h.sx.start();
        h.sy.start();
        h.tx.start();
        h.ty.start();
        h.alpha.start();
    }

    public static void close(
            @NonNull View target,
            boolean anchorRight,
            boolean fromBottom,
            @Nullable View dimView,
            float dimMaxAlpha,
            @Nullable Runnable onClosed
    ) {
        final Holder h = ensure(target);
        h.dimView = dimView;
        h.dimMaxAlpha = dimMaxAlpha;
        h.pendingEndAction = onClosed;

        final float txEnd = dp(anchorRight ? 8 : -8);
        final float tyEnd = dp(fromBottom ? 10 : -10);

        h.sx.getSpring().setStiffness(STIFFNESS_CLOSE).setDampingRatio(DAMPING_CLOSE).setFinalPosition(0.28f);
        h.sy.getSpring().setStiffness(STIFFNESS_CLOSE).setDampingRatio(DAMPING_CLOSE).setFinalPosition(0.22f);
        h.tx.getSpring().setStiffness(STIFFNESS_CLOSE).setDampingRatio(DAMPING_CLOSE).setFinalPosition(txEnd);
        h.ty.getSpring().setStiffness(STIFFNESS_CLOSE).setDampingRatio(DAMPING_CLOSE).setFinalPosition(tyEnd);
        h.alpha.getSpring().setStiffness(ALPHA_CLOSE_STIFFNESS).setDampingRatio(1.0f).setFinalPosition(0f);

        h.sx.start();
        h.sy.start();
        h.tx.start();
        h.ty.start();
        h.alpha.start();
    }

    public static void cancelAndReset(@Nullable View target) {
        if (target == null) {
            return;
        }
        Object tag = target.getTag(R.id.lagram_jelly_springs_tag);
        if (tag instanceof Holder) {
            ((Holder) tag).cancelAll();
        }
        target.setScaleX(1f);
        target.setScaleY(1f);
        target.setTranslationX(0f);
        target.setTranslationY(0f);
        target.setAlpha(1f);
    }

    public static void cancel(@Nullable View target) {
        if (target == null) {
            return;
        }
        Object tag = target.getTag(R.id.lagram_jelly_springs_tag);
        if (tag instanceof Holder) {
            ((Holder) tag).cancelAll();
        }
    }
}
