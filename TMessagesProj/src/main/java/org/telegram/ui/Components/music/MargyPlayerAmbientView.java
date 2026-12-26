package org.telegram.ui.Components.music;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/**
 * Fondo ambiental difuminado extraido de `Lorg/telegram/ui/MargyPlayerAmbient`.
 *
 * Algoritmo exacto del APK (API 21+, sin shaders ni RenderScript):
 * - Dibuja la portada dentro de un bitmap `64x64` centrado en `[15, 15, 49, 49]`.
 * - Aplica `ColorMatrix.setSaturation(1.35f)`.
 * - Ejecuta 3 pasadas de box-blur separable premultiplicado con radios `7, 7, 6`.
 * - Crossfade suave de `500ms` entre portadas + respiracion sutil opcional + toggle suave `setAmbientEnabled`.
 */
public class MargyPlayerAmbientView extends View {

    private static final int GLOW_SIZE = 64;
    private static final long FADE_MS = 500L;
    private static final long TOGGLE_MS = 260L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF destRect = new RectF();

    private Bitmap glow;
    private Bitmap oldGlow;
    private long fadeStart;
    private float strength = 0.65f;
    private boolean breathing = true;
    private boolean ambientEnabled = true;
    private float toggleFrom = 1f;
    private float toggleTo = 1f;
    private long toggleStart = 0L;

    public MargyPlayerAmbientView(Context context) {
        super(context);
    }

    public void setStrength(float strength) {
        this.strength = Math.max(0f, Math.min(1f, strength));
        invalidate();
    }

    public void setBreathing(boolean breathing) {
        this.breathing = breathing;
        invalidate();
    }

    public void setAmbientEnabled(boolean enabled) {
        if (this.ambientEnabled == enabled) return;
        float cur = currentToggleFactor(SystemClock.uptimeMillis());
        this.ambientEnabled = enabled;
        this.toggleFrom = cur;
        this.toggleTo = enabled ? 1f : 0f;
        this.toggleStart = SystemClock.uptimeMillis();
        invalidate();
    }

    public boolean isAmbientEnabled() {
        return ambientEnabled;
    }

    private float currentToggleFactor(long now) {
        if (toggleStart == 0L) return ambientEnabled ? 1f : 0f;
        float t = Math.min(1f, Math.max(0f, (now - toggleStart) / (float) TOGGLE_MS));
        return toggleFrom + (toggleTo - toggleFrom) * t;
    }

    public void setSource(Bitmap cover) {
        if (cover == null || cover.isRecycled()) {
            swap(null);
            return;
        }
        swap(makeGlow(cover));
    }

    private void swap(Bitmap next) {
        oldGlow = glow;
        glow = next;
        fadeStart = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        long now = SystemClock.uptimeMillis();
        float toggleFactor = currentToggleFactor(now);
        boolean toggleAnimating = toggleStart != 0L && (now - toggleStart) < TOGGLE_MS;
        if (toggleFactor <= 0.002f && !toggleAnimating) {
            return;
        }

        float fade = Math.min(1f, Math.max(0f, (now - fadeStart) / (float) FADE_MS));

        float scale = 1.0f;
        if (breathing && glow != null) {
            scale = 1.06f + 0.04f * (float) Math.sin((now % 8000L) / 8000.0 * Math.PI * 2.0);
        }
        float dw = w * scale;
        float dh = h * scale;
        destRect.set((w - dw) * 0.5f, (h - dh) * 0.5f, (w + dw) * 0.5f, (h + dh) * 0.5f);

        float effStrength = strength * toggleFactor;
        if (oldGlow != null && fade < 1f) {
            paint.setAlpha(Math.round(255f * effStrength * (1f - fade)));
            canvas.drawBitmap(oldGlow, null, destRect, paint);
        } else if (oldGlow != null && fade >= 1f) {
            oldGlow = null;
        }
        if (glow != null) {
            paint.setAlpha(Math.round(255f * effStrength * fade));
            canvas.drawBitmap(glow, null, destRect, paint);
        }
        boolean visible = isAttachedToWindow() && getWindowVisibility() == View.VISIBLE && isShown();
        if (visible && (toggleAnimating || (oldGlow != null && fade < 1f) || (breathing && glow != null && ambientEnabled))) {
            postInvalidateOnAnimation();
        }
    }

