package org.telegram.ui.Components.blur3.drawable;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import org.robolectric.annotation.GraphicsMode;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LagramConfig;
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
        int[] accents = { Color.BLACK, Color.WHITE, Color.RED, Color.GREEN, Color.BLUE, Color.CYAN, Color.MAGENTA, Color.YELLOW, 0xffbba5ff, 0xffb7e66c, 0xff76cfff, 0xffff987e };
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
    public void connectedEndsAndSelectedCornersUseOneClip() {
        Bitmap bitmap = Bitmap.createBitmap(220, 100, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        RectF bounds = new RectF(10, 10, 210, 90);
        try {
            for (boolean left : new boolean[]{false, true}) {
                for (boolean right : new boolean[]{false, true}) {
                    for (float progress : new float[]{0, .25f, .5f, .75f, 1}) {
                        bitmap.eraseColor(Color.TRANSPARENT);
                        PearlV4.SHARED.drawConnected(canvas, null, bounds, null, true, progress, 1, left, right, 9);
                        assertTranslucent(bitmap.getPixel(110, 50));
                        for (int y : new int[]{11, 88}) {
                            assertEquals(0, Color.alpha(bitmap.getPixel(11, y)));
                            assertEquals(0, Color.alpha(bitmap.getPixel(208, y)));
                        }
                        if (progress == 0 || progress == 1) {
                            int leftCorner = bitmap.getPixel(17, 17);
                            int rightCorner = bitmap.getPixel(202, 17);
                            if (left || progress == 1) assertEquals(Color.TRANSPARENT, leftCorner);
                            else assertTranslucent(leftCorner);
                            if (right || progress == 1) assertEquals(Color.TRANSPARENT, rightCorner);
                            else assertTranslucent(rightCorner);
                        }
                    }
                }
            }
        } finally {
            bitmap.recycle();
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void pearlStaysInsideCapsuleThroughoutSelection() {
        Bitmap image = Bitmap.createBitmap(240, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        RectF bounds = new RectF(8, 8, 232, 88);
        try {
            for (int accent : new int[]{Color.BLACK, Color.WHITE, Color.RED, Color.GREEN, Color.BLUE, Color.CYAN, Color.MAGENTA, Color.YELLOW, 0xff76cfff, 0xff777777}) {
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
                    assertTranslucent(image.getPixel(120, 48));
                    if (progress == 1) assertNotEquals(image.getPixel(120, 12), image.getPixel(120, 83));
                }
            }
        } finally {
            image.recycle();
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void pressedAndFadingPillsKeepTransparentCorners() {
        android.view.View host = new android.view.View(org.robolectric.RuntimeEnvironment.getApplication());
        host.setPressed(true);
        PearlAmbient palette = PearlAmbient.palette(0xff131419, 0xff76cfff, 35);
        Bitmap image = Bitmap.createBitmap(368, 208, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        try {
            for (RectF rect : new RectF[]{new RectF(12, 10, 288, 150), new RectF(8.5f, 12, 334.5f, 191),
                    new RectF(12, 10, 80, 78), new RectF(10, 8, 350, 76)}) {
                float r = Math.min(rect.width(), rect.height()) / 2f;
                for (float t : new float[]{0f, .5f, 1f}) {
                    image.eraseColor(Color.TRANSPARENT);
                    int centerX = (int) rect.centerX(), centerY = (int) rect.centerY();
                    PearlV4.SHARED.drawPill(canvas, host, rect, palette, t, 1f, 0f);
                    int fullAlpha = Color.alpha(image.getPixel(centerX, centerY));
                    assertTranslucent(image.getPixel(centerX, centerY));
                    image.eraseColor(Color.TRANSPARENT);
                    int depth = canvas.getSaveCount();
                    PearlV4.SHARED.drawPill(canvas, host, rect, palette, t, .5f, 0f);
                    assertEquals(depth, canvas.getSaveCount());
                    int x = (int) (r * .2f);
                    for (float edgeX : new float[]{rect.left + x, rect.right - x}) {
                        for (float edgeY : new float[]{rect.top + x, rect.bottom - x}) {
                            assertEquals(0, Color.alpha(image.getPixel((int) edgeX, (int) edgeY)));
                        }
                    }
                    assertEquals(fullAlpha * .5f, Color.alpha(image.getPixel(centerX, centerY)), 1f);
                }
            }
        } finally {
            image.recycle();
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void selectedCrestSurvivesThemeAndIntensityChanges() {
        int previousIntensity = LagramConfig.pearlIntensity;
        int previousTint = LagramConfig.pearlTint;
        Bitmap image = Bitmap.createBitmap(240, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        RectF bounds = new RectF(8, 8, 232, 88);
        try {
            for (int bg : new int[]{0xff131419, 0xfff5f3f0}) {
                for (int accent : new int[]{Color.BLACK, Color.WHITE, Color.RED, Color.GREEN, Color.BLUE,
                        Color.YELLOW, Color.MAGENTA, Color.CYAN, 0xff76cfff, 0xffbba5ff, 0xffb7e66c}) {
                    for (int tint : new int[]{26, 50}) {
                        LagramConfig.pearlTint = tint;
                        PearlAmbient palette = PearlAmbient.palette(bg, accent, tint);
                        for (int intensity : new int[]{0, 65, 100, 0}) {
                            LagramConfig.pearlIntensity = intensity;
                            image.eraseColor(Color.TRANSPARENT);
                            PearlV4.SHARED.drawPill(canvas, null, bounds, palette, 1, 1, 40);
                            assertEquals(0, Color.alpha(image.getPixel(10, 10)));
                            int crest = ColorUtils.compositeColors(image.getPixel(120, 11), bg);
                            int shoulder = ColorUtils.compositeColors(image.getPixel(120, 20), bg);
                            assertTrue(ColorUtils.calculateLuminance(crest) > ColorUtils.calculateLuminance(shoulder));
                            int center = ColorUtils.compositeColors(image.getPixel(120, 48), bg);
                            assertTrue("Selected pill contrast for background " + Integer.toHexString(bg)
                                    + ", accent " + Integer.toHexString(accent) + ", and tint " + tint,
                                    ColorUtils.calculateContrast(palette.pillInk(1f), center) >= 4.5);
                        }
                    }
                }
            }
        } finally {
            LagramConfig.pearlIntensity = previousIntensity;
            LagramConfig.pearlTint = previousTint;
            image.recycle();
        }
    }
    private static void assertTranslucent(int pixel) {
        int alpha = Color.alpha(pixel);
        assertTrue("Expected visible, translucent Pearl material, alpha=" + alpha, alpha > 130 && alpha < 255);
    }

    @Test public void blurIsBoundedAndKeepsReferenceFootprint() {
        assertEquals(14f, LagramReferenceGlass.diffusionDp(-1), .01f);
        assertEquals(23f, LagramReferenceGlass.diffusionDp(53), .02f);
        assertEquals(31f, LagramReferenceGlass.diffusionDp(101), .01f);
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void themeAccentFollowsSelectionWhileIdleMatteReflectsLocalLight() {
        Bitmap image = Bitmap.createBitmap(240, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        RectF bounds = new RectF(8, 8, 232, 88);
        try {
            for (float selection : new float[]{0, .5f, 1}) {
                int first = 0;
                for (int accent : new int[]{Color.RED, Color.BLUE}) {
                    image.eraseColor(0xff1f495d);
                    PearlV4.SHARED.drawPill(canvas, null, bounds,
                            PearlAmbient.palette(0xff131419, accent, 26), selection, 1f, 40);
                    int center = image.getPixel(120, 48);
                    if (accent == Color.RED) first = center;
                    else if (selection == 0) assertEquals(first, center);
                    else assertNotEquals(first, center);
                    if (selection == 0) assertTrue(Color.blue(center) > Color.red(center));
                    if (selection == 1) {
                        if (accent == Color.RED) assertTrue(Color.red(center) > Color.blue(center));
                        else assertTrue(Color.blue(center) > Color.red(center));
                    }
                    assertEquals(0xff1f495d, image.getPixel(9, 9));
                }
            }
        } finally {
            image.recycle();
        }
    }
}
