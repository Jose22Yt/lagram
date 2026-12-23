package org.telegram.ui.Components.blur3.drawable;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.util.LruCache;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LagramThermalController;
import org.telegram.ui.ActionBar.Theme;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Native Procedural PearlV4 (Grafito Esculpido en oscuro + Perla Esculpido en claro) — 100% code, zero PNG assets.
 * <p>
 * Evaluates the exact sculpted SDF relief formula on GPU via AGSL RuntimeShader with RenderNode LRU caching
 * (Android 13+ hardware Canvas) and a 2 MB byte-bounded procedural Bitmap LRU fallback (Android < 13 or
 * software Canvas). Maintains full, conflict-free delegation to {@link LagramMaterial3Expressive} whenever
 * Material 3 Expressive mode is enabled in {@link LagramConfig}.
 */
public final class PearlV4 {
    public static final int CONTROL = 1, FIELD = 2, CLIP = 3, MIC = 4, STICKER = 5;

    public static final PearlV4 SHARED = new PearlV4();

    private static final int MAX_BITMAP_CACHE_BYTES = 2 * 1024 * 1024; // 2 MB byte-bounded cap
    private static final int MAX_FALLBACK_DIM = 192;
    private static final int GRAD_CACHE_SIZE = 16;
    private static final float[] RIM_STOPS = new float[]{0.0f, 0.28f, 0.58f, 1.0f};

    // Fixed neutral Grafito / Perla specular rim stops (zero wallpaper/accent tinting)
    private static final int DARK_RIM_C0 = 0x64FFFFFF;
    private static final int DARK_RIM_C1 = 0x26FFFFFF;
    private static final int DARK_RIM_C2 = 0x08FFFFFF;
    private static final int DARK_RIM_C3 = 0x16FFFFFF;

    private static final int DARK_CARD_RIM_C0 = 0x3CFFFFFF;
    private static final int DARK_CARD_RIM_C1 = 0x16FFFFFF;
    private static final int DARK_CARD_RIM_C2 = 0x06FFFFFF;
    private static final int DARK_CARD_RIM_C3 = 0x12FFFFFF;

    private static final int LIGHT_RIM_C0 = 0xF5FFFFFF;
    private static final int LIGHT_RIM_C1 = 0x80FFFFFF;
    private static final int LIGHT_RIM_C2 = 0x120F172A;
    private static final int LIGHT_RIM_C3 = 0x240F172A;

    private static final int LIGHT_CARD_RIM_C0 = 0xE6FFFFFF;
    private static final int LIGHT_CARD_RIM_C1 = 0x66FFFFFF;
    private static final int LIGHT_CARD_RIM_C2 = 0x0E0F172A;
    private static final int LIGHT_CARD_RIM_C3 = 0x1C0F172A;

    private static final LruCache<Long, Bitmap> BITMAP_CACHE =
            new LruCache<Long, Bitmap>(MAX_BITMAP_CACHE_BYTES) {
                @Override
                protected int sizeOf(Long key, Bitmap value) {
                    return value != null ? Math.max(1, value.getByteCount()) : 1;
                }
            };

    private static final Path CLIP_PATH = buildClipPath();
    private static final Path MIC_PATH = buildMicPath();
    private static final Path STICKER_PATH = buildStickerPath();

    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint liquidFallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF dst = new RectF();
    private final RectF strokeRect = new RectF();
    private final RectF popupRect = new RectF();
    private final RectF liquidBounds = new RectF();
    private final Path tmpPath = new Path();
    private final Path liquidFallbackPath = new Path();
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

    private static Object sharedGpuRenderer;
    private static Object sharedLiquidGpuRenderer;
    private static boolean liquidGpuFailed;

