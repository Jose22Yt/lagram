package org.telegram.ui.lagram;

import android.graphics.Bitmap;
import org.telegram.ui.Components.blur3.drawable.Studio06;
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

    private BlurredBackgroundDrawable drawable(GlassSourceColor glass, GlassSourceColor frost, GlassSourceColor plain) {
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
        try {
            for (boolean dark : new boolean[]{true, false}) {
                image.eraseColor(Color.TRANSPARENT);
                assertTrue(org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawPopupBackground(
                        canvas, bounds, padding, 0, dark, 255));
                assertEquals(0, image.getPixel(12, 12));
                assertEquals(0, image.getPixel(140, 570));
                assertEquals(255, Color.alpha(image.getPixel(16, 90)));
                assertEquals(dark, Color.red(image.getPixel(140, 290)) < 128);
            }
        } finally {
            image.recycle();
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
                    // Studio 06 has matching upper/lower highlights at the default settings.
                    int top = image.getPixel(box.centerX(), 11);
                    assertEquals(top, image.getPixel(box.centerX(), box.bottom - 2));
                    assertTrue(Color.red(top) > Color.red(center));
                }
            }
        } finally {
            image.recycle();
        }
    }

    @Test public void studioProfilesKeepThemesAndShapesIndependent() throws Exception {
        String original=Studio06.exportJson();
        try {
            Studio06.set(true,true,Studio06.BLUR,81);
            Studio06.set(false,false,Studio06.BLUR,24);
            Studio06.set(false,true,Studio06.BLUR,6);
            Studio06.set(true,false,Studio06.BLUR,15);
            String saved=Studio06.exportJson();
            Studio06.restore(original);
            Studio06.restore(saved);
            assertEquals(81,Studio06.get(true,true,Studio06.BLUR));
            assertEquals(24,Studio06.get(false,false,Studio06.BLUR));
            assertEquals(6,Studio06.get(false,true,Studio06.BLUR));
            assertEquals(15,Studio06.get(true,false,Studio06.BLUR));
            org.json.JSONObject corrupt=new org.json.JSONObject(saved);
            corrupt.getJSONArray("data").getJSONObject(3).put("size",999);
            try {
                Studio06.restore(corrupt.toString());
                fail("Invalid diameter accepted");
            } catch(org.json.JSONException expected) {
                assertEquals(saved,Studio06.exportJson());
            }
        } finally { Studio06.restore(original); }
    }

    @Test public void studioCachedPillFollowsIndependentBevelChanges() throws Exception {
        String original=Studio06.exportJson();
        org.telegram.ui.Components.blur3.drawable.LagramReferenceGlass g=
                new org.telegram.ui.Components.blur3.drawable.LagramReferenceGlass();
        Bitmap b=Bitmap.createBitmap(380,64,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);
        android.graphics.Rect box=new android.graphics.Rect(1,1,379,63);
        try {
            g.drawMatte(canvas,box,1.5f,true,255);
            int top=b.getPixel(190,1),bottom=b.getPixel(190,62);
            assertEquals(top,bottom);
            Studio06.set(true,false,Studio06.LENGTH,0);
            b.eraseColor(Color.TRANSPARENT);
            g.drawMatte(canvas,box,1.5f,true,255);
            assertTrue(Color.red(b.getPixel(190,1))<Color.red(top));
            assertEquals(bottom,b.getPixel(190,62));
            g.setOriginal(true);
            b.eraseColor(Color.TRANSPARENT);
            g.drawMatte(canvas,box,1.5f,true,255);
            assertEquals(top,b.getPixel(190,1));
        } finally { Studio06.restore(original);b.recycle(); }
    }

    @Test public void searchPillRestoresFrostedFinishAfterMaterialToggle() {
        GlassSourceColor frost = new GlassSourceColor();
        frost.setColor(Color.GREEN);
        boolean original = org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled();
        Bitmap image = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
        try {
            org.telegram.messenger.LagramConfig.setMaterialExpressiveStyleEnabled(false);
            BlurredBackgroundDrawable field = drawable(frost, frost, frost);
            field.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.FIELD, null);
            Canvas canvas = new Canvas(image);
            field.draw(canvas);
            int studio06Default = image.getPixel(350, 108);
            assertNotEquals(Color.GREEN, studio06Default);
            assertNotEquals(Color.GREEN, image.getPixel(350, 49));
            assertEquals(0, Color.alpha(image.getPixel(350, 170)));

            image.eraseColor(Color.TRANSPARENT);
            org.telegram.messenger.LagramConfig.setMaterialExpressiveStyleEnabled(true);
            field.draw(canvas);
            int m3Surface = image.getPixel(350, 108);
            assertNotEquals(Color.GREEN, m3Surface);
            assertEquals(255, Color.alpha(m3Surface));
            assertEquals(0, Color.alpha(image.getPixel(350, 170)));

            image.eraseColor(Color.TRANSPARENT);
            org.telegram.messenger.LagramConfig.setMaterialExpressiveStyleEnabled(false);
            field.draw(canvas);
            assertEquals(studio06Default, image.getPixel(350, 108));
            assertNotEquals(Color.GREEN, image.getPixel(350, 49));
            assertEquals(0, Color.alpha(image.getPixel(350, 170)));
        } finally {
            org.telegram.messenger.LagramConfig.setMaterialExpressiveStyleEnabled(original);
            image.recycle();
        }
    }

    @Test public void nativeDrawableSelectsStaticFrostedAndLiquidSourcesWithCleanNonGlassStates() {
        AndroidUtilities.density = 3;
        GlassSourceColor glass = new GlassSourceColor(), frost = new GlassSourceColor(), plain = new GlassSourceColor();
        glass.setColor(Color.RED); frost.setColor(Color.GREEN); plain.setColor(Color.BLUE);
        BlurredBackgroundDrawable drawable = drawable(glass, frost, plain);
        boolean prevM3e = org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled();
        try {
            org.telegram.messenger.LagramConfig.setMaterialExpressiveStyleEnabled(true);
            for (boolean blur : new boolean[]{false, true, false}) {
                for (boolean liquid : new boolean[]{false, true, false}) {
                    Preferences.blur = blur; Preferences.liquid = liquid;
                    Bitmap image = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
                    drawable.draw(new Canvas(image));
                    assertSame(frost, ReflectionHelpers.callInstanceMethod(drawable, "pickSource"));
                    assertEquals(Boolean.FALSE, ReflectionHelpers.callInstanceMethod(drawable, "isLiquidGlassEffectEnabled"));
                    // Native Material 3 Expressive renders an opaque tonal surface inside bounds with zero outside leak.
                    int centerPixel = image.getPixel(350, 110);
                    assertEquals(255, Color.alpha(centerPixel));
                    assertNotEquals(Color.GREEN, centerPixel);
                    assertEquals(0, Color.alpha(image.getPixel(47, 108)));
                    image.recycle();
                }
            }
            // Disabling Material 3 Expressive activates Studio 06 V3 on pills with zero outside leak.
            org.telegram.messenger.LagramConfig.setMaterialExpressiveStyleEnabled(false);
            drawable.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, null);
            Bitmap studio06Image = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
            drawable.draw(new Canvas(studio06Image));
            assertNotEquals(Color.GREEN, studio06Image.getPixel(350, 110));
            assertNotEquals(Color.GREEN, studio06Image.getPixel(350, 49));
            assertEquals(0, Color.alpha(studio06Image.getPixel(47, 108)));
            studio06Image.recycle();
        } finally {
            org.telegram.messenger.LagramConfig.setMaterialExpressiveStyleEnabled(prevM3e);
        }
    }

    @Test public void pearlV4GrafitoPerlaAndM3ERoundTripHaveZeroStaleState() {
        AndroidUtilities.density = 3;
        GlassSourceColor glass = new GlassSourceColor(), frost = new GlassSourceColor(), plain = new GlassSourceColor();
        glass.setColor(Color.RED); frost.setColor(Color.GREEN); plain.setColor(Color.BLUE);
        BlurredBackgroundDrawable darkDrawable = drawable(glass, frost, plain);
        darkDrawable.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, new Theme.ResourcesProvider() {
            @Override public int getColor(int key) { return Color.BLACK; }
            @Override public boolean isDark() { return true; }
        });
        BlurredBackgroundDrawable lightDrawable = drawable(glass, frost, plain);
        lightDrawable.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, new Theme.ResourcesProvider() {
            @Override public int getColor(int key) { return Color.WHITE; }
            @Override public boolean isDark() { return false; }
        });

        boolean prevM3e = org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled();
        try {
            // M3E disabled -> Studio 06 V3 matte (dark/light) on pills, while option/menu cards (setReferenceCard) stay native Telegram.
            org.telegram.messenger.LagramConfig.setMaterialExpressiveStyleEnabled(false);
            org.telegram.ui.Components.blur3.drawable.PearlV4.clearCache();

            Bitmap officialDarkBmp = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
            darkDrawable.draw(new Canvas(officialDarkBmp));
            int darkCenter06 = officialDarkBmp.getPixel(350, 110);
            int darkEdge = officialDarkBmp.getPixel(350, 49);
            assertNotEquals(Color.GREEN, darkCenter06);
            assertNotEquals(Color.GREEN, darkEdge);
            assertEquals(0, Color.alpha(officialDarkBmp.getPixel(47, 108)));
            officialDarkBmp.recycle();

            Bitmap officialLightBmp = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
            lightDrawable.draw(new Canvas(officialLightBmp));
            int lightCenter06 = officialLightBmp.getPixel(350, 110);
            int lightEdge = officialLightBmp.getPixel(350, 49);
            assertNotEquals(Color.GREEN, lightCenter06);
            assertTrue(Color.red(lightCenter06) > Color.red(darkCenter06));
            assertNotEquals(Color.GREEN, lightEdge);
            assertEquals(0, Color.alpha(officialLightBmp.getPixel(47, 108)));
            officialLightBmp.recycle();

            // Option/menu card (referenceCard) must remain EXCLUDED from Studio 06 V3
            BlurredBackgroundDrawable optionCard = drawable(glass, frost, plain);
            optionCard.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, new Theme.ResourcesProvider() {
                @Override public int getColor(int key) { return Color.BLACK; }
                @Override public boolean isDark() { return true; }
            });
            optionCard.setReferenceCard();
            Bitmap cardBmp = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
            optionCard.draw(new Canvas(cardBmp));
            assertEquals(Color.GREEN, cardBmp.getPixel(350, 110));
            cardBmp.recycle();

            // M3E enabled -> deterministic dark/light tonal surfaces with zero outside leak.
            org.telegram.messenger.LagramConfig.setMaterialExpressiveStyleEnabled(true);
            org.telegram.ui.Components.blur3.drawable.PearlV4.clearCache();

            Bitmap darkBmp = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
            darkDrawable.draw(new Canvas(darkBmp));
            int darkCenter = darkBmp.getPixel(350, 110);
            assertEquals(255, Color.alpha(darkCenter));
            assertNotEquals(Color.GREEN, darkCenter);
            assertEquals(0, Color.alpha(darkBmp.getPixel(47, 108)));
            darkBmp.recycle();

            Bitmap lightBmp = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
            lightDrawable.draw(new Canvas(lightBmp));
            int lightCenter = lightBmp.getPixel(350, 110);
            assertEquals(255, Color.alpha(lightCenter));
            assertNotEquals(Color.GREEN, lightCenter);
            assertTrue(Color.red(lightCenter) > Color.red(darkCenter));
            assertEquals(0, Color.alpha(lightBmp.getPixel(47, 108)));
            lightBmp.recycle();

            // Round-trip back to M3E disabled -> restores exact Studio 06 V3 matte with zero stale state.
            org.telegram.messenger.LagramConfig.setMaterialExpressiveStyleEnabled(false);
            org.telegram.ui.Components.blur3.drawable.PearlV4.clearCache();
            Bitmap roundTripBmp = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
            darkDrawable.draw(new Canvas(roundTripBmp));
            assertEquals(darkCenter06, roundTripBmp.getPixel(350, 110));
            assertEquals(darkEdge, roundTripBmp.getPixel(350, 49));
            assertEquals(0, Color.alpha(roundTripBmp.getPixel(47, 108)));
            roundTripBmp.recycle();
        } finally {
            org.telegram.messenger.LagramConfig.setMaterialExpressiveStyleEnabled(prevM3e);
            org.telegram.ui.Components.blur3.drawable.PearlV4.clearCache();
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
}
