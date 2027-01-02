package org.telegram.ui.lagram;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.*;
import static org.telegram.ui.lagram.SendMotion.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LagramSendRenderingTest {
    // Compare the horizontal ink projection against TextView's layout. A wave may
    // move ink vertically, but it must never reverse letters or shift them sideways.
    @Test public void waveMaintainsGlyphOrderAndMatchesFinalLayout() {
        String text = "Hola";
        for (int style : new int[]{WAVE,CASCADE,KEYS}) for (int color : new int[]{Color.WHITE, Color.BLACK}) {
            TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            ink.setColor(color);
            ink.setTextSize(32);
            Layout layout = StaticLayout.Builder.obtain(text,0,text.length(),ink,240).build();
            float[] positions = new float[text.length()];
            for (int i=0; i<text.length(); i++) positions[i]=layout.getPrimaryHorizontal(i);
            Bitmap target = Bitmap.createBitmap(240,120,Bitmap.Config.ARGB_8888);
            Canvas targetCanvas = new Canvas(target);
            targetCanvas.translate(0,60);
            layout.draw(targetCanvas);
            int[] reference = projection(target);
            assertTrue(java.util.Arrays.stream(reference).sum()>0);
            Bitmap frame = Bitmap.createBitmap(240,120,Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(frame);
            canvas.translate(0,60);
            for (int i=0;i<=24;i++) {
                frame.eraseColor(Color.TRANSPARENT);
                SendFlight.drawLetters(canvas,layout,text,positions,i/24f,46,style);
                if (i==0 || i==24) assertTrue(frame.sameAs(target));
                if (i==12) assertFalse(frame.sameAs(target));
                int[] drawn = projection(frame);
                for (int x=0;x<drawn.length;x++) {
                    assertEquals("ink at x="+x,reference[x],drawn[x],1);
                }
            }
        }
    }

    private int[] projection(Bitmap bitmap) {
        int[] pixels = new int[bitmap.getWidth()*bitmap.getHeight()];
        int[] columns = new int[bitmap.getWidth()];
        bitmap.getPixels(pixels,0,columns.length,0,0,columns.length,bitmap.getHeight());
        for (int i=0;i<pixels.length;i++) if (Color.alpha(pixels[i])>128) columns[i%columns.length]++;
        return columns;
    }

    @Test public void allNewEffectsReleaseCanvasAndLandExactly() {
        Bitmap frame=Bitmap.createBitmap(400,240,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(frame);
        c.translate(230,115);
        android.graphics.Matrix start = c.getMatrix();
        int saves=c.getSaveCount();
        for(boolean night : new boolean[]{false,true}) {
            for(int style=GLIDER;style<=STARS;style++) {
                SendEffects fx=new SendEffects(style,night);
                for(float distance:new float[]{-154,0,42}) {
                    for(int i=0;i<=60;i++) {
                        float p=i/60f;
                        frame.eraseColor(Color.TRANSPARENT);
                        fx.draw(c,p,distance,53,130);
                        assertEquals(saves,c.getSaveCount());
                        assertEquals(start,c.getMatrix());
                        assertTrue(fx.ink>=0 && fx.ink<=1 && fx.opacity>=0 && fx.opacity<=1);
                        assertTrue(fx.scaleX>0 && fx.scaleY>0);
                        assertTrue(Math.abs(fx.mx)<240 && Math.abs(fx.my)<160);
                        if(i==0 || i==60) {
                            assertEquals(distance*(1-p),fx.mx,0);
                            assertEquals(53*(1-p),fx.my,0);
                            assertEquals(1,fx.ink,0);
                            assertEquals(p,fx.opacity,0);
                            assertEquals(0,java.util.Arrays.stream(projection(frame)).sum());
                        }
                    }
                }
            }
        }
    }

    @Test public void rapidPreviewSwitchLeavesNoPreviousEffectOnCanvas() {
        Bitmap frame=Bitmap.createBitmap(360,200,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(frame);
        canvas.translate(210,95);
        Bitmap blank=frame.copy(frame.getConfig(),false);
        for (int style=GLIDER; style<=STARS; style++) {
            SendEffects fx=new SendEffects(style,true);
            fx.draw(canvas,.54f,-130,54,116);
            for (float p : new float[]{0,1}) {
                frame.eraseColor(Color.TRANSPARENT);
                fx.draw(canvas,p,-130,54,116);
                assertTrue(frame.sameAs(blank));
                assertEquals(1,fx.scaleX,0);
                assertEquals(1,fx.scaleY,0);
                assertEquals(1,fx.reveal,0);
            }
            fx.draw(canvas,landing(.999f),-130,54,116);
            assertEquals(0,fx.mx,.02f);
            assertEquals(0,fx.my,.02f);
        }
    }

    @Test public void portalUsesActualTextBoundsAndKeepsOuterGlyphs() {
        TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(36);
        paint.setTextSkewX(-.3f);
        String text="¡Ágil!";
        for (Layout.Alignment alignment : new Layout.Alignment[]{Layout.Alignment.ALIGN_NORMAL,Layout.Alignment.ALIGN_CENTER}) {
            Layout layout=StaticLayout.Builder.obtain(text,0,text.length(),paint,240).setAlignment(alignment).build();
            Bitmap frame=Bitmap.createBitmap(320,120,Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(frame);
            c.translate(40,30);
            layout.draw(c);
            int[] ref=projection(frame);
            assertTrue(java.util.Arrays.stream(ref).sum()>0);
            for (float phase:new float[]{.2f,.8f}) {
                frame.eraseColor(Color.TRANSPARENT);
                int save=c.save();
                SendFlight.clipPortal(c,layout,phase,.5f);
                layout.draw(c);
                c.restoreToCount(save);
                int[] actual=projection(frame);
                float middle=40+(layout.getLineLeft(0)+layout.getLineRight(0))/2;
                for(int x=0;x<ref.length;x++) {
                    if(Math.abs(x-middle)<2) continue;
                    boolean visible=phase<.5f ? x<middle : x>middle;
                    assertEquals(visible?ref[x]:0,actual[x]);
                }
            }
        }
    }

    @Test public void timeNeverFloatsAheadOfFoldingBubble() {
        Canvas canvas=new Canvas(Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888));
        for (int style=PLANE;style<=STARS;style++) {
            if ((ALL & (1<<style))==0) continue;
            SendEffects effect=style>=GLIDER?new SendEffects(style,false):null;
            float last=0;
            for(int i=0;i<=120;i++) {
                float p=landing(i/120f);
                float opacity=body(style,p);
                if(effect!=null) {
                    effect.draw(canvas,p,-160,70,105);
                    opacity=effect.opacity;
                }
                float a=SendFlight.timeOpacity(p,opacity);
                assertTrue(a>=last && a<=opacity);
                if(p<=.76f) assertEquals(0,a,0);
                last=a;
            }
            assertEquals(1,last,0);
        }
    }
}
