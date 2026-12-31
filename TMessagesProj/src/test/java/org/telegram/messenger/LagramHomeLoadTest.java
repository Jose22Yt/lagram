package org.telegram.messenger;

import org.junit.Test;
import static org.junit.Assert.*;

public class LagramHomeLoadTest {
    @Test public void firstReadCoversViewportAndKeepsBoundedBuffer() {
        assertEquals(12, LagramHomeLoad.firstPageSize(0, 0));
        assertEquals(16, LagramHomeLoad.firstPageSize(2399, 210));
        assertEquals(30, LagramHomeLoad.firstPageSize(3200, 70));
    }

    @Test public void fullArchiveSampleMustNotEndPagination() {
        assertFalse(LagramHomeLoad.archiveExhausted(true, 16, 4));
        assertTrue(LagramHomeLoad.archiveExhausted(true, 16, 3));
        assertTrue(LagramHomeLoad.archiveExhausted(false, 16, 4));
        assertFalse(LagramHomeLoad.archiveExhausted(false, 16, 20));
    }

    @Test public void hiddenPagesKeepStartupRecoveryUntilChatsAppear() {
        boolean scan = LagramHomeLoad.continueStartupScan(true, 0, false, true);
        assertTrue(scan);
        for (int offset : new int[]{16, 116, 216}) {
            scan = LagramHomeLoad.continueStartupScan(true, offset, scan, true);
            assertTrue(scan);
            assertTrue(LagramHomeLoad.shouldRestart(0, scan ? 0 : offset, Integer.MAX_VALUE, 30, true));
        }
        assertFalse(LagramHomeLoad.continueStartupScan(true, -1, scan, false));
        assertFalse(LagramHomeLoad.continueStartupScan(false, 0, scan, true));
        assertFalse(LagramHomeLoad.continueStartupScan(true, -1, false, true));
        assertFalse(LagramHomeLoad.continueStartupScan(true, 0, false, false));
    }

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

    @Test public void loadingUntilBothSourcesFinish() {
        assertTrue(LagramHomeLoad.showPlaceholder(true, false, 0, false, false));
        assertTrue(LagramHomeLoad.showPlaceholder(true, false, 0, true, false));
        assertTrue(LagramHomeLoad.showPlaceholder(true, false, 0, false, true));
        assertFalse(LagramHomeLoad.showPlaceholder(true, false, 0, true, true));
    }

    @Test public void neverCoverChatsOrFilteredViews() {
        assertFalse(LagramHomeLoad.showPlaceholder(true, false, 1, false, false));
        assertFalse(LagramHomeLoad.showPlaceholder(false, false, 0, false, false));
        assertFalse(LagramHomeLoad.showPlaceholder(true, true, 0, false, false));
    }

    @Test public void resumeRecoversUnfinishedCacheEvenIfServerHasFinished() {
        assertTrue(LagramHomeLoad.needsRecovery(false, 0, false, true));
        assertTrue(LagramHomeLoad.needsRecovery(false, 0, true, false));
        assertFalse(LagramHomeLoad.needsRecovery(true, 0, false, true));
        assertFalse(LagramHomeLoad.needsRecovery(false, 1, false, true));
        assertFalse(LagramHomeLoad.needsRecovery(false, 0, true, true));
    }

    @Test public void transientErrorRetriesOnlyOnceOnEmptyHome() {
        assertTrue(LagramHomeLoad.shouldRetry(0, true, 503, true));
        assertFalse(LagramHomeLoad.shouldRetry(0, true, 503, false));
        assertFalse(LagramHomeLoad.shouldRetry(0, true, 429, true));
        assertFalse(LagramHomeLoad.shouldRetry(1, true, 503, true));
        assertFalse(LagramHomeLoad.shouldRetry(0, false, 503, true));
    }
}
