package org.telegram.ui.Components.blur3.drawable;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.telegram.ui.Components.blur3.DownscaleScrollableNoiseSuppressor;
import org.telegram.utils.glass.source.GlassSourceRenderNode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LagramFrostTest {
    @Test public void fixedSigmaSurvivesThermalDownsampling() {
        for (int density : new int[]{1, 2, 3, 4}) {
            float radius = DownscaleScrollableNoiseSuppressor.convertSigmaToRadius(5.3f * density);
            for (int scale : new int[]{4, 6, 8, 12, 16}) {
                float reduced = DownscaleScrollableNoiseSuppressor.pearlRadius(radius, scale);
                float minimum = DownscaleScrollableNoiseSuppressor.convertRadiusToSigma(.01f) * scale / density;
                assertEquals(Math.max(5.3f, minimum), DownscaleScrollableNoiseSuppressor.convertRadiusToSigma(reduced)
                        * scale / density, .001f);
            }
        }
    }

    @Test public void unfilteredNodesAreNotBackdrops() {
        GlassSourceRenderNode node = new GlassSourceRenderNode(null);
        assertFalse(node.hasFrostedBackdrop());
        node.setScrollableNoiseSuppressor(new DownscaleScrollableNoiseSuppressor(),
                DownscaleScrollableNoiseSuppressor.DRAW_FROSTED_GLASS);
        assertTrue(node.hasFrostedBackdrop());
    }

    @Test public void mirroredPearlMatchesApprovedSiteAfterThemeChanges() {
        // ARGB samples from ca014ad, material.js texture(..., 3, night, "calado").
        int[] rows = {0, 1, 4, 15, 57};
        int[] dark = {0xd9888889, 0xd0787879, 0xbe4a4a4b, 0xb9424243, 0xb3474748};
        int[] light = {0xddf2f2f3, 0xcef0f1f2, 0xb8ececee, 0xb3f0f1f2, 0xaff4f5f6};
        LagramReferenceGlass glass = new LagramReferenceGlass();
        for (int width : new int[]{115, 853}) {
            Rect box = new Rect(0, 0, width, 115);
            Bitmap image = Bitmap.createBitmap(width, 115, Bitmap.Config.ARGB_8888);
            try {
                Canvas canvas = new Canvas(image);
                for (boolean night : new boolean[]{true, false, true}) {
                    image.eraseColor(Color.TRANSPARENT);
                    glass.drawFrosted(canvas, box, 3, night, 255, (c, l, t, r, b) -> {}, 0, 0);
                    for (int i = 0; i < rows.length; i++) {
                        int actual = image.getPixel(width / 2, rows[i]);
                        int expected = (night ? dark : light)[i];
                        assertEquals(actual, image.getPixel(width / 2, 114 - rows[i]));
                        assertEquals(Color.alpha(expected), Color.alpha(actual));
                        // Android premultiplies then unpremultiplies the cached texture.
                        for (int shift : new int[]{0, 8, 16}) {
                            assertEquals((expected >>> shift) & 255, (actual >>> shift) & 255, 1);
                        }
                    }
                }
            } finally {
                image.recycle();
            }
        }
    }

    @Test public void onlyInteriorPicksUpBackdropAndFallbackStaysSolid() {
        LagramReferenceGlass glass = new LagramReferenceGlass();
        Bitmap image = Bitmap.createBitmap(230, 80, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        for (int width : new int[]{48, 200}) {
            Rect box = new Rect(12, 10, 12 + width, 58);
            for (boolean night : new boolean[]{true, false}) {
                int[] centers = new int[2];
                for (int i = 0; i < 2; i++) {
                    int color = i == 0 ? Color.RED : Color.BLUE;
                    image.eraseColor(Color.TRANSPARENT);
                    glass.drawFrosted(canvas, box, 1, night, 255, (c, l, t, r, b) -> {
                        assertEquals(15f, l, 0f);
                        assertEquals(17f, t, 0f);
                        c.drawColor(color);
                    }, 3, 7);
                    centers[i] = image.getPixel(box.centerX(), box.centerY());
                    assertEquals(0, image.getPixel(box.left, box.top));
                    assertEquals(0, image.getPixel(box.centerX(), box.bottom + 2));
                    assertNotEquals(centers[i], image.getPixel(box.centerX(), box.top));
                }
                assertEquals(night ? 76 : 80, Color.red(centers[0]) - Color.red(centers[1]), 3);
                glass.drawMatte(canvas, box, 1, night, 255);
                assertEquals(255, Color.alpha(image.getPixel(box.centerX(), box.centerY())));
                assertEquals(Color.red(image.getPixel(box.centerX(), box.centerY())), night ? 50 : 247, 4);
            }
        }
        image.recycle();
    }
}
