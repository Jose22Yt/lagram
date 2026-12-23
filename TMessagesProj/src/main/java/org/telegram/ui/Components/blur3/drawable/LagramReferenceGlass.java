package org.telegram.ui.Components.blur3.drawable;

import android.graphics.*;
import static org.telegram.ui.Components.blur3.drawable.Studio06.*;
import android.os.Build;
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
        canvas.restoreToCount(save);
    }

    private int[] settings;
    private boolean original;
    public void setOriginal(boolean value) { original=value; }
    private final Paint skin = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private Bitmap matte;

    int textureBytes() {
        return matte == null ? 0 : matte.getByteCount();
    }
    private int w, h;
    private float density;
    private boolean dark;
    private float cardRadius;

    // Tall menus may be narrower than their height. Never turn a menu into an oval.
    void setCardRadius(float radius) {
        if (cardRadius != radius) {
            cardRadius = radius;
            w = -1;
        }
    }
    private Gpu gpu;

    private void prepare(Rect bounds, float scale, boolean night, boolean top) {
        int width=bounds.width(), height=bounds.height();
        boolean circle=cardRadius==0 && Math.abs(width-height)<=scale*2/1.5f;
        int[] next=Studio06.read(night,circle,original);
        if(w==width && h==height && dark==night && density==scale && next==settings) return;
        w=width; h=height; dark=night; density=scale;
        boolean sameMatte=matte!=null && next!=settings && settings!=null
                && matteWidth==w && matteHeight==h && matteDensity==scale && matteDark==night
                && matteCardRadius==cardRadius;
        if(sameMatte) for(int i=0;i<next.length;i++) {
            if(i!=BLUR && i!=SAT && settings[i]!=next[i]) {sameMatte=false;break;}
        }
        settings=next;
        if(sameMatte)return;
        matteWidth=w; matteHeight=h; matteDensity=scale; matteDark=night; matteCardRadius=cardRadius;
        double limit=cardRadius>0?cardRadius:26.0*scale;
        double cap=circle?h*.5:Math.min(h*.5,limit);
        double rx=Math.min(w*.5,cap*(circle?1:1+(settings[ROUND]-50)*.016));
        double ry=Math.min(cap,rx);
        rect.set(0,0,w,h);
        clip.rewind();
        if(circle || settings[CURVE]==100) {
            clip.addRoundRect(rect,(float)rx,(float)ry,Path.Direction.CW);
        } else {
            double exp=2/(2+(100-settings[CURVE])*.024);
            for(int j=0;j<4;j++)for(int i=0;i<=48;i++) {
                double a=i*Math.PI/96;
                double cs=Math.pow(Math.cos(a),exp),sn=Math.pow(Math.sin(a),exp);
                double x=j==0?w-rx+rx*cs:j==1?rx-rx*sn:j==2?rx-rx*cs:w-rx+rx*sn;
                double y=j==0?h-ry+ry*sn:j==1?h-ry+ry*cs:j==2?ry-ry*sn:ry-ry*cs;
                if(i==0 && j==0)clip.moveTo((float)x,(float)y);
                else clip.lineTo((float)x,(float)y);
            }
            clip.close();
        }
        float ratio=Math.min(1f,Math.min(1536f/w,384f/h));
        int tw=Math.max(1,Math.round(w*ratio)),th=Math.max(1,Math.round(h*ratio));
        StudioMatte texture=new StudioMatte(tw,th,rx*tw/w,ry*th/h,night,circle,settings);
        matte=Bitmap.createBitmap(texture.render(),tw,th,Bitmap.Config.ARGB_8888);
    }
    private int matteWidth,matteHeight;
    private float matteDensity,matteCardRadius;
    private boolean matteDark;

    /** Preview and production use the same source crop, shader and clipping path. */
    public void preview(Canvas canvas, Rect box,float scale,boolean night,GlassSource source) {
        if(box.isEmpty())return;
        boolean live=Build.VERSION.SDK_INT>=31 && canvas.isHardwareAccelerated();
        if(live)record(box,scale,night,false,source,0,0);
        draw(canvas,box,scale,night,false,live?null:source,0,0,255);
    }

    @RequiresApi(31)
    void record(Rect b, float scale, boolean night, boolean top, GlassSource source, float dx, float dy) {
        prepare(b,scale,night,top);
        if (gpu == null) gpu = new Gpu();
        gpu.record(w,h,scale,settings[BLUR],settings[SAT],source,b.left+dx,b.top+dy);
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
                    : (dark ? 0xff100f18 : 0xffbbcfaa));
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
        int blurLevel=-1, saturation=-1;
        void record(int w,int h,float scale,int level,int sat,GlassSource src,float x,float y) {
            if (scale != last || blurLevel != level || saturation != sat) {
                // Android HWUI converts radius to sigma using SkBlurMask.
                float sigma = level * .15f * scale / 1.5f;
                float radius = Math.max(.01f, (sigma - .5f) / .57735027f);
                pad = (int)Math.ceil(sigma * 3);
                RenderEffect blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP);
                ColorMatrix matrix = new ColorMatrix();
                matrix.setSaturation(sat/100f);
                RenderEffect effect = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(matrix), blur);
                node.setRenderEffect(level==0 ? RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(matrix)) : effect);
                last = scale;
                blurLevel=level; saturation=sat;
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
