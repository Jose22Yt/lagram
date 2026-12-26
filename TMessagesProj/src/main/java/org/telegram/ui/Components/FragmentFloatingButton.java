package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RawRes;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.utils.ViewOutlineProviderImpl;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProviderThemed;
import org.telegram.utils.glass.source.GlassSourceColor;

import java.util.ArrayList;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;

@SuppressLint("ViewConstructor")
public class FragmentFloatingButton extends FrameLayout implements FactorAnimator.Target, Theme.Colorable {
    private final int ANIMATOR_ID_BUTTON_VISIBLE = 0;
    private final int ANIMATOR_ID_PROGRESS_VISIBLE = 1;

    private final BoolAnimator animatorButtonVisible = new BoolAnimator(ANIMATOR_ID_BUTTON_VISIBLE, this,
        CubicBezierInterpolator.EASE_OUT_QUINT, 380, true);

    private final BoolAnimator animatorProgressVisible = new BoolAnimator(ANIMATOR_ID_PROGRESS_VISIBLE, this,
        CubicBezierInterpolator.EASE_OUT_QUINT, 380);


    public final RLottieImageView imageView;
    public final RadialProgressView progressView;
    private final Theme.ResourcesProvider resourcesProvider;
    private ArrayList<View> additionalContentViews;
    private final boolean isSubButton;

    public FragmentFloatingButton(@NonNull Context context, Theme.ResourcesProvider resourcesProvider) {
        this(context, resourcesProvider, false);
    }

    public FragmentFloatingButton(@NonNull Context context, Theme.ResourcesProvider resourcesProvider, boolean isSubButton) {
        super(context);

        this.resourcesProvider = resourcesProvider;
        this.isSubButton = isSubButton;

        imageView = new RLottieImageView(context);
        imageView.setScaleType(ImageView.ScaleType.CENTER);
        addView(imageView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        progressView = new RadialProgressView(context);
        progressView.setSize(dp(18));
        progressView.setStrokeWidth(2);
        addView(progressView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        setAnimatedVisibility(progressView, 0);

        if (!isSubButton) {
            setOutlineProvider(ViewOutlineProviderImpl.BOUNDS_OVAL);
            setTranslationZ(dpf2(0.5f));
        }

        updateColors();
    }

    public void setProgressVisible(boolean visible, boolean animated) {
        animatorProgressVisible.setValue(visible, animated);
    }

    public void setButtonVisible(boolean visible, boolean animated) {
        animatorButtonVisible.setValue(visible, animated);
    }

    public boolean getButtonVisible() {
        return animatorButtonVisible.getValue();
    }

    public boolean getProgressVisible() {
        return animatorProgressVisible.getValue();
    }

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == ANIMATOR_ID_BUTTON_VISIBLE) {
            setAnimatedVisibility(this, factor);
            setClickable(factor >= 0.99f);
            setAdditionalTranslationY(dp(isSubButton ? 64 : 40) * (1f - factor));
        } else if (id == ANIMATOR_ID_PROGRESS_VISIBLE) {
            setAnimatedVisibility(progressView, factor);
            setAnimatedVisibility(imageView, 1f - factor);
            if (additionalContentViews != null) {
                for (View v : additionalContentViews) {
                    setAnimatedVisibility(v, 1f - factor);
                }
            }
        }
    }

    public void setAnimation(@RawRes int animation, int size) {
        imageView.setAnimation(animation, size, size);
    }

    public void setImageResource(@DrawableRes int drawable) {
        imageView.setImageResource(drawable);
    }

    private GlassSourceColor iBlur3SourceColor;
    private BlurredBackgroundDrawable iBlur3Background;
    private BlurredBackgroundColorProviderThemed iBlur3ColorProviderTabs;

    private Drawable themedBackground;
    private int themedIconColor;
    private boolean themedIconColorSet;
    private int themedBackgroundColor, themedBackgroundPressedColor;
    private boolean themedM3Active;
    private boolean themedPearlActive;

