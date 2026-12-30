package org.telegram.ui.ActionBar;

/** One monotonic timeline per navigation, independent of the display refresh rate. */
final class LagramTransitionClock {
    private long start;
    private final long duration;
    private boolean first = true;
    private float last;

    LagramTransitionClock(long nowNanos, float durationMs) {
        start = nowNanos;
        duration = (long) (durationMs * 1_000_000d);
    }

    float progress(long frameNanos) {
        if (duration <= 0) return 1f;
        if (first) {
            first = false;
            // Do not count a slow initial view inflation as visible motion.
            if (frameNanos - start > 40_000_000L) start = frameNanos;
        }
        long elapsed = frameNanos - start;
        last = elapsed >= duration ? 1f : Math.max(last, elapsed / (float) duration);
        return last;
    }
}
