package org.telegram.messenger;

import android.os.Looper;
import android.os.SystemClock;
import android.util.LongSparseArray;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.SQLite.SQLiteDatabase;
import org.telegram.SQLite.SQLiteException;
import org.telegram.SQLite.SQLitePreparedStatement;
import org.telegram.ui.Storage.CacheModel;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;

public class FilePathDatabase {

    public final static int FLAG_LOCALLY_CREATED = 1; //file is locally created, skip file size check in FileLoader

    private DispatchQueue2 dispatchQueue;
    private final int currentAccount;

    private SQLiteDatabase database;
    private File cacheFile;
    private File shmCacheFile;

    private final String NULL_PATH = "~null~";
    private final ConcurrentHashMap<String, String> cache = new ConcurrentHashMap<>();
    private static final int MAX_PRELOAD_CACHE_ENTRIES = 25000;
    private volatile boolean fullCacheLoaded;

    private final static int LAST_DB_VERSION = 7;

    private final static String DATABASE_NAME = "file_to_path";
    private final static String DATABASE_BACKUP_NAME = "file_to_path_backup";

    public final static int MESSAGE_TYPE_VIDEO_MESSAGE = 0;

    private final FileMeta metaTmp = new FileMeta();
    boolean databaseCreated;

    private static final class DirCacheEntry {
        final long lastModified;
        final long checkedAtMs;
        final HashSet<String> entries;

        DirCacheEntry(long lastModified, long checkedAtMs, HashSet<String> entries) {
            this.lastModified = lastModified;
            this.checkedAtMs = checkedAtMs;
            this.entries = entries;
        }
    }

    private static final long DIR_CACHE_TTL_MS = 1500L;
    private static final long FILE_CACHE_TTL_MS = 1000L;
    private static final HashSet<String> EMPTY_DIR = new HashSet<>(0);
    private static final ConcurrentHashMap<String, DirCacheEntry> dirListingCache = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> fileExistsCache = new ConcurrentHashMap<>();
    private static final java.util.Set<String> refreshingDirs = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final ThreadLocal<HashSet<String>> batchValidatedDirs = new ThreadLocal<>();

    public static void invalidateDirCache(String filePath) {
        if (filePath != null) {
            fileExistsCache.remove(filePath);
            File parent = new File(filePath).getParentFile();
            if (parent != null) {
                dirListingCache.remove(parent.getAbsolutePath());
            }
        }
    }

    private static DirCacheEntry refreshDirListingSync(File parent, String parentPath, DirCacheEntry previous, long now) {
        long lastModified = parent.lastModified();
        if (previous != null && lastModified != 0 && previous.lastModified == lastModified) {
            DirCacheEntry refreshed = new DirCacheEntry(lastModified, now, previous.entries);
            dirListingCache.put(parentPath, refreshed);
            return refreshed;
        }
        String[] list = parent.list();
        if (list != null) {
            HashSet<String> entries = new HashSet<>(Math.max(16, (int) (list.length / 0.75f) + 1));
            Collections.addAll(entries, list);
            if (dirListingCache.size() > 48) {
                dirListingCache.clear();
            }
            DirCacheEntry entry = new DirCacheEntry(lastModified, now, entries);
            dirListingCache.put(parentPath, entry);
            return entry;
        } else if (lastModified == 0 && !parent.exists()) {
            DirCacheEntry entry = new DirCacheEntry(0, now, EMPTY_DIR);
            dirListingCache.put(parentPath, entry);
            return entry;
        } else {
            dirListingCache.remove(parentPath);
            return null;
        }
    }

    private static void scheduleDirRefresh(File parent, String parentPath, DirCacheEntry previous) {
        if (refreshingDirs.add(parentPath)) {
            Utilities.globalQueue.postRunnable(() -> {
                try {
                    refreshDirListingSync(parent, parentPath, previous, SystemClock.elapsedRealtime());
                } finally {
                    refreshingDirs.remove(parentPath);
                }
            });
        }
    }

    public static Boolean fileExistsCachedOnly(File file) {
        if (file == null) {
            return Boolean.FALSE;
        }
        final long now = SystemClock.elapsedRealtime();
        File parent = file.getParentFile();
        if (parent != null) {
            DirCacheEntry cached = dirListingCache.get(parent.getAbsolutePath());
            if (cached != null && now - cached.checkedAtMs < DIR_CACHE_TTL_MS) {
                return cached.entries.contains(file.getName()) ? Boolean.TRUE : Boolean.FALSE;
            }
        }
        Long fileTs = fileExistsCache.get(file.getAbsolutePath());
        if (fileTs != null) {
            long ts = fileTs;
            if (now - Math.abs(ts) < FILE_CACHE_TTL_MS) {
                return ts > 0 ? Boolean.TRUE : Boolean.FALSE;
            }
        }
        return null;
    }

