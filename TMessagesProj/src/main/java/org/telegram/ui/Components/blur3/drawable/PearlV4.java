package org.telegram.ui.Components.blur3.drawable;

import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.ui.ActionBar.Theme;

/**
 * Ultra-lightweight, auto-adaptive PearlV4 Liquid Rim Lite engine for Lagram's native default UI.
 * <p>
 * Performance contract (120 FPS, lighter than official Telegram):
 * - Zero AGSL / RuntimeShader compilation or per-frame GPU shader passes.
 * - Zero procedural bitmap allocations and zero per-frame Paint/Path/Shader allocations.
 * - Reuses Telegram's single shared downscaled blur pass on floating pills/orbs/popups and paints
 *   only a cached 1px continuous 155-degree optical specular rim + adaptive background-tinted veil.
 * - Zero blur on scrollable cards (Home chats, Profile info, Settings): draws only adaptive card
 *   surface + hairline 1px continuous optical rim.
 */
public final class PearlV4 {
    public static final int CONTROL = 1, FIELD = 2, CLIP = 3, MIC = 4, STICKER = 5;

    public static final PearlV4 SHARED = new PearlV4();

    private static final int GRAD_CACHE_SIZE = 16;
    private static final float[] RIM_STOPS = new float[]{0.0f, 0.28f, 0.58f, 1.0f};

    private static final Path CLIP_PATH = buildClipPath();
    private static final Path MIC_PATH = buildMicPath();
    private static final Path STICKER_PATH = buildStickerPath();

    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF strokeRect = new RectF();
    private final RectF popupRect = new RectF();
    private final Path tmpPath = new Path();
    private final float[] tmpRadii = new float[8];

    // Zero-boxing fixed-size LRU cache for 155-deg optical rim LinearGradients (0 GC pressure during scroll)
    private final long[] gradKeys = new long[GRAD_CACHE_SIZE];
    private final LinearGradient[] gradValues = new LinearGradient[GRAD_CACHE_SIZE];
    private int gradCursor;

    // Cached adaptive palette keyed by (bgHint, accent, night)
    private boolean paletteValid;
    private int cachedBgHint;
    private int cachedAccent;
    private boolean cachedNight;
    private int veilColor;
    private int popupFillColor;
    private int cardFillColor;
    private int rimC0, rimC1, rimC2, rimC3;
    private int cardRimC0, cardRimC1, cardRimC2, cardRimC3;
    private int iconColor;

    public static void clearCache() {
        SHARED.invalidateCache();
        LagramMaterial3Expressive.clearCache();
    }

    private void invalidateCache() {
        paletteValid = false;
        for (int i = 0; i < GRAD_CACHE_SIZE; i++) {
            gradKeys[i] = 0L;
            gradValues[i] = null;
        }
        gradCursor = 0;
    }

    public PearlV4() {
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
        fillPaint.setStyle(Paint.Style.FILL);
        rimPaint.setStyle(Paint.Style.STROKE);
        shadowPaint.setStyle(Paint.Style.FILL);
    }

