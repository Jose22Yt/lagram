package org.telegram.ui.Components.blur3.drawable;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import org.robolectric.annotation.GraphicsMode;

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
                    assertNotEquals(palette.selectedTop, palette.selectedBottom);
                    assertTrue(ColorUtils.calculateContrast(palette.onAccent, palette.selectedTop) >= 4.5);
                    assertTrue(ColorUtils.calculateContrast(palette.onAccent, palette.selectedBottom) >= 4.5);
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

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void pearlStaysInsideCapsuleThroughoutSelection() {
        Bitmap image = Bitmap.createBitmap(240, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        RectF bounds = new RectF(8, 8, 232, 88);
        try {
            for (int accent : new int[]{Color.BLACK, Color.WHITE, Color.BLUE, 0xff76cfff, 0xff777777}) {
                PearlAmbient palette = PearlAmbient.palette(0xff131419, accent, 35);
                for (float progress : new float[]{0, .25f, .5f, .75f, 1}) {
                    image.eraseColor(Color.TRANSPARENT);
                    PearlV4.SHARED.drawPill(canvas, null, bounds, palette, progress, 1, 40);
                    for (int y = 0; y < 96; y++) {
                        for (int x = 0; x < 240; x++) {
                            float dx = Math.max(0, Math.abs(x + .5f - 120) - 72);
                            float dy = y + .5f - 48;
                            if (dx * dx + dy * dy > 41 * 41) {
                                assertEquals(0, Color.alpha(image.getPixel(x, y)));
                            }
                        }
                    }
                    assertEquals(255, Color.alpha(image.getPixel(120, 48)));
                    if (progress == 1) assertNotEquals(image.getPixel(120, 12), image.getPixel(120, 83));
                }
            }
        } finally {
            image.recycle();
        }
    }
}
