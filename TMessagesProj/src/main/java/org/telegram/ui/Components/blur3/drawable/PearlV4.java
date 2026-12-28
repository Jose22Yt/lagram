package org.telegram.ui.Components.blur3.drawable;

import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.ui.ActionBar.Theme;

/** Adaptive Pearl surfaces for floating controls and cards. */
public final class PearlV4 {
    public static final int CONTROL = 1, FIELD = 2, CLIP = 3, MIC = 4, STICKER = 5;

    public static final PearlV4 SHARED = new PearlV4();

    private static final Path CLIP_PATH = buildClipPath();
    private static final Path MIC_PATH = buildMicPath();
    private static final Path STICKER_PATH = buildStickerPath();

    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect localBounds = new Rect();
    private final LagramReferenceGlass menu = new LagramReferenceGlass();
    // Each entry now owns only a path and shaders, independent of pixel count.
    private final android.util.LruCache<Long, LagramReferenceGlass> chips = new android.util.LruCache<>(48);

    public void drawChip(Canvas canvas, RectF body, boolean night, float opacity) {
        drawChip(canvas, body, night, opacity, 0f);
    }

    public void drawChip(Canvas canvas, RectF body, boolean night, float opacity, float customRadius) {
        drawChip(canvas, body, night, opacity, customRadius, null);
    }

    public void drawChip(Canvas canvas, RectF body, boolean night, float opacity, float customRadius,
                         @Nullable Theme.ResourcesProvider provider) {
        if (body == null || body.isEmpty() || opacity <= 0f) return;
        int width = Math.max(1, Math.round(body.width()));
        int height = Math.max(1, Math.round(body.height()));
        int radPx = customRadius > 0f ? Math.max(2, Math.min(254, (Math.round(customRadius) + 1) & ~1)) : 0;
        long key = ((long) (width & 0xFFFF) << 40) | ((long) (height & 0xFFFF) << 24) | ((long) (radPx & 0xFFFF) << 1) | (night ? 1L : 0L);
        LagramReferenceGlass chip = chips.get(key);
        boolean missing = chip == null;
        if (missing) {
            chip = new LagramReferenceGlass();
            chip.setCardRadius(radPx);
        }
        localBounds.set(0, 0, width, height);
        int save = canvas.save();
        canvas.translate(body.left, body.top);
        canvas.scale(body.width() / width, body.height() / height);
        chip.setTheme(provider, 0);
        try {
            chip.drawMatte(canvas, localBounds, AndroidUtilities.density, night, Math.min(255, Math.round(255 * opacity)));
        } finally {
            chip.setTheme(null, 0);
            canvas.restoreToCount(save);
        }
        if (missing) chips.put(key, chip);
    }
    private final Path pillPath = new Path();
    private final PorterDuffColorFilter pressLight = new PorterDuffColorFilter(0x14ffffff, PorterDuff.Mode.SRC_ATOP);
    private final PorterDuffColorFilter pressDark = new PorterDuffColorFilter(0x14000000, PorterDuff.Mode.SRC_ATOP);
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

    public int drawSegment(Canvas canvas, View host, RectF bounds, Theme.ResourcesProvider provider,
                           boolean dark, float progress, float opacity) {
        return drawPill(canvas, host, bounds, provider, dark, progress, opacity, bounds.height() * .5f);
    }

    /** One silhouette for the entire transition. Neither skin can expose a rectangular backing. */
    public int drawPill(Canvas canvas, View host, RectF bounds, Theme.ResourcesProvider provider,
                        boolean dark, float progress, float opacity, float radius) {
        return drawPill(canvas, host, bounds, PearlAmbient.resolve(provider, dark), progress, opacity, radius);
    }

    public int drawPill(Canvas canvas, View host, RectF bounds, PearlAmbient palette,
                 float progress, float opacity, float radius) {
        return drawShape(canvas, host, bounds, palette, progress, opacity, radius, true, true, false);
    }

    private final float[] segmentCorners = new float[8];

    public int drawConnected(Canvas canvas, View host, RectF bounds, Theme.ResourcesProvider provider,
                             boolean dark, float progress, float opacity, boolean leftEnd, boolean rightEnd,
                             float innerRadius) {
        return drawShape(canvas, host, bounds, PearlAmbient.resolve(provider, dark), progress, opacity,
                innerRadius, leftEnd, rightEnd, true);
    }

    public int drawConnected(Canvas canvas, View host, RectF bounds, PearlAmbient palette,
                             float progress, float opacity, boolean leftEnd, boolean rightEnd,
                             float innerRadius) {
        return drawShape(canvas, host, bounds, palette, progress, opacity, innerRadius, leftEnd, rightEnd, true);
    }

