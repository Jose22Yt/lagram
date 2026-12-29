package org.telegram.ui.lagram;

import org.telegram.messenger.LagramConfig;
import org.telegram.ui.ActionBar.Theme;


/** Opaque, flat controls for the native style. Resolve on demand for live theme changes. */
public final class LagramGraphite {
    private LagramGraphite() {}

    public static boolean enabled() {
        return LagramConfig.isTelegramDefaultStyle();
    }

    public static boolean dark(Theme.ResourcesProvider provider) {
        return provider != null ? provider.isDark() : (Theme.getCurrentTheme() != null && Theme.isCurrentThemeDark());
    }

    public static int surface(boolean dark) {
        return dark ? 0xFF202020 : 0xFFF7F7F7;
    }

    public static int ink(boolean dark) {
        return dark ? 0xFFF7F7F7 : 0xFF171717;
    }

    public static int secondary(boolean dark) {
        return dark ? 0xFFC5C6C8 : 0xFF545557;
    }

    public static int ink(Theme.ResourcesProvider resourcesProvider) {
        return enabled() ? ink(dark(resourcesProvider))
                : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
    }

    public static int secondary(Theme.ResourcesProvider resourcesProvider) {
        return enabled() ? secondary(dark(resourcesProvider))
                : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider);
    }

    public static int accent(Theme.ResourcesProvider provider) {
        return Theme.getColor(Theme.key_chats_actionBackground, provider) | 0xff000000;
    }

    public static int onAccent(int color) {
        return androidx.core.graphics.ColorUtils.calculateLuminance(color) > 0.179
                ? 0xff000000 : 0xffffffff;
    }

    public static int backdrop() {
        return dark(null) ? 0xff000000 : 0xffffffff;
    }

    public static int selected(boolean dark) {
        return dark ? 0xFF505155 : 0xFFCACCD0;
    }
}
