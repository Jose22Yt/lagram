package org.telegram.ui.Components.blur3.drawable;

import android.graphics.*;
import android.os.Build;
import org.telegram.ui.ActionBar.Theme;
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
        drawSkin(canvas, alpha);
        canvas.restoreToCount(save);
    }

    private PearlAmbient palette;
    private Theme.ResourcesProvider provider;
    private int backgroundHint;

    void setTheme(Theme.ResourcesProvider provider, int hint) {
        this.provider = provider;
        backgroundHint = hint;
    }

    private void drawSkin(Canvas canvas, int alpha) {
        skin.setShader(palette.surface(0f, 0, 0, w, h));
        skin.setAlpha(Math.round(alpha * (dark ? .68f : .72f)));
        canvas.drawRect(rect, skin);
    }

    private final Paint skin = new Paint(Paint.DITHER_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private int w, h;
    private float density;
    private boolean dark;
    private float cardRadius = -1f;
    private float preparedCardRadius = -1f;

    // Tall menus may be narrower than their height. Never turn a menu into an oval.
    public void setCardRadius(float radius) {
        if (cardRadius != radius) {
            cardRadius = radius;
            w = -1;
        }
    }
    private final float[] corners = new float[8];
    private boolean asymmetric;

    void setShape(float radius, float[] radii) {
        setCardRadius(radius);
        boolean different = radii[0] != radii[2] || radii[0] != radii[4] || radii[0] != radii[6];
        if (different != asymmetric || (different && !java.util.Arrays.equals(corners, radii))) {
            asymmetric = different;
            System.arraycopy(radii, 0, corners, 0, 8);
            w = -1;
        }
    }

    private Gpu gpu;

    private void prepare(Rect bounds, float scale, boolean night, boolean top) {
        palette = PearlAmbient.resolve(provider, night, backgroundHint);
        if (w == bounds.width() && h == bounds.height() && dark == night && density == scale && preparedCardRadius == cardRadius) return;
        w = bounds.width();
        h = bounds.height();
        dark = night;
        density = scale;
        preparedCardRadius = cardRadius;
        // Controls are true capsules at every density. Cards and tall panels opt into a smaller radius.
        float radius = Math.min(w, h) * .5f;
        if (cardRadius > 0) radius = Math.min(radius, cardRadius);
        // A standalone matte with no explicit role can be a two-row pin/player panel.
        if (cardRadius < 0 && Math.abs(w - h) > scale * 2) radius = Math.min(radius, 26f * scale);
        rect.set(0, 0, w, h);
        clip.rewind();
        if (asymmetric) clip.addRoundRect(rect, corners, Path.Direction.CW);
        else clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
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
            c.drawColor(palette.card);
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
            drawSkin(c, 255);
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
