package org.telegram.ui.Components.blur3.drawable;

import android.graphics.*;
import org.telegram.ui.ActionBar.Theme;

/** PearlV4 with mirrored Cóncavo 43 rims. Legacy style keys are retained for settings and plugin compatibility. */
public final class LagramReferenceGlass {
    // Reference 43, “Anterior”: CSS radius 1100px / 1000px after normalization.
    static final float CAP_RATIO = 1.10f;
    static void addCapsule(Path path, RectF box) {
        float ry = Math.min(box.width(), box.height()) * .5f;
        path.addRoundRect(box, Math.min(box.width() * .5f, ry * CAP_RATIO), ry, Path.Direction.CW);
    }
    static final float RIM_DP = .9f;

    private final Paint skin = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private Bitmap matte;
    // Upload in strips. A cached surface retains only its bitmap, not an ARGB copy.
    private static final ThreadLocal<int[]> PIXELS = ThreadLocal.withInitial(() -> new int[32768]);

    void releaseTexture() {
        matte = null;
        w = -1;
    }
    private int w, h;
    private float density;
    private boolean dark;
    private float cardRadius;
    private float preparedCardRadius = -1f;
    private int preparedTintColor;
    private boolean preparedActive, preparedFrost;
    private final Path backdropClip = new Path();

    private static final ThreadLocal<float[]> HSV_TMP = ThreadLocal.withInitial(() -> new float[3]);

    /** Base Cóncavo surfaces are always pure neutral dark/light crystal (0 = no tint). */
    public static int resolveThemeTintColor(boolean night) {
        return 0;
    }

