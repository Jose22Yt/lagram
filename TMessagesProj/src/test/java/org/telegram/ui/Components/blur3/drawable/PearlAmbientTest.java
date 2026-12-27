package org.telegram.ui.Components.blur3.drawable;

import android.graphics.Color;

import androidx.core.graphics.ColorUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35)
public class PearlAmbientTest {
    @Test public void contrastAcrossCustomThemes() {
        int[] backgrounds = { Color.BLACK, Color.WHITE, 0xff131419, 0xfff5f3f0, 0xff646c91, 0xff757575 };
        int[] accents = { Color.BLACK, Color.WHITE, Color.YELLOW, 0xffbba5ff, 0xffb7e66c, 0xff76cfff, 0xffff987e };
        for (int background : backgrounds) {
            for (int accent : accents) {
                for (int tint : new int[]{0, 35, 100}) {
                    PearlAmbient palette = PearlAmbient.palette(background, accent, tint);
                    assertEquals(accent, palette.accent);
                    assertTrue(ColorUtils.calculateContrast(palette.onAccent, palette.accent) >= 4.5);
                    assertTrue(ColorUtils.calculateContrast(palette.ink, palette.card) >= 4.5);
                    assertTrue(ColorUtils.calculateContrast(palette.ink, palette.top) >= 4.5);
                    assertTrue(ColorUtils.calculateContrast(palette.ink, palette.bottom) >= 4.5);
                    int brightest = ColorUtils.blendARGB(palette.top, palette.light, palette.dark ? .297f : .189f);
                    assertTrue(ColorUtils.calculateContrast(palette.ink, brightest) >= 4.5);
                }
            }
        }
    }

    @Test public void cachedSurfacesRespondToTintAccentAndBackground() {
        PearlAmbient a = PearlAmbient.palette(0xff131419, 0xffbba5ff, 35);
        assertSame(a, PearlAmbient.palette(0xff131419, 0xffbba5ff, 35));
        assertNotEquals(a.top, PearlAmbient.palette(0xff131419, 0xffbba5ff, 0).top);
        assertNotEquals(a.card, PearlAmbient.palette(0xff131419, 0xffff987e, 35).card);
        assertNotEquals(a.bottom, PearlAmbient.palette(0xfff5f3f0, 0xffbba5ff, 35).bottom);
        assertEquals(PearlAmbient.palette(0xff131419, 0xffbba5ff, 0).top,
                PearlAmbient.palette(0xff131419, 0xffff987e, 0).top);
    }
}
