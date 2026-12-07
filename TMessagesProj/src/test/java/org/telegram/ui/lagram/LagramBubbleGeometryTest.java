package org.telegram.ui.lagram;
import org.telegram.ui.ActionBar.LagramBubbleGeometry;
import org.telegram.ui.ActionBar.MessageDrawable;
import android.graphics.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LagramBubbleGeometryTest {
 private final LagramBubbleGeometry geometry = new LagramBubbleGeometry();
 private static Bitmap bitmap(float d) { return Bitmap.createBitmap((int)Math.ceil(43*d),(int)Math.ceil(37*d),Bitmap.Config.ARGB_8888); }
 private Bitmap actual(float d, boolean out, boolean top, boolean bottom) {
  Bitmap b=bitmap(d); Path p=new Path();
  geometry.build(p,2*d,2*d,41*d,35*d,16*d,8*d,d,out,top,bottom,true,false);
  Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.WHITE);new Canvas(b).drawPath(p,paint);return b;
 }
 // Direct drawing translation of the upstream source formContext, independent of Path.op.
 private Bitmap oracle(float d, boolean out, boolean mergedTop, boolean mergedBottom) {
  Bitmap b=bitmap(d);Canvas c=new Canvas(b);c.scale(d,d);
  if(!out) c.scale(-1,1,21.5f,0);
  c.translate(2,2);c.clipRect(0,0,39,33);
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(Color.WHITE);
  Path body=new Path();float n=8,r=16;
  body.addRoundRect(new RectF(0,0,33,33),new float[]{r,r,mergedTop?n:r,mergedTop?n:r,mergedBottom?n:r,mergedBottom?n:r,r,r},Path.Direction.CW);c.drawPath(body,p);
  if(!mergedBottom){
   Path tail=new Path();tail.moveTo(24,24.5f);tail.quadTo(24,33,37.5f,33);tail.quadTo(51,33,51,24.5f);tail.close();c.drawPath(tail,p);
   c.drawRect(16.5f,16,33,25,p);
   p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));c.drawOval(new RectF(33,14,56,35),p);
  }return b;
 }
 @Test public void matchesUpstreamTailAndFourNeighborMasksAcrossDensities() {
  for(float d:new float[]{1,1.5f,2,3,4})for(boolean out:new boolean[]{false,true})for(int neighbors=0;neighbors<4;neighbors++){
   Bitmap a=actual(d,out,(neighbors&1)!=0,(neighbors&2)!=0),b=oracle(d,out,(neighbors&1)!=0,(neighbors&2)!=0);
   int bad=0;for(int y=0;y<a.getHeight();y++)for(int x=0;x<a.getWidth();x++)if(Math.abs(Color.alpha(a.getPixel(x,y))-Color.alpha(b.getPixel(x,y)))>64)bad++;
   assertTrue("d="+d+" out="+out+" neighbors="+neighbors+" different="+bad,bad<=Math.ceil(d*4));a.recycle();b.recycle();
  }
 }
 @Test public void incomingAndOutgoingAreMirrors() {
  for(int neighbors=0;neighbors<4;neighbors++){
   Bitmap a=actual(2,true,(neighbors&1)!=0,(neighbors&2)!=0),b=actual(2,false,(neighbors&1)!=0,(neighbors&2)!=0);
   int bad=0;for(int y=0;y<a.getHeight();y++)for(int x=0;x<a.getWidth();x++)if(Math.abs(Color.alpha(a.getPixel(x,y))-Color.alpha(b.getPixel(a.getWidth()-x-1,y)))>32)bad++;
   assertTrue("mirrored pixels="+bad,bad<12);a.recycle();b.recycle();
  }
 }
 @Test public void emptyAndTinyBoundsRemainFiniteAndClipped() {
  Path p=new Path();geometry.build(p,0,0,0,0,16,8,1,true,false,false,true,false);assertTrue(p.isEmpty());
  for(float d:new float[]{1,1.5f,3})for(float size:new float[]{1,5,20,100})for(boolean out:new boolean[]{true,false}){
   geometry.build(p,0,0,size*d,size*d,16*d,8*d,d,out,false,false,true,false);RectF r=new RectF();p.computeBounds(r,true);
   assertTrue(r.toString(),r.left>=-.01f&&r.top>=-.01f&&r.right<=size*d+.01f&&r.bottom<=size*d+.01f);
  }
 }
 @Test public void mediaAndKeyboardRowsDoNotGrowTails() {
  for(boolean out:new boolean[]{true,false}){
   Path p=new Path();geometry.build(p,0,0,100,40,16,8,1,out,false,false,false,false);
   RectF r=new RectF();p.computeBounds(r,true);assertEquals(100,r.width(),0f);assertEquals(40,r.height(),0f);
   geometry.build(p,0,0,100,40,16,8,1,out,false,false,true,true);
   Region region=new Region();region.setPath(p,new Region(0,0,100,40));
   assertFalse(region.contains(out?99:0,39));
  }
 }
 @Test public void sharedCacheInvalidatesForRunDirectionRadiusAndKeyboardChanges() throws Exception {
  var cache=new MessageDrawable.PathDrawParams();Rect b=new Rect(0,0,200,80);
  assertTrue(invalidate(cache, b,true,true,32,16,0,true,false,false,false));
  assertFalse(invalidate(cache, b,true,true,32,16,0,true,false,false,false));
  assertTrue(invalidate(cache, b,true,true,32,16,0,true,true,false,false));
  assertTrue(invalidate(cache, b,true,true,32,16,0,false,true,false,false));
  assertTrue(invalidate(cache, b,true,true,30,16,0,false,true,false,false));
  assertTrue(invalidate(cache, b,true,true,30,16,0,false,true,false,true));
  assertTrue(invalidate(cache, b,true,true,30,16,1,false,true,false,true));
  assertFalse(invalidate(cache, b,true,true,30,16,1,false,true,false,true));
 }
 private boolean invalidate(MessageDrawable.PathDrawParams cache, Rect bounds, boolean bottom, boolean top,
                            int radius, int nearRadius, int type, boolean out, boolean topNear,
                            boolean bottomNear, boolean buttonsBottom) throws Exception {
  var method=MessageDrawable.PathDrawParams.class.getDeclaredMethod("invalidatePath",Rect.class,
      boolean.class,boolean.class,int.class,int.class,int.class,boolean.class,boolean.class,boolean.class,boolean.class);
  method.setAccessible(true);
  return (Boolean)method.invoke(cache,bounds,bottom,top,radius,nearRadius,type,out,topNear,bottomNear,buttonsBottom);
 }

 @Test public void groupedCornersNeverExceedTheSelectedRadius() {
  for(float density:new float[]{1,1.5f,2.625f,3})for(float radius:new float[]{0,1,2,4,7,8,12,17})for(boolean out:new boolean[]{false,true}) {
   Path actual=new Path();geometry.build(actual,0,0,100*density,50*density,radius*density,8*density,density,out,true,true,false,false);
   float far=radius*density,near=Math.min(radius,8)*density;
   Path expected=new Path();expected.addRoundRect(new RectF(0,0,100*density,50*density),new float[]{far,far,near,near,near,near,far,far},Path.Direction.CW);
   if(!out){Matrix mirror=new Matrix();mirror.setScale(-1,1,50*density,0);expected.transform(mirror);}
   expected.op(actual,Path.Op.XOR);
   assertTrue("radius="+radius+" density="+density+" out="+out,expected.isEmpty());
  }
 }

 @Test public void glassRimsLeaveTheCompactGapClearAndRestoreCanvasState() {
  for(float density:new float[]{1,1.5f,2,2.625f,3,4}) {
   Bitmap bitmap=Bitmap.createBitmap((int)Math.ceil(100*density),(int)Math.ceil(75*density),Bitmap.Config.ARGB_8888);
   try {
    Canvas canvas=new Canvas(bitmap);int saveCount=canvas.getSaveCount();
    Paint rim=new Paint(Paint.ANTI_ALIAS_FLAG);rim.setColor(Color.WHITE);rim.setStyle(Paint.Style.STROKE);rim.setStrokeWidth(2.5f*density);
    for(float top:new float[]{4,35}) {
     Path path=new Path();geometry.build(path,4*density,top*density,96*density,(top+30)*density,16*density,8*density,density,true,true,true,false,false);
     LagramBubbleGeometry.drawInnerStroke(canvas,path,rim);
    }
    assertEquals(saveCount,canvas.getSaveCount());
    assertEquals("Glass rim bridges gap at density "+density,0,Color.alpha(bitmap.getPixel((int)(50*density),(int)(34.5f*density))));
    Paint after=new Paint();after.setColor(Color.RED);canvas.drawRect(0,0,2*density,2*density,after);
    assertEquals("Bubble clipping leaked into later drawing",Color.RED,bitmap.getPixel(0,0));
   }finally{bitmap.recycle();}
  }
 }

}
