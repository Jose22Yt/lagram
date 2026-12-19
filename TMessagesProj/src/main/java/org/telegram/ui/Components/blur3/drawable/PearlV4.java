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

import android.graphics.Color;

import org.telegram.messenger.LagramThermalController;
import org.telegram.ui.ActionBar.Theme;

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

    /**
     * Resolves an adaptive background tint RGB from the active surface color or Theme/wallpaper.
     * Returns 0 when the background is near-achromatic (preserving pure neutral Grafito/Perla).
     */
    public static int resolveBackgroundTint(int surfaceColor, Theme.ResourcesProvider provider) {
        final boolean isChatWallpaper = provider != null
                && (provider.hasGradientService() || provider.getWallpaperDrawable() != null);
        if (isChatWallpaper) {
            final int svc = Theme.getColor(Theme.key_chat_serviceBackground, provider);
            if (Color.alpha(svc) > 0 && isChromatic(svc)) {
                return svc & 0x00FFFFFF;
            }
            final int wp = Theme.getColor(Theme.key_chat_wallpaper, provider);
            if (Color.alpha(wp) > 0 && isChromatic(wp)) {
                return wp & 0x00FFFFFF;
            }
        }
        if (Color.alpha(surfaceColor) > 0 && isChromatic(surfaceColor)) {
            return surfaceColor & 0x00FFFFFF;
        }
        if (provider != null) {
            final int bg = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
            if (isChromatic(bg)) {
                return bg & 0x00FFFFFF;
            }
        }
        return 0;
    }

    private static boolean isChromatic(int color) {
        final int r = (color >> 16) & 0xFF;
        final int g = (color >> 8) & 0xFF;
        final int b = color & 0xFF;
        final int maxC = Math.max(r, Math.max(g, b));
        final int minC = Math.min(r, Math.min(g, b));
        return (maxC - minC) >= 11;
    }

    private static int quantizeTintKey16(int tintRgb) {
        if (tintRgb == 0) {
            return 0;
        }
        final int r = (tintRgb >> 16) & 0xFF;
        final int g = (tintRgb >> 8) & 0xFF;
        final int b = tintRgb & 0xFF;
        if (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 11) {
            return 0;
        }
        return (1 << 15) | ((r & 0xF8) << 7) | ((g & 0xF8) << 2) | ((b & 0xF8) >> 3);
    }

    private static void computeTintUniform(int tintRgb, float[] out4) {
        if (tintRgb == 0) {
            out4[0] = 0f;
            out4[1] = 0f;
            out4[2] = 0f;
            out4[3] = 0f;
            return;
        }
        final float r = ((tintRgb >> 16) & 0xFF) / 255f;
        final float g = ((tintRgb >> 8) & 0xFF) / 255f;
        final float b = (tintRgb & 0xFF) / 255f;
        final float maxC = Math.max(r, Math.max(g, b));
        final float minC = Math.min(r, Math.min(g, b));
        final float chroma = maxC - minC;
        if (chroma < 0.04f) {
            out4[0] = 0f;
            out4[1] = 0f;
            out4[2] = 0f;
            out4[3] = 0f;
            return;
        }
        final float lum = 0.2126f * r + 0.7152f * g + 0.0722f * b;
        final float invNorm = 1f / Math.max(chroma, 0.25f);
        final float tSmooth = Math.max(0f, Math.min(1f, (chroma - 0.04f) / 0.18f));
        final float strength = tSmooth * tSmooth * (3f - 2f * tSmooth);
        out4[0] = (r - lum) * invNorm;
        out4[1] = (g - lum) * invNorm;
        out4[2] = (b - lum) * invNorm;
        out4[3] = strength;
    }

    public void draw(AssetManager assets, Canvas canvas, RectF body, float radius,
                     int role, boolean night, int alpha) {
        draw(assets, canvas, body, radius, role, night, alpha, 0);
    }

    public void draw(AssetManager assets, Canvas canvas, RectF body, float radius,
                     int role, boolean night, int alpha, int tintRgb) {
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
            drawGpu(canvas, body, cap, night, alpha / 255f, tintRgb);
        } else {
            drawProceduralBitmap(canvas, body, cap, night, alpha, tintRgb);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void drawGpu(Canvas canvas, RectF body, float radius, boolean night, float alpha, int tintRgb) {
        if (sharedGpuRenderer == null) {
            sharedGpuRenderer = new GpuRenderer();
        }
        ((GpuRenderer) sharedGpuRenderer).draw(canvas, body, radius, night, alpha, tintRgb);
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
        drawLiquidSendBridge(canvas, pillBody, pillRadius, circleCx, circleCy, circleR, kMeta, night, alpha, 0);
    }

    public void drawLiquidSendBridge(Canvas canvas, RectF pillBody, float pillRadius,
                                     float circleCx, float circleCy, float circleR,
                                     float kMeta, boolean night, float alpha, int tintRgb) {
        if (pillBody == null || pillBody.isEmpty() || alpha <= 0.001f || circleR < 1f) {
            return;
        }
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha));
        final float cap = Math.min(Math.min(pillBody.width(), pillBody.height()) * 0.5f,
                pillRadius > 0f ? pillRadius : pillBody.height() * 0.5f);
        if (!liquidGpuFailed && !LagramThermalController.isHot() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated()) {
            try {
                drawLiquidGpu(canvas, pillBody, cap, circleCx, circleCy, circleR, kMeta, night, clampedAlpha, tintRgb);
                return;
            } catch (Throwable ignored) {
                liquidGpuFailed = true;
            }
        }
        drawLiquidFallback(canvas, pillBody, cap, circleCx, circleCy, circleR, kMeta, night, clampedAlpha, tintRgb);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void drawLiquidGpu(Canvas canvas, RectF pillBody, float pillRadius,
                               float circleCx, float circleCy, float circleR,
                               float kMeta, boolean night, float alpha, int tintRgb) {
        if (sharedLiquidGpuRenderer == null) {
            sharedLiquidGpuRenderer = new LiquidGpuRenderer();
        }
        final float shPad = 14f;
        liquidBounds.set(
                Math.min(pillBody.left, circleCx - circleR) - shPad,
                Math.min(pillBody.top, circleCy - circleR) - 6f,
                Math.max(pillBody.right, circleCx + circleR) + shPad,
                Math.max(pillBody.bottom, circleCy + circleR) + shPad + 4f
        );
        ((LiquidGpuRenderer) sharedLiquidGpuRenderer).draw(
                canvas, liquidBounds, pillBody, pillRadius,
                circleCx, circleCy, circleR, kMeta, night, alpha, tintRgb
        );
    }

    private final float[] fallbackTintTmp = new float[4];

    private void drawLiquidFallback(Canvas canvas, RectF pillBody, float pillRadius,
                                    float circleCx, float circleCy, float circleR,
                                    float kMeta, boolean night, float alpha, int tintRgb) {
        liquidFallbackPaint.setStyle(Paint.Style.FILL);
        int baseColor = night ? 0xFF424245 : 0xFFF0F1F4;
        if (tintRgb != 0) {
            computeTintUniform(tintRgb, fallbackTintTmp);
            final float w = fallbackTintTmp[3] * (night ? 0.22f : 0.14f) * 255f;
            final int br = clamp255(((baseColor >> 16) & 0xFF) + fallbackTintTmp[0] * w);
            final int bg = clamp255(((baseColor >> 8) & 0xFF) + fallbackTintTmp[1] * w);
            final int bb = clamp255((baseColor & 0xFF) + fallbackTintTmp[2] * w);
            baseColor = 0xFF000000 | (br << 16) | (bg << 8) | bb;
        }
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

    private void drawProceduralBitmap(Canvas canvas, RectF body, float radius, boolean night, int alpha, int tintRgb) {
        final float w = body.width();
        final float h = body.height();
        final float maxDim = Math.max(w, h);
        final float scale = maxDim > MAX_FALLBACK_DIM ? (MAX_FALLBACK_DIM / maxDim) : 1f;
        final int bw = Math.max(4, (Math.round(w * scale) + 3) & ~3);
        final int bh = Math.max(4, (Math.round(h * scale) + 3) & ~3);
        final int br = Math.max(1, Math.min(Math.min(bw, bh) / 2, Math.round(radius * scale)));
        final Bitmap bmp = getOrCreateBitmap(bw, bh, br, night, tintRgb);
        paint.setAlpha(alpha);
        dst.set(body);
        canvas.drawBitmap(bmp, null, dst, paint);
    }

    private static Bitmap getOrCreateBitmap(int w, int h, int r, boolean night, int tintRgb) {
        final int tintKey16 = quantizeTintKey16(tintRgb);
        final long key = (((long) tintKey16) << 24)
                | ((w & 0xFFL) << 16)
                | ((h & 0xFFL) << 8)
                | ((r & 0x7FL) << 1)
                | (night ? 1L : 0L);
        Bitmap cached = BITMAP_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        final Bitmap rendered = renderProceduralSurface(w, h, r, night, tintRgb);
        BITMAP_CACHE.put(key, rendered);
        return rendered;
    }

    /** Exact Java port of referencia/relief.py for API < 33 and software Canvas. */
    private static Bitmap renderProceduralSurface(int w, int h, int rInt, boolean night, int tintRgb) {
        final int[] pixels = new int[w * h];
        final float[] tint = new float[4];
        computeTintUniform(tintRgb, tint);
        final float tintDr = tint[0] * 255f;
        final float tintDg = tint[1] * 255f;
        final float tintDb = tint[2] * 255f;
        final float tintStr = tint[3];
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
                    final float tw = tintStr * (0.14f - 0.06f * Math.min(1f, spec));
                    rr = level - 0.8f + tintDr * tw;
                    gg = level + tintDg * tw;
                    bb = level + 1.5f + tintDb * tw;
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
                    final float tw = tintStr * (0.22f - 0.11f * Math.min(1f, spec));
                    rr = level + tintDr * tw;
                    gg = level + tintDg * tw;
                    bb = level + 1.3f + tintDb * tw;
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
                "uniform float4 uTint;\n" +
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
                "        rgb = clamp(float3(level - 0.8, level, level + 1.5) / 255.0 + uTint.rgb * (uTint.w * (0.14 - 0.06 * min(1.0, spec))), 0.0, 1.0);\n" +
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
                "        rgb = clamp(float3(level, level, level + 1.3) / 255.0 + uTint.rgb * (uTint.w * (0.22 - 0.11 * min(1.0, spec))), 0.0, 1.0);\n" +
                "        a = clamp(0.625 + 0.155 * min(1.0, spec) + 0.075 * t, 0.0, 1.0);\n" +
                "    }\n" +
                "    float a2 = coverage * a * uAlpha;\n" +
                "    float outA = isNight ? (a2 + 0.12 * coverage * uAlpha * (1.0 - a2)) : a2;\n" +
                "    return half4(half3(rgb * a2), half(outA));\n" +
                "}\n";

        private static final int MAX_CACHED_NODES = 24;
        private static final int SEEN_RING_SIZE = 8;
        private final long[] seenKeys = new long[SEEN_RING_SIZE];
        private int seenCursor;
        private final RuntimeShader shader = new RuntimeShader(AGSL);
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] tintTmp = new float[4];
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
            java.util.Arrays.fill(seenKeys, 0L);
            seenCursor = 0;
        }

        private boolean markOrConfirmStable(long key) {
            for (int i = 0; i < SEEN_RING_SIZE; i++) {
                if (seenKeys[i] == key) {
                    return true;
                }
            }
            seenKeys[seenCursor] = key;
            seenCursor = (seenCursor + 1) & (SEEN_RING_SIZE - 1);
            return false;
        }

        void draw(Canvas canvas, RectF body, float radius, boolean night, float alpha, int tintRgb) {
            final float w = body.width();
            final float h = body.height();
            final int iw = Math.round(w);
            final int ih = Math.round(h);
            final int ir = Math.max(1, Math.round(radius));
            if (alpha >= 0.999f && iw >= 8 && ih >= 8 && iw <= 1600 && ih <= 400) {
                final int tintKey16 = quantizeTintKey16(tintRgb);
                final long key = (((long) tintKey16) << 29)
                        | ((night ? 1L : 0L) << 28)
                        | ((iw & 0x7FFL) << 17)
                        | ((ih & 0x1FFL) << 8)
                        | (ir & 0xFFL);
                RenderNode node = nodeCache.get(key);
                if (node == null && !markOrConfirmStable(key)) {
                    computeTintUniform(tintRgb, tintTmp);
                    shader.setFloatUniform("uParams", w, h, radius, night ? alpha : -alpha);
                    shader.setFloatUniform("uTint", tintTmp[0], tintTmp[1], tintTmp[2], tintTmp[3]);
                    canvas.save();
                    canvas.translate(body.left, body.top);
                    canvas.drawRect(0f, 0f, w, h, shaderPaint);
                    canvas.restore();
                    return;
                }
                if (node == null || !node.hasDisplayList()) {
                    if (node == null) {
                        node = new RenderNode("PearlV4Pill");
                        node.setUseCompositingLayer(true, null);
                        nodeCache.put(key, node);
                    }
                    node.setPosition(0, 0, iw, ih);
                    computeTintUniform(tintRgb, tintTmp);
                    shader.setFloatUniform("uParams", (float) iw, (float) ih, (float) ir, night ? 1f : -1f);
                    shader.setFloatUniform("uTint", tintTmp[0], tintTmp[1], tintTmp[2], tintTmp[3]);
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
            computeTintUniform(tintRgb, tintTmp);
            shader.setFloatUniform("uParams", w, h, radius, night ? alpha : -alpha);
            shader.setFloatUniform("uTint", tintTmp[0], tintTmp[1], tintTmp[2], tintTmp[3]);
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
                "uniform float4 uParams;\n" +
                "uniform float4 uTint;\n" +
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
                "    float dPill = sdRoundedBox(p, uPill.xy, uPill.zw, uRight.w);\n" +
                "    float dRight = length(p - uRight.xy) - uRight.z;\n" +
                "    float k = uParams.x;\n" +
                "    float dRaw = smin(dPill, dRight, k);\n" +
                "    float neck = k > 0.001 ? clamp(1.0 - abs(dPill - dRight) / (k * 1.45), 0.0, 1.0) : 0.0;\n" +
                "    float kc = min(4.2, k * 0.24) * neck * neck;\n" +
                "    float dClamp = abs(p.y - uPill.y) - uPill.w;\n" +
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
                "        float3 baseRgb = isNight ? (float3(level, level, level + 1.3) / 255.0) : (float3(level - 0.8, level, level + 1.5) / 255.0);\n" +
                "        float3 rgb = clamp(baseRgb + uTint.rgb * (uTint.w * (isNight ? 0.22 : 0.14)), 0.0, 1.0);\n" +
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
                "        rgb = clamp(float3(level - 0.8, level, level + 1.5) / 255.0 + uTint.rgb * (uTint.w * (0.14 - 0.06 * min(1.0, spec))), 0.0, 1.0);\n" +
                "        a = clamp(0.54 + 0.20 * min(1.0, spec) + 0.04 * t + 0.14 * edgeGauss + 0.05 * neckGlint, 0.0, 1.0);\n" +
                "    } else {\n" +
                "        float d1 = depth / 2.35;\n" +
                "        float d2 = depth / 9.4;\n" +
                "        float spec = (top > 0.0 ? pow(top, 1.85) : 0.0) * bias * (0.73 * exp(-d1 * d1) + 0.27 * exp(-d2 * d2));\n" +
                "        float d3 = depth / 9.0;\n" +
                "        float level = 76.0 - 12.0 * t - 4.0 * t * t + 76.0 * spec + 26.0 * neckGlint * (0.45 + 0.55 * top) - 6.0 * exp(-d3 * d3) * (1.0 - top);\n" +
                "        rgb = clamp(float3(level, level, level + 1.3) / 255.0 + uTint.rgb * (uTint.w * (0.22 - 0.11 * min(1.0, spec))), 0.0, 1.0);\n" +
                "        a = clamp(0.625 + 0.155 * min(1.0, spec) + 0.075 * t + 0.06 * neckGlint, 0.0, 1.0);\n" +
                "    }\n" +
                "    float a2 = coverage * a * uAlpha;\n" +
                "    float outA = isNight ? (a2 + 0.12 * coverage * uAlpha * (1.0 - a2)) : a2;\n" +
                "    return half4(half3(rgb * a2), half(outA));\n" +
                "}\n";

        private final RuntimeShader shader = new RuntimeShader(AGSL);
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] tintTmp = new float[4];

        LiquidGpuRenderer() {
            shaderPaint.setShader(shader);
        }

        void draw(Canvas canvas, RectF bounds, RectF pillBody, float pillRadius,
                  float circleCx, float circleCy, float circleR,
                  float kMeta, boolean night, float alpha, int tintRgb) {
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

            computeTintUniform(tintRgb, tintTmp);
            shader.setFloatUniform("uPill", pillCx, pillCy, pillHx, pillHy);
            shader.setFloatUniform("uRight", circleCx - ox, circleCy - oy, Math.max(1f, circleR), cap);
            shader.setFloatUniform("uParams", Math.max(0f, kMeta), night ? alpha : -alpha, w, h);
            shader.setFloatUniform("uTint", tintTmp[0], tintTmp[1], tintTmp[2], tintTmp[3]);

            canvas.save();
            canvas.translate(ox, oy);
            canvas.drawRect(0f, 0f, w, h, shaderPaint);
            canvas.restore();
        }
    }

}
