package org.telegram.ui.Components.blur3.drawable;

import android.graphics.*;
import android.os.Build;
import androidx.annotation.RequiresApi;
import org.telegram.utils.glass.source.GlassSource;

/** Cached material for separated chat surfaces only. Dimensions are physical pixels. */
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
        canvas.restoreToCount(save);
    }

    private static final int BLUR = 53;
    private static final int ROUNDNESS = 53;
    private final Paint skin = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private Bitmap matte;
    private int w, h;
    private float density;
    private boolean dark;
    private Gpu gpu;

    // Same normalized pixel centres and smoothstep as the 588x1280 canvas.
    static int pixel(int x, int y, int width, int height, boolean night, boolean circle) {
        double r = height * .5;
        double rx = Math.min(width * .5, circle ? r : r * (1 + (ROUNDNESS - 50) * .016));
        double ry = Math.min(r, rx);
        double ny = -Math.max(0, Math.abs(y + .5 - r) - (r - ry)) / ry;
        double nx = Math.max(0, Math.abs(x + .5 - width * .5) - (width * .5 - rx)) / rx;
        double d = Math.max(0, 1 - Math.hypot(nx, ny)), u = -ny;
        double t = Math.min(1, Math.min(x + .5, width - x - .5) / Math.min(width * .5, 2.65 * r));
        double fade = circle ? 1 : t * t * (3 - 2 * t);
        double sky = Math.pow(u, 1.25) * (69 * fade * Math.exp(-d / .031)
                + 15 * (.24 + .76 * fade) * Math.exp(-d / .145));
        if (!night) {
            double shine = Math.min(1, sky / 57);
            double tone = 237 + 5 * u + 14 * shine - 10 * (1 - u) * Math.exp(-d / .13);
            return Color.argb(byteValue(191 + 60 * shine), byteValue(tone), byteValue(tone + 1), byteValue(tone - 1));
        }
        double base = 68.4 - 6.9 * ny - 7.2 * Math.exp(-d / .18) * (1 - u);
        double opacity = .72 + .22 * Math.min(1, sky / 55);
        int tone = (int)Math.round((base + sky - 25 * (1 - opacity)) / opacity);
        return Color.argb((int)Math.round(opacity * 255), tone, tone, tone + 2);
    }

    private static int byteValue(double v) {
        return Math.max(0, Math.min(255, (int)Math.rint(v)));
    }

    private void prepare(Rect bounds, float scale, boolean night, boolean top) {
        if (w == bounds.width() && h == bounds.height() && dark == night && density == scale) return;
        w = bounds.width();
        h = bounds.height();
        dark = night;
        density = scale;
        boolean circle = w <= h + scale * 2 / 1.5f;
        // Keep space for the text when a pin and the player share a tall panel.
        float ry = circle ? h / 2f : Math.min(h / 2f, 26f * scale);
        float rx = Math.min(w / 2f, ry * (circle ? 1 : 1 + (ROUNDNESS - 50) * .016f));
        rect.set(0, 0, w, h);
        clip.rewind();
        clip.addRoundRect(rect, rx, Math.min(ry, rx), Path.Direction.CW);
        // Cap the texture size for expanded multiline fields. Mirror both axes.
        float ratio = Math.min(1f, Math.min(1536f / w, 384f / h));
        int tw = Math.max(1, Math.round(w * ratio)), th = Math.max(1, Math.round(h * ratio));
        int profile = Math.min(th, Math.max(2, Math.round(ry * 2 * ratio)));
        int[] colors = new int[tw * th];
        for (int y = 0; y < (th + 1) / 2; y++) {
            // The straight section has constant coverage beyond both shoulders.
            int limit = Math.min((tw + 1) / 2, (int)Math.ceil(1.325 * profile) + 1);
            for (int x = 0; x < limit; x++) {
                int argb = pixel(x, Math.min(y, (profile - 1) / 2), tw, profile, night, circle);
                colors[y * tw + x] = colors[y * tw + tw - 1 - x] = argb;
            }
            if (tw > 2 * limit) java.util.Arrays.fill(colors, y * tw + limit, (y + 1) * tw - limit, colors[y * tw + limit - 1]);
            System.arraycopy(colors, y * tw, colors, (th - 1 - y) * tw, tw);
        }
        matte = Bitmap.createBitmap(colors, tw, th, Bitmap.Config.ARGB_8888);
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
            c.drawColor(dark ? 0xff100f18 : 0xffbbcfaa);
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
        } finally {
            c.restoreToCount(save);
        }
    }

    @RequiresApi(31)
    private static final class Gpu {
        final RenderNode node = new RenderNode("Lagram Chat Blur");
        int pad;
        float last;
        boolean night;
        void record(int w,int h,float scale,boolean dark,GlassSource src,float x,float y) {
            if (scale != last || dark != night) {
                // Android HWUI converts radius to sigma using SkBlurMask.
                float sigma = BLUR * .15f * scale / 1.5f;
                float radius = Math.max(.01f, (sigma - .5f) / .57735027f);
                pad = (int)Math.ceil(sigma * 3);
                RenderEffect blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP);
                ColorMatrix matrix = new ColorMatrix();
                matrix.setSaturation(dark ? .57f : .92f);
                RenderEffect effect = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(matrix), blur);
                node.setRenderEffect(effect);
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
