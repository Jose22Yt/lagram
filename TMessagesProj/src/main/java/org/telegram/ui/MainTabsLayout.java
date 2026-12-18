package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import android.util.Log;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedLinearLayout;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.glass.GlassTabView;

import java.util.HashSet;
import java.util.Set;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.ListAnimator;
import me.vkryl.android.util.ClickHelper;

@SuppressLint("ViewConstructor")
/** The tab bar's glass pill floats over the content: a menu's item lifted out of the content passes under it. */
public class MainTabsLayout extends AnimatedLinearLayout implements ItemOptions.ScrimOccluder {

    @Override
    public void getScrimOcclusions(Utilities.Callback<Path> shapes) {
        if (getBackground() instanceof BlurredBackgroundDrawable) shapes.run(((BlurredBackgroundDrawable) getBackground()).getPath());
    }


    private final Theme.ResourcesProvider resourcesProvider;

    public MainTabsLayout(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
    }

    private static final float[] PASS_TEXT_SIZES_DP = {12f, 12f, 10f};
    private static final int[] PASS_PADDINGS_DP = {16, 8, 4};

    private int maxWidthPx;
    private boolean lagramCustomLayout;
    private int lagramLabelMode = LagramConfig.MAIN_TABS_LABEL_ALWAYS;
    private int lagramWidthMode = LagramConfig.MAIN_TABS_WIDTH_AUTO;
    private int lagramPillStyle = LagramConfig.MAIN_TABS_PILL_GLASS;
    private boolean lagramPillGlass = true;
    private boolean lagramPillAccentTint = true;
    private final Paint customSelectorStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF customSelectorRect = new RectF();
    private LinearGradient cachedSelectorGrad;
    private float cachedSelectorTop = -1f;
    private float cachedSelectorBottom = -1f;
    private int cachedSelectorTopC;
    private int cachedSelectorBotC;
    private static final long LAGRAM_TAB_LIQUID_DURATION_MS = 340L;
    private long lagramTabLiquidStartMs;
    private boolean lagramTabLiquidRunning;
    private float lagramTabLiquidProgress;
    private View lagramTabLiquidTargetView;
    private final RectF lagramTabFromRect = new RectF();
    private final RectF lagramTabToRect = new RectF();
    private final RectF lagramTabMorphRect = new RectF();
    private final RectF lagramTabAnchorRect = new RectF();
    private final Runnable lagramTabLiquidTicker = new Runnable() {
        @Override
        public void run() {
            if (!lagramTabLiquidRunning || !isAttachedToWindow()) {
                stopLagramTabLiquidTransition(false);
                return;
            }
            final long elapsed = android.os.SystemClock.uptimeMillis() - lagramTabLiquidStartMs;
            if (elapsed >= LAGRAM_TAB_LIQUID_DURATION_MS) {
                stopLagramTabLiquidTransition(true);
                return;
            }
            lagramTabLiquidProgress = Math.max(0.01f, Math.min(0.99f, elapsed / (float) LAGRAM_TAB_LIQUID_DURATION_MS));
            invalidate();
            postOnAnimation(this);
        }
    };
    private void setTabChildrenSkipSelector(boolean skip) {
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child instanceof GlassTabView) {
                ((GlassTabView) child).setSkipDrawSelector(skip);
            }
        }
    }
    private void stopLagramTabLiquidTransition(boolean restoreChildren) {
        removeCallbacks(lagramTabLiquidTicker);
        lagramTabLiquidRunning = false;
        lagramTabLiquidProgress = 0f;
        lagramTabLiquidTargetView = null;
        if (restoreChildren && !drawCustomSelector && !isInLongPress) {
            setTabChildrenSkipSelector(false);
        }
        invalidate();
    }
    public void startLagramTabLiquidTransition(@Nullable View fromTab, @Nullable View toTab) {
        if (fromTab == null || toTab == null || fromTab == toTab || drawCustomSelector || isInLongPress
                || !isAttachedToWindow() || getWidth() <= 0 || getHeight() <= 0
                || fromTab.getWidth() <= 0 || toTab.getWidth() <= 0) {
            return;
        }
        final float top = getPaddingTop();
        final float bottom = getHeight() - getPaddingBottom();
        if (bottom <= top + dp(8)) {
            return;
        }
        if (lagramTabLiquidRunning && !lagramTabMorphRect.isEmpty()) {
            lagramTabFromRect.set(lagramTabMorphRect);
        } else {
            final float fl = fromTab.getLeft() + fromTab.getTranslationX();
            lagramTabFromRect.set(fl, top, fl + fromTab.getWidth(), bottom);
        }
        final float tl = toTab.getLeft() + toTab.getTranslationX();
        lagramTabToRect.set(tl, top, tl + toTab.getWidth(), bottom);
        lagramTabLiquidTargetView = toTab;
        removeCallbacks(lagramTabLiquidTicker);
        lagramTabLiquidStartMs = android.os.SystemClock.uptimeMillis();
        lagramTabLiquidRunning = true;
        lagramTabLiquidProgress = 0.01f;
        setTabChildrenSkipSelector(true);
        invalidate();
        postOnAnimation(lagramTabLiquidTicker);
    }
    @Override
    protected void onDetachedFromWindow() {
        stopLagramTabLiquidTransition(false);
        super.onDetachedFromWindow();
    }

    public void applyLagramConfig(int labelMode, int widthMode, int pillStyle, boolean pillGlass, boolean pillAccentTint) {
        boolean layoutChanged = !lagramCustomLayout || lagramLabelMode != labelMode || lagramWidthMode != widthMode;
        lagramCustomLayout = true;
        lagramLabelMode = labelMode;
        lagramWidthMode = widthMode;
        lagramPillStyle = pillStyle;
        lagramPillGlass = pillGlass;
        lagramPillAccentTint = pillAccentTint;
        if (layoutChanged) {
            requestLayout();
        }
        invalidate();
    }

    public static int getLagramMaxWidth(int visibleCount, boolean showLabels, int widthMode) {
        return getLagramMaxWidth(visibleCount, showLabels ? LagramConfig.MAIN_TABS_LABEL_ALWAYS : LagramConfig.MAIN_TABS_LABEL_ICONS_ONLY, widthMode);
    }

    public static int getLagramMaxWidth(int visibleCount, int labelMode, int widthMode) {
        final int maxWidthDp;
        if (widthMode == LagramConfig.MAIN_TABS_WIDTH_WIDE) {
            maxWidthDp = 368;
        } else if (labelMode == LagramConfig.MAIN_TABS_LABEL_ACTIVE_ONLY) {
            if (visibleCount >= 5) {
                maxWidthDp = 368;
            } else if (widthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
                maxWidthDp = Math.min(312, Math.max(180, 112 + Math.max(0, visibleCount - 1) * 42));
            } else {
                maxWidthDp = Math.min(344, Math.max(204, 120 + Math.max(0, visibleCount - 1) * 50));
            }
        } else if (labelMode == LagramConfig.MAIN_TABS_LABEL_ICONS_ONLY) {
            if (visibleCount >= 6) {
                maxWidthDp = 368;
            } else if (widthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
                maxWidthDp = Math.min(296, Math.max(156, visibleCount * 48));
            } else {
                maxWidthDp = Math.min(336, Math.max(176, visibleCount * 58));
            }
        } else {
            if (visibleCount >= 5) {
                maxWidthDp = 368;
            } else if (widthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
                maxWidthDp = Math.min(288, Math.max(168, visibleCount * 68));
            } else {
                maxWidthDp = Math.min(344, Math.max(180, visibleCount * 82));
            }
        }
        return dp(maxWidthDp + DialogsActivity.MAIN_TABS_MARGIN * 2);
    }

    public void setMaxWidth(int maxWidthPx) {
        if (this.maxWidthPx != maxWidthPx) {
            this.maxWidthPx = maxWidthPx;
            requestLayout();
        }
    }

    private void ensureMeasureArrays(int childCount) {
        if (tabsTextWidth == null || tabsTextWidth.length < childCount) {
            tabsTextWidth = new float[childCount];
            tabsTextWidthWithMargin = new float[childCount];
            tabsWeight = new int[childCount];
            tabsLeftPos = new int[childCount];
            tabsWidth = new int[childCount];
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        final int height = MeasureSpec.getSize(heightMeasureSpec);
        final int tabHeight = height - getPaddingTop() - getPaddingBottom();

        if (maxWidthPx > 0 && width > maxWidthPx) {
            width = maxWidthPx;
        }

        final int maxTotalWidthForTabs = Math.max(0, width - getPaddingLeft() - getPaddingRight());

        if (lagramCustomLayout && lagramLabelMode == LagramConfig.MAIN_TABS_LABEL_ACTIVE_ONLY) {
            final int childCount = getChildCount();
            ensureMeasureArrays(childCount);
            int visCount = 0;
            int activeIdx = -1;
            for (int a = 0; a < childCount; a++) {
                View child = getChildAt(a);
                if (!isViewVisible(child)) {
                    tabsWidth[a] = 0;
                    continue;
                }
                if (child instanceof GlassTabView && ((GlassTabView) child).isTabSelected()) {
                    activeIdx = a;
                }
                visCount++;
            }
            visibleChildCount = visCount;
            if (visCount == 0) {
                setMeasuredDimension(getPaddingLeft() + getPaddingRight(), height);
                return;
            }
            final boolean dense = visCount >= 6;
            final boolean compact = lagramWidthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT;
            final float activeTextSizeDp = dense ? 11.5f : 12.5f;
            for (int a = 0; a < childCount; a++) {
                View child = getChildAt(a);
                if (child instanceof MainTabsLayout.Tab) {
                    ((MainTabsLayout.Tab) child).setTextSizeDp(activeTextSizeDp);
                }
            }

            final int inactiveCount = activeIdx >= 0 ? Math.max(0, visCount - 1) : visCount;
            int activeW = 0;
            if (activeIdx >= 0 && getChildAt(activeIdx) instanceof GlassTabView) {
                GlassTabView activeTab = (GlassTabView) getChildAt(activeIdx);
                float textW = activeTab.measureActiveHorizontalTextWidth(activeTextSizeDp);
                int iconPx = dp(dense ? 19 : 21);
                int gapPx = dp(dense ? 5 : 6.5f);
                int hPadPx = dp(dense ? 10 : (compact ? 11 : 13));
                activeW = (int) Math.ceil(hPadPx * 2 + iconPx + gapPx + textW);
                int maxActiveAllowed = Math.max(dp(64), maxTotalWidthForTabs - inactiveCount * dp(26));
                activeW = Math.min(activeW, maxActiveAllowed);
            }

            int inactiveSlotW = 0;
            if (inactiveCount > 0) {
                int remaining = Math.max(0, maxTotalWidthForTabs - activeW);
                if (lagramWidthMode == LagramConfig.MAIN_TABS_WIDTH_WIDE || visCount >= 5) {
                    inactiveSlotW = Math.max(dp(26), remaining / inactiveCount);
                } else if (compact) {
                    inactiveSlotW = Math.min(dp(38), remaining / inactiveCount);
                } else {
                    inactiveSlotW = Math.min(dp(44), remaining / inactiveCount);
                }
            } else if (activeIdx >= 0 && lagramWidthMode == LagramConfig.MAIN_TABS_WIDTH_WIDE) {
                activeW = maxTotalWidthForTabs;
            }

            int l = 0;
            for (int a = 0; a < childCount; a++) {
                if (!isViewVisible(getChildAt(a))) {
                    continue;
                }
                tabsWidth[a] = (a == activeIdx) ? activeW : inactiveSlotW;
                tabsLeftPos[a] = l;
                l += tabsWidth[a];
            }
            setMeasuredDimension(l + getPaddingLeft() + getPaddingRight(), height);
            for (int a = 0; a < childCount; a++) {
                final View child = getChildAt(a);
                child.measure(
                        MeasureSpec.makeMeasureSpec(tabsWidth[a], MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(tabHeight, MeasureSpec.EXACTLY));
            }
            calculateTotalSizesAfterMeasure();
            return;
        }

        if (lagramCustomLayout && lagramLabelMode == LagramConfig.MAIN_TABS_LABEL_ICONS_ONLY) {
            final int childCount = getChildCount();
            ensureMeasureArrays(childCount);
            int visCount = 0;
            for (int a = 0; a < childCount; a++) {
                if (isViewVisible(getChildAt(a))) {
                    visCount++;
                } else {
                    tabsWidth[a] = 0;
                }
            }
            visibleChildCount = visCount;
            if (visCount == 0) {
                setMeasuredDimension(getPaddingLeft() + getPaddingRight(), height);
                return;
            }
            final int maxPerSlot = maxTotalWidthForTabs / visCount;
            final int slotW;
            if (lagramWidthMode == LagramConfig.MAIN_TABS_WIDTH_WIDE || visCount >= 6) {
                slotW = maxPerSlot;
            } else if (lagramWidthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
                slotW = Math.min(dp(42), maxPerSlot);
            } else {
                slotW = Math.min(dp(50), maxPerSlot);
            }
            int l = 0;
            for (int a = 0; a < childCount; a++) {
                if (!isViewVisible(getChildAt(a))) {
                    continue;
                }
                tabsWidth[a] = slotW;
                tabsLeftPos[a] = l;
                l += slotW;
            }
            setMeasuredDimension(l + getPaddingLeft() + getPaddingRight(), height);
            for (int a = 0; a < childCount; a++) {
                final View child = getChildAt(a);
                child.measure(
                        MeasureSpec.makeMeasureSpec(tabsWidth[a], MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(tabHeight, MeasureSpec.EXACTLY));
            }
            calculateTotalSizesAfterMeasure();
            return;
        }

        final int minTotalWidthForTabs = Math.min(dp(320), maxTotalWidthForTabs);

        int chosenPass = PASS_TEXT_SIZES_DP.length - 1;
        float lastMeasuredTextSize = -1;
        for (int pass = 0; pass < PASS_TEXT_SIZES_DP.length; pass++) {
            if (PASS_TEXT_SIZES_DP[pass] != lastMeasuredTextSize) {
                measureTabTexts(PASS_TEXT_SIZES_DP[pass]);
                lastMeasuredTextSize = PASS_TEXT_SIZES_DP[pass];
            }
            final int padding = dp(PASS_PADDINGS_DP[pass]);
            float total = 0;
            for (int a = 0, N = getChildCount(); a < N; a++) {
                if (!isViewVisible(getChildAt(a))) continue;
                final float withMargin = tabsTextWidth[a] + padding * 2;
                total += withMargin;
            }
            final boolean fits = total <= maxTotalWidthForTabs;
            if (fits || pass == PASS_TEXT_SIZES_DP.length - 1) {
                chosenPass = pass;
                break;
            }
        }

        applyPassTextSize(chosenPass);

        final int tabPadding = dp(PASS_PADDINGS_DP[chosenPass]);
        final int maxTabTextWidthIfEq = (maxTotalWidthForTabs / Math.max(1, visibleChildCount)) - tabPadding * 2;

        float totalWidth = 0;
        int totalWeight = 0;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (!isViewVisible(child)) {
                tabsTextWidth[a] = tabsTextWidthWithMargin[a] = 0;
                tabsWeight[a] = 0;
                continue;
            }

            tabsTextWidthWithMargin[a] = tabsTextWidth[a] + tabPadding * 2;
            tabsWeight[a] = tabsTextWidthWithMargin[a] > (maxTabTextWidthIfEq + tabPadding * 2) ? 0 : 1;

            totalWidth += tabsTextWidthWithMargin[a];
            totalWeight += tabsWeight[a];
        }

        if (totalWeight == 0) {
            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsWeight[a] = isViewVisible(getChildAt(a)) ? 1 : 0;
            }
            totalWeight = visibleChildCount;
        }

        if (totalWidth > maxTotalWidthForTabs) {
            final float m = maxTotalWidthForTabs / totalWidth;
            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsTextWidthWithMargin[a] *= m;
            }
        } else if (totalWidth < minTotalWidthForTabs) {
            final float growW = minTotalWidthForTabs - totalWidth;
            final float growP = growW / totalWeight;

            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsTextWidthWithMargin[a] += growP * tabsWeight[a];
            }
        }

        int l = 0;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            if (!isViewVisible(getChildAt(a))) {
                continue;
            }

            tabsWidth[a] = Math.round(tabsTextWidthWithMargin[a]);
            tabsLeftPos[a] = l;
            l += tabsWidth[a];
        }
        setMeasuredDimension(l + getPaddingLeft() + getPaddingRight(), height);
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            child.measure(
                MeasureSpec.makeMeasureSpec(tabsWidth[a], MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(tabHeight, MeasureSpec.EXACTLY));
        }

        calculateTotalSizesAfterMeasure();
    }

    public interface Tab {
        float measureTextWidth();
        default float measureTextWidth(float textSizeDp) { return measureTextWidth(); }
        default void setTextSizeDp(float textSizeDp) {}
    }



    // fills tabsTextWidth[] and return visible child count;

    private float[] tabsTextWidth;
    private float[] tabsTextWidthWithMargin;
    private int[] tabsWeight;
    private int[] tabsWidth;

    private int[] tabsLeftPos;


    private int visibleChildCount;
    private int biggestTabTextWidth;

    private void measureTabTexts(float textSizeDp) {
        final int childCount = getChildCount();
        if (tabsTextWidth == null || tabsTextWidth.length < childCount) {
            tabsTextWidth = new float[childCount];
            tabsTextWidthWithMargin = new float[childCount];
            tabsWeight = new int[childCount];
            tabsLeftPos = new int[childCount];
            tabsWidth = new int[childCount];
        }

        float maxTabWidthF = 0;
        int index = 0;

        for (int a = 0; a < childCount; a++) {
            final View child = getChildAt(a);
            if (!isViewVisible(child)) {
                tabsTextWidth[a] = -1;
                continue;
            }

            final float tabWidth;
            if (child instanceof MainTabsLayout.Tab) {
                tabWidth = ((MainTabsLayout.Tab) child).measureTextWidth(textSizeDp);
            } else {
                tabWidth = 0;
            }

            tabsTextWidth[a] = tabWidth;
            maxTabWidthF = Math.max(maxTabWidthF, tabWidth);
            index++;
        }

        biggestTabTextWidth = (int) Math.ceil(maxTabWidthF);
        visibleChildCount = index;
    }

    private void applyPassTextSize(int pass) {
        final float textSizeDp = PASS_TEXT_SIZES_DP[pass];
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child instanceof MainTabsLayout.Tab) {
                ((MainTabsLayout.Tab) child).setTextSizeDp(textSizeDp);
            }
        }
    }

    @Override
    protected void setChildVisibilityFactor(View view, float factor) {
        final float s = lerp(0.7f, 1f, factor);
        view.setAlpha(factor);
        view.setScaleX(s);
        view.setScaleY(s);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        checkVisualWidth();
    }

    @Override
    protected void onItemsChanged() {
        super.onItemsChanged();
        checkVisualWidth();
    }

    private void checkVisualWidth() {
        for (int a = 0, N = getEntriesCount(); a < N; a++) {
            final ListAnimator.Entry<Holder> entry = getEntry(a);
            final float width = entry.getRectF().width();
            ((GlassTabView) entry.item.view).setVisualWidth(width);
        }
    }








    public void setTabSelected(View tab, boolean animated) {
        boolean changed = false;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child instanceof GlassTabView) {
                GlassTabView gtv = (GlassTabView) child;
                boolean target = (child == tab);
                if (gtv.isTabSelected() != target) {
                    changed = true;
                }
                gtv.setSelected(target, animated);
            }
        }
        if (changed && lagramCustomLayout && lagramLabelMode == LagramConfig.MAIN_TABS_LABEL_ACTIVE_ONLY) {
            requestLayout();
        }
    }

    private View findSelectedTab() {
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child.getVisibility() != View.VISIBLE || !isViewVisible(child)) {
                continue;
            }

            if (child instanceof GlassTabView) {
                if (((GlassTabView) child).isTabSelected()) {
                    return child;
                }
            }
        }
        return null;
    }

    private final Runnable restoreDrawSelector = () -> setSkipDrawSelector(false);

    private boolean drawCustomSelector;
    private void setSkipDrawSelector(boolean skipDrawSelector) {
        drawCustomSelector = skipDrawSelector;
        if (drawCustomSelector) {
            selectorPaint.setColor(Theme.multAlpha(Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider), 0.09f));
        }
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child.getVisibility() != View.VISIBLE || !isViewVisible(child)) {
                continue;
            }

            if (child instanceof GlassTabView) {
                ((GlassTabView) child).setSkipDrawSelector(skipDrawSelector);
            }
        }
        invalidate();
    }







    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (drawCustomSelector) {
            final float x = animatedLongSelectedViewCenterX + animatedLongSelectedViewOffsetX;
            final float sWidth = getInterpolatedWidthByX(x, this);
            final float sHeight = getHeight() - getPaddingTop() - getPaddingBottom();
            customSelectorRect.set(
                    x - sWidth / 2f, (getHeight() - sHeight) / 2f,
                    x + sWidth / 2f, (getHeight() + sHeight) / 2f
            );
            final float r = sHeight / 2f;
            if (lagramCustomLayout) {
                final boolean isDark = Theme.isCurrentThemeDark();
                final int accent = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
                final int neutralText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
                LinearGradient grad = null;
                if (lagramPillStyle == LagramConfig.MAIN_TABS_PILL_GLASS && lagramPillGlass) {
                    int topC = lagramPillAccentTint
                            ? Theme.multAlpha(accent, isDark ? 0.27f : 0.22f)
                            : Theme.multAlpha(isDark ? Color.WHITE : neutralText, isDark ? 0.16f : 0.10f);
                    int botC = lagramPillAccentTint
                            ? Theme.multAlpha(accent, isDark ? 0.14f : 0.11f)
                            : Theme.multAlpha(isDark ? Color.WHITE : neutralText, isDark ? 0.06f : 0.04f);
                    if (cachedSelectorGrad == null
                            || Math.abs(cachedSelectorTop - customSelectorRect.top) > 0.5f
                            || Math.abs(cachedSelectorBottom - customSelectorRect.bottom) > 0.5f
                            || cachedSelectorTopC != topC
                            || cachedSelectorBotC != botC) {
                        cachedSelectorTop = customSelectorRect.top;
                        cachedSelectorBottom = customSelectorRect.bottom;
                        cachedSelectorTopC = topC;
                        cachedSelectorBotC = botC;
                        cachedSelectorGrad = new LinearGradient(0f, customSelectorRect.top, 0f, customSelectorRect.bottom, topC, botC, Shader.TileMode.CLAMP);
                    }
                    grad = cachedSelectorGrad;
                }
                GlassTabView.drawLagramSelectionPill(
                        canvas, customSelectorRect, r, 1f,
                        lagramPillStyle, lagramPillGlass, lagramPillAccentTint,
                        accent, neutralText, isDark,
                        selectorPaint, customSelectorStrokePaint, grad
                );
            } else {
                canvas.drawRoundRect(customSelectorRect, r, r, selectorPaint);
            }
        } else if (lagramTabLiquidRunning && lagramTabLiquidProgress > 0.005f && lagramTabLiquidProgress < 0.995f) {
            final float top = getPaddingTop();
            final float bottom = getHeight() - getPaddingBottom();
            if (lagramTabLiquidTargetView != null && lagramTabLiquidTargetView.getParent() == this && lagramTabLiquidTargetView.getWidth() > 0) {
                final float tl = lagramTabLiquidTargetView.getLeft() + lagramTabLiquidTargetView.getTranslationX();
                lagramTabToRect.set(tl, top, tl + lagramTabLiquidTargetView.getWidth(), bottom);
            }
            if (!lagramTabFromRect.isEmpty() && !lagramTabToRect.isEmpty() && bottom > top + dp(8)) {
                final float p = lagramTabLiquidProgress;
                final float lead = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(p);
                final float trail = CubicBezierInterpolator.EASE_BOTH.getInterpolation(p);
                final boolean movingRight = lagramTabToRect.centerX() >= lagramTabFromRect.centerX();
                final float mLeft = lerp(lagramTabFromRect.left, lagramTabToRect.left, movingRight ? trail : lead);
                final float mRight = lerp(lagramTabFromRect.right, lagramTabToRect.right, movingRight ? lead : trail);
                final float squash = (float) Math.sin(Math.PI * p) * dp(1.5f);
                lagramTabMorphRect.set(mLeft, top + squash, Math.max(mLeft + dp(24), mRight), bottom - squash);
                final float r = lagramTabMorphRect.height() * 0.5f;
                final float blend = org.telegram.ui.Components.blur3.drawable.PearlV4.liquidCrossfade(p);
                if (blend > 0.005f) {
                    final RectF anchorSrc = p < 0.5f ? lagramTabFromRect : lagramTabToRect;
                    final float anchorScale = p < 0.5f ? (1f - 0.18f * (p * 2f)) : (0.82f + 0.18f * ((p - 0.5f) * 2f));
                    final float ahw = anchorSrc.width() * 0.5f * anchorScale;
                    final float ahh = anchorSrc.height() * 0.5f * anchorScale;
                    lagramTabAnchorRect.set(
                            anchorSrc.centerX() - ahw,
                            anchorSrc.centerY() - ahh,
                            anchorSrc.centerX() + ahw,
                            anchorSrc.centerY() + ahh
                    );
                    final boolean anchorLeft = lagramTabAnchorRect.centerX() < lagramTabMorphRect.centerX();
                    final float gapPx = anchorLeft
                            ? Math.max(0f, lagramTabMorphRect.left - lagramTabAnchorRect.right)
                            : Math.max(0f, lagramTabAnchorRect.left - lagramTabMorphRect.right);
                    final float kMeta = org.telegram.ui.Components.blur3.drawable.PearlV4.liquidNeckK(p, dp(22f), gapPx);
                    final boolean night = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                    org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawLiquidTripleBridge(
                            canvas,
                            anchorLeft ? lagramTabAnchorRect : null,
                            lagramTabMorphRect,
                            anchorLeft ? null : lagramTabAnchorRect,
                            r, kMeta, night, blend * 0.65f
                    );
                }
                if (lagramCustomLayout) {
                    final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                    final int accent = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
                    final int neutralText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
                    LinearGradient grad = null;
                    if (lagramPillStyle == LagramConfig.MAIN_TABS_PILL_GLASS && lagramPillGlass) {
                        int topC = lagramPillAccentTint
                                ? Theme.multAlpha(accent, isDark ? 0.27f : 0.22f)
                                : Theme.multAlpha(isDark ? Color.WHITE : neutralText, isDark ? 0.16f : 0.10f);
                        int botC = lagramPillAccentTint
                                ? Theme.multAlpha(accent, isDark ? 0.14f : 0.11f)
                                : Theme.multAlpha(isDark ? Color.WHITE : neutralText, isDark ? 0.06f : 0.04f);
                        if (cachedSelectorGrad == null
                                || Math.abs(cachedSelectorTop - lagramTabMorphRect.top) > 0.5f
                                || Math.abs(cachedSelectorBottom - lagramTabMorphRect.bottom) > 0.5f
                                || cachedSelectorTopC != topC
                                || cachedSelectorBotC != botC) {
                            cachedSelectorTop = lagramTabMorphRect.top;
                            cachedSelectorBottom = lagramTabMorphRect.bottom;
                            cachedSelectorTopC = topC;
                            cachedSelectorBotC = botC;
                            cachedSelectorGrad = new LinearGradient(0f, lagramTabMorphRect.top, 0f, lagramTabMorphRect.bottom, topC, botC, Shader.TileMode.CLAMP);
                        }
                        grad = cachedSelectorGrad;
                    }
                    GlassTabView.drawLagramSelectionPill(
                            canvas, lagramTabMorphRect, r, 1f,
                            lagramPillStyle, lagramPillGlass, lagramPillAccentTint,
                            accent, neutralText, isDark,
                            selectorPaint, customSelectorStrokePaint, grad
                    );
                } else {
                    selectorPaint.setColor(Theme.multAlpha(Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider), 0.12f));
                    canvas.drawRoundRect(lagramTabMorphRect, r, r, selectorPaint);
                }
            }
        }

        super.dispatchDraw(canvas);
    }


    final Paint selectorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final SpringAnimation scaleX = new SpringAnimation(this, DynamicAnimation.SCALE_X, 1f);
    final SpringAnimation scaleY = new SpringAnimation(this, DynamicAnimation.SCALE_Y, 1f);

    final SpringAnimation selectedTabPositionOffsetX = new SpringAnimation(this, new FloatPropertyCompat<MainTabsLayout>("selectedTabPositionOffsetX") {
        @Override
        public float getValue(MainTabsLayout object) {
            return object.animatedLongSelectedViewOffsetX;
        }

        @Override
        public void setValue(MainTabsLayout object, float value) {
            object.animatedLongSelectedViewOffsetX = value;
            object.invalidate();
        }
    });
    final SpringAnimation selectedTabPositionX = new SpringAnimation(this, new FloatPropertyCompat<MainTabsLayout>("selectedTabPositionX") {
        @Override
        public float getValue(MainTabsLayout object) {
            return object.animatedLongSelectedViewCenterX;
        }

        @Override
        public void setValue(MainTabsLayout object, float value) {
            object.animatedLongSelectedViewCenterX = value;
            object.invalidate();
        }
    });

    {
        selectedTabPositionOffsetX.setSpring(new SpringForce(1)
            .setStiffness(SpringForce.STIFFNESS_MEDIUM)
            .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY));
        scaleX.setSpring(new SpringForce(1f)
            .setStiffness(250)
            .setDampingRatio(0.25f));
        scaleY.setSpring(new SpringForce(1f)
            .setStiffness(250)
            .setDampingRatio(0.25f));
        selectedTabPositionX.setSpring(new SpringForce(1f)
            .setStiffness(SpringForce.STIFFNESS_MEDIUM)
            .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY));
    }

    private float animatedLongSelectedViewCenterX;
    private float animatedLongSelectedViewOffsetX;

    private boolean isInLongPress;
    private float lastLongSelectedViewCenterX;
    private float lastLongSelectedViewWidth;
    private View lastLongSelectedView;




    public static View findChildUnder(ViewGroup parent, float x, float y) {
        for (int i = parent.getChildCount() - 1; i >= 0; i--) {
            View child = parent.getChildAt(i);

            if (child.getVisibility() != View.VISIBLE || child.getWidth() <= 0) continue;

            if (x >= child.getLeft() && x <= child.getRight()
                    && y >= child.getTop() && y <= child.getBottom()) {
                return child;
            }
        }
        return null;
    }

    private void checkLongMove(float x_, float y, boolean start, boolean end) {
        final float x = clampXToChildrenCenters(x_, this);
        final View found = findNearestVisibleChildByX(x, this);
        if (start) {
            View selected = findSelectedTab();
            if (selected != null) {
                animatedLongSelectedViewCenterX = selected.getX() + selected.getWidth() / 2f;
                animatedLongSelectedViewOffsetX = animatedLongSelectedViewCenterX - x;
                selectedTabPositionOffsetX.animateToFinalPosition(0);
                if (selected != found && found != null) {
                    found.performClick();
                }
            }
            selectedTabPositionX.cancel();
        }

        if (!end) {
            animatedLongSelectedViewCenterX = x;
            invalidate();
        }

        if (found != null) {
            lastLongSelectedView = found;
            setTabSelected(found, true);

            if (end) {
                final float vw = found.getWidth();
                final float cx = found.getX() + vw / 2f;
                if (lastLongSelectedViewWidth != vw || lastLongSelectedViewCenterX != cx) {
                    selectedTabPositionX.animateToFinalPosition(cx);
                }
            }
        }
    }

    private final Set<View> tabsWithIgnoreClick = new HashSet<>();
    public void addTabToIgnoreClick(View v) {
        tabsWithIgnoreClick.add(v);
    }

    private final BoolAnimator animatorIsScaled = new BoolAnimator(0, (a, factor, c, g) -> {
        setScaleX(lerp(1, 1.019f, factor));
        setScaleY(lerp(1, 1.019f, factor));
    }, CubicBezierInterpolator.EASE_OUT_QUINT, 380);

    private final ClickHelper clickHelper = new ClickHelper(new ClickHelper.Delegate() {
        @Override
        public boolean needClickAt(View view, float x, float y) {
            lastLongSelectedView = null;
            final View found = findChildUnder(MainTabsLayout.this, x, y);
            return found != null && !tabsWithIgnoreClick.contains(found);
        }

        @Override
        public void onClickAt(View view, float x, float y) {
        }

        @Override
        public boolean needLongPress(float x, float y) {
            return true;
        }

        @Override
        public boolean needCancelTouchBySlopMove() {
            return false;
        }


        @Override
        public boolean onLongPressRequestedAt(View view, float x, float y) {
            stopLagramTabLiquidTransition(false);
            checkPivot(view, x, y);
            isInLongPress = true;
            AndroidUtilities.cancelRunOnUIThread(restoreDrawSelector);
            setSkipDrawSelector(true);
            checkLongMove(x, y, true, false);
            invalidate();
            longTouchStart();
            return true;
        }

        @Override
        public void onLongPressMove(View view, MotionEvent e, float x, float y, float startX, float startY) {
            checkPivot(view, x, y);
            checkLongMove(x, y, false, false);
            invalidate();
        }

        @Override
        public long getLongPressDuration() {
            return ClickHelper.Delegate.super.getLongPressDuration() * 750 / 1000;
        }

        @Override
        public void onLongPressFinish(View view, float x, float y) {
            checkPivot(view, x, y);
            checkLongMove(x, y, false, true);
            isInLongPress = false;
            AndroidUtilities.runOnUIThread(restoreDrawSelector, 450);
            if (lastLongSelectedView != null) {
                lastLongSelectedView.performClick();
            }
            lastLongSelectedView = null;
            invalidate();
            longTouchEnd();
        }

        @Override
        public void onLongPressCancelled(View view, float x, float y) {
            checkPivot(view, x, y);
            checkLongMove(x, y, false, true);
            isInLongPress = false;
            AndroidUtilities.runOnUIThread(restoreDrawSelector, 450);
            lastLongSelectedView = null;
            invalidate();
            longTouchEnd();
        }

        private void longTouchStart() {
            animatorIsScaled.setValue(true, true);

            /*
            if (!scaleX.isRunning()) {
                scaleX.setStartVelocity(-0.45f);
                scaleY.setStartVelocity(-0.45f);
            }
            scaleX.animateToFinalPosition(1.012f);
            scaleY.animateToFinalPosition(1.012f);
            */
        }

        private void longTouchEnd() {
            animatorIsScaled.setValue(false, true);

            /*
            if (!scaleX.isRunning()) {
                scaleX.setStartVelocity(0.25f);
                scaleY.setStartVelocity(0.25f);
            }
            scaleX.animateToFinalPosition(1f);
            scaleY.animateToFinalPosition(1f);
            */
        }
    });

    @Override
    public void setScaleY(float scaleY) {
        super.setScaleY(scaleY);
        checkLayerType();
    }

    @Override
    public void setScaleX(float scaleX) {
        super.setScaleX(scaleX);
        checkLayerType();
    }

    private void checkLayerType() {
        final int layerType = Math.abs(getScaleX() - 1f) < 0.0001f && Math.abs(getScaleY() - 1f) < 0.0001f ?
            View.LAYER_TYPE_NONE : View.LAYER_TYPE_HARDWARE;

        if (getLayerType() != layerType) {
            setLayerType(layerType, null);
            invalidate();
        }
    }


    private void checkPivot(View view, float x, float y) {
        float w = view.getWidth();
        float h = view.getHeight();

        if (w <= 0f || h <= 0f) {
            return;
        }

        float cx = w * 0.5f;
        float cy = h * 0.5f;

        float dx = x - cx;
        float dy = y - cy;

        float halfW = w * 0.5f;
        float halfH = h * 0.5f;

        float nx = dx / halfW;
        float ny = dy / halfH;

        float r = (float) Math.sqrt(nx * nx + ny * ny);

        float pivotX;
        float pivotY;

        if (r > 1e-4f) {
            float mappedR = 1.5f * r / (r + 0.5f);

            float scale = mappedR / r;
            pivotX = cx + dx * scale;
            pivotY = cy + dy * scale;
        } else {
            pivotX = cx;
            pivotY = cy;
        }

        pivotX = lerp(cx, pivotX, 1f);
        pivotY = lerp(cy, pivotY, 3f);

        view.setPivotX(pivotX);
        view.setPivotY(pivotY);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        AndroidUtilities.cancelRunOnUIThread(restoreDrawSelector);
        selectedTabPositionOffsetX.cancel();
        selectedTabPositionX.cancel();
        scaleX.cancel();
        scaleY.cancel();
        isInLongPress = false;
        lastLongSelectedView = null;
        if (drawCustomSelector) {
            setSkipDrawSelector(false);
        }
        if (getLayerType() != View.LAYER_TYPE_NONE) {
            setLayerType(View.LAYER_TYPE_NONE, null);
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        clickHelper.onTouchEvent(this, ev);
        return super.dispatchTouchEvent(ev);
    }


    private static float clampXToChildrenCenters(float x, ViewGroup parent) {
        if (parent == null || parent.getChildCount() == 0) {
            return x;
        }

        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        boolean found = false;

        for (int i = 0; i < parent.getChildCount(); i++) {
            View view = parent.getChildAt(i);
            if (view == null || view.getVisibility() != View.VISIBLE || view.getWidth() <= 0) {
                continue;
            }

            float centerX = view.getX() + view.getWidth() * 0.5f;

            if (centerX < min) min = centerX;
            if (centerX > max) max = centerX;

            found = true;
        }

        if (!found) {
            return x;
        }

        if (x < min) return min;
        if (x > max) return max;
        return x;
    }

    @Nullable
    private static View findNearestVisibleChildByX(float x, ViewGroup parent) {
        if (parent == null || parent.getChildCount() == 0) {
            return null;
        }

        View nearest = null;
        float nearestDistance = Float.MAX_VALUE;

        for (int i = 0; i < parent.getChildCount(); i++) {
            View view = parent.getChildAt(i);
            if (view == null || view.getVisibility() != View.VISIBLE || view.getWidth() <= 0) {
                continue;
            }

            float centerX = view.getX() + view.getWidth() * 0.5f;
            float distance = Math.abs(centerX - x);

            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = view;
            }
        }

        return nearest;
    }

    private static float getInterpolatedWidthByX(float x, ViewGroup parent) {
        if (parent == null || parent.getChildCount() == 0) {
            return 0f;
        }

        View left = null;
        View right = null;

        for (int i = 0; i < parent.getChildCount(); i++) {
            View view = parent.getChildAt(i);
            if (view == null || view.getVisibility() != View.VISIBLE || view.getWidth() <= 0) {
                continue;
            }

            float centerX = view.getX() + view.getWidth() * 0.5f;

            if (centerX <= x && (left == null || centerX > getCenterX(left))) {
                left = view;
            }

            if (centerX >= x && (right == null || centerX < getCenterX(right))) {
                right = view;
            }
        }

        if (left == null && right == null) {
            return 0f;
        }

        if (left == null) {
            return right.getWidth();
        }

        if (right == null) {
            return left.getWidth();
        }

        float leftX = getCenterX(left);
        float rightX = getCenterX(right);

        if (left == right || leftX == rightX) {
            return left.getWidth();
        }

        float ratio = (x - leftX) / (rightX - leftX);
        return lerp(left.getWidth(), right.getWidth(), ratio);
    }

    private static float getCenterX(View v) {
        return v.getX() + v.getWidth() * 0.5f;
    }
}