    public static void clearCache() {
        BITMAP_CACHE.evictAll();
        SHARED.invalidateRimCache();
        LagramMaterial3Expressive.clearCache();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && sharedGpuRenderer instanceof GpuRenderer) {
            ((GpuRenderer) sharedGpuRenderer).clearCache();
        }
    }

    private void invalidateRimCache() {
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
        shadowPaint.setStyle(Paint.Style.FILL);
    }

    private static int safeThemeColor(int key, int fallback) {
        try {
            return Theme.getCurrentTheme() != null ? Theme.getColor(key) : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    @ColorInt
    public int resolveIconColor(boolean dark) {
        if (!LagramConfig.isPearlV4DefaultStyle()) {
            return LagramMaterial3Expressive.SHARED.resolveIconColor(dark);
        }
        return dark ? 0xFFFAFAFA : 0xFF363C39;
    }

    /**
     * Returns fixed neutral Grafito (dark) or Perla (light) opaque card fill — never tinted by wallpaper/accent.
     * 100% opaque (0xFF...) so DialogCell avatar/online cutouts and elevated buttons never bleed.
     */
    @ColorInt
    public int resolveCardFillColor(int bgColorHint, boolean dark) {
        if (!LagramConfig.isPearlV4DefaultStyle()) {
            return LagramMaterial3Expressive.SHARED.cardColor(dark);
        }
        final int baseBg = Color.alpha(bgColorHint) >= 24
                ? (bgColorHint | 0xFF000000)
                : safeThemeColor(Theme.key_windowBackgroundWhite, dark ? 0xFF0E1216 : 0xFFFFFFFF);
        final double lum = ColorUtils.calculateLuminance(baseBg);
        if (!dark) {
            return lum > 0.92 ? 0xFFF4F5F7 : 0xFFECEEF2;
        }
        return lum < 0.012 ? 0xFF232427 : 0xFF2C2D31;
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
        // 155-degree top-left biased optical specular gradient matching PearlV4's light angle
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

    private void drawSculptedSurface(Canvas canvas, RectF body, @Nullable float[] radii8,
                                     boolean night, int alpha) {
        final float w = body.width();
        final float h = body.height();
        final float small = Math.min(w, h);
        if (small < 1f || alpha <= 0) {
            return;
        }
        final boolean hasAsymmetricRadii = radii8 != null && radii8.length >= 8
                && !(radii8[0] == radii8[2] && radii8[0] == radii8[4] && radii8[0] == radii8[6]);
        final float requestedR;
        if (radii8 != null && radii8.length >= 8) {
            requestedR = Math.max(Math.max(radii8[0], radii8[2]), Math.max(radii8[4], radii8[6]));
        } else if (radii8 != null && radii8.length >= 1) {
            requestedR = radii8[0];
        } else {
            requestedR = small * 0.5f;
        }
        final float cap = Math.min(small * 0.5f, requestedR > 0f ? requestedR : small * 0.5f);

        if (hasAsymmetricRadii) {
            canvas.save();
            tmpPath.rewind();
            tmpPath.addRoundRect(body, radii8, Path.Direction.CW);
            canvas.clipPath(tmpPath);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated()) {
                drawGpu(canvas, body, cap, night, alpha / 255f);
            } else {
                drawProceduralBitmap(canvas, body, cap, night, alpha);
            }
            canvas.restore();
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated()) {
                drawGpu(canvas, body, cap, night, alpha / 255f);
            } else {
                drawProceduralBitmap(canvas, body, cap, night, alpha);
            }
        }
    }

    /**
     * Draws the authentic PearlV4 Grafito/Perla sculpted SDF surface on pills, search fields,
     * tabs, profile actions, and non-lab blurred panels. Delegates cleanly to M3E when disabled.
     */
    public void drawLiquidRimOverlay(Canvas canvas, RectF body, @Nullable float[] radii8,
                                     int bgColorHint, int role, boolean night, int alpha) {
        if (canvas == null || body == null || body.isEmpty() || alpha <= 0) {
            return;
        }
        if (!LagramConfig.isPearlV4DefaultStyle()) {
            LagramMaterial3Expressive.SHARED.drawSurfaceRadii(canvas, body, radii8, role, night, alpha);
            return;
        }
        drawSculptedSurface(canvas, body, radii8, night, alpha);
    }

    /**
     * Draws ONLY the continuous 1px 155-degree neutral Grafito/Perla optical specular rim.
     */
    public void drawRimOnly(Canvas canvas, RectF body, @Nullable float[] radii8,
                            int bgColorHint, boolean night, int alpha) {
        if (canvas == null || body == null || body.isEmpty() || alpha <= 0) {
            return;
        }
        final float aFrac = Math.max(0f, Math.min(1f, alpha / 255f));
        final float uniformR = Math.min(body.width(), body.height()) * 0.5f;
        if (night) {
            drawContinuousRim(canvas, body, radii8, uniformR, DARK_RIM_C0, DARK_RIM_C1, DARK_RIM_C2, DARK_RIM_C3, aFrac);
        } else {
            drawContinuousRim(canvas, body, radii8, uniformR, LIGHT_RIM_C0, LIGHT_RIM_C1, LIGHT_RIM_C2, LIGHT_RIM_C3, aFrac);
        }
    }

    /**
     * Styles an AlertDialog container with fixed PearlV4 Grafito (dark) or Perla (light) surface.
     */
    public void styleDialog(@Nullable View dialogView, int insetPx, boolean dark) {
        if (dialogView == null) {
            return;
        }
        if (!LagramConfig.isPearlV4DefaultStyle()) {
            LagramMaterial3Expressive.SHARED.styleDialog(dialogView, insetPx, dark);
            return;
        }
        final GradientDrawable gd = new GradientDrawable();
        gd.setColor(dark ? 0xFF2A2B2F : 0xFFF5F6F8);
        gd.setStroke(Math.max(1, Math.round(AndroidUtilities.density)), dark ? 0x38FFFFFF : 0x220F172A);
        gd.setCornerRadius(24f * AndroidUtilities.density);
        final Drawable bg = insetPx > 0 ? new InsetDrawable(gd, insetPx, insetPx, insetPx, insetPx) : gd;
        dialogView.setBackground(bg);
        dialogView.setElevation(8f * AndroidUtilities.density);
    }

    /**
     * Draws ONLY the hairline 1px neutral Grafito/Perla optical rim on scrollable cards
     * (Home chats, Profile, Settings, FAB). Zero blur, zero allocations — 120 FPS safe.
     */
    public void drawCardRim(Canvas canvas, RectF body, float topRadius, float bottomRadius,
                            int bgColorHint, boolean night, float alphaFrac) {
        if (canvas == null || body == null || body.isEmpty() || alphaFrac <= 0.01f) {
            return;
        }
        final int c0 = night ? DARK_CARD_RIM_C0 : LIGHT_CARD_RIM_C0;
        final int c1 = night ? DARK_CARD_RIM_C1 : LIGHT_CARD_RIM_C1;
        final int c2 = night ? DARK_CARD_RIM_C2 : LIGHT_CARD_RIM_C2;
        final int c3 = night ? DARK_CARD_RIM_C3 : LIGHT_CARD_RIM_C3;
        if (Math.abs(topRadius - bottomRadius) <= 0.05f) {
            drawContinuousRim(canvas, body, null, topRadius, c0, c1, c2, c3, alphaFrac);
        } else {
            tmpRadii[0] = tmpRadii[1] = tmpRadii[2] = tmpRadii[3] = topRadius;
            tmpRadii[4] = tmpRadii[5] = tmpRadii[6] = tmpRadii[7] = bottomRadius;
            drawContinuousRim(canvas, body, tmpRadii, topRadius, c0, c1, c2, c3, alphaFrac);
        }
    }

    /**
     * Draws a sculpted PearlV4 Grafito/Perla popup card for 3-dot overflow menus ({@code ActionBarPopupWindow}).
     */
    public boolean drawPopupBackground(Canvas canvas, Rect bounds, @Nullable Rect paddings,
                                       int bgColorHint, boolean night, int alpha) {
        if (canvas == null || bounds == null || bounds.isEmpty() || alpha <= 0) {
            return false;
        }
        if (!LagramConfig.isPearlV4DefaultStyle()) {
            return LagramMaterial3Expressive.SHARED.drawPopupBackground(canvas, bounds, paddings, night, alpha);
        }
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

        // Soft 2-layer ambient shadow
        final int baseRgb = night ? 0x000000 : 0x0F172A;
        shadowPaint.setColor((Math.round((night ? 28f : 14f) * aFrac) << 24) | baseRgb);
        strokeRect.set(popupRect);
        strokeRect.inset(-AndroidUtilities.dpf2(2f), -AndroidUtilities.dpf2(1f));
        strokeRect.offset(0f, AndroidUtilities.dpf2(4f));
        canvas.drawRoundRect(strokeRect, radius + AndroidUtilities.dpf2(2f), radius + AndroidUtilities.dpf2(2f), shadowPaint);

        shadowPaint.setColor((Math.round((night ? 44f : 20f) * aFrac) << 24) | baseRgb);
        strokeRect.set(popupRect);
        strokeRect.offset(0f, AndroidUtilities.dpf2(1.5f));
        canvas.drawRoundRect(strokeRect, radius, radius, shadowPaint);

        // Subtle neutral backing so menu text stays 100% readable over busy chat wallpapers
        fillPaint.setColor(night ? 0xFF1D1E22 : 0xFFF4F5F7);
        fillPaint.setAlpha(Math.round((night ? 186f : 196f) * aFrac));
        canvas.drawRoundRect(popupRect, radius, radius, fillPaint);

        // Sculpted PearlV4 Grafito / Perla SDF relief on top
        tmpRadii[0] = tmpRadii[1] = tmpRadii[2] = tmpRadii[3] = radius;
        tmpRadii[4] = tmpRadii[5] = tmpRadii[6] = tmpRadii[7] = radius;
        drawSculptedSurface(canvas, popupRect, tmpRadii, night, alpha);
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

        iconPaint.setColor(LagramConfig.isPearlV4DefaultStyle()
                ? color
                : LagramMaterial3Expressive.SHARED.resolveIconColor(dark));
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
        final float w = body.width();
        final float h = body.height();
        final float small = Math.min(w, h);
        if (small < 1f) {
            return;
        }
        final float cap = Math.min(small * 0.5f, radius > 0f ? radius : small * 0.5f);
        if (!LagramConfig.isPearlV4DefaultStyle()) {
            LagramMaterial3Expressive.SHARED.drawSurface(canvas, body, cap, role, night, alpha);
            return;
        }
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
        if (!LagramConfig.isPearlV4DefaultStyle()) {
            LagramMaterial3Expressive.SHARED.drawLiquidSendBridge(
                    canvas, pillBody, cap, circleCx, circleCy, circleR, kMeta, night, clampedAlpha);
            return;
        }
        if (!liquidGpuFailed && !LagramThermalController.isHot()
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated()) {
            try {
                drawLiquidGpu(canvas, pillBody, cap, circleCx, circleCy, circleR, kMeta, night, clampedAlpha);
                return;
            } catch (Throwable ignored) {
                liquidGpuFailed = true;
            }
        }
        drawLiquidFallback(canvas, pillBody, cap, circleCx, circleCy, circleR, kMeta, night, clampedAlpha);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void drawLiquidGpu(Canvas canvas, RectF pillBody, float pillRadius,
                               float circleCx, float circleCy, float circleR,
                               float kMeta, boolean night, float alpha) {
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
                circleCx, circleCy, circleR, kMeta, night, alpha
        );
    }

    private void drawLiquidFallback(Canvas canvas, RectF pillBody, float pillRadius,
                                    float circleCx, float circleCy, float circleR,
                                    float kMeta, boolean night, float alpha) {
        liquidFallbackPaint.setStyle(Paint.Style.FILL);
        final int baseColor = night ? 0xFF424245 : 0xFFF0F1F4;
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

    private void drawProceduralBitmap(Canvas canvas, RectF body, float radius, boolean night, int alpha) {
        final float w = body.width();
        final float h = body.height();
        final float maxDim = Math.max(w, h);
        final float scale = maxDim > MAX_FALLBACK_DIM ? (MAX_FALLBACK_DIM / maxDim) : 1f;
        final int bw = Math.max(4, (Math.round(w * scale) + 3) & ~3);
        final int bh = Math.max(4, (Math.round(h * scale) + 3) & ~3);
        final int br = Math.max(1, Math.min(Math.min(bw, bh) / 2, Math.round(radius * scale)));
        final Bitmap bmp = getOrCreateBitmap(bw, bh, br, night);
        bitmapPaint.setAlpha(alpha);
        dst.set(body);
        canvas.drawBitmap(bmp, null, dst, bitmapPaint);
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

    /** Exact Java port of PearlV4 Grafito/Perla SDF relief for API < 33 and software Canvas. */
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
                final float rDist = (float) Math.sqrt(dx * dx + dy * dy);
                final float coverage = Math.max(0f, Math.min(1f, 0.5f + (r - rDist)));
                if (coverage <= 0f) {
                    continue;
                }
                final float depth = Math.max(0f, r - rDist) * invRef;
                final float rr, gg, bb, a;
                if (depth > 22.0f) {
                    if (!night) {
                        final float level = 246f - 7f * t - 3f * t * t;
                        rr = level - 0.8f;
                        gg = level;
                        bb = level + 1.5f;
                        a = 0.54f + 0.04f * t;
                    } else {
                        final float level = 76f - 12f * t - 4f * t * t;
                        rr = level;
                        gg = level;
                        bb = level + 1.3f;
                        a = 0.625f + 0.075f * t;
                    }
                } else if (!night) {
                    final float rSafe = Math.max(rDist, 0.01f);
                    final float top = Math.max(0f, Math.min(1f, -ySigned / rSafe));
                    final float xNorm = Math.max(-1f, Math.min(1f, x * invHalfW));
                    final float bias = 1f - 0.37f * xNorm;
                    final float dSpec1 = (depth - 3.2f) / 3.2f;
                    final float dSpec2 = (depth - 6.0f) / 11.0f;
                    final float spec = (top * top) * bias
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
                    final float rSafe = Math.max(rDist, 0.01f);
                    final float top = Math.max(0f, Math.min(1f, -ySigned / rSafe));
                    final float xNorm = Math.max(-1f, Math.min(1f, x * invHalfW));
                    final float bias = 1f - 0.37f * xNorm;
                    final float d1 = depth / 2.35f;
                    final float d2 = depth / 9.4f;
                    final float spec = (top * top) * bias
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
                "    float t = clamp((p.y + h * 0.5) / h, 0.0, 1.0);\n" +
                "    if (depth > 22.0) {\n" +
                "        float level = isNight ? (76.0 - 12.0 * t - 4.0 * t * t) : (246.0 - 7.0 * t - 3.0 * t * t);\n" +
                "        float3 rgb = isNight ? clamp(float3(level, level, level + 1.3) / 255.0, 0.0, 1.0) : clamp(float3(level - 0.8, level, level + 1.5) / 255.0, 0.0, 1.0);\n" +
                "        float a = isNight ? clamp(0.625 + 0.075 * t, 0.0, 1.0) : clamp(0.54 + 0.04 * t, 0.0, 1.0);\n" +
                "        float a2 = coverage * a * uAlpha;\n" +
                "        float outA = isNight ? (a2 + 0.12 * coverage * uAlpha * (1.0 - a2)) : a2;\n" +
                "        return half4(half3(rgb * a2), half(outA));\n" +
                "    }\n" +
                "    float ySigned = (p.y < 0.0 ? -dy : dy);\n" +
                "    float rSafe = max(rDist, 0.01);\n" +
                "    float3 rgb;\n" +
                "    float a;\n" +
                "    if (!isNight) {\n" +
                "        float top = clamp(-ySigned / rSafe, 0.0, 1.0);\n" +
                "        float bias = 1.0 - 0.37 * clamp(p.x / max(w * 0.5, 1.0), -1.0, 1.0);\n" +
                "        float dSpec1 = (depth - 3.2) / 3.2;\n" +
                "        float dSpec2 = (depth - 6.0) / 11.0;\n" +
                "        float spec = (top * top) * bias * (0.72 * exp(-dSpec1 * dSpec1) + 0.28 * exp(-dSpec2 * dSpec2));\n" +
                "        float dEdge = depth / 1.5;\n" +
                "        float edgeGauss = exp(-dEdge * dEdge);\n" +
                "        float outerRim = 24.0 * edgeGauss * (0.62 + 0.38 * (1.0 - top));\n" +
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
                "        float spec = (top * top) * bias * (0.73 * exp(-d1 * d1) + 0.27 * exp(-d2 * d2));\n" +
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
        private static final int SEEN_RING_SIZE = 16;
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
            final int iw = w >= 48f ? Math.max(8, (Math.round(w) + 2) & ~3) : Math.max(8, Math.round(w));
            final int ih = h >= 48f ? Math.max(8, (Math.round(h) + 2) & ~3) : Math.max(8, Math.round(h));
            final int ir = (w >= 48f && h >= 48f)
                    ? Math.max(1, Math.min(Math.min(iw, ih) / 2, (Math.round(radius) + 1) & ~1))
                    : Math.max(1, Math.min(Math.min(iw, ih) / 2, Math.round(radius)));
            if (alpha >= 0.999f && w >= 8f && h >= 8f && iw <= 1600 && ih <= 1200 && (long) iw * ih <= 700_000L) {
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
                final boolean wantCompositingLayer = !LagramThermalController.isHot();
                if (node == null || !node.hasDisplayList()) {
                    if (node == null) {
                        node = new RenderNode("PearlV4Pill");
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
                node.setUseCompositingLayer(wantCompositingLayer, null);
                canvas.save();
                canvas.translate(body.left, body.top);
                if (Math.abs(w - iw) > 0.25f || Math.abs(h - ih) > 0.25f) {
                    canvas.scale(w / iw, h / ih);
                }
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

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static final class LiquidGpuRenderer {
        private static final String AGSL =
                "uniform float4 uPill;\n" +
                "uniform float4 uRight;\n" +
                "uniform float4 uParams;\n" +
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
                "        float3 rgb = isNight ? clamp(float3(level, level, level + 1.3) / 255.0, 0.0, 1.0) : clamp(float3(level - 0.8, level, level + 1.5) / 255.0, 0.0, 1.0);\n" +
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
                "        float spec = (top * top) * bias * (0.72 * exp(-dSpec1 * dSpec1) + 0.28 * exp(-dSpec2 * dSpec2));\n" +
                "        float dEdge = depth / 1.5;\n" +
                "        float edgeGauss = exp(-dEdge * dEdge);\n" +
                "        float outerRim = 24.0 * edgeGauss * (0.62 + 0.38 * (1.0 - top));\n" +
                "        float dBot = (depth - 2.0) / 9.5;\n" +
                "        float bottomBevel = 8.0 * exp(-dBot * dBot) * (1.0 - top);\n" +
                "        float level = 246.0 - 7.0 * t - 3.0 * t * t + 20.0 * spec + 11.0 * neckGlint - bottomBevel - outerRim;\n" +
                "        rgb = clamp(float3(level - 0.8, level, level + 1.5) / 255.0, 0.0, 1.0);\n" +
                "        a = clamp(0.54 + 0.20 * min(1.0, spec) + 0.04 * t + 0.14 * edgeGauss + 0.05 * neckGlint, 0.0, 1.0);\n" +
                "    } else {\n" +
                "        float d1 = depth / 2.35;\n" +
                "        float d2 = depth / 9.4;\n" +
                "        float spec = (top * top) * bias * (0.73 * exp(-d1 * d1) + 0.27 * exp(-d2 * d2));\n" +
                "        float d3 = depth / 9.0;\n" +
                "        float level = 76.0 - 12.0 * t - 4.0 * t * t + 76.0 * spec + 26.0 * neckGlint * (0.45 + 0.55 * top) - 6.0 * exp(-d3 * d3) * (1.0 - top);\n" +
                "        rgb = clamp(float3(level, level, level + 1.3) / 255.0, 0.0, 1.0);\n" +
                "        a = clamp(0.625 + 0.155 * min(1.0, spec) + 0.075 * t + 0.06 * neckGlint, 0.0, 1.0);\n" +
                "    }\n" +
                "    float a2 = coverage * a * uAlpha;\n" +
                "    float outA = isNight ? (a2 + 0.12 * coverage * uAlpha * (1.0 - a2)) : a2;\n" +
                "    return half4(half3(rgb * a2), half(outA));\n" +
                "}\n";

        private final RuntimeShader shader = new RuntimeShader(AGSL);
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        LiquidGpuRenderer() {
            shaderPaint.setShader(shader);
        }

        void draw(Canvas canvas, RectF bounds, RectF pillBody, float pillRadius,
                  float circleCx, float circleCy, float circleR,
                  float kMeta, boolean night, float alpha) {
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

            shader.setFloatUniform("uPill", pillCx, pillCy, pillHx, pillHy);
            shader.setFloatUniform("uRight", circleCx - ox, circleCy - oy, Math.max(1f, circleR), cap);
            shader.setFloatUniform("uParams", Math.max(0f, kMeta), night ? alpha : -alpha, w, h);

            canvas.save();
            canvas.translate(ox, oy);
            canvas.drawRect(0f, 0f, w, h, shaderPaint);
            canvas.restore();
        }
    }
}
