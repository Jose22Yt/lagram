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
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import org.telegram.messenger.Utilities;
import org.telegram.ui.ChatBackgroundDrawable;
import org.telegram.utils.wallpaper.drawable.MotionBackgroundDrawable;

/**
 * Exact Android port of Telegram-iOS WallpaperBackgroundNode.generateBlurredContents:
 * 1) Projects the active chat wallpaper with the exact viewport centerCrop aspect ratio
 *    into a tiny 64x64 ARGB_8888 bitmap (16 KB, stays hot in GPU L1 texture cache).
 * 2) Applies 2 passes of native C++ stackBlurBitmap (fast box blur).
 * 3) Boosts saturation to 1.7x so sky, foliage, ocean, and warm sunset colors stay luminous.
 * 4) Exposes a single shared BitmapShader anchored to viewport (x, y) via Matrix translation:
 *    0 RenderNodes, 0 saveLayer, 0 blur passes, 0 allocations during 120Hz scrolling.
 */
public final class LagramWallpaperBubbleBlur {

    private static final int BLUR_SIZE = 64;
    private static final int BLUR_RADIUS = 4;
    private static final float SATURATION_BOOST = 1.7f;

    private static Bitmap workBitmap;
    private static Bitmap saturatedBitmap;
    private static Canvas workCanvas;
    private static Canvas saturatedCanvas;
    private static Paint downscalePaint;
    private static Paint saturationPaint;
    private static BitmapShader cachedShader;
    private static final Rect savedDrawableBounds = new Rect();
    private static final Rect blurRect = new Rect(0, 0, BLUR_SIZE, BLUR_SIZE);

