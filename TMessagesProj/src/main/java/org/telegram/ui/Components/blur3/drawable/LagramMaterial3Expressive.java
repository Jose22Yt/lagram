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
    public static final PathInterpolator EMPHASIZED_DECELERATE = new PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f);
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

    private void ensurePalette(boolean dark) {
        final int bg = safeThemeColor(Theme.key_windowBackgroundWhite, dark ? 0xFF101215 : 0xFFFFFFFF);
        final int themeAccent = safeThemeColor(Theme.key_featuredStickers_addButton, 0xFF9B5CFF);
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

        int seedAccent = (themeAccent & 0x00FFFFFF) != 0 ? (themeAccent | 0xFF000000) : 0xFF9B5CFF;
        boolean resolvedMonet = false;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && ctx != null) {
            try {
                final int sysAccent500 = ContextCompat.getColor(ctx, android.R.color.system_accent1_500);
                if ((sysAccent500 & 0x00FFFFFF) != 0) {
                    seedAccent = sysAccent500 | 0xFF000000;
                }
                final int n1_900 = ContextCompat.getColor(ctx, android.R.color.system_neutral1_900);
                final int n1_800 = ContextCompat.getColor(ctx, android.R.color.system_neutral1_800);
                final int n1_50 = ContextCompat.getColor(ctx, android.R.color.system_neutral1_50);
                final int n1_100 = ContextCompat.getColor(ctx, android.R.color.system_neutral1_100);
                final int n2_700 = ContextCompat.getColor(ctx, android.R.color.system_neutral2_700);
                final int n2_300 = ContextCompat.getColor(ctx, android.R.color.system_neutral2_300);
                final int n2_200 = ContextCompat.getColor(ctx, android.R.color.system_neutral2_200);
                final int a1_100 = ContextCompat.getColor(ctx, android.R.color.system_accent1_100);
                final int a1_200 = ContextCompat.getColor(ctx, android.R.color.system_accent1_200);
                final int a1_700 = ContextCompat.getColor(ctx, android.R.color.system_accent1_700);

                computeWcagPrimary(seedAccent, dark);

                if (dark) {
                    final int darkAnchor = isAmoledBg ? 0xFF101215 : (n1_900 | 0xFF000000);
                    surfaceBase = blend(darkAnchor, m3Primary, 0.06f) | 0xFF000000;
                    surfaceContainerLow = blend(darkAnchor, m3Primary, 0.03f) | 0xFF000000;
                    surfaceContainer = blend(n1_900, n1_800, 0.25f) | 0xFF000000;
                    final int baseHigh = blend(n1_900, n1_800, 0.46f);
                    final int baseHighest = blend(n1_900, n1_800, 0.70f);
                    surfaceContainerHigh = blend(baseHigh, a1_200, 0.09f) | 0xFF000000;
                    surfaceContainerHighest = blend(baseHighest, a1_200, 0.12f) | 0xFF000000;
                    primaryContainer = blend(a1_700, a1_200, 0.16f) | 0xFF000000;
                    secondaryContainer = blend(surfaceBase, m3Primary, 0.24f) | 0xFF000000;
                    onSurface = 0xFFF2EFF7;
                    onSurfaceVariant = (n2_200 & 0x00FFFFFF) | 0xEB000000;
                    outlineVariant = ColorUtils.setAlphaComponent(blend(n2_700, a1_200, 0.22f), 76);
                    cardSurface = blend(surfaceBase, m3Primary, 0.14f) | 0xFF000000;
                    pinnedSurface = blend(surfaceBase, m3Primary, 0.19f) | 0xFF000000;
                    unreadSurface = blend(surfaceBase, m3Primary, 0.27f) | 0xFF000000;
                    inBubbleSurface = blend(0xFF222129, seedAccent, 0.10f) | 0xFF000000;
                    outBubbleSurface = blend(a1_700, seedAccent, 0.25f) | 0xFF000000;
                } else {
                    surfaceBase = blend(0xFFFCFBFF, m3Primary, 0.03f) | 0xFF000000;
                    surfaceContainerLow = blend(n1_50, a1_100, 0.12f) | 0xFF000000;
                    surfaceContainer = blend(n1_50, a1_100, 0.18f) | 0xFF000000;
                    surfaceContainerHigh = blend(n1_50, a1_100, 0.26f) | 0xFF000000;
                    surfaceContainerHighest = blend(n1_100, a1_100, 0.34f) | 0xFF000000;
                    primaryContainer = blend(a1_100, a1_200, 0.28f) | 0xFF000000;
                    secondaryContainer = blend(0xFFF1ECFC, m3Primary, 0.16f) | 0xFF000000;
                    onSurface = 0xFF1D1B20;
                    onSurfaceVariant = (n2_700 & 0x00FFFFFF) | 0xF0000000;
                    outlineVariant = ColorUtils.setAlphaComponent(blend(n2_300, a1_200, 0.24f), 110);
                    cardSurface = blend(0xFFFCFAFF, m3Primary, 0.055f) | 0xFF000000;
                    pinnedSurface = blend(0xFFF2EDFC, m3Primary, 0.14f) | 0xFF000000;
                    unreadSurface = blend(0xFFEEE8FC, m3Primary, 0.21f) | 0xFF000000;
                    inBubbleSurface = blend(0xFFFFFBFF, seedAccent, 0.035f) | 0xFF000000;
                    outBubbleSurface = blend(a1_100, seedAccent, 0.18f) | 0xFF000000;
                }
                resolvedMonet = true;
            } catch (Throwable ignored) {
                resolvedMonet = false;
            }
        }

        if (!resolvedMonet) {
            computeWcagPrimary(seedAccent, dark);
            if (dark) {
                final int darkBase = isAmoledBg ? 0xFF111113 : blend(bg | 0xFF000000, 0xFFFFFFFF, 0.05f);
                surfaceBase = blend(darkBase, m3Primary, 0.08f) | 0xFF000000;
                surfaceContainerLow = blend(darkBase, m3Primary, 0.03f) | 0xFF000000;
                surfaceContainer = blend(surfaceBase, m3Primary, 0.14f) | 0xFF000000;
                surfaceContainerHigh = blend(surfaceBase, m3Primary, 0.21f) | 0xFF000000;
                surfaceContainerHighest = blend(surfaceBase, m3Primary, 0.27f) | 0xFF000000;
                primaryContainer = blend(surfaceBase, m3Primary, 0.36f) | 0xFF000000;
                secondaryContainer = blend(surfaceBase, m3Primary, 0.25f) | 0xFF000000;
                onSurface = 0xFFF2EFF7;
                onSurfaceVariant = 0xEBC7C2D0;
                outlineVariant = ColorUtils.setAlphaComponent(m3Primary, 68);
                cardSurface = blend(surfaceBase, m3Primary, 0.16f) | 0xFF000000;
                pinnedSurface = blend(surfaceBase, m3Primary, 0.19f) | 0xFF000000;
                unreadSurface = blend(surfaceBase, m3Primary, 0.28f) | 0xFF000000;
                inBubbleSurface = blend(0xFF24212C, seedAccent, 0.10f) | 0xFF000000;
                outBubbleSurface = blend(0xFF35265D, seedAccent, 0.28f) | 0xFF000000;
            } else {
                surfaceBase = blend(0xFFFCFBFF, m3Primary, 0.03f) | 0xFF000000;
                surfaceContainerLow = blend(0xFFECE6F7, m3Primary, 0.13f) | 0xFF000000;
                surfaceContainer = blend(0xFFFCFAFF, m3Primary, 0.045f) | 0xFF000000;
                surfaceContainerHigh = blend(0xFFF3EEFC, m3Primary, 0.13f) | 0xFF000000;
                surfaceContainerHighest = blend(0xFFEBE4F7, m3Primary, 0.18f) | 0xFF000000;
                primaryContainer = blend(0xFFEDE6FD, m3Primary, 0.24f) | 0xFF000000;
                secondaryContainer = blend(0xFFF1ECFC, m3Primary, 0.16f) | 0xFF000000;
                onSurface = 0xFF1D1B20;
                onSurfaceVariant = 0xF049454F;
                outlineVariant = ColorUtils.setAlphaComponent(m3Primary, 52);
                cardSurface = blend(0xFFFCFAFF, m3Primary, 0.045f) | 0xFF000000;
                pinnedSurface = blend(0xFFF2EDFC, m3Primary, 0.15f) | 0xFF000000;
                unreadSurface = blend(0xFFEEE8FC, m3Primary, 0.22f) | 0xFF000000;
                inBubbleSurface = blend(0xFFFFFBFF, seedAccent, 0.035f) | 0xFF000000;
                outBubbleSurface = blend(0xFFEADDFF, seedAccent, 0.16f) | 0xFF000000;
            }
        }
        paletteValid = true;
    }

    /**
     * Exact Telegyou M3E WCAG AA (>= 4.6:1) contrast loop for primary / onPrimary.
     */
    private void computeWcagPrimary(@ColorInt int seed, boolean dark) {
        rawAccent = seed;
        int primary = dark
                ? blend(seed, Color.WHITE, 0.55f)
                : blend(seed, 0xFF201B28, 0.20f);
        final int onPrimary = dark
                ? blend(seed, 0xFF140F1B, 0.82f)
                : Color.WHITE;
        final int adjustTarget = dark ? Color.WHITE : 0xFF17121F;

        int guard = 0;
        while (guard < 12 && ColorUtils.calculateContrast(onPrimary, primary) < 4.6) {
            primary = blend(primary, adjustTarget, 0.12f);
            guard++;
        }
        m3Primary = primary | 0xFF000000;
        onM3Primary = onPrimary | 0xFF000000;
        primaryReadable = dark ? blend(m3Primary, Color.WHITE, 0.24f) : blend(m3Primary, Color.BLACK, 0.16f);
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
        if (view != null && view.getParent() instanceof ViewGroup) {
            final ViewGroup parent = (ViewGroup) view.getParent();
            if (parent.getClipChildren()) {
                parent.setClipChildren(false);
            }
        }
        ensurePalette(dark);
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
                : blend(0xFFE7E0EE, m3Primary, 0.10f);
        final int offOutline = dark ? 0xFF938F99 : 0xFF79747E;

        tmpRect.set(left, top, right, bottom);
        fillPaint.setColor(blend(offTrack, m3Primary, p));
        fillPaint.setAlpha(255);
        canvas.drawRoundRect(tmpRect, r, r, fillPaint);

        if (p < 0.99f) {
            final float strokeW = 1.8f * density;
            final float inset = strokeW * 0.5f;
            strokeRect.set(left + inset, top + inset, right - inset, bottom - inset);
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(ColorUtils.setAlphaComponent(offOutline, Math.max(0, Math.min(255, Math.round(215f * (1f - p))))));
            canvas.drawRoundRect(strokeRect, r - inset, r - inset, strokePaint);
        }

        final float baseThumbR = 7.5f + 3.2f * p;
        final float thumbR = (pressed ? Math.max(baseThumbR, 11.5f) : baseThumbR) * density;
        final float startCx = left + r;
        final float endCx = right - r;
        final float cx = startCx + (endCx - startCx) * p;
        final float cy = top + r;

        fillPaint.setColor(blend(offOutline, onM3Primary, p));
        fillPaint.setAlpha(255);
        canvas.drawCircle(cx, cy, thumbR, fillPaint);

        if (p > 0.25f) {
            final float t = Math.max(0f, Math.min(1f, (p - 0.25f) / 0.75f));
            final float s = 4.2f * density * t;
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setStrokeWidth(1.9f * density);
            strokePaint.setColor(ColorUtils.setAlphaComponent(m3Primary, Math.max(0, Math.min(255, Math.round(255f * t)))));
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
        gd.setCornerRadius(DIALOG_RADIUS_DP * AndroidUtilities.density);
        Drawable bg = insetPx > 0 ? new InsetDrawable(gd, insetPx, insetPx, insetPx, insetPx) : gd;
        dialogView.setBackground(bg);
    }

    public static void attachPressBounce(@Nullable View view) {
        if (view == null) {
            return;
        }
        view.setOnTouchListener((v, event) -> {
            final int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().cancel();
                v.animate().scaleX(0.965f).scaleY(0.965f).setDuration(110L).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f).setDuration(260L).setInterpolator(RELEASE_INTERPOLATOR).start();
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