    /** Exacto a `MargyPlayerAmbient.makeGlow`: 64x64, [15..49], sat=1.35, blurs 7,7,6. */
    public static Bitmap makeGlow(Bitmap source) {
        if (source == null || source.isRecycled()) return null;
        Bitmap sw = MargyCoverArtHelper.ensureSoftwareBitmap(source);
        if (sw == null) return null;
        try {
            Bitmap out = Bitmap.createBitmap(GLOW_SIZE, GLOW_SIZE, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(1.35f);
            p.setColorFilter(new ColorMatrixColorFilter(cm));
            c.drawBitmap(sw, null, new Rect(15, 15, 49, 49), p);

            int[] pixels = new int[GLOW_SIZE * GLOW_SIZE];
            out.getPixels(pixels, 0, GLOW_SIZE, 0, 0, GLOW_SIZE, GLOW_SIZE);
            boxBlur(pixels, GLOW_SIZE, GLOW_SIZE, 7);
            boxBlur(pixels, GLOW_SIZE, GLOW_SIZE, 7);
            boxBlur(pixels, GLOW_SIZE, GLOW_SIZE, 6);
            out.setPixels(pixels, 0, GLOW_SIZE, 0, 0, GLOW_SIZE, GLOW_SIZE);
            return out;
        } finally {
            if (sw != source && !sw.isRecycled()) {
                sw.recycle();
            }
        }
    }

    private static void boxBlur(int[] px, int w, int h, int radius) {
        int size = w * h;
        float[] a = new float[size], r = new float[size], g = new float[size], b = new float[size];
        float[] a2 = new float[size], r2 = new float[size], g2 = new float[size], b2 = new float[size];
        for (int i = 0; i < size; i++) {
            int c = px[i];
            float fa = ((c >>> 24) & 0xFF) / 255f;
            a[i] = fa;
            r[i] = ((c >>> 16) & 0xFF) * fa;
            g[i] = ((c >>> 8) & 0xFF) * fa;
            b[i] = (c & 0xFF) * fa;
        }
        blurPass(a, r, g, b, a2, r2, g2, b2, w, h, radius, true);
        blurPass(a2, r2, g2, b2, a, r, g, b, w, h, radius, false);
        for (int i = 0; i < size; i++) {
            float fa = Math.max(0f, Math.min(1f, a[i]));
            int ia = Math.round(fa * 255f);
            int ir = fa > 0.001f ? Math.min(255, Math.round(r[i] / fa)) : 0;
            int ig = fa > 0.001f ? Math.min(255, Math.round(g[i] / fa)) : 0;
            int ib = fa > 0.001f ? Math.min(255, Math.round(b[i] / fa)) : 0;
            px[i] = (ia << 24) | (ir << 16) | (ig << 8) | ib;
        }
    }

    private static void blurPass(
            float[] sa, float[] sr, float[] sg, float[] sb,
            float[] da, float[] dr, float[] dg, float[] db,
            int w, int h, int radius, boolean horizontal
    ) {
        int outer = horizontal ? h : w;
        int inner = horizontal ? w : h;
        float inv = 1f / (radius * 2 + 1);
        for (int o = 0; o < outer; o++) {
            float sumA = 0, sumR = 0, sumG = 0, sumB = 0;
            for (int k = -radius; k <= radius; k++) {
                int ck = Math.max(0, Math.min(inner - 1, k));
                int idx = horizontal ? (o * w + ck) : (ck * w + o);
                sumA += sa[idx]; sumR += sr[idx]; sumG += sg[idx]; sumB += sb[idx];
            }
            for (int i = 0; i < inner; i++) {
                int outIdx = horizontal ? (o * w + i) : (i * w + o);
                da[outIdx] = sumA * inv;
                dr[outIdx] = sumR * inv;
                dg[outIdx] = sumG * inv;
                db[outIdx] = sumB * inv;
                int rem = Math.max(0, Math.min(inner - 1, i - radius));
                int add = Math.max(0, Math.min(inner - 1, i + radius + 1));
                int ri = horizontal ? (o * w + rem) : (rem * w + o);
                int ai = horizontal ? (o * w + add) : (add * w + o);
                sumA += sa[ai] - sa[ri];
                sumR += sr[ai] - sr[ri];
                sumG += sg[ai] - sg[ri];
                sumB += sb[ai] - sb[ri];
            }
        }
    }
}
