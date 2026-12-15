package org.telegram.ui.Components.blur3.drawable;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import java.io.IOException;
import java.io.InputStream;

/** Material V4. Draw on the UI thread after Lagram's frosted background, before content. */
public final class PearlV4 {
    public static final int CONTROL=1, FIELD=2, CLIP=3, MIC=4, STICKER=5;
    private static final String[] NAMES={"circle","pill","header","clip","mic","sticker"};
    private static final Bitmap[] CACHE=new Bitmap[12];
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect src=new Rect();
    private final RectF dst=new RectF();
    private final int[] x=new int[4], y=new int[4], sx=new int[4], sy=new int[4];

    private static synchronized Bitmap texture(AssetManager assets,int index,boolean night) {
        int key=index+(night?6:0);
        if(CACHE[key]==null) {
            String path="lagram_v4/"+(night?"night_":"day_")+NAMES[index]+".png";
            try(InputStream stream=assets.open(path)) {
                CACHE[key]=BitmapFactory.decodeStream(stream);
                if(CACHE[key]==null) throw new IllegalStateException(path);
            } catch(IOException e) {
                throw new IllegalStateException("Missing asset: "+path,e);
            }
        }
        return CACHE[key];
    }

    public void icon(AssetManager assets,Canvas c,int type,boolean dark,int w,int h) {
        if(type<CLIP || type>STICKER) throw new IllegalArgumentException();
        float half=Math.min(w,h)*.5f*(type==STICKER?65f/125f:1f);
        dst.set(w*.5f-half,h*.5f-half,w*.5f+half,h*.5f+half);
        paint.setAlpha(255);
        c.drawBitmap(texture(assets,type,dark),null,dst,paint);
    }

    public void draw(AssetManager assets,Canvas canvas,RectF body,float radius,
                     int role,boolean night,int alpha) {
        if(body.isEmpty() || alpha<=0 || role==0)return;
        int id=role==FIELD?1:(body.width()<=body.height()*1.05f?0:2);
        drawTexture(canvas,texture(assets,id,night),body,radius,night,alpha);
    }

    // Preserve the two curved ends. Stretch only the flat runs on wider screens
    // and the middle band when the editor grows to accommodate several lines.
    void drawTexture(Canvas canvas,Bitmap bitmap,RectF body,float radius,boolean night,int alpha) {
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        int l=Math.round(body.left),t=Math.round(body.top);
        int r=Math.round(body.right),b=Math.round(body.bottom);
        int small=Math.min(r-l,b-t);
        if(small<1 || alpha<=0)return;
        int cap=Math.min(small/2,Math.round(radius>0?radius:small*.5f));
        if(night) {
            paint.setColor(0xff000000);
            paint.setAlpha(Math.round(alpha*.54f));
            canvas.drawRoundRect(body,cap,cap,paint);
        }
        paint.setAlpha(alpha);
        if(w==h || cap<1 || (Math.abs((r-l)*h-(b-t)*w)<=h && Math.abs(2*cap-(b-t))<=1)) {
            canvas.drawBitmap(bitmap,null,body,paint);
            return;
        }
        x[0]=l; x[1]=l+cap; x[2]=r-cap; x[3]=r;
        y[0]=t; y[1]=t+cap; y[2]=b-cap; y[3]=b;
        sx[0]=0; sx[1]=h/2; sx[2]=w-h/2; sx[3]=w;
        sy[0]=0; sy[1]=h/2-1; sy[2]=h/2+1; sy[3]=h;
        for(int j=0;j<3;j++) for(int i=0;i<3;i++) {
            if(x[i]>=x[i+1] || y[j]>=y[j+1])continue;
            src.set(sx[i],sy[j],sx[i+1],sy[j+1]);
            dst.set(x[i],y[j],x[i+1],y[j+1]);
            canvas.drawBitmap(bitmap,src,dst,paint);
        }
    }
}
