package org.telegram.ui.lagram;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.MessageDrawable;
import org.telegram.ui.ActionBar.Theme;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35, shadows = {
        LagramSingleLineBubbleTest.ShadowDisplayBootstrap.class,
        LagramSingleLineBubbleTest.ShadowThemeBootstrap.class
})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LagramSingleLineBubbleTest {
    @Implements(value = AndroidUtilities.class, isInAndroidSdk = false)
    public static class ShadowDisplayBootstrap {
        // The renderer needs dp/dpf2 and a controlled density, not the app's
        // display/services bootstrap. All other methods execute their real code.
        @Implementation protected static void __staticInitializer__() {}
    }

    @Implements(value = Theme.class, isInAndroidSdk = false)
    public static class ShadowThemeBootstrap {
        // Colors come from COLORS below; the renderer needs no theme files,
        // preferences or signed-in accounts for these geometry checks.
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected static boolean isCurrentThemeDark() { return false; }
    }

    private static final Theme.ResourcesProvider COLORS = new Theme.ResourcesProvider() {
        @Override public int getColor(int key) { return 0xFF8AD1DB; }
        @Override public int getCurrentColor(int key) { return 0; }
        @Override public boolean isCompactMode() { return false; }
    };
    private float oldDensity;
    private int oldRadius;
    private boolean oldGlass, oldBorder, oldTails;

    @Before public void saveGlobals() {
        oldDensity = AndroidUtilities.density;
        oldRadius = SharedConfig.bubbleRadius;
        oldGlass = LagramConfig.glassMessages;
        oldBorder = LagramConfig.glassMessagesBorder;
        oldTails = LagramConfig.showBubbleTails;
    }

    @After public void restoreGlobals() {
        AndroidUtilities.density = oldDensity;
        SharedConfig.bubbleRadius = oldRadius;
        LagramConfig.glassMessages = oldGlass;
        LagramConfig.glassMessagesBorder = oldBorder;
        LagramConfig.showBubbleTails = oldTails;
    }

    private int dp(float value) { return (int) Math.ceil(value * AndroidUtilities.density); }

    private static class CountingDrawable extends MessageDrawable {
        int bitmapRequests;
        CountingDrawable() { super(TYPE_TEXT, true, false, COLORS); shadow = false; }
        @Override public Drawable getBackgroundDrawable() {
            bitmapRequests++;
            return super.getBackgroundDrawable();
        }
    }

    @Test public void alphaUpdatesDoNotPrepareUnusedBitmapsAndDeferredCachesKeepTheAlpha() {
        AndroidUtilities.density = 1;
        Bitmap bitmap = Bitmap.createBitmap(180, 90, Bitmap.Config.ARGB_8888);
        try {
            for (boolean glass : new boolean[]{false, true}) {
                LagramConfig.glassMessages = glass;
                CountingDrawable drawable = new CountingDrawable();
                drawable.setTop(0, 180, 30, false, false);
                drawable.setBounds(0, 0, 180, 30);
                for (int frame = 0; frame < 100; frame++) {
                    drawable.setAlpha(64 + frame);
                    drawable.draw(new Canvas(bitmap));
                }
                assertEquals("Unused bitmap prepared during alpha animation", 0, drawable.bitmapRequests);
                LagramConfig.glassMessages = false;
                drawable.setTop(0, 180, 80, false, false);
                drawable.setBounds(0, 0, 180, 80);
                drawable.setAlpha(77);
                assertEquals(0, drawable.bitmapRequests);
                bitmap.eraseColor(Color.TRANSPARENT);
                drawable.draw(new Canvas(bitmap));
                // Both vector renderers skip the nine-patch even for tall bubbles.
                assertEquals(LagramConfig.isTelegramDefaultStyle() ? 1 : 0, drawable.bitmapRequests);
                assertEquals(77, Color.alpha(bitmap.getPixel(90, 40)), 1);
                Drawable cached = drawable.getBackgroundDrawable();
                drawable.setAlpha(112);
                assertSame(cached, drawable.getBackgroundDrawable());
                assertEquals(112, cached.getAlpha());
            }
        } finally { bitmap.recycle(); }
    }

    // ChatMessageCell's ordinary text drawable bounds, including joined-edge expansion.
    private MessageDrawable bubble(int rowHeight, int rowY, boolean outgoing, boolean top, boolean bottom) {
        int y = top ? 0 : dp(1);
        int offsetBottom = bottom ? (top ? 0 : dp(1)) : dp(2);
        int height = rowHeight - offsetBottom;
        if (top) { y -= dp(1); height += dp(1); }
        if (bottom) height += dp(1);
        MessageDrawable drawable = new MessageDrawable(MessageDrawable.TYPE_TEXT, outgoing, false, COLORS);
        drawable.shadow = false;
        drawable.setTop(0, dp(180), rowHeight, top, bottom);
        drawable.setBounds(dp(4), rowY + y, dp(176), rowY + y + height);
        return drawable;
    }

    @Test public void singleLinesAreShorterAndKeepTextInsideEveryNeighbourShape() {
        for (float density : new float[]{1f, 1.5f, 2.625f, 3f, 4f}) {
            AndroidUtilities.density = density;
            TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            for (int font : new int[]{12, 15, 17, 24, 30}) {
                text.setTextSize(dp(font));
                int textHeight = new StaticLayout("Hola", text, dp(200), Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false).getHeight();
                for (int mask = 0; mask < 4; mask++) {
                    boolean top = (mask & 1) != 0, bottom = (mask & 2) != 0;
                       int height = LagramBubbleLayout.singleLineCellHeight(textHeight, dp(14), density, top, bottom);
                    int textTop = LagramBubbleLayout.singleLineTextTop(textHeight, dp(14), density, top);
                    int previous = textHeight + dp(19.5f) - (top && bottom ? dp(2) : bottom ? dp(1) : 0)
                            - dp(2) - (bottom ? dp(1) : 0) - (top ? dp(1) : 0);
                    previous = Math.max(previous, dp(34) + 1);
                    assertTrue("font=" + font + " mask=" + mask, height < previous);
                    for (boolean out : new boolean[]{false, true}) {
                        RectF bounds = new RectF();
                        bubble(height, 0, out, top, bottom).makePath().computeBounds(bounds, true);
                        assertTrue(textTop >= bounds.top + dp(3) - 1);
                        assertTrue(textTop + textHeight <= bounds.bottom - dp(3) + 1);
                    }
                }
            }
        }
    }

    @Test public void adjacentBubblesAndGlassLeaveAVisibleGapWithTailsAndAllRadii() {
        for (float density : new float[]{1f, 1.5f, 2.625f, 3f, 4f}) {
            AndroidUtilities.density = density;
            for (int textHeight : new int[]{18, 42}) {
                int height = LagramBubbleLayout.singleLineCellHeight(dp(textHeight), dp(14), density, true, true);
                for (int radius : new int[]{0, 8, 16, 17}) {
                    SharedConfig.bubbleRadius = radius;
                    for (boolean glass : new boolean[]{false, true}) for (boolean tails : new boolean[]{false, true}) {
                        LagramConfig.glassMessages = glass;
                        LagramConfig.glassMessagesBorder = true;
                        LagramConfig.showBubbleTails = tails;
                        for (boolean out : new boolean[]{false, true}) for (int mask = 0; mask < 4; mask++) {
                            MessageDrawable first = bubble(height, 0, out, (mask & 1) != 0, true);
                            MessageDrawable next = bubble(height, height, out, true, (mask & 2) != 0);
                            RectF a = new RectF(), b = new RectF();
                            first.makePath().computeBounds(a, true);
                            next.makePath().computeBounds(b, true);
                            assertTrue("gap density=" + density, b.top - a.bottom >= dp(2));
                            Bitmap bitmap = Bitmap.createBitmap(dp(180), height * 2 + dp(4), Bitmap.Config.ARGB_8888);
                            try {
                                Canvas canvas = new Canvas(bitmap);
                                first.draw(canvas);
                                next.draw(canvas);
                                assertTrue("Bubble body did not render", Color.alpha(bitmap.getPixel(dp(90), (int) a.centerY())) > 0);
                                int gapY = (int) Math.floor((a.bottom + b.top) / 2);
                                for (int x = 0; x < bitmap.getWidth(); x++) {
                                    assertEquals("gap painted glass=" + glass + " radius=" + radius + " density=" + density,
                                            0, Color.alpha(bitmap.getPixel(x, gapY)));
                                }
                            } finally { bitmap.recycle(); }
                        }
                    }
                }
            }
        }
    }

    @Test public void expressiveGeometryPreservesLocalThemeAcrossSelectionsAndThemeSwitches() {
        AndroidUtilities.density = 1;
        LagramConfig.glassMessages = false;
        final int[] local = {0xff803456};
        Theme.ResourcesProvider provider = new Theme.ResourcesProvider() {
            @Override public int getColor(int key) { return local[0]; }
            @Override public int getCurrentColor(int key) { return 0; }
            @Override public boolean isCompactMode() { return false; }
        };
        Bitmap image = Bitmap.createBitmap(180, 80, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(image);
            for (boolean outgoing : new boolean[]{false, true}) {
                for (boolean selected : new boolean[]{false, true}) {
                    MessageDrawable bubble = new MessageDrawable(MessageDrawable.TYPE_TEXT, outgoing, selected, provider);
                    bubble.setBounds(0, 0, 180, 80);
                    for (int color : new int[]{0xff803456, 0xff8ad1db, 0xff172535}) {
                        local[0] = color;
                        image.eraseColor(Color.TRANSPARENT);
                        bubble.setTop(0, 180, 80, false, false);
                        bubble.draw(canvas);
                        assertEquals(color, image.getPixel(90, 40));
                    }
                }
            }
        } finally {
            image.recycle();
        }
    }
}
