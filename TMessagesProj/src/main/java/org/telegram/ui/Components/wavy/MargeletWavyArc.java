package org.telegram.ui.Components.wavy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.PowerManager;
import android.os.SystemClock;

import androidx.annotation.IntDef;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LagramThermalController;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * Production-ready Margelet wavy arc renderer for Lagram (Level 1 + Level 2).
 *
 * Guarantees:
 * - Zero per-frame heap allocations via ThreadLocal reusable Path.
 * - MIN_RADIUS_DP = 16dp (32dp min diameter) + offset-stroke curvature bound
 *   to prevent inner-stroke pinching or visual noise on micro-spinners (Level 3 excluded).
 * - Outer stroke edge strictly contained inside oval (baseR = radius - amp - strokeWidth / 2)
 *   so RadialProgress2's 48dp miniDrawBitmap never clips the wave crests.
 * - Proper Path.close() on 360° arcs to eliminate seams / double-alpha dots.
 * - try/finally restoration of Paint.StrokeJoin.
 * - Automatic thermal degradation (isHot -> smooth arc; isWarm -> 6 samples/wave).
 * - 2-second TTL cache for system animator scale and PowerManager.isPowerSaveMode() (zero per-frame IPC).
 */
public final class MargeletWavyArc {

    public static final int ZONE_DOWNLOADS = 0;
    public static final int ZONE_EXTENDED = 1;

    @IntDef({ZONE_DOWNLOADS, ZONE_EXTENDED})
    @Retention(RetentionPolicy.SOURCE)
    public @interface Zone {}

    /** Minimum supported arc radius in dp (32dp minimum diameter). */
    public static final float MIN_RADIUS_DP = 16.0f;

    /** Maximum peak-to-center wave amplitude in dp. */
    private static final float MAX_AMPLITUDE_DP = 1.65f;

    /** Wavelength around the circumference in dp (Material 3 Expressive proportions). */
    private static final float WAVELENGTH_DP = 15.0f;

    private static final float RADIUS_AMPLITUDE_FACTOR = 0.085f;
    private static final float STROKE_AMPLITUDE_FACTOR = 0.40f;
    private static final int MIN_WAVES = 5;

    /** Sampling density per wave cycle under normal vs warm thermal states. */
    private static final float SAMPLES_PER_WAVE_NORMAL = 10.0f;
    private static final float SAMPLES_PER_WAVE_WARM = 6.0f;

    /** Maximum wave amplitude as a fraction of usable radius. */
    private static final float MAX_AMPLITUDE_RADIUS_RATIO = 0.16f;

    /** Full phase cycle period in milliseconds. */
    private static final long PHASE_PERIOD_MS = 3_000L;

    /** Cache TTL for system animation scale and power-save IPC checks. */
    private static final long SYSTEM_ANIM_CACHE_TTL_MS = 2_000L;

