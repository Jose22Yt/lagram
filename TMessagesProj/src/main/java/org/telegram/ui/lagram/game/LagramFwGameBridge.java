package org.telegram.ui.lagram.game;

import android.content.Context;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;

import java.lang.ref.WeakReference;

/**
 * Native JS bridge exposed as window.LagramFwBridge inside the game WebView.
 * Uses WeakReferences and explicit release() so Chromium JavaBridge cannot leak the Fragment.
 * Mirrors fw_game/shared/protocol.json 1:1.
 */
public class LagramFwGameBridge {

    public interface HostCallback {
        void onInviteRequested(int levelNum);
        void onCloseRequested();
        void onMinimizeRequested();
        void onToggleOrientationRequested();
    }

    private final Context context;
    private WeakReference<View> hapticViewRef;
    private WeakReference<HostCallback> callbackRef;
    private final long myUserId;
    private final String myName;
    private final long peerUserId;
    private final String peerName;
    private final String pairId;
    private final String theme;
    private final int requestedLevel;

    public LagramFwGameBridge(
            Context context,
            View hapticView,
            HostCallback callback,
            long myUserId,
            String myName,
            long peerUserId,
            String peerName,
            String pairId,
            boolean isDark,
            int requestedLevel
    ) {
        this.context = context.getApplicationContext();
        this.hapticViewRef = new WeakReference<>(hapticView);
        this.callbackRef = new WeakReference<>(callback);
        this.myUserId = myUserId;
        this.myName = myName;
        this.peerUserId = peerUserId;
        this.peerName = peerName;
        this.pairId = pairId;
        this.theme = isDark ? "dark" : "light";
        this.requestedLevel = requestedLevel;
    }

    void bind(View view, HostCallback host) {
        hapticViewRef = new WeakReference<>(view);
        callbackRef = new WeakReference<>(host);
    }

    @JavascriptInterface
    public void minimizeGame() {
        AndroidUtilities.runOnUIThread(() -> {
            HostCallback cb = callbackRef.get();
            if (cb != null) cb.onMinimizeRequested();
        });
    }

    public void release() {
        hapticViewRef.clear();
        callbackRef.clear();
    }

    @JavascriptInterface
    public String getContextInfo() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("myUserId", String.valueOf(myUserId));
            obj.put("myName", myName);
            obj.put("peerUserId", String.valueOf(peerUserId));
            obj.put("peerName", peerName);
            obj.put("pairId", pairId);
            obj.put("serverUrl", LagramFwGameHelper.getServerUrl(context));
            obj.put("theme", theme);
            try {
                String lang = org.telegram.messenger.LocaleController.getInstance().getCurrentLocale().getLanguage();
                if (lang != null && !lang.isEmpty()) {
                    obj.put("lang", lang);
                }
            } catch (Throwable ignore) {
                // default to browser language
            }
            if (requestedLevel >= 1 && requestedLevel <= 50) {
                obj.put("requestedLevel", requestedLevel);
            }
            return obj.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    @JavascriptInterface
    public void haptic(String kind) {
        final View view = hapticViewRef.get();
        if (view == null) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            View v = hapticViewRef.get();
            if (v == null || !v.isAttachedToWindow()) {
                return;
            }
            int feedback;
            if ("heavy".equals(kind)) {
                feedback = HapticFeedbackConstants.LONG_PRESS;
            } else if ("medium".equals(kind)) {
                feedback = HapticFeedbackConstants.VIRTUAL_KEY;
            } else {
                feedback = HapticFeedbackConstants.KEYBOARD_TAP;
            }
            try {
                v.performHapticFeedback(feedback, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
            } catch (Exception ignore) {
                // ignore devices without vibrator
            }
        });
    }

    @JavascriptInterface
    public void sendInviteToChat(int levelNum) {
        AndroidUtilities.runOnUIThread(() -> {
            HostCallback cb = callbackRef.get();
            if (cb != null) {
                cb.onInviteRequested(levelNum);
            }
        });
    }

    @JavascriptInterface
    public void saveLocalCache(String key, String jsonValue) {
        LagramFwGameHelper.saveLocalCache(context, key, jsonValue);
    }

    @JavascriptInterface
    public String loadLocalCache(String key) {
        return LagramFwGameHelper.loadLocalCache(context, key);
    }

    @JavascriptInterface
    public void closeGame() {
        AndroidUtilities.runOnUIThread(() -> {
            HostCallback cb = callbackRef.get();
            if (cb != null) {
                cb.onCloseRequested();
            }
        });
    }

    @JavascriptInterface
    public void toggleOrientation() {
        AndroidUtilities.runOnUIThread(() -> {
            HostCallback cb = callbackRef.get();
            if (cb != null) {
                cb.onToggleOrientationRequested();
            }
        });
    }
}
