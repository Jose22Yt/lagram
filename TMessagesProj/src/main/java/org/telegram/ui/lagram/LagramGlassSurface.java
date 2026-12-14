package org.telegram.ui.lagram;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.source.GlassSourceColor;

/** Native glass for controls over a solid sheet/card, without a separate screen capture per control. */
public final class LagramGlassSurface {
    private LagramGlassSurface() {}

    public static void apply(View view, int baseColor, int tintColor, float radiusDp,
                             boolean interactive, Theme.ResourcesProvider resourcesProvider) {
        apply(view, baseColor, tintColor, radiusDp, interactive, resourcesProvider, 0);
    }

    public static void apply(View view, int baseColor, int tintColor, float radiusDp,
                             boolean interactive, Theme.ResourcesProvider resourcesProvider, int outlineColor) {
        Drawable background = view.getBackground();
        Surface surface = null;
        if (background instanceof Surface) {
            surface = (Surface) background;
        } else if (background instanceof RippleDrawable) {
            RippleDrawable ripple = (RippleDrawable) background;
            if (ripple.getNumberOfLayers() > 0 && ripple.getDrawable(0) instanceof Surface) {
                surface = (Surface) ripple.getDrawable(0);
            }
        }
        float radius = AndroidUtilities.dpf2(radiusDp);
        if (surface == null) {
            surface = new Surface();
            surface.update(baseColor, tintColor, radius, outlineColor);
            if (interactive) {
                surface.selectorColor = Theme.getColor(Theme.key_listSelector, resourcesProvider);
                view.setBackground(new RippleDrawable(
                        ColorStateList.valueOf(surface.selectorColor),
                        surface, Theme.createRoundRectDrawable(Math.round(radius), Color.WHITE)));
            } else {
                view.setBackground(surface);
            }
        } else {
            surface.update(baseColor, tintColor, radius, outlineColor);
            if (background instanceof RippleDrawable) {
                int selector = Theme.getColor(Theme.key_listSelector, resourcesProvider);
                if (selector != surface.selectorColor) {
                    surface.selectorColor = selector;
                    ((RippleDrawable) background).setColor(ColorStateList.valueOf(selector));
                }
            }
        }
    }

    private static final class Surface extends BlurredBackgroundDrawable {
        private final GlassSourceColor source;
        private int base, tint, outline, selectorColor;
        private float radius = -1;
        private boolean dark, blurEnabled, initialized;

        Surface() {
            this(new GlassSourceColor());
        }

        private Surface(GlassSourceColor source) {
            super(source);
            this.source = source;
            setHasPadding(false);
            setColorProvider(new BlurredBackgroundColorProvider() {
                @Override public int getShadowColor() { return 0; }
                @Override public int getBackgroundColor() { return tint; }
                @Override public int getStrokeColorTop() {
                    if (!GlassEngine.getCurrentGlassSettings().isBlurEnabled) {
                        return 0;
                    }
                    return dark ? 0x46FFFFFF : 0xFFFFFFFF;
                }
                @Override public int getStrokeColorBottom() {
                    if (!GlassEngine.getCurrentGlassSettings().isBlurEnabled) {
                        return 0;
                    }
                    return dark ? 0x32FFFFFF : 0xE6FFFFFF;
                }
                @Override public int getOutlineColor() { return outline; }
                @Override public float getOutlineWidth() { return outline == 0 ? 0 : AndroidUtilities.dpf2(1.4f); }
            });
        }

        void update(int baseColor, int tintColor, float newRadius, int outlineColor) {
            boolean isDark = Theme.isCurrentThemeDark();
            boolean isBlur = GlassEngine.getCurrentGlassSettings().isBlurEnabled;
            if (initialized && base == baseColor && tint == tintColor && radius == newRadius && dark == isDark && blurEnabled == isBlur && outline == outlineColor) {
                return;
            }
            base = baseColor;
            tint = tintColor;
            dark = isDark;
            blurEnabled = isBlur;
            outline = outlineColor;
            source.setColor(baseColor);
            if (radius != newRadius) {
                radius = newRadius;
                setRadius(radius);
            }
            initialized = true;
            updateColors();
            invalidateSelf();
        }
    }
}
