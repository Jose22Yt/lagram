package org.telegram.ui.Components.glass;

import org.telegram.ui.Components.blur3.drawable.PearlAmbient;
import org.telegram.ui.lagram.LagramGraphite;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.RawRes;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DocumentObject;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Premium.PremiumGradient;
import org.telegram.ui.Components.RLottieDrawable;
import org.telegram.ui.Components.RLottieImageView;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.MainTabsLayout;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;

public class GlassTabView extends FrameLayout implements MainTabsLayout.Tab, FactorAnimator.Target, Theme.Colorable {
    private final TextView textView;
    private final RLottieImageView imageView;
    private BackupImageView backupImageView;
    private Theme.ResourcesProvider resourcesProvider;
    private final Paint paintCounterBackground = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final AnimatedTextView.AnimatedTextDrawable counter;

    private static final int ANIMATOR_ID_IS_SELECTED = 0;
    private static final int ANIMATOR_ID_COUNTER_VISIBLE = 1;
    private static final int ANIMATOR_ID_COUNTER_ERROR = 2;

    private final BoolAnimator isSelectedAnimator = new BoolAnimator(ANIMATOR_ID_IS_SELECTED, this,
            t -> org.telegram.ui.Components.blur3.drawable.LagramMotion.controlSpring().getInterpolation(t),
            org.telegram.ui.Components.blur3.drawable.LagramMotion.MICRO_DURATION_MS);
    private final BoolAnimator isHasCounterAnimator = new BoolAnimator(ANIMATOR_ID_COUNTER_VISIBLE, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);
    private final BoolAnimator isHasCounterErrorAnimator = new BoolAnimator(ANIMATOR_ID_COUNTER_ERROR, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);
    private int colorSelected;
    private int colorSelectedText;
    private int colorDefault;
    private boolean usePremiumCounter;

    private TabAnimation tabAnimation;
    private TLRPC.TL_attachMenuBot tabAnimationBot;

    private final TextPaint defaultTextPaint;

    public GlassTabView(@NonNull Context context) {
        super(context);
        imageView = new RLottieImageView(context);
        addView(imageView, LayoutHelper.createFrame(44, 44, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, -6, 0, 0));

        imageView.setColorFilter(new PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN));

        textView = new TextView(context);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        textView.setSingleLine();
        textView.setLines(1);
        textView.setEllipsize(TextUtils.TruncateAt.END);
        textView.setTypeface(AndroidUtilities.bold());
        textView.setGravity(Gravity.CENTER);

