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
                    assertEquals(slot.centerX(), circle.centerX(), .001f);
                    assertTrue(circle.width() <= 48 * density + .001f);
                    assertTrue(circle.left >= slot.left && circle.right <= slot.right);
                    assertTrue(circle.bottom <= slot.bottom + .001f);
                    if (height >= 20) assertTrue(circle.bottom <= slot.bottom - 20 * density + .001f);
                }
            }
        }
    }
}
