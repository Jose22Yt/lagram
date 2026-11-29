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
    public void nativeIosBubbleRadiusIsAlwaysFifteenDp() {
        assertEquals(15, LagramConfig.getEffectiveBubbleRadiusDp());
        LagramConfig.setRoundingPreset(LagramConfig.ROUNDING_SQUARE);
        assertEquals(15, LagramConfig.getEffectiveBubbleRadiusDp());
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
        assertEquals(450.0f, LagramConfig.getFocusSpringStiffness(), 0.01f);
        assertEquals(0.78f, LagramConfig.getFocusSpringDamping(), 0.001f);

        LagramConfig.setAnimationSpeed(LagramConfig.ANIM_SPEED_FAST);
        assertEquals(110, LagramConfig.getFragmentAnimatorDurationMs());
        assertEquals(680.0f, LagramConfig.getFocusSpringStiffness(), 0.01f);

        LagramConfig.setAnimationSpeed(LagramConfig.ANIM_SPEED_INSTANT);
        assertEquals(45, LagramConfig.getFragmentAnimatorDurationMs());
        assertEquals(1400.0f, LagramConfig.getFocusSpringStiffness(), 0.01f);
        assertEquals(0.95f, LagramConfig.getFocusSpringDamping(), 0.001f);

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
    public void importFromJsonRejectsNullAndBlankInput() {
        assertFalse(LagramConfig.importFromJson(null));
        assertFalse(LagramConfig.importFromJson(""));
        assertFalse(LagramConfig.importFromJson("   "));
    }
}
