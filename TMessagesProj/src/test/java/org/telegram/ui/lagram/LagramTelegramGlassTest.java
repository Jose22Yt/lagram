package org.telegram.ui.lagram;

import android.graphics.Bitmap;
import org.telegram.ui.lagram.music.LagramMusicSurface;
import androidx.core.graphics.ColorUtils;
import org.telegram.messenger.LagramConfig;
import org.telegram.ui.Components.blur3.drawable.LagramMotion;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import org.junit.Test;
import org.junit.Before;
import org.robolectric.RuntimeEnvironment;
import org.telegram.messenger.ApplicationLoader;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.DownscaleScrollableNoiseSuppressor;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.GlassSettings;
import org.telegram.utils.glass.source.GlassSourceColor;
import java.util.ArrayList;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=35, shadows={LagramTelegramGlassTest.Display.class, LagramTelegramGlassTest.Palette.class, LagramTelegramGlassTest.Preferences.class, LagramTelegramGlassTest.Application.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LagramTelegramGlassTest {
    @Implements(value=ApplicationLoader.class, isInAndroidSdk=false)
    public static class Application { @Implementation protected static void __staticInitializer__() {} }

    @Before public void bootstrapAndroidContext() {
        ApplicationLoader.applicationContext = RuntimeEnvironment.getApplication();
        org.telegram.messenger.LagramConfig.ensureLoaded();
        AndroidUtilities.density = 3;
        Preferences.blur = false;
        Preferences.liquid = false;
        Preferences.powerSaver = false;
    }

    @Implements(value=AndroidUtilities.class, isInAndroidSdk=false)
    public static class Display { @Implementation protected static void __staticInitializer__() {} }
    @Implements(value=Theme.class, isInAndroidSdk=false)
    public static class Palette { @Implementation protected static void __staticInitializer__() {} }
    @Implements(value=LiteMode.class, isInAndroidSdk=false)
    public static class Preferences {
        static boolean blur, liquid, powerSaver;
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected static boolean isEnabled(int flag) {
            return flag == LiteMode.FLAG_CHAT_BLUR ? blur : flag == LiteMode.FLAG_LIQUID_GLASS && liquid;
        }
        @Implementation protected static boolean isPowerSaverApplied() {
            return powerSaver;
        }
    }

    @Test public void switchesUpdateEngineGenerationInBothDirectionsAndDoNotChurnOnOrdinaryReads() {
        for (boolean blur : new boolean[]{false, true, false, true}) {
            for (boolean liquid : new boolean[]{false, true, false}) {
                GlassSettings before = GlassEngine.getCurrentGlassSettings();
                int generation = GlassEngine.getGlassSettingsGenerationId();
                Preferences.blur = blur; Preferences.liquid = liquid;
                GlassSettings after = GlassEngine.getCurrentGlassSettings();
                assertTrue(after.isBlurEnabled);
                assertFalse(after.isLiquidGlassEnabled);
                assertEquals(generation + (before.equals(after) ? 0 : 1), GlassEngine.getGlassSettingsGenerationId());
                assertSame(after, GlassEngine.getCurrentGlassSettings());
            }
        }
    }

    private BlurredBackgroundDrawable drawable(GlassSourceColor glass, org.telegram.utils.glass.source.GlassSource frost, GlassSourceColor plain) {
        BlurredBackgroundDrawable drawable = new BlurredBackgroundDrawable(glass, frost, plain);
        drawable.setHasPadding(false);
        drawable.setRadius(60);
        drawable.setColorProvider(new BlurredBackgroundColorProvider() {
            public int getBackgroundColor() { return 0; }
            public int getShadowColor() { return 0; }
            public int getStrokeColorTop() { return Color.WHITE; }
            public int getStrokeColorBottom() { return Color.WHITE; }
        });
        drawable.setBounds(48, 48, 648, 168);
        drawable.setLiquidGlassEffectAllowed();
        return drawable;
    }

    @Test public void pearlMenuKeepsStraightSidesAndNoOutsideShadow() {
        Bitmap image = Bitmap.createBitmap(280, 580, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        android.graphics.Rect bounds = new android.graphics.Rect(0, 0, 280, 580);
        android.graphics.Rect padding = new android.graphics.Rect(12, 12, 12, 12);
        boolean prevPearl = LagramConfig.pearlV4StyleEnabled;
        boolean prevM3 = LagramConfig.materialExpressiveStyleEnabled;
        try {
            LagramConfig.materialExpressiveStyleEnabled = false;
            LagramConfig.pearlV4StyleEnabled = true;
            for (boolean dark : new boolean[]{true, false}) {
                image.eraseColor(Color.TRANSPARENT);
                assertTrue(org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawPopupBackground(
                        canvas, bounds, padding, 0, dark, 255));
                assertEquals(0, image.getPixel(12, 12));
                assertEquals(0, image.getPixel(140, 570));
                assertTrue(Color.alpha(image.getPixel(16, 90)) >= 220);
                assertEquals(dark, Color.red(image.getPixel(140, 290)) < 128);
            }
        } finally {
            LagramConfig.pearlV4StyleEnabled = prevPearl;
            LagramConfig.materialExpressiveStyleEnabled = prevM3;
            image.recycle();
        }
    }

    @Test public void concaveCapsuleAndOrbFollowTheSameMaskAtMultipleDensities() {
        org.telegram.ui.Components.blur3.drawable.LagramReferenceGlass glass =
                new org.telegram.ui.Components.blur3.drawable.LagramReferenceGlass();
        for (int size : new int[]{36, 40, 38, 86, 108, 115, 120}) {
            for (int width : new int[]{size, size == 115 ? 853 : size * 6}) {
                Bitmap image = Bitmap.createBitmap(width, size, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(image);
                for (boolean dark : new boolean[]{true, false}) {
                    image.eraseColor(Color.TRANSPARENT);
                    glass.drawMatte(canvas, new android.graphics.Rect(0, 0, width, size), size / 38f, dark, 255);
                    int cx = width / 2, cy = size / 2;
                    int center = image.getPixel(cx, cy);
                    assertEquals(0, image.getPixel(0, 0));
                    assertTrue(Color.alpha(image.getPixel(1, cy)) > 120);
                    assertEquals(image.getPixel(cx, 0), image.getPixel(cx, size - 1));
                    assertNotEquals(center, image.getPixel(1, cy));
                    assertEquals(255, Color.alpha(center));
                    assertEquals(dark ? 50 : 247, Color.red(center), 2);
                    if (width != size && size == 108) {
                        // Concave brightens the middle of a rim and fades before the shoulders.
                        assertTrue(Color.red(image.getPixel(cx, 0)) > Color.red(image.getPixel(size, 0)));
                        if (dark) {
                            assertTrue(Color.red(image.getPixel(cx, 0)) > Color.red(image.getPixel(cx, 4)));
                            assertTrue(Color.red(image.getPixel(cx, size-1)) > Color.red(image.getPixel(cx, size-5)));
                        }
                    }
                    int[] pixels = new int[width * size];
                    image.getPixels(pixels, 0, width, 0, 0, width, size);
                    for (int y = 0; y < size; y++) {
                        for (int x = 0; x < width; x++) {
                            assertEquals(pixels[y*width + x], pixels[(size-1-y)*width + x]);
                        }
                        int first = 0;
                        // The geometric edge is at 50% coverage, independent of density.
                        while (first < cx && Color.alpha(pixels[y * width + first]) < 128) first++;
                        double normal = (y + .5 - size * .5) / (size * .5);
                        double radius = size * .5;
                        double expected = radius * (1 - Math.sqrt(1 - normal * normal));
                        if (width != size) expected *= 1.10;
                        assertEquals("Anterior contour at row " + y, expected, first, .51);
                        for (int x = 0; x < cx; x++) {
                            assertEquals(Color.alpha(pixels[y * width + x]),
                                    Color.alpha(pixels[y * width + width - 1 - x]));
                        }
                    }
                }
                image.recycle();
            }
        }
    }

    @Test public void pinAndPlayerKeepMatteAcrossBothThemes() {
        org.telegram.ui.Components.blur3.drawable.LagramReferenceGlass material =
                new org.telegram.ui.Components.blur3.drawable.LagramReferenceGlass();
        Bitmap image = Bitmap.createBitmap(440, 140, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        try {
            for (boolean dark : new boolean[]{true, false}) {
                for (int width : new int[]{400, 74}) {
                    image.eraseColor(Color.TRANSPARENT);
                    android.graphics.Rect box = new android.graphics.Rect(10, 10, 10 + width, width == 400 ? 110 : 84);
                    material.drawMatte(canvas, box, 1f, dark, 255);
                    assertEquals(0, image.getPixel(10, 10));
                    assertEquals(0, image.getPixel(10, box.bottom));
                    int center = image.getPixel(box.centerX(), box.centerY());
                    assertTrue(Color.alpha(center) > 130);
                    assertEquals(dark, Color.red(center) < 128);
                    if (width == 400) assertTrue(Color.alpha(image.getPixel(12, 38)) > 130);
                    // Individual rows can coincide after rounding to 8-bit color.
                    int x = box.centerX();
                    int top = Color.red(image.getPixel(x, box.top));
                    int bottom = Color.red(image.getPixel(x, box.bottom - 1));
                    if (width == 74) {
                        assertEquals(top, bottom);
                        continue;
                    }
                    assertTrue(top > Color.red(image.getPixel(x, box.top + 1)));
                    assertTrue(dark ? bottom > Color.red(center) : bottom < Color.red(center));
                    int difference = 0;
                    for (int row = 0; row < 9; row++) {
                        difference += Math.abs(Color.red(image.getPixel(x, box.top + row))
                                - Color.red(image.getPixel(x, box.bottom - 1 - row)));
                    }
                    assertTrue("Distinct upper and lower profiles", difference > 10);
                }
            }
        } finally {
            image.recycle();
        }
    }

    @Test public void connectedFoldersRoundOnlyOutsideEdgesUntilSelected() {
        float[] radii = new float[8];
        LagramMaterial3Expressive.fillConnectedGroupRadii(radii, 32, true, false, 0f, 8f);
        assertArrayEquals(new float[]{16,16,8,8,8,8,16,16}, radii, 0f);
        LagramMaterial3Expressive.fillConnectedGroupRadii(radii, 32, false, true, 0f, 8f);
        assertArrayEquals(new float[]{8,8,16,16,16,16,8,8}, radii, 0f);
        LagramMaterial3Expressive.fillConnectedGroupRadii(radii, 32, false, false, 1f, 8f);
        assertArrayEquals(new float[]{16,16,16,16,16,16,16,16}, radii, 0f);
    }

    @Test public void draggedNavigationPillHasOneTonalFillWithoutGlassOrOutline() {
        Bitmap image = Bitmap.createBitmap(240, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        boolean original = LagramConfig.isMaterialExpressiveEnabled();
        try {
            LagramConfig.setMaterialExpressiveStyleEnabled(true);
            assertFalse(LagramConfig.isMaterialExpressiveEnabled());
            for (boolean dark : new boolean[]{false, true}) {
                image.eraseColor(Color.TRANSPARENT);
                org.telegram.ui.Components.glass.GlassTabView.drawLagramSelectionPill(
                        canvas, new RectF(0, 0, 240, 96), 48, 1f,
                        LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE, true, true, Color.RED, Color.BLACK,
                        dark, new android.graphics.Paint(), new android.graphics.Paint(), null);
                assertTrue(Color.alpha(image.getPixel(120, 48)) > 140);
                assertEquals(0, Color.alpha(image.getPixel(0, 0)));
            }
        } finally {
            LagramConfig.setMaterialExpressiveStyleEnabled(original);
            image.recycle();
        }
    }

    @Test public void graphiteIsFlatAndRestoresAfterBothAlternateStyles() {
        boolean pearl = LagramConfig.pearlV4StyleEnabled;
        boolean material = LagramConfig.materialExpressiveStyleEnabled;
        Bitmap image = Bitmap.createBitmap(180, 60, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        LagramMusicSurface pill = new LagramMusicSurface(LagramMusicSurface.MODE_FLOATING_PILL);
        pill.setBounds(0, 0, 180, 60);
        try {
            for (boolean dark : new boolean[]{true, false, true}) {
                int surface = dark ? 0xFF37383A : 0xFFE6E7E9;
                int ink = dark ? 0xFFE6E7E9 : 0xFF37383A;
                assertEquals(ink, LagramGraphite.ink(dark));
                assertTrue(ColorUtils.calculateContrast(ink, surface) >= 4.5);
                assertTrue(ColorUtils.calculateContrast(ink, LagramGraphite.selected(dark)) >= 4.5);
                assertTrue(ColorUtils.calculateContrast(LagramGraphite.secondary(dark), surface) >= 4.5);
                for (int style : new int[]{0, 1, 0, 2, 0}) {
                    LagramConfig.pearlV4StyleEnabled = style == 1;
                    LagramConfig.materialExpressiveStyleEnabled = style == 2;
                    // Cóncavo is the native default; Graphite/M3E never activate.
                    assertFalse(LagramGraphite.enabled());
                    pill.setStyle(dark, true, Color.RED);
                    image.eraseColor(Color.TRANSPARENT);
                    pill.draw(canvas);
                    assertEquals(0, image.getPixel(0, 0));
                    assertTrue(Color.alpha(image.getPixel(90, 30)) > 140);
                }
            }
        } finally {
            image.recycle();
            LagramConfig.pearlV4StyleEnabled = pearl;
            LagramConfig.materialExpressiveStyleEnabled = material;
        }
    }

    @Test public void playerHidesPressedOverlayAndRestoresMaterialOrbAcrossModes() {
        LagramMusicSurface orb = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);
        Bitmap image = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        orb.setBounds(0, 0, 96, 96);
        boolean original = LagramConfig.isMaterialExpressiveEnabled();
        try {
            for (boolean dark : new boolean[]{false, true}) {
                for (boolean material : new boolean[]{true, false, true}) {
                    LagramConfig.setMaterialExpressiveStyleEnabled(material);
                    orb.setStyle(dark, !material, Color.BLUE);
                    orb.setActive(true);
                    orb.setState(new int[]{android.R.attr.state_pressed});
                    image.eraseColor(Color.TRANSPARENT);
                    orb.setAlpha(0);
                    orb.draw(canvas);
                    assertEquals(Color.TRANSPARENT, image.getPixel(48, 48));
                    orb.setAlpha(255);
                    orb.setOpacity(0f);
                    orb.draw(canvas);
                    assertEquals(Color.TRANSPARENT, image.getPixel(48, 48));
                    orb.setOpacity(1f);
                    orb.setState(new int[0]);
                    if (material) {
                        orb.draw(canvas);
                        assertEquals(LagramMaterial3Expressive.SHARED.primaryContainer(dark), image.getPixel(48, 48));
                        orb.setActive(false);
                        orb.draw(canvas);
                        assertEquals(LagramMaterial3Expressive.SHARED.secondaryContainer(dark), image.getPixel(48, 48));
                    }
                }
            }
        } finally {
            LagramConfig.setMaterialExpressiveStyleEnabled(original);
            image.recycle();
        }
    }

    @Test public void concavePillRequestsSharedCaptureAtFixedSigma() {
        GlassSourceColor flat = new GlassSourceColor();
        org.telegram.utils.glass.source.GlassSourceRenderNode frost =
                new org.telegram.utils.glass.source.GlassSourceRenderNode(flat);
        frost.setScrollableNoiseSuppressor(new DownscaleScrollableNoiseSuppressor(),
                DownscaleScrollableNoiseSuppressor.DRAW_FROSTED_GLASS);
        BlurredBackgroundDrawable pill = drawable(flat, frost, flat);
        pill.setGlassSettings(new GlassSettings(true, false));
        assertTrue(pill.shouldHaveDisplayList());
        assertEquals(15.9f, DownscaleScrollableNoiseSuppressor.convertRadiusToSigma(
                DownscaleScrollableNoiseSuppressor.concaveRadiusPx()), .001f);
        pill.setGlassSettings(new GlassSettings(false, false));
        assertFalse(pill.shouldHaveDisplayList());
    }

    @Test public void concaveSearchPillWithFlatSourceStaysOpaque() {
        GlassSourceColor frost = new GlassSourceColor();
        frost.setColor(Color.GREEN);
        boolean original = org.telegram.messenger.LagramConfig.materialExpressiveStyleEnabled;
        boolean originalPearl = org.telegram.messenger.LagramConfig.pearlV4StyleEnabled;
        Bitmap image = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
        try {
            org.telegram.messenger.LagramConfig.materialExpressiveStyleEnabled = false;
            org.telegram.messenger.LagramConfig.pearlV4StyleEnabled = true;
            BlurredBackgroundDrawable field = drawable(frost, frost, frost);
            field.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.FIELD, null);
            Canvas canvas = new Canvas(image);
            field.draw(canvas);
            int reference = image.getPixel(350, 108);
            assertNotEquals(Color.GREEN, reference);
            assertEquals(255, Color.alpha(reference));
            assertEquals(0, Color.alpha(image.getPixel(350, 170)));
            frost.setColor(Color.MAGENTA);
            image.eraseColor(Color.YELLOW);
            field.draw(canvas);
            assertEquals(reference, image.getPixel(350, 108));
        } finally {
            org.telegram.messenger.LagramConfig.materialExpressiveStyleEnabled = original;
            org.telegram.messenger.LagramConfig.pearlV4StyleEnabled = originalPearl;
            image.recycle();
        }
    }

    @Test public void nativeDrawableSelectsStaticFrostedAndLiquidSourcesWithCleanNonGlassStates() {
        AndroidUtilities.density = 3;
        GlassSourceColor glass = new GlassSourceColor(), frost = new GlassSourceColor(), plain = new GlassSourceColor();
        glass.setColor(Color.RED); frost.setColor(Color.GREEN); plain.setColor(Color.BLUE);
        BlurredBackgroundDrawable drawable = drawable(glass, frost, plain);
        drawable.setColorProvider(new BlurredBackgroundColorProvider() {
            public int getBackgroundColor() { return 0xFF1C1C1C; }
            public int getShadowColor() { return 0; }
            public int getStrokeColorTop() { return Color.WHITE; }
            public int getStrokeColorBottom() { return Color.WHITE; }
        });
        boolean prevM3e = org.telegram.messenger.LagramConfig.materialExpressiveStyleEnabled;
        boolean prevPearl = org.telegram.messenger.LagramConfig.pearlV4StyleEnabled;
        try {
            org.telegram.messenger.LagramConfig.materialExpressiveStyleEnabled = false;
            org.telegram.messenger.LagramConfig.pearlV4StyleEnabled = false;
            for (boolean blur : new boolean[]{false, true, false}) {
                for (boolean liquid : new boolean[]{false, true, false}) {
                    Preferences.blur = blur; Preferences.liquid = liquid;
                    Bitmap image = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
                    drawable.draw(new Canvas(image));
                    assertSame(frost, ReflectionHelpers.callInstanceMethod(drawable, "pickSource"));
                    assertEquals(Boolean.FALSE, ReflectionHelpers.callInstanceMethod(drawable, "isLiquidGlassEffectEnabled"));
                    // Cóncavo native mode renders cleanly inside bounds with zero outside shadow bleed.
                    int centerPixel = image.getPixel(350, 110);
                    assertEquals(255, Color.alpha(centerPixel));
                    assertEquals(0, Color.alpha(image.getPixel(47, 108)));
                    image.recycle();
                }
            }
        } finally {
            org.telegram.messenger.LagramConfig.materialExpressiveStyleEnabled = prevM3e;
            org.telegram.messenger.LagramConfig.pearlV4StyleEnabled = prevPearl;
        }
    }

    @Test public void capturePipelineRebuildsOnlyOnModeChangesAndSupportsTurningLiquidBackOff() {
        AndroidUtilities.density = 3;
        Preferences.blur = true; Preferences.liquid = false;
        DownscaleScrollableNoiseSuppressor capture = new DownscaleScrollableNoiseSuppressor();
        Object first = ReflectionHelpers.getField(capture, "resultRenderNodes");
        capture.updateGlassSettings(false);
        assertSame(first, ReflectionHelpers.getField(capture, "resultRenderNodes"));
        ArrayList<RectF> positions = new ArrayList<>(); positions.add(new RectF(0, 0, 120, 80));
        capture.setupRenderNodes(positions, 1);
        assertEquals(1, capture.getRenderNodesCount());
        capture.updateGlassSettings(true);
        assertTrue(capture.isLiquidGlassEnabled);
        assertEquals(0, capture.getRenderNodesCount());
        Object second = ReflectionHelpers.getField(capture, "resultRenderNodes");
        assertNotSame(first, second);
        capture.updateGlassSettings(true);
        assertSame(second, ReflectionHelpers.getField(capture, "resultRenderNodes"));
        capture.setupRenderNodes(positions, 1);
        capture.updateGlassSettings(false);
        assertFalse(capture.isLiquidGlassEnabled);
        assertEquals(0, capture.getRenderNodesCount());
    }

    @Test public void expressiveMotionRestoresPearlAndKeepsEffectsBounded() {
        boolean saved = LagramConfig.materialExpressiveStyleEnabled;
        try {
            for (boolean material : new boolean[]{false, true, false, true}) {
                LagramConfig.materialExpressiveStyleEnabled = material;
                assertSame(LagramMotion.MICRO, LagramMotion.controlSpring());
                assertSame(LagramMotion.ALPHA, LagramMotion.surfaceEffects());
            }
            for (android.view.animation.Interpolator curve : new android.view.animation.Interpolator[]{
                    LagramMotion.EXPRESSIVE_FAST_EFFECTS, LagramMotion.EXPRESSIVE_DEFAULT_EFFECTS,
                    LagramMotion.EXPRESSIVE_SLOW_EFFECTS, LagramMotion.SHEET_ENTER}) {
                float previous = 0f;
                for (int i = 0; i <= 100; i++) {
                    float next = curve.getInterpolation(i / 100f);
                    assertTrue(next >= previous && next <= 1f);
                    previous = next;
                }
                assertEquals(1f, previous, 0f);
            }
        } finally {
            LagramConfig.materialExpressiveStyleEnabled = saved;
        }
    }

    @Test public void bubbleLinksRespectBothBackgroundsAndSelection() {
        LagramMaterial3Expressive palette = LagramMaterial3Expressive.SHARED;
        for (boolean dark : new boolean[]{true, false}) {
            for (boolean outgoing : new boolean[]{true, false}) {
                int surface = outgoing ? palette.m3OutBubble(dark) : palette.m3InBubble(dark);
                for (boolean selected : new boolean[]{true, false}) {
                    int bg = selected ? ColorUtils.compositeColors(palette.m3BubbleSelected(dark), surface) : surface;
                    assertTrue(ColorUtils.calculateContrast(palette.bubbleLink(dark, outgoing, selected), bg) >= 4.5);
                }
            }
        }
    }
}
