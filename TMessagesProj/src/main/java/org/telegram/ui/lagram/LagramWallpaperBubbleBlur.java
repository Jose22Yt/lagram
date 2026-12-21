package org.telegram.ui.lagram;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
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

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Exact Android port of Telegram-iOS WallpaperBackgroundNode.generateBlurredContents:
 * 1) Projects the active chat wallpaper with the exact viewport centerCrop aspect ratio
 *    into a tiny 64x64 ARGB_8888 bitmap (16 KB, stays hot in GPU L1 texture cache).
 * 2) Applies 2 passes of native C++ stackBlurBitmap (fast box blur).
 * 3) Boosts saturation to 1.7x so sky, foliage, ocean, and warm sunset colors stay luminous.
 * 4) Keeps a 4-entry LRU cache (64 KB total) with pre-tinted in/out 64x64 shaders so
 *    MessageDrawable draws Cristal iOS 27 bubbles in a SINGLE canvas.drawPath() pass with
 *    0 RenderNodes, 0 saveLayer, 0 blur passes, and 0 allocations during 120Hz scrolling.
 */
public final class LagramWallpaperBubbleBlur {

    private static final int BLUR_SIZE = 64;
    private static final int BLUR_RADIUS = 4;
    private static final float SATURATION_BOOST = 1.7f;
    private static final int MAX_ENTRIES = 4;

    private static final class TintedSlot {
        Bitmap bitmap;
        Canvas canvas;
        BitmapShader shader;
        int tintColor;
        int tintAlpha = -1;

        BitmapShader getOrBuild(Bitmap baseSaturated, int color, int alpha255) {
            if (shader != null && bitmap != null && !bitmap.isRecycled()
                    && tintColor == color && tintAlpha == alpha255) {
                return shader;
            }
            // Allocate a fresh 64x64 bitmap when tint changes so any BitmapShader already queued in Skia/RenderThread is never mutated in place.
            final Bitmap fresh = Bitmap.createBitmap(BLUR_SIZE, BLUR_SIZE, Bitmap.Config.ARGB_8888);
            final Canvas freshCanvas = new Canvas(fresh);
            freshCanvas.drawBitmap(baseSaturated, 0f, 0f, null);
            if (alpha255 > 0) {
                int argb = (alpha255 << 24) | (color & 0x00FFFFFF);
                freshCanvas.drawColor(argb);
            }
            bitmap = fresh;
            canvas = freshCanvas;
            shader = new BitmapShader(fresh, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            tintColor = color;
            tintAlpha = alpha255;
            return shader;
        }

        void recycle() {
            shader = null;
            canvas = null;
            tintAlpha = -1;
            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
            bitmap = null;
        }
    }

    private static final class WallpaperEntry {
        final int drawableId;
        final int contentSig;
        final int viewportW;
        final int viewportH;
        Bitmap saturatedBitmap;
        BitmapShader baseShader;
        final TintedSlot inSlot = new TintedSlot();
        final TintedSlot outSlot = new TintedSlot();

        WallpaperEntry(int drawableId, int contentSig, int viewportW, int viewportH, Bitmap saturatedBitmap) {
            this.drawableId = drawableId;
            this.contentSig = contentSig;
            this.viewportW = viewportW;
            this.viewportH = viewportH;
            this.saturatedBitmap = saturatedBitmap;
            this.baseShader = new BitmapShader(saturatedBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }

        boolean matches(int drawableId, int contentSig, int viewportW, int viewportH) {
            return saturatedBitmap != null && !saturatedBitmap.isRecycled()
                    && this.drawableId == drawableId
                    && this.contentSig == contentSig
                    && this.viewportW == viewportW
                    && this.viewportH == viewportH;
        }

        void recycle() {
            inSlot.recycle();
            outSlot.recycle();
            baseShader = null;
            if (saturatedBitmap != null && !saturatedBitmap.isRecycled()) {
                saturatedBitmap.recycle();
            }
            saturatedBitmap = null;
        }
    }

    private static final LinkedHashMap<Long, WallpaperEntry> ENTRY_CACHE =
            new LinkedHashMap<Long, WallpaperEntry>(MAX_ENTRIES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, WallpaperEntry> eldest) {
                    if (size() > MAX_ENTRIES) {
                        WallpaperEntry old = eldest.getValue();
                        if (old != null) {
                            old.recycle();
                        }
                        return true;
                    }
                    return false;
                }
            };

