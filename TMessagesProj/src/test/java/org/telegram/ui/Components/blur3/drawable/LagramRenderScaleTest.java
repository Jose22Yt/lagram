package org.telegram.ui.Components.blur3.drawable;

import org.junit.Test;
import static org.junit.Assert.*;

public class LagramRenderScaleTest {
    @Test public void smallPillsPreserveDetailEvenWhenHot() {
        assertEquals(1, LagramRenderScale.choose(47, 500, 8));
        assertEquals(4, LagramRenderScale.choose(500, 48, 8));
        assertEquals(6, LagramRenderScale.choose(72, 72, 8));
        assertEquals(8, LagramRenderScale.choose(96, 500, 8));
    }

    @Test public void neverExceedsThermalLimitOrUndersamples() {
        for (int tier : new int[]{4, 6, 8}) {
            for (int i = 1; i <= 400; i++) {
                int scale = LagramRenderScale.choose(i, 400, tier);
                assertTrue(scale <= tier && (scale == 1 || i / scale >= 12));
                assertEquals(scale, LagramRenderScale.choose(400, i, tier));
            }
        }
    }
}
