package org.telegram.messenger;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class LagramMessageHistoryDb extends SQLiteOpenHelper {

    private static final String DB_NAME = "lagram_history.db";
    private static final int DB_VERSION = 1;
    static final long RETENTION_SECONDS = 90L * 24L * 60L * 60L;
    static final int MAX_CACHED_KEYS = 50_000;

    // Start only when database work is needed, not when a chat checks a cached marker.
    private static final class HistoryQueueHolder {
        static final DispatchQueue queue = new DispatchQueue("lagramHistoryQueue");
    }
    private static volatile LagramMessageHistoryDb instance;
    private static final Set<Long> deletedKeys = ConcurrentHashMap.newKeySet();
    private static final Set<Long> editedKeys = ConcurrentHashMap.newKeySet();
    private static volatile boolean cacheLoaded = false;
    private static int cacheGeneration; // guarded by the class monitor

    public static final class EditEntry {
        public final String text;
        public final int date;

        public EditEntry(String text, int date) {
            this.text = text;
            this.date = date;
        }
    }

    private LagramMessageHistoryDb(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
        try {
            setWriteAheadLoggingEnabled(true);
        } catch (Throwable ignore) {
        }
    }

    public static LagramMessageHistoryDb getInstance() {
        if (instance == null && ApplicationLoader.applicationContext != null) {
            synchronized (LagramMessageHistoryDb.class) {
                if (instance == null) {
                    instance = new LagramMessageHistoryDb(ApplicationLoader.applicationContext);
                }
            }
        }
        return instance;
    }

    static long packKey(int account, long dialogId, int messageId) {
        long h = ((long) (account & 0xF) << 60) ^ (dialogId * 0x9E3779B97F4A7C15L);
        return h ^ ((long) messageId & 0xFFFFFFFFL);
    }

    static synchronized void clearCacheForTesting() {
        cacheGeneration++;
        deletedKeys.clear();
        editedKeys.clear();
        cacheLoaded = false;
    }

    static synchronized boolean cacheLoadedKey(Set<Long> keys, long key, int generation) {
        if (generation != cacheGeneration) return false;
        keys.add(key);
        return true;
    }

    static long computeRetentionCutoffSeconds(long nowSeconds) {
        return Math.max(0L, nowSeconds - RETENTION_SECONDS);
    }

    public static void ensureCacheLoaded() {
        if (cacheLoaded) return;
        final LagramMessageHistoryDb dbHelper = getInstance();
        if (dbHelper == null) return;
        synchronized (LagramMessageHistoryDb.class) {
            if (cacheLoaded) return;
            cacheLoaded = true;
            final int generation = cacheGeneration;
            HistoryQueueHolder.queue.postRunnable(() -> {
                try {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                } catch (Throwable ignore) {
                }
                try {
                    SQLiteDatabase db = dbHelper.getWritableDatabase();
                    db.execSQL("CREATE INDEX IF NOT EXISTS idx_deleted_at ON deleted_messages(deleted_at)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS idx_edited_date ON edited_messages(edit_date)");
                    String cutoff = String.valueOf(computeRetentionCutoffSeconds(System.currentTimeMillis() / 1000L));
                    final int prunedDeleted = db.delete("deleted_messages", "deleted_at < ?", new String[]{cutoff});
                    final int prunedEdited = db.delete("edited_messages", "edit_date < ?", new String[]{cutoff});
                    if (prunedDeleted > 0 || prunedEdited > 0) {
                        try (Cursor wal = db.rawQuery("PRAGMA wal_checkpoint(PASSIVE)", null)) {
                            wal.moveToFirst();
                        } catch (Throwable ignore) {
                        }
                    }
                    ArrayList<Long> loadedDeleted = new ArrayList<>();
                    int deletedAccountsMask = 0;
                    try (Cursor c = db.rawQuery(
                            "SELECT account, dialog_id, msg_id FROM deleted_messages ORDER BY deleted_at DESC LIMIT " + MAX_CACHED_KEYS,
                            null)) {
                        while (c.moveToNext()) {
                            int acc = c.getInt(0);
                            if (acc >= 0 && acc < UserConfig.MAX_ACCOUNT_COUNT) {
                                deletedAccountsMask |= (1 << acc);
                            }
                            loadedDeleted.add(packKey(acc, c.getLong(1), c.getInt(2)));
                        }
                    }
                    ArrayList<Long> loadedEdited = new ArrayList<>();
                    try (Cursor c = db.rawQuery(
                            "SELECT DISTINCT account, dialog_id, msg_id FROM edited_messages ORDER BY id DESC LIMIT " + MAX_CACHED_KEYS,
                            null)) {
                        while (c.moveToNext()) {
                            loadedEdited.add(packKey(c.getInt(0), c.getLong(1), c.getInt(2)));
                        }
                    }
                    boolean published;
                    synchronized (LagramMessageHistoryDb.class) {
                        published = generation == cacheGeneration;
                        if (published) {
                            deletedKeys.addAll(loadedDeleted);
                            editedKeys.addAll(loadedEdited);
                        }
                    }
                    if (published && deletedAccountsMask != 0) {
                        final int mask = deletedAccountsMask;
                        AndroidUtilities.runOnUIThread(() -> {
                            for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                                if ((mask & (1 << a)) != 0) {
                                    NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.updateAllMessages);
                                }
                            }
                        });
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
            });
        }
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS deleted_messages (" +
                "account INTEGER NOT NULL, " +
                "dialog_id INTEGER NOT NULL, " +
                "msg_id INTEGER NOT NULL, " +
                "deleted_at INTEGER NOT NULL, " +
                "PRIMARY KEY (account, dialog_id, msg_id))");
        db.execSQL("CREATE TABLE IF NOT EXISTS edited_messages (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "account INTEGER NOT NULL, " +
                "dialog_id INTEGER NOT NULL, " +
                "msg_id INTEGER NOT NULL, " +
                "old_text TEXT NOT NULL, " +
                "edit_date INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_deleted_at ON deleted_messages(deleted_at)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_edited_lookup ON edited_messages(account, dialog_id, msg_id)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_edited_date ON edited_messages(edit_date)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
    }

    public static void markMessageDeleted(int account, long dialogId, int messageId) {
        markMessagesDeleted(account, dialogId, Collections.singletonList(messageId));
    }

    public static void markMessagesDeleted(int account, long dialogId, List<Integer> messageIds) {
        if (messageIds == null || messageIds.isEmpty()) return;
        // Update the visual markers immediately; never retain a mutable network update list.
        final ArrayList<Integer> ids = new ArrayList<>(messageIds);
        if (deletedKeys.size() > MAX_CACHED_KEYS + 4096) {
            deletedKeys.clear();
        }
        for (int messageId : ids) {
            deletedKeys.add(packKey(account, dialogId, messageId));
        }
        final LagramMessageHistoryDb dbHelper = getInstance();
        if (dbHelper == null) return;
        HistoryQueueHolder.queue.postRunnable(() -> {
            try {
                SQLiteDatabase db = dbHelper.getWritableDatabase();
                db.beginTransaction();
                try {
                    final int deletedAt = (int) (System.currentTimeMillis() / 1000L);
                    ContentValues cv = new ContentValues();
                    cv.put("account", account);
                    cv.put("dialog_id", dialogId);
                    cv.put("deleted_at", deletedAt);
                    for (int messageId : ids) {
                        cv.put("msg_id", messageId);
                        if (db.insertWithOnConflict("deleted_messages", null, cv, SQLiteDatabase.CONFLICT_REPLACE) == -1) {
                            throw new SQLiteException("Could not save deleted message marker");
                        }
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    public static boolean isMessageDeleted(int account, long dialogId, int messageId) {
        if (deletedKeys.isEmpty()) {
            if (LagramConfig.saveDeletedMessages && !cacheLoaded) {
                ensureCacheLoaded();
            }
            return false;
        }
        return deletedKeys.contains(packKey(account, dialogId, messageId))
                || (dialogId > 0 && deletedKeys.contains(packKey(account, 0, messageId)));
    }

    public static void saveEditVersion(int account, long dialogId, int messageId, String oldText, int editDate) {
        if (oldText == null || oldText.isEmpty()) return;
        if (editedKeys.size() > MAX_CACHED_KEYS + 4096) {
            editedKeys.clear();
        }
        editedKeys.add(packKey(account, dialogId, messageId));
        final LagramMessageHistoryDb dbHelper = getInstance();
        if (dbHelper == null) return;
        HistoryQueueHolder.queue.postRunnable(() -> {
            try {
                SQLiteDatabase db = dbHelper.getWritableDatabase();
                ContentValues cv = new ContentValues();
                cv.put("account", account);
                cv.put("dialog_id", dialogId);
                cv.put("msg_id", messageId);
                cv.put("old_text", oldText);
                cv.put("edit_date", editDate > 0 ? editDate : (int) (System.currentTimeMillis() / 1000L));
                db.insert("edited_messages", null, cv);
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    public static boolean hasEditHistory(int account, long dialogId, int messageId) {
        if (editedKeys.isEmpty()) {
            if (LagramConfig.saveEditedMessages && !cacheLoaded) {
                ensureCacheLoaded();
            }
            return false;
        }
        return editedKeys.contains(packKey(account, dialogId, messageId));
    }

    public static void getEditHistoryAsync(int account, long dialogId, int messageId,
                                           Utilities.Callback<ArrayList<EditEntry>> callback) {
        HistoryQueueHolder.queue.postRunnable(() -> {
            ArrayList<EditEntry> entries = getEditHistory(account, dialogId, messageId);
            AndroidUtilities.runOnUIThread(() -> callback.run(entries));
        });
    }

    public static ArrayList<EditEntry> getEditHistory(int account, long dialogId, int messageId) {
        ArrayList<EditEntry> result = new ArrayList<>();
        final LagramMessageHistoryDb dbHelper = getInstance();
        if (dbHelper == null) return result;
        try {
            SQLiteDatabase db = dbHelper.getReadableDatabase();
            try (Cursor c = db.rawQuery(
                    "SELECT old_text, edit_date FROM edited_messages WHERE account=? AND dialog_id=? AND msg_id=? ORDER BY id DESC",
                    new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(messageId)})) {
                while (c.moveToNext()) {
                    result.add(new EditEntry(c.getString(0), c.getInt(1)));
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return result;
    }

    public static void clearAll() {
        // Cancel publication of rows from an older queued/in-flight cache load.
        // No database I/O runs while holding this monitor.
        synchronized (LagramMessageHistoryDb.class) {
            cacheGeneration++;
            deletedKeys.clear();
            editedKeys.clear();
        }
        final LagramMessageHistoryDb dbHelper = getInstance();
        if (dbHelper == null) return;
        HistoryQueueHolder.queue.postRunnable(() -> {
            try {
                SQLiteDatabase db = dbHelper.getWritableDatabase();
                db.delete("deleted_messages", null, null);
                db.delete("edited_messages", null, null);
                try (Cursor wal = db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null)) {
                    if (wal != null) wal.moveToFirst();
                } catch (Throwable ignore) {
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }
}
