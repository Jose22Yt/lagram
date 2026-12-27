package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LagramConfig;
import org.telegram.ui.Components.blur3.drawable.PearlAmbient;

/**
 * Shared native visual style helper for Lagram's 3 SkyGram/Expressive bottom bar dock styles:
 *  1) MAIN_TABS_DOCK_EXPANDING_PILL      — Floating pill dock + expanding active pill + circular Search Orb
 *  2) MAIN_TABS_DOCK_SEGMENTED_SQUIRCLE  — Connected squircle blocks, outer pill corner on active tab + squircle Search button
 *  3) MAIN_TABS_DOCK_DARK_CAPSULE        — Unified dark slate capsule with elevated active pill & Settings Avatar support
 */
public final class LagramBottomBarStyle {

    private LagramBottomBarStyle() {}

    public static final class Palette {
        public final int barBg;
        public final int barRim;
        public final int pillActiveBg;
        public final int pillActiveInk;
        public final int tabInactiveInk;
        public final int segActiveBg;
        public final int segActiveInk;
        public final int segActiveRim;
        public final int segInactiveBg;
        public final int segInactiveInk;
        public final int segRim;
        public final int orbBg;
        public final int orbInk;
        public final int orbRim;
        public final int badgeBg;
        public final int badgeInk;

        public Palette(
                int barBg, int barRim,
                int pillActiveBg, int pillActiveInk, int tabInactiveInk,
                int segActiveBg, int segActiveInk, int segActiveRim,
                int segInactiveBg, int segInactiveInk, int segRim,
                int orbBg, int orbInk, int orbRim,
                int badgeBg, int badgeInk
        ) {
            this.barBg = barBg;
            this.barRim = barRim;
            this.pillActiveBg = pillActiveBg;
            this.pillActiveInk = pillActiveInk;
            this.tabInactiveInk = tabInactiveInk;
            this.segActiveBg = segActiveBg;
            this.segActiveInk = segActiveInk;
            this.segActiveRim = segActiveRim;
            this.segInactiveBg = segInactiveBg;
            this.segInactiveInk = segInactiveInk;
            this.segRim = segRim;
            this.orbBg = orbBg;
            this.orbInk = orbInk;
            this.orbRim = orbRim;
            this.badgeBg = badgeBg;
            this.badgeInk = badgeInk;
        }
    }

    // Exact curated palettes matching the approved Lagram Bottom Bar Studio
    private static final Palette PAL_LAVENDER = new Palette(
            0xFFD8C5FF, 0x73FFFFFF,
            0xFFBFA6F5, 0xFF4A3D72, 0xFF3D3354,
            0xFFCDB8FF, 0xFF4E3F78, 0x59FFFFFF,
            0xFF463F57, 0xFFC2B7DB, 0x18FFFFFF,
            0xFF9680C2, 0xFF1A132B, 0x38FFFFFF,
            0xFF5C4B8A, 0xFFF4EEFF
    );

    private static final Palette PAL_LAVENDER_CAPSULE = new Palette(
            0xFF232030, 0x1EFFFFFF,
            0xFF463D66, 0xFFECE4FF, 0xFF9389B0,
            0xFFCDB8FF, 0xFF4E3F78, 0x59FFFFFF,
            0xFF463F57, 0xFFC2B7DB, 0x18FFFFFF,
            0xFF393252, 0xFFECE4FF, 0x26FFFFFF,
            0xFF8E7AD6, 0xFF1A142B
    );

    private static final Palette PAL_SLATE = new Palette(
            0xFF1D242E, 0x1FFFFFFF,
            0xFF3F4C5E, 0xFFE9F0F8, 0xFF8795A8,
            0xFF465870, 0xFFF1F5FB, 0x33FFFFFF,
            0xFF242D3A, 0xFF9AB0C7, 0x18FFFFFF,
            0xFF2C3747, 0xFFDCE6F2, 0x24FFFFFF,
            0xFF8CA0BA, 0xFF18202B
    );

