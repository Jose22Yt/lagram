package org.telegram.ui.Components.blur3.drawable;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.LruCache;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;

/**
 * High-precision cached optical relief layer for Lagram iOS 27 Liquid Glass.
 * Mirrors the exact approved light & dark optical rim physics:
 * - Light mode: luminous specular white filament + soft shoulder + subtle outer contour.
 * - Dark mode: razor-sharp pure white/silver specular hairline with tight decay (zero grey fog aura)
 *   and crisp dark outer contact edge so controls pop cleanly on dark & OLED themes.
 *
 * Pre-baked into a bounded 4 MB LruCache keyed by quantized geometry + theme + user rim sliders,
 * so ordinary 120Hz scroll frames perform a single fast hardware drawBitmap with zero allocations.
 */
public final class GlassLabPixels {

    public static final int ROLE_CONTROL = 1;
    public static final int ROLE_FIELD = 2;
    public static final int ROLE_CARD = 3;

    private static final int CACHE_BYTES = 4 * 1024 * 1024;
    private static final LruCache<Long, Entry> CACHE = new LruCache<Long, Entry>(CACHE_BYTES) {
        @Override
        protected int sizeOf(Long key, Entry value) {
            return value.bytes;
        }
    };

    private static final Paint DRAW_PAINT = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final RectF TMP_DST = new RectF();

    private GlassLabPixels() {}

    public static void clearCache() {
        CACHE.evictAll();
    }

    private static final class Entry {
        final Bitmap bitmap;
        final float padPx;
        final int bytes;

        Entry(Bitmap bitmap, float padPx) {
            this.bitmap = bitmap;
            this.padPx = padPx;
            this.bytes = bitmap.getByteCount();
        }
    }

    /**
     * Draws the cached optical relief layer around {@code body} at its exact pixel dimensions.
     * Returns true if drawn, false if geometry is invalid or rim brightness is 0.
     */
    public static boolean draw(@NonNull Canvas canvas, @NonNull RectF body, float radiusPx,
                               int role, boolean isDark, float alpha) {
        final float wPx = body.width();
        final float hPx = body.height();
        if (wPx < 2f || hPx < 2f || alpha <= 0.004f) {
            return false;
        }
        final float rimScale = Math.max(0f, Math.min(2f, LagramConfig.glassTopBottomWhiteRim / 100f));
        final float modeHighlight = isDark
                ? Math.max(0f, Math.min(2f, LagramConfig.glassDarkHighlight / 100f))
                : Math.max(0f, Math.min(2f, LagramConfig.glassLightHighlight / 100f));
        final float effectiveRim = rimScale * modeHighlight;
        if (effectiveRim <= 0.005f) {
            return false;
        }

        // Quantize width/height to 4px buckets and radius to 2px buckets so resize/typing animations
        // hit the LruCache instead of baking on every 120Hz frame, while GPU bilinear scaling stays crisp.
        final int qw = Math.max(4, (Math.round(wPx) + 2) & ~3);
        final int qh = Math.max(4, (Math.round(hPx) + 2) & ~3);
        // Avoid baking huge full-screen sheets pixel-by-pixel; cap to controls/bars/cards <= 1600px
        if (qw > 1600 || qh > 720) {
            return false;
        }
        final int qr = Math.max(2, (Math.round(Math.min(radiusPx, Math.min(wPx, hPx) * 0.5f)) + 1) & ~1);
        final boolean circular = LagramConfig.glassCircularCurve;
        final int rimBucket = Math.round(Math.min(2f, effectiveRim) * 20f);
        final int densityBucket = Math.round(Math.max(1f, AndroidUtilities.density) * 10f);

        final long key = makeKey(qw, qh, qr, role, isDark, circular, rimBucket, densityBucket);
        Entry entry = CACHE.get(key);
        if (entry == null) {
            entry = bake(qw, qh, qr, role, isDark, circular, rimBucket / 20f);
            CACHE.put(key, entry);
        }

        final int drawAlpha = Math.max(0, Math.min(255, Math.round(255f * Math.min(1f, alpha))));
        if (drawAlpha == 0) {
            return false;
        }
        DRAW_PAINT.setAlpha(drawAlpha);
        TMP_DST.set(
                body.left - entry.padPx,
                body.top - entry.padPx,
                body.right + entry.padPx,
                body.bottom + entry.padPx
        );
        canvas.drawBitmap(entry.bitmap, null, TMP_DST, DRAW_PAINT);
        return true;
    }

