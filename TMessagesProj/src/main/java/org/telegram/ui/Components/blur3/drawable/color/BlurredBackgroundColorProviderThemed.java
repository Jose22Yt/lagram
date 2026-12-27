package org.telegram.ui.Components.blur3.drawable.color;

import org.telegram.ui.lagram.LagramGraphite;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import android.graphics.Color;

import org.telegram.messenger.SharedConfig;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;

public class BlurredBackgroundColorProviderThemed implements BlurredBackgroundColorProvider {

    private final Theme.ResourcesProvider resourcesProvider;
    private final int backgroundColorId;
    private float alpha;
    private boolean automaticAlpha;
    private int effectGeneration = -1;

    public BlurredBackgroundColorProviderThemed(Theme.ResourcesProvider resourcesProvider, int backgroundColorId) {
        this(resourcesProvider, backgroundColorId, 0.76f);
        automaticAlpha = true;
        updateColors();
    }

    public BlurredBackgroundColorProviderThemed(Theme.ResourcesProvider resourcesProvider, int backgroundColorId, float alpha) {
        this.resourcesProvider = resourcesProvider;
        this.backgroundColorId = backgroundColorId;
        this.alpha = alpha;

        updateColors();
    }

    public void setAlpha(float alpha) {
        this.alpha = alpha;
        automaticAlpha = false;
        updateColors();
    }

    private int backgroundColor, shadowColor, strokeColorTop, strokeColorBottom;

    // compact mode draws this glass as in the design: an outline (this key; 0 for none) and soft shadows instead of the white highlight
    private int compactOutlineKey = -1;

    public BlurredBackgroundColorProviderThemed setCompactOutlineKey(int key) {
        compactOutlineKey = key;
        updateColors();
        return this;
    }

    private boolean isCompactGlass() {
        return compactOutlineKey >= 0 && Theme.isCompactMode(resourcesProvider);
    }

    private boolean hasCompactOutline() {
        return isCompactGlass() && Color.alpha(Theme.getColor(compactOutlineKey, resourcesProvider)) != 0;
    }

    @Override
    public int getOutlineColor() {
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) return 0;
        return isCompactGlass() ? Theme.getColor(compactOutlineKey, resourcesProvider) : 0;
    }

    @Override
    public float getOutlineWidth() {
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) return 0f;
        return AndroidUtilities.dpf2(0.6f);
    }

    @Override
    public int getOutlineShadowColor() {
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) return 0;
        return isCompactGlass() ? Theme.getColor(Theme.key_chat_compact_glassHairline, resourcesProvider) : 0;
    }

    @Override
    public float getShadowRadiusOverride() {
        return isCompactGlass() ? AndroidUtilities.dpf2(2.25f) : -1;
    }

    @Override
    public float getShadowDyOverride() {
        return isCompactGlass() ? AndroidUtilities.dpf2(1) : -1;
    }

    public boolean isDark() {
        final int color = Theme.getColor(backgroundColorId, resourcesProvider);
        return AndroidUtilities.computePerceivedBrightness(color) < .721f;
    }

    private int themeGeneration = ThemeBind.generation();

    // not a view: nothing dispatches updateColors() on theme switches for every owner, so the getters refresh lazily
    private void checkThemeGeneration() {
        final int generation = ThemeBind.generation();
        if (themeGeneration != generation || effectGeneration != GlassEngine.getGlassSettingsGenerationId()) {
            updateColors();
        }
    }

    public void updateColors() {
        themeGeneration = ThemeBind.generation();
        effectGeneration = GlassEngine.getGlassSettingsGenerationId();
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
            backgroundColor = LagramGraphite.surface(isDark());
            strokeColorTop = 0;
            strokeColorBottom = 0;
            shadowColor = 0;
            return;
        }
        final org.telegram.utils.glass.GlassSettings gs = GlassEngine.getCurrentGlassSettings();
        if (!gs.isBlurEnabled) {
            backgroundColor = org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl.getNoEffectsSurfaceColor(isDark(), false);
        } else {
            if (automaticAlpha) alpha = gs.isLiquidGlassEnabled ? 0.85f : 0.76f;
            final int color = Theme.getColor(backgroundColorId, resourcesProvider);
            backgroundColor = Theme.multAlpha(color, alpha);
        }

        if (isDark()) {
            strokeColorTop = 0x8CFFFFFF;
            strokeColorBottom = 0;
            shadowColor = 0x52000000;
        } else {
            strokeColorTop = 0xFFFFFFFF;
            strokeColorBottom = 0;
            shadowColor = 0x1C0F172A;
        }
    }

    @Override
    public int getShadowColor() {
        checkThemeGeneration();
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) return 0;
        if (isCompactGlass()) {
            return Theme.getColor(Theme.key_chat_compact_glassShadow, resourcesProvider);
        }
        return shadowColor;
    }

    @Override
    public int getBackgroundColor() {
        checkThemeGeneration();
        return backgroundColor;
    }

    @Override
    public int getStrokeColorTop() {
        checkThemeGeneration();
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) return 0;
        if (hasCompactOutline()) return 0;
        return strokeColorTop;
    }

    @Override
    public int getStrokeColorBottom() {
        checkThemeGeneration();
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) return 0;
        if (hasCompactOutline()) return 0;
        return strokeColorBottom;
    }
}

