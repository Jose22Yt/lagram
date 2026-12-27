package org.telegram.ui.Components.blur3.drawable;

import android.graphics.*;
import android.os.Build;
import org.telegram.messenger.LagramConfig;
import androidx.annotation.RequiresApi;
import org.telegram.utils.glass.source.GlassSource;

/** Cached material for Lagram pills, round buttons and menu cards. Dimensions are physical pixels. */
public final class LagramReferenceGlass {
    /** For surfaces with a flat local background, e.g. queue rows without a capture host. */
    public void drawMatte(Canvas canvas, Rect box, float density, boolean night, int alpha) {
        if (box.isEmpty() || alpha <= 0) return;
        prepare(box, density, night, false);
        int save = canvas.save();
        canvas.translate(box.left, box.top);
        canvas.clipPath(clip);
        skin.setAlpha(alpha);
        canvas.drawBitmap(matte, null, rect, skin);
        skin.setAlpha(255);
        drawAmbient(canvas, alpha);
        canvas.restoreToCount(save);
    }

    private final Paint light = new Paint();
    private int lightWidth, lightHeight, lightAccent;

    // Draw inside the existing clip, leaving Pearl's cached texture and rim intact.
    private void drawAmbient(Canvas canvas, int alpha) {
        if (LagramConfig.pearlTint == 0 && LagramConfig.pearlIntensity == 0) return;
        int accent = PearlV4.ambientAccent(dark);
        if (LagramConfig.pearlTint > 0) {
            canvas.drawColor((accent & 0x00ffffff) |
                    (Math.round(alpha * LagramConfig.pearlTint * (dark ? .0018f : .0012f)) << 24));
        }
        if (LagramConfig.pearlIntensity == 0) return;
        if (lightWidth != w || lightHeight != h || lightAccent != accent) {
            lightWidth = w;
            lightHeight = h;
            lightAccent = accent;
            light.setShader(new RadialGradient(w * .25f, 0, Math.max(w, h) * .8f,
                    accent, accent & 0x00ffffff, Shader.TileMode.CLAMP));
        }
        light.setAlpha(Math.round(alpha * LagramConfig.pearlIntensity * (dark ? .0022f : .0014f)));
        canvas.drawRect(rect, light);
    }

    private static final int ROUNDNESS = 53;
    private final Paint skin = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private Bitmap matte;
    private int[] pixelBuf;

    int textureBytes() {
        return matte == null ? 0 : matte.getByteCount();
    }
    private int w, h;
    private float density;
    private boolean dark;
    private float cardRadius;
    private float preparedCardRadius = -1f;

    // Tall menus may be narrower than their height. Never turn a menu into an oval.
    void setCardRadius(float radius) {
        if (cardRadius != radius) {
            cardRadius = radius;
            w = -1;
        }
    }
    private Gpu gpu;

    // Style 06 samples pixel centres. PearlV4 is asymmetric on both axes.
    static int pixel(int x, int y, int width, int height, boolean night, boolean circle) {
        return pixel(x, y, width, height, night, circle, height * .5);
    }

    private static double gaussian(double x) {
        return Math.exp(-x * x);
    }

    private static int pixel(int x, int y, int width, int height, boolean night, boolean circle, double cap) {
        double hw = width * .5, hh = height * .5;
        double rx = Math.min(hw, cap * (circle ? 1 : 1 + (ROUNDNESS - 50) * .016));
        double ry = Math.min(cap, rx);
        double px = x + .5 - hw, py = y + .5 - hh;
        double dx = Math.max(0, Math.abs(px) - (hw - rx)) * (ry / rx);
        double dy = Math.max(0, Math.abs(py) - (hh - ry));
        double distance = Math.sqrt(dx * dx + dy * dy);
        double coverage = Math.min(1, .5 + (ry - distance));
        if (coverage <= 0) return 0;
        double depth = Math.max(0, ry - distance) * (62.5 / ry);
        double t = (py + hh) / height;
        double top = py < 0 ? dy / Math.max(distance, .01) : 0;
        double bias = 1 - .37 * (px * (1 / Math.max(hw, 1)));
        double level, alpha;
        if (night) {
            level = 82 - 12 * t - 3 * t * t;
            alpha = .625 + .075 * t;
            if (depth <= 22) {
                double spec = top * top * bias * (.73 * gaussian(depth / 2.35) + .27 * gaussian(depth / 9.4));
                double rim = gaussian(depth / 1.8) * (1 - top);
                level += 76 * spec + 11 * rim - 5 * gaussian(depth / 9) * (1 - top);
                alpha = .625 + .155 * Math.min(1, spec) + .075 * t + .05 * rim;
            }
            double out = alpha + .12 * (1 - alpha);
            double scale = alpha / out;
            int gray = byteValue(level * scale);
            return Color.argb(byteValue(255 * coverage * out), gray, gray, byteValue((level + 1.3) * scale));
        }
        level = 248 - 6 * t - 2 * t * t;
        alpha = .66 + .05 * t;
        if (depth <= 22) {
            double spec = top * top * bias * (.72 * gaussian((depth - 3.2) / 3.2) + .28 * gaussian((depth - 6) / 11));
            double edge = gaussian(depth / 1.5);
            level += 18 * spec - 6 * gaussian((depth - 2) / 9.5) * (1 - top)
                    - 20 * edge * (.62 + .38 * (1 - top));
            alpha = .66 + .18 * Math.min(1, spec) + .05 * t + .10 * edge;
        }
        return Color.argb(byteValue(255 * coverage * alpha), byteValue(level - .8),
                byteValue(level), byteValue(level + 1.5));
    }

