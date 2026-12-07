package org.telegram.ui.lagram;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.telegram.messenger.LagramConfig;
import org.telegram.ui.ActionBar.MessageDrawable;

import java.lang.reflect.Field;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LagramBubbleCacheTest {
    private boolean previousGlass, previousTails;

    @Before public void prepare() {
        previousGlass = LagramConfig.glassMessages;
        previousTails = LagramConfig.showBubbleTails;
        LagramConfig.showBubbleTails = true;
        LagramConfig.glassMessages = false;
    }

    @After public void restore() {
        LagramConfig.glassMessages = previousGlass;
        LagramConfig.showBubbleTails = previousTails;
    }

    public static class CountingPath extends Path {
        int rebuilds;
        @Override public void rewind() {
            rebuilds++;
            super.rewind();
        }
    }

    private static void field(Object object, Class<?> owner, String name, Object value) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }

    private MessageDrawable preview(boolean out) {
        // The fixed-scale preview exercises the actual drawable without bootstrapping account services.
        MessageDrawable drawable = new MessageDrawable(MessageDrawable.TYPE_PREVIEW, out, false);
        drawable.setBounds(0, 0, 300, 120);
        return drawable;
    }

    @Test public void clippingAndDrawingShareOneOutlineAcrossFrames() throws Exception {
        MessageDrawable drawable = preview(true);
        CountingPath path = new CountingPath();
        field(drawable, MessageDrawable.class, "path", path);
        Bitmap bitmap = Bitmap.createBitmap(300, 120, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            for (int frame = 0; frame < 100; frame++) {
                assertSame(path, drawable.makePath());
                drawable.draw(canvas, paint);
            }
            assertEquals("An unchanged outline must not be rebuilt for each clip/draw", 1, path.rebuilds);
            field(drawable, MessageDrawable.class, "topY", 2000);
            field(drawable, MessageDrawable.class, "currentBackgroundHeight", 40);
            drawable.makePath();
            assertEquals("Scrolling is a canvas/shader change, not new geometry", 1, path.rebuilds);
        } finally {
            bitmap.recycle();
        }
    }

    @Test public void geometryChangesAndForcedInvalidationRebuildExactlyOnce() throws Exception {
        MessageDrawable drawable = preview(true);
        CountingPath path = new CountingPath();
        field(drawable, MessageDrawable.class, "path", path);
        drawable.makePath();
        assertEquals(1, path.rebuilds);
        drawable.setTopBottomNear(true, false);
        drawable.makePath();
        drawable.makePath();
        assertEquals(2, path.rebuilds);
        drawable.setBotButtonsBottom(true);
        drawable.makePath();
        assertEquals(3, path.rebuilds);
        drawable.setBounds(0, 0, 301, 120);
        drawable.makePath();
        assertEquals(4, path.rebuilds);
        drawable.setRoundRadius(24);
        drawable.makePath();
        drawable.makePath();
        assertEquals(5, path.rebuilds);
        drawable.forceInvalidatePath = true;
        drawable.makePath();
        drawable.makePath();
        assertEquals(6, path.rebuilds);
        assertFalse(drawable.forceInvalidatePath);
    }

    @Test public void sharedClippingCacheHonorsForceAndDirectionChanges() throws Exception {
        MessageDrawable outgoing = preview(true), incoming = preview(false);
        MessageDrawable.PathDrawParams cache = new MessageDrawable.PathDrawParams();
        CountingPath path = new CountingPath();
        field(cache, MessageDrawable.PathDrawParams.class, "path", path);
        outgoing.makePath(cache);
        outgoing.makePath(cache);
        assertEquals(1, path.rebuilds);
        outgoing.forceInvalidatePath = true;
        outgoing.makePath(cache);
        outgoing.makePath(cache);
        assertEquals(2, path.rebuilds);
        incoming.makePath(cache);
        incoming.makePath(cache);
        assertEquals(3, path.rebuilds);
    }

    @Test public void drawingFailureReleasesSharedCacheReferences() throws Exception {
        MessageDrawable originalCrossfade = preview(true), replacement = preview(true);
        MessageDrawable drawable = new MessageDrawable(MessageDrawable.TYPE_PREVIEW, true, false) {
            @Override public void draw(Canvas canvas, Paint paint) {
                crossfadeFromDrawable = replacement;
                throw new IllegalStateException("controlled renderer failure");
            }
        };
        drawable.crossfadeFromDrawable = originalCrossfade;
        try {
            drawable.drawCached(null, new MessageDrawable.PathDrawParams(), new Paint());
            fail("Expected the renderer failure");
        } catch (IllegalStateException expected) {
            assertEquals("controlled renderer failure", expected.getMessage());
        }
        Field cache = MessageDrawable.class.getDeclaredField("pathDrawCacheParams");
        cache.setAccessible(true);
        assertNull(cache.get(drawable));
        assertNull(cache.get(originalCrossfade));
        assertNull(cache.get(replacement));
    }
    @Test public void changingTailsInvalidatesDirectAndSharedOutlinesWithoutMovingTextSide() throws Exception {
        MessageDrawable drawable = preview(true);
        CountingPath path = new CountingPath();
        field(drawable, MessageDrawable.class, "path", path);
        android.graphics.RectF tailed = new android.graphics.RectF(), plain = new android.graphics.RectF();
        drawable.makePath().computeBounds(tailed, true);
        LagramConfig.showBubbleTails = false;
        drawable.makePath().computeBounds(plain, true);
        drawable.makePath();
        assertEquals(2, path.rebuilds);
        assertEquals(tailed.left, plain.left, 0f);
        assertEquals(tailed.top, plain.top, 0f);
        assertEquals(tailed.bottom, plain.bottom, 0f);
        assertTrue(plain.right < tailed.right);
        MessageDrawable.PathDrawParams shared = new MessageDrawable.PathDrawParams();
        CountingPath sharedPath = new CountingPath();
        field(shared, MessageDrawable.PathDrawParams.class, "path", sharedPath);
        drawable.makePath(shared);
        LagramConfig.showBubbleTails = true;
        drawable.makePath(shared);
        drawable.makePath(shared);
        assertEquals(2, sharedPath.rebuilds);
    }

}
