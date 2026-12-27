package org.telegram.ui.lagram.music;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.blur3.drawable.PearlV4;

/**
 * Superficie nativa de controles de Lagram Music compatible en vivo con
 * Material 3 Expressive ({@link LagramMaterial3Expressive#SHARED}) y PearlV4 ({@link PearlV4#SHARED}).
 */
public final class LagramMusicSurface extends Drawable {

    public static final int MODE_ORB_SECONDARY = 0;
    public static final int MODE_ORB_PRIMARY = 1;
    public static final int MODE_SEARCH_PILL = 2;
    public static final int MODE_FLOATING_PILL = 3;

    private final int mode;
    private boolean dark;
    private boolean pearlV4;
    private int accentColor = 0xFF60A5FA;
    private boolean active;
    private boolean focused;
    private boolean pressed;
    private float opacity = 1f;
    private int alphaInt = 255;

    private final RectF body = new RectF();
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LagramMusicSurface(int mode) {
        this.mode = mode;
        fillPaint.setStyle(Paint.Style.FILL);
        borderPaint.setStyle(Paint.Style.STROKE);
        pressPaint.setStyle(Paint.Style.FILL);
    }

    public void setStyle(boolean dark, boolean pearlV4, int accentColor) {
        int opaqueAccent = accentColor | 0xFF000000;
        if (this.dark == dark && this.pearlV4 == pearlV4 && this.accentColor == opaqueAccent) {
            return;
        }
        this.dark = dark;
        this.pearlV4 = pearlV4;
        this.accentColor = opaqueAccent;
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

    public void setOpacity(float opacity) {
        float clamped = Math.max(0f, Math.min(1f, opacity));
        if (Math.abs(this.opacity - clamped) > 0.005f) {
            this.opacity = clamped;
            invalidateSelf();
        }
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean isPressed = false;
        if (state != null) {
            for (int i = 0; i < state.length; i++) {
                if (state[i] == android.R.attr.state_pressed) {
                    isPressed = true;
                    break;
                }
            }
        }
        if (pressed != isPressed) {
            pressed = isPressed;
            invalidateSelf();
            return true;
        }
        return false;
    }

    int contentColor(int pearlColor) {
        if (pearlV4 || !org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) return pearlColor;
        LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;
        if (mode == MODE_FLOATING_PILL || (mode == MODE_SEARCH_PILL && !active)) {
            return m3.onSurface(dark);
        }
        return active || mode == MODE_ORB_PRIMARY
                ? m3.onPrimaryContainer(dark) : m3.onSecondaryContainer(dark);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        final int effAlpha = Math.max(0, Math.min(255, Math.round(alphaInt * opacity)));
        if (b.isEmpty() || effAlpha == 0) return;
        body.set(b);
        float r = Math.min(body.width(), body.height()) * 0.5f;

        if (pearlV4) {
            if (mode == MODE_FLOATING_PILL) {
                int baseFill = dark ? 0xE6141923 : 0xF2FFFFFF;
                fillPaint.setColor(ColorUtils.setAlphaComponent(baseFill, Math.round(Color.alpha(baseFill) * (effAlpha / 255f))));
                canvas.drawRoundRect(body, r, r, fillPaint);
            }
            PearlV4.SHARED.drawChip(canvas, body, dark, effAlpha / 255f);
            if (active || focused) {
                float bw = AndroidUtilities.dpf2(1.25f);
                borderPaint.setStrokeWidth(bw);
                int ba = focused ? (dark ? 185 : 175) : (dark ? 150 : 140);
                borderPaint.setColor(ColorUtils.setAlphaComponent(accentColor, (ba * effAlpha) / 255));
                float half = bw * 0.5f;
                canvas.drawRoundRect(
                        body.left + half, body.top + half, body.right - half, body.bottom - half,
                        Math.max(0f, r - half), Math.max(0f, r - half), borderPaint
                );
            }
        } else if (!org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
            // Official Telegram clean borderless surface (no bevel, no hairline stroke)
            final int baseBg;
            if (mode == MODE_FLOATING_PILL) {
                baseBg = dark ? 0xEB1C242F : 0xF5FFFFFF;
            } else if (active || mode == MODE_ORB_PRIMARY) {
                baseBg = ColorUtils.setAlphaComponent(accentColor, dark ? 56 : 36);
            } else {
                baseBg = dark ? 0x26FFFFFF : 0x140F172A;
            }
            fillPaint.setColor(ColorUtils.setAlphaComponent(baseBg, Math.round(Color.alpha(baseBg) * (effAlpha / 255f))));
            canvas.drawRoundRect(body, r, r, fillPaint);
        } else {
            LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;
            if (mode == MODE_SEARCH_PILL) {
                if (active) {
                    fillPaint.setColor(ColorUtils.setAlphaComponent(m3.primaryContainer(dark), effAlpha));
                    canvas.drawRoundRect(body, r, r, fillPaint);
                    m3.drawHairlineBorder(canvas, body, r, dark, effAlpha);
                } else {
                    m3.drawSurface(canvas, body, r, PearlV4.FIELD, dark, effAlpha);
                }
                if (focused) {
                    m3.drawFocusRing(canvas, body, r, dark, effAlpha);
                }
            } else if (mode == MODE_FLOATING_PILL) {
                m3.drawSurface(canvas, body, r, PearlV4.CONTROL, dark, effAlpha);
            } else {
                boolean usePrimary = (mode == MODE_ORB_PRIMARY) || active;
                int fill = usePrimary ? m3.primaryContainer(dark) : m3.secondaryContainer(dark);
                fillPaint.setColor(ColorUtils.setAlphaComponent(fill, effAlpha));
                canvas.drawRoundRect(body, r, r, fillPaint);
                m3.drawHairlineBorder(canvas, body, r, dark, effAlpha);
            }
        }

        if (pressed) {
            int pCol = contentColor(dark ? Color.WHITE : Color.BLACK);
            pressPaint.setColor(ColorUtils.setAlphaComponent(pCol, (dark ? 30 : 20) * effAlpha / 255));
            canvas.drawRoundRect(body, r, r, pressPaint);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        if (this.alphaInt != alpha) {
            this.alphaInt = alpha;
            invalidateSelf();
        }
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        fillPaint.setColorFilter(colorFilter);
        borderPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
