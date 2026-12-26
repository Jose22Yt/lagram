package org.telegram.messenger;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LagramConfigTest {

    @Before
    public void setUp() {
        LagramConfig.resetToDefaults();
    }

    @Test
    public void separatedChatHeaderByDefaultStillAllowsClassicLayout() throws Exception {
        assertEquals(1, LagramConfig.chatHeaderStyle);
        assertTrue(LagramConfig.chatHeaderUnreadCounter);
        LagramConfig.setChatHeaderStyle(99);
        assertEquals(1, LagramConfig.chatHeaderStyle);
        LagramConfig.toggleChatHeaderUnreadCounter();
        JSONObject exported = new JSONObject(LagramConfig.exportToJson());
        assertEquals(1, exported.getInt("chatHeaderStyle"));
        assertFalse(exported.getBoolean("chatHeaderUnreadCounter"));
        LagramConfig.applyMainTabsPreset(LagramConfig.MAIN_TABS_PRESET_MINIMAL);
        assertEquals(1, LagramConfig.chatHeaderStyle);
        assertFalse(LagramConfig.chatHeaderUnreadCounter);
        LagramConfig.setChatHeaderStyle(-1);
        assertEquals(0, LagramConfig.chatHeaderStyle);
        LagramConfig.resetToDefaults();
        assertEquals(1, LagramConfig.chatHeaderStyle);
        assertTrue(LagramConfig.chatHeaderUnreadCounter);
    }

    @Test
    public void defaultsAreStableAndSafe() {
        assertTrue(LagramConfig.ios27BottomBar);
        assertTrue(LagramConfig.amoledSettingsBackdrop);
        assertEquals(LagramConfig.ANIM_SPEED_FAST, LagramConfig.animationSpeed);
        assertFalse(LagramConfig.ghostModeEnabled);
        assertFalse(LagramConfig.saveDeletedMessages);
        assertFalse(LagramConfig.saveEditedMessages);
        assertEquals(75, LagramConfig.glassMessagesAlpha);
        assertEquals(14, LagramConfig.stickerSize);
        assertEquals(14, LagramConfig.gifSize);
        assertEquals(LagramConfig.DOWNLOAD_BOOST_FAST, LagramConfig.downloadSpeedBoost);
        assertTrue(LagramConfig.turboDownloads);
    }

    @Test
    public void settersClampOutOfRangeValues() {
        LagramConfig.setGlassMessagesAlpha(5);
        assertEquals(20, LagramConfig.glassMessagesAlpha);
        LagramConfig.setGlassMessagesAlpha(999);
        assertEquals(100, LagramConfig.glassMessagesAlpha);

        LagramConfig.setStickerSize(0);
        assertEquals(4, LagramConfig.stickerSize);
        LagramConfig.setStickerSize(50);
        assertEquals(20, LagramConfig.stickerSize);

        LagramConfig.setGifSize(-10);
        assertEquals(4, LagramConfig.gifSize);
        LagramConfig.setGifSize(100);
        assertEquals(20, LagramConfig.gifSize);
    }

    @Test
    public void clampIntRespectsBounds() {
        assertEquals(0, LagramConfig.clampInt(-5, 0, 10));
        assertEquals(5, LagramConfig.clampInt(5, 0, 10));
        assertEquals(10, LagramConfig.clampInt(25, 0, 10));
        assertEquals(-1, LagramConfig.clampInt(-99, -1, 2));
    }

    @Test
    public void ghostModeHelpersRequireMasterSwitch() {
        assertFalse(LagramConfig.isGhostReadMessagesActive());
        assertFalse(LagramConfig.isGhostReadStoriesActive());
        assertFalse(LagramConfig.isGhostTypingActive());
        assertFalse(LagramConfig.isGhostOnlineActive());

        LagramConfig.toggleGhostMode();
        assertTrue(LagramConfig.isGhostReadMessagesActive());
        assertTrue(LagramConfig.isGhostReadStoriesActive());
        assertTrue(LagramConfig.isGhostTypingActive());
        assertTrue(LagramConfig.isGhostOnlineActive());

        LagramConfig.toggleGhostDontReadMessages();
        assertFalse(LagramConfig.isGhostReadMessagesActive());
        assertTrue(LagramConfig.isGhostOnlineActive());
    }

    @Test
    public void downloadSpeedBoostSyncsTurboDownloadsFlag() {
        LagramConfig.setDownloadSpeedBoost(LagramConfig.DOWNLOAD_BOOST_OFF);
        assertFalse(LagramConfig.turboDownloads);

        LagramConfig.setDownloadSpeedBoost(LagramConfig.DOWNLOAD_BOOST_EXTREME);
        assertTrue(LagramConfig.turboDownloads);
        assertEquals(LagramConfig.DOWNLOAD_BOOST_EXTREME, LagramConfig.downloadSpeedBoost);
    }

    @Test
    public void originalRadiusIsIndependentAndTailPreferenceIsExported() throws Exception {
        assertEquals(16, LagramConfig.getEffectiveBubbleRadiusDp());
        // This plain JVM test has no Android Context; exercise the runtime toggle
        // and backup instead of calling importFromJson, which requires preferences.
        assertFalse(LagramConfig.toggleShowBubbleTails());
        assertEquals(16, LagramConfig.getEffectiveBubbleRadiusDp());
        JSONObject backup = new JSONObject(LagramConfig.exportToJson());
        assertFalse(backup.has("roundingPreset"));
        assertTrue(backup.has("showBubbleTails"));
        assertFalse(backup.getBoolean("showBubbleTails"));
        assertFalse(LagramConfig.showBubbleTails);
    }

    @Test
    public void exportToJsonProducesValidJsonWithCurrentState() throws Exception {
        LagramConfig.toggleGhostMode();
        LagramConfig.setGlassMessagesAlpha(55);
        LagramConfig.setStickerSize(18);

        String json = LagramConfig.exportToJson();
        JSONObject obj = new JSONObject(json);

        assertTrue(obj.getBoolean("ghostModeEnabled"));
        assertEquals(55, obj.getInt("glassMessagesAlpha"));
        assertEquals(18, obj.getInt("stickerSize"));
        assertEquals(LagramConfig.ANIM_SPEED_FAST, obj.getInt("animationSpeed"));
    }

    @Test
    public void resetToDefaultsRestoresAllModifiedFields() {
        LagramConfig.toggleIos27BottomBar();
        LagramConfig.toggleGhostMode();
        LagramConfig.setGlassMessagesAlpha(35);
        LagramConfig.setStickerSize(6);

        LagramConfig.resetToDefaults();

        assertTrue(LagramConfig.ios27BottomBar);
        assertFalse(LagramConfig.ghostModeEnabled);
        assertEquals(75, LagramConfig.glassMessagesAlpha);
        assertEquals(14, LagramConfig.stickerSize);
    }

    @Test
    public void animationTimingHelpersTrackSpeedPresets() {
        LagramConfig.setAnimationSpeed(LagramConfig.ANIM_SPEED_NORMAL);
        assertEquals(200, LagramConfig.getFragmentAnimatorDurationMs());
        assertEquals(190.0f, LagramConfig.getTransitionDurationMs(true), 0.01f);
        assertEquals(150.0f, LagramConfig.getTransitionDurationMs(false), 0.01f);
        assertEquals(560.0f, LagramConfig.getFocusSpringStiffness(), 0.01f);
        assertEquals(0.94f, LagramConfig.getFocusSpringDamping(), 0.001f);

        LagramConfig.setAnimationSpeed(LagramConfig.ANIM_SPEED_FAST);
        assertEquals(110, LagramConfig.getFragmentAnimatorDurationMs());
        assertEquals(820.0f, LagramConfig.getFocusSpringStiffness(), 0.01f);
        assertEquals(0.96f, LagramConfig.getFocusSpringDamping(), 0.001f);

        LagramConfig.setAnimationSpeed(LagramConfig.ANIM_SPEED_INSTANT);
        assertEquals(45, LagramConfig.getFragmentAnimatorDurationMs());
        assertEquals(1400.0f, LagramConfig.getFocusSpringStiffness(), 0.01f);
        assertEquals(1.0f, LagramConfig.getFocusSpringDamping(), 0.001f);

        // Out-of-range values should clamp cleanly
        LagramConfig.setAnimationSpeed(99);
        assertEquals(LagramConfig.ANIM_SPEED_INSTANT, LagramConfig.animationSpeed);
        LagramConfig.setAnimationSpeed(-5);
        assertEquals(LagramConfig.ANIM_SPEED_NORMAL, LagramConfig.animationSpeed);
    }

    @Test
    public void advancedGhostOptionsAndDisappearingMediaHaveSafeDefaultsAndBounds() {
        assertTrue(LagramConfig.keepDisappearingMedia);
        assertFalse(LagramConfig.ghostDontReadContents);
        assertTrue(LagramConfig.ghostDontReadReactions);
        assertTrue(LagramConfig.ghostDontSendScreenshot);
        assertFalse(LagramConfig.ghostDontSendChannelViews);
        assertFalse(LagramConfig.ghostSendSilentByDefault);
        assertEquals(3, LagramConfig.ghostReadOnSendDelaySec);

        LagramConfig.setGhostReadOnSendDelaySec(0);
        assertEquals(1, LagramConfig.ghostReadOnSendDelaySec);
        LagramConfig.setGhostReadOnSendDelaySec(60);
        assertEquals(15, LagramConfig.ghostReadOnSendDelaySec);

        assertFalse(LagramConfig.toggleKeepDisappearingMedia());
        assertTrue(LagramConfig.toggleGhostSendSilentByDefault());
        assertTrue(LagramConfig.toggleGhostDontSendChannelViews());
    }

    @Test
    public void mainBottomBarCustomizationPresetsAndBoundsWork() {
        assertEquals(5, LagramConfig.getMainTabsVisibleCount());
        assertTrue(LagramConfig.mainTabsShowLabels);
        assertTrue(LagramConfig.mainTabsShowBadge);
        assertTrue(LagramConfig.mainTabsShowBottomFade);
        assertEquals(LagramConfig.MAIN_TABS_WIDTH_AUTO, LagramConfig.mainTabsWidthMode);

        LagramConfig.applyMainTabsPreset(LagramConfig.MAIN_TABS_PRESET_MINIMAL);
        assertEquals(3, LagramConfig.getMainTabsVisibleCount());
        assertFalse(LagramConfig.mainTabsShowContacts);
        assertEquals(LagramConfig.MAIN_TABS_WIDTH_COMPACT, LagramConfig.mainTabsWidthMode);

        LagramConfig.applyMainTabsPreset(LagramConfig.MAIN_TABS_PRESET_ICONS_ONLY);
        assertFalse(LagramConfig.mainTabsShowLabels);
        assertFalse(LagramConfig.mainTabsShowBottomFade);

        LagramConfig.applyMainTabsPreset(LagramConfig.MAIN_TABS_PRESET_FULL);
        assertEquals(7, LagramConfig.getMainTabsVisibleCount());
        assertTrue(LagramConfig.mainTabsShowSaved);
        assertTrue(LagramConfig.mainTabsShowCalls);
        assertEquals(LagramConfig.MAIN_TABS_WIDTH_WIDE, LagramConfig.mainTabsWidthMode);

        LagramConfig.setMainTabsWidthMode(99);
        assertEquals(LagramConfig.MAIN_TABS_WIDTH_WIDE, LagramConfig.mainTabsWidthMode);
        LagramConfig.setMainTabsWidthMode(-5);
        assertEquals(LagramConfig.MAIN_TABS_WIDTH_AUTO, LagramConfig.mainTabsWidthMode);
    }

    @Test
    public void mainBottomBarPillStyleIsIndependentFromBarPresets() throws Exception {
        assertEquals(LagramConfig.MAIN_TABS_LABEL_ALWAYS, LagramConfig.mainTabsLabelMode);
        assertEquals(LagramConfig.MAIN_TABS_PRESET_M3_EXPRESSIVE, LagramConfig.getCurrentMainTabsPreset());
        assertFalse(LagramConfig.mainTabsBarGlass);
        assertEquals(LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE, LagramConfig.mainTabsPillStyle);
        assertFalse(LagramConfig.mainTabsPillGlass);
        assertTrue(LagramConfig.mainTabsPillAccentTint);

        LagramConfig.setMainTabsPillStyle(LagramConfig.MAIN_TABS_PILL_SOLID);
        LagramConfig.toggleMainTabsPillGlass();
        LagramConfig.toggleMainTabsPillAccentTint();

        LagramConfig.applyMainTabsPreset(LagramConfig.MAIN_TABS_PRESET_CLASSIC);
        assertEquals(LagramConfig.MAIN_TABS_LABEL_ALWAYS, LagramConfig.mainTabsLabelMode);
        assertEquals(LagramConfig.MAIN_TABS_PRESET_CLASSIC, LagramConfig.getCurrentMainTabsPreset());
        // Non-Glass M3E pill style stays untouched when switching bar presets; Glass stays scrubbed
        assertEquals(LagramConfig.MAIN_TABS_PILL_SOLID, LagramConfig.mainTabsPillStyle);
        assertFalse(LagramConfig.mainTabsBarGlass);
        assertFalse(LagramConfig.mainTabsPillGlass);
        assertFalse(LagramConfig.mainTabsPillAccentTint);

        LagramConfig.setMainTabsPillStyle(LagramConfig.MAIN_TABS_PILL_GLASS);
        assertEquals(LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE, LagramConfig.mainTabsPillStyle);
        LagramConfig.setMainTabsPillStyle(99);
        assertEquals(LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE, LagramConfig.mainTabsPillStyle);
        LagramConfig.setMainTabsLabelMode(99);
        assertEquals(LagramConfig.MAIN_TABS_LABEL_ICONS_ONLY, LagramConfig.mainTabsLabelMode);
        assertFalse(LagramConfig.mainTabsShowLabels);

        JSONObject exported = new JSONObject(LagramConfig.exportToJson());
        assertEquals(LagramConfig.MAIN_TABS_LABEL_ICONS_ONLY, exported.getInt("mainTabsLabelMode"));
        assertFalse(exported.getBoolean("mainTabsBarGlass"));
        assertEquals(LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE, exported.getInt("mainTabsPillStyle"));
        assertFalse(exported.getBoolean("mainTabsPillGlass"));
        assertFalse(exported.getBoolean("mainTabsPillAccentTint"));
    }

    @Test
    public void folderTabsCustomizationPresetsAndBoundsWork() {
        assertEquals(LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE, LagramConfig.folderTabsIndicator);
        assertEquals(LagramConfig.FOLDER_CONTAINER_TRANSPARENT, LagramConfig.folderTabsContainer);
        assertEquals(LagramConfig.FOLDER_COUNTER_ACCENT, LagramConfig.folderTabsCounter);
        assertEquals(LagramConfig.FOLDER_PILL_LENGTH_LONG, LagramConfig.folderTabsPillLength);
        assertEquals(LagramConfig.FOLDER_PILL_SHAPE_MORPH, LagramConfig.folderTabsPillShape);
        assertEquals(LagramConfig.FOLDER_HARMONY_DEEP, LagramConfig.folderTabsCounterHarmony);
        assertTrue(LagramConfig.folderTabsIdleCounterAccent);

        LagramConfig.applyFolderTabsPreset(LagramConfig.FOLDER_PRESET_MINIMAL);
        assertEquals(LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE, LagramConfig.folderTabsIndicator);
        assertEquals(LagramConfig.FOLDER_CONTAINER_TRANSPARENT, LagramConfig.folderTabsContainer);
        assertEquals(LagramConfig.FOLDER_COUNTER_COMPACT, LagramConfig.folderTabsCounter);
        assertTrue(LagramConfig.folderTabsCompact);

        LagramConfig.applyFolderTabsPreset(LagramConfig.FOLDER_PRESET_ICONS_ONLY);
        assertEquals(LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE, LagramConfig.folderTabsIndicator);
        assertEquals(LagramConfig.FOLDER_TABS_ICON_ONLY, LagramConfig.folderTabsStyle);
        assertTrue(LagramConfig.folderTabsCentered);

        LagramConfig.applyFolderTabsPreset(LagramConfig.FOLDER_PRESET_LINE);
        assertEquals(LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE, LagramConfig.folderTabsIndicator);
        assertEquals(LagramConfig.FOLDER_CONTAINER_TRANSPARENT, LagramConfig.folderTabsContainer);

        LagramConfig.setFolderTabsIndicator(99);
        assertEquals(LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE, LagramConfig.folderTabsIndicator);
        LagramConfig.setFolderTabsCounter(-3);
        assertEquals(LagramConfig.FOLDER_COUNTER_PILL, LagramConfig.folderTabsCounter);
        LagramConfig.setFolderTabsCounter(99);
        assertEquals(LagramConfig.FOLDER_COUNTER_OUTLINE, LagramConfig.folderTabsCounter);
        assertFalse(LagramConfig.folderTabsGlassEnabled);
        assertTrue(LagramConfig.toggleFolderTabsGlassEnabled());
        LagramConfig.setFolderTabsPillLength(99);
        assertEquals(LagramConfig.FOLDER_PILL_LENGTH_SHORT, LagramConfig.folderTabsPillLength);
        LagramConfig.setFolderTabsPillShape(-5);
        assertEquals(LagramConfig.FOLDER_PILL_SHAPE_CAPSULE, LagramConfig.folderTabsPillShape);
        LagramConfig.setFolderTabsCounterHarmony(99);
        assertEquals(LagramConfig.FOLDER_HARMONY_ANALOG, LagramConfig.folderTabsCounterHarmony);
        assertFalse(LagramConfig.toggleFolderTabsIdleCounterAccent());
        assertTrue(LagramConfig.folderTabsGlassAccentTint);
        assertFalse(LagramConfig.toggleFolderTabsGlassAccentTint());
        assertTrue(LagramConfig.folderTabsAbbreviateCount);
        assertFalse(LagramConfig.toggleFolderTabsAbbreviateCount());
    }

    @Test
    public void importFromJsonRejectsNullAndBlankInput() {
        assertFalse(LagramConfig.importFromJson(null));
        assertFalse(LagramConfig.importFromJson(""));
        assertFalse(LagramConfig.importFromJson("   "));
    }

    @Test
    public void perChatGhostOverridesWorkIndependentlyOfGlobalMode() {
        long chatA = 1001L;
        long chatB = -2002L;

        assertFalse(LagramConfig.isGhostActiveForDialog(chatA));
        assertFalse(LagramConfig.shouldSuppressReadMessages(chatA));
        assertFalse(LagramConfig.shouldSuppressTyping(chatA));
        assertFalse(LagramConfig.shouldSuppressOnline(chatA));
        assertTrue(LagramConfig.shouldMarkReadOnSend(chatA));

        LagramConfig.ChatGhostConfig cfgA = new LagramConfig.ChatGhostConfig();
        cfgA.ghostEnabled = LagramConfig.GHOST_OVERRIDE_ON;
        cfgA.dontReadMessages = LagramConfig.GHOST_OVERRIDE_ON;
        cfgA.dontSendTyping = LagramConfig.GHOST_OVERRIDE_ON;
        cfgA.dontSendOnline = LagramConfig.GHOST_OVERRIDE_ON;
        cfgA.hideIncoming = LagramConfig.GHOST_OVERRIDE_ON;
        cfgA.markReadOnSend = LagramConfig.GHOST_OVERRIDE_OFF;
        LagramConfig.setChatGhostConfig(chatA, cfgA);

        assertTrue(LagramConfig.hasChatGhostOverride(chatA));
        assertEquals(1, LagramConfig.getChatGhostOverrideCount());
        assertTrue(LagramConfig.isGhostActiveForDialog(chatA));
        assertTrue(LagramConfig.shouldSuppressReadMessages(chatA));
        assertTrue(LagramConfig.shouldSuppressTyping(chatA));
        assertTrue(LagramConfig.shouldSuppressOnline(chatA));
        assertTrue(LagramConfig.shouldHideIncoming(chatA));
        assertTrue(LagramConfig.shouldSuppressReadStories(chatA));
        assertFalse(LagramConfig.shouldMarkReadOnSend(chatA));

        assertFalse(LagramConfig.isGhostActiveForDialog(chatB));
        assertFalse(LagramConfig.shouldSuppressReadMessages(chatB));

        LagramConfig.resetChatGhostConfig(chatA);
        assertFalse(LagramConfig.hasChatGhostOverride(chatA));
        assertEquals(0, LagramConfig.getChatGhostOverrideCount());
    }

    @Test
    public void deletedBubbleAndLabelFormattingWorkAndClamp() {
        assertEquals("eliminado • 12:30", LagramConfig.formatDeletedTimeLabel("12:30", "eliminado"));

        LagramConfig.setDeletedLabelText("Borrado");
        LagramConfig.setDeletedLabelStyle(LagramConfig.DELETED_LABEL_TRASH_TEXT);
        assertEquals("\uD83D\uDDD1 Borrado • 12:30", LagramConfig.formatDeletedTimeLabel("12:30", "eliminado"));

        LagramConfig.setDeletedLabelStyle(LagramConfig.DELETED_LABEL_GHOST_TEXT);
        assertEquals("\uD83D\uDC7B Borrado • 12:30", LagramConfig.formatDeletedTimeLabel("12:30", "eliminado"));

        LagramConfig.setDeletedLabelStyle(LagramConfig.DELETED_LABEL_ICON_ONLY);
        assertEquals("\uD83D\uDDD1 • 12:30", LagramConfig.formatDeletedTimeLabel("12:30", "eliminado"));

        LagramConfig.setDeletedBubbleTintAlpha(999);
        assertEquals(45, LagramConfig.deletedBubbleTintAlpha);
        LagramConfig.setDeletedBubbleOpacity(10);
        assertEquals(40, LagramConfig.deletedBubbleOpacity);
    }

    @Test
    public void fastTranslationConfigBoundsAndDefaults() {
        assertTrue(LagramConfig.fastChatTranslateEnabled);
        assertTrue(LagramConfig.fastTranslateUnlockNoPremium);
        assertTrue(LagramConfig.fastTranslateCacheEnabled);
        assertEquals(30, LagramConfig.fastTranslateBatchSize);

        LagramConfig.setFastTranslateBatchSize(5);
        assertEquals(10, LagramConfig.fastTranslateBatchSize);
        LagramConfig.setFastTranslateBatchSize(120);
        assertEquals(50, LagramConfig.fastTranslateBatchSize);

        LagramConfig.setFastTranslateEngine(99);
        assertEquals(LagramConfig.TRANSLATE_ENGINE_FAST_ALT, LagramConfig.fastTranslateEngine);
    }
    @Test
    public void restoredGlassPresetsAndCustomOpacityHaveConsistentSelection() {
        for (int preset = 0; preset < 4; preset++) {
            assertTrue(LagramConfig.applyBubbleGlassPreset(preset));
            assertEquals(preset, LagramConfig.getBubbleGlassPreset());
            assertEquals(preset < 2, LagramConfig.glassMessages);
            assertEquals(preset != 3, LagramConfig.showBubbleTails);
            assertTrue(LagramConfig.glassMessagesBorder);
        }
        assertTrue(LagramConfig.applyBubbleGlassPreset(5));
        assertEquals(5, LagramConfig.getBubbleGlassPreset());
        assertTrue(LagramConfig.glassMessages);
        assertTrue(LagramConfig.glassMessagesBorder);
        assertTrue(LagramConfig.showBubbleTails);
        assertEquals(LagramConfig.BUBBLE_GLASS_STYLE_IOS27_WALLPAPER, LagramConfig.glassMessagesStyle);
        assertEquals(48, LagramConfig.glassMessagesAlpha);

        LagramConfig.applyBubbleGlassPreset(0);
        LagramConfig.setGlassMessagesAlpha(69);
        assertEquals(-1, LagramConfig.getBubbleGlassPreset());
        assertFalse(LagramConfig.applyBubbleGlassPreset(99));
        assertEquals(69, LagramConfig.glassMessagesAlpha);
        assertTrue(LagramConfig.glassMessages);
        assertTrue(LagramConfig.showBubbleTails);
        LagramConfig.toggleGlassMessagesBorder();
        LagramConfig.applyBubbleGlassPreset(3);
        assertEquals(69, LagramConfig.glassMessagesAlpha);
        assertFalse(LagramConfig.glassMessagesBorder);

        LagramConfig.setMessageTickStyle(LagramConfig.TICK_STYLE_FLUID);
        assertEquals(LagramConfig.TICK_STYLE_FLUID, LagramConfig.messageTickStyle);
        LagramConfig.applyBubbleGlassPreset(0);
        assertEquals(LagramConfig.TICK_STYLE_FLUID, LagramConfig.messageTickStyle);
        LagramConfig.setMessageTickStyle(99);
        assertEquals(LagramConfig.TICK_STYLE_CRYSTAL, LagramConfig.messageTickStyle);
        LagramConfig.setMessageTickStyle(-5);
        assertEquals(LagramConfig.TICK_STYLE_DEFAULT, LagramConfig.messageTickStyle);
    }


    @Test
    public void chatHeaderPersonalizationSettingsHaveSafeDefaultsAndBounds() {
        assertEquals(LagramConfig.CHAT_HEADER_SUBTITLE_FULL, LagramConfig.chatHeaderSubtitleMode);
        assertFalse(LagramConfig.chatHeaderQuickCall);
        assertTrue(LagramConfig.chatHeaderOnlineDot);

        LagramConfig.setChatHeaderSubtitleMode(LagramConfig.CHAT_HEADER_SUBTITLE_ONLINE_ONLY);
        assertEquals(LagramConfig.CHAT_HEADER_SUBTITLE_ONLINE_ONLY, LagramConfig.chatHeaderSubtitleMode);
        LagramConfig.setChatHeaderSubtitleMode(99);
        assertEquals(LagramConfig.CHAT_HEADER_SUBTITLE_HIDDEN, LagramConfig.chatHeaderSubtitleMode);
        LagramConfig.setChatHeaderSubtitleMode(-4);
        assertEquals(LagramConfig.CHAT_HEADER_SUBTITLE_FULL, LagramConfig.chatHeaderSubtitleMode);

        LagramConfig.toggleChatHeaderQuickCall();
        assertTrue(LagramConfig.chatHeaderQuickCall);
        LagramConfig.toggleChatHeaderOnlineDot();
        assertFalse(LagramConfig.chatHeaderOnlineDot);
    }

    @Test
    public void ghostQuickProfilesConfigureExpectedRules() {
        LagramConfig.applyGhostProfile(LagramConfig.GHOST_PROFILE_READ_ONLY);
        assertTrue(LagramConfig.ghostModeEnabled);
        assertTrue(LagramConfig.ghostDontReadMessages);
        assertTrue(LagramConfig.ghostDontReadContents);
        assertTrue(LagramConfig.ghostDontReadStories);
        assertFalse(LagramConfig.ghostDontSendOnline);
        assertFalse(LagramConfig.ghostDontSendTyping);

        LagramConfig.applyGhostProfile(LagramConfig.GHOST_PROFILE_SILENT_NINJA);
        assertTrue(LagramConfig.ghostModeEnabled);
        assertTrue(LagramConfig.ghostSendSilentByDefault);
        assertTrue(LagramConfig.ghostHideIncomingPreview);
        assertTrue(LagramConfig.ghostStrictOfflineLock);

        LagramConfig.applyGhostProfile(LagramConfig.GHOST_PROFILE_TOTAL_STEALTH);
        assertTrue(LagramConfig.ghostModeEnabled);
        assertTrue(LagramConfig.ghostDontSendOnline);
        assertTrue(LagramConfig.ghostSendOfflineAfterSend);
        assertFalse(LagramConfig.ghostSendSilentByDefault);
    }

    @Test
    public void folderAndBottomBarPresetsRoundTripCleanly() {
        int[] folderPresets = new int[]{
                LagramConfig.FOLDER_PRESET_M3_EXPRESSIVE,
                LagramConfig.FOLDER_PRESET_MINIMAL,
                LagramConfig.FOLDER_PRESET_ICON_TEXT,
                LagramConfig.FOLDER_PRESET_ICONS_ONLY
        };
        for (int p : folderPresets) {
            LagramConfig.applyFolderTabsPreset(p);
            assertEquals(p, LagramConfig.getCurrentFolderTabsPreset());
        }

        LagramConfig.applyMainTabsPreset(LagramConfig.MAIN_TABS_PRESET_M3_EXPRESSIVE);
        assertEquals(LagramConfig.MAIN_TABS_PRESET_M3_EXPRESSIVE, LagramConfig.getCurrentMainTabsPreset());
        assertEquals(LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE, LagramConfig.mainTabsPillStyle);

        LagramConfig.applyMainTabsPreset(LagramConfig.MAIN_TABS_PRESET_CLASSIC);
        assertEquals(LagramConfig.MAIN_TABS_PRESET_CLASSIC, LagramConfig.getCurrentMainTabsPreset());
        assertEquals(LagramConfig.MAIN_TABS_PILL_CHIP, LagramConfig.mainTabsPillStyle);
    }

    @Test
    public void wavyLoadingIndicatorsAreNativelyAlwaysEnabled() {
        assertTrue(LagramConfig.isWavyLoadingEnabled());
        assertTrue(LagramConfig.isWavyLoadingDownloadsEnabled());
        assertTrue(LagramConfig.isWavyMusicSeekBarEnabled());
        assertTrue(LagramConfig.isWavyLoadingExtendedEnabled());

        LagramConfig.setWavyLoadingEnabled(false);
        LagramConfig.setWavyLoadingDownloads(false);
        LagramConfig.setWavyMusicSeekBar(false);
        LagramConfig.setWavyLoadingExtended(false);

        assertTrue(LagramConfig.isWavyLoadingEnabled());
        assertTrue(LagramConfig.isWavyLoadingDownloadsEnabled());
        assertTrue(LagramConfig.isWavyMusicSeekBarEnabled());
        assertTrue(LagramConfig.isWavyLoadingExtendedEnabled());
    }

    @Test
    public void materialRoundTripPreservesFolderChoiceAndMonetPreference() {
        LagramConfig.setFolderTabsIndicator(LagramConfig.FOLDER_INDICATOR_DOT);
        LagramConfig.setM3eDynamicWallpaperColor(true);
        for (boolean enabled : new boolean[]{false, true, false, true, false}) {
            LagramConfig.setMaterialExpressiveStyleEnabled(enabled);
            assertEquals(enabled, LagramConfig.isMaterialExpressiveEnabled());
            assertEquals(!enabled, LagramConfig.isPearlV4DefaultStyle());
            assertEquals(enabled ? LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE :
                    LagramConfig.FOLDER_INDICATOR_DOT, LagramConfig.effectiveFolderIndicator());
            assertEquals(LagramConfig.FOLDER_INDICATOR_DOT, LagramConfig.folderTabsIndicator);
            assertEquals(enabled, LagramConfig.useMaterialWallpaperPalette());
            assertTrue(LagramConfig.isM3eDynamicWallpaperColorEnabled());
        }
    }
}
