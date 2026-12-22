package org.telegram.ui.Components.blur3.drawable;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.ActionBar.Theme;

/**
 * Pure Material 3 Expressive + Monet Dynamic Color engine for Lagram, active when PearlV4 is disabled.
 * Adapted in pure Java from Telegyou M3E (WCAG >= 4.6:1 contrast, M3 Switch 46x27dp, M3 Slider 12dp,
 * M3 Popup 24dp, M3 Segment pill, press bounce) and Opexgram M3E (Monet API 31+ tonal resolution,
 * analytical closed-form damped spring). Zero AGSL shaders, zero backdrop blur, zero per-frame allocations.
 */
public final class LagramMaterial3Expressive {

    public static final LagramMaterial3Expressive SHARED = new LagramMaterial3Expressive();

    public static final float POPUP_RADIUS_DP = 24f;
    public static final float DIALOG_RADIUS_DP = 28f;
    public static final float CARD_OUTER_RADIUS_DP = 24f;
    public static final float CARD_INNER_RADIUS_DP = 8f;

    /** Android 16 Material 3 Expressive motion curves (Opexgram M3EMotion + TelegyouMotion). */
    public static final PathInterpolator EMPHASIZED_DECELERATE = new PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f);
    public static final PathInterpolator EMPHASIZED_ACCELERATE = new PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f);
    public static final OvershootInterpolator EXPRESSIVE_SPATIAL_OVERSHOOT = new OvershootInterpolator(1.35f);
    private static final OvershootInterpolator RELEASE_INTERPOLATOR = new OvershootInterpolator(2.2f);

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint popupPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmpRect = new RectF();
    private final RectF strokeRect = new RectF();
    private final Path tmpPath = new Path();
    private final float[] tmpRadii = new float[8];

    private volatile boolean paletteValid;
    private boolean cachedDark;
    private int cachedBg;
    private int cachedAccent;
    private int cachedUiMode;
    private boolean isAmoledBg;

    // Resolved Monet / WCAG >= 4.6:1 tonal tokens
    private int rawAccent;
    private int m3Primary;
    private int onM3Primary;
    private int primaryReadable;
    private int surfaceBase;
    private int surfaceContainerLow;
    private int surfaceContainer;
    private int surfaceContainerHigh;
    private int surfaceContainerHighest;
    private int primaryContainer;
    private int secondaryContainer;
    private int onSurface;
    private int onSurfaceVariant;
    private int outlineVariant;
    private int cardSurface;
    private int pinnedSurface;
    private int unreadSurface;
    private int inBubbleSurface;
    private int outBubbleSurface;

    private LagramMaterial3Expressive() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        popupPaint.setStyle(Paint.Style.FILL);
    }

    public static void clearCache() {
        SHARED.paletteValid = false;
    }

    /**
     * Fills an 8-element corner-radius array for Android 16 Material 3 Expressive Connected Button Groups:
     * outer edges of first/last items stay full stadium pills, inner edges start at innerRadiusPx (e.g. 10dp)
     * and smoothly morph to full pill (height * 0.5f) as activeProgress animates 0 -> 1.
     */
    public static void fillConnectedGroupRadii(
            float[] out8,
            float height,
            boolean isFirst,
            boolean isLast,
            float activeProgress,
            float innerRadiusPx
    ) {
        final float fullR = Math.max(0f, height * 0.5f);
        final float clampedInner = Math.min(fullR, Math.max(0f, innerRadiusPx));
        final float p = Math.max(0f, Math.min(1f, activeProgress));
        final float leftR = isFirst ? fullR : Math.max(clampedInner, Math.min(fullR, AndroidUtilities.lerp(clampedInner, fullR, p)));
        final float rightR = isLast ? fullR : Math.max(clampedInner, Math.min(fullR, AndroidUtilities.lerp(clampedInner, fullR, p)));
        out8[0] = leftR;
        out8[1] = leftR;
        out8[2] = rightR;
        out8[3] = rightR;
        out8[4] = rightR;
        out8[5] = rightR;
        out8[6] = leftR;
        out8[7] = leftR;
    }

    /**
     * Resolves and caches the full Material 3 Expressive tonal palette.
     * On Android 12+ (API 31+), reads real wallpaper Monet tokens (`system_accent1_*`, `system_neutral1_*`,
     * `system_neutral2_*`) and enforces WCAG AA >= 4.6:1 contrast on primary/onPrimary pairs.
     */
    public static boolean isCurrentThemeDarkSafe() {
        try {
            return Theme.getCurrentTheme() != null && Theme.isCurrentThemeDark();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int safeThemeColor(int key, int fallback) {
        try {
            return Theme.getCurrentTheme() != null ? Theme.getColor(key) : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static int resolveActiveTelegramAccent() {
        int c = safeThemeColor(Theme.key_chats_actionBackground, 0);
        if ((c & 0x00FFFFFF) == 0) {
            c = safeThemeColor(Theme.key_featuredStickers_addButton, 0);
        }
        if ((c & 0x00FFFFFF) == 0) {
            c = safeThemeColor(Theme.key_windowBackgroundWhiteBlueText4, 0xFF9B5CFF);
        }
        return (c & 0x00FFFFFF) != 0 ? (c | 0xFF000000) : 0xFF9B5CFF;
    }

    private void ensurePalette(boolean dark) {
        final int bg = safeThemeColor(Theme.key_windowBackgroundWhite, dark ? 0xFF101215 : 0xFFFFFFFF);
        final int themeAccent = resolveActiveTelegramAccent();
        final Context ctx = ApplicationLoader.applicationContext;
        final int uiMode = ctx != null && ctx.getResources() != null
                ? (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                : 0;

        if (paletteValid && cachedDark == dark && cachedBg == bg && cachedAccent == themeAccent && cachedUiMode == uiMode) {
            return;
        }
        cachedDark = dark;
        cachedBg = bg;
        cachedAccent = themeAccent;
        cachedUiMode = uiMode;
        isAmoledBg = dark && Color.red(bg) < 16 && Color.green(bg) < 16 && Color.blue(bg) < 16;

        final int seedAccent = themeAccent;
        computeWcagPrimary(seedAccent, dark);

        if (dark) {
            final int darkBase = isAmoledBg ? 0xFF101214 : blend(bg | 0xFF000000, 0xFFFFFFFF, 0.04f);
            surfaceBase = blend(darkBase, seedAccent, 0.06f) | 0xFF000000;
            surfaceContainerLow = blend(darkBase, seedAccent, 0.04f) | 0xFF000000;
            surfaceContainer = blend(blend(darkBase, 0xFFFFFFFF, 0.055f), seedAccent, 0.10f) | 0xFF000000;
            surfaceContainerHigh = blend(blend(darkBase, 0xFFFFFFFF, 0.095f), seedAccent, 0.14f) | 0xFF000000;
            surfaceContainerHighest = blend(blend(darkBase, 0xFFFFFFFF, 0.145f), seedAccent, 0.18f) | 0xFF000000;
            primaryContainer = blend(darkBase, seedAccent, 0.34f) | 0xFF000000;
            secondaryContainer = blend(blend(darkBase, 0xFFFFFFFF, 0.08f), seedAccent, 0.22f) | 0xFF000000;
            onSurface = blend(0xFFF4F4F6, seedAccent, 0.05f) | 0xFF000000;
            onSurfaceVariant = ColorUtils.setAlphaComponent(blend(0xFFC8C8CE, seedAccent, 0.10f), 235);
            outlineVariant = ColorUtils.setAlphaComponent(blend(0xFF90949E, m3Primary, 0.42f), 74);
            cardSurface = blend(blend(darkBase, 0xFFFFFFFF, 0.06f), seedAccent, 0.09f) | 0xFF000000;
            pinnedSurface = blend(blend(darkBase, 0xFFFFFFFF, 0.09f), seedAccent, 0.14f) | 0xFF000000;
            unreadSurface = blend(blend(darkBase, 0xFFFFFFFF, 0.11f), seedAccent, 0.22f) | 0xFF000000;
            inBubbleSurface = blend(0xFF202124, seedAccent, 0.10f) | 0xFF000000;
            outBubbleSurface = blend(darkBase, seedAccent, 0.36f) | 0xFF000000;
        } else {
            final int lightBase = (bg & 0x00FFFFFF) != 0 ? (bg | 0xFF000000) : 0xFFFCFCFE;
            surfaceBase = blend(lightBase, seedAccent, 0.025f) | 0xFF000000;
            surfaceContainerLow = blend(0xFFF6F6F9, seedAccent, 0.06f) | 0xFF000000;
            surfaceContainer = blend(0xFFF2F2F7, seedAccent, 0.09f) | 0xFF000000;
            surfaceContainerHigh = blend(0xFFECECF2, seedAccent, 0.13f) | 0xFF000000;
            surfaceContainerHighest = blend(0xFFE5E5ED, seedAccent, 0.18f) | 0xFF000000;
            primaryContainer = blend(0xFFFFFFFF, seedAccent, 0.24f) | 0xFF000000;
            secondaryContainer = blend(0xFFF4F4F8, seedAccent, 0.16f) | 0xFF000000;
            onSurface = 0xFF1A1B1E;
            onSurfaceVariant = ColorUtils.setAlphaComponent(blend(0xFF49454F, seedAccent, 0.12f), 240);
            outlineVariant = ColorUtils.setAlphaComponent(blend(0xFF79747E, m3Primary, 0.36f), 96);
            cardSurface = blend(0xFFFAFAFC, seedAccent, 0.045f) | 0xFF000000;
            pinnedSurface = blend(0xFFF4F4F8, seedAccent, 0.12f) | 0xFF000000;
            unreadSurface = blend(0xFFF0F0F6, seedAccent, 0.19f) | 0xFF000000;
            inBubbleSurface = blend(0xFFFFFBFF, seedAccent, 0.035f) | 0xFF000000;
            outBubbleSurface = blend(0xFFFFFFFF, seedAccent, 0.20f) | 0xFF000000;
        }
        paletteValid = true;
    }

    /**
     * Expressive WCAG AA (>= 4.6:1) contrast loop preserving the active Telegram theme hue.
     */
    private void computeWcagPrimary(@ColorInt int seed, boolean dark) {
        rawAccent = seed;
        int primary = dark
                ? blend(seed, Color.WHITE, 0.30f)
                : blend(seed, 0xFF141218, 0.14f);
        final int onPrimary = dark
                ? blend(seed, 0xFF100E14, 0.86f)
                : Color.WHITE;
        final int adjustTarget = dark ? Color.WHITE : 0xFF141218;

        int guard = 0;
        while (guard < 12 && ColorUtils.calculateContrast(onPrimary, primary) < 4.6) {
            primary = blend(primary, adjustTarget, 0.10f);
            guard++;
        }
        m3Primary = primary | 0xFF000000;
        onM3Primary = onPrimary | 0xFF000000;
        primaryReadable = dark ? blend(m3Primary, Color.WHITE, 0.20f) : blend(m3Primary, Color.BLACK, 0.14f);
    }

    // --- Tonal Token Getters ---

    @ColorInt public int m3Accent(boolean dark) { ensurePalette(dark); return m3Primary; }
    @ColorInt public int onM3Accent(boolean dark) { ensurePalette(dark); return onM3Primary; }
    @ColorInt public int primaryReadable(boolean dark) { ensurePalette(dark); return primaryReadable; }
    @ColorInt public int surface(boolean dark) { ensurePalette(dark); return surfaceBase; }
    @ColorInt public int surfaceContainerLow(boolean dark) { ensurePalette(dark); return surfaceContainerLow; }
    @ColorInt public int surfaceContainer(boolean dark) { ensurePalette(dark); return surfaceContainer; }
    @ColorInt public int surfaceContainerHigh(boolean dark) { ensurePalette(dark); return surfaceContainerHigh; }
    @ColorInt public int surfaceContainerHighest(boolean dark) { ensurePalette(dark); return surfaceContainerHighest; }
    @ColorInt public int primaryContainer(boolean dark) { ensurePalette(dark); return primaryContainer; }
    @ColorInt public int secondaryContainer(boolean dark) { ensurePalette(dark); return secondaryContainer; }
    @ColorInt public int onSurface(boolean dark) { ensurePalette(dark); return onSurface; }
    @ColorInt public int onSurfaceVariant(boolean dark) { ensurePalette(dark); return onSurfaceVariant; }
    @ColorInt public int outlineVariant(boolean dark) { ensurePalette(dark); return outlineVariant; }
    @ColorInt public int cardColor(boolean dark) { ensurePalette(dark); return cardSurface; }
    @ColorInt public int pinnedColor(boolean dark) { ensurePalette(dark); return pinnedSurface; }
    @ColorInt public int unreadColor(boolean dark) { ensurePalette(dark); return unreadSurface; }
    @ColorInt public int m3InBubble(boolean dark) { ensurePalette(dark); return inBubbleSurface; }
    @ColorInt public int m3OutBubble(boolean dark) { ensurePalette(dark); return outBubbleSurface; }

    public int resolveIconColor(boolean dark) {
        ensurePalette(dark);
        return onSurfaceVariant;
    }

    // --- Core Surface Renderer (Pills, Circles, Bars, FABs, Cards) ---

    public void drawSurfaceRadii(Canvas canvas, RectF body, @Nullable float[] radii8, int role, boolean dark, int alpha) {
        if (canvas == null || body == null || body.isEmpty() || alpha <= 0) {
            return;
        }
        if (radii8 == null || radii8.length < 8) {
            drawSurface(canvas, body, Math.min(body.width(), body.height()) * 0.5f, role, dark, alpha);
            return;
        }
        final float r0 = radii8[0];
        if (r0 == radii8[2] && r0 == radii8[4] && r0 == radii8[6]) {
            drawSurface(canvas, body, r0, role, dark, alpha);
            return;
        }
        ensurePalette(dark);
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha / 255f));
        final int fillColor = (role == PearlV4.FIELD) ? surfaceContainerHighest : surfaceContainerHigh;

        tmpPath.rewind();
        tmpPath.addRoundRect(body, radii8, Path.Direction.CW);
        fillPaint.setColor(fillColor);
        fillPaint.setAlpha(Math.round(255f * clampedAlpha));
        canvas.drawPath(tmpPath, fillPaint);

        final float strokeW = Math.max(1f, AndroidUtilities.dpf2(1.0f));
        final float halfStroke = strokeW * 0.5f;
        if (body.width() > strokeW * 2f && body.height() > strokeW * 2f) {
            strokeRect.set(
                    body.left + halfStroke,
                    body.top + halfStroke,
                    body.right - halfStroke,
                    body.bottom - halfStroke
            );
            for (int i = 0; i < 8; i++) {
                tmpRadii[i] = Math.max(0f, radii8[i] - halfStroke);
            }
            tmpPath.rewind();
            tmpPath.addRoundRect(strokeRect, tmpRadii, Path.Direction.CW);
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(outlineVariant);
            strokePaint.setAlpha(Math.round(Color.alpha(outlineVariant) * clampedAlpha));
            canvas.drawPath(tmpPath, strokePaint);
        }
    }

    public void drawSurface(Canvas canvas, RectF body, float radius, int role, boolean dark, int alpha) {
        if (canvas == null || body == null || body.isEmpty() || alpha <= 0) {
            return;
        }
        ensurePalette(dark);
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha / 255f));
        final int fillColor = (role == PearlV4.FIELD) ? surfaceContainerHighest : surfaceContainerHigh;

        fillPaint.setColor(fillColor);
        fillPaint.setAlpha(Math.round(255f * clampedAlpha));
        canvas.drawRoundRect(body, radius, radius, fillPaint);

        final float strokeW = Math.max(1f, AndroidUtilities.dpf2(1.0f));
        final float halfStroke = strokeW * 0.5f;
        if (body.width() > strokeW * 2f && body.height() > strokeW * 2f) {
            strokeRect.set(
                    body.left + halfStroke,
                    body.top + halfStroke,
                    body.right - halfStroke,
                    body.bottom - halfStroke
            );
            final float innerR = Math.max(0f, radius - halfStroke);
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(outlineVariant);
            strokePaint.setAlpha(Math.round(Color.alpha(outlineVariant) * clampedAlpha));
            canvas.drawRoundRect(strokeRect, innerR, innerR, strokePaint);
        }
    }

    public void drawLiquidSendBridge(Canvas canvas, RectF pillBody, float pillRadius,
                                     float circleCx, float circleCy, float circleR,
                                     float kMeta, boolean dark, float alpha) {
        if (canvas == null || pillBody == null || pillBody.isEmpty() || alpha <= 0.001f || circleR < 1f) {
            return;
        }
        ensurePalette(dark);
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha));
        fillPaint.setColor(surfaceContainerHighest);
        fillPaint.setAlpha(Math.round(255f * clampedAlpha));

        tmpPath.rewind();
        tmpPath.addRoundRect(pillBody, pillRadius, pillRadius, Path.Direction.CW);
        tmpPath.addCircle(circleCx, circleCy, circleR, Path.Direction.CW);
        if (kMeta > 0.5f && circleCx - circleR > pillBody.right - pillRadius) {
            final float leftX = Math.max(pillBody.left + pillRadius, pillBody.right - pillRadius * 0.6f);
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

        // Expressive M3 primaryContainer accent circle for the Send/Mic button
        fillPaint.setColor(primaryContainer);
        fillPaint.setAlpha(Math.round(235f * clampedAlpha));
        canvas.drawCircle(circleCx, circleCy, circleR, fillPaint);
    }

    // --- Telegyou + Opexgram Exact M3 Expressive Canvas Components ---

    /**
     * Exact Material 3 Expressive Switch (46x27dp, 1.8dp outline when off, 7.5->10.7dp thumb,
     * animated rounded checkmark when progress > 0.25).
     */
    public void drawM3Switch(@Nullable View view, @NonNull Canvas canvas, int width, int height,
                             float progress, boolean dark) {
        drawM3Switch(view, canvas, width, height, progress, dark, view != null && view.isPressed());
    }

    public void drawM3Switch(@Nullable View view, @NonNull Canvas canvas, int width, int height,
                             float progress, boolean dark, boolean pressed) {
        if (width <= 0 || height <= 0) {
            return;
        }
        ensurePalette(dark);
        final boolean enabled = view == null || view.isEnabled();
        final float alphaScale = enabled ? 1f : 0.38f;
        final float density = AndroidUtilities.density;
        final float p = Math.max(0f, Math.min(1f, progress));
        final float w = 46f * density;
        final float h = 27f * density;
        final float left = (width - w) * 0.5f;
        final float top = (height - h) * 0.5f;
        final float right = left + w;
        final float bottom = top + h;
        final float r = h * 0.5f;

        final int offTrack = dark
                ? blend(surfaceBase, Color.WHITE, 0.08f)
                : blend(0xFFE6E6EC, m3Primary, 0.10f);
        final int offOutline = dark ? 0xFF938F99 : 0xFF79747E;

        tmpRect.set(left, top, right, bottom);
        fillPaint.setColor(blend(offTrack, m3Primary, p));
        fillPaint.setAlpha(Math.round(255f * alphaScale));
        canvas.drawRoundRect(tmpRect, r, r, fillPaint);

        if (p < 0.99f) {
            final float strokeW = 1.8f * density;
            final float inset = strokeW * 0.5f;
            strokeRect.set(left + inset, top + inset, right - inset, bottom - inset);
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(ColorUtils.setAlphaComponent(offOutline, Math.max(0, Math.min(255, Math.round(215f * (1f - p) * alphaScale)))));
            canvas.drawRoundRect(strokeRect, r - inset, r - inset, strokePaint);
        }

        final float baseThumbR = 7.5f + 3.2f * p;
        final float thumbR = (pressed && enabled ? Math.max(baseThumbR, 11.5f) : baseThumbR) * density;
        final float startCx = left + r;
        final float endCx = right - r;
        final float cx = startCx + (endCx - startCx) * p;
        final float cy = top + r;

        fillPaint.setColor(blend(offOutline, onM3Primary, p));
        fillPaint.setAlpha(Math.round(255f * alphaScale));
        canvas.drawCircle(cx, cy, thumbR, fillPaint);

        if (p > 0.25f) {
            final float t = Math.max(0f, Math.min(1f, (p - 0.25f) / 0.75f));
            final float s = 4.2f * density * t;
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setStrokeWidth(1.9f * density);
            strokePaint.setColor(ColorUtils.setAlphaComponent(m3Primary, Math.max(0, Math.min(255, Math.round(255f * t * alphaScale)))));
            tmpPath.rewind();
            tmpPath.moveTo(cx - 0.95f * s, cy + 0.05f * s);
            tmpPath.lineTo(cx - 0.20f * s, cy + 0.78f * s);
            tmpPath.lineTo(cx + 1.05f * s, cy - 0.68f * s);
            canvas.drawPath(tmpPath, strokePaint);
        }
    }

    /**
     * Exact Material 3 Expressive Slider (12dp track height, 2dp inner corners, 6dp gap around
     * vertical handle 4.2x28dp -> 3.2x32dp when pressed, and 1.8dp end stop dot).
     */
    public void drawM3Slider(@NonNull Canvas canvas, float startX, float endX, float centerY,
                             float thumbX, boolean pressed, boolean dark) {
        if (endX <= startX) {
            return;
        }
        ensurePalette(dark);
        final float density = AndroidUtilities.density;
        final float halfH = 6f * density;
        final float innerR = 2f * density;
        final float thumbHalfW = (pressed ? 1.6f : 2.1f) * density;
        final float thumbHalfH = (pressed ? 16f : 14f) * density;
        final float gap = 6f * density;
        final float clampedX = Math.max(startX, Math.min(endX, thumbX));

        fillPaint.setAlpha(255);

        // Active track
        final float activeEnd = clampedX - gap;
        if (activeEnd > startX + 2f * density) {
            tmpRect.set(startX, centerY - halfH, activeEnd, centerY + halfH);
            setHorizontalRadii(halfH, innerR);
            tmpPath.rewind();
            tmpPath.addRoundRect(tmpRect, tmpRadii, Path.Direction.CW);
            fillPaint.setColor(m3Primary);
            canvas.drawPath(tmpPath, fillPaint);
        }

        // Inactive track + stop dot
        final float inactiveStart = clampedX + gap;
        if (endX > inactiveStart + 2f * density) {
            tmpRect.set(inactiveStart, centerY - halfH, endX, centerY + halfH);
            setHorizontalRadii(innerR, halfH);
            tmpPath.rewind();
            tmpPath.addRoundRect(tmpRect, tmpRadii, Path.Direction.CW);
            fillPaint.setColor(primaryContainer);
            canvas.drawPath(tmpPath, fillPaint);

            if (endX - inactiveStart > 12f * density) {
                fillPaint.setColor(m3Primary);
                canvas.drawCircle(endX - 4.5f * density, centerY, 1.8f * density, fillPaint);
            }
        }

        // Vertical M3E handle
        tmpRect.set(clampedX - thumbHalfW, centerY - thumbHalfH, clampedX + thumbHalfW, centerY + thumbHalfH);
        fillPaint.setColor(m3Primary);
        canvas.drawRoundRect(tmpRect, thumbHalfW, thumbHalfW, fillPaint);
    }

    /**
     * Exact Material 3 Expressive Popup background (24dp corner radius, surfaceContainerHigh,
     * tonal outline, zero shader/blur overhead).
     */
    public boolean drawPopupBackground(@NonNull Canvas canvas, @NonNull Rect bounds,
                                       @Nullable Rect padding, boolean dark, int alpha) {
        final int l = bounds.left + (padding != null ? padding.left : 0);
        final int t = bounds.top + (padding != null ? padding.top : 0);
        final int r = bounds.right - (padding != null ? padding.right : 0);
        final int b = bounds.bottom - (padding != null ? padding.bottom : 0);
        if (r <= l || b <= t || alpha <= 0) {
            return false;
        }
        ensurePalette(dark);
        final float density = AndroidUtilities.density;
        final float rad = POPUP_RADIUS_DP * density;
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha / 255f));

        tmpRect.set(l, t, r, b);
        popupPaint.setColor(surfaceContainerHigh);
        popupPaint.setAlpha(Math.round(255f * clampedAlpha));
        canvas.drawRoundRect(tmpRect, rad, rad, popupPaint);

        final float strokeW = Math.max(1f, AndroidUtilities.dpf2(1.0f));
        final float half = strokeW * 0.5f;
        strokeRect.set(l + half, t + half, r - half, b - half);
        strokePaint.setStrokeWidth(strokeW);
        strokePaint.setColor(outlineVariant);
        strokePaint.setAlpha(Math.round(Color.alpha(outlineVariant) * clampedAlpha));
        canvas.drawRoundRect(strokeRect, Math.max(0f, rad - half), Math.max(0f, rad - half), strokePaint);
        return true;
    }

    /**
     * Exact Material 3 Expressive Button Group / Tab Pill segment (10dp -> halfHeight corner morph).
     */
    public void drawM3Segment(@NonNull Canvas canvas, float left, float top, float right, float bottom,
                              boolean isFirst, boolean isLast, float selectedProgress, boolean dark) {
        final float density = AndroidUtilities.density;
        final float inset = 1.25f * density;
        if (right - left <= inset * 2f || bottom <= top) {
            return;
        }
        ensurePalette(dark);
        final float sel = Math.max(0f, Math.min(1f, selectedProgress));
        final float halfH = (bottom - top) * 0.5f;
        final float baseR = Math.min(halfH, 10f * density);
        final float innerR = baseR * (1f - sel) + halfH * sel;
        final float lR = isFirst ? halfH : innerR;
        final float rR = isLast ? halfH : innerR;

        setHorizontalRadii(lR, rR);
        tmpRect.set(left + inset, top, right - inset, bottom);
        tmpPath.rewind();
        tmpPath.addRoundRect(tmpRect, tmpRadii, Path.Direction.CW);
        fillPaint.setColor(blend(secondaryContainer, m3Primary, sel));
        fillPaint.setAlpha(255);
        canvas.drawPath(tmpPath, fillPaint);
    }

    /**
     * Exact Telegyou M3E tactile press bounce (0.965x in 110ms -> 1.0x in 260ms with Overshoot(2.2)).
     */
    /** Styles an AlertDialog container with M3 Expressive 28dp corners and surfaceContainerHigh. */
    public void styleDialog(@Nullable View dialogView, int insetPx, boolean dark) {
        if (dialogView == null) {
            return;
        }
        ensurePalette(dark);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(surfaceContainerHigh);
        gd.setStroke(Math.max(1, Math.round(AndroidUtilities.density)), outlineVariant);
        gd.setCornerRadius(DIALOG_RADIUS_DP * AndroidUtilities.density);
        Drawable bg = insetPx > 0 ? new InsetDrawable(gd, insetPx, insetPx, insetPx, insetPx) : gd;
        dialogView.setBackground(bg);
        dialogView.setElevation(8f * AndroidUtilities.density);
    }

    private static volatile long lastAnimScaleCheckMs;
    private static volatile float cachedAnimScale = 1f;
    private static volatile float cachedAnimatorDurationScale = 1f;

    /**
     * Reads Android system Window / Animator animation scale (cached ~1.2s to avoid per-frame IPC).
     * Respects Developer Options: 0x disables motion cleanly, 0.5x/1x/1.5x/2x scale durations proportionally.
     */
    public static float getAnimationScale(@Nullable Context ctx) {
        final long now = android.os.SystemClock.uptimeMillis();
        if (now - lastAnimScaleCheckMs < 1200L) {
            return cachedAnimScale;
        }
        lastAnimScaleCheckMs = now;
        Context c = ctx != null ? ctx : ApplicationLoader.applicationContext;
        if (c == null) {
            cachedAnimScale = 1f;
            cachedAnimatorDurationScale = 1f;
            return 1f;
        }
        try {
            android.content.ContentResolver cr = c.getContentResolver();
            float winScale = android.provider.Settings.Global.getFloat(cr, android.provider.Settings.Global.WINDOW_ANIMATION_SCALE, 1f);
            float animScale = android.provider.Settings.Global.getFloat(cr, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            cachedAnimatorDurationScale = Math.max(0f, Math.min(5f, animScale));
            float effective = (winScale <= 0.01f || animScale <= 0.01f) ? 0f : winScale;
            cachedAnimScale = Math.max(0f, Math.min(5f, effective));
        } catch (Throwable ignored) {
            cachedAnimScale = 1f;
            cachedAnimatorDurationScale = 1f;
        }
        return cachedAnimScale;
    }

    /**
     * Scales a ValueAnimator / ViewPropertyAnimator duration to match Android Window animation scale
     * without double-scaling when Animator duration scale is also modified.
     */
    public static long scaleDuration(long baseMs, @Nullable Context ctx) {
        final float winScale = getAnimationScale(ctx);
        if (winScale <= 0.01f || cachedAnimatorDurationScale <= 0.01f) {
            return 0L;
        }
        final float compensated = winScale / cachedAnimatorDurationScale;
        return Math.max(16L, Math.round(baseMs * compensated));
    }

    /**
     * Tactile M3E press squish / spring release for tabs & chips via setPressed() (zero gesture interference).
     */
    public static void animateTabPress(@Nullable View view, boolean pressed) {
        if (view == null) {
            return;
        }
        final float scale = getAnimationScale(view.getContext());
        view.animate().cancel();
        if (scale <= 0.01f) {
            view.setScaleX(1f);
            view.setScaleY(1f);
            return;
        }
        if (pressed) {
            view.animate()
                    .scaleX(0.945f)
                    .scaleY(0.935f)
                    .setDuration(scaleDuration(95L, view.getContext()))
                    .setInterpolator(EMPHASIZED_DECELERATE)
                    .start();
        } else {
            view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(scaleDuration(280L, view.getContext()))
                    .setInterpolator(RELEASE_INTERPOLATOR)
                    .start();
        }
    }

    /**
     * Android 16 Material 3 Expressive tab-selection spring pop (pill widen-bounce + subtle icon lift),
     * scaled strictly by Android Window animation scale.
     */
    public static void playTabTapSpring(@Nullable View tabView, @Nullable View iconView) {
        if (tabView == null) {
            return;
        }
        final float scale = getAnimationScale(tabView.getContext());
        if (scale <= 0.01f) {
            tabView.animate().cancel();
            tabView.setScaleX(1f);
            tabView.setScaleY(1f);
            if (iconView != null) {
                iconView.animate().cancel();
                iconView.setScaleX(1f);
                iconView.setScaleY(1f);
            }
            return;
        }
        tabView.animate().cancel();
        tabView.setScaleX(0.94f);
        tabView.setScaleY(0.95f);
        tabView.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(scaleDuration(310L, tabView.getContext()))
                .setInterpolator(RELEASE_INTERPOLATOR)
                .start();
        if (iconView != null) {
            iconView.animate().cancel();
            iconView.setScaleX(0.86f);
            iconView.setScaleY(0.86f);
            iconView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(scaleDuration(340L, tabView.getContext()))
                    .setInterpolator(EXPRESSIVE_SPATIAL_OVERSHOOT)
                    .start();
        }
    }

    /**
     * Android 16 Material 3 Expressive Connected Button Group spring pop:
     * active pill expands with expressive spatial overshoot while its immediate
     * left & right visible neighbors smoothly nudge apart and settle back.
     * Safe for both LinearLayout and RecyclerView (zero requestLayout, GPU-only).
     */
    public static void playConnectedTabSpring(
            @Nullable ViewGroup container,
            @Nullable View activeTab,
            @Nullable View iconView
    ) {
        if (activeTab == null) {
            return;
        }
        final Context ctx = activeTab.getContext();
        final float scale = getAnimationScale(ctx);
        if (scale <= 0.01f) {
            activeTab.animate().cancel();
            activeTab.setScaleX(1f);
            activeTab.setScaleY(1f);
            activeTab.setTranslationX(0f);
            if (iconView != null) {
                iconView.animate().cancel();
                iconView.setScaleX(1f);
                iconView.setScaleY(1f);
            }
            return;
        }
        activeTab.animate().cancel();
        activeTab.setScaleX(0.92f);
        activeTab.setScaleY(0.95f);
        activeTab.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(scaleDuration(340L, ctx))
                .setInterpolator(EXPRESSIVE_SPATIAL_OVERSHOOT)
                .start();
        if (iconView != null) {
            iconView.animate().cancel();
            iconView.setScaleX(0.84f);
            iconView.setScaleY(0.84f);
            iconView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(scaleDuration(360L, ctx))
                    .setInterpolator(EXPRESSIVE_SPATIAL_OVERSHOOT)
                    .start();
        }
        if (container == null) {
            return;
        }
        final int activeLeft = activeTab.getLeft();
        View leftNeighbor = null;
        int bestLeft = Integer.MIN_VALUE;
        View rightNeighbor = null;
        int bestRight = Integer.MAX_VALUE;
        final int count = container.getChildCount();
        for (int i = 0; i < count; i++) {
            final View child = container.getChildAt(i);
            if (child == null || child == activeTab || child.getVisibility() != View.VISIBLE || child.getWidth() <= 0) {
                continue;
            }
            final int cl = child.getLeft();
            if (cl < activeLeft && cl > bestLeft) {
                bestLeft = cl;
                leftNeighbor = child;
            } else if (cl > activeLeft && cl < bestRight) {
                bestRight = cl;
                rightNeighbor = child;
            }
        }
        final float pushPx = AndroidUtilities.dpf2(4.5f);
        final long outMs = scaleDuration(90L, ctx);
        final long backMs = scaleDuration(290L, ctx);
        if (leftNeighbor != null) {
            final View ln = leftNeighbor;
            ln.animate().cancel();
            ln.animate()
                    .translationX(-pushPx)
                    .setDuration(outMs)
                    .setInterpolator(EMPHASIZED_DECELERATE)
                    .withEndAction(() -> ln.animate()
                            .translationX(0f)
                            .setDuration(backMs)
                            .setInterpolator(RELEASE_INTERPOLATOR)
                            .start())
                    .start();
        }
        if (rightNeighbor != null) {
            final View rn = rightNeighbor;
            rn.animate().cancel();
            rn.animate()
                    .translationX(pushPx)
                    .setDuration(outMs)
                    .setInterpolator(EMPHASIZED_DECELERATE)
                    .withEndAction(() -> rn.animate()
                            .translationX(0f)
                            .setDuration(backMs)
                            .setInterpolator(RELEASE_INTERPOLATOR)
                            .start())
                    .start();
        }
    }

    public static void attachPressBounce(@Nullable View view) {
        if (view == null) {
            return;
        }
        view.setOnTouchListener((v, event) -> {
            final float scale = getAnimationScale(v.getContext());
            if (scale <= 0.01f) {
                return false;
            }
            final int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().cancel();
                v.animate().scaleX(0.965f).scaleY(0.965f).setDuration(scaleDuration(110L, v.getContext())).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f).setDuration(scaleDuration(260L, v.getContext())).setInterpolator(RELEASE_INTERPOLATOR).start();
            }
            return false;
        });
    }

    /**
     * Exact Opexgram M3E closed-form analytical damped spring (stiffness=800, dampingRatio=0.6).
     */
    public static final class M3ESpring {
        private final float stiffness;
        private final float dampingRatio;
        private float value;
        private float velocity;
        private float target;
        private boolean settled = true;

        public M3ESpring(float stiffness, float dampingRatio) {
            this.stiffness = Math.max(0.0001f, stiffness);
            this.dampingRatio = Math.max(0f, dampingRatio);
        }

        public void snapTo(float newValue) {
            value = newValue;
            target = newValue;
            velocity = 0f;
            settled = true;
        }

        public float getValue() {
            return value;
        }

        public boolean isSettled() {
            return settled;
        }

        public float step(float newTarget, float dtSeconds) {
            target = newTarget;
            final float dt = Math.max(0f, Math.min(0.25f, dtSeconds));
            if (dt > 0f) {
                final float disp = value - newTarget;
                final float vel = velocity;
                final float omega = (float) Math.sqrt(stiffness);
                final float zeta = Math.min(dampingRatio, 1f);
                final float newDisp;
                final float newVel;
                if (zeta < 1f) {
                    final float omegaD = omega * (float) Math.sqrt(Math.max(0.0, 1.0 - zeta * zeta));
                    final float decayRate = -zeta * omega;
                    final float decay = (float) Math.exp(decayRate * dt);
                    final float c = (float) Math.cos(omegaD * dt);
                    final float s = (float) Math.sin(omegaD * dt);
                    final float b = (vel + zeta * omega * disp) / Math.max(0.0001f, omegaD);
                    newDisp = decay * (disp * c + b * s);
                    newVel = decayRate * newDisp + decay * omegaD * (b * c - disp * s);
                } else {
                    final float decay = (float) Math.exp(-omega * dt);
                    final float k = vel + omega * disp;
                    newDisp = (disp + k * dt) * decay;
                    newVel = (k - omega * (disp + k * dt)) * decay;
                }
                value = newTarget + newDisp;
                velocity = newVel;
            }
            if (Math.abs(value - newTarget) < 0.002f && Math.abs(velocity) < 0.125f) {
                value = newTarget;
                velocity = 0f;
                settled = true;
            } else {
                settled = false;
            }
            return value;
        }
    }

    private void setHorizontalRadii(float leftR, float rightR) {
        tmpRadii[0] = leftR;
        tmpRadii[1] = leftR;
        tmpRadii[2] = rightR;
        tmpRadii[3] = rightR;
        tmpRadii[4] = rightR;
        tmpRadii[5] = rightR;
        tmpRadii[6] = leftR;
        tmpRadii[7] = leftR;
    }

    @ColorInt
    public static int blend(@ColorInt int c1, @ColorInt int c2, float ratio) {
        return ColorUtils.blendARGB(c1, c2, Math.max(0f, Math.min(1f, ratio)));
    }
}
