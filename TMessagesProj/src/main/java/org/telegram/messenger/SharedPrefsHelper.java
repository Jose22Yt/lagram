package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

public class SharedPrefsHelper {
    private static String WEB_VIEW_SHOWN_DIALOG_FORMAT = "confirm_shown_%d_%d";

    private static SharedPreferences webViewBotsPrefs;

    public static synchronized void init(Context ctx) {
        webViewBotsPrefs = ctx.getSharedPreferences("webview_bots", Context.MODE_PRIVATE);
    }

    public static boolean isWebViewConfirmShown(int currentAccount, long botId) {
        return getWebViewBotsPrefs().getBoolean(String.format(WEB_VIEW_SHOWN_DIALOG_FORMAT, currentAccount, botId), false);
    }

    public static void setWebViewConfirmShown(int currentAccount, long botId, boolean shown) {
        getWebViewBotsPrefs().edit().putBoolean(String.format(WEB_VIEW_SHOWN_DIALOG_FORMAT, currentAccount, botId), shown).apply();
    }

    public static void cleanupAccount(int account) {
        // Cleanup must also work if no web view was opened in this process.
        SharedPreferences prefs = getWebViewBotsPrefs();
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith("confirm_shown_" + account + "_")) {
                editor.remove(key);
            }
        }
        editor.apply();
    }

    public static synchronized SharedPreferences getWebViewBotsPrefs() {
        if (webViewBotsPrefs == null) {
            init(ApplicationLoader.applicationContext);
        }
        return webViewBotsPrefs;
    }
}
