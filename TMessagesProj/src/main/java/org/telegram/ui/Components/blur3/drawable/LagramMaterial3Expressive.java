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
import org.telegram.ui.Components.wavy.MargeletWavyArc;

/**
 * Official Material 3 Expressive (Android 16/17) + optional Monet Dynamic Color engine for Lagram,
 * active when {@link org.telegram.messenger.LagramConfig#materialExpressiveStyleEnabled} is enabled.
 * Provides full M3 tonal roles, WCAG >= 4.6:1 container contrast enforcement, tonal elevation
 * with crisp 1dp outlineVariant perimeter definition, true AMOLED stepping, and zero-allocation 120Hz rendering.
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

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint popupPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmpRect = new RectF();
    private final RectF strokeRect = new RectF();
    private final Path tmpPath = new Path();
    private final float[] tmpRadii = new float[8];

    public static final int SCRIM_COLOR = 0x52000000;

    private volatile boolean paletteValid;
    private boolean cachedDark;
    private int cachedBg;
    private int cachedAccent;
    private int cachedUiMode;
    private boolean cachedDynamicWallpaper;
    private int cachedSysAccent500;
    private boolean isAmoledBg;

    // Resolved Monet / WCAG >= 4.6:1 tonal tokens
    private int rawAccent;
    private int m3Primary;
    private int onM3Primary;
    private int primaryReadable;
    private int inversePrimary;
    private int surfaceBase;
    private int surfaceContainerLow;
    private int surfaceContainer;
    private int surfaceContainerHigh;
    private int surfaceContainerHighest;
    private int primaryContainer;
    private int onPrimaryContainer;
    private int secondaryContainer;
    private int onSecondaryContainer;
    private int tertiary;
    private int onTertiary;
    private int tertiaryContainer;
    private int onTertiaryContainer;
    private int errorColor;
    private int onErrorColor;
    private int errorContainer;
    private int onErrorContainer;
    private int inverseSurface;
    private int inverseOnSurface;
    private int onSurface;
    private int onSurfaceVariant;
    private int outlineVariant;
    private int tonalTopSheen;
    private int cardSurface;
    private int pinnedSurface;
    private int unreadSurface;
    private int inBubbleSurface;
    private int outBubbleSurface;
    private int onInBubble;
    private int onOutBubble;
    private int inLink, outLink, selectedInLink, selectedOutLink;
    private int inBubbleMeta;
    private int outBubbleMeta;
    private int replyBarIn;
    private int replyBarOut;
    private int bubbleSelected;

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
     * Resolves and caches the full Material 3 Expressive tonal palette dynamically derived from the active
     * Telegram theme background and accent, enforcing WCAG AA >= 4.6:1 contrast on primary/onPrimary pairs.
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
            c = safeThemeColor(Theme.key_windowBackgroundWhiteBlueText4, 0xFF3390EC);
        }
        return (c & 0x00FFFFFF) != 0 ? (c | 0xFF000000) : 0xFF3390EC;
    }

    private static int readSystemColorSafe(@Nullable Context ctx, int resId, int fallback) {
        if (ctx == null) {
            return fallback;
        }
        try {
            return ContextCompat.getColor(ctx, resId) | 0xFF000000;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    /**
     * Adjusts foreground color toward {@code adjustTarget} until WCAG contrast against {@code bg}
     * reaches at least {@code minContrast}.
     */
    private static int ensureContrast(@ColorInt int fg, @ColorInt int bg, @ColorInt int adjustTarget, double minContrast) {
        int out = fg | 0xFF000000;
        final int opaqueBg = bg | 0xFF000000;
        int guard = 0;
        while (guard < 16 && ColorUtils.calculateContrast(out, opaqueBg) < minContrast) {
            out = blend(out, adjustTarget, 0.14f) | 0xFF000000;
            guard++;
        }
        return out;
    }

    /**
     * Computes a harmonious tertiary hue (+60 deg HSL shift) when system Monet accent3 is unavailable.
     */
    private static int deriveTertiarySeed(@ColorInt int seed) {
        final float[] hsl = new float[3];
        ColorUtils.colorToHSL(seed | 0xFF000000, hsl);
        hsl[0] = (hsl[0] + 60f) % 360f;
        hsl[1] = Math.max(0.28f, Math.min(0.75f, hsl[1]));
        hsl[2] = Math.max(0.35f, Math.min(0.62f, hsl[2]));
        return ColorUtils.HSLToColor(hsl) | 0xFF000000;
    }

    private void ensurePalette(boolean dark) {
        final int bg = safeThemeColor(Theme.key_windowBackgroundWhite, dark ? 0xFF101215 : 0xFFFFFFFF);
        final int themeAccent = resolveActiveTelegramAccent();
        final Context ctx = ApplicationLoader.applicationContext;
        final int uiMode = ctx != null && ctx.getResources() != null
                ? (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                : 0;
        final boolean dynamicWallpaper = org.telegram.messenger.LagramConfig.useMaterialWallpaperPalette()
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && ctx != null;
        final int sysAccent500 = dynamicWallpaper
                ? readSystemColorSafe(ctx, android.R.color.system_accent1_500, themeAccent)
                : 0;

        if (paletteValid
                && cachedDark == dark
                && cachedBg == bg
                && cachedAccent == themeAccent
                && cachedUiMode == uiMode
                && cachedDynamicWallpaper == dynamicWallpaper
                && cachedSysAccent500 == sysAccent500) {
            return;
        }
        cachedDark = dark;
        cachedBg = bg;
        cachedAccent = themeAccent;
        cachedUiMode = uiMode;
        cachedDynamicWallpaper = dynamicWallpaper;
        cachedSysAccent500 = sysAccent500;
        isAmoledBg = dark && Color.red(bg) < 16 && Color.green(bg) < 16 && Color.blue(bg) < 16;

        final int seedAccent = dynamicWallpaper ? sysAccent500 : themeAccent;
        final int seedTertiary = dynamicWallpaper
                ? readSystemColorSafe(ctx, android.R.color.system_accent3_500, deriveTertiarySeed(seedAccent))
                : deriveTertiarySeed(seedAccent);

        if (dynamicWallpaper) {
            final int sysA1_200 = readSystemColorSafe(ctx, android.R.color.system_accent1_200, blend(seedAccent, Color.WHITE, 0.30f));
            final int sysA1_600 = readSystemColorSafe(ctx, android.R.color.system_accent1_600, blend(seedAccent, 0xFF141218, 0.14f));
            final int sysA1_800 = readSystemColorSafe(ctx, android.R.color.system_accent1_800, blend(0xFF141218, seedAccent, 0.35f));
            final int sysA1_100 = readSystemColorSafe(ctx, android.R.color.system_accent1_100, blend(Color.WHITE, seedAccent, 0.24f));
            final int sysA1_900 = readSystemColorSafe(ctx, android.R.color.system_accent1_900, blend(0xFF100E14, seedAccent, 0.20f));
            final int sysN1_900 = readSystemColorSafe(ctx, android.R.color.system_neutral1_900, 0xFF141218);
            final int sysN1_800 = readSystemColorSafe(ctx, android.R.color.system_neutral1_800, 0xFF2B2930);
            final int sysN1_50 = readSystemColorSafe(ctx, android.R.color.system_neutral1_50, 0xFFF4F3F7);
            final int sysN1_100 = readSystemColorSafe(ctx, android.R.color.system_neutral1_100, 0xFFEAE8EF);
            final int sysN2_700 = readSystemColorSafe(ctx, android.R.color.system_neutral2_700, 0xFF49454F);
            final int sysN2_200 = readSystemColorSafe(ctx, android.R.color.system_neutral2_200, 0xFFCAC4D0);
            final int sysN2_100 = readSystemColorSafe(ctx, android.R.color.system_neutral2_100, 0xFFE6E0E9);
            final int sysA3_200 = readSystemColorSafe(ctx, android.R.color.system_accent3_200, blend(seedTertiary, Color.WHITE, 0.30f));
            final int sysA3_600 = readSystemColorSafe(ctx, android.R.color.system_accent3_600, blend(seedTertiary, 0xFF141218, 0.14f));
            final int sysA3_700 = readSystemColorSafe(ctx, android.R.color.system_accent3_700, blend(0xFF141218, seedTertiary, 0.38f));
            final int sysA3_100 = readSystemColorSafe(ctx, android.R.color.system_accent3_100, blend(Color.WHITE, seedTertiary, 0.24f));

            rawAccent = seedAccent;
            if (dark) {
                onM3Primary = ensureContrast(sysA1_800, sysA1_200, 0xFF0A0A0D, 4.6);
                m3Primary = ensureContrast(sysA1_200, onM3Primary, Color.WHITE, 4.6);
                primaryReadable = blend(m3Primary, Color.WHITE, 0.18f) | 0xFF000000;
                inversePrimary = sysA1_600;
                final int darkBase = isAmoledBg ? 0xFF000000 : sysN1_900;
                surfaceBase = darkBase;
                surfaceContainerLow = isAmoledBg ? 0xFF0C0C0E : blend(darkBase, sysN1_800, 0.28f) | 0xFF000000;
                surfaceContainer = isAmoledBg ? 0xFF141518 : blend(darkBase, sysN1_800, 0.48f) | 0xFF000000;
                surfaceContainerHigh = isAmoledBg ? 0xFF1C1D22 : blend(darkBase, sysN1_800, 0.72f) | 0xFF000000;
                surfaceContainerHighest = isAmoledBg ? 0xFF25262C : blend(sysN1_800, Color.WHITE, 0.08f) | 0xFF000000;
                primaryContainer = blend(darkBase, sysA1_800, isAmoledBg ? 0.85f : 1.0f) | 0xFF000000;
                onPrimaryContainer = ensureContrast(sysA1_100, primaryContainer, Color.WHITE, 4.6);
                secondaryContainer = blend(surfaceContainerHigh, sysA1_600, 0.26f) | 0xFF000000;
                onSecondaryContainer = ensureContrast(sysN2_100, secondaryContainer, Color.WHITE, 4.6);
                tertiary = sysA3_200;
                onTertiary = ensureContrast(sysA3_700, tertiary, 0xFF0A0A0D, 4.6);
                tertiaryContainer = sysA3_700;
                onTertiaryContainer = ensureContrast(sysA3_100, tertiaryContainer, Color.WHITE, 4.6);
                onSurface = sysN1_100;
                onSurfaceVariant = ColorUtils.setAlphaComponent(sysN2_200, 235);
                outlineVariant = ColorUtils.setAlphaComponent(sysN2_700, 150);
                inverseSurface = sysN1_100;
                inverseOnSurface = ensureContrast(sysN1_900, inverseSurface, 0xFF000000, 4.6);
                tonalTopSheen = ColorUtils.setAlphaComponent(blend(Color.WHITE, m3Primary, 0.22f), isAmoledBg ? 22 : 16);
                cardSurface = surfaceContainer;
                pinnedSurface = surfaceContainerHigh;
                unreadSurface = blend(surfaceContainerHigh, m3Primary, 0.16f) | 0xFF000000;
                inBubbleSurface = surfaceContainerHigh;
                outBubbleSurface = primaryContainer;
            } else {
                onM3Primary = Color.WHITE;
                m3Primary = ensureContrast(sysA1_600, onM3Primary, 0xFF141218, 4.6);
                primaryReadable = blend(m3Primary, Color.BLACK, 0.12f) | 0xFF000000;
                inversePrimary = sysA1_200;
                surfaceBase = (bg & 0x00FFFFFF) != 0 ? (bg | 0xFF000000) : 0xFFFCFCFE;
                surfaceContainerLow = blend(Color.WHITE, sysN1_50, 0.65f) | 0xFF000000;
                surfaceContainer = sysN1_50;
                surfaceContainerHigh = sysN1_100;
                surfaceContainerHighest = blend(sysN1_100, sysN2_200, 0.35f) | 0xFF000000;
                primaryContainer = sysA1_100;
                onPrimaryContainer = ensureContrast(sysA1_900, primaryContainer, 0xFF000000, 4.6);
                secondaryContainer = blend(sysN1_100, sysA1_100, 0.55f) | 0xFF000000;
                onSecondaryContainer = ensureContrast(sysN1_900, secondaryContainer, 0xFF000000, 4.6);
                tertiary = ensureContrast(sysA3_600, Color.WHITE, 0xFF141218, 4.6);
                onTertiary = Color.WHITE;
                tertiaryContainer = sysA3_100;
                onTertiaryContainer = ensureContrast(sysN1_900, tertiaryContainer, 0xFF000000, 4.6);
                onSurface = sysN1_900;
                onSurfaceVariant = ColorUtils.setAlphaComponent(sysN2_700, 240);
                outlineVariant = ColorUtils.setAlphaComponent(sysN2_200, 210);
                inverseSurface = sysN1_800;
                inverseOnSurface = ensureContrast(sysN1_50, inverseSurface, Color.WHITE, 4.6);
                tonalTopSheen = ColorUtils.setAlphaComponent(Color.WHITE, 120);
                cardSurface = surfaceContainerLow;
                pinnedSurface = surfaceContainer;
                unreadSurface = secondaryContainer;
                inBubbleSurface = surfaceContainerLow;
                outBubbleSurface = primaryContainer;
            }
        } else {
            computeWcagPrimary(seedAccent, dark);
            if (dark) {
                final int darkBase = isAmoledBg ? 0xFF000000 : blend(bg | 0xFF000000, 0xFFFFFFFF, 0.03f);
                surfaceBase = isAmoledBg ? 0xFF000000 : (blend(darkBase, seedAccent, 0.04f) | 0xFF000000);
                surfaceContainerLow = isAmoledBg
                        ? (blend(0xFF0C0D10, seedAccent, 0.04f) | 0xFF000000)
                        : (blend(darkBase, seedAccent, 0.06f) | 0xFF000000);
                surfaceContainer = isAmoledBg
                        ? (blend(0xFF141519, seedAccent, 0.07f) | 0xFF000000)
                        : (blend(blend(darkBase, 0xFFFFFFFF, 0.055f), seedAccent, 0.10f) | 0xFF000000);
                surfaceContainerHigh = isAmoledBg
                        ? (blend(0xFF1D1E24, seedAccent, 0.10f) | 0xFF000000)
                        : (blend(blend(darkBase, 0xFFFFFFFF, 0.095f), seedAccent, 0.14f) | 0xFF000000);
                surfaceContainerHighest = isAmoledBg
                        ? (blend(0xFF272830, seedAccent, 0.13f) | 0xFF000000)
                        : (blend(blend(darkBase, 0xFFFFFFFF, 0.145f), seedAccent, 0.18f) | 0xFF000000);
                primaryContainer = blend(darkBase, seedAccent, 0.34f) | 0xFF000000;
                onPrimaryContainer = ensureContrast(blend(0xFFECECFF, seedAccent, 0.22f), primaryContainer, Color.WHITE, 4.6);
                secondaryContainer = blend(surfaceContainerHigh, seedAccent, 0.22f) | 0xFF000000;
                onSecondaryContainer = ensureContrast(blend(0xFFEAEAF0, m3Primary, 0.18f), secondaryContainer, Color.WHITE, 4.6);
                tertiary = ensureContrast(blend(seedTertiary, Color.WHITE, 0.30f), 0xFF141218, Color.WHITE, 4.6);
                onTertiary = ensureContrast(blend(seedTertiary, 0xFF100E14, 0.86f), tertiary, 0xFF000000, 4.6);
                tertiaryContainer = blend(darkBase, seedTertiary, 0.32f) | 0xFF000000;
                onTertiaryContainer = ensureContrast(blend(0xFFF2ECF8, seedTertiary, 0.20f), tertiaryContainer, Color.WHITE, 4.6);
                onSurface = blend(0xFFF4F4F6, seedAccent, 0.05f) | 0xFF000000;
                onSurfaceVariant = ColorUtils.setAlphaComponent(blend(0xFFC8C8CE, seedAccent, 0.10f), 235);
                outlineVariant = ColorUtils.setAlphaComponent(blend(0xFF90949E, m3Primary, 0.42f), isAmoledBg ? 96 : 78);
                inverseSurface = blend(0xFFE6E1E5, seedAccent, 0.05f) | 0xFF000000;
                inverseOnSurface = ensureContrast(0xFF1C1B1F, inverseSurface, 0xFF000000, 4.6);
                inversePrimary = ensureContrast(blend(seedAccent, 0xFF141218, 0.14f), inverseSurface, 0xFF000000, 4.6);
                tonalTopSheen = ColorUtils.setAlphaComponent(blend(Color.WHITE, m3Primary, 0.25f), isAmoledBg ? 24 : 16);
                cardSurface = blend(blend(darkBase, 0xFFFFFFFF, 0.06f), seedAccent, 0.09f) | 0xFF000000;
                pinnedSurface = blend(blend(darkBase, 0xFFFFFFFF, 0.09f), seedAccent, 0.14f) | 0xFF000000;
                unreadSurface = blend(blend(darkBase, 0xFFFFFFFF, 0.11f), seedAccent, 0.22f) | 0xFF000000;
                inBubbleSurface = surfaceContainerHigh;
                outBubbleSurface = primaryContainer;
            } else {
                final int lightBase = (bg & 0x00FFFFFF) != 0 ? (bg | 0xFF000000) : 0xFFFCFCFE;
                surfaceBase = blend(lightBase, seedAccent, 0.025f) | 0xFF000000;
                surfaceContainerLow = blend(0xFFF6F6F9, seedAccent, 0.06f) | 0xFF000000;
                surfaceContainer = blend(0xFFF2F2F7, seedAccent, 0.09f) | 0xFF000000;
                surfaceContainerHigh = blend(0xFFECECF2, seedAccent, 0.13f) | 0xFF000000;
                surfaceContainerHighest = blend(0xFFE5E5ED, seedAccent, 0.18f) | 0xFF000000;
                primaryContainer = blend(0xFFFFFFFF, seedAccent, 0.24f) | 0xFF000000;
                onPrimaryContainer = ensureContrast(blend(0xFF141218, seedAccent, 0.26f), primaryContainer, 0xFF000000, 4.6);
                secondaryContainer = blend(0xFFF0F0F6, seedAccent, 0.18f) | 0xFF000000;
                onSecondaryContainer = ensureContrast(blend(0xFF1D1B20, seedAccent, 0.20f), secondaryContainer, 0xFF000000, 4.6);
                tertiary = ensureContrast(blend(seedTertiary, 0xFF141218, 0.16f), Color.WHITE, 0xFF000000, 4.6);
                onTertiary = Color.WHITE;
                tertiaryContainer = blend(0xFFFFFFFF, seedTertiary, 0.22f) | 0xFF000000;
                onTertiaryContainer = ensureContrast(blend(0xFF1D192B, seedTertiary, 0.22f), tertiaryContainer, 0xFF000000, 4.6);
                onSurface = 0xFF1A1B1E;
                onSurfaceVariant = ColorUtils.setAlphaComponent(blend(0xFF49454F, seedAccent, 0.12f), 240);
                outlineVariant = ColorUtils.setAlphaComponent(blend(0xFF79747E, m3Primary, 0.36f), 92);
                inverseSurface = blend(0xFF313033, seedAccent, 0.06f) | 0xFF000000;
                inverseOnSurface = ensureContrast(0xFFF4EFF4, inverseSurface, Color.WHITE, 4.6);
                inversePrimary = ensureContrast(blend(seedAccent, Color.WHITE, 0.32f), inverseSurface, Color.WHITE, 4.6);
                tonalTopSheen = ColorUtils.setAlphaComponent(Color.WHITE, 120);
                cardSurface = blend(0xFFFAFAFC, seedAccent, 0.045f) | 0xFF000000;
                pinnedSurface = blend(0xFFF4F4F8, seedAccent, 0.12f) | 0xFF000000;
                unreadSurface = blend(0xFFF0F0F6, seedAccent, 0.19f) | 0xFF000000;
                inBubbleSurface = surfaceContainerLow;
                outBubbleSurface = primaryContainer;
            }
        }

        // Standard Material 3 semantic error roles (WCAG >= 4.6:1 verified)
        if (dark) {
            errorColor = 0xFFF2B8B5;
            onErrorColor = ensureContrast(0xFF601410, errorColor, 0xFF000000, 4.6);
            errorContainer = 0xFF8C1D18;
            onErrorContainer = ensureContrast(0xFFF9DEDC, errorContainer, Color.WHITE, 4.6);
        } else {
            errorColor = 0xFFB3261E;
            onErrorColor = Color.WHITE;
            errorContainer = 0xFFF9DEDC;
            onErrorContainer = ensureContrast(0xFF410E0B, errorContainer, 0xFF000000, 4.6);
        }

        // Material 3 Expressive chat bubble content, metadata, reply bar, and selection roles (WCAG verified)
        final int bubbleContrastTarget = dark ? Color.WHITE : 0xFF000000;
        onInBubble = ensureContrast(onSurface, inBubbleSurface, bubbleContrastTarget, 4.6);
        onOutBubble = ensureContrast(onPrimaryContainer, outBubbleSurface, bubbleContrastTarget, 4.6);
        inBubbleMeta = ensureContrast(onSurfaceVariant, inBubbleSurface, bubbleContrastTarget, 4.5);
        outBubbleMeta = ensureContrast(blend(onOutBubble, outBubbleSurface, 0.24f), outBubbleSurface, bubbleContrastTarget, 4.5);
        replyBarIn = ensureContrast(m3Primary, inBubbleSurface, bubbleContrastTarget, 3.2);
        replyBarOut = ensureContrast(
                dark ? blend(m3Primary, Color.WHITE, 0.22f) : blend(m3Primary, 0xFF141218, 0.16f),
                outBubbleSurface,
                bubbleContrastTarget,
                3.2
        );
        bubbleSelected = ColorUtils.setAlphaComponent(m3Primary, dark ? 56 : 44);
        inLink = readableLink(primaryReadable, inBubbleSurface, bubbleContrastTarget);
        outLink = readableLink(primaryReadable, outBubbleSurface, bubbleContrastTarget);
        selectedInLink = readableLink(inLink, ColorUtils.compositeColors(bubbleSelected, inBubbleSurface), bubbleContrastTarget);
        selectedOutLink = readableLink(outLink, ColorUtils.compositeColors(bubbleSelected, outBubbleSurface), bubbleContrastTarget);
        paletteValid = true;
    }

    /**
     * Expressive WCAG AA (>= 4.6:1) contrast loop preserving the active Telegram theme hue.
     */
    private void computeWcagPrimary(@ColorInt int seed, boolean dark) {
        rawAccent = seed;
        final int basePrimary = dark
                ? blend(seed, Color.WHITE, 0.30f)
                : blend(seed, 0xFF141218, 0.14f);
        final int onPrimary = dark
                ? blend(seed, 0xFF100E14, 0.86f)
                : Color.WHITE;
        final int adjustTarget = dark ? Color.WHITE : 0xFF141218;
        m3Primary = ensureContrast(basePrimary, onPrimary, adjustTarget, 4.6);
        onM3Primary = onPrimary | 0xFF000000;
        primaryReadable = dark ? blend(m3Primary, Color.WHITE, 0.20f) : blend(m3Primary, Color.BLACK, 0.14f);
    }

    // --- Official M3 Tonal Token Getters ---

    @ColorInt public int m3Accent(boolean dark) { ensurePalette(dark); return m3Primary; }
    @ColorInt public int onM3Accent(boolean dark) { ensurePalette(dark); return onM3Primary; }
    private static int readableLink(int color, int background, int target) {
        int adjusted = ensureContrast(color, background, target, 4.6);
        if (ColorUtils.calculateContrast(adjusted, background) >= 4.5) return adjusted;
        // A custom theme may have intermediate luminance or inverted surface roles.
        return ColorUtils.calculateContrast(Color.BLACK, background) >
                ColorUtils.calculateContrast(Color.WHITE, background) ? Color.BLACK : Color.WHITE;
    }

    @ColorInt public int bubbleLink(boolean dark, boolean outgoing, boolean selected) {
        ensurePalette(dark);
        if (selected) return outgoing ? selectedOutLink : selectedInLink;
        return outgoing ? outLink : inLink;
    }

    @ColorInt public int primaryReadable(boolean dark) { ensurePalette(dark); return primaryReadable; }
    @ColorInt public int inversePrimary(boolean dark) { ensurePalette(dark); return inversePrimary; }
    @ColorInt public int surface(boolean dark) { ensurePalette(dark); return surfaceBase; }
    @ColorInt public int surfaceContainerLow(boolean dark) { ensurePalette(dark); return surfaceContainerLow; }
    @ColorInt public int surfaceContainer(boolean dark) { ensurePalette(dark); return surfaceContainer; }
    @ColorInt public int surfaceContainerHigh(boolean dark) { ensurePalette(dark); return surfaceContainerHigh; }
    @ColorInt public int surfaceContainerHighest(boolean dark) { ensurePalette(dark); return surfaceContainerHighest; }
    @ColorInt public int primaryContainer(boolean dark) { ensurePalette(dark); return primaryContainer; }
    @ColorInt public int onPrimaryContainer(boolean dark) { ensurePalette(dark); return onPrimaryContainer; }
    @ColorInt public int secondaryContainer(boolean dark) { ensurePalette(dark); return secondaryContainer; }
    @ColorInt public int onSecondaryContainer(boolean dark) { ensurePalette(dark); return onSecondaryContainer; }
    @ColorInt public int tertiary(boolean dark) { ensurePalette(dark); return tertiary; }
    @ColorInt public int onTertiary(boolean dark) { ensurePalette(dark); return onTertiary; }
    @ColorInt public int tertiaryContainer(boolean dark) { ensurePalette(dark); return tertiaryContainer; }
    @ColorInt public int onTertiaryContainer(boolean dark) { ensurePalette(dark); return onTertiaryContainer; }
    @ColorInt public int error(boolean dark) { ensurePalette(dark); return errorColor; }
    @ColorInt public int onError(boolean dark) { ensurePalette(dark); return onErrorColor; }
    @ColorInt public int errorContainer(boolean dark) { ensurePalette(dark); return errorContainer; }
    @ColorInt public int onErrorContainer(boolean dark) { ensurePalette(dark); return onErrorContainer; }
    @ColorInt public int inverseSurface(boolean dark) { ensurePalette(dark); return inverseSurface; }
    @ColorInt public int inverseOnSurface(boolean dark) { ensurePalette(dark); return inverseOnSurface; }
    @ColorInt public int scrim() { return SCRIM_COLOR; }
    @ColorInt public int onSurface(boolean dark) { ensurePalette(dark); return onSurface; }
    @ColorInt public int onSurfaceVariant(boolean dark) { ensurePalette(dark); return onSurfaceVariant; }
    @ColorInt public int outlineVariant(boolean dark) { ensurePalette(dark); return outlineVariant; }
    @ColorInt public int disabledContainer(boolean dark) { ensurePalette(dark); return ColorUtils.setAlphaComponent(onSurface, 31); }
    @ColorInt public int disabledContent(boolean dark) { ensurePalette(dark); return ColorUtils.setAlphaComponent(onSurface, 97); }
    @ColorInt public static int stateLayerColor(@ColorInt int content, float alpha) {
        final int a = Math.max(0, Math.min(255, Math.round(255f * Math.max(0f, Math.min(1f, alpha)))));
        return ColorUtils.setAlphaComponent(content, a);
    }
    @ColorInt public int cardColor(boolean dark) { ensurePalette(dark); return cardSurface; }
    @ColorInt public int pinnedColor(boolean dark) { ensurePalette(dark); return pinnedSurface; }
    @ColorInt public int unreadColor(boolean dark) { ensurePalette(dark); return unreadSurface; }
    @ColorInt public int m3InBubble(boolean dark) { ensurePalette(dark); return inBubbleSurface; }
    @ColorInt public int m3OutBubble(boolean dark) { ensurePalette(dark); return outBubbleSurface; }
    @ColorInt public int onM3InBubble(boolean dark) { ensurePalette(dark); return onInBubble; }
    @ColorInt public int onM3OutBubble(boolean dark) { ensurePalette(dark); return onOutBubble; }
    @ColorInt public int m3InBubbleMeta(boolean dark) { ensurePalette(dark); return inBubbleMeta; }
    @ColorInt public int m3OutBubbleMeta(boolean dark) { ensurePalette(dark); return outBubbleMeta; }
    @ColorInt public int m3ReplyBarIn(boolean dark) { ensurePalette(dark); return replyBarIn; }
    @ColorInt public int m3ReplyBarOut(boolean dark) { ensurePalette(dark); return replyBarOut; }
    @ColorInt public int m3BubbleSelected(boolean dark) { ensurePalette(dark); return bubbleSelected; }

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
        if (r0 == radii8[1] && r0 == radii8[2] && r0 == radii8[3] && r0 == radii8[4]
                && r0 == radii8[5] && r0 == radii8[6] && r0 == radii8[7]) {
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
            strokePaint.setStrokeCap(Paint.Cap.BUTT);
            strokePaint.setStrokeJoin(Paint.Join.MITER);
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
            strokePaint.setStrokeCap(Paint.Cap.BUTT);
            strokePaint.setStrokeJoin(Paint.Join.MITER);
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(outlineVariant);
            strokePaint.setAlpha(Math.round(Color.alpha(outlineVariant) * clampedAlpha));
            canvas.drawRoundRect(strokeRect, innerR, innerR, strokePaint);
        }
    }

    /**
     * Resolves the crisp 1.0dp hairline border color:
     * - When Material 3 Expressive is ON: uses tonal outlineVariant.
     * - When Material 3 Expressive is OFF: strictly neutral achromatic hairline (zero theme/accent/Monet tint).
     */
    @ColorInt
    public int hairlineColor(boolean dark) {
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
            return 0;
        }
        if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
            ensurePalette(dark);
            return outlineVariant;
        }
        return dark ? 0x30FFFFFF : 0x20000000;
    }

    /**
     * Draws ONLY the crisp uniform 1.0dp hairline perimeter border (strictly inset inside body).
     * Uses a 100% neutral achromatic hairline when Material 3 Expressive is disabled (no theme tint).
     */
    public void drawHairlineBorderRadii(Canvas canvas, RectF body, float[] radii8, boolean dark, int alpha) {
        if (canvas == null || body == null || body.isEmpty() || alpha <= 0) {
            return;
        }
        if (!org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()
                && !org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
            return;
        }
        if (radii8 == null || radii8.length < 8) {
            drawHairlineBorder(canvas, body, Math.min(body.width(), body.height()) * 0.5f, dark, alpha);
            return;
        }
        final float r0 = radii8[0];
        if (r0 == radii8[1] && r0 == radii8[2] && r0 == radii8[3] && r0 == radii8[4]
                && r0 == radii8[5] && r0 == radii8[6] && r0 == radii8[7]) {
            drawHairlineBorder(canvas, body, r0, dark, alpha);
            return;
        }
        final int borderCol = hairlineColor(dark);
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha / 255f));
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
            strokePaint.setStrokeCap(Paint.Cap.BUTT);
            strokePaint.setStrokeJoin(Paint.Join.MITER);
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(borderCol);
            strokePaint.setAlpha(Math.round(Color.alpha(borderCol) * clampedAlpha));
            canvas.drawPath(tmpPath, strokePaint);
        }
    }

    public void drawHairlineBorder(Canvas canvas, RectF body, float radius, boolean dark, int alpha) {
        if (canvas == null || body == null || body.isEmpty() || alpha <= 0) {
            return;
        }
        if (!org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()
                && !org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
            return;
        }
        final int borderCol = hairlineColor(dark);
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha / 255f));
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
            strokePaint.setStrokeCap(Paint.Cap.BUTT);
            strokePaint.setStrokeJoin(Paint.Join.MITER);
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(borderCol);
            strokePaint.setAlpha(Math.round(Color.alpha(borderCol) * clampedAlpha));
            canvas.drawRoundRect(strokeRect, innerR, innerR, strokePaint);
        }
    }

    public void drawHairlineBorder(Canvas canvas, RectF body, float topRadius, float bottomRadius, boolean dark, float alphaFrac) {
        if (canvas == null || body == null || body.isEmpty() || alphaFrac <= 0.004f) {
            return;
        }
        if (!org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()
                && !org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
            return;
        }
        if (topRadius == bottomRadius) {
            drawHairlineBorder(canvas, body, topRadius, dark, Math.round(255f * Math.max(0f, Math.min(1f, alphaFrac))));
            return;
        }
        final int borderCol = hairlineColor(dark);
        final float clampedAlpha = Math.max(0f, Math.min(1f, alphaFrac));
        final float strokeW = Math.max(1f, AndroidUtilities.dpf2(1.0f));
        final float halfStroke = strokeW * 0.5f;
        if (body.width() > strokeW * 2f && body.height() > strokeW * 2f) {
            strokeRect.set(
                    body.left + halfStroke,
                    body.top + halfStroke,
                    body.right - halfStroke,
                    body.bottom - halfStroke
            );
            final float innerTop = Math.max(0f, topRadius - halfStroke);
            final float innerBot = Math.max(0f, bottomRadius - halfStroke);
            tmpRadii[0] = tmpRadii[1] = tmpRadii[2] = tmpRadii[3] = innerTop;
            tmpRadii[4] = tmpRadii[5] = tmpRadii[6] = tmpRadii[7] = innerBot;
            tmpPath.rewind();
            tmpPath.addRoundRect(strokeRect, tmpRadii, Path.Direction.CW);
            strokePaint.setStrokeCap(Paint.Cap.BUTT);
            strokePaint.setStrokeJoin(Paint.Join.MITER);
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(borderCol);
            strokePaint.setAlpha(Math.round(Color.alpha(borderCol) * clampedAlpha));
            canvas.drawPath(tmpPath, strokePaint);
        }
    }

    /**
     * Draws a crisp Material 3 Expressive active focus ring (1.5dp m3Primary) around a focused search field.
     */
    public void drawFocusRing(@NonNull Canvas canvas, @NonNull RectF body, float radius, boolean dark, int alpha) {
        if (body.isEmpty() || alpha <= 0) {
            return;
        }
        ensurePalette(dark);
        final float strokeW = Math.max(1.5f, AndroidUtilities.dpf2(1.5f));
        final float half = strokeW * 0.5f;
        if (body.width() <= strokeW * 2f || body.height() <= strokeW * 2f) {
            return;
        }
        strokeRect.set(body.left + half, body.top + half, body.right - half, body.bottom - half);
        strokePaint.setStrokeCap(Paint.Cap.BUTT);
        strokePaint.setStrokeJoin(Paint.Join.MITER);
        strokePaint.setStrokeWidth(strokeW);
        strokePaint.setColor(m3Primary);
        strokePaint.setAlpha(Math.round(218f * Math.max(0f, Math.min(1f, alpha / 255f))));
        final float innerR = Math.max(0f, radius - half);
        canvas.drawRoundRect(strokeRect, innerR, innerR, strokePaint);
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
     * Material 3 switch (52x32dp, 2dp outline when off, 16/24dp thumb diameter,
     * animated rounded checkmark when progress > 0.25).
     */
    public void drawM3Switch(@Nullable View view, @NonNull Canvas canvas, int width, int height,
                             float progress, boolean dark) {
        drawM3Switch(view, canvas, width, height, progress, dark, view != null && view.isPressed());
    }

    public void drawM3Switch(@Nullable View view, @NonNull Canvas canvas, int width, int height,
                             float progress, boolean dark, boolean pressed) {
        drawM3Switch(view, canvas, width, height, progress, dark, pressed, false);
    }

    public void drawM3Switch(@Nullable View view, @NonNull Canvas canvas, int width, int height,
                             float progress, boolean dark, boolean pressed, boolean showOffIcon) {
        if (width <= 0 || height <= 0) {
            return;
        }
        ensurePalette(dark);
        final boolean enabled = view == null || view.isEnabled();
        final float alphaScale = enabled ? 1f : 0.38f;
        final float density = AndroidUtilities.density;
        final float p = Math.max(0f, Math.min(1f, progress));
        final float targetW = 52f * density;
        final float targetH = 32f * density;
        final float scale = Math.min(1f, Math.min(width / targetW, height / targetH));
        final float w = targetW * scale;
        final float h = targetH * scale;
        final float left = (width - w) * 0.5f;
        final float top = (height - h) * 0.5f;
        final float right = left + w;
        final float bottom = top + h;
        final float r = h * 0.5f;

        final int offTrack = dark
                ? surfaceContainerHighest
                : surfaceContainerHigh;
        final int offOutline = onSurfaceVariant;
        final int disContainer = disabledContainer(dark);
        final int disContent = disabledContent(dark);

        tmpRect.set(left, top, right, bottom);
        fillPaint.setColor(enabled ? blend(offTrack, m3Primary, p) : disContainer);
        if (enabled) {
            fillPaint.setAlpha(255);
        }
        canvas.drawRoundRect(tmpRect, r, r, fillPaint);

        if (p < 0.99f) {
            final float strokeW = Math.max(1f, 2f * density * scale);
            final float inset = strokeW * 0.5f;
            strokeRect.set(left + inset, top + inset, right - inset, bottom - inset);
            strokePaint.setStrokeWidth(strokeW);
            final int baseStroke = enabled ? offOutline : disContent;
            final int baseA = enabled ? 215 : Color.alpha(disContent);
            strokePaint.setColor(ColorUtils.setAlphaComponent(baseStroke, Math.max(0, Math.min(255, Math.round(baseA * (1f - p))))));
            canvas.drawRoundRect(strokeRect, r - inset, r - inset, strokePaint);
        }

        final float baseThumbR = showOffIcon ? 12f : 8f + 4f * p;
        final float thumbR = (pressed && enabled ? 14f : baseThumbR) * density * scale;
        final float startCx = left + r;
        final float endCx = right - r;
        final boolean rtl = org.telegram.messenger.LocaleController.isRTL;
        // Keep spatial overshoot inside the track. Color and opacity stay clamped.
        float travel = rtl ? 1f - progress : progress;
        final float cx = Math.max(left + thumbR, Math.min(right - thumbR,
                startCx + (endCx - startCx) * travel));
        final float cy = top + r;

        fillPaint.setColor(enabled ? blend(offOutline, onM3Primary, p) : disContent);
        if (enabled) {
            fillPaint.setAlpha(255);
        }
        canvas.drawCircle(cx, cy, thumbR, fillPaint);

        if (showOffIcon && p < 0.25f) {
            float d = 4f * density * scale * (1f - 4f * p);
            strokePaint.setColor(enabled ? offTrack : surfaceBase);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeWidth(Math.max(1f, 2f * density * scale));
            canvas.drawLine(cx - d, cy - d, cx + d, cy + d, strokePaint);
            canvas.drawLine(cx - d, cy + d, cx + d, cy - d, strokePaint);
        }
        if (p > 0.25f) {
            final float t = Math.max(0f, Math.min(1f, (p - 0.25f) / 0.75f));
            final float s = 5.5f * density * scale * t;
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setStrokeWidth(Math.max(1f, 1.9f * density * scale));
            final int checkBase = enabled ? m3Primary : surfaceBase;
            strokePaint.setColor(ColorUtils.setAlphaComponent(checkBase, Math.max(0, Math.min(255, Math.round(255f * t * alphaScale)))));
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
        drawM3Slider(canvas, startX, endX, centerY, thumbX, pressed, dark, true, false);
    }

    public void drawM3Slider(@NonNull Canvas canvas, float startX, float endX, float centerY,
                             float thumbX, boolean pressed, boolean dark, boolean enabled, boolean twoSided) {
        drawM3Slider(canvas, startX, endX, centerY, thumbX, pressed, dark, enabled, twoSided, 0f, 0);
    }

    public void drawM3Slider(@NonNull Canvas canvas, float startX, float endX, float centerY,
                             float thumbX, boolean pressed, boolean dark, boolean enabled,
                             boolean twoSided, float buffered, int stops) {
        if (endX <= startX) {
            return;
        }
        ensurePalette(dark);
        final float density = AndroidUtilities.density;
        final float halfH = 6f * density;
        final float innerR = 2f * density;
        final float thumbHalfW = (pressed && enabled ? 1.6f : 2.1f) * density;
        final float thumbHalfH = (pressed && enabled ? 16f : 14f) * density;
        final float gap = 6f * density;
        final float clampedX = Math.max(startX, Math.min(endX, thumbX));

        final int activeCol = enabled ? m3Primary : disabledContent(dark);
        final int inactiveCol = enabled ? secondaryContainer : disabledContainer(dark);

        if (twoSided) {
            final float midX = (startX + endX) * 0.5f;
            // Left inactive track
            final float leftLimit = Math.min(midX, clampedX - gap);
            if (leftLimit > startX + 2f * density) {
                tmpRect.set(startX, centerY - halfH, leftLimit, centerY + halfH);
                setHorizontalRadii(halfH, innerR);
                tmpPath.rewind();
                tmpPath.addRoundRect(tmpRect, tmpRadii, Path.Direction.CW);
                fillPaint.setColor(inactiveCol);
                canvas.drawPath(tmpPath, fillPaint);
            }
            // Right inactive track
            final float rightStart = Math.max(midX, clampedX + gap);
            if (endX > rightStart + 2f * density) {
                tmpRect.set(rightStart, centerY - halfH, endX, centerY + halfH);
                setHorizontalRadii(innerR, halfH);
                tmpPath.rewind();
                tmpPath.addRoundRect(tmpRect, tmpRadii, Path.Direction.CW);
                fillPaint.setColor(inactiveCol);
                canvas.drawPath(tmpPath, fillPaint);
            }
            // Active track from center toward thumb
            if (clampedX > midX + gap) {
                tmpRect.set(midX, centerY - halfH, clampedX - gap, centerY + halfH);
                setHorizontalRadii(innerR, innerR);
                tmpPath.rewind();
                tmpPath.addRoundRect(tmpRect, tmpRadii, Path.Direction.CW);
                fillPaint.setColor(activeCol);
                canvas.drawPath(tmpPath, fillPaint);
            } else if (clampedX < midX - gap) {
                tmpRect.set(clampedX + gap, centerY - halfH, midX, centerY + halfH);
                setHorizontalRadii(innerR, innerR);
                tmpPath.rewind();
                tmpPath.addRoundRect(tmpRect, tmpRadii, Path.Direction.CW);
                fillPaint.setColor(activeCol);
                canvas.drawPath(tmpPath, fillPaint);
            }
            // Center origin stop dot
            if (Math.abs(clampedX - midX) > gap + 3f * density) {
                fillPaint.setColor(enabled ? onM3Primary : onSurface);
                canvas.drawCircle(midX, centerY, 1.8f * density, fillPaint);
            }
        } else {
            // Active track
            final float activeEnd = clampedX - gap;
            if (activeEnd > startX + 2f * density) {
                tmpRect.set(startX, centerY - halfH, activeEnd, centerY + halfH);
                setHorizontalRadii(halfH, innerR);
                tmpPath.rewind();
                tmpPath.addRoundRect(tmpRect, tmpRadii, Path.Direction.CW);
                fillPaint.setColor(activeCol);
                canvas.drawPath(tmpPath, fillPaint);
            }

            // Inactive track + stop dot
            final float inactiveStart = clampedX + gap;
            if (endX > inactiveStart + 2f * density) {
                tmpRect.set(inactiveStart, centerY - halfH, endX, centerY + halfH);
                setHorizontalRadii(innerR, halfH);
                tmpPath.rewind();
                tmpPath.addRoundRect(tmpRect, tmpRadii, Path.Direction.CW);
                fillPaint.setColor(inactiveCol);
                canvas.drawPath(tmpPath, fillPaint);

                final float bufferedEnd = startX + (endX - startX) * Math.min(1f, buffered);
                if (enabled && bufferedEnd > inactiveStart) {
                    int save = canvas.save();
                    canvas.clipRect(inactiveStart, centerY - halfH, bufferedEnd, centerY + halfH);
                    fillPaint.setColor(blend(inactiveCol, activeCol, 0.42f));
                    canvas.drawPath(tmpPath, fillPaint);
                    canvas.restoreToCount(save);
                }
                if (endX - inactiveStart > 10f * density) {
                    fillPaint.setColor(activeCol);
                    canvas.drawCircle(endX - halfH, centerY, 1.8f * density, fillPaint);
                }
            }
        }

        if (!twoSided && enabled && stops > 2 && (endX - startX) / (stops - 1) >= 8f * density) {
            for (int i = 1; i < stops - 1; i++) {
                float x = startX + (endX - startX) * i / (stops - 1);
                if (Math.abs(x - clampedX) <= gap + density * 2f) continue;
                fillPaint.setColor(x < clampedX ? onM3Primary : activeCol);
                canvas.drawCircle(x, centerY, 1.5f * density, fillPaint);
            }
        }

        // Vertical handle
        tmpRect.set(clampedX - thumbHalfW, centerY - thumbHalfH, clampedX + thumbHalfW, centerY + thumbHalfH);
        fillPaint.setColor(activeCol);
        canvas.drawRoundRect(tmpRect, thumbHalfW, thumbHalfW, fillPaint);
        fillPaint.setAlpha(255);
    }

    /**
     * Material 3 Expressive CheckBox (4dp rounded square or circular, 2dp onSurfaceVariant outline
     * unchecked, m3Accent fill + rounded onM3Accent checkmark checked, disabled roles, zero allocations).
     */
    public void drawM3CheckBox(@NonNull Canvas canvas, int width, int height, float progress,
                               boolean enabled, boolean circular, boolean dark) {
        if (width <= 0 || height <= 0) {
            return;
        }
        ensurePalette(dark);
        final float density = AndroidUtilities.density;
        final float p = Math.max(0f, Math.min(1f, progress));
        final float boxSize = Math.min(Math.min(width, height) - 2f * density, 18f * density);
        if (boxSize <= 2f) {
            return;
        }
        final float cx = width * 0.5f;
        final float cy = height * 0.5f;
        final float half = boxSize * 0.5f;
        final float rad = circular ? half : Math.min(half, 4f * density);
        final float strokeW = 2f * density;
        final float inset = strokeW * 0.5f;

        tmpRect.set(cx - half, cy - half, cx + half, cy + half);
        if (p > 0.01f) {
            fillPaint.setColor(enabled ? m3Primary : disabledContainer(dark));
            if (enabled) {
                fillPaint.setAlpha(Math.round(255f * p));
            }
            canvas.drawRoundRect(tmpRect, rad, rad, fillPaint);
            fillPaint.setAlpha(255);
        }
        if (p < 0.99f) {
            strokeRect.set(tmpRect.left + inset, tmpRect.top + inset, tmpRect.right - inset, tmpRect.bottom - inset);
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setStrokeCap(Paint.Cap.BUTT);
            strokePaint.setStrokeJoin(Paint.Join.MITER);
            final int outBase = enabled ? onSurfaceVariant : disabledContent(dark);
            final int outAlpha = Math.round(Color.alpha(outBase) * (1f - p));
            strokePaint.setColor(ColorUtils.setAlphaComponent(outBase, Math.max(0, Math.min(255, outAlpha))));
            canvas.drawRoundRect(strokeRect, Math.max(0f, rad - inset), Math.max(0f, rad - inset), strokePaint);
        }
        if (p > 0.25f) {
            final float t = Math.max(0f, Math.min(1f, (p - 0.25f) / 0.75f));
            final float s = 4.6f * density * t;
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setStrokeWidth(2.0f * density);
            final int checkCol = enabled ? onM3Primary : disabledContent(dark);
            strokePaint.setColor(ColorUtils.setAlphaComponent(checkCol, Math.max(0, Math.min(255, Math.round(Color.alpha(checkCol) * t)))));
            tmpPath.rewind();
            tmpPath.moveTo(cx - 0.92f * s, cy + 0.04f * s);
            tmpPath.lineTo(cx - 0.20f * s, cy + 0.76f * s);
            tmpPath.lineTo(cx + 1.02f * s, cy - 0.68f * s);
            canvas.drawPath(tmpPath, strokePaint);
        }
    }

    /**
     * Material 3 Expressive RadioButton (2dp outer ring onSurfaceVariant -> m3Accent, smooth inner dot,
     * zero saveLayer, zero allocations).
     */
    public void drawM3RadioButton(@NonNull Canvas canvas, float cx, float cy, float radius,
                                  float progress, boolean enabled, boolean dark) {
        if (radius <= 2f) {
            return;
        }
        ensurePalette(dark);
        final float density = AndroidUtilities.density;
        final float p = Math.max(0f, Math.min(1f, progress));
        final float strokeW = 2f * density;
        final float outerR = Math.max(2f, radius - strokeW * 0.5f);
        final int ringColor = enabled
                ? ColorUtils.blendARGB(onSurfaceVariant, m3Primary, p)
                : disabledContent(dark);
        strokePaint.setStrokeWidth(strokeW);
        strokePaint.setStrokeCap(Paint.Cap.BUTT);
        strokePaint.setColor(ringColor);
        canvas.drawCircle(cx, cy, outerR, strokePaint);

        if (p > 0.01f) {
            final float dotR = Math.max(1f, outerR * 0.52f) * p;
            fillPaint.setColor(enabled ? m3Primary : disabledContent(dark));
            if (enabled) {
                fillPaint.setAlpha(Math.round(255f * p));
            }
            canvas.drawCircle(cx, cy, dotR, fillPaint);
            fillPaint.setAlpha(255);
        }
    }

    /**
     * Material 3 Expressive Circular Progress Indicator (3.5dp rounded stroke, secondaryContainer track,
     * m3Accent active arc with subtle organic sweep modulation, zero saveLayer, zero bitmaps, zero allocations).
     */
    public void drawM3RadialProgress(@NonNull Canvas canvas, @NonNull RectF bounds,
                                     float startAngle, float sweepAngle, boolean dark) {
        drawM3RadialProgress(canvas, bounds, startAngle, sweepAngle, dark, 0, 255);
    }

    public void drawM3RadialProgress(@NonNull Canvas canvas, @NonNull RectF bounds,
                                     float startAngle, float sweepAngle, boolean dark, int overrideColor) {
        drawM3RadialProgress(canvas, bounds, startAngle, sweepAngle, dark, overrideColor, 255);
    }

    public void drawM3RadialProgress(@NonNull Canvas canvas, @NonNull RectF bounds,
                                     float startAngle, float sweepAngle, boolean dark, int overrideColor, int alpha) {
        if (bounds.isEmpty() || alpha <= 0) {
            return;
        }
        ensurePalette(dark);
        final int clampedAlpha = Math.min(255, Math.max(0, alpha));
        final float alphaScale = clampedAlpha / 255f;
        final float density = AndroidUtilities.density;
        final float strokeW = Math.max(2.5f * density, Math.min(4f * density, bounds.width() * 0.11f));
        strokePaint.setStrokeWidth(strokeW);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        // Subtle track ring (always smooth for clear readability)
        if (overrideColor != 0) {
            strokePaint.setColor(ColorUtils.setAlphaComponent(overrideColor, Math.round(76 * alphaScale)));
        } else {
            strokePaint.setColor(ColorUtils.setAlphaComponent(secondaryContainer, Math.round((dark ? 150 : 185) * alphaScale)));
        }
        canvas.drawArc(bounds, 0f, 360f, false, strokePaint);

        // Active arc: wavy when Level 2 is enabled and bounds meet MIN_RADIUS_DP (skip organicDelta to avoid double modulation)
        final int activeColor = overrideColor != 0 ? overrideColor : m3Primary;
        strokePaint.setColor(ColorUtils.setAlphaComponent(activeColor, clampedAlpha));
        if (MargeletWavyArc.willDrawWavy(bounds, MargeletWavyArc.ZONE_EXTENDED)) {
            MargeletWavyArc.arc(canvas, bounds, startAngle, sweepAngle, false, strokePaint, MargeletWavyArc.ZONE_EXTENDED);
        } else {
            final float organicDelta = (float) Math.sin(Math.toRadians(startAngle * 2f)) * 8f;
            final float adjustedSweep = Math.abs(sweepAngle) >= 355f ? sweepAngle : (sweepAngle + (sweepAngle >= 0f ? organicDelta : -organicDelta));
            canvas.drawArc(bounds, startAngle, adjustedSweep, false, strokePaint);
        }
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
        strokePaint.setStrokeCap(Paint.Cap.BUTT);
        strokePaint.setStrokeJoin(Paint.Join.MITER);
        strokePaint.setStrokeWidth(strokeW);
        strokePaint.setColor(outlineVariant);
        strokePaint.setAlpha(Math.round(Color.alpha(outlineVariant) * clampedAlpha));
        canvas.drawRoundRect(strokeRect, Math.max(0f, rad - half), Math.max(0f, rad - half), strokePaint);
        if (dark && Color.alpha(tonalTopSheen) > 0 && (r - l) > strokeW * 4f && (b - t) > strokeW * 4f) {
            strokeRect.inset(strokeW, strokeW);
            strokePaint.setStrokeWidth(Math.max(1f, AndroidUtilities.dpf2(0.75f)));
            strokePaint.setColor(tonalTopSheen);
            strokePaint.setAlpha(Math.round(Color.alpha(tonalTopSheen) * clampedAlpha));
            canvas.drawRoundRect(strokeRect, Math.max(0f, rad - half - strokeW), Math.max(0f, rad - half - strokeW), strokePaint);
        }
        return true;
    }

    /**
     * Styles an AlertDialog container with M3 Expressive 28dp corners and surfaceContainerHigh.
     */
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
            float animScale = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    ? android.animation.ValueAnimator.getDurationScale()
                    : android.provider.Settings.Global.getFloat(cr, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            cachedAnimatorDurationScale = Math.max(0f, Math.min(5f, animScale));
            cachedAnimScale = cachedAnimatorDurationScale;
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
        final float animScale = getAnimationScale(ctx);
        if (animScale <= 0.01f) {
            return 0L;
        }
        return Math.max(16L, baseMs);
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
                    .scaleX(0.935f)
                    .scaleY(0.925f)
                    .setDuration(scaleDuration(90L, view.getContext()))
                    .setInterpolator(org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()
                            ? LagramMotion.EXPRESSIVE_FAST_EFFECTS : EMPHASIZED_DECELERATE)
                    .start();
        } else {
            view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(scaleDuration(LagramMotion.MICRO_DURATION_MS, view.getContext()))
                    .setInterpolator(LagramMotion.controlSpring())
                    .start();
        }
    }

    /**
     * Pulse Pop tab-selection spring (pill widen-bounce + lively icon lift),
     * scaled by Android Animator duration scale.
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
        tabView.setScaleX(0.93f);
        tabView.setScaleY(0.94f);
        tabView.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(scaleDuration(LagramMotion.MICRO_DURATION_MS, tabView.getContext()))
                .setInterpolator(LagramMotion.controlSpring())
                .start();
        if (iconView != null) {
            iconView.animate().cancel();
            iconView.setScaleX(0.84f);
            iconView.setScaleY(0.84f);
            iconView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(scaleDuration(LagramMotion.MICRO_DURATION_MS, tabView.getContext()))
                    .setInterpolator(LagramMotion.controlSpring())
                    .start();
        }
    }

    /**
     * Pulse Pop Connected Button Group spring:
     * active pill expands with bubbly spring overshoot while its immediate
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
        if (activeTab.getScaleX() >= 0.99f && activeTab.getScaleX() <= 1.005f
                && activeTab.getScaleY() >= 0.99f && activeTab.getScaleY() <= 1.005f) {
            activeTab.setScaleX(0.91f);
            activeTab.setScaleY(0.94f);
        }
        activeTab.animate()
                .translationX(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(scaleDuration(LagramMotion.MICRO_DURATION_MS, ctx))
                .setInterpolator(LagramMotion.controlSpring())
                .start();
        if (iconView != null) {
            iconView.animate().cancel();
            iconView.setScaleX(0.82f);
            iconView.setScaleY(0.82f);
            iconView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(scaleDuration(LagramMotion.MICRO_DURATION_MS, ctx))
                    .setInterpolator(LagramMotion.controlSpring())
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
        final long outMs = scaleDuration(85L, ctx);
        final long backMs = scaleDuration(LagramMotion.MICRO_DURATION_MS, ctx);
        if (leftNeighbor != null) {
            final View ln = leftNeighbor;
            ln.animate().cancel();
            ln.animate()
                    .translationX(-pushPx)
                    .setDuration(outMs)
                    .setInterpolator(EMPHASIZED_DECELERATE)
                    .withEndAction(() -> {
                        if (!ln.isAttachedToWindow()) {
                            ln.setTranslationX(0f);
                            return;
                        }
                        ln.animate()
                                .translationX(0f)
                                .setDuration(backMs)
                                .setInterpolator(LagramMotion.controlSpring())
                                .start();
                    })
                    .start();
        }
        if (rightNeighbor != null) {
            final View rn = rightNeighbor;
            rn.animate().cancel();
            rn.animate()
                    .translationX(pushPx)
                    .setDuration(outMs)
                    .setInterpolator(EMPHASIZED_DECELERATE)
                    .withEndAction(() -> {
                        if (!rn.isAttachedToWindow()) {
                            rn.setTranslationX(0f);
                            return;
                        }
                        rn.animate()
                                .translationX(0f)
                                .setDuration(backMs)
                                .setInterpolator(LagramMotion.controlSpring())
                                .start();
                    })
                    .start();
        }
    }

    // Called from View.setPressed: preserve existing gesture listeners and keyboard presses.
    public static void animateSettingPress(View view, boolean pressed) {
        if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
            animateTabPress(view, pressed);
            return;
        }
        if (getAnimationScale(view.getContext()) <= 0.01f) return;
        float target = pressed ? 0.955f : 1f;
        view.animate().scaleX(target).scaleY(target)
                .setDuration(scaleDuration(pressed ? 95L : LagramMotion.MICRO_DURATION_MS, view.getContext()))
                .setInterpolator(pressed ? EMPHASIZED_DECELERATE : LagramMotion.MICRO).start();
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
