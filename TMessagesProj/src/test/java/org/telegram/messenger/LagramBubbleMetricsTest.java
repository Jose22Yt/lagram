package org.telegram.messenger;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LagramBubbleMetricsTest {
    @Test public void phoneAndWideWindowWidthsFollowUpstreamBranches() {
        assertEquals(284f, LagramBubbleMetrics.maximumBubbleWidth(360f), 0f);
        assertEquals(424f, LagramBubbleMetrics.maximumBubbleWidth(500f), 0f);
        assertEquals(390f, LagramBubbleMetrics.maximumBubbleWidth(501f), 0f);
        assertEquals(624f, LagramBubbleMetrics.maximumBubbleWidth(800f), 0f);
        assertEquals(1f, LagramBubbleMetrics.maximumBubbleWidth(20f), 0f);
    }
    @Test public void nativeTextFollowsSystemAccessibilityScale() {
        assertEquals(15, LagramBubbleMetrics.textSizeForSystemScale(1f));
        assertEquals(23, LagramBubbleMetrics.textSizeForSystemScale(1.5f));
        assertEquals(30, LagramBubbleMetrics.textSizeForSystemScale(2f));
    }
    @Test public void malformedScaleFallsBackToReadableNativeSize() {
        assertEquals(15, LagramBubbleMetrics.textSizeForSystemScale(0));
        assertEquals(15, LagramBubbleMetrics.textSizeForSystemScale(Float.NaN));
        assertEquals(15, LagramBubbleMetrics.textSizeForSystemScale(Float.POSITIVE_INFINITY));
    }
    @Test public void mergeBoundaryIsStrictAndSymmetricWithoutOverflow() {
        assertTrue(LagramBubbleMetrics.withinMergeInterval(1000, 1599));
        assertTrue(LagramBubbleMetrics.withinMergeInterval(1599, 1000));
        assertFalse(LagramBubbleMetrics.withinMergeInterval(1000, 1600));
        assertFalse(LagramBubbleMetrics.withinMergeInterval(Integer.MIN_VALUE, Integer.MAX_VALUE));
    }

    @Test public void defaultSizeMatchesPhoneTabletAndFoldResetRules() {
        assertEquals(15, LagramBubbleMetrics.defaultTextSize(false, false));
        assertEquals(17, LagramBubbleMetrics.defaultTextSize(true, false));
        assertEquals(15, LagramBubbleMetrics.defaultTextSize(true, true));
        assertEquals(15, LagramBubbleMetrics.defaultTextSize(false, true));
    }

    @Test public void timestampsFollowTheUpstreamRatioAndOriginalTextControl() {
        assertEquals(9, LagramBubbleMetrics.timestampTextSize(15));
        assertEquals(11, LagramBubbleMetrics.timestampTextSize(17));
        assertEquals(12, LagramBubbleMetrics.timestampTextSize(20));
        assertEquals(19, LagramBubbleMetrics.timestampTextSize(30));
        assertEquals(9, LagramBubbleMetrics.timestampTextSize(0));
        for (int size = 12; size <= 30; size++) {
            assertTrue(LagramBubbleMetrics.timestampTextSize(size) < size);
        }
    }

}
