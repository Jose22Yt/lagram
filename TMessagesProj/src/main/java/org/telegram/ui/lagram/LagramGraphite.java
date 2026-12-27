package org.telegram.ui.lagram;

import org.telegram.messenger.LagramConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;

/** Opaque, flat controls for the native style. Resolve on demand for live theme changes. */
public final class LagramGraphite {
    private LagramGraphite() {}

    public static boolean enabled() {
        return LagramConfig.isTelegramDefaultStyle();
    }

    public static boolean dark(Theme.ResourcesProvider provider) {
        return provider != null ? provider.isDark() : LagramMaterial3Expressive.isCurrentThemeDarkSafe();
    }

    public static int surface(boolean dark) {
        return dark ? 0xFF37383A : 0xFFE6E7E9;
    }

    public static int ink(boolean dark) {
        return surface(!dark);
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

    public static int selected(boolean dark) {
        return dark ? 0xFF505155 : 0xFFCACCD0;
    }
}
