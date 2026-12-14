package org.telegram.ui.Components.blur3.drawable;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/** One cached optical layer per attached drawable. Never reads the chat framebuffer. */
final class GlassLabLayer {
    private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF dst=new RectF();
    private Bitmap bitmap;
    private int width,height,kind,pad;
    private float density,radius;
    private boolean dark, gpu;

    void draw(Canvas canvas, RectF rect, float corner, float dpi, int role, boolean night, int alpha, boolean live) {
        int w=Math.round(rect.width()),h=Math.round(rect.height());
        if(alpha<=0 || w<=0 || h<=0 || dpi<=0)return;
        if(corner<=0 || w>8192 || h>8192 || (long)w*h>4000000L || dpi>24) {
            paint.setColor(night?0xd1272727:0x66ffffff);
            paint.setAlpha(Math.round(paint.getAlpha()*alpha/255f));
            canvas.drawRoundRect(rect,Math.max(0,corner),Math.max(0,corner),paint);
            return;
        }
        double scale=dpi/3.0;
        if(gpu!=live || bitmap==null || w!=width || h!=height || radius!=corner || kind!=role || dark!=night || density!=dpi) {
            pad=GlassLabPixels.padding(scale);
            int[] data=GlassLabPixels.render(w,h,corner,scale,role,night,live);
            gpu=live;
            bitmap=Bitmap.createBitmap(data,w+2*pad,h+2*pad,Bitmap.Config.ARGB_8888);
            width=w;height=h;radius=corner;kind=role;dark=night;density=dpi;
        }
        dst.set(rect);dst.inset(-pad,-pad);
        paint.setAlpha(alpha);
        canvas.drawBitmap(bitmap,null,dst,paint);
    }
}
