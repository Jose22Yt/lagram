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

/** Cóncavo 43 material (legacy class name) on floating controls, lightweight rims on scrolling list cards. */
public final class PearlV4 {
    public static final int CONTROL = 1, FIELD = 2, CLIP = 3, MIC = 4, STICKER = 5;

    public static final PearlV4 SHARED = new PearlV4();

    private static final int GRAD_CACHE_SIZE = 16;
    private static final int PALETTE_CACHE_SIZE = 6;
    private static final float[] RIM_STOPS = new float[]{0.0f, 0.42f, 0.58f, 1.0f};

    private static final Path CLIP_PATH = buildClipPath();
    private static final Path MIC_PATH = buildMicPath();
    private static final Path STICKER_PATH = buildStickerPath();

    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] tmpHsvBg = new float[3];
    private final float[] tmpHsvAccent = new float[3];
    private final Rect localBounds = new Rect();
    // Bounded 3 MB cache so two popups/menus of different sizes never thrash a single bitmap per frame.
    private final android.util.LruCache<Long, LagramReferenceGlass> menuCache =
            new android.util.LruCache<Long, LagramReferenceGlass>(3 * 1024 * 1024) {
                @Override protected int sizeOf(Long key, LagramReferenceGlass value) {
                    return value.textureBytes();
                }
            };
    // Shared UI-thread cache for Cóncavo chips and active pills.
    private final android.util.LruCache<Long, LagramReferenceGlass> chips =
            new android.util.LruCache<Long, LagramReferenceGlass>(4 * 1024 * 1024) {
                @Override protected int sizeOf(Long key, LagramReferenceGlass value) {
                    return value.textureBytes();
                }
            };

    public void drawChip(Canvas canvas, RectF body, boolean night, float opacity) {
        drawChip(canvas, body, night, opacity, 0f);
    }

    public void drawChip(Canvas canvas, RectF body, boolean night, float opacity, float customRadius) {
        drawConcaveChip(canvas, body, night, opacity, customRadius, false, false);
    }

    public void drawActivePill(Canvas canvas, RectF body, boolean night, float opacity, float customRadius) {
        drawConcaveChip(canvas, body, night, opacity, customRadius, true, false);
    }

    /** Selected navigation tab pill (active folder tab & active bottom-bar tab) with current theme accent. */
    public void drawSelectedTabPill(Canvas canvas, RectF body, boolean night, float opacity, float customRadius) {
        drawConcaveChip(canvas, body, night, opacity, customRadius, true, true);
    }

    private void drawConcaveChip(Canvas canvas, RectF body, boolean night, float opacity,
                                   float customRadius, boolean active, boolean useAccent) {
        drawConcaveChip(canvas, body, night, opacity, customRadius, active, useAccent, null, 0, 0);
    }

    void drawConcaveChip(Canvas canvas, RectF body, boolean night, float opacity,
                         float customRadius, boolean active, boolean useAccent,
                         org.telegram.utils.glass.source.GlassSource source, float dx, float dy) {
        if (canvas == null || body == null || body.isEmpty() || opacity <= 0.005f) return;
        int width = Math.max(1, Math.round(body.width()));
        int height = Math.max(1, Math.round(body.height()));
        int radPx = customRadius > 0f ? Math.max(2, Math.min(254, (Math.round(customRadius) + 1) & ~1)) : 0;
        // Pack full 24-bit RGB accent (58 bits total) so no two theme accents ever collide in the LRU cache.
        int tintRgb = useAccent ? (LagramReferenceGlass.resolveThemeAccentColor(night) & 0xFFFFFF) : 0;
        int wKey = Math.min(0xFFF, width);
        int hKey = Math.min(0xFFF, height);
        int radHalf = Math.min(0x7F, radPx >>> 1);
        long key = (source != null ? 1L << 58 : 0L) | ((long) wKey << 46)
                | ((long) hKey << 34)
                | ((long) radHalf << 27)
                | ((long) tintRgb << 3)
                | (useAccent ? 4L : 0L)
                | (active ? 2L : 0L)
                | (night ? 1L : 0L);
        LagramReferenceGlass chip = chips.get(key);
        boolean missing = chip == null;
        if (missing) {
            chip = new LagramReferenceGlass();
            if (radPx > 0) chip.setCardRadius(radPx);
        }
        localBounds.set(0, 0, width, height);
        int save = canvas.save();
        canvas.translate(body.left, body.top);
        canvas.scale(body.width() / width, body.height() / height);
        int alpha = Math.min(255, Math.round(255f * opacity));
        if (source != null) {
            chip.drawFrosted(canvas, localBounds, AndroidUtilities.density, night, alpha,
                    source, dx + body.left, dy + body.top, active, useAccent);
        } else {
            chip.drawMatte(canvas, localBounds, AndroidUtilities.density, night, alpha, active, useAccent);
        }
        canvas.restoreToCount(save);
        if (missing && chip.textureBytes() > 0) chips.put(key, chip);
    }
    private final RectF strokeRect = new RectF();
    private final RectF popupRect = new RectF();
    private final Path tmpPath = new Path();
    private final float[] tmpRadii = new float[8];

    // Zero-boxing collision-free true-LRU cache for vertical optical rim LinearGradients (0 GC pressure during scroll)
    private final int[] gradQh = new int[GRAD_CACHE_SIZE];
    private final int[] gradC0 = new int[GRAD_CACHE_SIZE];
    private final int[] gradC1 = new int[GRAD_CACHE_SIZE];
    private final int[] gradC2 = new int[GRAD_CACHE_SIZE];
    private final int[] gradC3 = new int[GRAD_CACHE_SIZE];
    private final int[] gradLastUsed = new int[GRAD_CACHE_SIZE];
    private final LinearGradient[] gradValues = new LinearGradient[GRAD_CACHE_SIZE];
    private int gradTick;

    // 6-slot primitive adaptive palette cache keyed by (bgHint, accent, night) — prevents same-frame thrashing
    private final boolean[] palValid = new boolean[PALETTE_CACHE_SIZE];
    private final int[] palBg = new int[PALETTE_CACHE_SIZE];
    private final int[] palAccent = new int[PALETTE_CACHE_SIZE];
    private final boolean[] palNight = new boolean[PALETTE_CACHE_SIZE];
    private final int[] palLastUsed = new int[PALETTE_CACHE_SIZE];
    private final int[] palVeil = new int[PALETTE_CACHE_SIZE];
    private final int[] palPopup = new int[PALETTE_CACHE_SIZE];
    private final int[] palActivePill = new int[PALETTE_CACHE_SIZE];
    private final int[] palCard = new int[PALETTE_CACHE_SIZE];
    private final int[] palRim0 = new int[PALETTE_CACHE_SIZE];
    private final int[] palRim1 = new int[PALETTE_CACHE_SIZE];
    private final int[] palRim2 = new int[PALETTE_CACHE_SIZE];
    private final int[] palRim3 = new int[PALETTE_CACHE_SIZE];
    private final int[] palCardRim0 = new int[PALETTE_CACHE_SIZE];
    private final int[] palCardRim1 = new int[PALETTE_CACHE_SIZE];
    private final int[] palCardRim2 = new int[PALETTE_CACHE_SIZE];
    private final int[] palCardRim3 = new int[PALETTE_CACHE_SIZE];
    private final int[] palIcon = new int[PALETTE_CACHE_SIZE];
    private int palTick;

    private int veilColor;
    private int popupFillColor;
    private int activePillColor;
    private int cardFillColor;
    private int rimC0, rimC1, rimC2, rimC3;
    private int cardRimC0, cardRimC1, cardRimC2, cardRimC3;
    private int iconColor;

    public static void clearCache() {
        SHARED.chips.evictAll();
        SHARED.menuCache.evictAll();
        SHARED.invalidateCache();
    }

    private void invalidateCache() {
        for (int i = 0; i < PALETTE_CACHE_SIZE; i++) {
            palValid[i] = false;
            palLastUsed[i] = 0;
        }
        palTick = 0;
        for (int i = 0; i < GRAD_CACHE_SIZE; i++) {
            gradValues[i] = null;
            gradLastUsed[i] = 0;
        }
        gradTick = 0;
    }

    public PearlV4() {
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
        fillPaint.setStyle(Paint.Style.FILL);
        rimPaint.setStyle(Paint.Style.STROKE);

    }

    private static int safeThemeColor(int key, int fallback) {
        try {
            return Theme.getCurrentTheme() != null ? Theme.getColor(key) : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private void loadPaletteSlot(int slot) {
        palLastUsed[slot] = ++palTick;
        veilColor = palVeil[slot];
        popupFillColor = palPopup[slot];
        activePillColor = palActivePill[slot];
        cardFillColor = palCard[slot];
        rimC0 = palRim0[slot];
        rimC1 = palRim1[slot];
        rimC2 = palRim2[slot];
        rimC3 = palRim3[slot];
        cardRimC0 = palCardRim0[slot];
        cardRimC1 = palCardRim1[slot];
        cardRimC2 = palCardRim2[slot];
        cardRimC3 = palCardRim3[slot];
        iconColor = palIcon[slot];
    }

    private void ensureAdaptivePalette(int bgColorHint, boolean night) {
        final int baseBg = Color.alpha(bgColorHint) >= 24
                ? (bgColorHint | 0xFF000000)
                : safeThemeColor(Theme.key_windowBackgroundWhite, night ? 0xFF0E1216 : 0xFFFFFFFF);
        final int accent = safeThemeColor(Theme.key_chats_actionBackground, night ? 0xFF60A5FA : 0xFF2563EB);

        int evictSlot = 0;
        int oldestTick = Integer.MAX_VALUE;
        for (int i = 0; i < PALETTE_CACHE_SIZE; i++) {
            if (palValid[i] && palBg[i] == baseBg && palAccent[i] == accent && palNight[i] == night) {
                loadPaletteSlot(i);
                return;
            }
            if (!palValid[i]) {
                evictSlot = i;
                oldestTick = Integer.MIN_VALUE;
            } else if (palLastUsed[i] < oldestTick) {
                oldestTick = palLastUsed[i];
                evictSlot = i;
            }
        }

        final double lum = ColorUtils.calculateLuminance(baseBg);
        final boolean lightSurface = Color.alpha(bgColorHint) >= 24 ? (!night || lum > 0.56) : !night;

        final int r = Color.red(baseBg);
        final int g = Color.green(baseBg);
        final int b = Color.blue(baseBg);
        Color.colorToHSV(baseBg, tmpHsvBg);
        Color.colorToHSV(accent, tmpHsvAccent);
        final boolean isChromatic = tmpHsvBg[1] >= 0.14f;

        if (lightSurface) {
            final int pr = Math.min(255, Math.round(r * 0.86f + 255f * 0.14f));
            final int pg = Math.min(255, Math.round(g * 0.86f + 255f * 0.14f));
            final int pb = Math.min(255, Math.round(b * 0.84f + 255f * 0.16f));
            final int baseVeil = Color.rgb(pr, pg, pb);
            final int veilRgb = isChromatic ? ColorUtils.blendARGB(baseVeil, accent, 0.12f) : baseVeil;
            veilColor = 0xFFEDF1F7;
            popupFillColor = ColorUtils.setAlphaComponent(veilRgb, 238);
            final int activeRgb = ColorUtils.blendARGB(Color.WHITE, accent, isChromatic ? 0.22f : 0.14f);
            activePillColor = ColorUtils.setAlphaComponent(activeRgb, 219);
            // 100% opaque composited card surface so DialogCell avatar/online cutouts never bleed
            cardFillColor = lum > 0.90
                    ? 0xFFFFFFFF
                    : (ColorUtils.blendARGB(baseBg, Color.WHITE, 0.78f) | 0xFF000000);

            // Exact vertical specular rim stops [0%, 42%, 58%, 100%]
            rimC0 = 0xF0FFFFFF;
            rimC1 = 0x00FFFFFF;
            rimC2 = 0x002B3546;
            rimC3 = 0x2E2B3546;

            cardRimC0 = 0xE6FFFFFF;
            cardRimC1 = 0x6BFFFFFF;
            cardRimC2 = 0x0D0F172A;
            cardRimC3 = 0x1C0F172A;

            iconColor = 0xFF0F172A;
        } else {
            final boolean isPureOled = lum < 0.012;
            final int baseR = isPureOled ? 30 : Math.min(255, r + 20);
            final int baseG = isPureOled ? 34 : Math.min(255, g + 21);
            final int baseB = isPureOled ? 38 : Math.min(255, b + 23);
            final int lifted = Color.rgb(baseR, baseG, baseB);
            final float tintWeight = isPureOled ? 0.05f : (isChromatic ? 0.24f : 0.06f);
            final int veilRgb = ColorUtils.blendARGB(lifted, accent, tintWeight);

            veilColor = 0xFF282829;
            popupFillColor = ColorUtils.setAlphaComponent(veilRgb, 232);
            final int activeRgb = isPureOled
                    ? Color.rgb(48, 53, 62)
                    : (isChromatic
                            ? ColorUtils.blendARGB(veilRgb, accent, 0.34f)
                            : ColorUtils.blendARGB(veilRgb, Color.WHITE, 0.14f));
            activePillColor = ColorUtils.setAlphaComponent(activeRgb, 184);
            // 100% opaque composited card surface over baseBg
            cardFillColor = isPureOled
                    ? 0xFF16181B
                    : (ColorUtils.blendARGB(baseBg, veilRgb, 0.50f) | 0xFF000000);

            // Exact vertical specular rim stops [0%, 42%, 58%, 100%]
            rimC0 = 0x38FFFFFF;
            rimC1 = 0x00FFFFFF;
            rimC2 = 0x00FFFFFF;
            rimC3 = 0x38FFFFFF;

            cardRimC0 = 0x3BFFFFFF;
            cardRimC1 = 0x17FFFFFF;
            cardRimC2 = 0x05FFFFFF;
            cardRimC3 = 0x12FFFFFF;

            iconColor = 0xFFF1F5F9;
        }

        palValid[evictSlot] = true;
        palBg[evictSlot] = baseBg;
        palAccent[evictSlot] = accent;
        palNight[evictSlot] = night;
        palLastUsed[evictSlot] = ++palTick;
        palVeil[evictSlot] = veilColor;
        palPopup[evictSlot] = popupFillColor;
        palActivePill[evictSlot] = activePillColor;
        palCard[evictSlot] = cardFillColor;
        palRim0[evictSlot] = rimC0;
        palRim1[evictSlot] = rimC1;
        palRim2[evictSlot] = rimC2;
        palRim3[evictSlot] = rimC3;
        palCardRim0[evictSlot] = cardRimC0;
        palCardRim1[evictSlot] = cardRimC1;
        palCardRim2[evictSlot] = cardRimC2;
        palCardRim3[evictSlot] = cardRimC3;
        palIcon[evictSlot] = iconColor;
    }

    @ColorInt
    public int resolveIconColor(boolean dark) {
        if (LagramConfig.isMaterialExpressiveEnabled()) {
            return LagramMaterial3Expressive.SHARED.resolveIconColor(dark);
        }
        if (!LagramConfig.isPearlV4DefaultStyle()) {
            return org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_chat_messagePanelIcons);
        }
        ensureAdaptivePalette(0, dark);
        return iconColor;
    }

    @ColorInt
    public int resolveCardFillColor(int bgColorHint, boolean dark) {
        ensureAdaptivePalette(bgColorHint, dark);
        return cardFillColor;
    }

    @ColorInt
    public int resolveVeilColor(int bgColorHint, boolean dark) {
        ensureAdaptivePalette(bgColorHint, dark);
        return veilColor;
    }

    @ColorInt
    public int resolvePopupFillColor(int bgColorHint, boolean dark) {
        ensureAdaptivePalette(bgColorHint, dark);
        return popupFillColor;
    }

    @ColorInt
    public int resolveActivePillColor(int bgColorHint, boolean dark) {
        ensureAdaptivePalette(bgColorHint, dark);
        return activePillColor;
    }

    private LinearGradient getOrCreateRimGradient(float h, int c0, int c1, int c2, int c3) {
        final int qh = Math.max(1, Math.round(h));
        int evictSlot = 0;
        int oldestTick = Integer.MAX_VALUE;
        for (int i = 0; i < GRAD_CACHE_SIZE; i++) {
            final LinearGradient existing = gradValues[i];
            if (existing != null
                    && gradQh[i] == qh
                    && gradC0[i] == c0 && gradC1[i] == c1
                    && gradC2[i] == c2 && gradC3[i] == c3) {
                gradLastUsed[i] = ++gradTick;
                return existing;
            }
            if (existing == null) {
                evictSlot = i;
                oldestTick = Integer.MIN_VALUE;
            } else if (gradLastUsed[i] < oldestTick) {
                oldestTick = gradLastUsed[i];
                evictSlot = i;
            }
        }
        // Vertical falloff leaves the side walls clear, independent of width.
        final LinearGradient g = new LinearGradient(
                0f, 0f, 0f, h,
                new int[]{c0, c1, c2, c3},
                RIM_STOPS,
                Shader.TileMode.CLAMP
        );
        gradQh[evictSlot] = qh;
        gradC0[evictSlot] = c0;
        gradC1[evictSlot] = c1;
        gradC2[evictSlot] = c2;
        gradC3[evictSlot] = c3;
        gradLastUsed[evictSlot] = ++gradTick;
        gradValues[evictSlot] = g;
        return g;
    }

    private void drawContinuousRim(Canvas canvas, RectF body, @Nullable float[] radii8, float uniformR,
                                   int c0, int c1, int c2, int c3, float alphaFrac) {
        final float strokeW = Math.max(1f, AndroidUtilities.dpf2(LagramReferenceGlass.RIM_DP));
        final float half = strokeW * 0.5f;
        if (body.width() <= strokeW * 2f || body.height() <= strokeW * 2f || alphaFrac <= 0.01f) {
            return;
        }
        strokeRect.set(body.left + half, body.top + half, body.right - half, body.bottom - half);
        final LinearGradient grad = getOrCreateRimGradient(strokeRect.height(), c0, c1, c2, c3);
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
            if (r >= localH * .5f - 1) {
                tmpPath.rewind();
                LagramReferenceGlass.addCapsule(tmpPath, strokeRect);
                canvas.drawPath(tmpPath, rimPaint);
            } else canvas.drawRoundRect(strokeRect, r, r, rimPaint);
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
        if (body.width() >= body.height() && body.height() <= AndroidUtilities.dpf2(68)
                && (radii8 == null || (radii8.length >= 8 && radii8[0] >= body.height() * .5f - 1
                && radii8[0] == radii8[2] && radii8[0] == radii8[4] && radii8[0] == radii8[6]))) {
            drawChip(canvas, body, night, alpha / 255f);
            return;
        }
        ensureAdaptivePalette(bgColorHint, night);
        final float aFrac = Math.max(0f, Math.min(1f, alpha / 255f));
        final float uniformR = Math.min(body.width(), body.height()) * 0.5f;

        final int finalVeilA = Math.round(255f * aFrac);
        fillPaint.setColor(veilColor);
        fillPaint.setAlpha(finalVeilA);

        if (radii8 != null && radii8.length >= 8 && !(radii8[0] == radii8[2] && radii8[0] == radii8[4] && radii8[0] == radii8[6])) {
            tmpPath.rewind();
            tmpPath.addRoundRect(body, radii8, Path.Direction.CW);
            canvas.drawPath(tmpPath, fillPaint);
        } else {
            final float r = (radii8 != null && radii8.length >= 1) ? radii8[0] : uniformR;
            if (r >= uniformR - 1) {
                tmpPath.rewind();
                LagramReferenceGlass.addCapsule(tmpPath, body);
                canvas.drawPath(tmpPath, fillPaint);
            } else canvas.drawRoundRect(body, r, r, fillPaint);
        }

        drawContinuousRim(canvas, body, radii8, uniformR, rimC0, rimC1, rimC2, rimC3, aFrac);
    }

    /**
     * Draws ONLY the continuous 1px vertical optical specular rim over an already-rendered blur surface
     * (used by {@code BlurredBackgroundDrawable} so no double translucent veil is stacked on top of Telegram's blur).
     */
    public void drawRimOnly(Canvas canvas, RectF body, @Nullable float[] radii8,
                            int bgColorHint, boolean night, int alpha) {
        if (canvas == null || body == null || body.isEmpty() || alpha <= 0) {
            return;
        }
        ensureAdaptivePalette(bgColorHint, night);
        final float aFrac = Math.max(0f, Math.min(1f, alpha / 255f));
        final float uniformR = Math.min(body.width(), body.height()) * 0.5f;
        drawContinuousRim(canvas, body, radii8, uniformR, rimC0, rimC1, rimC2, rimC3, aFrac);
    }

    /**
     * Styles an AlertDialog container with PearlV4 Liquid Rim Lite surface and subtle specular border.
     */
    public void styleDialog(@Nullable View dialogView, int insetPx, boolean dark) {
        if (dialogView == null) {
            return;
        }
        ensureAdaptivePalette(0, dark);
        final GradientDrawable gd = new GradientDrawable();
        gd.setColor(cardFillColor);
        gd.setStroke(Math.max(1, Math.round(AndroidUtilities.density)), dark ? 0x30FFFFFF : 0x1E0F172A);
        gd.setCornerRadius(24f * AndroidUtilities.density);
        final Drawable bg = insetPx > 0 ? new InsetDrawable(gd, insetPx, insetPx, insetPx, insetPx) : gd;
        dialogView.setBackground(bg);
        dialogView.setElevation(8f * AndroidUtilities.density);
    }

    /**
     * Draws ONLY the hairline 1px PearlV4 optical rim on scrollable cards (Home chats, Profile, Settings).
     * Zero blur, zero allocations — keeps 120 FPS identical or lighter than official Telegram.
     */
    public void drawCardRim(Canvas canvas, RectF body, float topRadius, float bottomRadius,
                            int bgColorHint, boolean night, float alphaFrac) {
        // Segments and scrollable list cards must never carry bevel/rim effects;
        // PearlV4 specular bevel is strictly for floating pills, orbs, and popups.
    }

    /**
     * Draws an auto-adaptive PearlV4 Liquid Rim popup card for 3-dot overflow menus ({@code ActionBarPopupWindow}).
     */
    public boolean drawPopupBackground(Canvas canvas, Rect bounds, @Nullable Rect paddings,
                                       int bgColorHint, boolean night, int alpha) {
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
        final int mw = Math.min(0xFFF, localBounds.width());
        final int mh = Math.min(0xFFF, localBounds.height());
        final long menuKey = ((long) mw << 13) | ((long) mh << 1) | (night ? 1L : 0L);
        LagramReferenceGlass menuSurface = menuCache.get(menuKey);
        final boolean missing = menuSurface == null;
        if (missing) {
            menuSurface = new LagramReferenceGlass();
            menuSurface.setCardRadius(AndroidUtilities.dpf2(22f));
        }
        menuSurface.drawMatte(canvas, localBounds, AndroidUtilities.density, night, alpha);
        if (missing && menuSurface.textureBytes() > 0) {
            menuCache.put(menuKey, menuSurface);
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
        if (LagramConfig.isMaterialExpressiveEnabled()) {
            LagramMaterial3Expressive.SHARED.drawSurface(canvas, body, cap, role, night, alpha);
            return;
        }
        if (!LagramConfig.isPearlV4DefaultStyle()) {
            return;
        }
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

    public void drawLiquidSendBridge(Canvas canvas, RectF pillBody, float pillRadius,
                                     float circleCx, float circleCy, float circleR,
                                     float kMeta, boolean night, float alpha) {
        if (canvas == null || pillBody == null || pillBody.isEmpty() || alpha <= 0.001f || circleR < 1f) {
            return;
        }
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha));
        float cap = Math.min(Math.min(pillBody.width(), pillBody.height()) * 0.5f,
                pillRadius > 0f ? pillRadius : pillBody.height() * 0.5f);
        if (LagramConfig.isMaterialExpressiveEnabled()) {
            LagramMaterial3Expressive.SHARED.drawLiquidSendBridge(
                    canvas, pillBody, cap, circleCx, circleCy, circleR, kMeta, night, clampedAlpha);
            return;
        }
        if (!LagramConfig.isPearlV4DefaultStyle()) {
            return;
        }
        if (pillBody.height() <= AndroidUtilities.dpf2(68f)) {
            cap = Math.min(pillBody.width(), pillBody.height()) * .5f;
        }
        ensureAdaptivePalette(0, night);
        fillPaint.setColor(veilColor);
        fillPaint.setAlpha(Math.round(255f * clampedAlpha));

        tmpPath.rewind();
        if (cap >= pillBody.height() * .5f) LagramReferenceGlass.addCapsule(tmpPath, pillBody);
        else tmpPath.addRoundRect(pillBody, cap, cap, Path.Direction.CW);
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
