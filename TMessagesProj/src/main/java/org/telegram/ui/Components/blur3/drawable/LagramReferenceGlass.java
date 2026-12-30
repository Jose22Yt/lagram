package org.telegram.ui.Components.blur3.drawable;

import android.graphics.*;
import android.os.Build;
import androidx.annotation.RequiresApi;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.utils.glass.source.GlassSource;

/**
 * Real PearlV4 optical crystal material for Lagram pills, round orbs, and floating popups.
 * Base surfaces (pills, orbs, dock, search, chat, player, popups) always render pure dark/light PearlV4.
 * Selected navigation tabs (active folder tab + active bottom-bar tab) apply the current theme accent
 * through the exact PearlV4 optical specular/rim pipeline without altering bevel geometry or translucency.
 */
public final class LagramReferenceGlass {
    private static final int BLUR = 53;
    // Style 60: half-height vertical radius, 58% horizontal sweep. Never stretch an orb.
    static final float CAP_RATIO = 1.16f;
    private static final float HANDLE = .64f;

    static void addCapsule(Path p, RectF b) {
        float r = b.height() * .5f;
        if (b.width() <= b.height() + 1f) {
            p.addRoundRect(b, r, r, Path.Direction.CW);
            return;
        }
        float x = radiusX(b.width(), r), a = b.left + x, z = b.right - x;
        float u = x * HANDLE, v = r * HANDLE, m = b.centerY();
        p.moveTo(a, b.top);
        p.lineTo(z, b.top);
        p.cubicTo(z+u,b.top,b.right,m-v,b.right,m);
        p.cubicTo(b.right,m+v,z+u,b.bottom,z,b.bottom);
        p.lineTo(a,b.bottom);
        p.cubicTo(a-u,b.bottom,b.left,m+v,b.left,m);
        p.cubicTo(b.left,m-v,a-u,b.top,a,b.top);
        p.close();
    }

    // Solve one quadrant once per texture row. Map the cubic onto the existing
    // radial coverage function so the bevel and silhouette share a contour.
    private static double rowScale(int y, int h) {
        double v = Math.abs((2.0*y+1)/h-1), lo = 0, hi = 1;
        for (int i=0; i<18; i++) {
            double t=(lo+hi)*.5, q=1-t;
            if (t*(3*q*q*HANDLE + t*(3*q+t)) < v) lo=t;
            else hi=t;
        }
        double t=(lo+hi)*.5, q=1-t;
        return Math.sqrt(1-v*v) / (q*(3*t*t*HANDLE+q*(3*t+q)));
    }
    static final float RIM_DP = .72f;

    static float radiusX(float width, float radius) {
        return Math.min(width * .5f, radius * CAP_RATIO);
    }

    private final Paint skin = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private Bitmap matte;
    // Upload in strips. A cached surface retains only its bitmap, not an ARGB copy.
    private static final ThreadLocal<int[]> PIXELS = ThreadLocal.withInitial(() -> new int[32768]);

    void releaseTexture() {
        discard();
        matte = null;
        w = -1;
    }
    private int w, h;
    private float density;
    private boolean dark;
    private float cardRadius;
    private float preparedCardRadius = -1f;
    private int preparedTintColor;
    private boolean preparedActive;
    private int backingColor = 0xff14151a;
    private Gpu gpu;

    private static final ThreadLocal<float[]> HSV_TMP = ThreadLocal.withInitial(() -> new float[3]);

    /** Base PearlV4 surfaces are always pure neutral dark/light crystal (0 = no tint). */
    public static int resolveThemeTintColor(boolean night) {
        return 0;
    }

    /**
     * Resolves the current theme's accent color for selected tabs (active folder + active bottom-bar tab).
     * Returns 0 on pure grayscale/neutral accents so they fall back to pure neutral PearlV4.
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

    /** High-contrast ink color (white vs dark slate) for labels/icons on top of an accent-tinted PearlV4 tab. */
    public static int resolveAccentInkColor(boolean night) {
        final int accent = resolveThemeAccentColor(night);
        if (accent == 0) {
            return night ? 0xFFF8FAFC : 0xFF0F172A;
        }
        final double lum = 0.299 * Color.red(accent) + 0.587 * Color.green(accent) + 0.114 * Color.blue(accent);
        return lum > 186.0 ? 0xFF0F172A : Color.WHITE;
    }

