package org.telegram.ui.lagram;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;

/** Reads Telegram's cached unread CHAT totals, never scans messages or dialogs during drawing. */
public final class LagramChatHeaderCounter {
    private LagramChatHeaderCounter() {}
    public static int get(int account, int folderId, int filterId) {
        if (filterId != 0) {
            for (MessagesController.DialogFilter filter : MessagesController.getInstance(account).getDialogFilters()) {
                if (filter.id == filterId) return Math.max(0, filter.unreadCount);
            }
            return 0; // The originating custom folder was deleted.
        }
        MessagesStorage storage = MessagesStorage.getInstance(account);
        return Math.max(0, folderId == 1 ? storage.getArchiveUnreadCount() : storage.getMainUnreadCount());
    }
}
