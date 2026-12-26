package org.telegram.ui.Components.music;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.blur3.drawable.PearlV4;

/**
 * Drawable adaptativo para píldoras y bolitas (orbs) del reproductor y Music Hub:
 * - En modo PearlV4 (Grafito oscuro / Pearl claro): usa `PearlV4.SHARED.drawChip(...)`
 *   (fórmula exacta `LagramReferenceGlass` con borde especular a 155°).
 * - En modo Material 3 Expressive: usa contenedores tonales oficiales de
 *   `LagramMaterial3Expressive.SHARED` (`primaryContainer`, `secondaryContainer`,
 *   `surfaceContainerHigh`, `surfaceContainerHighest`, `drawHairlineBorder`, `drawFocusRing`).
 */
public final class MargySurfaceDrawable extends Drawable {

    public static final int MODE_ORB_SECONDARY = 0;
    public static final int MODE_ORB_PRIMARY = 1;
    public static final int MODE_SEARCH_PILL = 2;
    public static final int MODE_FLOATING_PILL = 3;

    private final int mode;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF body = new RectF();
    private final RectF strokeRect = new RectF();

    private boolean dark = true;
    private boolean pearlV4 = false;
    private boolean active = false;
    private boolean focused = false;
    private boolean pressed = false;
    private int accentColor = 0xFF5AD6C6;
    private int alphaInt = 255;

    public MargySurfaceDrawable(int mode) {
        this.mode = mode;
        strokePaint.setStyle(Paint.Style.STROKE);
    }

    public void setStyle(boolean dark, boolean pearlV4, int accentColor) {
        this.dark = dark;
        this.pearlV4 = pearlV4;
        this.accentColor = accentColor | 0xFF000000;
        invalidateSelf();
    }

    public void setActive(boolean active) {
        if (this.active != active) {
            this.active = active;
            invalidateSelf();
        }
    }

    public void setFocused(boolean focused) {
        if (this.focused != focused) {
            this.focused = focused;
            invalidateSelf();
        }
    }

    public void setOpacity(float opacity01) {
        this.alphaInt = Math.max(0, Math.min(255, Math.round(opacity01 * 255f)));
        invalidateSelf();
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(@NonNull int[] state) {
        boolean nowPressed = false;
        for (int s : state) {
            if (s == android.R.attr.state_pressed) {
                nowPressed = true;
                break;
            }
        }
        if (nowPressed != pressed) {
            pressed = nowPressed;
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty() || alphaInt <= 0) return;
        body.set(b);
        float w = body.width();
        float h = body.height();
        if (w < 1f || h < 1f) return;

        float r = Math.min(w, h) * 0.5f;
        float opacity = alphaInt / 255f;

        if (pearlV4) {
            // Fórmula exacta PearlV4 Grafito (dark) / Pearl (light) con borde especular a 155°
            PearlV4.SHARED.drawChip(canvas, body, dark, opacity);

            if (active || focused) {
                float sw = Math.max(1f, AndroidUtilities.dpf2(1.25f));
                strokePaint.setStrokeWidth(sw);
                int rimAlpha = focused ? (dark ? 185 : 175) : (dark ? 150 : 140);
                strokePaint.setColor(ColorUtils.setAlphaComponent(accentColor, rimAlpha));
                float half = sw * 0.5f;
                strokeRect.set(body.left + half, body.top + half, body.right - half, body.bottom - half);
                float sr = Math.max(0f, r - half);
                canvas.drawRoundRect(strokeRect, sr, sr, strokePaint);
            }
        } else {
            LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;
            if (mode == MODE_SEARCH_PILL) {
                if (active) {
                    int container = m3.primaryContainer(dark);
                    fillPaint.setColor(ColorUtils.setAlphaComponent(container, alphaInt));
                    canvas.drawRoundRect(body, r, r, fillPaint);
                    m3.drawHairlineBorder(canvas, body, r, dark, alphaInt);
                } else {
                    m3.drawSurface(canvas, body, r, PearlV4.FIELD, dark, alphaInt);
                }
                if (focused) {
                    m3.drawFocusRing(canvas, body, r, dark, alphaInt);
                }
            } else if (mode == MODE_FLOATING_PILL) {
                m3.drawSurface(canvas, body, r, PearlV4.CONTROL, dark, alphaInt);
            } else {
                boolean usePrimary = (mode == MODE_ORB_PRIMARY) || active;
                int container = usePrimary ? m3.primaryContainer(dark) : m3.secondaryContainer(dark);
                fillPaint.setColor(ColorUtils.setAlphaComponent(container, alphaInt));
                canvas.drawRoundRect(body, r, r, fillPaint);
                m3.drawHairlineBorder(canvas, body, r, dark, alphaInt);
            }
        }

        if (pressed) {
            int ink = dark ? Color.WHITE : Color.BLACK;
            pressPaint.setColor(ColorUtils.setAlphaComponent(ink, Math.round(alphaInt * (dark ? 0.12f : 0.08f))));
            canvas.drawRoundRect(body, r, r, pressPaint);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        this.alphaInt = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        fillPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
