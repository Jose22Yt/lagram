package org.telegram.ui.lagram;

import org.junit.Test;
import static org.junit.Assert.*;
import static org.telegram.ui.lagram.SendMotion.*;

public class LagramSendMotionTest {
    @Test public void automaticCyclesOnlyOnAcceptedSends() {
        SendMotion a = new SendMotion(), preview = new SendMotion();
        for (int n = 0; n < 1000; n++) {
            assertEquals(n%18 < 3 ? PLANE+n%18 : GLIDER+n%18-3, a.take(AUTO));
            for (int style = PLANE; style <= STARS; style++) assertEquals(style,a.take(style));
        }
        assertEquals(PLANE, preview.take(AUTO));
    }

    @Test public void referenceTimingAndMidpoints() {
        assertArrayEquals(new int[]{420,380,300,320,0},
                new int[]{duration(PLANE),duration(WAVE),duration(TRAIL),duration(ORIGINAL),duration(OFF)});
        assertEquals(1,jet(.5f),.0001f);
        assertEquals(.25f,x(TRAIL,.5f),.0001f);
        assertEquals(.75f,y(TRAIL,.5f),.0001f);
        assertTrue(letter(.5f,0,4) > letter(.5f,3,4));
        assertEquals(0,body(WAVE,.55f),0);
        assertEquals(0,body(PLANE,.65f),0);
    }

    @Test public void endpointsAndContinuity() {
        for (int style=PLANE;style<=TRAIL;style++) {
            float lastX=0,lastY=0;
            for (int i=0;i<=1000;i++) {
                float p=i/1000f;
                assertTrue(x(style,p)>=lastX && y(style,p)>=lastY);
                lastX=x(style,p);
                lastY=y(style,p);
                assertTrue(jet(p)>=0 && jet(p)<=1);
            }
            for (float p : new float[]{0,1}) {
                assertEquals(p, x(style,p),0);
                assertEquals(p, y(style,p),0);
                assertEquals(p, body(style,p),0);
                assertEquals(0, jet(p),0);
                for (int n=1;n<=48;n++)
                    for(int k=0;k<n;k++) assertEquals(p,letter(p,k,n),.00001f);
            }
        }
    }

    @Test public void trailFollowsShortAndLongSendsWithoutLeadingTheBubble() {
        for (float distance : new float[]{-160,-5,0,5,160}) {
            for (int i=0;i<=100;i++) {
                float p=i/100f, last=p;
                for(int k=0;k<10;k++) {
                    float t=trailTime(p,k);
                    assertTrue(t>=0 && t<=last);
                    assertTrue((x(TRAIL,last)-x(TRAIL,t))*distance*distance>=0);
                    assertTrue(y(TRAIL,last)>=y(TRAIL,t));
                    last=t;
                }
            }
        }
    }

    @Test public void everyNonemptySubsetRotatesExactlyOnceBeforeRepeating() {
        assertEquals(18,Integer.bitCount(ALL));
        assertEquals(ALL,sanitize(0));
        assertEquals(ALL,sanitize((1<<ORIGINAL)|(1<<OFF)));
        for (int mask=ALL;mask!=0;mask=(mask-1)&ALL) {
            SendMotion cycle = new SendMotion();
            int seen=0;
            for (int i=Integer.bitCount(mask);i>0;i--) {
                int style=cycle.take(AUTO,mask);
                int bit=1<<style;
                assertTrue((bit & mask)!=0);
                assertEquals(0,seen & bit);
                seen |= bit;
            }
            assertEquals(mask,seen);
            assertEquals(Integer.numberOfTrailingZeros(mask),cycle.take(AUTO,mask));
        }
    }

    @Test public void editingSelectionTakesEffectOnNextSend() {
        SendMotion cycle = new SendMotion();
        int pair = (1<<COMET) | (1<<LOOP);
        assertEquals(COMET,cycle.take(AUTO,pair));
        assertEquals(STARS,cycle.take(STARS,pair));
        assertEquals(LOOP,cycle.take(AUTO,pair));
        assertEquals(GLIDER,cycle.take(AUTO,1<<GLIDER));
        assertEquals(GLIDER,cycle.take(AUTO,1<<GLIDER));
        assertEquals(COMET,cycle.take(AUTO,pair));
    }

    @Test public void landingKeepsTimingAndDeceleratesWithoutOvershoot() {
        float last=0;
        for (int i=0;i<=10000;i++) {
            float p=i/10000f;
            float q=landing(p);
            if(p<=.84f) assertEquals(p,q,0);
            assertTrue(q>=last && q<=1);
            last=q;
        }
        assertEquals(1,last,0);
        assertTrue(1-landing(.999f)<.00002f);
    }
}
