package org.telegram.ui.ActionBar;

import org.junit.Test;
import static org.junit.Assert.*;

public class LagramTransitionClockTest {
    @Test public void independentOfRefreshRate() {
        for (int hz : new int[] {30, 60, 90, 120, 144}) {
            for (int ms : new int[] {35, 45, 85, 110, 150, 190, 300}) {
                LagramTransitionClock clock = new LagramTransitionClock(0, ms);
                long frame = 1_000_000_000L / hz;
                for (long t = 0; t < ms * 1_000_000L; t += frame) {
                    assertEquals(t / (ms * 1_000_000f), clock.progress(t), 0.000001f);
                }
                assertEquals(1f, clock.progress(ms * 1_000_000L), 0f);
            }
        }
    }

    @Test public void recoversFromStallAndDoesNotReverse() {
        LagramTransitionClock clock = new LagramTransitionClock(0, 150);
        assertEquals(0f, clock.progress(0), 0f);
        assertEquals(.8f, clock.progress(120_000_000), .001f);
        assertEquals(.8f, clock.progress(110_000_000), .001f);
        assertEquals(1f, clock.progress(1_000_000_000), 0f);
    }

    @Test public void initialInflationAndDisabledAnimations() {
        LagramTransitionClock clock = new LagramTransitionClock(0, 150);
        assertEquals(0f, clock.progress(90_000_000), 0f);
        assertEquals(1f, clock.progress(240_000_000), 0f);
        assertEquals(1f, new LagramTransitionClock(0, 0).progress(0), 0f);
        assertEquals(0f, new LagramTransitionClock(30, 35).progress(10), 0f);
    }
}
