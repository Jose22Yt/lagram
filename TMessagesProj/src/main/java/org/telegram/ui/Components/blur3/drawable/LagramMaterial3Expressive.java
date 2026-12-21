package org.telegram.ui.Components.blur3.drawable;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.ActionBar.Theme;

/**
 * Pure Material 3 Expressive tonal surface renderer used when PearlV4 is disabled.
 * Zero AGSL shaders, zero backdrop blur cost, and zero per-frame allocations.
 * Uses Android 12+ Material You / M3 Expressive dynamic system palette when available,
 * harmonized cleanly with the active Telegram theme (AMOLED, Dark, Light, and custom themes).
 */
public final class LagramMaterial3Expressive {

    public static final LagramMaterial3Expressive SHARED = new LagramMaterial3Expressive();

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF strokeRect = new RectF();
    private final Path bridgePath = new Path();

    private volatile boolean paletteValid;
    private boolean cachedDark;
    private int cachedBg;
    private int cachedAccent;
    private int cachedUiMode;

    private int surfaceControl;
    private int surfaceField;
    private int outlineVariant;
    private int primaryContainer;
    private int onSurfaceVariant;

    private LagramMaterial3Expressive() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
    }

    public static void clearCache() {
        SHARED.paletteValid = false;
    }

    private void ensurePalette(boolean dark) {
        final int bg = Theme.getColor(Theme.key_windowBackgroundWhite);
        final int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        final Context ctx = ApplicationLoader.applicationContext;
        final int uiMode = ctx != null && ctx.getResources() != null
                ? (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                : 0;

        if (paletteValid && cachedDark == dark && cachedBg == bg && cachedAccent == accent && cachedUiMode == uiMode) {
            return;
        }
        cachedDark = dark;
        cachedBg = bg;
        cachedAccent = accent;
        cachedUiMode = uiMode;

        boolean resolvedDynamic = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && ctx != null) {
            try {
                if (dark) {
                    final int n900 = ContextCompat.getColor(ctx, android.R.color.system_neutral1_900);
                    final int n800 = ContextCompat.getColor(ctx, android.R.color.system_neutral1_800);
                    final int n2_700 = ContextCompat.getColor(ctx, android.R.color.system_neutral2_700);
                    final int a200 = ContextCompat.getColor(ctx, android.R.color.system_accent1_200);
                    final int a700 = ContextCompat.getColor(ctx, android.R.color.system_accent1_700);
                    final int n2_200 = ContextCompat.getColor(ctx, android.R.color.system_neutral2_200);

                    // M3 Expressive dark surfaceContainerHigh / surfaceContainerHighest
                    final int baseHigh = ColorUtils.blendARGB(n900, n800, 0.42f);
                    final int baseHighest = ColorUtils.blendARGB(n900, n800, 0.68f);
                    surfaceControl = ColorUtils.blendARGB(baseHigh, a200, 0.08f) | 0xFF000000;
                    surfaceField = ColorUtils.blendARGB(baseHighest, a200, 0.10f) | 0xFF000000;
                    outlineVariant = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(n2_700, a200, 0.18f), 74);
                    primaryContainer = ColorUtils.blendARGB(a700, a200, 0.14f) | 0xFF000000;
                    onSurfaceVariant = (n2_200 & 0x00FFFFFF) | 0xEB000000;
                } else {
                    final int n50 = ContextCompat.getColor(ctx, android.R.color.system_neutral1_50);
                    final int n100 = ContextCompat.getColor(ctx, android.R.color.system_neutral1_100);
                    final int n2_300 = ContextCompat.getColor(ctx, android.R.color.system_neutral2_300);
                    final int a100 = ContextCompat.getColor(ctx, android.R.color.system_accent1_100);
                    final int a200 = ContextCompat.getColor(ctx, android.R.color.system_accent1_200);
                    final int n2_700 = ContextCompat.getColor(ctx, android.R.color.system_neutral2_700);

                    // M3 Expressive light surfaceContainerHigh / surfaceContainerHighest
                    surfaceControl = ColorUtils.blendARGB(n50, a100, 0.24f) | 0xFF000000;
                    surfaceField = ColorUtils.blendARGB(n100, a100, 0.30f) | 0xFF000000;
                    outlineVariant = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(n2_300, a200, 0.22f), 116);
                    primaryContainer = ColorUtils.blendARGB(a100, a200, 0.28f) | 0xFF000000;
                    onSurfaceVariant = (n2_700 & 0x00FFFFFF) | 0xF0000000;
                }
                resolvedDynamic = true;
            } catch (Throwable ignored) {
                resolvedDynamic = false;
            }
        }

        if (!resolvedDynamic) {
            final int safeAccent = (accent & 0x00FFFFFF) != 0 ? (accent | 0xFF000000) : 0xFF5B8DEF;
            if (dark) {
                final int baseDark = (Color.red(bg) < 16 && Color.green(bg) < 16 && Color.blue(bg) < 16)
                        ? 0xFF1D1F24
                        : ColorUtils.blendARGB(bg | 0xFF000000, 0xFFFFFFFF, 0.08f);
                surfaceControl = ColorUtils.blendARGB(baseDark, safeAccent, 0.09f) | 0xFF000000;
                surfaceField = ColorUtils.blendARGB(ColorUtils.blendARGB(baseDark, 0xFFFFFFFF, 0.06f), safeAccent, 0.11f) | 0xFF000000;
                outlineVariant = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(0xFF6B7280, safeAccent, 0.22f), 74);
                primaryContainer = ColorUtils.blendARGB(0xFF233044, safeAccent, 0.36f) | 0xFF000000;
                onSurfaceVariant = 0xEBD6DCE5;
            } else {
                final int baseLight = 0xFFEEF1F6;
                surfaceControl = ColorUtils.blendARGB(baseLight, safeAccent, 0.10f) | 0xFF000000;
                surfaceField = ColorUtils.blendARGB(0xFFE5EAF2, safeAccent, 0.13f) | 0xFF000000;
                outlineVariant = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(0xFF9AA3B2, safeAccent, 0.22f), 112);
                primaryContainer = ColorUtils.blendARGB(0xFFE0ECFF, safeAccent, 0.28f) | 0xFF000000;
                onSurfaceVariant = 0xF03C434F;
            }
        }
        paletteValid = true;
    }

    public int resolveIconColor(boolean dark) {
        ensurePalette(dark);
        return onSurfaceVariant;
    }

    public void drawSurface(Canvas canvas, RectF body, float radius, int role, boolean dark, int alpha) {
        if (canvas == null || body == null || body.isEmpty() || alpha <= 0) {
            return;
        }
        ensurePalette(dark);
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha / 255f));
        final int fillColor = (role == PearlV4.FIELD) ? surfaceField : surfaceControl;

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
        fillPaint.setColor(surfaceField);
        fillPaint.setAlpha(Math.round(255f * clampedAlpha));

        bridgePath.rewind();
        bridgePath.addRoundRect(pillBody, pillRadius, pillRadius, Path.Direction.CW);
        bridgePath.addCircle(circleCx, circleCy, circleR, Path.Direction.CW);
        if (kMeta > 0.5f && circleCx - circleR > pillBody.right - pillRadius) {
            final float leftX = Math.max(pillBody.left + pillRadius, pillBody.right - pillRadius * 0.6f);
            final float rightX = Math.min(circleCx, circleCx - circleR * 0.2f);
            final float midX = 0.5f * (leftX + rightX);
            final float pinch = Math.max(0f, (rightX - leftX) * 0.16f);
            final float topY = Math.max(pillBody.top, circleCy - circleR);
            final float botY = Math.min(pillBody.bottom, circleCy + circleR);
            bridgePath.moveTo(leftX, topY);
            bridgePath.quadTo(midX, topY + pinch, rightX, topY);
            bridgePath.lineTo(rightX, botY);
            bridgePath.quadTo(midX, botY - pinch, leftX, botY);
            bridgePath.close();
        }
        canvas.drawPath(bridgePath, fillPaint);

        // Subtle expressive primaryContainer accent wash over the Send circle
        fillPaint.setColor(primaryContainer);
        fillPaint.setAlpha(Math.round(215f * clampedAlpha));
        canvas.drawCircle(circleCx, circleCy, circleR, fillPaint);
    }
}
