package org.telegram.ui.Components.blur3.drawable;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.LruCache;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.LagramThermalController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Procedural Material V4 (Grafito Esculpido) — 100% code, zero PNG assets.
 * Evaluates the exact SDF relief formula from relief.py on GPU via AGSL RuntimeShader
 * (Android 13+ hardware Canvas) with an LRU-cached procedural Bitmap fallback (Android < 13
 * or software Canvas), and renders the 3 chat input icons as native vector Paths.
 */
public final class PearlV4 {
    public static final int CONTROL = 1, FIELD = 2, CLIP = 3, MIC = 4, STICKER = 5;

    public static final PearlV4 SHARED = new PearlV4();

    private static final int MAX_BITMAP_CACHE_BYTES = 2 * 1024 * 1024; // 2 MB byte-bounded cap
    private static final int MAX_FALLBACK_DIM = 192;

    private static final LruCache<Long, Bitmap> BITMAP_CACHE =
            new LruCache<Long, Bitmap>(MAX_BITMAP_CACHE_BYTES) {
                @Override
                protected int sizeOf(Long key, Bitmap value) {
                    return value != null ? Math.max(1, value.getByteCount()) : 1;
                }
            };

    public static void clearCache() {
        BITMAP_CACHE.evictAll();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && sharedGpuRenderer instanceof GpuRenderer) {
            ((GpuRenderer) sharedGpuRenderer).clearCache();
        }
    }

    private static final Path CLIP_PATH = buildClipPath();
    private static final Path MIC_PATH = buildMicPath();
    private static final Path STICKER_PATH = buildStickerPath();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private final RectF liquidBounds = new RectF();
    private final Path liquidFallbackPath = new Path();
    private final Paint liquidFallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static Object sharedGpuRenderer;
    private static Object sharedLiquidGpuRenderer;
    private static boolean liquidGpuFailed;
    private static Object sharedTripleLiquidGpuRenderer;
    private static boolean tripleLiquidGpuFailed;

    public PearlV4() {
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void icon(AssetManager assets, Canvas c, int type, boolean dark, int w, int h) {
        if (type < CLIP || type > STICKER || w <= 0 || h <= 0) {
            return;
        }
        final float minDim = Math.min(w, h);
        final float box = minDim * (type == STICKER ? (65f / 125f) : 1f);
        final float viewSize = (type == STICKER) ? 65f : 125f;
        final float scale = box / viewSize;

        final Path path;
        final float strokeWidth;
        final int color;
        if (type == CLIP) {
            path = CLIP_PATH;
            strokeWidth = 5.5f;
            color = dark ? 0xFFFAFAFA : 0xFF414744;
        } else if (type == MIC) {
            path = MIC_PATH;
            strokeWidth = 4.2f;
            color = dark ? 0xFFFAFAFA : 0xFF363C39;
        } else {
            path = STICKER_PATH;
            strokeWidth = 5.0f;
            color = dark ? 0xFFFAFAFA : 0xFF535955;
        }

        iconPaint.setColor(color);
        iconPaint.setStrokeWidth(strokeWidth);
        c.save();
        c.translate(w * 0.5f - box * 0.5f, h * 0.5f - box * 0.5f);
        c.scale(scale, scale);
        c.drawPath(path, iconPaint);
        c.restore();
    }

    public void draw(AssetManager assets, Canvas canvas, RectF body, float radius,
                     int role, boolean night, int alpha) {
        if (body == null || body.isEmpty() || alpha <= 0 || role == 0) {
            return;
        }
        final float w = body.width();
        final float h = body.height();
        final float small = Math.min(w, h);
        if (small < 1f) {
            return;
        }
        final float cap = Math.min(small * 0.5f, radius > 0f ? radius : small * 0.5f);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated()) {
            drawGpu(canvas, body, cap, night, alpha / 255f);
        } else {
            drawProceduralBitmap(canvas, body, cap, night, alpha);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void drawGpu(Canvas canvas, RectF body, float radius, boolean night, float alpha) {
        if (sharedGpuRenderer == null) {
            sharedGpuRenderer = new GpuRenderer();
        }
        ((GpuRenderer) sharedGpuRenderer).draw(canvas, body, radius, night, alpha);
    }

    /**
     * Smoothstep crossfade envelope for liquid-fusion transitions.
     * Ramps to full 1.0 within the outer 7% edges so 86% of the morph runs in a single GPU pass
     * with zero double-layer opacity dip or duplicate drop shadow.
     */
    public static float liquidCrossfade(float progress) {
        if (progress <= 0.002f || progress >= 0.998f) {
            return 0f;
        }
        final float fadeIn = Math.min(1f, progress / 0.07f);
        final float fadeOut = Math.min(1f, (1f - progress) / 0.07f);
        final float u = Math.max(0f, Math.min(fadeIn, fadeOut));
        return u * u * (3f - 2f * u);
    }

    /**
     * Asymmetric viscous surface-tension metaball radius (kMeta), dynamically adapted to the
     * actual pixel gap between pill edges so the bridge stretches organically and snaps cleanly.
     */
    public static float liquidNeckK(float progress, float maxK, float gapPx) {
        if (progress <= 0.002f || progress >= 0.998f || maxK <= 0.01f) {
            return 0f;
        }
        final float t = Math.max(0f, Math.min(1f, progress));
        final float skewed = (float) Math.pow(t, 0.88);
        final float bell = (float) Math.sin(Math.PI * skewed);
        if (bell <= 0.001f) {
            return 0f;
        }
        final float baseK = maxK * (float) Math.pow(bell, 0.46);
        if (gapPx <= 0f) {
            return baseK;
        }
        final float gapNorm = gapPx / Math.max(maxK * 4.0f, 1f);
        final float gapScale = Math.max(0.60f, Math.min(1f, 1.44f - gapNorm));
        return baseK * gapScale;
    }

    /**
     * Renders a single-pass liquid metaball fusion bridge between the chat input pill and
     * the right Send/Audio circle using the exact PearlV4 sculpted Grafito/Perla material.
     * Vertically clamped to pillBody.top..pillBody.bottom so the fused capsule never bulges.
     */
    public void drawLiquidSendBridge(Canvas canvas, RectF pillBody, float pillRadius,
                                     float circleCx, float circleCy, float circleR,
                                     float kMeta, boolean night, float alpha) {
        if (pillBody == null || pillBody.isEmpty() || alpha <= 0.001f || circleR < 1f) {
            return;
        }
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha));
        final float cap = Math.min(Math.min(pillBody.width(), pillBody.height()) * 0.5f,
                pillRadius > 0f ? pillRadius : pillBody.height() * 0.5f);
        if (!liquidGpuFailed && !LagramThermalController.isHot() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated()) {
            try {
                drawLiquidGpu(canvas, pillBody, cap, circleCx, circleCy, circleR, kMeta, night, clampedAlpha);
                return;
            } catch (Throwable ignored) {
                liquidGpuFailed = true;
            }
        }
        drawLiquidFallback(canvas, pillBody, cap, circleCx, circleCy, circleR, kMeta, night, clampedAlpha);
    }

    /**
     * Renders a vertical liquid metaball fusion bridge (e.g. voice/video record lock pill detaching
     * from or merging back into the mic circle) using the exact PearlV4 sculpted material.
     * Horizontally clamped so the stretched droplet never bulges sideways.
     */
    public void drawLiquidVerticalBridge(Canvas canvas, RectF pillBody, float pillRadius,
                                         float circleCx, float circleCy, float circleR,
                                         float kMeta, boolean night, float alpha) {
        if (pillBody == null || pillBody.isEmpty() || alpha <= 0.001f || circleR < 1f) {
            return;
        }
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha));
        final float cap = Math.min(Math.min(pillBody.width(), pillBody.height()) * 0.5f,
                pillRadius > 0f ? pillRadius : pillBody.width() * 0.5f);
        if (!liquidGpuFailed && !LagramThermalController.isHot() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated()) {
            try {
                drawLiquidGpu(canvas, pillBody, cap, circleCx, circleCy, circleR, circleR, circleR, kMeta, night, clampedAlpha, true);
                return;
            } catch (Throwable ignored) {
                liquidGpuFailed = true;
            }
        }
        drawLiquidVerticalFallback(canvas, pillBody, cap, circleCx, circleCy, circleR, circleR, circleR, kMeta, night, clampedAlpha);
    }

    /**
     * Renders a single-pass vertical liquid metaball fusion bridge between any top header capsule
     * (single 3-dot circle, separated avatar circle, or wide 2-button pill like Call + 3-dots / Call + Avatar)
     * and an expanding option card below it — zero seam, zero double-drawing.
     */
    public void drawLiquidCapsuleVerticalBridge(Canvas canvas, RectF cardBody, float cardRadius,
                                                RectF anchorCapsule, float anchorRadius,
                                                float kMeta, boolean night, float alpha) {
        if (cardBody == null || cardBody.isEmpty() || anchorCapsule == null || anchorCapsule.isEmpty() || alpha <= 0.001f) {
            return;
        }
        final float anchorHx = anchorCapsule.width() * 0.5f;
        final float anchorHy = anchorCapsule.height() * 0.5f;
        if (anchorHx < 1f || anchorHy < 1f) {
            return;
        }
        final float anchorR = Math.min(Math.min(anchorHx, anchorHy), anchorRadius > 0f ? anchorRadius : anchorHy);
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha));
        final float cap = Math.min(Math.min(cardBody.width(), cardBody.height()) * 0.5f,
                cardRadius > 0f ? cardRadius : cardBody.width() * 0.5f);
        final float ax = anchorCapsule.centerX();
        final float ay = anchorCapsule.centerY();
        if (!liquidGpuFailed && !LagramThermalController.isHot() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated()) {
            try {
                drawLiquidGpu(canvas, cardBody, cap, ax, ay, anchorR, anchorHx, anchorHy, kMeta, night, clampedAlpha, true);
                return;
            } catch (Throwable ignored) {
                liquidGpuFailed = true;
            }
        }
        drawLiquidVerticalFallback(canvas, cardBody, cap, ax, ay, anchorR, anchorHx, anchorHy, kMeta, night, clampedAlpha);
    }

    /**
     * Renders a single-pass liquid metaball fusion across up to three horizontal header pills
     * (Back + Center + Menu) during search or selection transitions.
     */
    public void drawLiquidTripleBridge(Canvas canvas, RectF leftPill, RectF centerPill, RectF rightPill,
                                       float radius, float kMeta, boolean night, float alpha) {
        if (alpha <= 0.001f) {
            return;
        }
        final boolean hasL = leftPill != null && !leftPill.isEmpty();
        final boolean hasC = centerPill != null && !centerPill.isEmpty();
        final boolean hasR = rightPill != null && !rightPill.isEmpty();
        if (!hasL && !hasC && !hasR) {
            return;
        }
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha));
        final RectF ref = hasC ? centerPill : (hasL ? leftPill : rightPill);
        final float cap = Math.max(1f, Math.min(ref.height() * 0.5f, radius > 0f ? radius : ref.height() * 0.5f));
        if (!tripleLiquidGpuFailed && !LagramThermalController.isHot() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated()) {
            try {
                drawLiquidTripleGpu(canvas, hasL ? leftPill : null, hasC ? centerPill : null, hasR ? rightPill : null,
                        cap, kMeta, night, clampedAlpha);
                return;
            } catch (Throwable ignored) {
                tripleLiquidGpuFailed = true;
            }
        }
        drawLiquidTripleFallback(canvas, hasL ? leftPill : null, hasC ? centerPill : null, hasR ? rightPill : null,
                cap, night, clampedAlpha);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void drawLiquidGpu(Canvas canvas, RectF pillBody, float pillRadius,
                               float circleCx, float circleCy, float circleR,
                               float kMeta, boolean night, float alpha) {
        drawLiquidGpu(canvas, pillBody, pillRadius, circleCx, circleCy, circleR, circleR, circleR, kMeta, night, alpha, false);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void drawLiquidGpu(Canvas canvas, RectF pillBody, float pillRadius,
                               float rightCx, float rightCy, float rightR, float rightHx, float rightHy,
                               float kMeta, boolean night, float alpha, boolean vertical) {
        if (sharedLiquidGpuRenderer == null) {
            sharedLiquidGpuRenderer = new LiquidGpuRenderer();
        }
        final float shPad = 14f;
        liquidBounds.set(
                Math.min(pillBody.left, rightCx - rightHx) - shPad,
                Math.min(pillBody.top, rightCy - rightHy) - 6f,
                Math.max(pillBody.right, rightCx + rightHx) + shPad,
                Math.max(pillBody.bottom, rightCy + rightHy) + shPad + 4f
        );
        ((LiquidGpuRenderer) sharedLiquidGpuRenderer).draw(
                canvas, liquidBounds, pillBody, pillRadius,
                rightCx, rightCy, rightR, rightHx, rightHy, kMeta, night, alpha, vertical
        );
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void drawLiquidTripleGpu(Canvas canvas, RectF leftPill, RectF centerPill, RectF rightPill,
                                     float radius, float kMeta, boolean night, float alpha) {
        if (sharedTripleLiquidGpuRenderer == null) {
            sharedTripleLiquidGpuRenderer = new TripleLiquidGpuRenderer();
        }
        float minL = Float.POSITIVE_INFINITY, minT = Float.POSITIVE_INFINITY;
        float maxR = Float.NEGATIVE_INFINITY, maxB = Float.NEGATIVE_INFINITY;
        if (leftPill != null) {
            minL = Math.min(minL, leftPill.left); minT = Math.min(minT, leftPill.top);
            maxR = Math.max(maxR, leftPill.right); maxB = Math.max(maxB, leftPill.bottom);
        }
        if (centerPill != null) {
            minL = Math.min(minL, centerPill.left); minT = Math.min(minT, centerPill.top);
            maxR = Math.max(maxR, centerPill.right); maxB = Math.max(maxB, centerPill.bottom);
        }
        if (rightPill != null) {
            minL = Math.min(minL, rightPill.left); minT = Math.min(minT, rightPill.top);
            maxR = Math.max(maxR, rightPill.right); maxB = Math.max(maxB, rightPill.bottom);
        }
        final float shPad = 14f;
        liquidBounds.set(minL - shPad, minT - 6f, maxR + shPad, maxB + shPad + 4f);
        ((TripleLiquidGpuRenderer) sharedTripleLiquidGpuRenderer).draw(
                canvas, liquidBounds, leftPill, centerPill, rightPill, radius, kMeta, night, alpha
        );
    }

    private void drawLiquidFallback(Canvas canvas, RectF pillBody, float pillRadius,
                                    float circleCx, float circleCy, float circleR,
                                    float kMeta, boolean night, float alpha) {
        liquidFallbackPaint.setStyle(Paint.Style.FILL);
        final int baseColor = night ? 0xFF424245 : 0xFFF0F1F4;
        final int baseAlpha = night ? 188 : 178;
        liquidFallbackPaint.setColor(baseColor);
        liquidFallbackPaint.setAlpha(Math.round(baseAlpha * alpha));

        liquidFallbackPath.rewind();
        liquidFallbackPath.addRoundRect(pillBody, pillRadius, pillRadius, Path.Direction.CW);
        liquidFallbackPath.addCircle(circleCx, circleCy, circleR, Path.Direction.CW);
        if (kMeta > 0.5f && circleCx - circleR > pillBody.right - pillRadius) {
            final float leftX = Math.max(pillBody.left + pillRadius, pillBody.right - pillRadius * 0.6f);
            final float rightX = Math.min(circleCx, circleCx - circleR * 0.2f);
            final float midX = 0.5f * (leftX + rightX);
            final float pinch = Math.max(0f, (rightX - leftX) * 0.18f);
            final float topY = Math.max(pillBody.top, circleCy - circleR);
            final float botY = Math.min(pillBody.bottom, circleCy + circleR);
            liquidFallbackPath.moveTo(leftX, topY);
            liquidFallbackPath.quadTo(midX, topY + pinch, rightX, topY);
            liquidFallbackPath.lineTo(rightX, botY);
            liquidFallbackPath.quadTo(midX, botY - pinch, leftX, botY);
            liquidFallbackPath.close();
        }
        canvas.drawPath(liquidFallbackPath, liquidFallbackPaint);
    }

    private void drawLiquidVerticalFallback(Canvas canvas, RectF pillBody, float pillRadius,
                                            float rightCx, float rightCy, float rightR, float rightHx, float rightHy,
                                            float kMeta, boolean night, float alpha) {
        liquidFallbackPaint.setStyle(Paint.Style.FILL);
        final int baseColor = night ? 0xFF424245 : 0xFFF0F1F4;
        final int baseAlpha = night ? 188 : 178;
        liquidFallbackPaint.setColor(baseColor);
        liquidFallbackPaint.setAlpha(Math.round(baseAlpha * alpha));

        liquidFallbackPath.rewind();
        liquidFallbackPath.addRoundRect(pillBody, pillRadius, pillRadius, Path.Direction.CW);
        liquidFallbackPath.addRoundRect(
                rightCx - rightHx, rightCy - rightHy, rightCx + rightHx, rightCy + rightHy,
                rightR, rightR, Path.Direction.CW);
        if (kMeta > 0.5f) {
            final float leftX = Math.max(pillBody.left, rightCx - rightHx);
            final float rightX = Math.min(pillBody.right, rightCx + rightHx);
            if (rightX > leftX + 2f) {
                if (rightCy - rightHy > pillBody.bottom - pillRadius) {
                    // Anchor below pillBody (e.g. voice record lock)
                    final float topY = Math.max(pillBody.top + pillRadius, pillBody.bottom - pillRadius * 0.6f);
                    final float botY = Math.min(rightCy, rightCy - rightHy * 0.2f);
                    final float midY = 0.5f * (topY + botY);
                    final float pinch = Math.max(0f, (botY - topY) * 0.18f);
                    liquidFallbackPath.moveTo(leftX, topY);
                    liquidFallbackPath.quadTo(leftX + pinch, midY, leftX, botY);
                    liquidFallbackPath.lineTo(rightX, botY);
                    liquidFallbackPath.quadTo(rightX - pinch, midY, rightX, topY);
                    liquidFallbackPath.close();
                } else if (pillBody.top > rightCy + rightHy - pillRadius) {
                    // Anchor above pillBody (e.g. 3-dot / avatar / 2-button header capsule to menu card)
                    final float topY = Math.max(rightCy, rightCy + rightHy * 0.2f);
                    final float botY = Math.min(pillBody.bottom - pillRadius, pillBody.top + pillRadius * 0.6f);
                    final float midY = 0.5f * (topY + botY);
                    final float pinch = Math.max(0f, (botY - topY) * 0.18f);
                    liquidFallbackPath.moveTo(leftX, topY);
                    liquidFallbackPath.quadTo(leftX + pinch, midY, leftX, botY);
                    liquidFallbackPath.lineTo(rightX, botY);
                    liquidFallbackPath.quadTo(rightX - pinch, midY, rightX, topY);
                    liquidFallbackPath.close();
                }
            }
        }
        canvas.drawPath(liquidFallbackPath, liquidFallbackPaint);
    }

    private void drawLiquidTripleFallback(Canvas canvas, RectF leftPill, RectF centerPill, RectF rightPill,
                                          float radius, boolean night, float alpha) {
        liquidFallbackPaint.setStyle(Paint.Style.FILL);
        final int baseColor = night ? 0xFF424245 : 0xFFF0F1F4;
        final int baseAlpha = night ? 188 : 178;
        liquidFallbackPaint.setColor(baseColor);
        liquidFallbackPaint.setAlpha(Math.round(baseAlpha * alpha));

        liquidFallbackPath.rewind();
        if (leftPill != null) {
            liquidFallbackPath.addRoundRect(leftPill, radius, radius, Path.Direction.CW);
        }
        if (centerPill != null) {
            liquidFallbackPath.addRoundRect(centerPill, radius, radius, Path.Direction.CW);
        }
        if (rightPill != null) {
            liquidFallbackPath.addRoundRect(rightPill, radius, radius, Path.Direction.CW);
        }
        canvas.drawPath(liquidFallbackPath, liquidFallbackPaint);
    }

    private void drawProceduralBitmap(Canvas canvas, RectF body, float radius, boolean night, int alpha) {
        final float w = body.width();
        final float h = body.height();
        final float maxDim = Math.max(w, h);
        final float scale = maxDim > MAX_FALLBACK_DIM ? (MAX_FALLBACK_DIM / maxDim) : 1f;
        final int bw = Math.max(4, (Math.round(w * scale) + 3) & ~3);
        final int bh = Math.max(4, (Math.round(h * scale) + 3) & ~3);
        final int br = Math.max(1, Math.min(Math.min(bw, bh) / 2, Math.round(radius * scale)));
        final Bitmap bmp = getOrCreateBitmap(bw, bh, br, night);
        paint.setAlpha(alpha);
        dst.set(body);
        canvas.drawBitmap(bmp, null, dst, paint);
    }

    private static Bitmap getOrCreateBitmap(int w, int h, int r, boolean night) {
        final long key = (((long) w) << 33) | (((long) h) << 17) | (((long) r) << 1) | (night ? 1L : 0L);
        Bitmap cached = BITMAP_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        final Bitmap rendered = renderProceduralSurface(w, h, r, night);
        BITMAP_CACHE.put(key, rendered);
        return rendered;
    }

    /** Exact Java port of referencia/relief.py for API < 33 and software Canvas. */
    private static Bitmap renderProceduralSurface(int w, int h, int rInt, boolean night) {
        final int[] pixels = new int[w * h];
        final float fw = w;
        final float fh = h;
        final float r = Math.max(1f, Math.min(Math.min(fw, fh) * 0.5f, rInt));
        final float halfW = fw * 0.5f;
        final float halfH = fh * 0.5f;
        final float bx = Math.max(0f, halfW - r);
        final float by = Math.max(0f, halfH - r);
        final float invRef = 62.5f / r;
        final float invHalfW = 1f / Math.max(halfW, 1f);

        for (int py = 0; py < h; py++) {
            final float y = (py + 0.5f) - halfH;
            final float absY = Math.abs(y);
            final float dy = Math.max(0f, absY - by);
            final float ySigned = y < 0f ? -dy : dy;
            final float t = Math.max(0f, Math.min(1f, (y + halfH) / fh));
            final int row = py * w;
            for (int px = 0; px < w; px++) {
                final float x = (px + 0.5f) - halfW;
                final float dx = Math.max(0f, Math.abs(x) - bx);
                final float rDist = (float) Math.hypot(dx, dy);
                final float coverage = Math.max(0f, Math.min(1f, 0.5f + (r - rDist)));
                if (coverage <= 0f) {
                    continue;
                }
                final float depth = Math.max(0f, r - rDist) * invRef;
                final float rSafe = Math.max(rDist, 0.01f);
                final float rr, gg, bb, a;
                if (!night) {
                    final float top = Math.max(0f, Math.min(1f, -ySigned / rSafe));
                    final float xNorm = Math.max(-1f, Math.min(1f, x * invHalfW));
                    final float bias = 1f - 0.37f * xNorm;
                    final float dSpec1 = (depth - 3.2f) / 3.2f;
                    final float dSpec2 = (depth - 6.0f) / 11.0f;
                    final float spec = (top > 0f ? (float) Math.pow(top, 1.75) : 0f) * bias
                            * (0.72f * (float) Math.exp(-dSpec1 * dSpec1)
                            + 0.28f * (float) Math.exp(-dSpec2 * dSpec2));
                    final float dEdge = depth / 1.5f;
                    final float edgeGauss = (float) Math.exp(-dEdge * dEdge);
                    final float outerRim = 24f * edgeGauss * (0.62f + 0.38f * (1f - top));
                    final float dBot = (depth - 2.0f) / 9.5f;
                    final float bottomBevel = 8f * (float) Math.exp(-dBot * dBot) * (1f - top);
                    final float level = 246f - 7f * t - 3f * t * t
                            + 20f * spec - bottomBevel - outerRim;
                    rr = level - 0.8f;
                    gg = level;
                    bb = level + 1.5f;
                    a = 0.54f + 0.20f * Math.min(1f, spec) + 0.04f * t + 0.14f * edgeGauss;
                } else {
                    final float top = Math.max(0f, Math.min(1f, -ySigned / rSafe));
                    final float xNorm = Math.max(-1f, Math.min(1f, x * invHalfW));
                    final float bias = 1f - 0.37f * xNorm;
                    final float d1 = depth / 2.35f;
                    final float d2 = depth / 9.4f;
                    final float spec = (top > 0f ? (float) Math.pow(top, 1.85) : 0f) * bias
                            * (0.73f * (float) Math.exp(-d1 * d1)
                            + 0.27f * (float) Math.exp(-d2 * d2));
                    final float d3 = depth / 9f;
                    final float level = 76f - 12f * t - 4f * t * t
                            + 76f * spec - 6f * (float) Math.exp(-d3 * d3) * (1f - top);
                    rr = level;
                    gg = level;
                    bb = level + 1.3f;
                    a = 0.625f + 0.155f * Math.min(1f, spec) + 0.075f * t;
                }
                final float aClamped = Math.max(0f, Math.min(1f, a));
                final float outA;
                final float rgbScale;
                if (night) {
                    outA = aClamped + 0.12f * (1f - aClamped);
                    rgbScale = outA > 0f ? (aClamped / outA) : 0f;
                } else {
                    outA = aClamped;
                    rgbScale = 1f;
                }
                final int ia = clamp255(255f * coverage * outA);
                final int ir = clamp255(rr * rgbScale);
                final int ig = clamp255(gg * rgbScale);
                final int ib = clamp255(bb * rgbScale);
                pixels[row + px] = (ia << 24) | (ir << 16) | (ig << 8) | ib;
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
    }

    private static int clamp255(float v) {
        if (v <= 0f) return 0;
        if (v >= 255f) return 255;
        return Math.round(v);
    }

    private static Path buildClipPath() {
        final Path p = new Path();
        p.moveTo(34f, 52f);
        p.lineTo(52f, 34f);
        p.cubicTo(76f, 11f, 107f, 43f, 85f, 66f);
        p.lineTo(58f, 92f);
        p.cubicTo(45f, 105f, 23f, 84f, 40f, 68f);
        p.lineTo(61f, 47f);
        p.cubicTo(70f, 38f, 83f, 50f, 74f, 59f);
        p.lineTo(55f, 77f);
        return p;
    }

    private static Path buildMicPath() {
        final Path p = new Path();
        p.addRoundRect(51f, 33f, 73f, 76f, 11f, 11f, Path.Direction.CW);
        p.addArc(41f, 42f, 83f, 84f, 180f, -180f);
        p.moveTo(62f, 84f);
        p.lineTo(62f, 93f);
        return p;
    }

    private static Path buildStickerPath() {
        final Path p = new Path();
        p.moveTo(33f, 5f);
        p.cubicTo(16f, 6f, 5f, 18f, 5f, 32f);
        p.arcTo(4.957f, 7.457f, 57.043f, 59.543f, -176.70f, -180.0f, false);
        p.quadTo(54f, 25f, 45f, 16f);
        p.quadTo(39f, 9f, 33f, 5f);
        p.close();
        p.moveTo(33f, 6f);
        p.quadTo(36f, 31f, 56f, 35f);
        return p;
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static final class GpuRenderer {
        private static final String AGSL =
                "uniform float4 uParams;\n" +
                "half4 main(float2 fragCoord) {\n" +
                "    float w = max(uParams.x, 1.0);\n" +
                "    float h = max(uParams.y, 1.0);\n" +
                "    float r = clamp(uParams.z, 1.0, min(w, h) * 0.5);\n" +
                "    float uAlpha = abs(uParams.w);\n" +
                "    bool isNight = uParams.w > 0.0;\n" +
                "    float2 p = fragCoord - float2(w, h) * 0.5;\n" +
                "    float bx = max(0.0, w * 0.5 - r);\n" +
                "    float by = max(0.0, h * 0.5 - r);\n" +
                "    float dx = max(0.0, abs(p.x) - bx);\n" +
                "    float dy = max(0.0, abs(p.y) - by);\n" +
                "    float rDist = length(float2(dx, dy));\n" +
                "    float coverage = clamp(0.5 + (r - rDist), 0.0, 1.0);\n" +
                "    if (coverage <= 0.0) {\n" +
                "        return half4(0.0);\n" +
                "    }\n" +
                "    float invRef = 62.5 / r;\n" +
                "    float depth = max(0.0, r - rDist) * invRef;\n" +
                "    float ySigned = (p.y < 0.0 ? -dy : dy);\n" +
                "    float rSafe = max(rDist, 0.01);\n" +
                "    float3 rgb;\n" +
                "    float a;\n" +
                "    if (!isNight) {\n" +
                "        float top = clamp(-ySigned / rSafe, 0.0, 1.0);\n" +
                "        float bias = 1.0 - 0.37 * clamp(p.x / max(w * 0.5, 1.0), -1.0, 1.0);\n" +
                "        float dSpec1 = (depth - 3.2) / 3.2;\n" +
                "        float dSpec2 = (depth - 6.0) / 11.0;\n" +
                "        float spec = (top > 0.0 ? pow(top, 1.75) : 0.0) * bias * (0.72 * exp(-dSpec1 * dSpec1) + 0.28 * exp(-dSpec2 * dSpec2));\n" +
                "        float dEdge = depth / 1.5;\n" +
                "        float edgeGauss = exp(-dEdge * dEdge);\n" +
                "        float outerRim = 24.0 * edgeGauss * (0.62 + 0.38 * (1.0 - top));\n" +
                "        float t = clamp((p.y + h * 0.5) / h, 0.0, 1.0);\n" +
                "        float dBot = (depth - 2.0) / 9.5;\n" +
                "        float bottomBevel = 8.0 * exp(-dBot * dBot) * (1.0 - top);\n" +
                "        float level = 246.0 - 7.0 * t - 3.0 * t * t + 20.0 * spec - bottomBevel - outerRim;\n" +
                "        rgb = clamp(float3(level - 0.8, level, level + 1.5) / 255.0, 0.0, 1.0);\n" +
                "        a = clamp(0.54 + 0.20 * min(1.0, spec) + 0.04 * t + 0.14 * edgeGauss, 0.0, 1.0);\n" +
                "    } else {\n" +
                "        float top = clamp(-ySigned / rSafe, 0.0, 1.0);\n" +
                "        float bias = 1.0 - 0.37 * clamp(p.x / max(w * 0.5, 1.0), -1.0, 1.0);\n" +
                "        float d1 = depth / 2.35;\n" +
                "        float d2 = depth / 9.4;\n" +
                "        float spec = (top > 0.0 ? pow(top, 1.85) : 0.0) * bias * (0.73 * exp(-d1 * d1) + 0.27 * exp(-d2 * d2));\n" +
                "        float t = clamp((p.y + h * 0.5) / h, 0.0, 1.0);\n" +
                "        float d3 = depth / 9.0;\n" +
                "        float level = 76.0 - 12.0 * t - 4.0 * t * t + 76.0 * spec - 6.0 * exp(-d3 * d3) * (1.0 - top);\n" +
                "        rgb = clamp(float3(level, level, level + 1.3) / 255.0, 0.0, 1.0);\n" +
                "        a = clamp(0.625 + 0.155 * min(1.0, spec) + 0.075 * t, 0.0, 1.0);\n" +
                "    }\n" +
                "    float a2 = coverage * a * uAlpha;\n" +
                "    float outA = isNight ? (a2 + 0.12 * coverage * uAlpha * (1.0 - a2)) : a2;\n" +
                "    return half4(half3(rgb * a2), half(outA));\n" +
                "}\n";

        private static final int MAX_CACHED_NODES = 24;
        private final RuntimeShader shader = new RuntimeShader(AGSL);
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final LinkedHashMap<Long, RenderNode> nodeCache =
                new LinkedHashMap<Long, RenderNode>(MAX_CACHED_NODES + 1, 0.75f, true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<Long, RenderNode> eldest) {
                        if (size() > MAX_CACHED_NODES) {
                            RenderNode old = eldest.getValue();
                            if (old != null) {
                                old.discardDisplayList();
                            }
                            return true;
                        }
                        return false;
                    }
                };

        GpuRenderer() {
            shaderPaint.setShader(shader);
        }

        void clearCache() {
            for (RenderNode node : nodeCache.values()) {
                if (node != null) {
                    node.discardDisplayList();
                }
            }
            nodeCache.clear();
        }

        void draw(Canvas canvas, RectF body, float radius, boolean night, float alpha) {
            final float w = body.width();
            final float h = body.height();
            final int iw = Math.round(w);
            final int ih = Math.round(h);
            final int ir = Math.max(1, Math.round(radius));
            if (alpha >= 0.999f && iw >= 8 && ih >= 8 && iw <= 1600 && ih <= 400) {
                final long key = ((night ? 1L : 0L) << 48)
                        | ((iw & 0xFFFFL) << 32)
                        | ((ih & 0xFFFFL) << 16)
                        | (ir & 0xFFFFL);
                RenderNode node = nodeCache.get(key);
                if (node == null || !node.hasDisplayList()) {
                    if (node == null) {
                        node = new RenderNode("PearlV4Pill");
                        node.setUseCompositingLayer(true, null);
                        nodeCache.put(key, node);
                    }
                    node.setPosition(0, 0, iw, ih);
                    shader.setFloatUniform("uParams", (float) iw, (float) ih, (float) ir, night ? 1f : -1f);
                    RecordingCanvas rc = node.beginRecording(iw, ih);
                    try {
                        rc.drawRect(0f, 0f, iw, ih, shaderPaint);
                    } finally {
                        node.endRecording();
                    }
                }
                canvas.save();
                canvas.translate(body.left, body.top);
                canvas.drawRenderNode(node);
                canvas.restore();
                return;
            }
            shader.setFloatUniform("uParams", w, h, radius, night ? alpha : -alpha);
            canvas.save();
            canvas.translate(body.left, body.top);
            canvas.drawRect(0f, 0f, w, h, shaderPaint);
            canvas.restore();
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static final class LiquidGpuRenderer {
        private static final String AGSL =
                "uniform float4 uPill;\n" +
                "uniform float4 uRight;\n" +
                "uniform float2 uRightHalf;\n" +
                "uniform float4 uParams;\n" +
                "float sdRoundedBox(float2 p, float2 c, float2 b, float r) {\n" +
                "    float2 q = abs(p - c) - b + float2(r);\n" +
                "    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n" +
                "}\n" +
                "float smin(float a, float b, float k) {\n" +
                "    if (k <= 0.001) return min(a, b);\n" +
                "    float ke = k * 1.45;\n" +
                "    float h = max(ke - abs(a - b), 0.0) / ke;\n" +
                "    return min(a, b) - h * h * h * ke * (1.0 / 6.0);\n" +
                "}\n" +
                "float smax(float a, float b, float k) {\n" +
                "    if (k <= 0.001) return max(a, b);\n" +
                "    float h = max(k - abs(a - b), 0.0) / k;\n" +
                "    return max(a, b) + h * h * h * k * (1.0 / 6.0);\n" +
                "}\n" +
                "float2 mapLiquidWithNeck(float2 p) {\n" +
                "    float cap = abs(uRight.w);\n" +
                "    float dPill = sdRoundedBox(p, uPill.xy, uPill.zw, cap);\n" +
                "    float dRight = sdRoundedBox(p, uRight.xy, uRightHalf, uRight.z);\n" +
                "    float k = uParams.x;\n" +
                "    float dRaw = smin(dPill, dRight, k);\n" +
                "    float neck = k > 0.001 ? clamp(1.0 - abs(dPill - dRight) / (k * 1.45), 0.0, 1.0) : 0.0;\n" +
                "    float kc = min(4.2, k * 0.24) * neck * neck;\n" +
                "    float minX = min(uPill.x - uPill.z, uRight.x - uRightHalf.x);\n" +
                "    float maxX = max(uPill.x + uPill.z, uRight.x + uRightHalf.x);\n" +
                "    float dClamp = uRight.w >= 0.0 ? (abs(p.y - uPill.y) - uPill.w) : max(minX - p.x, p.x - maxX);\n" +
                "    return float2(smax(dRaw, dClamp, kc), neck);\n" +
                "}\n" +
                "float mapLiquid(float2 p) {\n" +
                "    return mapLiquidWithNeck(p).x;\n" +
                "}\n" +
                "half4 main(float2 fragCoord) {\n" +
                "    float2 m = mapLiquidWithNeck(fragCoord);\n" +
                "    float d = m.x;\n" +
                "    float neck = m.y;\n" +
                "    float uAlpha = abs(uParams.y);\n" +
                "    bool isNight = uParams.y > 0.0;\n" +
                "    float coverage = clamp(0.5 - d, 0.0, 1.0);\n" +
                "    if (coverage <= 0.0) {\n" +
                "        if (d > 14.0) {\n" +
                "            return half4(0.0);\n" +
                "        }\n" +
                "        float sDy = isNight ? 5.0 : 3.0;\n" +
                "        float sSig = isNight ? 4.4 : 3.8;\n" +
                "        float ds = max(0.0, mapLiquid(fragCoord - float2(0.0, sDy)));\n" +
                "        float sh = exp(-(ds * ds) / (2.0 * sSig * sSig));\n" +
                "        float sa = sh * (isNight ? 0.34 : 0.095) * uAlpha;\n" +
                "        float3 sRgb = isNight ? float3(0.0) : float3(0.137, 0.216, 0.157);\n" +
                "        return half4(half3(sRgb * sa), half(sa));\n" +
                "    }\n" +
                "    float r = max(abs(uRight.w), 1.0);\n" +
                "    float invRef = 62.5 / r;\n" +
                "    float depth = max(0.0, -d) * invRef;\n" +
                "    float t = uRight.w >= 0.0 ? clamp((fragCoord.y - (uPill.y - uPill.w)) / max(2.0 * uPill.w, 1.0), 0.0, 1.0) : clamp(fragCoord.y / max(uParams.w, 1.0), 0.0, 1.0);\n" +
                "    if (depth > 26.0) {\n" +
                "        float level = isNight ? (76.0 - 12.0 * t - 4.0 * t * t) : (246.0 - 7.0 * t - 3.0 * t * t);\n" +
                "        float3 rgb = isNight ? clamp(float3(level, level, level + 1.3) / 255.0, 0.0, 1.0) : clamp(float3(level - 0.8, level, level + 1.5) / 255.0, 0.0, 1.0);\n" +
                "        float a = isNight ? clamp(0.625 + 0.075 * t, 0.0, 1.0) : clamp(0.54 + 0.04 * t, 0.0, 1.0);\n" +
                "        float a2 = coverage * a * uAlpha;\n" +
                "        float outA = isNight ? (a2 + 0.12 * coverage * uAlpha * (1.0 - a2)) : a2;\n" +
                "        return half4(half3(rgb * a2), half(outA));\n" +
                "    }\n" +
                "    float eps = 0.75;\n" +
                "    float2 grad = float2(\n" +
                "        mapLiquid(fragCoord + float2(eps, 0.0)) - d,\n" +
                "        mapLiquid(fragCoord + float2(0.0, eps)) - d\n" +
                "    );\n" +
                "    float2 n = normalize(grad + float2(1e-5));\n" +
                "    float top = clamp(-n.y, 0.0, 1.0);\n" +
                "    float w = max(uParams.z, 1.0);\n" +
                "    float xNorm = clamp((fragCoord.x - w * 0.5) / max(w * 0.5, 1.0), -1.0, 1.0);\n" +
                "    float bias = 1.0 - 0.37 * xNorm;\n" +
                "    float neckGlint = neck * neck * exp(-(depth * depth) / 18.0) * clamp(uParams.x / 14.0, 0.0, 1.0);\n" +
                "    float3 rgb;\n" +
                "    float a;\n" +
                "    if (!isNight) {\n" +
                "        float dSpec1 = (depth - 3.2) / 3.2;\n" +
                "        float dSpec2 = (depth - 6.0) / 11.0;\n" +
                "        float spec = (top > 0.0 ? pow(top, 1.75) : 0.0) * bias * (0.72 * exp(-dSpec1 * dSpec1) + 0.28 * exp(-dSpec2 * dSpec2));\n" +
                "        float dEdge = depth / 1.5;\n" +
                "        float edgeGauss = exp(-dEdge * dEdge);\n" +
                "        float outerRim = 24.0 * edgeGauss * (0.62 + 0.38 * (1.0 - top));\n" +
                "        float dBot = (depth - 2.0) / 9.5;\n" +
                "        float bottomBevel = 8.0 * exp(-dBot * dBot) * (1.0 - top);\n" +
                "        float level = 246.0 - 7.0 * t - 3.0 * t * t + 20.0 * spec + 11.0 * neckGlint - bottomBevel - outerRim;\n" +
                "        rgb = clamp(float3(level - 0.8, level, level + 1.5) / 255.0, 0.0, 1.0);\n" +
                "        a = clamp(0.54 + 0.20 * min(1.0, spec) + 0.04 * t + 0.14 * edgeGauss + 0.05 * neckGlint, 0.0, 1.0);\n" +
                "    } else {\n" +
                "        float d1 = depth / 2.35;\n" +
                "        float d2 = depth / 9.4;\n" +
                "        float spec = (top > 0.0 ? pow(top, 1.85) : 0.0) * bias * (0.73 * exp(-d1 * d1) + 0.27 * exp(-d2 * d2));\n" +
                "        float d3 = depth / 9.0;\n" +
                "        float level = 76.0 - 12.0 * t - 4.0 * t * t + 76.0 * spec + 26.0 * neckGlint * (0.45 + 0.55 * top) - 6.0 * exp(-d3 * d3) * (1.0 - top);\n" +
                "        rgb = clamp(float3(level, level, level + 1.3) / 255.0, 0.0, 1.0);\n" +
                "        a = clamp(0.625 + 0.155 * min(1.0, spec) + 0.075 * t + 0.06 * neckGlint, 0.0, 1.0);\n" +
                "    }\n" +
                "    float a2 = coverage * a * uAlpha;\n" +
                "    float outA = isNight ? (a2 + 0.12 * coverage * uAlpha * (1.0 - a2)) : a2;\n" +
                "    return half4(half3(rgb * a2), half(outA));\n" +
                "}\n";

        private final RuntimeShader shader = new RuntimeShader(AGSL);
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        LiquidGpuRenderer() {
            shaderPaint.setShader(shader);
        }

        void draw(Canvas canvas, RectF bounds, RectF pillBody, float pillRadius,
                  float rightCx, float rightCy, float rightR, float rightHx, float rightHy,
                  float kMeta, boolean night, float alpha, boolean vertical) {
            final float w = bounds.width();
            final float h = bounds.height();
            if (w < 1f || h < 1f) {
                return;
            }
            final float ox = bounds.left;
            final float oy = bounds.top;
            final float pillCx = pillBody.centerX() - ox;
            final float pillCy = pillBody.centerY() - oy;
            final float pillHx = pillBody.width() * 0.5f;
            final float pillHy = pillBody.height() * 0.5f;
            final float cap = Math.max(1f, Math.min(Math.min(pillHx, pillHy), pillRadius));
            final float clampedRightR = Math.max(1f, Math.min(Math.min(rightHx, rightHy), rightR));

            shader.setFloatUniform("uPill", pillCx, pillCy, pillHx, pillHy);
            shader.setFloatUniform("uRight", rightCx - ox, rightCy - oy, clampedRightR, vertical ? -cap : cap);
            shader.setFloatUniform("uRightHalf", rightHx, rightHy);
            shader.setFloatUniform("uParams", Math.max(0f, kMeta), night ? alpha : -alpha, w, h);

            canvas.save();
            canvas.translate(ox, oy);
            canvas.drawRect(0f, 0f, w, h, shaderPaint);
            canvas.restore();
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static final class TripleLiquidGpuRenderer {
        private static final String AGSL =
                "uniform float4 uLeft;\n" +
                "uniform float4 uCenter;\n" +
                "uniform float4 uRight;\n" +
                "uniform float4 uClamp;\n" +
                "uniform float4 uParams;\n" +
                "float sdRoundedBox(float2 p, float2 c, float2 b, float r) {\n" +
                "    float rr = min(r, min(b.x, b.y));\n" +
                "    float2 q = abs(p - c) - b + float2(rr);\n" +
                "    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - rr;\n" +
                "}\n" +
                "float smin(float a, float b, float k) {\n" +
                "    if (k <= 0.001) return min(a, b);\n" +
                "    float ke = k * 1.45;\n" +
                "    float h = max(ke - abs(a - b), 0.0) / ke;\n" +
                "    return min(a, b) - h * h * h * ke * (1.0 / 6.0);\n" +
                "}\n" +
                "float smax(float a, float b, float k) {\n" +
                "    if (k <= 0.001) return max(a, b);\n" +
                "    float h = max(k - abs(a - b), 0.0) / k;\n" +
                "    return max(a, b) + h * h * h * k * (1.0 / 6.0);\n" +
                "}\n" +
                "float2 mapLiquidWithNeck(float2 p) {\n" +
                "    float r = uClamp.z;\n" +
                "    float k = uParams.x;\n" +
                "    float d = 1e5;\n" +
                "    float neck = 0.0;\n" +
                "    if (uLeft.z > 0.5) {\n" +
                "        d = sdRoundedBox(p, uLeft.xy, uLeft.zw, r);\n" +
                "    }\n" +
                "    if (uCenter.z > 0.5) {\n" +
                "        float dc = sdRoundedBox(p, uCenter.xy, uCenter.zw, r);\n" +
                "        if (d > 1e4) {\n" +
                "            d = dc;\n" +
                "        } else {\n" +
                "            if (k > 0.001) neck = max(neck, clamp(1.0 - abs(d - dc) / (k * 1.45), 0.0, 1.0));\n" +
                "            d = smin(d, dc, k);\n" +
                "        }\n" +
                "    }\n" +
                "    if (uRight.z > 0.5) {\n" +
                "        float dr = sdRoundedBox(p, uRight.xy, uRight.zw, r);\n" +
                "        if (d > 1e4) {\n" +
                "            d = dr;\n" +
                "        } else {\n" +
                "            if (k > 0.001) neck = max(neck, clamp(1.0 - abs(d - dr) / (k * 1.45), 0.0, 1.0));\n" +
                "            d = smin(d, dr, k);\n" +
                "        }\n" +
                "    }\n" +
                "    float dVert = abs(p.y - uClamp.x) - uClamp.y;\n" +
                "    float kc = min(4.0, k * 0.24) * neck * neck;\n" +
                "    return float2(smax(d, dVert, kc), neck);\n" +
                "}\n" +
                "float mapLiquid(float2 p) {\n" +
                "    return mapLiquidWithNeck(p).x;\n" +
                "}\n" +
                "half4 main(float2 fragCoord) {\n" +
                "    float2 m = mapLiquidWithNeck(fragCoord);\n" +
                "    float d = m.x;\n" +
                "    float neck = m.y;\n" +
                "    float uAlpha = abs(uParams.y);\n" +
                "    bool isNight = uParams.y > 0.0;\n" +
                "    float coverage = clamp(0.5 - d, 0.0, 1.0);\n" +
                "    if (coverage <= 0.0) {\n" +
                "        if (d > 14.0) {\n" +
                "            return half4(0.0);\n" +
                "        }\n" +
                "        float sDy = isNight ? 5.0 : 3.0;\n" +
                "        float sSig = isNight ? 4.4 : 3.8;\n" +
                "        float ds = max(0.0, mapLiquid(fragCoord - float2(0.0, sDy)));\n" +
                "        float sh = exp(-(ds * ds) / (2.0 * sSig * sSig));\n" +
                "        float sa = sh * (isNight ? 0.34 : 0.095) * uAlpha;\n" +
                "        float3 sRgb = isNight ? float3(0.0) : float3(0.137, 0.216, 0.157);\n" +
                "        return half4(half3(sRgb * sa), half(sa));\n" +
                "    }\n" +
                "    float r = max(uClamp.z, 1.0);\n" +
                "    float invRef = 62.5 / r;\n" +
                "    float depth = max(0.0, -d) * invRef;\n" +
                "    float eps = 0.75;\n" +
                "    float2 grad = float2(\n" +
                "        mapLiquid(fragCoord + float2(eps, 0.0)) - d,\n" +
                "        mapLiquid(fragCoord + float2(0.0, eps)) - d\n" +
                "    );\n" +
                "    float2 n = normalize(grad + float2(1e-5));\n" +
                "    float top = clamp(-n.y, 0.0, 1.0);\n" +
                "    float w = max(uParams.z, 1.0);\n" +
                "    float xNorm = clamp((fragCoord.x - w * 0.5) / max(w * 0.5, 1.0), -1.0, 1.0);\n" +
                "    float bias = 1.0 - 0.37 * xNorm;\n" +
                "    float t = clamp((fragCoord.y - (uClamp.x - uClamp.y)) / max(2.0 * uClamp.y, 1.0), 0.0, 1.0);\n" +
                "    float neckGlint = neck * neck * exp(-(depth * depth) / 18.0) * clamp(uParams.x / 14.0, 0.0, 1.0);\n" +
                "    float3 rgb;\n" +
                "    float a;\n" +
                "    if (!isNight) {\n" +
                "        float dSpec1 = (depth - 3.2) / 3.2;\n" +
                "        float dSpec2 = (depth - 6.0) / 11.0;\n" +
                "        float spec = (top > 0.0 ? pow(top, 1.75) : 0.0) * bias * (0.72 * exp(-dSpec1 * dSpec1) + 0.28 * exp(-dSpec2 * dSpec2));\n" +
                "        float dEdge = depth / 1.5;\n" +
                "        float edgeGauss = exp(-dEdge * dEdge);\n" +
                "        float outerRim = 24.0 * edgeGauss * (0.62 + 0.38 * (1.0 - top));\n" +
                "        float dBot = (depth - 2.0) / 9.5;\n" +
                "        float bottomBevel = 8.0 * exp(-dBot * dBot) * (1.0 - top);\n" +
                "        float level = 246.0 - 7.0 * t - 3.0 * t * t + 20.0 * spec + 11.0 * neckGlint - bottomBevel - outerRim;\n" +
                "        rgb = clamp(float3(level - 0.8, level, level + 1.5) / 255.0, 0.0, 1.0);\n" +
                "        a = clamp(0.54 + 0.20 * min(1.0, spec) + 0.04 * t + 0.14 * edgeGauss + 0.05 * neckGlint, 0.0, 1.0);\n" +
                "    } else {\n" +
                "        float d1 = depth / 2.35;\n" +
                "        float d2 = depth / 9.4;\n" +
                "        float spec = (top > 0.0 ? pow(top, 1.85) : 0.0) * bias * (0.73 * exp(-d1 * d1) + 0.27 * exp(-d2 * d2));\n" +
                "        float d3 = depth / 9.0;\n" +
                "        float level = 76.0 - 12.0 * t - 4.0 * t * t + 76.0 * spec + 26.0 * neckGlint * (0.45 + 0.55 * top) - 6.0 * exp(-d3 * d3) * (1.0 - top);\n" +
                "        rgb = clamp(float3(level, level, level + 1.3) / 255.0, 0.0, 1.0);\n" +
                "        a = clamp(0.625 + 0.155 * min(1.0, spec) + 0.075 * t + 0.06 * neckGlint, 0.0, 1.0);\n" +
                "    }\n" +
                "    float a2 = coverage * a * uAlpha;\n" +
                "    float outA = isNight ? (a2 + 0.12 * coverage * uAlpha * (1.0 - a2)) : a2;\n" +
                "    return half4(half3(rgb * a2), half(outA));\n" +
                "}\n";

        private final RuntimeShader shader = new RuntimeShader(AGSL);
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        TripleLiquidGpuRenderer() {
            shaderPaint.setShader(shader);
        }

        void draw(Canvas canvas, RectF bounds, RectF leftPill, RectF centerPill, RectF rightPill,
                  float radius, float kMeta, boolean night, float alpha) {
            final float w = bounds.width();
            final float h = bounds.height();
            if (w < 1f || h < 1f) {
                return;
            }
            final float ox = bounds.left;
            final float oy = bounds.top;
            final RectF ref = centerPill != null ? centerPill : (leftPill != null ? leftPill : rightPill);
            final float clampCy = ref.centerY() - oy;
            final float clampHy = ref.height() * 0.5f;

            if (leftPill != null) {
                shader.setFloatUniform("uLeft", leftPill.centerX() - ox, leftPill.centerY() - oy, leftPill.width() * 0.5f, leftPill.height() * 0.5f);
            } else {
                shader.setFloatUniform("uLeft", 0f, 0f, 0f, 0f);
            }
            if (centerPill != null) {
                shader.setFloatUniform("uCenter", centerPill.centerX() - ox, centerPill.centerY() - oy, centerPill.width() * 0.5f, centerPill.height() * 0.5f);
            } else {
                shader.setFloatUniform("uCenter", 0f, 0f, 0f, 0f);
            }
            if (rightPill != null) {
                shader.setFloatUniform("uRight", rightPill.centerX() - ox, rightPill.centerY() - oy, rightPill.width() * 0.5f, rightPill.height() * 0.5f);
            } else {
                shader.setFloatUniform("uRight", 0f, 0f, 0f, 0f);
            }
            shader.setFloatUniform("uClamp", clampCy, clampHy, Math.max(1f, Math.min(clampHy, radius)), 0f);
            shader.setFloatUniform("uParams", Math.max(0f, kMeta), night ? alpha : -alpha, w, h);

            canvas.save();
            canvas.translate(ox, oy);
            canvas.drawRect(0f, 0f, w, h, shaderPaint);
            canvas.restore();
        }
    }
}
