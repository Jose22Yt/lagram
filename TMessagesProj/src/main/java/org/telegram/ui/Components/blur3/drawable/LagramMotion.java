package org.telegram.ui.Components.blur3.drawable;

import android.content.Context;
import android.view.animation.Interpolator;

import androidx.annotation.Nullable;

/**
 * Centralized Pulse Pop physics engine for Lagram.
 *
 * Calibrated analytical damped-spring family inspired by style 08 (Pulse Pop):
 * - MICRO  (560, 0.48, 420ms, +18% overshoot): tabs, folders, popups, FAB, chips, send bubbles.
 * - PANEL  (520, 0.64, 320ms, +7%  overshoot): bottom sheets, dialogs, medium floating panels.
 * - SCREEN (480, 0.78, 280ms, ~+0.7% normalized / ~+2% raw overshoot): full-screen fragment push/pop transitions.
 *
 * GPU-only contract: apply spring interpolators strictly to spatial properties (translation, scale).
 * Always wrap opacity/alpha/color blends in {@link #clamp01(float)} to prevent flicker on overshoot.
 * Zero per-frame allocations.
 */
public final class LagramMotion {

    public static final int TIER_MICRO = 0;
    public static final int TIER_PANEL = 1;
    public static final int TIER_SCREEN = 2;

    /** Spatial Fast (M3E / Liquid Silk): subtle ~1% overshoot for tabs, chips, switches, popups. */
    public static final float MICRO_STIFFNESS = 380f;
    public static final float MICRO_DAMPING = 0.84f;
    public static final long MICRO_DURATION_MS = 320L;

    /** Spatial Default (M3E / Liquid Silk): smooth ~0.4% overshoot for bottom sheets and dialogs. */
    public static final float PANEL_STIFFNESS = 340f;
    public static final float PANEL_DAMPING = 0.88f;
    public static final long PANEL_DURATION_MS = 340L;

    /** Spatial Slow (M3E / Liquid Silk): firm 0% overshoot for full-screen transitions. */
    public static final float SCREEN_STIFFNESS = 300f;
    public static final float SCREEN_DAMPING = 0.94f;
    public static final long SCREEN_DURATION_MS = 300L;

    /** Full Pulse Pop spring for micro-controls, pills, popups, tabs, and message bubbles. */
    public static final Interpolator MICRO = new SpringInterpolator(MICRO_STIFFNESS, MICRO_DAMPING, MICRO_DURATION_MS / 1000f);

    /** Medium Pulse Pop spring for sheets, dialogs, and mid-size cards. */
    public static final Interpolator PANEL = new SpringInterpolator(PANEL_STIFFNESS, PANEL_DAMPING, PANEL_DURATION_MS / 1000f);

    /** Firm Pulse Pop spring for full-screen navigation transitions without exposing empty edges. */
    public static final Interpolator SCREEN = new SpringInterpolator(SCREEN_STIFFNESS, SCREEN_DAMPING, SCREEN_DURATION_MS / 1000f);

    /** Crisp non-overshooting exit curve for closing popups/panels. */
    public static final Interpolator EXIT = LagramMaterial3Expressive.EMPHASIZED_ACCELERATE;

    /** Strictly non-overshooting [0, 1] Effects curve for opacity, color blends, and shadows. */
    public static final Interpolator EFFECTS = LagramMaterial3Expressive.EMPHASIZED_DECELERATE;

    /** Alias for {@link #EFFECTS} strictly for opacity/alpha fades alongside spatial springs. */
    public static final Interpolator ALPHA = EFFECTS;

    private LagramMotion() {
    }

    public static float clamp01(float value) {
        if (!(value > 0f)) {
            return 0f;
        }
        if (value >= 1f) {
            return 1f;
        }
        return value;
    }

    public static float getAnimationScale(@Nullable Context ctx) {
        return LagramMaterial3Expressive.getAnimationScale(ctx);
    }

    public static long scaleDuration(long baseMs, @Nullable Context ctx) {
        return LagramMaterial3Expressive.scaleDuration(baseMs, ctx);
    }

    public static LagramMaterial3Expressive.M3ESpring makeSpring(int tier) {
        if (tier == TIER_PANEL) {
            return new LagramMaterial3Expressive.M3ESpring(PANEL_STIFFNESS, PANEL_DAMPING);
        }
        if (tier == TIER_SCREEN) {
            return new LagramMaterial3Expressive.M3ESpring(SCREEN_STIFFNESS, SCREEN_DAMPING);
        }
        return new LagramMaterial3Expressive.M3ESpring(MICRO_STIFFNESS, MICRO_DAMPING);
    }

    /**
     * Closed-form analytical damped-spring {@link Interpolator} normalized so t=0 -> 0 and t=1 -> 1.
     */
    public static final class SpringInterpolator implements Interpolator {
        private final double omega;
        private final double zeta;
        private final double omegaD;
        private final double decayRate;
        private final double sinCoeff;
        private final double durationSec;
        private final double endNorm;

        public SpringInterpolator(float stiffness, float dampingRatio, float durationSec) {
            final double safeStiffness = (!Float.isNaN(stiffness) && !Float.isInfinite(stiffness))
                    ? Math.max(0.0001, stiffness) : MICRO_STIFFNESS;
            final double safeDamping = (!Float.isNaN(dampingRatio) && !Float.isInfinite(dampingRatio))
                    ? Math.max(0.0, Math.min(1.0, dampingRatio)) : MICRO_DAMPING;
            final double safeDuration = (!Float.isNaN(durationSec) && !Float.isInfinite(durationSec))
                    ? Math.max(0.05, durationSec) : MICRO_DURATION_MS / 1000.0;
            this.omega = Math.sqrt(safeStiffness);
            this.zeta = safeDamping;
            this.omegaD = omega * Math.sqrt(Math.max(0.0, 1.0 - zeta * zeta));
            this.decayRate = -zeta * omega;
            this.sinCoeff = (zeta < 1.0 && omegaD > 0.0001) ? (zeta * omega) / omegaD : 0.0;
            this.durationSec = safeDuration;
            final double rawEnd = evalRaw(this.durationSec);
            this.endNorm = (!Double.isNaN(rawEnd) && !Double.isInfinite(rawEnd) && Math.abs(rawEnd) > 0.001) ? rawEnd : 1.0;
        }

        private double evalRaw(double tSec) {
            if (zeta < 1.0 && omegaD > 0.0001) {
                final double decay = Math.exp(decayRate * tSec);
                return 1.0 - decay * (Math.cos(omegaD * tSec) + sinCoeff * Math.sin(omegaD * tSec));
            }
            final double decay = Math.exp(-omega * tSec);
            return 1.0 - decay * (1.0 + omega * tSec);
        }

        @Override
        public float getInterpolation(float input) {
            if (!(input > 0f)) {
                return 0f;
            }
            if (input >= 1f) {
                return 1f;
            }
            return (float) (evalRaw(input * durationSec) / endNorm);
        }
    }
}
