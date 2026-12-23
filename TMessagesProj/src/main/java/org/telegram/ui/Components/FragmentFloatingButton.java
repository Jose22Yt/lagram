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

    @Override
    public void updateColors() {
        if (imageView == null || progressView == null) {
            return;
        }
        final boolean recolorBackground = themedBackground != null && getBackground() == themedBackground;
        if (isSubButton) {
            final boolean isDark = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            final boolean isPearl = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
            final int iconColor = isPearl
                    ? org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.resolveIconColor(isDark)
                    : m3.onSecondaryContainer(isDark);
            if (iconColor != themedIconColor || !themedIconColorSet) {
                themedIconColor = iconColor;
                themedIconColorSet = true;
                imageView.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
            }
            progressView.setProgressColor(iconColor);
            final int bgHint = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
            final int color = isPearl
                    ? org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.resolveCardFillColor(bgHint, isDark)
                    : m3.secondaryContainer(isDark);
            final int pressedColor = androidx.core.graphics.ColorUtils.compositeColors(
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.stateLayerColor(iconColor, 0.12f),
                    color
            );
            final boolean styleChanged = themedM3Active != !isPearl;
            if ((!themedM3Active && !isPearl) || styleChanged || !recolorBackground || (isPearl && color != themedBackgroundColor)) {
                themedM3Active = !isPearl;
                themedBackgroundColor = color;
                themedBackgroundPressedColor = pressedColor;
                final int rad = isPearl ? dp(28) : dp(15);
                setClipToOutline(true);
                setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, android.graphics.Outline outline) {
                        final float r = isPearl ? Math.min(view.getWidth(), view.getHeight()) * 0.5f : rad;
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                    }
                });
                setTranslationZ(dp(3));
                if (isPearl) {
                    final boolean pearlDark = isDark;
                    themedBackground = new android.graphics.drawable.Drawable() {
                        @Override
                        public void draw(@NonNull android.graphics.Canvas canvas) {
                            final android.graphics.Rect b = getBounds();
                            if (b.isEmpty()) return;
                            final float r = Math.min(b.width(), b.height()) * 0.5f;
                            org.telegram.messenger.AndroidUtilities.rectTmp.set(b);
                            org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.draw(
                                    null, canvas, org.telegram.messenger.AndroidUtilities.rectTmp, r,
                                    org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, pearlDark, 255);
                        }
                        @Override public void setAlpha(int alpha) {}
                        @Override public void setColorFilter(@Nullable android.graphics.ColorFilter colorFilter) {}
                        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
                    };
                    setBackground(themedBackground);
                } else {
                    setBackground(themedBackground = Theme.createSimpleSelectorRoundRectDrawable(rad, color, pressedColor));
                }
            } else if (!isPearl && (color != themedBackgroundColor || pressedColor != themedBackgroundPressedColor)) {
                themedBackgroundColor = color;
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
            final boolean isPearl = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            final int iconColor = isPearl ? m3.onM3Accent(isDark) : m3.onPrimaryContainer(isDark);
            if (iconColor != themedIconColor || !themedIconColorSet) {
                themedIconColor = iconColor;
                themedIconColorSet = true;
                imageView.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
            }
            progressView.setProgressColor(iconColor);
            final int color = isPearl ? m3.m3Accent(isDark) : m3.primaryContainer(isDark);
            final int pressedColor = androidx.core.graphics.ColorUtils.compositeColors(
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.stateLayerColor(iconColor, 0.12f),
                    color
            );
            final boolean styleChanged = themedM3Active != !isPearl;
            if ((!themedM3Active && !isPearl) || styleChanged || !recolorBackground) {
                themedM3Active = !isPearl;
                themedBackgroundColor = color;
                themedBackgroundPressedColor = pressedColor;
                final int rad = isPearl ? dp(28) : dp(16);
                setClipToOutline(true);
                setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, android.graphics.Outline outline) {
                        final float r = isPearl ? Math.min(view.getWidth(), view.getHeight()) * 0.5f : rad;
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                    }
                });
                setTranslationZ(dp(4));
                setBackground(themedBackground = Theme.createSimpleSelectorRoundRectDrawable(rad, color, pressedColor));
            } else if (color != themedBackgroundColor || pressedColor != themedBackgroundPressedColor) {
                themedBackgroundColor = color;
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
        if (!isSubButton && org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle() && getWidth() > 0 && getHeight() > 0) {
            final float r = Math.min(getWidth(), getHeight()) * 0.5f;
            org.telegram.messenger.AndroidUtilities.rectTmp.set(0f, 0f, getWidth(), getHeight());
            org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawCardRim(
                    canvas, org.telegram.messenger.AndroidUtilities.rectTmp, r, r, themedBackgroundColor,
                    true, 1f);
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
        if (wasPressed != pressed) {
            org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.animateTabPress(this, pressed);
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (iBlur3Background != null) {
            iBlur3Background.draw(canvas);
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
