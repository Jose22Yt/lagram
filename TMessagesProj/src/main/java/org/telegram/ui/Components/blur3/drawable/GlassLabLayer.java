package org.telegram.ui.Components.blur3.drawable;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.LruCache;

/** Cached optical relief layer with bounded cross-pill LRU sharing. Never reads the chat framebuffer. */
final class GlassLabLayer {
    private static final int MAX_CACHE_BYTES = 6 * 1024 * 1024;
    private static final LruCache<String, Bitmap> SHARED_CACHE = new LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value != null ? value.getAllocationByteCount() : 0;
        }
    };

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint fallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private Bitmap bitmap;
    private int width, height, kind, pad;
    private int whiteRim = 100, blackRim = 100;
    private float density, radius;
    private boolean dark, gpu;

    void draw(Canvas canvas, RectF rect, float corner, float dpi, int role, boolean night, int alpha, boolean live) {
        final int w = Math.round(rect.width());
        final int h = Math.round(rect.height());
        if (alpha <= 0 || w <= 0 || h <= 0 || dpi <= 0f) return;
        if (corner <= 0f || w > 8192 || h > 8192 || (long) w * h > 4000000L || dpi > 24f) {
            fallbackPaint.setColor(night ? 0xd1272727 : 0x66ffffff);
            fallbackPaint.setAlpha(Math.round(fallbackPaint.getAlpha() * (alpha / 255f)));
            canvas.drawRoundRect(rect, Math.max(0f, corner), Math.max(0f, corner), fallbackPaint);
            return;
        }
        final int curWhiteRim = org.telegram.messenger.LagramConfig.glassTopBottomWhiteRim;
        final int curBlackRim = org.telegram.messenger.LagramConfig.glassSideBlackRim;
        final double scale = dpi / 3.0;
        if (gpu != live || bitmap == null || bitmap.isRecycled() || w != width || h != height
                || Math.abs(radius - corner) > 0.25f || kind != role || dark != night || density != dpi
                || whiteRim != curWhiteRim || blackRim != curBlackRim) {
            pad = GlassLabPixels.padding(scale);
            final int cornerQ = Math.round(corner * 4f);
            final int dpiQ = Math.round(dpi * 100f);
            final String key = w + "x" + h + ":" + cornerQ + ":" + dpiQ + ":" + role + ":" + (night ? 1 : 0) + ":" + (live ? 1 : 0) + ":" + curWhiteRim + ":" + curBlackRim;
            Bitmap cached = SHARED_CACHE.get(key);
            if (cached == null || cached.isRecycled()) {
                final int[] data = GlassLabPixels.render(w, h, corner, scale, role, night, live, curWhiteRim / 100.0, curBlackRim / 100.0);
                cached = Bitmap.createBitmap(data, w + 2 * pad, h + 2 * pad, Bitmap.Config.ARGB_8888);
                SHARED_CACHE.put(key, cached);
            }
            bitmap = cached;
            gpu = live;
            width = w;
            height = h;
            radius = corner;
            kind = role;
            dark = night;
            density = dpi;
            whiteRim = curWhiteRim;
            blackRim = curBlackRim;
        }
        dst.set(rect);
        dst.inset(-pad, -pad);
        bitmapPaint.setAlpha(alpha);
        canvas.drawBitmap(bitmap, null, dst, bitmapPaint);
    }
}
