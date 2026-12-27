package org.telegram.ui.Components.blur3.drawable;

import android.content.Context;
import android.view.Choreographer;
import android.view.animation.Interpolator;

import androidx.annotation.Nullable;

/**
 * Motion for Lagram Views. Keep the Pearl curves stable when choosing the
 * Material 3 Expressive family. Spatial curves can overshoot, effects cannot.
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

    // AndroidX Material3 ExpressiveMotionTokens (41.1.19). Durations are the
    // sampling windows for Lagram's View animators, not extra scale factors.
    public static final Interpolator EXPRESSIVE_FAST_SPATIAL = new SpringInterpolator(800f, 0.6f, 0.32f);
    public static final Interpolator EXPRESSIVE_DEFAULT_SPATIAL = new SpringInterpolator(380f, 0.8f, 0.34f);
    public static final Interpolator EXPRESSIVE_SLOW_SPATIAL = new SpringInterpolator(200f, 0.8f, 0.48f);
    public static final Interpolator EXPRESSIVE_FAST_EFFECTS = new SpringInterpolator(3800f, 1f, 0.12f);
    public static final Interpolator EXPRESSIVE_DEFAULT_EFFECTS = new SpringInterpolator(1600f, 1f, 0.20f);
    public static final Interpolator EXPRESSIVE_SLOW_EFFECTS = new SpringInterpolator(800f, 1f, 0.30f);

    public static boolean expressive() {
        return !org.telegram.messenger.LagramConfig.isTelegramDefaultStyle();
    }

    public static Interpolator controlSpring() {
        return expressive()
                ? EXPRESSIVE_FAST_SPATIAL : MICRO;
    }

    public static Interpolator surfaceEffects() {
        return expressive()
                ? EXPRESSIVE_DEFAULT_EFFECTS : ALPHA;
    }

    // A sheet attached to the bottom edge must never uncover the window below it.
    public static final Interpolator SHEET_ENTER = input ->
            clamp01(EXPRESSIVE_DEFAULT_SPATIAL.getInterpolation(input));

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

    /**
     * Lagram-owned animation scale. Deliberately independent of Android Developer Options
     * (Window animation scale / Transition animation scale / Animator duration scale).
     */
    public static final float LAGRAM_ANIMATION_SCALE = 1.0f;

    /** Style 01 "Morph Gota Real" calibrated constants (0 blur, GPU outline clip). */
    public static final long DROPLET_OPEN_MS = 420L;
    public static final long DROPLET_CLOSE_MS = 220L;
    public static final long DROPLET_SEND_MS = 320L;
    public static final float DROPLET_HEIGHT_STIFFNESS = 360f;
    public static final float DROPLET_HEIGHT_DAMPING = 0.61f;
    public static final float DROPLET_WIDTH_STIFFNESS = 400f;
    public static final float DROPLET_WIDTH_DAMPING = 0.64f;
    public static final float DROPLET_Y_STIFFNESS = 380f;
    public static final float DROPLET_Y_DAMPING = 0.64f;

    public static final Interpolator DROPLET_HEIGHT = new SpringInterpolator(
            DROPLET_HEIGHT_STIFFNESS, DROPLET_HEIGHT_DAMPING, DROPLET_OPEN_MS / 1000f);
    public static final Interpolator DROPLET_WIDTH = new SpringInterpolator(
            DROPLET_WIDTH_STIFFNESS, DROPLET_WIDTH_DAMPING, (DROPLET_OPEN_MS * 0.90f) / 1000f);
    public static final Interpolator DROPLET_Y = new SpringInterpolator(
            DROPLET_Y_STIFFNESS, DROPLET_Y_DAMPING, DROPLET_OPEN_MS / 1000f);

    public static float easeOutCubic(float t) {
        final float c = clamp01(t);
        final float inv = 1f - c;
        return 1f - inv * inv * inv;
    }

    public static float smoothStep(float t) {
        final float c = clamp01(t);
        return c * c * (3f - 2f * c);
    }

    public static float dropletHeightProgress(float t) {
        return DROPLET_HEIGHT.getInterpolation(clamp01(t));
    }

    public static float dropletWidthProgress(float t) {
        return DROPLET_WIDTH.getInterpolation(clamp01((t - 0.10f) / 0.90f));
    }

    public static float dropletYProgress(float t) {
        return DROPLET_Y.getInterpolation(clamp01(t));
    }

    public static float dropletRadiusProgress(float t) {
        return easeOutCubic(clamp01((t - 0.08f) / 0.72f));
    }

    /**
     * VSync-locked Choreographer driver using monotonic {@code frameTimeNanos}.
     * Completely immune to Android's Window/Transition/Animator duration scales.
     * Zero per-frame allocations.
     */
    public static final class FrameClock implements Choreographer.FrameCallback {
        public interface Listener {
            void onUpdate(float progress);
            void onEnd(boolean cancelled);
        }

        private final long durationNanos;
        private final Listener listener;
        private long startTimeNanos;
        private boolean started;
        private boolean running;
        private boolean finished;

        public FrameClock(long baseDurationMs, Listener listener) {
            final long scaledMs = Math.max(16L, Math.round(baseDurationMs * LAGRAM_ANIMATION_SCALE));
            this.durationNanos = scaledMs * 1_000_000L;
            this.listener = listener;
        }

        public boolean isRunning() {
            return running;
        }

        public void start() {
            if (running || finished) {
                return;
            }
            running = true;
            started = false;
            Choreographer.getInstance().postFrameCallback(this);
        }

        public void cancel() {
            if (!running && finished) {
                return;
            }
            running = false;
            finished = true;
            Choreographer.getInstance().removeFrameCallback(this);
            if (listener != null) {
                listener.onEnd(true);
            }
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            if (!running) {
                return;
            }
            if (!started) {
                started = true;
                startTimeNanos = frameTimeNanos;
            }
            final long elapsed = frameTimeNanos - startTimeNanos;
            final float progress = elapsed >= durationNanos ? 1f : (elapsed <= 0L ? 0f : (elapsed / (float) durationNanos));
            if (listener != null) {
                listener.onUpdate(progress);
            }
            if (!running) {
                return;
            }
            if (progress >= 1f) {
                running = false;
                finished = true;
                if (listener != null) {
                    listener.onEnd(false);
                }
            } else {
                Choreographer.getInstance().postFrameCallback(this);
            }
        }
    }
}
