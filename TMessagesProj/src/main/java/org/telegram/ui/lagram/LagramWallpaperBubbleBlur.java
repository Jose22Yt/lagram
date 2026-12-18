package org.telegram.ui.lagram;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;

/**
 * Exact Android port of Telegram-iOS WallpaperBackgroundNode.generateBlurredContents:
 * 1) Renders the active chat wallpaper once into a tiny 64x64 ARGB_8888 bitmap.
 * 2) Applies 2 passes of native C++ stackBlurBitmap (fast box blur).
 * 3) Boosts saturation to 1.7x so sky, foliage, ocean, and warm sunset colors stay luminous.
 * 4) Exposes a single shared BitmapShader anchored to viewport (x, y) via Matrix translation:
 *    0 RenderNodes, 0 saveLayer, 0 blur passes during 120Hz scrolling.
 */
public final class LagramWallpaperBubbleBlur {

    private static final int BLUR_SIZE = 64;
    private static final int BLUR_RADIUS = 4;
    private static final float SATURATION_BOOST = 1.7f;

    private static Bitmap workBitmap;
    private static Bitmap saturatedBitmap;
    private static Canvas workCanvas;
    private static Canvas saturatedCanvas;
    private static Paint saturationPaint;
    private static BitmapShader cachedShader;
    private static final Rect savedDrawableBounds = new Rect();

    private static int cachedDrawableIdentity;
    private static int cachedBitmapIdentity;
    private static boolean cachedDark;
    private static boolean cacheValid;

    private LagramWallpaperBubbleBlur() {}

    /**
     * Prepares {@code outPaint} with the screen-anchored 64x64 blurred wallpaper shader.
     * Returns false if no valid wallpaper or viewport dimensions are available.
     */
    public static boolean preparePaint(
            Paint outPaint,
            Matrix outMatrix,
            Drawable wallpaper,
            int viewportW,
            int viewportH,
            int topY,
            int alpha
    ) {
        if (outPaint == null || outMatrix == null || wallpaper == null || viewportW <= 0 || viewportH <= 0) {
            return false;
        }
        final BitmapShader shader = getOrBuildShader(wallpaper, Theme.isCurrentThemeDark());
        if (shader == null) {
            return false;
        }
        final float scaleX = viewportW / (float) BLUR_SIZE;
        final float scaleY = viewportH / (float) BLUR_SIZE;
        outMatrix.setScale(scaleX, scaleY);
        outMatrix.postTranslate(0f, -topY);
        shader.setLocalMatrix(outMatrix);
        outPaint.setShader(shader);
        outPaint.setAlpha(Math.max(0, Math.min(255, alpha)));
        return true;
    }

    private static BitmapShader getOrBuildShader(Drawable wallpaper, boolean isDark) {
        final int drawableId = System.identityHashCode(wallpaper);
        final int bitmapId;
        if (wallpaper instanceof BitmapDrawable) {
            Bitmap b = ((BitmapDrawable) wallpaper).getBitmap();
            if (b == null || b.isRecycled()) {
                return null;
            }
            bitmapId = System.identityHashCode(b);
        } else {
            bitmapId = 0;
        }

        if (cacheValid
                && cachedShader != null
                && cachedDrawableIdentity == drawableId
                && cachedBitmapIdentity == bitmapId
                && cachedDark == isDark) {
            return cachedShader;
        }

        try {
            if (workBitmap == null || workBitmap.isRecycled()) {
                workBitmap = Bitmap.createBitmap(BLUR_SIZE, BLUR_SIZE, Bitmap.Config.ARGB_8888);
                workCanvas = new Canvas(workBitmap);
            }
            if (saturatedBitmap == null || saturatedBitmap.isRecycled()) {
                saturatedBitmap = Bitmap.createBitmap(BLUR_SIZE, BLUR_SIZE, Bitmap.Config.ARGB_8888);
                saturatedCanvas = new Canvas(saturatedBitmap);
                cachedShader = new BitmapShader(saturatedBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            }
            if (saturationPaint == null) {
                saturationPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                ColorMatrix cm = new ColorMatrix();
                cm.setSaturation(SATURATION_BOOST);
                saturationPaint.setColorFilter(new ColorMatrixColorFilter(cm));
            }

            workBitmap.eraseColor(isDark ? 0xFF0E1218 : 0xFFE6ECF2);

            if (wallpaper instanceof BitmapDrawable) {
                Bitmap src = ((BitmapDrawable) wallpaper).getBitmap();
                if (src != null && !src.isRecycled() && src.getWidth() > 0 && src.getHeight() > 0) {
                    // Aspect-fill (centerCrop) into 64x64 matching chat wallpaper framing
                    final float scale = Math.max(BLUR_SIZE / (float) src.getWidth(), BLUR_SIZE / (float) src.getHeight());
                    final float dw = src.getWidth() * scale;
                    final float dh = src.getHeight() * scale;
                    final float dx = (BLUR_SIZE - dw) * 0.5f;
                    final float dy = (BLUR_SIZE - dh) * 0.5f;
                    workCanvas.save();
                    workCanvas.translate(dx, dy);
                    workCanvas.scale(scale, scale);
                    workCanvas.drawBitmap(src, 0f, 0f, null);
                    workCanvas.restore();
                }
            } else {
                savedDrawableBounds.set(wallpaper.getBounds());
                wallpaper.setBounds(0, 0, BLUR_SIZE, BLUR_SIZE);
                wallpaper.draw(workCanvas);
                wallpaper.setBounds(savedDrawableBounds);
            }

            // 2 passes of native C++ fast blur on 64x64 (identical to Telegram-iOS generateBlurredContents)
            Utilities.stackBlurBitmap(workBitmap, BLUR_RADIUS);
            Utilities.stackBlurBitmap(workBitmap, BLUR_RADIUS);

            // Apply 1.7x saturation boost into the cached shader backing bitmap
            saturatedCanvas.drawBitmap(workBitmap, 0f, 0f, saturationPaint);

            if (isDark) {
                saturatedCanvas.drawColor(0x38080C12);
            }

            cachedDrawableIdentity = drawableId;
            cachedBitmapIdentity = bitmapId;
            cachedDark = isDark;
            cacheValid = true;
            return cachedShader;
        } catch (Throwable ignore) {
            return null;
        }
    }

    public static void clearCache() {
        cacheValid = false;
        cachedDrawableIdentity = 0;
        cachedBitmapIdentity = 0;
        cachedShader = null;
        workCanvas = null;
        saturatedCanvas = null;
        if (workBitmap != null && !workBitmap.isRecycled()) {
            workBitmap.recycle();
        }
        workBitmap = null;
        if (saturatedBitmap != null && !saturatedBitmap.isRecycled()) {
            saturatedBitmap.recycle();
        }
        saturatedBitmap = null;
    }
}
