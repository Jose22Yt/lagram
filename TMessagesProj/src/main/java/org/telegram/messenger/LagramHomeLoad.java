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

    static boolean shouldRetry(int folder, boolean empty, int error, boolean allowRetry) {
        return folder == 0 && empty && allowRetry && error >= 500;
    }

    static boolean shouldRestart(int folder, int offset, long cursor, int previousCount, boolean empty) {
        return folder == 0 && offset == 0 && empty && cursor > 0
                && (cursor != Integer.MAX_VALUE || previousCount > 0);
    }
}