    public static boolean fileExists(File file) {
        if (file == null) {
            return false;
        }
        final long now = SystemClock.elapsedRealtime();
        File parent = file.getParentFile();
        HashSet<String> validated = batchValidatedDirs.get();
        if (validated != null) {
            if (parent != null) {
                String parentPath = parent.getAbsolutePath();
                DirCacheEntry cached = dirListingCache.get(parentPath);
                if (!validated.contains(parentPath)) {
                    validated.add(parentPath);
                    cached = refreshDirListingSync(parent, parentPath, cached, now);
                }
                if (cached != null && !cached.entries.contains(file.getName())) {
                    return false;
                }
            }
            return file.exists();
        }
        if (parent != null) {
            String parentPath = parent.getAbsolutePath();
            DirCacheEntry cached = dirListingCache.get(parentPath);
            if (cached != null && now - cached.checkedAtMs < DIR_CACHE_TTL_MS) {
                return cached.entries.contains(file.getName());
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                String fullPath = file.getAbsolutePath();
                Long fileTs = fileExistsCache.get(fullPath);
                if (fileTs != null) {
                    long ts = fileTs;
                    if (now - Math.abs(ts) < FILE_CACHE_TTL_MS) {
                        scheduleDirRefresh(parent, parentPath, cached);
                        return ts > 0;
                    }
                }
                scheduleDirRefresh(parent, parentPath, cached);
                boolean exists = file.exists();
                if (fileExistsCache.size() > 512) {
                    fileExistsCache.clear();
                }
                long stamp = Math.max(1L, now);
                fileExistsCache.put(fullPath, exists ? stamp : -stamp);
                return exists;
            } else {
                cached = refreshDirListingSync(parent, parentPath, cached, now);
                if (cached != null) {
                    return cached.entries.contains(file.getName());
                }
            }
        }
        return file.exists();
    }

    public FilePathDatabase(int currentAccount) {
        this.currentAccount = currentAccount;
    }

