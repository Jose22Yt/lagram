package org.telegram.ui.lagram;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Deletes locally cached and Telegram-saved media files (videos, photos, documents, audio, voice, GIFs)
 * from device storage directly from the message context menu without deleting the cloud message.
 */
public final class LagramLocalMediaCleaner {

    public interface ResultCallback {
        void onComplete(int deletedFiles, long freedBytes);
    }

    private LagramLocalMediaCleaner() {
    }

    public static boolean isCleanableMedia(MessageObject msg) {
        if (msg == null || msg.messageOwner == null || msg.isSticker() || msg.isAnimatedSticker() || msg.isAnimatedEmoji()) {
            return false;
        }
        if (msg.getDocument() != null) {
            return true;
        }
        if (msg.photoThumbs != null && !msg.photoThumbs.isEmpty()) {
            return true;
        }
        if (msg.messageOwner.media instanceof TLRPC.TL_messageMediaPhoto && msg.messageOwner.media.photo != null) {
            return true;
        }
        return !TextUtils.isEmpty(msg.messageOwner.attachPath);
    }

    /**
     * Fast UI-thread-safe check used when building the message context menu.
     * Checks in-memory flags and active downloads first (zero disk I/O), and caps
     * fallback disk stat checks so large undownloaded albums never stall the UI thread.
     */
    public static boolean hasLocalMedia(int currentAccount, MessageObject selectedObject, MessageObject.GroupedMessages group) {
        final List<MessageObject> targets = collectTargets(selectedObject, group);
        if (targets.isEmpty()) {
            return false;
        }
        final FileLoader loader = FileLoader.getInstance(currentAccount);
        // Pass 1: O(1) in-memory check (zero filesystem syscalls)
        for (int i = 0; i < targets.size(); i++) {
            final MessageObject msg = targets.get(i);
            if (!isCleanableMedia(msg)) {
                continue;
            }
            if (msg.mediaExists || msg.attachPathExists) {
                return true;
            }
            final TLRPC.Document doc = msg.getDocument();
            if (doc != null) {
                final String name = FileLoader.getAttachFileName(doc);
                if (!TextUtils.isEmpty(name) && loader.isLoadingFile(name)) {
                    return true;
                }
            }
        }
        // Pass 2: bounded fallback stat check (max 4 items) for cached files without mediaExists set
        final int probeLimit = Math.min(targets.size(), 4);
        for (int i = 0; i < probeLimit; i++) {
            final MessageObject msg = targets.get(i);
            if (!isCleanableMedia(msg)) {
                continue;
            }
            final File msgFile = loader.getPathToMessage(msg.messageOwner);
            if (msgFile != null && msgFile.exists() && msgFile.length() > 0) {
                return true;
            }
            if (!TextUtils.isEmpty(msg.messageOwner.attachPath)) {
                final File attach = new File(msg.messageOwner.attachPath);
                if (isSafeAppOwnedPath(attach) && attach.exists() && attach.length() > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    public static void deleteLocalMediaAsync(
            int currentAccount,
            MessageObject selectedObject,
            MessageObject.GroupedMessages group,
            ResultCallback callback
    ) {
        final ArrayList<MessageObject> targets = collectTargets(selectedObject, group);
        if (targets.isEmpty()) {
            if (callback != null) {
                AndroidUtilities.runOnUIThread(() -> callback.onComplete(0, 0L));
            }
            return;
        }

        final FileLoader loader = FileLoader.getInstance(currentAccount);
        for (int i = 0; i < targets.size(); i++) {
            final MessageObject msg = targets.get(i);
            if (!isCleanableMedia(msg)) {
                continue;
            }
            final TLRPC.Document doc = msg.getDocument();
            if (doc != null) {
                loader.cancelLoadFile(doc, true);
            }
            final TLRPC.PhotoSize bestPhoto = getBestPhotoSize(msg);
            if (bestPhoto != null) {
                loader.cancelLoadFile(bestPhoto, true);
            }
        }

        Utilities.globalQueue.postRunnable(() -> {
            int deletedCount = 0;
            long freedBytes = 0L;
            final HashSet<String> seenPaths = new HashSet<>();
            final LinkedHashSet<String> mediaStoreNames = new LinkedHashSet<>();
            final boolean[] cleaned = new boolean[targets.size()];

            for (int i = 0; i < targets.size(); i++) {
                final MessageObject msg = targets.get(i);
                if (!isCleanableMedia(msg)) {
                    continue;
                }
                final ArrayList<File> files = collectLocalFilesForMessage(loader, msg, mediaStoreNames);
                boolean allGone = true;
                for (int j = 0; j < files.size(); j++) {
                    final File f = files.get(j);
                    if (f == null) {
                        continue;
                    }
                    final String abs = f.getAbsolutePath();
                    if (seenPaths.add(abs)) {
                        if (f.exists() && f.isFile()) {
                            final long len = Math.max(0L, f.length());
                            if (f.delete()) {
                                deletedCount++;
                                freedBytes += len;
                            } else {
                                allGone = false;
                            }
                        }
                    } else if (f.exists()) {
                        allGone = false;
                    }
                }
                cleaned[i] = allGone;
            }

            if (!mediaStoreNames.isEmpty()) {
                final long[] storeResult = deleteTelegramSavedCopies(mediaStoreNames);
                deletedCount += (int) storeResult[0];
                freedBytes += storeResult[1];
            }

            final int finalCount = deletedCount;
            final long finalBytes = freedBytes;
            AndroidUtilities.runOnUIThread(() -> {
                for (int i = 0; i < targets.size(); i++) {
                    final MessageObject msg = targets.get(i);
                    if (cleaned[i] && isCleanableMedia(msg)) {
                        msg.attachPathExists = false;
                        msg.mediaExists = false;
                    }
                }
                if (callback != null) {
                    callback.onComplete(finalCount, finalBytes);
                }
            });
        });
    }

    private static ArrayList<MessageObject> collectTargets(MessageObject selectedObject, MessageObject.GroupedMessages group) {
        final ArrayList<MessageObject> list = new ArrayList<>();
        if (group != null && group.messages != null && !group.messages.isEmpty()) {
            list.addAll(group.messages);
        } else if (selectedObject != null) {
            list.add(selectedObject);
        }
        return list;
    }

    private static TLRPC.PhotoSize getBestPhotoSize(MessageObject msg) {
        if (msg.photoThumbs != null && !msg.photoThumbs.isEmpty()) {
            return FileLoader.getClosestPhotoSizeWithSize(msg.photoThumbs, AndroidUtilities.getPhotoSize());
        }
        if (msg.messageOwner != null && msg.messageOwner.media instanceof TLRPC.TL_messageMediaPhoto && msg.messageOwner.media.photo != null) {
            return FileLoader.getClosestPhotoSizeWithSize(msg.messageOwner.media.photo.sizes, AndroidUtilities.getPhotoSize());
        }
        return null;
    }

    private static ArrayList<File> collectLocalFilesForMessage(
            FileLoader loader,
            MessageObject msg,
            LinkedHashSet<String> mediaStoreNames
    ) {
        final ArrayList<File> out = new ArrayList<>();
        addFileWithTempVariants(out, loader.getPathToMessage(msg.messageOwner));
        addFileWithTempVariants(out, loader.getPathToMessage(msg.messageOwner, true, false));

        final TLRPC.Document doc = msg.getDocument();
        if (doc != null) {
            addFileWithTempVariants(out, loader.getPathToAttach(doc, false));
            addFileWithTempVariants(out, loader.getPathToAttach(doc, true));
            final String docName = FileLoader.getDocumentFileName(doc);
            if (!TextUtils.isEmpty(docName)) {
                mediaStoreNames.add(docName);
            }
            final String attachName = FileLoader.getAttachFileName(doc);
            if (!TextUtils.isEmpty(attachName)) {
                mediaStoreNames.add(attachName);
            }
        }

        final TLRPC.PhotoSize photo = getBestPhotoSize(msg);
        if (photo != null) {
            addFileWithTempVariants(out, loader.getPathToAttach(photo, false));
            addFileWithTempVariants(out, loader.getPathToAttach(photo, true));
            final String photoName = FileLoader.getAttachFileName(photo);
            if (!TextUtils.isEmpty(photoName)) {
                mediaStoreNames.add(photoName);
            }
        }

        if (!TextUtils.isEmpty(msg.messageOwner.attachPath)) {
            final File attach = new File(msg.messageOwner.attachPath);
            if (isSafeAppOwnedPath(attach)) {
                addFileWithTempVariants(out, attach);
            }
            final String name = attach.getName();
            if (!TextUtils.isEmpty(name)) {
                mediaStoreNames.add(name);
            }
        }

        return out;
    }

    private static void addFileWithTempVariants(ArrayList<File> out, File file) {
        if (file == null) {
            return;
        }
        out.add(file);
        final String abs = file.getAbsolutePath();
        out.add(new File(abs + ".temp"));
        out.add(new File(abs + ".preload"));
        out.add(new File(abs + ".enc.key"));
    }

    private static boolean isSafeAppOwnedPath(File file) {
        if (file == null) {
            return false;
        }
        final Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return false;
        }
        final String path = file.getAbsolutePath();
        final File cacheDir = ctx.getCacheDir();
        if (cacheDir != null && path.startsWith(cacheDir.getAbsolutePath())) {
            return true;
        }
        final File filesDir = ctx.getFilesDir();
        if (filesDir != null && path.startsWith(filesDir.getAbsolutePath())) {
            return true;
        }
        final File extCache = ctx.getExternalCacheDir();
        if (extCache != null && path.startsWith(extCache.getAbsolutePath())) {
            return true;
        }
        final File extFiles = ctx.getExternalFilesDir(null);
        if (extFiles != null && path.startsWith(extFiles.getAbsolutePath())) {
            return true;
        }
        return path.contains("/Telegram/") || path.contains("/Lagram/");
    }

    /**
     * Deletes copies previously saved by Telegram/Lagram into public Telegram folders (Gallery/Downloads/Music).
     */
    private static long[] deleteTelegramSavedCopies(LinkedHashSet<String> names) {
        long deleted = 0L;
        long bytes = 0L;
        final Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return new long[]{0L, 0L};
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            final ContentResolver resolver = ctx.getContentResolver();
            final Uri[] collections = new Uri[]{
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            };
            final String[] projection = new String[]{
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.SIZE
            };
            final ArrayList<String> cleanNames = new ArrayList<>(names.size());
            for (String name : names) {
                if (!TextUtils.isEmpty(name)) {
                    cleanNames.add(name);
                }
            }
            if (!cleanNames.isEmpty()) {
                final StringBuilder placeholders = new StringBuilder(cleanNames.size() * 2);
                final String[] selectionArgs = new String[cleanNames.size() + 1];
                for (int i = 0; i < cleanNames.size(); i++) {
                    if (i > 0) {
                        placeholders.append(',');
                    }
                    placeholders.append('?');
                    selectionArgs[i] = cleanNames.get(i);
                }
                selectionArgs[cleanNames.size()] = "%Telegram%";
                final String selection = MediaStore.MediaColumns.DISPLAY_NAME + " IN (" + placeholders + ") AND "
                        + MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";

                for (Uri collection : collections) {
                    Cursor cursor = null;
                    try {
                        cursor = resolver.query(collection, projection, selection, selectionArgs, null);
                        if (cursor != null) {
                            while (cursor.moveToNext()) {
                                final long id = cursor.getLong(0);
                                final long size = Math.max(0L, cursor.getLong(1));
                                final Uri itemUri = ContentUris.withAppendedId(collection, id);
                                try {
                                    final int rows = resolver.delete(itemUri, null, null);
                                    if (rows > 0) {
                                        deleted += rows;
                                        bytes += size;
                                    }
                                } catch (SecurityException ignored) {
                                    // Owned by another app under Scoped Storage; skip silently.
                                }
                            }
                        }
                    } catch (Throwable e) {
                        FileLog.e(e);
                    } finally {
                        if (cursor != null) {
                            cursor.close();
                        }
                    }
                }
            }
        } else {
            final File[] dirs = new File[]{
                    new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Telegram"),
                    new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Telegram"),
                    new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Telegram"),
                    new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Telegram")
            };
            for (File dir : dirs) {
                if (!dir.exists() || !dir.isDirectory()) {
                    continue;
                }
                for (String name : names) {
                    if (TextUtils.isEmpty(name)) {
                        continue;
                    }
                    final File candidate = new File(dir, name);
                    if (candidate.exists() && candidate.isFile()) {
                        final long size = Math.max(0L, candidate.length());
                        if (candidate.delete()) {
                            deleted++;
                            bytes += size;
                        }
                    }
                }
            }
        }
        return new long[]{deleted, bytes};
    }
}
