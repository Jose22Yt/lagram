package org.telegram.messenger;

import android.content.Context;
import android.os.Build;
import android.os.PowerManager;

import androidx.annotation.NonNull;

/**
 * Adaptive thermal governor for Lagram (API 29+ PowerManager thermal status with API < 29 fallback).
 *
 * Designed for zero visual degradation while keeping scroll, blur and network smooth under
 * warm (MODERATE) and hot (SEVERE+) SoC throttling:
 * - Immediate escalation when the device heats up so frame pacing stabilizes right away.
 * - 8-second cool-down hysteresis so thermal boundary jitter never causes repeated RenderNode
 *   rebuilds or refresh-rate oscillation.
 * - Lock-free volatile reads on the UI/draw thread (zero allocations, zero main-thread I/O).
 */
public final class LagramThermalController {

    public static final int TIER_NORMAL = 0; // NONE / LIGHT (cold)
    public static final int TIER_WARM = 1;   // MODERATE (tibio)
    public static final int TIER_HOT = 2;    // SEVERE / CRITICAL / EMERGENCY / SHUTDOWN (caliente)

    private static final long COOLDOWN_HYSTERESIS_MS = 8_000L;

    private static final Object LOCK = new Object();
    private static volatile boolean initialized;
    private static volatile int currentTier = TIER_NORMAL;
    private static volatile int pendingCoolDownTier = TIER_NORMAL;
    private static volatile int thermalGeneration = 0;

    private static final Runnable COOL_DOWN_RUNNABLE = () -> {
        synchronized (LOCK) {
            if (pendingCoolDownTier < currentTier) {
                currentTier = pendingCoolDownTier;
                thermalGeneration++;
            }
        }
    };

    private LagramThermalController() {}

    public static void init(@NonNull Context context) {
        if (initialized) {
            return;
        }
        synchronized (LOCK) {
            if (initialized) {
                return;
            }
            initialized = true;
            try {
                final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
                final PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
                if (pm == null) {
                    return;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    applyMeasuredTierLocked(mapAndroidThermalStatus(pm.getCurrentThermalStatus()), true);
                    pm.addThermalStatusListener(
                            command -> Utilities.globalQueue.postRunnable(command),
                            status -> onRawThermalStatusChanged(status)
                    );
                } else {
                    applyMeasuredTierLocked(pm.isPowerSaveMode() ? TIER_WARM : TIER_NORMAL, true);
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
    }

    public static int mapAndroidThermalStatus(int status) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return TIER_NORMAL;
        }
        if (status >= PowerManager.THERMAL_STATUS_SEVERE) {
            return TIER_HOT;
        }
        if (status >= PowerManager.THERMAL_STATUS_MODERATE) {
            return TIER_WARM;
        }
        return TIER_NORMAL;
    }

    private static void onRawThermalStatusChanged(int status) {
        final int measured = mapAndroidThermalStatus(status);
        synchronized (LOCK) {
            applyMeasuredTierLocked(measured, false);
        }
    }

    private static void applyMeasuredTierLocked(int measuredTier, boolean immediate) {
        if (measuredTier == currentTier) {
            pendingCoolDownTier = measuredTier;
            Utilities.globalQueue.cancelRunnable(COOL_DOWN_RUNNABLE);
            return;
        }
        if (immediate || measuredTier > currentTier) {
            // Escalate immediately when heating up to prevent dropped frames
            pendingCoolDownTier = measuredTier;
            Utilities.globalQueue.cancelRunnable(COOL_DOWN_RUNNABLE);
            currentTier = measuredTier;
            thermalGeneration++;
        } else {
            // Debounce cool-down to avoid oscillating around the thermal boundary
            pendingCoolDownTier = measuredTier;
            Utilities.globalQueue.cancelRunnable(COOL_DOWN_RUNNABLE);
            Utilities.globalQueue.postRunnable(COOL_DOWN_RUNNABLE, COOLDOWN_HYSTERESIS_MS);
        }
    }

    public static int getTier() {
        return currentTier;
    }

    public static int getThermalGeneration() {
        return thermalGeneration;
    }

    public static boolean isWarm() {
        return currentTier == TIER_WARM;
    }

    public static boolean isWarmOrHot() {
        return currentTier >= TIER_WARM;
    }

    public static boolean isHot() {
        return currentTier >= TIER_HOT;
    }

    /**
     * Downscale factor for Sculpted 3D backdrop blur RenderNodes.
     * Because downscaleRadius() scales sigma proportionally, the visual 18dp Gaussian blur stays
     * visually identical while GPU pixel fill-rate drops ~55% when warm (6x6) and ~75% when hot (8x8).
     */
    public static int getBlurScale() {
        switch (currentTier) {
            case TIER_HOT:
                return 8;
            case TIER_WARM:
                return 6;
            default:
                return 4;
        }
    }

    /**
     * Minimum interval (ms) between pure-scroll backdrop blur re-captures during active flings.
     * Resting frames and non-scroll invalidations always flush immediately so the UI is always crisp.
     */
    public static long getBlurScrollMinIntervalMs() {
        switch (currentTier) {
            case TIER_HOT:
                return 50L; // ~20 Hz blur updates under severe thermal throttling while list stays smooth
            case TIER_WARM:
                return 33L; // ~30 Hz blur updates while warm
            default:
                return 16L; // ~60 Hz silky backdrop blur at cool/normal temps (30-38 C) while list stays at 90-120 Hz (resting frame flushes immediately)
        }
    }

    /**
     * Minimum interval (ms) between pure-scroll backdrop blur re-captures during high-velocity flings
     * (SCROLL_STATE_SETTLING). Cuts GPU blur capture load by ~50% while slow finger drags remain 60 Hz
     * and resting frames still flush immediately on SCROLL_STATE_IDLE.
     */
    public static long getBlurFlingMinIntervalMs() {
        switch (currentTier) {
            case TIER_HOT:
                return 66L; // ~15 Hz during fast fling under severe thermal throttling
            case TIER_WARM:
                return 50L; // ~20 Hz during fast fling while warm
            default:
                return 33L; // ~30 Hz during fast fling at cool/normal temps while list runs at 120 Hz
        }
    }

    /**
     * Whether RecyclerListView should request REQUESTED_FRAME_RATE_CATEGORY_HIGH (120 Hz) on scroll.
     * In HOT state, letting the system thermal VRR governor choose a rock-solid 60–90 Hz avoids
     * alternating dropped frames (jank) and reduces SoC heat.
     */
    public static boolean allowHighRefreshRateScroll() {
        return currentTier < TIER_HOT;
    }

    /**
     * Velocity floor (px/s) passed to View.setFrameContentVelocity() on Android 15+ LTPO panels.
     */
    public static float getScrollMinVelocityFloor() {
        switch (currentTier) {
            case TIER_HOT:
                return 0f;
            case TIER_WARM:
                return 1200f;
            default:
                return 2400f;
        }
    }
}