    private static Bitmap workBitmap;
    private static Canvas workCanvas;
    private static Paint downscalePaint;
    private static Paint saturationPaint;
    private static final Rect savedDrawableBounds = new Rect();
    private static final Rect blurRect = new Rect(0, 0, BLUR_SIZE, BLUR_SIZE);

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
        final WallpaperEntry entry = getOrBuildEntry(wallpaper, viewportW, viewportH);
        if (entry == null || entry.baseShader == null) {
            return false;
        }
        return bindShader(outPaint, outMatrix, entry.baseShader, viewportW, viewportH, topY, alpha);
    }

    /**
     * Single-pass Cristal iOS 27 shader: returns a pre-tinted 64x64 blurred wallpaper shader
     * (cached separately for incoming and outgoing bubbles) so MessageDrawable needs only ONE
     * canvas.drawPath() call per bubble instead of two.
     */
    public static boolean prepareTintedPaint(
            Paint outPaint,
            Matrix outMatrix,
            Drawable wallpaper,
            int viewportW,
            int viewportH,
            int topY,
            int alpha,
            int tintColor,
            float tintFraction,
            boolean isOut
    ) {
        if (outPaint == null || outMatrix == null || wallpaper == null || viewportW <= 0 || viewportH <= 0) {
            return false;
        }
        final WallpaperEntry entry = getOrBuildEntry(wallpaper, viewportW, viewportH);
        if (entry == null || entry.saturatedBitmap == null || entry.saturatedBitmap.isRecycled()) {
            return false;
        }
        final int clampedTintAlpha = Math.max(0, Math.min(255, Math.round(tintFraction * 255f)));
        final TintedSlot slot = isOut ? entry.outSlot : entry.inSlot;
        final BitmapShader shader = slot.getOrBuild(entry.saturatedBitmap, tintColor, clampedTintAlpha);
        return bindShader(outPaint, outMatrix, shader, viewportW, viewportH, topY, alpha);
    }

    private static boolean bindShader(
            Paint outPaint,
            Matrix outMatrix,
            BitmapShader shader,
            int viewportW,
            int viewportH,
            int topY,
            int alpha
    ) {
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

    private static long makeCacheKey(int drawableId, int contentSig, int viewportW, int viewportH) {
        long h = 1469598103934665603L;
        h = (h ^ drawableId) * 1099511628211L;
        h = (h ^ contentSig) * 1099511628211L;
        h = (h ^ viewportW) * 1099511628211L;
        h = (h ^ viewportH) * 1099511628211L;
        return h;
    }

    private static WallpaperEntry getOrBuildEntry(Drawable wallpaper, int viewportW, int viewportH) {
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

        final long cacheKey = makeCacheKey(drawableId, contentSig, viewportW, viewportH);
        final WallpaperEntry existing = ENTRY_CACHE.get(cacheKey);
        if (existing != null && existing.matches(drawableId, contentSig, viewportW, viewportH)) {
            return existing;
        }

        Bitmap swCopy = null;
        try {
            if (workBitmap == null || workBitmap.isRecycled()) {
                workBitmap = Bitmap.createBitmap(BLUR_SIZE, BLUR_SIZE, Bitmap.Config.ARGB_8888);
                workCanvas = new Canvas(workBitmap);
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

            workBitmap.eraseColor(Color.TRANSPARENT);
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

            // Apply 1.7x saturation boost into the entry's cached 64x64 bitmap
            Bitmap saturated = Bitmap.createBitmap(BLUR_SIZE, BLUR_SIZE, Bitmap.Config.ARGB_8888);
            Canvas satCanvas = new Canvas(saturated);
            satCanvas.drawBitmap(workBitmap, 0f, 0f, saturationPaint);

            WallpaperEntry entry = new WallpaperEntry(drawableId, contentSig, viewportW, viewportH, saturated);
            WallpaperEntry prev = ENTRY_CACHE.put(cacheKey, entry);
            if (prev != null && prev != entry) {
                prev.recycle();
            }
            return entry;
        } catch (Throwable ignore) {
            return null;
        } finally {
            if (swCopy != null && !swCopy.isRecycled()) {
                swCopy.recycle();
            }
        }
    }

    public static void clearCache() {
        // Drop references without calling recycle() so any BitmapShader still in flight on RenderThread never crashes.
        ENTRY_CACHE.clear();
        workCanvas = null;
        workBitmap = null;
    }
}
