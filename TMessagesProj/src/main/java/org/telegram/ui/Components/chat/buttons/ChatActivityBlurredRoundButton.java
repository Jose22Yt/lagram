package org.telegram.ui.Components.chat.buttons;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.BlendMode;
import android.graphics.BlendModeColorFilter;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.CircularProgressDrawable;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;

public class ChatActivityBlurredRoundButton extends FrameLayout implements FactorAnimator.Target, Theme.Colorable {
    public static final int CLICK_ZONE_MARGIN = 6;
    public static final int BUTTON_SIZE = 44;

    public ChatActivityBlurredRoundButton(Context context) {
        super(context);
    }

    private static final int ANIMATOR_ID_LOADING_VISIBILITY = 0;
    private static final int ANIMATOR_ID_IS_ENABLED = 1;

    private final BoolAnimator animatorLoadingVisibility = new BoolAnimator(ANIMATOR_ID_LOADING_VISIBILITY, this, CubicBezierInterpolator.EASE_OUT_QUINT, 320);
    private final BoolAnimator animatorIsEnabled = new BoolAnimator(ANIMATOR_ID_IS_ENABLED, this, CubicBezierInterpolator.EASE_OUT_QUINT, 320, true);

    private @Nullable ImageView imageView;
    private @Nullable ImageView loadingIndicatorView;
    private CircularProgressDrawable loadingIndicatorDrawable;
    private Theme.ResourcesProvider resourcesProvider;

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        backgroundDrawable.setBounds(0, 0, w, h);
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
        backgroundDrawable.draw(canvas);
        if (backgroundDrawable != null && org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
            boolean night = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            float s = org.telegram.ui.Components.blur3.drawable.Studio06.iconScale(night, true, false);
            if (Math.abs(s - 1f) > 0.005f) {
                int save = canvas.save();
                canvas.scale(s, s, getWidth() * 0.5f, getHeight() * 0.5f);
                super.draw(canvas);
                canvas.restoreToCount(save);
                return;
            }
        }
        super.draw(canvas);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
    }

    public void setIcon(@DrawableRes int resId) {
        setIcon(resId, 48);
    }
    public void setIcon(@DrawableRes int resId, int size) {
        if (imageView == null) {
            if (resId == 0) {
                return;
            }

            imageView = new ImageView(getContext());
            imageView.setScaleType(ImageView.ScaleType.CENTER);
            addView(imageView, LayoutHelper.createFrame(size, size, Gravity.CENTER));
            checkUi_IconViewVisibility();
        }

        imageView.setImageResource(resId);
    }

    public void setIconPadding(int paddingTop) {
        if (imageView != null) {
            imageView.setPadding(0, paddingTop, 0, 0);
        }
    }

    private float buttonScaleY = 1;
    public void reverseIconByY() {
        buttonScaleY = -1;
        checkUi_IconViewVisibility();
    }

    private int appliedIconColor;

    public void setIconColor(int color) {
        if (imageView == null) {
            return;
        }
        if (backgroundDrawable != null && (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled() || org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle())) {
            boolean night = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            color = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()
                    ? (org.telegram.ui.Components.blur3.drawable.Studio06.lightInk(night, true, false) ? 0xFFF1F5F9 : 0xFF1E293B)
                    : org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.resolveIconColor(night);
        }
        appliedIconColor = color;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            imageView.setColorFilter(new BlendModeColorFilter(color, BlendMode.SRC_IN));
        } else {
            imageView.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        setEnabled(enabled, false);
    }

    public void setEnabled(boolean enabled, boolean animated) {
        super.setEnabled(enabled);
        animatorIsEnabled.setValue(enabled, animated);
    }

    private BlurredBackgroundDrawable backgroundDrawable;
    public void setBlurredBackgroundDrawable(BlurredBackgroundDrawable drawable) {
        backgroundDrawable = drawable;
        backgroundDrawable.setPadding(dp(CLICK_ZONE_MARGIN));
        backgroundDrawable.setRadius(dp(BUTTON_SIZE / 2f));
        backgroundDrawable.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, resourcesProvider);
    }

    public void showLoading(boolean loading, boolean animated) {
        if (loadingIndicatorView == null) {
            if (!loading) {
                return;
            }

            loadingIndicatorDrawable = new CircularProgressDrawable(AndroidUtilities.dp(18), AndroidUtilities.dp(1.7f), 0xFF757575);
            loadingIndicatorDrawable.setAngleOffset(90);

            loadingIndicatorView = new ImageView(getContext());
            loadingIndicatorView.setBackground(loadingIndicatorDrawable);
            loadingIndicatorView.setVisibility(GONE);

            addView(loadingIndicatorView, LayoutHelper.createFrame(46, 46, Gravity.CENTER));
        }

        if (!animatorLoadingVisibility.getValue() && animatorLoadingVisibility.getFloatValue() == 0) {
            loadingIndicatorDrawable.reset();
        }
        animatorLoadingVisibility.setValue(loading, animated);
    }

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == ANIMATOR_ID_LOADING_VISIBILITY) {
            checkUi_IconViewVisibility();
            checkUi_LoadingViewVisibility();
        }
        if (id == ANIMATOR_ID_IS_ENABLED) {
            checkUi_IconViewVisibility();
            checkUi_LoadingViewVisibility();
        }
    }
    public static ChatActivityBlurredRoundButton create(
        Context context,
        BlurredBackgroundDrawableViewFactory factory,
        BlurredBackgroundColorProvider colorProvider,
        Theme.ResourcesProvider resourcesProvider
    ) {
        ChatActivityBlurredRoundButton button;

        final int color = Theme.getColor(Theme.key_glass_defaultIcon, resourcesProvider);
        button = new ChatActivityBlurredRoundButton(context);
        button.resourcesProvider = resourcesProvider;
        button.setBlurredBackgroundDrawable(factory.create(button, BlurredBackgroundProviderImpl.bottomPanelChatActivity(resourcesProvider)));
        button.setIconColor(color);
        int rad = dp(22);
        int pressedColor = Theme.multAlpha(color, .15f);
        ThemeBind.selectorBackground(button, Theme.createInsetRoundRectDrawable(pressedColor, rad, dp(6)), null, ThemeBind.multAlpha(Theme.key_glass_defaultIcon, .15f), resourcesProvider);

        return button;
    }

    public static ChatActivityBlurredRoundButton create(
        Context context,
        BlurredBackgroundDrawableViewFactory factory,
        BlurredBackgroundColorProvider colorProvider,
        Theme.ResourcesProvider resourcesProvider,
        @DrawableRes int res,
        int iconSize
    ) {
        ChatActivityBlurredRoundButton button;

        final int color = Theme.getColor(Theme.key_glass_defaultIcon, resourcesProvider);
        button = new ChatActivityBlurredRoundButton(context);
        button.resourcesProvider = resourcesProvider;
        button.setBlurredBackgroundDrawable(factory.create(button, BlurredBackgroundProviderImpl.bottomPanelChatActivity(resourcesProvider)));
        button.setIcon(res, iconSize);
        button.setIconColor(color);
        int rad = dp(22);
        int pressedColor = Theme.multAlpha(color, .15f);
        ThemeBind.selectorBackground(button, Theme.createInsetRoundRectDrawable(pressedColor, rad, dp(6)), null, ThemeBind.multAlpha(Theme.key_glass_defaultIcon, .15f), resourcesProvider);

        return button;
    }

    @Override
    public void updateColors() {
        if (backgroundDrawable != null) {
            backgroundDrawable.updateColors();
            invalidate();
        }

        final int color = Theme.getColor(Theme.key_glass_defaultIcon, resourcesProvider);
        final boolean night = resourcesProvider != null
                ? resourcesProvider.isDark()
                : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
        final int icon = backgroundDrawable != null
                && (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled() || org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle())
                ? (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()
                        ? (org.telegram.ui.Components.blur3.drawable.Studio06.lightInk(night, true, false) ? 0xFFF1F5F9 : 0xFF1E293B)
                        : org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.resolveIconColor(night))
                : color;
        if (imageView != null && icon != appliedIconColor) {
            setIconColor(color);
        }
        int rad = dp(22);
        int pressedColor = Theme.multAlpha(color, .15f);
        if (getBackground() instanceof RippleDrawable) {
            Theme.setSelectorDrawableColor(getBackground(), pressedColor, true);
        } else {
            setBackground(Theme.createInsetRoundRectDrawable(pressedColor, rad, dp(6)));
        }
    }

    private void checkUi_IconViewVisibility() {
        final float visibility = 1f - animatorLoadingVisibility.getFloatValue();
        final float alpha = lerp(visibility / 2f, visibility, animatorIsEnabled.getFloatValue());

        if (imageView != null) {
            imageView.setAlpha(alpha);
            imageView.setScaleX(lerp(0.4f, 1f, visibility));
            imageView.setScaleY(lerp(0.4f, 1f, visibility) * buttonScaleY);
            imageView.setVisibility(visibility > 0 ? VISIBLE : GONE);
        }
    }

    private void checkUi_LoadingViewVisibility() {
        final float visibility = animatorLoadingVisibility.getFloatValue();
        final float alpha = lerp(visibility / 2f, visibility, animatorIsEnabled.getFloatValue());

        if (loadingIndicatorView != null) {
            loadingIndicatorView.setAlpha(alpha);
            loadingIndicatorView.setScaleX(lerp(0.4f, 1f, visibility));
            loadingIndicatorView.setScaleY(lerp(0.4f, 1f, visibility));

            final int newVisibility = visibility > 0 ? VISIBLE : GONE;
            if (loadingIndicatorView.getVisibility() != newVisibility) {
                loadingIndicatorView.setVisibility(newVisibility);
                loadingIndicatorDrawable.reset();
            }
        }
    }
}
