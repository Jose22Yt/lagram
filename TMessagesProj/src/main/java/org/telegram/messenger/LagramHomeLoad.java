package org.telegram.messenger;

final class LagramHomeLoad {
    private LagramHomeLoad() {}

    static boolean shouldRestart(int folder, int offset, long cursor, int previousCount, boolean empty) {
        return folder == 0 && offset == 0 && empty && cursor > 0
                && (cursor != Integer.MAX_VALUE || previousCount > 0);
    }
}
