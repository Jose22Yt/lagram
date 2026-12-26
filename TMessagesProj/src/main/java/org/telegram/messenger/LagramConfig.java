// Lagram Turbo configuration & settings
package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ReplacementSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class LagramConfig {
    private static final String PREFS_NAME = "lagram_config";
    private static volatile boolean loaded;

    // Animation speed modes
    public static final int ANIM_SPEED_NORMAL = 0;
    public static final int ANIM_SPEED_FAST = 1;
    public static final int ANIM_SPEED_INSTANT = 2;

    // Download speed boost levels
    public static final int DOWNLOAD_BOOST_OFF = 0;
    public static final int DOWNLOAD_BOOST_FAST = 1;
    public static final int DOWNLOAD_BOOST_EXTREME = 2;

    // Double tap actions
    public static final int DOUBLE_TAP_REACTION = 0;
    public static final int DOUBLE_TAP_REPLY = 1;
    public static final int DOUBLE_TAP_COPY = 2;
    public static final int DOUBLE_TAP_FORWARD = 3;
    public static final int DOUBLE_TAP_EDIT = 4;
    public static final int DOUBLE_TAP_SAVE = 5;
    public static final int DOUBLE_TAP_NONE = 6;

    // Opexgram Message Focus menu styles
    public static final int FOCUS_STYLE_LIST = 0;
    public static final int FOCUS_STYLE_TILES = 1;
    public static final int FOCUS_STYLE_CAPSULE = 2;

    // Folder tab styles
    public static final int FOLDER_TABS_ICON_AND_TEXT = 0;
    public static final int FOLDER_TABS_ICON_ONLY = 1;
    public static final int FOLDER_TABS_TEXT_ONLY = 2;

    // Delete message effects
    public static final int DELETE_EFFECT_DEFAULT = 0;
    public static final int DELETE_EFFECT_THANOS = 1;
    public static final int DELETE_EFFECT_SHARDS = 2;
    public static final int DELETE_EFFECT_PORTAL = 3;

    // Haptics levels
    public static final int HAPTICS_OFF = 0;
    public static final int HAPTICS_SOFT = 1;
    public static final int HAPTICS_NORMAL = 2;
    public static final int HAPTICS_STRONG = 3;

    // Per-chat Ghost override tri-state
    public static final int GHOST_OVERRIDE_INHERIT = -1;
    public static final int GHOST_OVERRIDE_OFF = 0;
    public static final int GHOST_OVERRIDE_ON = 1;

    // Ghost Mode quick profiles
    public static final int GHOST_PROFILE_TOTAL_STEALTH = 0;
    public static final int GHOST_PROFILE_READ_ONLY = 1;
    public static final int GHOST_PROFILE_SILENT_NINJA = 2;

    // Deleted message bubble styles
    public static final int DELETED_BUBBLE_LABEL_ONLY = 0;
    public static final int DELETED_BUBBLE_TINTED = 1;
    public static final int DELETED_BUBBLE_DASHED_BORDER = 2;
    public static final int DELETED_BUBBLE_TRANSLUCENT = 3;

    // Deleted message label styles
    public static final int DELETED_LABEL_TEXT_TIME = 0;
    public static final int DELETED_LABEL_TRASH_TEXT = 1;
    public static final int DELETED_LABEL_GHOST_TEXT = 2;
    public static final int DELETED_LABEL_ICON_ONLY = 3;

    // Fast translation engines
    public static final int TRANSLATE_ENGINE_AUTO = 0;
    public static final int TRANSLATE_ENGINE_TELEGRAM = 1;
    public static final int TRANSLATE_ENGINE_FAST_ALT = 2;

    public static final class ChatGhostConfig {
        public int ghostEnabled = GHOST_OVERRIDE_INHERIT;
        public int dontReadMessages = GHOST_OVERRIDE_INHERIT;
        public int dontReadContents = GHOST_OVERRIDE_INHERIT;
        public int dontSendTyping = GHOST_OVERRIDE_INHERIT;
        public int dontSendOnline = GHOST_OVERRIDE_INHERIT;
        public int hideIncoming = GHOST_OVERRIDE_INHERIT;
        public int sendSilent = GHOST_OVERRIDE_INHERIT;
        public int markReadOnSend = GHOST_OVERRIDE_INHERIT;

        public boolean isAllInherit() {
            return ghostEnabled == GHOST_OVERRIDE_INHERIT
                    && dontReadMessages == GHOST_OVERRIDE_INHERIT
                    && dontReadContents == GHOST_OVERRIDE_INHERIT
                    && dontSendTyping == GHOST_OVERRIDE_INHERIT
                    && dontSendOnline == GHOST_OVERRIDE_INHERIT
                    && hideIncoming == GHOST_OVERRIDE_INHERIT
                    && sendSilent == GHOST_OVERRIDE_INHERIT
                    && markReadOnSend == GHOST_OVERRIDE_INHERIT;
        }

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                if (ghostEnabled != GHOST_OVERRIDE_INHERIT) o.put("g", ghostEnabled);
                if (dontReadMessages != GHOST_OVERRIDE_INHERIT) o.put("r", dontReadMessages);
                if (dontReadContents != GHOST_OVERRIDE_INHERIT) o.put("c", dontReadContents);
                if (dontSendTyping != GHOST_OVERRIDE_INHERIT) o.put("t", dontSendTyping);
                if (dontSendOnline != GHOST_OVERRIDE_INHERIT) o.put("o", dontSendOnline);
                if (hideIncoming != GHOST_OVERRIDE_INHERIT) o.put("h", hideIncoming);
                if (sendSilent != GHOST_OVERRIDE_INHERIT) o.put("s", sendSilent);
                if (markReadOnSend != GHOST_OVERRIDE_INHERIT) o.put("m", markReadOnSend);
            } catch (Exception ignored) {
            }
            return o;
        }

        public static ChatGhostConfig fromJson(JSONObject o) {
            ChatGhostConfig cfg = new ChatGhostConfig();
            if (o == null) return cfg;
            cfg.ghostEnabled = clampTri(o.optInt("g", GHOST_OVERRIDE_INHERIT));
            cfg.dontReadMessages = clampTri(o.optInt("r", GHOST_OVERRIDE_INHERIT));
            cfg.dontReadContents = clampTri(o.optInt("c", GHOST_OVERRIDE_INHERIT));
            cfg.dontSendTyping = clampTri(o.optInt("t", GHOST_OVERRIDE_INHERIT));
            cfg.dontSendOnline = clampTri(o.optInt("o", GHOST_OVERRIDE_INHERIT));
            cfg.hideIncoming = clampTri(o.optInt("h", GHOST_OVERRIDE_INHERIT));
            cfg.sendSilent = clampTri(o.optInt("s", GHOST_OVERRIDE_INHERIT));
            cfg.markReadOnSend = clampTri(o.optInt("m", GHOST_OVERRIDE_INHERIT));
            return cfg;
        }

        private static int clampTri(int v) {
            if (v < GHOST_OVERRIDE_INHERIT || v > GHOST_OVERRIDE_ON) return GHOST_OVERRIDE_INHERIT;
            return v;
        }
    }

    // Appearance & UI
    public static boolean ios27BottomBar = true;
    public static boolean amoledSettingsBackdrop = true;
    public static boolean homeChatMosaicEnabled = false;
    public static boolean materialExpressiveStyleEnabled = true;
    public static boolean m3eDynamicWallpaperColor = false;
    public static boolean wavyLoadingEnabled = true;
    public static boolean wavyLoadingDownloads = true;
    public static boolean wavyMusicSeekBar = true;
    public static boolean musicAmbientLightEnabled = true;
    public static boolean wavyLoadingExtended = false;
    public static int homeChatMosaicGapDp = 1;
    public static int homeChatMosaicOuterRadiusDp = 29;
    public static int homeChatMosaicInnerRadiusDp = 6;
    public static int homeChatMosaicSideMarginDp = 12;
    public static int homeChatMosaicGroupGapDp = 12;
    public static int animationSpeed = ANIM_SPEED_FAST;
    public static boolean hideStories = false;
    public static boolean hideStoriesInProfile = false;
    public static boolean hideStoryPosting = false;
    public static boolean hideAllChatsFolder = false;
    public static boolean hidePhoneNumber = false;
    public static boolean hideTelegramBloat = false;
    public static boolean showSecondsInTime = false;
    public static boolean showIdAndDc = true;
    public static boolean idFormatBotApi = false;
    public static boolean useSystemFonts = false;
    public static boolean showBubbleTails = true;
    public static boolean glassMessages = false;
    public static int glassMessagesAlpha = 75;
    public static int glassSideBlackRim = 100;
    public static int glassTopBottomWhiteRim = 100;
    public static int glassInteriorFill = 50;
    public static int glassSpatialCoreWarp = 100;
    public static int glassSpatialTwist = 100;
    public static int glassEdgeBend = 38;
    public static int glassRimSoftness = 72;
    public static int glassLightHighlight = 100;
    public static int glassDarkHighlight = 100;
    public static boolean glassCleanCorners = true;
    public static boolean glassCircularCurve = true;
    public static int glassPreset = 0;
    public static boolean harmonyLightInBlurMode = false;
    public static volatile int liquidGlassTuningVersion = 1;
    public static final int TICK_STYLE_DEFAULT = 0;
    public static final int TICK_STYLE_FLUID = 1;
    public static final int TICK_STYLE_CRYSTAL = 2;

    public static boolean glassMessagesBorder = true;
    public static final int BUBBLE_GLASS_STYLE_CLASSIC = 0;
    public static final int BUBBLE_GLASS_STYLE_HALO_TOP = 1;
    public static final int BUBBLE_GLASS_STYLE_IOS27_WALLPAPER = 2;
    public static int glassMessagesStyle = BUBBLE_GLASS_STYLE_CLASSIC;
    public static int messageTickStyle = TICK_STYLE_DEFAULT;
    public static boolean chatEdgeBlur = false;
    public static int folderTabsStyle = FOLDER_TABS_ICON_AND_TEXT;
    public static boolean showFolderCounters = true;
    public static boolean rememberLastFolder = false;

    // Main Bottom Navigation Bar Customization (inspired by Bottom Bar Customizer)
    public static final int MAIN_TABS_WIDTH_AUTO = 0;
    public static final int MAIN_TABS_WIDTH_COMPACT = 1;
    public static final int MAIN_TABS_WIDTH_WIDE = 2;

    public static final int MAIN_TABS_LABEL_ACTIVE_ONLY = 0;
    public static final int MAIN_TABS_LABEL_ALWAYS = 1;
    public static final int MAIN_TABS_LABEL_ICONS_ONLY = 2;

    public static final int MAIN_TABS_PILL_GLASS = 0;
    public static final int MAIN_TABS_PILL_CHIP = 1;
    public static final int MAIN_TABS_PILL_OUTLINE = 2;
    public static final int MAIN_TABS_PILL_SOLID = 3;
    public static final int MAIN_TABS_PILL_TEXT = 4;
    public static final int MAIN_TABS_PILL_M3_EXPRESSIVE = 5;

    public static final int MAIN_TABS_PRESET_CUSTOM = -1;
    public static final int MAIN_TABS_PRESET_CLASSIC = 0;
    public static final int MAIN_TABS_PRESET_MINIMAL = 1;
    public static final int MAIN_TABS_PRESET_ICONS_ONLY = 2;
    public static final int MAIN_TABS_PRESET_FULL = 3;
    public static final int MAIN_TABS_PRESET_EXPANDING = 4;
    public static final int MAIN_TABS_PRESET_M3_EXPRESSIVE = 5;

    public static boolean mainTabsShowContacts = true;
    public static boolean mainTabsShowCalls = false;
    public static boolean mainTabsShowSettings = true;
    public static boolean mainTabsShowMusic = true;
    public static boolean mainTabsShowProfile = true;
    public static boolean mainTabsShowSaved = false;
    public static boolean mainTabsShowLagram = false;
    public static final String MAIN_TABS_ORDER_DEFAULT = "contacts,chats,settings,calls,music,profile,saved,lagram";
    private static final String[] MAIN_TABS_CANONICAL_KEYS = new String[]{"contacts", "chats", "settings", "calls", "music", "profile", "saved", "lagram"};
    public static String mainTabsOrder = MAIN_TABS_ORDER_DEFAULT;
    public static final int CHAT_HEADER_SUBTITLE_FULL = 0;
    public static final int CHAT_HEADER_SUBTITLE_ONLINE_ONLY = 1;
    public static final int CHAT_HEADER_SUBTITLE_HIDDEN = 2;
    public static int chatHeaderStyle = 1;
    public static boolean chatHeaderUnreadCounter = true;
    public static int chatHeaderSubtitleMode = CHAT_HEADER_SUBTITLE_FULL;
    public static boolean chatHeaderQuickCall = false;

    // Profile Redesign (Native Lagram Profile)
    public static final int PROFILE_PALETTE_AUTO = 0;
    public static final int PROFILE_PALETTE_VIVID = 1;
    public static final int PROFILE_PALETTE_DARK = 2;
    public static final int PROFILE_PALETTE_MUTED = 3;

    public static final int PROFILE_RIM_NORMAL = 0;
    public static final int PROFILE_RIM_BRIGHT = 1;
    public static final int PROFILE_RIM_OFF = 2;

    public static boolean profileV2Enabled = true;
    public static boolean profileAdaptiveAvatarColor = false;
    public static int profilePaletteStyle = PROFILE_PALETTE_AUTO;
    public static boolean profileCircularButtons = true;
    public static boolean profileGlassCards = true;
    public static boolean profileLowercaseLabels = true;
    public static boolean profilePressSwell = true;
    public static int profileRimStyle = PROFILE_RIM_NORMAL;
    public static boolean profileFloatingGiftBubbles = false;
    public static boolean profileGiftInteractiveDrag = false;
    public static int profileGiftBubbleSize = 1;
    public static int profileGiftOrbitRadius = 1;
    public static int profileGiftOrbitSpeed = 1;
    public static boolean profileMusicSync = true;
    public static boolean chatHeaderOnlineDot = true;

    public static boolean mainTabsShowLabels = true;
    public static int mainTabsLabelMode = MAIN_TABS_LABEL_ALWAYS;
    public static boolean mainTabsShowBadge = true;
    public static boolean mainTabsShowBottomFade = true;
    public static int mainTabsWidthMode = MAIN_TABS_WIDTH_AUTO;
    public static boolean mainTabsBarGlass = false;
    public static int mainTabsPillStyle = MAIN_TABS_PILL_M3_EXPRESSIVE;
    public static boolean mainTabsPillGlass = false;
    public static boolean mainTabsPillAccentTint = true;

    // Top Folder Tabs customization
    public static final int FOLDER_INDICATOR_GLASS = 0;
    public static final int FOLDER_INDICATOR_PILL = 1;
    public static final int FOLDER_INDICATOR_LINE = 2;
    public static final int FOLDER_INDICATOR_TEXT = 3;
    public static final int FOLDER_INDICATOR_OUTLINE = 4;
    public static final int FOLDER_INDICATOR_DOT = 5;
    public static final int FOLDER_INDICATOR_M3_EXPRESSIVE = 6;

    public static final int FOLDER_CONTAINER_GLASS = 0;
    public static final int FOLDER_CONTAINER_FLAT = 1;
    public static final int FOLDER_CONTAINER_TRANSPARENT = 2;
    public static final int FOLDER_CONTAINER_TINTED = 3;

    public static final int FOLDER_COUNTER_GLASS = 0;
    public static final int FOLDER_COUNTER_FLOATING = 1;
    public static final int FOLDER_COUNTER_DOT = 2;
    public static final int FOLDER_COUNTER_NONE = 3;
    public static final int FOLDER_COUNTER_TEXT = 4;
    public static final int FOLDER_COUNTER_ACCENT = 5;
    public static final int FOLDER_COUNTER_OUTLINE = 6;
    // Backward-compatible aliases
    public static final int FOLDER_COUNTER_PILL = FOLDER_COUNTER_GLASS;
    public static final int FOLDER_COUNTER_COMPACT = FOLDER_COUNTER_FLOATING;

    public static final int FOLDER_PRESET_GLASS = 1;
    public static final int FOLDER_PRESET_CHIPS = 2;
    public static final int FOLDER_PRESET_MINIMAL = 3;
    public static final int FOLDER_PRESET_ICON_TEXT = 4;
    public static final int FOLDER_PRESET_ICONS_ONLY = 5;
    public static final int FOLDER_PRESET_LINE = 6;
    public static final int FOLDER_PRESET_OUTLINE = 7;
    public static final int FOLDER_PRESET_M3_EXPRESSIVE = 8;

    public static final int FOLDER_PILL_LENGTH_LONG = 0;
    public static final int FOLDER_PILL_LENGTH_XL = 1;
    public static final int FOLDER_PILL_LENGTH_SHORT = 2;

    public static final int FOLDER_PILL_SHAPE_CAPSULE = 0;
    public static final int FOLDER_PILL_SHAPE_MORPH = 1;
    public static final int FOLDER_PILL_SHAPE_SQUIRCLE = 2;

    public static final int FOLDER_HARMONY_DEEP = 0;
    public static final int FOLDER_HARMONY_TINT = 1;
    public static final int FOLDER_HARMONY_ANALOG = 2;

    public static int folderTabsIndicator = FOLDER_INDICATOR_M3_EXPRESSIVE;
    public static int folderTabsContainer = FOLDER_CONTAINER_TRANSPARENT;
    public static int folderTabsCounter = FOLDER_COUNTER_ACCENT;
    public static boolean folderTabsCompact = false;
    public static boolean folderTabsCentered = false;
    public static boolean folderTabsGlassEnabled = false;
    public static boolean folderTabsGlassAccentTint = true;
    public static boolean folderTabsAbbreviateCount = true;
    public static int folderTabsPillLength = FOLDER_PILL_LENGTH_LONG;
    public static int folderTabsPillShape = FOLDER_PILL_SHAPE_MORPH;
    public static int folderTabsCounterHarmony = FOLDER_HARMONY_DEEP;
    public static boolean folderTabsIdleCounterAccent = true;

    // Chats & Messages (including Opexgram Message Focus)
    public static boolean messageFocusEnabled = true;
    public static boolean messageFocusBlur = true;
    public static int messageFocusStyle = FOCUS_STYLE_CAPSULE;
    public static int doubleTapAction = DOUBLE_TAP_REACTION;
    public static int doubleTapActionOutgoing = DOUBLE_TAP_REACTION;
    public static int doubleTapActionIncoming = DOUBLE_TAP_REACTION;
    public static boolean hideKeyboardOnScroll = false;
    public static boolean disableNextChannelJump = false;
    public static boolean confirmBeforeCall = true;
    public static boolean confirmBeforeSendSticker = false;
    public static boolean disableVoiceVideoToggle = false;
    public static boolean disableProximitySensor = false;
    public static boolean forwardWithoutQuote = false;
    public static boolean hideShareButtonInChannels = false;
    public static int stickerSize = 14;
    public static int gifSize = 14;
    public static int deleteEffect = DELETE_EFFECT_THANOS;
    public static boolean showPageUpButton = true;
    public static boolean unlimitedSelection = true;
    public static boolean fastSelection = true;
    public static boolean showWeekdayInDate = true;
    public static boolean showForwardTime = true;
    public static boolean showPollPreview = true;
    public static boolean showStickerPackOwner = true;
    public static boolean showForwardsCounter = true;
    public static boolean textAppearAnimation = true;

    // Media & Network
    public static boolean turboDownloads = true;
    public static int downloadSpeedBoost = DOWNLOAD_BOOST_FAST;
    public static boolean turboUploads = true;
    public static boolean sendPhotosInHd = false;
    public static boolean rearCameraForRoundVideo = false;
    public static boolean pauseVideoOnMinimize = false;
    public static boolean autoplayVoiceInRow = true;
    public static boolean autoplayRoundInRow = true;
    public static boolean autoplayMusicInRow = true;
    public static boolean mediaGlow = true;
    public static boolean compactRoundCamera = false;

    // Performance & General
    public static boolean highRefreshRateScroll = true;
    public static boolean disableSponsoredMessages = true;
    public static boolean hideSimilarChannels = false;
    public static int forcePerformanceClass = -1; // -1 = Auto, 0 = Low, 1 = Average, 2 = High
    public static boolean showJoinDate = true;
    public static boolean openArchiveOnPull = true;
    public static int hapticsLevel = HAPTICS_NORMAL;

    // Privacy & Ghost Mode (AyuGram-style)
    public static boolean ghostModeEnabled = false;
    public static boolean ghostDontReadMessages = true;
    public static boolean ghostDontReadContents = false;
    public static boolean ghostDontReadStories = true;
    public static boolean ghostDontReadReactions = true;
    public static boolean ghostDontSendTyping = true;
    public static boolean ghostDontSendOnline = true;
    public static boolean ghostDontSendScreenshot = true;
    public static boolean ghostDontSendChannelViews = false;
    public static boolean ghostSendSilentByDefault = false;
    public static boolean ghostSendOfflineAfterSend = true;
    public static boolean ghostMarkReadOnSend = false;
    public static int ghostReadOnSendDelaySec = 3;
    public static boolean ghostStrictOfflineLock = true;
    public static boolean ghostShowChatShortcut = false;
    public static boolean ghostHideIncomingPreview = false;
    public static String ghostChatOverrides = "{}";
    private static final ConcurrentHashMap<Long, ChatGhostConfig> chatGhostOverridesMap = new ConcurrentHashMap<>();
    public static volatile long activeChatDialogId = 0L;

    // Deleted Bubble & Label Customization
    public static int deletedBubbleStyle = DELETED_BUBBLE_TINTED;
    public static int deletedBubbleTintColor = 0xFFE53935;
    public static int deletedBubbleTintAlpha = 16;
    public static int deletedBubbleOpacity = 82;
    public static String deletedLabelText = "";
    public static int deletedLabelStyle = DELETED_LABEL_TEXT_TIME;
    public static boolean deletedLabelColorize = true;

    // Fast & Optimized Full-Chat Translation
    public static boolean fastChatTranslateEnabled = true;
    public static int fastTranslateEngine = TRANSLATE_ENGINE_AUTO;
    public static boolean fastTranslateUnlockNoPremium = true;
    public static int fastTranslateBatchSize = 30;
    public static boolean fastTranslateCacheEnabled = true;

    // Local History & Anti-Restrictions
    public static boolean saveDeletedMessages = false;
    public static boolean saveEditedMessages = false;
    public static boolean keepDisappearingMedia = true;
    public static boolean allowScreenshots = false;
    public static boolean bypassNoForwards = false;

    private LagramConfig() {}

    /**
     * Kicks off Android's asynchronous SharedPreferences XML load in the background during
     * ApplicationLoader.onCreate() so it overlaps with native library initialization.
     */
    public static void preloadAsync(Context context) {
        if (loaded || context == null) {
            return;
        }
        try {
            context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        } catch (Throwable ignore) {
        }
    }

    public static void ensureLoaded() {
        if (loaded) {
            return;
        }
        final Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return;
        }
        final boolean needHistoryCache;
        synchronized (LagramConfig.class) {
            if (loaded) {
                return;
            }
            final SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

            // Appearance
            ios27BottomBar = prefs.getBoolean("ios27BottomBar", true);
            amoledSettingsBackdrop = prefs.getBoolean("amoledSettingsBackdrop", true);
            homeChatMosaicEnabled = prefs.getBoolean("homeChatMosaicEnabled", false);
            materialExpressiveStyleEnabled = prefs.getBoolean("materialExpressiveStyleEnabled", true);
            m3eDynamicWallpaperColor = prefs.getBoolean("m3eDynamicWallpaperColor", false);
            wavyLoadingEnabled = prefs.getBoolean("wavyLoadingEnabled", true);
            wavyLoadingDownloads = prefs.getBoolean("wavyLoadingDownloads", true);
            wavyMusicSeekBar = prefs.getBoolean("wavyMusicSeekBar", true);
            musicAmbientLightEnabled = prefs.getBoolean("musicAmbientLightEnabled", true);
            wavyLoadingExtended = prefs.getBoolean("wavyLoadingExtended", false);
            homeChatMosaicGapDp = clampInt(prefs.getInt("homeChatMosaicGapDp", 1), 0, 14);
            homeChatMosaicOuterRadiusDp = clampInt(prefs.getInt("homeChatMosaicOuterRadiusDp", 29), 6, 32);
            homeChatMosaicInnerRadiusDp = clampInt(prefs.getInt("homeChatMosaicInnerRadiusDp", 6), 0, 22);
            homeChatMosaicSideMarginDp = clampInt(prefs.getInt("homeChatMosaicSideMarginDp", 12), 0, 20);
            homeChatMosaicGroupGapDp = clampInt(prefs.getInt("homeChatMosaicGroupGapDp", 12), 4, 24);
            animationSpeed = prefs.getInt("animationSpeed", ANIM_SPEED_FAST);
            hideStories = prefs.getBoolean("hideStories", false);
            hideStoriesInProfile = prefs.getBoolean("hideStoriesInProfile", false);
            hideStoryPosting = prefs.getBoolean("hideStoryPosting", false);
            hideAllChatsFolder = prefs.getBoolean("hideAllChatsFolder", false);
            hidePhoneNumber = prefs.getBoolean("hidePhoneNumber", false);
            hideTelegramBloat = prefs.getBoolean("hideTelegramBloat", false);
            showSecondsInTime = prefs.getBoolean("showSecondsInTime", false);
            showIdAndDc = prefs.getBoolean("showIdAndDc", true);
            idFormatBotApi = prefs.getBoolean("idFormatBotApi", false);
            useSystemFonts = prefs.getBoolean("useSystemFonts", false);
            showBubbleTails = prefs.getBoolean("showBubbleTails", true);
            glassMessages = prefs.getBoolean("glassMessages", false);
            glassMessagesAlpha = prefs.getInt("glassMessagesAlpha", 75);
            glassSideBlackRim = clampInt(prefs.getInt("glassSideBlackRim", 100), 0, 100);
            glassTopBottomWhiteRim = clampInt(prefs.getInt("glassTopBottomWhiteRim", 100), 0, 200);
            glassInteriorFill = clampInt(prefs.getInt("glassInteriorFill", 50), 0, 100);
            glassSpatialCoreWarp = clampInt(prefs.getInt("glassSpatialCoreWarp", 100), 0, 200);
            glassSpatialTwist = clampInt(prefs.getInt("glassSpatialTwist", 100), 0, 200);
            glassEdgeBend = clampInt(prefs.getInt("glassEdgeBend", 38), 0, 100);
            glassRimSoftness = clampInt(prefs.getInt("glassRimSoftness", 72), 0, 100);
            glassLightHighlight = clampInt(prefs.getInt("glassLightHighlight", 100), 0, 200);
            glassDarkHighlight = clampInt(prefs.getInt("glassDarkHighlight", 100), 0, 200);
            glassCleanCorners = prefs.getBoolean("glassCleanCorners", true);
            prefs.getBoolean("glassCircularCurve", true);
            glassCircularCurve = true;
            glassPreset = clampInt(prefs.getInt("glassPreset", 0), 0, 5);
            migrateBlurTuningIfNeeded(prefs);
            harmonyLightInBlurMode = prefs.getBoolean("harmonyLightInBlurMode", false);
            glassMessagesBorder = prefs.getBoolean("glassMessagesBorder", true);
            glassMessagesStyle = clampInt(prefs.getInt("glassMessagesStyle", BUBBLE_GLASS_STYLE_CLASSIC), BUBBLE_GLASS_STYLE_CLASSIC, BUBBLE_GLASS_STYLE_IOS27_WALLPAPER);
            messageTickStyle = clampInt(prefs.getInt("messageTickStyle", TICK_STYLE_DEFAULT), TICK_STYLE_DEFAULT, TICK_STYLE_CRYSTAL);
            chatEdgeBlur = prefs.getBoolean("chatEdgeBlur", true);
            folderTabsStyle = prefs.getInt("folderTabsStyle", FOLDER_TABS_ICON_AND_TEXT);
            showFolderCounters = prefs.getBoolean("showFolderCounters", true);
            rememberLastFolder = prefs.getBoolean("rememberLastFolder", false);

            // Main Bottom Navigation Bar
            mainTabsShowContacts = prefs.getBoolean("mainTabsShowContacts", true);
            mainTabsShowCalls = prefs.getBoolean("mainTabsShowCalls", false);
            mainTabsShowSettings = prefs.getBoolean("mainTabsShowSettings", true);
            mainTabsShowMusic = prefs.getBoolean("mainTabsShowMusic", true);
            mainTabsShowProfile = prefs.getBoolean("mainTabsShowProfile", true);
            mainTabsShowSaved = prefs.getBoolean("mainTabsShowSaved", false);
            mainTabsShowLagram = prefs.getBoolean("mainTabsShowLagram", false);
            mainTabsOrder = sanitizeMainTabsOrder(prefs.getString("mainTabsOrder", MAIN_TABS_ORDER_DEFAULT));
            chatHeaderStyle = Math.max(0, Math.min(1, prefs.getInt("chatHeaderStyle", 1)));
            chatHeaderUnreadCounter = prefs.getBoolean("chatHeaderUnreadCounter", true);
            chatHeaderSubtitleMode = Math.max(0, Math.min(2, prefs.getInt("chatHeaderSubtitleMode", CHAT_HEADER_SUBTITLE_FULL)));
            chatHeaderQuickCall = prefs.getBoolean("chatHeaderQuickCall", false);

            // Profile Redesign
            // Native Lagram profile redesign is fixed by default (read keys for parity, enforce clean native defaults).
            prefs.getBoolean("profileV2Enabled", true);
            prefs.getBoolean("profileAdaptiveAvatarColor", false);
            prefs.getInt("profilePaletteStyle", PROFILE_PALETTE_AUTO);
            prefs.getBoolean("profileCircularButtons", true);
            prefs.getBoolean("profileGlassCards", true);
            prefs.getBoolean("profileLowercaseLabels", true);
            prefs.getBoolean("profilePressSwell", true);
            prefs.getInt("profileRimStyle", PROFILE_RIM_NORMAL);
            prefs.getBoolean("profileFloatingGiftBubbles", false);
            prefs.getBoolean("profileGiftInteractiveDrag", false);
            prefs.getInt("profileGiftBubbleSize", 1);
            prefs.getInt("profileGiftOrbitRadius", 1);
            prefs.getInt("profileGiftOrbitSpeed", 1);
            prefs.getBoolean("profileMusicSync", true);
            profileV2Enabled = true;
            profileAdaptiveAvatarColor = false;
            profilePaletteStyle = PROFILE_PALETTE_AUTO;
            profileCircularButtons = true;
            profileGlassCards = true;
            profileLowercaseLabels = true;
            profilePressSwell = true;
            profileRimStyle = PROFILE_RIM_NORMAL;
            profileFloatingGiftBubbles = false;
            profileGiftInteractiveDrag = false;
            profileGiftBubbleSize = 1;
            profileGiftOrbitRadius = 1;
            profileGiftOrbitSpeed = 1;
            profileMusicSync = true;
            chatHeaderOnlineDot = prefs.getBoolean("chatHeaderOnlineDot", true);
            if (prefs.contains("mainTabsLabelMode")) {
                mainTabsLabelMode = clampInt(prefs.getInt("mainTabsLabelMode", MAIN_TABS_LABEL_ACTIVE_ONLY), MAIN_TABS_LABEL_ACTIVE_ONLY, MAIN_TABS_LABEL_ICONS_ONLY);
                mainTabsShowLabels = mainTabsLabelMode != MAIN_TABS_LABEL_ICONS_ONLY;
            } else if (prefs.contains("mainTabsShowLabels")) {
                mainTabsShowLabels = prefs.getBoolean("mainTabsShowLabels", true);
                mainTabsLabelMode = mainTabsShowLabels ? MAIN_TABS_LABEL_ALWAYS : MAIN_TABS_LABEL_ICONS_ONLY;
            } else {
                mainTabsLabelMode = MAIN_TABS_LABEL_ACTIVE_ONLY;
                mainTabsShowLabels = true;
            }
            mainTabsShowBadge = prefs.getBoolean("mainTabsShowBadge", true);
            mainTabsShowBottomFade = prefs.getBoolean("mainTabsShowBottomFade", true);
            mainTabsWidthMode = clampInt(prefs.getInt("mainTabsWidthMode", MAIN_TABS_WIDTH_AUTO), MAIN_TABS_WIDTH_AUTO, MAIN_TABS_WIDTH_WIDE);
            mainTabsBarGlass = prefs.getBoolean("mainTabsBarGlass", false);
            mainTabsPillStyle = clampInt(prefs.getInt("mainTabsPillStyle", MAIN_TABS_PILL_M3_EXPRESSIVE), MAIN_TABS_PILL_GLASS, MAIN_TABS_PILL_M3_EXPRESSIVE);
            mainTabsPillGlass = prefs.getBoolean("mainTabsPillGlass", false);
            mainTabsPillAccentTint = prefs.getBoolean("mainTabsPillAccentTint", true);
            folderTabsIndicator = clampInt(prefs.getInt("folderTabsIndicator", FOLDER_INDICATOR_M3_EXPRESSIVE), FOLDER_INDICATOR_GLASS, FOLDER_INDICATOR_M3_EXPRESSIVE);
            folderTabsContainer = clampInt(prefs.getInt("folderTabsContainer", FOLDER_CONTAINER_TRANSPARENT), FOLDER_CONTAINER_GLASS, FOLDER_CONTAINER_TINTED);
            folderTabsCounter = clampInt(prefs.getInt("folderTabsCounter", FOLDER_COUNTER_ACCENT), FOLDER_COUNTER_PILL, FOLDER_COUNTER_OUTLINE);
            folderTabsCompact = prefs.getBoolean("folderTabsCompact", false);
            folderTabsCentered = prefs.getBoolean("folderTabsCentered", false);
            folderTabsGlassEnabled = prefs.getBoolean("folderTabsGlassEnabled", false);
            folderTabsGlassAccentTint = prefs.getBoolean("folderTabsGlassAccentTint", true);
            folderTabsAbbreviateCount = prefs.getBoolean("folderTabsAbbreviateCount", true);
            folderTabsPillLength = clampInt(prefs.getInt("folderTabsPillLength", FOLDER_PILL_LENGTH_LONG), FOLDER_PILL_LENGTH_LONG, FOLDER_PILL_LENGTH_SHORT);
            folderTabsPillShape = clampInt(prefs.getInt("folderTabsPillShape", FOLDER_PILL_SHAPE_MORPH), FOLDER_PILL_SHAPE_CAPSULE, FOLDER_PILL_SHAPE_SQUIRCLE);
            SharedPreferences migPrefs = ApplicationLoader.applicationContext.getSharedPreferences("lagram_migrations", Context.MODE_PRIVATE);
            if (!migPrefs.getBoolean("m3e_bars_v1", false)) {
                mainTabsLabelMode = MAIN_TABS_LABEL_ALWAYS;
                mainTabsPillStyle = MAIN_TABS_PILL_M3_EXPRESSIVE;
                mainTabsBarGlass = false;
                mainTabsPillGlass = false;
                mainTabsPillAccentTint = true;
                folderTabsIndicator = FOLDER_INDICATOR_M3_EXPRESSIVE;
                folderTabsPillShape = FOLDER_PILL_SHAPE_MORPH;
                folderTabsContainer = FOLDER_CONTAINER_TRANSPARENT;
                folderTabsGlassEnabled = false;
                prefs.edit()
                        .putInt("mainTabsLabelMode", mainTabsLabelMode)
                        .putInt("mainTabsPillStyle", mainTabsPillStyle)
                        .putBoolean("mainTabsBarGlass", mainTabsBarGlass)
                        .putBoolean("mainTabsPillGlass", mainTabsPillGlass)
                        .putBoolean("mainTabsPillAccentTint", mainTabsPillAccentTint)
                        .putInt("folderTabsIndicator", folderTabsIndicator)
                        .putInt("folderTabsPillShape", folderTabsPillShape)
                        .putInt("folderTabsContainer", folderTabsContainer)
                        .putBoolean("folderTabsGlassEnabled", folderTabsGlassEnabled)
                        .apply();
                migPrefs.edit().putBoolean("m3e_bars_v1", true).apply();
            }
            // Eliminate competing Glass/PearlV4 overrides; honor user toggle for Material 3 Expressive vs Telegram default
            glassMessages = false;
            glassMessagesBorder = false;
            chatEdgeBlur = false;
            mainTabsBarGlass = false;
            mainTabsPillGlass = false;
            if (mainTabsPillStyle == MAIN_TABS_PILL_GLASS) {
                mainTabsPillStyle = materialExpressiveStyleEnabled ? MAIN_TABS_PILL_M3_EXPRESSIVE : MAIN_TABS_PILL_CHIP;
            }
            folderTabsGlassEnabled = false;
            if (materialExpressiveStyleEnabled) {
                folderTabsIndicator = FOLDER_INDICATOR_M3_EXPRESSIVE;
            } else if (folderTabsIndicator == FOLDER_INDICATOR_GLASS) {
                folderTabsIndicator = FOLDER_INDICATOR_LINE;
            }
            folderTabsContainer = FOLDER_CONTAINER_TRANSPARENT;
            if (folderTabsCounter == FOLDER_COUNTER_GLASS) {
                folderTabsCounter = FOLDER_COUNTER_ACCENT;
            }
            folderTabsCounterHarmony = clampInt(prefs.getInt("folderTabsCounterHarmony", FOLDER_HARMONY_DEEP), FOLDER_HARMONY_DEEP, FOLDER_HARMONY_ANALOG);
            folderTabsIdleCounterAccent = prefs.getBoolean("folderTabsIdleCounterAccent", true);

            // Chats & Message Focus
            messageFocusEnabled = prefs.getBoolean("messageFocusEnabled", true);
            messageFocusBlur = prefs.getBoolean("messageFocusBlur", true);
            messageFocusStyle = prefs.getInt("messageFocusStyle", FOCUS_STYLE_CAPSULE);
            doubleTapAction = prefs.getInt("doubleTapAction", DOUBLE_TAP_REACTION);
            doubleTapActionOutgoing = prefs.getInt("doubleTapActionOutgoing", doubleTapAction);
            doubleTapActionIncoming = prefs.getInt("doubleTapActionIncoming", doubleTapAction);
            hideKeyboardOnScroll = prefs.getBoolean("hideKeyboardOnScroll", false);
            disableNextChannelJump = prefs.getBoolean("disableNextChannelJump", false);
            confirmBeforeCall = prefs.getBoolean("confirmBeforeCall", true);
            confirmBeforeSendSticker = prefs.getBoolean("confirmBeforeSendSticker", false);
            disableVoiceVideoToggle = prefs.getBoolean("disableVoiceVideoToggle", false);
            disableProximitySensor = prefs.getBoolean("disableProximitySensor", false);
            forwardWithoutQuote = prefs.getBoolean("forwardWithoutQuote", false);
            hideShareButtonInChannels = prefs.getBoolean("hideShareButtonInChannels", false);
            stickerSize = prefs.getInt("stickerSize", 14);
            gifSize = prefs.getInt("gifSize", 14);
            deleteEffect = prefs.getInt("deleteEffect", DELETE_EFFECT_THANOS);
            showPageUpButton = prefs.getBoolean("showPageUpButton", true);
            unlimitedSelection = prefs.getBoolean("unlimitedSelection", true);
            fastSelection = prefs.getBoolean("fastSelection", true);
            showWeekdayInDate = prefs.getBoolean("showWeekdayInDate", true);
            showForwardTime = prefs.getBoolean("showForwardTime", true);
            showPollPreview = prefs.getBoolean("showPollPreview", true);
            showStickerPackOwner = prefs.getBoolean("showStickerPackOwner", true);
            showForwardsCounter = prefs.getBoolean("showForwardsCounter", true);
            textAppearAnimation = prefs.getBoolean("textAppearAnimation", true);

            // Media & Network
            turboDownloads = prefs.getBoolean("turboDownloads", true);
            downloadSpeedBoost = prefs.getInt("downloadSpeedBoost", turboDownloads ? DOWNLOAD_BOOST_FAST : DOWNLOAD_BOOST_OFF);
            turboUploads = prefs.getBoolean("turboUploads", true);
            sendPhotosInHd = prefs.getBoolean("sendPhotosInHd", false);
            rearCameraForRoundVideo = prefs.getBoolean("rearCameraForRoundVideo", false);
            pauseVideoOnMinimize = prefs.getBoolean("pauseVideoOnMinimize", false);
            autoplayVoiceInRow = prefs.getBoolean("autoplayVoiceInRow", true);
            autoplayRoundInRow = prefs.getBoolean("autoplayRoundInRow", true);
            autoplayMusicInRow = prefs.getBoolean("autoplayMusicInRow", true);
            mediaGlow = prefs.getBoolean("mediaGlow", true);
            compactRoundCamera = prefs.getBoolean("compactRoundCamera", false);

            // Performance & General
            highRefreshRateScroll = prefs.getBoolean("highRefreshRateScroll", true);
            disableSponsoredMessages = prefs.getBoolean("disableSponsoredMessages", true);
            hideSimilarChannels = prefs.getBoolean("hideSimilarChannels", false);
            forcePerformanceClass = prefs.getInt("forcePerformanceClass", -1);
            showJoinDate = prefs.getBoolean("showJoinDate", true);
            openArchiveOnPull = prefs.getBoolean("openArchiveOnPull", true);
            hapticsLevel = prefs.getInt("hapticsLevel", HAPTICS_NORMAL);

            // Privacy & Ghost Mode
            ghostModeEnabled = prefs.getBoolean("ghostModeEnabled", false);
            ghostDontReadMessages = prefs.getBoolean("ghostDontReadMessages", true);
            ghostDontReadContents = prefs.getBoolean("ghostDontReadContents", false);
            ghostDontReadStories = prefs.getBoolean("ghostDontReadStories", true);
            ghostDontReadReactions = prefs.getBoolean("ghostDontReadReactions", true);
            ghostDontSendTyping = prefs.getBoolean("ghostDontSendTyping", true);
            ghostDontSendOnline = prefs.getBoolean("ghostDontSendOnline", true);
            ghostDontSendScreenshot = prefs.getBoolean("ghostDontSendScreenshot", true);
            ghostDontSendChannelViews = prefs.getBoolean("ghostDontSendChannelViews", false);
            ghostSendSilentByDefault = prefs.getBoolean("ghostSendSilentByDefault", false);
            ghostSendOfflineAfterSend = prefs.getBoolean("ghostSendOfflineAfterSend", true);
            ghostMarkReadOnSend = prefs.getBoolean("ghostMarkReadOnSend", false);
            ghostReadOnSendDelaySec = clampInt(prefs.getInt("ghostReadOnSendDelaySec", 3), 1, 15);
            ghostStrictOfflineLock = prefs.getBoolean("ghostStrictOfflineLock", true);
            ghostShowChatShortcut = prefs.getBoolean("ghostShowChatShortcut", false);
            ghostHideIncomingPreview = prefs.getBoolean("ghostHideIncomingPreview", false);
            ghostChatOverrides = prefs.getString("ghostChatOverrides", "{}");

            // Deleted Bubble & Label Customization
            deletedBubbleStyle = clampInt(prefs.getInt("deletedBubbleStyle", DELETED_BUBBLE_TINTED), DELETED_BUBBLE_LABEL_ONLY, DELETED_BUBBLE_TRANSLUCENT);
            deletedBubbleTintColor = prefs.getInt("deletedBubbleTintColor", 0xFFE53935);
            deletedBubbleTintAlpha = clampInt(prefs.getInt("deletedBubbleTintAlpha", 16), 5, 45);
            deletedBubbleOpacity = clampInt(prefs.getInt("deletedBubbleOpacity", 82), 40, 100);
            deletedLabelText = prefs.getString("deletedLabelText", "");
            deletedLabelStyle = clampInt(prefs.getInt("deletedLabelStyle", DELETED_LABEL_TEXT_TIME), DELETED_LABEL_TEXT_TIME, DELETED_LABEL_ICON_ONLY);
            deletedLabelColorize = prefs.getBoolean("deletedLabelColorize", true);

            // Fast & Optimized Full-Chat Translation (always natively enabled & auto-tuned)
            fastChatTranslateEnabled = prefs.getBoolean("fastChatTranslateEnabled", true);
            fastTranslateEngine = clampInt(prefs.getInt("fastTranslateEngine", TRANSLATE_ENGINE_AUTO), TRANSLATE_ENGINE_AUTO, TRANSLATE_ENGINE_FAST_ALT);
            fastTranslateUnlockNoPremium = prefs.getBoolean("fastTranslateUnlockNoPremium", true);
            fastTranslateBatchSize = clampInt(prefs.getInt("fastTranslateBatchSize", 30), 10, 50);
            fastTranslateCacheEnabled = prefs.getBoolean("fastTranslateCacheEnabled", true);

            // Enforce native always-on Lagram default for iOS 27 bottom bar
            ios27BottomBar = true;

            // Restore per-chat Ghost overrides map
            parseChatGhostOverridesLocked(ghostChatOverrides);

            // History & Anti-Restrictions
            saveDeletedMessages = prefs.getBoolean("saveDeletedMessages", false);
            saveEditedMessages = prefs.getBoolean("saveEditedMessages", false);
            keepDisappearingMedia = prefs.getBoolean("keepDisappearingMedia", true);
            allowScreenshots = prefs.getBoolean("allowScreenshots", false);
            bypassNoForwards = prefs.getBoolean("bypassNoForwards", false);

            needHistoryCache = saveDeletedMessages || saveEditedMessages;
            loaded = true;
        }
        if (needHistoryCache) {
            LagramMessageHistoryDb.ensureCacheLoaded();
        }
    }

    private static void saveBoolean(String key, boolean value) {
        if (ApplicationLoader.applicationContext == null) {
            return;
        }
        ApplicationLoader.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(key, value)
                .apply();
    }

    private static void saveInt(String key, int value) {
        if (ApplicationLoader.applicationContext == null) {
            return;
        }
        ApplicationLoader.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(key, value)
                .apply();
    }

    private static void saveString(String key, String value) {
        if (ApplicationLoader.applicationContext == null) {
            return;
        }
        ApplicationLoader.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(key, value != null ? value : "")
                .apply();
    }

    // --- Appearance setters/toggles ---
    public static boolean toggleIos27BottomBar() {
        ensureLoaded();
        ios27BottomBar = !ios27BottomBar;
        saveBoolean("ios27BottomBar", ios27BottomBar);
        return ios27BottomBar;
    }

    public static boolean toggleAmoledSettingsBackdrop() {
        ensureLoaded();
        amoledSettingsBackdrop = !amoledSettingsBackdrop;
        saveBoolean("amoledSettingsBackdrop", amoledSettingsBackdrop);
        return amoledSettingsBackdrop;
    }


    public static void setHomeChatMosaicEnabled(boolean value) {
        ensureLoaded();
        homeChatMosaicEnabled = value;
        saveBoolean("homeChatMosaicEnabled", homeChatMosaicEnabled);
    }

    public static boolean isPearlV4DefaultStyle() {
        ensureLoaded();
        return !materialExpressiveStyleEnabled;
    }

    public static boolean isMaterialExpressiveEnabled() {
        ensureLoaded();
        return materialExpressiveStyleEnabled;
    }

    public static void setMaterialExpressiveStyleEnabled(boolean value) {
        ensureLoaded();
        materialExpressiveStyleEnabled = value;
        saveBoolean("materialExpressiveStyleEnabled", materialExpressiveStyleEnabled);
        liquidGlassTuningVersion++;
        org.telegram.ui.Components.blur3.drawable.PearlV4.clearCache();
    }

    public static boolean isM3eDynamicWallpaperColorEnabled() {
        ensureLoaded();
        return m3eDynamicWallpaperColor;
    }

    public static void setM3eDynamicWallpaperColor(boolean value) {
        ensureLoaded();
        m3eDynamicWallpaperColor = value;
        saveBoolean("m3eDynamicWallpaperColor", m3eDynamicWallpaperColor);
        liquidGlassTuningVersion++;
        org.telegram.ui.Components.blur3.drawable.PearlV4.clearCache();
    }

    public static boolean isWavyLoadingEnabled() {
        ensureLoaded();
        return wavyLoadingEnabled;
    }

    public static void setWavyLoadingEnabled(boolean value) {
        ensureLoaded();
        wavyLoadingEnabled = value;
        saveBoolean("wavyLoadingEnabled", wavyLoadingEnabled);
    }

    public static boolean isWavyLoadingDownloadsEnabled() {
        ensureLoaded();
        return wavyLoadingEnabled && wavyLoadingDownloads;
    }

    public static void setWavyLoadingDownloads(boolean value) {
        ensureLoaded();
        wavyLoadingDownloads = value;
        saveBoolean("wavyLoadingDownloads", wavyLoadingDownloads);
    }

    public static boolean isWavyMusicSeekBarEnabled() {
        ensureLoaded();
        return wavyLoadingEnabled && wavyMusicSeekBar;
    }

    public static void setWavyMusicSeekBar(boolean value) {
        ensureLoaded();
        wavyMusicSeekBar = value;
        saveBoolean("wavyMusicSeekBar", wavyMusicSeekBar);
    }

    public static boolean isMusicAmbientLightEnabled() {
        ensureLoaded();
        return musicAmbientLightEnabled;
    }

    public static void setMusicAmbientLightEnabled(boolean value) {
        ensureLoaded();
        musicAmbientLightEnabled = value;
        saveBoolean("musicAmbientLightEnabled", musicAmbientLightEnabled);
    }

    public static boolean isWavyLoadingExtendedEnabled() {
        ensureLoaded();
        return wavyLoadingEnabled && wavyLoadingExtended;
    }

    public static void setWavyLoadingExtended(boolean value) {
        ensureLoaded();
        wavyLoadingExtended = value;
        saveBoolean("wavyLoadingExtended", wavyLoadingExtended);
    }

    public static void setHomeChatMosaicGapDp(int value) {
        ensureLoaded();
        homeChatMosaicGapDp = clampInt(value, 0, 14);
        saveInt("homeChatMosaicGapDp", homeChatMosaicGapDp);
    }

    public static void setHomeChatMosaicOuterRadiusDp(int value) {
        ensureLoaded();
        homeChatMosaicOuterRadiusDp = clampInt(value, 6, 32);
        saveInt("homeChatMosaicOuterRadiusDp", homeChatMosaicOuterRadiusDp);
    }

    public static void setHomeChatMosaicInnerRadiusDp(int value) {
        ensureLoaded();
        homeChatMosaicInnerRadiusDp = clampInt(value, 0, 22);
        saveInt("homeChatMosaicInnerRadiusDp", homeChatMosaicInnerRadiusDp);
    }

    public static void setHomeChatMosaicSideMarginDp(int value) {
        ensureLoaded();
        homeChatMosaicSideMarginDp = clampInt(value, 0, 20);
        saveInt("homeChatMosaicSideMarginDp", homeChatMosaicSideMarginDp);
    }

    public static void setHomeChatMosaicGroupGapDp(int value) {
        ensureLoaded();
        homeChatMosaicGroupGapDp = clampInt(value, 4, 24);
        saveInt("homeChatMosaicGroupGapDp", homeChatMosaicGroupGapDp);
    }

    public static void resetHomeChatMosaicDefaults() {
        ensureLoaded();
        homeChatMosaicGapDp = 1;
        homeChatMosaicOuterRadiusDp = 29;
        homeChatMosaicInnerRadiusDp = 6;
        homeChatMosaicSideMarginDp = 12;
        homeChatMosaicGroupGapDp = 12;
        saveInt("homeChatMosaicGapDp", homeChatMosaicGapDp);
        saveInt("homeChatMosaicOuterRadiusDp", homeChatMosaicOuterRadiusDp);
        saveInt("homeChatMosaicInnerRadiusDp", homeChatMosaicInnerRadiusDp);
        saveInt("homeChatMosaicSideMarginDp", homeChatMosaicSideMarginDp);
        saveInt("homeChatMosaicGroupGapDp", homeChatMosaicGroupGapDp);
    }

    public static int getHomeChatMosaicHash() {
        ensureLoaded();
        return (homeChatMosaicEnabled ? 1 : 0)
                | ((homeChatMosaicGapDp & 0x1F) << 1)
                | ((homeChatMosaicOuterRadiusDp & 0x3F) << 6)
                | ((homeChatMosaicInnerRadiusDp & 0x1F) << 12)
                | ((homeChatMosaicSideMarginDp & 0x1F) << 17)
                | ((homeChatMosaicGroupGapDp & 0x1F) << 22);
    }

    public static void setAnimationSpeed(int value) {
        ensureLoaded();
        animationSpeed = clampInt(value, ANIM_SPEED_NORMAL, ANIM_SPEED_INSTANT);
        saveInt("animationSpeed", animationSpeed);
    }

    public static float getTransitionDurationMs(boolean previewOpen) {
        ensureLoaded();
        if (animationSpeed == ANIM_SPEED_NORMAL) {
            return previewOpen ? 190.0f : 150.0f;
        } else if (animationSpeed == ANIM_SPEED_INSTANT) {
            return previewOpen ? 45.0f : 35.0f;
        }
        return previewOpen ? 110.0f : 85.0f;
    }

    public static int getFragmentAnimatorDurationMs() {
        ensureLoaded();
        if (animationSpeed == ANIM_SPEED_NORMAL) {
            return 200;
        } else if (animationSpeed == ANIM_SPEED_INSTANT) {
            return 45;
        }
        return 110;
    }

    public static float getFocusSpringStiffness() {
        ensureLoaded();
        if (animationSpeed == ANIM_SPEED_NORMAL) {
            return 560.0f;
        } else if (animationSpeed == ANIM_SPEED_INSTANT) {
            return 1400.0f;
        }
        return 820.0f;
    }

    public static float getFocusSpringDamping() {
        ensureLoaded();
        if (animationSpeed == ANIM_SPEED_NORMAL) {
            return 0.94f;
        } else if (animationSpeed == ANIM_SPEED_INSTANT) {
            return 1.0f;
        }
        return 0.96f;
    }

    public static boolean toggleHideStories() {
        ensureLoaded();
        hideStories = !hideStories;
        saveBoolean("hideStories", hideStories);
        return hideStories;
    }

    public static boolean toggleHideStoriesInProfile() {
        ensureLoaded();
        hideStoriesInProfile = !hideStoriesInProfile;
        saveBoolean("hideStoriesInProfile", hideStoriesInProfile);
        return hideStoriesInProfile;
    }

    public static boolean toggleHideStoryPosting() {
        ensureLoaded();
        hideStoryPosting = !hideStoryPosting;
        saveBoolean("hideStoryPosting", hideStoryPosting);
        return hideStoryPosting;
    }

    public static boolean toggleHideAllChatsFolder() {
        ensureLoaded();
        hideAllChatsFolder = !hideAllChatsFolder;
        saveBoolean("hideAllChatsFolder", hideAllChatsFolder);
        return hideAllChatsFolder;
    }

    public static boolean toggleHidePhoneNumber() {
        ensureLoaded();
        hidePhoneNumber = !hidePhoneNumber;
        saveBoolean("hidePhoneNumber", hidePhoneNumber);
        return hidePhoneNumber;
    }

    public static boolean toggleHideTelegramBloat() {
        ensureLoaded();
        hideTelegramBloat = !hideTelegramBloat;
        saveBoolean("hideTelegramBloat", hideTelegramBloat);
        return hideTelegramBloat;
    }

    public static boolean toggleShowSecondsInTime() {
        ensureLoaded();
        showSecondsInTime = !showSecondsInTime;
        saveBoolean("showSecondsInTime", showSecondsInTime);
        return showSecondsInTime;
    }

    public static boolean toggleShowIdAndDc() {
        ensureLoaded();
        showIdAndDc = !showIdAndDc;
        saveBoolean("showIdAndDc", showIdAndDc);
        return showIdAndDc;
    }

    public static boolean toggleIdFormatBotApi() {
        ensureLoaded();
        idFormatBotApi = !idFormatBotApi;
        saveBoolean("idFormatBotApi", idFormatBotApi);
        return idFormatBotApi;
    }

    public static boolean toggleUseSystemFonts() {
        ensureLoaded();
        useSystemFonts = !useSystemFonts;
        saveBoolean("useSystemFonts", useSystemFonts);
        return useSystemFonts;
    }

    public static boolean toggleShowBubbleTails() {
        ensureLoaded();
        showBubbleTails = !showBubbleTails;
        saveBoolean("showBubbleTails", showBubbleTails);
        return showBubbleTails;
    }

    // These finishes intentionally do not change the user's original text-size/radius preferences.
    public static void setGlassMessagesStyle(int style) {
        ensureLoaded();
        glassMessagesStyle = clampInt(style, BUBBLE_GLASS_STYLE_CLASSIC, BUBBLE_GLASS_STYLE_IOS27_WALLPAPER);
        saveInt("glassMessagesStyle", glassMessagesStyle);
    }

    public static boolean applyBubbleGlassPreset(int preset) {
        if (preset < 0 || preset > 5) return false;
        ensureLoaded();
        glassMessages = preset < 2 || preset == 4 || preset == 5;
        if (glassMessages) {
            glassMessagesBorder = true;
            if (preset == 5) {
                glassMessagesStyle = BUBBLE_GLASS_STYLE_IOS27_WALLPAPER;
                glassMessagesAlpha = 48;
            } else if (preset == 4) {
                glassMessagesStyle = BUBBLE_GLASS_STYLE_HALO_TOP;
                glassMessagesAlpha = 78;
            } else {
                glassMessagesStyle = BUBBLE_GLASS_STYLE_CLASSIC;
                glassMessagesAlpha = preset == 1 ? 48 : 68;
            }
        }
        showBubbleTails = preset != 3;
        if (ApplicationLoader.applicationContext != null) {
            ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putBoolean("glassMessages", glassMessages)
                    .putInt("glassMessagesAlpha", glassMessagesAlpha)
                    .putBoolean("glassMessagesBorder", glassMessagesBorder)
                    .putInt("glassMessagesStyle", glassMessagesStyle)
                    .putBoolean("showBubbleTails", showBubbleTails).apply();
        }
        return true;
    }

    public static int getBubbleGlassPreset() {
        if (!glassMessages) return showBubbleTails ? 2 : 3;
        if (!glassMessagesBorder || !showBubbleTails) return -1;
        if (glassMessagesStyle == BUBBLE_GLASS_STYLE_IOS27_WALLPAPER) {
            return glassMessagesAlpha == 48 ? 5 : -1;
        }
        if (glassMessagesStyle == BUBBLE_GLASS_STYLE_HALO_TOP) {
            return glassMessagesAlpha == 78 ? 4 : -1;
        }
        return glassMessagesAlpha == 68 ? 0 : glassMessagesAlpha == 48 ? 1 : -1;
    }

    public static boolean toggleGlassMessages() {
        ensureLoaded();
        glassMessages = !glassMessages;
        saveBoolean("glassMessages", glassMessages);
        return glassMessages;
    }

    public static void setGlassMessagesAlpha(int alpha) {
        ensureLoaded();
        glassMessagesAlpha = Math.max(20, Math.min(100, alpha));
        saveInt("glassMessagesAlpha", glassMessagesAlpha);
    }

    private static final Runnable persistGlassTuningRunnable = LagramConfig::flushLiquidGlassTuning;

    private static void cancelPendingGlassTuningSave() {
        if (ApplicationLoader.applicationHandler != null) {
            ApplicationLoader.applicationHandler.removeCallbacks(persistGlassTuningRunnable);
        }
    }

    private static void scheduleGlassTuningSave() {
        if (ApplicationLoader.applicationHandler != null) {
            ApplicationLoader.applicationHandler.removeCallbacks(persistGlassTuningRunnable);
            ApplicationLoader.applicationHandler.postDelayed(persistGlassTuningRunnable, 150);
        }
    }

    public static void flushLiquidGlassTuning() {
        cancelPendingGlassTuningSave();
        if (ApplicationLoader.applicationContext != null) {
            ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putInt("glassSideBlackRim", glassSideBlackRim)
                    .putInt("glassTopBottomWhiteRim", glassTopBottomWhiteRim)
                    .putInt("glassInteriorFill", glassInteriorFill)
                    .putInt("glassSpatialCoreWarp", glassSpatialCoreWarp)
                    .putInt("glassSpatialTwist", glassSpatialTwist)
                    .putInt("glassEdgeBend", glassEdgeBend)
                    .putInt("glassRimSoftness", glassRimSoftness)
                    .putInt("glassLightHighlight", glassLightHighlight)
                    .putInt("glassDarkHighlight", glassDarkHighlight)
                    .putBoolean("glassCleanCorners", glassCleanCorners)
                    .putBoolean("glassCircularCurve", glassCircularCurve)
                    .putInt("glassPreset", glassPreset)
                    .apply();
        }
    }

    private static void migrateBlurTuningIfNeeded(SharedPreferences prefs) {
        if (prefs.getInt("glassTuningSchemaVersion", 0) < 4) {
            glassSideBlackRim = 100;
            glassTopBottomWhiteRim = 100;
            glassInteriorFill = 50;
            glassSpatialCoreWarp = 100;
            glassSpatialTwist = 100;
            prefs.edit()
                    .putInt("glassTuningSchemaVersion", 4)
                    .putInt("glassSideBlackRim", glassSideBlackRim)
                    .putInt("glassTopBottomWhiteRim", glassTopBottomWhiteRim)
                    .putInt("glassInteriorFill", glassInteriorFill)
                    .putInt("glassSpatialCoreWarp", glassSpatialCoreWarp)
                    .putInt("glassSpatialTwist", glassSpatialTwist)
                    .apply();
        }
    }

    public static void setGlassSideBlackRim(int value) {
        ensureLoaded();
        int clamped = clampInt(value, 0, 100);
        if (glassSideBlackRim == clamped) return;
        glassSideBlackRim = clamped;
        glassPreset = 5;
        liquidGlassTuningVersion++;
        scheduleGlassTuningSave();
    }

    public static void setGlassTopBottomWhiteRim(int value) {
        ensureLoaded();
        int clamped = clampInt(value, 0, 200);
        if (glassTopBottomWhiteRim == clamped) return;
        glassTopBottomWhiteRim = clamped;
        glassPreset = 5;
        liquidGlassTuningVersion++;
        scheduleGlassTuningSave();
    }

    public static void setGlassInteriorFill(int value) {
        ensureLoaded();
        int clamped = clampInt(value, 0, 100);
        if (glassInteriorFill == clamped) return;
        glassInteriorFill = clamped;
        glassPreset = 5;
        liquidGlassTuningVersion++;
        scheduleGlassTuningSave();
    }

    public static void setGlassSpatialCoreWarp(int value) {
        ensureLoaded();
        int clamped = clampInt(value, 0, 200);
        if (glassSpatialCoreWarp == clamped) return;
        glassSpatialCoreWarp = clamped;
        glassPreset = 5;
        liquidGlassTuningVersion++;
        scheduleGlassTuningSave();
    }

    public static void setGlassSpatialTwist(int value) {
        ensureLoaded();
        int clamped = clampInt(value, 0, 200);
        if (glassSpatialTwist == clamped) return;
        glassSpatialTwist = clamped;
        glassPreset = 5;
        liquidGlassTuningVersion++;
        scheduleGlassTuningSave();
    }

    public static void setGlassEdgeBend(int value) {
        ensureLoaded();
        int clamped = clampInt(value, 0, 100);
        if (glassEdgeBend == clamped) return;
        glassEdgeBend = clamped;
        glassPreset = 5;
        liquidGlassTuningVersion++;
        scheduleGlassTuningSave();
    }

    public static void setGlassRimSoftness(int value) {
        ensureLoaded();
        int clamped = clampInt(value, 0, 100);
        if (glassRimSoftness == clamped) return;
        glassRimSoftness = clamped;
        glassPreset = 5;
        liquidGlassTuningVersion++;
        scheduleGlassTuningSave();
    }

    public static void setGlassLightHighlight(int value) {
        ensureLoaded();
        int clamped = clampInt(value, 0, 200);
        if (glassLightHighlight == clamped) return;
        glassLightHighlight = clamped;
        glassPreset = 5;
        liquidGlassTuningVersion++;
        scheduleGlassTuningSave();
    }

    public static void setGlassDarkHighlight(int value) {
        ensureLoaded();
        int clamped = clampInt(value, 0, 200);
        if (glassDarkHighlight == clamped) return;
        glassDarkHighlight = clamped;
        glassPreset = 5;
        liquidGlassTuningVersion++;
        scheduleGlassTuningSave();
    }

    public static void setGlassCleanCorners(boolean enabled) {
        ensureLoaded();
        if (glassCleanCorners == enabled) return;
        glassCleanCorners = enabled;
        glassPreset = 5;
        liquidGlassTuningVersion++;
        scheduleGlassTuningSave();
    }

    public static void setGlassCircularCurve(boolean enabled) {
        ensureLoaded();
        glassCircularCurve = true;
    }

    public static void applyLiquidGlassPreset(int preset) {
        ensureLoaded();
        int p = clampInt(preset, 0, 5);
        glassPreset = p;
        switch (p) {
            case 1: // Cristal Puro
                glassEdgeBend = 48;
                glassRimSoftness = 68;
                glassSpatialCoreWarp = 65;
                glassInteriorFill = 24;
                glassTopBottomWhiteRim = 125;
                glassSideBlackRim = 85;
                glassSpatialTwist = 112;
                glassLightHighlight = 115;
                glassDarkHighlight = 125;
                glassCleanCorners = true;
                glassCircularCurve = true;
                break;
            case 2: // Seda Frosted
                glassEdgeBend = 28;
                glassRimSoftness = 88;
                glassSpatialCoreWarp = 155;
                glassInteriorFill = 76;
                glassTopBottomWhiteRim = 115;
                glassSideBlackRim = 100;
                glassSpatialTwist = 106;
                glassLightHighlight = 125;
                glassDarkHighlight = 110;
                glassCleanCorners = true;
                glassCircularCurve = true;
                break;
            case 3: // Noche Brillante
                glassEdgeBend = 42;
                glassRimSoftness = 75;
                glassSpatialCoreWarp = 90;
                glassInteriorFill = 38;
                glassTopBottomWhiteRim = 145;
                glassSideBlackRim = 100;
                glassSpatialTwist = 118;
                glassLightHighlight = 105;
                glassDarkHighlight = 160;
                glassCleanCorners = true;
                glassCircularCurve = true;
                break;
            case 4: // Original v40
                glassEdgeBend = 75;
                glassRimSoftness = 30;
                glassSpatialCoreWarp = 90;
                glassInteriorFill = 50;
                glassTopBottomWhiteRim = 100;
                glassSideBlackRim = 100;
                glassSpatialTwist = 100;
                glassLightHighlight = 100;
                glassDarkHighlight = 100;
                glassCleanCorners = false;
                glassCircularCurve = true;
                break;
            case 0: // iOS 27 Limpio (default aprobado)
            default:
                if (p == 0) {
                    glassEdgeBend = 38;
                    glassRimSoftness = 72;
                    glassSpatialCoreWarp = 100;
                    glassInteriorFill = 50;
                    glassTopBottomWhiteRim = 100;
                    glassSideBlackRim = 100;
                    glassSpatialTwist = 100;
                    glassLightHighlight = 100;
                    glassDarkHighlight = 100;
                    glassCleanCorners = true;
                    glassCircularCurve = true;
                }
                break;
        }
        liquidGlassTuningVersion++;
        flushLiquidGlassTuning();
    }

    public static void setHarmonyLightInBlurMode(boolean enabled) {
        ensureLoaded();
        if (harmonyLightInBlurMode == enabled) return;
        harmonyLightInBlurMode = enabled;
        liquidGlassTuningVersion++;
        saveBoolean("harmonyLightInBlurMode", harmonyLightInBlurMode);
    }

    public static void resetLiquidGlassTuning() {
        ensureLoaded();
        cancelPendingGlassTuningSave();
        glassSideBlackRim = 100;
        glassTopBottomWhiteRim = 100;
        glassInteriorFill = 50;
        glassSpatialCoreWarp = 100;
        glassSpatialTwist = 100;
        glassEdgeBend = 38;
        glassRimSoftness = 72;
        glassLightHighlight = 100;
        glassDarkHighlight = 100;
        glassCleanCorners = true;
        glassCircularCurve = true;
        glassPreset = 0;
        liquidGlassTuningVersion++;
        flushLiquidGlassTuning();
    }

    public static boolean toggleGlassMessagesBorder() {
        ensureLoaded();
        glassMessagesBorder = !glassMessagesBorder;
        saveBoolean("glassMessagesBorder", glassMessagesBorder);
        return glassMessagesBorder;
    }

    public static void setMessageTickStyle(int style) {
        ensureLoaded();
        messageTickStyle = clampInt(style, TICK_STYLE_DEFAULT, TICK_STYLE_CRYSTAL);
        saveInt("messageTickStyle", messageTickStyle);
    }

    public static boolean toggleChatEdgeBlur() {
        ensureLoaded();
        chatEdgeBlur = !chatEdgeBlur;
        saveBoolean("chatEdgeBlur", chatEdgeBlur);
        return chatEdgeBlur;
    }

    public static void setFolderTabsStyle(int style) {
        ensureLoaded();
        folderTabsStyle = style;
        saveInt("folderTabsStyle", folderTabsStyle);
    }

    public static boolean toggleShowFolderCounters() {
        ensureLoaded();
        showFolderCounters = !showFolderCounters;
        saveBoolean("showFolderCounters", showFolderCounters);
        return showFolderCounters;
    }

    public static boolean toggleRememberLastFolder() {
        ensureLoaded();
        rememberLastFolder = !rememberLastFolder;
        saveBoolean("rememberLastFolder", rememberLastFolder);
        return rememberLastFolder;
    }

    public static int getEffectiveBubbleRadiusDp() {
        return LagramBubbleMetrics.CORNER_RADIUS;
    }

    // --- Main Bottom Navigation Bar setters/toggles ---
    public static boolean toggleMainTabsShowContacts() {
        ensureLoaded();
        mainTabsShowContacts = !mainTabsShowContacts;
        saveBoolean("mainTabsShowContacts", mainTabsShowContacts);
        return mainTabsShowContacts;
    }

    public static boolean toggleMainTabsShowCalls() {
        ensureLoaded();
        mainTabsShowCalls = !mainTabsShowCalls;
        saveBoolean("mainTabsShowCalls", mainTabsShowCalls);
        return mainTabsShowCalls;
    }

    public static boolean toggleMainTabsShowSettings() {
        ensureLoaded();
        mainTabsShowSettings = !mainTabsShowSettings;
        saveBoolean("mainTabsShowSettings", mainTabsShowSettings);
        return mainTabsShowSettings;
    }

    public static boolean toggleMainTabsShowMusic() {
        ensureLoaded();
        mainTabsShowMusic = !mainTabsShowMusic;
        saveBoolean("mainTabsShowMusic", mainTabsShowMusic);
        return mainTabsShowMusic;
    }

    public static boolean toggleMainTabsShowProfile() {
        ensureLoaded();
        mainTabsShowProfile = !mainTabsShowProfile;
        saveBoolean("mainTabsShowProfile", mainTabsShowProfile);
        return mainTabsShowProfile;
    }

    public static boolean toggleMainTabsShowSaved() {
        ensureLoaded();
        mainTabsShowSaved = !mainTabsShowSaved;
        saveBoolean("mainTabsShowSaved", mainTabsShowSaved);
        return mainTabsShowSaved;
    }

    public static boolean toggleMainTabsShowLagram() {
        ensureLoaded();
        mainTabsShowLagram = !mainTabsShowLagram;
        saveBoolean("mainTabsShowLagram", mainTabsShowLagram);
        return mainTabsShowLagram;
    }

    public static String sanitizeMainTabsOrder(String raw) {
        java.util.LinkedHashSet<String> ordered = new java.util.LinkedHashSet<>();
        if (raw != null && !raw.trim().isEmpty()) {
            String[] parts = raw.split(",");
            for (String part : parts) {
                String key = part.trim().toLowerCase(java.util.Locale.US);
                for (String canonical : MAIN_TABS_CANONICAL_KEYS) {
                    if (canonical.equals(key)) {
                        ordered.add(canonical);
                        break;
                    }
                }
            }
        }
        java.util.ArrayList<String> finalList = new java.util.ArrayList<>(ordered);
        for (String canonical : MAIN_TABS_CANONICAL_KEYS) {
            if (!ordered.contains(canonical)) {
                if ("music".equals(canonical)) {
                    int profileIdx = finalList.indexOf("profile");
                    if (profileIdx >= 0) {
                        finalList.add(profileIdx, canonical);
                    } else {
                        finalList.add(canonical);
                    }
                } else {
                    finalList.add(canonical);
                }
                ordered.add(canonical);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String k : finalList) {
            if (sb.length() > 0) sb.append(',');
            sb.append(k);
        }
        return sb.toString();
    }

    private static String cachedMainTabsOrderSource;
    private static String[] cachedMainTabsOrderList;

    public static String[] getMainTabsOrderList() {
        ensureLoaded();
        String current = mainTabsOrder;
        if (current == null || current.isEmpty()) {
            current = MAIN_TABS_ORDER_DEFAULT;
        }
        if (cachedMainTabsOrderList != null && current.equals(cachedMainTabsOrderSource)) {
            return cachedMainTabsOrderList;
        }
        String sanitized = sanitizeMainTabsOrder(current);
        mainTabsOrder = sanitized;
        cachedMainTabsOrderSource = sanitized;
        cachedMainTabsOrderList = sanitized.split(",");
        return cachedMainTabsOrderList;
    }

    public static void setMainTabsOrder(String order) {
        ensureLoaded();
        String sanitized = sanitizeMainTabsOrder(order);
        if (sanitized.equals(mainTabsOrder)) {
            return;
        }
        mainTabsOrder = sanitized;
        cachedMainTabsOrderSource = sanitized;
        cachedMainTabsOrderList = sanitized.split(",");
        saveString("mainTabsOrder", mainTabsOrder);
    }

    public static void persistMainTabsOrder() {
        ensureLoaded();
        String sanitized = sanitizeMainTabsOrder(mainTabsOrder);
        mainTabsOrder = sanitized;
        cachedMainTabsOrderSource = sanitized;
        cachedMainTabsOrderList = sanitized.split(",");
        saveString("mainTabsOrder", mainTabsOrder);
    }

    public static boolean swapMainTabsOrder(String keyA, String keyB) {
        return swapMainTabsOrder(keyA, keyB, true);
    }

    public static boolean swapMainTabsOrder(String keyA, String keyB, boolean persist) {
        ensureLoaded();
        if (keyA == null || keyB == null || keyA.equals(keyB)) {
            return false;
        }
        String[] currentList = getMainTabsOrderList();
        int idxA = -1, idxB = -1;
        for (int i = 0; i < currentList.length; i++) {
            if (currentList[i].equals(keyA)) idxA = i;
            if (currentList[i].equals(keyB)) idxB = i;
        }
        if (idxA < 0 || idxB < 0 || idxA == idxB) {
            return false;
        }
        String[] list = currentList.clone();
        String tmp = list[idxA];
        list[idxA] = list[idxB];
        list[idxB] = tmp;
        StringBuilder sb = new StringBuilder(64);
        for (int i = 0; i < list.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(list[i]);
        }
        mainTabsOrder = sb.toString();
        cachedMainTabsOrderSource = mainTabsOrder;
        cachedMainTabsOrderList = list;
        if (persist) {
            saveString("mainTabsOrder", mainTabsOrder);
        }
        return true;
    }

    public static boolean toggleMainTabsShowLabels() {
        ensureLoaded();
        mainTabsShowLabels = !mainTabsShowLabels;
        mainTabsLabelMode = mainTabsShowLabels ? MAIN_TABS_LABEL_ALWAYS : MAIN_TABS_LABEL_ICONS_ONLY;
        saveBoolean("mainTabsShowLabels", mainTabsShowLabels);
        saveInt("mainTabsLabelMode", mainTabsLabelMode);
        return mainTabsShowLabels;
    }

    public static void setMainTabsLabelMode(int mode) {
        ensureLoaded();
        mainTabsLabelMode = clampInt(mode, MAIN_TABS_LABEL_ACTIVE_ONLY, MAIN_TABS_LABEL_ICONS_ONLY);
        mainTabsShowLabels = mainTabsLabelMode != MAIN_TABS_LABEL_ICONS_ONLY;
        saveInt("mainTabsLabelMode", mainTabsLabelMode);
        saveBoolean("mainTabsShowLabels", mainTabsShowLabels);
    }

    public static boolean toggleMainTabsShowBadge() {
        ensureLoaded();
        mainTabsShowBadge = !mainTabsShowBadge;
        saveBoolean("mainTabsShowBadge", mainTabsShowBadge);
        return mainTabsShowBadge;
    }

    public static boolean toggleMainTabsShowBottomFade() {
        ensureLoaded();
        mainTabsShowBottomFade = !mainTabsShowBottomFade;
        saveBoolean("mainTabsShowBottomFade", mainTabsShowBottomFade);
        return mainTabsShowBottomFade;
    }

    public static void setMainTabsWidthMode(int mode) {
        ensureLoaded();
        mainTabsWidthMode = clampInt(mode, MAIN_TABS_WIDTH_AUTO, MAIN_TABS_WIDTH_WIDE);
        saveInt("mainTabsWidthMode", mainTabsWidthMode);
    }

    public static boolean toggleMainTabsBarGlass() {
        ensureLoaded();
        mainTabsBarGlass = !mainTabsBarGlass;
        saveBoolean("mainTabsBarGlass", mainTabsBarGlass);
        return mainTabsBarGlass;
    }

    public static void setMainTabsPillStyle(int style) {
        ensureLoaded();
        if (style == MAIN_TABS_PILL_GLASS) {
            style = MAIN_TABS_PILL_M3_EXPRESSIVE;
        }
        mainTabsPillStyle = clampInt(style, MAIN_TABS_PILL_CHIP, MAIN_TABS_PILL_M3_EXPRESSIVE);
        saveInt("mainTabsPillStyle", mainTabsPillStyle);
    }

    public static boolean toggleMainTabsPillGlass() {
        ensureLoaded();
        mainTabsPillGlass = !mainTabsPillGlass;
        saveBoolean("mainTabsPillGlass", mainTabsPillGlass);
        return mainTabsPillGlass;
    }

    public static boolean toggleMainTabsPillAccentTint() {
        ensureLoaded();
        mainTabsPillAccentTint = !mainTabsPillAccentTint;
        saveBoolean("mainTabsPillAccentTint", mainTabsPillAccentTint);
        return mainTabsPillAccentTint;
    }

    public static void setFolderTabsIndicator(int mode) {
        ensureLoaded();
        folderTabsIndicator = clampInt(mode, FOLDER_INDICATOR_GLASS, FOLDER_INDICATOR_M3_EXPRESSIVE);
        saveInt("folderTabsIndicator", folderTabsIndicator);
    }

    public static void setFolderTabsContainer(int mode) {
        ensureLoaded();
        folderTabsContainer = clampInt(mode, FOLDER_CONTAINER_GLASS, FOLDER_CONTAINER_TINTED);
        saveInt("folderTabsContainer", folderTabsContainer);
    }

    public static void setFolderTabsCounter(int mode) {
        ensureLoaded();
        folderTabsCounter = clampInt(mode, FOLDER_COUNTER_PILL, FOLDER_COUNTER_OUTLINE);
        saveInt("folderTabsCounter", folderTabsCounter);
    }

    public static boolean toggleFolderTabsCompact() {
        ensureLoaded();
        folderTabsCompact = !folderTabsCompact;
        saveBoolean("folderTabsCompact", folderTabsCompact);
        return folderTabsCompact;
    }

    public static boolean toggleFolderTabsCentered() {
        ensureLoaded();
        folderTabsCentered = !folderTabsCentered;
        saveBoolean("folderTabsCentered", folderTabsCentered);
        return folderTabsCentered;
    }

    public static boolean toggleFolderTabsGlassAccentTint() {
        ensureLoaded();
        folderTabsGlassAccentTint = !folderTabsGlassAccentTint;
        saveBoolean("folderTabsGlassAccentTint", folderTabsGlassAccentTint);
        return folderTabsGlassAccentTint;
    }

    public static boolean toggleFolderTabsGlassEnabled() {
        ensureLoaded();
        folderTabsGlassEnabled = !folderTabsGlassEnabled;
        saveBoolean("folderTabsGlassEnabled", folderTabsGlassEnabled);
        return folderTabsGlassEnabled;
    }

    public static boolean toggleFolderTabsAbbreviateCount() {
        ensureLoaded();
        folderTabsAbbreviateCount = !folderTabsAbbreviateCount;
        saveBoolean("folderTabsAbbreviateCount", folderTabsAbbreviateCount);
        return folderTabsAbbreviateCount;
    }

    public static void setFolderTabsPillLength(int length) {
        ensureLoaded();
        folderTabsPillLength = clampInt(length, FOLDER_PILL_LENGTH_LONG, FOLDER_PILL_LENGTH_SHORT);
        saveInt("folderTabsPillLength", folderTabsPillLength);
    }

    public static void setFolderTabsPillShape(int shape) {
        ensureLoaded();
        folderTabsPillShape = clampInt(shape, FOLDER_PILL_SHAPE_CAPSULE, FOLDER_PILL_SHAPE_SQUIRCLE);
        saveInt("folderTabsPillShape", folderTabsPillShape);
    }

    public static void setFolderTabsCounterHarmony(int harmony) {
        ensureLoaded();
        folderTabsCounterHarmony = clampInt(harmony, FOLDER_HARMONY_DEEP, FOLDER_HARMONY_ANALOG);
        saveInt("folderTabsCounterHarmony", folderTabsCounterHarmony);
    }

    public static boolean toggleFolderTabsIdleCounterAccent() {
        ensureLoaded();
        folderTabsIdleCounterAccent = !folderTabsIdleCounterAccent;
        saveBoolean("folderTabsIdleCounterAccent", folderTabsIdleCounterAccent);
        return folderTabsIdleCounterAccent;
    }


    public static void applyFolderTabsPreset(int preset) {
        ensureLoaded();
        switch (preset) {
            case FOLDER_PRESET_M3_EXPRESSIVE:
                folderTabsIndicator = FOLDER_INDICATOR_M3_EXPRESSIVE;
                folderTabsContainer = FOLDER_CONTAINER_TRANSPARENT;
                folderTabsCounter = FOLDER_COUNTER_ACCENT;
                folderTabsStyle = FOLDER_TABS_ICON_AND_TEXT;
                folderTabsCompact = false;
                folderTabsCentered = false;
                folderTabsGlassEnabled = false;
                folderTabsPillShape = FOLDER_PILL_SHAPE_MORPH;
                break;
            case FOLDER_PRESET_CHIPS:
                folderTabsIndicator = FOLDER_INDICATOR_M3_EXPRESSIVE;
                folderTabsContainer = FOLDER_CONTAINER_TRANSPARENT;
                folderTabsCounter = FOLDER_COUNTER_ACCENT;
                folderTabsStyle = FOLDER_TABS_ICON_AND_TEXT;
                folderTabsCompact = false;
                folderTabsCentered = false;
                folderTabsGlassEnabled = false;
                break;
            case FOLDER_PRESET_MINIMAL:
                folderTabsIndicator = FOLDER_INDICATOR_GLASS;
                folderTabsContainer = FOLDER_CONTAINER_GLASS;
                folderTabsCounter = FOLDER_COUNTER_COMPACT;
                folderTabsStyle = FOLDER_TABS_TEXT_ONLY;
                folderTabsCompact = true;
                folderTabsCentered = false;
                break;
            case FOLDER_PRESET_ICON_TEXT:
                folderTabsIndicator = FOLDER_INDICATOR_PILL;
                folderTabsContainer = FOLDER_CONTAINER_GLASS;
                folderTabsCounter = FOLDER_COUNTER_COMPACT;
                folderTabsStyle = FOLDER_TABS_ICON_AND_TEXT;
                folderTabsCompact = false;
                folderTabsCentered = false;
                break;
            case FOLDER_PRESET_ICONS_ONLY:
                folderTabsIndicator = FOLDER_INDICATOR_GLASS;
                folderTabsContainer = FOLDER_CONTAINER_GLASS;
                folderTabsCounter = FOLDER_COUNTER_COMPACT;
                folderTabsStyle = FOLDER_TABS_ICON_ONLY;
                folderTabsCompact = true;
                folderTabsCentered = true;
                break;
            case FOLDER_PRESET_OUTLINE:
                folderTabsIndicator = FOLDER_INDICATOR_OUTLINE;
                folderTabsContainer = FOLDER_CONTAINER_GLASS;
                folderTabsCounter = FOLDER_COUNTER_OUTLINE;
                folderTabsStyle = FOLDER_TABS_TEXT_ONLY;
                folderTabsCompact = false;
                folderTabsCentered = false;
                break;
            case FOLDER_PRESET_LINE:
                folderTabsIndicator = FOLDER_INDICATOR_LINE;
                folderTabsContainer = FOLDER_CONTAINER_TRANSPARENT;
                folderTabsCounter = FOLDER_COUNTER_COMPACT;
                folderTabsStyle = FOLDER_TABS_TEXT_ONLY;
                folderTabsCompact = false;
                folderTabsCentered = false;
                break;
            case FOLDER_PRESET_GLASS:
            default:
                folderTabsIndicator = FOLDER_INDICATOR_GLASS;
                folderTabsContainer = FOLDER_CONTAINER_GLASS;
                folderTabsCounter = FOLDER_COUNTER_PILL;
                folderTabsStyle = FOLDER_TABS_TEXT_ONLY;
                folderTabsCompact = false;
                folderTabsCentered = false;
                folderTabsGlassEnabled = true;
                break;
        }
        folderTabsIndicator = FOLDER_INDICATOR_M3_EXPRESSIVE;
        folderTabsContainer = FOLDER_CONTAINER_TRANSPARENT;
        folderTabsGlassEnabled = false;
        if (folderTabsCounter == FOLDER_COUNTER_GLASS) {
            folderTabsCounter = FOLDER_COUNTER_ACCENT;
        }
        if (ApplicationLoader.applicationContext != null) {
            SharedPreferences prefs = ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit()
                    .putInt("folderTabsIndicator", folderTabsIndicator)
                    .putInt("folderTabsContainer", folderTabsContainer)
                    .putInt("folderTabsCounter", folderTabsCounter)
                    .putInt("folderTabsStyle", folderTabsStyle)
                    .putBoolean("folderTabsCompact", folderTabsCompact)
                    .putBoolean("folderTabsCentered", folderTabsCentered)
                    .putBoolean("folderTabsGlassEnabled", folderTabsGlassEnabled)
                    .putInt("folderTabsPillShape", folderTabsPillShape)
                    .apply();
        }
    }

    public static int getCurrentFolderTabsPreset() {
        ensureLoaded();
        if (folderTabsIndicator == FOLDER_INDICATOR_M3_EXPRESSIVE && folderTabsContainer == FOLDER_CONTAINER_TRANSPARENT && !folderTabsGlassEnabled) {
            if (folderTabsCounter == FOLDER_COUNTER_ACCENT && folderTabsStyle == FOLDER_TABS_ICON_AND_TEXT
                    && !folderTabsCompact && !folderTabsCentered) {
                return FOLDER_PRESET_M3_EXPRESSIVE;
            }
            if (folderTabsCounter == FOLDER_COUNTER_COMPACT && folderTabsStyle == FOLDER_TABS_TEXT_ONLY
                    && folderTabsCompact && !folderTabsCentered) {
                return FOLDER_PRESET_MINIMAL;
            }
            if (folderTabsCounter == FOLDER_COUNTER_COMPACT && folderTabsStyle == FOLDER_TABS_ICON_AND_TEXT
                    && !folderTabsCompact && !folderTabsCentered) {
                return FOLDER_PRESET_ICON_TEXT;
            }
            if (folderTabsCounter == FOLDER_COUNTER_COMPACT && folderTabsStyle == FOLDER_TABS_ICON_ONLY
                    && folderTabsCompact && folderTabsCentered) {
                return FOLDER_PRESET_ICONS_ONLY;
            }
        }
        return 0;
    }

    public static int getMainTabsVisibleCount() {
        ensureLoaded();
        int count = 1; // Chats is always visible
        if (mainTabsShowContacts) count++;
        if (mainTabsShowCalls) count++;
        if (mainTabsShowSettings) count++;
        if (mainTabsShowMusic) count++;
        if (mainTabsShowProfile) count++;
        if (mainTabsShowSaved) count++;
        if (mainTabsShowLagram) count++;
        return count;
    }

    public static int getCurrentMainTabsPreset() {
        ensureLoaded();
        if (mainTabsPillStyle == MAIN_TABS_PILL_M3_EXPRESSIVE
                && mainTabsLabelMode == MAIN_TABS_LABEL_ALWAYS
                && mainTabsWidthMode == MAIN_TABS_WIDTH_AUTO
                && mainTabsShowBadge && mainTabsShowBottomFade
                && mainTabsShowContacts && !mainTabsShowCalls && mainTabsShowSettings
                && mainTabsShowMusic && mainTabsShowProfile && !mainTabsShowSaved && !mainTabsShowLagram) {
            return MAIN_TABS_PRESET_M3_EXPRESSIVE;
        }
        if (!mainTabsShowBadge) {
            return MAIN_TABS_PRESET_CUSTOM;
        }
        if (mainTabsLabelMode == MAIN_TABS_LABEL_ACTIVE_ONLY
                && mainTabsWidthMode == MAIN_TABS_WIDTH_AUTO
                && mainTabsShowBottomFade
                && mainTabsShowContacts && !mainTabsShowCalls && mainTabsShowSettings
                && mainTabsShowMusic && mainTabsShowProfile && !mainTabsShowSaved && !mainTabsShowLagram) {
            return MAIN_TABS_PRESET_EXPANDING;
        }
        if (mainTabsPillStyle != MAIN_TABS_PILL_M3_EXPRESSIVE
                && mainTabsLabelMode == MAIN_TABS_LABEL_ALWAYS
                && mainTabsWidthMode == MAIN_TABS_WIDTH_AUTO
                && mainTabsShowBottomFade
                && mainTabsShowContacts && !mainTabsShowCalls && mainTabsShowSettings
                && mainTabsShowMusic && mainTabsShowProfile && !mainTabsShowSaved && !mainTabsShowLagram) {
            return MAIN_TABS_PRESET_CLASSIC;
        }
        if (mainTabsLabelMode == MAIN_TABS_LABEL_ACTIVE_ONLY
                && mainTabsWidthMode == MAIN_TABS_WIDTH_COMPACT
                && mainTabsShowBottomFade
                && !mainTabsShowContacts && !mainTabsShowCalls && mainTabsShowSettings
                && !mainTabsShowMusic && mainTabsShowProfile && !mainTabsShowSaved && !mainTabsShowLagram) {
            return MAIN_TABS_PRESET_MINIMAL;
        }
        if (mainTabsLabelMode == MAIN_TABS_LABEL_ICONS_ONLY
                && mainTabsWidthMode == MAIN_TABS_WIDTH_COMPACT
                && !mainTabsShowBottomFade
                && mainTabsShowContacts && !mainTabsShowCalls && mainTabsShowSettings
                && mainTabsShowMusic && mainTabsShowProfile && !mainTabsShowSaved && !mainTabsShowLagram) {
            return MAIN_TABS_PRESET_ICONS_ONLY;
        }
        if (mainTabsLabelMode == MAIN_TABS_LABEL_ACTIVE_ONLY
                && mainTabsWidthMode == MAIN_TABS_WIDTH_WIDE
                && mainTabsShowBottomFade
                && mainTabsShowContacts && mainTabsShowCalls && mainTabsShowSettings
                && mainTabsShowMusic && mainTabsShowProfile && mainTabsShowSaved && !mainTabsShowLagram) {
            return MAIN_TABS_PRESET_FULL;
        }
        return MAIN_TABS_PRESET_CUSTOM;
    }

    public static void applyMainTabsPreset(int preset) {
        ensureLoaded();
        switch (preset) {
            case MAIN_TABS_PRESET_M3_EXPRESSIVE:
                mainTabsShowContacts = true;
                mainTabsShowCalls = false;
                mainTabsShowSettings = true;
                mainTabsShowMusic = true;
                mainTabsShowProfile = true;
                mainTabsShowSaved = false;
                mainTabsShowLagram = false;
                mainTabsLabelMode = MAIN_TABS_LABEL_ALWAYS;
                mainTabsShowLabels = true;
                mainTabsShowBadge = true;
                mainTabsShowBottomFade = true;
                mainTabsBarGlass = false;
                mainTabsPillStyle = MAIN_TABS_PILL_M3_EXPRESSIVE;
                mainTabsPillGlass = false;
                mainTabsPillAccentTint = true;
                mainTabsWidthMode = MAIN_TABS_WIDTH_AUTO;
                break;
            case MAIN_TABS_PRESET_EXPANDING:
                mainTabsShowContacts = true;
                mainTabsShowCalls = false;
                mainTabsShowSettings = true;
                mainTabsShowMusic = true;
                mainTabsShowProfile = true;
                mainTabsShowSaved = false;
                mainTabsShowLagram = false;
                mainTabsOrder = MAIN_TABS_ORDER_DEFAULT;
                cachedMainTabsOrderSource = null;
                cachedMainTabsOrderList = null;
                mainTabsLabelMode = MAIN_TABS_LABEL_ACTIVE_ONLY;
                mainTabsShowLabels = true;
                mainTabsShowBadge = true;
                mainTabsShowBottomFade = true;
                mainTabsBarGlass = true;
                mainTabsWidthMode = MAIN_TABS_WIDTH_AUTO;
                break;
            case MAIN_TABS_PRESET_MINIMAL:
                mainTabsShowContacts = false;
                mainTabsShowCalls = false;
                mainTabsShowSettings = true;
                mainTabsShowMusic = false;
                mainTabsShowProfile = true;
                mainTabsShowSaved = false;
                mainTabsShowLagram = false;
                mainTabsLabelMode = MAIN_TABS_LABEL_ACTIVE_ONLY;
                mainTabsShowLabels = true;
                mainTabsShowBadge = true;
                mainTabsShowBottomFade = true;
                mainTabsBarGlass = true;
                mainTabsWidthMode = MAIN_TABS_WIDTH_COMPACT;
                break;
            case MAIN_TABS_PRESET_ICONS_ONLY:
                mainTabsShowContacts = true;
                mainTabsShowCalls = false;
                mainTabsShowSettings = true;
                mainTabsShowMusic = true;
                mainTabsShowProfile = true;
                mainTabsShowSaved = false;
                mainTabsShowLagram = false;
                mainTabsLabelMode = MAIN_TABS_LABEL_ICONS_ONLY;
                mainTabsShowLabels = false;
                mainTabsShowBadge = true;
                mainTabsShowBottomFade = false;
                mainTabsBarGlass = true;
                mainTabsWidthMode = MAIN_TABS_WIDTH_COMPACT;
                break;
            case MAIN_TABS_PRESET_FULL:
                mainTabsShowContacts = true;
                mainTabsShowCalls = true;
                mainTabsShowSettings = true;
                mainTabsShowMusic = true;
                mainTabsShowProfile = true;
                mainTabsShowSaved = true;
                mainTabsShowLagram = false;
                mainTabsLabelMode = MAIN_TABS_LABEL_ACTIVE_ONLY;
                mainTabsShowLabels = true;
                mainTabsShowBadge = true;
                mainTabsShowBottomFade = true;
                mainTabsBarGlass = true;
                mainTabsWidthMode = MAIN_TABS_WIDTH_WIDE;
                break;
            case MAIN_TABS_PRESET_CLASSIC:
            default:
                mainTabsShowContacts = true;
                mainTabsShowCalls = false;
                mainTabsShowSettings = true;
                mainTabsShowMusic = true;
                mainTabsShowProfile = true;
                mainTabsShowSaved = false;
                mainTabsShowLagram = false;
                mainTabsLabelMode = MAIN_TABS_LABEL_ALWAYS;
                mainTabsShowLabels = true;
                mainTabsShowBadge = true;
                mainTabsShowBottomFade = true;
                mainTabsBarGlass = false;
                if (mainTabsPillStyle == MAIN_TABS_PILL_M3_EXPRESSIVE) {
                    mainTabsPillStyle = MAIN_TABS_PILL_CHIP;
                }
                mainTabsPillGlass = false;
                mainTabsWidthMode = MAIN_TABS_WIDTH_AUTO;
                break;
        }
        mainTabsBarGlass = false;
        mainTabsPillGlass = false;
        if (mainTabsPillStyle == MAIN_TABS_PILL_GLASS) {
            mainTabsPillStyle = MAIN_TABS_PILL_M3_EXPRESSIVE;
        }
        if (ApplicationLoader.applicationContext != null) {
            ApplicationLoader.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean("mainTabsShowContacts", mainTabsShowContacts)
                    .putBoolean("mainTabsShowCalls", mainTabsShowCalls)
                    .putBoolean("mainTabsShowSettings", mainTabsShowSettings)
                    .putBoolean("mainTabsShowMusic", mainTabsShowMusic)
                    .putBoolean("mainTabsShowProfile", mainTabsShowProfile)
                    .putBoolean("mainTabsShowSaved", mainTabsShowSaved)
                    .putBoolean("mainTabsShowLagram", mainTabsShowLagram)
                    .putString("mainTabsOrder", mainTabsOrder)
                    .putInt("mainTabsLabelMode", mainTabsLabelMode)
                    .putBoolean("mainTabsShowLabels", mainTabsShowLabels)
                    .putBoolean("mainTabsShowBadge", mainTabsShowBadge)
                    .putBoolean("mainTabsShowBottomFade", mainTabsShowBottomFade)
                    .putBoolean("mainTabsBarGlass", mainTabsBarGlass)
                    .putInt("mainTabsPillStyle", mainTabsPillStyle)
                    .putBoolean("mainTabsPillGlass", mainTabsPillGlass)
                    .putBoolean("mainTabsPillAccentTint", mainTabsPillAccentTint)
                    .putInt("mainTabsWidthMode", mainTabsWidthMode)
                    .apply();
        }
    }

    // --- Chats & Message Focus setters/toggles ---
    public static boolean toggleMessageFocusEnabled() {
        ensureLoaded();
        messageFocusEnabled = !messageFocusEnabled;
        saveBoolean("messageFocusEnabled", messageFocusEnabled);
        return messageFocusEnabled;
    }

    public static boolean toggleMessageFocusBlur() {
        ensureLoaded();
        messageFocusBlur = !messageFocusBlur;
        saveBoolean("messageFocusBlur", messageFocusBlur);
        return messageFocusBlur;
    }

    public static void setMessageFocusStyle(int style) {
        ensureLoaded();
        messageFocusStyle = style;
        saveInt("messageFocusStyle", messageFocusStyle);
    }

    public static void setDoubleTapAction(int value) {
        ensureLoaded();
        doubleTapAction = value;
        doubleTapActionOutgoing = value;
        doubleTapActionIncoming = value;
        saveInt("doubleTapAction", doubleTapAction);
        saveInt("doubleTapActionOutgoing", doubleTapActionOutgoing);
        saveInt("doubleTapActionIncoming", doubleTapActionIncoming);
    }

    public static void setDoubleTapActionOutgoing(int value) {
        ensureLoaded();
        doubleTapActionOutgoing = value;
        saveInt("doubleTapActionOutgoing", doubleTapActionOutgoing);
    }

    public static void setDoubleTapActionIncoming(int value) {
        ensureLoaded();
        doubleTapActionIncoming = value;
        saveInt("doubleTapActionIncoming", doubleTapActionIncoming);
    }

    public static boolean toggleHideKeyboardOnScroll() {
        ensureLoaded();
        hideKeyboardOnScroll = !hideKeyboardOnScroll;
        saveBoolean("hideKeyboardOnScroll", hideKeyboardOnScroll);
        return hideKeyboardOnScroll;
    }

    public static boolean toggleDisableNextChannelJump() {
        ensureLoaded();
        disableNextChannelJump = !disableNextChannelJump;
        saveBoolean("disableNextChannelJump", disableNextChannelJump);
        return disableNextChannelJump;
    }

    public static boolean toggleConfirmBeforeCall() {
        ensureLoaded();
        confirmBeforeCall = !confirmBeforeCall;
        saveBoolean("confirmBeforeCall", confirmBeforeCall);
        return confirmBeforeCall;
    }

    public static boolean toggleConfirmBeforeSendSticker() {
        ensureLoaded();
        confirmBeforeSendSticker = !confirmBeforeSendSticker;
        saveBoolean("confirmBeforeSendSticker", confirmBeforeSendSticker);
        return confirmBeforeSendSticker;
    }

    public static boolean toggleDisableVoiceVideoToggle() {
        ensureLoaded();
        disableVoiceVideoToggle = !disableVoiceVideoToggle;
        saveBoolean("disableVoiceVideoToggle", disableVoiceVideoToggle);
        return disableVoiceVideoToggle;
    }

    public static boolean toggleDisableProximitySensor() {
        ensureLoaded();
        disableProximitySensor = !disableProximitySensor;
        saveBoolean("disableProximitySensor", disableProximitySensor);
        return disableProximitySensor;
    }

    public static boolean toggleForwardWithoutQuote() {
        ensureLoaded();
        forwardWithoutQuote = !forwardWithoutQuote;
        saveBoolean("forwardWithoutQuote", forwardWithoutQuote);
        return forwardWithoutQuote;
    }

    public static boolean toggleHideShareButtonInChannels() {
        ensureLoaded();
        hideShareButtonInChannels = !hideShareButtonInChannels;
        saveBoolean("hideShareButtonInChannels", hideShareButtonInChannels);
        return hideShareButtonInChannels;
    }

    public static void setStickerSize(int size) {
        ensureLoaded();
        stickerSize = Math.max(4, Math.min(20, size));
        saveInt("stickerSize", stickerSize);
    }

    public static void setGifSize(int size) {
        ensureLoaded();
        gifSize = Math.max(4, Math.min(20, size));
        saveInt("gifSize", gifSize);
    }

    public static void setDeleteEffect(int effect) {
        ensureLoaded();
        deleteEffect = effect;
        saveInt("deleteEffect", deleteEffect);
    }

    public static boolean toggleShowPageUpButton() {
        ensureLoaded();
        showPageUpButton = !showPageUpButton;
        saveBoolean("showPageUpButton", showPageUpButton);
        return showPageUpButton;
    }

    public static boolean toggleUnlimitedSelection() {
        ensureLoaded();
        unlimitedSelection = !unlimitedSelection;
        saveBoolean("unlimitedSelection", unlimitedSelection);
        return unlimitedSelection;
    }

    public static boolean toggleFastSelection() {
        ensureLoaded();
        fastSelection = !fastSelection;
        saveBoolean("fastSelection", fastSelection);
        return fastSelection;
    }

    public static boolean toggleShowWeekdayInDate() {
        ensureLoaded();
        showWeekdayInDate = !showWeekdayInDate;
        saveBoolean("showWeekdayInDate", showWeekdayInDate);
        return showWeekdayInDate;
    }

    public static boolean toggleShowForwardTime() {
        ensureLoaded();
        showForwardTime = !showForwardTime;
        saveBoolean("showForwardTime", showForwardTime);
        return showForwardTime;
    }

    public static boolean toggleShowPollPreview() {
        ensureLoaded();
        showPollPreview = !showPollPreview;
        saveBoolean("showPollPreview", showPollPreview);
        return showPollPreview;
    }

    public static boolean toggleShowStickerPackOwner() {
        ensureLoaded();
        showStickerPackOwner = !showStickerPackOwner;
        saveBoolean("showStickerPackOwner", showStickerPackOwner);
        return showStickerPackOwner;
    }

    public static boolean toggleShowForwardsCounter() {
        ensureLoaded();
        showForwardsCounter = !showForwardsCounter;
        saveBoolean("showForwardsCounter", showForwardsCounter);
        return showForwardsCounter;
    }

    public static boolean toggleTextAppearAnimation() {
        ensureLoaded();
        textAppearAnimation = !textAppearAnimation;
        saveBoolean("textAppearAnimation", textAppearAnimation);
        return textAppearAnimation;
    }

    // --- Media & Network setters/toggles ---
    public static boolean toggleTurboDownloads() {
        ensureLoaded();
        turboDownloads = !turboDownloads;
        downloadSpeedBoost = turboDownloads ? DOWNLOAD_BOOST_FAST : DOWNLOAD_BOOST_OFF;
        saveBoolean("turboDownloads", turboDownloads);
        saveInt("downloadSpeedBoost", downloadSpeedBoost);
        return turboDownloads;
    }

    public static void setDownloadSpeedBoost(int level) {
        ensureLoaded();
        downloadSpeedBoost = level;
        turboDownloads = level > DOWNLOAD_BOOST_OFF;
        saveInt("downloadSpeedBoost", downloadSpeedBoost);
        saveBoolean("turboDownloads", turboDownloads);
    }

    public static boolean toggleTurboUploads() {
        ensureLoaded();
        turboUploads = !turboUploads;
        saveBoolean("turboUploads", turboUploads);
        return turboUploads;
    }

    public static boolean toggleSendPhotosInHd() {
        ensureLoaded();
        sendPhotosInHd = !sendPhotosInHd;
        saveBoolean("sendPhotosInHd", sendPhotosInHd);
        return sendPhotosInHd;
    }

    public static boolean toggleRearCameraForRoundVideo() {
        ensureLoaded();
        rearCameraForRoundVideo = !rearCameraForRoundVideo;
        saveBoolean("rearCameraForRoundVideo", rearCameraForRoundVideo);
        return rearCameraForRoundVideo;
    }

    public static boolean togglePauseVideoOnMinimize() {
        ensureLoaded();
        pauseVideoOnMinimize = !pauseVideoOnMinimize;
        saveBoolean("pauseVideoOnMinimize", pauseVideoOnMinimize);
        return pauseVideoOnMinimize;
    }

    public static boolean toggleAutoplayVoiceInRow() {
        ensureLoaded();
        autoplayVoiceInRow = !autoplayVoiceInRow;
        saveBoolean("autoplayVoiceInRow", autoplayVoiceInRow);
        return autoplayVoiceInRow;
    }

    public static boolean toggleAutoplayRoundInRow() {
        ensureLoaded();
        autoplayRoundInRow = !autoplayRoundInRow;
        saveBoolean("autoplayRoundInRow", autoplayRoundInRow);
        return autoplayRoundInRow;
    }

    public static boolean toggleAutoplayMusicInRow() {
        ensureLoaded();
        autoplayMusicInRow = !autoplayMusicInRow;
        saveBoolean("autoplayMusicInRow", autoplayMusicInRow);
        return autoplayMusicInRow;
    }

    public static boolean toggleMediaGlow() {
        ensureLoaded();
        mediaGlow = !mediaGlow;
        saveBoolean("mediaGlow", mediaGlow);
        return mediaGlow;
    }

    public static boolean toggleCompactRoundCamera() {
        ensureLoaded();
        compactRoundCamera = !compactRoundCamera;
        saveBoolean("compactRoundCamera", compactRoundCamera);
        return compactRoundCamera;
    }

    // --- Performance & General setters/toggles ---
    public static boolean toggleHighRefreshRateScroll() {
        ensureLoaded();
        highRefreshRateScroll = !highRefreshRateScroll;
        saveBoolean("highRefreshRateScroll", highRefreshRateScroll);
        return highRefreshRateScroll;
    }

    public static boolean toggleDisableSponsoredMessages() {
        ensureLoaded();
        disableSponsoredMessages = !disableSponsoredMessages;
        saveBoolean("disableSponsoredMessages", disableSponsoredMessages);
        return disableSponsoredMessages;
    }

    public static boolean toggleHideSimilarChannels() {
        ensureLoaded();
        hideSimilarChannels = !hideSimilarChannels;
        saveBoolean("hideSimilarChannels", hideSimilarChannels);
        return hideSimilarChannels;
    }

    public static void setForcePerformanceClass(int value) {
        ensureLoaded();
        forcePerformanceClass = clampInt(value, -1, 2);
        saveInt("forcePerformanceClass", forcePerformanceClass);
    }

    public static boolean toggleShowJoinDate() {
        ensureLoaded();
        showJoinDate = !showJoinDate;
        saveBoolean("showJoinDate", showJoinDate);
        return showJoinDate;
    }

    public static boolean toggleOpenArchiveOnPull() {
        ensureLoaded();
        openArchiveOnPull = !openArchiveOnPull;
        saveBoolean("openArchiveOnPull", openArchiveOnPull);
        return openArchiveOnPull;
    }

    public static void setHapticsLevel(int level) {
        ensureLoaded();
        hapticsLevel = clampInt(level, HAPTICS_OFF, HAPTICS_STRONG);
        saveInt("hapticsLevel", hapticsLevel);
    }

    // --- Privacy & Ghost Mode setters/toggles ---
    public static boolean toggleGhostMode() {
        ensureLoaded();
        ghostModeEnabled = !ghostModeEnabled;
        saveBoolean("ghostModeEnabled", ghostModeEnabled);
        return ghostModeEnabled;
    }

    public static boolean toggleGhostDontReadMessages() {
        ensureLoaded();
        ghostDontReadMessages = !ghostDontReadMessages;
        saveBoolean("ghostDontReadMessages", ghostDontReadMessages);
        return ghostDontReadMessages;
    }

    public static boolean toggleGhostDontReadStories() {
        ensureLoaded();
        ghostDontReadStories = !ghostDontReadStories;
        saveBoolean("ghostDontReadStories", ghostDontReadStories);
        return ghostDontReadStories;
    }

    public static boolean toggleGhostDontSendTyping() {
        ensureLoaded();
        ghostDontSendTyping = !ghostDontSendTyping;
        saveBoolean("ghostDontSendTyping", ghostDontSendTyping);
        return ghostDontSendTyping;
    }

    public static boolean toggleGhostDontSendOnline() {
        ensureLoaded();
        ghostDontSendOnline = !ghostDontSendOnline;
        saveBoolean("ghostDontSendOnline", ghostDontSendOnline);
        return ghostDontSendOnline;
    }

    public static boolean toggleGhostSendOfflineAfterSend() {
        ensureLoaded();
        ghostSendOfflineAfterSend = !ghostSendOfflineAfterSend;
        saveBoolean("ghostSendOfflineAfterSend", ghostSendOfflineAfterSend);
        return ghostSendOfflineAfterSend;
    }

    public static boolean toggleGhostMarkReadOnSend() {
        ensureLoaded();
        ghostMarkReadOnSend = !ghostMarkReadOnSend;
        saveBoolean("ghostMarkReadOnSend", ghostMarkReadOnSend);
        return ghostMarkReadOnSend;
    }

    public static boolean toggleGhostDontReadContents() {
        ensureLoaded();
        ghostDontReadContents = !ghostDontReadContents;
        saveBoolean("ghostDontReadContents", ghostDontReadContents);
        return ghostDontReadContents;
    }

    public static boolean toggleGhostDontReadReactions() {
        ensureLoaded();
        ghostDontReadReactions = !ghostDontReadReactions;
        saveBoolean("ghostDontReadReactions", ghostDontReadReactions);
        return ghostDontReadReactions;
    }

    public static boolean toggleGhostDontSendScreenshot() {
        ensureLoaded();
        ghostDontSendScreenshot = !ghostDontSendScreenshot;
        saveBoolean("ghostDontSendScreenshot", ghostDontSendScreenshot);
        return ghostDontSendScreenshot;
    }

    public static boolean toggleGhostDontSendChannelViews() {
        ensureLoaded();
        ghostDontSendChannelViews = !ghostDontSendChannelViews;
        saveBoolean("ghostDontSendChannelViews", ghostDontSendChannelViews);
        return ghostDontSendChannelViews;
    }

    public static boolean toggleGhostSendSilentByDefault() {
        ensureLoaded();
        ghostSendSilentByDefault = !ghostSendSilentByDefault;
        saveBoolean("ghostSendSilentByDefault", ghostSendSilentByDefault);
        return ghostSendSilentByDefault;
    }

    public static void setGhostReadOnSendDelaySec(int sec) {
        ensureLoaded();
        ghostReadOnSendDelaySec = clampInt(sec, 1, 15);
        saveInt("ghostReadOnSendDelaySec", ghostReadOnSendDelaySec);
    }

    public static boolean toggleKeepDisappearingMedia() {
        ensureLoaded();
        keepDisappearingMedia = !keepDisappearingMedia;
        saveBoolean("keepDisappearingMedia", keepDisappearingMedia);
        return keepDisappearingMedia;
    }

    public static boolean isGhostReadMessagesActive() {
        ensureLoaded();
        return ghostModeEnabled && ghostDontReadMessages;
    }

    public static boolean isGhostReadStoriesActive() {
        ensureLoaded();
        return ghostModeEnabled && ghostDontReadStories;
    }

    public static boolean isGhostTypingActive() {
        ensureLoaded();
        return ghostModeEnabled && ghostDontSendTyping;
    }

    public static boolean isGhostOnlineActive() {
        ensureLoaded();
        return ghostModeEnabled && ghostDontSendOnline;
    }

    public static void applyGhostProfile(int profile) {
        ensureLoaded();
        ghostModeEnabled = true;
        switch (profile) {
            case GHOST_PROFILE_READ_ONLY:
                ghostDontReadMessages = true;
                ghostDontReadContents = true;
                ghostDontReadStories = true;
                ghostDontReadReactions = true;
                ghostDontSendTyping = false;
                ghostDontSendOnline = false;
                ghostDontSendScreenshot = true;
                ghostDontSendChannelViews = true;
                ghostSendSilentByDefault = false;
                ghostSendOfflineAfterSend = false;
                ghostMarkReadOnSend = false;
                ghostStrictOfflineLock = false;
                ghostHideIncomingPreview = false;
                break;
            case GHOST_PROFILE_SILENT_NINJA:
                ghostDontReadMessages = true;
                ghostDontReadContents = true;
                ghostDontReadStories = true;
                ghostDontReadReactions = true;
                ghostDontSendTyping = true;
                ghostDontSendOnline = true;
                ghostDontSendScreenshot = true;
                ghostDontSendChannelViews = true;
                ghostSendSilentByDefault = true;
                ghostSendOfflineAfterSend = true;
                ghostMarkReadOnSend = false;
                ghostStrictOfflineLock = true;
                ghostHideIncomingPreview = true;
                break;
            case GHOST_PROFILE_TOTAL_STEALTH:
            default:
                ghostDontReadMessages = true;
                ghostDontReadContents = true;
                ghostDontReadStories = true;
                ghostDontReadReactions = true;
                ghostDontSendTyping = true;
                ghostDontSendOnline = true;
                ghostDontSendScreenshot = true;
                ghostDontSendChannelViews = true;
                ghostSendSilentByDefault = false;
                ghostSendOfflineAfterSend = true;
                ghostMarkReadOnSend = false;
                ghostStrictOfflineLock = true;
                ghostHideIncomingPreview = false;
                break;
        }
        if (ApplicationLoader.applicationContext != null) {
            ApplicationLoader.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean("ghostModeEnabled", ghostModeEnabled)
                    .putBoolean("ghostDontReadMessages", ghostDontReadMessages)
                    .putBoolean("ghostDontReadContents", ghostDontReadContents)
                    .putBoolean("ghostDontReadStories", ghostDontReadStories)
                    .putBoolean("ghostDontReadReactions", ghostDontReadReactions)
                    .putBoolean("ghostDontSendTyping", ghostDontSendTyping)
                    .putBoolean("ghostDontSendOnline", ghostDontSendOnline)
                    .putBoolean("ghostDontSendScreenshot", ghostDontSendScreenshot)
                    .putBoolean("ghostDontSendChannelViews", ghostDontSendChannelViews)
                    .putBoolean("ghostSendSilentByDefault", ghostSendSilentByDefault)
                    .putBoolean("ghostSendOfflineAfterSend", ghostSendOfflineAfterSend)
                    .putBoolean("ghostMarkReadOnSend", ghostMarkReadOnSend)
                    .putBoolean("ghostStrictOfflineLock", ghostStrictOfflineLock)
                    .putBoolean("ghostHideIncomingPreview", ghostHideIncomingPreview)
                    .apply();
        }
    }

    public static boolean toggleGhostStrictOfflineLock() {
        ensureLoaded();
        ghostStrictOfflineLock = !ghostStrictOfflineLock;
        saveBoolean("ghostStrictOfflineLock", ghostStrictOfflineLock);
        return ghostStrictOfflineLock;
    }

    public static boolean toggleGhostShowChatShortcut() {
        ensureLoaded();
        ghostShowChatShortcut = !ghostShowChatShortcut;
        saveBoolean("ghostShowChatShortcut", ghostShowChatShortcut);
        return ghostShowChatShortcut;
    }

    public static boolean toggleGhostHideIncomingPreview() {
        ensureLoaded();
        ghostHideIncomingPreview = !ghostHideIncomingPreview;
        saveBoolean("ghostHideIncomingPreview", ghostHideIncomingPreview);
        return ghostHideIncomingPreview;
    }

    // --- Per-Chat Ghost Overrides ---
    private static void parseChatGhostOverridesLocked(String json) {
        chatGhostOverridesMap.clear();
        if (json == null || json.length() <= 2 || "{}".equals(json) || json.trim().isEmpty()) {
            return;
        }
        try {
            JSONObject root = new JSONObject(json);
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                try {
                    long dialogId = Long.parseLong(k);
                    ChatGhostConfig cfg = ChatGhostConfig.fromJson(root.optJSONObject(k));
                    if (!cfg.isAllInherit()) {
                        chatGhostOverridesMap.put(dialogId, cfg);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static void persistChatGhostOverrides() {
        JSONObject root = new JSONObject();
        for (Map.Entry<Long, ChatGhostConfig> entry : chatGhostOverridesMap.entrySet()) {
            ChatGhostConfig cfg = entry.getValue();
            if (cfg != null && !cfg.isAllInherit()) {
                try {
                    root.put(String.valueOf(entry.getKey()), cfg.toJson());
                } catch (Exception ignored) {
                }
            }
        }
        ghostChatOverrides = root.toString();
        saveString("ghostChatOverrides", ghostChatOverrides);
    }

    public static ChatGhostConfig getChatGhostConfig(long dialogId) {
        ensureLoaded();
        if (dialogId == 0L) {
            return new ChatGhostConfig();
        }
        ChatGhostConfig cfg = chatGhostOverridesMap.get(dialogId);
        return cfg != null ? cfg : new ChatGhostConfig();
    }

    public static void setChatGhostConfig(long dialogId, ChatGhostConfig cfg) {
        ensureLoaded();
        if (dialogId == 0L) {
            return;
        }
        if (cfg == null || cfg.isAllInherit()) {
            chatGhostOverridesMap.remove(dialogId);
        } else {
            chatGhostOverridesMap.put(dialogId, cfg);
        }
        persistChatGhostOverrides();
    }

    public static void resetChatGhostConfig(long dialogId) {
        ensureLoaded();
        if (dialogId == 0L) {
            return;
        }
        if (chatGhostOverridesMap.remove(dialogId) != null) {
            persistChatGhostOverrides();
        }
    }

    public static void clearAllChatGhostOverrides() {
        ensureLoaded();
        chatGhostOverridesMap.clear();
        ghostChatOverrides = "{}";
        saveString("ghostChatOverrides", ghostChatOverrides);
    }

    public static boolean hasChatGhostOverride(long dialogId) {
        ensureLoaded();
        return dialogId != 0L && chatGhostOverridesMap.containsKey(dialogId);
    }

    public static int getChatGhostOverrideCount() {
        ensureLoaded();
        return chatGhostOverridesMap.size();
    }

    public static boolean hasAnyGhostRuleActive() {
        ensureLoaded();
        return ghostModeEnabled || !chatGhostOverridesMap.isEmpty();
    }

    public static void setActiveChatDialogId(long dialogId) {
        activeChatDialogId = dialogId;
    }

    private static boolean resolveTri(int overrideVal, boolean globalVal) {
        if (overrideVal == GHOST_OVERRIDE_ON) return true;
        if (overrideVal == GHOST_OVERRIDE_OFF) return false;
        return globalVal;
    }

    public static boolean isGhostActiveForDialog(long dialogId) {
        ensureLoaded();
        if (dialogId != 0L) {
            ChatGhostConfig cfg = chatGhostOverridesMap.get(dialogId);
            if (cfg != null && cfg.ghostEnabled != GHOST_OVERRIDE_INHERIT) {
                return cfg.ghostEnabled == GHOST_OVERRIDE_ON;
            }
        }
        return ghostModeEnabled;
    }

    public static boolean shouldSuppressReadStories(long dialogId) {
        if (!isGhostActiveForDialog(dialogId)) return false;
        return ghostDontReadStories;
    }

    public static boolean shouldSuppressReadMessages(long dialogId) {
        if (!isGhostActiveForDialog(dialogId)) return false;
        if (dialogId != 0L) {
            ChatGhostConfig cfg = chatGhostOverridesMap.get(dialogId);
            if (cfg != null) return resolveTri(cfg.dontReadMessages, ghostDontReadMessages);
        }
        return ghostDontReadMessages;
    }

    public static boolean shouldSuppressReadContents(long dialogId) {
        long targetId = dialogId != 0L ? dialogId : activeChatDialogId;
        if (!isGhostActiveForDialog(targetId)) return false;
        if (targetId != 0L) {
            ChatGhostConfig cfg = chatGhostOverridesMap.get(targetId);
            if (cfg != null) return resolveTri(cfg.dontReadContents, ghostDontReadContents);
        }
        return ghostDontReadContents;
    }

    public static boolean shouldSuppressTyping(long dialogId) {
        if (!isGhostActiveForDialog(dialogId)) return false;
        if (dialogId != 0L) {
            ChatGhostConfig cfg = chatGhostOverridesMap.get(dialogId);
            if (cfg != null) return resolveTri(cfg.dontSendTyping, ghostDontSendTyping);
        }
        return ghostDontSendTyping;
    }

    public static boolean shouldSuppressOnline(long dialogId) {
        long targetId = dialogId != 0L ? dialogId : activeChatDialogId;
        if (!isGhostActiveForDialog(targetId)) return false;
        if (targetId != 0L) {
            ChatGhostConfig cfg = chatGhostOverridesMap.get(targetId);
            if (cfg != null) return resolveTri(cfg.dontSendOnline, ghostDontSendOnline);
        }
        return ghostDontSendOnline;
    }

    public static boolean shouldHideIncoming(long dialogId) {
        ensureLoaded();
        if (dialogId != 0L) {
            ChatGhostConfig cfg = chatGhostOverridesMap.get(dialogId);
            if (cfg != null && cfg.hideIncoming != GHOST_OVERRIDE_INHERIT) {
                return cfg.hideIncoming == GHOST_OVERRIDE_ON;
            }
        }
        return ghostModeEnabled && ghostHideIncomingPreview;
    }

    public static boolean shouldSendSilent(long dialogId) {
        if (!isGhostActiveForDialog(dialogId)) return false;
        if (dialogId != 0L) {
            ChatGhostConfig cfg = chatGhostOverridesMap.get(dialogId);
            if (cfg != null) return resolveTri(cfg.sendSilent, ghostSendSilentByDefault);
        }
        return ghostSendSilentByDefault;
    }

    public static boolean shouldMarkReadOnSend(long dialogId) {
        if (!isGhostActiveForDialog(dialogId)) return true;
        if (dialogId != 0L) {
            ChatGhostConfig cfg = chatGhostOverridesMap.get(dialogId);
            if (cfg != null) return resolveTri(cfg.markReadOnSend, ghostMarkReadOnSend);
        }
        return ghostMarkReadOnSend;
    }

    // --- Deleted Bubble & Label Customization ---
    public static void setDeletedBubbleStyle(int style) {
        ensureLoaded();
        deletedBubbleStyle = clampInt(style, DELETED_BUBBLE_LABEL_ONLY, DELETED_BUBBLE_TRANSLUCENT);
        saveInt("deletedBubbleStyle", deletedBubbleStyle);
    }

    public static void setDeletedBubbleTintColor(int color) {
        ensureLoaded();
        deletedBubbleTintColor = color;
        saveInt("deletedBubbleTintColor", deletedBubbleTintColor);
    }

    public static void setDeletedBubbleTintAlpha(int alphaPercent) {
        ensureLoaded();
        deletedBubbleTintAlpha = clampInt(alphaPercent, 5, 45);
        saveInt("deletedBubbleTintAlpha", deletedBubbleTintAlpha);
    }

    public static void setDeletedBubbleOpacity(int opacityPercent) {
        ensureLoaded();
        deletedBubbleOpacity = clampInt(opacityPercent, 40, 100);
        saveInt("deletedBubbleOpacity", deletedBubbleOpacity);
    }

    public static void setDeletedLabelText(String text) {
        ensureLoaded();
        deletedLabelText = text != null ? text.trim() : "";
        saveString("deletedLabelText", deletedLabelText);
    }

    public static void setDeletedLabelStyle(int style) {
        ensureLoaded();
        deletedLabelStyle = clampInt(style, DELETED_LABEL_TEXT_TIME, DELETED_LABEL_ICON_ONLY);
        saveInt("deletedLabelStyle", deletedLabelStyle);
    }

    public static boolean toggleDeletedLabelColorize() {
        ensureLoaded();
        deletedLabelColorize = !deletedLabelColorize;
        saveBoolean("deletedLabelColorize", deletedLabelColorize);
        return deletedLabelColorize;
    }

    public static String formatDeletedTimeLabel(String formattedTime, String defaultLabel) {
        ensureLoaded();
        String baseLabel = (deletedLabelText != null && !deletedLabelText.isEmpty())
                ? deletedLabelText
                : (defaultLabel != null ? defaultLabel : "deleted");
        switch (deletedLabelStyle) {
            case DELETED_LABEL_TRASH_TEXT:
                return "\uD83D\uDDD1 " + baseLabel + " • " + formattedTime;
            case DELETED_LABEL_GHOST_TEXT:
                return "\uD83D\uDC7B " + baseLabel + " • " + formattedTime;
            case DELETED_LABEL_ICON_ONLY:
                return "\uD83D\uDDD1 • " + formattedTime;
            case DELETED_LABEL_TEXT_TIME:
            default:
                return baseLabel + " • " + formattedTime;
        }
    }

    // --- Fast & Optimized Full-Chat Translation ---
    public static boolean toggleFastChatTranslateEnabled() {
        ensureLoaded();
        fastChatTranslateEnabled = !fastChatTranslateEnabled;
        saveBoolean("fastChatTranslateEnabled", fastChatTranslateEnabled);
        return fastChatTranslateEnabled;
    }

    public static void setFastTranslateEngine(int engine) {
        ensureLoaded();
        fastTranslateEngine = clampInt(engine, TRANSLATE_ENGINE_AUTO, TRANSLATE_ENGINE_FAST_ALT);
        saveInt("fastTranslateEngine", fastTranslateEngine);
    }

    public static boolean toggleFastTranslateUnlockNoPremium() {
        ensureLoaded();
        fastTranslateUnlockNoPremium = !fastTranslateUnlockNoPremium;
        saveBoolean("fastTranslateUnlockNoPremium", fastTranslateUnlockNoPremium);
        return fastTranslateUnlockNoPremium;
    }

    public static void setFastTranslateBatchSize(int size) {
        ensureLoaded();
        fastTranslateBatchSize = clampInt(size, 10, 50);
        saveInt("fastTranslateBatchSize", fastTranslateBatchSize);
    }

    public static boolean toggleFastTranslateCacheEnabled() {
        ensureLoaded();
        fastTranslateCacheEnabled = !fastTranslateCacheEnabled;
        saveBoolean("fastTranslateCacheEnabled", fastTranslateCacheEnabled);
        return fastTranslateCacheEnabled;
    }

    // --- History & Anti-Restrictions setters/toggles ---
    public static boolean toggleSaveDeletedMessages() {
        ensureLoaded();
        saveDeletedMessages = !saveDeletedMessages;
        saveBoolean("saveDeletedMessages", saveDeletedMessages);
        return saveDeletedMessages;
    }

    public static boolean toggleSaveEditedMessages() {
        ensureLoaded();
        saveEditedMessages = !saveEditedMessages;
        saveBoolean("saveEditedMessages", saveEditedMessages);
        return saveEditedMessages;
    }

    public static boolean toggleAllowScreenshots() {
        ensureLoaded();
        allowScreenshots = !allowScreenshots;
        saveBoolean("allowScreenshots", allowScreenshots);
        return allowScreenshots;
    }

    public static boolean toggleBypassNoForwards() {
        ensureLoaded();
        bypassNoForwards = !bypassNoForwards;
        saveBoolean("bypassNoForwards", bypassNoForwards);
        return bypassNoForwards;
    }

    // --- Export / Import / Reset ---
    public static void setChatHeaderStyle(int value) {
        ensureLoaded();
        chatHeaderStyle = Math.max(0, Math.min(1, value));
        saveInt("chatHeaderStyle", chatHeaderStyle);
    }

    public static void toggleChatHeaderUnreadCounter() {
        ensureLoaded();
        chatHeaderUnreadCounter = !chatHeaderUnreadCounter;
        saveBoolean("chatHeaderUnreadCounter", chatHeaderUnreadCounter);
    }

    public static void setChatHeaderSubtitleMode(int value) {
        ensureLoaded();
        chatHeaderSubtitleMode = Math.max(0, Math.min(2, value));
        saveInt("chatHeaderSubtitleMode", chatHeaderSubtitleMode);
    }

    public static void toggleChatHeaderQuickCall() {
        ensureLoaded();
        chatHeaderQuickCall = !chatHeaderQuickCall;
        saveBoolean("chatHeaderQuickCall", chatHeaderQuickCall);
    }

    public static void toggleChatHeaderOnlineDot() {
        ensureLoaded();
        chatHeaderOnlineDot = !chatHeaderOnlineDot;
        saveBoolean("chatHeaderOnlineDot", chatHeaderOnlineDot);
    }

    public static String exportToJson() {
        ensureLoaded();
        try {
            JSONObject obj = new JSONObject();
            obj.put("ios27BottomBar", ios27BottomBar);
            obj.put("amoledSettingsBackdrop", amoledSettingsBackdrop);
            obj.put("homeChatMosaicEnabled", homeChatMosaicEnabled);
            obj.put("materialExpressiveStyleEnabled", materialExpressiveStyleEnabled);
            obj.put("m3eDynamicWallpaperColor", m3eDynamicWallpaperColor);
            obj.put("wavyLoadingEnabled", wavyLoadingEnabled);
            obj.put("wavyLoadingDownloads", wavyLoadingDownloads);
            obj.put("wavyMusicSeekBar", wavyMusicSeekBar);
            obj.put("musicAmbientLightEnabled", musicAmbientLightEnabled);
            obj.put("wavyLoadingExtended", wavyLoadingExtended);
            obj.put("homeChatMosaicGapDp", homeChatMosaicGapDp);
            obj.put("homeChatMosaicOuterRadiusDp", homeChatMosaicOuterRadiusDp);
            obj.put("homeChatMosaicInnerRadiusDp", homeChatMosaicInnerRadiusDp);
            obj.put("homeChatMosaicSideMarginDp", homeChatMosaicSideMarginDp);
            obj.put("homeChatMosaicGroupGapDp", homeChatMosaicGroupGapDp);
            obj.put("animationSpeed", animationSpeed);
            obj.put("hideStories", hideStories);
            obj.put("hideStoriesInProfile", hideStoriesInProfile);
            obj.put("hideStoryPosting", hideStoryPosting);
            obj.put("hideAllChatsFolder", hideAllChatsFolder);
            obj.put("hidePhoneNumber", hidePhoneNumber);
            obj.put("hideTelegramBloat", hideTelegramBloat);
            obj.put("showSecondsInTime", showSecondsInTime);
            obj.put("showIdAndDc", showIdAndDc);
            obj.put("idFormatBotApi", idFormatBotApi);
            obj.put("useSystemFonts", useSystemFonts);
            obj.put("showBubbleTails", showBubbleTails);
            obj.put("glassMessages", glassMessages);
            obj.put("glassMessagesAlpha", glassMessagesAlpha);
            obj.put("glassSideBlackRim", glassSideBlackRim);
            obj.put("glassTopBottomWhiteRim", glassTopBottomWhiteRim);
            obj.put("glassInteriorFill", glassInteriorFill);
            obj.put("glassSpatialCoreWarp", glassSpatialCoreWarp);
            obj.put("glassSpatialTwist", glassSpatialTwist);
            obj.put("glassEdgeBend", glassEdgeBend);
            obj.put("glassRimSoftness", glassRimSoftness);
            obj.put("glassLightHighlight", glassLightHighlight);
            obj.put("glassDarkHighlight", glassDarkHighlight);
            obj.put("glassCleanCorners", glassCleanCorners);
            obj.put("glassCircularCurve", glassCircularCurve);
            obj.put("glassPreset", glassPreset);
            obj.put("harmonyLightInBlurMode", harmonyLightInBlurMode);
            obj.put("glassMessagesBorder", glassMessagesBorder);
            obj.put("glassMessagesStyle", glassMessagesStyle);
            obj.put("messageTickStyle", messageTickStyle);
            obj.put("chatEdgeBlur", chatEdgeBlur);
            obj.put("folderTabsStyle", folderTabsStyle);
            obj.put("showFolderCounters", showFolderCounters);
            obj.put("rememberLastFolder", rememberLastFolder);
            obj.put("mainTabsShowContacts", mainTabsShowContacts);
            obj.put("mainTabsShowCalls", mainTabsShowCalls);
            obj.put("mainTabsShowSettings", mainTabsShowSettings);
            obj.put("mainTabsShowMusic", mainTabsShowMusic);
            obj.put("mainTabsShowProfile", mainTabsShowProfile);
            obj.put("mainTabsShowSaved", mainTabsShowSaved);
            obj.put("mainTabsShowLagram", mainTabsShowLagram);
            obj.put("mainTabsOrder", mainTabsOrder);
            obj.put("chatHeaderStyle", chatHeaderStyle);
            obj.put("chatHeaderUnreadCounter", chatHeaderUnreadCounter);
            obj.put("chatHeaderSubtitleMode", chatHeaderSubtitleMode);
            obj.put("chatHeaderQuickCall", chatHeaderQuickCall);
            obj.put("chatHeaderOnlineDot", chatHeaderOnlineDot);
            obj.put("mainTabsShowLabels", mainTabsShowLabels);
            obj.put("mainTabsLabelMode", mainTabsLabelMode);
            obj.put("mainTabsShowBadge", mainTabsShowBadge);
            obj.put("mainTabsShowBottomFade", mainTabsShowBottomFade);
            obj.put("mainTabsWidthMode", mainTabsWidthMode);
            obj.put("mainTabsBarGlass", mainTabsBarGlass);
            obj.put("mainTabsPillStyle", mainTabsPillStyle);
            obj.put("mainTabsPillGlass", mainTabsPillGlass);
            obj.put("mainTabsPillAccentTint", mainTabsPillAccentTint);
            obj.put("folderTabsIndicator", folderTabsIndicator);
            obj.put("folderTabsContainer", folderTabsContainer);
            obj.put("folderTabsCounter", folderTabsCounter);
            obj.put("folderTabsCompact", folderTabsCompact);
            obj.put("folderTabsCentered", folderTabsCentered);
            obj.put("folderTabsGlassAccentTint", folderTabsGlassAccentTint);
            obj.put("folderTabsGlassEnabled", folderTabsGlassEnabled);
            obj.put("folderTabsAbbreviateCount", folderTabsAbbreviateCount);
            obj.put("folderTabsPillLength", folderTabsPillLength);
            obj.put("folderTabsPillShape", folderTabsPillShape);
            obj.put("folderTabsCounterHarmony", folderTabsCounterHarmony);
            obj.put("folderTabsIdleCounterAccent", folderTabsIdleCounterAccent);
            obj.put("messageFocusEnabled", messageFocusEnabled);
            obj.put("messageFocusBlur", messageFocusBlur);
            obj.put("messageFocusStyle", messageFocusStyle);
            obj.put("doubleTapAction", doubleTapAction);
            obj.put("doubleTapActionOutgoing", doubleTapActionOutgoing);
            obj.put("doubleTapActionIncoming", doubleTapActionIncoming);
            obj.put("hideKeyboardOnScroll", hideKeyboardOnScroll);
            obj.put("disableNextChannelJump", disableNextChannelJump);
            obj.put("confirmBeforeCall", confirmBeforeCall);
            obj.put("confirmBeforeSendSticker", confirmBeforeSendSticker);
            obj.put("disableVoiceVideoToggle", disableVoiceVideoToggle);
            obj.put("disableProximitySensor", disableProximitySensor);
            obj.put("forwardWithoutQuote", forwardWithoutQuote);
            obj.put("hideShareButtonInChannels", hideShareButtonInChannels);
            obj.put("stickerSize", stickerSize);
            obj.put("gifSize", gifSize);
            obj.put("deleteEffect", deleteEffect);
            obj.put("showPageUpButton", showPageUpButton);
            obj.put("unlimitedSelection", unlimitedSelection);
            obj.put("fastSelection", fastSelection);
            obj.put("showWeekdayInDate", showWeekdayInDate);
            obj.put("showForwardTime", showForwardTime);
            obj.put("showPollPreview", showPollPreview);
            obj.put("showStickerPackOwner", showStickerPackOwner);
            obj.put("showForwardsCounter", showForwardsCounter);
            obj.put("textAppearAnimation", textAppearAnimation);
            obj.put("downloadSpeedBoost", downloadSpeedBoost);
            obj.put("turboUploads", turboUploads);
            obj.put("sendPhotosInHd", sendPhotosInHd);
            obj.put("rearCameraForRoundVideo", rearCameraForRoundVideo);
            obj.put("pauseVideoOnMinimize", pauseVideoOnMinimize);
            obj.put("autoplayVoiceInRow", autoplayVoiceInRow);
            obj.put("autoplayRoundInRow", autoplayRoundInRow);
            obj.put("autoplayMusicInRow", autoplayMusicInRow);
            obj.put("mediaGlow", mediaGlow);
            obj.put("compactRoundCamera", compactRoundCamera);
            obj.put("highRefreshRateScroll", highRefreshRateScroll);
            obj.put("disableSponsoredMessages", disableSponsoredMessages);
            obj.put("hideSimilarChannels", hideSimilarChannels);
            obj.put("forcePerformanceClass", forcePerformanceClass);
            obj.put("showJoinDate", showJoinDate);
            obj.put("openArchiveOnPull", openArchiveOnPull);
            obj.put("hapticsLevel", hapticsLevel);
            obj.put("ghostModeEnabled", ghostModeEnabled);
            obj.put("ghostDontReadMessages", ghostDontReadMessages);
            obj.put("ghostDontReadContents", ghostDontReadContents);
            obj.put("ghostDontReadStories", ghostDontReadStories);
            obj.put("ghostDontReadReactions", ghostDontReadReactions);
            obj.put("ghostDontSendTyping", ghostDontSendTyping);
            obj.put("ghostDontSendOnline", ghostDontSendOnline);
            obj.put("ghostDontSendScreenshot", ghostDontSendScreenshot);
            obj.put("ghostDontSendChannelViews", ghostDontSendChannelViews);
            obj.put("ghostSendSilentByDefault", ghostSendSilentByDefault);
            obj.put("ghostSendOfflineAfterSend", ghostSendOfflineAfterSend);
            obj.put("ghostMarkReadOnSend", ghostMarkReadOnSend);
            obj.put("ghostReadOnSendDelaySec", ghostReadOnSendDelaySec);
            obj.put("ghostStrictOfflineLock", ghostStrictOfflineLock);
            obj.put("ghostShowChatShortcut", ghostShowChatShortcut);
            obj.put("ghostHideIncomingPreview", ghostHideIncomingPreview);
            obj.put("ghostChatOverrides", ghostChatOverrides);
            obj.put("deletedBubbleStyle", deletedBubbleStyle);
            obj.put("deletedBubbleTintColor", deletedBubbleTintColor);
            obj.put("deletedBubbleTintAlpha", deletedBubbleTintAlpha);
            obj.put("deletedBubbleOpacity", deletedBubbleOpacity);
            obj.put("deletedLabelText", deletedLabelText);
            obj.put("deletedLabelStyle", deletedLabelStyle);
            obj.put("deletedLabelColorize", deletedLabelColorize);
            obj.put("fastChatTranslateEnabled", fastChatTranslateEnabled);
            obj.put("fastTranslateEngine", fastTranslateEngine);
            obj.put("fastTranslateUnlockNoPremium", fastTranslateUnlockNoPremium);
            obj.put("fastTranslateBatchSize", fastTranslateBatchSize);
            obj.put("fastTranslateCacheEnabled", fastTranslateCacheEnabled);
            obj.put("saveDeletedMessages", saveDeletedMessages);
            obj.put("saveEditedMessages", saveEditedMessages);
            obj.put("keepDisappearingMedia", keepDisappearingMedia);
            obj.put("allowScreenshots", allowScreenshots);
            obj.put("bypassNoForwards", bypassNoForwards);
            obj.put("profileV2Enabled", profileV2Enabled);
            obj.put("profileAdaptiveAvatarColor", profileAdaptiveAvatarColor);
            obj.put("profilePaletteStyle", profilePaletteStyle);
            obj.put("profileCircularButtons", profileCircularButtons);
            obj.put("profileGlassCards", profileGlassCards);
            obj.put("profileLowercaseLabels", profileLowercaseLabels);
            obj.put("profilePressSwell", profilePressSwell);
            obj.put("profileRimStyle", profileRimStyle);
            obj.put("profileFloatingGiftBubbles", profileFloatingGiftBubbles);
            obj.put("profileGiftInteractiveDrag", profileGiftInteractiveDrag);
            obj.put("profileGiftBubbleSize", profileGiftBubbleSize);
            obj.put("profileGiftOrbitRadius", profileGiftOrbitRadius);
            obj.put("profileGiftOrbitSpeed", profileGiftOrbitSpeed);
            obj.put("profileMusicSync", profileMusicSync);
            return obj.toString(2);
        } catch (Exception e) {
            FileLog.e(e);
            return "{}";
        }
    }

    static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int importBool(JSONObject obj, SharedPreferences.Editor editor, String key) {
        Object v = obj.opt(key);
        if (v instanceof Boolean) {
            editor.putBoolean(key, (Boolean) v);
            return 1;
        }
        return 0;
    }

    private static int importInt(JSONObject obj, SharedPreferences.Editor editor, String key, int min, int max) {
        Object v = obj.opt(key);
        if (v instanceof Number) {
            editor.putInt(key, clampInt(((Number) v).intValue(), min, max));
            return 1;
        }
        return 0;
    }

    private static int importIntRaw(JSONObject obj, SharedPreferences.Editor editor, String key) {
        Object v = obj.opt(key);
        if (v instanceof Number) {
            editor.putInt(key, ((Number) v).intValue());
            return 1;
        }
        return 0;
    }

    private static int importString(JSONObject obj, SharedPreferences.Editor editor, String key) {
        Object v = obj.opt(key);
        if (v instanceof String) {
            editor.putString(key, (String) v);
            return 1;
        }
        return 0;
    }

    public static final String SETTINGS_FORMAT_ID = "lagram_settings";

    public static boolean isValidSettingsJson(String json) {
        if (json == null) {
            return false;
        }
        String cleaned = json.trim();
        if (cleaned.startsWith("\uFEFF")) {
            cleaned = cleaned.substring(1).trim();
        }
        if (cleaned.isEmpty() || cleaned.charAt(0) != '{') {
            return false;
        }
        try {
            JSONObject obj = new JSONObject(cleaned);
            if (SETTINGS_FORMAT_ID.equals(obj.optString("_lagramFormat"))) {
                return true;
            }
            if (obj.opt("_lagramBackupVersion") instanceof Number) {
                return true;
            }
            int knownHits = 0;
            if (obj.has("ios27BottomBar")) knownHits++;
            if (obj.has("amoledSettingsBackdrop")) knownHits++;
            if (obj.has("glassMessages")) knownHits++;
            if (obj.has("profileV2Enabled")) knownHits++;
            if (obj.has("chatHeaderStyle")) knownHits++;
            if (obj.has("mainTabsOrder")) knownHits++;
            if (obj.has("animationSpeed")) knownHits++;
            return knownHits >= 2;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static String exportBackupFileJson() {
        ensureLoaded();
        try {
            JSONObject obj = new JSONObject(exportToJson());
            obj.put("_lagramFormat", SETTINGS_FORMAT_ID);
            obj.put("_lagramBackupVersion", 3);
            obj.put("_exportedAt", System.currentTimeMillis());
            obj.put("_liteModeChatBlur", LiteMode.isEnabledSetting(LiteMode.FLAG_CHAT_BLUR));
            obj.put("_liteModeLiquidGlass", LiteMode.isEnabledSetting(LiteMode.FLAG_LIQUID_GLASS));
            obj.put("_bubbleRadius", SharedConfig.bubbleRadius);
            return obj.toString(2);
        } catch (Exception e) {
            FileLog.e(e);
            return exportToJson();
        }
    }

    public static boolean importBackupFileJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            return false;
        }
        String cleaned = json.trim();
        if (cleaned.startsWith("\uFEFF")) {
            cleaned = cleaned.substring(1).trim();
        }
        if (!importFromJson(cleaned)) {
            return false;
        }
        applyBackupLiteModeFlags(cleaned);
        return true;
    }

    public static void applyBackupLiteModeFlags(String json) {
        if (json == null || json.trim().isEmpty()) {
            return;
        }
        try {
            String cleaned = json.trim();
            if (cleaned.startsWith("\uFEFF")) {
                cleaned = cleaned.substring(1).trim();
            }
            JSONObject obj = new JSONObject(cleaned);
            SharedPreferences.Editor mainEditor = null;
            boolean hasBlur = obj.opt("_liteModeChatBlur") instanceof Boolean;
            boolean hasLiquid = obj.opt("_liteModeLiquidGlass") instanceof Boolean;
            if (hasBlur || hasLiquid) {
                int flags = LiteMode.getValue(true);
                boolean blurOn = hasBlur ? obj.getBoolean("_liteModeChatBlur") : LiteMode.isEnabledSetting(LiteMode.FLAG_CHAT_BLUR);
                boolean liquidOn = hasLiquid ? obj.getBoolean("_liteModeLiquidGlass") : LiteMode.isEnabledSetting(LiteMode.FLAG_LIQUID_GLASS);
                if (blurOn) {
                    flags |= LiteMode.FLAG_CHAT_BLUR;
                    if (liquidOn && Build.VERSION.SDK_INT >= 33) {
                        flags |= LiteMode.FLAG_LIQUID_GLASS;
                    } else {
                        flags &= ~LiteMode.FLAG_LIQUID_GLASS;
                    }
                } else {
                    flags &= ~(LiteMode.FLAG_CHAT_BLUR | LiteMode.FLAG_LIQUID_GLASS);
                }
                LiteMode.setAllFlags(flags);
                mainEditor = MessagesController.getGlobalMainSettings().edit();
                mainEditor.putInt("lite_mode6", flags);
            }
            Object rawRadius = obj.opt("_bubbleRadius");
            if (rawRadius instanceof Number) {
                int radius = clampInt(((Number) rawRadius).intValue(), 0, 17);
                SharedConfig.bubbleRadius = radius;
                if (mainEditor == null) {
                    mainEditor = MessagesController.getGlobalMainSettings().edit();
                }
                mainEditor.putInt("bubbleRadius", radius);
            }
            if (mainEditor != null) {
                mainEditor.apply();
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public static boolean importFromJson(String json) {
        if (json == null || json.trim().isEmpty() || ApplicationLoader.applicationContext == null) {
            return false;
        }
        try {
            String cleaned = json.trim();
            if (cleaned.startsWith("\uFEFF")) {
                cleaned = cleaned.substring(1).trim();
            }
            JSONObject obj = new JSONObject(cleaned);
            SharedPreferences.Editor editor = ApplicationLoader.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit();
            int applied = 0;
            if (obj.has("ios27BottomBar")) applied += importBool(obj, editor, "ios27BottomBar");
            if (obj.has("amoledSettingsBackdrop")) applied += importBool(obj, editor, "amoledSettingsBackdrop");
            if (obj.has("homeChatMosaicEnabled")) applied += importBool(obj, editor, "homeChatMosaicEnabled");
            if (obj.has("materialExpressiveStyleEnabled")) applied += importBool(obj, editor, "materialExpressiveStyleEnabled");
            if (obj.has("m3eDynamicWallpaperColor")) applied += importBool(obj, editor, "m3eDynamicWallpaperColor");
            if (obj.has("wavyLoadingEnabled")) applied += importBool(obj, editor, "wavyLoadingEnabled");
            if (obj.has("wavyLoadingDownloads")) applied += importBool(obj, editor, "wavyLoadingDownloads");
            if (obj.has("wavyMusicSeekBar")) applied += importBool(obj, editor, "wavyMusicSeekBar");
            if (obj.has("musicAmbientLightEnabled")) applied += importBool(obj, editor, "musicAmbientLightEnabled");
            if (obj.has("wavyLoadingExtended")) applied += importBool(obj, editor, "wavyLoadingExtended");
            if (obj.has("homeChatMosaicGapDp")) applied += importInt(obj, editor, "homeChatMosaicGapDp", 0, 14);
            if (obj.has("homeChatMosaicOuterRadiusDp")) applied += importInt(obj, editor, "homeChatMosaicOuterRadiusDp", 6, 32);
            if (obj.has("homeChatMosaicInnerRadiusDp")) applied += importInt(obj, editor, "homeChatMosaicInnerRadiusDp", 0, 22);
            if (obj.has("homeChatMosaicSideMarginDp")) applied += importInt(obj, editor, "homeChatMosaicSideMarginDp", 0, 20);
            if (obj.has("homeChatMosaicGroupGapDp")) applied += importInt(obj, editor, "homeChatMosaicGroupGapDp", 4, 24);
            if (obj.has("animationSpeed")) applied += importInt(obj, editor, "animationSpeed", ANIM_SPEED_NORMAL, ANIM_SPEED_INSTANT);
            if (obj.has("hideStories")) applied += importBool(obj, editor, "hideStories");
            if (obj.has("hideStoriesInProfile")) applied += importBool(obj, editor, "hideStoriesInProfile");
            if (obj.has("hideStoryPosting")) applied += importBool(obj, editor, "hideStoryPosting");
            if (obj.has("hideAllChatsFolder")) applied += importBool(obj, editor, "hideAllChatsFolder");
            if (obj.has("hidePhoneNumber")) applied += importBool(obj, editor, "hidePhoneNumber");
            if (obj.has("hideTelegramBloat")) applied += importBool(obj, editor, "hideTelegramBloat");
            if (obj.has("showSecondsInTime")) applied += importBool(obj, editor, "showSecondsInTime");
            if (obj.has("showIdAndDc")) applied += importBool(obj, editor, "showIdAndDc");
            if (obj.has("idFormatBotApi")) applied += importBool(obj, editor, "idFormatBotApi");
            if (obj.has("useSystemFonts")) applied += importBool(obj, editor, "useSystemFonts");
            if (obj.has("showBubbleTails")) applied += importBool(obj, editor, "showBubbleTails");
            if (obj.has("glassMessages")) applied += importBool(obj, editor, "glassMessages");
            if (obj.has("glassMessagesAlpha")) applied += importInt(obj, editor, "glassMessagesAlpha", 20, 100);
            if (obj.has("glassSideBlackRim")) applied += importInt(obj, editor, "glassSideBlackRim", 0, 100);
            if (obj.has("glassTopBottomWhiteRim")) applied += importInt(obj, editor, "glassTopBottomWhiteRim", 0, 200);
            if (obj.has("glassInteriorFill")) applied += importInt(obj, editor, "glassInteriorFill", 0, 100);
            if (obj.has("glassSpatialCoreWarp")) applied += importInt(obj, editor, "glassSpatialCoreWarp", 0, 200);
            if (obj.has("glassSpatialTwist")) applied += importInt(obj, editor, "glassSpatialTwist", 0, 200);
            if (obj.has("glassEdgeBend")) applied += importInt(obj, editor, "glassEdgeBend", 0, 100);
            if (obj.has("glassRimSoftness")) applied += importInt(obj, editor, "glassRimSoftness", 0, 100);
            if (obj.has("glassLightHighlight")) applied += importInt(obj, editor, "glassLightHighlight", 0, 200);
            if (obj.has("glassDarkHighlight")) applied += importInt(obj, editor, "glassDarkHighlight", 0, 200);
            if (obj.has("glassCleanCorners")) applied += importBool(obj, editor, "glassCleanCorners");
            if (obj.has("glassCircularCurve")) applied += importBool(obj, editor, "glassCircularCurve");
            if (obj.has("glassPreset")) applied += importInt(obj, editor, "glassPreset", 0, 5);
            if (obj.has("harmonyLightInBlurMode")) applied += importBool(obj, editor, "harmonyLightInBlurMode");
            if (obj.has("glassMessagesBorder")) applied += importBool(obj, editor, "glassMessagesBorder");
            if (obj.has("glassMessagesStyle")) applied += importInt(obj, editor, "glassMessagesStyle", BUBBLE_GLASS_STYLE_CLASSIC, BUBBLE_GLASS_STYLE_IOS27_WALLPAPER);
            if (obj.has("messageTickStyle")) applied += importInt(obj, editor, "messageTickStyle", TICK_STYLE_DEFAULT, TICK_STYLE_CRYSTAL);
            if (obj.has("chatEdgeBlur")) applied += importBool(obj, editor, "chatEdgeBlur");
            if (obj.has("folderTabsStyle")) applied += importInt(obj, editor, "folderTabsStyle", FOLDER_TABS_ICON_AND_TEXT, FOLDER_TABS_TEXT_ONLY);
            if (obj.has("showFolderCounters")) applied += importBool(obj, editor, "showFolderCounters");
            if (obj.has("rememberLastFolder")) applied += importBool(obj, editor, "rememberLastFolder");
            if (obj.has("mainTabsShowContacts")) applied += importBool(obj, editor, "mainTabsShowContacts");
            if (obj.has("mainTabsShowCalls")) applied += importBool(obj, editor, "mainTabsShowCalls");
            if (obj.has("mainTabsShowSettings")) applied += importBool(obj, editor, "mainTabsShowSettings");
            if (obj.has("mainTabsShowMusic")) applied += importBool(obj, editor, "mainTabsShowMusic");
            if (obj.has("mainTabsShowProfile")) applied += importBool(obj, editor, "mainTabsShowProfile");
            if (obj.has("mainTabsShowSaved")) applied += importBool(obj, editor, "mainTabsShowSaved");
            if (obj.has("mainTabsShowLagram")) applied += importBool(obj, editor, "mainTabsShowLagram");
            if (obj.has("mainTabsOrder")) applied += importString(obj, editor, "mainTabsOrder");
            if (obj.has("chatHeaderStyle")) applied += importInt(obj, editor, "chatHeaderStyle", 0, 1);
            if (obj.has("chatHeaderUnreadCounter")) applied += importBool(obj, editor, "chatHeaderUnreadCounter");
            if (obj.has("chatHeaderSubtitleMode")) applied += importInt(obj, editor, "chatHeaderSubtitleMode", 0, 2);
            if (obj.has("chatHeaderQuickCall")) applied += importBool(obj, editor, "chatHeaderQuickCall");
            if (obj.has("chatHeaderOnlineDot")) applied += importBool(obj, editor, "chatHeaderOnlineDot");
            if (obj.has("mainTabsShowLabels")) applied += importBool(obj, editor, "mainTabsShowLabels");
            if (obj.has("mainTabsLabelMode")) {
                applied += importInt(obj, editor, "mainTabsLabelMode", MAIN_TABS_LABEL_ACTIVE_ONLY, MAIN_TABS_LABEL_ICONS_ONLY);
            } else if (obj.has("mainTabsShowLabels")) {
                Object v = obj.opt("mainTabsShowLabels");
                if (v instanceof Boolean) {
                    editor.putInt("mainTabsLabelMode", ((Boolean) v)
                            ? MAIN_TABS_LABEL_ALWAYS : MAIN_TABS_LABEL_ICONS_ONLY);
                    applied++;
                }
            }
            if (obj.has("mainTabsShowBadge")) applied += importBool(obj, editor, "mainTabsShowBadge");
            if (obj.has("mainTabsShowBottomFade")) applied += importBool(obj, editor, "mainTabsShowBottomFade");
            if (obj.has("mainTabsWidthMode")) applied += importInt(obj, editor, "mainTabsWidthMode", MAIN_TABS_WIDTH_AUTO, MAIN_TABS_WIDTH_WIDE);
            if (obj.has("mainTabsBarGlass")) applied += importBool(obj, editor, "mainTabsBarGlass");
            if (obj.has("mainTabsPillStyle")) applied += importInt(obj, editor, "mainTabsPillStyle", MAIN_TABS_PILL_GLASS, MAIN_TABS_PILL_M3_EXPRESSIVE);
            if (obj.has("mainTabsPillGlass")) applied += importBool(obj, editor, "mainTabsPillGlass");
            if (obj.has("mainTabsPillAccentTint")) applied += importBool(obj, editor, "mainTabsPillAccentTint");
            if (obj.has("folderTabsIndicator")) applied += importInt(obj, editor, "folderTabsIndicator", FOLDER_INDICATOR_GLASS, FOLDER_INDICATOR_M3_EXPRESSIVE);
            if (obj.has("folderTabsContainer")) applied += importInt(obj, editor, "folderTabsContainer", FOLDER_CONTAINER_GLASS, FOLDER_CONTAINER_TINTED);
            if (obj.has("folderTabsCounter")) applied += importInt(obj, editor, "folderTabsCounter", FOLDER_COUNTER_PILL, FOLDER_COUNTER_OUTLINE);
            if (obj.has("folderTabsCompact")) applied += importBool(obj, editor, "folderTabsCompact");
            if (obj.has("folderTabsCentered")) applied += importBool(obj, editor, "folderTabsCentered");
            if (obj.has("folderTabsGlassAccentTint")) applied += importBool(obj, editor, "folderTabsGlassAccentTint");
            if (obj.has("folderTabsGlassEnabled")) applied += importBool(obj, editor, "folderTabsGlassEnabled");
            if (obj.has("folderTabsAbbreviateCount")) applied += importBool(obj, editor, "folderTabsAbbreviateCount");
            if (obj.has("folderTabsPillLength")) applied += importInt(obj, editor, "folderTabsPillLength", FOLDER_PILL_LENGTH_LONG, FOLDER_PILL_LENGTH_SHORT);
            if (obj.has("folderTabsPillShape")) applied += importInt(obj, editor, "folderTabsPillShape", FOLDER_PILL_SHAPE_CAPSULE, FOLDER_PILL_SHAPE_SQUIRCLE);
            if (obj.has("folderTabsCounterHarmony")) applied += importInt(obj, editor, "folderTabsCounterHarmony", FOLDER_HARMONY_DEEP, FOLDER_HARMONY_ANALOG);
            if (obj.has("folderTabsIdleCounterAccent")) applied += importBool(obj, editor, "folderTabsIdleCounterAccent");
            if (obj.has("messageFocusEnabled")) applied += importBool(obj, editor, "messageFocusEnabled");
            if (obj.has("messageFocusBlur")) applied += importBool(obj, editor, "messageFocusBlur");
            if (obj.has("messageFocusStyle")) applied += importInt(obj, editor, "messageFocusStyle", FOCUS_STYLE_LIST, FOCUS_STYLE_CAPSULE);
            if (obj.has("doubleTapAction")) applied += importInt(obj, editor, "doubleTapAction", DOUBLE_TAP_REACTION, DOUBLE_TAP_NONE);
            if (obj.has("doubleTapActionOutgoing")) applied += importInt(obj, editor, "doubleTapActionOutgoing", DOUBLE_TAP_REACTION, DOUBLE_TAP_NONE);
            if (obj.has("doubleTapActionIncoming")) applied += importInt(obj, editor, "doubleTapActionIncoming", DOUBLE_TAP_REACTION, DOUBLE_TAP_NONE);
            if (obj.has("hideKeyboardOnScroll")) applied += importBool(obj, editor, "hideKeyboardOnScroll");
            if (obj.has("disableNextChannelJump")) applied += importBool(obj, editor, "disableNextChannelJump");
            if (obj.has("confirmBeforeCall")) applied += importBool(obj, editor, "confirmBeforeCall");
            if (obj.has("confirmBeforeSendSticker")) applied += importBool(obj, editor, "confirmBeforeSendSticker");
            if (obj.has("disableVoiceVideoToggle")) applied += importBool(obj, editor, "disableVoiceVideoToggle");
            if (obj.has("disableProximitySensor")) applied += importBool(obj, editor, "disableProximitySensor");
            if (obj.has("forwardWithoutQuote")) applied += importBool(obj, editor, "forwardWithoutQuote");
            if (obj.has("hideShareButtonInChannels")) applied += importBool(obj, editor, "hideShareButtonInChannels");
            if (obj.has("stickerSize")) applied += importInt(obj, editor, "stickerSize", 4, 20);
            if (obj.has("gifSize")) applied += importInt(obj, editor, "gifSize", 4, 20);
            if (obj.has("deleteEffect")) applied += importInt(obj, editor, "deleteEffect", DELETE_EFFECT_DEFAULT, DELETE_EFFECT_PORTAL);
            if (obj.has("showPageUpButton")) applied += importBool(obj, editor, "showPageUpButton");
            if (obj.has("unlimitedSelection")) applied += importBool(obj, editor, "unlimitedSelection");
            if (obj.has("fastSelection")) applied += importBool(obj, editor, "fastSelection");
            if (obj.has("showWeekdayInDate")) applied += importBool(obj, editor, "showWeekdayInDate");
            if (obj.has("showForwardTime")) applied += importBool(obj, editor, "showForwardTime");
            if (obj.has("showPollPreview")) applied += importBool(obj, editor, "showPollPreview");
            if (obj.has("showStickerPackOwner")) applied += importBool(obj, editor, "showStickerPackOwner");
            if (obj.has("showForwardsCounter")) applied += importBool(obj, editor, "showForwardsCounter");
            if (obj.has("textAppearAnimation")) applied += importBool(obj, editor, "textAppearAnimation");
            if (obj.has("downloadSpeedBoost")) {
                Object v = obj.opt("downloadSpeedBoost");
                if (v instanceof Number) {
                    int boost = clampInt(((Number) v).intValue(), DOWNLOAD_BOOST_OFF, DOWNLOAD_BOOST_EXTREME);
                    editor.putInt("downloadSpeedBoost", boost);
                    editor.putBoolean("turboDownloads", boost > DOWNLOAD_BOOST_OFF);
                    applied++;
                }
            }
            if (obj.has("turboUploads")) applied += importBool(obj, editor, "turboUploads");
            if (obj.has("sendPhotosInHd")) applied += importBool(obj, editor, "sendPhotosInHd");
            if (obj.has("rearCameraForRoundVideo")) applied += importBool(obj, editor, "rearCameraForRoundVideo");
            if (obj.has("pauseVideoOnMinimize")) applied += importBool(obj, editor, "pauseVideoOnMinimize");
            if (obj.has("autoplayVoiceInRow")) applied += importBool(obj, editor, "autoplayVoiceInRow");
            if (obj.has("autoplayRoundInRow")) applied += importBool(obj, editor, "autoplayRoundInRow");
            if (obj.has("autoplayMusicInRow")) applied += importBool(obj, editor, "autoplayMusicInRow");
            if (obj.has("mediaGlow")) applied += importBool(obj, editor, "mediaGlow");
            if (obj.has("compactRoundCamera")) applied += importBool(obj, editor, "compactRoundCamera");
            if (obj.has("highRefreshRateScroll")) applied += importBool(obj, editor, "highRefreshRateScroll");
            if (obj.has("disableSponsoredMessages")) applied += importBool(obj, editor, "disableSponsoredMessages");
            if (obj.has("hideSimilarChannels")) applied += importBool(obj, editor, "hideSimilarChannels");
            if (obj.has("forcePerformanceClass")) applied += importInt(obj, editor, "forcePerformanceClass", -1, 2);
            if (obj.has("showJoinDate")) applied += importBool(obj, editor, "showJoinDate");
            if (obj.has("openArchiveOnPull")) applied += importBool(obj, editor, "openArchiveOnPull");
            if (obj.has("hapticsLevel")) applied += importInt(obj, editor, "hapticsLevel", HAPTICS_OFF, HAPTICS_STRONG);
            if (obj.has("ghostModeEnabled")) applied += importBool(obj, editor, "ghostModeEnabled");
            if (obj.has("ghostDontReadMessages")) applied += importBool(obj, editor, "ghostDontReadMessages");
            if (obj.has("ghostDontReadContents")) applied += importBool(obj, editor, "ghostDontReadContents");
            if (obj.has("ghostDontReadStories")) applied += importBool(obj, editor, "ghostDontReadStories");
            if (obj.has("ghostDontReadReactions")) applied += importBool(obj, editor, "ghostDontReadReactions");
            if (obj.has("ghostDontSendTyping")) applied += importBool(obj, editor, "ghostDontSendTyping");
            if (obj.has("ghostDontSendOnline")) applied += importBool(obj, editor, "ghostDontSendOnline");
            if (obj.has("ghostDontSendScreenshot")) applied += importBool(obj, editor, "ghostDontSendScreenshot");
            if (obj.has("ghostDontSendChannelViews")) applied += importBool(obj, editor, "ghostDontSendChannelViews");
            if (obj.has("ghostSendSilentByDefault")) applied += importBool(obj, editor, "ghostSendSilentByDefault");
            if (obj.has("ghostSendOfflineAfterSend")) applied += importBool(obj, editor, "ghostSendOfflineAfterSend");
            if (obj.has("ghostMarkReadOnSend")) applied += importBool(obj, editor, "ghostMarkReadOnSend");
            if (obj.has("ghostReadOnSendDelaySec")) applied += importInt(obj, editor, "ghostReadOnSendDelaySec", 1, 15);
            if (obj.has("ghostStrictOfflineLock")) applied += importBool(obj, editor, "ghostStrictOfflineLock");
            if (obj.has("ghostShowChatShortcut")) applied += importBool(obj, editor, "ghostShowChatShortcut");
            if (obj.has("ghostHideIncomingPreview")) applied += importBool(obj, editor, "ghostHideIncomingPreview");
            if (obj.has("ghostChatOverrides")) applied += importString(obj, editor, "ghostChatOverrides");
            if (obj.has("deletedBubbleStyle")) applied += importInt(obj, editor, "deletedBubbleStyle", DELETED_BUBBLE_LABEL_ONLY, DELETED_BUBBLE_TRANSLUCENT);
            if (obj.has("deletedBubbleTintColor")) applied += importIntRaw(obj, editor, "deletedBubbleTintColor");
            if (obj.has("deletedBubbleTintAlpha")) applied += importInt(obj, editor, "deletedBubbleTintAlpha", 5, 45);
            if (obj.has("deletedBubbleOpacity")) applied += importInt(obj, editor, "deletedBubbleOpacity", 40, 100);
            if (obj.has("deletedLabelText")) applied += importString(obj, editor, "deletedLabelText");
            if (obj.has("deletedLabelStyle")) applied += importInt(obj, editor, "deletedLabelStyle", DELETED_LABEL_TEXT_TIME, DELETED_LABEL_ICON_ONLY);
            if (obj.has("deletedLabelColorize")) applied += importBool(obj, editor, "deletedLabelColorize");
            if (obj.has("fastChatTranslateEnabled")) applied += importBool(obj, editor, "fastChatTranslateEnabled");
            if (obj.has("fastTranslateEngine")) applied += importInt(obj, editor, "fastTranslateEngine", TRANSLATE_ENGINE_AUTO, TRANSLATE_ENGINE_FAST_ALT);
            if (obj.has("fastTranslateUnlockNoPremium")) applied += importBool(obj, editor, "fastTranslateUnlockNoPremium");
            if (obj.has("fastTranslateBatchSize")) applied += importInt(obj, editor, "fastTranslateBatchSize", 10, 50);
            if (obj.has("fastTranslateCacheEnabled")) applied += importBool(obj, editor, "fastTranslateCacheEnabled");
            if (obj.has("saveDeletedMessages")) applied += importBool(obj, editor, "saveDeletedMessages");
            if (obj.has("saveEditedMessages")) applied += importBool(obj, editor, "saveEditedMessages");
            if (obj.has("keepDisappearingMedia")) applied += importBool(obj, editor, "keepDisappearingMedia");
            if (obj.has("allowScreenshots")) applied += importBool(obj, editor, "allowScreenshots");
            if (obj.has("bypassNoForwards")) applied += importBool(obj, editor, "bypassNoForwards");
            if (obj.has("profileV2Enabled")) applied += importBool(obj, editor, "profileV2Enabled");
            if (obj.has("profileAdaptiveAvatarColor")) applied += importBool(obj, editor, "profileAdaptiveAvatarColor");
            if (obj.has("profilePaletteStyle")) applied += importInt(obj, editor, "profilePaletteStyle", PROFILE_PALETTE_AUTO, PROFILE_PALETTE_MUTED);
            if (obj.has("profileCircularButtons")) applied += importBool(obj, editor, "profileCircularButtons");
            if (obj.has("profileGlassCards")) applied += importBool(obj, editor, "profileGlassCards");
            if (obj.has("profileLowercaseLabels")) applied += importBool(obj, editor, "profileLowercaseLabels");
            if (obj.has("profilePressSwell")) applied += importBool(obj, editor, "profilePressSwell");
            if (obj.has("profileRimStyle")) applied += importInt(obj, editor, "profileRimStyle", PROFILE_RIM_NORMAL, PROFILE_RIM_OFF);
            if (obj.has("profileFloatingGiftBubbles")) applied += importBool(obj, editor, "profileFloatingGiftBubbles");
            if (obj.has("profileGiftInteractiveDrag")) applied += importBool(obj, editor, "profileGiftInteractiveDrag");
            if (obj.has("profileGiftBubbleSize")) applied += importInt(obj, editor, "profileGiftBubbleSize", 0, 3);
            if (obj.has("profileGiftOrbitRadius")) applied += importInt(obj, editor, "profileGiftOrbitRadius", 0, 2);
            if (obj.has("profileGiftOrbitSpeed")) applied += importInt(obj, editor, "profileGiftOrbitSpeed", 0, 3);
            if (obj.has("profileMusicSync")) applied += importBool(obj, editor, "profileMusicSync");
            if (applied <= 0) {
                return false;
            }
            editor.putInt("glassTuningSchemaVersion", 4);
            cancelPendingGlassTuningSave();
            editor.apply();
            synchronized (LagramConfig.class) {
                loaded = false;
            }
            ensureLoaded();
            liquidGlassTuningVersion++;
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    private static void resetFieldsToDefaults() {
        chatHeaderStyle = 1;
        chatHeaderUnreadCounter = true;
        chatHeaderSubtitleMode = CHAT_HEADER_SUBTITLE_FULL;
        chatHeaderQuickCall = false;
        chatHeaderOnlineDot = true;
        ios27BottomBar = true;
        amoledSettingsBackdrop = true;
        homeChatMosaicEnabled = false;
        materialExpressiveStyleEnabled = true;
        m3eDynamicWallpaperColor = false;
        wavyLoadingEnabled = true;
        wavyLoadingDownloads = true;
        wavyMusicSeekBar = true;
        musicAmbientLightEnabled = true;
        wavyLoadingExtended = false;
        homeChatMosaicGapDp = 1;
        homeChatMosaicOuterRadiusDp = 29;
        homeChatMosaicInnerRadiusDp = 6;
        homeChatMosaicSideMarginDp = 12;
        homeChatMosaicGroupGapDp = 12;
        animationSpeed = ANIM_SPEED_FAST;
        hideStories = false;
        hideStoriesInProfile = false;
        hideStoryPosting = false;
        hideAllChatsFolder = false;
        hidePhoneNumber = false;
        hideTelegramBloat = false;
        showSecondsInTime = false;
        showIdAndDc = true;
        idFormatBotApi = false;
        useSystemFonts = false;
        showBubbleTails = true;
        glassMessages = false;
        glassMessagesAlpha = 75;
        glassSideBlackRim = 100;
        glassTopBottomWhiteRim = 100;
        glassInteriorFill = 50;
        glassSpatialCoreWarp = 100;
        glassSpatialTwist = 100;
        glassEdgeBend = 38;
        glassRimSoftness = 72;
        glassLightHighlight = 100;
        glassDarkHighlight = 100;
        glassCleanCorners = true;
        glassCircularCurve = true;
        glassPreset = 0;
        harmonyLightInBlurMode = false;
        liquidGlassTuningVersion++;
        glassMessagesBorder = false;
        glassMessagesStyle = BUBBLE_GLASS_STYLE_CLASSIC;
        messageTickStyle = TICK_STYLE_DEFAULT;
        chatEdgeBlur = false;
        folderTabsStyle = FOLDER_TABS_ICON_AND_TEXT;
        showFolderCounters = true;
        rememberLastFolder = false;
        mainTabsShowContacts = true;
        mainTabsShowCalls = false;
        mainTabsShowSettings = true;
        mainTabsShowMusic = true;
        mainTabsShowProfile = true;
        mainTabsShowSaved = false;
        mainTabsShowLagram = false;
        mainTabsOrder = MAIN_TABS_ORDER_DEFAULT;
        cachedMainTabsOrderSource = null;
        cachedMainTabsOrderList = null;
        mainTabsShowLabels = true;
        mainTabsLabelMode = MAIN_TABS_LABEL_ALWAYS;
        mainTabsShowBadge = true;
        mainTabsShowBottomFade = true;
        mainTabsWidthMode = MAIN_TABS_WIDTH_AUTO;
        mainTabsBarGlass = false;
        mainTabsPillStyle = MAIN_TABS_PILL_M3_EXPRESSIVE;
        mainTabsPillGlass = false;
        mainTabsPillAccentTint = true;
        folderTabsIndicator = FOLDER_INDICATOR_M3_EXPRESSIVE;
        folderTabsContainer = FOLDER_CONTAINER_TRANSPARENT;
        folderTabsCounter = FOLDER_COUNTER_ACCENT;
        folderTabsCompact = false;
        folderTabsCentered = false;
        folderTabsGlassEnabled = false;
        folderTabsGlassAccentTint = true;
        folderTabsAbbreviateCount = true;
        folderTabsPillLength = FOLDER_PILL_LENGTH_LONG;
        folderTabsPillShape = FOLDER_PILL_SHAPE_MORPH;
        folderTabsCounterHarmony = FOLDER_HARMONY_DEEP;
        folderTabsIdleCounterAccent = true;
        messageFocusEnabled = true;
        messageFocusBlur = true;
        messageFocusStyle = FOCUS_STYLE_CAPSULE;
        doubleTapAction = DOUBLE_TAP_REACTION;
        doubleTapActionOutgoing = DOUBLE_TAP_REACTION;
        doubleTapActionIncoming = DOUBLE_TAP_REACTION;
        hideKeyboardOnScroll = false;
        disableNextChannelJump = false;
        confirmBeforeCall = true;
        confirmBeforeSendSticker = false;
        disableVoiceVideoToggle = false;
        disableProximitySensor = false;
        forwardWithoutQuote = false;
        hideShareButtonInChannels = false;
        stickerSize = 14;
        gifSize = 14;
        deleteEffect = DELETE_EFFECT_THANOS;
        showPageUpButton = true;
        unlimitedSelection = true;
        fastSelection = true;
        showWeekdayInDate = true;
        showForwardTime = true;
        showPollPreview = true;
        showStickerPackOwner = true;
        showForwardsCounter = true;
        textAppearAnimation = true;
        turboDownloads = true;
        downloadSpeedBoost = DOWNLOAD_BOOST_FAST;
        turboUploads = true;
        sendPhotosInHd = false;
        rearCameraForRoundVideo = false;
        pauseVideoOnMinimize = false;
        autoplayVoiceInRow = true;
        autoplayRoundInRow = true;
        autoplayMusicInRow = true;
        mediaGlow = true;
        compactRoundCamera = false;
        highRefreshRateScroll = true;
        disableSponsoredMessages = true;
        hideSimilarChannels = false;
        forcePerformanceClass = -1;
        showJoinDate = true;
        openArchiveOnPull = true;
        hapticsLevel = HAPTICS_NORMAL;
        ghostModeEnabled = false;
        ghostDontReadMessages = true;
        ghostDontReadContents = false;
        ghostDontReadStories = true;
        ghostDontReadReactions = true;
        ghostDontSendTyping = true;
        ghostDontSendOnline = true;
        ghostDontSendScreenshot = true;
        ghostDontSendChannelViews = false;
        ghostSendSilentByDefault = false;
        ghostSendOfflineAfterSend = true;
        ghostMarkReadOnSend = false;
        ghostReadOnSendDelaySec = 3;
        ghostStrictOfflineLock = true;
        ghostShowChatShortcut = false;
        ghostHideIncomingPreview = false;
        ghostChatOverrides = "{}";
        chatGhostOverridesMap.clear();
        deletedBubbleStyle = DELETED_BUBBLE_TINTED;
        deletedBubbleTintColor = 0xFFE53935;
        deletedBubbleTintAlpha = 16;
        deletedBubbleOpacity = 82;
        deletedLabelText = "";
        deletedLabelStyle = DELETED_LABEL_TEXT_TIME;
        deletedLabelColorize = true;
        fastChatTranslateEnabled = true;
        fastTranslateEngine = TRANSLATE_ENGINE_AUTO;
        fastTranslateUnlockNoPremium = true;
        fastTranslateBatchSize = 30;
        fastTranslateCacheEnabled = true;
        saveDeletedMessages = false;
        saveEditedMessages = false;
        keepDisappearingMedia = true;
        allowScreenshots = false;
        bypassNoForwards = false;
        profileV2Enabled = true;
        profileAdaptiveAvatarColor = false;
        profilePaletteStyle = PROFILE_PALETTE_AUTO;
        profileCircularButtons = true;
        profileGlassCards = true;
        profileLowercaseLabels = true;
        profilePressSwell = true;
        profileRimStyle = PROFILE_RIM_NORMAL;
        profileFloatingGiftBubbles = false;
        profileGiftInteractiveDrag = false;
        profileGiftBubbleSize = 1;
        profileGiftOrbitRadius = 1;
        profileGiftOrbitSpeed = 1;
        profileMusicSync = true;
    }

    public static void resetToDefaults() {
        cancelPendingGlassTuningSave();
        if (ApplicationLoader.applicationContext != null) {
            ApplicationLoader.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .apply();
        }
        resetFieldsToDefaults();
        loaded = false;
        ensureLoaded();
        liquidGlassTuningVersion++;
    }

    public static CharSequence withNewBadge(CharSequence title) {
        final SpannableStringBuilder ssb = new SpannableStringBuilder(title);
        ssb.append("  NEW");
        ssb.setSpan(new NewPillBadgeSpan(), ssb.length() - 3, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ssb;
    }

    public static boolean toggleProfileV2Enabled() {
        ensureLoaded();
        profileV2Enabled = !profileV2Enabled;
        saveBoolean("profileV2Enabled", profileV2Enabled);
        return profileV2Enabled;
    }

    public static boolean toggleProfileAdaptiveAvatarColor() {
        ensureLoaded();
        profileAdaptiveAvatarColor = !profileAdaptiveAvatarColor;
        saveBoolean("profileAdaptiveAvatarColor", profileAdaptiveAvatarColor);
        return profileAdaptiveAvatarColor;
    }

    public static void setProfilePaletteStyle(int style) {
        ensureLoaded();
        profilePaletteStyle = clampInt(style, PROFILE_PALETTE_AUTO, PROFILE_PALETTE_MUTED);
        saveInt("profilePaletteStyle", profilePaletteStyle);
    }

    public static boolean toggleProfileCircularButtons() {
        ensureLoaded();
        profileCircularButtons = !profileCircularButtons;
        saveBoolean("profileCircularButtons", profileCircularButtons);
        return profileCircularButtons;
    }

    public static boolean toggleProfileGlassCards() {
        ensureLoaded();
        profileGlassCards = !profileGlassCards;
        saveBoolean("profileGlassCards", profileGlassCards);
        return profileGlassCards;
    }

    public static boolean toggleProfileLowercaseLabels() {
        ensureLoaded();
        profileLowercaseLabels = !profileLowercaseLabels;
        saveBoolean("profileLowercaseLabels", profileLowercaseLabels);
        return profileLowercaseLabels;
    }

    public static boolean toggleProfilePressSwell() {
        ensureLoaded();
        profilePressSwell = !profilePressSwell;
        saveBoolean("profilePressSwell", profilePressSwell);
        return profilePressSwell;
    }

    public static void setProfileRimStyle(int style) {
        ensureLoaded();
        profileRimStyle = clampInt(style, PROFILE_RIM_NORMAL, PROFILE_RIM_OFF);
        saveInt("profileRimStyle", profileRimStyle);
    }

    public static boolean toggleProfileFloatingGiftBubbles() {
        ensureLoaded();
        profileFloatingGiftBubbles = !profileFloatingGiftBubbles;
        saveBoolean("profileFloatingGiftBubbles", profileFloatingGiftBubbles);
        return profileFloatingGiftBubbles;
    }

    public static boolean toggleProfileGiftInteractiveDrag() {
        ensureLoaded();
        profileGiftInteractiveDrag = !profileGiftInteractiveDrag;
        saveBoolean("profileGiftInteractiveDrag", profileGiftInteractiveDrag);
        return profileGiftInteractiveDrag;
    }

    public static void setProfileGiftBubbleSize(int size) {
        ensureLoaded();
        profileGiftBubbleSize = clampInt(size, 0, 3);
        saveInt("profileGiftBubbleSize", profileGiftBubbleSize);
    }

    public static void setProfileGiftOrbitRadius(int radius) {
        ensureLoaded();
        profileGiftOrbitRadius = clampInt(radius, 0, 2);
        saveInt("profileGiftOrbitRadius", profileGiftOrbitRadius);
    }

    public static void setProfileGiftOrbitSpeed(int speed) {
        ensureLoaded();
        profileGiftOrbitSpeed = clampInt(speed, 0, 3);
        saveInt("profileGiftOrbitSpeed", profileGiftOrbitSpeed);
    }

    public static boolean toggleProfileMusicSync() {
        ensureLoaded();
        profileMusicSync = !profileMusicSync;
        saveBoolean("profileMusicSync", profileMusicSync);
        return profileMusicSync;
    }

    public static float getProfileGiftBubbleScale() {
        switch (profileGiftBubbleSize) {
            case 0: return 0.85f;
            case 2: return 1.15f;
            case 3: return 1.30f;
            default: return 1.0f;
        }
    }

    public static float getProfileGiftOrbitRadiusScale() {
        switch (profileGiftOrbitRadius) {
            case 0: return 0.85f;
            case 2: return 1.15f;
            default: return 1.0f;
        }
    }

    public static float getProfileGiftOrbitSpeedScale() {
        switch (profileGiftOrbitSpeed) {
            case 0: return 0.50f;
            case 2: return 1.60f;
            case 3: return 2.20f;
            default: return 1.0f;
        }
    }

    private static final class NewPillBadgeSpan extends ReplacementSpan {
        private static final String LABEL = "NEW";
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        NewPillBadgeSpan() {
            bgPaint.setColor(0xFF2196F3);
            textPaint.setColor(0xFFFFFFFF);
            textPaint.setTypeface(AndroidUtilities.bold());
            textPaint.setTextSize(AndroidUtilities.dp(10));
        }

        @Override
        public int getSize(@NonNull Paint paint, CharSequence text, int start, int end, @Nullable Paint.FontMetricsInt fm) {
            return Math.round(textPaint.measureText(LABEL) + AndroidUtilities.dp(12));
        }

        @Override
        public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, @NonNull Paint paint) {
            final float textW = textPaint.measureText(LABEL);
            final float pillW = textW + AndroidUtilities.dp(12);
            final float pillH = AndroidUtilities.dp(17);
            final Paint.FontMetrics pm = paint.getFontMetrics();
            final float centerY = y + (pm.ascent + pm.descent) * 0.5f;
            final float pillTop = centerY - pillH * 0.5f;
            rect.set(x, pillTop, x + pillW, pillTop + pillH);
            final float r = pillH * 0.5f;
            canvas.drawRoundRect(rect, r, r, bgPaint);

            final Paint.FontMetrics tm = textPaint.getFontMetrics();
            final float textBaseline = centerY - (tm.ascent + tm.descent) * 0.5f;
            canvas.drawText(LABEL, x + (pillW - textW) * 0.5f, textBaseline, textPaint);
        }
    }
}
