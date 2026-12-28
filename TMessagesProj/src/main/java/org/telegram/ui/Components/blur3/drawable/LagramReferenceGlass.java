package org.telegram.ui.Components.blur3.drawable;

import android.graphics.*;
import android.os.Build;
import android.util.LruCache;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.messenger.LagramConfig;
import androidx.annotation.RequiresApi;
import org.telegram.utils.glass.source.GlassSource;

/** Cached bit-exact PearlV4 SDF material for Lagram pills, round buttons, docks, and menu cards. */
public final class LagramReferenceGlass {
    private static final int ROUNDNESS = 53;
    private static final int MAX_TEX_W = 420;
    private static final int MAX_TEX_H = 140;
    private static final LruCache<String, Bitmap> SDF_CACHE = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };
    private static int[] scratchPixels = new int[MAX_TEX_W * MAX_TEX_H];

    public static void clearCache() {
        SDF_CACHE.evictAll();
    }

    /** For surfaces with a flat local background, e.g. queue rows without a capture host. */
    public void drawMatte(Canvas canvas, Rect box, float density, boolean night, int alpha) {
        if (box.isEmpty() || alpha <= 0) return;
        prepare(box, density, night, false);
        int save = canvas.save();
        canvas.translate(box.left, box.top);
        canvas.clipPath(clip);
        drawSkin(canvas, alpha, 0f);
        canvas.restoreToCount(save);
    }

    private PearlAmbient palette;
    private Theme.ResourcesProvider provider;
    private int backgroundHint;

    public void setTheme(Theme.ResourcesProvider provider, int hint) {
        this.provider = provider;
        backgroundHint = hint;
    }

    private static double gaussian(double x) {
        return Math.exp(-x * x);
    }

    private static int byteVal(double v) {
        return Math.max(0, Math.min(255, (int) Math.round(v)));
    }

    /**
     * Exact LagramReferenceGlass SDF pixel equation matching the PearlV4 reference HTML:
     * sculpted upper-left Gaussian specular ridge (bias -0.37, ROUNDNESS 53) and subtle
     * chromatic body tint preserving the crisp pearl highlight.
     */
    static int pixel(int x, int y, int width, int height, boolean night, boolean circle,
                     double cap, int tr, int tg, int tb, double tintAmount) {
        return pixel(x, y, width, height, night, circle, cap, cap, tr, tg, tb, tintAmount);
    }

    static int pixel(int x, int y, int width, int height, boolean night, boolean circle,
                     double capL, double capR, int tr, int tg, int tb, double tintAmount) {
        double hw = width * 0.5, hh = height * 0.5;
        double px = x + 0.5 - hw, py = y + 0.5 - hh;
        double cap = px < 0.0 ? capL : capR;
        double rx = Math.min(hw, cap * (circle ? 1.0 : 1.0 + (ROUNDNESS - 50) * 0.016));
        double ry = Math.min(cap, rx);
        double dx = Math.max(0.0, Math.abs(px) - (hw - rx)) * (ry / rx);
        double dy = Math.max(0.0, Math.abs(py) - (hh - ry));
        double distance = Math.sqrt(dx * dx + dy * dy);
        double coverage = Math.min(1.0, 0.5 + (ry - distance));
        if (coverage <= 0.0) return 0;

        double depth = Math.max(0.0, ry - distance) * (62.5 / Math.max(hh, 1.0));
        double t = (py + hh) / height;
        double top = py < 0.0 ? dy / Math.max(distance, 0.01) : 0.0;
        double bias = 1.0 - 0.37 * (px / Math.max(hw, 1.0));

        if (night) {
            double level = 82.0 - 12.0 * t - 3.0 * t * t;
            double alpha = 0.625 + 0.075 * t;
            double spec = 0.0;
            if (depth <= 22.0) {
                spec = top * top * bias * (0.73 * gaussian(depth / 2.35) + 0.27 * gaussian(depth / 9.4));
                double rim = gaussian(depth / 1.8) * (1.0 - top);
                level += 76.0 * spec + 11.0 * rim - 5.0 * gaussian(depth / 9.0) * (1.0 - top);
                alpha = 0.625 + 0.155 * Math.min(1.0, spec) + 0.075 * t + 0.05 * rim;
            }
            double out = alpha + 0.12 * (1.0 - alpha);
            double scale = alpha / out;
            double baseR = level * scale;
            double baseG = level * scale;
            double baseB = (level + 1.3) * scale;

            double bodyTint = tintAmount * (1.0 - Math.min(0.85, spec * 0.85));
            double targetR = baseR * 0.55 + tr * 0.45;
            double targetG = baseG * 0.55 + tg * 0.45;
            double targetB = baseB * 0.55 + tb * 0.45;

            return Color.argb(
                    byteVal(255.0 * coverage * out),
                    byteVal(baseR + (targetR - baseR) * bodyTint),
                    byteVal(baseG + (targetG - baseG) * bodyTint),
                    byteVal(baseB + (targetB - baseB) * bodyTint));
        }

        double level = 248.0 - 6.0 * t - 2.0 * t * t;
        double alpha = 0.66 + 0.05 * t;
        double spec = 0.0;
        if (depth <= 22.0) {
            spec = top * top * bias * (0.72 * gaussian((depth - 3.2) / 3.2) + 0.28 * gaussian((depth - 6.0) / 11.0));
            double edge = gaussian(depth / 1.5);
            level += 18.0 * spec - 6.0 * gaussian((depth - 2.0) / 9.5) * (1.0 - top)
                    - 20.0 * edge * (0.62 + 0.38 * (1.0 - top));
            alpha = 0.66 + 0.18 * Math.min(1.0, spec) + 0.05 * t + 0.10 * edge;
        }
        double baseR = level - 0.8;
        double baseG = level;
        double baseB = level + 1.5;

        double bodyTint = tintAmount * 0.65 * (1.0 - Math.min(0.85, spec * 0.85));
        double pastelR = 255.0 * 0.72 + tr * 0.28;
        double pastelG = 255.0 * 0.72 + tg * 0.28;
        double pastelB = 255.0 * 0.72 + tb * 0.28;

        return Color.argb(
                byteVal(255.0 * coverage * alpha),
                byteVal(baseR + (pastelR - baseR) * bodyTint),
                byteVal(baseG + (pastelG - baseG) * bodyTint),
                byteVal(baseB + (pastelB - baseB) * bodyTint));
    }

    static Bitmap getSdfBitmap(float widthPx, float heightPx, float radiusPx, boolean night,
                               int accentColor, float tintAmount) {
        return getSdfBitmap(widthPx, heightPx, radiusPx, radiusPx, night, accentColor, tintAmount);
    }

    static Bitmap getSdfBitmap(float widthPx, float heightPx, float leftRadiusPx, float rightRadiusPx,
                               boolean night, int accentColor, float tintAmount) {
        if (widthPx < 2f || heightPx < 2f) return null;
        float scale = Math.min(1f, Math.min(MAX_TEX_W / widthPx, MAX_TEX_H / heightPx));
        int tw = Math.max(8, Math.min(MAX_TEX_W, (Math.round(widthPx * scale) + 7) & ~7));
        int th = Math.max(8, Math.min(MAX_TEX_H, (Math.round(heightPx * scale) + 7) & ~7));
        boolean circle = Math.abs(widthPx - heightPx) <= 2f
                && Math.abs(leftRadiusPx - rightRadiusPx) <= 1f
                && (leftRadiusPx <= 0f || leftRadiusPx >= Math.min(widthPx, heightPx) * 0.44f);
        double rawCapL = leftRadiusPx > 0f ? leftRadiusPx * scale : th * 0.5;
        double rawCapR = rightRadiusPx > 0f ? rightRadiusPx * scale : th * 0.5;
        double capL = (circle || rawCapL >= th * 0.44)
                ? th * 0.5
                : Math.min(th * 0.5, Math.max(4.0, Math.round(rawCapL / 4.0) * 4.0));
        double capR = (circle || rawCapR >= th * 0.44)
                ? th * 0.5
                : Math.min(th * 0.5, Math.max(4.0, Math.round(rawCapR / 4.0) * 4.0));
        int rgb = accentColor & 0x00FFFFFF;
        int tintKey = Math.max(0, Math.min(50, (Math.round(tintAmount * 100f) + 1) & ~1));
        String key = tw + "x" + th + "_" + (night ? 1 : 0) + "_" + (circle ? 1 : 0)
                + "_" + Math.round(capL) + "_" + Math.round(capR) + "_" + rgb + "_" + tintKey;
        Bitmap cached = SDF_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        int tr = (rgb >> 16) & 0xFF;
        int tg = (rgb >> 8) & 0xFF;
        int tb = rgb & 0xFF;
        double amt = tintKey * 0.01;
        int needed = tw * th;
        if (scratchPixels.length < needed) {
            scratchPixels = new int[needed];
        }
        int[] buf = scratchPixels;
        double maxCap = Math.max(capL, capR);
        int shoulder = Math.min(tw / 2, (int) Math.ceil(maxCap * 1.048) + 1);
        for (int y = 0; y < th; y++) {
            boolean flat = y >= th / 2 || y + 0.5 > (th * 0.5) * 22.0 / 62.5;
            int row = y * tw;
            for (int x = 0; x < tw; x++) {
                int color = pixel(x, y, tw, th, night, circle, capL, capR, tr, tg, tb, amt);
                buf[row + x] = color;
                if (flat && x == shoulder && tw > 2 * shoulder + 1) {
                    java.util.Arrays.fill(buf, row + x, row + tw - shoulder, color);
                    x = tw - shoulder - 1;
                }
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(buf, tw, th, Bitmap.Config.ARGB_8888);
        SDF_CACHE.put(key, bitmap);
        return bitmap;
    }

    static void drawSdf(Canvas canvas, RectF bounds, float radiusPx, boolean night,
                        int accentColor, float tintAmount, int alpha, Paint paint) {
        drawSdf(canvas, bounds, radiusPx, radiusPx, night, accentColor, tintAmount, alpha, paint);
    }

    static void drawSdf(Canvas canvas, RectF bounds, float leftRadiusPx, float rightRadiusPx, boolean night,
                        int accentColor, float tintAmount, int alpha, Paint paint) {
        if (bounds.isEmpty() || alpha <= 0) return;
        Bitmap sdf = getSdfBitmap(bounds.width(), bounds.height(), leftRadiusPx, rightRadiusPx, night, accentColor, tintAmount);
        if (sdf == null) return;
        paint.setShader(null);
        paint.setFilterBitmap(true);
        paint.setAlpha(alpha);
        canvas.drawBitmap(sdf, null, bounds, paint);
    }

    private void drawSkin(Canvas canvas, int alpha, float extraTint) {
        // Keep the SDF neutral. Chromatic information comes from the local backdrop.
        drawSdf(canvas, rect, resolvedRadius, dark, 0, 0f, alpha, skin);
        skin.setAlpha(255);
    }

    private final Paint skin = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private int w, h;
    private float density;
    private boolean dark;
    private float cardRadius = -1f;
    private float preparedCardRadius = -1f;
    private float resolvedRadius;

    // Tall menus may be narrower than their height. Never turn a menu into an oval.
    public void setCardRadius(float radius) {
        if (cardRadius != radius) {
            cardRadius = radius;
            w = -1;
        }
    }
    private final float[] corners = new float[8];
    private boolean asymmetric;

    void setShape(float radius, float[] radii) {
        setCardRadius(radius);
        boolean different = radii[0] != radii[2] || radii[0] != radii[4] || radii[0] != radii[6];
        if (different != asymmetric || (different && !java.util.Arrays.equals(corners, radii))) {
            asymmetric = different;
            System.arraycopy(radii, 0, corners, 0, 8);
            w = -1;
        }
    }

    private Gpu gpu;

    private void prepare(Rect bounds, float scale, boolean night, boolean top) {
        palette = PearlAmbient.resolve(provider, night, backgroundHint);
        if (w == bounds.width() && h == bounds.height() && dark == night && density == scale && preparedCardRadius == cardRadius) return;
        w = bounds.width();
        h = bounds.height();
        dark = night;
        density = scale;
        preparedCardRadius = cardRadius;
        float radius = Math.min(w, h) * .5f;
        if (cardRadius > 0) radius = Math.min(radius, cardRadius);
        if (cardRadius < 0 && Math.abs(w - h) > scale * 2) radius = Math.min(radius, 26f * scale);
        resolvedRadius = radius;
        rect.set(0, 0, w, h);
        clip.rewind();
        if (asymmetric) clip.addRoundRect(rect, corners, Path.Direction.CW);
        else clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
    }

    @RequiresApi(31)
    void record(Rect b, float scale, boolean night, boolean top, GlassSource source, float dx, float dy) {
        prepare(b, scale, night, top);
        if (gpu == null) gpu = new Gpu();
        gpu.record(w, h, scale, dark, source, b.left + dx, b.top + dy);
    }

    boolean ready() {
        return Build.VERSION.SDK_INT >= 31 && gpu != null && gpu.node.hasDisplayList();
    }

    // A single recorded strip is reused by every animated child, clipped by its own path.
    void drawBackdrop(Canvas canvas, float left, float top) {
        if (Build.VERSION.SDK_INT < 31 || !canvas.isHardwareAccelerated() || !ready()) return;
        int save = canvas.save();
        canvas.translate(left - gpu.pad, top - gpu.pad);
        canvas.scale(Gpu.SAMPLE, Gpu.SAMPLE);
        canvas.drawRenderNode(gpu.node);
        canvas.restoreToCount(save);
    }

    static float diffusionDp(int setting) {
        return 14f + Math.max(0, Math.min(100, setting)) * .17f;
    }

    void discard() {
        if (Build.VERSION.SDK_INT >= 31 && gpu != null) gpu.node.discardDisplayList();
    }

    // Below API 31 the factory supplies its already frosted source. Never sample the window.
    void draw(Canvas c, Rect b, float scale, boolean night, boolean top, GlassSource fallback,
              float dx, float dy, int alpha) {
        if (alpha <= 0 || b.isEmpty()) return;
        prepare(b, scale, night, top);
        int save = c.save();
        try {
            c.translate(b.left, b.top);
            if (alpha < 255) c.saveLayerAlpha(0, 0, w, h, alpha);
            c.clipPath(clip);
            if (fallback != null) {
                int inner = c.save();
                float x = b.left + dx, y = b.top + dy;
                c.translate(-x, -y);
                fallback.draw(c, x, y, x + w, y + h);
                c.restoreToCount(inner);
            } else if (Build.VERSION.SDK_INT >= 31 && ready()) {
                drawBackdrop(c, 0, 0);
            } else {
                // Menus without a live source retain a dense translucent matte under the SDF.
                c.drawColor(dark ? 0x99222324 : 0x99e8e8ea);
            }
            drawSkin(c, 255, 0f);
        } finally {
            c.restoreToCount(save);
        }
    }

    @RequiresApi(31)
    private static final class Gpu {
        static final int SAMPLE = 3;
        final RenderNode node = new RenderNode("Lagram Chat Blur");
        int pad;
        float last;
        int lastBlur = -1, lastLight = -1, lastChroma = -1;
        boolean night;
        void record(int w, int h, float scale, boolean dark, GlassSource src, float x, float y) {
            int blur = LagramConfig.pearlBlur;
            int light = LagramConfig.pearlIntensity;
            int chroma = LagramConfig.pearlTint;
            if (scale != last || dark != night || lastBlur != blur || lastLight != light || lastChroma != chroma) {
                // Record at reduced resolution so a 23 dp footprint stays affordable on dense screens.
                float sigma = diffusionDp(blur) * scale / SAMPLE;
                float radius = Math.max(.01f, (sigma - .5f) / .57735027f);
                pad = (int) Math.ceil(sigma * 3) * SAMPLE;
                ColorMatrix matrix = new ColorMatrix();
                matrix.setSaturation(1f + chroma * (dark ? .037f : .018f));
                // Bound luminance even when a white image passes under white labels.
                float gain = light * (dark ? .0034f : .0045f);
                float base = dark ? 33f : 208f;
                matrix.postConcat(new ColorMatrix(new float[]{
                        gain,0,0,0,base, 0,gain,0,0,base, 0,0,gain,0,base, 0,0,0,1,0}));
                node.setRenderEffect(RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(matrix),
                        RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)));
                lastBlur = blur;
                lastLight = light;
                lastChroma = chroma;
                last = scale;
                night = dark;
            }
            x -= pad;
            y -= pad;
            int width = w + 2 * pad, height = h + 2 * pad;
            node.setPosition(0, 0, (width + SAMPLE - 1) / SAMPLE, (height + SAMPLE - 1) / SAMPLE);
            Canvas c = node.beginRecording();
            try {
                c.scale(1f / SAMPLE, 1f / SAMPLE);
                c.translate(-x, -y);
                src.drawReference(c, x, y, x + width, y + height);
            } finally {
                node.endRecording();
            }
        }
    }
}
