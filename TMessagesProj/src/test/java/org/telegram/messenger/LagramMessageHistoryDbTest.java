package org.telegram.messenger;

import org.junit.Before;
import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class LagramMessageHistoryDbTest {

    @Before
    public void setUp() {
        LagramMessageHistoryDb.clearCacheForTesting();
    }

    @Test
    public void packKeyDistinguishesAccountsDialogsAndMessages() {
        long k1 = LagramMessageHistoryDb.packKey(0, 123456L, 42);
        long k2 = LagramMessageHistoryDb.packKey(1, 123456L, 42);
        long k3 = LagramMessageHistoryDb.packKey(0, -1001234567890L, 42);
        long k4 = LagramMessageHistoryDb.packKey(0, 123456L, 43);

        Set<Long> keys = new HashSet<>();
        keys.add(k1);
        keys.add(k2);
        keys.add(k3);
        keys.add(k4);

        assertEquals(4, keys.size());
        assertNotEquals(k1, k2);
    }

    @Test
    public void markMessageDeletedUpdatesInMemoryCache() {
        assertFalse(LagramMessageHistoryDb.isMessageDeleted(0, 1001L, 77));

        LagramMessageHistoryDb.markMessageDeleted(0, 1001L, 77);
        assertTrue(LagramMessageHistoryDb.isMessageDeleted(0, 1001L, 77));
        assertFalse(LagramMessageHistoryDb.isMessageDeleted(0, 1001L, 78));
        assertFalse(LagramMessageHistoryDb.isMessageDeleted(1, 1001L, 77));
    }

    @Test
    public void markMessageDeletedWithZeroDialogMatchesPrivateChatFallback() {
        LagramMessageHistoryDb.markMessageDeleted(0, 0L, 555);

        assertTrue(LagramMessageHistoryDb.isMessageDeleted(0, 99999L, 555));
        assertFalse(LagramMessageHistoryDb.isMessageDeleted(0, -10099999L, 555));
    }

    @Test
    public void saveEditVersionIgnoresEmptyTextAndTracksValidEdits() {
        LagramMessageHistoryDb.saveEditVersion(0, 2002L, 10, null, 1700000000);
        LagramMessageHistoryDb.saveEditVersion(0, 2002L, 10, "", 1700000000);
        assertFalse(LagramMessageHistoryDb.hasEditHistory(0, 2002L, 10));

        LagramMessageHistoryDb.saveEditVersion(0, 2002L, 10, "original text", 1700000000);
        assertTrue(LagramMessageHistoryDb.hasEditHistory(0, 2002L, 10));
        assertFalse(LagramMessageHistoryDb.hasEditHistory(0, 2002L, 11));
    }

    @Test
    public void retentionCutoffNeverUnderflowsAndSubtractsNinetyDays() {
        long now = 1_800_000_000L;
        assertEquals(now - LagramMessageHistoryDb.RETENTION_SECONDS,
                LagramMessageHistoryDb.computeRetentionCutoffSeconds(now));
        assertEquals(0L, LagramMessageHistoryDb.computeRetentionCutoffSeconds(100L));
    }
    @Test
    public void clearingHistoryRejectsRowsFromAnOlderCacheLoad() throws Exception {
        var generation = LagramMessageHistoryDb.class.getDeclaredField("cacheGeneration");
        generation.setAccessible(true);
        int beforeClear = generation.getInt(null);
        Set<Long> loaded = new HashSet<>();
        assertTrue(LagramMessageHistoryDb.cacheLoadedKey(loaded, 11L, beforeClear));
        loaded.clear();
        LagramMessageHistoryDb.clearAll();
        assertFalse(LagramMessageHistoryDb.cacheLoadedKey(loaded, 22L, beforeClear));
        assertTrue(loaded.isEmpty());
        assertTrue(LagramMessageHistoryDb.cacheLoadedKey(loaded, 33L, generation.getInt(null)));
        assertTrue(loaded.contains(33L));
    }

}