        defaultTextPaint = new TextPaint(textView.getPaint());
        addView(textView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 28.33f, 0, 0));

        counter = new AnimatedTextView.AnimatedTextDrawable();
        counter.setTypeface(AndroidUtilities.bold());
        counter.setCallback(this);
        counter.setGravity(Gravity.CENTER);
        counter.setTextColor(Color.WHITE);
        counter.setTextSize(dp(10));
    }

    private boolean pearlLeft, pearlRight;

    public void setPearlEnds(boolean left, boolean right) {
        if (left == pearlLeft && right == pearlRight) return;
        pearlLeft = left;
        pearlRight = right;
        invalidate();
    }

    private boolean hasVisualWidth;
    private float visualWidth;
    public void setVisualWidth(float width) {
        hasVisualWidth = true;
        if (visualWidth != width) {
            visualWidth = width;
            checkVisualWidth();
            invalidate();
        }
    }

    public float getVisualWidth() {
        return hasVisualWidth ? visualWidth : getWidth();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        checkVisualWidth();
    }

    private boolean lagramCustomStyle;
    private int lagramLabelMode = LagramConfig.MAIN_TABS_LABEL_ALWAYS;
    private int lagramPillStyle = LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE;
    private boolean lagramPillGlass = true;
    private boolean lagramPillAccentTint = true;
    private boolean lagramDense;
    private boolean lagramSettingsAvatarMode;
    private float lastIconCenterX = -1f;
    private float lastIconCenterY = -1f;
    private int lastAppliedIconColor = 0;
    private boolean hasAppliedIconColor;
    private PorterDuffColorFilter cachedIconColorFilter;
    private int cachedIconFilterColor;
    private boolean hasCachedIconFilter;
    private final Paint lagramPillFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lagramPillStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path m3ConnectedPath = new android.graphics.Path();
    private boolean m3CachedIsFirst = true;
    private boolean m3CachedIsLast = true;
    private float m3CachedWidth = -1f;
    private final float[] m3ConnectedRadii = new float[8];
    private LinearGradient cachedPillGradient;
    private float cachedPillGradHeight = -1f;
    private int cachedPillGradTop;
    private int cachedPillGradBottom;

    public void applyLagramStyle(int labelMode, int pillStyle, boolean pillGlass, boolean pillAccentTint, boolean dense) {
        lagramCustomStyle = true;
        lagramLabelMode = labelMode;
        lagramPillStyle = pillStyle;
        lagramPillGlass = pillGlass;
        lagramPillAccentTint = pillAccentTint;
        lagramDense = dense;
        setAttachScale(attachScale);

        if (labelMode == LagramConfig.MAIN_TABS_LABEL_ICONS_ONLY) {
            if (textView.getVisibility() != GONE) {
                textView.setVisibility(GONE);
            }
        } else {
            if (textView.getVisibility() != VISIBLE) {
                textView.setVisibility(VISIBLE);
            }
            if (labelMode == LagramConfig.MAIN_TABS_LABEL_ACTIVE_ONLY) {
                textView.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                textView.setEllipsize(TextUtils.TruncateAt.END);
            } else {
                textView.setGravity(Gravity.CENTER);
                textView.setEllipsize(TextUtils.TruncateAt.END);
                textView.setAlpha(1f);
            }
        }
        hasAppliedIconColor = false;
        applyColors();
        checkVisualWidth();
        invalidate();
    }

    private CharSequence cachedActiveText;
    private float cachedActiveTextSizeDp = -1f;
    private float cachedActiveTextWidth;

    public float measureActiveHorizontalTextWidth(float textSizeDp) {
        CharSequence txt = textView.getText();
        if (txt == null || txt.length() == 0) {
            return 0f;
        }
        if (cachedActiveTextSizeDp == textSizeDp && TextUtils.equals(cachedActiveText, txt)) {
            return cachedActiveTextWidth;
        }
        if (scaledTextPaint == null) {
            scaledTextPaint = new TextPaint(defaultTextPaint);
        }
        scaledTextPaint.setTypeface(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD));
        scaledTextPaint.setTextSize(dp(textSizeDp));
        cachedActiveText = txt;
        cachedActiveTextSizeDp = textSizeDp;
        cachedActiveTextWidth = scaledTextPaint.measureText(txt, 0, txt.length());
        return cachedActiveTextWidth;
    }

    public int getLagramLabelMode() {
        return lagramLabelMode;
    }

    private void checkVisualWidth() {
        final float vw = hasVisualWidth ? visualWidth : getMeasuredWidth();
        final float vh = getMeasuredHeight();
        if (!lagramCustomStyle) {
            if (hasVisualWidth) {
                final float offset = (visualWidth - getMeasuredWidth()) / 2f;
                imageView.setTranslationX(offset);
                if (backupImageView != null) {
                    backupImageView.setTranslationX(offset);
                }
                textView.setTranslationX(offset);
            }
            return;
        }
        if (vh <= 0 || vw <= 0) {
            return;
        }
        final float baseCenterX = getMeasuredWidth() / 2f;
        final float baseIconCenterY = dp(16);
        final float centerY = vh / 2f;

        if (lagramLabelMode == LagramConfig.MAIN_TABS_LABEL_ICONS_ONLY) {
            final float iconTx = (vw / 2f) - baseCenterX;
            final float iconTy = centerY - baseIconCenterY;
            imageView.setTranslationX(iconTx);
            imageView.setTranslationY(iconTy);
            if (backupImageView != null) {
                backupImageView.setTranslationX(iconTx);
                backupImageView.setTranslationY(iconTy);
            }
            lastIconCenterX = vw / 2f;
            lastIconCenterY = centerY;
        } else if (lagramLabelMode == LagramConfig.MAIN_TABS_LABEL_ACTIVE_ONLY) {
            final float sel = isSelectedAnimator.getFloatValue();
            final float iconSize = dp(Math.min(lagramDense ? 21 : 28, LagramConfig.carbonTabIcon));
            final float gap = dp(lagramDense ? 5 : 6.5f) + dp(7) * (usePremiumCounter ? 1f : isHasCounterAnimator.getFloatValue());
            final float textSizeDp = lagramDense ? 11.5f : 12.5f;
            final float textW = Math.min(measureActiveHorizontalTextWidth(textSizeDp), Math.max(0, vw-iconSize-gap-dp(10)));
            final float rowW = iconSize + gap + textW;

            final float selectedIconCenterX = (vw - rowW) / 2f + iconSize / 2f;
            final float targetIconCenterX = lerp(vw / 2f, selectedIconCenterX, sel);
            final float iconTx = targetIconCenterX - baseCenterX;
            final float iconTy = centerY - baseIconCenterY;

            imageView.setTranslationX(iconTx);
            imageView.setTranslationY(iconTy);
            if (backupImageView != null) {
                backupImageView.setTranslationX(iconTx);
                backupImageView.setTranslationY(iconTy);
            }
            lastIconCenterX = targetIconCenterX;
            lastIconCenterY = centerY;

            final float targetTextLeft = (vw - rowW) / 2f + iconSize + gap;
            // FrameLayout already centered the measured label. Translate from its actual origin.
            final float textTx = targetTextLeft - textView.getLeft() - dp(4) * (1f - sel);
            final float textH = textView.getMeasuredHeight() > 0 ? textView.getMeasuredHeight() : dp(15);
            final float textTy = centerY - textView.getTop() - textH / 2f;
            textView.setTranslationX(textTx);
            textView.setTranslationY(textTy);
            textView.setAlpha(MathUtils.clamp((sel - 0.15f) / 0.85f, 0f, 1f));
        } else {
            final float offset = (vw - getMeasuredWidth()) / 2f;
            final float dy = (vh - dp(48)) * 0.5f;
            imageView.setTranslationX(offset);
            imageView.setTranslationY(dy);
            if (backupImageView != null) {
                backupImageView.setTranslationX(offset);
                backupImageView.setTranslationY(dy);
            }
            textView.setTranslationX(offset);
            textView.setTranslationY(dy);
            textView.setAlpha(1f);
            lastIconCenterX = vw / 2f;
            lastIconCenterY = baseIconCenterY + dy;
        }
    }

    public static void drawLagramSelectionPill(
            Canvas canvas,
            RectF rect,
            float radius,
            float alpha,
            int pillStyle,
            boolean pillGlass,
            boolean pillAccentTint,
            int accentColor,
            int neutralTextColor,
            boolean isDark,
            Paint fillPaint,
            Paint strokePaint,
            LinearGradient glassGradient
    ) {
        drawLagramSelectionPill(canvas, rect, radius, alpha, pillStyle, pillGlass, pillAccentTint,
                accentColor, neutralTextColor, isDark, fillPaint, strokePaint, glassGradient, null, null);
    }

    public static void drawLagramSelectionPill(
            Canvas canvas, RectF rect, float radius, float alpha, int pillStyle, boolean pillGlass,
            boolean pillAccentTint, int accentColor, int neutralTextColor, boolean isDark,
            Paint fillPaint, Paint strokePaint, LinearGradient glassGradient,
            View host, Theme.ResourcesProvider provider
    ) {
        if (alpha <= 0.001f || pillStyle == LagramConfig.MAIN_TABS_PILL_TEXT) {
            return;
        }
        final float a = Math.max(0f, Math.min(1f, alpha));
        if (LagramConfig.carbonDockShape == 1) radius = Math.min(radius, dp(13));
        if (LagramBottomBarStyle.isCustomDockActive()) {
            if (LagramBottomBarStyle.isSegmentedSquircle()) {
                return;
            }
            final LagramBottomBarStyle.Palette pal = LagramBottomBarStyle.resolvePalette(
                    LagramConfig.mainTabsDockStyle, LagramConfig.mainTabsDockPalette, accentColor, isDark);
            if (LagramConfig.isPearlV4DefaultStyle()) {
                org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawPill(
                        canvas, host, rect, PearlAmbient.resolve(provider, isDark), 1f, a, radius);
                return;
            }
            fillPaint.setShader(null);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(pal.pillActiveBg);
            fillPaint.setAlpha(Math.round(Color.alpha(pal.pillActiveBg) * a));
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            fillPaint.setAlpha(255);
            return;
        }
        final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
        if (LagramConfig.isPearlV4DefaultStyle()) {
            // Preserve stored style IDs. Each variant uses the same neutral material.
            float pearlRadius = pillStyle == LagramConfig.MAIN_TABS_PILL_OUTLINE ? Math.min(radius, dp(9)) : radius;
            // Only the bounds change between a compact chip and a full capsule.
            float inset = pillStyle == LagramConfig.MAIN_TABS_PILL_CHIP ? Math.min(dp(2), radius * .12f) : 0f;
            rect.inset(inset, inset);
            org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawPill(
                    canvas, host, rect, provider, isDark, 1f, a, pearlRadius);
            rect.inset(-inset, -inset);
            return;
        }
        final boolean material = LagramConfig.isMaterialExpressiveEnabled();
        final boolean isTelegramDefault = LagramConfig.isTelegramDefaultStyle();
        if (material) {
            pillGlass = false;
            if (pillStyle == LagramConfig.MAIN_TABS_PILL_GLASS) {
                pillStyle = LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE;
            }
        } else if (isTelegramDefault && pillStyle != LagramConfig.MAIN_TABS_PILL_SOLID) {
            fillPaint.setShader(null);
            if (pillStyle == LagramConfig.MAIN_TABS_PILL_TEXT) return;
            boolean outline = pillStyle == LagramConfig.MAIN_TABS_PILL_OUTLINE;
            float inset = outline ? dp(1) : pillStyle == LagramConfig.MAIN_TABS_PILL_CHIP ? dp(3) : 0;
            fillPaint.setColor(LagramGraphite.accent(provider));
            fillPaint.setStyle(outline ? Paint.Style.STROKE : Paint.Style.FILL);
            if (outline) fillPaint.setStrokeWidth(dp(1.5f));
            fillPaint.setAlpha(Math.round(255f * a));
            canvas.drawRoundRect(rect.left+inset, rect.top+inset, rect.right-inset, rect.bottom-inset, radius, radius, fillPaint);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setAlpha(255);
            return;
        } else if (isTelegramDefault) {
            pillGlass = false;
        }
        final int resolvedAccent = !material && accentColor != 0 ? accentColor : m3.m3Accent(isDark);
        if (pillStyle == LagramConfig.MAIN_TABS_PILL_SOLID) {
            fillPaint.setShader(null);
            fillPaint.setColor(isTelegramDefault ? LagramGraphite.accent(provider) : m3.m3Accent(isDark));
            fillPaint.setAlpha(Math.round(255f * a));
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            fillPaint.setAlpha(255);
            if (pillGlass && !isTelegramDefault) {
                org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawCardRim(
                        canvas, rect, radius, radius, m3.m3Accent(isDark), isDark, a * 0.9f);
            }
        } else if (pillStyle == LagramConfig.MAIN_TABS_PILL_OUTLINE) {
            fillPaint.setShader(null);
            fillPaint.setColor(Theme.multAlpha(resolvedAccent, (isDark ? 0.14f : 0.10f) * a));
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            if (strokePaint != null && !isTelegramDefault) {
                strokePaint.setShader(null);
                strokePaint.setStyle(Paint.Style.STROKE);
                strokePaint.setStrokeWidth(dpf2(1.4f));
                strokePaint.setColor(Theme.multAlpha(resolvedAccent, 0.88f * a));
                canvas.drawRoundRect(rect, radius, radius, strokePaint);
            }
        } else if (pillStyle == LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE && !LagramConfig.isMaterialExpressiveEnabled()) {
            fillPaint.setShader(null);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(Theme.multAlpha(isDark ? 0xFFFFFFFF : 0xFF000000, (isDark ? 0.10f : 0.07f) * a));
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
        } else if (pillStyle == LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE) {
            final float insetXY = dpf2(2.5f);
            final float l = rect.left + insetXY;
            final float t = rect.top + insetXY;
            final float rEdge = Math.max(l + 1f, rect.right - insetXY);
            final float bEdge = Math.max(t + 1f, rect.bottom - insetXY);
            final float pillR = (bEdge - t) * 0.5f;
            fillPaint.setShader(null);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(m3.secondaryContainer(isDark));
            fillPaint.setAlpha(Math.round(255f * a));
            canvas.drawRoundRect(l, t, rEdge, bEdge, pillR, pillR, fillPaint);
            fillPaint.setAlpha(255);
        } else if (pillStyle == LagramConfig.MAIN_TABS_PILL_CHIP) {
            fillPaint.setShader(null);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(material ? Theme.multAlpha(m3.secondaryContainer(isDark), a)
                    : Theme.multAlpha(resolvedAccent, (isDark ? 0.24f : 0.18f) * a));
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            if (pillGlass) {
                org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawCardRim(
                        canvas, rect, radius, radius, pillAccentTint ? resolvedAccent : 0, isDark, a * 0.72f);
            }
        } else {
            // MAIN_TABS_PILL_GLASS (and PearlV4 fallback lens)
            if (pillGlass && glassGradient != null) {
                fillPaint.setShader(glassGradient);
                fillPaint.setAlpha(Math.round(255f * a));
                canvas.drawRoundRect(rect, radius, radius, fillPaint);
                fillPaint.setShader(null);
                fillPaint.setAlpha(255);
            } else {
                fillPaint.setShader(null);
                final int baseColor = pillAccentTint ? resolvedAccent : (isDark ? Color.WHITE : neutralTextColor);
                final float baseAlpha = pillAccentTint ? (isDark ? 0.22f : 0.17f) : (isDark ? 0.14f : 0.09f);
                fillPaint.setColor(Theme.multAlpha(baseColor, baseAlpha * a));
                canvas.drawRoundRect(rect, radius, radius, fillPaint);
            }
            if (pillGlass) {
                org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawCardRim(
                        canvas, rect, radius, radius, pillAccentTint ? resolvedAccent : 0, isDark, a * 0.90f);
            } else if (strokePaint != null && !isTelegramDefault) {
                strokePaint.setShader(null);
                strokePaint.setStyle(Paint.Style.STROKE);
                strokePaint.setStrokeWidth(dpf2(1f));
                strokePaint.setColor(Theme.multAlpha(
                        pillAccentTint ? resolvedAccent : (isDark ? Color.WHITE : neutralTextColor),
                        (isDark ? 0.20f : 0.14f) * a));
                canvas.drawRoundRect(rect, radius, radius, strokePaint);
            }
        }
    }

    private LinearGradient getOrCreatePillGradient(float height, int topColor, int bottomColor) {
        if (cachedPillGradient == null
                || Math.abs(cachedPillGradHeight - height) > 0.5f
                || cachedPillGradTop != topColor
                || cachedPillGradBottom != bottomColor) {
            cachedPillGradHeight = height;
            cachedPillGradTop = topColor;
            cachedPillGradBottom = bottomColor;
            cachedPillGradient = new LinearGradient(0f, 0f, 0f, Math.max(1f, height), topColor, bottomColor, Shader.TileMode.CLAMP);
        }
        return cachedPillGradient;
    }

    private final RectF tmpRectF = new RectF();

    private boolean hasGestureSelectedOverride;
    private float gestureSelectedOverride;

    public float getSelectionProgress() {
        return MathUtils.clamp(hasGestureSelectedOverride ? gestureSelectedOverride : isSelectedAnimator.getFloatValue(), 0f, 1f);
    }
    private boolean skipDrawSelector;

    public void setGestureSelectedOverride(float gestureSelectedOverride, boolean allow) {
        this.gestureSelectedOverride = gestureSelectedOverride;
        this.hasGestureSelectedOverride = allow;
        if (lagramCustomStyle) applyColors();
        invalidate();
    }

    /** Hands off smoothly from a live finger/pager override into the tab's spring animator. */
    public void releaseGestureSelectedOverride() {
        if (!hasGestureSelectedOverride) {
            return;
        }
        final float start = MathUtils.clamp(gestureSelectedOverride, 0f, 1f);
        final boolean target = isSelectedAnimator.getValue();
        final float end = target ? 1f : 0f;
        hasGestureSelectedOverride = false;
        if (Math.abs(end - start) > 0.001f) {
            final boolean allowAnim = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.getAnimationScale(getContext()) > 0.01f;
            if (allowAnim) {
                isSelectedAnimator.setDuration(Math.max(16L, org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.scaleDuration(
                        org.telegram.ui.Components.blur3.drawable.LagramMotion.MICRO_DURATION_MS, getContext())));
            }
            // Flip silently before setValue(target, allowAnim) so BoolAnimator doesn't skip same-state spring settle.
            isSelectedAnimator.forceValue(!target, start);
            isSelectedAnimator.setValue(target, allowAnim);
            if (lagramCustomStyle) applyColors();
            invalidate();
        } else {
            isSelectedAnimator.forceValue(target, end);
            if (lagramCustomStyle) applyColors();
            invalidate();
        }
    }

    public void setSkipDrawSelector(boolean skipDrawSelector) {
        if (this.skipDrawSelector != skipDrawSelector) {
            this.skipDrawSelector = skipDrawSelector;
            invalidate();
        }
    }

    private void updateSegmentedEdgeFlags() {
        if (!(getParent() instanceof android.view.ViewGroup)) {
            return;
        }
        final android.view.ViewGroup p = (android.view.ViewGroup) getParent();
        final int childCount = p.getChildCount();
        int firstIdx = -1, lastIdx = -1, selfIdx = -1;
        for (int i = 0; i < childCount; i++) {
            final View c = p.getChildAt(i);
            if (c.getVisibility() == VISIBLE) {
                if (firstIdx == -1) firstIdx = i;
                lastIdx = i;
            }
            if (c == this) selfIdx = i;
        }
        m3CachedIsFirst = (selfIdx != -1 && selfIdx == firstIdx);
        m3CachedIsLast = (selfIdx != -1 && selfIdx == lastIdx);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        final float viewWidth = hasVisualWidth ? visualWidth : getWidth();
        final float selectedFactor = hasGestureSelectedOverride ? gestureSelectedOverride : isSelectedAnimator.getFloatValue();
        final float clampedSel = Math.max(0f, Math.min(1f, selectedFactor));
        if (lagramSettingsAvatarMode) {
            syncSettingsAvatarVisibility(clampedSel);
        }
        final boolean isLagramCustomDock = lagramCustomStyle && LagramBottomBarStyle.isCustomDockActive();
        final boolean isM3Connected = !isLagramCustomDock && lagramCustomStyle
                && lagramPillStyle == LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE
                && LagramConfig.usesConnectedPearlTabs(lagramPillStyle, lagramLabelMode);
        if (isLagramCustomDock) {
            final boolean isDark = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            final LagramBottomBarStyle.Palette pal = LagramBottomBarStyle.resolvePalette(
                    LagramConfig.mainTabsDockStyle, LagramConfig.mainTabsDockPalette, colorSelected, isDark);
            final float tabAlpha = MathUtils.clamp(attachScale, 0f, 1f);
            if (LagramConfig.isPearlV4DefaultStyle()) {
                boolean segmented = LagramBottomBarStyle.isSegmentedSquircle();
                if (segmented) {
                    updateSegmentedEdgeFlags();
                    final boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                    float gapX = dp(LagramConfig.mainTabsItemGapDp) * .5f;
                    float gapY = dpf2(0f);
                    tmpRectF.set(gapX, gapY, Math.max(gapX + 1f, viewWidth - gapX), Math.max(gapY + 1f, getHeight() - gapY));
                    org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawConnected(
                            canvas, this, tmpRectF, PearlAmbient.resolve(resourcesProvider, isDark), clampedSel, tabAlpha,
                            rtl ? m3CachedIsLast : m3CachedIsFirst, rtl ? m3CachedIsFirst : m3CachedIsLast,
                            Math.max(1, dp(LagramConfig.mainTabsInnerCornerDp)));
                } else if (!skipDrawSelector && clampedSel > 0f) {
                    float gapX = dpf2(3.5f);
                    float gapY = dpf2(3.5f);
                    tmpRectF.set(gapX, gapY, Math.max(gapX + 1f, viewWidth - gapX), Math.max(gapY + 1f, getHeight() - gapY));
                    org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawPill(
                            canvas, this, tmpRectF, PearlAmbient.resolve(resourcesProvider, isDark),
                            1f, tabAlpha * clampedSel, 0);
                }
            } else if (LagramBottomBarStyle.isSegmentedSquircle()) {
                updateSegmentedEdgeFlags();
                final boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                final boolean isFirst = rtl ? m3CachedIsLast : m3CachedIsFirst;
                final boolean isLast = rtl ? m3CachedIsFirst : m3CachedIsLast;
                final float gapX = dp(LagramConfig.mainTabsItemGapDp) * 0.5f;
                final float gapY = dpf2(0f);
                tmpRectF.set(gapX, gapY, Math.max(gapX + 1f, viewWidth - gapX), Math.max(gapY + 1f, getHeight() - gapY));
                LagramBottomBarStyle.drawSegmentedTabBackground(
                        canvas, tmpRectF, isFirst, isLast, clampedSel, pal,
                        lagramPillFillPaint, lagramPillStrokePaint, m3ConnectedPath, m3ConnectedRadii
                );
            } else if (clampedSel > 0.01f && !skipDrawSelector) {
                final float gapX = dpf2(3.5f);
                final float gapY = dpf2(3.5f);
                tmpRectF.set(gapX, gapY, Math.max(gapX + 1f, viewWidth - gapX), Math.max(gapY + 1f, getHeight() - gapY));
                final float pillR = tmpRectF.height() * 0.5f;
                lagramPillFillPaint.setShader(null);
                lagramPillFillPaint.setStyle(Paint.Style.FILL);
                lagramPillFillPaint.setColor(pal.pillActiveBg);
                lagramPillFillPaint.setAlpha(Math.round(Color.alpha(pal.pillActiveBg) * clampedSel * tabAlpha));
                canvas.drawRoundRect(tmpRectF, pillR, pillR, lagramPillFillPaint);
                lagramPillFillPaint.setAlpha(255);
            }
        } else if (isM3Connected && !skipDrawSelector) {
            final boolean isDark = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            if (LagramConfig.isPearlV4DefaultStyle()) {
                float gap = dpf2(LagramConfig.mainTabsItemGapDp * .5f);
                float gapY = dpf2(0f);
                tmpRectF.set(gap, gapY, Math.max(gap + 1f, viewWidth - gap), Math.max(gapY + 1f, getHeight() - gapY));
                org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawConnected(
                        canvas, this, tmpRectF, resourcesProvider, isDark, clampedSel, attachScale,
                        pearlLeft, pearlRight, dpf2(LagramConfig.mainTabsInnerCornerDp));
            } else if (clampedSel > 0.01f) {
                // Animate only the indicator, never the hit targets or neighboring labels.
                final float gapX = dpf2(2.5f) + Math.min(viewWidth * 0.2f, dpf2(14f)) * (1f - selectedFactor);
                final float gapY = dpf2(2.5f);
                tmpRectF.set(gapX, gapY, Math.max(gapX + 1f, viewWidth - gapX), Math.max(gapY + 1f, getHeight() - gapY));
                lagramPillFillPaint.setShader(null);
                final float tabAttachAlpha = MathUtils.clamp(attachScale, 0f, 1f) * clampedSel;
                final float pillR = tmpRectF.height() * 0.5f;
                lagramPillFillPaint.setStyle(Paint.Style.FILL);
                lagramPillFillPaint.setColor(m3.secondaryContainer(isDark));
                lagramPillFillPaint.setAlpha(Math.round(255f * tabAttachAlpha));
                canvas.drawRoundRect(tmpRectF, pillR, pillR, lagramPillFillPaint);
                lagramPillFillPaint.setAlpha(255);
            }
        } else if (clampedSel > 0f && !skipDrawSelector) {
            final float alpha = AnimatorUtils.DECELERATE_INTERPOLATOR.getInterpolation(clampedSel);
            final float pillInset = lagramCustomStyle ? dpf2(LagramConfig.mainTabsItemGapDp * .5f) : 0f;
            tmpRectF.set(pillInset, pillInset, Math.max(pillInset + 1f, viewWidth - pillInset), Math.max(pillInset + 1f, getHeight() - pillInset));
            if (lagramCustomStyle) {
                float vertical = Math.max(0, (getHeight() - dp(LagramConfig.carbonTabHeight)) * .5f);
                tmpRectF.top = vertical;
                tmpRectF.bottom = getHeight() - vertical;
            }
            final float r = Math.min(tmpRectF.width(), tmpRectF.height()) / 2f;
            final float s = lerp(0.82f, 1f, selectedFactor) * MathUtils.clamp(attachScale, 0, 1);
            canvas.save();
            canvas.scale(s, s, tmpRectF.centerX(), tmpRectF.centerY());
            if (lagramCustomStyle) {
                final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                final int neutralText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
                LinearGradient grad = null;
                if (lagramPillStyle == LagramConfig.MAIN_TABS_PILL_GLASS && lagramPillGlass) {
                    int topC = lagramPillAccentTint
                            ? Theme.multAlpha(colorSelected, isDark ? 0.27f : 0.22f)
                            : Theme.multAlpha(isDark ? Color.WHITE : neutralText, isDark ? 0.16f : 0.10f);
                    int botC = lagramPillAccentTint
                            ? Theme.multAlpha(colorSelected, isDark ? 0.14f : 0.11f)
                            : Theme.multAlpha(isDark ? Color.WHITE : neutralText, isDark ? 0.06f : 0.04f);
                    grad = getOrCreatePillGradient(tmpRectF.height(), topC, botC);
                }
                drawLagramSelectionPill(
                        canvas, tmpRectF, r, alpha,
                        lagramPillStyle, lagramPillGlass, lagramPillAccentTint,
                        colorSelected, neutralText, isDark,
                        lagramPillFillPaint, lagramPillStrokePaint, grad, this, resourcesProvider
                );
            } else {
                final boolean isDarkTab = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                if (LagramGraphite.enabled()) {
                    paintCounterBackground.setColor(Theme.multAlpha(LagramGraphite.accent(null), alpha));
                    canvas.drawRoundRect(tmpRectF, r, r, paintCounterBackground);
                } else if (LagramConfig.isMaterialExpressiveEnabled()) {
                    paintCounterBackground.setColor(Theme.multAlpha(colorSelected, 0.09f * alpha));
                    canvas.drawRoundRect(tmpRectF, r, r, paintCounterBackground);
                } else {
                    paintCounterBackground.setColor(Theme.multAlpha(isDarkTab ? 0xFFFFFFFF : 0xFF000000, (isDarkTab ? 0.10f : 0.07f) * alpha));
                    canvas.drawRoundRect(tmpRectF, r, r, paintCounterBackground);
                }
            }
            canvas.restore();
        }

        final float hasCounter = (usePremiumCounter ? 1f : isHasCounterAnimator.getFloatValue()) * attachScale;
        final boolean saveLayer = hasCounter > 0;
        if (saveLayer) {
            canvas.saveLayer(0, 0, viewWidth, getHeight(), null);
        }

        final boolean clipExpanding = lagramCustomStyle
                && lagramLabelMode == LagramConfig.MAIN_TABS_LABEL_ACTIVE_ONLY
                && (isSelectedAnimator.isAnimating() || (clampedSel > 0.01f && clampedSel < 0.99f));
        if (clipExpanding) {
            canvas.save();
            canvas.clipRect(0, 0, viewWidth, getHeight());
        }
        super.dispatchDraw(canvas);
        if (clipExpanding) {
            canvas.restore();
        }

        if (hasCounter > 0) {
            canvas.save();

            final float gap = dpf2(1.33f);
            final float height = dpf2(16);
            final float cx = (lagramCustomStyle && lastIconCenterX >= 0f) ? (lastIconCenterX + dpf2(9.5f)) : (viewWidth / 2f + dpf2(11));
            final float rawCy = (lagramCustomStyle && lastIconCenterY >= 0f) ? (lastIconCenterY - dpf2(7.5f)) : dpf2(10);
            final float cy = Math.max(height / 2f + gap, Math.min(getHeight() - height / 2f - gap, rawCy));
            final float width = Math.max(height, counter.getCurrentWidth() + dp(8));
            final float rOuter = dpf2(9.333f);
            final float rInner = dpf2(8f);
            tmpRectF.set(
                    cx - width / 2f - gap,
                    cy - height / 2f - gap,
                    cx + width / 2f + gap,
                    cy + height / 2f + gap
            );

            canvas.scale(hasCounter, hasCounter, cx, cy);
            canvas.drawRoundRect(tmpRectF, rOuter, rOuter, Theme.PAINT_CLEAR);
            tmpRectF.inset(gap, gap);

            if (usePremiumCounter) {
                if (premiumStarDrawable == null) {
                    premiumStarDrawable = getContext().getResources().getDrawable(R.drawable.star).mutate();
                }

                PremiumGradient.getInstance().updateMainGradientMatrix(0, 0, dp(96), dp(16), 0, 0);
                canvas.drawRoundRect(tmpRectF, rInner, rInner, PremiumGradient.getInstance().getMainGradientPaint());
                int x = (int)(cx - dpf2(7f));
                int y = (int)(cy - dpf2(7f));
                premiumStarDrawable.setBounds(x, y, x + dp(14), y + dp(14));
                premiumStarDrawable.draw(canvas);
            } else {
                final boolean isDarkM3 = resourcesProvider != null
                        ? resourcesProvider.isDark()
                        : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
                final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3Badge =
                        org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
                final boolean m3BadgeActive = lagramCustomStyle && LagramConfig.isMaterialExpressiveEnabled();
                final boolean invertSolidBadge = lagramCustomStyle
                        && lagramPillStyle == LagramConfig.MAIN_TABS_PILL_SOLID
                        && clampedSel > 0.5f;
                if (lagramCustomStyle && LagramBottomBarStyle.isCustomDockActive()) {
                    final LagramBottomBarStyle.Palette pal = LagramBottomBarStyle.resolvePalette(
                            LagramConfig.mainTabsDockStyle, LagramConfig.mainTabsDockPalette, colorSelected, isDarkM3);
                    final float errT = Math.max(0f, Math.min(1f, isHasCounterErrorAnimator.getFloatValue()));
                    paintCounterBackground.setColor(ColorUtils.blendARGB(pal.badgeBg, Theme.getColor(Theme.key_fill_RedNormal), errT));
                    counter.setTextColor(ColorUtils.blendARGB(pal.badgeInk, Color.WHITE, errT));
                } else if (m3BadgeActive) {
                    final int bg = invertSolidBadge ? m3Badge.onM3Accent(isDarkM3) : m3Badge.m3Accent(isDarkM3);
                    final int ink = invertSolidBadge ? m3Badge.m3Accent(isDarkM3) : m3Badge.onM3Accent(isDarkM3);
                    final float errT = Math.max(0f, Math.min(1f, isHasCounterErrorAnimator.getFloatValue()));
                    paintCounterBackground.setColor(ColorUtils.blendARGB(bg, m3Badge.error(isDarkM3), errT));
                    counter.setTextColor(ColorUtils.blendARGB(ink, m3Badge.onError(isDarkM3), errT));
                } else if (invertSolidBadge) {
                    paintCounterBackground.setColor(LagramGraphite.enabled() ? LagramGraphite.ink(isDarkM3) : m3Badge.onM3Accent(isDarkM3));
                    counter.setTextColor(LagramGraphite.enabled() ? LagramGraphite.surface(isDarkM3) : m3Badge.m3Accent(isDarkM3));
                } else {
                    paintCounterBackground.setColor(ColorUtils.blendARGB(Theme.getColor(Theme.key_telegram_color), Theme.getColor(Theme.key_fill_RedNormal), isHasCounterErrorAnimator.getFloatValue()));
                    counter.setTextColor(Color.WHITE);
                }
                canvas.drawRoundRect(tmpRectF, rInner, rInner, paintCounterBackground);
                counter.setBounds(tmpRectF);
                counter.draw(canvas);
            }
            canvas.restore();
        }

        if (saveLayer) {
            canvas.restore();
        }
    }

    private Drawable premiumStarDrawable;

    public void setCounter(String text, boolean isError, boolean animated) {
        counter.setText(text, animated);
        isHasCounterAnimator.setValue(!TextUtils.isEmpty(text), animated);
        isHasCounterErrorAnimator.setValue(isError, animated);
    }

    public void setPremiumBadge(boolean usePremiumBadge) {
        usePremiumCounter = usePremiumBadge;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        animate().cancel();
        setScaleX(1f);
        setScaleY(1f);
    }

    @Override
    public void setPressed(boolean pressed) {
        final boolean wasPressed = isPressed();
        super.setPressed(pressed);
        if (wasPressed != pressed && !LagramConfig.isTelegramDefaultStyle()) {
            org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.animateTabPress(this, pressed);
        }
    }

    public void setSelected(boolean selected, boolean animated) {
        final boolean wasSelected = isSelectedAnimator.getValue();
        final boolean allowAnim = animated
                && org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.getAnimationScale(getContext()) > 0.01f;
        if (allowAnim) {
            isSelectedAnimator.setDuration(Math.max(16L, org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.scaleDuration(org.telegram.ui.Components.blur3.drawable.LagramMotion.MICRO_DURATION_MS, getContext())));
        }
        isSelectedAnimator.setValue(selected, allowAnim);
        checkPlayAnimation(allowAnim);

        textView.setTypeface(selected ? AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD) : AndroidUtilities.bold());
        if (lagramCustomStyle) {
            applyColors();
            checkVisualWidth();
        }
        // setPressed handles the tap independently of indicator expansion.
    }

    public boolean isTabSelected() {
        return isSelectedAnimator.getValue();
    }

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == ANIMATOR_ID_IS_SELECTED) {
            applyColors();
            if (lagramCustomStyle && lagramLabelMode == LagramConfig.MAIN_TABS_LABEL_ACTIVE_ONLY) {
                checkVisualWidth();
            }
        }
        invalidate();
    }

    private boolean needUpdateBackupViewColor;

    private void applyColors() {
        final boolean isM3 = LagramConfig.isMaterialExpressiveEnabled();
        final float sel = Math.max(0f, Math.min(1f, hasGestureSelectedOverride ? gestureSelectedOverride : isSelectedAnimator.getFloatValue()));
        final int color;
        final int colorText;
        if (lagramCustomStyle && LagramBottomBarStyle.isCustomDockActive()) {
            final boolean isDark = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            final LagramBottomBarStyle.Palette pal = LagramBottomBarStyle.resolvePalette(
                    LagramConfig.mainTabsDockStyle, LagramConfig.mainTabsDockPalette, colorSelected, isDark);
            final int idleInk = LagramBottomBarStyle.isSegmentedSquircle() ? pal.segInactiveInk : pal.tabInactiveInk;
            final int activeInk = LagramBottomBarStyle.isSegmentedSquircle() ? pal.segActiveInk : pal.pillActiveInk;
            if (LagramConfig.isPearlV4DefaultStyle()) {
                PearlAmbient palette = PearlAmbient.resolve(resourcesProvider, isDark);
                color = LagramBottomBarStyle.isSegmentedSquircle() ? palette.pillInk(sel)
                        : (sel >= .5f ? palette.pillInk(sel) : idleInk);
            } else {
                color = ColorUtils.blendARGB(idleInk, activeInk, sel);
            }
            colorText = color;
        } else if (LagramGraphite.enabled() && lagramCustomStyle
                && lagramPillStyle != LagramConfig.MAIN_TABS_PILL_SOLID) {
            boolean dark = LagramGraphite.dark(resourcesProvider);
            int active = LagramGraphite.accent(resourcesProvider);
            if (lagramPillStyle != LagramConfig.MAIN_TABS_PILL_TEXT && lagramPillStyle != LagramConfig.MAIN_TABS_PILL_OUTLINE)
                active = LagramGraphite.onAccent(active);
            color = ColorUtils.blendARGB(LagramGraphite.secondary(dark), active, sel);
            colorText = color;
        } else if (lagramCustomStyle && LagramConfig.isPearlV4DefaultStyle()
                && lagramPillStyle != LagramConfig.MAIN_TABS_PILL_TEXT) {
            final boolean isDark = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            PearlAmbient palette = PearlAmbient.resolve(resourcesProvider, isDark);
            color = palette.pillInk(sel);
            colorText = color;
        } else if (isM3) {
            final boolean isDark = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            final boolean isM3Connected = lagramCustomStyle
                    && (lagramPillStyle == LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE
                    || lagramPillStyle == LagramConfig.MAIN_TABS_PILL_CHIP
                    || lagramPillStyle == LagramConfig.MAIN_TABS_PILL_GLASS);
            final boolean hasOpaqueFilledPill = lagramCustomStyle && (
                    lagramPillStyle == LagramConfig.MAIN_TABS_PILL_SOLID
                            || isM3Connected
            );
            final int idleColor = m3.onSurfaceVariant(isDark);
            final int activeInk = isM3Connected
                    ? m3.onSecondaryContainer(isDark)
                    : (hasOpaqueFilledPill ? m3.onM3Accent(isDark) : m3.m3Accent(isDark));
            color = ColorUtils.blendARGB(idleColor, activeInk, sel);
            colorText = ColorUtils.blendARGB(idleColor, activeInk, sel);
        } else if (lagramCustomStyle && lagramPillStyle == LagramConfig.MAIN_TABS_PILL_SOLID) {
            final boolean isDark = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            final int activeInk = LagramGraphite.enabled()
                    ? LagramGraphite.onAccent(LagramGraphite.accent(null))
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.onM3Accent(isDark);
            color = ColorUtils.blendARGB(colorDefault, activeInk, sel);
            colorText = ColorUtils.blendARGB(colorDefault, activeInk, sel);
        } else {
            color = ColorUtils.blendARGB(colorDefault, colorSelected, sel);
            colorText = ColorUtils.blendARGB(colorDefault, colorSelectedText, sel);
        }

        if (!hasAppliedIconColor || lastAppliedIconColor != color) {
            lastAppliedIconColor = color;
            hasAppliedIconColor = true;
            if (!hasCachedIconFilter || cachedIconFilterColor != color || cachedIconColorFilter == null) {
                cachedIconFilterColor = color;
                hasCachedIconFilter = true;
                cachedIconColorFilter = new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN);
            }
            if (backupImageView != null && needUpdateBackupViewColor) {
                backupImageView.setColorFilter(cachedIconColorFilter);
                backupImageView.invalidate();
            }
            imageView.setColorFilter(cachedIconColorFilter);
        }
        textView.setTextColor(colorText);
    }

    private int lastM3Accent, lastContainerInk;
    private int lastUiStyleMode = -1;

    @Override
    public void updateColors() {
        // every theme frame: applyColors allocates a color filter, so only when a color or UI style changed
        final boolean isDark = resourcesProvider != null
                ? resourcesProvider.isDark()
                : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
        final int curM3Accent = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.m3Accent(isDark);
        final int curUiStyleMode = LagramConfig.isPearlV4DefaultStyle() ? 1 : (LagramConfig.isMaterialExpressiveEnabled() ? 2 : 0);
        final int containerInk = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.onSecondaryContainer(isDark);
        if (lastUiStyleMode != curUiStyleMode || lastContainerInk != containerInk ||
            lastM3Accent != curM3Accent ||
            colorDefault != Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider) ||
            colorSelected != Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider) ||
            colorSelectedText != Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider)) {
            if (lastUiStyleMode == 2 && curUiStyleMode != 2) {
                animate().cancel();
                setScaleX(1f);
                setScaleY(1f);
                isSelectedAnimator.setValue(isSelectedAnimator.getValue(), false);
            }
            lastUiStyleMode = curUiStyleMode;
            lastM3Accent = curM3Accent;
            lastContainerInk = containerInk;
            updateColorsLottie();
        }
    }

    @Override
    public void addColorKeys(java.util.HashSet<Integer> colors) {
        colors.add(Theme.key_glass_tabUnselected);
        colors.add(Theme.key_glass_tabSelected);
        colors.add(Theme.key_glass_tabSelectedText);
    }

    public void updateColorsLottie() {
        colorDefault = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        colorSelected = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
        colorSelectedText = Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider);
        applyColors();
        invalidate();
    }


    private boolean lastIsSelected;
    private int lastIconAnimationRaw;
    private long lastBotIconId;
    /**
     * The attach strip's tabs (views that are rebound and re-attached): a state set without an animation shows its
     * final frame at once and never plays, also when the view is attached again.
     */
    private boolean iconJumpsWithoutAnimation;
    /** The icon rests at the final frame of the selected state {@code restingSelected} (see showIconStateNow). */
    private boolean iconAtRest;
    private boolean restingSelected;

    private void checkPlayAnimation(boolean animated) {
        final boolean isSelected = isSelectedAnimator.getValue();

        if (tabAnimationBot !=  null) {
            boolean animatedIcon = true;
            TLRPC.TL_attachMenuBotIcon icon = MediaDataController.getAnimatedAttachMenuBotIcon(tabAnimationBot, isSelected);
            if (icon == null) {
                icon = MediaDataController.getStaticAttachMenuBotIcon(tabAnimationBot);
                animatedIcon = false;
            }
            if (icon != null && icon.icon != null) {
                TLRPC.Document iconDoc = icon.icon;
                if (lastBotIconId != icon.icon.id) {
                    String filter = "24_24" + (animatedIcon && !animated || true ? "_lastframe" : "");
                    backupImageView.setImage(
                        ImageLocation.getForDocument(iconDoc), filter,
                        ImageLocation.getForDocument(iconDoc), filter,
                        animatedIcon ? null : DocumentObject.getSvgThumb(iconDoc, Theme.key_windowBackgroundGray, 1f),
                        tabAnimationBot
                    );
                    lastBotIconId = iconDoc.id;
                }
            } else {
                backupImageView.clearImage();
            }
            applyColors();
            return;
        }

        if (tabAnimation == null) {
            return;
        }

        if (tabAnimation.iconStatic != -1) {
            imageView.setImageResource(tabAnimation.iconStatic);
            applyColors();
            return;
        }

        if (!animated && iconJumpsWithoutAnimation) {
            showIconStateNow(isSelected);
            return;
        }
        iconAtRest = false;

        final int animationToSet = isSelected ?
            tabAnimation.iconToFilled : tabAnimation.iconToOutline;

        if (tabAnimation.endFrameMid != -1) {
            boolean update = lastIsSelected != isSelected;
            if (lastIconAnimationRaw != animationToSet) {
                lastIconAnimationRaw = animationToSet;
                imageView.setAnimation(animationToSet, 24, 24);
                update = true;
            }

            if (update) {
                final RLottieDrawable drawable = imageView.getAnimatedDrawable();
                if (drawable == null) {
                    return;
                }

                if (isSelected) {
                    drawable.setCustomEndFrame(tabAnimation.endFrameMid);
                    if (drawable.getCurrentFrame() >= tabAnimation.endFrameEnd - 2) {
                        drawable.setCurrentFrame(0, false);
                    }
                    if (drawable.getCurrentFrame() <= tabAnimation.endFrameMid) {
                        drawable.start();
                    } else {
                        drawable.setCurrentFrame(tabAnimation.endFrameMid);
                    }
                } else {
                    if (drawable.getCurrentFrame() >= tabAnimation.endFrameMid - 1) {
                        drawable.setCustomEndFrame(tabAnimation.endFrameEnd - 1);
                        drawable.start();
                    } else {
                        drawable.setCustomEndFrame(0);
                        drawable.setCurrentFrame(0);
                    }
                }
            }
            lastIsSelected = isSelected;
            return;
        }

        if (tabAnimation.iconToFilled != tabAnimation.iconToOutline) {
            if (lastIconAnimationRaw != animationToSet) {
                lastIconAnimationRaw = animationToSet;

                imageView.setAnimation(animationToSet, 24, 24);
                imageView.getAnimatedDrawable().setPlayInDirectionOfCustomEndFrame(false);
                if (animated) {
                    imageView.getAnimatedDrawable().setCurrentFrame(0);
                    imageView.playAnimation();
                } else {
                    imageView.getAnimatedDrawable().setProgress(0.99f);
                }
            }
            return;
        }

        if (imageView.getAnimatedDrawable() == null) {
            imageView.setAnimation(tabAnimation.iconToFilled, 24, 24);
        }

        final RLottieDrawable drawable = imageView.getAnimatedDrawable();
        if (drawable == null) {
            return;
        }

        if (lastIsSelected != isSelected) {
            lastIsSelected = isSelected;
            if (isSelected) {
                drawable.setPlayInDirectionOfCustomEndFrame(false);
                drawable.setCurrentFrame(0);
                drawable.setCustomEndFrame(drawable.getFramesCount());
            } else {
                drawable.setPlayInDirectionOfCustomEndFrame(true);
                drawable.setCurrentFrame(drawable.getFramesCount());
                drawable.setCustomEndFrame(0);
            }
            imageView.playAnimation();
        }
    }

    /**
     * The icon at the final frame of {@code selected}'s state, at once: a running animation stops, nothing plays (also
     * not when the view is attached again). Only the state shown decides the frame, never what the view showed before.
     */
    private void showIconStateNow(boolean selected) {
        final RLottieDrawable shown = imageView.getAnimatedDrawable();
        if (iconAtRest && restingSelected == selected && shown != null && !shown.isRunning()) {
            imageView.stopAnimation();
            return;
        }
        final int res = selected ? tabAnimation.iconToFilled : tabAnimation.iconToOutline;
        // a new drawable: no frame of an animation that ran on the old one can land after this
        imageView.clearAnimationDrawable();
        imageView.setAnimation(res, 24, 24);
        imageView.stopAnimation();
        final RLottieDrawable drawable = imageView.getAnimatedDrawable();
        if (drawable != null) {
            final int end = (int) (drawable.getFramesCount() * 0.99f);
            final int frame;
            if (tabAnimation.endFrameMid != -1) {
                frame = selected ? tabAnimation.endFrameMid : 0;
            } else if (tabAnimation.iconToFilled != tabAnimation.iconToOutline) {
                // each file ends at its state
                frame = end;
            } else {
                frame = selected ? end : 0;
            }
            drawable.setPlayInDirectionOfCustomEndFrame(false);
            drawable.setCustomEndFrame(frame);
            if (frame > 0) {
                drawable.setCurrentFrame(frame, false);
            }
        }
        lastIconAnimationRaw = res;
        lastIsSelected = selected;
        iconAtRest = true;
        restingSelected = selected;
        applyColors();
    }

    public static GlassTabView createMainTab(Context context, Theme.ResourcesProvider resourcesProvider, TabAnimation tabAnimation, @StringRes int stringRes) {
        GlassTabView tab = new GlassTabView(context);
        tab.resourcesProvider = resourcesProvider;
        tab.tabAnimation = tabAnimation;
        tab.textView.setText(LocaleController.getString(stringRes));
        tab.checkPlayAnimation(false);
        tab.imageView.setLayoutParams(LayoutHelper.createFrame(24, 24, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 4, 0, 0));
        tab.colorDefault = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        tab.colorSelected = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
        tab.colorSelectedText = Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider);
        tab.applyColors();
        return tab;
    }

    public static GlassTabView createAvatar(Context context, Theme.ResourcesProvider resourcesProvider, int currentAccount, @StringRes int stringRes) {
        GlassTabView tab = new GlassTabView(context);
        tab.resourcesProvider = resourcesProvider;
        tab.textView.setText(LocaleController.getString(stringRes));
        tab.imageView.setVisibility(GONE);

        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(UserConfig.getInstance(currentAccount).getClientUserId());
        AvatarDrawable avatarDrawable = new AvatarDrawable(user);

        BackupImageView backupImageView = new BackupImageView(context);
        backupImageView.setForUserOrChat(user, avatarDrawable);
        backupImageView.setRoundRadius(dp(11));
        tab.backupImageView = backupImageView;

        tab.addView(backupImageView, LayoutHelper.createFrame(22, 22, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 5, 0, 0));
        tab.colorDefault = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        tab.colorSelected = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
        tab.colorSelectedText = Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider);
        tab.applyColors();
        return tab;
    }

    public void setCarbonProfilePhoto(boolean photo) {
        if (backupImageView == null) return;
        backupImageView.setVisibility(photo ? VISIBLE : GONE);
        imageView.setVisibility(photo ? GONE : VISIBLE);
        if (!photo) imageView.setImageResource(R.drawable.msg_contact);
        hasAppliedIconColor = false;
        applyColors();
    }

    public void updateUserAvatar(int currentAccount) {
        if (backupImageView == null) {
            return;
        }
        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(UserConfig.getInstance(currentAccount).getClientUserId());
        if (avatarDrawable == null) {
            avatarDrawable = new AvatarDrawable();
        }
        avatarDrawable.setInfo(currentAccount, user);
        backupImageView.getImageReceiver().setCurrentAccount(currentAccount);
        backupImageView.setForUserOrChat(user, avatarDrawable);
    }

    public void setLagramSettingsAvatarMode(boolean enabled, int currentAccount) {
        lagramSettingsAvatarMode = enabled;
        if (enabled) {
            if (backupImageView == null) {
                BackupImageView biv = new BackupImageView(getContext());
                biv.setRoundRadius(dp(12));
                needUpdateBackupViewColor = false;
                backupImageView = biv;
                addView(biv, LayoutHelper.createFrame(24, 24, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 4, 0, 0));
            }
            if (backupImageView.getVisibility() != VISIBLE) {
                backupImageView.setVisibility(VISIBLE);
            }
            updateUserAvatar(currentAccount);
            syncSettingsAvatarVisibility(Math.max(0f, Math.min(1f, hasGestureSelectedOverride ? gestureSelectedOverride : isSelectedAnimator.getFloatValue())));
        } else if (backupImageView != null && imageView.getVisibility() == VISIBLE) {
            backupImageView.setVisibility(GONE);
            backupImageView.setAlpha(1f);
            imageView.setAlpha(1f);
        }
        invalidate();
    }

    private void syncSettingsAvatarVisibility(float sel) {
        if (!lagramSettingsAvatarMode || backupImageView == null) {
            return;
        }
        final float clamped = Math.max(0f, Math.min(1f, sel));
        backupImageView.setAlpha(clamped > 0.02f ? clamped : 0f);
        imageView.setAlpha(clamped > 0.02f ? (1f - clamped) : 1f);
        if (imageView.getWidth() > 0 && backupImageView.getWidth() > 0) {
            final float targetX = imageView.getX() + (imageView.getWidth() - backupImageView.getWidth()) * 0.5f;
            final float targetY = imageView.getY() + (imageView.getHeight() - backupImageView.getHeight()) * 0.5f;
            backupImageView.setTranslationX(targetX - backupImageView.getLeft());
            backupImageView.setTranslationY(targetY - backupImageView.getTop());
        } else {
            backupImageView.setTranslationX(imageView.getTranslationX());
            backupImageView.setTranslationY(imageView.getTranslationY());
        }
    }

    public static GlassTabView createAttachTab(Context context, Theme.ResourcesProvider resourcesProvider) {
        GlassTabView tab = new GlassTabView(context);
        tab.resourcesProvider = resourcesProvider;
        tab.iconJumpsWithoutAnimation = true;
        tab.selfMeasure = true;
        tab.textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        tab.textView.setPadding(dp(8), 0, dp(8), 0);
        tab.checkPlayAnimation(false);
        tab.imageView.setLayoutParams(LayoutHelper.createFrame(24, 24, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 4, 0, 0));
        tab.colorDefault = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        tab.colorSelected = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
        tab.colorSelectedText = Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider);
        tab.applyColors();
        return tab;
    }

    public static GlassTabView createAttachBotTab(Context context, Theme.ResourcesProvider resourcesProvider) {
        GlassTabView tab = new GlassTabView(context);
        tab.resourcesProvider = resourcesProvider;
        tab.selfMeasure = true;
        tab.textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        tab.textView.setPadding(dp(8), 0, dp(8), 0);
        tab.imageView.setVisibility(GONE);
        tab.checkPlayAnimation(false);
        tab.backupImageView = new BackupImageView(context);
        tab.addView(tab.backupImageView, LayoutHelper.createFrame(24, 24, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 4, 0, 0));
        tab.colorDefault = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        tab.colorSelected = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
        tab.colorSelectedText = Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider);
        tab.applyColors();
        return tab;
    }

    public BackupImageView getBackupImageView() {
        return backupImageView;
    }

    private boolean selfMeasure;
    private int additionalWidth;

    public void setAdditionalWidth(int additionalWidth) {
        this.additionalWidth = additionalWidth;
        this.selfMeasure = true;
    }

    public float measureAttachTabWidth() {
        final float textWidth = measureTextWidth();
        final float padding = lerp(dpf2(16), dp(8), MathUtils.clamp((textWidth - dp(40)) / dp(16), 0, 1));
        return Math.min(dp(84), (int) (textWidth + padding * 2));
    }

    public float attachScale = 1;
    public void setAttachScale(float scale) {
        textView.setScaleX(scale);
        textView.setScaleY(scale);
        float iconScale = scale * (lagramCustomStyle ? LagramConfig.carbonTabIcon / 24f : 1f);
        imageView.setScaleX(iconScale);
        imageView.setScaleY(iconScale);
        if (backupImageView != null) {
            backupImageView.setScaleX(scale);
            backupImageView.setScaleY(scale);
        }
        attachScale = scale;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (selfMeasure) {
            final int width = (int) (measureAttachTabWidth()) + additionalWidth;
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec);
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
        if (lagramCustomStyle && lagramLabelMode == LagramConfig.MAIN_TABS_LABEL_ACTIVE_ONLY) {
            int maxLabel = Math.max(0, getMeasuredWidth() - dp(Math.min(lagramDense ? 21 : 28, LagramConfig.carbonTabIcon) + 17));
            if (textView.getMeasuredWidth() > maxLabel)
                textView.measure(MeasureSpec.makeMeasureSpec(maxLabel, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(textView.getMeasuredHeight(), MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (lagramCustomStyle) {
            checkVisualWidth();
        }
    }

    @Override
    public float measureTextWidth() {
        if (textView.getVisibility() == GONE) {
            return 0f;
        }
        return defaultTextPaint.measureText(textView.getText().toString());
    }

    private TextPaint scaledTextPaint;

    @Override
    public float measureTextWidth(float textSizeDp) {
        if (textView.getVisibility() == GONE) {
            return 0f;
        }
        if (scaledTextPaint == null) {
            scaledTextPaint = new TextPaint(defaultTextPaint);
        }
        scaledTextPaint.setTextSize(dp(textSizeDp));
        return scaledTextPaint.measureText(textView.getText().toString());
    }

    @Override
    public void setTextSizeDp(float textSizeDp) {
        final float px = dp(textSizeDp);
        if (textView.getTextSize() != px) {
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, textSizeDp);
            defaultTextPaint.setTextSize(px);
        }
    }

    private enum TabAnimationType {
        LOTTIE,
        STATIC
    }

    public enum TabAnimation {
        CONTACTS(R.raw.tab_contacts),
        NEWS(R.raw.tab_news),
        CALLS(R.raw.tab_calls),
        CHATS(R.raw.tab_chats),
        SETTINGS(R.raw.tab_settings),
        SAVED(TabAnimationType.STATIC, R.drawable.msg_saved),
        LAGRAM(TabAnimationType.STATIC, R.drawable.msg_theme),

        CHECKLIST(R.raw.tab_checklist, R.raw.tab_checklist_reverse),
        COLORS(R.raw.tab_colors, R.raw.tab_colors_reverse),
        FILES(R.raw.tab_files, R.raw.tab_files_reverse),
        GALLERY(R.raw.tab_gallery, R.raw.tab_gallery_reverse),
        GIFT(R.raw.tab_gift, R.raw.tab_gift_reverse),
        LOCATION(R.raw.tab_location, R.raw.tab_location_reverse),
        STICKER(R.raw.tab_sticker, R.raw.tab_sticker_reverse),
        EMOJI(R.raw.tab_emoji, R.raw.tab_emoji_reverse),
        MODELS(R.raw.tab_models, R.raw.tab_models_reverse),
        MUSIC(R.raw.tab_music, R.raw.tab_music_reverse),
        POLL(R.raw.tab_poll, R.raw.tab_poll_reverse),
        SYMBOLS(R.raw.tab_symbols, R.raw.tab_symbols_reverse),
        REPLIES(R.raw.tab_reply, R.raw.tab_reply_reverse),
        WALLET(R.raw.tab_wallet, R.raw.tab_wallet_reverse),
        LINK(TabAnimationType.STATIC, R.drawable.tabs_link_24),
        ARTICLE(R.raw.tab_article, R.raw.tab_article_reverse),
        GRAM(R.raw.gram, R.raw.gram_reverse),

        BOOSTS(R.raw.boosts, 25, 49),
        MONETIZATION(R.raw.monetize, 19, 45),
        STORIES_SAVED(R.raw.msg_stories_saved, 20, 40),
        STORIES_ARCHIVE(R.raw.msg_stories_archive);

        public final @RawRes int iconToFilled;
        public final @RawRes int iconToOutline;
        public final @DrawableRes int iconStatic;
        public final int endFrameMid, endFrameEnd;

        TabAnimation(int iconRes, int endFrameMid, int endFrameEnd) {
            this.iconToFilled = iconRes;
            this.iconToOutline = iconRes;
            this.endFrameMid = endFrameMid;
            this.endFrameEnd = endFrameEnd;
            this.iconStatic = -1;
        }

        TabAnimation(TabAnimationType type, int icon) {
            if (type == TabAnimationType.LOTTIE) {
                this.iconToFilled = icon;
                this.iconToOutline = icon;
                this.iconStatic = -1;
            } else {
                this.iconStatic = icon;
                this.iconToFilled = -1;
                this.iconToOutline = -1;
            }
            this.endFrameMid = -1;
            this.endFrameEnd = -1;
        }

        TabAnimation(int iconRes) {
            this.iconToFilled = iconRes;
            this.iconToOutline = iconRes;
            this.endFrameMid = -1;
            this.endFrameEnd = -1;
            this.iconStatic = -1;
        }

        TabAnimation(int iconToFilled, int iconToOutline) {
            this.iconToFilled = iconToFilled;
            this.iconToOutline = iconToOutline;
            this.endFrameMid = -1;
            this.endFrameEnd = -1;
            this.iconStatic = -1;
        }
    }

    public void setTabAnimation(TabAnimation animation) {
        tabAnimation = animation;
        tabAnimationBot = null;
        lastIconAnimationRaw = 0;
        lastBotIconId = 0;
        iconAtRest = false;
        imageView.clearAnimationDrawable();
        checkPlayAnimation(false);
    }

    public void setText(CharSequence text) {
        textView.setText(text);
    }

    public void setLabelVisible(boolean visible) {
        final int targetVis = visible ? VISIBLE : GONE;
        if (textView.getVisibility() != targetVis) {
            textView.setVisibility(targetVis);
        }
        final float iconTy = visible ? 0f : dp(7.5f);
        if (imageView != null && imageView.getTranslationY() != iconTy) {
            imageView.setTranslationY(iconTy);
        }
        if (backupImageView != null && backupImageView.getTranslationY() != iconTy) {
            backupImageView.setTranslationY(iconTy);
        }
    }


    private AvatarDrawable avatarDrawable;

    public void setAttachBot(TLRPC.User user, TLRPC.TL_attachMenuBot bot, int currentAccount) {
        if (user == null || bot == null) {
            return;
        }
        tabAnimation = null;
        tabAnimationBot = bot;
        lastIconAnimationRaw = 0;
        lastBotIconId = 0;
        textView.setText(bot.short_name);

        backupImageView.setRoundRadius(0);
        backupImageView.setSize(dp(24), dp(24));
        backupImageView.setLayoutParams(LayoutHelper.createFrame(24, 24, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 4, 0, 0));
        needUpdateBackupViewColor = true;
        checkPlayAnimation(false);
        applyColors();
        invalidate();
    }

    public void setAttachBotUser(TLRPC.User user, int currentAccount) {
        if (user == null) {
            return;
        }
        tabAnimation = null;
        tabAnimationBot = null;
        lastIconAnimationRaw = 0;
        lastBotIconId = 0;

        textView.setText(ContactsController.formatName(user.first_name, user.last_name));
        if (avatarDrawable == null) {
            avatarDrawable = new AvatarDrawable();
        }
        avatarDrawable.setInfo(currentAccount, user);
        backupImageView.setForUserOrChat(user, avatarDrawable);
        backupImageView.setSize(-1, -1);
        backupImageView.setRoundRadius(dp(11.33f));
        backupImageView.setLayoutParams(LayoutHelper.createFrame(22, 22, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 5, 0, 0));
        backupImageView.setColorFilter(null);
        needUpdateBackupViewColor = false;
        invalidate();
    }

    public void onPreBind() {

    }
}