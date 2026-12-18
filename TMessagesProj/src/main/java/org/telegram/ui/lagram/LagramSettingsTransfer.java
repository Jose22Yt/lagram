package org.telegram.ui.lagram;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Zero-overhead settings transfer helper for Lagram.settings files.
 * All file I/O and JSON validation run off the UI thread on Utilities.globalQueue.
 */
public final class LagramSettingsTransfer {

    public static final String DEFAULT_FILENAME = "Lagram.settings";
    public static final String FILE_EXTENSION = ".settings";
    public static final int MAX_SETTINGS_FILE_BYTES = 512 * 1024;

    private static volatile boolean pendingRead;
    private static volatile boolean applying;

    private LagramSettingsTransfer() {
    }

    /**
     * Fast, zero-allocation suffix check for ".settings" files.
     */
    public static boolean isSettingsFileName(String fileName) {
        if (fileName == null) {
            return false;
        }
        int len = fileName.length();
        int extLen = FILE_EXTENSION.length();
        return len > extLen && fileName.regionMatches(true, len - extLen, FILE_EXTENSION, 0, extLen);
    }

    /**
     * Attempts to intercept a tapped ".settings" document. Returns true if the file matches
     * the extension and size bounds and was dispatched for async validation; otherwise false
     * immediately with zero I/O on the UI thread.
     */
    public static boolean tryOpenSettingsFile(
            File file,
            String displayName,
            Activity activity,
            Theme.ResourcesProvider resourcesProvider,
            Runnable fallbackOpen
    ) {
        if (file == null || activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return false;
        }
        if (!isSettingsFileName(displayName) && !isSettingsFileName(file.getName())) {
            return false;
        }
        if (!file.exists() || !file.isFile()) {
            return false;
        }
        long length = file.length();
        if (length <= 0 || length > MAX_SETTINGS_FILE_BYTES) {
            return false;
        }

        if (pendingRead || applying) {
            return true;
        }
        pendingRead = true;
        final String resolvedName = !TextUtils.isEmpty(displayName) ? displayName : file.getName();
        Utilities.globalQueue.postRunnable(() -> {
            String readContent = null;
            boolean isValid = false;
            try {
                readContent = readFileBounded(file, MAX_SETTINGS_FILE_BYTES);
                isValid = readContent != null && LagramConfig.isValidSettingsJson(readContent);
            } catch (Throwable e) {
                FileLog.e(e);
            }
            final String content = readContent;
            final boolean valid = isValid;
            AndroidUtilities.runOnUIThread(() -> {
                pendingRead = false;
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (valid) {
                    showApplyDialog(activity, resourcesProvider, resolvedName, content);
                } else if (fallbackOpen != null) {
                    try {
                        fallbackOpen.run();
                    } catch (Throwable e) {
                        FileLog.e(e);
                    }
                }
            });
        });
        return true;
    }

    /**
     * Shows a minimal native confirmation dialog with only Apply & Restart / Cancel.
     */
    public static void showApplyDialog(
            Activity activity,
            Theme.ResourcesProvider resourcesProvider,
            String fileName,
            String jsonContent
    ) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || TextUtils.isEmpty(jsonContent)) {
            return;
        }
        String label = !TextUtils.isEmpty(fileName) ? fileName : DEFAULT_FILENAME;
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, resourcesProvider);
        builder.setTitle(LocaleController.getString(R.string.LagramSettingsApplyTitle));
        builder.setMessage(LocaleController.formatString(R.string.LagramSettingsApplyMessage, label));
        builder.setPositiveButton(LocaleController.getString(R.string.LagramApplyAndRestart), (dialog, which) -> {
            if (applying) {
                return;
            }
            applying = true;
            Utilities.globalQueue.postRunnable(() -> {
                boolean ok = false;
                try {
                    ok = LagramConfig.importBackupFileJson(jsonContent);
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                final boolean applied = ok;
                AndroidUtilities.runOnUIThread(() -> {
                    if (applied) {
                        restartLagram(activity);
                    } else {
                        applying = false;
                        if (!activity.isFinishing() && !activity.isDestroyed()) {
                            Toast.makeText(activity, LocaleController.getString(R.string.LagramImportFailedToast), Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            });
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        try {
            builder.show();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /**
     * Writes the complete Lagram settings backup to cache as Lagram.settings.
     * Must be invoked on a background thread (Utilities.globalQueue).
     */
    public static File writeExportFileToCache() {
        try {
            File cacheDir = AndroidUtilities.getCacheDir();
            if (cacheDir == null) {
                return null;
            }
            if (!cacheDir.exists()) {
                cacheDir.mkdirs();
            }
            File outFile = new File(cacheDir, DEFAULT_FILENAME);
            File tmpFile = new File(cacheDir, DEFAULT_FILENAME + ".tmp");
            String json = LagramConfig.exportBackupFileJson();
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(tmpFile, false)) {
                fos.write(bytes);
                fos.flush();
            }
            if (!tmpFile.renameTo(outFile)) {
                try (FileOutputStream fos = new FileOutputStream(outFile, false)) {
                    fos.write(bytes);
                    fos.flush();
                }
                //noinspection ResultOfMethodCallIgnored
                tmpFile.delete();
            }
            return outFile;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    /**
     * Cleanly restarts Lagram after synchronous preference commit so every setting applies cleanly.
     */
    public static void restartLagram(Activity activity) {
        Context ctx = activity != null ? activity : ApplicationLoader.applicationContext;
        if (ctx == null) {
            applying = false;
            return;
        }
        try {
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
            if (launch != null && launch.getComponent() != null) {
                Intent restartIntent = Intent.makeRestartActivityTask(launch.getComponent());
                restartIntent.setPackage(ctx.getPackageName());
                ctx.startActivity(restartIntent);
            } else if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                ctx.startActivity(launch);
            }
            if (activity != null && !activity.isFinishing()) {
                activity.finishAffinity();
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        // Brief handoff delay so Android 14-17 / HyperOS ATMS commits the restart task before process exit
        AndroidUtilities.runOnUIThread(() -> {
            android.os.Process.killProcess(android.os.Process.myPid());
            Runtime.getRuntime().exit(0);
        }, 150);
    }

    private static String readFileBounded(File file, int maxBytes) {
        try (FileInputStream fis = new FileInputStream(file)) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream((int) Math.min(file.length(), 16384));
            byte[] buf = new byte[8192];
            int total = 0;
            int read;
            while ((read = fis.read(buf)) != -1) {
                total += read;
                if (total > maxBytes) {
                    return null;
                }
                baos.write(buf, 0, read);
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }
}
