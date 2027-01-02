package org.telegram.ui.Components;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LagramTypingRingsTest {
    @Test public void stoppingAndRestartingResetsTheAnimation() {
        TypingDotsDrawable drawable = new TypingDotsDrawable(true);
        assertFalse(drawable.isStarted());
        drawable.start();
        drawable.start();
        assertTrue(drawable.isStarted());
        drawable.stop();
        assertFalse(drawable.isStarted());
        drawable.start();
        assertTrue(drawable.isStarted());
        drawable.stop();
    }

    private Bitmap frame(int color, long ms) {
        Bitmap image = Bitmap.createBitmap(220, 160, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        TypingDotsDrawable.drawRings(new Canvas(image), paint, 110, 80, 10, ms);
        assertEquals(color, paint.getColor());
        assertEquals(Paint.Style.FILL, paint.getStyle());
        return image;
    }

    @Test public void eachRingPeaksInSequenceAndLoops() {
        for (int color : new int[]{0xFF0068BA, 0xFF83CAFF}) {
            Bitmap start = frame(color, 0);
            assertEquals(0, start.getPixel(175, 80));
            for (int i = 0; i < 3; i++) {
                Bitmap peak = frame(color, i * 252);
                int x = 45 + 65 * i;
                assertEquals(color, peak.getPixel(x + 18, 80));
                assertEquals(color, peak.getPixel(x + 26, 80));
                assertEquals(0, peak.getPixel(x, 114));
                assertEquals(0, frame(color, i * 252 + 600).getPixel(x, 80));
            }
            assertTrue(start.sameAs(frame(color, 1200)));
        }
    }

    @Test public void respectsTintAlphaAndFitsInlineBounds() {
        for (int time = 0; time < 1200; time += 33) {
            Bitmap b = frame(0x9983CAFF, time);
            assertEquals(0, b.getPixel(10, 80));
            assertEquals(0, b.getPixel(210, 80));
            assertTrue(Color.alpha(b.getPixel(45, 80)) <= 153);
        }
    }
}
