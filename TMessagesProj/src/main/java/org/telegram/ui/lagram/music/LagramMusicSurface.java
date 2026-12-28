package org.telegram.ui.lagram.music;

import org.telegram.ui.Components.blur3.drawable.PearlAmbient;
import org.telegram.ui.lagram.LagramGraphite;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.core.graphics.ColorUtils;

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
    private int surfaceMode = -1;
    private int accentColor = 0xFF60A5FA;
    private boolean active;
    private boolean focused;
    private boolean pressed;
    private float opacity = 1f;
    private int alphaInt = 255;

    private final RectF body = new RectF();
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LagramMusicSurface(int mode) {
        this.mode = mode;
        fillPaint.setStyle(Paint.Style.FILL);
        pressPaint.setStyle(Paint.Style.FILL);
    }

    private static int currentSurfaceMode() {
        if (LagramGraphite.enabled()) return 0;
        if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) return 2;
        return 1;
    }

    public void setStyle(boolean dark, boolean pearlV4, int accentColor) {
        int opaqueAccent = accentColor | 0xFF000000;
        int nextSurfaceMode = currentSurfaceMode();
        if (this.dark == dark && this.surfaceMode == nextSurfaceMode && this.accentColor == opaqueAccent) {
            return;
        }
        this.dark = dark;
        this.surfaceMode = nextSurfaceMode;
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

    private PearlAmbient pearlPalette() {
        return PearlAmbient.palette(PearlAmbient.resolve(null, dark).background, accentColor,
                org.telegram.messenger.LagramConfig.pearlTint);
    }

    private float pearlSelection() {
        if (active || mode == MODE_ORB_PRIMARY) return 1f;
        return focused ? .16f : 0f;
    }

    int contentColor(int pearlColor) {
        if (LagramGraphite.enabled()) return LagramGraphite.ink(dark);
        if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) return pearlPalette().pillInk(pearlSelection());
        if (!org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) return pearlColor;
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
        final boolean isPearl = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();

        if (LagramGraphite.enabled()) {
            fillPaint.setColor(active || focused || pressed
                    ? LagramGraphite.selected(dark) : LagramGraphite.surface(dark));
            fillPaint.setAlpha(effAlpha);
            canvas.drawRoundRect(body, r, r, fillPaint);
        } else if (isPearl) {
            android.view.View host = getCallback() instanceof android.view.View ? (android.view.View) getCallback() : null;
            PearlV4.SHARED.drawPill(canvas, host, body, pearlPalette(), pearlSelection(), effAlpha / 255f, r);
        } else {
            LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;
            if (mode == MODE_SEARCH_PILL) {
                if (active) {
                    fillPaint.setColor(ColorUtils.setAlphaComponent(m3.primaryContainer(dark), effAlpha));
                    canvas.drawRoundRect(body, r, r, fillPaint);
                } else {
                    m3.drawSurface(canvas, body, r, PearlV4.FIELD, dark, effAlpha);
                }
            } else if (mode == MODE_FLOATING_PILL) {
                m3.drawSurface(canvas, body, r, PearlV4.CONTROL, dark, effAlpha);
            } else {
                boolean usePrimary = (mode == MODE_ORB_PRIMARY) || active;
                int fill = usePrimary ? m3.primaryContainer(dark) : m3.secondaryContainer(dark);
                fillPaint.setColor(ColorUtils.setAlphaComponent(fill, effAlpha));
                canvas.drawRoundRect(body, r, r, fillPaint);
            }
        }

        if (pressed && !isPearl && !LagramGraphite.enabled()) {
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
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
