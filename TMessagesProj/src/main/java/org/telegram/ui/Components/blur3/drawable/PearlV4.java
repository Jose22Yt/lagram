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
    private static Object sharedGpuRenderer;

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
        private static final int SEEN_RING_SIZE = 8;
        private final long[] seenKeys = new long[SEEN_RING_SIZE];
        private int seenCursor;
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
                if (node == null && !markOrConfirmStable(key)) {
                    shader.setFloatUniform("uParams", w, h, radius, night ? alpha : -alpha);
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

}