    private int drawShape(Canvas canvas, View host, RectF bounds, PearlAmbient palette, float progress,
                          float opacity, float radius, boolean leftEnd, boolean rightEnd, boolean connected) {
        float t = Math.max(0f, Math.min(1f, progress));
        int ink = palette.pillInk(t);
        if (bounds.isEmpty() || opacity <= 0) return ink;
        PearlAmbient.observe(host);
        float w = bounds.width(), h = bounds.height();
        float r = radius <= 0 ? Math.min(w, h) * .5f : Math.min(radius, Math.min(w, h) * .5f);
        float outer = Math.min(w, h) * .5f;
        pillPath.rewind();
        if (connected) {
            float inner = r + (outer - r) * t;
            for (int i = 0; i < 8; i++) {
                boolean end = (i < 2 || i >= 6) ? leftEnd : rightEnd;
                segmentCorners[i] = end ? outer : inner;
            }
            pillPath.addRoundRect(bounds, segmentCorners, Path.Direction.CW);
        } else {
            pillPath.addRoundRect(bounds, r, r, Path.Direction.CW);
        }
        // Rasterize the SDF texture at constant baseTint & canonical per-side radii so
        // connected segments fill inner corners completely (never a ball inside a square)
        // while keeping ~98% LRU cache hits during drags/springs.
        float baseTint = Math.min(0.50f, LagramConfig.pearlTint * 0.01f);
        float sdfLeftR = connected ? ((leftEnd || t >= 0.96f) ? outer : r) : r;
        float sdfRightR = connected ? ((rightEnd || t >= 0.96f) ? outer : r) : r;
        int effAlpha = Math.round(255 * Math.min(1f, opacity));
        boolean selected = t > 0.01f;
        int save = canvas.save();
        canvas.clipPath(pillPath);
        if (selected && effAlpha < 255) {
            canvas.saveLayerAlpha(bounds, effAlpha);
        }
        if (host != null && host.isPressed()) {
            pillPaint.setColorFilter(palette.dark ? pressLight : pressDark);
        }
        LagramReferenceGlass.drawSdf(canvas, bounds, sdfLeftR, sdfRightR,
                palette.dark, palette.accent, baseTint, selected ? 255 : effAlpha, pillPaint);
        pillPaint.setColorFilter(null);
        if (selected) {
            float accentOverlayAlpha = 26f;
            if (palette.dark) {
                // Keep light custom accents from washing out the selected pill's light text.
                double brightAccent = Math.max(0.0, (ColorUtils.calculateLuminance(palette.accent) - .45) / .55);
                accentOverlayAlpha = 38f - 30f * (float) brightAccent;
            }
            pillPaint.setColor(palette.accent);
            pillPaint.setAlpha(Math.round(accentOverlayAlpha * t));
            canvas.drawRect(bounds, pillPaint);
            pillPaint.setColor(palette.dark ? 0xFFFFFFFF : 0xFF0F172A);
            pillPaint.setAlpha(Math.round((palette.dark ? 28 : 16) * t));
            canvas.drawRect(bounds, pillPaint);
        }
        canvas.restoreToCount(save);
        pillPaint.setAlpha(255);
        return ink;
    }

    /** Background for settings chips and option rows. No second selector behind the material. */
    public static final class OptionBackground extends Drawable {
        private final RectF bounds = new RectF();
        private final Theme.ResourcesProvider provider;
        private final float radius;
        private final boolean selected;
        private int alpha = 255;

        public OptionBackground(Theme.ResourcesProvider provider, float radius, boolean selected) {
            this.provider = provider;
            this.radius = radius;
            this.selected = selected;
        }

        @Override public void draw(Canvas canvas) {
            bounds.set(getBounds());
            View host = getCallback() instanceof View ? (View) getCallback() : null;
            boolean night = provider != null ? provider.isDark() : Theme.isCurrentThemeDark();
            SHARED.drawPill(canvas, host, bounds, provider, night, selected ? 1f : 0f, alpha / 255f, radius);
        }

        @Override public void setAlpha(int value) {
            if (alpha != value) {
                alpha = value;
                invalidateSelf();
            }
        }

        @Override public boolean isStateful() { return true; }
        @Override protected boolean onStateChange(int[] state) { return true; }
        @Override public int getAlpha() { return alpha; }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private final RectF popupRect = new RectF();
    private final Path tmpPath = new Path();

    public static void clearCache() {
        SHARED.chips.evictAll();
        LagramReferenceGlass.clearCache();
        PearlAmbient.clearCache();
        LagramMaterial3Expressive.clearCache();
    }

    public PearlV4() {
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
        fillPaint.setStyle(Paint.Style.FILL);
    }

