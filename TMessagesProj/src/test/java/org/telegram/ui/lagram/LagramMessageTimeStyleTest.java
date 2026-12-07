package org.telegram.ui.lagram;

import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LagramMessageTimeStyleTest {
    @Test public void smallRegularTimestampsUseLessWidthAtEveryDensity() {
        for (float density : new float[]{1f, 1.5f, 2.625f, 3f, 4f}) {
            TextPaint time = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            TextPaint old = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            old.setTextSize(12 * density);
            LagramMessageTimeStyle.apply(time, 15, density);
            assertEquals(9 * density, time.getTextSize(), .001f);
            for (String text : new String[]{"9:20 PM", "21:20", "editado 9:20 PM", "٢١:٢٠", "23:59:59"}) {
                int width = (int) Math.ceil(time.measureText(text));
                assertTrue(text, width < Math.ceil(old.measureText(text)));
                StaticLayout layout = new StaticLayout(text, time, width + 1,
                        Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
                assertEquals(1, layout.getLineCount());
                assertTrue(layout.getLineWidth(0) <= width + 1);
            }
        }
    }

    @Test public void reuseAndFontChangesKeepRegularStyleAndDoNotModifyBodyPaint() {
        TextPaint time = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        TextPaint body = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        body.setTextSize(30);
        time.setTypeface(Typeface.DEFAULT_BOLD);
        time.setFakeBoldText(true);
        time.setTextScaleX(1.4f);
        LagramMessageTimeStyle.apply(time, 30, 1);
        assertEquals(19, time.getTextSize(), 0);
        assertFalse(time.getTypeface().isBold());
        assertFalse(time.isFakeBoldText());
        assertEquals(1, time.getTextScaleX(), 0);
        LagramMessageTimeStyle.apply(time, 15, 1);
        assertEquals(9, time.getTextSize(), 0);
        assertEquals(30, body.getTextSize(), 0);
    }

    @Test public void extraTimeLinesFitTheTextEvenWithLargeOriginalFontSettings() {
        for (float density : new float[]{1f, 1.5f, 2.625f, 3f, 4f}) {
            TextPaint time = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            for (int bodySize = 12; bodySize <= 30; bodySize++) {
                LagramMessageTimeStyle.apply(time, bodySize, density);
                StaticLayout layout = new StaticLayout("editado 23:59", time, (int) (300 * density),
                        Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
                int height = LagramMessageTimeStyle.lineHeight(time, density, 14);
                assertTrue("font=" + bodySize + " density=" + density, height >= layout.getHeight() + density);
                if (bodySize == 15) assertEquals((int) Math.ceil(14 * density), height);
            }
        }
    }
}
