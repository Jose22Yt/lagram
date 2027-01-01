package org.telegram.ui.Components.chat;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

import org.telegram.messenger.Utilities;
import org.telegram.ui.ChatBackgroundDrawable;
import org.telegram.ui.Components.blur3.utils.BitmapMemoizedMetadata;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.ui.Components.SizeNotifierFrameLayout;
import org.telegram.utils.wallpaper.drawable.MotionBackgroundDrawable;
import org.telegram.utils.glass.source.GlassSource;
import org.telegram.utils.glass.source.GlassSourceBitmap;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.utils.glass.source.GlassSourceWrapped;

public class WallpaperBitmapProvider {

    private final GlassSourceColor sourceColor = new GlassSourceColor();
    private final GlassSourceBitmap sourceBitmap = new GlassSourceBitmap();
    private final MotionWallpaperGlassSource sourceMotion = new MotionWallpaperGlassSource();

    private static final Rect tmpRect = new Rect();

    private static final class MotionWallpaperGlassSource implements GlassSource {
        private MotionBackgroundDrawable motionDrawable;
        private GlassSource fallback;

        void set(MotionBackgroundDrawable motionDrawable, GlassSource fallback) {
            this.motionDrawable = motionDrawable;
            this.fallback = fallback;
        }

        GlassSource getFallback() {
            return fallback;
        }

        @Override
        public void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
            if (motionDrawable != null
                    && GlassEngine.getCurrentGlassSettings().isLiquidGlassEnabled
                    && canvas.isHardwareAccelerated()
                    && !motionDrawable.getBounds().isEmpty()) {
                final Bitmap motionBitmap = motionDrawable.getBitmap();
                if (motionBitmap != null && !motionBitmap.isRecycled()) {
                    canvas.save();
                    canvas.clipRect(left, top, right, bottom);
                    motionDrawable.draw(canvas);
                    canvas.restore();
                    return;
                }
            }
            if (fallback != null) {
                fallback.draw(canvas, left, top, right, bottom);
            }
        }
    }
    private MotionBackgroundDrawable placedDrawable;
    private GlassSourceBitmap.Placement placement;

    public GlassSource updateSourceFromBackgroundViewDrawable(
        Drawable drawable
    ) {
        if (drawable instanceof ColorDrawable) {
            final int color = ((ColorDrawable) drawable).getColor();
            sourceColor.setColor(color);
            return sourceColor;
        }

        if (drawable instanceof MotionBackgroundDrawable) {
            final MotionBackgroundDrawable motionDrawable = (MotionBackgroundDrawable) drawable;
            final GlassSource fallback;
            if (motionDrawable.getIntensity() < 0) {
                sourceColor.setColor(Color.BLACK);
                fallback = sourceColor;
            } else {
                sourceBitmap.setBitmap(motionDrawable.getBitmap());
                fallback = sourceBitmap;
            }
            // Keep live hardware-drawn wallpaper (including doodles/patterns in dark & light themes)
            // so Liquid Glass pills and circles refract the actual chat background like iOS 27 Telegram.
            sourceMotion.set(motionDrawable, fallback);
            return sourceMotion;
        }

        if (drawable instanceof BitmapDrawable) {
            final Bitmap rawBitmap = ((BitmapDrawable) drawable).getBitmap();
            if (rawBitmap == null || rawBitmap.isRecycled()) {
                sourceBitmap.setBitmap(null);
                return sourceBitmap;
            }
            // When Liquid Glass is enabled, feed the sharp wallpaper bitmap directly (zero 90x120 blur mush
            // and zero extra CPU stackBlur) so the chat background visibly refracts inside pills and circles.
            final Bitmap bitmap = GlassEngine.getCurrentGlassSettings().isLiquidGlassEnabled
                    ? rawBitmap
                    : blurredFromBitmap.get(rawBitmap);
            sourceBitmap.setBitmap(bitmap);
            sourceBitmap.setPlacement(null);
            return sourceBitmap;
        }

        if (drawable instanceof ChatBackgroundDrawable) {
            ChatBackgroundDrawable chatDrawable = (ChatBackgroundDrawable) drawable;
            return updateSourceFromBackgroundViewDrawable(chatDrawable.getDrawable(false));
        }

        if (drawable != null) {
            Canvas canvas = sourceBitmap.beginRecording(120, 160);
            tmpRect.set(drawable.getBounds());
            drawable.setBounds(0, 0, 120, 160);
            drawable.draw(canvas);
            drawable.setBounds(tmpRect);
            sourceBitmap.endRecording();
            sourceBitmap.setBitmap(blurredFromBitmap.get(sourceBitmap.getBitmap()));
            sourceBitmap.setPlacement(null);
        }

        return sourceBitmap;
    }

    public int getNavigationBarColor(GlassSource source) {
        if (source instanceof MotionWallpaperGlassSource) {
            return getNavigationBarColor(((MotionWallpaperGlassSource) source).getFallback());
        }

        if (source instanceof GlassSourceColor) {
            return ((GlassSourceColor) source).getColor();
        }

        if (source instanceof GlassSourceBitmap) {
            final Bitmap bitmap = ((GlassSourceBitmap) source).getBitmap();
            return navbarColorFromBitmap.get(bitmap);
        }

        if (source instanceof GlassSourceWrapped) {
            return getNavigationBarColor(((GlassSourceWrapped) source).getSource());
        }

        return 0;
    }

    public int getStatusBarColor(GlassSource source) {
        if (source instanceof MotionWallpaperGlassSource) {
            return getStatusBarColor(((MotionWallpaperGlassSource) source).getFallback());
        }

        if (source instanceof GlassSourceColor) {
            return ((GlassSourceColor) source).getColor();
        }

        if (source instanceof GlassSourceBitmap) {
            final Bitmap bitmap = ((GlassSourceBitmap) source).getBitmap();
            return statusBarColorFromBitmap.get(bitmap);
        }

        if (source instanceof GlassSourceWrapped) {
            return getStatusBarColor(((GlassSourceWrapped) source).getSource());
        }

        return 0;
    }

    private final BitmapMemoizedMetadata<Bitmap> blurredFromBitmap = new BitmapMemoizedMetadata<>(WallpaperBitmapProvider::blurBitmap);
    private final BitmapMemoizedMetadata<Integer> navbarColorFromBitmap = new BitmapMemoizedMetadata<>(WallpaperBitmapProvider::averageBottomColor);
    private final BitmapMemoizedMetadata<Integer> statusBarColorFromBitmap = new BitmapMemoizedMetadata<>(WallpaperBitmapProvider::averageTopColor);


    private static Bitmap blurBitmap(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return null;
        }

        final float scale = Math.max(bitmap.getWidth() / 90f, bitmap.getHeight() / 120f);
        final Bitmap result = Utilities.stackBlurBitmapWithScaleFactor(bitmap, scale);
        result.setHasAlpha(false);
        return result;
    }



    private static int averageTopColor(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return 0;
        }

        final int height = bitmap.getHeight();
        final int width = bitmap.getWidth();
        final int bottom = height / 10;
        return Utilities.averageBitmapColor(bitmap, 0, 0, width, bottom);
    }

    private static int averageBottomColor(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return 0;
        }

        final int height = bitmap.getHeight();
        final int width = bitmap.getWidth();
        final int top = height * 9 / 10;
        return Utilities.averageBitmapColor(bitmap, 0, top, width, height);
    }

}
