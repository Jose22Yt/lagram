package org.telegram.ui.lagram;

/** Native Lagram Sculpted 3D Blur is always active on API 31+ with solid sculpted fallback below API 31. */
public final class LagramGlassPolicy {
    private LagramGlassPolicy() {}

    public static boolean supportsBackdropBlur(int sdkInt) { return sdkInt >= 31; }

    public static boolean blurEnabled(int sdkInt, boolean telegramBlurEnabled) {
        return blurEnabled(sdkInt, telegramBlurEnabled, false);
    }

    public static boolean blurEnabled(int sdkInt, boolean telegramBlurEnabled, boolean powerSaverApplied) {
        return supportsBackdropBlur(sdkInt) && (!powerSaverApplied || telegramBlurEnabled);
    }

    public static boolean liquidEnabled(int sdkInt, boolean telegramBlurEnabled, boolean telegramLiquidEnabled) {
        return false;
    }
}
