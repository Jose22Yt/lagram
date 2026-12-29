/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Components;

import org.telegram.ui.Components.blur3.drawable.PearlAmbient;
import org.telegram.ui.lagram.LagramGraphite;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Log;
import android.util.Property;
import android.util.SparseIntArray;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Stories.recorder.HintView2;

import java.util.ArrayList;
import java.util.Map;

@SuppressLint("ViewConstructor")
public class FilterTabsView extends FrameLayout {

    private final Theme.ResourcesProvider resourcesProvider;

    public int getCurrentTabStableId() {
        return positionToStableId.get(currentPosition, -1);
    }

    public int getStableId(int selectedType) {
        return positionToStableId.get(idToPosition.get(selectedType, -1), -1);
    }

    public boolean selectTabWithStableId(int stableId) {
        for (int i = 0; i < tabs.size(); i++) {
            if (positionToStableId.get(i, -1) == stableId) {
                currentPosition = i;
                selectedTabId = positionToId.get(i);
                return true;
            }
        }
        return false;
    }

    public interface FilterTabsViewDelegate {
        void onPageSelected(Tab tab, boolean forward);

        void onPageScrolled(float progress);

        void onSamePageSelected();

        int getTabCounter(int tabId);

        boolean didSelectTab(TabView tabView, boolean selected);

        boolean isTabMenuVisible();

        void onDeletePressed(int id);

        void onPageReorder(int fromId, int toId);

        boolean canPerformActions();
    }

    public class Tab {
        public int id;
        public CharSequence title;
        public int titleWidth;
        int verticalIcon;
        public int counter;
        public boolean isDefault;
        public boolean isLocked;
        public boolean noanimate;

        public Tab(int i, CharSequence title, boolean noanimate) {
            this.id = i;
            this.title = title;
            this.noanimate = noanimate;
        }

        public int getWidth(boolean store) {
            int width = titleWidth = (int) Math.ceil(HintView2.measureCorrectly(title, textPaint));
            int c;
            if (org.telegram.messenger.LagramConfig.folderTabsCounter == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_NONE) {
                c = 0;
                if (store) {
                    counter = 0;
                }
            } else if (store) {
                c = delegate.getTabCounter(id);
                if (c < 0) {
                    c = 0;
                }
                if (store) {
                    counter = c;
                }
            } else {
                c = counter;
            }

            final int counterResultWidth;
            final int countWidth = measureLagramCounterWidth(c);
            if (countWidth > 0) {
                counterResultWidth = countWidth + dp(5);
            } else {
                counterResultWidth = !isDefault && isEditing ? dp(TAB_COUNTER_HEIGHT - 5) : 0;
            }
            width += counterResultWidth;

            return Math.max(getLagramMinTabContentWidth(), width);
        }

        public boolean setTitle(String newTitle, ArrayList<TLRPC.MessageEntity> newEntities, boolean noanimate) {
            if (TextUtils.equals(title, newTitle)) {
                return false;
            }
            title = new SpannableStringBuilder(newTitle);
            title = Emoji.replaceEmoji(title, textPaint.getFontMetricsInt(), false);
//            MessageObject.addEntitiesToText(title, newEntities, false, false, false, true);
            title = MessageObject.replaceAnimatedEmoji(title, newEntities, textPaint.getFontMetricsInt());
            this.noanimate = noanimate;
            return true;
        }

        public boolean setTitle(CharSequence newTitle) {
            if (title != null && newTitle != null && TextUtils.equals(title, newTitle) && title.getClass() == newTitle.getClass()) {
                return false;
            }
            title = newTitle;
            this.noanimate = false;
            return true;
        }
    }

    private static final float TAB_PADDING_WIDTH = 24;
    private static final float TAB_INTERNAL_PADDING = 12.5f;
    private static final float TAB_COUNTER_HEIGHT = 17.333f;

    public float getTabPaddingWidthDp() {
        return getLagramTabPaddingWidthDp();
    }

    public static final int BAR_PAD_V_DP = 4;

    public static int getLagramFolderGapDp() {
        return LagramConfig.carbonFolderGap;
    }

    public static int getLagramEffectiveTabsHeightDp() {
        if (LagramConfig.folderTabsStyle == LagramConfig.FOLDER_TABS_VERTICAL) return getLagramChipHeightDp()+6;
        return org.telegram.messenger.LagramConfig.folderTabsCompact ? (TABS_HEIGHT_DP - 4) : TABS_HEIGHT_DP;
    }

    public static int getLagramChipHeightDp() {
        if (LagramConfig.folderTabsStyle == LagramConfig.FOLDER_TABS_VERTICAL)
            return LagramConfig.carbonFolderIcon + LagramConfig.carbonFolderText + (LagramConfig.folderTabsCompact ? 10 : 16);
        return org.telegram.messenger.LagramConfig.folderTabsCompact ? 28 : 32;
    }

    public static int getLagramBarTotalHeightDp() {
        return BAR_PAD_V_DP * 2 + getLagramEffectiveTabsHeightDp();
    }

    private boolean referenceFolders() {
        return org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()
                && org.telegram.messenger.LagramConfig.effectiveFolderIndicator() == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE
                && org.telegram.messenger.LagramConfig.folderTabsPillShape == org.telegram.messenger.LagramConfig.FOLDER_PILL_SHAPE_MORPH
                && org.telegram.messenger.LagramConfig.folderTabsPillLength == org.telegram.messenger.LagramConfig.FOLDER_PILL_LENGTH_LONG
                && org.telegram.messenger.LagramConfig.folderTabsStyle == org.telegram.messenger.LagramConfig.FOLDER_TABS_TEXT_ONLY
                && !org.telegram.messenger.LagramConfig.folderTabsCompact;
    }

    private float getLagramTabPaddingWidthDp() {
        if (referenceFolders()) return 14f;
        if (org.telegram.messenger.LagramConfig.folderTabsCompact) {
            return 14f;
        }
        final int len = org.telegram.messenger.LagramConfig.folderTabsPillLength;
        if (len == org.telegram.messenger.LagramConfig.FOLDER_PILL_LENGTH_XL) {
            return 30f;
        }
        if (len == org.telegram.messenger.LagramConfig.FOLDER_PILL_LENGTH_LONG) {
            return 20f;
        }
        return TAB_PADDING_WIDTH;
    }

    private int getLagramMinTabContentWidth() {
        if (referenceFolders()) return dp(40);
        if (org.telegram.messenger.LagramConfig.folderTabsStyle == org.telegram.messenger.LagramConfig.FOLDER_TABS_ICON_ONLY) {
            return dp(org.telegram.messenger.LagramConfig.folderTabsCompact ? 32 : 38);
        }
        if (org.telegram.messenger.LagramConfig.folderTabsCompact) {
            return dp(34);
        }
        final int len = org.telegram.messenger.LagramConfig.folderTabsPillLength;
        if (len == org.telegram.messenger.LagramConfig.FOLDER_PILL_LENGTH_XL) {
            return dp(72);
        }
        if (len == org.telegram.messenger.LagramConfig.FOLDER_PILL_LENGTH_LONG) {
            return dp(54);
        }
        return dp(16);
    }

    private final float[] lagramHslScratch = new float[3];
    private boolean lagramColorCacheValid;
    private int lagramCachedAccent;
    private int lagramCachedHarmony = -1;
    private boolean lagramCachedDark;
    private boolean lagramCachedIdleAccent;
    private boolean lagramCachedGlassTint;
    private int lagramCachedIndMode = -1;
    private int lagramCachedActiveInk;
    private int lagramCachedIdleInk;
    private int lagramCachedActiveBadgeBg;
    private int lagramCachedActiveBadgeText;
    private int lagramCachedIdleBadgeBg;
    private int lagramCachedIdleBadgeText;

    /**
     * Caches derived theme-accent text & dual-accent counter colors so TabView.onDraw
     * executes zero HSL/luminance math during 120fps scrolling and animations.
     */
    private void ensureLagramColorCache(int accentColor, int indMode, int harmonyMode, boolean isDark, boolean idleCounterAccent, boolean glassAccentTint) {
        if (lagramColorCacheValid
                && accentColor == lagramCachedAccent
                && indMode == lagramCachedIndMode
                && harmonyMode == lagramCachedHarmony
                && isDark == lagramCachedDark
                && idleCounterAccent == lagramCachedIdleAccent
                && glassAccentTint == lagramCachedGlassTint) {
            return;
        }
        lagramColorCacheValid = true;
        lagramCachedAccent = accentColor;
        lagramCachedIndMode = indMode;
        lagramCachedHarmony = harmonyMode;
        lagramCachedDark = isDark;
        lagramCachedIdleAccent = idleCounterAccent;
        lagramCachedGlassTint = glassAccentTint;

        final int resolvedFill = (indMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_GLASS && !glassAccentTint)
                ? (isDark ? 0xFFFFFFFF : 0xFF141820)
                : accentColor;
        lagramCachedActiveInk = ColorUtils.calculateLuminance(resolvedFill) > 0.66 ? 0xFF101318 : 0xFFFFFFFF;
        lagramCachedIdleInk = isDark ? 0xFFA5ACB8 : 0xFF4D586A;

        ColorUtils.colorToHSL(accentColor, lagramHslScratch);
        final float h = lagramHslScratch[0];
        final float s = lagramHslScratch[1];
        final float l = lagramHslScratch[2];
        if (harmonyMode == org.telegram.messenger.LagramConfig.FOLDER_HARMONY_TINT) {
            lagramHslScratch[0] = h;
            lagramHslScratch[1] = Math.min(0.95f, Math.max(0.45f, s));
            lagramHslScratch[2] = 0.92f;
            lagramCachedActiveBadgeBg = ColorUtils.HSLToColor(lagramHslScratch);
            lagramHslScratch[1] = Math.min(1.0f, Math.max(0.65f, s));
            lagramHslScratch[2] = 0.30f;
            lagramCachedActiveBadgeText = ColorUtils.HSLToColor(lagramHslScratch);
        } else if (harmonyMode == org.telegram.messenger.LagramConfig.FOLDER_HARMONY_ANALOG) {
            lagramHslScratch[0] = (h + 38f) % 360f;
            lagramHslScratch[1] = Math.min(1.0f, Math.max(0.65f, s));
            lagramHslScratch[2] = Math.max(0.40f, Math.min(0.54f, l - 0.04f));
            lagramCachedActiveBadgeBg = ColorUtils.HSLToColor(lagramHslScratch);
            lagramCachedActiveBadgeText = ColorUtils.calculateLuminance(lagramCachedActiveBadgeBg) > 0.60 ? 0xFF101318 : 0xFFFFFFFF;
        } else {
            lagramHslScratch[0] = h;
            lagramHslScratch[1] = Math.min(1.0f, Math.max(0.55f, s * 1.12f));
            lagramHslScratch[2] = l < 0.30f ? Math.min(0.86f, l + 0.34f) : Math.max(0.18f, l - 0.27f);
            lagramCachedActiveBadgeBg = ColorUtils.HSLToColor(lagramHslScratch);
            lagramCachedActiveBadgeText = ColorUtils.calculateLuminance(lagramCachedActiveBadgeBg) > 0.56 ? 0xFF101318 : 0xFFFFFFFF;
        }

        if (idleCounterAccent) {
            lagramCachedIdleBadgeBg = ColorUtils.setAlphaComponent(accentColor, isDark ? 48 : 40);
            if (isDark) {
                lagramCachedIdleBadgeText = accentColor;
            } else {
                lagramHslScratch[0] = h;
                lagramHslScratch[1] = s;
                lagramHslScratch[2] = Math.min(0.36f, l);
                lagramCachedIdleBadgeText = ColorUtils.HSLToColor(lagramHslScratch);
            }
        } else {
            lagramCachedIdleBadgeBg = isDark ? 0xFF2C313C : 0xFFE2E8F0;
            lagramCachedIdleBadgeText = isDark ? 0xFFD7DCE5 : 0xFF2E3849;
        }
    }

    // Selection and idle material share a single animated path owned by TabView.
    private boolean tabDrawsPill(int mode) {
        if (mode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_PILL
                || mode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_OUTLINE) {
            return org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
        }
        return mode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE
                && (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()
                || org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle());
    }

    private boolean usesPearlFolderPill() {
        int mode = org.telegram.messenger.LagramConfig.effectiveFolderIndicator();
        return org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()
                && (isLagramFilledPillIndicator(mode)
                || mode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_OUTLINE);
    }

    private boolean isLagramFilledPillIndicator(int indMode) {
        return indMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE
                || indMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_PILL
                || indMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_GLASS;
    }

    public class TabView extends View {

        public ValueAnimator changeAnimator;
        private Tab currentTab;
        private android.graphics.drawable.Drawable verticalIcon;
        private int textHeight;
        private int tabWidth;
        private float tabCounterVisible;
        private int currentPosition;
        private final RectF rect = new RectF();
        private final android.graphics.Path m3ChipPath = new android.graphics.Path();
        private final float[] m3ChipRadii = new float[8];
        private CharSequence currentText;
        private boolean currentNoanimate;
        private AnimatedEmojiSpan.EmojiGroupedSpans textLayoutEmojis;
        private StaticLayout textLayout;
        private ColorFilter tabEmojiColorFilter;
        private int lastTabEmojiColorFilterColor;
        private int textOffsetX;

        public boolean animateChange;
        public float changeProgress;

        public boolean animateCounterChange;
        private float locIconXOffset;


        float lastTextX;
        float lastCenterShift;
        float animateFromTextX;
        boolean animateTextX;

        boolean animateTabCounter;
        int lastTabCount = -1;
        int animateFromTabCount;
        StaticLayout inCounter;
        StaticLayout outCounter;
        StaticLayout stableCounter;

        StaticLayout lastTitleLayout;
        CharSequence lastTitle;
        private AnimatedEmojiSpan.EmojiGroupedSpans titleAnimateInLayoutEmojis;
        private StaticLayout titleAnimateInLayout;
        private AnimatedEmojiSpan.EmojiGroupedSpans titleAnimateOutLayoutEmojis;
        private StaticLayout titleAnimateOutLayout;
        private AnimatedEmojiSpan.EmojiGroupedSpans titleAnimateStableLayoutEmojis;
        private StaticLayout titleAnimateStableLayout;
        private boolean animateTextChange;
        private boolean animateTextChangeOut;
        private boolean animateTabWidth;
        private float animateFromWidth;
        private float titleXOffset;
        private int lastTitleWidth;
        private int animateFromTitleWidth;
        private int lastCountWidth;
        private float lastCounterWidth;
        private float animateFromCountWidth;
        private float animateFromCounterWidth;
        private float lastTabWidth;
        private float animateFromTabWidth;
        private float lastWidth;
        private float rotation;
        private float progressToLocked;

        public TabView(Context context) {
            super(context);
        }

        @Override
        public void setPressed(boolean pressed) {
            final boolean wasPressed = isPressed();
            super.setPressed(pressed);
            if (wasPressed != pressed && !org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
                org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.animateTabPress(this, pressed);
            }
        }

