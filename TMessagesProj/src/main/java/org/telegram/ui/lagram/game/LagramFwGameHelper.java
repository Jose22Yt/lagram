package org.telegram.ui.lagram.game;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;

import java.util.Locale;

/**
 * Shared helpers for Fire & Water embedded inside LaGram 1-to-1 chats.
 */
public final class LagramFwGameHelper {

    public static final String PREFS_NAME = "lagram_fw_game";
    public static final String KEY_SERVER_URL = "server_url";
    public static final String DEFAULT_SERVER_URL = "wss://lagram-fw-server.lagram-fw.workers.dev/ws";
    public static final String INVITE_TAG_PREFIX = "#lagram_fw_";

    private LagramFwGameHelper() {
    }

    /**
     * Only enabled in standard 1-to-1 private chats with another real user.
     * Excludes bots, deleted users, Telegram service/support/anonymous/OAuth/reply accounts.
     */
    public static boolean canLaunchInChat(
            TLRPC.User currentUser,
            TLRPC.Chat currentChat,
            TLRPC.EncryptedChat encryptedChat
    ) {
        if (currentChat != null || encryptedChat != null || currentUser == null) {
            return false;
        }
        if (currentUser.id <= 0 || currentUser.bot || currentUser.support) {
            return false;
        }
        if (UserObject.isUserSelf(currentUser)
                || UserObject.isDeleted(currentUser)
                || UserObject.isService(currentUser.id)
                || UserObject.isReplyUser(currentUser)
                || UserObject.isAnonymous(currentUser)) {
            return false;
        }
        return currentUser.id != UserObject.VERIFY
                && currentUser.id != UserObject.REPLY_BOT
                && currentUser.id != UserObject.OAUTH;
    }

    /**
     * Parses a LaGram Fire & Water invitation hashtag (e.g. "#lagram_fw_7") into a level 1..50,
     * or returns 0 if the tag is not a valid invitation.
     */
    public static int parseInviteLevel(String hashtag) {
        if (TextUtils.isEmpty(hashtag) || hashtag.length() <= INVITE_TAG_PREFIX.length()) {
            return 0;
        }
        String lower = hashtag.trim().toLowerCase(Locale.ROOT);
        if (!lower.startsWith(INVITE_TAG_PREFIX)) {
            return 0;
        }
        String numPart = lower.substring(INVITE_TAG_PREFIX.length());
        try {
            int level = Integer.parseInt(numPart);
            return (level >= 1 && level <= 50) ? level : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Deterministic pair identifier: always identical regardless of who opens the chat first.
     */
    public static String computePairId(long myUserId, long peerUserId) {
        long lo = Math.min(myUserId, peerUserId);
        long hi = Math.max(myUserId, peerUserId);
        return "fw_" + lo + "_" + hi;
    }

    public static String getDisplayName(TLRPC.User user, String fallback) {
        if (user == null) {
            return fallback;
        }
        String name = UserObject.getFirstName(user);
        if (TextUtils.isEmpty(name)) {
            name = UserObject.getUserName(user);
        }
        return TextUtils.isEmpty(name) ? fallback : name;
    }

    public static String getServerUrl(Context context) {
        if (context == null) {
            return DEFAULT_SERVER_URL;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String url = prefs.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL);
        return TextUtils.isEmpty(url) ? DEFAULT_SERVER_URL : url.trim();
    }

    public static void setServerUrl(Context context, String url) {
        if (context == null) {
            return;
        }
        String clean = url == null ? "" : url.trim();
        if (!clean.isEmpty() && !clean.startsWith("ws://") && !clean.startsWith("wss://")) {
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_SERVER_URL, clean.isEmpty() ? DEFAULT_SERVER_URL : clean).apply();
    }

    public static boolean isProductionServerConfigured(Context context) {
        String url = getServerUrl(context);
        return url.startsWith("wss://") && !url.contains("127.0.0.1") && !url.contains("localhost");
    }

    private static final int MAX_CACHE_VALUE_CHARS = 65536;
    private static final String KEY_ASSET_CACHE_VERSION = "asset_cache_version";
    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> SAVED_LEVEL_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static void saveLocalCache(Context context, String key, String jsonValue) {
        if (context == null || TextUtils.isEmpty(key)) {
            return;
        }
        String safeKey = key.length() > 128 ? key.substring(0, 128) : key;
        String safeVal = jsonValue == null ? "" : jsonValue;
        if (safeVal.length() > MAX_CACHE_VALUE_CHARS) {
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString("cache_" + safeKey, safeVal).apply();
        if (safeKey.startsWith("prog_")) {
            Integer parsed = parseSavedLevel(safeVal);
            if (parsed != null) {
                SAVED_LEVEL_CACHE.put(safeKey.substring(5), parsed);
            } else {
                SAVED_LEVEL_CACHE.remove(safeKey.substring(5));
            }
        }
    }

    public static String loadLocalCache(Context context, String key) {
        if (context == null || TextUtils.isEmpty(key)) {
            return "";
        }
        String safeKey = key.length() > 128 ? key.substring(0, 128) : key;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString("cache_" + safeKey, "");
    }

    public static boolean needsAssetCacheReset(Context context, String currentVersion) {
        if (context == null || TextUtils.isEmpty(currentVersion)) {
            return true;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = prefs.getString(KEY_ASSET_CACHE_VERSION, "");
        if (currentVersion.equals(saved)) {
            return false;
        }
        prefs.edit().putString(KEY_ASSET_CACHE_VERSION, currentVersion).apply();
        return true;
    }

    private static Integer parseSavedLevel(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return null;
        }
        try {
            JSONObject obj = new JSONObject(raw);
            int last = obj.optInt("lastLevel", 0);
            int unlocked = obj.optInt("unlockedLevel", 0);
            int lv = last >= 1 ? last : unlocked;
            return (lv >= 1 && lv <= 50) ? lv : 0;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Reads cached pair progress without network access so the chat menu can show current level.
     * Memoized in memory to avoid parsing JSON on the main thread during every ChatActivity.onResume().
     */
    public static int getSavedDisplayLevel(Context context, long myUserId, long peerUserId) {
        if (context == null || myUserId <= 0 || peerUserId <= 0 || myUserId == peerUserId) {
            return 0;
        }
        String pairId = computePairId(myUserId, peerUserId);
        Integer cached = SAVED_LEVEL_CACHE.get(pairId);
        if (cached != null) {
            return cached;
        }
        String raw = loadLocalCache(context, "prog_" + pairId);
        Integer parsed = parseSavedLevel(raw);
        int result = parsed != null ? parsed : 0;
        SAVED_LEVEL_CACHE.put(pairId, result);
        return result;
    }

    public static String getMenuTitle(Context context, long myUserId, long peerUserId) {
        int lv = getSavedDisplayLevel(context, myUserId, peerUserId);
        return lv >= 1 ? LocaleController.formatString(R.string.LagramFwGameLevelFormat, lv) : "Fire & Water";
    }

    public static String buildInviteText(String senderName, int levelNum) {
        int safeLevel = Math.max(1, Math.min(50, levelNum));
        String tag = INVITE_TAG_PREFIX + safeLevel;
        if (TextUtils.isEmpty(senderName)) {
            return LocaleController.formatString(R.string.LagramFwGameInviteFallback, safeLevel, tag);
        }
        return LocaleController.formatString(R.string.LagramFwGameInviteFormat, senderName, safeLevel, tag);
    }
}
