package org.telegram.ui.lagram;

/** Native Lagram borders are independent; Telegram's switches control the surface effects. */
public final class LagramGlassPolicy {
    private LagramGlassPolicy() {}

    public static boolean supportsBackdropBlur(int sdkInt) { return sdkInt >= 31; }

    public static boolean blurEnabled(int sdkInt, boolean telegramBlurEnabled) {
        return supportsBackdropBlur(sdkInt) && telegramBlurEnabled;
    }

    public static boolean liquidEnabled(int sdkInt, boolean telegramBlurEnabled, boolean telegramLiquidEnabled) {
        return sdkInt >= 33 && blurEnabled(sdkInt, telegramBlurEnabled) && telegramLiquidEnabled;
    }
}