        public void setTab(Tab tab, int position) {
            animate().cancel();
            setTranslationX(0f);
            setScaleX(1f);
            setScaleY(1f);
            currentTab = tab;
            currentText = null;
            verticalIcon = tab.verticalIcon == 0 ? null : getResources().getDrawable(tab.verticalIcon).mutate();
            currentPosition = position;
            setContentDescription(tab.title);
            requestLayout();

            if (currentNoanimate != (currentTab != null && currentTab.noanimate)) {
                AnimatedEmojiSpan.release(this, textLayoutEmojis);
                AnimatedEmojiSpan.release(this, titleAnimateInLayoutEmojis);
                AnimatedEmojiSpan.release(this, titleAnimateOutLayoutEmojis);
                AnimatedEmojiSpan.release(this, titleAnimateStableLayoutEmojis);
                if (attached) {
                    textLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, textLayoutEmojis, textLayout);
                    titleAnimateInLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, titleAnimateInLayoutEmojis, titleAnimateInLayout);
                    titleAnimateOutLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, titleAnimateOutLayoutEmojis, titleAnimateOutLayout);
                    titleAnimateStableLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, titleAnimateStableLayoutEmojis, titleAnimateStableLayout);
                }
                currentNoanimate = currentTab.noanimate;
            }
        }

        public int getId() {
            return currentTab.id;
        }

        @Override
        protected void onDetachedFromWindow() {
            attached = false;
            super.onDetachedFromWindow();
            animate().cancel();
            setScaleX(1f);
            setScaleY(1f);
            animateChange = false;
            animateTabCounter = false;
            animateCounterChange = false;
            animateTextChange = false;
            animateTextX = false;
            animateTabWidth = false;
            if (changeAnimator != null) {
                changeAnimator.removeAllListeners();
                changeAnimator.removeAllUpdateListeners();
                changeAnimator.cancel();
                changeAnimator = null;
            }
            invalidate();
            AnimatedEmojiSpan.release(this, textLayoutEmojis);
            AnimatedEmojiSpan.release(this, titleAnimateInLayoutEmojis);
            AnimatedEmojiSpan.release(this, titleAnimateOutLayoutEmojis);
            AnimatedEmojiSpan.release(this, titleAnimateStableLayoutEmojis);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = currentTab.getWidth(false) + dp(getLagramTabPaddingWidthDp()) + additionalTabWidth;
            setMeasuredDimension(w, MeasureSpec.getSize(heightMeasureSpec));
        }

        @SuppressLint("DrawAllocation")
        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            boolean reorderEnabled = true;
            boolean showRemove = !currentTab.isDefault && reorderEnabled;
            if (reorderEnabled && editingAnimationProgress != 0) {
                canvas.save();
                float p = editingAnimationProgress * (currentPosition % 2 == 0 ? 1.0f : -1.0f);
                float s = (float) Math.sin((p + (currentPosition % 2)) * Math.PI * 2.5f);
                float a = (float) (SystemClock.elapsedRealtime() / 400f * Math.PI * (currentPosition % 2 == 0 ? 1.0f : -1.0f));
                canvas.translate(
                    (float) (Math.cos(a) * dp(0.33f) * (currentPosition % 2 == 0 ? 1.0f : -1.0f)),
                    (float) (Math.sin(a) * -dp(0.33f))
                );
                canvas.rotate(1.4f * s, getMeasuredWidth() / 2f, getMeasuredHeight() / 2f);
            }
            int key;
            int animateToKey;
            int otherKey;
            int animateToOtherKey;
            int unreadKey;
            int unreadOtherKey;
            int id1;
            int id2;
            if (manualScrollingToId != -1) {
                id1 = manualScrollingToId;
                id2 = selectedTabId;
            } else {
                id1 = selectedTabId;
                id2 = previousId;
            }
            if (currentTab.id == id1) {
                key = activeTextColorKey;
                animateToKey = aActiveTextColorKey;
                otherKey = unactiveTextColorKey;
                animateToOtherKey = aUnactiveTextColorKey;
                unreadKey = Theme.key_chats_tabUnreadActiveBackground;
                unreadOtherKey = Theme.key_chats_tabUnreadUnactiveBackground;
            } else {
                key = unactiveTextColorKey;
                animateToKey = aUnactiveTextColorKey;
                otherKey = activeTextColorKey;
                animateToOtherKey = aUnactiveTextColorKey;
                unreadKey = Theme.key_chats_tabUnreadUnactiveBackground;
                unreadOtherKey = Theme.key_chats_tabUnreadActiveBackground;
            }
            if (animateToKey < 0) {
                if ((animatingIndicator || manualScrollingToId != -1) && (currentTab.id == id1 || currentTab.id == id2)) {
                    textPaint.setColor(ColorUtils.blendARGB(Theme.getColor(otherKey, resourcesProvider), Theme.getColor(key, resourcesProvider), org.telegram.ui.Components.blur3.drawable.LagramMotion.clamp01(animatingIndicatorProgress)));
                } else {
                    textPaint.setColor(Theme.getColor(key, resourcesProvider));
                }
            } else {
                int color1 = Theme.getColor(key, resourcesProvider);
                int color2 = Theme.getColor(animateToKey, resourcesProvider);
                if ((animatingIndicator || manualScrollingToPosition != -1) && (currentTab.id == id1 || currentTab.id == id2)) {
                    int color3 = Theme.getColor(otherKey, resourcesProvider);
                    int color4 = Theme.getColor(animateToOtherKey, resourcesProvider);
                    textPaint.setColor(ColorUtils.blendARGB(ColorUtils.blendARGB(color3, color4, animationValue), ColorUtils.blendARGB(color1, color2, animationValue), org.telegram.ui.Components.blur3.drawable.LagramMotion.clamp01(animatingIndicatorProgress)));
                } else {
                    textPaint.setColor(ColorUtils.blendARGB(color1, color2, animationValue));
                }
            }
            final int lagramIndMode = org.telegram.messenger.LagramConfig.effectiveFolderIndicator();
            final boolean pearlOutline = lagramIndMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_OUTLINE
                    && org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
            final boolean isLagramFilledPill = pearlOutline || isLagramFilledPillIndicator(lagramIndMode);
            final float clampedIndProgress = org.telegram.ui.Components.blur3.drawable.LagramMotion.clamp01(animatingIndicatorProgress);
            final float lagramActiveProgress;
            if (folderDragging) {
                if (currentTab.id == folderDragLeftId && currentTab.id == folderDragRightId) {
                    lagramActiveProgress = 1f;
                } else if (currentTab.id == folderDragLeftId) {
                    lagramActiveProgress = 1f - folderDragFrac;
                } else if (currentTab.id == folderDragRightId) {
                    lagramActiveProgress = folderDragFrac;
                } else {
                    lagramActiveProgress = 0f;
                }
            } else if ((animatingIndicator || manualScrollingToId != -1) && (currentTab.id == id1 || currentTab.id == id2)) {
                lagramActiveProgress = currentTab.id == id1 ? clampedIndProgress : (1f - clampedIndProgress);
            } else {
                lagramActiveProgress = currentTab.id == id1 ? 1f : 0f;
            }
            final boolean isDarkM3 = resourcesProvider != null
                    ? resourcesProvider.isDark()
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            final boolean isM3Active = org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled();
            final boolean isPearlFolder = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
            final boolean pearlSolid = pearlOutline || isPearlFolder && lagramIndMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_PILL;
            final boolean isM3ConnectedFolder = tabDrawsPill(lagramIndMode);
            float centerShift = 0f;
            if (isM3ConnectedFolder && getMeasuredWidth() > dp(8) && getMeasuredHeight() > dp(10)) {
                final boolean isFirstTab = !tabs.isEmpty() && tabs.get(0) == currentTab;
                final boolean isLastTab = !tabs.isEmpty() && tabs.get(tabs.size() - 1) == currentTab;
                final float chipPadX = dp(getLagramFolderGapDp() * 0.5f);
                final float chipH = Math.min(dp(getLagramChipHeightDp()), Math.max(dp(24), getMeasuredHeight() - dp(4)));
                final float chipTop = (getMeasuredHeight() - chipH) * 0.5f;
                rect.set(chipPadX, chipTop, getMeasuredWidth() - chipPadX, chipTop + chipH);
                if (referenceFolders() && !isEditing && tabs.size() > 1) {
                    // Share the selected tab's extra width across the strip. Each adjacent pair
                    // uses the same moving boundary, including during a cancelled swipe.
                    int pos = idToPosition.get(currentTab.id, -1);
                    int to = folderDragging ? idToPosition.get(folderDragRightId, -1) : idToPosition.get(id1, -1);
                    int from = folderDragging ? idToPosition.get(folderDragLeftId, -1) : idToPosition.get(id2, -1);
                    // Allow subtle elastic spatial overshoot on tap settle while keeping colors clamped.
                    float t = folderDragging
                            ? (from >= 0 && to >= 0 && from != to ? folderDragFrac : 1f)
                            : ((animatingIndicator || manualScrollingToId != -1) && from >= 0 && from != to
                                    ? Math.max(-0.04f, Math.min(1.06f, animatingIndicatorProgress)) : 1f);
                    if (pos >= 0 && to >= 0) {
                        float before = (pos > to ? t : 0f) + (pos > from ? 1f - t : 0f);
                        float here = (pos == to ? t : 0f) + (pos == from ? 1f - t : 0f);
                        float amount = dp(8);
                        float start = amount * (before - (float) pos / tabs.size());
                        float end = amount * (before + here - (float) (pos + 1) / tabs.size());
                        boolean reversed = listView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                        rect.left = chipPadX + (reversed ? -end : start);
                        rect.right = getMeasuredWidth() - chipPadX + (reversed ? -start : end);
                        centerShift = rect.centerX() - getMeasuredWidth() * .5f;
                    }
                }
                lastCenterShift = centerShift;
                if (isPearlFolder) {
                    float radius = chipH * .5f;
                    if (org.telegram.messenger.LagramConfig.folderTabsPillShape == org.telegram.messenger.LagramConfig.FOLDER_PILL_SHAPE_SQUIRCLE) {
                        radius = AndroidUtilities.lerp(dp(8), dp(12), lagramActiveProgress);
                    }
                    if (!pearlSolid && org.telegram.messenger.LagramConfig.folderTabsPillShape
                            == org.telegram.messenger.LagramConfig.FOLDER_PILL_SHAPE_MORPH) {
                        boolean rtl = listView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                        org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawConnected(
                                canvas, this, rect, resourcesProvider, isDarkM3, lagramActiveProgress, 1f,
                                rtl ? isLastTab : isFirstTab, rtl ? isFirstTab : isLastTab, dp(9));
                    } else {
                        org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawPill(
                                canvas, this, rect, resourcesProvider, isDarkM3, lagramActiveProgress, 1f, radius);
                        if (pearlOutline && lagramActiveProgress > 0) {
                            float inset = dp(1.5f) * .5f;
                            pearlOutlinePaint.setStyle(Paint.Style.STROKE);
                            pearlOutlinePaint.setStrokeWidth(inset * 2);
                            pearlOutlinePaint.setColor(org.telegram.ui.Components.blur3.drawable.PearlAmbient
                                    .resolve(resourcesProvider, isDarkM3).pillInk(lagramActiveProgress));
                            pearlOutlinePaint.setAlpha(Math.round(100 * lagramActiveProgress));
                            rect.inset(inset, inset);
                            canvas.drawRoundRect(rect, radius - inset, radius - inset, pearlOutlinePaint);
                        }
                    }
                } else {
                    counterPaint.setStyle(Paint.Style.FILL);
                    counterPaint.setColor(ColorUtils.blendARGB(m3.surfaceContainerHigh(isDarkM3), m3.primaryContainer(isDarkM3), lagramActiveProgress));
                    counterPaint.setAlpha(255);
                    final int pillShape = org.telegram.messenger.LagramConfig.folderTabsPillShape;
                    if (pillShape == org.telegram.messenger.LagramConfig.FOLDER_PILL_SHAPE_CAPSULE) {
                        final float pillR = chipH * 0.5f;
                        canvas.drawRoundRect(rect, pillR, pillR, counterPaint);
                    } else if (pillShape == org.telegram.messenger.LagramConfig.FOLDER_PILL_SHAPE_SQUIRCLE) {
                        final float sqR = AndroidUtilities.lerp(dp(8), dp(12), lagramActiveProgress);
                        canvas.drawRoundRect(rect, sqR, sqR, counterPaint);
                    } else if (lagramActiveProgress >= 0.999f || (isFirstTab && isLastTab)) {
                        final float pillR = chipH * 0.5f;
                        canvas.drawRoundRect(rect, pillR, pillR, counterPaint);
                    } else if (lagramActiveProgress <= 0.001f && !isFirstTab && !isLastTab) {
                        final float innerR = dp(8);
                        canvas.drawRoundRect(rect, innerR, innerR, counterPaint);
                    } else {
                        final boolean rtl = listView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                        org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.fillConnectedGroupRadii(
                                m3ChipRadii, chipH, rtl ? isLastTab : isFirstTab,
                                rtl ? isFirstTab : isLastTab, lagramActiveProgress, dp(8)
                        );
                        m3ChipPath.rewind();
                        m3ChipPath.addRoundRect(rect, m3ChipRadii, android.graphics.Path.Direction.CW);
                        canvas.drawPath(m3ChipPath, counterPaint);
                    }
                    counterPaint.setStyle(Paint.Style.FILL);
                    counterPaint.setAlpha(255);
                }
            } else {
                lastCenterShift = 0f;
            }
            final boolean isDefaultSolidFolderPill = !isM3Active && !isPearlFolder
                    && (lagramIndMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_PILL
                            || lagramIndMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE);
            if (!isM3ConnectedFolder
                    && (lagramIndMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_PILL || isDefaultSolidFolderPill)
                    && lagramActiveProgress < 0.98f && getMeasuredWidth() > dp(8) && getMeasuredHeight() > dp(10)) {
                final float chipPadX = dp(getLagramFolderGapDp() * 0.5f);
                final float chipH = Math.min(dp(getLagramChipHeightDp()), Math.max(dp(24), getMeasuredHeight() - dp(4)));
                final float chipTop = (getMeasuredHeight() - chipH) * 0.5f;
                final float chipR = isDefaultSolidFolderPill
                        ? AndroidUtilities.lerp(resolveLagramPillRadius(chipH, false), resolveLagramPillRadius(chipH, true), lagramActiveProgress)
                        : AndroidUtilities.lerp(dp(10), chipH * 0.5f, lagramActiveProgress);
                final float idleAlpha = 1f - lagramActiveProgress;
                rect.set(chipPadX, chipTop, getMeasuredWidth() - chipPadX, chipTop + chipH);
                if (isM3Active) {
                    counterPaint.setStyle(Paint.Style.FILL);
                    counterPaint.setColor(m3.surfaceContainerHigh(isDarkM3));
                    counterPaint.setAlpha(Math.round(255f * idleAlpha));
                    canvas.drawRoundRect(rect, chipR, chipR, counterPaint);
                    counterPaint.setStyle(Paint.Style.FILL);
                    counterPaint.setAlpha(255);
                } else {
                    counterPaint.setStyle(Paint.Style.FILL);
                    counterPaint.setColor(LagramGraphite.surface(isDarkM3));
                    counterPaint.setAlpha(Math.round(255f * idleAlpha));
                    canvas.drawRoundRect(rect, chipR, chipR, counterPaint);
                    counterPaint.setAlpha(255);
                }
            }
            final boolean hasOpaqueActivePill = isM3ConnectedFolder
                    || lagramIndMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_PILL
                    || isDefaultSolidFolderPill;
            final int activeTabInk;
            final int idleTabInk;
            if (!isM3Active && !isPearlFolder) {
                activeTabInk = hasOpaqueActivePill ? LagramGraphite.onAccent(LagramGraphite.accent(resourcesProvider))
                        : LagramGraphite.accent(resourcesProvider);
                idleTabInk = LagramGraphite.secondary(isDarkM3);
            } else if (isPearlFolder && isLagramFilledPill) {
                PearlAmbient palette = PearlAmbient.resolve(resourcesProvider, isDarkM3);
                activeTabInk = palette.pillInk(1f);
                idleTabInk = palette.ink;
            } else {
                if (isM3ConnectedFolder) {
                    activeTabInk = m3.onSecondaryContainer(isDarkM3);
                } else if (hasOpaqueActivePill) {
                    activeTabInk = m3.onM3Accent(isDarkM3);
                } else if (lagramIndMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_GLASS
                        && !org.telegram.messenger.LagramConfig.folderTabsGlassAccentTint) {
                    activeTabInk = m3.onSurface(isDarkM3);
                } else {
                    activeTabInk = m3.m3Accent(isDarkM3);
                }
                idleTabInk = isM3ConnectedFolder ? m3.onSurface(isDarkM3) : m3.onSurfaceVariant(isDarkM3);
            }
            textPaint.setColor(isPearlFolder && isM3ConnectedFolder
                    ? PearlAmbient.resolve(resourcesProvider, isDarkM3).pillInk(lagramActiveProgress)
                    : isPearlFolder && isLagramFilledPill
                    ? (lagramActiveProgress >= .5f ? activeTabInk : idleTabInk)
                    : ColorUtils.blendARGB(idleTabInk, activeTabInk, lagramActiveProgress));
            final int cfColor = textPaint.getColor();
            if (tabEmojiColorFilter == null || lastTabEmojiColorFilterColor != cfColor) {
                lastTabEmojiColorFilterColor = cfColor;
                tabEmojiColorFilter = new PorterDuffColorFilter(cfColor, PorterDuff.Mode.SRC_IN);
            }
            emojiColorFilter = tabEmojiColorFilter;

            float counterWidth;
            int countWidth;
            String counterText;

            boolean animateCounterEnter = animateFromTabCount == 0 && animateTabCounter;
            boolean animateCounterRemove = animateFromTabCount > 0 && currentTab.counter == 0 && animateTabCounter;
            boolean animateCounterReplace = animateFromTabCount > 0 && currentTab.counter > 0 && animateTabCounter;

            final int counterMode = org.telegram.messenger.LagramConfig.folderTabsCounter;
            final boolean compactBar = org.telegram.messenger.LagramConfig.folderTabsCompact;
            final float savedCounterTextSize = textCounterPaint.getTextSize();
            if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_FLOATING) {
                textCounterPaint.setTextSize(dp(10f));
            } else if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_TEXT) {
                textCounterPaint.setTextSize(dp(11.5f));
            } else if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_GLASS) {
                textCounterPaint.setTextSize(dp(11f));
            }

            if (counterMode != org.telegram.messenger.LagramConfig.FOLDER_COUNTER_NONE && (currentTab.counter > 0 || animateCounterRemove)) {
                final int rawCount = animateCounterRemove ? animateFromTabCount : currentTab.counter;
                if (org.telegram.messenger.LagramConfig.folderTabsAbbreviateCount && rawCount > 99) {
                    counterText = "99+";
                } else {
                    counterText = Integer.toString(rawCount);
                }
                if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_DOT) {
                    counterWidth = dp(6);
                    countWidth = dp(10);
                } else if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_TEXT) {
                    counterWidth = (int) Math.ceil(textCounterPaint.measureText(counterText));
                    countWidth = (int) counterWidth + dp(4);
                } else if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_FLOATING) {
                    counterWidth = (int) Math.ceil(textCounterPaint.measureText(counterText));
                    countWidth = (int) Math.max(dp(14), counterWidth + dp(7));
                } else {
                    counterWidth = (int) Math.ceil(textCounterPaint.measureText(counterText));
                    countWidth = (int) Math.max(dp(compactBar ? 18 : 22), counterWidth + dp(compactBar ? 10 : 12));
                }
            } else {
                counterText = null;
                counterWidth = 0;
                countWidth = 0;
            }


            if (showRemove && (isEditing || editingStartAnimationProgress != 0)) {
                countWidth = (int) (countWidth + (dp(TAB_COUNTER_HEIGHT) - countWidth) * editingStartAnimationProgress);
            }

            tabCounterVisible = (countWidth != 0 && !animateCounterRemove) ? (counterText != null ? 1.0f : editingStartAnimationProgress) : 0;
            tabWidth = currentTab.titleWidth + ((countWidth != 0 && !animateCounterRemove) ? countWidth + dp(5 * (counterText != null ? 1.0f : editingStartAnimationProgress)) : 0);
            float textX = (getMeasuredWidth() - tabWidth) / 2f + centerShift;
            if (animateTextX) {
                textX = textX * changeProgress + animateFromTextX * (1f - changeProgress);
            }

            if (!TextUtils.equals(currentTab.title, currentText)) {
                currentText = currentTab.title;
                textLayout = new StaticLayout(currentText, textPaint, dp(400), Layout.Alignment.ALIGN_NORMAL, 1.0f, 0, false);
                textLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, textLayoutEmojis, textLayout);
                textHeight = textLayout.getHeight();
                textOffsetX = (int) -textLayout.getLineLeft(0);
            }


            if (verticalIcon != null) {
                int size = dp(LagramConfig.carbonFolderIcon);
                int x = Math.round(textX + (currentTab.titleWidth-size)*.5f);
                int y = (getMeasuredHeight()-size-textHeight)/2;
                verticalIcon.setBounds(x,y,x+size,y+size);
                verticalIcon.setTint(textPaint.getColor());
                verticalIcon.draw(canvas);
                canvas.save();
                canvas.translate(0,size*.5f);
            }
            float titleOffsetX = 0;
            if (animateTextChange) {
                titleOffsetX = titleXOffset * (animateTextChangeOut ? changeProgress : 1f - changeProgress);
                if (titleAnimateStableLayout != null) {
                    canvas.save();
                    canvas.translate(textX + textOffsetX + titleOffsetX, (getMeasuredHeight() - textHeight) / 2f + 1);
                    titleAnimateStableLayout.draw(canvas);
                    AnimatedEmojiSpan.drawAnimatedEmojis(canvas, titleAnimateStableLayout, titleAnimateStableLayoutEmojis, 0, null, computeVerticalScrollOffset() - dp(6), computeVerticalScrollOffset() + computeVerticalScrollExtent(), 0, 1.0f, emojiColorFilter);
                    canvas.restore();
                }
                if (titleAnimateInLayout != null) {
                    canvas.save();
                    int alpha = textPaint.getAlpha();
                    textPaint.setAlpha((int) (alpha * (animateTextChangeOut ? 1f - changeProgress : changeProgress)));
                    canvas.translate(textX + textOffsetX + titleOffsetX, (getMeasuredHeight() - textHeight) / 2f + 1);
                    titleAnimateInLayout.draw(canvas);
                    AnimatedEmojiSpan.drawAnimatedEmojis(canvas, titleAnimateInLayout, titleAnimateInLayoutEmojis, 0, null, computeVerticalScrollOffset() - dp(6), computeVerticalScrollOffset() + computeVerticalScrollExtent(), 0, (animateTextChangeOut ? 1f - changeProgress : changeProgress), emojiColorFilter);
                    canvas.restore();
                    textPaint.setAlpha(alpha);
                }
                if (titleAnimateOutLayout != null) {
                    canvas.save();
                    int alpha = textPaint.getAlpha();
                    textPaint.setAlpha((int) (alpha * (animateTextChangeOut ? changeProgress : 1f - changeProgress)));
                    canvas.translate(textX + textOffsetX + titleOffsetX, (getMeasuredHeight() - textHeight) / 2f + 1);
                    titleAnimateOutLayout.draw(canvas);
                    AnimatedEmojiSpan.drawAnimatedEmojis(canvas, titleAnimateOutLayout, titleAnimateOutLayoutEmojis, 0, null, computeVerticalScrollOffset() - dp(6), computeVerticalScrollOffset() + computeVerticalScrollExtent(), 0, (animateTextChangeOut ? changeProgress : 1f - changeProgress), emojiColorFilter);
                    canvas.restore();
                    textPaint.setAlpha(alpha);
                }
            } else {
                if (textLayout != null) {
                    canvas.save();
                    canvas.translate(textX + textOffsetX, (getMeasuredHeight() - textHeight) / 2f + 1);
                    textLayout.draw(canvas);
                    AnimatedEmojiSpan.drawAnimatedEmojis(canvas, textLayout, textLayoutEmojis, 0, null, computeVerticalScrollOffset() - dp(6), computeVerticalScrollOffset() + computeVerticalScrollExtent(), 0, 1.0f, emojiColorFilter);
                    canvas.restore();
                }
            }

            if (verticalIcon != null) canvas.restore();
            if (animateCounterEnter || counterText != null || showRemove && (isEditing || editingStartAnimationProgress != 0)) {
                if (aBackgroundColorKey < 0) {
                    textCounterPaint.setColor(Theme.getColor(backgroundColorKey, resourcesProvider));
                } else {
                    int color1 = Theme.getColor(backgroundColorKey, resourcesProvider);
                    int color2 = Theme.getColor(aBackgroundColorKey, resourcesProvider);
                    textCounterPaint.setColor(ColorUtils.blendARGB(color1, color2, animationValue));
                }
                if (isM3Active) {
                    counterPaint.setColor(m3.m3Accent(isDarkM3));
                    textCounterPaint.setColor(m3.onM3Accent(isDarkM3));
                } else if (Theme.hasThemeKey(unreadKey) && Theme.hasThemeKey(unreadOtherKey)) {
                    int color1 = Theme.getColor(unreadKey, resourcesProvider);
                    if ((animatingIndicator || manualScrollingToPosition != -1) && (currentTab.id == id1 || currentTab.id == id2)) {
                        int color3 = Theme.getColor(unreadOtherKey, resourcesProvider);
                        counterPaint.setColor(ColorUtils.blendARGB(color3, color1, clampedIndProgress));
                    } else {
                        counterPaint.setColor(color1);
                    }
                } else {
                    counterPaint.setColor(textPaint.getColor());
                }

                float x;
                float titleWidth = currentTab.titleWidth;
                if (animateTextChange && animateFromTitleWidth > 0) {
                    titleWidth = animateFromTitleWidth * (1f - changeProgress) + currentTab.titleWidth * changeProgress;
                }
                if (animateTextChange && titleAnimateOutLayout == null) {
                    x = textX - titleXOffset + titleOffsetX + titleWidth + dp(5);
                } else {
                    x = textX + titleWidth + dp(5);
                }
                final int counterHeightPx = counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_FLOATING
                        ? dp(compactBar ? 13 : 14)
                        : (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_GLASS
                                ? dp(compactBar ? 15.5f : 17)
                                : dp(compactBar ? 15.5f : TAB_COUNTER_HEIGHT));
                int countTop = (getMeasuredHeight() - counterHeightPx) / 2;
                if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_FLOATING && !(showRemove && (isEditing || editingStartAnimationProgress != 0))) {
                    countTop = Math.max(dp(compactBar ? 2 : 4), countTop - dp(compactBar ? 2.5f : 3.5f));
                }

                if (showRemove && (isEditing || editingStartAnimationProgress != 0) && counterText == null) {
                    counterPaint.setAlpha((int) (editingStartAnimationProgress * 255));
                } else {
                    counterPaint.setAlpha(255);
                }

                float w = (animateCounterReplace && animateFromCountWidth != countWidth) ? animateFromCountWidth * (1f - changeProgress) + countWidth * changeProgress : countWidth;
                if (animateCounterReplace) {
                    counterWidth = animateFromCounterWidth * (1f - changeProgress) + counterWidth * changeProgress;
                }
                rect.set(x, countTop, x + w, countTop + counterHeightPx);
                if (animateCounterEnter || animateCounterRemove) {
                    canvas.save();
                    float s = animateCounterEnter ? changeProgress : 1f - changeProgress;
                    canvas.scale(s, s, rect.centerX(), rect.centerY());
                }
                final boolean editingCounter = showRemove && (isEditing || editingStartAnimationProgress != 0);
                if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_DOT && !editingCounter) {
                    if (isLagramFilledPill && lagramActiveProgress > 0f) {
                        final int savedDotColor = counterPaint.getColor();
                        counterPaint.setColor(ColorUtils.blendARGB(savedDotColor, activeTabInk, lagramActiveProgress));
                        canvas.drawCircle(rect.centerX(), rect.centerY(), dp(2.8f), counterPaint);
                        counterPaint.setColor(savedDotColor);
                    } else {
                        canvas.drawCircle(rect.centerX(), rect.centerY(), dp(2.8f), counterPaint);
                    }
                } else if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_TEXT && !editingCounter) {
                    if (counterText != null) {
                        textCounterPaint.setColor(ColorUtils.setAlphaComponent(textPaint.getColor(), 185));
                        textCounterPaint.getFontMetrics(counterFontMetrics);
                        float baseY = rect.centerY() - (counterFontMetrics.ascent + counterFontMetrics.descent) / 2f;
                        canvas.drawText(counterText, rect.left + dp(1), baseY, textCounterPaint);
                    }
                } else if ((counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_ACCENT
                        || counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_OUTLINE) && !editingCounter) {
                    final int accentColor = isM3Active ? m3.m3Accent(isDarkM3)
                            : Theme.getColor(tabLineColorKey, resourcesProvider);
                    final float badgeRadius = counterHeightPx / 2f;
                    final int savedColor = counterPaint.getColor();
                    final Paint.Style savedStyle = counterPaint.getStyle();
                    final float savedStroke = counterPaint.getStrokeWidth();
                    if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_OUTLINE) {
                        counterPaint.setStyle(Paint.Style.STROKE);
                        counterPaint.setStrokeWidth(dpf2(1.25f));
                        final int outlineColor = hasOpaqueActivePill
                                ? ColorUtils.blendARGB(accentColor, activeTabInk, lagramActiveProgress)
                                : accentColor;
                        counterPaint.setColor(ColorUtils.setAlphaComponent(outlineColor, 200));
                        canvas.drawRoundRect(rect, badgeRadius, badgeRadius, counterPaint);
                        textCounterPaint.setColor(outlineColor);
                    } else if (isM3Active) {
                        final int harmony = org.telegram.messenger.LagramConfig.folderTabsCounterHarmony;
                        final boolean selected = lagramActiveProgress >= 0.5f;
                        if (!selected && !org.telegram.messenger.LagramConfig.folderTabsIdleCounterAccent) {
                            counterPaint.setColor(m3.surfaceContainerHighest(isDarkM3));
                            textCounterPaint.setColor(m3.onSurface(isDarkM3));
                        } else if (selected && harmony == org.telegram.messenger.LagramConfig.FOLDER_HARMONY_ANALOG) {
                            counterPaint.setColor(m3.tertiary(isDarkM3));
                            textCounterPaint.setColor(m3.onTertiary(isDarkM3));
                        } else if (!selected || harmony == org.telegram.messenger.LagramConfig.FOLDER_HARMONY_TINT) {
                            counterPaint.setColor(m3.primaryContainer(isDarkM3));
                            textCounterPaint.setColor(m3.onPrimaryContainer(isDarkM3));
                        }
                        counterPaint.setStyle(Paint.Style.FILL);
                        canvas.drawRoundRect(rect, badgeRadius, badgeRadius, counterPaint);
                    } else {
                        ensureLagramColorCache(
                                accentColor,
                                lagramIndMode,
                                org.telegram.messenger.LagramConfig.folderTabsCounterHarmony,
                                isDarkM3,
                                org.telegram.messenger.LagramConfig.folderTabsIdleCounterAccent,
                                org.telegram.messenger.LagramConfig.folderTabsGlassAccentTint
                        );
                        counterPaint.setStyle(Paint.Style.FILL);
                        counterPaint.setColor(ColorUtils.blendARGB(lagramCachedIdleBadgeBg, lagramCachedActiveBadgeBg, lagramActiveProgress));
                        canvas.drawRoundRect(rect, badgeRadius, badgeRadius, counterPaint);
                        textCounterPaint.setColor(ColorUtils.blendARGB(lagramCachedIdleBadgeText, lagramCachedActiveBadgeText, lagramActiveProgress));
                    }
                    counterPaint.setColor(savedColor);
                    counterPaint.setStyle(savedStyle);
                    counterPaint.setStrokeWidth(savedStroke);
                    if (counterText != null) {
                        textCounterPaint.getFontMetrics(counterFontMetrics);
                        float baseY = rect.centerY() - (counterFontMetrics.ascent + counterFontMetrics.descent) / 2f;
                        canvas.drawText(counterText, rect.left + (rect.width() - counterWidth) / 2f, baseY, textCounterPaint);
                    }
                } else if ((counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_GLASS
                        || counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_FLOATING) && !editingCounter) {
                    final int savedColor = counterPaint.getColor();
                    final int savedAlpha = counterPaint.getAlpha();
                    final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                    final float badgeRadius = counterHeightPx / 2f;
                    if (hasOpaqueActivePill && lagramActiveProgress > 0f) {
                        counterPaint.setColor(ColorUtils.blendARGB(savedColor, activeTabInk, lagramActiveProgress));
                    }
                    counterPaint.setAlpha((int) (savedAlpha * (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_FLOATING ? (isDark ? 0.30f : 0.24f) : (isDark ? 0.26f : 0.18f))));
                    canvas.drawRoundRect(rect, badgeRadius, badgeRadius, counterPaint);
                    counterPaint.setColor(savedColor);
                    counterPaint.setAlpha(savedAlpha);
                    if (counterText != null) {
                        textCounterPaint.setColor(textPaint.getColor());
                        textCounterPaint.getFontMetrics(counterFontMetrics);
                        float baseY = rect.centerY() - (counterFontMetrics.ascent + counterFontMetrics.descent) / 2f;
                        canvas.drawText(counterText, rect.left + (rect.width() - counterWidth) / 2f, baseY, textCounterPaint);
                    }
                } else {
                canvas.drawRoundRect(rect, 11.5f * AndroidUtilities.density, 11.5f * AndroidUtilities.density, counterPaint);

                if (animateCounterReplace) {
                    float y = countTop;
                    if (inCounter != null) {
                        y += (counterHeightPx - (inCounter.getLineBottom(0) - inCounter.getLineTop(0))) / 2f;
                    } else if (outCounter != null) {
                        y += (counterHeightPx - (outCounter.getLineBottom(0) - outCounter.getLineTop(0))) / 2f;
                    } else if (stableCounter != null) {
                        y += (counterHeightPx - (stableCounter.getLineBottom(0) - stableCounter.getLineTop(0))) / 2f;
                    }
                    y -= dp(0.5f);

                    float alpha = 1f;
                    if (showRemove) {
                        alpha = (1.0f - editingStartAnimationProgress);
                    }
                    if (inCounter != null) {
                        canvas.save();
                        textCounterPaint.setAlpha((int) (255 * alpha * changeProgress));
                        canvas.translate(rect.left + (rect.width() - counterWidth) / 2, (1f - changeProgress) * dp(15) + y);
                        inCounter.draw(canvas);
                        canvas.restore();
                    }
                    if (outCounter != null) {
                        canvas.save();
                        textCounterPaint.setAlpha((int) (255 * alpha * (1f - changeProgress)));
                        canvas.translate(rect.left + (rect.width() - counterWidth) / 2, changeProgress * -dp(15) + y);
                        outCounter.draw(canvas);
                        canvas.restore();
                    }

                    if (stableCounter != null) {
                        canvas.save();
                        textCounterPaint.setAlpha((int) (255 * alpha));
                        canvas.translate(rect.left + (rect.width() - counterWidth) / 2, y);
                        stableCounter.draw(canvas);
                        canvas.restore();
                    }
                    textCounterPaint.setAlpha(255);
                } else {
                    if (counterText != null) {
                        if (showRemove) {
                            textCounterPaint.setAlpha((int) (255 * (1.0f - editingStartAnimationProgress)));
                        }
                        canvas.drawText(counterText, rect.left + (rect.width() - counterWidth) / 2, countTop + dp(12.5f), textCounterPaint);
                    }
                }
                }

                if (animateCounterEnter || animateCounterRemove) {
                    canvas.restore();
                }
                if (showRemove && (isEditing || editingStartAnimationProgress != 0)) {
                    deletePaint.setColor(textCounterPaint.getColor());
                    deletePaint.setAlpha((int) (255 * editingStartAnimationProgress));
                    int side = dp(3);
                    canvas.drawLine(rect.centerX() - side, rect.centerY() - side, rect.centerX() + side, rect.centerY() + side, deletePaint);
                    canvas.drawLine(rect.centerX() - side, rect.centerY() + side, rect.centerX() + side, rect.centerY() - side, deletePaint);
                }
            }
            if (reorderEnabled && editingAnimationProgress != 0) {
                canvas.restore();
            }

            textCounterPaint.setTextSize(savedCounterTextSize);
            lastTextX = textX;
            lastTabCount = currentTab.counter;
            lastTitleLayout = textLayout;
            lastTitle = currentText;
            lastTitleWidth = currentTab.titleWidth;
            lastCountWidth = countWidth;
            lastCounterWidth = counterWidth;
            lastTabWidth = tabWidth;
            lastWidth = getMeasuredWidth();

            if (currentTab.isLocked || progressToLocked != 0) {
                if (lockDrawable == null) {
                    lockDrawable = ContextCompat.getDrawable(getContext(), R.drawable.other_lockedfolders);
                }
                if (currentTab.isLocked && progressToLocked != 1f) {
                    progressToLocked += 16 / 150f;
                } else if (!currentTab.isLocked){
                    progressToLocked -= 16 / 150f;
                }
                progressToLocked = Utilities.clamp(progressToLocked, 1f, 0);
                int unactiveColor = Theme.getColor(unactiveTextColorKey, resourcesProvider);
                if (aUnactiveTextColorKey >= 0) {
                    unactiveColor = ColorUtils.blendARGB(unactiveColor, Theme.getColor(aUnactiveTextColorKey, resourcesProvider), animationValue);
                }
                if (lockDrawableColor != unactiveColor) {
                    lockDrawableColor = unactiveColor;
                    lockDrawable.setColorFilter(new PorterDuffColorFilter(unactiveColor, PorterDuff.Mode.MULTIPLY));
                }
                int iconX = (int) ((getMeasuredWidth() - lockDrawable.getIntrinsicWidth()) / 2f + locIconXOffset + centerShift);
                int iconY = getMeasuredHeight() - dp(12);
                lockDrawable.setBounds(iconX, iconY, iconX + lockDrawable.getIntrinsicWidth(), iconY + lockDrawable.getIntrinsicHeight());
                if (progressToLocked != 1f) {
                    canvas.save();
                    canvas.scale(progressToLocked, progressToLocked, lockDrawable.getBounds().centerX(), lockDrawable.getBounds().centerY());
                    lockDrawable.draw(canvas);
                    canvas.restore();
                } else {
                    lockDrawable.draw(canvas);
                }

            }
        }

        private boolean attached;
        @Override
        protected void onAttachedToWindow() {
            attached = true;
            super.onAttachedToWindow();
            textLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, textLayoutEmojis, textLayout);
            titleAnimateInLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, titleAnimateInLayoutEmojis, titleAnimateInLayout);
            titleAnimateOutLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, titleAnimateOutLayoutEmojis, titleAnimateOutLayout);
            titleAnimateStableLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, titleAnimateStableLayoutEmojis, titleAnimateStableLayout);
        }

        public boolean animateChange() {
            boolean changed = false;
            if (currentTab.counter != lastTabCount) {
                animateTabCounter = true;
                animateFromTabCount = lastTabCount;
                animateFromCountWidth = lastCountWidth;
                animateFromCounterWidth = lastCounterWidth;
                if (animateFromTabCount > 0 && currentTab.counter > 0) {
                    String oldStr = String.valueOf(animateFromTabCount);
                    String newStr = String.valueOf(currentTab.counter);

                    if (oldStr.length() == newStr.length()) {
                        SpannableStringBuilder oldSpannableStr = new SpannableStringBuilder(oldStr);
                        SpannableStringBuilder newSpannableStr = new SpannableStringBuilder(newStr);
                        SpannableStringBuilder stableStr = new SpannableStringBuilder(newStr);
                        for (int i = 0; i < oldStr.length(); i++) {
                            if (oldStr.charAt(i) == newStr.charAt(i)) {
                                oldSpannableStr.setSpan(new EmptyStubSpan(), i, i + 1, 0);
                                newSpannableStr.setSpan(new EmptyStubSpan(), i, i + 1, 0);
                            } else {
                                stableStr.setSpan(new EmptyStubSpan(), i, i + 1, 0);
                            }
                        }

                        int countOldWidth = (int) Math.ceil(Theme.dialogs_countTextPaint.measureText(oldStr));
                        outCounter = new StaticLayout(oldSpannableStr, textCounterPaint, countOldWidth, Layout.Alignment.ALIGN_CENTER, 1.0f, 0.0f, false);
                        stableCounter = new StaticLayout(stableStr, textCounterPaint, countOldWidth, Layout.Alignment.ALIGN_CENTER, 1.0f, 0.0f, false);
                        inCounter = new StaticLayout(newSpannableStr, textCounterPaint, countOldWidth, Layout.Alignment.ALIGN_CENTER, 1.0f, 0.0f, false);
                    } else {
                        int countOldWidth = (int) Math.ceil(Theme.dialogs_countTextPaint.measureText(oldStr));
                        outCounter = new StaticLayout(oldStr, textCounterPaint, countOldWidth, Layout.Alignment.ALIGN_CENTER, 1.0f, 0.0f, false);
                        int countNewWidth = (int) Math.ceil(Theme.dialogs_countTextPaint.measureText(newStr));
                        inCounter = new StaticLayout(newStr, textCounterPaint, countNewWidth, Layout.Alignment.ALIGN_CENTER, 1.0f, 0.0f, false);
                    }
                }
                changed = true;
            }

            int countWidth = measureLagramCounterWidth(currentTab.counter);
            int tabWidth = currentTab.titleWidth + (countWidth != 0 ? countWidth + dp(6) : 0);
            int textX = Math.round((getMeasuredWidth() - tabWidth) / 2f + lastCenterShift);

            if (textX != lastTextX) {
                animateTextX = true;
                animateFromTextX = lastTextX;
                changed = true;
            }

            if (lastTitle != null && !currentTab.title.equals(lastTitle)) {
                boolean animateOut;
                CharSequence maxStr;
                CharSequence substring;
                if (lastTitle.length() > currentTab.title.length()) {
                    animateOut = true;
                    maxStr = lastTitle;
                    substring = currentTab.title;
                } else {
                    animateOut = false;
                    maxStr = currentTab.title;
                    substring = lastTitle;
                }
                int startFrom = AndroidUtilities.charSequenceIndexOf(maxStr, substring);
                if (startFrom >= 0) {
                    CharSequence text = Emoji.replaceEmoji(maxStr, textPaint.getFontMetricsInt(), false);
                    SpannableStringBuilder inStr = new SpannableStringBuilder(text);
                    SpannableStringBuilder stabeStr = new SpannableStringBuilder(text);
                    if (startFrom != 0) {
                        stabeStr.setSpan(new EmptyStubSpan(), 0, startFrom, 0);
                    }
                    if (startFrom + substring.length() != maxStr.length()) {
                        stabeStr.setSpan(new EmptyStubSpan(), startFrom + substring.length(), maxStr.length(), 0);
                    }
                    inStr.setSpan(new EmptyStubSpan(), startFrom, startFrom + substring.length(), 0);

                    titleAnimateInLayout = new StaticLayout(inStr, textPaint, dp(400), Layout.Alignment.ALIGN_NORMAL, 1.0f, 0, false);
                    if (attached) titleAnimateInLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, titleAnimateInLayoutEmojis, titleAnimateInLayout);
                    titleAnimateStableLayout = new StaticLayout(stabeStr, textPaint, dp(400), Layout.Alignment.ALIGN_NORMAL, 1.0f, 0, false);
                    if (attached) titleAnimateStableLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, titleAnimateStableLayoutEmojis, titleAnimateStableLayout);
                    animateTextChange = true;
                    animateTextChangeOut = animateOut;
                    titleXOffset = startFrom == 0 ? 0 : -titleAnimateStableLayout.getPrimaryHorizontal(startFrom);
                    animateFromTitleWidth = lastTitleWidth;
                    titleAnimateOutLayout = null;
                    AnimatedEmojiSpan.release(this, titleAnimateOutLayoutEmojis);
                    changed = true;
                } else {
                    titleAnimateInLayout = new StaticLayout(currentTab.title, textPaint, dp(400), Layout.Alignment.ALIGN_NORMAL, 1.0f, 0, false);
                    if (attached) titleAnimateInLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, titleAnimateInLayoutEmojis, titleAnimateInLayout);
                    titleAnimateOutLayout = new StaticLayout(lastTitle, textPaint, dp(400), Layout.Alignment.ALIGN_NORMAL, 1.0f, 0, false);
                    if (attached) titleAnimateOutLayoutEmojis = AnimatedEmojiSpan.update(currentTab.noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, titleAnimateOutLayoutEmojis, titleAnimateOutLayout);
                    titleAnimateStableLayout = null;
                    AnimatedEmojiSpan.release(this, titleAnimateStableLayoutEmojis);
                    animateTextChange = true;
                    titleXOffset = 0;
                    animateFromTitleWidth = lastTitleWidth;
                    changed = true;
                }
            }

            if (tabWidth != lastTabWidth || getMeasuredWidth() != lastWidth) {
                animateTabWidth = true;
                animateFromTabWidth = lastTabWidth;
                animateFromWidth = lastWidth;
                changed = true;
            }

            return changed;
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setSelected(currentTab != null && selectedTabId != -1 && currentTab.id == selectedTabId);
            info.addAction(AccessibilityNodeInfo.ACTION_CLICK);
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, LocaleController.getString(R.string.AccDescrOpenMenu2)));
            if (currentTab != null) {
                StringBuilder sb = new StringBuilder();
                sb.append(currentTab.title);
                int unread = currentTab != null ? currentTab.counter : 0;
                if (unread > 0) {
                    sb.append("\n");
                    sb.append(LocaleController.formatPluralString("AccDescrUnreadCount", unread));
                }
                info.setContentDescription(sb);
            }
        }

        public void clearTransitionParams() {
            animateChange = false;
            animateTabCounter = false;
            animateCounterChange = false;
            animateTextChange = false;
            animateTextX = false;
            animateTabWidth = false;
            changeAnimator = null;
            invalidate();
        }

        public void shakeLockIcon(float x, int num) {
            if (num == 6) {
                locIconXOffset = 0;
                return;
            }
            AnimatorSet animatorSet = new AnimatorSet();
            ValueAnimator animator = ValueAnimator.ofFloat(0, dp(x));
            animator.addUpdateListener(animation -> {
                locIconXOffset = (float) animation.getAnimatedValue();
                invalidate();
            });
            animatorSet.playTogether(animator);
            animatorSet.setDuration(50);
            animatorSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    shakeLockIcon(num == 5 ? 0 : -x, num + 1);
                    locIconXOffset = 0;
                    invalidate();
                }
            });
            animatorSet.start();
        }
    }

    public final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textCounterPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics counterFontMetrics = new Paint.FontMetrics();
    private final Paint deletePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint counterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ColorFilter emojiColorFilter = new PorterDuffColorFilter(0, PorterDuff.Mode.SRC_IN);

    private final ArrayList<Tab> tabs = new ArrayList<>();

    private boolean isEditing;
    private long lastEditingAnimationTime;
    private boolean editingForwardAnimation;
    private float editingAnimationProgress;
    private float editingStartAnimationProgress;

    private AnimatorSet colorChangeAnimator;

    private boolean orderChanged;

    private boolean ignoreLayout;

    private final RecyclerListView listView;
    private int listViewPaddingH;

    private void updateLagramListViewPaddingH() {
        final int safeSide = Math.max(12, org.telegram.messenger.LagramConfig.homeChatMosaicSideMarginDp);
        final int target = Math.max(0, dp(safeSide - 4 - getLagramFolderGapDp() * 0.5f));
        if (target != listViewPaddingH || (listView != null && listView.getPaddingLeft() != target)) {
            listViewPaddingH = target;
            if (listView != null) {
                listView.setPadding(listViewPaddingH, 0, listViewPaddingH, 0);
            }
        }
    }
    private final LinearLayoutManager layoutManager;
    private final ListAdapter adapter;

    private FilterTabsViewDelegate delegate;

    private int currentPosition;
    private int selectedTabId = -1;
    private int allTabsWidth;

    private int additionalTabWidth;
    private int extraTabWidth;

    /** extra width added to every tab (and its selector) when there is no "All Chats" tab to spread them */
    public void setExtraTabWidth(int width) {
        if (extraTabWidth != width) {
            extraTabWidth = width;
            requestLayout();
        }
    }

    private boolean animatingIndicator;
    private float animatingIndicatorProgress;
    private int manualScrollingToPosition = -1;
    private int manualScrollingToId = -1;

    private int scrollingToChild = -1;
    private final GradientDrawable selectorDrawable;

    private int tabLineColorKey = Theme.key_actionBarTabLine;
    private int activeTextColorKey = Theme.key_actionBarTabActiveText;
    private int unactiveTextColorKey = Theme.key_actionBarTabUnactiveText;
    private int selectorColorKey = Theme.key_actionBarTabSelector;
    private int backgroundColorKey = Theme.key_actionBarDefault;
    private int aTabLineColorKey = -1;
    private int aActiveTextColorKey = -1;
    private int aUnactiveTextColorKey = -1;
    private int aBackgroundColorKey = -1;

    private int prevLayoutWidth;

    private boolean invalidated;

    private final CubicBezierInterpolator interpolator = CubicBezierInterpolator.EASE_OUT_QUINT;

    private final SparseIntArray positionToId = new SparseIntArray(5);
    private final SparseIntArray positionToStableId = new SparseIntArray(5);
    private final SparseIntArray idToPosition = new SparseIntArray(5);
    private final SparseIntArray positionToWidth = new SparseIntArray(5);
    private final SparseIntArray positionToCount = new SparseIntArray(5);
    private final SparseIntArray positionToX = new SparseIntArray(5);

    private boolean animationRunning;
    private long lastAnimationTime;
    private float animationTime;
    private int previousPosition;
    private int previousId;
    DefaultItemAnimator itemAnimator;
    private Drawable lockDrawable;
    private int lockDrawableColor;

    private final Runnable animationRunnable = new Runnable() {
        @Override
        public void run() {
            if (!animatingIndicator) {
                return;
            }
            long newTime = SystemClock.elapsedRealtime();
            if (lastAnimationTime == 0) {
                lastAnimationTime = newTime;
            }
            long dt = Math.max(0, Math.min(newTime - lastAnimationTime, 50));
            lastAnimationTime = newTime;
            final float animScale = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.getAnimationScale(getContext());
            if (animScale <= 0.01f) {
                animationTime = 1.0f;
            } else {
                animationTime += dt / ((float) org.telegram.ui.Components.blur3.drawable.LagramMotion.MICRO_DURATION_MS * animScale);
            }
            if (animationTime > 1.0f) {
                animationTime = 1.0f;
            }
            setAnimationIdicatorProgress((org.telegram.ui.Components.blur3.drawable.LagramMotion.expressive()
                    ? org.telegram.ui.Components.blur3.drawable.LagramMotion.EXPRESSIVE_DEFAULT_SPATIAL
                    : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.EMPHASIZED_DECELERATE).getInterpolation(animationTime));
            if (animationTime < 1.0f) {
                postOnAnimation(animationRunnable);
            } else {
                animatingIndicator = false;
                setEnabled(true);
                if (delegate != null) {
                    delegate.onPageScrolled(1.0f);
                }
            }
        }
    };

    private float animationValue;
    private final Property<FilterTabsView, Float> COLORS = new AnimationProperties.FloatProperty<FilterTabsView>("animationValue") {
        @Override
        public void setValue(FilterTabsView object, float value) {
            animationValue = value;

            int color1 = Theme.getColor(tabLineColorKey, resourcesProvider);
            int color2 = Theme.getColor(aTabLineColorKey, resourcesProvider);
            selectorDrawable.setColor(ColorUtils.blendARGB(color1, color2, value));

            listView.invalidateViews();
            listView.invalidate();
            object.invalidate();
        }

        @Override
        public Float get(FilterTabsView object) {
            return animationValue;
        }
    };

    public FilterTabsView(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        textCounterPaint.setTextSize(dpf2(11f));
        textCounterPaint.setTypeface(AndroidUtilities.bold());
        textPaint.setTextSize(dpf2(14f));
        textPaint.setTypeface(AndroidUtilities.bold());
        deletePaint.setStyle(Paint.Style.STROKE);
        deletePaint.setStrokeCap(Paint.Cap.ROUND);
        deletePaint.setStrokeWidth(dp(1.5f));

        selectorDrawable = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, null);
        float rad = AndroidUtilities.dpf2(14);
        selectorDrawable.setCornerRadii(new float[]{rad, rad, rad, rad, rad, rad, rad, rad});
        selectorDrawable.setColor(Theme.getColor(tabLineColorKey, resourcesProvider));

        setHorizontalScrollBarEnabled(false);
        listView = new RecyclerListView(context) {
            @Override
            public void setAlpha(float alpha) {
                super.setAlpha(alpha);
                FilterTabsView.this.invalidate();
            }

            @Override
            protected boolean allowSelectChildAtPosition(View child) {
                return FilterTabsView.this.isEnabled() && delegate.canPerformActions();
            }

            @Override
            protected boolean drawsOwnItemSelector() {
                return usesPearlFolderPill();
            }

            @Override
            protected boolean canHighlightChildAt(View child, float x, float y) {
                if (isEditing) {
                    TabView tabView = (TabView) child;
                    int side = dp(6);
                    if (tabView.rect.left - side < x && tabView.rect.right + side > x) {
                        return false;
                    }
                }
                return super.canHighlightChildAt(child, x, y);
            }
        };
        listView.setClipChildren(false);
        itemAnimator = new DefaultItemAnimator() {

            @Override
            public void runPendingAnimations() {
                boolean removalsPending = !mPendingRemovals.isEmpty();
                boolean movesPending = !mPendingMoves.isEmpty();
                boolean changesPending = !mPendingChanges.isEmpty();
                boolean additionsPending = !mPendingAdditions.isEmpty();
                if (removalsPending || movesPending || additionsPending || changesPending) {
                    ValueAnimator valueAnimator = ValueAnimator.ofFloat(0.1f);
                    valueAnimator.addUpdateListener(valueAnimator12 -> {
                        listView.invalidate();
                        invalidate();
                    });
                    valueAnimator.setDuration(getMoveDuration());
                    valueAnimator.start();
                }
                super.runPendingAnimations();
            }

            @Override
            public boolean animateMove(RecyclerView.ViewHolder holder, ItemHolderInfo info, int fromX, int fromY, int toX, int toY) {
                if (holder.itemView instanceof TabView) {
                    final View view = holder.itemView;
                    fromX += (int) holder.itemView.getTranslationX();
                    fromY += (int) holder.itemView.getTranslationY();
                    resetAnimation(holder);
                    int deltaX = toX - fromX;
                    int deltaY = toY - fromY;
                    if (deltaX != 0) {
                        view.setTranslationX(-deltaX);
                    }
                    if (deltaY != 0) {
                        view.setTranslationY(-deltaY);
                    }

                    TabView tabView = (TabView) holder.itemView;
                    boolean animateChange = tabView.animateChange();
                    if (animateChange) {
                        tabView.changeProgress = 0;
                        tabView.animateChange = true;
                        listView.invalidate();
                        invalidate();
                    }

                    if (deltaX == 0 && deltaY == 0 && !animateChange) {
                        dispatchMoveFinished(holder);
                        return false;
                    }

                    mPendingMoves.add(new MoveInfo(holder, fromX, fromY, toX, toY));
                    return true;
                }
                return super.animateMove(holder, info, fromX, fromY, toX, toY);
            }

            @Override
            protected void animateMoveImpl(RecyclerView.ViewHolder holder, MoveInfo moveInfo) {
                super.animateMoveImpl(holder, moveInfo);
                if (holder.itemView instanceof TabView) {
                    TabView tabView = (TabView) holder.itemView;
                    if (tabView.animateChange) {
                        if (tabView.changeAnimator != null) {
                            tabView.changeAnimator.removeAllListeners();
                            tabView.changeAnimator.removeAllUpdateListeners();
                            tabView.changeAnimator.cancel();
                        }
                        ValueAnimator valueAnimator = ValueAnimator.ofFloat(0, 1f);
                        valueAnimator.addUpdateListener(valueAnimator1 -> {
                            tabView.changeProgress = (float) valueAnimator1.getAnimatedValue();
                            tabView.invalidate();
                        });
                        valueAnimator.addListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                tabView.clearTransitionParams();
                            }
                        });
                        tabView.changeAnimator = valueAnimator;
                        valueAnimator.setDuration(getMoveDuration());
                        valueAnimator.start();
                    }
                }
            }

            @Override
            public void onMoveFinished(RecyclerView.ViewHolder item) {
                super.onMoveFinished(item);
                item.itemView.setTranslationX(0);
                if (item.itemView instanceof TabView) {
                    ((TabView) item.itemView).clearTransitionParams();
                }
            }

            @Override
            public void endAnimation(RecyclerView.ViewHolder item) {
                super.endAnimation(item);
                item.itemView.setTranslationX(0);
                if (item.itemView instanceof TabView) {
                    ((TabView) item.itemView).clearTransitionParams();
                }
            }
        };
        itemAnimator.setDelayAnimations(false);
        listView.setItemAnimator(itemAnimator);
        listView.setSelectorType(9);
        listView.setSelectorRadius(6);
        ThemeBind.listSelectorColor(listView, selectorColorKey, resourcesProvider);
        listView.setLayoutManager(layoutManager = new LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false) {

            @Override
            public boolean supportsPredictiveItemAnimations() {
                return true;
            }

            @Override
            public void smoothScrollToPosition(RecyclerView recyclerView, RecyclerView.State state, int position) {
                LinearSmoothScroller linearSmoothScroller = new LinearSmoothScroller(recyclerView.getContext()) {
                    @Override
                    protected void onTargetFound(View targetView, RecyclerView.State state, Action action) {
                        int dx = calculateDxToMakeVisible(targetView, getHorizontalSnapPreference());
                        if (dx > 0 || dx == 0 && targetView.getLeft() - dp(21) < 0) {
                            dx += dp(60);
                        } else if (dx < 0 || dx == 0 && targetView.getRight() + dp(21) > getMeasuredWidth()) {
                            dx -= dp(60);
                        }

                        final int dy = calculateDyToMakeVisible(targetView, getVerticalSnapPreference());
                        final int distance = (int) Math.sqrt(dx * dx + dy * dy);
                        final int time = Math.max(180, calculateTimeForDeceleration(distance));
                        if (time > 0) {
                            action.update(-dx, -dy, time, mDecelerateInterpolator);
                        }
                    }
                };
                linearSmoothScroller.setTargetPosition(position);
                startSmoothScroll(linearSmoothScroller);
            }

            @Override
            public int scrollHorizontallyBy(int dx, RecyclerView.Recycler recycler, RecyclerView.State state) {
                if (delegate.isTabMenuVisible()) {
                    dx = 0;
                }
                return super.scrollHorizontallyBy(dx, recycler, state);
            }
        });
        ItemTouchHelper itemTouchHelper = new ItemTouchHelper(new TouchHelperCallback());
        itemTouchHelper.attachToRecyclerView(listView);
        updateLagramListViewPaddingH();
        listView.setClipToPadding(false);
        listView.setDrawSelectorBehind(true);
        adapter = new ListAdapter(context);
        adapter.setHasStableIds(true);
        listView.setAdapter(adapter);

        listView.setOnItemClickListener((view, position, x, y) -> {
            if (!delegate.canPerformActions()) {
                return;
            }
            TabView tabView = (TabView) view;
            if (isEditing) {
                if (position != 0) {
                    int side = dp(6);
                    if (tabView.rect.left - side < x && tabView.rect.right + side > x) {
                        delegate.onDeletePressed(tabView.currentTab.id);
                    }
                }
                return;
            }
            if (position == currentPosition) {
                if (delegate != null) {
                    delegate.onSamePageSelected();
                }
                return;
            }
            if (org.telegram.ui.Components.blur3.drawable.LagramMotion.expressive()) {
                org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.playConnectedTabSpring(listView, tabView, null);
            }
            scrollToTab(tabView.currentTab, position);
        });
        listView.setOnItemLongClickListener((view, position) -> {
            if (!delegate.canPerformActions() || isEditing || !delegate.didSelectTab((TabView) view, position == currentPosition)) {
                return false;
            }
            listView.hideSelector(true);
            return true;
        });
        listView.setOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                listView.invalidate();
                invalidate();
            }
        });
        listView.setAdaptiveOverScroll();
        addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, TABS_HEIGHT_DP, Gravity.TOP));
    }

    // "Show All Chats" banner under the tabs, in the same glass pill, while a tab shows only unread chats
    public static final int TABS_HEIGHT_DP = 38;
    public static final int UNREAD_ONLY_BANNER_HEIGHT_DP = 48;

    private UnreadOnlyBanner unreadOnlyBanner;
    private boolean unreadOnlyBannerVisible;
    private float unreadOnlyBannerProgress;
    private ValueAnimator unreadOnlyBannerAnimator;
    private Runnable onUnreadOnlyBannerClick;
    private Runnable onUnreadOnlyBannerHeightChanged;

    private class UnreadOnlyBanner extends FrameLayout {
        private final ImageView iconView;
        private final TextView titleView;
        private final TextView subtitleView;

        UnreadOnlyBanner(Context context) {
            super(context);
            iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.CENTER);
            iconView.setImageResource(R.drawable.msg_markunread);
            addView(iconView, LayoutHelper.createFrame(48, 48, Gravity.LEFT | Gravity.CENTER_VERTICAL, 6, 0, 0, 0));

            final LinearLayout textLayout = new LinearLayout(context);
            textLayout.setOrientation(LinearLayout.VERTICAL);
            textLayout.setGravity(Gravity.CENTER_HORIZONTAL);

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setSingleLine();
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            titleView.setText(LocaleController.getString(R.string.FilterShowAllChats));
            textLayout.addView(titleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));

            subtitleView = new TextView(context);
            subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            subtitleView.setSingleLine();
            subtitleView.setEllipsize(TextUtils.TruncateAt.END);
            subtitleView.setText(LocaleController.getString(R.string.FilterUnreadOnlyShown));
            textLayout.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 1, 0, 0));

            addView(textLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 56, 0, 56, 0));

            setContentDescription(LocaleController.getString(R.string.FilterShowAllChats) + ", " + LocaleController.getString(R.string.FilterUnreadOnlyShown));
            setOnClickListener(v -> {
                if (unreadOnlyBannerVisible && onUnreadOnlyBannerClick != null) {
                    onUnreadOnlyBannerClick.run();
                }
            });
            updateColors();
        }

        void updateColors() {
            final int textColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            iconView.setColorFilter(new PorterDuffColorFilter(textColor, PorterDuff.Mode.SRC_IN));
            titleView.setTextColor(textColor);
            subtitleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
            setBackground(Theme.getSelectorDrawable(Theme.getColor(Theme.key_listSelector, resourcesProvider), false));
        }
    }

    public void setOnUnreadOnlyBannerListeners(Runnable onClick, Runnable onHeightChanged) {
        onUnreadOnlyBannerClick = onClick;
        onUnreadOnlyBannerHeightChanged = onHeightChanged;
    }

    public void setUnreadOnlyBannerVisible(boolean visible, boolean animated) {
        if (unreadOnlyBannerVisible == visible && (animated || unreadOnlyBannerAnimator == null)) {
            return;
        }
        unreadOnlyBannerVisible = visible;
        if (visible && unreadOnlyBanner == null) {
            unreadOnlyBanner = new UnreadOnlyBanner(getContext());
            final int initialTabsH = getLagramEffectiveTabsHeightDp();
            addView(unreadOnlyBanner, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, UNREAD_ONLY_BANNER_HEIGHT_DP, Gravity.TOP, 0, initialTabsH, 0, 0));
        }
        if (unreadOnlyBannerAnimator != null) {
            unreadOnlyBannerAnimator.cancel();
            unreadOnlyBannerAnimator = null;
        }
        final float to = visible ? 1f : 0f;
        if (!animated || unreadOnlyBannerProgress == to) {
            setUnreadOnlyBannerProgress(to);
            return;
        }
        unreadOnlyBannerAnimator = ValueAnimator.ofFloat(unreadOnlyBannerProgress, to);
        unreadOnlyBannerAnimator.addUpdateListener(a -> setUnreadOnlyBannerProgress((float) a.getAnimatedValue()));
        unreadOnlyBannerAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (unreadOnlyBannerAnimator == animation) {
                    unreadOnlyBannerAnimator = null;
                }
            }
        });
        unreadOnlyBannerAnimator.setDuration(320);
        unreadOnlyBannerAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        unreadOnlyBannerAnimator.start();
    }

    private void setUnreadOnlyBannerProgress(float progress) {
        if (unreadOnlyBannerProgress == progress) {
            return;
        }
        unreadOnlyBannerProgress = progress;
        if (unreadOnlyBanner != null) {
            unreadOnlyBanner.setAlpha(progress);
            unreadOnlyBanner.setVisibility(progress > 0 ? VISIBLE : GONE);
            unreadOnlyBanner.setClickable(unreadOnlyBannerVisible);
        }
        requestLayout();
        invalidate();
        if (onUnreadOnlyBannerHeightChanged != null) {
            onUnreadOnlyBannerHeightChanged.run();
        }
    }

    public boolean isUnreadOnlyBannerVisible() {
        return unreadOnlyBannerVisible;
    }

    /** the animated extra height of the pill taken by the banner, px */
    public float getUnreadOnlyBannerHeight() {
        return dp(UNREAD_ONLY_BANNER_HEIGHT_DP) * unreadOnlyBannerProgress;
    }

    public void setDelegate(FilterTabsViewDelegate filterTabsViewDelegate) {
        delegate = filterTabsViewDelegate;
    }

    public boolean isAnimatingIndicator() {
        return animatingIndicator;
    }

    public void stopAnimatingIndicator() {
        animatingIndicator = false;
    }

    BlurredBackgroundDrawable blurredBackgroundDrawable;

    public void setBlurredBackground(BlurredBackgroundDrawable drawable) {
        blurredBackgroundDrawable = drawable;
        applyLagramContainerStyle();
    }

    private int lastAppliedContainerMode = -1;
    private boolean lastAppliedGraphite;
    private boolean lastAppliedContainerPearl;
    private boolean lastAppliedContainerM3;
    private int lastAppliedContainerBgColor = 0;
    private int lastAppliedContainerAccent = 0;
    private boolean lastAppliedContainerDark = false;
    private boolean lastAppliedContainerGlass = true;
    private Drawable lastAppliedContainerBlur = null;

    public void applyLagramContainerStyle() {
        org.telegram.messenger.LagramConfig.ensureLoaded();
        final int mode = org.telegram.messenger.LagramConfig.folderTabsContainer;
        final boolean isPearl = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
        final boolean isM3 = org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled();
        final boolean glassOn = isPearl || org.telegram.messenger.LagramConfig.folderTabsGlassEnabled;
        final boolean graphite = LagramGraphite.enabled();
        final boolean isDark = graphite ? LagramGraphite.dark(resourcesProvider)
                : (resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark());
        final int bgColor = graphite ? LagramGraphite.surface(isDark) : Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        final int accent = Theme.getColor(tabLineColorKey, resourcesProvider);
        if (mode == lastAppliedContainerMode
                && graphite == lastAppliedGraphite
                && isPearl == lastAppliedContainerPearl
                && isM3 == lastAppliedContainerM3
                && glassOn == lastAppliedContainerGlass
                && isDark == lastAppliedContainerDark
                && bgColor == lastAppliedContainerBgColor
                && accent == lastAppliedContainerAccent
                && blurredBackgroundDrawable == lastAppliedContainerBlur) {
            invalidate();
            if (listView != null) {
                listView.invalidate();
                for (int i = 0; i < listView.getChildCount(); i++) {
                    listView.getChildAt(i).invalidate();
                }
            }
            return;
        }
        lastAppliedContainerMode = mode;
        lastAppliedGraphite = graphite;
        lastAppliedContainerPearl = isPearl;
        lastAppliedContainerM3 = isM3;
        lastAppliedContainerGlass = glassOn;
        lastAppliedContainerDark = isDark;
        lastAppliedContainerBgColor = bgColor;
        lastAppliedContainerAccent = accent;
        lastAppliedContainerBlur = blurredBackgroundDrawable;

        boolean transparent = mode == org.telegram.messenger.LagramConfig.FOLDER_CONTAINER_TRANSPARENT;
        if (blurredBackgroundDrawable != null) blurredBackgroundDrawable.setSegmentSource(transparent && isPearl);
        if (transparent) {
            setBackground(isPearl ? blurredBackgroundDrawable : null);
        } else if (mode == org.telegram.messenger.LagramConfig.FOLDER_CONTAINER_FLAT) {
            setBackground(Theme.createRoundRectDrawable(dp(14), bgColor));
        } else if (mode == org.telegram.messenger.LagramConfig.FOLDER_CONTAINER_TINTED) {
            android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
            gd.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            gd.setCornerRadius(dp(20));
            if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
                gd.setColor(LagramGraphite.surface(isDark));
            } else {
                gd.setColor(ColorUtils.setAlphaComponent(accent, isDark ? 34 : 26));
                if (!isM3 && !isPearl) {
                    gd.setStroke(dp(1), ColorUtils.setAlphaComponent(accent, isDark ? 72 : 56));
                }
            }
            setBackground(gd);
        } else if (glassOn && blurredBackgroundDrawable != null) {
            setBackground(blurredBackgroundDrawable);
        } else {
            android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
            gd.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            gd.setCornerRadius(dp(20));
            if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
                gd.setColor(LagramGraphite.surface(isDark));
            } else {
                gd.setColor(glassOn ? ColorUtils.setAlphaComponent(bgColor, isDark ? 205 : 225) : bgColor);
                if (!isM3 && !isPearl) {
                    gd.setStroke(dp(1), isDark ? (glassOn ? 0x38FFFFFF : 0x1FFFFFFF) : (glassOn ? 0x26000000 : 0x18000000));
                }
            }
            setBackground(gd);
        }
        updateLagramClipPath(getMeasuredWidth(), getMeasuredHeight());
        invalidate();
        if (listView != null) {
            listView.invalidateViews();
        }
        requestLayout();
    }

    private boolean folderTracking;
    private boolean folderDragging;
    private float folderDownX;
    private float folderDownY;
    private int folderDragLeftId = -1;
    private int folderDragRightId = -1;
    private float folderDragFrac;
    private int folderDragTargetPos = -1;

    private boolean canDragFoldersDirectly() {
        return usesPearlFolderPill()
                && !isEditing
                && isEnabled()
                && delegate != null
                && delegate.canPerformActions()
                && tabs.size() >= 2
                && !listView.canScrollHorizontally(-1)
                && !listView.canScrollHorizontally(1);
    }

    private void invalidateVisibleFolderTabs() {
        for (int i = 0, n = listView.getChildCount(); i < n; i++) {
            listView.getChildAt(i).invalidate();
        }
        listView.invalidate();
        invalidate();
    }

    private void updateFolderDrag(float rawX) {
        final int count = listView.getChildCount();
        if (count <= 0) {
            return;
        }
        final float listLeft = listView.getLeft() + listView.getTranslationX();
        final float x = rawX - listLeft;
        TabView leftTv = null;
        TabView rightTv = null;
        float leftCx = -Float.MAX_VALUE;
        float rightCx = Float.MAX_VALUE;
        TabView nearest = null;
        float nearestDist = Float.MAX_VALUE;
        float minCx = Float.MAX_VALUE;
        float maxCx = -Float.MAX_VALUE;

        for (int i = 0; i < count; i++) {
            final View child = listView.getChildAt(i);
            if (!(child instanceof TabView)) {
                continue;
            }
            final TabView tv = (TabView) child;
            if (tv.currentTab == null || tv.currentTab.isLocked || tv.getMeasuredWidth() <= 0) {
                continue;
            }
            final float cx = tv.getX() + tv.getMeasuredWidth() * 0.5f;
            if (cx < minCx) minCx = cx;
            if (cx > maxCx) maxCx = cx;
        }
        if (minCx > maxCx) {
            return;
        }
        final float clampedX = Math.max(minCx, Math.min(maxCx, x));
        for (int i = 0; i < count; i++) {
            final View child = listView.getChildAt(i);
            if (!(child instanceof TabView)) {
                continue;
            }
            final TabView tv = (TabView) child;
            if (tv.currentTab == null || tv.currentTab.isLocked || tv.getMeasuredWidth() <= 0) {
                continue;
            }
            final float cx = tv.getX() + tv.getMeasuredWidth() * 0.5f;
            final float dist = Math.abs(cx - clampedX);
            if (dist < nearestDist) {
                nearestDist = dist;
                nearest = tv;
            }
            if (cx <= clampedX && cx > leftCx) {
                leftCx = cx;
                leftTv = tv;
            }
            if (cx >= clampedX && cx < rightCx) {
                rightCx = cx;
                rightTv = tv;
            }
        }
        if (leftTv == null && rightTv == null) {
            return;
        }
        if (leftTv == null) {
            leftTv = rightTv;
            folderDragFrac = 0f;
        } else if (rightTv == null || leftTv == rightTv || Math.abs(rightCx - leftCx) < 0.5f) {
            rightTv = leftTv;
            folderDragFrac = 1f;
        } else {
            folderDragFrac = org.telegram.ui.Components.blur3.drawable.LagramMotion.clamp01((clampedX - leftCx) / (rightCx - leftCx));
        }
        folderDragLeftId = leftTv.currentTab.id;
        folderDragRightId = rightTv.currentTab.id;
        if (nearest != null) {
            final int pos = idToPosition.get(nearest.currentTab.id, -1);
            if (pos >= 0 && pos != folderDragTargetPos) {
                folderDragTargetPos = pos;
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            }
        }
        invalidateVisibleFolderTabs();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        final int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            folderDownX = ev.getX();
            folderDownY = ev.getY();
            folderTracking = ev.getY() <= listView.getBottom() && canDragFoldersDirectly();
        } else if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_CANCEL) {
            folderTracking = false;
        }
        if (folderTracking && !folderDragging && action == MotionEvent.ACTION_MOVE) {
            final float dx = Math.abs(ev.getX() - folderDownX);
            final float dy = Math.abs(ev.getY() - folderDownY);
            final int slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (dy > slop && dy > dx) {
                folderTracking = false;
            } else if (dx > slop && dx > dy && canDragFoldersDirectly()) {
                folderDragging = true;
                folderDragTargetPos = currentPosition;
                folderDragLeftId = selectedTabId;
                folderDragRightId = selectedTabId;
                folderDragFrac = 1f;
                final MotionEvent cancel = MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
            }
        }
        if (folderDragging) {
            if (action != MotionEvent.ACTION_CANCEL && action != MotionEvent.ACTION_POINTER_DOWN) {
                updateFolderDrag(ev.getX());
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
                final int commitPos = action == MotionEvent.ACTION_UP ? folderDragTargetPos : -1;
                final int prevLeftId = folderDragLeftId;
                final int prevRightId = folderDragRightId;
                final float releaseFrac = folderDragFrac;
                folderDragging = false;
                folderTracking = false;
                folderDragTargetPos = -1;
                folderDragLeftId = -1;
                folderDragRightId = -1;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                if (commitPos >= 0 && commitPos < tabs.size()) {
                    final Tab commitTab = tabs.get(commitPos);
                    final RecyclerView.ViewHolder vh = listView.findViewHolderForAdapterPosition(commitPos);
                    if (vh != null && vh.itemView instanceof TabView && org.telegram.ui.Components.blur3.drawable.LagramMotion.expressive()) {
                        org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.playConnectedTabSpring(listView, vh.itemView, null);
                    }
                    if (commitPos != currentPosition && !commitTab.isLocked) {
                        float startP = 0f;
                        if (commitTab.id == prevRightId && prevLeftId != prevRightId) {
                            startP = releaseFrac;
                        } else if (commitTab.id == prevLeftId && prevLeftId != prevRightId) {
                            startP = 1f - releaseFrac;
                        }
                        scrollToTabFromDrag(commitTab, commitPos, startP);
                    } else {
                        invalidateVisibleFolderTabs();
                    }
                } else {
                    invalidateVisibleFolderTabs();
                }
            }
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    private void scrollToTabFromDrag(Tab tab, int position, float startProgress) {
        scrollToTab(tab, position);
        if (animatingIndicator && startProgress > 0.02f && startProgress < 0.98f) {
            animationTime = org.telegram.ui.Components.blur3.drawable.LagramMotion.clamp01(startProgress * 0.72f);
            animatingIndicatorProgress = startProgress;
        }
    }

    public void scrollToTab(Tab tab, int position) {
        if (tab.isLocked) {
            if (delegate != null) {
                delegate.onPageSelected(tab, false);
            }
            return;
        }
        boolean scrollingForward = currentPosition < position;
        scrollingToChild = -1;
        previousPosition = currentPosition;
        previousId = selectedTabId;
        currentPosition = position;
        selectedTabId = tab.id;

        if (animatingIndicator) {
            removeCallbacks(animationRunnable);
            animatingIndicator = false;
        }

        animationTime = 0;
        lastAnimationTime = SystemClock.elapsedRealtime();
        animatingIndicatorProgress = 0;
        animatingIndicator = true;
        setEnabled(false);

        postOnAnimation(animationRunnable);

        if (delegate != null) {
            delegate.onPageSelected(tab, scrollingForward);
        }
        scrollToChild(position);
    }

    public void selectFirstTab() {
        if (tabs.isEmpty()) {
            return;
        }
        scrollToTab(tabs.get(0), 0);
    }

    public boolean isFirstTab() {
        return currentPosition <= 0;
    }

    public void selectLastTab() {
        if (tabs.isEmpty()) {
            return;
        }
        scrollToTab(tabs.get(tabs.size() - 1), tabs.size() - 1);
    }

    public void setAnimationIdicatorProgress(float value) {
        animatingIndicatorProgress = value;
        listView.invalidateViews();
        listView.invalidate();
        invalidate();
        if (delegate != null) {
            delegate.onPageScrolled(org.telegram.ui.Components.blur3.drawable.LagramMotion.clamp01(value));
        }
    }

    public Drawable getSelectorDrawable() {
        return selectorDrawable;
    }

    public RecyclerListView getTabsContainer() {
        return listView;
    }

    public int getNextPageId(boolean forward) {
        return positionToId.get(currentPosition + (forward ? 1 : -1), -1);
    }

    public void removeTabs() {
        tabs.clear();
        positionToId.clear();
        positionToStableId.clear();
        idToPosition.clear();
        positionToWidth.clear();
        positionToCount.clear();
        positionToX.clear();
        allTabsWidth = 0;
    }

    public boolean hasTab(int id) {
        return idToPosition.get(id, -1) != -1;
    }

    public void resetTabId() {
        selectedTabId = -1;
    }

    public CharSequence text(String t, ArrayList<TLRPC.MessageEntity> e)  {
        CharSequence title = new SpannableStringBuilder(t);
        title = Emoji.replaceEmoji(title, textPaint.getFontMetricsInt(), false);
        title = MessageObject.replaceAnimatedEmoji(title, e, textPaint.getFontMetricsInt());
        return title;
    }

    public static int resolveLagramFolderIconRes(MessagesController.DialogFilter filter, boolean isDefault) {
        if (isDefault || filter == null) {
            return R.drawable.msg_discussion;
        }
        final int fl = filter.flags;
        final int includeFlags = fl & MessagesController.DIALOG_FILTER_FLAG_ALL_CHATS;
        if ((fl & MessagesController.DIALOG_FILTER_FLAG_ONLY_ARCHIVED) != 0) {
            return R.drawable.msg_folders_archive;
        }
        if (includeFlags == MessagesController.DIALOG_FILTER_FLAG_ALL_CHATS) {
            if ((fl & MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_READ) != 0) {
                return R.drawable.msg_folders_read;
            }
            if ((fl & MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_MUTED) != 0) {
                return R.drawable.msg_folders_muted;
            }
            return R.drawable.msg_discussion;
        }
        if (includeFlags == MessagesController.DIALOG_FILTER_FLAG_BOTS) {
            return R.drawable.msg_folders_bots;
        }
        if (includeFlags == MessagesController.DIALOG_FILTER_FLAG_GROUPS) {
            return R.drawable.msg_folders_groups;
        }
        if (includeFlags == MessagesController.DIALOG_FILTER_FLAG_CHANNELS) {
            return R.drawable.msg_folders_channels;
        }
        if (includeFlags == MessagesController.DIALOG_FILTER_FLAG_CONTACTS
                || includeFlags == MessagesController.DIALOG_FILTER_FLAG_NON_CONTACTS
                || includeFlags == (MessagesController.DIALOG_FILTER_FLAG_CONTACTS | MessagesController.DIALOG_FILTER_FLAG_NON_CONTACTS)) {
            return R.drawable.msg_folders_private;
        }
        if ((fl & MessagesController.DIALOG_FILTER_FLAG_BOTS) != 0
                && (fl & (MessagesController.DIALOG_FILTER_FLAG_GROUPS | MessagesController.DIALOG_FILTER_FLAG_CHANNELS)) == 0) {
            return R.drawable.msg_folders_bots;
        }
        if ((fl & MessagesController.DIALOG_FILTER_FLAG_CHANNELS) != 0
                && (fl & MessagesController.DIALOG_FILTER_FLAG_GROUPS) == 0) {
            return R.drawable.msg_folders_channels;
        }
        if ((fl & MessagesController.DIALOG_FILTER_FLAG_GROUPS) != 0) {
            return R.drawable.msg_folders_groups;
        }
        if ((fl & (MessagesController.DIALOG_FILTER_FLAG_CONTACTS | MessagesController.DIALOG_FILTER_FLAG_NON_CONTACTS)) != 0) {
            return R.drawable.msg_folders_private;
        }
        return R.drawable.msg_folders;
    }

    private CharSequence buildLagramFolderTitle(int iconRes, CharSequence baseTitle, int tabStyle) {
        if (tabStyle == LagramConfig.FOLDER_TABS_TEXT_ONLY || tabStyle == LagramConfig.FOLDER_TABS_VERTICAL) {
            return baseTitle;
        }
        final boolean iconOnly = tabStyle == LagramConfig.FOLDER_TABS_ICON_ONLY;
        final SpannableStringBuilder sb = new SpannableStringBuilder(" ");
        final ColoredImageSpan span = new ColoredImageSpan(iconRes, ColoredImageSpan.ALIGN_CENTER);
        span.setSize(dp(LagramConfig.carbonFolderIcon));
        span.setTranslateY(dp(0.5f));
        sb.setSpan(span, 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (!iconOnly) {
            sb.append(" ");
            sb.append(baseTitle);
        }
        return sb;
    }

    public void addLagramFolders(ArrayList<MessagesController.DialogFilter> filters) {
        addLagramFolders(filters, org.telegram.messenger.UserConfig.selectedAccount);
    }

    public void addLagramFolders(ArrayList<MessagesController.DialogFilter> filters, int account) {
        LagramConfig.ensureLoaded();
        cachedAllTitleStyle = -1;
        textPaint.setTextSize(dpf2(LagramConfig.carbonFolderText));
        int tabStyle = LagramConfig.folderTabsStyle;
        for (int a : org.telegram.ui.lagram.CarbonFolders.visible(filters, account)) {
            final MessagesController.DialogFilter filter = filters.get(a);
            if (filter.isDefault()) {
                CharSequence baseTitle = LocaleController.getString(R.string.FilterAllChats);
                CharSequence title = buildLagramFolderTitle(resolveLagramFolderIconRes(filter, true), baseTitle, tabStyle);
                addTab(a, 0, title, false, true, filter.locked);
            } else {
                CharSequence baseTitle = text(filter.name, filter.entities);
                CharSequence title = buildLagramFolderTitle(resolveLagramFolderIconRes(filter, false), baseTitle, tabStyle);
                addTab(a, filter.localId, title, filter.title_noanimate, false, filter.locked);
            }
            if (tabStyle == LagramConfig.FOLDER_TABS_VERTICAL)
                tabs.get(tabs.size()-1).verticalIcon = resolveLagramFolderIconRes(filter,filter.isDefault());
        }
    }

    public void addTab(int id, int stableId, String text, ArrayList<TLRPC.MessageEntity> entities, boolean noanimate, boolean isDefault, boolean isLocked) {
        int position = tabs.size();
        if (position == 0 && selectedTabId == -1) {
            selectedTabId = id;
        }
        positionToId.put(position, id);
        positionToStableId.put(position, stableId);
        idToPosition.put(id, position);
        if (selectedTabId != -1 && selectedTabId == id) {
            currentPosition = position;
        }

        Tab tab = new Tab(id, text(text, entities), noanimate);
        tab.isDefault = isDefault;
        tab.isLocked = isLocked;
        allTabsWidth += tab.getWidth(true) + dp(getLagramTabPaddingWidthDp());
        tabs.add(tab);
    }

    public void addTab(int id, int stableId, CharSequence text, boolean noanimate, boolean isDefault, boolean isLocked) {
        int position = tabs.size();
        if (position == 0 && selectedTabId == -1) {
            selectedTabId = id;
        }
        positionToId.put(position, id);
        positionToStableId.put(position, stableId);
        idToPosition.put(id, position);
        if (selectedTabId != -1 && selectedTabId == id) {
            currentPosition = position;
        }

        Tab tab = new Tab(id, text, noanimate);
        tab.isDefault = isDefault;
        tab.isLocked = isLocked;
        allTabsWidth += tab.getWidth(true) + dp(getLagramTabPaddingWidthDp());
        tabs.add(tab);
    }

    public int getTabsCount() {
        return tabs.size();
    }

    public Tab getTab(int i) {
        if (i < 0 || i >= getTabsCount()) {
            return null;
        }
        return tabs.get(i);
    }

    public void finishAddingTabs(boolean animated) {
        listView.setItemAnimator(animated ? itemAnimator : null);
        adapter.notifyDataSetChanged();
    }

    public void setColors(int line, int active, int unactive, int selector, int background) {
        tabLineColorKey = line;
        backgroundColorKey = background;
        activeTextColorKey = active;
        unactiveTextColorKey = unactive;
        selectorDrawable.setColor(Theme.getColor(tabLineColorKey, resourcesProvider));
        ThemeBind.listSelectorColor(listView, selector, resourcesProvider);

        listView.invalidateViews();
        listView.invalidate();
        invalidate();
    }

    public void animateColorsTo(int line, int active, int unactive, int selector, int background) {
        if (colorChangeAnimator != null) {
            colorChangeAnimator.cancel();
        }
        aTabLineColorKey = line;
        aActiveTextColorKey = active;
        aUnactiveTextColorKey = unactive;
        aBackgroundColorKey = background;
        selectorColorKey = selector;
        ThemeBind.listSelectorColor(listView, selectorColorKey, resourcesProvider);

        colorChangeAnimator = new AnimatorSet();
        colorChangeAnimator.playTogether(ObjectAnimator.ofFloat(this, COLORS, 0.0f, 1.0f));
        colorChangeAnimator.setDuration(320);
        colorChangeAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                tabLineColorKey = aTabLineColorKey;
                backgroundColorKey = aBackgroundColorKey;
                activeTextColorKey = aActiveTextColorKey;
                unactiveTextColorKey = aUnactiveTextColorKey;
                aTabLineColorKey = -1;
                aActiveTextColorKey = -1;
                aUnactiveTextColorKey = -1;
                aBackgroundColorKey = -1;
            }
        });
        colorChangeAnimator.start();
    }

    public int getCurrentTabId() {
        return selectedTabId;
    }

    public int getFirstTabId() {
        return positionToId.get(0, 0);
    }

    public int getLastTabId() {
        return positionToId.get(getTabsCount() - 1, 0);
    }

    public int getSelectorColorKey() {
        return selectorColorKey;
    }

    private void updateTabsWidths() {
        positionToX.clear();
        positionToWidth.clear();
        positionToCount.clear();
        int xOffset = listViewPaddingH;
        for (int a = 0, N = tabs.size(); a < N; a++) {
            int tabWidth = tabs.get(a).getWidth(false);
            positionToWidth.put(a, tabWidth);
            positionToCount.put(a, tabs.get(a).counter);
            positionToX.put(a, xOffset + additionalTabWidth / 2);
            xOffset += tabWidth + dp(getLagramTabPaddingWidthDp()) + additionalTabWidth;
        }
    }

    private final Paint pearlOutlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Paint lagramGlassSheenPaint;
    private android.graphics.LinearGradient lagramGlassSheenShader;
    private int lagramGlassSheenHeight = -1;

    private float resolveLagramPillRadius(float pillH, boolean isActive) {
        final int shape = org.telegram.messenger.LagramConfig.folderTabsPillShape;
        if (shape == org.telegram.messenger.LagramConfig.FOLDER_PILL_SHAPE_SQUIRCLE) {
            return Math.min(pillH / 2f, dp(12));
        }
        if (shape == org.telegram.messenger.LagramConfig.FOLDER_PILL_SHAPE_MORPH) {
            return isActive ? (pillH / 2f) : Math.min(pillH / 2f, dp(11));
        }
        return pillH / 2f;
    }

    private void drawLagramInactivePills(Canvas canvas) {
        if (listView == null) {
            return;
        }
        final int count = listView.getChildCount();
        if (count == 0) {
            return;
        }
        final int pearlAlpha = Math.max(0, Math.min(255, Math.round(255f * listView.getAlpha())));
        if (pearlAlpha <= 0) {
            return;
        }
        final boolean compact = org.telegram.messenger.LagramConfig.folderTabsCompact;
        final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        final int maxPillH = Math.max(dp(24), listView.getMeasuredHeight() - dp(4));
        final int pillH = Math.min(dp(getLagramChipHeightDp()), maxPillH);
        final int y = listView.getTop() + (listView.getMeasuredHeight() - pillH) / 2;
        final float radius = resolveLagramPillRadius(pillH, org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle());

        canvas.save();
        canvas.clipRect(listView.getLeft(), 0, listView.getRight(), getMeasuredHeight());
        canvas.translate(listView.getLeft() + listView.getTranslationX(), 0);
        canvas.scale(listView.getScaleX(), 1f, listView.getPivotX(), listView.getPivotY());
        final int sideGap = dp(getLagramFolderGapDp() * 0.5f);
        for (int i = 0; i < count; i++) {
            final View child = listView.getChildAt(i);
            if (!(child instanceof TabView)) {
                continue;
            }
            final float left = child.getX() + sideGap;
            final float right = child.getX() + child.getMeasuredWidth() - sideGap;
            if (right <= left) {
                continue;
            }
            if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
                AndroidUtilities.rectTmp.set(left, y, right, y + pillH);
                org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawPill(canvas, child,
                        AndroidUtilities.rectTmp, resourcesProvider, isDark, 0f, listView.getAlpha(), radius);
                continue;
            }
            selectorDrawable.setColor(LagramGraphite.surface(isDark));
            selectorDrawable.setCornerRadius(radius);
            selectorDrawable.setBounds(Math.round(left), y, Math.round(right), y + pillH);
            selectorDrawable.setAlpha(pearlAlpha);
            selectorDrawable.draw(canvas);
        }
        canvas.restore();
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        final int indModeDraw = org.telegram.messenger.LagramConfig.effectiveFolderIndicator();
        final boolean drawSelectorBehind = child == listView && (isLagramFilledPillIndicator(indModeDraw) || indModeDraw == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_OUTLINE);
        if (child == listView) {
            if (!tabDrawsPill(indModeDraw) && indModeDraw == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_OUTLINE) {
                drawLagramInactivePills(canvas);
            }
            if (drawSelectorBehind && !tabDrawsPill(indModeDraw)) {
                drawSelector(canvas);
            }
        }
        boolean result = super.drawChild(canvas, child, drawingTime);
        if (child == listView && !drawSelectorBehind) {
            drawSelector(canvas);
        }
        long newTime = SystemClock.elapsedRealtime();
        long dt = Math.min(17, newTime - lastEditingAnimationTime);
        lastEditingAnimationTime = newTime;
        boolean invalidate = false;
        if (isEditing || editingAnimationProgress != 0.0f) {
            if (editingForwardAnimation) {
                boolean lessZero = editingAnimationProgress <= 0;
                editingAnimationProgress += dt / 420.0f;
                if (!isEditing && lessZero && editingAnimationProgress >= 0) {
                    editingAnimationProgress = 0;
                }
                if (editingAnimationProgress >= 1.0f) {
                    editingAnimationProgress = 1.0f;
                    editingForwardAnimation = false;
                }
            } else {
                boolean greaterZero = editingAnimationProgress >= 0;
                editingAnimationProgress -= dt / 420.0f;
                if (!isEditing && greaterZero && editingAnimationProgress <= 0) {
                    editingAnimationProgress = 0;
                }
                if (editingAnimationProgress <= -1.0f) {
                    editingAnimationProgress = -1.0f;
                    editingForwardAnimation = true;
                }
            }
            invalidate = true;
        }
        if (isEditing) {
            if (editingStartAnimationProgress < 1.0f) {
                editingStartAnimationProgress += dt / 180.0f;
                if (editingStartAnimationProgress > 1.0f) {
                    editingStartAnimationProgress = 1.0f;
                }
                invalidate = true;
            }
        } else if (!isEditing) {
            if (editingStartAnimationProgress > 0.0f) {
                editingStartAnimationProgress -= dt / 180.0f;
                if (editingStartAnimationProgress < 0.0f) {
                    editingStartAnimationProgress = 0.0f;
                }
                invalidate = true;
            }
        }
        if (invalidate) {
            listView.invalidateViews();
            listView.invalidate();
            invalidate();
        }
        return result;
    }

    private void drawSelector(Canvas canvas) {
        final int height = getMeasuredHeight();
        selectorDrawable.setAlpha((int) (255 * listView.getAlpha()));
        float indicatorX = 0;
        float indicatorWidth = 0;
        float counterVisible = 0;
        float exactPillLeft = 0;
        float exactPillRight = 0;
        boolean hasExactPillBounds = false;
        final int sideGap = dp(getLagramFolderGapDp() * 0.5f);
        if (animatingIndicator || manualScrollingToPosition != -1) {
            int position = layoutManager.findFirstVisibleItemPosition();
            if (position != RecyclerListView.NO_POSITION) {
                RecyclerListView.ViewHolder holder = listView.findViewHolderForAdapterPosition(position);
                if (holder != null) {
                    int idx1;
                    int idx2;
                    if (animatingIndicator) {
                        idx1 = previousPosition;
                        idx2 = currentPosition;
                    } else {
                        idx1 = currentPosition;
                        idx2 = manualScrollingToPosition;
                    }
                    int prevX = positionToX.get(idx1);
                    int newX = positionToX.get(idx2);
                    int prevW = positionToWidth.get(idx1);
                    int newW = positionToWidth.get(idx2);
                    float prevH = positionToCount.get(idx1) != 0 ? 1 : 0;
                    float newH = positionToCount.get(idx2) != 0 ? 1 : 0;
                    final int tabPadPx = dp(getLagramTabPaddingWidthDp());
                    final int scrollDelta = (positionToX.get(position) - additionalTabWidth / 2) - holder.itemView.getLeft();
                    indicatorX = lerp(prevX, newX, animatingIndicatorProgress) - scrollDelta + dp(getLagramTabPaddingWidthDp() / 2f);
                    indicatorWidth = lerp(prevW, newW, animatingIndicatorProgress);
                    counterVisible = lerp(prevH, newH, animatingIndicatorProgress);

                    if (positionToX.indexOfKey(idx1) >= 0 && positionToX.indexOfKey(idx2) >= 0 && positionToX.indexOfKey(position) >= 0) {
                        final float prevTabLeft = (prevX - additionalTabWidth / 2f) - scrollDelta;
                        final float newTabLeft = (newX - additionalTabWidth / 2f) - scrollDelta;
                        final float prevTabRight = prevTabLeft + prevW + tabPadPx + additionalTabWidth;
                        final float newTabRight = newTabLeft + newW + tabPadPx + additionalTabWidth;
                        exactPillLeft = lerp(prevTabLeft, newTabLeft, animatingIndicatorProgress) + sideGap;
                        exactPillRight = lerp(prevTabRight, newTabRight, animatingIndicatorProgress) - sideGap;
                        hasExactPillBounds = exactPillRight > exactPillLeft;
                    }
                }
            }
        } else {
            RecyclerListView.ViewHolder holder = listView.findViewHolderForAdapterPosition(currentPosition);
            if (holder != null) {
                final TabView tabView = (TabView) holder.itemView;
                final float indicatorWidthC = tabView.animateTabWidth ?
                        lerp(tabView.animateFromTabWidth, tabView.tabWidth, tabView.changeProgress):
                        tabView.tabWidth;

                indicatorWidth = Math.max(dp(16), indicatorWidthC);

                float viewWidth = tabView.animateTabWidth ?
                        lerp(tabView.animateFromTabWidth + dp(getLagramTabPaddingWidthDp()) + additionalTabWidth, tabView.getMeasuredWidth(), tabView.changeProgress):
                        tabView.getMeasuredWidth();
                indicatorX = (int) (tabView.getX() + (viewWidth - indicatorWidth) / 2);

                exactPillLeft = tabView.getX() + sideGap;
                exactPillRight = tabView.getX() + viewWidth - sideGap;
                hasExactPillBounds = exactPillRight > exactPillLeft;

                counterVisible = tabView.tabCounterVisible;
            }
        }
        if (indicatorWidth != 0 || hasExactPillBounds) {
            org.telegram.messenger.LagramConfig.ensureLoaded();
            final int indMode = org.telegram.messenger.LagramConfig.effectiveFolderIndicator();
            final boolean allowSelectorDraw = indMode != org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_TEXT
                    && (indMode != org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE
                            || org.telegram.messenger.LagramConfig.isTelegramDefaultStyle());
            if (allowSelectorDraw) {
                canvas.save();
                canvas.clipRect(listView.getLeft(), 0, listView.getRight(), height);
                canvas.translate(listView.getLeft() + listView.getTranslationX(), 0);
                canvas.scale(listView.getScaleX(), 1f, listView.getPivotX(), listView.getPivotY());

                final boolean compact = org.telegram.messenger.LagramConfig.folderTabsCompact;
                final boolean glassOn = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle() || org.telegram.messenger.LagramConfig.folderTabsGlassEnabled;
                final int pillLeft;
                final int pillRight;
                if (hasExactPillBounds) {
                    pillLeft = Math.round(exactPillLeft);
                    pillRight = Math.round(exactPillRight);
                } else {
                    final int padH = dp(Math.max(6f, getLagramTabPaddingWidthDp() / 2f - 3.5f)) + (isLagramFilledPillIndicator(indMode) ? additionalTabWidth / 2 : 0);
                    pillLeft = (int) (indicatorX - padH);
                    pillRight = (int) (indicatorX + indicatorWidth + padH);
                }
                final int maxPillH = Math.max(dp(24), listView.getMeasuredHeight() - dp(4));
                final int pillH = Math.min(dp(getLagramChipHeightDp()), maxPillH);
                final int y = listView.getTop() + (listView.getMeasuredHeight() - pillH) / 2;
                final int accentColor = LagramGraphite.accent(resourcesProvider);

                if (indMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_LINE) {
                    final int lineH = dp(3);
                    final int bottom = listView.getBottom() - dp(2);
                    selectorDrawable.setColor(accentColor);
                    selectorDrawable.setCornerRadius(dp(2));
                    selectorDrawable.setBounds((int) (indicatorX - dp(2)), bottom - lineH, (int) (indicatorX + indicatorWidth + dp(2)), bottom);
                    selectorDrawable.setAlpha((int) (255 * listView.getAlpha()));
                    selectorDrawable.draw(canvas);
                } else if (indMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_DOT) {
                    final int dotSize = dp(5);
                    final int cx = hasExactPillBounds ? (pillLeft + pillRight) / 2 : (int) (indicatorX + indicatorWidth / 2f);
                    final int bottom = listView.getBottom() - dp(2);
                    selectorDrawable.setColor(accentColor);
                    selectorDrawable.setCornerRadius(dotSize / 2f);
                    selectorDrawable.setBounds(cx - dotSize / 2, bottom - dotSize, cx + dotSize / 2, bottom);
                    selectorDrawable.setAlpha((int) (255 * listView.getAlpha()));
                    selectorDrawable.draw(canvas);
                } else if (indMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_OUTLINE) {
                    final float radius = resolveLagramPillRadius(pillH, true);
                    selectorDrawable.setColor(accentColor);
                    selectorDrawable.setCornerRadius(radius);
                    selectorDrawable.setBounds(pillLeft, y, pillRight, y + pillH);
                    selectorDrawable.setAlpha((int) (34 * listView.getAlpha()));
                    selectorDrawable.draw(canvas);
                    {
                        if (glassPillRimPaint == null) {
                            glassPillRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                            glassPillRimPaint.setStyle(Paint.Style.STROKE);
                        }
                        glassPillRimPaint.setShader(null);
                        glassPillRimPaint.setStrokeWidth(dpf2(1.4f));
                        glassPillRimPaint.setColor(ColorUtils.setAlphaComponent(accentColor, (int) (220 * listView.getAlpha())));
                        AndroidUtilities.rectTmp.set(pillLeft, y, pillRight, y + pillH);
                        canvas.drawRoundRect(AndroidUtilities.rectTmp, radius, radius, glassPillRimPaint);
                    }
                } else if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()
                        && indMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE) {
                    final float radius = resolveLagramPillRadius(pillH, true);
                    final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                    selectorDrawable.setColor(LagramGraphite.accent(resourcesProvider));
                    selectorDrawable.setCornerRadius(radius);
                    selectorDrawable.setBounds(pillLeft, y, pillRight, y + pillH);
                    selectorDrawable.setAlpha((int) (255 * listView.getAlpha()));
                    selectorDrawable.draw(canvas);
                } else if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()
                        && indMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_GLASS) {
                    AndroidUtilities.rectTmp.set(pillLeft, y, pillRight, y + pillH);
                    org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawPill(
                            canvas, this, AndroidUtilities.rectTmp, resourcesProvider,
                            resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark(),
                            0f, listView.getAlpha(), resolveLagramPillRadius(pillH, true));
                } else if (indMode == org.telegram.messenger.LagramConfig.FOLDER_INDICATOR_GLASS) {
                    // Adaptive translucent glass pill with optional accent tint + PearlV4 optical rim
                    final float radius = resolveLagramPillRadius(pillH, true);
                    final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                    final boolean accentTint = org.telegram.messenger.LagramConfig.folderTabsGlassAccentTint;
                    final int glassFill = accentTint
                            ? accentColor
                            : (isDark ? Color.WHITE : 0xFF141820);
                    final int glassFillAlpha = accentTint
                            ? (isDark ? 68 : 48)
                            : (isDark ? 44 : 26);
                    selectorDrawable.setColor(glassFill);
                    selectorDrawable.setCornerRadius(radius);
                    selectorDrawable.setBounds(pillLeft, y, pillRight, y + pillH);
                    selectorDrawable.setAlpha((int) (glassFillAlpha * listView.getAlpha()));
                    selectorDrawable.draw(canvas);
                    AndroidUtilities.rectTmp.set(pillLeft, y, pillRight, y + pillH);
                    if (glassOn && !org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
                        if (lagramGlassSheenPaint == null) {
                            lagramGlassSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                            lagramGlassSheenPaint.setStyle(Paint.Style.FILL);
                        }
                        if (lagramGlassSheenShader == null || lagramGlassSheenHeight != pillH) {
                            lagramGlassSheenHeight = pillH;
                            lagramGlassSheenShader = new android.graphics.LinearGradient(
                                    0f, 0f, 0f, pillH * 0.58f,
                                    0x38FFFFFF, 0x00FFFFFF,
                                    android.graphics.Shader.TileMode.CLAMP);
                        }
                        lagramGlassSheenPaint.setShader(lagramGlassSheenShader);
                        glassPillRimMatrix.setTranslate(0f, y);
                        lagramGlassSheenShader.setLocalMatrix(glassPillRimMatrix);
                        lagramGlassSheenPaint.setAlpha((int) (255 * listView.getAlpha()));
                        canvas.drawRoundRect(AndroidUtilities.rectTmp, radius, radius, lagramGlassSheenPaint);
                    }
                    if (!org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
                        org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawCardRim(
                                canvas, AndroidUtilities.rectTmp, radius, radius,
                                accentTint ? accentColor : 0, isDark,
                                listView.getAlpha() * (glassOn ? 1.0f : 0.65f));
                    }
                } else {
                    final float radius = resolveLagramPillRadius(pillH, true);
                    final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                    final int fillColor = org.telegram.ui.lagram.LagramGraphite.enabled()
                            ? LagramGraphite.accent(resourcesProvider)
                            : (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()
                                    ? org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.m3Accent(isDark)
                                    : accentColor);
                    final int fillAlpha = 255;
                    selectorDrawable.setColor(fillColor);
                    selectorDrawable.setCornerRadius(radius);
                    selectorDrawable.setBounds(pillLeft, y, pillRight, y + pillH);
                    selectorDrawable.setAlpha((int) (fillAlpha * listView.getAlpha()));
                    selectorDrawable.draw(canvas);

                }
                canvas.restore();
            }
        }
    }

    private final Path clipPath = new Path();
    private Paint glassPillRimPaint;
    private final android.graphics.Matrix glassPillRimMatrix = new android.graphics.Matrix();

    private void updateLagramClipPath(int w, int h) {
        clipPath.rewind();
        if (w <= 0 || h <= 0) {
            return;
        }
        final boolean noBackdrop = org.telegram.messenger.LagramConfig.folderTabsContainer == org.telegram.messenger.LagramConfig.FOLDER_CONTAINER_TRANSPARENT;
        final float insetH = noBackdrop ? dp(2) : dp(9);
        final float insetV = noBackdrop ? 0f : dp(9);
        final float cornerR = noBackdrop ? dp(8) : dp(16);
        clipPath.addRoundRect(insetH, insetV, w - insetH, h - insetV, cornerR, cornerR, Path.Direction.CW);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateLagramClipPath(w, h);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        canvas.save();
        canvas.clipPath(clipPath);
        super.dispatchDraw(canvas);
        if (unreadOnlyBannerProgress > 0 && unreadOnlyBanner != null) {
            final int wasAlpha = Theme.dividerPaint.getAlpha();
            Theme.dividerPaint.setAlpha((int) (wasAlpha * unreadOnlyBannerProgress));
            final float y = unreadOnlyBanner.getTop();
            canvas.drawLine(dp(9), y, getMeasuredWidth() - dp(9), y, Theme.dividerPaint);
            Theme.dividerPaint.setAlpha(wasAlpha);
        }
        canvas.restore();
    }

    public void updateColors() {
        lastAppliedContainerMode = -1;
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.updateColors();
        }
        if (unreadOnlyBanner != null) {
            unreadOnlyBanner.updateColors();
        }
        invalidate();
    }

    private int measureLagramCounterWidth(int count) {
        final int counterMode = org.telegram.messenger.LagramConfig.folderTabsCounter;
        if (count <= 0 || counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_NONE) {
            return 0;
        }
        if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_DOT) {
            return dp(10);
        }
        final float savedSize = textCounterPaint.getTextSize();
        if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_FLOATING) {
            textCounterPaint.setTextSize(dp(10f));
        } else if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_TEXT) {
            textCounterPaint.setTextSize(dp(11.5f));
        } else if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_GLASS) {
            textCounterPaint.setTextSize(dp(11f));
        }
        final String counterText = (org.telegram.messenger.LagramConfig.folderTabsAbbreviateCount && count > 99)
                ? "99+"
                : Integer.toString(count);
        final int measured = (int) Math.ceil(textCounterPaint.measureText(counterText));
        textCounterPaint.setTextSize(savedSize);
        if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_TEXT) {
            return measured + dp(4);
        }
        if (counterMode == org.telegram.messenger.LagramConfig.FOLDER_COUNTER_FLOATING) {
            return Math.max(dp(14), measured + dp(7));
        }
        final boolean compactBar = org.telegram.messenger.LagramConfig.folderTabsCompact;
        return Math.max(dp(compactBar ? 18 : 22), measured + dp(compactBar ? 10 : 12));
    }

    private int cachedAllTitleStyle = -1;
    private String cachedAllTitleLongSrc;
    private String cachedAllTitleShortSrc;
    private CharSequence cachedAllTitleLong;
    private CharSequence cachedAllTitleShort;

    private CharSequence formatDefaultAllTitle(boolean shortTitle) {
        org.telegram.messenger.LagramConfig.ensureLoaded();
        final int style = org.telegram.messenger.LagramConfig.folderTabsStyle;
        if (cachedAllTitleStyle != style) {
            cachedAllTitleStyle = style;
            cachedAllTitleLong = null;
            cachedAllTitleShort = null;
        }
        if (shortTitle) {
            final String localized = LocaleController.getString(R.string.FilterAllChatsShort);
            if (cachedAllTitleShort == null || !TextUtils.equals(cachedAllTitleShortSrc, localized)) {
                cachedAllTitleShortSrc = localized;
                cachedAllTitleShort = buildLagramFolderTitle(
                        resolveLagramFolderIconRes(null, true),
                        localized,
                        style
                );
            }
            return cachedAllTitleShort;
        }
        final String localized = LocaleController.getString(R.string.FilterAllChats);
        if (cachedAllTitleLong == null || !TextUtils.equals(cachedAllTitleLongSrc, localized)) {
            cachedAllTitleLongSrc = localized;
            cachedAllTitleLong = buildLagramFolderTitle(
                    resolveLagramFolderIconRes(null, true),
                    localized,
                    style
            );
        }
        return cachedAllTitleLong;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        org.telegram.messenger.LagramConfig.ensureLoaded();
        updateLagramListViewPaddingH();
        if (!tabs.isEmpty()) {
            final int width = MeasureSpec.getSize(widthMeasureSpec) - listViewPaddingH * 2;
            Tab firstTab = findDefaultTab();
            if (firstTab != null) {
                firstTab.setTitle(formatDefaultAllTitle(false));
                int tabWidth = firstTab.getWidth(false);
                firstTab.setTitle(formatDefaultAllTitle(referenceFolders() || allTabsWidth > width));
                int trueTabsWidth = allTabsWidth - tabWidth;
                trueTabsWidth += firstTab.getWidth(false);
                int prevWidth = additionalTabWidth;
                additionalTabWidth = trueTabsWidth < width ? (width - trueTabsWidth) / tabs.size() : 0;
                if (prevWidth != additionalTabWidth) {
                    ignoreLayout = true;
                    RecyclerView.ItemAnimator animator = listView.getItemAnimator();
                    listView.setItemAnimator(null);
                    adapter.notifyDataSetChanged();
                    listView.setItemAnimator(animator);
                    ignoreLayout = false;
                }
                updateTabsWidths();
                invalidated = false;
            } else {
                // Tabs without an "All Chats" tab still need their positions for the swipe indicator.
                final int targetExtra = (org.telegram.messenger.LagramConfig.folderTabsCentered && allTabsWidth < width)
                        ? (width - allTabsWidth) / tabs.size()
                        : extraTabWidth;
                if (additionalTabWidth != targetExtra) {
                    additionalTabWidth = targetExtra;
                    ignoreLayout = true;
                    RecyclerView.ItemAnimator animator = listView.getItemAnimator();
                    listView.setItemAnimator(null);
                    adapter.notifyDataSetChanged();
                    listView.setItemAnimator(animator);
                    ignoreLayout = false;
                }
                updateTabsWidths();
            }
        }
        final int tabsH = getLagramEffectiveTabsHeightDp();
        final int tabsHPx = dp(tabsH);
        if (listView != null) {
            ViewGroup.LayoutParams lvLp = listView.getLayoutParams();
            if (lvLp != null && lvLp.height != tabsHPx) {
                lvLp.height = tabsHPx;
            }
        }
        if (unreadOnlyBanner != null && unreadOnlyBanner.getLayoutParams() instanceof MarginLayoutParams) {
            MarginLayoutParams bLp = (MarginLayoutParams) unreadOnlyBanner.getLayoutParams();
            if (bLp.topMargin != tabsHPx) {
                bLp.topMargin = tabsHPx;
            }
        }
        final int height = getPaddingTop() + tabsHPx + getPaddingBottom() + (int) getUnreadOnlyBannerHeight();
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    private Tab findDefaultTab() {
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).isDefault) {
                return tabs.get(i);
            }
        }
        return null;
    }

    @Override
    public void requestLayout() {
        if (ignoreLayout) {
            return;
        }
        super.requestLayout();
    }

    private void scrollToChild(int position) {
        if (tabs.isEmpty() || scrollingToChild == position || position < 0 || position >= tabs.size()) {
            return;
        }
        scrollingToChild = position;
        listView.smoothScrollToPosition(position);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);

        if (prevLayoutWidth != r - l) {
            prevLayoutWidth = r - l;
            scrollingToChild = -1;
            if (animatingIndicator) {
                removeCallbacks(animationRunnable);
                animatingIndicator = false;
                setEnabled(true);
                if (delegate != null) {
                    delegate.onPageScrolled(1.0f);
                }
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(animationRunnable);
        folderTracking = false;
        folderDragging = false;
        folderDragTargetPos = -1;
        folderDragLeftId = -1;
        folderDragRightId = -1;
        if (animatingIndicator) {
            animatingIndicator = false;
            setEnabled(true);
        }
    }

    public void selectTabWithId(int id, float progress) {
        int position = idToPosition.get(id, -1);
        if (position < 0) {
            return;
        }
        if (progress < 0) {
            progress = 0;
        } else if (progress > 1.0f) {
            progress = 1.0f;
        }

        if (progress > 0) {
            manualScrollingToPosition = position;
            manualScrollingToId = id;
        } else {
            manualScrollingToPosition = -1;
            manualScrollingToId = -1;
        }
        animatingIndicatorProgress = progress;
        listView.invalidateViews();
        listView.invalidate();
        invalidate();
        scrollToChild(position);

        if (progress >= 1.0f) {
            manualScrollingToPosition = -1;
            manualScrollingToId = -1;
            currentPosition = position;
            selectedTabId = id;
        }
    }

    private int getChildWidth(TextView child) {
        Layout layout = child.getLayout();
        if (layout != null) {
            int w = (int) Math.ceil(layout.getLineWidth(0)) + dp(2);
            if (child.getCompoundDrawables()[2] != null) {
                w += child.getCompoundDrawables()[2].getIntrinsicWidth() + dp(6);
            }
            return w;
        } else {
            return child.getMeasuredWidth();
        }
    }

    public void onPageScrolled(int position, int first) {
        if (currentPosition == position) {
            return;
        }
        currentPosition = position;
        if (position >= tabs.size()) {
            return;
        }
        if (first == position && position > 1) {
            scrollToChild(position - 1);
        } else {
            scrollToChild(position);
        }
        listView.invalidate();
        invalidate();
    }

    public boolean isEditing() {
        return isEditing;
    }

    public void setIsEditing(boolean value) {
        isEditing = value;
        editingForwardAnimation = true;
        listView.invalidateViews();
        listView.invalidate();
        adapter.notifyDataSetChanged();
        invalidate();
        if (!isEditing && orderChanged) {
            MessagesStorage.getInstance(UserConfig.selectedAccount).saveDialogFiltersOrder();
            TLRPC.TL_messages_updateDialogFiltersOrder req = new TLRPC.TL_messages_updateDialogFiltersOrder();
            ArrayList<MessagesController.DialogFilter> filters = MessagesController.getInstance(UserConfig.selectedAccount).getDialogFilters();
            for (int a = 0, N = filters.size(); a < N; a++) {
                MessagesController.DialogFilter filter = filters.get(a);
                if (filter.isDefault()) {
                    req.order.add(0);
                } else {
                    req.order.add(filter.id);
                }
            }
            MessagesController.getInstance(UserConfig.selectedAccount).lockFiltersInternal();
            ConnectionsManager.getInstance(UserConfig.selectedAccount).sendRequest(req, (response, error) -> {
            });
            orderChanged = false;
        }
    }

    public void checkTabsCounter() {
        boolean changed = false;
        for (int a = 0, N = tabs.size(); a < N; a++) {
            Tab tab = tabs.get(a);
            if (tab.counter == delegate.getTabCounter(tab.id) || delegate.getTabCounter(tab.id) < 0) {
                continue;
            }
            changed = true;
            int oldWidth = positionToWidth.get(a);
            int width = tab.getWidth(true);
            if (oldWidth != width || invalidated) {
                invalidated = true;
                requestLayout();
                allTabsWidth = 0;
                final FilterTabsView.Tab defaultTab = findDefaultTab();
                if (defaultTab != null) {
                    defaultTab.setTitle(LocaleController.getString(R.string.FilterAllChats), null, false);
                }
                for (int b = 0; b < N; b++) {
                    allTabsWidth += tabs.get(b).getWidth(true) + dp(getLagramTabPaddingWidthDp());
                }
                break;
            }
        }
        if (changed) {
            listView.setItemAnimator(itemAnimator);
            adapter.notifyDataSetChanged();
        }
    }

    public void notifyTabCounterChanged(int id) {
        int position = idToPosition.get(id, -1);
        if (position < 0 || position >= tabs.size()) {
            return;
        }
        Tab tab = tabs.get(position);
        if (tab.counter == delegate.getTabCounter(tab.id) || delegate.getTabCounter(tab.id) < 0) {
            return;
        }
        listView.invalidateViews();
        int oldWidth = positionToWidth.get(position);
        int width = tab.getWidth(true);
        if (oldWidth != width || invalidated) {
            invalidated = true;
            requestLayout();
            listView.setItemAnimator(itemAnimator);
            if (adapter != null) {
                adapter.notifyDataSetChanged();
            }
            allTabsWidth = 0;
            final FilterTabsView.Tab defaultTab = findDefaultTab();
            if (defaultTab != null) {
                defaultTab.setTitle(LocaleController.getString(R.string.FilterAllChats), null, false);
            }
            for (int b = 0, N = tabs.size(); b < N; b++) {
                allTabsWidth += tabs.get(b).getWidth(true) + dp(getLagramTabPaddingWidthDp());
            }
        }
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {

        private final Context mContext;

        public ListAdapter(Context context) {
            mContext = context;
        }

        @Override
        public int getItemCount() {
            return tabs.size();
        }

        @Override
        public long getItemId(int position) {
            return positionToStableId.get(position);
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new RecyclerListView.Holder(new TabView(mContext));
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            TabView tabView = (TabView) holder.itemView;
            int oldId = tabView.currentTab != null ? tabView.getId() : -1;
            tabView.setTab(tabs.get(position), position);
            if (oldId != tabView.getId()) {
                tabView.progressToLocked = tabView.currentTab.isLocked ? 1f : 0;
            }
        }

        @Override
        public int getItemViewType(int i) {
            return 0;
        }

        public void swapElements(int fromIndex, int toIndex) {
            int idx1 = fromIndex;
            int idx2 = toIndex;
            int count = tabs.size();
            if (idx1 < 0 || idx2 < 0 || idx1 >= count || idx2 >= count) {
                return;
            }
            ArrayList<MessagesController.DialogFilter> filters = MessagesController.getInstance(UserConfig.selectedAccount).getDialogFilters();
            MessagesController.DialogFilter filter1 = filters.get(idx1);
            MessagesController.DialogFilter filter2 = filters.get(idx2);
            int temp = filter1.order;
            filter1.order = filter2.order;
            filter2.order = temp;
            filters.set(idx1, filter2);
            filters.set(idx2, filter1);

            Tab tab1 = tabs.get(fromIndex);
            Tab tab2 = tabs.get(toIndex);
            temp = tab1.id;
            tab1.id = tab2.id;
            tab2.id = temp;

            int fromStableId = positionToStableId.get(fromIndex);
            int toStableId = positionToStableId.get(toIndex);

            positionToStableId.put(fromIndex, toStableId);
            positionToStableId.put(toIndex, fromStableId);

            delegate.onPageReorder(tab2.id, tab1.id);

            if (currentPosition == fromIndex) {
                currentPosition = toIndex;
                selectedTabId = tab1.id;
            } else if (currentPosition == toIndex) {
                currentPosition = fromIndex;
                selectedTabId = tab2.id;
            }

            if (previousPosition == fromIndex) {
                previousPosition = toIndex;
                previousId = tab1.id;
            } else if (previousPosition == toIndex) {
                previousPosition = fromIndex;
                previousId = tab2.id;
            }

            tabs.set(fromIndex, tab2);
            tabs.set(toIndex, tab1);

            updateTabsWidths();

            orderChanged = true;
            listView.setItemAnimator(itemAnimator);
            notifyItemMoved(fromIndex, toIndex);
        }

        public void moveElementToStart(int theIndex) {
            int count = tabs.size();
            if (theIndex < 0 || theIndex >= count) {
                return;
            }
            ArrayList<MessagesController.DialogFilter> filters = MessagesController.getInstance(UserConfig.selectedAccount).getDialogFilters();
            int temp = positionToStableId.get(theIndex),
                temp2 = tabs.get(theIndex).id;
            for (int i = theIndex - 1; i >= 0; --i) {
//                notifyItemMoved(i, i + 1);
                positionToStableId.put(i + 1, positionToStableId.get(i));
            }
            MessagesController.DialogFilter filter = filters.remove(theIndex);
            filter.order = 0;
            filters.add(0, filter);
            positionToStableId.put(0, temp);
            tabs.add(0, tabs.remove(theIndex));
            tabs.get(0).id = temp2;
            for (int i = 0; i <= theIndex; ++i) {
                tabs.get(i).id = i;
                filters.get(i).order = i;
            }
            for (int i = 0; i <= theIndex; ++i) {
                if (currentPosition == i) {
                    currentPosition = selectedTabId = i == theIndex ? 0 : i + 1;
                }
                if (previousPosition == i) {
                    previousPosition = previousId = i == theIndex ? 0 : i + 1;
                }
            }
            notifyItemMoved(theIndex, 0);

            delegate.onPageReorder(tabs.get(theIndex).id, temp2);

            updateTabsWidths();

            orderChanged = true;
            listView.setItemAnimator(itemAnimator);
        }
    }

    public class TouchHelperCallback extends ItemTouchHelper.Callback {

        @Override
        public boolean isLongPressDragEnabled() {
            return isEditing;
        }

        @Override
        public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
            if (MessagesController.getInstance(UserConfig.selectedAccount).premiumFeaturesBlocked() && (!isEditing || (viewHolder.getAdapterPosition() == 0 && tabs.get(0).isDefault && !UserConfig.getInstance(UserConfig.selectedAccount).isPremium()))) {
                return makeMovementFlags(0, 0);
            }
            return makeMovementFlags(ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0);
        }

        @Override
        public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder source, @NonNull RecyclerView.ViewHolder target) {
            if (MessagesController.getInstance(UserConfig.selectedAccount).premiumFeaturesBlocked() && ((source.getAdapterPosition() == 0 || target.getAdapterPosition() == 0) && !UserConfig.getInstance(UserConfig.selectedAccount).isPremium())) {
                return false;
            }
            adapter.swapElements(source.getAdapterPosition(), target.getAdapterPosition());
            return true;
        }

        private final Runnable resetDefaultPosition = () ->  {
            if (UserConfig.getInstance(UserConfig.selectedAccount).isPremium()) {
                return;
            }
            for (int i = 0; i < tabs.size(); ++i) {
                if (tabs.get(i).isDefault && i != 0) {
                    adapter.moveElementToStart(i);
                    listView.scrollToPosition(0);
                    onDefaultTabMoved();
                    break;
                }
            }
        };

        @Override
        public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
            if (actionState != ItemTouchHelper.ACTION_STATE_IDLE) {
                listView.cancelClickRunnables(false);
                viewHolder.itemView.setPressed(true);
                if (usesPearlFolderPill()) {
                    viewHolder.itemView.setBackground(null);
                } else {
                    ThemeBind.backgroundColor(viewHolder.itemView, backgroundColorKey, resourcesProvider);
                }
            } else {
                AndroidUtilities.cancelRunOnUIThread(resetDefaultPosition);
                AndroidUtilities.runOnUIThread(resetDefaultPosition, 320);
            }
            super.onSelectedChanged(viewHolder, actionState);
            if (viewHolder != null) {
                viewHolder.itemView.setTag(R.id.dragging, actionState == ItemTouchHelper.ACTION_STATE_DRAG ? true : null);
            }
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {

        }

        @Override
        public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
            super.clearView(recyclerView, viewHolder);
            viewHolder.itemView.setPressed(false);
            viewHolder.itemView.setBackground(null);
            viewHolder.itemView.setTag(R.id.dragging, null);
        }
    }

    public RecyclerListView getListView() {
        return listView;
    }

    public boolean currentTabIsDefault() {
        Tab defaultTab = findDefaultTab();
        if (defaultTab == null) {
            return false;
        }
        return defaultTab.id == selectedTabId;
    }

    public int getDefaultTabId() {
        Tab defaultTab = findDefaultTab();
        if (defaultTab == null) {
            return -1;
        }
        return defaultTab.id;
    }

    public boolean isEmpty() {
        return tabs.isEmpty();
    }

    public boolean isFirstTabSelected() {
        if (tabs.isEmpty()) {
            return true;
        }
        return selectedTabId == tabs.get(0).id;
    }

    public boolean isLocked(int id) {
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).id == id) {
                return tabs.get(i).isLocked;
            }
        }
        return false;
    }

    public void shakeLock(int id) {
        for (int i = 0; i < listView.getChildCount(); i++) {
            if (listView.getChildAt(i) instanceof TabView) {
                TabView tabView = (TabView) listView.getChildAt(i);
                if (tabView.currentTab.id == id) {
                    tabView.shakeLockIcon(1, 0);
                    try {
                        tabView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    } catch (Exception ignore) {}
                    break;
                }
            }
        }
    }

    protected void onDefaultTabMoved() {

    }

}