    /**
     * Resolves the current theme's accent color for selected tabs (active folder + active bottom-bar tab).
     * Returns 0 on pure grayscale/neutral accents so they fall back to pure neutral Cóncavo.
     */
    public static int resolveThemeAccentColor(boolean night) {
        try {
            if (Theme.getCurrentTheme() == null) return 0;
            final int accent = Theme.getColor(Theme.key_chats_actionBackground) | 0xFF000000;
            final float[] hsv = HSV_TMP.get();
            Color.colorToHSV(accent, hsv);
            if (hsv[1] < 0.12f) {
                return 0;
            }
            return accent;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** High-contrast ink color (white vs dark slate) for labels/icons on top of an accent-tinted Cóncavo tab. */
    public static int resolveAccentInkColor(boolean night) {
        final int accent = resolveThemeAccentColor(night);
        if (accent == 0) {
            return night ? 0xFFF8FAFC : 0xFF0F172A;
        }
        final double lum = 0.299 * Color.red(accent) + 0.587 * Color.green(accent) + 0.114 * Color.blue(accent);
        return lum > 186.0 ? 0xFF0F172A : Color.WHITE;
    }

    /** For surfaces with a flat local background, e.g. chips, folder pills, music controls. */
    public void drawMatte(Canvas canvas, Rect box, float density, boolean night, int alpha) {
        drawMatte(canvas, box, density, night, alpha, false, false);
    }

    public void drawMatte(Canvas canvas, Rect box, float density, boolean night, int alpha, boolean active) {
        drawMatte(canvas, box, density, night, alpha, active, false);
    }

    public void drawMatte(Canvas canvas, Rect box, float density, boolean night, int alpha,
                          boolean active, boolean useAccent) {
        if (box.isEmpty() || alpha <= 0) return;
        final int tint = useAccent ? resolveThemeAccentColor(night) : 0;
        prepare(box, density, night, tint, active, false);
        int save = canvas.save();
        canvas.translate(box.left, box.top);
        // The matte already includes antialiased coverage. Clipping it again squares
        // the edge alpha and introduces left/right rasterization differences.
        skin.setAlpha(alpha);
        canvas.drawBitmap(matte, null, rect, skin);
        skin.setAlpha(255);
        canvas.restoreToCount(save);
    }

    // Only the shared, already blurred capture is allowed behind this skin.
    void drawFrosted(Canvas canvas, Rect box, float density, boolean night, int alpha,
                     org.telegram.utils.glass.source.GlassSource source, float dx, float dy) {
        if (box.isEmpty() || alpha <= 0) return;
        drawFrosted(canvas, box, density, night, alpha, source, dx, dy, false, false);
    }

    void drawFrosted(Canvas canvas, Rect box, float density, boolean night, int alpha,
                     org.telegram.utils.glass.source.GlassSource source, float dx, float dy,
                     boolean active, boolean useAccent) {
        if (box.isEmpty() || alpha <= 0) return;
        prepare(box, density, night, useAccent ? resolveThemeAccentColor(night) : 0, active, true);
        int save = canvas.save();
        canvas.translate(box.left, box.top);
        if (alpha < 255) canvas.saveLayerAlpha(rect, alpha);
        canvas.save();
        canvas.clipPath(backdropClip);
        float left = box.left + dx, top = box.top + dy;
        canvas.translate(-left, -top);
        source.draw(canvas, left, top, left + w, top + h);
        canvas.restore();
        canvas.drawBitmap(matte, null, rect, skin);
        canvas.restoreToCount(save);
    }

    int textureBytes() {
        return matte == null ? 0 : matte.getByteCount();
    }

    // Tall menus may be narrower than their height. Never turn a menu into an oval.
    void setCardRadius(float radius) {
        if (cardRadius != radius) {
            cardRadius = radius;
            w = -1;
        }
    }

    // Smooth approximation to a blurred inset edge, in density-independent units.
    private static double inset(double depth, double offset, double blur) {
        double f = Math.max(0, Math.min(1, .5 + (offset - .24 * blur - depth) / (1.8 * blur)));
        return f * f * (3 - 2 * f);
    }

    // Sites ca014ad, material.js "calado". Sample only the lower half.
    // Both the Pearl transmission and the Cóncavo bevel are reflected together.
    private static int fusionPixel(double px, double py, int width, int height,
                                   double ry, double depth, double coverage, double unit,
                                   boolean night, int tint, boolean active, boolean frost) {
        double t = .5 + py / height;
        double z = depth * 62.5 / ry;
        double r, g, b, opacity;
        if (tint != 0) {
            double shade = night ? 1 - (12*t + 3*t*t - 6.75)/92 : 1 - (6*t + 2*t*t - 3.5)/248;
            r = Color.red(tint) * shade;
            g = Color.green(tint) * shade;
            b = Color.blue(tint) * shade;
            opacity = frost ? .86 : 1;
        } else if (night) {
            double rim = z <= 22 ? gaussian(z / 1.8) : 0;
            double inner = z <= 22 ? gaussian(z / 9) : 0;
            double alpha = (active ? .70 : .625) + .075*t + .05*rim;
            opacity = alpha + .12*(1-alpha);
            double v = (active ? 94 : 82) - 12*t - 3*t*t - 5*inner;
            r = g = v * alpha / opacity;
            b = (v + 1.3) * alpha / opacity;
        } else {
            double edge = z <= 22 ? gaussian(z / 1.5) : 0;
            double inner = z <= 22 ? gaussian((z - 2) / 9.5) : 0;
            opacity = .66 + .05*t + .10*edge;
            g = 248 - 6*t - 2*t*t - 6*inner;
            r = g - .8;
            b = g + 1.5;
        }
        if (depth < 9*unit && py > .08*height) {
            double mx = px / (.68*width), my = (.5*height - py) / (.42*height);
            double m = Math.sqrt(mx*mx + my*my);
            double mask = m < .35 ? 1 - .2*m/.35 : Math.max(0, .8*(1-m)/.65);
            double d = depth / unit;
            double line = .34 * inset(d, .9, 1.1);
            double white = mask * (line + .11 * inset(d, 2.4, 5) * (1-line));
            double body = (1-white) * opacity;
            opacity = body + white;
            double k = body / opacity, light = 255 * white / opacity;
            r = r*k + light;
            g = g*k + light;
            b = b*k + light;
        }
        if (!frost) {
            // Flat controls must not transmit unfiltered text beneath them.
            double background = night ? 0 : 255 * (1-opacity);
            r = r*opacity + background;
            g = g*opacity + background;
            b = b*opacity + background;
            opacity = 1;
        }
        return Color.argb(byteValue(255 * coverage * opacity), byteValue(r), byteValue(g), byteValue(b));
    }

    private static double gaussian(double x) {
        return Math.exp(-x*x);
    }

    private static int pixel(int x, int y, int width, int height, boolean night, boolean circle,
                             double cap, int tint, boolean active, double unit, boolean pill, boolean frost) {
        double hw = width * .5, hh = height * .5;
        double rx = Math.min(hw, cap * (circle ? 1 : pill ? CAP_RATIO : 1.048));
        double ry = Math.min(cap, rx);
        double px = x + .5 - hw, py = y + .5 - hh;
        double dx = Math.max(0, Math.abs(px) - (hw - rx)) * (ry / rx);
        double dy = Math.max(0, Math.abs(py) - (hh - ry));
        double depth = ry - Math.sqrt(dx * dx + dy * dy);
        if (depth <= -.5) return 0;
        double coverage = Math.min(1, .5 + depth);
        if (pill) {
            return fusionPixel(px, Math.abs(py), width, height, ry, Math.max(0, depth),
                    coverage, unit, night, tint, active, frost);
        }
        double t = (y + .5) / height;

        double r = night ? 40 : 237, g = night ? 40 : 241, b = night ? 41 : 247;
        double opacity = 1;
        if (frost && tint == 0) {
            r = night ? 53 : 247;
            g = night ? 53 : 249;
            b = night ? 55 : 253;
            opacity = night ? .65 : .68;
        } else if (tint != 0) {
            opacity = frost ? .86 : 1;
            double gain = night ? .78 : .86;
            r = Color.red(tint) * gain;
            g = Color.green(tint) * gain;
            b = Color.blue(tint) * gain;
        } else if (active) {
            r += night ? 12 : -12;
            g += night ? 12 : -12;
            b += night ? 12 : -12;
        }
        // Subtle body gradient from the reference. Only the bevel varies across a row.
        // The phone's light theme overrides the gallery gradient.
        double stop = night ? .34 : .33;
        double wash = t < stop ? (1 - t / stop) * (night ? 4. / 255 : 38. / 255)
                : (t - stop) / (1 - stop) * (night ? 13. / 255 : 5. / 255);
        int base = t < stop ? 0xffffff : night ? 0x080808 : 0x182b42;
        // Source-over composition keeps the bevel strength independent of the veil.
        if (frost) {
            opacity += (1 - opacity) * wash;
            wash /= opacity;
        }
        r += ((base >> 16) - r) * wash;
        g += (((base >> 8) & 255) - g) * wash;
        b += ((base & 255) - b) * wash;

        if (depth < 9 * unit && Math.abs(py) > .16 * hh) {
            // "wide" mask: 68% by 42%, strength 1 at the pole and .8 at 35%.
            double mx = px / (.68 * width), my = (hh - Math.abs(py)) / (.42 * height);
            double m = Math.sqrt(mx * mx + my * my);
            double mask = m < .35 ? 1 - .2 * m / .35 : Math.max(0, .8 * (1 - m) / .65);
            // Sites “groove” above and “base” below. Opacities in light mode
            // use 1-exp(-4.8*a) for highlights and 0.46*a for the lower shade.
            double z = Math.max(0, depth) / unit;
            double white, ink;
            if (py < 0) {
                double line = inset(z, .9, 1) * (night ? .37 : .830685);
                ink = inset(z, 2, 2) * (night ? .34 : .1258) * (1 - line);
                white = line + inset(z, 4, 7) * (night ? .14 : .489314) * (1 - line - ink);
            } else {
                double line = inset(z, .9, 1.1) * (night ? .34 : .1564);
                double edge = line + inset(z, 2.4, 5) * (night ? .11 : .0506) * (1 - line);
                white = night ? edge : 0;
                ink = night ? 0 : edge;
            }
            double keep = 1 - mask * (white + ink);
            if (frost) {
                double combined = keep * opacity + (1 - keep);
                keep *= opacity / combined;
                mask /= combined;
                opacity = combined;
            }
            r = r * keep + mask * (255 * white + (night ? 0 : 35 * ink));
            g = g * keep + mask * (255 * white + (night ? 0 : 49 * ink));
            b = b * keep + mask * (255 * white + (night ? 0 : 68 * ink));
        }
        // Coverage is applied once to the composed skin.
        return Color.argb(byteValue(255 * coverage * opacity), byteValue(r), byteValue(g), byteValue(b));
    }

    private static int byteValue(double v) {
        return Math.max(0, Math.min(255, (int) Math.round(v)));
    }

    private void prepare(Rect bounds, float scale, boolean night, int tintColor, boolean active, boolean frost) {
        if (w == bounds.width() && h == bounds.height() && dark == night && density == scale
                && preparedCardRadius == cardRadius && preparedTintColor == tintColor && preparedActive == active && preparedFrost == frost) {
            return;
        }
        w = bounds.width();
        h = bounds.height();
        dark = night;
        density = scale;
        preparedCardRadius = cardRadius;
        preparedTintColor = tintColor;
        preparedActive = active;
        preparedFrost = frost;

        boolean capsule = w >= h - scale && (cardRadius > 0 ? cardRadius >= h * .5f - 1f : h <= 68f * scale);
        boolean circle = Math.abs(w - h) <= scale * 2 / 1.5f && (cardRadius == 0 || capsule);
        boolean pill = capsule || circle;
        // Keep space for the text when a pin and the player share a tall panel.
        float limit = pill ? h * .5f : cardRadius > 0 ? cardRadius : 26f * scale;
        rect.set(0, 0, w, h);
        if (frost) {
            backdropClip.rewind();
            float ry = Math.min(Math.min(w, h) * .5f, limit);
            float rx = Math.min(w * .5f, ry * (circle ? 1f : pill ? CAP_RATIO : 1.048f));
            backdropClip.addRoundRect(rect, rx, ry, Path.Direction.CW);
        }
        // Cap the texture size for expanded multiline fields and menus.
        float ratio = Math.min(1f, Math.min(1536f / w, 384f / h));
        int tw = Math.max(1, Math.round(w * ratio)), th = Math.max(1, Math.round(h * ratio));
        double cap = circle ? th * .5 : Math.min(th * .5, (double) limit * ratio);
        int[] colors = PIXELS.get();
        int rows = colors.length / tw;
        if (matte == null || matte.isRecycled() || matte.getWidth() != tw || matte.getHeight() != th) {
            matte = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
        }
        double unit = Math.max(.01, scale * ratio);
        int shoulder = Math.min(tw / 2, (int) Math.ceil(cap * (pill ? CAP_RATIO : 1.048)));
        int start = pill ? th / 2 : 0;
        for (int y = start; y < th; y++) {
            int row = (y - start) % rows;
            // Only the interior, beyond all three inset layers, can be copied.
            double edgeDistance = Math.min(y + .5, th - y - .5);
            boolean flat = edgeDistance >= 9 * unit;
            for (int x = 0; x <= (tw - 1) / 2; x++) {
                int color = pixel(x, y, tw, th, night, circle, cap, tintColor, active, unit, pill, frost);
                colors[row * tw + x] = colors[(row + 1) * tw - 1 - x] = color;
                if (flat && x == shoulder && tw > 2 * shoulder + 1) {
                    java.util.Arrays.fill(colors, row * tw + x, (row + 1) * tw - shoulder, color);
                    break;
                }
            }
            if (row + 1 == rows || y + 1 == th) {
                matte.setPixels(colors, 0, tw, 0, y - row, tw, row + 1);
                if (pill) {
                    // Negative stride mirrors the same strip without a second allocation.
                    int count = Math.min(row + 1, y - (th - 1) / 2);
                    if (count > 0) matte.setPixels(colors, row * tw, -tw, 0, th - 1 - y, tw, count);
                }
            }
        }
    }
}
