package org.telegram.ui.lagram;

import android.graphics.Bitmap;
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
    }

    @Implements(value=AndroidUtilities.class, isInAndroidSdk=false)
    public static class Display { @Implementation protected static void __staticInitializer__() {} }
    @Implements(value=Theme.class, isInAndroidSdk=false)
    public static class Palette { @Implementation protected static void __staticInitializer__() {} }
    @Implements(value=LiteMode.class, isInAndroidSdk=false)
    public static class Preferences {
        static boolean blur, liquid;
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected static boolean isEnabled(int flag) {
            return flag == LiteMode.FLAG_CHAT_BLUR ? blur : flag == LiteMode.FLAG_LIQUID_GLASS && liquid;
        }
    }

    @Test public void switchesUpdateEngineGenerationInBothDirectionsAndDoNotChurnOnOrdinaryReads() {
        for (boolean blur : new boolean[]{false, true, false, true}) {
            for (boolean liquid : new boolean[]{false, true, false}) {
                GlassSettings before = GlassEngine.getCurrentGlassSettings();
                int generation = GlassEngine.getGlassSettingsGenerationId();
                Preferences.blur = blur; Preferences.liquid = liquid;
                GlassSettings after = GlassEngine.getCurrentGlassSettings();
                assertEquals(blur, after.isBlurEnabled);
                assertEquals(blur && liquid, after.isLiquidGlassEnabled);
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

    @Test public void nativeDrawableSelectsStaticFrostedAndLiquidSourcesWithoutLosingItsBorder() {
        AndroidUtilities.density = 3;
        GlassSourceColor glass = new GlassSourceColor(), frost = new GlassSourceColor(), plain = new GlassSourceColor();
        glass.setColor(Color.RED); frost.setColor(Color.GREEN); plain.setColor(Color.BLUE);
        BlurredBackgroundDrawable drawable = drawable(glass, frost, plain);
        int[] rim = null;
        for (boolean blur : new boolean[]{false, true, false}) {
            for (boolean liquid : new boolean[]{false, true, false}) {
                Preferences.blur = blur; Preferences.liquid = liquid;
                Bitmap image = Bitmap.createBitmap(700, 210, Bitmap.Config.ARGB_8888);
                drawable.draw(new Canvas(image));
                assertSame(!blur ? plain : liquid ? glass : frost, ReflectionHelpers.callInstanceMethod(drawable, "pickSource"));
                assertEquals(blur && liquid, ReflectionHelpers.callInstanceMethod(drawable, "isLiquidGlassEffectEnabled"));
                assertEquals(!blur ? Color.BLUE : liquid ? Color.RED : Color.GREEN, image.getPixel(350, 110));
                // The attached side lies outside the fill, so its exact pixels must remain mode-independent.
                int[] side = new int[12];
                image.getPixels(side, 0, 12, 38, 108, 12, 1);
                if (rim == null) rim = side;
                else {
                    // Only compare the outside pixels; the last two are inside the differently colored source.
                    for (int i=0; i<10; i++) assertEquals(rim[i], side[i]);
                }
                assertTrue(Color.alpha(image.getPixel(47, 108)) > 30);
                image.recycle();
            }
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