    private static final Palette PAL_SKY = new Palette(
            0xFFC9DDFF, 0x7AFFFFFF,
            0xFF9FC0FF, 0xFF1B3A70, 0xFF254273,
            0xFFA6C6FF, 0xFF183466, 0x60FFFFFF,
            0xFF23324D, 0xFF8AA9DB, 0x1CFFFFFF,
            0xFF3B67C4, 0xFFFFFFFF, 0x44FFFFFF,
            0xFF2B58B0, 0xFFFFFFFF
    );

    private static final Palette PAL_SKY_CAPSULE = new Palette(
            0xFF162136, 0x1FFFFFFF,
            0xFF2E4A7A, 0xFFE6F0FF, 0xFF7D98C4,
            0xFFA6C6FF, 0xFF183466, 0x60FFFFFF,
            0xFF23324D, 0xFF8AA9DB, 0x1CFFFFFF,
            0xFF24395E, 0xFFE6F0FF, 0x28FFFFFF,
            0xFF6B9BFF, 0xFF101C33
    );

    private static final Palette PAL_EMERALD = new Palette(
            0xFFC4F0D8, 0x73FFFFFF,
            0xFF92DFB7, 0xFF12422B, 0xFF1D4F37,
            0xFF9AE3BD, 0xFF103B26, 0x59FFFFFF,
            0xFF1B3629, 0xFF7AC09E, 0x18FFFFFF,
            0xFF267A50, 0xFFFFFFFF, 0x42FFFFFF,
            0xFF1C6B45, 0xFFFFFFFF
    );

    private static final Palette PAL_EMERALD_CAPSULE = new Palette(
            0xFF12241B, 0x1FFFFFFF,
            0xFF25523C, 0xFFE2FAEE, 0xFF77A88F,
            0xFF9AE3BD, 0xFF103B26, 0x59FFFFFF,
            0xFF1B3629, 0xFF7AC09E, 0x18FFFFFF,
            0xFF1D3E2E, 0xFFE2FAEE, 0x26FFFFFF,
            0xFF4FD194, 0xFF0E2419
    );

    private static final Palette PAL_CORAL = new Palette(
            0xFFFFD0DA, 0x7AFFFFFF,
            0xFFFFA6BA, 0xFF69192B, 0xFF6E2334,
            0xFFFFB0C2, 0xFF5C1425, 0x59FFFFFF,
            0xFF3D222A, 0xFFC98C9D, 0x18FFFFFF,
            0xFFB83E5A, 0xFFFFFFFF, 0x42FFFFFF,
            0xFF9E2A45, 0xFFFFFFFF
    );

    private static final Palette PAL_CORAL_CAPSULE = new Palette(
            0xFF26141A, 0x1FFFFFFF,
            0xFF5E2938, 0xFFFFE8EE, 0xFFB57B8B,
            0xFFFFB0C2, 0xFF5C1425, 0x59FFFFFF,
            0xFF3D222A, 0xFFC98C9D, 0x18FFFFFF,
            0xFF461E29, 0xFFFFE8EE, 0x26FFFFFF,
            0xFFFF8AA5, 0xFF290F17
    );

    private static final Palette PAL_GRAPHITE = new Palette(
            0xFF1E2128, 0x1EFFFFFF,
            0xFF363B48, 0xFFF8FAFC, 0xFF8C94A6,
            0xFF3C4252, 0xFFFFFFFF, 0x2EFFFFFF,
            0xFF1E2128, 0xFF828B9E, 0x16FFFFFF,
            0xFF2A2E38, 0xFFF1F5F9, 0x20FFFFFF,
            0xFFE2E8F0, 0xFF14171F
    );

    static PearlAmbient pearl(Palette p) {
        return isSegmentedSquircle()
                ? PearlAmbient.palette(p.segInactiveBg, p.segActiveBg, LagramConfig.pearlTint)
                : PearlAmbient.palette(p.barBg, p.pillActiveBg, LagramConfig.pearlTint);
    }

    public static boolean isCustomDockActive() {
        return LagramConfig.mainTabsDockStyle != LagramConfig.MAIN_TABS_DOCK_DEFAULT;
    }

    public static boolean isSegmentedSquircle() {
        return LagramConfig.mainTabsDockStyle == LagramConfig.MAIN_TABS_DOCK_SEGMENTED_SQUIRCLE;
    }