    public static int ambientAccent(boolean dark) {
        return PearlAmbient.resolve(null, dark).accent;
    }

    @ColorInt
    public int resolveIconColor(boolean dark) {
        return PearlAmbient.resolve(null, dark).ink;
    }

    @ColorInt
    public int resolveCardFillColor(int bgColorHint, boolean dark) {
        return PearlAmbient.resolve(null, dark, bgColorHint).card;
    }

    public void drawLiquidRimOverlay(Canvas canvas, RectF body, @Nullable float[] radii8,
                                     int bgColorHint, int role, boolean night, int alpha) {
        if (canvas == null || body == null || body.isEmpty() || alpha <= 0) {
            return;
        }
        final int veilColor = ColorUtils.setAlphaComponent(PearlAmbient.resolve(null, night, bgColorHint).card, 148);
        final float aFrac = Math.max(0f, Math.min(1f, alpha / 255f));
        final float uniformR = Math.min(body.width(), body.height()) * 0.5f;

        // Subtle adaptive tint veil (slightly denser on FIELD inputs for text legibility)
        final int baseA = Color.alpha(veilColor);
        final int roleBoost = (role == FIELD) ? 24 : 0;
        final int finalVeilA = Math.min(230, Math.round((baseA + roleBoost) * aFrac));
        fillPaint.setColor(veilColor);
        fillPaint.setAlpha(finalVeilA);

        if (radii8 != null && radii8.length >= 8 && !(radii8[0] == radii8[2] && radii8[0] == radii8[4] && radii8[0] == radii8[6])) {
            tmpPath.rewind();
            tmpPath.addRoundRect(body, radii8, Path.Direction.CW);
            canvas.drawPath(tmpPath, fillPaint);
        } else {
            final float r = (radii8 != null && radii8.length >= 1) ? radii8[0] : uniformR;
            canvas.drawRoundRect(body, r, r, fillPaint);
        }

    }

    /** Compatibility entry point. Pearl surfaces no longer draw a border. */
    public void drawRimOnly(Canvas canvas, RectF body, @Nullable float[] radii8,
                            int bgColorHint, boolean night, int alpha) {}

    public void styleDialog(@Nullable View dialogView, int insetPx, boolean dark) {
        styleDialog(dialogView, insetPx, dark, null);
    }

    public void styleDialog(@Nullable View dialogView, int insetPx, boolean dark, Theme.ResourcesProvider provider) {
        if (dialogView == null) {
            return;
        }
        final GradientDrawable gd = new GradientDrawable();
        PearlAmbient palette = PearlAmbient.resolve(provider, dark);
        gd.setOrientation(GradientDrawable.Orientation.TL_BR);
        gd.setColors(new int[]{ColorUtils.blendARGB(palette.card, palette.light,
                LagramConfig.pearlIntensity * .0012f), palette.card});
        gd.setCornerRadius(28f * AndroidUtilities.density);
        final Drawable bg = insetPx > 0 ? new InsetDrawable(gd, insetPx, insetPx, insetPx, insetPx) : gd;
        dialogView.setBackground(bg);
        dialogView.setElevation(8f * AndroidUtilities.density);
    }

    public void drawCardRim(Canvas canvas, RectF body, float topRadius, float bottomRadius,
                            int bgColorHint, boolean night, float alphaFrac) {
        // Scrollable chat/settings list cards must never carry glass or marked borders.
    }

    public boolean drawPopupBackground(Canvas canvas, Rect bounds, @Nullable Rect paddings,
                                       int bgColorHint, boolean night, int alpha) {
        return drawPopupBackground(canvas, bounds, paddings, bgColorHint, night, alpha, null);
    }

    public boolean drawPopupBackground(Canvas canvas, Rect bounds, @Nullable Rect paddings,
                                       int bgColorHint, boolean night, int alpha, Theme.ResourcesProvider provider) {
        if (canvas == null || bounds == null || bounds.isEmpty() || alpha <= 0) {
            return false;
        }
        final float padL = paddings != null ? paddings.left : 0f;
        final float padT = paddings != null ? paddings.top : 0f;
        final float padR = paddings != null ? paddings.right : 0f;
        final float padB = paddings != null ? paddings.bottom : 0f;
        popupRect.set(bounds.left + padL, bounds.top + padT, bounds.right - padR, bounds.bottom - padB);
        if (popupRect.width() < 4f || popupRect.height() < 4f) {
            return false;
        }
        popupRect.round(localBounds);
        menu.setTheme(provider, bgColorHint);
        menu.setCardRadius(AndroidUtilities.dpf2(22f));
        try {
            menu.draw(canvas, localBounds, AndroidUtilities.density, night, false, null, 0f, 0f, alpha);
        } finally {
            menu.setTheme(null, 0);
        }
        return true;
    }

