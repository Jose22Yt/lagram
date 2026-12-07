package org.telegram.ui.lagram;

import android.graphics.Typeface;
import android.text.TextPaint;

import org.telegram.messenger.LagramBubbleMetrics;

/** Timestamp typography shared by real message measurement, drawing and settings previews. */
public final class LagramMessageTimeStyle {
    private LagramMessageTimeStyle() {}

    public static void apply(TextPaint paint, int bodyTextSize, float density) {
        paint.setTypeface(Typeface.DEFAULT);
        paint.setFakeBoldText(false);
        paint.setTextScaleX(1f);
        paint.setTextSize(LagramBubbleMetrics.timestampTextSize(bodyTextSize) * density);
    }

    public static int lineHeight(TextPaint paint, float density, float minimumDp) {
        return (int) Math.ceil(Math.max(minimumDp * density, paint.getFontSpacing() + 2f * density));
    }
}
