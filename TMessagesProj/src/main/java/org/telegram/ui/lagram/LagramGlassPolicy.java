package org.telegram.ui.lagram;

/** Platform capability of Lagram's own QR Glass; never reads Telegram power-saving preferences. */
public final class LagramGlassPolicy {
    private LagramGlassPolicy() {}

    public static boolean supportsBackdropBlur(int sdkInt) {
        return sdkInt >= 31; // Android RenderEffect. Older devices keep the native fill and attached rim.
    }
}
