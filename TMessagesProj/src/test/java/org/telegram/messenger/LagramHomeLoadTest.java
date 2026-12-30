package org.telegram.messenger;

import org.junit.Test;
import static org.junit.Assert.*;

public class LagramHomeLoadTest {
    @Test public void missingCacheWithPersistedHistoryStartsFromHead() {
        assertTrue(LagramHomeLoad.shouldRestart(0, 0, Integer.MAX_VALUE, 42, true));
        assertTrue(LagramHomeLoad.shouldRestart(0, 0, 853, 0, true));
    }

    @Test public void emptyAccountAndFreshCursorUseNormalPath() {
        assertFalse(LagramHomeLoad.shouldRestart(0, 0, Integer.MAX_VALUE, 0, true));
        assertFalse(LagramHomeLoad.shouldRestart(0, 0, 0, 42, true));
        assertFalse(LagramHomeLoad.shouldRestart(0, 0, -1, 42, true));
    }

    @Test public void paginationArchiveAndVisibleRowsNeverRestart() {
        for (long cursor : new long[] {100, Integer.MAX_VALUE}) {
            assertFalse(LagramHomeLoad.shouldRestart(0, 16, cursor, 30, true));
            assertFalse(LagramHomeLoad.shouldRestart(1, 0, cursor, 30, true));
            assertFalse(LagramHomeLoad.shouldRestart(0, 0, cursor, 30, false));
        }
    }
}