    private static int resolveBackingColor(boolean night, boolean isCard) {
        return isCard ? (night ? 0xff16161a : 0xfffafafa)
                : (night ? 0xff14151a : 0xfff2f4f7);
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
        prepare(box, density, night, false, tint, active);
        int save = canvas.save();
        canvas.translate(box.left, box.top);
        // The matte already includes antialiased coverage. Clipping it again squares
        // the edge alpha and introduces left/right rasterization differences.
        skin.setAlpha(alpha);
        canvas.drawBitmap(matte, null, rect, skin);
        skin.setAlpha(255);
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

    // Sample at pixel centres, including fractional edge coverage.
    static int pixel(int x, int y, int width, int height, boolean night, boolean circle) {
        return pixel(x, y, width, height, night, circle, height * .5, 0, false, RIM_DP, circle ? 1 : rowScale(y,height));
    }

    private static double gaussian(double x) {
        return Math.exp(-x * x);
    }

    private static int pixel(int x, int y, int width, int height, boolean night, boolean circle,
                             double cap, int tintColor, boolean active, double rimWidth, double xScale) {
        double hw = width * .5, hh = height * .5;
        double rx = Math.min(hw, cap * (circle ? 1 : rimWidth > 0 ? CAP_RATIO : 1.048));
        double ry = Math.min(cap, rx);
        double px = x + .5 - hw, py = y + .5 - hh;
        double dx = Math.max(0, Math.abs(px) - (hw - rx)) * (ry / rx) * xScale;
        double dy = Math.max(0, Math.abs(py) - (hh - ry));
        double distance = Math.sqrt(dx * dx + dy * dy);
        double coverage = Math.min(1, .5 + (ry - distance));
        if (coverage <= 0) return 0;
        double depth = Math.max(0, ry - distance) * (62.5 / ry);
        double t = (py + hh) / height;
        double top = py < 0 ? dy / Math.max(distance, .01) : 0;
        double bias = 1 - .37 * (px * (1 / Math.max(hw, 1)));

        final boolean hasTint = tintColor != 0;
        final double tR = hasTint ? Color.red(tintColor) : 0;
        final double tG = hasTint ? Color.green(tintColor) : 0;
        final double tB = hasTint ? Color.blue(tintColor) : 0;

        if (rimWidth > 0) {
            // Match the vertical mask on the inset stroke. The side walls fade to zero.
            double pole = Math.max(0, (Math.abs(py) / hh - .16) / .84);
            double inset = Math.max(0, ry - distance);
            double edge = 0;
            if (pole > 0 && inset < 5 * rimWidth) {
                double line = Math.max(0, Math.min(1, rimWidth + .5 - inset));
                double soft = gaussian(inset / (2.1 * rimWidth));
                double opacity = night ? (py < 0 ? .19 : .23) : (py < 0 ? .94 : .18);
                edge = pole * pole * (opacity * line + (1 - line) * .054 * soft);
            }
            // Retain the existing PearlV4 body, blur transmission and selected theme tint.
            double level = night ? (active ? 94 : 82) - 12*t - 3*t*t : 248 - 6*t - 2*t*t;
            double tintScale = night ? .78 * (92 - 12*t - 3*t*t) / 92 : .86 * level / 248;
            double alpha = night ? (hasTint ? .68 : active ? .70 : .625) + .075*t
                    : hasTint ? .78 + .04*t : .66 + .05*t;
            double base = night ? alpha + .12 * (1 - alpha) : alpha;
            double out = base + edge * (1 - base);
            double weight = alpha * (1 - edge) / out;
            double gleam = edge / out;
            boolean shade = !night && py >= 0;
            return Color.argb(byteValue(255 * coverage * out),
                    byteValue((hasTint ? tR*tintScale : night ? level : level-.8) * weight + (shade ? 43 : 255)*gleam),
                    byteValue((hasTint ? tG*tintScale : level) * weight + (shade ? 53 : 255)*gleam),
                    byteValue((hasTint ? tB*tintScale : level+(night ? 1.3 : 1.5)) * weight + (shade ? 70 : 255)*gleam));
        }

        if (night) {
            double spec = 0, rim = 0, innerGauss = 0;
            if (depth <= 22) {
                spec = top * top * bias * (.73 * gaussian(depth / 2.35) + .27 * gaussian(depth / 9.4));
                rim = gaussian(depth / 1.8) * (1 - top);
                innerGauss = gaussian(depth / 9) * (1 - top);
            }
            double specAdd = 76 * spec;
            double rimAdd = 11 * rim - 5 * innerGauss;

            if (!hasTint) {
                // 100% unmodified authentic dark PearlV4 for all base pills, orbs, dock, chat, player & popups
                double level = (active ? 94 : 82) - 12 * t - 3 * t * t;
                double alpha = (active ? .70 : .625) + .155 * Math.min(1, spec) + .075 * t + .05 * rim;
                double out = alpha + .12 * (1 - alpha);
                double scale = alpha / out;
                double total = level + specAdd + rimAdd;
                int gray = byteValue(total * scale);
                return Color.argb(byteValue(255 * coverage * out), gray, gray, byteValue((total + 1.3) * scale));
            }

            // Selected tab vivid accent crystal with exact PearlV4 optics (zero channel clipping)
            double vCurve = (92 - 12 * t - 3 * t * t) / 92.0;
            double bodyR = tR * 0.78 * vCurve;
            double bodyG = tG * 0.78 * vCurve;
            double bodyB = tB * 0.78 * vCurve;
            double alpha = .68 + .155 * Math.min(1, spec) + .075 * t + .05 * rim;
            double out = alpha + .12 * (1 - alpha);
            double scale = alpha / out;
            return Color.argb(
                    byteValue(255 * coverage * out),
                    byteValue((bodyR + specAdd + rimAdd) * scale),
                    byteValue((bodyG + specAdd + rimAdd) * scale),
                    byteValue((bodyB + specAdd + rimAdd) * scale)
            );
        }

        double spec = 0, edge = 0, innerGauss = 0;
        if (depth <= 22) {
            spec = top * top * bias * (.72 * gaussian((depth - 3.2) / 3.2) + .28 * gaussian((depth - 6) / 11));
            edge = gaussian(depth / 1.5);
            innerGauss = gaussian((depth - 2) / 9.5) * (1 - top);
        }
        double rimMod = -6 * innerGauss - 20 * edge * (.62 + .38 * (1 - top));

        if (!hasTint) {
            // 100% unmodified authentic light PearlV4
            double level = 248 - 6 * t - 2 * t * t;
            double specAdd = 18 * spec;
            double alpha = .66 + .18 * Math.min(1, spec) + .05 * t + .10 * edge;
            double total = level + specAdd + rimMod;
            return Color.argb(byteValue(255 * coverage * alpha), byteValue(total - .8),
                    byteValue(total), byteValue(total + 1.5));
        }

        // Selected tab vivid accent crystal in light mode with exact PearlV4 optics
        double vCurve = (248 - 6 * t - 2 * t * t) / 248.0;
        double bodyR = tR * 0.86 * vCurve;
        double bodyG = tG * 0.86 * vCurve;
        double bodyB = tB * 0.86 * vCurve;
        double specAdd = 34 * spec;
        double alpha = .78 + .16 * Math.min(1, spec) + .04 * t + .08 * edge;
        return Color.argb(
                byteValue(255 * coverage * alpha),
                byteValue(bodyR + specAdd + rimMod),
                byteValue(bodyG + specAdd + rimMod),
                byteValue(bodyB + specAdd + rimMod)
        );
    }

    private static int byteValue(double v) {
        return Math.max(0, Math.min(255, (int) Math.round(v)));
    }

    private void prepare(Rect bounds, float scale, boolean night, boolean top, int tintColor, boolean active) {
        if (w == bounds.width() && h == bounds.height() && dark == night && density == scale
                && preparedCardRadius == cardRadius && preparedTintColor == tintColor && preparedActive == active) {
            return;
        }
        w = bounds.width();
        h = bounds.height();
        dark = night;
        density = scale;
        preparedCardRadius = cardRadius;
        preparedTintColor = tintColor;
        preparedActive = active;
        backingColor = resolveBackingColor(night, cardRadius > 0);

        boolean capsule = w >= h - scale && (cardRadius > 0 ? cardRadius >= h * .5f - 1f : h <= 68f * scale);
        boolean circle = Math.abs(w - h) <= scale * 2 / 1.5f && (cardRadius == 0 || capsule);
        boolean filo = capsule || circle;
        // Keep space for the text when a pin and the player share a tall panel.
        float limit = filo ? h * .5f : cardRadius > 0 ? cardRadius : 26f * scale;
        float ry = circle ? h / 2f : Math.min(h / 2f, limit);
        float rx = circle ? Math.min(w / 2f, ry) : filo ? radiusX(w, ry) : Math.min(w / 2f, ry * 1.048f);
        rect.set(0, 0, w, h);
        clip.rewind();
        if (filo && !circle) addCapsule(clip, rect);
        else clip.addRoundRect(rect, rx, Math.min(ry, rx), Path.Direction.CW);
        // Cap the texture size for expanded multiline fields and menus.
        float ratio = Math.min(1f, Math.min(1536f / w, 384f / h));
        int tw = Math.max(1, Math.round(w * ratio)), th = Math.max(1, Math.round(h * ratio));
        double cap = circle ? th * .5 : Math.min(th * .5, (double) limit * ratio);
        int[] colors = PIXELS.get();
        int rows = colors.length / tw;
        if (matte == null || matte.isRecycled() || matte.getWidth() != tw || matte.getHeight() != th) {
            matte = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
        }
        double rimWidth = filo ? Math.max(1, RIM_DP * scale) * ratio : 0;
        int shoulder = Math.min(tw / 2, (int) Math.ceil(cap * (filo ? CAP_RATIO : 1.048)));
        for (int y = 0; y < th; y++) {
            double xScale = filo && !circle ? rowScale(y, th) : 1;
            int row = y % rows;
            // Only the upper reflection has horizontal bias across the straight run.
            boolean flat = filo || y >= th / 2 || y + .5 > cap * 22 / 62.5;
            for (int x = 0; x < tw; x++) {
                int color = pixel(x, y, tw, th, night, circle, cap, tintColor, active, rimWidth, xScale);
                colors[row * tw + x] = color;
                if (flat && x == shoulder && tw > 2 * shoulder + 1) {
                    java.util.Arrays.fill(colors, row * tw + x, (row + 1) * tw - shoulder, color);
                    x = tw - shoulder - 1;
                }
            }
            if (row + 1 == rows || y + 1 == th) {
                matte.setPixels(colors, 0, tw, 0, y - row, tw, row + 1);
            }
        }
    }

    @RequiresApi(31)
    void record(Rect b, float scale, boolean night, boolean top, GlassSource source, float dx, float dy) {
        prepare(b, scale, night, top, 0, false);
        if (gpu == null) gpu = new Gpu();
        gpu.record(w, h, scale, dark, source, b.left + dx, b.top + dy);
    }

    boolean ready() {
        return Build.VERSION.SDK_INT >= 31 && gpu != null && gpu.node.hasDisplayList();
    }

    void discard() {
        if (Build.VERSION.SDK_INT >= 31 && gpu != null) gpu.node.discardDisplayList();
    }

    // Below API 31 the factory supplies its already frosted source. Never sample the window.
    void draw(Canvas c, Rect b, float scale, boolean night, boolean top, GlassSource fallback,
              float dx, float dy, int alpha) {
        if (alpha <= 0 || b.isEmpty()) return;
        prepare(b, scale, night, top, 0, false);
        int save = c.save();
        try {
            c.translate(b.left, b.top);
            if (alpha < 255) c.saveLayerAlpha(0, 0, w, h, alpha);
            c.clipPath(clip);
            c.drawColor(backingColor);
            if (fallback != null) {
                int inner = c.save();
                float x = b.left + dx, y = b.top + dy;
                c.translate(-x, -y);
                fallback.draw(c, x, y, x + w, y + h);
                c.restoreToCount(inner);
            } else if (Build.VERSION.SDK_INT >= 31 && ready()) {
                c.translate(-gpu.padPx, -gpu.padPx);
                c.drawRenderNode(gpu.node);
                c.translate(gpu.padPx, gpu.padPx);
            }
            c.drawBitmap(matte, null, rect, skin);
        } finally {
            c.restoreToCount(save);
        }
    }

    @RequiresApi(31)
    private static final class Gpu {
        // RenderEffect is immutable. Cache across dark/light x thermal blur scales (4x/6x/8x) so
        // switching views or thermal tiers never recompiles identical blur shaders.
        private static final int EFFECT_SLOTS = 8;
        private static final RenderEffect[] effects = new RenderEffect[EFFECT_SLOTS];
        private static final float[] radii = new float[EFFECT_SLOTS];

        private static synchronized RenderEffect effectFor(float radius, boolean dark, int ds) {
            final int tierSlot = ds >= 8 ? 2 : (ds >= 6 ? 1 : (ds >= 4 ? 0 : 3));
            final int slot = (dark ? 4 : 0) + tierSlot;
            if (effects[slot] == null || Math.abs(radii[slot] - radius) > 0.01f) {
                RenderEffect blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP);
                ColorMatrix matrix = new ColorMatrix();
                matrix.setSaturation(dark ? 1.30f : 1.08f);
                effects[slot] = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(matrix), blur);
                radii[slot] = radius;
            }
            return effects[slot];
        }

