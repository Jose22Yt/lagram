package org.telegram.messenger;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class LagramBubbleMetricsTest {
    @Test public void phoneAndWideWindowWidthsFollowUpstreamBranches() {
        assertEquals(324f, LagramBubbleMetrics.maximumBubbleWidth(360f), 0f);
        assertEquals(464f, LagramBubbleMetrics.maximumBubbleWidth(500f), 0f);
        assertEquals(425f, LagramBubbleMetrics.maximumBubbleWidth(501f), 0f);
        assertEquals(680f, LagramBubbleMetrics.maximumBubbleWidth(800f), 0f);
        assertEquals(1f, LagramBubbleMetrics.maximumBubbleWidth(20f), 0f);
    }
    @Test public void nativeTextFollowsSystemAccessibilityScale() {
        assertEquals(17, LagramBubbleMetrics.textSizeForSystemScale(1f));
        assertEquals(26, LagramBubbleMetrics.textSizeForSystemScale(1.5f));
        assertEquals(34, LagramBubbleMetrics.textSizeForSystemScale(2f));
    }
    @Test public void malformedScaleFallsBackToReadableNativeSize() {
        assertEquals(17, LagramBubbleMetrics.textSizeForSystemScale(0));
        assertEquals(17, LagramBubbleMetrics.textSizeForSystemScale(Float.NaN));
        assertEquals(17, LagramBubbleMetrics.textSizeForSystemScale(Float.POSITIVE_INFINITY));
    }
}
