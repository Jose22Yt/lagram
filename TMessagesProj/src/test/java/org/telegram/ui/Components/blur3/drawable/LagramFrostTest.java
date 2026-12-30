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
            float radius = DownscaleScrollableNoiseSuppressor.convertSigmaToRadius(36 * density);
            for (int scale : new int[]{4, 8, 12, 16}) {
                float reduced = DownscaleScrollableNoiseSuppressor.downscaleRadius(radius, scale);
                assertEquals(36f, DownscaleScrollableNoiseSuppressor.convertRadiusToSigma(reduced)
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
                assertEquals(night ? 89 : 81, Color.red(centers[0]) - Color.red(centers[1]), 3);
                glass.drawMatte(canvas, box, 1, night, 255);
                assertEquals(255, Color.alpha(image.getPixel(box.centerX(), box.centerY())));
                assertEquals(Color.red(image.getPixel(box.centerX(), box.centerY())), night ? 40 : 237, 4);
            }
        }
        image.recycle();
    }
}
