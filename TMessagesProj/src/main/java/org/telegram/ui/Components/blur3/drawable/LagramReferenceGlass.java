package org.telegram.ui.Components.blur3.drawable;

import android.graphics.*;


/** Cached lighting for search, chat and floating controls. Dimensions are physical pixels. */
final class LagramReferenceGlass {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int w, h, tint;
    private float density;
    private boolean dark, header;
    private float lastRadius;
    private final Paint veil = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint backdrop = new Paint();

    private void prepare(Rect bounds, float scale, boolean night, boolean top, float cap) {
        if (w == bounds.width() && h == bounds.height() && dark == night && density == scale && header == top && lastRadius == cap) return;
        lastRadius = cap;
        w = bounds.width();
        h = bounds.height();
        dark = night;
        header = top;
        density = scale;
        rect.set(0,0,w,h);
        float opacity = header ? .56f : .83f;
        tint = (Math.round(255 * (dark ? opacity : .42f * opacity + .11f)) << 24)
                | (dark ? 0x292929 : 0xf7f9f1);
        fill.setShader(new LinearGradient(0,0,0,h,
                dark ? new int[]{0x1bffffff,0x09ffffff,0x00ffffff,0x01ffffff,0x09ffffff,0x19ffffff}
                     : new int[]{0x67ffffff,0x22ffffff,0x00ffffff,0x00ffffff,0x25ffffff,0x59ffffff},
                dark ? new float[]{0,.05f,.18f,.85f,.96f,1} : new float[]{0,.055f,.21f,.78f,.95f,1},
                Shader.TileMode.CLAMP));
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth((dark ? 1.24f : 1.1f) * scale / 1.5f);
        edge.setShader(new LinearGradient(0,0,0,h,
                dark ? new int[]{0x26ffffff,0x10ffffff,0x06ffffff,0x0dffffff,0x29ffffff}
                     : new int[]{0xadffffff,0x29ffffff,0x1a3a4634,0x20354533,0x20ffffff,0x96ffffff},
                dark ? new float[]{0,.1f,.5f,.88f,1} : new float[]{0,.12f,.35f,.6f,.89f,1},
                Shader.TileMode.CLAMP));
        float inset = edge.getStrokeWidth()/2f;
        rect.inset(inset,inset);
    }

    LagramReferenceGlass() {
        ColorMatrix matrix = new ColorMatrix();
        matrix.setSaturation(1.55f);
        ColorMatrix gain = new ColorMatrix();
        gain.setScale(1.08f,1.08f,1.08f,1f);
        matrix.postConcat(gain);
        backdrop.setColorFilter(new ColorMatrixColorFilter(matrix));
    }

    // Color grade only the shared frosted pixels. Text and icons are drawn later.
    int begin(Canvas c, RectF body, boolean night) {
        return night ? -1 : c.saveLayer(body, backdrop);
    }

    void draw(Canvas c, Rect b, float cap, float scale, boolean night, boolean top, int alpha) {
        if (alpha <= 0 || b.isEmpty()) return;
        prepare(b,scale,night,top,cap);
        int save = c.save();
        c.translate(b.left,b.top);
        veil.setColor(tint);
        veil.setAlpha(Math.round(Color.alpha(tint) * (alpha / 255f)));
        float r = Math.min(Math.min(w,h)/2f,cap);
        c.drawRoundRect(0,0,w,h,r,r,veil);
        fill.setAlpha(alpha);
        edge.setAlpha(alpha);
        c.drawRoundRect(0,0,w,h,r,r,fill);
        float inner = Math.max(0f,r-edge.getStrokeWidth()*.5f);
        c.drawRoundRect(rect,inner,inner,edge);
        c.restoreToCount(save);
    }
}