    public void icon(AssetManager assets, Canvas c, int type, boolean dark, int w, int h) {
        drawIcon(c, type, resolveIconColor(dark), w, h, 1f);
    }

    public void studioIcon(Canvas c,int type,boolean lightInk,int size) {
        drawIcon(c,type,lightInk?Color.WHITE:0xff17191b,size,size,1f);
    }

    private void drawIcon(Canvas c,int type,int color,int w,int h,float fitScale) {
        if (type < CLIP || type > STICKER || w <= 0 || h <= 0) {
            return;
        }
        final float minDim = Math.min(w, h);
        final float box = minDim * (type == STICKER ? (65f / 125f) : 1f) * fitScale;
        final float viewSize = (type == STICKER) ? 65f : 125f;
        final float scale = box / viewSize;

        final Path path;
        final float strokeWidth;
        if (type == CLIP) {
            path = CLIP_PATH;
            strokeWidth = 5.5f;
        } else if (type == MIC) {
            path = MIC_PATH;
            strokeWidth = 4.2f;
        } else {
            path = STICKER_PATH;
            strokeWidth = 5.0f;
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
        if (canvas == null || body == null || body.isEmpty() || alpha <= 0) {
            return;
        }
        final float small = Math.min(body.width(), body.height());
        if (small < 1f) {
            return;
        }
        final float cap = Math.min(small * 0.5f, radius > 0f ? radius : small * 0.5f);
        drawChip(canvas, body, night, alpha / 255f, cap);
    }

    public static float liquidCrossfade(float progress) {
        if (progress <= 0.002f || progress >= 0.998f) {
            return 0f;
        }
        final float fadeIn = Math.min(1f, progress / 0.07f);
        final float fadeOut = Math.min(1f, (1f - progress) / 0.07f);
        final float u = Math.max(0f, Math.min(fadeIn, fadeOut));
        return u * u * (3f - 2f * u);
    }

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

    private final RectF bridgeUnionRect = new RectF();

    public void drawLiquidSendBridge(Canvas canvas, RectF pillBody, float pillRadius,
                                     float circleCx, float circleCy, float circleR,
                                     float kMeta, boolean night, float alpha, Theme.ResourcesProvider provider) {
        if (canvas == null || pillBody == null || pillBody.isEmpty() || alpha <= 0.001f || circleR < 1f) {
            return;
        }
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha));
        final float cap = Math.min(Math.min(pillBody.width(), pillBody.height()) * 0.5f,
                pillRadius > 0f ? pillRadius : pillBody.height() * 0.5f);
        PearlAmbient palette = PearlAmbient.resolve(provider, night);

        tmpPath.rewind();
        tmpPath.addRoundRect(pillBody, cap, cap, Path.Direction.CW);
        tmpPath.addCircle(circleCx, circleCy, circleR, Path.Direction.CW);
        if (kMeta > 0.5f && circleCx - circleR > pillBody.right - cap) {
            final float leftX = Math.max(pillBody.left + cap, pillBody.right - cap * 0.6f);
            final float rightX = Math.min(circleCx, circleCx - circleR * 0.2f);
            final float midX = 0.5f * (leftX + rightX);
            final float pinch = Math.max(0f, (rightX - leftX) * 0.16f);
            final float topY = Math.max(pillBody.top, circleCy - circleR);
            final float botY = Math.min(pillBody.bottom, circleCy + circleR);
            tmpPath.moveTo(leftX, topY);
            tmpPath.quadTo(midX, topY + pinch, rightX, topY);
            tmpPath.lineTo(rightX, botY);
            tmpPath.quadTo(midX, botY - pinch, leftX, botY);
            tmpPath.close();
        }
        bridgeUnionRect.set(
                Math.min(pillBody.left, circleCx - circleR),
                Math.min(pillBody.top, circleCy - circleR),
                Math.max(pillBody.right, circleCx + circleR),
                Math.max(pillBody.bottom, circleCy + circleR));
        float baseTint = Math.min(0.50f, LagramConfig.pearlTint * 0.01f);
        int effAlpha = Math.round(255 * clampedAlpha);
        int save = canvas.save();
        canvas.clipPath(tmpPath);
        LagramReferenceGlass.drawSdf(canvas, bridgeUnionRect, Math.min(bridgeUnionRect.width(), bridgeUnionRect.height()) * 0.5f,
                palette.dark, palette.accent, baseTint, effAlpha, pillPaint);
        canvas.restoreToCount(save);
        pillPaint.setShader(null);
        pillPaint.setAlpha(255);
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
}