    private static long makeKey(int w, int h, int r, int role, boolean dark, boolean circular, int rimBucket, int densityBucket) {
        long k = 0xcbf29ce484222325L;
        k = mix(k, w);
        k = mix(k, h);
        k = mix(k, r);
        k = mix(k, role);
        k = mix(k, dark ? 1 : 0);
        k = mix(k, circular ? 1 : 0);
        k = mix(k, rimBucket);
        k = mix(k, densityBucket);
        return k;
    }

    private static long mix(long k, int v) {
        k ^= v;
        return k * 0x100000001b3L;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static int byteVal(float v) {
        return Math.round(255f * clamp01(v));
    }

    private static Entry bake(int widthPx, int heightPx, int radiusPx, int role, boolean dark, boolean circular, float rimBoost) {
        // Bake at up to 1.75x effective pixel resolution to keep baking <1.5ms & low RAM while staying crisp on QHD displays
        final float density = Math.max(1f, AndroidUtilities.density);
        final float bakeRatio = density > 1.9f ? (1.75f / density) : 1.0f;
        final int width = Math.max(2, Math.round(widthPx * bakeRatio));
        final int height = Math.max(2, Math.round(heightPx * bakeRatio));
        final float radius = radiusPx * bakeRatio;
        final float scale = (density * bakeRatio) / 3.0f; // 1 design unit = 1/3 dp

        final int pad = (int) Math.ceil(5.0 * scale);
        final int stride = width + 2 * pad;
        final int rows = height + 2 * pad;
        final int[] pixels = new int[stride * rows];

        final float w = width / scale;
        final float h = height / scale;
        final float r = Math.min(radius / scale, Math.min(w, h) * 0.5f);
        final boolean disk = Math.abs(width - height) <= 2;
        final boolean field = role == ROLE_FIELD;
        final boolean card = role == ROLE_CARD;

        final float top = card ? 0.53f : field ? 0.51f : disk ? 0.59f : 0.57f;
        final float bottom = card ? 0.48f : field ? 0.59f : disk ? 0.50f : 0.48f;
        final double exponent = card ? 2.46 : (circular ? 2.0 : (w > h ? 2.14 : 2.0));
        final double invExp = 1.0 / exponent;
        final double sigma = Math.sqrt((dark ? 0.88 : 1.92) + 1.0 / (scale * scale * 6.0));
        final double invSigma = 1.0 / sigma;
        final float maxInteriorDepth = dark ? 24f : 48f;

        for (int j = 0; j < rows; j++) {
            final float y = (j - pad + 0.5f) / scale;
            final float dy = Math.max(0f, Math.abs(y - h * 0.5f) - h * 0.5f + r);
            boolean reuse = false;
            float base = 0f, gain = 0f, transmission = 0f, ink = 0f;
            final int rowOffset = j * stride;

            for (int i = 0; i < stride; i++) {
                final float x = (i - pad + 0.5f) / scale;
                final float dx = Math.max(0f, Math.abs(x - w * 0.5f) - w * 0.5f + r);
                final boolean cached = (dx == 0f) && reuse;

                if (!cached) {
                    final double len;
                    if (dx > 0f && dy > 0f) {
                        len = (exponent == 2.0)
                                ? Math.hypot(dx, dy)
                                : Math.pow(Math.pow(dx, exponent) + Math.pow(dy, exponent), invExp);
                    } else {
                        len = dx + dy;
                    }
                    final float d = (float) (r - len);
                    if (d < -5f || d > maxInteriorDepth) {
                        base = 0f;
                        gain = 0f;
                        transmission = 0f;
                        ink = 0f;
                        reuse = (dx == 0f);
                        continue;
                    }

                    final double nx = dx == 0f ? 0.0
                            : (x < w * 0.5f ? -1.0 : 1.0) * (exponent == 2.0 ? (dx / len) : Math.pow(dx / len, exponent - 1.0));
                    final double ny = dy == 0f ? 0.0
                            : (y < h * 0.5f ? -1.0 : 1.0) * (exponent == 2.0 ? (dy / len) : Math.pow(dy / len, exponent - 1.0));
                    double norm = Math.hypot(nx, ny);
                    if (norm == 0.0) norm = 1.0;

                    final float side = (float) ((nx / norm) * (nx / norm));
                    final float up = (float) (0.5 - 0.5 * (ny / norm));
                    final float depth = (float) (Math.max(0f, d) / norm);
                    final float edge = (float) Math.exp(-depth / 11.0);
                    final float t = clamp01((float) (0.5 + d * scale / norm));
                    final float coverage = t * t * (3f - 2f * t);

                    final double outerBase = dark
                            ? (0.07 + 0.34 * side + 0.045 * (1f - up))
                            : (0.042 + 0.195 * side + 0.026 * (1f - up));
                    final float outer = (float) (outerBase * Math.exp(-Math.pow((d + 0.80) / 1.42, 2.0)));
                    if (coverage == 0f && outer < 0.002f) {
                        reuse = false;
                        continue;
                    }

                    final double line = dark
                            ? Math.exp(-Math.pow((depth - 1.15) * invSigma, 2.0)) * 1.05 * invSigma
                            : Math.exp(-Math.pow((depth - 1.45) * invSigma, 2.0)) * 1.39 * invSigma;
                    final double shoulder = Math.exp(-depth / (dark ? (1.8 + 1.3 * up) : (8.0 + 3.2 * up)));
                    final double axial = Math.pow(Math.max(0.0, 1.0 - side), dark ? 0.85 : 0.94);
                    final float filament = bottom + (top - bottom) * up;
                    final float along = dx == 0f ? 0.5f : (x / w);
                    final float keyDir = up * (1f - along) + (1f - up) * along;

                    if (dark) {
                        base = (float) (axial * (filament * (0.90 + 0.18 * keyDir) * line + (0.042 + 0.028 * up) * shoulder)
                                + 0.14 * side * line);
                        if (base > 0.72f) base = 0.72f;
                    } else {
                        base = (float) (axial * (filament * (0.94 + 0.12 * keyDir) * line + (0.138 + 0.049 * up) * shoulder)
                                + axial * (0.084 * line + 0.062 * shoulder)
                                + 0.045 * edge * (1f - side));
                        if (base > 0.95f) base = 0.95f;
                    }

                    gain = dx == 0f ? (float) (filament * 0.12 * (1f - 2f * up) * line) : 0f;

                    final double occ = side * (7.2 * Math.exp(-depth / 1.6) + 1.6 * edge);
                    final float shadow = clamp01((float) (occ / (dark ? 220.0 : 210.0)));

                    transmission = coverage * (1f - shadow);
                    ink = shadow * coverage + outer * (1f - coverage);
                    reuse = (dx == 0f);
                }

                if (cached && base == 0f && ink == 0f) {
                    continue;
                }
                float shine = cached ? (base + gain * (x / w - 0.5f)) : base;
                shine = Math.min(dark ? 0.76f : 0.98f, shine * rimBoost);
                final float light = transmission * shine * (dark ? 0.72f : 1.0f);
                final float alpha = clamp01(light + ink);
                if (alpha > 0.002f) {
                    final int aByte = byteVal(alpha);
                    final int gray = byteVal(light / alpha);
                    pixels[rowOffset + i] = (aByte << 24) | (gray << 16) | (gray << 8) | gray;
                }
            }
        }

        final Bitmap bmp = Bitmap.createBitmap(pixels, stride, rows, Bitmap.Config.ARGB_8888);
        bmp.prepareToDraw();
        return new Entry(bmp, pad / bakeRatio);
    }
}
