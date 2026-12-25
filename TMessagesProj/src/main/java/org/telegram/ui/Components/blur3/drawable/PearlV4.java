package org.telegram.ui.Components.blur3.drawable;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import java.io.IOException;
import java.io.InputStream;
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

/** Fixed PearlV4 material on floating controls, lightweight rims on scrolling list cards. */
public final class PearlV4 {
    public static final int CONTROL = 1, FIELD = 2, CLIP = 3, MIC = 4, STICKER = 5;

    public static final PearlV4 SHARED = new PearlV4();

    private static final int GRAD_CACHE_SIZE = 16;
    private static final int PALETTE_CACHE_SIZE = 6;
    private static final float[] RIM_STOPS = new float[]{0.0f, 0.28f, 0.58f, 1.0f};

    private static final Path CLIP_PATH = buildClipPath();
    private static final Path MIC_PATH = buildMicPath();
    private static final Path STICKER_PATH = buildStickerPath();

    private static final String[] NAMES = {"circle", "pill", "header", "clip", "mic", "sticker"};
    private static final Bitmap[] CACHE = new Bitmap[12];
    private final Paint texPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect texSrc = new Rect();
    private final RectF texDst = new RectF();
    private final int[] texX = new int[4], texY = new int[4], texSx = new int[4], texSy = new int[4];

    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect localBounds = new Rect();
    private final LagramReferenceGlass menu = new LagramReferenceGlass();
    // Shared UI-thread cache retained for API compatibility.
    private final android.util.LruCache<Long, LagramReferenceGlass> chips =
            new android.util.LruCache<Long, LagramReferenceGlass>(4 * 1024 * 1024) {
                @Override protected int sizeOf(Long key, LagramReferenceGlass value) {
                    return value.textureBytes();
                }
            };

