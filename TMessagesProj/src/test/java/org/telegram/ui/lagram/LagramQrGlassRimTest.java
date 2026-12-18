package org.telegram.ui.lagram;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.util.LruCache;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.ui.QrShare.QrGlass;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LagramMusicPlusHelper;
import org.telegram.ui.Components.blur3.drawable.GlassRim;
import org.telegram.ui.Components.blur3.drawable.GlassRimRenderer;
import java.util.Arrays;
import java.lang.reflect.Field;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35, shadows = {LagramQrGlassRimTest.DisplayBootstrap.class, LagramQrGlassRimTest.ThemeBootstrap.class, LagramQrGlassRimTest.PreferencesBootstrap.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LagramQrGlassRimTest {
    @Implements(value = AndroidUtilities.class, isInAndroidSdk = false)
    public static class DisplayBootstrap {
        @Implementation protected static void __staticInitializer__() {}
    }

    @Implements(value = Theme.class, isInAndroidSdk = false)
    public static class ThemeBootstrap {
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected static boolean isCurrentThemeDark() { return false; }
        @Implementation protected static int getColor(int key) { return 0xffececec; }
    }

    @Implements(value = LiteMode.class, isInAndroidSdk = false)
    public static class PreferencesBootstrap {
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected static boolean isEnabled(int flag) { return false; }
        @Implementation protected static boolean isPowerSaverApplied() { return false; }
    }

    @Test public void realPlayerCirclesAndQueueSearchUseTheAttachedRimAndHonorAlpha() {
        AndroidUtilities.density = 3;
        for (boolean circle : new boolean[]{true, false}) {
            LagramMusicPlusHelper.LagramGlassDrawable drawable = new LagramMusicPlusHelper.LagramGlassDrawable(
                    0, 14, circle, false, false);
            drawable.setBounds(24, 24, circle ? 144 : 624, 144);
            Bitmap image = Bitmap.createBitmap(648, 168, Bitmap.Config.ARGB_8888);
            drawable.draw(new Canvas(image));
            assertTrue(Color.alpha(image.getPixel(24, 84)) > 4);
            assertTrue(Color.alpha(image.getPixel(60, 84)) > 0);
            image.eraseColor(Color.TRANSPARENT);
            drawable.setAlpha(0);
            drawable.draw(new Canvas(image));
            assertEquals(0, Color.alpha(image.getPixel(24, 84)));
            assertEquals(0, Color.alpha(image.getPixel(60, 84)));
            image.recycle();
        }
    }

    @Test public void darkSidesTouchTheBodyWithoutAnEmptyGutterAtEveryDensity() {
        for (float density : new float[]{1, 1.5f, 2.625f, 3, 4}) {
            AndroidUtilities.density = density;
            for (float width : new float[]{40, 144, 280}) {
                for (int group : new int[]{QrGlass.RIM_BIG, QrGlass.RIM_SMALL, QrGlass.RIM_SHEET, QrGlass.RIM_SWATCH}) {
                    RectF body = new RectF(16 * density, 16 * density,
                            (16 + width) * density, 56 * density);
                    Bitmap bitmap = Bitmap.createBitmap((int) Math.ceil(body.right + 16 * density),
                            (int) Math.ceil(body.bottom + 16 * density), Bitmap.Config.ARGB_8888);
                    assertTrue(QrGlass.drawRim(new Canvas(bitmap), body, 20 * density, group, 1));
                    int y = Math.round(body.centerY());
                    int adjacentLeft = (int) Math.ceil(body.left) - 1;
                    int adjacentRight = (int) Math.floor(body.right);
                    assertTrue("left gutter at density=" + density + " width=" + width,
                            Color.alpha(bitmap.getPixel(adjacentLeft, y)) > (group == QrGlass.RIM_SWATCH ? 0 : 4));
                    assertTrue("right gutter at density=" + density + " width=" + width,
                            Color.alpha(bitmap.getPixel(adjacentRight, y)) > (group == QrGlass.RIM_SWATCH ? 0 : 4));
                    int beyondRim = (int) Math.floor(body.left - 2.5f * density);
                    assertEquals("detached outer ring", 0, Color.alpha(bitmap.getPixel(beyondRim, y)));
                    bitmap.recycle();
                }
            }
        }
    }

    @Test public void cardsAndSmallControlsKeepTheSameAttachedEdgeAndFadeWithTheSurface() {
        AndroidUtilities.density = 3;
        for (int height : new int[]{40, 180}) {
            RectF body = new RectF(24, 24, 624, 24 + height * 3);
            Bitmap full = Bitmap.createBitmap(648, (int) body.bottom + 24, Bitmap.Config.ARGB_8888);
            Bitmap faded = Bitmap.createBitmap(full.getWidth(), full.getHeight(), Bitmap.Config.ARGB_8888);
            int group = height > 68 ? QrGlass.RIM_SHEET : QrGlass.RIM_BIG;
            assertTrue(QrGlass.drawRim(new Canvas(full), body, 48, group, 1));
            assertTrue(QrGlass.drawRim(new Canvas(faded), body, 48, group, .5f));
            int a = Color.alpha(full.getPixel(23, (int) body.centerY()));
            int b = Color.alpha(faded.getPixel(23, (int) body.centerY()));
            assertTrue(a > 0);
            assertEquals(a * .5f, b, 1);
            full.recycle(); faded.recycle();
        }
    }

    @SuppressWarnings("unchecked")
    @Test public void rimCacheReusesFramesIncludesStrokeDensityAndStaysBounded() throws Exception {
        Field field = QrGlass.class.getDeclaredField("rimBakes"); field.setAccessible(true);
        LruCache<Long, Bitmap> cache = (LruCache<Long, Bitmap>) field.get(null);
        cache.evictAll();
        Bitmap image = Bitmap.createBitmap(280, 280, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        RectF body = new RectF(16, 16, 216, 56);
        AndroidUtilities.density = 1;
        QrGlass.drawRim(canvas, body, 20, QrGlass.RIM_BIG, 1);
        int misses = cache.missCount();
        for (int i = 0; i < 30; i++) QrGlass.drawRim(canvas, body, 20, QrGlass.RIM_BIG, 1);
        assertEquals(misses, cache.missCount());
        AndroidUtilities.density = 2;
        QrGlass.drawRim(canvas, body, 20, QrGlass.RIM_BIG, 1);
        assertEquals(misses + 1, cache.missCount());
        for (int i = 40; i <= 230; i += 2) {
            body.set(16, 16, i, i);
            QrGlass.drawRim(canvas, body, i / 2f, QrGlass.RIM_BIG, 1);
        }
        assertTrue(cache.size() <= 2 * 1024 * 1024);
        assertTrue(cache.evictionCount() > 0);
        image.recycle();
    }

    @Test public void attachedEdgeRemainsVisibleWithoutAHeavyFrameInBothPainters() {
        for (float density : new float[]{1, 1.5f, 2.625f, 3, 4}) {
            AndroidUtilities.density = density;
            RectF body = new RectF(16 * density, 16 * density, 216 * density, 56 * density);
            for (boolean pathPainter : new boolean[]{false, true}) {
                Bitmap image = Bitmap.createBitmap((int) Math.ceil(232 * density),
                        (int) Math.ceil(72 * density), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(image);
                if (pathPainter) {
                    float[] radii = new float[8]; Arrays.fill(radii, 20 * density);
                    new GlassRimRenderer().draw(canvas, body.left, body.top, body.right, body.bottom,
                            radii, GlassRim.qrBig(), 1);
                } else {
                    assertTrue(QrGlass.drawRim(canvas, body, 20 * density, QrGlass.RIM_BIG, 1));
                }
                float sideInk = 0;
                int peakSide = 0;
                for (int x = (int) Math.floor(body.left - 4 * density); x < body.left; x++) {
                    int alpha = Color.alpha(image.getPixel(x, (int) body.centerY()));
                    sideInk += alpha / 255f;
                    peakSide = Math.max(peakSide, alpha);
                }
                // Raster coverage catches the washed-out half-dp edge while bounding the strengthened contour.
                assertTrue("side contour too heavy: " + sideInk / density + " path=" + pathPainter + " density=" + density, sideInk / density < .42f);
                assertTrue("side contour disappeared", sideInk / density > .22f);
                if (density >= 2.625f) {
                    int x = (int) body.centerX();
                    assertTrue("top crest lost its light", Color.alpha(image.getPixel(x, (int) body.top)) > peakSide);
                    assertTrue("bottom crest lost its light", Color.alpha(image.getPixel(x, (int) body.bottom - 1)) > peakSide);
                }
                image.recycle();
            }
        }
    }

    @Test public void whiteBackdropKeepsDarkAnchorsAndBrightInnerCrestsOnCirclesAndPills() {
        for (float density : new float[]{1, 1.5f, 2.625f, 3, 4}) {
            AndroidUtilities.density = density;
            for (float width : new float[]{40, 144, 280}) {
                for (boolean pathPainter : new boolean[]{false, true}) {
                    RectF body = new RectF(16 * density, 16 * density, (16 + width) * density, 56 * density);
                    Bitmap image = Bitmap.createBitmap((int) Math.ceil(body.right + 16 * density),
                            (int) Math.ceil(body.bottom + 16 * density), Bitmap.Config.ARGB_8888);
                    Canvas canvas = new Canvas(image);
                    canvas.drawColor(Color.WHITE);
                    android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                    fill.setColor(0xffececec);
                    canvas.drawRoundRect(body, 20 * density, 20 * density, fill);
                    if (pathPainter) {
                        float[] radii = new float[8]; Arrays.fill(radii, 20 * density);
                        new GlassRimRenderer().draw(canvas, body.left, body.top, body.right, body.bottom,
                                radii, GlassRim.qrBig(), 1);
                    } else {
                        assertTrue(QrGlass.drawRim(canvas, body, 20 * density, QrGlass.RIM_BIG, 1));
                    }
                    int x = (int) body.centerX(), y = (int) body.centerY();
                    assertTrue("left side washed out", 255 - Color.red(image.getPixel((int) body.left - 1, y)) >= 45);
                    assertTrue("right side washed out", 255 - Color.red(image.getPixel((int) body.right, y)) >= 45);
                    assertTrue("top outline invisible on white", 255 - Color.red(image.getPixel(x, (int) body.top - 1)) >= 9);
                    assertTrue("bottom outline invisible on white", 255 - Color.red(image.getPixel(x, (int) body.bottom)) >= 14);
                    assertTrue("top highlight merged into body", Color.red(image.getPixel(x, (int) body.top)) - 236 >= 6);
                    assertTrue("bottom highlight merged into body", Color.red(image.getPixel(x, (int) body.bottom - 1)) - 236 >= 4);
                    // Beyond the attached contour there must be no second, separated outline.
                    assertEquals(Color.WHITE, image.getPixel((int) Math.floor(body.left - 2.5f * density), y));
                    image.recycle();
                }
            }
        }
    }

    @Test public void backdropCapabilityRetainsSafePlatformFallback() {
        for (int sdk = 23; sdk <= 36; sdk++) {
            assertEquals(sdk >= 31, LagramGlassPolicy.supportsBackdropBlur(sdk));
        }
    }
}