    @Override
    public void updateColors() {
        if (imageView == null || progressView == null) {
            return;
        }
        if (iBlur3Background != null) {
            iBlur3Background.updateColors();
        }
        final boolean recolorBackground = themedBackground != null && getBackground() == themedBackground;
        final boolean isM3 = org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled();
        final boolean isPearl = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
        if (themedM3Active && !isM3) {
            // A mode change may arrive between DOWN and UP.
            animate().cancel();
            setScaleX(1f);
            setScaleY(1f);
        }
        if (isSubButton) {
            final boolean isDark = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            final int iconColor = isM3
                    ? m3.onSecondaryContainer(isDark)
                    : (isPearl
                            ? (isDark ? 0xFFF1F5F9 : 0xFF1E293B)
                            : Theme.getColor(Theme.key_chats_actionIcon, resourcesProvider));
            if (iconColor != themedIconColor || !themedIconColorSet) {
                themedIconColor = iconColor;
                themedIconColorSet = true;
                imageView.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
            }
            final float iconScale = 1f;
            imageView.setScaleX(iconScale);
            imageView.setScaleY(iconScale);
            progressView.setProgressColor(iconColor);
            final int color = isM3
                    ? m3.secondaryContainer(isDark)
                    : (isPearl
                            ? android.graphics.Color.TRANSPARENT
                            : Theme.getColor(Theme.key_chats_actionBackground, resourcesProvider));
            final int pressedColor = isM3
                    ? androidx.core.graphics.ColorUtils.compositeColors(
                            org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.stateLayerColor(iconColor, 0.12f),
                            color
                    )
                    : (isPearl
                            ? (isDark ? 0x24FFFFFF : 0x1E000000)
                            : Theme.getColor(Theme.key_chats_actionPressedBackground, resourcesProvider));
            final boolean styleChanged = themedM3Active != isM3 || themedPearlActive != isPearl;
            if (themedBackground == null || styleChanged || !recolorBackground || color != themedBackgroundColor) {
                themedM3Active = isM3;
                themedPearlActive = isPearl;
                themedBackgroundColor = color;
                themedBackgroundPressedColor = pressedColor;
                final int rad = isM3 ? dp(15) : dp(28);
                setClipToOutline(true);
                setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, android.graphics.Outline outline) {
                        final float r = isM3 ? rad : Math.min(view.getWidth(), view.getHeight()) * 0.5f;
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                    }
                });
                setTranslationZ(isM3 ? dp(3) : (isPearl ? 0 : dp(2)));
                setBackground(themedBackground = Theme.createSimpleSelectorRoundRectDrawable(rad, color, pressedColor));
            } else if (pressedColor != themedBackgroundPressedColor) {
                themedBackgroundPressedColor = pressedColor;
                Theme.setSelectorDrawableColor(themedBackground, color, false);
                Theme.setSelectorDrawableColor(themedBackground, pressedColor, true);
                themedBackground.invalidateSelf();
            }
            invalidate();
        } else {
            final boolean isDark = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            final int iconColor = isM3
                    ? m3.onPrimaryContainer(isDark)
                    : (isPearl
                            ? (isDark ? 0xFFF1F5F9 : 0xFF1E293B)
                            : Theme.getColor(Theme.key_chats_actionIcon, resourcesProvider));
            if (iconColor != themedIconColor || !themedIconColorSet) {
                themedIconColor = iconColor;
                themedIconColorSet = true;
                imageView.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
            }
            final float iconScale = 1f;
            imageView.setScaleX(iconScale);
            imageView.setScaleY(iconScale);
            progressView.setProgressColor(iconColor);
            final int color = isM3
                    ? m3.primaryContainer(isDark)
                    : (isPearl
                            ? android.graphics.Color.TRANSPARENT
                            : Theme.getColor(Theme.key_chats_actionBackground, resourcesProvider));
            final int pressedColor = isM3
                    ? androidx.core.graphics.ColorUtils.compositeColors(
                            org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.stateLayerColor(iconColor, 0.12f),
                            color
                    )
                    : (isPearl
                            ? androidx.core.graphics.ColorUtils.blendARGB(color, isDark ? 0xFFFFFFFF : 0xFF000000, 0.14f)
                            : Theme.getColor(Theme.key_chats_actionPressedBackground, resourcesProvider));
            final boolean styleChanged = themedM3Active != isM3 || themedPearlActive != isPearl;
            if (themedBackground == null || styleChanged || !recolorBackground || color != themedBackgroundColor) {
                themedM3Active = isM3;
                themedPearlActive = isPearl;
                themedBackgroundColor = color;
                themedBackgroundPressedColor = pressedColor;
                final int rad = isM3 ? dp(16) : dp(28);
                setClipToOutline(true);
                setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, android.graphics.Outline outline) {
                        final float r = isM3 ? rad : Math.min(view.getWidth(), view.getHeight()) * 0.5f;
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                    }
                });
                setTranslationZ(isM3 ? dp(4) : (isPearl ? 0 : dp(2)));
                setBackground(themedBackground = Theme.createSimpleSelectorRoundRectDrawable(rad, color, pressedColor));
            } else if (pressedColor != themedBackgroundPressedColor) {
                themedBackgroundPressedColor = pressedColor;
                Theme.setSelectorDrawableColor(themedBackground, color, false);
                Theme.setSelectorDrawableColor(themedBackground, pressedColor, true);
                themedBackground.invalidateSelf();
            }
        }
    }

    @Override
    protected void dispatchDraw(@NonNull android.graphics.Canvas canvas) {
        super.dispatchDraw(canvas);
        final boolean isPearl = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
        if (!org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled() && !isPearl && getWidth() > 0 && getHeight() > 0) {
            org.telegram.messenger.AndroidUtilities.rectTmp.set(0f, 0f, getWidth(), getHeight());
            final boolean dark = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            final float r = Math.min(getWidth(), getHeight()) * 0.5f;
            org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.drawHairlineBorder(
                    canvas, org.telegram.messenger.AndroidUtilities.rectTmp, r, dark, 255);
        }
    }

    public static final int SIZE = 48;

    public static FrameLayout.LayoutParams createSubButtonLayoutParams() {
        return LayoutHelper.createFrame(48, 48,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM,
                20, 0, 20, 14);
    }

    public static FrameLayout.LayoutParams createDefaultLayoutParams() {
        return LayoutHelper.createFrame(48, 48,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM,
                20, 0, 20, 14);
    }


    public static FrameLayout.LayoutParams createDefaultLayoutParamsBig() {
        return LayoutHelper.createFrame(56, 56,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM,
                20 /*24*/, 0, 20 /*24*/, 14 /*16*/);
    }

    private float additionalTranslationY;
    private float internalTranslationY;
    private boolean setTranslationInternal;

    private void setAdditionalTranslationY(float translationY) {
        if (additionalTranslationY != translationY) {
            setTranslationInternal = true;
            super.setTranslationY(internalTranslationY + translationY);
            setTranslationInternal = false;
            additionalTranslationY = translationY;
        }
    }

    public void setupBlurredBackground(BlurredBackgroundDrawable drawable) {
        if (iBlur3Background != null) {
            iBlur3Background.setCallback(null);
        }
        iBlur3Background = drawable;
        if (drawable != null) {
            drawable.setCallback(this);
            drawable.setPadding(0);
            drawable.setRadius(dp(28));
            drawable.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, resourcesProvider);
            if (getWidth() > 0 && getHeight() > 0) {
                drawable.setBounds(0, 0, getWidth(), getHeight());
            }
        }
        invalidate();
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return who == iBlur3Background || super.verifyDrawable(who);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (iBlur3Background != null) {
            iBlur3Background.setBounds(0, 0, w, h);
        }
    }

    @Override
    public void setPressed(boolean pressed) {
        boolean wasPressed = isPressed();
        super.setPressed(pressed);
        if (wasPressed != pressed && org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
            org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.animateTabPress(this, pressed);
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (iBlur3Background != null && !org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
            iBlur3Background.draw(canvas);
        } else if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle() && getWidth() > 0 && getHeight() > 0) {
            org.telegram.messenger.AndroidUtilities.rectTmp.set(0f, 0f, getWidth(), getHeight());
            final boolean dark = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawChip(
                    canvas, org.telegram.messenger.AndroidUtilities.rectTmp, dark, 1f);
        }
        super.draw(canvas);
    }

    @Override
    public void setTranslationY(float translationY) {
        if (internalTranslationY != translationY) {
            setTranslationInternal = true;
            super.setTranslationY(translationY + additionalTranslationY);
            setTranslationInternal = false;
            internalTranslationY = translationY;
        }
    }

    @Override
    public float getTranslationY() {
        if (setTranslationInternal) {
            return super.getTranslationY();
        }

        return internalTranslationY;
    }

    public void addAdditionalView(View view) {
        if (additionalContentViews == null) {
            additionalContentViews = new ArrayList<>();
        }
        additionalContentViews.add(view);
        setAnimatedVisibility(view, 1f - animatorProgressVisible.getFloatValue());
    }

    public static void setAnimatedVisibility(@Nullable View v, float f) {
        if (v == null) {
            return;
        }

        v.setAlpha(f);
        v.setScaleX(lerp(0.4f, 1f, f));
        v.setScaleY(lerp(0.4f, 1f, f));
        v.setVisibility(f > 0 ? VISIBLE : GONE);
    }
}