        final RenderNode node = new RenderNode("Lagram Chat Blur");
        int pad;
        int padPx;
        float last;
        int lastDs = -1;
        int lastNw = -1;
        int lastNh = -1;
        boolean night;

        void record(int w, int h, float scale, boolean dark, GlassSource src, float x, float y) {
            // Keep at least twelve samples across a small control, even at high thermal tiers.
            final int ds = LagramRenderScale.choose(w, h, org.telegram.messenger.LagramThermalController.getBlurScale());
            if (scale != last || dark != night || ds != lastDs) {
                // Android HWUI converts radius to sigma using SkBlurMask.
                // Scale the Gaussian sigma before converting back to HWUI radius.
                float sigma = BLUR * .15f * scale / 1.5f / ds;
                float radius = Math.max(.01f, (sigma - .5f) / .57735027f);
                pad = (int) Math.ceil(sigma * 3);
                padPx = pad * ds;
                node.setRenderEffect(effectFor(radius, dark, ds));
                last = scale;
                night = dark;
                lastDs = ds;
                node.setPivotX(0f);
                node.setPivotY(0f);
                node.setScaleX(ds);
                node.setScaleY(ds);
            }
            final int nw = Math.max(1, (int) Math.ceil(w / (float) ds)) + 2 * pad;
            final int nh = Math.max(1, (int) Math.ceil(h / (float) ds)) + 2 * pad;
            if (nw != lastNw || nh != lastNh) {
                lastNw = nw;
                lastNh = nh;
                node.setPosition(0, 0, nw, nh);
            }
            final float originX = x - padPx;
            final float originY = y - padPx;
            Canvas c = node.beginRecording();
            try {
                if (ds != 1) {
                    c.scale(1f / ds, 1f / ds);
                }
                c.translate(-originX, -originY);
                src.drawReference(c, originX, originY, originX + nw * ds, originY + nh * ds);
            } finally {
                node.endRecording();
            }
        }
    }
}