    public void createDatabase(int tryCount, boolean fromBackup) {
        File filesDir = ApplicationLoader.getFilesDirFixed();
        if (currentAccount != 0) {
            filesDir = new File(filesDir, "account" + currentAccount + "/");
            filesDir.mkdirs();
        }
        cacheFile = new File(filesDir, DATABASE_NAME + ".db");
        shmCacheFile = new File(filesDir, DATABASE_NAME + ".db-shm");

        boolean createTable = false;

        if (!cacheFile.exists()) {
            createTable = true;
        }
        try {
            database = new SQLiteDatabase(cacheFile.getPath());
            database.executeFast("PRAGMA secure_delete = ON").stepThis().dispose();
            database.executeFast("PRAGMA temp_store = MEMORY").stepThis().dispose();

            if (createTable) {
                database.executeFast("CREATE TABLE paths(document_id INTEGER, dc_id INTEGER, type INTEGER, path TEXT, flags INTEGER, PRIMARY KEY(document_id, dc_id, type));").stepThis().dispose();
                database.executeFast("CREATE INDEX IF NOT EXISTS path_in_paths ON paths(path);").stepThis().dispose();

                database.executeFast("CREATE TABLE paths_by_dialog_id(path TEXT PRIMARY KEY, dialog_id INTEGER, message_id INTEGER, message_type INTEGER);").stepThis().dispose();

                database.executeFast("PRAGMA user_version = " + LAST_DB_VERSION).stepThis().dispose();
            } else {
                int version = database.executeInt("PRAGMA user_version");
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.d("current files db version = " + version);
                }
                if (version == 0) {
                    throw new Exception("malformed");
                }
                migrateDatabase(version);
                //migration
            }
            if (!fromBackup) {
                createBackup();
            }
            preloadPathCache();
            FileLog.d("files db created from_backup= " + fromBackup);
        } catch (Exception e) {
            if (tryCount < 4) {
                if (!fromBackup && restoreBackup()) {
                    createDatabase(tryCount + 1, true);
                    return;
                } else {
                    cacheFile.delete();
                    shmCacheFile.delete();
                    createDatabase(tryCount + 1, false);
                }
            }
            if (BuildVars.DEBUG_VERSION) {
                FileLog.e(e);
            }
        }
    }

    private void migrateDatabase(int version) throws SQLiteException {
        if (version == 1) {
            database.executeFast("CREATE INDEX IF NOT EXISTS path_in_paths ON paths(path);").stepThis().dispose();
            database.executeFast("PRAGMA user_version = " + 2).stepThis().dispose();
            version = 2;
        }
        if (version == 2) {
            database.executeFast("CREATE TABLE paths_by_dialog_id(path TEXT PRIMARY KEY, dialog_id INTEGER);").stepThis().dispose();
            database.executeFast("PRAGMA user_version = " + 3).stepThis().dispose();
            version = 3;
        }
        if (version == 3) {
            database.executeFast("ALTER TABLE paths_by_dialog_id ADD COLUMN message_id INTEGER default 0").stepThis().dispose();
            database.executeFast("ALTER TABLE paths_by_dialog_id ADD COLUMN message_type INTEGER default 0").stepThis().dispose();
            database.executeFast("PRAGMA user_version = " + 4).stepThis().dispose();
            version = 4;
        }
        if (version == 4 || version == 5 || version == 6) {
            try {
                database.executeFast("ALTER TABLE paths ADD COLUMN flags INTEGER default 0").stepThis().dispose();
            } catch (Throwable ignore) {
                FileLog.e(ignore);
            }
            database.executeFast("PRAGMA user_version = " + 7).stepThis().dispose();
        }
    }

    private void createBackup() {
        File filesDir = ApplicationLoader.getFilesDirFixed();
        if (currentAccount != 0) {
            filesDir = new File(filesDir, "account" + currentAccount + "/");
            filesDir.mkdirs();
        }
        File backupCacheFile = new File(filesDir, DATABASE_BACKUP_NAME + ".db");
        try {
            AndroidUtilities.copyFile(cacheFile, backupCacheFile);
            FileLog.d("file db backup created " + backupCacheFile.getAbsolutePath());
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private boolean restoreBackup() {
        File filesDir = ApplicationLoader.getFilesDirFixed();
        if (currentAccount != 0) {
            filesDir = new File(filesDir, "account" + currentAccount + "/");
            filesDir.mkdirs();
        }
        File backupCacheFile = new File(filesDir, DATABASE_BACKUP_NAME + ".db");
        if (!backupCacheFile.exists()) {
            return false;
        }
        try {
            return AndroidUtilities.copyFile(backupCacheFile, cacheFile);
        } catch (IOException e) {
            FileLog.e(e);
        }
        return false;
    }

    public String getPath(long documentId, int dc, int type, boolean useQueue) {
        final long start = System.currentTimeMillis();
        final String key = documentId + "_" + dc + "_" + type;
        String path = cache.get(key);
        if (path == NULL_PATH) {
            if (BuildVars.DEBUG_VERSION) {
                FileLog.d("get file path cached null id=" + documentId + " dc=" + dc + " type=" + type + " path=" + null + " in " + (System.currentTimeMillis() - start) + "ms");
            }
            return null;
        } else if (path != null) {
            if (BuildVars.DEBUG_VERSION) {
                FileLog.d("get file path cached id=" + documentId + " dc=" + dc + " type=" + type + " path=" + path + " in " + (System.currentTimeMillis() - start) + "ms");
            }
            return path;
        } else if (fullCacheLoaded) {
            return null;
        }
        if (dispatchQueue != null && Thread.currentThread() == dispatchQueue) {
            useQueue = false;
        }
        if (useQueue) {

            CountDownLatch syncLatch = new CountDownLatch(1);
            String[] res = new String[1];

            postRunnable(() -> {
                ensureDatabaseCreated();
                if (database != null) {
                    SQLiteCursor cursor = null;
                    try {
                        cursor = database.queryFinalized("SELECT path FROM paths WHERE document_id = " + documentId + " AND dc_id = " + dc + " AND type = " + type);
                        if (cursor.next()) {
                            res[0] = cursor.stringValue(0);
                            if (BuildVars.DEBUG_VERSION) {
                                FileLog.d("get file path id=" + documentId + " dc=" + dc + " type=" + type + " path=" + res[0] + " in " + (System.currentTimeMillis() - start) + "ms");
                            }
                        }
                    } catch (Throwable e) {
                        FileLog.e(e);
                    } finally {
                        if (cursor != null) {
                            cursor.dispose();
                        }
                    }
                }
                syncLatch.countDown();
            });
            try {
                syncLatch.await();
            } catch (Exception ignore) {
            }
            if (res[0] != null) {
                cache.put(key, res[0]);
            } else {
                cache.put(key, NULL_PATH);
            }
            return res[0];
        } else {
            if (database == null) {
                return null;
            }
            SQLiteCursor cursor = null;
            String res = null;
            try {
                cursor = database.queryFinalized("SELECT path FROM paths WHERE document_id = " + documentId + " AND dc_id = " + dc + " AND type = " + type);
                if (cursor.next()) {
                    res = cursor.stringValue(0);
                    if (BuildVars.DEBUG_VERSION) {
                        FileLog.d("get file path id=" + documentId + " dc=" + dc + " type=" + type + " path=" + res + " in " + (System.currentTimeMillis() - start) + "ms");
                    }
                }
            } catch (SQLiteException e) {
                FileLog.e(e);
            } finally {
                if (cursor != null) {
                    cursor.dispose();
                }
            }
            if (res != null) {
                cache.put(key, res);
            } else {
                cache.put(key, NULL_PATH);
            }
            return res;
        }
    }

    public void preloadAsync() {
        postRunnable(this::ensureDatabaseCreated);
    }

    private void preloadPathCache() {
        if (database == null) {
            return;
        }
        SQLiteCursor cursor = null;
        int count = 0;
        try {
            cursor = database.queryFinalized("SELECT document_id, dc_id, type, path FROM paths LIMIT " + (MAX_PRELOAD_CACHE_ENTRIES + 1));
            while (cursor.next()) {
                count++;
                if (count > MAX_PRELOAD_CACHE_ENTRIES) {
                    break;
                }
                long docId = cursor.longValue(0);
                int dcId = cursor.intValue(1);
                int type = cursor.intValue(2);
                String p = cursor.stringValue(3);
                if (p != null) {
                    cache.putIfAbsent(docId + "_" + dcId + "_" + type, p);
                }
            }
            fullCacheLoaded = count <= MAX_PRELOAD_CACHE_ENTRIES;
        } catch (Throwable e) {
            FileLog.e(e);
            fullCacheLoaded = false;
        } finally {
            if (cursor != null) {
                cursor.dispose();
            }
        }
    }

    public void ensureDatabaseCreated() {
        if (!databaseCreated) {
            if (!NativeLoader.loaded()) {
                int tryCount = 0;
                while (!NativeLoader.loaded()) {
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
                    tryCount++;
                    if (tryCount > 5) {
                        break;
                    }
                }
            }
            createDatabase(0, false);
            databaseCreated = true;
        }
    }

    public void putPath(long id, int dc, int type, int flags, String path) {
        final String cacheKey = id + "_" + dc + "_" + type;
        if (path != null) {
            cache.put(cacheKey, path);
            invalidateDirCache(path);
        } else {
            String prev = cache.put(cacheKey, NULL_PATH);
            if (prev != null && prev != NULL_PATH) {
                invalidateDirCache(prev);
            }
        }
        postRunnable(() -> {
            if (BuildVars.DEBUG_VERSION) {
                FileLog.d("put file path id=" + id + " dc=" + dc + " type=" + type + " path=" + path);
            }
            ensureDatabaseCreated();
            if (database == null) {
                return;
            }
            SQLitePreparedStatement state = null;
            SQLitePreparedStatement deleteState = null;
            try {
                if (path != null) {
                    deleteState = database.executeFast("DELETE FROM paths WHERE path = ?");
                    deleteState.bindString(1, path);
                    deleteState.step();

                    state = database.executeFast("REPLACE INTO paths VALUES(?, ?, ?, ?, ?)");
                    state.requery();
                    state.bindLong(1, id);
                    state.bindInteger(2, dc);
                    state.bindInteger(3, type);
                    state.bindString(4, path);
                    state.bindInteger(5, flags);
                    state.step();
                    state.dispose();
                    if (fullCacheLoaded) {
                        for (java.util.Map.Entry<String, String> entry : cache.entrySet()) {
                            if (!cacheKey.equals(entry.getKey()) && path.equals(entry.getValue())) {
                                cache.remove(entry.getKey(), path);
                            }
                        }
                    }
                    cache.put(cacheKey, path);
                    invalidateDirCache(path);
                } else {
                    database.executeFast("DELETE FROM paths WHERE document_id = " + id + " AND dc_id = " + dc + " AND type = " + type).stepThis().dispose();
                    String prev = cache.put(cacheKey, NULL_PATH);
                    if (prev != null && prev != NULL_PATH) {
                        invalidateDirCache(prev);
                    }
                }
            } catch (SQLiteException e) {
                FileLog.e(e);
            } finally {
                if (deleteState != null) {
                    deleteState.dispose();
                }
                if (state != null) {
                    state.dispose();
                }
            }
        });
    }

    public void checkMediaExistance(ArrayList<MessageObject> messageObjects) {
        if (messageObjects.isEmpty()) {
            return;
        }
        ArrayList<MessageObject> arrayListFinal = new ArrayList<>(messageObjects);

        CountDownLatch syncLatch = new CountDownLatch(1);
        long time = System.currentTimeMillis();
        long[] threadTime = new long[1];
        postToFrontRunnable(() -> {
            long threadTimeLocal = System.currentTimeMillis();
            ensureDatabaseCreated();
            boolean useBatchCache = arrayListFinal.size() > 1;
            if (useBatchCache) {
                batchValidatedDirs.set(new HashSet<>());
            }
            try {
                for (int i = 0; i < arrayListFinal.size(); i++) {
                    MessageObject messageObject = arrayListFinal.get(i);
                    messageObject.checkMediaExistance(false);
                }
                threadTime[0] = System.currentTimeMillis() - threadTimeLocal;
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                if (useBatchCache) {
                    batchValidatedDirs.remove();
                }
                syncLatch.countDown();
            }

        });

        try {
            syncLatch.await();
        } catch (InterruptedException e) {
            FileLog.e(e);
        }

        FileLog.d("checkMediaExistance size=" + messageObjects.size() + " time=" + (System.currentTimeMillis() - time) + " thread_time=" + threadTime[0]);

        if (BuildVars.DEBUG_VERSION) {
            if (Thread.currentThread() == Looper.getMainLooper().getThread()) {
                FileLog.e(new Exception("warning, not allowed in main thread"));
            }
        }
    }

    public void clear() {
        fullCacheLoaded = false;
        cache.clear();
        dirListingCache.clear();
        fileExistsCache.clear();
        postRunnable(() -> {
            ensureDatabaseCreated();
            try {
                database.executeFast("DELETE FROM paths WHERE 1").stepThis().dispose();
                database.executeFast("DELETE FROM paths_by_dialog_id WHERE 1").stepThis().dispose();
                fullCacheLoaded = true;
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    public boolean hasAnotherRefOnFile(String path) {
        CountDownLatch syncLatch = new CountDownLatch(1);
        boolean[] res = new boolean[]{false};
        postRunnable(() -> {
            ensureDatabaseCreated();
            SQLiteCursor cursor = null;
            try {
                cursor = database.queryFinalized("SELECT document_id FROM paths WHERE path = ?", path);
                if (cursor.next()) {
                    res[0] = true;
                }
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                if (cursor != null) {
                    cursor.dispose();
                }
                syncLatch.countDown();
            }
        });

        try {
            syncLatch.await();
        } catch (InterruptedException e) {
            FileLog.e(e);
        }
        return res[0];
    }

    public void saveFileDialogId(File file, FileMeta fileMeta) {
        if (file == null || fileMeta == null) {
            return;
        }
        postRunnable(() -> {
            ensureDatabaseCreated();
            SQLitePreparedStatement state = null;
            try {
                state = database.executeFast("REPLACE INTO paths_by_dialog_id VALUES(?, ?, ?, ?)");
                state.requery();
                state.bindString(1, shield(file.getPath()));
                state.bindLong(2, fileMeta.dialogId);
                state.bindInteger(3, fileMeta.messageId);
                state.bindInteger(4, fileMeta.messageType);
                state.step();
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
               if (state != null) {
                   state.dispose();
               }
            }
        });
    }

    public FileMeta getFileDialogId(File file, FileMeta metaTmp) {
        if (file == null) {
            return null;
        }
        if (metaTmp == null) {
            metaTmp = this.metaTmp;
        }
        long dialogId = 0;
        int messageId = 0;
        int messageType = 0;
        SQLiteCursor cursor = null;
        try {
            cursor = database.queryFinalized("SELECT dialog_id, message_id, message_type FROM paths_by_dialog_id WHERE path = ?", shield(file.getPath()));
            if (cursor.next()) {
                dialogId = cursor.longValue(0);
                messageId = cursor.intValue(1);
                messageType = cursor.intValue(2);
            }
        } catch (Exception e) {
            FileLog.e(e);
        } finally {
            if (cursor != null) {
                cursor.dispose();
            }
        }
        metaTmp.dialogId = dialogId;
        metaTmp.messageId = messageId;
        metaTmp.messageType = messageType;
        return metaTmp;
    }

    private String shield(String path) {
        return path.replace("'","").replace("\"","");
    }

    public DispatchQueue2 getQueue() {
        ensureQueueExist();
        return dispatchQueue;
    }

    public void removeFiles(List<CacheModel.FileInfo> filesToRemove) {
        postRunnable(() -> {
            SQLitePreparedStatement state = null;
            try {
                ensureDatabaseCreated();
                database.beginTransaction();
                state = database.executeFast("DELETE FROM paths_by_dialog_id WHERE path = ?");
                for (int i = 0; i < filesToRemove.size(); i++) {
                    state.requery();
                    state.bindString(1, shield(filesToRemove.get(i).file.getPath()));
                    state.step();
                }
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                if (state != null) {
                    state.dispose();
                }
                database.commitTransaction();
            }
        });
    }

    public LongSparseArray<ArrayList<CacheByChatsController.KeepMediaFile>> lookupFiles(ArrayList<? extends CacheByChatsController.KeepMediaFile> keepMediaFiles) {
        CountDownLatch syncLatch = new CountDownLatch(1);
        LongSparseArray<ArrayList<CacheByChatsController.KeepMediaFile>> filesByDialogId = new LongSparseArray<>();
        postRunnable(() -> {
            try {
                ensureDatabaseCreated();
                FileMeta fileMetaTmp = new FileMeta();
                for (int i = 0; i < keepMediaFiles.size(); i++) {
                    FileMeta fileMeta = getFileDialogId(keepMediaFiles.get(i).file, fileMetaTmp);
                    if (fileMeta != null && fileMeta.dialogId != 0) {
                        ArrayList<CacheByChatsController.KeepMediaFile> list = filesByDialogId.get(fileMeta.dialogId);
                        if (list == null) {
                            list = new ArrayList<>();
                            filesByDialogId.put(fileMeta.dialogId, list);
                        }
                        keepMediaFiles.get(i).isStory = fileMeta.messageType == MessageObject.TYPE_STORY;
                        list.add(keepMediaFiles.get(i));
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                syncLatch.countDown();
            }
        });
        try {
            syncLatch.await();
        } catch (InterruptedException e) {
            FileLog.e(e);
        }
        return filesByDialogId;
    }

    private void postRunnable(Runnable runnable) {
        ensureQueueExist();
        dispatchQueue.postRunnable(runnable);
    }

    private void postToFrontRunnable(Runnable runnable) {
        ensureQueueExist();
        dispatchQueue.postToFrontRunnable(runnable);
    }

    private void ensureQueueExist() {
        if (dispatchQueue == null) {
            synchronized (this) {
                if (dispatchQueue == null) {
                    dispatchQueue = new DispatchQueue2("files_database_queue_" + currentAccount);
                    dispatchQueue.setPriority(Thread.MAX_PRIORITY);
                }
            }
        }
    }

    public boolean isLocallyCreated(String path) {
        CountDownLatch syncLatch = new CountDownLatch(1);
        boolean[] res = new boolean[]{false};
        postRunnable(() -> {
            ensureDatabaseCreated();
            SQLiteCursor cursor = null;
            try {
                cursor = database.queryFinalized("SELECT flags FROM paths WHERE path = ?", path);
                if (cursor.next()) {
                    res[0] = (cursor.intValue(0) & FLAG_LOCALLY_CREATED) != 0;
                }
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                if (cursor != null) {
                    cursor.dispose();
                }
                syncLatch.countDown();
            }
        });

        try {
            syncLatch.await();
        } catch (InterruptedException e) {
            FileLog.e(e);
        }
        return res[0];
    }

    public static class PathData {
        public final long id;
        public final int dc;
        public final int type;

        public PathData(long documentId, int dcId, int type) {
            this.id = documentId;
            this.dc = dcId;
            this.type = type;
        }
    }

    public static class FileMeta {
        public long dialogId;
        public int messageId;
        public int messageType;
        public long messageSize;
    }
}