    private static int cachedDrawableIdentity;
    private static int cachedContentSignature;
    private static int cachedViewportW;
    private static int cachedViewportH;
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
        final BitmapShader shader = getOrBuildShader(wallpaper, viewportW, viewportH);
        if (shader == null) {
            return false;
        }
        final float scaleX = viewportW / (float) BLUR_SIZE;
        final float scaleY = viewportH / (float) BLUR_SIZE;
        outMatrix.setScale(scaleX, scaleY);
        outMatrix.postTranslate(0f, -topY);
        shader.setLocalMatrix(outMatrix);
        if (outPaint.getShader() != shader) {
            outPaint.setShader(shader);
        }
        outPaint.setAlpha(Math.max(0, Math.min(255, alpha)));
        return true;
    }

    private static BitmapShader getOrBuildShader(Drawable wallpaper, int viewportW, int viewportH) {
        if (wallpaper instanceof ChatBackgroundDrawable) {
            Drawable unwrapped = ((ChatBackgroundDrawable) wallpaper).getDrawable(false);
            if (unwrapped == null) {
                return null;
            }
            wallpaper = unwrapped;
        }
        final int drawableId = System.identityHashCode(wallpaper);
        final int contentSig;
        if (wallpaper instanceof BitmapDrawable) {
            Bitmap b = ((BitmapDrawable) wallpaper).getBitmap();
            if (b == null || b.isRecycled() || b.getWidth() <= 0 || b.getHeight() <= 0) {
                return null;
            }
            contentSig = System.identityHashCode(b);
        } else if (wallpaper instanceof MotionBackgroundDrawable) {
            MotionBackgroundDrawable motion = (MotionBackgroundDrawable) wallpaper;
            int[] colors = motion.getColors();
            int sig = motion.getIntensity();
            if (colors != null) {
                for (int c : colors) {
                    sig = 31 * sig + c;
                }
            }
            contentSig = sig;
        } else if (wallpaper instanceof ColorDrawable) {
            contentSig = ((ColorDrawable) wallpaper).getColor();
        } else {
            contentSig = 0;
        }

        if (cacheValid
                && cachedShader != null
                && cachedDrawableIdentity == drawableId
                && cachedContentSignature == contentSig
                && cachedViewportW == viewportW
                && cachedViewportH == viewportH) {
            return cachedShader;
        }

        Bitmap swCopy = null;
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
            if (downscalePaint == null) {
                downscalePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            }
            if (saturationPaint == null) {
                saturationPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                ColorMatrix cm = new ColorMatrix();
                cm.setSaturation(SATURATION_BOOST);
                saturationPaint.setColorFilter(new ColorMatrixColorFilter(cm));
            }

            workBitmap.eraseColor(0x00000000);
            downscalePaint.setAlpha(255);

            if (wallpaper instanceof BitmapDrawable) {
                Bitmap src = ((BitmapDrawable) wallpaper).getBitmap();
                if (src != null && !src.isRecycled() && src.getWidth() > 0 && src.getHeight() > 0) {
                    Bitmap drawSrc = src;
                    if (Build.VERSION.SDK_INT >= 26 && src.getConfig() == Bitmap.Config.HARDWARE) {
                        swCopy = src.copy(Bitmap.Config.ARGB_8888, false);
                        if (swCopy == null) {
                            return null;
                        }
                        drawSrc = swCopy;
                    }
                    // Exact viewport-matched centerCrop (matches SizeNotifierFrameLayout framing 1:1)
                    final float screenScale = Math.max(
                            viewportW / (float) drawSrc.getWidth(),
                            viewportH / (float) drawSrc.getHeight()
                    );
                    final float screenDx = (viewportW - drawSrc.getWidth() * screenScale) * 0.5f;
                    final float screenDy = (viewportH - drawSrc.getHeight() * screenScale) * 0.5f;
                    workCanvas.save();
                    workCanvas.scale(BLUR_SIZE / (float) viewportW, BLUR_SIZE / (float) viewportH);
                    workCanvas.translate(screenDx, screenDy);
                    workCanvas.scale(screenScale, screenScale);
                    workCanvas.drawBitmap(drawSrc, 0f, 0f, downscalePaint);
                    workCanvas.restore();
                }
            } else if (wallpaper instanceof MotionBackgroundDrawable) {
                // Read MotionBackgroundDrawable's pre-rendered gradient bitmap without mutating bounds or animation state.
                MotionBackgroundDrawable motion = (MotionBackgroundDrawable) wallpaper;
                Bitmap gradBmp = motion.getBitmap();
                if (gradBmp == null || gradBmp.isRecycled()) {
                    return null;
                }
                int intensity = motion.getIntensity();
                if (intensity < 0) {
                    // Dark doodle mode: black base with subtle gradient bleed matching pattern intensity.
                    workBitmap.eraseColor(0xFF0A0D10);
                    int bleedAlpha = Math.round(255f * Math.min(0.45f, Math.abs(intensity) / 100f));
                    downscalePaint.setAlpha(bleedAlpha);
                    workCanvas.drawBitmap(gradBmp, null, blurRect, downscalePaint);
                    downscalePaint.setAlpha(255);
                } else {
                    workCanvas.drawBitmap(gradBmp, null, blurRect, downscalePaint);
                }
            } else if (wallpaper instanceof ColorDrawable) {
                workBitmap.eraseColor(((ColorDrawable) wallpaper).getColor());
            } else {
                savedDrawableBounds.set(wallpaper.getBounds());
                wallpaper.setBounds(0, 0, BLUR_SIZE, BLUR_SIZE);
                wallpaper.draw(workCanvas);
                wallpaper.setBounds(savedDrawableBounds);
            }

            // 2 passes of native C++ fast blur on 64x64 (identical to Telegram-iOS generateBlurredContents)
            Utilities.stackBlurBitmap(workBitmap, BLUR_RADIUS);
            Utilities.stackBlurBitmap(workBitmap, BLUR_RADIUS);

            // Apply 1.7x saturation boost into the cached shader backing bitmap (pure, no double-darkening)
            saturatedCanvas.drawBitmap(workBitmap, 0f, 0f, saturationPaint);

            cachedDrawableIdentity = drawableId;
            cachedContentSignature = contentSig;
            cachedViewportW = viewportW;
            cachedViewportH = viewportH;
            cacheValid = true;
            return cachedShader;
        } catch (Throwable ignore) {
            return null;
        } finally {
            if (swCopy != null && !swCopy.isRecycled()) {
                swCopy.recycle();
            }
        }
    }

    public static void clearCache() {
        cacheValid = false;
        cachedDrawableIdentity = 0;
        cachedContentSignature = 0;
        cachedViewportW = 0;
        cachedViewportH = 0;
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