    public static boolean isDarkCapsule() {
        return LagramConfig.mainTabsDockStyle == LagramConfig.MAIN_TABS_DOCK_DARK_CAPSULE;
    }

    @NonNull
    public static Palette resolvePalette(int dockStyle, int paletteId, int themeAccent, boolean isDark) {
        final boolean capsule = dockStyle == LagramConfig.MAIN_TABS_DOCK_DARK_CAPSULE;
        switch (paletteId) {
            case LagramConfig.MAIN_TABS_PALETTE_LAVENDER:
                return capsule ? PAL_LAVENDER_CAPSULE : PAL_LAVENDER;
            case LagramConfig.MAIN_TABS_PALETTE_SLATE:
                return PAL_SLATE;
            case LagramConfig.MAIN_TABS_PALETTE_SKY:
                return capsule ? PAL_SKY_CAPSULE : PAL_SKY;
            case LagramConfig.MAIN_TABS_PALETTE_EMERALD:
                return capsule ? PAL_EMERALD_CAPSULE : PAL_EMERALD;
            case LagramConfig.MAIN_TABS_PALETTE_CORAL:
                return capsule ? PAL_CORAL_CAPSULE : PAL_CORAL;
            case LagramConfig.MAIN_TABS_PALETTE_GRAPHITE:
                return PAL_GRAPHITE;
            case LagramConfig.MAIN_TABS_PALETTE_AUTO:
            default:
                return buildAutoPalette(dockStyle, themeAccent != 0 ? themeAccent : 0xFF5B8EF5, isDark);
        }
    }

    @NonNull
    private static Palette buildAutoPalette(int dockStyle, int accent, boolean isDark) {
        final int solidAccent = accent | 0xFF000000;
        if (dockStyle == LagramConfig.MAIN_TABS_DOCK_DARK_CAPSULE) {
            final int barBg = ColorUtils.blendARGB(0xFF1B2029, solidAccent, 0.08f);
            final int activeBg = ColorUtils.blendARGB(0xFF364152, solidAccent, 0.24f);
            final int inactiveInk = ColorUtils.blendARGB(0xFF8C98AB, Color.WHITE, 0.08f);
            final int orbBg = ColorUtils.blendARGB(0xFF283140, solidAccent, 0.16f);
            final int badgeBg = ColorUtils.blendARGB(solidAccent, Color.WHITE, 0.35f);
            return new Palette(
                    barBg, 0x1FFFFFFF,
                    activeBg, 0xFFF2F6FC, inactiveInk,
                    activeBg, 0xFFF2F6FC, 0x33FFFFFF,
                    barBg, inactiveInk, 0x18FFFFFF,
                    orbBg, 0xFFF2F6FC, 0x24FFFFFF,
                    badgeBg, 0xFF141923
            );
        }
        if (isDark) {
            final int barBg = ColorUtils.blendARGB(0xFF1D222E, solidAccent, 0.18f);
            final int activeBg = ColorUtils.blendARGB(0xFF2F3A4F, solidAccent, 0.38f);
            final int segActive = ColorUtils.blendARGB(solidAccent, Color.WHITE, 0.42f);
            final int segActiveInk = ColorUtils.blendARGB(solidAccent, 0xFF0E1320, 0.68f);
            final int segInactive = ColorUtils.blendARGB(0xFF252A36, solidAccent, 0.12f);
            final int orbBg = ColorUtils.blendARGB(0xFF273042, solidAccent, 0.32f);
            return new Palette(
                    barBg, 0x26FFFFFF,
                    activeBg, Color.WHITE, 0xFFB8C4D8,
                    segActive, segActiveInk, 0x44FFFFFF,
                    segInactive, 0xFF9EAAC0, 0x1AFFFFFF,
                    orbBg, Color.WHITE, 0x2EFFFFFF,
                    solidAccent, Color.WHITE
            );
        } else {
            final int barBg = ColorUtils.blendARGB(Color.WHITE, solidAccent, 0.24f);
            final int activeBg = ColorUtils.blendARGB(Color.WHITE, solidAccent, 0.42f);
            final int activeInk = ColorUtils.blendARGB(solidAccent, 0xFF111827, 0.56f);
            final int inactiveInk = ColorUtils.blendARGB(solidAccent, 0xFF1E293B, 0.62f);
            final int segInactive = ColorUtils.blendARGB(0xFF2A3140, solidAccent, 0.16f);
            final int orbBg = ColorUtils.blendARGB(solidAccent, 0xFF1E293B, 0.18f);
            return new Palette(
                    barBg, 0x73FFFFFF,
                    activeBg, activeInk, inactiveInk,
                    activeBg, activeInk, 0x59FFFFFF,
                    segInactive, 0xFFABB7CC, 0x18FFFFFF,
                    orbBg, Color.WHITE, 0x3AFFFFFF,
                    ColorUtils.blendARGB(solidAccent, 0xFF111827, 0.28f), Color.WHITE
            );
        }
    }