    private static int byteValue(double v) {
        return Math.max(0, Math.min(255, (int)Math.round(v)));
    }

    private void prepare(Rect bounds, float scale, boolean night, boolean top) {
        if (w == bounds.width() && h == bounds.height() && dark == night && density == scale && preparedCardRadius == cardRadius) return;
        w = bounds.width();
        h = bounds.height();
        dark = night;
        density = scale;
        preparedCardRadius = cardRadius;
        boolean circle = cardRadius == 0 && Math.abs(w - h) <= scale * 2 / 1.5f;
        // Keep space for the text when a pin and the player share a tall panel.
        float limit = cardRadius > 0 ? cardRadius : 26f * scale;
        float ry = circle ? h / 2f : Math.min(h / 2f, limit);
        float rx = Math.min(w / 2f, ry * (circle ? 1 : 1 + (ROUNDNESS - 50) * .016f));
        rect.set(0, 0, w, h);
        clip.rewind();
        clip.addRoundRect(rect, rx, Math.min(ry, rx), Path.Direction.CW);
        // Cap the texture size for expanded multiline fields and menus.
        float ratio = Math.min(1f, Math.min(1536f / w, 384f / h));
        int tw = Math.max(1, Math.round(w * ratio)), th = Math.max(1, Math.round(h * ratio));
        double cap = circle ? th * .5 : Math.min(th * .5, (double)limit * ratio);
        int total = tw * th;
        int[] colors = pixelBuf;
        if (colors == null || colors.length < total) {
            colors = pixelBuf = new int[total];
        }
        int shoulder = Math.min(tw / 2, (int)Math.ceil(cap * 1.048));
        for (int y = 0; y < th; y++) {
            // Only the upper reflection has horizontal bias across the straight run.
            boolean flat = y >= th / 2 || y + .5 > cap * 22 / 62.5;
            for (int x = 0; x < tw; x++) {
                int color = pixel(x, y, tw, th, night, circle, cap);
                colors[y * tw + x] = color;
                if (flat && x == shoulder && tw > 2 * shoulder + 1) {
                    java.util.Arrays.fill(colors, y * tw + x, (y + 1) * tw - shoulder, color);
                    x = tw - shoulder - 1;
                }
            }
        }
        if (matte != null && !matte.isRecycled() && matte.isMutable() && matte.getWidth() == tw && matte.getHeight() == th) {
            matte.setPixels(colors, 0, tw, 0, 0, tw, th);
        } else {
            matte = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
            matte.setPixels(colors, 0, tw, 0, 0, tw, th);
        }
    }

    @RequiresApi(31)
    void record(Rect b, float scale, boolean night, boolean top, GlassSource source, float dx, float dy) {
        prepare(b,scale,night,top);
        if (gpu == null) gpu = new Gpu();
        gpu.record(w,h,scale,dark,source,b.left+dx,b.top+dy);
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
        prepare(b,scale,night,top);
        int save = c.save();
        try {
            c.translate(b.left,b.top);
            if (alpha < 255) c.saveLayerAlpha(0,0,w,h,alpha);
            c.clipPath(clip);
            c.drawColor(cardRadius > 0 ? (dark ? 0xff16161a : 0xfffafafa)
                    : (dark ? 0xff14151a : 0xfff2f4f7));
            if (fallback != null) {
                int inner = c.save();
                float x = b.left+dx, y = b.top+dy;
                c.translate(-x,-y);
                fallback.draw(c,x,y,x+w,y+h);
                c.restoreToCount(inner);
            } else if (Build.VERSION.SDK_INT >= 31 && ready()) {
                c.translate(-gpu.pad,-gpu.pad);
                c.drawRenderNode(gpu.node);
                c.translate(gpu.pad,gpu.pad);
            }
            c.drawBitmap(matte, null, rect, skin);
            drawAmbient(c, 255);
        } finally {
            c.restoreToCount(save);
        }
    }

    @RequiresApi(31)
    private static final class Gpu {
        final RenderNode node = new RenderNode("Lagram Chat Blur");
        int pad;
        float last;
        int lastBlur = -1;
        boolean night;
        void record(int w,int h,float scale,boolean dark,GlassSource src,float x,float y) {
            int blur = LagramConfig.pearlBlur;
            if (scale != last || dark != night || lastBlur != blur) {
                // Android HWUI converts radius to sigma using SkBlurMask.
                float sigma = blur * .15f * scale / 1.5f;
                float radius = Math.max(.01f, (sigma - .5f) / .57735027f);
                pad = (int)Math.ceil(sigma * 3);
                ColorMatrix matrix = new ColorMatrix();
                matrix.setSaturation(dark ? 1.30f : 1.08f);
                ColorMatrixColorFilter filter = new ColorMatrixColorFilter(matrix);
                RenderEffect effect = blur == 0 ? RenderEffect.createColorFilterEffect(filter)
                        : RenderEffect.createColorFilterEffect(filter,
                                RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
                node.setRenderEffect(effect);
                lastBlur = blur;
                last = scale;
                night = dark;
            }
            x -= pad;
            y -= pad;
            node.setPosition(0,0,w+2*pad,h+2*pad);
            Canvas c = node.beginRecording();
            try {
                c.translate(-x,-y);
                src.drawReference(c,x,y,x+node.getWidth(),y+node.getHeight());
            } finally {
                node.endRecording();
            }
        }
    }
}
