package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.blur3.drawable.LagramMotion;

/**
 * Compact header search pill for Lagram's main screen.
 * Implements Android 16 Material 3 Expressive Connected Button Group (left piece):
 * full-pill outer left corners, 10dp inner right corners facing the options button,
 * live tonal surface synced with the active Telegram theme, and spring morphing
 * scaled by Android's Window animation scale.
 */
public class LagramHeaderSearchPillView extends LinearLayout {

    public static final int PILL_HEIGHT_DP = 36;
    public static final int CONNECTED_INNER_RADIUS_DP = 10;

    private final Theme.ResourcesProvider resourcesProvider;
    private final ImageView iconView;
    private final TextView hintView;
    private final GradientDrawable solidBackground;
    private final float[] cornerRadii = new float[8];
    private ValueAnimator cornerMorphAnimator;
    private float cornerMorphProgress = 0f;
    private boolean pressedDown;
    private BlurredBackgroundDrawable searchGlass;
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
    private int lastSurfaceColor = 0;
    private int lastContentColor = 0;
    private int lastBgColor = 0;
    private boolean lastIsDark;
    private int lastStyleMode = -1;
    private int lastScaleKey = -1;
    private boolean hasStyledOnce;

    public LagramHeaderSearchPillView(@NonNull Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(13), 0, dp(14), 0);
        setClickable(true);
        setFocusable(true);
        setContentDescription(LocaleController.getString(R.string.Search));

        solidBackground = new GradientDrawable();
        solidBackground.setShape(GradientDrawable.RECTANGLE);
        applyConnectedRadii(0f);
        setBackground(solidBackground);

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

    private void applyConnectedRadii(float morph) {
        cornerMorphProgress = LagramMotion.clamp01(morph);
        if (!org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
            final float fullR = dp(PILL_HEIGHT_DP) * 0.5f;
            for (int i = 0; i < 8; i++) {
                cornerRadii[i] = fullR;
            }
        } else {
            LagramMaterial3Expressive.fillConnectedGroupRadii(
                    cornerRadii,
                    dp(PILL_HEIGHT_DP),
                    true,
                    false,
                    morph,
                    dp(CONNECTED_INNER_RADIUS_DP)
            );
        }
        solidBackground.setCornerRadii(cornerRadii);
    }

    private void animateCornerMorph(float target) {
        if (cornerMorphAnimator != null) {
            cornerMorphAnimator.cancel();
            cornerMorphAnimator = null;
        }
        if (!org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
            return;
        }
        final float animScale = LagramMaterial3Expressive.getAnimationScale(getContext());
        if (animScale <= 0.01f) {
            applyConnectedRadii(target);
            invalidate();
            return;
        }
        final long duration = LagramMaterial3Expressive.scaleDuration(
                target > cornerMorphProgress ? 90L : 190L, getContext());
        cornerMorphAnimator = ValueAnimator.ofFloat(cornerMorphProgress, target);
        cornerMorphAnimator.setDuration(duration);
        cornerMorphAnimator.setInterpolator(
                target > cornerMorphProgress
                        ? LagramMaterial3Expressive.EMPHASIZED_DECELERATE
                        : LagramMotion.ALPHA
        );
        cornerMorphAnimator.addUpdateListener(anim -> {
            applyConnectedRadii((Float) anim.getAnimatedValue());
            invalidate();
        });
        cornerMorphAnimator.start();
    }

    public void setupBlurredBackground(BlurredBackgroundDrawable drawable) {
        searchGlass = drawable;
        drawable.setPadding(0);
        drawable.setRadius(dp(PILL_HEIGHT_DP) * .5f);
        drawable.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.FIELD, resourcesProvider);
        hasStyledOnce = false;
        updateColors();
    }

    public void updateColors() {
        final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : LagramMaterial3Expressive.isCurrentThemeDarkSafe();
        final boolean isM3 = org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled();
        final boolean isPearl = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
        final int bgColor = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        final LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;
        final int surfaceColor = isM3
                ? m3.surfaceContainerHigh(isDark)
                : (isPearl
                        ? org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.resolveCardFillColor(bgColor, isDark)
                        : androidx.core.graphics.ColorUtils.blendARGB(bgColor, isDark ? 0xFFFFFFFF : 0xFF000000, isDark ? 0.08f : 0.05f));
        final int contentColor = isM3
                ? m3.onSurfaceVariant(isDark)
                : (isPearl
                        ? (org.telegram.ui.Components.blur3.drawable.Studio06.lightInk(isDark, false, false) ? 0xFFF1F5F9 : 0xFF1E293B)
                        : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));

        final float contentScale = isPearl
                ? Math.min(1f, org.telegram.ui.Components.blur3.drawable.Studio06.iconScale(isDark, false, false))
                : 1f;
        final int scaleKey = Math.round(contentScale * 1000f);
        final int styleMode = isM3 ? 2 : (isPearl ? 1 : 0);
        if (hasStyledOnce
                && surfaceColor == lastSurfaceColor
                && contentColor == lastContentColor
                && bgColor == lastBgColor
                && isDark == lastIsDark
                && styleMode == lastStyleMode
                && scaleKey == lastScaleKey) {
            return;
        }
        hasStyledOnce = true;
        lastIsDark = isDark;
        lastStyleMode = styleMode;
        lastScaleKey = scaleKey;
        lastBgColor = bgColor;
        lastSurfaceColor = surfaceColor;

        if (contentColor != lastContentColor) {
            lastContentColor = contentColor;
            iconView.setColorFilter(new PorterDuffColorFilter(contentColor, PorterDuff.Mode.SRC_IN));
            hintView.setTextColor(contentColor);
        }

        solidBackground.setColor(isPearl ? android.graphics.Color.TRANSPARENT : surfaceColor);
        solidBackground.setStroke(isPearl ? 0 : Math.max(1, dp(1f)), m3.hairlineColor(isDark));
        applyConnectedRadii(cornerMorphProgress);
        android.graphics.drawable.Drawable desired = isPearl && searchGlass != null ? searchGlass : solidBackground;
        if (getBackground() != desired) {
            setBackground(desired);
            setPadding(dp(13), 0, dp(14), 0);
        }
        iconView.setScaleX(contentScale);
        iconView.setScaleY(contentScale);
        hintView.setScaleX(contentScale);
        hintView.setScaleY(contentScale);
        if (searchGlass != null) {
            searchGlass.updateColors();
        }
        if (getBackground() != null) {
            getBackground().setAlpha(suppressBackgroundDraw ? 0 : 255);
        }
        invalidate();
    }

    @Override
    protected void dispatchDraw(android.graphics.Canvas canvas) {
        if (searchGlass == null && !suppressBackgroundDraw && org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
            AndroidUtilities.rectTmp.set(0f, 0f, getWidth(), getHeight());
            org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawChip(canvas, AndroidUtilities.rectTmp, lastIsDark, 1f);
        }
        super.dispatchDraw(canvas);
    }

    public boolean isPressedDown() {
        return pressedDown;
    }

    public void cancelPressAnimation() {
        pressedDown = false;
        if (cornerMorphAnimator != null) {
            cornerMorphAnimator.cancel();
            cornerMorphAnimator = null;
        }
        applyConnectedRadii(0f);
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
        if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
            if (action == MotionEvent.ACTION_DOWN) {
                pressedDown = true;
                LagramMaterial3Expressive.animateTabPress(this, true);
                animateCornerMorph(1f);
            } else if (pressedDown && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                pressedDown = false;
                LagramMaterial3Expressive.animateTabPress(this, false);
                animateCornerMorph(0f);
            }
        }
        return super.onTouchEvent(event);
    }
}