    private static int safeThemeColor(int key, int fallback) {
        try {
            return Theme.getCurrentTheme() != null ? Theme.getColor(key) : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private void ensureAdaptivePalette(int bgColorHint, boolean night) {
        final int baseBg = Color.alpha(bgColorHint) >= 24
                ? (bgColorHint | 0xFF000000)
                : safeThemeColor(Theme.key_windowBackgroundWhite, night ? 0xFF0E1216 : 0xFFFFFFFF);
        final int accent = safeThemeColor(Theme.key_chats_actionBackground, night ? 0xFF60A5FA : 0xFF2563EB);
        if (paletteValid && cachedBgHint == baseBg && cachedAccent == accent && cachedNight == night) {
            return;
        }
        cachedBgHint = baseBg;
        cachedAccent = accent;
        cachedNight = night;
        paletteValid = true;

        final double lum = ColorUtils.calculateLuminance(baseBg);
        final boolean lightSurface = !night || lum > 0.56;

        final int r = Color.red(baseBg);
        final int g = Color.green(baseBg);
        final int b = Color.blue(baseBg);

        if (lightSurface) {
            // Auto-adapted for pure white and bright pastel/colored backgrounds:
            // Cool pearl translucent veil + crisp white top-left crest + subtle dark-slate counter-rim
            final int pr = Math.min(255, Math.round(r * 0.86f + 255f * 0.14f));
            final int pg = Math.min(255, Math.round(g * 0.86f + 255f * 0.14f));
            final int pb = Math.min(255, Math.round(b * 0.84f + 255f * 0.16f));
            veilColor = Color.argb(148, pr, pg, pb);
            popupFillColor = Color.argb(226, pr, pg, pb);
            cardFillColor = lum > 0.90
                    ? Color.argb(232, 244, 247, 252)
                    : Color.argb(214, Math.min(255, pr + 4), Math.min(255, pg + 4), Math.min(255, pb + 4));

            rimC0 = 0xF5FFFFFF; // 96% crisp white top-left specular
            rimC1 = 0x80FFFFFF; // 50% smooth shoulder
            rimC2 = 0x100F172A; // 6% side fade
            rimC3 = 0x240F172A; // 14% subtle cool-slate bottom counter-rim so pill never vanishes on white

            cardRimC0 = 0xE6FFFFFF;
            cardRimC1 = 0x66FFFFFF;
            cardRimC2 = 0x0C0F172A;
            cardRimC3 = 0x1A0F172A;

            iconColor = 0xFF1E293B;
        } else {
            // Auto-adapted for OLED black, dark graphite, and colored dark wallpapers:
            // Lifts pure black slightly into luminous graphite, or harmonizes 18% with colored wallpaper hue
            final boolean isPureOled = lum < 0.012;
            final int baseR = isPureOled ? 30 : Math.min(255, r + 18);
            final int baseG = isPureOled ? 34 : Math.min(255, g + 18);
            final int baseB = isPureOled ? 38 : Math.min(255, b + 20);
            final int tinted = ColorUtils.blendARGB(Color.rgb(baseR, baseG, baseB), accent, isPureOled ? 0.05f : 0.12f);
            final int tr = Color.red(tinted);
            final int tg = Color.green(tinted);
            final int tb = Color.blue(tinted);

            veilColor = Color.argb(118, tr, tg, tb);
            popupFillColor = Color.argb(212, tr, tg, tb);
            cardFillColor = isPureOled
                    ? Color.argb(230, 22, 24, 27)
                    : Color.argb(112, tr, tg, tb);

            rimC0 = 0x5CFFFFFF; // 36% crisp top-left optical specular
            rimC1 = 0x24FFFFFF; // 14% smooth shoulder
            rimC2 = 0x08FFFFFF; // 3% side fade (zero flat-border crescent)
            rimC3 = 0x17FFFFFF; // 9% subtle bottom counter-rim

            cardRimC0 = 0x38FFFFFF;
            cardRimC1 = 0x14FFFFFF;
            cardRimC2 = 0x05FFFFFF;
            cardRimC3 = 0x10FFFFFF;

            iconColor = 0xFFF1F5F9;
        }
    }

    @ColorInt
    public int resolveIconColor(boolean dark) {
        if (LagramConfig.materialExpressiveStyleEnabled) {
            return LagramMaterial3Expressive.SHARED.resolveIconColor(dark);
        }
        ensureAdaptivePalette(0, dark);
        return iconColor;
    }

    @ColorInt
    public int resolveCardFillColor(int bgColorHint, boolean dark) {
        ensureAdaptivePalette(bgColorHint, dark);
        return cardFillColor;
    }

    private LinearGradient getOrCreateRimGradient(float w, float h, int c0, int c1, int c2, int c3) {
        final int qw = Math.max(1, Math.round(w * 0.25f));
        final int qh = Math.max(1, Math.round(h * 0.25f));
        final long key = (((long) qw) << 44) ^ (((long) qh) << 28) ^ ((c0 & 0xFFFFFFFFL) * 31L) ^ (c3 & 0xFFFFFFFFL);
        for (int i = 0; i < GRAD_CACHE_SIZE; i++) {
            if (gradKeys[i] == key && gradValues[i] != null) {
                return gradValues[i];
            }
        }
        // 155-degree top-left biased optical gradient (matches PearlV4 specular bias without AGSL)
        final LinearGradient g = new LinearGradient(
                0f, 0f, w * 0.62f, h,
                new int[]{c0, c1, c2, c3},
                RIM_STOPS,
                Shader.TileMode.CLAMP
        );
        final int slot = gradCursor;
        gradCursor = (gradCursor + 1) % GRAD_CACHE_SIZE;
        gradKeys[slot] = key;
        gradValues[slot] = g;
        return g;
    }

    private void drawContinuousRim(Canvas canvas, RectF body, @Nullable float[] radii8, float uniformR,
                                   int c0, int c1, int c2, int c3, float alphaFrac) {
        final float strokeW = Math.max(1f, AndroidUtilities.dpf2(1.0f));
        final float half = strokeW * 0.5f;
        if (body.width() <= strokeW * 2f || body.height() <= strokeW * 2f || alphaFrac <= 0.01f) {
            return;
        }
        strokeRect.set(body.left + half, body.top + half, body.right - half, body.bottom - half);
        final LinearGradient grad = getOrCreateRimGradient(strokeRect.width(), strokeRect.height(), c0, c1, c2, c3);
        rimPaint.setShader(grad);
        rimPaint.setStrokeWidth(strokeW);
        rimPaint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * alphaFrac))));

        canvas.save();
        canvas.translate(strokeRect.left, strokeRect.top);
        final float localW = strokeRect.width();
        final float localH = strokeRect.height();
        strokeRect.set(0f, 0f, localW, localH);
        if (radii8 != null && radii8.length >= 8 && !(radii8[0] == radii8[2] && radii8[0] == radii8[4] && radii8[0] == radii8[6])) {
            for (int i = 0; i < 8; i++) {
                tmpRadii[i] = Math.max(0f, radii8[i] - half);
            }
            tmpPath.rewind();
            tmpPath.addRoundRect(strokeRect, tmpRadii, Path.Direction.CW);
            canvas.drawPath(tmpPath, rimPaint);
        } else {
            final float r = Math.max(0f, (radii8 != null && radii8.length >= 1 ? radii8[0] : uniformR) - half);
            canvas.drawRoundRect(strokeRect, r, r, rimPaint);
        }
        canvas.restore();
        rimPaint.setShader(null);
    }

    /**
     * Draws PearlV4 Liquid Rim Lite overlay directly on top of Telegram's single shared blur pass.
     * Adds an ultra-lightweight adaptive translucent tint + continuous 1px optical specular rim.
     */
    public void drawLiquidRimOverlay(Canvas canvas, RectF body, @Nullable float[] radii8,
                                     int bgColorHint, int role, boolean night, int alpha) {
        if (canvas == null || body == null || body.isEmpty() || alpha <= 0) {
            return;
        }
        ensureAdaptivePalette(bgColorHint, night);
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

        drawContinuousRim(canvas, body, radii8, uniformR, rimC0, rimC1, rimC2, rimC3, aFrac);
    }

    /**
     * Draws ONLY the hairline 1px PearlV4 optical rim on scrollable cards (Home chats, Profile, Settings).
     * Zero blur, zero allocations — keeps 120 FPS identical or lighter than official Telegram.
     */
    public void drawCardRim(Canvas canvas, RectF body, float topRadius, float bottomRadius,
                            int bgColorHint, boolean night, float alphaFrac) {
        if (canvas == null || body == null || body.isEmpty() || alphaFrac <= 0.01f) {
            return;
        }
        ensureAdaptivePalette(bgColorHint, night);
        if (Math.abs(topRadius - bottomRadius) <= 0.05f) {
            drawContinuousRim(canvas, body, null, topRadius, cardRimC0, cardRimC1, cardRimC2, cardRimC3, alphaFrac);
        } else {
            tmpRadii[0] = tmpRadii[1] = tmpRadii[2] = tmpRadii[3] = topRadius;
            tmpRadii[4] = tmpRadii[5] = tmpRadii[6] = tmpRadii[7] = bottomRadius;
            drawContinuousRim(canvas, body, tmpRadii, topRadius, cardRimC0, cardRimC1, cardRimC2, cardRimC3, alphaFrac);
        }
    }

    /**
     * Draws an auto-adaptive PearlV4 Liquid Rim popup card for 3-dot overflow menus ({@code ActionBarPopupWindow}).
     */
    public boolean drawPopupBackground(Canvas canvas, Rect bounds, @Nullable Rect paddings,
                                       int bgColorHint, boolean night, int alpha) {
        if (canvas == null || bounds == null || bounds.isEmpty() || alpha <= 0) {
            return false;
        }
        ensureAdaptivePalette(bgColorHint, night);
        final float padL = paddings != null ? paddings.left : 0f;
        final float padT = paddings != null ? paddings.top : 0f;
        final float padR = paddings != null ? paddings.right : 0f;
        final float padB = paddings != null ? paddings.bottom : 0f;
        popupRect.set(bounds.left + padL, bounds.top + padT, bounds.right - padR, bounds.bottom - padB);
        if (popupRect.width() < 4f || popupRect.height() < 4f) {
            return false;
        }
        final float aFrac = Math.max(0f, Math.min(1f, alpha / 255f));
        final float radius = Math.min(AndroidUtilities.dpf2(22f), Math.min(popupRect.width(), popupRect.height()) * 0.5f);

        // Soft ambient drop shadow (single translucent fill, zero expensive blur filter)
        shadowPaint.setColor(night ? 0x52000000 : 0x1F0F172A);
        shadowPaint.setAlpha(Math.round(Color.alpha(shadowPaint.getColor()) * aFrac));
        strokeRect.set(popupRect);
        strokeRect.offset(0f, AndroidUtilities.dpf2(3f));
        canvas.drawRoundRect(strokeRect, radius, radius, shadowPaint);

        fillPaint.setColor(popupFillColor);
        fillPaint.setAlpha(Math.round(Color.alpha(popupFillColor) * aFrac));
        canvas.drawRoundRect(popupRect, radius, radius, fillPaint);

        drawContinuousRim(canvas, popupRect, null, radius, rimC0, rimC1, rimC2, rimC3, aFrac);
        return true;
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

        iconPaint.setColor(resolveIconColor(dark));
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
        if (LagramConfig.materialExpressiveStyleEnabled) {
            LagramMaterial3Expressive.SHARED.drawSurface(canvas, body, cap, role, night, alpha);
            return;
        }
        tmpRadii[0] = tmpRadii[1] = tmpRadii[2] = tmpRadii[3] = cap;
        tmpRadii[4] = tmpRadii[5] = tmpRadii[6] = tmpRadii[7] = cap;
        drawLiquidRimOverlay(canvas, body, tmpRadii, 0, role, night, alpha);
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

    public void drawLiquidSendBridge(Canvas canvas, RectF pillBody, float pillRadius,
                                     float circleCx, float circleCy, float circleR,
                                     float kMeta, boolean night, float alpha) {
        if (canvas == null || pillBody == null || pillBody.isEmpty() || alpha <= 0.001f || circleR < 1f) {
            return;
        }
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha));
        final float cap = Math.min(Math.min(pillBody.width(), pillBody.height()) * 0.5f,
                pillRadius > 0f ? pillRadius : pillBody.height() * 0.5f);
        if (LagramConfig.materialExpressiveStyleEnabled) {
            LagramMaterial3Expressive.SHARED.drawLiquidSendBridge(
                    canvas, pillBody, cap, circleCx, circleCy, circleR, kMeta, night, clampedAlpha);
            return;
        }
        ensureAdaptivePalette(0, night);
        fillPaint.setColor(veilColor);
        fillPaint.setAlpha(Math.round(Math.min(230, Color.alpha(veilColor) + 32) * clampedAlpha));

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
        canvas.drawPath(tmpPath, fillPaint);

        // Continuous PearlV4 optical rim on both pill and send/mic orb
        drawContinuousRim(canvas, pillBody, null, cap, rimC0, rimC1, rimC2, rimC3, clampedAlpha);
        popupRect.set(circleCx - circleR, circleCy - circleR, circleCx + circleR, circleCy + circleR);
        drawContinuousRim(canvas, popupRect, null, circleR, rimC0, rimC1, rimC2, rimC3, clampedAlpha);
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