    private static final float MIN_SWEEP_DEG = 2.0f;
    private static final int MIN_SEGMENTS = 12;
    private static final int MAX_SEGMENTS = 360;
    private static final float FULL_CIRCLE_DEG = 360.0f;
    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0);

    private static final ThreadLocal<Path> THREAD_LOCAL_PATH = new ThreadLocal<Path>() {
        @Override
        protected Path initialValue() {
            return new Path();
        }
    };

    private static volatile long lastSystemAnimCheckMs = 0L;
    private static volatile boolean cachedAnimationsEnabled = true;

    private MargeletWavyArc() {}

    /**
     * Checks whether system animations should run (animatorDurationScale > 0 and not in power save mode).
     * Cached for 2 seconds to avoid main-thread IPC inside onDraw().
     */
    public static boolean isSystemAnimationsEnabled() {
        final long now = SystemClock.elapsedRealtime();
        final long last = lastSystemAnimCheckMs;
        if (last != 0L && (now - last) < SYSTEM_ANIM_CACHE_TTL_MS) {
            return cachedAnimationsEnabled;
        }
        boolean enabled = true;
        try {
            final float scale = AndroidUtilities.getAnimatorDurationScale();
            if (scale <= 0.0f || Float.isNaN(scale)) {
                enabled = false;
            } else {
                final Context appCtx = ApplicationLoader.applicationContext;
                if (appCtx != null) {
                    final PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
                    if (pm != null && pm.isPowerSaveMode()) {
                        enabled = false;
                    }
                }
            }
        } catch (Throwable ignored) {
            enabled = true;
        }
        cachedAnimationsEnabled = enabled;
        lastSystemAnimCheckMs = now;
        return enabled;
    }

    /**
     * Returns whether wavy rendering is currently active for the given UI zone,
     * factoring in LagramConfig, thermal state, and system accessibility/power-save settings.
     */
    public static boolean isEnabled(@Zone int zone) {
        final boolean configOn;
        switch (zone) {
            case ZONE_DOWNLOADS:
                configOn = LagramConfig.isWavyLoadingDownloadsEnabled();
                break;
            case ZONE_EXTENDED:
                configOn = LagramConfig.isWavyLoadingExtendedEnabled();
                break;
            default:
                return false;
        }
        return configOn && !LagramThermalController.isHot() && isSystemAnimationsEnabled();
    }

    /**
     * Returns true if {@code oval} meets {@link #MIN_RADIUS_DP} and {@code zone} is currently active.
     */
    public static boolean willDrawWavy(@Nullable RectF oval, @Zone int zone) {
        if (oval == null || oval.isEmpty() || !isEnabled(zone)) {
            return false;
        }
        final float safeDensity = AndroidUtilities.density > 0.0f ? AndroidUtilities.density : 1.0f;
        final float radius = Math.min(oval.width(), oval.height()) * 0.5f;
        return radius >= MIN_RADIUS_DP * safeDensity;
    }

    /**
     * Zone-aware drop-in replacement for {@link Canvas#drawArc} using {@link AndroidUtilities#density}.
     */
    public static void arc(
            @Nullable Canvas canvas,
            @Nullable RectF oval,
            float startAngle,
            float sweepAngle,
            boolean useCenter,
            @Nullable Paint paint,
            @Zone int zone
    ) {
        arc(canvas, oval, startAngle, sweepAngle, useCenter, paint, AndroidUtilities.density, zone);
    }

    /**
     * Zone-aware drop-in replacement for {@link Canvas#drawArc} with explicit display density.
     */
    public static void arc(
            @Nullable Canvas canvas,
            @Nullable RectF oval,
            float startAngle,
            float sweepAngle,
            boolean useCenter,
            @Nullable Paint paint,
            float density,
            @Zone int zone
    ) {
        if (canvas == null || oval == null || paint == null) {
            return;
        }
        if (oval.isEmpty()) {
            return;
        }
        if (Float.isNaN(startAngle) || Float.isInfinite(startAngle) || Float.isNaN(sweepAngle)) {
            return;
        }

        final float clampedSweep = clamp(sweepAngle, -FULL_CIRCLE_DEG, FULL_CIRCLE_DEG);
        final float absSweep = Math.abs(clampedSweep);
        if (absSweep <= 0.001f) {
            return;
        }

        if (useCenter || paint.getStyle() != Paint.Style.STROKE || absSweep < MIN_SWEEP_DEG || !isEnabled(zone)) {
            canvas.drawArc(oval, startAngle, clampedSweep, useCenter, paint);
            return;
        }

        final float strokeWidth = paint.getStrokeWidth();
        if (Float.isNaN(strokeWidth) || Float.isInfinite(strokeWidth) || strokeWidth <= 0.0f) {
            return;
        }

        final float safeDensity = (density > 0.0f && !Float.isNaN(density) && !Float.isInfinite(density))
                ? density
                : (AndroidUtilities.density > 0.0f ? AndroidUtilities.density : 1.0f);

        final float radius = Math.min(oval.width(), oval.height()) * 0.5f;
        if (radius < MIN_RADIUS_DP * safeDensity) {
            canvas.drawArc(oval, startAngle, clampedSweep, false, paint);
            return;
        }

        final float maxAmpPx = MAX_AMPLITUDE_DP * safeDensity;
        final float ampByRadius = Math.min(maxAmpPx, radius * RADIUS_AMPLITUDE_FACTOR);
        final float ampByStroke = Math.min(maxAmpPx, strokeWidth * STROKE_AMPLITUDE_FACTOR);
        final float requestedAmpPx = Math.max(ampByRadius, ampByStroke);

        final float waveLenPx = Math.max(1.0f, WAVELENGTH_DP * safeDensity);
        final int waves = Math.max(MIN_WAVES, Math.round((TWO_PI * radius) / waveLenPx));

        // Keep outer stroke edge inside oval: baseR + amp + strokeWidth/2 <= radius
        final float usableRadius = radius - (strokeWidth * 0.5f);
        if (usableRadius <= 1.0f) {
            canvas.drawArc(oval, startAngle, clampedSweep, false, paint);
            return;
        }

        // Offset-stroke non-pinching bound: trough radius of curvature > strokeWidth / 2
        final float wavesSq = (float) waves * (float) waves;
        final float maxSafeAmpByCurvature = (usableRadius / wavesSq)
                * (1.0f + (1.5f * usableRadius) / Math.max(strokeWidth, safeDensity));
        final float maxSafeAmpPx = Math.min(usableRadius * MAX_AMPLITUDE_RADIUS_RATIO, maxSafeAmpByCurvature);
        final float amp = Math.min(requestedAmpPx, maxSafeAmpPx);
        if (amp <= 0.05f) {
            canvas.drawArc(oval, startAngle, clampedSweep, false, paint);
            return;
        }

        final float baseR = usableRadius - amp;
        final float cx = oval.centerX();
        final float cy = oval.centerY();

        final float phase = ((SystemClock.uptimeMillis() % PHASE_PERIOD_MS) / (float) PHASE_PERIOD_MS) * TWO_PI;
        final float samplesPerWave = LagramThermalController.isWarm()
                ? SAMPLES_PER_WAVE_WARM
                : SAMPLES_PER_WAVE_NORMAL;

        final float sweepFraction = absSweep / FULL_CIRCLE_DEG;
        final float wavesInSweep = Math.max(1.0f, waves * sweepFraction);
        final int segments = Math.max(MIN_SEGMENTS, Math.min(MAX_SEGMENTS, (int) Math.ceil(wavesInSweep * samplesPerWave)));

        final Path path = THREAD_LOCAL_PATH.get();
        if (path == null) {
            canvas.drawArc(oval, startAngle, clampedSweep, false, paint);
            return;
        }
        path.rewind();

        final boolean isFullCircle = absSweep >= FULL_CIRCLE_DEG;
        final float startRad = startAngle * DEG_TO_RAD;
        final float sweepRad = clampedSweep * DEG_TO_RAD;
        final int limit = isFullCircle ? segments - 1 : segments;

        for (int i = 0; i <= limit; i++) {
            final float t = (float) i / (float) segments;
            final float angleRad = startRad + sweepRad * t;
            final float r = baseR + amp * (float) Math.sin(waves * angleRad + phase);
            final float x = cx + r * (float) Math.cos(angleRad);
            final float y = cy + r * (float) Math.sin(angleRad);
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }

        if (isFullCircle) {
            path.close();
        }

        final Paint.Join previousJoin = paint.getStrokeJoin();
        paint.setStrokeJoin(Paint.Join.ROUND);
        try {
            canvas.drawPath(path, paint);
        } finally {
            paint.setStrokeJoin(previousJoin);
        }
    }

    private static float clamp(float value, float min, float max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }
}
