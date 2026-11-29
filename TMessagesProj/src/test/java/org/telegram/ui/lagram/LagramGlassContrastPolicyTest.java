package org.telegram.ui.lagram;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LagramGlassContrastPolicyTest {

    @Test
    public void fullyTransparentSurfaceRemainsTransparent() {
        assertEquals(0x00FFFFFF, LagramGlassContrastPolicy.frostedSurface(0x00FFFFFF));
        assertEquals(0x00000000, LagramGlassContrastPolicy.frostedSurface(0x00000000));
    }

    @Test
    public void frostedDarkSurfaceMaintainsLowLuminanceOverWhiteBackdrop() {
        int darkTint = 0xBD23252A; // ~74% dark charcoal
        int resolved = LagramGlassContrastPolicy.frostedSurface(darkTint);

        assertTrue((resolved >>> 24) >= LagramGlassContrastPolicy.MIN_LIGHT_ALPHA);
        int overWhite = LagramGlassContrastPolicy.composite(resolved, 0xFFFFFFFF);
        assertTrue(LagramGlassContrastPolicy.luminance(overWhite) <= 0.19);
    }

    @Test
    public void frostedLightSurfaceMaintainsHighLuminanceOverBlackBackdrop() {
        int lightTint = 0xCCFFFFFF;
        int resolved = LagramGlassContrastPolicy.frostedSurface(lightTint);

        assertTrue((resolved >>> 24) >= LagramGlassContrastPolicy.MIN_LIGHT_ALPHA);
        int overBlack = LagramGlassContrastPolicy.composite(resolved, 0xFF000000);
        assertTrue(LagramGlassContrastPolicy.luminance(overBlack) >= 0.30);
    }

    @Test
    public void readableInkGuaranteesWcagContrastOverDarkAndLightGlass() {
        int darkSurface = LagramGlassContrastPolicy.frostedSurface(0xC023252A);
        int darkInkOnDark = LagramGlassContrastPolicy.readableInk(0xFF333333, darkSurface);
        assertTrue(LagramGlassContrastPolicy.minimumContrast(darkInkOnDark, darkSurface) >= 4.5);

        int lightSurface = LagramGlassContrastPolicy.frostedSurface(0xD9FFFFFF);
        int lightInkOnLight = LagramGlassContrastPolicy.readableInk(0xFFCCCCCC, lightSurface);
        assertTrue(LagramGlassContrastPolicy.minimumContrast(lightInkOnLight, lightSurface) >= 4.5);
    }

    @Test
    public void isDarkSurfaceClassifiesLightAndDarkColorsCorrectly() {
        assertTrue(LagramGlassContrastPolicy.isDarkSurface(0xFF181A1F));
        assertTrue(LagramGlassContrastPolicy.isDarkSurface(0xFF1E3A5F));
        assertFalse(LagramGlassContrastPolicy.isDarkSurface(0xFFFFFFFF));
        assertFalse(LagramGlassContrastPolicy.isDarkSurface(0xFFE3F2FD));
    }
}
