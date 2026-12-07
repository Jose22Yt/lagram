package org.telegram.messenger;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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
    @Test public void mergeBoundaryIsStrictAndSymmetricWithoutOverflow() {
        assertTrue(LagramBubbleMetrics.withinMergeInterval(1000, 1599));
        assertTrue(LagramBubbleMetrics.withinMergeInterval(1599, 1000));
        assertFalse(LagramBubbleMetrics.withinMergeInterval(1000, 1600));
        assertFalse(LagramBubbleMetrics.withinMergeInterval(Integer.MIN_VALUE, Integer.MAX_VALUE));
    }

}
