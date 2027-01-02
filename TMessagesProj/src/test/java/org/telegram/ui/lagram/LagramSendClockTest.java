package org.telegram.ui.lagram;

import android.animation.ValueAnimator;
import android.provider.Settings;
import android.content.ContentResolver;
import org.robolectric.RuntimeEnvironment;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.telegram.ui.Components.blur3.drawable.LagramMotion.FrameClock;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35)
public class LagramSendClockTest {
    @Test public void elapsedTimeIgnoresAnimatorScaleAndCancellationIsFinal() throws Exception {
        java.lang.reflect.Method setScale = ValueAnimator.class.getDeclaredMethod("setDurationScale", float.class);
        ContentResolver resolver = RuntimeEnvironment.getApplication().getContentResolver();
        String[] keys = {Settings.Global.WINDOW_ANIMATION_SCALE, Settings.Global.TRANSITION_ANIMATION_SCALE,
                Settings.Global.ANIMATOR_DURATION_SCALE};
        String[] previous = new String[keys.length];
        for (int i=0; i<keys.length; i++) previous[i]=Settings.Global.getString(resolver,keys[i]);
        float original = ValueAnimator.getDurationScale();
        try {
            for (float scale : new float[]{0,.5f,1,10}) {
                for (String key : keys) {
                    Settings.Global.putFloat(resolver,key,scale);
                    assertEquals(scale,Settings.Global.getFloat(resolver,key),0);
                }
                setScale.invoke(null, scale);
                assertEquals(scale,ValueAnimator.getDurationScale(),0);
                for (int style=SendMotion.PLANE; style<=SendMotion.STARS; style++) {
                    if (style == SendMotion.OFF) continue;
                    int ms = SendMotion.duration(style);
                    float[] p={-1};
                    int[] ends={0};
                    FrameClock.Listener listener=new FrameClock.Listener() {
                        public void onUpdate(float value) { p[0]=value; }
                        public void onEnd(boolean cancelled) { ends[0]++; }
                    };
                    FrameClock clock=new FrameClock(ms,listener);
                    clock.start();
                    clock.doFrame(1000);
                    clock.doFrame(1000+ms*500000L);
                    assertEquals(.5f,p[0],0);
                    clock.doFrame(1000+ms*1000000L);
                    assertEquals(1,p[0],0);
                    clock.cancel();
                    assertEquals(1,ends[0]);
                    clock=new FrameClock(ms,listener);
                    clock.start();
                    clock.doFrame(1000);
                    clock.cancel();
                    clock.cancel();
                    clock.doFrame(1000000000L);
                    assertEquals(0,p[0],0);
                    assertEquals(2,ends[0]);
                }
            }
        } finally {
            for (int i=0; i<keys.length; i++) Settings.Global.putString(resolver,keys[i],previous[i]);
            setScale.invoke(null, original);
        }
    }

    @Test public void rapidReplacementDuringCallbackAndDroppedFrames() {
        for (int hz : new int[]{60,90,120,144}) {
            for (int style=SendMotion.PLANE;style<=SendMotion.STARS;style++) {
                if (style==SendMotion.OFF) continue;
                int ms=SendMotion.duration(style);
                long tick=1000000000L/hz;
                FrameClock[] pair=new FrameClock[2];
                int[] ends={0,0};
                float[] current={-1};
                pair[1]=new FrameClock(ms,new FrameClock.Listener(){
                    public void onUpdate(float p) { assertTrue(p>=current[0]); current[0]=p; }
                    public void onEnd(boolean cancelled) { assertFalse(cancelled); ends[1]++; }
                });
                pair[0]=new FrameClock(ms,new FrameClock.Listener(){
                    public void onUpdate(float p) { if (p>0) pair[0].cancel(); }
                    public void onEnd(boolean cancelled) {
                        assertTrue(cancelled);
                        ends[0]++;
                        pair[1].start();
                    }
                });
                pair[0].start();
                pair[0].doFrame(tick);
                pair[0].doFrame(2*tick);
                pair[0].doFrame(3*tick);
                pair[1].doFrame(3*tick);
                pair[1].doFrame(8*tick);
                assertEquals(5*tick/(ms*1000000f),current[0],.00001f);
                pair[1].doFrame(3000000000L);
                pair[1].cancel();
                assertEquals(1,current[0],0);
                assertArrayEquals(new int[]{1,1},ends);
            }
        }
    }
}
