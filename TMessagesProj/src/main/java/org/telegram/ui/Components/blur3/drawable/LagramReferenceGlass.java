package org.telegram.ui.Components.blur3.drawable;

import android.graphics.*;
import android.os.Build;
import androidx.annotation.RequiresApi;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.utils.glass.source.GlassSource;

/** Calado 49. Legacy style keys are retained for settings and plugin compatibility. */
public final class LagramReferenceGlass {
    private static final int BLUR = 53;
    // Calado, curvature 60: half-height vertical radius, 58% horizontal sweep. Never stretch an orb.
    static final float CAP_RATIO = 1.16f;
    private static final float HANDLE = .60f;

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
    static final float RIM_DP = .85f;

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

    /** Base Calado surfaces are always pure neutral dark/light crystal (0 = no tint). */
    public static int resolveThemeTintColor(boolean night) {
        return 0;
    }

    /**
     * Resolves the current theme's accent color for selected tabs (active folder + active bottom-bar tab).
     * Returns 0 on pure grayscale/neutral accents so they fall back to pure neutral Calado.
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

    /** High-contrast ink color (white vs dark slate) for labels/icons on top of an accent-tinted Calado tab. */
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

    // Smooth approximation to a blurred inset edge, in density-independent units.
    private static double inset(double depth, double offset, double blur) {
        double f = Math.max(0, Math.min(1, .5 + (offset - .24 * blur - depth) / (1.8 * blur)));
        return f * f * (3 - 2 * f);
    }

    private static int pixel(int x, int y, int width, int height, boolean night, boolean circle,
                             double cap, int tint, boolean active, double rimWidth, double xScale) {
        double hw = width * .5, hh = height * .5;
        double rx = Math.min(hw, cap * (circle ? 1 : rimWidth > 0 ? CAP_RATIO : 1.048));
        double ry = Math.min(cap, rx);
        double px = x + .5 - hw, py = y + .5 - hh;
        double dx = Math.max(0, Math.abs(px) - (hw - rx)) * (ry / rx) * xScale;
        double dy = Math.max(0, Math.abs(py) - (hh - ry));
        double depth = ry - Math.sqrt(dx * dx + dy * dy);
        if (depth <= -.5) return 0;
        double coverage = Math.min(1, .5 + depth);
        double t = (y + .5) / height;
        double alpha = night ? .94 : .85;
        double r = night ? 40 : 237, g = night ? 40 : 241, b = night ? 41 : 247;
        if (tint != 0) {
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
        double wash = t < .34 ? (1 - t / .34) * (night ? 4. / 255 : .2)
                : (t - .34) / .66 * (night ? 13. / 255 : 5. / 255);
        int base = t < .34 ? 0xffffff : night ? 0x080808 : 0x0f172a;
        r += ((base >> 16) - r) * wash;
        g += (((base >> 8) & 255) - g) * wash;
        b += ((base & 255) - b) * wash;
        double unit = Math.abs(rimWidth) / RIM_DP;
        if (depth < 7 * unit && Math.abs(py) > .16 * hh) {
            // "wide" mask: 68% by 42%, strength 1 at the pole and .8 at 35%.
            double mx = px / (.68 * width), my = (hh - Math.abs(py)) / (.42 * height);
            double m = Math.sqrt(mx * mx + my * my);
            double mask = m < .35 ? 1 - .2 * m / .35 : Math.max(0, .8 * (1 - m) / .65);
            // Composite the three hollow inset layers back to front, then mask once.
            double z = Math.max(0, depth) / unit;
            boolean lower = py > 0;
            double high = inset(z, .85, 1) * (night ? .32 : lower ? .1472 : .78476);
            double cut = inset(z, 1.7, 1.8) * (night ? .22 : .0814) * (1 - high);
            double soft = inset(z, 3, 6) * (night ? .09 : lower ? .0414 : .35079)
                    * (1 - high - cut);
            double ink = night ? 0 : cut + (lower ? high + soft : 0);
            double white = night || !lower ? high + soft : 0;
            double amount = mask * (high + cut + soft);
            double out = alpha + amount * (1 - alpha);
            double keep = alpha * (1 - amount);
            r = (r * keep + mask * (255 * white + 35 * ink)) / out;
            g = (g * keep + mask * (255 * white + 49 * ink)) / out;
            b = (b * keep + mask * (255 * white + 68 * ink)) / out;
            alpha = out;
        }
        return Color.argb(byteValue(255 * coverage * alpha), byteValue(r), byteValue(g), byteValue(b));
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
        boolean pill = capsule || circle;
        // Keep space for the text when a pin and the player share a tall panel.
        float limit = pill ? h * .5f : cardRadius > 0 ? cardRadius : 26f * scale;
        float ry = circle ? h / 2f : Math.min(h / 2f, limit);
        float rx = circle ? Math.min(w / 2f, ry) : pill ? radiusX(w, ry) : Math.min(w / 2f, ry * 1.048f);
        rect.set(0, 0, w, h);
        clip.rewind();
        if (pill && !circle) addCapsule(clip, rect);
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
        double rimWidth = (pill ? 1 : -1) * Math.max(1, RIM_DP * scale) * ratio;
        int shoulder = Math.min(tw / 2, (int) Math.ceil(cap * (pill ? CAP_RATIO : 1.048)));
        for (int y = 0; y < th; y++) {
            double xScale = pill && !circle ? rowScale(y, th) : 1;
            int row = y % rows;
            // Only the interior, beyond all three inset layers, can be copied.
            boolean flat = Math.min(y + .5, th - y - .5) >= 7 * Math.abs(rimWidth) / RIM_DP;
            for (int x = 0; x <= (tw - 1) / 2; x++) {
                int color = pixel(x, y, tw, th, night, circle, cap, tintColor, active, rimWidth, xScale);
                colors[row * tw + x] = colors[(row + 1) * tw - 1 - x] = color;
                if (flat && x == shoulder && tw > 2 * shoulder + 1) {
                    java.util.Arrays.fill(colors, row * tw + x, (row + 1) * tw - shoulder, color);
                    break;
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
