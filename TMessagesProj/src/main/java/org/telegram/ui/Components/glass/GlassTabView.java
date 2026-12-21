package org.telegram.ui.Components.glass;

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

    private final BoolAnimator isSelectedAnimator = new BoolAnimator(ANIMATOR_ID_IS_SELECTED, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 320);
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

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        checkVisualWidth();
    }

    private boolean lagramCustomStyle;
    private int lagramLabelMode = LagramConfig.MAIN_TABS_LABEL_ALWAYS;
    private int lagramPillStyle = LagramConfig.MAIN_TABS_PILL_GLASS;
    private boolean lagramPillGlass = true;
    private boolean lagramPillAccentTint = true;
    private boolean lagramDense;
    private float lastIconCenterX = -1f;
    private float lastIconCenterY = -1f;
    private int lastAppliedIconColor = 0;
    private boolean hasAppliedIconColor;
    private final Paint lagramPillFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lagramPillStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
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
                textView.setEllipsize(null);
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
            final float iconSize = dp(lagramDense ? 19 : 21);
            final float gap = dp(lagramDense ? 5 : 6.5f);
            final float textSizeDp = lagramDense ? 11.5f : 12.5f;
            final float textW = measureActiveHorizontalTextWidth(textSizeDp);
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
            final float textTx = targetTextLeft - dp(4) * (1f - sel);
            final float textH = textView.getMeasuredHeight() > 0 ? textView.getMeasuredHeight() : dp(15);
            final float textTy = centerY - (dpf2(28.33f) + textH / 2f);
            textView.setTranslationX(textTx);
            textView.setTranslationY(textTy);
            textView.setAlpha(MathUtils.clamp((sel - 0.15f) / 0.85f, 0f, 1f));
        } else {
            final float offset = (vw - getMeasuredWidth()) / 2f;
            imageView.setTranslationX(offset);
            imageView.setTranslationY(0f);
            if (backupImageView != null) {
                backupImageView.setTranslationX(offset);
                backupImageView.setTranslationY(0f);
            }
            textView.setTranslationX(offset);
            textView.setTranslationY(0f);
            textView.setAlpha(1f);
            lastIconCenterX = vw / 2f;
            lastIconCenterY = baseIconCenterY;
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
        if (alpha <= 0.001f || pillStyle == LagramConfig.MAIN_TABS_PILL_TEXT) {
            return;
        }
        if (!LagramConfig.pearlV4Enabled) {
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            fillPaint.setShader(null);
            fillPaint.setColor(m3.primaryContainer(isDark));
            fillPaint.setAlpha(Math.round(255f * alpha));
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            fillPaint.setAlpha(255);
            return;
        }
        strokePaint.setStyle(Paint.Style.STROKE);
        final float strokeW = dpf2(1.25f);
        strokePaint.setStrokeWidth(strokeW);

        if (pillStyle == LagramConfig.MAIN_TABS_PILL_GLASS) {
            if (pillGlass && glassGradient != null) {
                fillPaint.setShader(glassGradient);
                fillPaint.setAlpha(Math.round(255f * alpha));
                canvas.drawRoundRect(rect, radius, radius, fillPaint);
                fillPaint.setShader(null);
                fillPaint.setAlpha(255);

                int borderColor = pillAccentTint
                        ? Theme.multAlpha(accentColor, (isDark ? 0.42f : 0.34f) * alpha)
                        : Theme.multAlpha(isDark ? Color.WHITE : neutralTextColor, (isDark ? 0.28f : 0.18f) * alpha);
                strokePaint.setColor(borderColor);
                float halfS = strokeW / 2f;
                canvas.drawRoundRect(rect.left + halfS, rect.top + halfS, rect.right - halfS, rect.bottom - halfS,
                        Math.max(0f, radius - halfS), Math.max(0f, radius - halfS), strokePaint);
            } else {
                int flatColor = pillAccentTint
                        ? Theme.multAlpha(accentColor, 0.17f * alpha)
                        : Theme.multAlpha(isDark ? Color.WHITE : neutralTextColor, (isDark ? 0.11f : 0.08f) * alpha);
                fillPaint.setShader(null);
                fillPaint.setColor(flatColor);
                canvas.drawRoundRect(rect, radius, radius, fillPaint);
            }
        } else if (pillStyle == LagramConfig.MAIN_TABS_PILL_CHIP) {
            int chipColor = pillAccentTint
                    ? Theme.multAlpha(accentColor, 0.24f * alpha)
                    : Theme.multAlpha(isDark ? Color.WHITE : neutralTextColor, (isDark ? 0.12f : 0.09f) * alpha);
            fillPaint.setShader(null);
            fillPaint.setColor(chipColor);
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            if (pillGlass) {
                strokePaint.setColor(Theme.multAlpha(isDark ? Color.WHITE : neutralTextColor, (isDark ? 0.18f : 0.12f) * alpha));
                float halfS = strokeW / 2f;
                canvas.drawRoundRect(rect.left + halfS, rect.top + halfS, rect.right - halfS, rect.bottom - halfS,
                        Math.max(0f, radius - halfS), Math.max(0f, radius - halfS), strokePaint);
            }
        } else if (pillStyle == LagramConfig.MAIN_TABS_PILL_OUTLINE) {
            if (pillGlass) {
                int tintBg = pillAccentTint
                        ? Theme.multAlpha(accentColor, 0.12f * alpha)
                        : Theme.multAlpha(isDark ? Color.WHITE : neutralTextColor, (isDark ? 0.08f : 0.05f) * alpha);
                fillPaint.setShader(null);
                fillPaint.setColor(tintBg);
                canvas.drawRoundRect(rect, radius, radius, fillPaint);
            }
            int outlineColor = pillAccentTint
                    ? Theme.multAlpha(accentColor, alpha)
                    : Theme.multAlpha(isDark ? Color.WHITE : neutralTextColor, (isDark ? 0.34f : 0.26f) * alpha);
            strokePaint.setColor(outlineColor);
            float halfS = strokeW / 2f;
            canvas.drawRoundRect(rect.left + halfS, rect.top + halfS, rect.right - halfS, rect.bottom - halfS,
                    Math.max(0f, radius - halfS), Math.max(0f, radius - halfS), strokePaint);
        } else if (pillStyle == LagramConfig.MAIN_TABS_PILL_SOLID) {
            int solidColor = pillAccentTint
                    ? Theme.multAlpha(accentColor, alpha)
                    : Theme.multAlpha(neutralTextColor, alpha);
            fillPaint.setShader(null);
            fillPaint.setColor(solidColor);
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            if (pillGlass) {
                strokePaint.setColor(Theme.multAlpha(Color.WHITE, (isDark ? 0.28f : 0.38f) * alpha));
                float halfS = strokeW / 2f;
                canvas.drawRoundRect(rect.left + halfS, rect.top + halfS, rect.right - halfS, rect.bottom - halfS,
                        Math.max(0f, radius - halfS), Math.max(0f, radius - halfS), strokePaint);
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

    private static final RectF tmpRectF = new RectF();

    private boolean hasGestureSelectedOverride;
    private float gestureSelectedOverride;
    private boolean skipDrawSelector;

    public void setGestureSelectedOverride(float gestureSelectedOverride, boolean allow) {
        this.gestureSelectedOverride = gestureSelectedOverride;
        this.hasGestureSelectedOverride = allow;
        invalidate();
    }

    public void setSkipDrawSelector(boolean skipDrawSelector) {
        if (this.skipDrawSelector != skipDrawSelector) {
            this.skipDrawSelector = skipDrawSelector;
            invalidate();
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        final float viewWidth = hasVisualWidth ? visualWidth : getWidth();
        final float selectedFactor = hasGestureSelectedOverride ? gestureSelectedOverride : isSelectedAnimator.getFloatValue();
        if (selectedFactor > 0 && !skipDrawSelector) {
            final float alpha = AnimatorUtils.DECELERATE_INTERPOLATOR.getInterpolation(selectedFactor);
            tmpRectF.set(0, 0, viewWidth, getHeight());
            final float r = Math.min(tmpRectF.width(), tmpRectF.height()) / 2f;
            final float s = lerp(0.82f, 1f, selectedFactor) * MathUtils.clamp(attachScale, 0, 1);
            canvas.save();
            canvas.scale(s, s, tmpRectF.centerX(), tmpRectF.centerY());
            if (lagramCustomStyle) {
                final boolean isDark = Theme.isCurrentThemeDark();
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
                        lagramPillFillPaint, lagramPillStrokePaint, grad
                );
            } else {
                paintCounterBackground.setColor(Theme.multAlpha(colorSelected, 0.09f * alpha));
                canvas.drawRoundRect(tmpRectF, r, r, paintCounterBackground);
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
                && selectedFactor > 0.01f && selectedFactor < 0.99f;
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
            final float cx = (lagramCustomStyle && lastIconCenterX >= 0f) ? (lastIconCenterX + dpf2(9.5f)) : (viewWidth / 2f + dpf2(11));
            final float cy = (lagramCustomStyle && lastIconCenterY >= 0f) ? (lastIconCenterY - dpf2(7.5f)) : dpf2(10);
            final float height = dpf2(16);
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
                final boolean invertSolidBadge = lagramCustomStyle
                        && lagramPillStyle == LagramConfig.MAIN_TABS_PILL_SOLID
                        && selectedFactor > 0.5f;
                if (invertSolidBadge) {
                    int invBg = Theme.isCurrentThemeDark() ? 0xFF0B0E13 : 0xFFFFFFFF;
                    int invText = lagramPillAccentTint ? colorSelected : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
                    paintCounterBackground.setColor(invBg);
                    counter.setTextColor(invText);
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

    public void setSelected(boolean selected, boolean animated) {
        isSelectedAnimator.setValue(selected, animated);
        checkPlayAnimation(animated);

        textView.setTypeface(selected ? AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD) : AndroidUtilities.bold());
        if (lagramCustomStyle) {
            applyColors();
            checkVisualWidth();
        }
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
        int targetSelectedIcon = colorSelected;
        int targetSelectedText = colorSelectedText;
        if (lagramCustomStyle) {
            final int neutralText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            if (lagramPillStyle == LagramConfig.MAIN_TABS_PILL_SOLID) {
                int ink = lagramPillAccentTint ? Color.WHITE : (Theme.isCurrentThemeDark() ? 0xFF000000 : 0xFFFFFFFF);
                targetSelectedIcon = ink;
                targetSelectedText = ink;
            } else if (!lagramPillAccentTint) {
                targetSelectedIcon = neutralText;
                targetSelectedText = neutralText;
            }
        }
        final float sel = isSelectedAnimator.getFloatValue();
        final int color = ColorUtils.blendARGB(colorDefault, targetSelectedIcon, sel);
        final int colorText = ColorUtils.blendARGB(colorDefault, targetSelectedText, sel);

        if (!hasAppliedIconColor || lastAppliedIconColor != color) {
            lastAppliedIconColor = color;
            hasAppliedIconColor = true;
            final PorterDuffColorFilter filter = new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN);
            if (backupImageView != null && needUpdateBackupViewColor) {
                backupImageView.setColorFilter(filter);
                backupImageView.invalidate();
            }
            imageView.setColorFilter(filter);
        }
        textView.setTextColor(colorText);
    }

    @Override
    public void updateColors() {
        // every theme frame: applyColors allocates a color filter, so only when a color changed
        if (colorDefault != Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider) ||
            colorSelected != Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider) ||
            colorSelectedText != Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider)) {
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

    public void updateUserAvatar(int currentAccount) {
        if (backupImageView == null) {
            return;
        }
        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(UserConfig.getInstance(currentAccount).getClientUserId());
        AvatarDrawable avatarDrawable = new AvatarDrawable(user);
        backupImageView.setForUserOrChat(user, avatarDrawable);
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
        imageView.setScaleX(scale);
        imageView.setScaleY(scale);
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