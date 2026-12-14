package org.telegram.ui.lagram;

import android.graphics.RectF;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35)
public class LagramProfileLayoutTest {
    @Test public void longCaptionsFitBelowCircularGlassWithoutClipping() {
        for (float density : new float[]{1f, 1.5f, 2.625f, 3f, 4f}) {
            for (float captionHeight : new float[]{12, 22, 29}) {
                RectF slot = new RectF(0, 6 * density, 72 * density, 74 * density);
                RectF circle = new RectF();
                LagramProfileLayout.actionCircle(slot, circle, density, captionHeight * density);
                assertEquals(circle.width(), circle.height(), .001f);
                assertTrue(circle.bottom + 3 * density + captionHeight * density <= slot.bottom + .001f);
            }
        }
    }

    @Test public void circlesStayRoundAndInsideTheirSlotsAcrossDensitiesAndCollapse() {
        for (float density : new float[]{1f, 1.5f, 2.625f, 3f, 4f}) {
            for (int count : new int[]{3, 4, 5, 6}) {
                for (float height : new float[]{0, 18, 32, 50, 68}) {
                    float width = (320f - 28 - 7 * (count - 1)) / count;
                    RectF slot = new RectF(14 * density, 6 * density,
                            (14 + width) * density, (6 + height) * density);
                    RectF circle = new RectF();
                    LagramProfileLayout.actionCircle(slot, circle, density);
                    assertEquals(circle.width(), circle.height(), .001f);
                    if (height > 0) {
                        assertEquals(slot.centerX(), circle.centerX(), .001f);
                        assertEquals(slot.centerY(), circle.centerY(), .001f);
                    }
                    assertTrue(circle.width() <= LagramProfileLayout.CIRCULAR_BUTTON_SIZE_DP * density + .001f);
                    assertTrue(circle.left >= slot.left - .001f && circle.right <= slot.right + .001f);
                    assertTrue(circle.top >= slot.top - .001f && circle.bottom <= slot.bottom + .001f);
                }
            }
        }
    }

    @Test public void primaryPillAndLargeCirclesFitWithoutOverlapAcrossWidthsAndCounts() {
        LagramProfileLayout.RowMetrics metrics = new LagramProfileLayout.RowMetrics();
        RectF slot = new RectF();
        RectF shape = new RectF();
        for (float density : new float[]{1f, 2f, 3f}) {
            for (float screenDp : new float[]{320f, 360f, 392f, 412f}) {
                float availW = (screenDp - 28f) * density;
                for (int count : new int[]{1, 2, 3, 4, 5}) {
                    for (float heightDp : new float[]{24f, 48f, 58f}) {
                        float slotH = heightDp * density;
                        LagramProfileLayout.computeRowMetrics(availW, slotH, count, density, metrics);
                        if (count == 1) {
                            assertTrue(metrics.pillWidth <= availW + .001f);
                            assertTrue(metrics.startOffset >= 0f);
                        } else {
                            float totalW = metrics.pillWidth + (count - 1) * metrics.circleDiameter + (count - 1) * metrics.gap;
                            assertEquals(availW, totalW, .05f);
                            assertTrue(metrics.pillWidth >= metrics.circleDiameter - .001f);
                            assertTrue(metrics.circleDiameter <= LagramProfileLayout.MAX_BUTTON_SIZE_DP * density + .001f);
                        }

                        // Primary pill shape
                        slot.set(0f, 0f, metrics.pillWidth, slotH);
                        LagramProfileLayout.actionShape(slot, true, shape, density);
                        assertEquals(metrics.pillWidth, shape.width(), .001f);
                        assertTrue(shape.height() <= LagramProfileLayout.MAX_BUTTON_SIZE_DP * density + .001f);
                        assertTrue(shape.top >= slot.top - .001f && shape.bottom <= slot.bottom + .001f);

                        // Secondary circle shape
                        if (count > 1) {
                            slot.set(0f, 0f, metrics.circleDiameter, slotH);
                            LagramProfileLayout.actionShape(slot, false, shape, density);
                            assertEquals(shape.width(), shape.height(), .001f);
                            assertTrue(shape.left >= slot.left - .001f && shape.right <= slot.right + .001f);
                            assertTrue(shape.top >= slot.top - .001f && shape.bottom <= slot.bottom + .001f);
                        }
                    }
                }
            }
        }
    }
}