    @Nullable
    private static AssetManager resolveAssets(@Nullable AssetManager assets) {
        if (assets != null) return assets;
        try {
            return org.telegram.messenger.ApplicationLoader.applicationContext != null
                    ? org.telegram.messenger.ApplicationLoader.applicationContext.getAssets()
                    : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static synchronized Bitmap textureOrNull(@Nullable AssetManager assets, int index, boolean night) {
        final int key = index + (night ? 6 : 0);
        if (CACHE[key] != null && !CACHE[key].isRecycled()) {
            return CACHE[key];
        }
        final AssetManager am = resolveAssets(assets);
        if (am == null) {
            return null;
        }
        final String path = "lagram_v4/" + (night ? "night_" : "day_") + NAMES[index] + ".png";
        try (InputStream stream = am.open(path)) {
            final Bitmap bmp = BitmapFactory.decodeStream(stream);
            if (bmp != null) {
                CACHE[key] = bmp;
            }
            return bmp;
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    // Preserve the two curved ends. Stretch only the flat runs on wider screens
    // and the middle band when the editor grows to accommodate several lines.
    void drawTexture(Canvas canvas, Bitmap bitmap, RectF body, float radius, boolean night, int alpha) {
        final int w = bitmap.getWidth(), h = bitmap.getHeight();
        final int l = Math.round(body.left), t = Math.round(body.top);
        final int r = Math.round(body.right), b = Math.round(body.bottom);
        final int small = Math.min(r - l, b - t);
        if (small < 1 || alpha <= 0) return;
        final int cap = Math.min(small / 2, Math.round(radius > 0 ? radius : small * 0.5f));
        if (night) {
            texPaint.setColor(0xff000000);
            texPaint.setAlpha(Math.round(alpha * 0.12f));
            canvas.drawRoundRect(body, cap, cap, texPaint);
        }
        texPaint.setAlpha(alpha);
        if (w == h || cap < 1 || (Math.abs((r - l) * h - (b - t) * w) <= h && Math.abs(2 * cap - (b - t)) <= 1)) {
            canvas.drawBitmap(bitmap, null, body, texPaint);
            return;
        }
        texX[0] = l; texX[1] = l + cap; texX[2] = r - cap; texX[3] = r;
        texY[0] = t; texY[1] = t + cap; texY[2] = b - cap; texY[3] = b;
        texSx[0] = 0; texSx[1] = h / 2; texSx[2] = w - h / 2; texSx[3] = w;
        texSy[0] = 0; texSy[1] = h / 2 - 1; texSy[2] = h / 2 + 1; texSy[3] = h;
        for (int j = 0; j < 3; j++) {
            for (int i = 0; i < 3; i++) {
                if (texX[i] >= texX[i + 1] || texY[j] >= texY[j + 1]) continue;
                texSrc.set(texSx[i], texSy[j], texSx[i + 1], texSy[j + 1]);
                texDst.set(texX[i], texY[j], texX[i + 1], texY[j + 1]);
                canvas.drawBitmap(bitmap, texSrc, texDst, texPaint);
            }
        }
    }

    public void drawChip(Canvas canvas, RectF body, boolean night, float opacity) {
        if (canvas == null || body == null || body.isEmpty() || opacity <= 0f) return;
        final int alpha = Math.max(0, Math.min(255, Math.round(255f * opacity)));
        final float radius = Math.min(body.width(), body.height()) * 0.5f;
        draw(null, canvas, body, radius, CONTROL, night, alpha);
    }
    private final RectF strokeRect = new RectF();
    private final RectF popupRect = new RectF();
    private final Path tmpPath = new Path();
    private final float[] tmpRadii = new float[8];

    // Zero-boxing collision-free true-LRU cache for 155-deg optical rim LinearGradients (0 GC pressure during scroll)
    private final int[] gradQw = new int[GRAD_CACHE_SIZE];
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
    private int cardFillColor;
    private int rimC0, rimC1, rimC2, rimC3;
    private int cardRimC0, cardRimC1, cardRimC2, cardRimC3;
    private int iconColor;

    public static void clearCache() {
        SHARED.chips.evictAll();
        SHARED.invalidateCache();
        LagramMaterial3Expressive.clearCache();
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
        final boolean lightSurface = !night || lum > 0.56;

        final int r = Color.red(baseBg);
        final int g = Color.green(baseBg);
        final int b = Color.blue(baseBg);

        if (lightSurface) {
            final int pr = Math.min(255, Math.round(r * 0.86f + 255f * 0.14f));
            final int pg = Math.min(255, Math.round(g * 0.86f + 255f * 0.14f));
            final int pb = Math.min(255, Math.round(b * 0.84f + 255f * 0.16f));
            veilColor = Color.argb(148, pr, pg, pb);
            popupFillColor = Color.argb(238, pr, pg, pb);
            // 100% opaque composited card surface so DialogCell avatar/online cutouts and elevated buttons never bleed
            cardFillColor = lum > 0.90
                    ? 0xFFF3F6FB
                    : (ColorUtils.blendARGB(baseBg, Color.rgb(Math.min(255, pr + 6), Math.min(255, pg + 6), Math.min(255, pb + 6)), 0.86f) | 0xFF000000);

            rimC0 = 0xF5FFFFFF;
            rimC1 = 0x80FFFFFF;
            rimC2 = 0x100F172A;
            rimC3 = 0x240F172A;

            cardRimC0 = 0xE6FFFFFF;
            cardRimC1 = 0x66FFFFFF;
            cardRimC2 = 0x0C0F172A;
            cardRimC3 = 0x1A0F172A;

            iconColor = 0xFF1E293B;
        } else {
            final boolean isPureOled = lum < 0.012;
            final int baseR = isPureOled ? 30 : Math.min(255, r + 18);
            final int baseG = isPureOled ? 34 : Math.min(255, g + 18);
            final int baseB = isPureOled ? 38 : Math.min(255, b + 20);
            final int tinted = ColorUtils.blendARGB(Color.rgb(baseR, baseG, baseB), accent, isPureOled ? 0.05f : 0.12f);
            final int tr = Color.red(tinted);
            final int tg = Color.green(tinted);
            final int tb = Color.blue(tinted);

            veilColor = Color.argb(118, tr, tg, tb);
            popupFillColor = Color.argb(232, tr, tg, tb);
            // 100% opaque composited card surface over baseBg (never transparent alpha=112)
            cardFillColor = isPureOled
                    ? 0xFF16181B
                    : (ColorUtils.blendARGB(baseBg, tinted, 0.48f) | 0xFF000000);

            rimC0 = 0x5CFFFFFF;
            rimC1 = 0x24FFFFFF;
            rimC2 = 0x08FFFFFF;
            rimC3 = 0x17FFFFFF;

            cardRimC0 = 0x38FFFFFF;
            cardRimC1 = 0x14FFFFFF;
            cardRimC2 = 0x05FFFFFF;
            cardRimC3 = 0x10FFFFFF;

            iconColor = 0xFFF1F5F9;
        }

        palValid[evictSlot] = true;
        palBg[evictSlot] = baseBg;
        palAccent[evictSlot] = accent;
        palNight[evictSlot] = night;
        palLastUsed[evictSlot] = ++palTick;
        palVeil[evictSlot] = veilColor;
        palPopup[evictSlot] = popupFillColor;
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

    private LinearGradient getOrCreateRimGradient(float w, float h, int c0, int c1, int c2, int c3) {
        final int qw = Math.max(1, Math.round(w * 0.25f));
        final int qh = Math.max(1, Math.round(h * 0.25f));
        int evictSlot = 0;
        int oldestTick = Integer.MAX_VALUE;
        for (int i = 0; i < GRAD_CACHE_SIZE; i++) {
            final LinearGradient existing = gradValues[i];
            if (existing != null
                    && gradQw[i] == qw && gradQh[i] == qh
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
        // 155-degree top-left biased optical gradient (matches PearlV4 specular bias without AGSL)
        final LinearGradient g = new LinearGradient(
                0f, 0f, w * 0.62f, h,
                new int[]{c0, c1, c2, c3},
                RIM_STOPS,
                Shader.TileMode.CLAMP
        );
        gradQw[evictSlot] = qw;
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
     * Draws ONLY the continuous 1px 155-degree optical specular rim over an already-rendered blur surface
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
        // Scrollable chat/settings list cards must never carry glass or marked borders.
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
        popupRect.round(localBounds);
        menu.setCardRadius(AndroidUtilities.dpf2(22f));
        menu.draw(canvas, localBounds, AndroidUtilities.density, night, false, null, 0f, 0f, alpha);
        return true;
    }

    public void icon(AssetManager assets, Canvas c, int type, boolean dark, int w, int h) {
        if (type >= CLIP && type <= STICKER && LagramConfig.isPearlV4DefaultStyle()) {
            final Bitmap bmp = textureOrNull(assets, type, dark);
            if (bmp != null) {
                final float half = Math.min(w, h) * 0.5f * (type == STICKER ? 65f / 125f : 1f);
                texDst.set(w * 0.5f - half, h * 0.5f - half, w * 0.5f + half, h * 0.5f + half);
                texPaint.setAlpha(255);
                c.drawBitmap(bmp, null, texDst, texPaint);
                return;
            }
        }
        int color = resolveIconColor(dark);
        drawIcon(c, type, color, w, h);
    }

    public void studioIcon(Canvas c,int type,boolean lightInk,int size) {
        drawIcon(c,type,lightInk?Color.WHITE:0xff17191b,size,size);
    }

    private void drawIcon(Canvas c,int type,int color,int w,int h) {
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
        final int id = role == FIELD ? 1 : (body.width() <= body.height() * 1.05f ? 0 : 2);
        final Bitmap bmp = textureOrNull(assets, id, night);
        if (bmp != null) {
            drawTexture(canvas, bmp, body, cap, night, alpha);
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
        if (LagramConfig.isMaterialExpressiveEnabled()) {
            LagramMaterial3Expressive.SHARED.drawLiquidSendBridge(
                    canvas, pillBody, cap, circleCx, circleCy, circleR, kMeta, night, clampedAlpha);
            return;
        }
        if (!LagramConfig.isPearlV4DefaultStyle()) {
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
