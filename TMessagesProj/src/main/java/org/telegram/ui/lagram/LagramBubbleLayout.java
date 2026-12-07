package org.telegram.ui.lagram;

import org.telegram.messenger.LagramBubbleMetrics;

/** Compact single-line cells measured against the actual visible bubble, not its shadow bounds. */
public final class LagramBubbleLayout {
    private LagramBubbleLayout() {}

    private static int dp(float value, float density) {
        return (int) Math.ceil(value * density);
    }

    private static int bodyHeight(int textHeight, int metadataHeight, float density) {
        return Math.max(dp(LagramBubbleMetrics.SINGLE_LINE_MIN_BODY_HEIGHT, density),
                Math.max(textHeight, metadataHeight) + 2 * dp(LagramBubbleMetrics.SINGLE_LINE_VERTICAL_PADDING, density));
    }

    public static int bodyTop(float density, boolean joinedTop) {
        return (joinedTop ? -1 : 1) * dp(1, density)
                + LagramBubbleMetrics.verticalDrawInsetPx(density);
    }

    public static int bodyBottomInset(float density, boolean joinedTop, boolean joinedBottom) {
        int offset = joinedBottom ? (joinedTop ? 0 : dp(1, density)) : dp(2, density);
        return offset - (joinedTop ? 0 : dp(1, density)) - (joinedBottom ? dp(1, density) : 0)
                + LagramBubbleMetrics.verticalDrawInsetPx(density);
    }

    public static int singleLineCellHeight(int textHeight, int metadataHeight, float density,
                                           boolean joinedTop, boolean joinedBottom) {
        return bodyHeight(textHeight, metadataHeight, density) + bodyTop(density, joinedTop)
                + bodyBottomInset(density, joinedTop, joinedBottom);
    }

    public static int singleLineTextTop(int textHeight, int metadataHeight, float density, boolean joinedTop) {
        return bodyTop(density, joinedTop) + (bodyHeight(textHeight, metadataHeight, density) - textHeight) / 2;
    }
}