    @Nullable
    public static Drawable createDockBackground(int dockStyle, @NonNull Palette palette, int heightDp, int marginPx) {
        if (dockStyle == LagramConfig.MAIN_TABS_DOCK_SEGMENTED_SQUIRCLE) {
            // Each tab draws its own independent squircle block with tight gaps (Фрейм 5).
            return null;
        }
        final GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(dp(heightDp / 2f));
        gd.setColor(palette.barBg);
        if (!LagramConfig.isPearlV4DefaultStyle() && palette.barRim != 0) {
            gd.setStroke(Math.max(1, dp(1)), palette.barRim);
        }
        return marginPx > 0 ? new InsetDrawable(gd, marginPx, marginPx, marginPx, marginPx) : gd;
    }

    @NonNull
    public static Drawable createSearchOrbBackground(int dockStyle, @NonNull Palette palette) {
        final GradientDrawable gd = new GradientDrawable();
        if (dockStyle == LagramConfig.MAIN_TABS_DOCK_SEGMENTED_SQUIRCLE) {
            gd.setShape(GradientDrawable.RECTANGLE);
            gd.setCornerRadius(dp(LagramConfig.mainTabsInnerCornerDp + 5));
        } else {
            gd.setShape(GradientDrawable.OVAL);
        }
        gd.setColor(palette.orbBg);
        if (!LagramConfig.isPearlV4DefaultStyle() && palette.orbRim != 0) {
            gd.setStroke(Math.max(1, dp(1)), palette.orbRim);
        }
        return gd;
    }

    public static void drawSegmentedTabBackground(
            @NonNull Canvas canvas,
            @NonNull RectF rect,
            boolean isFirst,
            boolean isLast,
            float selectProgress,
            @NonNull Palette palette,
            @NonNull Paint fillPaint,
            @NonNull Paint strokePaint,
            @NonNull Path path,
            @NonNull float[] radii
    ) {
        final float t = Math.max(0f, Math.min(1f, selectProgress));
        final float innerR = dp(LagramConfig.mainTabsInnerCornerDp);
        final float outerPillR = rect.height() * 0.5f;
        final float midActiveR = innerR + dp(6);

        final float tl, tr, br, bl;
        if (isFirst) {
            final float leftR = innerR + (outerPillR - innerR) * t;
            tl = bl = leftR;
            tr = br = innerR;
        } else if (isLast) {
            final float rightR = innerR + (outerPillR - innerR) * t;
            tl = bl = innerR;
            tr = br = rightR;
        } else {
            final float r = innerR + (midActiveR - innerR) * t;
            tl = tr = br = bl = r;
        }

        radii[0] = radii[1] = tl;
        radii[2] = radii[3] = tr;
        radii[4] = radii[5] = br;
        radii[6] = radii[7] = bl;

        final int fillColor = ColorUtils.blendARGB(palette.segInactiveBg, palette.segActiveBg, t);
        final int rimColor = ColorUtils.blendARGB(palette.segRim, palette.segActiveRim, t);

        path.rewind();
        path.addRoundRect(rect, radii, Path.Direction.CW);

        fillPaint.setShader(null);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(fillColor);
        canvas.drawPath(path, fillPaint);

        if (Color.alpha(rimColor) > 0) {
            final float strokeW = Math.max(1f, dpf2(1f));
            strokePaint.setShader(null);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(rimColor);
            canvas.drawPath(path, strokePaint);
        }
    }
}
