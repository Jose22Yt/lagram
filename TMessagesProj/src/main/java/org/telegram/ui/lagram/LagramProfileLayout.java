package org.telegram.ui.lagram;

import android.graphics.RectF;

/** Layout of the profile actions row: wide primary Liquid Glass pill + large circular Liquid Glass buttons. */
public final class LagramProfileLayout {
    public static final float MAX_BUTTON_SIZE_DP = 54f;
    public static final float CIRCULAR_BUTTON_SIZE_DP = 52f;
    public static final float SINGLE_PILL_MAX_WIDTH_DP = 220f;
    public static final float MIN_PILL_WIDTH_DP = 122f;
    public static final float DEFAULT_GAP_DP = 10f;
    public static final float COMPACT_GAP_DP = 8f;

    private LagramProfileLayout() {}

    public static final class RowMetrics {
        public float pillWidth;
        public float circleDiameter;
        public float gap;
        public float startOffset;
    }

    /**
     * Computes slot widths for the primary horizontal pill (slot 0) and secondary circular buttons (slots 1..N-1).
     * Guarantees zero overlap across screen widths, action counts (1..6), and scroll collapse heights.
     */
    public static void computeRowMetrics(float availWidth, float slotHeight, int activeCount, float density, RowMetrics out) {
        if (activeCount <= 0 || availWidth <= 0f || slotHeight <= 0f) {
            out.pillWidth = 0f;
            out.circleDiameter = 0f;
            out.gap = 0f;
            out.startOffset = 0f;
            return;
        }
        final float maxButtonSize = MAX_BUTTON_SIZE_DP * density;
        if (activeCount == 1) {
            final float h = Math.min(maxButtonSize, slotHeight);
            final float maxSingleW = Math.max(h, SINGLE_PILL_MAX_WIDTH_DP * density);
            out.pillWidth = Math.min(availWidth, maxSingleW);
            out.circleDiameter = h;
            out.gap = 0f;
            out.startOffset = Math.max(0f, (availWidth - out.pillWidth) * 0.5f);
            return;
        }

        final int secondaryCount = activeCount - 1;
        final float gap = (activeCount >= 5 || availWidth < 310f * density ? COMPACT_GAP_DP : DEFAULT_GAP_DP) * density;
        final float minPillWidth = Math.min(MIN_PILL_WIDTH_DP * density, availWidth * 0.42f);
        final float maxCircleByWidth = (availWidth - gap * secondaryCount - minPillWidth) / secondaryCount;
        final float diameter = Math.max(0f, Math.min(maxButtonSize, Math.min(slotHeight, maxCircleByWidth)));
        final float pillWidth = Math.max(diameter, availWidth - secondaryCount * diameter - secondaryCount * gap);

        out.pillWidth = pillWidth;
        out.circleDiameter = diameter;
        out.gap = gap;
        out.startOffset = 0f;
    }

    /**
     * Computes the exact Liquid Glass shape rect inside a button's slot:
     * a full-height horizontal capsule for the primary action, or a centered square circle for secondary actions.
     */
    public static void actionShape(RectF slot, boolean isPrimaryPill, RectF out, float density) {
        final float h = Math.max(0f, Math.min(MAX_BUTTON_SIZE_DP * density, slot.height()));
        if (h <= 0f || slot.width() <= 0f) {
            out.setEmpty();
            return;
        }
        if (isPrimaryPill) {
            final float w = Math.max(0f, slot.width());
            final float top = slot.centerY() - h * 0.5f;
            out.set(slot.left, top, slot.left + w, top + h);
        } else {
            final float d = Math.max(0f, Math.min(h, slot.width()));
            final float left = slot.centerX() - d * 0.5f;
            final float top = slot.centerY() - d * 0.5f;
            out.set(left, top, left + d, top + d);
        }
    }

    public static void actionCircle(RectF slot, RectF out, float density) {
        actionCircle(slot, out, density, 0);
    }

    public static void actionCircle(RectF slot, RectF out, float density, float captionHeight) {
        if (slot.width() <= 0f || slot.height() <= 0f) {
            float cx = slot.centerX();
            float cy = slot.centerY();
            out.set(cx, cy, cx, cy);
            return;
        }
        if (captionHeight <= 0f) {
            // Icon-only circular button: centered vertically in the slot at up to 52dp,
            // scaling cleanly on narrow screens or scroll collapse without ever overlapping neighbours.
            float diameter = Math.max(0f, Math.min(CIRCULAR_BUTTON_SIZE_DP * density,
                    Math.min(slot.width() - 4f * density, slot.height())));
            float left = slot.centerX() - diameter * .5f;
            float top = slot.centerY() - diameter * .5f;
            out.set(left, top, left + diameter, top + diameter);
            return;
        }
        // Captioned circular button: reserve the caption even during collapse; never turn a circle
        // into an oval or let it overlap the caption or its neighbouring action.
        float captionReserve = Math.max(20f * density, captionHeight + 3f * density);
        float diameter = Math.max(0f, Math.min(CIRCULAR_BUTTON_SIZE_DP * density,
                Math.min(slot.width() - 6f * density, slot.height() - captionReserve)));
        float left = slot.centerX() - diameter * .5f;
        out.set(left, slot.top, left + diameter, slot.top + diameter);
    }
}
