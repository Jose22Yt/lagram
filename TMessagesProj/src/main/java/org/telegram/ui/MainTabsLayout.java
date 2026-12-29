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
        if (getBackground() instanceof BlurredBackgroundDrawable && !((BlurredBackgroundDrawable) getBackground()).isSegmentSource()) shapes.run(((BlurredBackgroundDrawable) getBackground()).getPath());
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
    private int appliedDock = -1;
    private boolean appliedConnected;
    private int appliedGapDp = -1;
    private int appliedSideMarginDp = -1;
    private int appliedInnerCornerDp = -1;
    private int lagramLabelMode = LagramConfig.MAIN_TABS_LABEL_ALWAYS;
    private int lagramWidthMode = LagramConfig.MAIN_TABS_WIDTH_AUTO;
    private int lagramPillStyle = LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE;
    private boolean lagramPillGlass = true;
    private boolean lagramPillAccentTint = true;
    private boolean lagramHasSearchOrb = false;
    private final Paint customSelectorStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF customSelectorRect = new RectF();
    private LinearGradient cachedSelectorGrad;
    private float cachedSelectorTop = -1f;
    private float cachedSelectorBottom = -1f;
    private int cachedSelectorTopC;
    private int cachedSelectorBotC;

    public static final int MIN_SAFE_SIDE_MARGIN_DP = 16;
    public static final int CONNECTED_BAR_HEIGHT_DP = 48;
    public static final int CONNECTED_BAR_PAD_TOP_DP = 8;
    public static final int CONNECTED_BAR_PAD_BOTTOM_DP = DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS
            - CONNECTED_BAR_PAD_TOP_DP - CONNECTED_BAR_HEIGHT_DP;

    /** Effective lateral margin for the bottom dock, never closer than 16dp to screen edges/corners. */
    public static int getConnectedOuterSideMarginDp() {
        return Math.max(MIN_SAFE_SIDE_MARGIN_DP, LagramConfig.homeChatMosaicSideMarginDp);
    }

    /** Horizontal padding inside tabsView so outer pill edges stay >= 16dp clear of screen edges/corners. */
    public static int getConnectedOuterPadXdp() {
        final int side = getConnectedOuterSideMarginDp();
        final float halfGap = LagramConfig.mainTabsItemGapDp * 0.5f;
        return Math.max(0, Math.round(side - halfGap));
    }

    public void applyLagramConfig(int labelMode, int widthMode, int pillStyle, boolean pillGlass, boolean pillAccentTint) {
        applyLagramConfig(labelMode, widthMode, pillStyle, pillGlass, pillAccentTint, false);
    }

    public void applyLagramConfig(int labelMode, int widthMode, int pillStyle, boolean pillGlass, boolean pillAccentTint, boolean hasSearchOrb) {
        final int curGapDp = LagramConfig.mainTabsItemGapDp;
        final int curSideDp = LagramConfig.homeChatMosaicSideMarginDp;
        final int curInnerDp = LagramConfig.mainTabsInnerCornerDp;
        boolean layoutChanged = !lagramCustomLayout
                || lagramLabelMode != labelMode
                || lagramWidthMode != widthMode
                || lagramPillStyle != pillStyle
                || appliedDock != LagramConfig.mainTabsDockStyle
                || appliedConnected != LagramConfig.usesConnectedPearlTabs(pillStyle, labelMode)
                || appliedGapDp != curGapDp
                || appliedSideMarginDp != curSideDp
                || appliedInnerCornerDp != curInnerDp
                || lagramHasSearchOrb != hasSearchOrb;
        if (layoutChanged && lagramCustomLayout) resetTabMotion();
        appliedDock = LagramConfig.mainTabsDockStyle;
        appliedConnected = LagramConfig.usesConnectedPearlTabs(pillStyle, labelMode);
        appliedGapDp = curGapDp;
        appliedSideMarginDp = curSideDp;
        appliedInnerCornerDp = curInnerDp;
        lagramCustomLayout = true;
        lagramLabelMode = labelMode;
        lagramWidthMode = widthMode;
        lagramPillStyle = pillStyle;
        lagramPillGlass = pillGlass;
        lagramPillAccentTint = pillAccentTint;
        lagramHasSearchOrb = hasSearchOrb;
        boolean referencePills = isM3ConnectedMorphEnabled();
        boolean segmentedSquircle = org.telegram.ui.Components.glass.LagramBottomBarStyle.isSegmentedSquircle();
        final int padL, padT, padR, padB;
        if (referencePills) {
            padL = padR = dp(getConnectedOuterPadXdp());
            padT = dp(CONNECTED_BAR_PAD_TOP_DP);
            padB = dp(CONNECTED_BAR_PAD_BOTTOM_DP);
        } else if (segmentedSquircle) {
            padL = padR = dp(getConnectedOuterPadXdp());
            padT = dp(CONNECTED_BAR_PAD_TOP_DP);
            padB = dp(CONNECTED_BAR_PAD_BOTTOM_DP);
        } else {
            padL = padT = padR = padB = dp(DialogsActivity.MAIN_TABS_MARGIN + 4);
        }
        if (getPaddingTop() != padT || getPaddingBottom() != padB || getPaddingLeft() != padL || getPaddingRight() != padR) {
            setPadding(padL, padT, padR, padB);
            layoutChanged = true;
        }
        if (layoutChanged) {
            requestLayout();
        }
        updateM3SpringTargets(false);
        invalidate();
    }

    public static int getLagramMaxWidth(int visibleCount, boolean showLabels, int widthMode) {
        return getLagramMaxWidth(visibleCount, showLabels ? LagramConfig.MAIN_TABS_LABEL_ALWAYS : LagramConfig.MAIN_TABS_LABEL_ICONS_ONLY, widthMode, false);
    }

    public static int getLagramMaxWidth(int visibleCount, int labelMode, int widthMode) {
        return getLagramMaxWidth(visibleCount, labelMode, widthMode, false);
    }

    public static int getLagramMaxWidth(int visibleCount, int labelMode, int widthMode, boolean hasSearchOrb) {
        final boolean connected = LagramConfig.usesConnectedPearlTabs(LagramConfig.mainTabsPillStyle, labelMode);
        final boolean compactDock = connected || org.telegram.ui.Components.glass.LagramBottomBarStyle.isSegmentedSquircle();
        final int sideAllowanceDp = compactDock
                ? (getConnectedOuterPadXdp() * 2)
                : (DialogsActivity.MAIN_TABS_MARGIN * 2);
        // Allow connected bar to align with chat cards across typical phones up to 420dp inner span.
        final int maxCapDp = hasSearchOrb ? (compactDock ? 360 : 304) : (compactDock ? 420 : 368);
        final int maxWidthDp;
        if (widthMode == LagramConfig.MAIN_TABS_WIDTH_WIDE) {
            maxWidthDp = maxCapDp;
        } else if (labelMode == LagramConfig.MAIN_TABS_LABEL_ACTIVE_ONLY) {
            if (visibleCount >= 5) {
                maxWidthDp = maxCapDp;
            } else if (widthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
                maxWidthDp = Math.min(hasSearchOrb ? 268 : 312, Math.max(168, (hasSearchOrb ? 102 : 112) + Math.max(0, visibleCount - 1) * (hasSearchOrb ? 38 : 42)));
            } else {
                maxWidthDp = Math.min(hasSearchOrb ? 296 : 344, Math.max(188, (hasSearchOrb ? 110 : 120) + Math.max(0, visibleCount - 1) * (hasSearchOrb ? 44 : 50)));
            }
        } else if (labelMode == LagramConfig.MAIN_TABS_LABEL_ICONS_ONLY) {
            if (visibleCount >= 6) {
                maxWidthDp = maxCapDp;
            } else if (widthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
                maxWidthDp = Math.min(hasSearchOrb ? 256 : 296, Math.max(144, visibleCount * (hasSearchOrb ? 44 : 48)));
            } else {
                maxWidthDp = Math.min(hasSearchOrb ? 288 : 336, Math.max(164, visibleCount * (hasSearchOrb ? 52 : 58)));
            }
        } else {
            if (visibleCount >= (connected ? 4 : 5)) {
                maxWidthDp = maxCapDp;
            } else if (widthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
                maxWidthDp = Math.min(hasSearchOrb ? 264 : 288, Math.max(156, visibleCount * (hasSearchOrb ? 60 : 68)));
            } else {
                maxWidthDp = Math.min(hasSearchOrb ? 296 : 344, Math.max(176, visibleCount * (hasSearchOrb ? 70 : 82)));
            }
        }
        return dp(maxWidthDp + sideAllowanceDp);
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
            final boolean dense = visCount >= 6 || (lagramHasSearchOrb && visCount >= 5);
            final boolean compact = lagramWidthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT;
            final float activeTextSizeDp = dense ? 11.2f : (lagramHasSearchOrb ? 12.0f : 12.5f);
            for (int a = 0; a < childCount; a++) {
                View child = getChildAt(a);
                if (child instanceof MainTabsLayout.Tab) {
                    ((MainTabsLayout.Tab) child).setTextSizeDp(activeTextSizeDp);
                }
            }

            final int inactiveCount = activeIdx >= 0 ? Math.max(0, visCount - 1) : visCount;
            final int minInactiveSlot = dp(dense ? 28 : 34);
            int activeW = 0;
            if (activeIdx >= 0 && getChildAt(activeIdx) instanceof GlassTabView) {
                GlassTabView activeTab = (GlassTabView) getChildAt(activeIdx);
                float textW = activeTab.measureActiveHorizontalTextWidth(activeTextSizeDp);
                int iconPx = dp(Math.min(dense ? 21 : 28, LagramConfig.carbonTabIcon));
                int gapPx = dp(dense ? 5 : 6.5f) + (LagramConfig.mainTabsShowBadge ? dp(7) : 0);
                int hPadPx = dp(dense ? 9 : (compact || lagramHasSearchOrb ? 10 : 13));
                activeW = (int) Math.ceil(hPadPx * 2 + iconPx + gapPx + textW);
                int maxActiveAllowed = Math.min(maxTotalWidthForTabs, Math.max(dp(60), maxTotalWidthForTabs - inactiveCount * minInactiveSlot));
                activeW = Math.min(activeW, maxActiveAllowed);
            }

            int inactiveSlotW = 0;
            if (inactiveCount > 0) {
                int remaining = Math.max(0, maxTotalWidthForTabs - activeW);
                if (lagramWidthMode == LagramConfig.MAIN_TABS_WIDTH_WIDE || visCount >= 5 || lagramHasSearchOrb) {
                    inactiveSlotW = remaining / inactiveCount;
                } else if (compact) {
                    inactiveSlotW = Math.min(dp(38), remaining / inactiveCount);
                } else {
                    inactiveSlotW = Math.min(dp(44), remaining / inactiveCount);
                }
            } else if (activeIdx >= 0 && (lagramWidthMode == LagramConfig.MAIN_TABS_WIDTH_WIDE || lagramHasSearchOrb)) {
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
            int visIdx = 0;
            final boolean fillAll = lagramWidthMode == LagramConfig.MAIN_TABS_WIDTH_WIDE || visCount >= 6;
            for (int a = 0; a < childCount; a++) {
                if (!isViewVisible(getChildAt(a))) {
                    continue;
                }
                visIdx++;
                int nextEdge = fillAll
                        ? Math.round(visIdx * (maxTotalWidthForTabs / (float) visCount))
                        : l + slotW;
                tabsWidth[a] = Math.max(0, nextEdge - l);
                tabsLeftPos[a] = l;
                l = nextEdge;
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

        if (lagramCustomLayout && (lagramHasSearchOrb || isM3ConnectedMorphEnabled()) && lagramLabelMode == LagramConfig.MAIN_TABS_LABEL_ALWAYS) {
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
            final boolean fillAll = lagramWidthMode == LagramConfig.MAIN_TABS_WIDTH_WIDE || visCount >= 4;
            final int slotW;
            if (fillAll) {
                slotW = maxPerSlot;
            } else if (lagramWidthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
                slotW = Math.min(dp(60), maxPerSlot);
            } else {
                slotW = Math.min(dp(72), maxPerSlot);
            }
            // Pick largest readable text size that fits uniformly inside equal slotW (supports 2..8+ tabs)
            final float[] eqSizes = {11.5f, 10.5f, 9.5f, 8.5f};
            float chosenSize = eqSizes[eqSizes.length - 1];
            final int innerAvail = Math.max(dp(18), slotW - dp(6));
            for (float sz : eqSizes) {
                measureTabTexts(sz);
                boolean allFit = true;
                for (int a = 0; a < childCount; a++) {
                    if (isViewVisible(getChildAt(a)) && tabsTextWidth[a] > innerAvail) {
                        allFit = false;
                        break;
                    }
                }
                if (allFit) {
                    chosenSize = sz;
                    break;
                }
            }
            for (int a = 0; a < childCount; a++) {
                View child = getChildAt(a);
                if (child instanceof MainTabsLayout.Tab) {
                    ((MainTabsLayout.Tab) child).setTextSizeDp(chosenSize);
                }
            }
            int l = 0;
            int visIdx = 0;
            for (int a = 0; a < childCount; a++) {
                if (!isViewVisible(getChildAt(a))) {
                    continue;
                }
                visIdx++;
                int nextEdge = fillAll
                        ? Math.round(visIdx * (maxTotalWidthForTabs / (float) visCount))
                        : l + slotW;
                tabsWidth[a] = Math.max(0, nextEdge - l);
                tabsLeftPos[a] = l;
                l = nextEdge;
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

    private org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.M3ESpring[] m3TabSprings;
    private float[] m3TargetWeights;
    private boolean m3SpringsInitialized;
    private boolean m3SpringRunning;
    private long m3LastFrameNs;
    private View m3LastHapticTab;

    private final Runnable m3SpringTick = new Runnable() {
        @Override
        public void run() {
            m3SpringRunning = false;
            if (!isAttachedToWindow() || !isM3ConnectedMorphEnabled()) {
                return;
            }
            final long nowNs = System.nanoTime();
            float dt = m3LastFrameNs > 0L ? (nowNs - m3LastFrameNs) * 1e-9f : (1f / 60f);
            m3LastFrameNs = nowNs;
            dt = Math.max(0.004f, Math.min(0.033f, dt));
            final float animScale = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.getAnimationScale(getContext());
            final boolean snap = animScale <= 0.01f;
            final float scaledDt = snap ? 0f : Math.min(0.08f, dt / animScale);

            final int N = getEntriesCount();
            ensureM3SpringArrays(N);
            boolean anyRunning = false;
            for (int a = 0; a < N; a++) {
                final float target = m3TargetWeights[a];
                if (snap) {
                    m3TabSprings[a].snapTo(target);
                } else {
                    m3TabSprings[a].step(target, scaledDt);
                    if (!m3TabSprings[a].isSettled()) {
                        anyRunning = true;
                    }
                }
            }
            applyM3ConnectedWidths();
            if (anyRunning) {
                m3SpringRunning = true;
                postOnAnimation(this);
            } else {
                m3LastFrameNs = 0L;
            }
        }
    };

    private boolean isM3ConnectedMorphEnabled() {
        return lagramCustomLayout && LagramConfig.usesConnectedPearlTabs(lagramPillStyle, lagramLabelMode);
    }

    private void ensureM3SpringArrays(int count) {
        if (count <= 0) {
            return;
        }
        if (m3TabSprings == null || m3TabSprings.length < count) {
            final int newLen = Math.max(count, 6);
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.M3ESpring[] next =
                    new org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.M3ESpring[newLen];
            final float[] nextTargets = new float[newLen];
            for (int i = 0; i < newLen; i++) {
                if (m3TabSprings != null && i < m3TabSprings.length && m3TabSprings[i] != null) {
                    next[i] = m3TabSprings[i];
                    nextTargets[i] = m3TargetWeights[i];
                } else {
                    next[i] = new org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.M3ESpring(520f, 0.78f);
                    next[i].snapTo(1f);
                    nextTargets[i] = 1f;
                }
            }
            m3TabSprings = next;
            m3TargetWeights = nextTargets;
        }
    }

    private float getConnectedActiveWeight(boolean allowLongPress) {
        final int n = Math.max(1, visibleChildCount > 0 ? visibleChildCount : getEntriesCount());
        if (n <= 1) return 1f;
        final float base = n >= 6 ? 1.06f : (n == 5 ? 1.10f : (n == 4 ? 1.12f : 1.16f));
        return (allowLongPress && isInLongPress) ? base + 0.06f : base;
    }

    void applyGestureWidths() {
        if (!isM3ConnectedMorphEnabled()) return;
        removeCallbacks(m3SpringTick);
        m3SpringRunning = false;
        int count = getEntriesCount();
        ensureM3SpringArrays(count);
        final float activeDelta = getConnectedActiveWeight(false) - 1f;
        for (int i = 0; i < count; i++) {
            View view = getEntry(i).item.view;
            float progress = view instanceof GlassTabView ? ((GlassTabView) view).getSelectionProgress() : 0f;
            float weight = 1f + activeDelta * progress;
            m3TargetWeights[i] = weight;
            m3TabSprings[i].snapTo(weight);
        }
        m3SpringsInitialized = true;
        applyM3ConnectedWidths();
        invalidate();
    }

    void updateM3SpringTargets(boolean animated) {
        final int N = getEntriesCount();
        if (!isM3ConnectedMorphEnabled() || N < 2) {
            if (m3SpringRunning) {
                removeCallbacks(m3SpringTick);
                m3SpringRunning = false;
            }
            if (N == 1) {
                final View v = getEntry(0).item.view;
                v.setTranslationX(0f);
                if (v instanceof GlassTabView) {
                    GlassTabView tab = (GlassTabView) v;
                    tab.setPearlEnds(true, true);
                    tab.setVisualWidth(Math.max(0f, getEntry(0).getRectF().width()));
                }
            }
            return;
        }
        ensureM3SpringArrays(N);
        final float animScale = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.getAnimationScale(getContext());
        final boolean shouldAnimate = animated && m3SpringsInitialized && animScale > 0.01f;
        final float activeWeight = getConnectedActiveWeight(true);
        boolean anyChanged = false;
        for (int a = 0; a < N; a++) {
            final View v = getEntry(a).item.view;
            final boolean isSel = (v instanceof GlassTabView) && ((GlassTabView) v).isTabSelected();
            final float target = isSel ? activeWeight : 1f;
            m3TargetWeights[a] = target;
            if (!shouldAnimate) {
                m3TabSprings[a].snapTo(target);
            } else if (Math.abs(m3TabSprings[a].getValue() - target) > 0.002f || !m3TabSprings[a].isSettled()) {
                anyChanged = true;
            }
        }
        m3SpringsInitialized = true;
        applyM3ConnectedWidths();
        if (shouldAnimate && anyChanged && !m3SpringRunning) {
            m3LastFrameNs = System.nanoTime();
            m3SpringRunning = true;
            postOnAnimation(m3SpringTick);
        }
    }

    private void applyM3ConnectedWidths() {
        final int N = getEntriesCount();
        if (N <= 0) {
            return;
        }
        ensureM3SpringArrays(N);
        float baseTotalW = 0f;
        float weightedTotal = 0f;
        float startLeft = Float.MAX_VALUE;
        for (int a = 0; a < N; a++) {
            final RectF r = getEntry(a).getRectF();
            final float w = Math.max(0f, r.width());
            if (r.left < startLeft) {
                startLeft = r.left;
            }
            baseTotalW += w;
            weightedTotal += w * Math.max(0.70f, m3TabSprings[a].getValue());
        }
        if (baseTotalW <= 0.5f || weightedTotal <= 0.5f) {
            return;
        }
        if (startLeft == Float.MAX_VALUE) {
            startLeft = 0f;
        }
        final float norm = baseTotalW / weightedTotal;
        final float targetEnd = startLeft + baseTotalW;
        float cursor = startLeft;
        final int padLeft = getPaddingLeft();
        for (int a = 0; a < N; a++) {
            final ListAnimator.Entry<Holder> entry = getEntry(a);
            final View view = entry.item.view;
            final float baseW = Math.max(0f, entry.getRectF().width());
            final float visW = (a == N - 1)
                    ? Math.max(0f, targetEnd - cursor)
                    : baseW * Math.max(0.70f, m3TabSprings[a].getValue()) * norm;
            view.setTranslationX((padLeft + cursor) - view.getLeft());
            if (view instanceof GlassTabView) {
                GlassTabView tab = (GlassTabView) view;
                tab.setPearlEnds(cursor <= startLeft + .5f, cursor + visW >= targetEnd - .5f);
                tab.setVisualWidth(visW);
            }
            cursor += visW;
        }
    }

    private void checkVisualWidth() {
        if (isM3ConnectedMorphEnabled()) {
            // A layout pass during a selection must not snap the running springs.
            updateM3SpringTargets(m3SpringRunning);
            return;
        }
        for (int a = 0, N = getEntriesCount(); a < N; a++) {
            final ListAnimator.Entry<Holder> entry = getEntry(a);
            final float width = entry.getRectF().width();
            if (entry.item.view.getTranslationX() != 0f) {
                entry.item.view.setTranslationX(0f);
            }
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
        } else if (changed && isM3ConnectedMorphEnabled()) {
            updateM3SpringTargets(animated);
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
        if (lagramCustomLayout && LagramConfig.carbonDockShape == 2) {
            float gap = dp(LagramConfig.mainTabsItemGapDp) * .5f;
            float half = Math.min(getHeight() * .5f, dp(LagramConfig.carbonTabHeight) * .5f);
            float y = getHeight() * .5f;
            android.graphics.Paint paint = Theme.fillingPaint(org.telegram.ui.lagram.LagramGraphite.surface(
                    org.telegram.ui.lagram.LagramGraphite.dark(resourcesProvider)));
            for (int i=0;i<getChildCount();i++) {
                View tab = getChildAt(i);
                if (!isViewVisible(tab)) continue;
                canvas.drawRoundRect(tab.getX()+gap,y-half,tab.getX()+tab.getWidth()-gap,y+half,half,half,paint);
            }
        }
        if (drawCustomSelector) {
            final float x = animatedLongSelectedViewCenterX + animatedLongSelectedViewOffsetX;
            final float sWidth = getInterpolatedWidthByX(x, this);
            final float available = getHeight() - getPaddingTop() - getPaddingBottom();
            final float sHeight = lagramCustomLayout ? Math.min(available,dp(LagramConfig.carbonTabHeight)) : available;
            customSelectorRect.set(
                    x - sWidth / 2f, (getHeight() - sHeight) / 2f,
                    x + sWidth / 2f, (getHeight() + sHeight) / 2f
            );
            if (lagramCustomLayout) customSelectorRect.inset(dp(LagramConfig.mainTabsItemGapDp) * .5f, 0);
            final float r = sHeight / 2f;
            if (lagramCustomLayout && (org.telegram.ui.Components.glass.LagramBottomBarStyle.isCustomDockActive() || LagramConfig.isMaterialExpressiveEnabled() || LagramConfig.isPearlV4DefaultStyle() || lagramPillStyle != LagramConfig.MAIN_TABS_PILL_M3_EXPRESSIVE)) {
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
                        selectorPaint, customSelectorStrokePaint, grad, this, resourcesProvider
                );
            } else {
                canvas.drawRoundRect(customSelectorRect, r, r, selectorPaint);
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
            .setStiffness(500f)
            .setDampingRatio(0.65f));
        scaleY.setSpring(new SpringForce(1f)
            .setStiffness(500f)
            .setDampingRatio(0.65f));
        selectedTabPositionX.setSpring(new SpringForce(1f)
            .setStiffness(SpringForce.STIFFNESS_MEDIUM)
            .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY));
    }

    private float animatedLongSelectedViewCenterX;
    private float animatedLongSelectedViewOffsetX;

    private boolean isInLongPress;
    private boolean cancellingTabGesture;

    private void cancelTabGesture() {
        // ClickHelper also calls onLongPressFinish when cancelled.
        cancellingTabGesture = true;
        try {
            clickHelper.cancel(this, downX, downY);
        } finally {
            cancellingTabGesture = false;
        }
    }
    private float lastLongSelectedViewCenterX;
    private float lastLongSelectedViewWidth;
    private View lastLongSelectedView;
    private View longPressOrigin;




    public static View findChildUnder(ViewGroup parent, float x, float y) {
        for (int i = parent.getChildCount() - 1; i >= 0; i--) {
            View child = parent.getChildAt(i);

            if (child.getVisibility() != View.VISIBLE || child.getWidth() <= 0) continue;

            final float cLeft = child.getX();
            final float cRight = cLeft + (child instanceof GlassTabView ? ((GlassTabView) child).getVisualWidth() : child.getWidth());
            if (x >= cLeft && x <= cRight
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
                if (!isM3ConnectedMorphEnabled() && selected != found && found != null) {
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
            if (isM3ConnectedMorphEnabled() && found != m3LastHapticTab) {
                m3LastHapticTab = found;
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            }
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
    }, t -> org.telegram.ui.Components.blur3.drawable.LagramMotion.controlSpring().getInterpolation(t),
            org.telegram.ui.Components.blur3.drawable.LagramMotion.MICRO_DURATION_MS);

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
            checkPivot(view, x, y);
            longPressOrigin = findSelectedTab();
            isInLongPress = true;
            m3LastHapticTab = null;
            AndroidUtilities.cancelRunOnUIThread(restoreDrawSelector);
            if (!isM3ConnectedMorphEnabled()) {
                setSkipDrawSelector(true);
            }
            checkLongMove(x, y, true, false);
            updateM3SpringTargets(true);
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
            if (cancellingTabGesture) {
                onLongPressCancelled(view, x, y);
                return;
            }
            checkPivot(view, x, y);
            checkLongMove(x, y, false, true);
            isInLongPress = false;
            m3LastHapticTab = null;
            if (!isM3ConnectedMorphEnabled()) {
                AndroidUtilities.runOnUIThread(restoreDrawSelector, 450);
            } else {
                updateM3SpringTargets(true);
            }
            longPressOrigin = null;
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
            if (isM3ConnectedMorphEnabled() && longPressOrigin != null) {
                setTabSelected(longPressOrigin, true);
            } else {
                checkLongMove(x, y, false, true);
            }
            longPressOrigin = null;
            isInLongPress = false;
            m3LastHapticTab = null;
            if (!isM3ConnectedMorphEnabled()) {
                AndroidUtilities.runOnUIThread(restoreDrawSelector, 450);
            } else {
                updateM3SpringTargets(true);
            }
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
        resetTabMotion();
        super.onDetachedFromWindow();
    }

    private void resetTabMotion() {
        cancelTabGesture();
        if (draggingTabs) {
            if (dragOrigin != null) setTabSelected(dragOrigin, false);
            requestDisallowInterceptTouchEvent(false);
        }
        animatorIsScaled.setValue(false, false);
        m3SpringsInitialized = false;
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i) instanceof GlassTabView) {
                GlassTabView tab = (GlassTabView) getChildAt(i);
                tab.setSkipDrawSelector(false);
                tab.setGestureSelectedOverride(0f, false);
                tab.setPearlEnds(false, false);
                tab.setTranslationX(0f);
                tab.setVisualWidth(tab.getMeasuredWidth());
            }
        }
        AndroidUtilities.cancelRunOnUIThread(restoreDrawSelector);
        removeCallbacks(m3SpringTick);
        m3SpringRunning = false;
        m3LastFrameNs = 0L;
        m3LastHapticTab = null;
        selectedTabPositionOffsetX.cancel();
        selectedTabPositionX.cancel();
        scaleX.cancel();
        scaleY.cancel();
        isInLongPress = false;
        draggingTabs = trackingTabs = false;
        dragOrigin = dragTarget = null;
        lastLongSelectedView = longPressOrigin = null;
        if (drawCustomSelector) {
            setSkipDrawSelector(false);
        }
        if (getLayerType() != View.LAYER_TYPE_NONE) {
            setLayerType(View.LAYER_TYPE_NONE, null);
        }
    }

    private View dragOrigin, dragTarget;
    private float downX, downY;
    private boolean trackingTabs, draggingTabs;

    interface DragFilter {
        boolean accepts(View tab);
    }

    private DragFilter dragFilter;

    void setDragFilter(DragFilter filter) {
        dragFilter = filter;
    }

    private boolean canDragTo(View tab) {
        return tab != null && tab.isEnabled() && dragFilter != null && dragFilter.accepts(tab);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_CANCEL) {
            trackingTabs = false;
            cancelTabGesture();
        }
        if (action == MotionEvent.ACTION_DOWN) {
            downX = ev.getX();
            downY = ev.getY();
            View start = findChildUnder(this, downX, downY);
            trackingTabs = isM3ConnectedMorphEnabled() && canDragTo(start);
        }
        if (!draggingTabs && ev.getEventTime() - ev.getDownTime() >= android.view.ViewConfiguration.getLongPressTimeout()) {
            trackingTabs = false;
        }
        if (trackingTabs && !draggingTabs && action == MotionEvent.ACTION_MOVE && !isInLongPress) {
            float dx = Math.abs(ev.getX() - downX), dy = Math.abs(ev.getY() - downY);
            int slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (dy > slop && dy > dx) trackingTabs = false;
            if (dx > slop && dx > dy) {
                dragOrigin = dragTarget = findSelectedTab();
                MotionEvent cancel = MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                cancelTabGesture();
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                draggingTabs = true;
                requestDisallowInterceptTouchEvent(true);
            }
        }
        if (draggingTabs) {
            final float clampedX = clampXToChildrenCenters(ev.getX(), this);
            final View target = findNearestDraggableChildByX(clampedX);
            if (action != MotionEvent.ACTION_CANCEL && action != MotionEvent.ACTION_POINTER_DOWN) {
                updateDragMorph(clampedX);
                if (target != null && target != dragTarget) {
                    dragTarget = target;
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                }
            }
            if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_POINTER_DOWN) {
                final View commit = action == MotionEvent.ACTION_UP && canDragTo(dragTarget) ? dragTarget : null;
                final View origin = dragOrigin;
                draggingTabs = trackingTabs = false;
                dragTarget = dragOrigin = null;
                requestDisallowInterceptTouchEvent(false);
                releaseAllGestureOverrides();
                if (commit == null || commit == origin || !commit.performClick()) {
                    if (origin != null) {
                        setTabSelected(origin, true);
                    }
                    updateM3SpringTargets(true);
                }
            }
            return true;
        }
        clickHelper.onTouchEvent(this, ev);
        return super.dispatchTouchEvent(ev);
    }

    @Nullable
    private View findNearestDraggableChildByX(float x) {
        View best = null;
        float bestDist = Float.MAX_VALUE;
        final int N = getEntriesCount();
        for (int i = 0; i < N; i++) {
            final ListAnimator.Entry<Holder> entry = getEntry(i);
            final View v = entry.item.view;
            if (!(v instanceof GlassTabView) || v.getVisibility() != View.VISIBLE || !canDragTo(v)) {
                continue;
            }
            // Use un-morphed base layout center so animated width changes cannot oscillate.
            final float dist = Math.abs(entry.getRectF().centerX() - x);
            if (dist < bestDist) {
                bestDist = dist;
                best = v;
            }
        }
        return best;
    }

    private void updateDragMorph(float clampedX) {
        final int N = getEntriesCount();
        if (N <= 0) {
            return;
        }
        View leftTab = null;
        View rightTab = null;
        float leftCx = -Float.MAX_VALUE;
        float rightCx = Float.MAX_VALUE;
        for (int i = 0; i < N; i++) {
            final ListAnimator.Entry<Holder> entry = getEntry(i);
            final View v = entry.item.view;
            if (!(v instanceof GlassTabView) || v.getVisibility() != View.VISIBLE || !canDragTo(v)) {
                continue;
            }
            final float cx = entry.getRectF().centerX();
            if (cx <= clampedX && cx > leftCx) {
                leftCx = cx;
                leftTab = v;
            }
            if (cx >= clampedX && cx < rightCx) {
                rightCx = cx;
                rightTab = v;
            }
        }
        if (leftTab == null && rightTab == null) {
            return;
        }
        float leftFrac = 0f;
        float rightFrac = 0f;
        if (leftTab == null) {
            leftTab = rightTab;
            leftFrac = 1f;
        } else if (rightTab == null || leftTab == rightTab || Math.abs(rightCx - leftCx) < 0.5f) {
            rightTab = leftTab;
            leftFrac = 1f;
        } else {
            final float raw = Math.max(0f, Math.min(1f, (clampedX - leftCx) / (rightCx - leftCx)));
            rightFrac = raw;
            leftFrac = 1f - raw;
        }
        for (int i = 0; i < getChildCount(); i++) {
            final View child = getChildAt(i);
            if (child instanceof GlassTabView) {
                final float sel = (child == leftTab) ? leftFrac : (child == rightTab ? rightFrac : 0f);
                ((GlassTabView) child).setGestureSelectedOverride(sel, true);
            }
        }
        applyGestureWidths();
    }

    private void releaseAllGestureOverrides() {
        for (int i = 0; i < getChildCount(); i++) {
            final View child = getChildAt(i);
            if (child instanceof GlassTabView) {
                ((GlassTabView) child).releaseGestureSelectedOverride();
            }
        }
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
        final float w = v instanceof GlassTabView ? ((GlassTabView) v).getVisualWidth() : v.getWidth();
        return v.getX() + w * 0.5f;
    }
}
