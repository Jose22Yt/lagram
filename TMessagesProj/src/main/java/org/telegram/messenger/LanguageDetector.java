package org.telegram.messenger;

public class LanguageDetector {
    public interface StringCallback {
        void run(String str);
    }
    public interface ExceptionCallback {
        void run(Exception e);
    }

    public static boolean hasSupport() {
        return true;
    }

    public static void detectLanguage(String text, StringCallback onSuccess, ExceptionCallback onFail) {
        detectLanguage(text, onSuccess, onFail, false);
    }

    public static void detectLanguage(String text, StringCallback onSuccess, ExceptionCallback onFail, boolean initializeFirst) {
        Utilities.globalQueue.postRunnable(() -> detectLanguageInternal(text, onSuccess, onFail, initializeFirst));
    }

    private static void detectLanguageInternal(String text, StringCallback onSuccess, ExceptionCallback onFail, boolean initializeFirst) {
        try {
            if (initializeFirst) {
                com.google.mlkit.common.sdkinternal.MlKitContext.zza(ApplicationLoader.applicationContext);
            }
            com.google.mlkit.nl.languageid.LanguageIdentification.getClient()
                .identifyLanguage(text)
                .addOnSuccessListener(str -> {
                    if (onSuccess != null) {
                        AndroidUtilities.runOnUIThread(() -> onSuccess.run(str));
                    }
                })
                .addOnFailureListener(e -> {
                    if (onFail != null) {
                        AndroidUtilities.runOnUIThread(() -> onFail.run(e));
                    }
                });
        } catch (IllegalStateException e) {
            if (!initializeFirst) {
                detectLanguageInternal(text, onSuccess, onFail, true);
            } else {
                if (onFail != null) {
                    AndroidUtilities.runOnUIThread(() -> onFail.run(e));
                }
                FileLog.e(e, false);
            }
        } catch (Exception e) {
            if (onFail != null) {
                AndroidUtilities.runOnUIThread(() -> onFail.run(e));
            }
            FileLog.e(e);
        } catch (Throwable t) {
            if (onFail != null) {
                AndroidUtilities.runOnUIThread(() -> onFail.run(null));
            }
            FileLog.e(t, false);
        }
    }
}
