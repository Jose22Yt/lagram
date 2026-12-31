package org.telegram.messenger;

public final class LagramHomeLoad {
    private LagramHomeLoad() {}

    public static boolean showPlaceholder(boolean home, boolean filtered, int rows,
                                          boolean cacheEnd, boolean serverEnd) {
        return home && !filtered && needsRecovery(false, rows, cacheEnd, serverEnd);
    }

    // Resume and reconnect must agree with the adapter about unfinished sources.
    public static boolean needsRecovery(boolean loading, int rows, boolean cacheEnd, boolean serverEnd) {
        return !loading && rows == 0 && !(cacheEnd && serverEnd);
    }

    static int firstPageSize(int height, int rowHeight) {
        int row = Math.max(1, rowHeight);
        // The viewport plus pinned rows and a short scroll buffer.
        return Math.max(12, Math.min(30, (height + row - 1) / row + 4));
    }

    static boolean archiveExhausted(boolean cache, int pageSize, int archived) {
        // The initial SQLite query only samples four archived rows.
        int limit = cache && pageSize <= 30 ? 4 : 20;
        return archived > 0 && archived < limit;
    }

    static boolean shouldRetry(int folder, boolean empty, int error, boolean allowRetry) {
        return folder == 0 && empty && allowRetry && error >= 500;
    }

    static boolean continueStartupScan(boolean cache, int offset, boolean scanning, boolean empty) {
        return cache && empty && (offset == 0 || scanning);
    }

    static boolean shouldRestart(int folder, int offset, long cursor, int previousCount, boolean empty) {
        return folder == 0 && offset == 0 && empty && cursor > 0
                && (cursor != Integer.MAX_VALUE || previousCount > 0);
    }
}
