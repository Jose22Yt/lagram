package org.telegram.ui.lagram;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class LagramProfileBackdropHelperTest {

    @Test
    public void buildProfileGradientProducesOpaqueBackdropAndTranslucentButton() {
        int[] dark = LagramProfileBackdropHelper.buildProfileGradient(0xFF3A86FF, true);
        assertEquals(3, dark.length);
        assertEquals(0xFF, dark[0] >>> 24);
        assertEquals(0xFF, dark[1] >>> 24);
        assertTrue((dark[2] >>> 24) > 0 && (dark[2] >>> 24) < 0xFF);
        assertNotEquals(dark[0], dark[1]);
        assertTrue(LagramGlassContrastPolicy.luminance(dark[1]) > LagramGlassContrastPolicy.luminance(dark[0]));
    }

    @Test
    public void darkModeBackdropKeepsSafeContrastForWhiteHeaderText() {
        int[] colors = LagramProfileBackdropHelper.buildProfileGradient(0xFFFFE066, true);
        assertTrue(LagramGlassContrastPolicy.contrast(0xFFFFFFFF, colors[0]) >= 4.5);
    }

    @Test
    public void neutralGraySeedStillProducesValidNonBlackGradient() {
        int[] light = LagramProfileBackdropHelper.buildProfileGradient(0xFF888888, false);
        assertEquals(0xFF, light[0] >>> 24);
        assertEquals(0xFF, light[1] >>> 24);
        assertNotEquals(0xFF000000, light[0]);
        assertNotEquals(0xFF000000, light[1]);
    }

    @Test
    public void rgbHsvRoundTripPreservesPrimaryColors() {
        float[] red = LagramProfileBackdropHelper.rgbToHsv(0xFFFF0000);
        assertEquals(0f, red[0], 0.5f);
        assertEquals(1f, red[1], 0.01f);
        assertEquals(1f, red[2], 0.01f);
        assertEquals(0xFFFF0000, LagramProfileBackdropHelper.hsvToRgb(red[0], red[1], red[2]));
    }
}
