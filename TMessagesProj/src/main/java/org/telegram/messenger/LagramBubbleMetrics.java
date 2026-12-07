package org.telegram.messenger;

/**
 * Lagram's native bubble contract. Logical iOS points map to Android density-independent
 * units, never to physical display DPI. See docs/native-bubbles.md for pinned upstream sources.
 */
public final class LagramBubbleMetrics {
    public static final int TEXT_SIZE = 15;
    public static final int TABLET_TEXT_SIZE = 17;
    public static final int CORNER_RADIUS = 16;
    public static final int MERGED_RADIUS = 8;
    public static final int MEDIA_RADIUS = 15;
    public static final int TEXT_SIDE_INSET = 11;
    public static final int TAIL_WIDTH = 6;
    public static final int MIN_BODY_WIDTH = 40;
    public static final int MIN_BODY_HEIGHT = 32;
    public static final int SINGLE_LINE_MIN_BODY_HEIGHT = 24;
    public static final int SINGLE_LINE_VERTICAL_PADDING = 3;
    public static final float VERTICAL_DRAW_INSET = 2f;
    public static final float TEXT_LINE_SPACING = 0.06f;

    private LagramBubbleMetrics() {}

    public static int verticalDrawInsetPx(float density) {
        // Joined cells expand by ceil(1dp), so round each half of the inset
        // separately to preserve the gap at fractional densities too.
        return (int) (VERTICAL_DRAW_INSET * Math.ceil(density));
    }

    public static int defaultTextSize(boolean tablet, boolean fold) {
        return tablet && !fold ? TABLET_TEXT_SIZE : TEXT_SIZE;
    }

    // Telegram-iOS ChatMessageDateAndStatusNode: regular floor(baseDisplaySize * 11 / 17).
    public static int timestampTextSize(int bodyTextSize) {
        int size = bodyTextSize > 0 ? bodyTextSize : TEXT_SIZE;
        return Math.max(1, (int) ((long) size * 11 / 17));
    }

    // ChatMessageMergeFingerprint: strict ten-minute boundary, in either chronological order.
    public static boolean withinMergeInterval(int firstTimestamp, int secondTimestamp) {
        return Math.abs((long) firstTimestamp - secondTimestamp) < 10 * 60;
    }

    // ChatMessageItemWidthFill.widthFor, compact layout (also the upstream default).
    public static float maximumBubbleWidth(float availableWidth) {
        return Math.max(1f, availableWidth <= 500f
                ? availableWidth - 76f : (float) Math.floor(availableWidth * 0.78f));
    }

    public static int textSizeForSystemScale(float scale) {
        if (Float.isNaN(scale) || Float.isInfinite(scale) || scale <= 0) scale = 1f;
        return Math.max(1, Math.round(TEXT_SIZE * scale));
    }
}
