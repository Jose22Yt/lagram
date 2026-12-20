package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.GlassSettings;

/**
 * Compact header search pill for Lagram's main screen.
 * Integrates natively with Lagram's Liquid Glass & Blur pipeline (BlurredBackgroundDrawable)
 * and falls back cleanly to a crisp solid elevated pill when Glass & Blur are disabled.
 */
public class LagramHeaderSearchPillView extends LinearLayout {

    public static final int PILL_HEIGHT_DP = 36;
    private static final CubicBezierInterpolator RELEASE_INTERPOLATOR = CubicBezierInterpolator.EASE_OUT_QUINT;

    private final Theme.ResourcesProvider resourcesProvider;
    private final ImageView iconView;
    private final TextView hintView;
    private final GradientDrawable solidBackground;
    private BlurredBackgroundDrawable blurredBackground;
    private boolean pressedDown;
    private boolean suppressBackgroundDraw;

    public void setSuppressBackgroundDraw(boolean suppress) {
        if (this.suppressBackgroundDraw != suppress) {
            this.suppressBackgroundDraw = suppress;
            if (getBackground() != null) {
                getBackground().setAlpha(suppress ? 0 : 255);
            }
            invalidate();
        }
    }

    // Zero-alloc caches for repeated checkUi_searchFieldStyle() calls
    private int lastIconColor = 0;
    private int lastBgColor = 0;
    private boolean lastIsDark;
    private int lastGlassMode = -1;
    private boolean hasStyledOnce;

    public LagramHeaderSearchPillView(@NonNull Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(12), 0, dp(14), 0);
        setClickable(true);
        setFocusable(true);
        setContentDescription(LocaleController.getString(R.string.Search));

        solidBackground = new GradientDrawable();
        solidBackground.setShape(GradientDrawable.RECTANGLE);
        solidBackground.setCornerRadius(dp(PILL_HEIGHT_DP / 2f));

        iconView = new ImageView(context);
        iconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iconView.setImageResource(R.drawable.outline_header_search);
        addView(iconView, LayoutHelper.createLinear(18, 18, Gravity.CENTER_VERTICAL, 0, 0, 7, 0));

        hintView = new TextView(context);
        hintView.setText(LocaleController.getString(R.string.Search));
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        hintView.setTypeface(AndroidUtilities.getTypeface("fonts/rmedium.ttf"));
        hintView.setSingleLine(true);
        hintView.setEllipsize(TextUtils.TruncateAt.END);
        hintView.setIncludeFontPadding(false);
        addView(hintView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

        updateColors();
    }

    public void setupBlurredBackground(BlurredBackgroundDrawable drawable) {
        this.blurredBackground = drawable;
        if (blurredBackground != null) {
            blurredBackground.setRadius(dp(PILL_HEIGHT_DP / 2f));
            blurredBackground.setPadding(0);
            blurredBackground.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.FIELD, resourcesProvider);
        }
        hasStyledOnce = false;
        updateColors();
    }

    public void updateColors() {
        final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        final int bgColor = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        final int iconColor = Theme.getColor(Theme.key_actionBarDefaultIcon, resourcesProvider);
        final GlassSettings gs = GlassEngine.getCurrentGlassSettings();
        final boolean useGlassOrBlur = blurredBackground != null;
        final int glassMode = !useGlassOrBlur ? 0 : (gs.isBlurEnabled ? 2 : 1);

        if (hasStyledOnce
                && iconColor == lastIconColor
                && bgColor == lastBgColor
                && isDark == lastIsDark
                && glassMode == lastGlassMode) {
            return;
        }
        hasStyledOnce = true;
        lastIsDark = isDark;
        lastBgColor = bgColor;
        lastGlassMode = glassMode;

        if (iconColor != lastIconColor) {
            lastIconColor = iconColor;
            iconView.setColorFilter(new PorterDuffColorFilter(ColorUtils.setAlphaComponent(iconColor, 215), PorterDuff.Mode.SRC_IN));
        }
        hintView.setTextColor(ColorUtils.setAlphaComponent(iconColor, isDark ? 150 : 140));

        if (useGlassOrBlur) {
            blurredBackground.updateColors();
            if (getBackground() != blurredBackground) {
                setBackground(blurredBackground);
            }
        } else {
            final int fillColor = org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl.getNoEffectsSurfaceColor(isDark, false);
            solidBackground.setColor(fillColor);
            solidBackground.setStroke(0, 0);
            if (getBackground() != solidBackground) {
                setBackground(solidBackground);
            }
        }
        if (getBackground() != null) {
            getBackground().setAlpha(suppressBackgroundDraw ? 0 : 255);
        }
        invalidate();
    }

    public boolean isPressedDown() {
        return pressedDown;
    }

    public void cancelPressAnimation() {
        pressedDown = false;
        animate().cancel();
        setScaleX(1f);
        setScaleY(1f);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        cancelPressAnimation();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int screenW = AndroidUtilities.displaySize.x > 0 ? AndroidUtilities.displaySize.x : dp(360);
        int targetW = Math.max(dp(112), Math.min(dp(156), (int) (screenW * 0.34f)));
        final int specMode = MeasureSpec.getMode(widthMeasureSpec);
        final int specSize = MeasureSpec.getSize(widthMeasureSpec);
        if (specMode == MeasureSpec.AT_MOST && specSize > 0) {
            targetW = Math.min(targetW, specSize);
        } else if (specMode == MeasureSpec.EXACTLY && specSize > 0) {
            targetW = specSize;
        }
        final boolean showHint = targetW >= dp(82);
        final int desiredVis = showHint ? VISIBLE : GONE;
        if (hintView.getVisibility() != desiredVis) {
            hintView.setVisibility(desiredVis);
        }
        super.onMeasure(
                MeasureSpec.makeMeasureSpec(targetW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dp(PILL_HEIGHT_DP), MeasureSpec.EXACTLY)
        );
    }


    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || !isClickable()) {
            return super.onTouchEvent(event);
        }
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            pressedDown = true;
            animate().cancel();
            animate()
                    .scaleX(0.96f)
                    .scaleY(0.96f)
                    .setDuration(100)
                    .setInterpolator(CubicBezierInterpolator.EASE_OUT)
                    .start();
        } else if (pressedDown && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
            pressedDown = false;
            animate().cancel();
            animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(180)
                    .setInterpolator(RELEASE_INTERPOLATOR)
                    .start();
        }
        return super.onTouchEvent(event);
    }
}
