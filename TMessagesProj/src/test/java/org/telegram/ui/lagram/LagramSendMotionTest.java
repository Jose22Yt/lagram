package org.telegram.ui.lagram;

import org.junit.Test;
import static org.junit.Assert.*;
import static org.telegram.ui.lagram.SendMotion.*;

public class LagramSendMotionTest {
    @Test public void automaticCyclesOnlyOnAcceptedSends() {
        SendMotion a = new SendMotion(), preview = new SendMotion();
        for (int n = 0; n < 1000; n++) {
            assertEquals(PLANE + n%3, a.take(AUTO));
            for (int style = PLANE; style <= OFF; style++) assertEquals(style,a.take(style));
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
}
