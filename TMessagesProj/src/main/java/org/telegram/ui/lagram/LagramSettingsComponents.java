package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.LagramConfig;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.blur3.drawable.PearlAmbient;
import org.telegram.ui.Components.blur3.drawable.PearlV4;
import org.telegram.ui.Components.blur3.drawable.LagramMotion;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.MainTabsLayout;
import org.telegram.ui.Components.BackgroundGradientDrawable;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.FilterTabsView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.utils.wallpaper.drawable.MotionBackgroundDrawable;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SeekBarView;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.BlurredBackgroundWithFadeDrawable;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.messenger.utils.RenderNodeEffects;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.ui.Components.glass.GlassTabView;
import org.telegram.ui.Stories.recorder.StoryEntry;
import org.telegram.ui.lagram.focus.LagramMessageMenuBar;
import org.telegram.utils.glass.source.GlassSource;
import org.telegram.utils.glass.source.GlassSourceColor;

import java.util.ArrayList;

/**
 * Modern Material 3 Expressive Settings UI Components & Real Lagram Interface Previews.
 */
public final class LagramSettingsComponents {

    private LagramSettingsComponents() {}

    static BlurredBackgroundDrawableViewFactory previewGlassFactory(FrameLayout root, Theme.ResourcesProvider resourcesProvider) {
        GlassSourceColor source = new GlassSourceColor();
        source.setColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider));
        BlurredBackgroundDrawableViewFactory factory = new BlurredBackgroundDrawableViewFactory(source);
        factory.setSourceRootView(new ViewPositionWatcher(root), root);
        factory.setLiquidGlassEffectAllowed(true);
        return factory;
    }

    // =============================================================================================
    // 1. SubCategoryCardCell
    // Navigation row with a theme-tinted icon, optional description and current value.
    // =============================================================================================
    public static class SubCategoryCardCell extends FrameLayout implements Theme.Colorable {

        private final Theme.ResourcesProvider resourcesProvider;
        private final ImageView iconView;
        private final TextView titleView;
        private final TextView subtitleView;
        private final TextView badgeView;
        private final ImageView arrowView;
        private final LagramCardMotion motion = new LagramCardMotion(this);

        @Override
        public void setPressed(boolean pressed) {
            boolean changed = isPressed() != pressed;
            super.setPressed(pressed);
            if (changed && motion != null) motion.press(pressed);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            int save = canvas.save();
            motion.transform(canvas, 0f);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
        }

        @Override
        protected void onDetachedFromWindow() {
            motion.reset();
            super.onDetachedFromWindow();
        }

        public SubCategoryCardCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setMinimumHeight(dp(52));

            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(10), dp(12), dp(10));
            addView(row, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

            iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.CENTER);

            LinearLayout textCol = new LinearLayout(context);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            titleView.setMaxLines(2);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            subtitleView = new TextView(context);
            subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            subtitleView.setMaxLines(2);
            subtitleView.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));

            badgeView = new TextView(context);
            badgeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
            badgeView.setGravity(Gravity.CENTER_VERTICAL);
            badgeView.setSingleLine(true);
            badgeView.setEllipsize(TextUtils.TruncateAt.END);
            badgeView.setMaxWidth(dp(120));
            badgeView.setPadding(dp(4), 0, dp(4), 0);

            arrowView = new ImageView(context);
            arrowView.setImageResource(R.drawable.msg_arrowright);
            arrowView.setScaleType(ImageView.ScaleType.CENTER);
            if (LocaleController.isRTL) {
                arrowView.setScaleX(-1f);
                row.addView(arrowView, LayoutHelper.createLinear(20, 20, 0, 0, 2, 0));
                row.addView(badgeView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 6, 0));
                row.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 16, 0));
                row.addView(iconView, LayoutHelper.createLinear(28, 28));
            } else {
                row.addView(iconView, LayoutHelper.createLinear(28, 28, 0, 0, 16, 0));
                row.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 6, 0));
                row.addView(badgeView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 2, 0));
                row.addView(arrowView, LayoutHelper.createLinear(20, 20));
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            // RecyclerView can supply AT_MOST: the segment must fill its available
            // width, while its height still follows wrapped text and font scaling.
            super.onMeasure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec),
                    MeasureSpec.EXACTLY), heightMeasureSpec);
        }

        public void bind(int iconResId, CharSequence title, CharSequence subtitle, CharSequence badgeText) {
            iconView.setImageResource(iconResId);
            titleView.setText(title);

            if (!TextUtils.isEmpty(subtitle)) {
                subtitleView.setVisibility(VISIBLE);
                subtitleView.setText(subtitle);
            } else {
                subtitleView.setVisibility(GONE);
            }

            if (!TextUtils.isEmpty(badgeText)) {
                badgeView.setVisibility(VISIBLE);
                badgeView.setText(badgeText);
            } else {
                badgeView.setVisibility(GONE);
            }

            updateColors();
        }

        @Override
        public void updateColors() {
            int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider);
            iconView.setColorFilter(accent);
            badgeView.setTextColor(accent);
            titleView.setTextColor(LagramGraphite.ink(resourcesProvider));
            subtitleView.setTextColor(LagramGraphite.secondary(resourcesProvider));
            arrowView.setColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider));
        }

        public static class Factory extends UItem.UItemFactory<SubCategoryCardCell> {
            static { setup(new Factory()); }

            @Override
            public SubCategoryCardCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new SubCategoryCardCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((SubCategoryCardCell) view).bind(item.iconResId, item.text, item.subtext, item.textValue);
            }

            public static UItem of(int id, int iconResId, CharSequence title, CharSequence subtitle, CharSequence badge) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                item.iconResId = iconResId;
                item.text = title;
                item.subtext = subtitle;
                item.textValue = badge;
                return item;
            }
        }
    }

    // =============================================================================================
    // 2. IconSwitchCell
    // Switch row with an optional description that wraps with the system font size.
    // =============================================================================================
    public static class IconSwitchCell extends FrameLayout implements Theme.Colorable {

        private final Theme.ResourcesProvider resourcesProvider;
        private final ImageView iconView;
        private final TextView titleView;
        private final TextView subtitleView;
        private final Switch checkBox;
        public IconSwitchCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setMinimumHeight(dp(52));

            iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.CENTER);
            addView(iconView, LayoutHelper.createFrame(28, 28,
                    (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL,
                    16, 0, 16, 0));

            LinearLayout textCol = new LinearLayout(context);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            addView(textCol, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.CENTER_VERTICAL,
                    LocaleController.isRTL ? 76 : 60, 8, LocaleController.isRTL ? 60 : 76, 8));

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            subtitleView = new TextView(context);
            subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            subtitleView.setMaxLines(2);
            subtitleView.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));

            checkBox = new Switch(context, resourcesProvider);
            checkBox.setClickable(false);
            checkBox.setFocusable(false);
            checkBox.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            checkBox.setColors(Theme.key_switchTrack, Theme.key_windowBackgroundWhiteBlueText4, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
            addView(checkBox, LayoutHelper.createFrame(48, 28,
                    (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL,
                    16, 0, 16, 0));
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(android.widget.Switch.class.getName());
            info.setCheckable(true);
            info.setChecked(checkBox.isChecked());
            info.setText(subtitleView.getVisibility() == VISIBLE
                    ? TextUtils.concat(titleView.getText(), ", ", subtitleView.getText()) : titleView.getText());
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            boolean material = LagramConfig.isMaterialExpressiveEnabled();
            checkBox.getLayoutParams().width = dp(material ? 52 : 48);
            checkBox.getLayoutParams().height = dp(material ? 32 : 28);
            int lines = material ? 2 : 1;
            if (titleView.getMaxLines() != lines) {
                titleView.setSingleLine(!material);
                titleView.setMaxLines(lines);
                titleView.setEllipsize(TextUtils.TruncateAt.END);
            }
            // RecyclerView can supply AT_MOST: the segment must fill its available
            // width, while its height still follows wrapped text and font scaling.
            super.onMeasure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec),
                    MeasureSpec.EXACTLY), heightMeasureSpec);
        }

        public void bind(int iconResId, CharSequence title, CharSequence subtitle, boolean checked) {
            iconView.setImageResource(iconResId);
            titleView.setText(title);

            if (!TextUtils.isEmpty(subtitle)) {
                subtitleView.setVisibility(VISIBLE);
                subtitleView.setText(subtitle);
            } else {
                subtitleView.setVisibility(GONE);
            }

            checkBox.setChecked(checked, false);
            updateColors();
        }

        @Override
        public void updateColors() {
            iconView.setColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider));
            titleView.setTextColor(LagramGraphite.ink(resourcesProvider));
            subtitleView.setTextColor(LagramGraphite.secondary(resourcesProvider));
            if (LagramConfig.isMaterialExpressiveEnabled()) {
                boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                LagramMaterial3Expressive palette = LagramMaterial3Expressive.SHARED;
                iconView.setColorFilter(palette.primaryReadable(dark));
                titleView.setTextColor(palette.onSurface(dark));
                subtitleView.setTextColor(palette.onSurfaceVariant(dark));
            }
            checkBox.invalidate();
        }

        public void setChecked(boolean checked) {
            checkBox.setChecked(checked, true);
        }

        public static class Factory extends UItem.UItemFactory<IconSwitchCell> {
            static { setup(new Factory()); }

            @Override
            public IconSwitchCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new IconSwitchCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((IconSwitchCell) view).bind(item.iconResId, item.text, item.subtext, item.checked);
            }

            public static UItem of(int id, int iconResId, CharSequence title, CharSequence subtitle, boolean checked) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                item.iconResId = iconResId;
                item.text = title;
                item.subtext = subtitle;
                item.checked = checked;
                return item;
            }


        }
    }

    // =============================================================================================
    // 3. SegmentedPillCell (Opexgram lc/j3.java & lc/i3.java)
    // Compact single-row or titled segmented pill selector with spring width & checkmark animation.
    // =============================================================================================
    public static class SegmentedPillCell extends FrameLayout {

        private final Theme.ResourcesProvider resourcesProvider;
        private final TextView titleView;
        private final LinearLayout pillsContainer;
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean needDivider;
        private int selectedIndex = -1;
        private String[] currentLabels;
        private Utilities.Callback<Integer> onSelectCallback;
        private final PillButton[] pillButtons = new PillButton[4];

        public SegmentedPillCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setWillNotDraw(false);

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            titleView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            addView(titleView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                    (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP, 20, 12, 20, 0));

            pillsContainer = new LinearLayout(context);
            pillsContainer.setOrientation(LinearLayout.HORIZONTAL);
            pillsContainer.setGravity(Gravity.CENTER_VERTICAL);
            pillsContainer.setPadding(dp(3), dp(3), dp(3), dp(3));
            addView(pillsContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 40,
                    Gravity.TOP, 16, 40, 16, 12));

            for (int i = 0; i < pillButtons.length; i++) {
                final int index = i;
                PillButton btn = new PillButton(context, resourcesProvider);
                btn.setOnClickListener(v -> {
                    if (selectedIndex == index) {
                        return;
                    }
                    AndroidUtilities.vibrate(v);
                    setSelectedIndex(index, true);
                    if (onSelectCallback != null) {
                        onSelectCallback.run(index);
                    }
                });
                pillButtons[i] = btn;
                pillsContainer.addView(btn);
            }
        }

        public void bind(CharSequence title, String[] labels, int selected, Utilities.Callback<Integer> callback, boolean divider) {
            this.needDivider = divider;
            this.onSelectCallback = callback;
            final boolean sameLabels = java.util.Arrays.equals(this.currentLabels, labels);
            this.currentLabels = labels;

            boolean hasTitle = !TextUtils.isEmpty(title);
            titleView.setVisibility(hasTitle ? VISIBLE : GONE);
            if (hasTitle) {
                titleView.setText(title);
                titleView.setTextColor(LagramGraphite.ink(resourcesProvider));
            }
            LayoutParams lp = (LayoutParams) pillsContainer.getLayoutParams();
            lp.topMargin = dp(hasTitle ? 38 : 10);
            lp.bottomMargin = dp(10);
            pillsContainer.setLayoutParams(lp);
            int trackColor = ColorUtils.setAlphaComponent(
                    LagramGraphite.secondary(resourcesProvider),
                    (resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark()) ? 32 : 20);
            pillsContainer.setBackground(Theme.createRoundRectDrawable(dp(11), trackColor));

            int count = labels != null ? Math.min(labels.length, pillButtons.length) : 0;
            for (int i = 0; i < pillButtons.length; i++) {
                PillButton btn = pillButtons[i];
                if (i < count) {
                    btn.setVisibility(VISIBLE);
                    btn.setText(labels[i]);
                    if (!sameLabels || btn.getLayoutParams() == null) {
                        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(0, dp(36), 1.0f);
                        if (i > 0) {
                            btnLp.leftMargin = dp(6);
                        }
                        btn.setLayoutParams(btnLp);
                    }
                } else {
                    btn.setVisibility(GONE);
                }
            }
            if (!sameLabels || this.selectedIndex != selected) {
                setSelectedIndex(selected, sameLabels && isAttachedToWindow());
            } else {
                for (int i = 0; i < count; i++) {
                    pillButtons[i].invalidate();
                }
            }
            invalidate();
        }

        public void setSelectedIndex(int selected, boolean animated) {
            if (this.selectedIndex == selected && animated) {
                return;
            }
            this.selectedIndex = selected;
            int count = currentLabels != null ? Math.min(currentLabels.length, pillButtons.length) : 0;
            for (int i = 0; i < count; i++) {
                boolean isSel = (i == selected);
                pillButtons[i].setSelectedState(isSel, animated);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) pillButtons[i].getLayoutParams();
                float targetWeight = isSel ? 1.18f : 0.94f;
                if (Math.abs(lp.weight - targetWeight) > 0.01f) {
                    lp.weight = targetWeight;
                    pillButtons[i].setLayoutParams(lp);
                }
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            boolean hasTitle = titleView.getVisibility() == VISIBLE;
            int h = dp(hasTitle ? 88 : 56) + (needDivider ? 1 : 0);
            super.onMeasure(
                    MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
            );
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            if (needDivider) {
                dividerPaint.setColor(Theme.getColor(Theme.key_divider, resourcesProvider));
                canvas.drawLine(dp(20), getMeasuredHeight() - 1, getMeasuredWidth() - dp(20), getMeasuredHeight() - 1, dividerPaint);
            }
        }

        private static class PillButton extends View {
            private final Theme.ResourcesProvider resourcesProvider;
            private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            private final RectF rect = new RectF();
            private final Path checkPath = new Path();
            private final Path pillPath = new Path();
            private final float[] pillRadii = new float[8];
            private String text = "";
            private float rawTextWidth;
            private float cachedEllipsizeWidth = Float.NaN;
            private String cachedDrawText = "";
            private float cachedDrawTextWidth;
            private final Paint.FontMetrics fontMetrics = new Paint.FontMetrics();
            private boolean selected;
            private float progress;
            private float animFrom;
            private float animTo;
            private long animStartMs;
            private boolean animRunning;
            private final Runnable animTicker = new Runnable() {
                @Override
                public void run() {
                    if (!animRunning || !isAttachedToWindow()) {
                        animRunning = false;
                        return;
                    }
                    final long elapsed = android.os.SystemClock.uptimeMillis() - animStartMs;
                    final float animScale = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.getAnimationScale(getContext());
                    final float raw = animScale <= 0.01f ? 1f : Math.min(1f, Math.max(0f, elapsed / ((float) LagramMotion.MICRO_DURATION_MS * animScale)));
                    final float eased = LagramMotion.controlSpring().getInterpolation(raw);
                    progress = animFrom + (animTo - animFrom) * eased;
                    invalidate();
                    if (raw >= 1f) {
                        animRunning = false;
                    } else {
                        postOnAnimation(this);
                    }
                }
            };

            PillButton(Context context, Theme.ResourcesProvider resourcesProvider) {
                super(context);
                this.resourcesProvider = resourcesProvider;
                textPaint.setTextSize(dp(12.5f));
                textPaint.setTypeface(AndroidUtilities.bold());
                textPaint.getFontMetrics(fontMetrics);
                borderPaint.setStyle(Paint.Style.STROKE);
                borderPaint.setStrokeWidth(dpf2(1f));
                checkPaint.setStyle(Paint.Style.STROKE);
                checkPaint.setStrokeCap(Paint.Cap.ROUND);
                checkPaint.setStrokeJoin(Paint.Join.ROUND);
                checkPaint.setStrokeWidth(dpf2(1.8f));
            }

            @Override
            public void setPressed(boolean pressed) {
                boolean changed = pressed != isPressed();
                super.setPressed(pressed);
                if (changed) LagramMaterial3Expressive.animateSettingPress(this, pressed);
            }

            void setText(String label) {
                String next = label != null ? label : "";
                if (TextUtils.equals(text, next)) return;
                text = next;
                rawTextWidth = textPaint.measureText(text);
                cachedEllipsizeWidth = Float.NaN;
                invalidate();
            }

            void setSelectedState(boolean sel, boolean animated) {
                if (this.selected == sel && animated) {
                    return;
                }
                this.selected = sel;
                removeCallbacks(animTicker);
                animRunning = false;
                float target = sel ? 1f : 0f;
                if (!animated || !isAttachedToWindow()) {
                    progress = target;
                    invalidate();
                    return;
                }
                animFrom = progress;
                animTo = target;
                animStartMs = android.os.SystemClock.uptimeMillis();
                animRunning = true;
                postOnAnimation(animTicker);
                if (sel && getParent() instanceof android.view.ViewGroup) {
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.playConnectedTabSpring(
                            (android.view.ViewGroup) getParent(), this, null
                    );
                }
            }

            @Override
            protected void onDetachedFromWindow() {
                removeCallbacks(animTicker);
                animRunning = false;
                progress = selected ? 1f : 0f;
                super.onDetachedFromWindow();
            }

            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                int w = getWidth();
                int h = getHeight();
                if (w <= 0 || h <= 0) return;

                final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                        org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
                final boolean isM3 = LagramConfig.isMaterialExpressiveEnabled();
                final int unselectedBg = isM3 ? m3.secondaryContainer(isDark) : (LagramGraphite.enabled() ? LagramGraphite.surface(isDark) : (isDark ? 0xFF1C1C1C : 0xFFEFF1F5));
                final int selectedBg = isM3 ? m3.m3Accent(isDark) : (LagramGraphite.enabled() ? LagramGraphite.selected(isDark) : (isDark ? 0xFF353942 : 0xFFDADEE6));
                final int unselectedText = isM3 ? m3.onSecondaryContainer(isDark) : (LagramGraphite.enabled() ? LagramGraphite.secondary(isDark) : (isDark ? 0xFFB8BDC7 : 0xFF5A606B));
                final int selectedText = isM3 ? m3.onM3Accent(isDark) : (LagramGraphite.enabled() ? LagramGraphite.ink(isDark) : (isDark ? 0xFFFFFFFF : 0xFF1A1B1E));
                final float colorP = Math.max(0f, Math.min(1f, progress));
                int bgColor = ColorUtils.blendARGB(unselectedBg, selectedBg, colorP);
                int textColor = ColorUtils.blendARGB(unselectedText, selectedText, colorP);

                boolean isFirst = true;
                boolean isLast = true;
                if (getParent() instanceof android.view.ViewGroup) {
                    android.view.ViewGroup vg = (android.view.ViewGroup) getParent();
                    int idx = vg.indexOfChild(this);
                    int cnt = vg.getChildCount();
                    if (idx >= 0 && cnt > 0) {
                        isFirst = (idx == 0);
                        isLast = (idx == cnt - 1);
                    }
                }
                final boolean isPearl = LagramConfig.isPearlV4DefaultStyle();
                float padX = isPearl ? dpf2(2.5f) : dpf2(1.5f);
                float padY = dpf2(1.8f) - dpf2(1.4f) * colorP;
                rect.set(padX, padY, w - padX, h - padY);
                if (isPearl) {
                    textColor = org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawConnected(
                            canvas, this, rect, resourcesProvider, isDark, colorP, 1f,
                            getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? isLast : isFirst,
                            getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? isFirst : isLast, dp(9));
                } else if (LagramGraphite.enabled()) {
                    bgPaint.setColor(bgColor);
                    canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, bgPaint);
                } else {
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.fillConnectedGroupRadii(
                            pillRadii, rect.height(), LocaleController.isRTL ? isLast : isFirst,
                            LocaleController.isRTL ? isFirst : isLast, progress, dpf2(8f)
                    );
                    pillPath.rewind();
                    pillPath.addRoundRect(rect, pillRadii, Path.Direction.CW);

                    bgPaint.setColor(bgColor);
                    canvas.drawPath(pillPath, bgPaint);
                }

                boolean drawCheck = progress > 0.05f && (rawTextWidth + dp(20) <= w);
                float iconSpace = drawCheck ? dp(14) * colorP : 0f;
                float maxTextW = Math.max(dp(16), w - dp(8) - iconSpace);
                if (cachedEllipsizeWidth != maxTextW) {
                    cachedEllipsizeWidth = maxTextW;
                    cachedDrawText = TextUtils.ellipsize(text, textPaint, maxTextW, TextUtils.TruncateAt.END).toString();
                    cachedDrawTextWidth = textPaint.measureText(cachedDrawText);
                }
                String drawStr = cachedDrawText;
                float textW = cachedDrawTextWidth;
                float totalW = textW + iconSpace;
                float startX = (w - totalW) / 2f;

                if (drawCheck) {
                    float cx = startX + dp(5) * colorP;
                    float cy = h / 2f;
                    final float checkScale = Math.max(0f, progress);
                    canvas.save();
                    canvas.scale(checkScale, checkScale, cx, cy);
                    checkPaint.setColor(textColor);
                    checkPath.rewind();
                    checkPath.moveTo(cx - dp(4.0f), cy + dp(0.2f));
                    checkPath.lineTo(cx - dp(1.1f), cy + dp(3.0f));
                    checkPath.lineTo(cx + dp(4.2f), cy - dp(2.6f));
                    canvas.drawPath(checkPath, checkPaint);
                    canvas.restore();
                }

                textPaint.setColor(textColor);
                float textY = h / 2f - (fontMetrics.ascent + fontMetrics.descent) / 2f;
                canvas.drawText(drawStr, startX + iconSpace, textY, textPaint);
            }
        }

        public static class Factory extends UItem.UItemFactory<SegmentedPillCell> {
            static { setup(new Factory()); }

            @Override
            public SegmentedPillCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new SegmentedPillCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((SegmentedPillCell) view).bind(item.text, item.texts, item.intValue, item.intCallback, divider);
            }

            @Override
            public boolean isClickable() {
                return false;
            }

            @Override
            public boolean equals(UItem a, UItem b) {
                return a.id == b.id && TextUtils.equals(a.text, b.text) && java.util.Arrays.equals(a.texts, b.texts);
            }

            @Override
            public boolean contentsEquals(UItem a, UItem b) {
                return a.intValue == b.intValue && TextUtils.equals(a.text, b.text) && java.util.Arrays.equals(a.texts, b.texts);
            }

            public static UItem of(int id, CharSequence title, String[] choices, int selectedIndex, Utilities.Callback<Integer> onSelected) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                item.text = title;
                item.texts = choices;
                item.intValue = selectedIndex;
                item.intCallback = onSelected;
                return item;
            }
        }
    }

    // =============================================================================================
    // 4. InlineSliderCell (Opexgram lc/z5.java & lc/b6.java)
    // Compact inline SeekBarView with title, live pill badge, and 1-tap default reset button.
    // =============================================================================================
    public static class InlineSliderCell extends FrameLayout {

        private final Theme.ResourcesProvider resourcesProvider;
        private final TextView titleView;
        private final TextView valueBadgeView;
        private final TextView resetBadgeView;
        private final SeekBarView seekBarView;
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private int minValue = 0;
        private int maxValue = 100;
        private int currentValue = 50;
        private int defaultValue = 50;
        private String suffix = "";
        private boolean needDivider;
        private Utilities.Callback<Integer> onChangeCallback;

        private boolean valueColorsSet, resetColorsSet;
        private int lastValueAccent, lastValueFill, lastResetGray;

        public InlineSliderCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setWillNotDraw(false);

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            addView(titleView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP, 20, 12, 110, 0));

            LinearLayout rightRow = new LinearLayout(context);
            rightRow.setOrientation(LinearLayout.HORIZONTAL);
            rightRow.setGravity(Gravity.CENTER_VERTICAL);
            addView(rightRow, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 26,
                    (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP, 20, 10, 20, 0));

            resetBadgeView = new TextView(context);
            resetBadgeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
            resetBadgeView.setTypeface(AndroidUtilities.bold());
            resetBadgeView.setText("↺");
            resetBadgeView.setGravity(Gravity.CENTER);
            resetBadgeView.setPadding(dp(7), dp(2), dp(7), dp(2));
            resetBadgeView.setOnClickListener(v -> {
                if (currentValue != defaultValue) {
                    AndroidUtilities.vibrate(v);
                    applyValue(defaultValue, true);
                }
            });
            rightRow.addView(resetBadgeView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 22, 0, 0, 6, 0));

            valueBadgeView = new TextView(context);
            valueBadgeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            valueBadgeView.setTypeface(AndroidUtilities.bold());
            valueBadgeView.setGravity(Gravity.CENTER);
            valueBadgeView.setPadding(dp(9), dp(2), dp(9), dp(2));
            rightRow.addView(valueBadgeView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 22));

            seekBarView = new SeekBarView(context, true, resourcesProvider);
            seekBarView.setReportChanges(true);
            seekBarView.setDelegate(new SeekBarView.SeekBarViewDelegate() {
                @Override
                public void onSeekBarDrag(boolean stop, float progress) {
                    int val = Math.round(minValue + progress * (maxValue - minValue));
                    val = Utilities.clamp(val, maxValue, minValue);
                    if (val != currentValue) {
                        currentValue = val;
                        updateBadges();
                        if (onChangeCallback != null) {
                            onChangeCallback.run(currentValue);
                        }
                    }
                }

                @Override
                public void onSeekBarPressed(boolean pressed) {}
            });
            addView(seekBarView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 38, Gravity.TOP, 6, 36, 6, 0));
        }

        private void applyValue(int newVal, boolean notify) {
            currentValue = Utilities.clamp(newVal, maxValue, minValue);
            float progress = maxValue > minValue ? (currentValue - minValue) / (float) (maxValue - minValue) : 0f;
            seekBarView.setProgress(progress, true);
            updateBadges();
            if (notify && onChangeCallback != null) {
                onChangeCallback.run(currentValue);
            }
        }

        private void updateBadges() {
            int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider);
            final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            int fill = ColorUtils.setAlphaComponent(accent, isDark ? 45 : 30);
            valueBadgeView.setText(currentValue + suffix);
            // Dragging changes the label, not its theme-colored rounded surface.
            if (!valueColorsSet || accent != lastValueAccent || fill != lastValueFill) {
                valueColorsSet = true;
                lastValueAccent = accent;
                lastValueFill = fill;
                valueBadgeView.setTextColor(accent);
                valueBadgeView.setBackground(Theme.createRoundRectDrawable(dp(11), fill));
            }

            boolean modified = currentValue != defaultValue;
            resetBadgeView.setVisibility(modified ? VISIBLE : GONE);
            if (modified) {
                int gray = LagramGraphite.secondary(resourcesProvider);
                if (!resetColorsSet || gray != lastResetGray) {
                    resetColorsSet = true;
                    lastResetGray = gray;
                    resetBadgeView.setTextColor(gray);
                    resetBadgeView.setBackground(Theme.createRoundRectDrawable(dp(11),
                            ColorUtils.setAlphaComponent(gray, 28)));
                }
            }
        }

        public void bind(CharSequence title, int min, int max, int current, int defVal, String unitSuffix, Utilities.Callback<Integer> callback, boolean divider) {
            this.minValue = min;
            this.maxValue = max;
            this.defaultValue = defVal;
            this.currentValue = Utilities.clamp(current, max, min);
            this.suffix = unitSuffix != null ? unitSuffix : "";
            this.onChangeCallback = callback;
            this.needDivider = divider;

            titleView.setText(title);
            titleView.setTextColor(LagramGraphite.ink(resourcesProvider));
            float progress = max > min ? (currentValue - min) / (float) (max - min) : 0f;
            seekBarView.setProgress(progress, false);
            updateBadges();
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(
                    MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(76) + (needDivider ? 1 : 0), MeasureSpec.EXACTLY)
            );
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            if (needDivider) {
                dividerPaint.setColor(Theme.getColor(Theme.key_divider, resourcesProvider));
                canvas.drawLine(dp(20), getMeasuredHeight() - 1, getMeasuredWidth() - dp(20), getMeasuredHeight() - 1, dividerPaint);
            }
        }

        public static class Factory extends UItem.UItemFactory<InlineSliderCell> {
            static { setup(new Factory()); }

            @Override
            public InlineSliderCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new InlineSliderCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                int[] meta = (int[]) item.object; // [min, max, defVal]
                String unit = item.textValue != null ? item.textValue.toString() : "";
                final Utilities.Callback<Integer> cb = item.intCallback;
                ((InlineSliderCell) view).bind(item.text, meta[0], meta[1], item.intValue, meta[2], unit, val -> {
                    item.intValue = val;
                    if (cb != null) {
                        cb.run(val);
                    }
                }, divider);
            }

            @Override
            public boolean isClickable() {
                return false;
            }

            public static UItem of(int id, CharSequence title, int min, int max, int current, int defaultValue, String suffix, Utilities.Callback<Integer> onChange) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                item.text = title;
                item.intValue = current;
                item.textValue = suffix;
                item.object = new int[]{min, max, defaultValue};
                item.intCallback = onChange;
                return item;
            }
        }
    }

    // =============================================================================================
    // 5. RealChatMessagesPreviewCell
    // Embeds REAL Telegram ChatMessageCell instances over the user's actual chat wallpaper
    // (`Theme.getCachedWallpaperNonBlocking()`), rendering through the real `MessageDrawable`.
    // =============================================================================================
    public static class RealChatMessagesPreviewCell extends LinearLayout implements NotificationCenter.NotificationCenterDelegate {

        public static final int MODE_BUBBLES_AND_GLASS = 0;
        public static final int MODE_MESSAGE_MENU = 1;

        private final Theme.ResourcesProvider resourcesProvider;
        private final ChatMessageCell[] cells = new ChatMessageCell[2];
        private final Rect wallpaperBounds = new Rect();
        private final Runnable refreshPreviewOnFrame = this::updatePreview;
        private boolean previewLayoutPending;
        private BackgroundGradientDrawable gradientWallpaper;
        private BackgroundGradientDrawable.Disposable backgroundGradientDisposable;
        private ColorDrawable fallbackBgDrawable;
        private int mode = -1;
        private boolean previewOutgoingRead = true;
        private final Paint edgeTopPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgeBottomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int lastEdgeH = -1;
        private boolean lastEdgeDark;
        private ActionBarPopupWindow.ActionBarPopupWindowLayout menuPreview;
        private LagramMessageMenuBar menuBar;
        private int menuStyle = -1;

        @SuppressLint("ClickableViewAccessibility")
        public RealChatMessagesPreviewCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setWillNotDraw(false);
            setOrientation(LinearLayout.VERTICAL);
            setPadding(0, dp(14), 0, dp(14));
            setOnClickListener(v -> {
                if (mode == MODE_BUBBLES_AND_GLASS) {
                    previewOutgoingRead = !previewOutgoingRead;
                    buildMessages(MODE_BUBBLES_AND_GLASS);
                    refreshPreview();
                }
            });

            int currentAccount = UserConfig.selectedAccount;
            for (int a = 0; a < cells.length; a++) {
                cells[a] = new ChatMessageCell(context, currentAccount, false, null, resourcesProvider) {
                    @Override
                    public boolean onTouchEvent(MotionEvent event) {
                        return false;
                    }
                };
                cells[a].setDelegate(new ChatMessageCell.ChatMessageCellDelegate() {
                    @Override
                    public boolean canPerformActions() {
                        return false;
                    }
                });
                cells[a].isChat = false;
                cells[a].setFullyDraw(true);
                addView(cells[a], LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            }

        }

        private void buildMessages(int targetMode) {
            this.mode = targetMode;
            int currentAccount = UserConfig.selectedAccount;
            int now = (int) (System.currentTimeMillis() / 1000);
            long selfId = UserConfig.getInstance(currentAccount).getClientUserId();

            boolean focus = targetMode == MODE_MESSAGE_MENU;
            cells[0].setMessageObject(createMessage(currentAccount, selfId, 1, now - 60,
                    LocaleController.getString(focus ? R.string.LagramPreviewMenuMessage : R.string.LagramPreviewIncoming), false),
                    null, false, false, false);
            cells[1].setVisibility(focus ? GONE : VISIBLE);
            if (!focus) {
                cells[1].setMessageObject(createMessage(currentAccount, selfId, 2, now,
                        LocaleController.getString(R.string.LagramPreviewOutgoing), true, !previewOutgoingRead),
                        null, false, false, false);
            }
        }

        static MessageObject createMessage(int account, long selfId, int id, int time, String text, boolean outgoing) {
            return createMessage(account, selfId, id, time, text, outgoing, false);
        }

        private static MessageObject createMessage(int account, long selfId, int id, int time, String text, boolean outgoing, boolean unread) {
            TLRPC.Message message = new TLRPC.TL_message();
            message.id = id;
            message.date = time;
            message.message = text;
            message.flags = 256;
            message.out = outgoing;
            message.unread = unread;
            message.dialog_id = 1;
            message.peer_id = new TLRPC.TL_peerUser();
            message.peer_id.user_id = outgoing ? 0 : selfId;
            message.from_id = new TLRPC.TL_peerUser();
            message.from_id.user_id = outgoing ? selfId : 0;
            return new MessageObject(account, message, true, false);
        }

        private void updateMenuPreview() {
            boolean showMenu = mode == MODE_MESSAGE_MENU;
            int style = LagramConfig.messageFocusStyle;
            if (menuPreview != null && (!showMenu || menuStyle != style)) {
                if (menuBar != null) {
                    menuBar.cancelExpandAnimation();
                    menuBar = null;
                }
                removeView(menuPreview);
                menuPreview = null;
            }
            if (!showMenu || menuPreview != null) {
                return;
            }
            menuStyle = style;
            menuPreview = new ActionBarPopupWindow.ActionBarPopupWindowLayout(getContext(), resourcesProvider);
            menuPreview.setFitItems(true);
            // The menu uses the chat renderer with inert actions.
            int[] strings = {R.string.Reply, R.string.Copy, R.string.Forward};
            int[] icons = {R.drawable.msg_reply_small, R.drawable.msg_copy, R.drawable.msg_forward};
            ActionBarMenuSubItem[] actions = new ActionBarMenuSubItem[strings.length];
            for (int i = 0; i < actions.length; i++) {
                actions[i] = new ActionBarMenuSubItem(getContext(), i == 0, i == actions.length - 1, resourcesProvider);
                actions[i].setTextAndIcon(LocaleController.getString(strings[i]), icons[i]);
                menuPreview.addView(actions[i], LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));
            }
            addView(menuPreview, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 8, 2, 8, 0));
            if (style != LagramConfig.FOCUS_STYLE_LIST) {
                menuBar = LagramMessageMenuBar.create(actions, style, resourcesProvider, menuPreview,
                        getWidth() > 0 ? getWidth() - dp(32) : dp(280), false, this::requestLayout);
            }
        }

        public void setMode(int newMode) {
            if (mode != newMode) {
                buildMessages(newMode);
            }
            refreshPreview();
        }

        public void refreshPreview() {
            previewLayoutPending = true;
            refreshBubbleEffect();
        }

        public void refreshBubbleEffect() {
            removeCallbacks(refreshPreviewOnFrame);
            postOnAnimation(refreshPreviewOnFrame);
        }

        private void updatePreview() {
            if (mode < 0) {
                buildMessages(MODE_BUBBLES_AND_GLASS);
            }
            updateMenuPreview();
            boolean resetLayout = previewLayoutPending;
            previewLayoutPending = false;
            for (ChatMessageCell cell : cells) {
                if (cell.getVisibility() != VISIBLE) {
                    continue;
                }
                if (resetLayout) {
                    if (cell.currentBackgroundDrawable != null) {
                        cell.currentBackgroundDrawable.forceInvalidatePath = true;
                    }
                    cell.forceResetMessageObject();
                }
                cell.invalidate();
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            Drawable wallpaper = Theme.getCachedWallpaperNonBlocking();
            if (SharedConfig.compactMode) {
                int color = Theme.getColor(Theme.key_chat_compact_background, resourcesProvider);
                if (fallbackBgDrawable == null || fallbackBgDrawable.getColor() != color) {
                    fallbackBgDrawable = new ColorDrawable(color);
                }
                wallpaper = fallbackBgDrawable;
            }
            BackgroundGradientDrawable gradient = wallpaper instanceof BackgroundGradientDrawable
                    ? (BackgroundGradientDrawable) wallpaper : null;
            if (gradient != gradientWallpaper) {
                releaseGradientWallpaper();
                gradientWallpaper = gradient;
            }
            if (wallpaper != null) {
                wallpaper.copyBounds(wallpaperBounds);
                if (wallpaper instanceof ColorDrawable || wallpaper instanceof GradientDrawable || wallpaper instanceof MotionBackgroundDrawable) {
                    wallpaper.setBounds(0, 0, getWidth(), getHeight());
                    if (gradientWallpaper != null) {
                        backgroundGradientDisposable = gradientWallpaper.drawExactBoundsSize(canvas, this);
                    } else {
                        wallpaper.draw(canvas);
                    }
                } else {
                    StoryEntry.drawBackgroundDrawable(canvas, wallpaper, getWidth(), getHeight());
                }
                wallpaper.setBounds(wallpaperBounds);
            }
            for (ChatMessageCell cell : cells) {
                if (cell.getVisibility() == VISIBLE && cell.drawBackgroundInParent() && cell.currentBackgroundDrawable != null) {
                    canvas.save();
                    canvas.translate(0, cell.getY());
                    cell.setBackgroundTopY(true);
                    cell.currentBackgroundDrawable.draw(canvas);
                    canvas.restore();
                }
            }
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            super.dispatchDraw(canvas);
            if (mode == MODE_BUBBLES_AND_GLASS && LagramConfig.chatEdgeBlur) {
                final int h = getHeight();
                final int w = getWidth();
                final int edgeH = dp(18);
                if (h > edgeH * 2 && w > 0) {
                    final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                    if (lastEdgeH != h || lastEdgeDark != isDark) {
                        lastEdgeH = h;
                        lastEdgeDark = isDark;
                        final int cEdge = isDark ? 0x5A0A0D12 : 0x6EFFFFFF;
                        edgeTopPaint.setShader(new android.graphics.LinearGradient(0, 0, 0, edgeH, cEdge, 0x00000000, android.graphics.Shader.TileMode.CLAMP));
                        edgeBottomPaint.setShader(new android.graphics.LinearGradient(0, h - edgeH, 0, h, 0x00000000, cEdge, android.graphics.Shader.TileMode.CLAMP));
                    }
                    canvas.drawRect(0, 0, w, edgeH, edgeTopPaint);
                    canvas.drawRect(0, h - edgeH, w, h, edgeBottomPaint);
                }
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (menuBar != null && w != oldw) {
                menuBar.updateAvailableWidth(Math.max(dp(80), w - dp(32)));
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewWallpapper);
            refreshPreview();
        }

        @Override
        protected void onDetachedFromWindow() {
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewWallpapper);
            removeCallbacks(refreshPreviewOnFrame);
            if (menuBar != null) {
                menuBar.cancelExpandAnimation();
            }
            releaseGradientWallpaper();
            super.onDetachedFromWindow();
        }

        @Override
        public void didReceivedNotification(int id, int account, Object... args) {
            refreshPreview();
        }

        private void releaseGradientWallpaper() {
            if (backgroundGradientDisposable != null) {
                backgroundGradientDisposable.dispose();
                backgroundGradientDisposable = null;
            }
            gradientWallpaper = null;
        }

        public static class Factory extends UItem.UItemFactory<RealChatMessagesPreviewCell> {
            static { setup(new Factory()); }

            @Override
            public RealChatMessagesPreviewCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new RealChatMessagesPreviewCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((RealChatMessagesPreviewCell) view).setMode(item.intValue);
            }

            @Override
            public boolean isClickable() {
                return false;
            }

            public static UItem of(int id, int mode) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                item.intValue = mode;
                return item;
            }
        }
    }

    // =============================================================================================
    // RealChatMessageFocusPreviewCell — Compact Static Real-Time Lagram Style Preview
    // Uses 100% REAL Lagram chat components (active chat wallpaper, real ChatMessageCell,
    // static hardware RenderEffect blur, real PearlV4 reactions pill & real LagramMessageMenuBar)
    // with ZERO running animations so settings stay instant and lightweight.
    // =============================================================================================
    public static class RealChatMessageFocusPreviewCell extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {

        private static final String[] PREVIEW_REACTIONS = {"\uD83D\uDC4D", "\u2764\uFE0F", "\uD83D\uDD25", "\uD83D\uDE02", "\uD83D\uDE4F"};

        private final Theme.ResourcesProvider resourcesProvider;
        private final LinearLayout backgroundLayer;
        private final View dimOverlay;
        private final LinearLayout foregroundStage;
        private final LinearLayout reactionsPill;
        private final ChatMessageCell bgTopCell;
        private final ChatMessageCell bgBottomCell;
        private final ChatMessageCell focalCell;
        private final FocusBackdropBlurSource backdropBlurSource;
        private final BlurredBackgroundDrawableViewFactory liveGlassFactory;
        private final BlurredBackgroundDrawable reactionsGlass;
        private final Rect wallpaperBounds = new Rect();
        private final Paint scrimGlassPaint = new Paint();
        private final Runnable refreshOnFrame = this::updatePreview;

        private BackgroundGradientDrawable gradientWallpaper;
        private BackgroundGradientDrawable.Disposable backgroundGradientDisposable;
        private ColorDrawable fallbackBgDrawable;

        private ActionBarPopupWindow.ActionBarPopupWindowLayout menuPreview;
        private BlurredBackgroundDrawable menuGlass;
        private LagramMessageMenuBar menuBar;
        private int menuStyle = -1;

        private boolean lastBlurApplied;
        private boolean hasAppliedBlurState;
        private ColorMatrixColorFilter focusSatFilter;

        private final class FocusBackdropBlurSource implements GlassSource, BlurredBackgroundDrawableViewFactory.DrawableOwner {
            private RenderNode blurNode;
            private boolean dirty = true;
            private int cachedW = -1, cachedH = -1;
            private boolean lastDark;

            FocusBackdropBlurSource() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    blurNode = new RenderNode("FocusPreviewBlurBackdrop");
                    float radius = dp(18f);
                    blurNode.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
                }
            }

            void invalidateCache() {
                dirty = true;
            }

            void discard() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && blurNode != null) {
                    blurNode.discardDisplayList();
                }
                dirty = true;
            }

            private void drawRawBackdrop(Canvas canvas, int w, int h) {
                drawRealWallpaper(canvas, w, h, false);
            }

            @Override
            public BlurredBackgroundDrawable createDrawable() {
                return new BlurredBackgroundDrawable(this);
            }

            @Override
            public void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
                int w = Math.max(1, getWidth());
                int h = Math.max(1, getHeight());
                boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurNode != null && canvas.isHardwareAccelerated()) {
                    if (dirty || !blurNode.hasDisplayList() || cachedW != w || cachedH != h || lastDark != dark) {
                        dirty = false;
                        cachedW = w;
                        cachedH = h;
                        lastDark = dark;
                        blurNode.setPosition(0, 0, w, h);
                        Canvas c = blurNode.beginRecording();
                        drawRawBackdrop(c, w, h);
                        blurNode.endRecording();
                    }
                    canvas.drawRenderNode(blurNode);
                } else {
                    int base = dark ? 0xFF1D2229 : 0xFFF2F5FA;
                    scrimGlassPaint.setColor(base);
                    canvas.drawRect(0, 0, w, h, scrimGlassPaint);
                }
                if (dark) {
                    scrimGlassPaint.setColor(0x38000000);
                    canvas.drawRect(0, 0, w, h, scrimGlassPaint);
                }
            }
        }

        public RealChatMessageFocusPreviewCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setClipChildren(true);
            setClipToPadding(true);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(16));
                }
            });
            setClipToOutline(true);

            final int currentAccount = UserConfig.selectedAccount;

            backdropBlurSource = new FocusBackdropBlurSource();
            liveGlassFactory = new BlurredBackgroundDrawableViewFactory(backdropBlurSource);
            liveGlassFactory.setSourceRootView(new ViewPositionWatcher(this), this);
            liveGlassFactory.setLiquidGlassEffectAllowed(true);

            // 1. Static real chat background layer (live wallpaper + subtle surrounding bubbles)
            backgroundLayer = new LinearLayout(context) {
                @Override
                protected void onDraw(Canvas canvas) {
                    drawRealWallpaper(canvas, getWidth(), getHeight(), true);
                    drawCellBackgroundInParent(canvas, bgTopCell);
                    drawCellBackgroundInParent(canvas, bgBottomCell);
                }
            };
            backgroundLayer.setWillNotDraw(false);
            backgroundLayer.setOrientation(LinearLayout.VERTICAL);
            backgroundLayer.setPadding(0, dp(6), 0, dp(6));

            bgTopCell = createInertChatCell(context, currentAccount, resourcesProvider);
            bgTopCell.setAlpha(0.75f);
            backgroundLayer.addView(bgTopCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            View spacer = new View(context);
            backgroundLayer.addView(spacer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 76));
            bgBottomCell = createInertChatCell(context, currentAccount, resourcesProvider);
            bgBottomCell.setAlpha(0.75f);
            backgroundLayer.addView(bgBottomCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
            addView(backgroundLayer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            // 2. Subtle focus scrim between chat layer and foreground
            dimOverlay = new View(context);
            dimOverlay.setBackgroundColor(Color.BLACK);
            dimOverlay.setAlpha(0f);
            addView(dimOverlay, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            // 3. Compact centered foreground stage: PearlV4 reactions pill + real ChatMessageCell + real menu
            foregroundStage = new LinearLayout(context) {
                @Override
                protected void onDraw(Canvas canvas) {
                    drawCellBackgroundInParent(canvas, focalCell);
                }
            };
            foregroundStage.setWillNotDraw(false);
            foregroundStage.setOrientation(LinearLayout.VERTICAL);
            foregroundStage.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            foregroundStage.setClipChildren(false);
            foregroundStage.setClipToPadding(false);
            foregroundStage.setPadding(0, dp(10), 0, dp(10));

            reactionsPill = new LinearLayout(context);
            reactionsPill.setOrientation(LinearLayout.HORIZONTAL);
            reactionsPill.setGravity(Gravity.CENTER_VERTICAL);
            reactionsPill.setClipChildren(false);
            reactionsPill.setClipToPadding(false);
            reactionsPill.setPadding(dp(11), dp(5), dp(11), dp(5));
            reactionsGlass = liveGlassFactory.create(reactionsPill, BlurredBackgroundProviderImpl.scrimMenuBackground(resourcesProvider));
            reactionsGlass.setRadius(dp(18));
            reactionsGlass.setPadding(dp(4));
            reactionsGlass.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, resourcesProvider);
            reactionsPill.setBackground(reactionsGlass);
            for (int i = 0; i < PREVIEW_REACTIONS.length; i++) {
                TextView emojiView = new TextView(context);
                emojiView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
                emojiView.setIncludeFontPadding(false);
                emojiView.setGravity(Gravity.CENTER);
                emojiView.setText(Emoji.replaceEmoji(PREVIEW_REACTIONS[i], emojiView.getPaint().getFontMetricsInt(), false));
                reactionsPill.addView(emojiView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 22,
                        Gravity.CENTER_VERTICAL, i == 0 ? 0 : 9, 0, 0, 0));
            }
            foregroundStage.addView(reactionsPill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.START, 12, 0, 12, 4));

            focalCell = createInertChatCell(context, currentAccount, resourcesProvider);
            focalCell.setPivotX(dp(24));
            foregroundStage.addView(focalCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            addView(foregroundStage, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

            buildMessages();
        }

        private static ChatMessageCell createInertChatCell(Context context, int account, Theme.ResourcesProvider resourcesProvider) {
            ChatMessageCell cell = new ChatMessageCell(context, account, false, null, resourcesProvider) {
                @Override
                public boolean onTouchEvent(MotionEvent event) {
                    return false;
                }
            };
            cell.setDelegate(new ChatMessageCell.ChatMessageCellDelegate() {
                @Override
                public boolean canPerformActions() {
                    return false;
                }
            });
            cell.isChat = false;
            cell.setFullyDraw(true);
            return cell;
        }

        private void drawCellBackgroundInParent(Canvas canvas, ChatMessageCell cell) {
            if (cell != null && cell.getVisibility() == VISIBLE && cell.drawBackgroundInParent() && cell.currentBackgroundDrawable != null) {
                canvas.save();
                canvas.translate(cell.getX(), cell.getY());
                if (cell.getScaleX() != 1f || cell.getScaleY() != 1f) {
                    canvas.scale(cell.getScaleX(), cell.getScaleY(), cell.getPivotX(), cell.getPivotY());
                }
                cell.setBackgroundTopY(true);
                cell.currentBackgroundDrawable.draw(canvas);
                canvas.restore();
            }
        }

        private void buildMessages() {
            int currentAccount = UserConfig.selectedAccount;
            int now = (int) (System.currentTimeMillis() / 1000);
            long selfId = UserConfig.getInstance(currentAccount).getClientUserId();

            bgTopCell.setMessageObject(RealChatMessagesPreviewCell.createMessage(currentAccount, selfId, 11, now - 120,
                    LocaleController.getString(R.string.LagramPreviewOutgoing), true), null, false, false, false);
            focalCell.setMessageObject(RealChatMessagesPreviewCell.createMessage(currentAccount, selfId, 12, now - 60,
                    LocaleController.getString(R.string.LagramPreviewMenuMessage), false), null, false, false, false);
            bgBottomCell.setMessageObject(RealChatMessagesPreviewCell.createMessage(currentAccount, selfId, 13, now - 15,
                    LocaleController.getString(R.string.LagramPreviewIncoming), true), null, false, false, false);
        }

        private void updateMenuPreview() {
            int style = LagramConfig.messageFocusEnabled ? LagramConfig.messageFocusStyle : LagramConfig.FOCUS_STYLE_LIST;
            if (menuPreview != null && menuStyle != style) {
                if (menuBar != null) {
                    menuBar.cancelExpandAnimation();
                    menuBar = null;
                }
                foregroundStage.removeView(menuPreview);
                menuPreview = null;
                if (menuGlass != null) {
                    menuGlass.discardDisplayList();
                    menuGlass = null;
                }
            }
            if (menuPreview != null) {
                return;
            }
            menuStyle = style;
            menuPreview = new ActionBarPopupWindow.ActionBarPopupWindowLayout(getContext(), resourcesProvider);
            menuPreview.setFitItems(true);
            menuGlass = liveGlassFactory.create(menuPreview, BlurredBackgroundProviderImpl.scrimMenuBackground(resourcesProvider));
            menuGlass.setPadding(dp(4));
            menuGlass.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, resourcesProvider);
            menuGlass.setReferenceCard();
            menuPreview.setBackground(menuGlass);
            // Set radius AFTER setBackground() because ActionBarPopupWindowLayout.setBackgroundDrawable resets it to dp(20)
            menuGlass.setRadius(dp(style == LagramConfig.FOCUS_STYLE_CAPSULE ? 22 : 18));

            int[] strings = style == LagramConfig.FOCUS_STYLE_LIST
                    ? new int[]{R.string.Reply, R.string.Copy, R.string.Forward}
                    : new int[]{R.string.Reply, R.string.Copy, R.string.Forward, R.string.Delete};
            int[] icons = style == LagramConfig.FOCUS_STYLE_LIST
                    ? new int[]{R.drawable.msg_reply_small, R.drawable.msg_copy, R.drawable.msg_forward}
                    : new int[]{R.drawable.msg_reply_small, R.drawable.msg_copy, R.drawable.msg_forward, R.drawable.msg_delete};
            int rowH = style == LagramConfig.FOCUS_STYLE_LIST ? 36 : 44;
            ActionBarMenuSubItem[] actions = new ActionBarMenuSubItem[strings.length];
            for (int i = 0; i < actions.length; i++) {
                actions[i] = new ActionBarMenuSubItem(getContext(), i == 0, i == actions.length - 1, resourcesProvider);
                actions[i].setTextAndIcon(LocaleController.getString(strings[i]), icons[i]);
                actions[i].setClickable(false);
                actions[i].setFocusable(false);
                menuPreview.addView(actions[i], LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, rowH));
            }
            foregroundStage.addView(menuPreview, LayoutHelper.createLinear(
                    LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.START, 10, 4, 10, 0));
            if (style != LagramConfig.FOCUS_STYLE_LIST) {
                menuBar = LagramMessageMenuBar.create(actions, style, resourcesProvider, menuPreview,
                        getWidth() > 0 ? getWidth() - dp(28) : dp(300), false, this::requestLayout);
            }
            requestLayout();
        }

        public void refreshPreview() {
            removeCallbacks(refreshOnFrame);
            postOnAnimation(refreshOnFrame);
        }

        private void updatePreview() {
            updateMenuPreview();
            applyStaticFocusVisuals();

            refreshCell(bgTopCell);
            refreshCell(bgBottomCell);
            refreshCell(focalCell);
            backdropBlurSource.invalidateCache();
            if (reactionsGlass != null) {
                reactionsGlass.updateColors();
            }
            if (menuGlass != null) {
                menuGlass.updateColors();
            }
            backgroundLayer.invalidate();
            foregroundStage.invalidate();
            invalidate();
        }

        private static void refreshCell(ChatMessageCell cell) {
            if (cell == null) return;
            if (cell.currentBackgroundDrawable != null) {
                cell.currentBackgroundDrawable.forceInvalidatePath = true;
            }
            cell.forceResetMessageObject();
            cell.invalidate();
        }

        private void applyStaticFocusVisuals() {
            final boolean focusMode = LagramConfig.messageFocusEnabled;
            final boolean allowBlur = focusMode && LagramConfig.messageFocusBlur;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (!hasAppliedBlurState || lastBlurApplied != allowBlur) {
                    hasAppliedBlurState = true;
                    lastBlurApplied = allowBlur;
                    if (allowBlur) {
                        if (focusSatFilter == null) {
                            ColorMatrix cm = new ColorMatrix();
                            cm.setSaturation(1.15f);
                            focusSatFilter = new ColorMatrixColorFilter(cm);
                        }
                        float radius = dp(10);
                        backgroundLayer.setRenderEffect(RenderEffect.createColorFilterEffect(
                                focusSatFilter,
                                RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
                        ));
                    } else {
                        backgroundLayer.setRenderEffect(null);
                    }
                }
            }
            dimOverlay.setAlpha(focusMode ? 0.28f : 0.12f);

            float bubbleScale = focusMode ? 1.02f : 1f;
            focalCell.setScaleX(bubbleScale);
            focalCell.setScaleY(bubbleScale);
            focalCell.setTranslationY(0f);

            reactionsPill.setVisibility(VISIBLE);
            reactionsPill.setAlpha(1f);
            reactionsPill.setScaleX(1f);
            reactionsPill.setScaleY(1f);
            reactionsPill.setTranslationY(0f);

            if (menuPreview != null) {
                menuPreview.setVisibility(VISIBLE);
                menuPreview.setAlpha(1f);
                menuPreview.setScaleX(1f);
                menuPreview.setScaleY(1f);
                menuPreview.setTranslationY(0f);
            }
        }

        private void drawRealWallpaper(Canvas canvas, int w, int h, boolean trackDisposable) {
            if (w <= 0 || h <= 0) return;
            Drawable wallpaper = Theme.getCachedWallpaperNonBlocking();
            if (wallpaper == null) {
                wallpaper = Theme.getCachedWallpaper();
            }
            if (SharedConfig.compactMode) {
                int color = Theme.getColor(Theme.key_chat_compact_background, resourcesProvider);
                if (fallbackBgDrawable == null || fallbackBgDrawable.getColor() != color) {
                    fallbackBgDrawable = new ColorDrawable(color);
                }
                wallpaper = fallbackBgDrawable;
            }
            BackgroundGradientDrawable gradient = wallpaper instanceof BackgroundGradientDrawable
                    ? (BackgroundGradientDrawable) wallpaper : null;
            if (trackDisposable && gradient != gradientWallpaper) {
                releaseGradientWallpaper();
                gradientWallpaper = gradient;
            }
            if (wallpaper != null) {
                wallpaper.copyBounds(wallpaperBounds);
                if (wallpaper instanceof ColorDrawable || wallpaper instanceof GradientDrawable || wallpaper instanceof MotionBackgroundDrawable) {
                    wallpaper.setBounds(0, 0, w, h);
                    if (gradient != null && trackDisposable) {
                        backgroundGradientDisposable = gradient.drawExactBoundsSize(canvas, this);
                    } else {
                        wallpaper.draw(canvas);
                    }
                } else if (wallpaper instanceof BitmapDrawable && wallpaper.getIntrinsicWidth() > 0 && wallpaper.getIntrinsicHeight() > 0) {
                    int iw = wallpaper.getIntrinsicWidth();
                    int ih = wallpaper.getIntrinsicHeight();
                    float scale = Math.max((float) w / iw, (float) h / ih);
                    int dw = Math.round(iw * scale);
                    int dh = Math.round(ih * scale);
                    int dx = (w - dw) / 2;
                    int dy = (h - dh) / 2;
                    wallpaper.setBounds(dx, dy, dx + dw, dy + dh);
                    wallpaper.draw(canvas);
                } else {
                    StoryEntry.drawBackgroundDrawable(canvas, wallpaper, w, h);
                }
                wallpaper.setBounds(wallpaperBounds);
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int style = LagramConfig.messageFocusEnabled ? LagramConfig.messageFocusStyle : LagramConfig.FOCUS_STYLE_LIST;
            int targetH = dp(style == LagramConfig.FOCUS_STYLE_LIST ? 252 : 216);
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(targetH, MeasureSpec.EXACTLY));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            backdropBlurSource.invalidateCache();
            if (menuBar != null && w != oldw) {
                menuBar.updateAvailableWidth(Math.max(dp(80), w - dp(28)));
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewWallpapper);
            NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewTheme);
            refreshPreview();
        }

        @Override
        protected void onDetachedFromWindow() {
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewWallpapper);
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
            removeCallbacks(refreshOnFrame);
            if (menuBar != null) {
                menuBar.cancelExpandAnimation();
            }
            if (reactionsGlass != null) {
                reactionsGlass.discardDisplayList();
            }
            if (menuGlass != null) {
                menuGlass.discardDisplayList();
            }
            backdropBlurSource.discard();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backgroundLayer != null) {
                backgroundLayer.setRenderEffect(null);
                hasAppliedBlurState = false;
            }
            releaseGradientWallpaper();
            super.onDetachedFromWindow();
        }

        @Override
        public void didReceivedNotification(int id, int account, Object... args) {
            backdropBlurSource.invalidateCache();
            refreshPreview();
        }

        private void releaseGradientWallpaper() {
            if (backgroundGradientDisposable != null) {
                backgroundGradientDisposable.dispose();
                backgroundGradientDisposable = null;
            }
            gradientWallpaper = null;
        }

        public static class Factory extends UItem.UItemFactory<RealChatMessageFocusPreviewCell> {
            static { setup(new Factory()); }

            @Override
            public RealChatMessageFocusPreviewCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new RealChatMessageFocusPreviewCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((RealChatMessageFocusPreviewCell) view).refreshPreview();
            }

            @Override
            public boolean isClickable() {
                return false;
            }

            public static UItem of(int id) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                return item;
            }
        }
    }

    // =============================================================================================
    // 6. RealFolderTabsPreviewCell
    // Embeds the REAL Telegram FilterTabsView populated with the user's actual DialogFilters &
    // unread counts so folder tabs look & animate identically to the main chat list header.
    // =============================================================================================
    public static class RealFolderTabsPreviewCell extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {

        private static final int[] PREVIEW_AVATAR_DARK = new int[]{0xFF3E6B48, 0xFF385A7C};
        private static final int[] PREVIEW_AVATAR_LIGHT = new int[]{0xFF66B272, 0xFF5A9BD4};

        private final Theme.ResourcesProvider resourcesProvider;
        private final FrameLayout stage;
        private final FilterTabsView filterTabsView;
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint chatBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint avatarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF stageRect = new RectF();
        private boolean needDivider;
        private final Runnable rebuildTabsOnFrame = this::updateTabs;

        private final int currentAccount = UserConfig.selectedAccount;

        public RealFolderTabsPreviewCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setWillNotDraw(false);
            setPadding(dp(10), dp(10), dp(10), dp(10));

            stage = new FrameLayout(context) {
                @Override
                protected void onDraw(@NonNull Canvas canvas) {
                    super.onDraw(canvas);
                    final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                    final int w = getMeasuredWidth();
                    final int h = getMeasuredHeight();
                    stageRect.set(0, 0, w, h);
                    chatBgPaint.setColor(isDark ? 0xFF0E1116 : 0xFFEFF3F8);
                    canvas.drawRoundRect(stageRect, dp(18), dp(18), chatBgPaint);

                    // Subtle live chat rows behind the floating Glass folder bar (zero-alloc static palettes)
                    final int[] avColors = isDark ? PREVIEW_AVATAR_DARK : PREVIEW_AVATAR_LIGHT;
                    final int primaryBar = isDark ? 0x26FFFFFF : 0x1F0F172A;
                    final int secondaryBar = isDark ? 0x16FFFFFF : 0x120F172A;
                    for (int row = 0; row < 2; row++) {
                        final float cy = dp(78 + row * 40);
                        avatarPaint.setColor(avColors[row]);
                        canvas.drawCircle(dp(28), cy, dp(14), avatarPaint);

                        barPaint.setColor(primaryBar);
                        canvas.drawRoundRect(dp(52), cy - dp(9), dp(row == 0 ? 156 : 132), cy - dp(1), dp(4), dp(4), barPaint);

                        barPaint.setColor(secondaryBar);
                        canvas.drawRoundRect(dp(52), cy + dp(3), w - dp(row == 0 ? 52 : 76), cy + dp(9.5f), dp(3.5f), dp(3.5f), barPaint);

                        barPaint.setColor(secondaryBar);
                        canvas.drawRoundRect(w - dp(40), cy - dp(8), w - dp(14), cy - dp(2), dp(3), dp(3), barPaint);
                    }
                }
            };
            stage.setWillNotDraw(false);
            stage.setClipChildren(false);
            addView(stage, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 134, Gravity.CENTER));

            filterTabsView = new FilterTabsView(context, resourcesProvider);
            filterTabsView.setPadding(0, dp(6), 0, dp(6));
            filterTabsView.setDelegate(new FilterTabsView.FilterTabsViewDelegate() {
                @Override
                public void onPageSelected(FilterTabsView.Tab tab, boolean forward) {}

                @Override
                public void onPageScrolled(float progress) {}

                @Override
                public void onSamePageSelected() {}

                @Override
                public int getTabCounter(int tabId) {
                    if (LagramConfig.folderTabsCounter == LagramConfig.FOLDER_COUNTER_NONE) {
                        return 0;
                    }
                    ArrayList<MessagesController.DialogFilter> filters = MessagesController.getInstance(currentAccount).getDialogFilters();
                    if (tabId >= 0 && tabId < filters.size()) {
                        return filters.get(tabId).unreadCount;
                    }
                    return tabId == 0 ? 12 : (tabId == 1 ? 3 : 0);
                }

                @Override
                public boolean didSelectTab(FilterTabsView.TabView tabView, boolean selected) {
                    return false;
                }

                @Override
                public boolean isTabMenuVisible() {
                    return false;
                }

                @Override
                public void onDeletePressed(int id) {}

                @Override
                public void onPageReorder(int fromId, int toId) {}

                @Override
                public boolean canPerformActions() {
                    return true;
                }
            });
            stage.addView(filterTabsView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 8, 8, 8, 0));
            BlurredBackgroundDrawable background = previewGlassFactory(stage, resourcesProvider)
                    .create(filterTabsView, BlurredBackgroundProviderImpl.topPanel(resourcesProvider));
            background.setRadius(dp(18));
            background.setPadding(dp(6.666f));
            filterTabsView.setBlurredBackground(background);
            rebuildTabs();
        }

        public void rebuildTabs() {
            removeCallbacks(rebuildTabsOnFrame);
            postOnAnimation(rebuildTabsOnFrame);
        }

        private void updateTabs() {
            LagramConfig.ensureLoaded();
            final int prevSelected = filterTabsView.getCurrentTabStableId();
            if (filterTabsView.isAnimatingIndicator()) {
                filterTabsView.stopAnimatingIndicator();
                filterTabsView.setEnabled(true);
            }
            filterTabsView.resetTabId();
            filterTabsView.removeTabs();
            ArrayList<MessagesController.DialogFilter> filters = MessagesController.getInstance(currentAccount).getDialogFilters();
            filterTabsView.addLagramFolders(filters);
            if (filters.isEmpty()) {
                filterTabsView.addTab(0, 0, LocaleController.getString(R.string.FilterAllChats), null, false, true, false);
            }
            if (prevSelected >= 0) {
                filterTabsView.selectTabWithStableId(prevSelected);
            }
            filterTabsView.finishAddingTabs(false);
            filterTabsView.selectTabWithId(filterTabsView.getCurrentTabId(), 1.0f);
            filterTabsView.applyLagramContainerStyle();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.dialogFiltersUpdated);
            rebuildTabs();
        }

        @Override
        protected void onDetachedFromWindow() {
            NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.dialogFiltersUpdated);
            removeCallbacks(rebuildTabsOnFrame);
            super.onDetachedFromWindow();
        }

        @Override
        public void didReceivedNotification(int id, int account, Object... args) {
            rebuildTabs();
        }

        public void setNeedDivider(boolean divider) {
            if (this.needDivider != divider) {
                this.needDivider = divider;
                invalidate();
                requestLayout();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(
                    MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(154) + (needDivider ? 1 : 0), MeasureSpec.EXACTLY)
            );
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            if (needDivider) {
                dividerPaint.setColor(Theme.getColor(Theme.key_divider, resourcesProvider));
                canvas.drawLine(dp(20), getMeasuredHeight() - 1, getMeasuredWidth() - dp(20), getMeasuredHeight() - 1, dividerPaint);
            }
        }

        public static class Factory extends UItem.UItemFactory<RealFolderTabsPreviewCell> {
            static { setup(new Factory()); }

            @Override
            public RealFolderTabsPreviewCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new RealFolderTabsPreviewCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((RealFolderTabsPreviewCell) view).setNeedDivider(divider);
            }

            @Override
            public boolean isClickable() {
                return false;
            }

            public static UItem of(int id) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                return item;
            }
        }
    }

    // =============================================================================================
    // 7. RealMainTabsPreviewCell
    // Embeds REAL GlassTabView tabs (with user's avatar, News/Contacts, unread badge & bottom fade).
    // =============================================================================================
    public static class RealMainTabsPreviewCell extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {

        private final int currentAccount = UserConfig.selectedAccount;
        private final Theme.ResourcesProvider resourcesProvider;
        private final FrameLayout stage;
        private final View fadeStrip;
        private final android.view.ViewGroup previewDockRow;
        private final MainTabsLayout capsuleRow;
        private final BlurredBackgroundDrawable glassBarBackground;
        private android.graphics.drawable.Drawable solidBarBackground;
        private int lastSolidBgColor;
        private int lastSolidStrokeColor;
        private boolean lastSolidDark;
        private final FrameLayout searchOrbPreview;
        private final ImageView searchOrbPreviewIcon;
        private final BlurredBackgroundDrawable searchOrbGlassBackground;
        private android.graphics.drawable.Drawable searchOrbSolidBackground;
        private int lastOrbSolidBgColor;
        private int lastOrbSolidStrokeColor;
        private int lastOrbIconColor;
        private boolean lastOrbSolidDark;
        private final GlassTabView chatsTab;
        private final GlassTabView newsTab;
        private final GlassTabView contactsTab;
        private final GlassTabView settingsTab;
        private final GlassTabView callsTab;
        private final GlassTabView musicTab;
        private final GlassTabView profileTab;
        private final GlassTabView savedTab;
        private final GlassTabView lagramTab;
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int touchSlop;
        private GlassTabView selectedTab;
        private int displayedUnreadCount = -1;
        private boolean needDivider;

        // Long-press drag-to-swap state
        private GlassTabView pressedTab;
        private GlassTabView draggingTab;
        private float downX, downY, lastTouchX;
        private float dragInitialCenterX, dragStartTouchX, desiredDragCenterX;
        private boolean pendingDragLayoutSync;
        private boolean dragOrderChanged;
        private final Runnable longPressRunnable = this::startDraggingPressedTab;

        public RealMainTabsPreviewCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            setWillNotDraw(false);
            setClipChildren(false);
            setClipToPadding(false);

            stage = new FrameLayout(context);
            stage.setClipChildren(false);
            stage.setClipToPadding(false);
            stage.setBackground(Theme.createRoundRectDrawable(dp(16), Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider)));
            addView(stage, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 86, Gravity.CENTER, 8, 8, 8, 8));

            BlurredBackgroundDrawableViewFactory glassFactory = previewGlassFactory(stage, resourcesProvider);
            fadeStrip = new View(context);
            BlurredBackgroundWithFadeDrawable fade = new BlurredBackgroundWithFadeDrawable(glassFactory.create(fadeStrip, null));
            fade.setFadeHeight(dp(60), true);
            fadeStrip.setBackground(fade);
            stage.addView(fadeStrip, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 60, Gravity.BOTTOM));

            capsuleRow = new MainTabsLayout(context, resourcesProvider);
            capsuleRow.setClipChildren(false);
            capsuleRow.setClipToPadding(false);
            int padding = dp(DialogsActivity.MAIN_TABS_MARGIN + 4);
            capsuleRow.setPadding(padding, padding, padding, padding);
            glassBarBackground = glassFactory.create(capsuleRow, BlurredBackgroundProviderImpl.mainTabs(resourcesProvider));
            glassBarBackground.setRadius(dp(DialogsActivity.MAIN_TABS_HEIGHT / 2f));
            glassBarBackground.setPadding(dp(DialogsActivity.MAIN_TABS_MARGIN - 0.334f));
            capsuleRow.setBackground(glassBarBackground);
            capsuleRow.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (pendingDragLayoutSync && draggingTab != null) {
                    pendingDragLayoutSync = false;
                    float newCenter = draggingTab.getLeft() + draggingTab.getWidth() * 0.5f;
                    draggingTab.setTranslationX(desiredDragCenterX - newCenter);
                    draggingTab.setScaleX(1.10f);
                    draggingTab.setScaleY(1.10f);
                    draggingTab.setAlpha(0.94f);
                    draggingTab.setTranslationZ(dp(8));
                }
            });
            searchOrbPreview = new FrameLayout(context);
            searchOrbPreview.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
            searchOrbPreview.setClipToOutline(true);
            searchOrbPreviewIcon = new ImageView(context);
            searchOrbPreviewIcon.setScaleType(ImageView.ScaleType.CENTER);
            searchOrbPreviewIcon.setImageResource(R.drawable.outline_header_search);
            searchOrbPreview.addView(searchOrbPreviewIcon, LayoutHelper.createFrame(22, 22, Gravity.CENTER));
            searchOrbGlassBackground = glassFactory.create(searchOrbPreview, BlurredBackgroundProviderImpl.mainTabs(resourcesProvider));
            searchOrbGlassBackground.setRadius(dp(DialogsActivity.MAIN_TABS_HEIGHT / 2f));
            searchOrbGlassBackground.setPadding(0);
            searchOrbPreview.setBackground(searchOrbGlassBackground);

            previewDockRow = new android.view.ViewGroup(context) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    final int parentW = MeasureSpec.getSize(widthMeasureSpec);
                    final int dockH = dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS);
                    final int inset = dp(DialogsActivity.MAIN_TABS_MARGIN);
                    final boolean showOrb = searchOrbPreview.getVisibility() != GONE;
                    if (showOrb) {
                        final int orbSize = dp(DialogsActivity.MAIN_TABS_HEIGHT);
                        final int sideSafe = dp(6);
                        final int visualGap = dp(8);
                        searchOrbPreview.measure(
                                MeasureSpec.makeMeasureSpec(orbSize, MeasureSpec.EXACTLY),
                                MeasureSpec.makeMeasureSpec(orbSize, MeasureSpec.EXACTLY)
                        );
                        final int maxVisibleBarW = Math.max(dp(112), parentW - sideSafe * 2 - orbSize - visualGap);
                        final int maxOuterBarW = maxVisibleBarW + inset * 2;
                        capsuleRow.measure(
                                MeasureSpec.makeMeasureSpec(maxOuterBarW, MeasureSpec.AT_MOST),
                                MeasureSpec.makeMeasureSpec(dockH, MeasureSpec.EXACTLY)
                        );
                    } else {
                        capsuleRow.measure(
                                MeasureSpec.makeMeasureSpec(parentW, MeasureSpec.AT_MOST),
                                MeasureSpec.makeMeasureSpec(dockH, MeasureSpec.EXACTLY)
                        );
                    }
                    setMeasuredDimension(parentW, dockH);
                }

                @Override
                protected void onLayout(boolean changed, int l, int t, int r, int b) {
                    final int parentW = r - l;
                    final int dockH = b - t;
                    final int inset = dp(DialogsActivity.MAIN_TABS_MARGIN);
                    final int barOuterW = capsuleRow.getMeasuredWidth();
                    final boolean showOrb = searchOrbPreview.getVisibility() != GONE;
                    if (!showOrb) {
                        final int barLeft = (parentW - barOuterW) / 2;
                        capsuleRow.layout(barLeft, 0, barLeft + barOuterW, dockH);
                        return;
                    }
                    final int orbSize = searchOrbPreview.getMeasuredWidth();
                    final int visualGap = dp(8);
                    final int sideSafe = dp(6);
                    final int barVisibleW = Math.max(0, barOuterW - inset * 2);
                    final int totalVisibleW = barVisibleW + visualGap + orbSize;
                    final int startVisX = Math.max(sideSafe, (parentW - totalVisibleW) / 2);
                    final boolean orbLeft = LagramConfig.mainTabsSearchOrbLeft;
                    final int barVisLeft = orbLeft ? (startVisX + orbSize + visualGap) : startVisX;
                    final int orbVisLeft = orbLeft ? startVisX : (barVisLeft + barVisibleW + visualGap);
                    capsuleRow.layout(barVisLeft - inset, 0, barVisLeft - inset + barOuterW, dockH);
                    final int orbTop = (dockH - orbSize) / 2;
                    searchOrbPreview.layout(orbVisLeft, orbTop, orbVisLeft + orbSize, orbTop + orbSize);
                }
            };
            previewDockRow.setClipChildren(false);
            previewDockRow.setClipToPadding(false);
            previewDockRow.addView(capsuleRow);
            previewDockRow.addView(searchOrbPreview);
            stage.addView(previewDockRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,
                    DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM));

            chatsTab = addTab(GlassTabView.createMainTab(context, resourcesProvider, GlassTabView.TabAnimation.CHATS, R.string.MainTabsChats));
            newsTab = addTab(GlassTabView.createMainTab(context, resourcesProvider, GlassTabView.TabAnimation.NEWS, R.string.NewsTitle));
            contactsTab = addTab(GlassTabView.createMainTab(context, resourcesProvider, GlassTabView.TabAnimation.CONTACTS, R.string.MainTabsContacts));
            settingsTab = addTab(GlassTabView.createMainTab(context, resourcesProvider, GlassTabView.TabAnimation.SETTINGS, R.string.Settings));
            callsTab = addTab(GlassTabView.createMainTab(context, resourcesProvider, GlassTabView.TabAnimation.CALLS, R.string.MainTabsCalls));
            musicTab = addTab(GlassTabView.createMainTab(context, resourcesProvider, GlassTabView.TabAnimation.MUSIC, R.string.LagramTabMusic));
            profileTab = addTab(GlassTabView.createAvatar(context, resourcesProvider, currentAccount, R.string.MainTabsProfile));
            profileTab.updateUserAvatar(currentAccount);
            savedTab = addTab(GlassTabView.createMainTab(context, resourcesProvider, GlassTabView.TabAnimation.SAVED, R.string.SavedMessages));
            String savedLabel = LocaleController.getString(R.string.SavedMessages);
            if (savedLabel != null && savedLabel.length() > 11) {
                savedTab.setText(savedLabel.toLowerCase().contains("guardad") ? "Guardados" : "Saved");
            }
            lagramTab = addTab(GlassTabView.createMainTab(context, resourcesProvider, GlassTabView.TabAnimation.LAGRAM, R.string.LagramSettings));
            lagramTab.setText("Lagram");

            selectedTab = chatsTab;
            chatsTab.setSelected(true, false);
            rebuildPreview();
        }

        private String getTabKey(GlassTabView tab) {
            if (tab == chatsTab) return "chats";
            if (tab == newsTab || tab == contactsTab) return "contacts";
            if (tab == settingsTab) return "settings";
            if (tab == callsTab) return "calls";
            if (tab == musicTab) return "music";
            if (tab == profileTab) return "profile";
            if (tab == savedTab) return "saved";
            if (tab == lagramTab) return "lagram";
            return null;
        }

        private GlassTabView addTab(GlassTabView tab) {
            capsuleRow.addTabToIgnoreClick(tab);
            capsuleRow.addView(tab);
            tab.setOnClickListener(v -> {
                if (draggingTab == null) {
                    selectTab(tab, true);
                }
            });
            return tab;
        }

        private GlassTabView findVisibleTabAt(float cellX, float cellY) {
            float localX = cellX - stage.getLeft() - previewDockRow.getLeft() - capsuleRow.getLeft();
            float localY = cellY - stage.getTop() - previewDockRow.getTop() - capsuleRow.getTop();
            if (localY < 0 || localY > capsuleRow.getHeight()) {
                return null;
            }
            for (int i = 0; i < capsuleRow.getChildCount(); i++) {
                View child = capsuleRow.getChildAt(i);
                if (child instanceof GlassTabView && child.getVisibility() == VISIBLE && capsuleRow.isViewVisible(child)) {
                    float left = child.getLeft() + child.getTranslationX();
                    float right = child.getRight() + child.getTranslationX();
                    if (localX >= left && localX <= right) {
                        return (GlassTabView) child;
                    }
                }
            }
            return null;
        }

        private void startDraggingPressedTab() {
            if (pressedTab == null || pressedTab.getVisibility() != VISIBLE) {
                return;
            }
            // Need at least 2 visible tabs to reorder
            int visCount = 0;
            for (int i = 0; i < capsuleRow.getChildCount(); i++) {
                View child = capsuleRow.getChildAt(i);
                if (child instanceof GlassTabView && child.getVisibility() == VISIBLE && capsuleRow.isViewVisible(child)) {
                    visCount++;
                }
            }
            if (visCount < 2) {
                return;
            }
            draggingTab = pressedTab;
            dragInitialCenterX = draggingTab.getLeft() + draggingTab.getWidth() * 0.5f;
            dragStartTouchX = lastTouchX;
            desiredDragCenterX = dragInitialCenterX;

            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);

            // Cancel any in-progress touch on capsuleRow so its clickHelper resets cleanly
            long now = android.os.SystemClock.uptimeMillis();
            MotionEvent cancelEv = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
            capsuleRow.dispatchTouchEvent(cancelEv);
            cancelEv.recycle();

            draggingTab.animate().cancel();
            draggingTab.setTranslationZ(dp(8));
            draggingTab.animate()
                    .scaleX(1.10f)
                    .scaleY(1.10f)
                    .alpha(0.94f)
                    .setDuration(140)
                    .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                    .start();
        }

        private void finishDragging() {
            removeCallbacks(longPressRunnable);
            pressedTab = null;
            pendingDragLayoutSync = false;
            final boolean commitOrder = dragOrderChanged;
            dragOrderChanged = false;
            if (draggingTab != null) {
                final GlassTabView tab = draggingTab;
                draggingTab = null;
                tab.animate().cancel();
                tab.animate()
                        .translationX(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(180)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                        .withEndAction(() -> tab.setTranslationZ(0f))
                        .start();
            }
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            if (commitOrder) {
                LagramConfig.persistMainTabsOrder();
                NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.callTabsVisibleToggled);
            }
        }

        private void handleDragMove(float cellX) {
            if (draggingTab == null) {
                return;
            }
            float halfW = draggingTab.getWidth() * 0.5f;
            float minCenter = capsuleRow.getPaddingLeft() + halfW;
            float maxCenter = Math.max(minCenter, capsuleRow.getWidth() - capsuleRow.getPaddingRight() - halfW);
            desiredDragCenterX = Utilities.clamp(dragInitialCenterX + (cellX - dragStartTouchX), minCenter, maxCenter);

            float currentLayoutCenter = draggingTab.getLeft() + halfW;
            draggingTab.setTranslationX(desiredDragCenterX - currentLayoutCenter);

            if (pendingDragLayoutSync) {
                return;
            }

            int dragIdx = capsuleRow.indexOfChild(draggingTab);
            if (dragIdx < 0) {
                return;
            }
            GlassTabView swapTarget = null;
            for (int i = 0; i < capsuleRow.getChildCount(); i++) {
                View child = capsuleRow.getChildAt(i);
                if (child == draggingTab || !(child instanceof GlassTabView)
                        || child.getVisibility() != VISIBLE || !capsuleRow.isViewVisible(child)) {
                    continue;
                }
                float otherCenter = child.getLeft() + child.getWidth() * 0.5f;
                if (i > dragIdx && desiredDragCenterX > otherCenter) {
                    swapTarget = (GlassTabView) child;
                } else if (i < dragIdx && desiredDragCenterX < otherCenter) {
                    swapTarget = (GlassTabView) child;
                    break;
                }
            }
            if (swapTarget != null) {
                String keyA = getTabKey(draggingTab);
                String keyB = getTabKey(swapTarget);
                if (LagramConfig.swapMainTabsOrder(keyA, keyB, false)) {
                    dragOrderChanged = true;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                    pendingDragLayoutSync = true;
                    rebuildPreview();
                }
            }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (draggingTab != null) {
                final int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    finishDragging();
                }
                return true;
            }
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = lastTouchX = ev.getX();
                    downY = ev.getY();
                    pressedTab = findVisibleTabAt(downX, downY);
                    removeCallbacks(longPressRunnable);
                    if (pressedTab != null) {
                        postDelayed(longPressRunnable, 260);
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    lastTouchX = ev.getX();
                    if (pressedTab != null && (Math.abs(ev.getX() - downX) > touchSlop || Math.abs(ev.getY() - downY) > touchSlop)) {
                        removeCallbacks(longPressRunnable);
                        pressedTab = null;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(longPressRunnable);
                    pressedTab = null;
                    break;
            }
            return false;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (draggingTab == null) {
                return super.onTouchEvent(ev);
            }
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    lastTouchX = ev.getX();
                    handleDragMove(lastTouchX);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    finishDragging();
                    return true;
            }
            return true;
        }


        private void selectTab(GlassTabView tab, boolean animated) {
            if (selectedTab == tab) {
                return;
            }
            selectedTab = tab;
            capsuleRow.setTabSelected(tab, animated);
            capsuleRow.invalidate();
        }

        private void setTabVisible(GlassTabView tab, boolean visible) {
            capsuleRow.setViewVisible(tab, visible, false);
            tab.setVisibility(visible ? VISIBLE : GONE);
        }

        private void applyOrderToCapsuleRow() {
            String[] order = LagramConfig.getMainTabsOrderList();
            ArrayList<View> desired = new ArrayList<>(9);
            for (String key : order) {
                if ("contacts".equals(key)) {
                    desired.add(newsTab);
                    desired.add(contactsTab);
                } else if ("chats".equals(key)) {
                    desired.add(chatsTab);
                } else if ("settings".equals(key)) {
                    desired.add(settingsTab);
                } else if ("calls".equals(key)) {
                    desired.add(callsTab);
                } else if ("music".equals(key)) {
                    desired.add(musicTab);
                } else if ("profile".equals(key)) {
                    desired.add(profileTab);
                } else if ("saved".equals(key)) {
                    desired.add(savedTab);
                } else if ("lagram".equals(key)) {
                    desired.add(lagramTab);
                }
            }
            boolean matches = desired.size() == capsuleRow.getChildCount();
            if (matches) {
                for (int i = 0; i < desired.size(); i++) {
                    if (capsuleRow.getChildAt(i) != desired.get(i)) {
                        matches = false;
                        break;
                    }
                }
            }
            if (!matches) {
                capsuleRow.removeAllViews();
                for (int i = 0; i < desired.size(); i++) {
                    capsuleRow.addView(desired.get(i));
                }
            }
        }

        private void updatePreviewBarBackground() {
            if (LagramConfig.usesConnectedPearlTabs(LagramConfig.mainTabsPillStyle, LagramConfig.mainTabsLabelMode)) {
                capsuleRow.setBackground(null);
                updatePreviewSearchOrbBackground();
                return;
            }
            if (org.telegram.ui.Components.glass.LagramBottomBarStyle.isCustomDockActive()) {
                final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                final int accent = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
                final org.telegram.ui.Components.glass.LagramBottomBarStyle.Palette pal =
                        org.telegram.ui.Components.glass.LagramBottomBarStyle.resolvePalette(
                                LagramConfig.mainTabsDockStyle,
                                LagramConfig.mainTabsDockPalette,
                                accent,
                                isDark
                        );
                solidBarBackground = org.telegram.ui.Components.glass.LagramBottomBarStyle.createDockBackground(
                        LagramConfig.mainTabsDockStyle,
                        pal,
                        DialogsActivity.MAIN_TABS_HEIGHT,
                        dp(DialogsActivity.MAIN_TABS_MARGIN)
                );
                lastSolidBgColor = pal.barBg;
                lastSolidStrokeColor = pal.barRim;
                lastSolidDark = isDark;
                capsuleRow.setBackground(solidBarBackground);
                updatePreviewSearchOrbBackground();
                return;
            }
            if (LagramConfig.isMaterialExpressiveEnabled()) {
                final boolean isDarkM3 = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                        org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
                final int m3Bg = m3.surfaceContainerHigh(isDarkM3);
                final int m3GlowTop = androidx.core.graphics.ColorUtils.blendARGB(m3Bg, m3.m3Accent(isDarkM3), isDarkM3 ? 0.14f : 0.10f);
                final int m3Stroke = 0;
                if (solidBarBackground == null || lastSolidBgColor != m3Bg || lastSolidStrokeColor != m3Stroke || lastSolidDark != isDarkM3) {
                    lastSolidBgColor = m3Bg;
                    lastSolidStrokeColor = m3Stroke;
                    lastSolidDark = isDarkM3;
                    GradientDrawable gd = new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{m3GlowTop, m3Bg}
                    );
                    gd.setShape(GradientDrawable.RECTANGLE);
                    gd.setCornerRadius(dp(DialogsActivity.MAIN_TABS_HEIGHT / 2f));
                    int inset = dp(DialogsActivity.MAIN_TABS_MARGIN);
                    solidBarBackground = new android.graphics.drawable.InsetDrawable(gd, inset, inset, inset, inset);
                }
                if (capsuleRow.getBackground() != solidBarBackground) {
                    capsuleRow.setBackground(solidBarBackground);
                }
                updatePreviewSearchOrbBackground();
                return;
            }
            if (LagramConfig.isPearlV4DefaultStyle() && glassBarBackground != null) {
                if (capsuleRow.getBackground() != glassBarBackground) {
                    capsuleRow.setBackground(glassBarBackground);
                }
                updatePreviewSearchOrbBackground();
                return;
            }
            final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            final int bg = LagramGraphite.enabled() ? LagramGraphite.surface(isDark) : (isDark ? 0xFF1C1C1C : Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider));
            final int stroke = 0;
            if (solidBarBackground == null || lastSolidBgColor != bg || lastSolidStrokeColor != stroke || lastSolidDark != isDark) {
                lastSolidBgColor = bg;
                lastSolidStrokeColor = stroke;
                lastSolidDark = isDark;
                GradientDrawable gd = new GradientDrawable();
                gd.setShape(GradientDrawable.RECTANGLE);
                gd.setCornerRadius(dp(DialogsActivity.MAIN_TABS_HEIGHT / 2f));
                gd.setColor(bg);
                int inset = dp(DialogsActivity.MAIN_TABS_MARGIN);
                solidBarBackground = new android.graphics.drawable.InsetDrawable(gd, inset, inset, inset, inset);
            }
            capsuleRow.setBackground(solidBarBackground);
            updatePreviewSearchOrbBackground();
        }

        private void updatePreviewSearchOrbBackground() {
            final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            final int iconColor;
            if (org.telegram.ui.Components.glass.LagramBottomBarStyle.isCustomDockActive()) {
                final int accent = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
                final org.telegram.ui.Components.glass.LagramBottomBarStyle.Palette pal =
                        org.telegram.ui.Components.glass.LagramBottomBarStyle.resolvePalette(
                                LagramConfig.mainTabsDockStyle,
                                LagramConfig.mainTabsDockPalette,
                                accent,
                                isDark
                        );
                iconColor = pal.orbInk;
                searchOrbSolidBackground = org.telegram.ui.Components.glass.LagramBottomBarStyle.createSearchOrbBackground(
                        LagramConfig.mainTabsDockStyle,
                        pal
                );
                lastOrbSolidBgColor = pal.orbBg;
                lastOrbSolidStrokeColor = pal.orbRim;
                lastOrbSolidDark = isDark;
                searchOrbPreview.setBackground(searchOrbSolidBackground);
            } else if (LagramConfig.isMaterialExpressiveEnabled()) {
                final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                        org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
                final int m3Bg = m3.surfaceContainerHigh(isDark);
                final int m3GlowTop = androidx.core.graphics.ColorUtils.blendARGB(m3Bg, m3.m3Accent(isDark), isDark ? 0.16f : 0.12f);
                final int m3Stroke = 0;
                iconColor = m3.onSurfaceVariant(isDark);
                if (searchOrbSolidBackground == null || lastOrbSolidBgColor != m3Bg || lastOrbSolidStrokeColor != m3Stroke || lastOrbSolidDark != isDark) {
                    lastOrbSolidBgColor = m3Bg;
                    lastOrbSolidStrokeColor = m3Stroke;
                    lastOrbSolidDark = isDark;
                    GradientDrawable gd = new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{m3GlowTop, m3Bg}
                    );
                    gd.setShape(GradientDrawable.OVAL);
                    searchOrbSolidBackground = gd;
                }
                if (searchOrbPreview.getBackground() != searchOrbSolidBackground) {
                    searchOrbPreview.setBackground(searchOrbSolidBackground);
                }
            } else if (LagramConfig.isPearlV4DefaultStyle() && searchOrbGlassBackground != null) {
                iconColor = isDark ? 0xFFF1F5F9 : 0xFF1E293B;
                if (searchOrbPreview.getBackground() != searchOrbGlassBackground) {
                    searchOrbPreview.setBackground(searchOrbGlassBackground);
                }
            } else {
                final int bg = LagramGraphite.enabled() ? LagramGraphite.surface(isDark) : (isDark ? 0xFF1C1C1C : Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider));
                final int stroke = 0;
                iconColor = LagramGraphite.enabled() ? LagramGraphite.ink(isDark)
                        : Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
                if (searchOrbSolidBackground == null || lastOrbSolidBgColor != bg || lastOrbSolidStrokeColor != stroke || lastOrbSolidDark != isDark) {
                    lastOrbSolidBgColor = bg;
                    lastOrbSolidStrokeColor = stroke;
                    lastOrbSolidDark = isDark;
                    GradientDrawable gd = new GradientDrawable();
                    gd.setShape(GradientDrawable.OVAL);
                    gd.setColor(bg);
                    searchOrbSolidBackground = gd;
                }
                if (searchOrbPreview.getBackground() != searchOrbSolidBackground) {
                    searchOrbPreview.setBackground(searchOrbSolidBackground);
                }
            }
            if (lastOrbIconColor != iconColor) {
                lastOrbIconColor = iconColor;
                searchOrbPreviewIcon.setColorFilter(new android.graphics.PorterDuffColorFilter(iconColor, android.graphics.PorterDuff.Mode.SRC_IN));
            }
        }

        public void rebuildPreview() {
            LagramConfig.ensureLoaded();
            applyOrderToCapsuleRow();
            boolean showNews = MessagesController.getInstance(currentAccount).newsFeedAllowed();
            fadeStrip.setVisibility(LagramConfig.mainTabsShowBottomFade ? VISIBLE : GONE);
            setTabVisible(chatsTab, true);
            setTabVisible(newsTab, LagramConfig.mainTabsShowContacts && showNews);
            setTabVisible(contactsTab, LagramConfig.mainTabsShowContacts && !showNews);
            setTabVisible(settingsTab, LagramConfig.mainTabsShowSettings);
            setTabVisible(callsTab, LagramConfig.mainTabsShowCalls);
            setTabVisible(musicTab, LagramConfig.mainTabsShowMusic);
            setTabVisible(profileTab, LagramConfig.mainTabsShowProfile);
            setTabVisible(savedTab, LagramConfig.mainTabsShowSaved);
            setTabVisible(lagramTab, LagramConfig.mainTabsShowLagram);

            if (!capsuleRow.isViewVisible(selectedTab)) {
                selectTab(chatsTab, false);
            } else {
                capsuleRow.setTabSelected(selectedTab, false);
            }
            final int visibleCount = LagramConfig.getMainTabsVisibleCount();
            final int labelMode = LagramConfig.mainTabsLabelMode;
            final int widthMode = LagramConfig.mainTabsWidthMode;
            final int pillStyle = LagramConfig.mainTabsPillStyle;
            final boolean pillGlass = LagramConfig.mainTabsPillGlass;
            final boolean pillAccentTint = LagramConfig.mainTabsPillAccentTint;
            final boolean showSearchOrb = LagramConfig.mainTabsSearchOrb;
            searchOrbPreview.setVisibility(showSearchOrb ? VISIBLE : GONE);
            final boolean dense = visibleCount >= 6 || (showSearchOrb && visibleCount >= 5);
            final boolean customDock = org.telegram.ui.Components.glass.LagramBottomBarStyle.isCustomDockActive();
            for (int i = 0; i < capsuleRow.getChildCount(); i++) {
                View child = capsuleRow.getChildAt(i);
                if (child instanceof GlassTabView) {
                    ((GlassTabView) child).applyLagramStyle(labelMode, pillStyle, pillGlass, pillAccentTint, dense);
                    if (customDock) {
                        child.invalidate();
                    }
                }
            }
            if (settingsTab != null) {
                settingsTab.setLagramSettingsAvatarMode(
                        LagramConfig.mainTabsSettingsAvatar
                                && org.telegram.ui.Components.glass.LagramBottomBarStyle.isCustomDockActive(),
                        currentAccount
                );
            }
            updatePreviewBarBackground();
            capsuleRow.applyLagramConfig(labelMode, widthMode, pillStyle, pillGlass, pillAccentTint, showSearchOrb);
            capsuleRow.setMaxWidth(MainTabsLayout.getLagramMaxWidth(visibleCount, labelMode, widthMode, showSearchOrb));
            capsuleRow.requestLayout();
            previewDockRow.requestLayout();
            updateUnreadCount();
        }

        private void updateUnreadCount() {
            int unread = LagramConfig.mainTabsShowBadge ? MessagesStorage.getInstance(currentAccount).getMainUnreadCount() : 0;
            unread = Math.max(0, unread);
            if (unread != displayedUnreadCount) {
                displayedUnreadCount = unread;
                chatsTab.setCounter(unread > 0 ? LocaleController.formatNumber(unread, ',') : null, false, false);
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.updateInterfaces);
            NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.notificationsCountUpdated);
            profileTab.updateUserAvatar(currentAccount);
            rebuildPreview();
        }

        @Override
        protected void onDetachedFromWindow() {
            finishDragging();
            NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.updateInterfaces);
            NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.notificationsCountUpdated);
            super.onDetachedFromWindow();
        }

        @Override
        public void didReceivedNotification(int id, int account, Object... args) {
            if (id == NotificationCenter.updateInterfaces && args != null && args.length > 0 && args[0] instanceof Integer) {
                if ((((Integer) args[0]) & (MessagesController.UPDATE_MASK_READ_DIALOG_MESSAGE | MessagesController.UPDATE_MASK_NEW_MESSAGE)) == 0) {
                    return;
                }
            }
            updateUnreadCount();
        }

        public void setNeedDivider(boolean divider) {
            if (this.needDivider != divider) {
                this.needDivider = divider;
                invalidate();
                requestLayout();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(
                    MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(102) + (needDivider ? 1 : 0), MeasureSpec.EXACTLY)
            );
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            if (needDivider) {
                dividerPaint.setColor(Theme.getColor(Theme.key_divider, resourcesProvider));
                canvas.drawLine(dp(20), getMeasuredHeight() - 1, getMeasuredWidth() - dp(20), getMeasuredHeight() - 1, dividerPaint);
            }
        }

        public static class Factory extends UItem.UItemFactory<RealMainTabsPreviewCell> {
            static { setup(new Factory()); }

            @Override
            public RealMainTabsPreviewCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new RealMainTabsPreviewCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((RealMainTabsPreviewCell) view).setNeedDivider(divider);
            }

            @Override
            public boolean isClickable() {
                return false;
            }

            public static UItem of(int id) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                return item;
            }
        }
    }

    // =============================================================================================
    // 8. PresetCarouselCell
    // Sleek horizontal preset selector strip compatible with UniversalAdapter & listView.setSections().
    // =============================================================================================
    public static class PresetCarouselCell extends FrameLayout {

        private final Theme.ResourcesProvider resourcesProvider;
        private final LinearLayout row;
        private final ArrayList<LinearLayout> cards = new ArrayList<>();
        private final ArrayList<TextView> titles = new ArrayList<>();
        private final ArrayList<TextView> subtitles = new ArrayList<>();
        private Utilities.Callback<Integer> onSelectCallback;
        private int selectedIndex = -1;

        public PresetCarouselCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            HorizontalScrollView scroll = new HorizontalScrollView(context);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.setClipToPadding(false);
            scroll.setPadding(dp(12), dp(8), dp(12), dp(8));
            row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            scroll.addView(row, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        public void bind(String[] names, String[] descs, int selectedIdx, Utilities.Callback<Integer> callback) {
            this.onSelectCallback = callback;
            this.selectedIndex = selectedIdx;
            final int count = names != null ? names.length : 0;

            final boolean chipMode = descs == null;
            if (cards.size() != count) {
                row.removeAllViews();
                cards.clear();
                titles.clear();
                subtitles.clear();

                final Context context = getContext();
                for (int i = 0; i < count; i++) {
                    final int idx = i;
                    LinearLayout card = new LinearLayout(context) {
                        @Override
                        public void setPressed(boolean pressed) {
                            boolean changed = pressed != isPressed();
                            super.setPressed(pressed);
                            if (changed) LagramMaterial3Expressive.animateSettingPress(this, pressed);
                        }
                    };
                    card.setOrientation(LinearLayout.VERTICAL);
                    if (chipMode) {
                        card.setPadding(dp(14), dp(9), dp(14), dp(9));
                    } else {
                        card.setPadding(dp(12), dp(10), dp(12), dp(10));
                    }

                    TextView title = new TextView(context);
                    title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, chipMode ? 13f : 13.5f);
                    title.setTypeface(AndroidUtilities.bold());
                    title.setSingleLine(true);
                    title.setEllipsize(TextUtils.TruncateAt.END);
                    card.addView(title, LayoutHelper.createLinear(chipMode ? LayoutHelper.WRAP_CONTENT : LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

                    TextView sub = new TextView(context);
                    sub.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
                    sub.setSingleLine(true);
                    sub.setEllipsize(TextUtils.TruncateAt.END);
                    sub.setVisibility(chipMode ? GONE : VISIBLE);
                    card.addView(sub, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

                    card.setOnClickListener(v -> {
                        AndroidUtilities.vibrate(v);
                        this.selectedIndex = idx;
                        updateSelectionVisuals();
                        if (onSelectCallback != null) {
                            onSelectCallback.run(idx);
                        }
                    });

                    cards.add(card);
                    titles.add(title);
                    subtitles.add(sub);
                    row.addView(card, LayoutHelper.createLinear(chipMode ? LayoutHelper.WRAP_CONTENT : 134, LayoutHelper.WRAP_CONTENT, 0, 0, i == count - 1 ? 0 : 8, 0));
                }
            }

            for (int i = 0; i < count; i++) {
                titles.get(i).setText(names[i]);
                String desc = descs != null && i < descs.length ? descs[i] : "";
                subtitles.get(i).setText(desc);
                subtitles.get(i).setVisibility(TextUtils.isEmpty(desc) ? GONE : VISIBLE);
            }
            updateSelectionVisuals();
        }

        public void setSelectedIndex(int index) {
            if (selectedIndex == index) return;
            selectedIndex = index;
            updateSelectionVisuals();
        }

        private final float[] selectionRadii = new float[8];

        private void updateSelectionVisuals() {
            final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            final boolean isM3 = LagramConfig.isMaterialExpressiveEnabled();
            final int activeFill = isM3 ? m3.m3Accent(isDark) : (LagramGraphite.enabled() ? LagramGraphite.selected(isDark) : (isDark ? 0xFF353942 : 0xFFDADEE6));
            final int activeInk = isM3 ? m3.onM3Accent(isDark) : (LagramGraphite.enabled() ? LagramGraphite.ink(isDark) : (isDark ? 0xFFFFFFFF : 0xFF1A1B1E));
            final int idleFill = isM3 ? m3.surfaceContainerHigh(isDark) : (LagramGraphite.enabled() ? LagramGraphite.surface(isDark) : (isDark ? 0xFF1C1C1C : 0xFFEFF1F5));
            final int idleInk = isM3 ? m3.onSurface(isDark) : (LagramGraphite.enabled() ? LagramGraphite.secondary(isDark) : (isDark ? 0xFFECEEF2 : 0xFF1A1B1E));
            final int subInk = isM3 ? m3.onSurfaceVariant(isDark) : (LagramGraphite.enabled() ? LagramGraphite.secondary(isDark) : (isDark ? 0xFFA2A8B4 : 0xFF666C77));
            final PearlAmbient pearl = LagramConfig.isPearlV4DefaultStyle() ? PearlAmbient.resolve(resourcesProvider, isDark) : null;
            final int cardCount = cards.size();
            for (int i = 0; i < cardCount; i++) {
                boolean active = i == selectedIndex;
                final boolean isChip = subtitles.get(i).getVisibility() == GONE;
                if (pearl != null) {
                    int ink = active ? pearl.onAccent : pearl.ink;
                    cards.get(i).setBackground(new PearlV4.OptionBackground(resourcesProvider, isChip ? 0f : dp(18), active));
                    cards.get(i).setSelected(active);
                    titles.get(i).setTextColor(ink);
                    subtitles.get(i).setTextColor(ink);
                    continue;
                }
                final float fullR = dp(isChip ? 20 : 18);
                final float innerR = dp(8);
                org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.fillConnectedGroupRadii(
                        selectionRadii, fullR * 2f, i == 0, i == cardCount - 1, active ? 1f : 0f, innerR
                );
                final android.graphics.drawable.Drawable curBg = cards.get(i).getBackground();
                final android.graphics.drawable.GradientDrawable gd = curBg instanceof android.graphics.drawable.GradientDrawable
                        ? (android.graphics.drawable.GradientDrawable) curBg
                        : new android.graphics.drawable.GradientDrawable();
                gd.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
                if (isChip && LagramGraphite.enabled()) {
                    gd.setCornerRadius(fullR);
                } else {
                    gd.setCornerRadii(selectionRadii);
                }
                gd.setColor(active ? activeFill : idleFill);
                final int strokeColor = m3.hairlineColor(isDark);
                if (strokeColor != 0) {
                    gd.setStroke(Math.max(1, dp(1f)), strokeColor);
                } else {
                    gd.setStroke(0, 0);
                }
                cards.get(i).setBackground(gd);
                cards.get(i).setSelected(active);
                titles.get(i).setTextColor(active ? activeInk : idleInk);
                subtitles.get(i).setTextColor(active ? ColorUtils.setAlphaComponent(activeInk, 210) : subInk);
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(
                    MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            );
        }

        public static class Factory extends UItem.UItemFactory<PresetCarouselCell> {
            static { setup(new Factory()); }

            @Override
            public PresetCarouselCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new PresetCarouselCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                String[] descs = item.object instanceof String[] ? (String[]) item.object : null;
                ((PresetCarouselCell) view).bind(item.texts, descs, item.intValue, item.intCallback);
            }

            @Override
            public boolean isClickable() {
                return false;
            }

            public static UItem of(int id, String[] names, String[] descs, int selectedIndex, Utilities.Callback<Integer> onSelected) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                item.texts = names;
                item.object = descs;
                item.intValue = selectedIndex;
                item.textValue = String.valueOf(selectedIndex);
                item.intCallback = onSelected;
                return item;
            }
        }
    }

    // =============================================================================================
    // 9. PresetGridCell
    // Clean 2-column x 3-row compact preset grid (zero horizontal clipping, instant 1-tap apply).
    // =============================================================================================
    public static class PresetGridCell extends FrameLayout {

        private final Theme.ResourcesProvider resourcesProvider;
        private final LinearLayout gridContainer;
        private final ArrayList<LinearLayout> cards = new ArrayList<>();
        private final ArrayList<TextView> titles = new ArrayList<>();
        private final ArrayList<TextView> subtitles = new ArrayList<>();
        private Utilities.Callback<Integer> onSelectCallback;
        private int selectedIndex = -1;

        public PresetGridCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            gridContainer = new LinearLayout(context);
            gridContainer.setOrientation(LinearLayout.VERTICAL);
            gridContainer.setPadding(dp(12), dp(8), dp(12), dp(8));
            addView(gridContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        public void bind(String[] names, String[] descs, int selectedIdx, Utilities.Callback<Integer> callback) {
            this.onSelectCallback = callback;
            this.selectedIndex = selectedIdx;
            final int count = names != null ? names.length : 0;

            if (cards.size() != count) {
                gridContainer.removeAllViews();
                cards.clear();
                titles.clear();
                subtitles.clear();

                final Context context = getContext();
                final int cols = 2;
                final int rows = (count + cols - 1) / cols;
                for (int r = 0; r < rows; r++) {
                    LinearLayout rowLayout = new LinearLayout(context);
                    rowLayout.setOrientation(LinearLayout.HORIZONTAL);
                    for (int c = 0; c < cols; c++) {
                        final int idx = r * cols + c;
                        if (idx >= count) {
                            View spacer = new View(context);
                            rowLayout.addView(spacer, LayoutHelper.createLinear(0, 1, 1f, c == 0 ? 0 : 4, 0, c == 0 ? 4 : 0, 0));
                            continue;
                        }
                        LinearLayout card = new LinearLayout(context);
                        card.setOrientation(LinearLayout.VERTICAL);
                        card.setPadding(dp(12), dp(10), dp(12), dp(10));

                        TextView title = new TextView(context);
                        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
                        title.setTypeface(AndroidUtilities.bold());
                        title.setSingleLine(true);
                        title.setEllipsize(TextUtils.TruncateAt.END);
                        card.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

                        TextView sub = new TextView(context);
                        sub.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
                        sub.setSingleLine(true);
                        sub.setEllipsize(TextUtils.TruncateAt.END);
                        card.addView(sub, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

                        card.setOnClickListener(v -> {
                            AndroidUtilities.vibrate(v);
                            this.selectedIndex = idx;
                            updateSelectionVisuals();
                            if (onSelectCallback != null) {
                                onSelectCallback.run(idx);
                            }
                        });

                        cards.add(card);
                        titles.add(title);
                        subtitles.add(sub);
                        rowLayout.addView(card, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, c == 0 ? 0 : 4, 0, c == 0 ? 4 : 0, 0));
                    }
                    gridContainer.addView(rowLayout, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, r == rows - 1 ? 0 : 8));
                }
            }

            for (int i = 0; i < count; i++) {
                titles.get(i).setText(names[i]);
                subtitles.get(i).setText(descs != null && i < descs.length ? descs[i] : "");
            }
            updateSelectionVisuals();
        }

        private void updateSelectionVisuals() {
            final int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider);
            final int textColor = LagramGraphite.ink(resourcesProvider);
            final int grayText = LagramGraphite.secondary(resourcesProvider);
            final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            final int baseBg = ColorUtils.setAlphaComponent(grayText, isDark ? 24 : 18);

            for (int i = 0; i < cards.size(); i++) {
                boolean active = i == selectedIndex;
                LagramGlassSurface.apply(cards.get(i),
                        Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider),
                        active ? ColorUtils.setAlphaComponent(accent, isDark ? 48 : 30) : baseBg,
                        14, true, resourcesProvider, active ? ColorUtils.setAlphaComponent(accent, 190) : 0);

                cards.get(i).setSelected(active);
                titles.get(i).setTextColor(active ? accent : textColor);
                subtitles.get(i).setTextColor(grayText);
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(
                    MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            );
        }

        public static class Factory extends UItem.UItemFactory<PresetGridCell> {
            static { setup(new Factory()); }

            @Override
            public PresetGridCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new PresetGridCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                String[] descs = item.object instanceof String[] ? (String[]) item.object : null;
                ((PresetGridCell) view).bind(item.texts, descs, item.intValue, item.intCallback);
            }

            @Override
            public boolean isClickable() {
                return false;
            }

            public static UItem of(int id, String[] names, String[] descs, int selectedIndex, Utilities.Callback<Integer> onSelected) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                item.texts = names;
                item.object = descs;
                item.intValue = selectedIndex;
                item.textValue = String.valueOf(selectedIndex);
                item.intCallback = onSelected;
                return item;
            }
        }
    }

    // =============================================================================================
    // 10. CompactDropdownCell + Floating Pill-Highlight Popup Menu
    // Inline compact selector row ("Title .......... Value ↕") that opens a sleek rounded floating
    // menu anchored beside the row with a soft full-radius pill around the active choice.
    // =============================================================================================
    private static java.lang.ref.WeakReference<PopupWindow> activeCompactPopup;

    public static void showCompactDropdownPopup(
            View anchor,
            String[] options,
            int selectedIndex,
            Theme.ResourcesProvider resourcesProvider,
            Utilities.Callback<Integer> onSelected
    ) {
        if (anchor == null || anchor.getContext() == null || !anchor.isAttachedToWindow() || options == null || options.length == 0) {
            return;
        }
        if (activeCompactPopup != null) {
            PopupWindow prev = activeCompactPopup.get();
            if (prev != null && prev.isShowing()) {
                try { prev.dismiss(); } catch (Throwable ignore) {}
            }
            activeCompactPopup = null;
        }
        final Context context = anchor.getContext();
        final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();

        final LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setMinimumWidth(dp(196));
        card.setPadding(dp(6), dp(6), dp(6), dp(6));

        final GradientDrawable cardBg = new GradientDrawable();
        cardBg.setShape(GradientDrawable.RECTANGLE);
        cardBg.setCornerRadius(dp(22));
        cardBg.setColor(LagramGraphite.enabled() ? LagramGraphite.surface(isDark) : (isDark ? 0xFF1C1C1C : 0xFFFFFFFF));
        final PearlAmbient pearl = LagramConfig.isPearlV4DefaultStyle() ? PearlAmbient.resolve(resourcesProvider, isDark) : null;
        if (pearl != null) {
            cardBg.setColor(pearl.card);
        } else if (LagramConfig.isMaterialExpressiveEnabled()) {
            cardBg.setColor(org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.surfaceContainerHigh(isDark));
        }
        card.setBackground(cardBg);
        card.setElevation(dp(12));
        card.setClipToOutline(true);

        final LinearLayout itemsBox = new LinearLayout(context);
        itemsBox.setOrientation(LinearLayout.VERTICAL);

        final int textColor = LagramGraphite.ink(resourcesProvider);
        final int accentColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider);
        final int activePillBg = ColorUtils.setAlphaComponent(accentColor, isDark ? 44 : 28);

        final PopupWindow[] popupHolder = new PopupWindow[1];

        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            final boolean isSelected = idx == selectedIndex;

            TextView row = new TextView(context);
            row.setText(options[i]);
            row.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
            row.setTypeface(isSelected ? AndroidUtilities.bold() : null);
            row.setTextColor(isSelected ? accentColor : textColor);
            row.setSingleLine(true);
            row.setEllipsize(TextUtils.TruncateAt.END);
            row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            row.setPadding(dp(16), 0, dp(18), 0);
            row.setMinWidth(dp(156));
            row.setMaxWidth(dp(236));

            if (pearl != null && isSelected) {
                row.setTextColor(pearl.onAccent);
                row.setBackground(new PearlV4.OptionBackground(resourcesProvider, 0f, true));
            } else if (isSelected) {
                GradientDrawable pill = new GradientDrawable();
                pill.setShape(GradientDrawable.RECTANGLE);
                pill.setCornerRadius(dp(21));
                pill.setColor(activePillBg);
                row.setBackground(pill);
            } else {
                if (pearl != null) row.setTextColor(pearl.ink);
                row.setBackground(Theme.createRadSelectorDrawable(
                        Theme.getColor(Theme.key_listSelector, resourcesProvider), 21, 21));
            }

            row.setOnClickListener(v -> {
                AndroidUtilities.vibrate(v);
                if (popupHolder[0] != null) {
                    popupHolder[0].dismiss();
                }
                if (onSelected != null) {
                    onSelected.run(idx);
                }
            });
            itemsBox.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42, 0, i == 0 ? 0 : 2, 0, 0));
        }

        if (options.length > 6) {
            ScrollView sv = new ScrollView(context);
            sv.setVerticalScrollBarEnabled(false);
            sv.addView(itemsBox, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            card.addView(sv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 268));
        } else {
            card.addView(itemsBox, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        // Wrapper FrameLayout gives shadow breathing room inside the PopupWindow
        FrameLayout wrapper = new FrameLayout(context);
        wrapper.setPadding(dp(12), dp(8), dp(12), dp(14));
        wrapper.setClipToPadding(false);
        wrapper.addView(card, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        wrapper.measure(
                View.MeasureSpec.makeMeasureSpec(dp(280), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(dp(360), View.MeasureSpec.AT_MOST)
        );
        final int popW = wrapper.getMeasuredWidth();
        final int popH = wrapper.getMeasuredHeight();

        PopupWindow popup = new PopupWindow(wrapper, popW, popH, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(0f);
        popupHolder[0] = popup;
        activeCompactPopup = new java.lang.ref.WeakReference<>(popup);

        if (!anchor.isAttachedToWindow() || anchor.getWindowToken() == null) {
            return;
        }
        final int[] loc = new int[2];
        anchor.getLocationInWindow(loc);
        final int screenW = context.getResources().getDisplayMetrics().widthPixels;
        final int screenH = context.getResources().getDisplayMetrics().heightPixels;

        int x = LocaleController.isRTL
                ? (loc[0] - dp(4))
                : (loc[0] + anchor.getWidth() - popW + dp(4));
        x = Math.max(dp(4), Math.min(x, screenW - popW - dp(4)));

        int yBelow = loc[1] + anchor.getHeight() - dp(6);
        final boolean flipUp = (yBelow + popH) > (screenH - dp(24));
        int y = flipUp ? Math.max(dp(24), loc[1] - popH + dp(10)) : yBelow;

        card.setPivotX(LocaleController.isRTL ? dp(32) : Math.max(0, popW - dp(32)));
        card.setPivotY(flipUp ? Math.max(0, popH - dp(24)) : dp(8));
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        card.setAlpha(0f);

        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y);
        card.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(165)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .start();
    }

    public static class CompactDropdownCell extends FrameLayout implements Theme.Colorable {

        private final Theme.ResourcesProvider resourcesProvider;
        private final ImageView iconView;
        private final TextView titleView;
        private final TextView valueView;
        private final View chevronView;
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path chevronPath = new Path();
        private String[] options;
        private int selectedIndex;
        private Utilities.Callback<Integer> onSelectCallback;
        private boolean needDivider;

        public CompactDropdownCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setWillNotDraw(false);
            setMinimumHeight(dp(52));

            chevronPaint.setStyle(Paint.Style.STROKE);
            chevronPaint.setStrokeWidth(dpf2(1.55f));
            chevronPaint.setStrokeCap(Paint.Cap.ROUND);
            chevronPaint.setStrokeJoin(Paint.Join.ROUND);

            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(52));
            row.setPadding(dp(16), dp(12), dp(14), dp(12));
            row.setBackground(Theme.getSelectorDrawable(false));
            row.setClickable(true);
            row.setFocusable(true);

            iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.CENTER);
            row.addView(iconView, LayoutHelper.createLinear(24, 24, 0, 0, 12, 0));

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 8, 0));

            valueView = new TextView(context);
            valueView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
            valueView.setSingleLine(true);
            valueView.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(valueView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 5, 0));

            chevronView = new View(context) {
                @Override
                protected void onDraw(@NonNull Canvas canvas) {
                    final float cx = getMeasuredWidth() * 0.5f;
                    final float cy = getMeasuredHeight() * 0.5f;
                    final float dx = dpf2(3.4f);
                    final float dy = dpf2(2.6f);
                    final float gap = dpf2(2.2f);
                    chevronPath.rewind();
                    // Up chevron
                    chevronPath.moveTo(cx - dx, cy - gap);
                    chevronPath.lineTo(cx, cy - gap - dy);
                    chevronPath.lineTo(cx + dx, cy - gap);
                    // Down chevron
                    chevronPath.moveTo(cx - dx, cy + gap);
                    chevronPath.lineTo(cx, cy + gap + dy);
                    chevronPath.lineTo(cx + dx, cy + gap);
                    canvas.drawPath(chevronPath, chevronPaint);
                }
            };
            row.addView(chevronView, LayoutHelper.createLinear(14, 18));

            addView(row, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            row.setOnClickListener(v -> {
                if (options == null || options.length == 0) {
                    return;
                }
                AndroidUtilities.vibrate(v);
                showCompactDropdownPopup(CompactDropdownCell.this, options, selectedIndex, resourcesProvider, idx -> {
                    selectedIndex = idx;
                    if (options != null && idx >= 0 && idx < options.length) {
                        valueView.setText(options[idx]);
                    }
                    if (onSelectCallback != null) {
                        onSelectCallback.run(idx);
                    }
                });
            });
            updateColors();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            PopupWindow active = activeCompactPopup != null ? activeCompactPopup.get() : null;
            if (active != null && active.isShowing()) {
                try {
                    active.dismiss();
                } catch (Throwable ignored) {}
                activeCompactPopup = null;
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(
                    MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                    heightMeasureSpec
            );
        }

        public void bind(int iconRes, CharSequence title, String[] options, int selectedIdx, Utilities.Callback<Integer> callback, boolean divider) {
            this.options = options;
            this.selectedIndex = selectedIdx;
            this.onSelectCallback = callback;
            this.needDivider = divider;

            if (iconRes != 0) {
                iconView.setVisibility(VISIBLE);
                iconView.setImageResource(iconRes);
            } else {
                iconView.setVisibility(GONE);
            }
            titleView.setText(title);
            if (options != null && selectedIdx >= 0 && selectedIdx < options.length) {
                valueView.setText(options[selectedIdx]);
            } else {
                valueView.setText("");
            }
            updateColors();
            invalidate();
        }

        @Override
        public void updateColors() {
            int iconColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider);
            int textColor = LagramGraphite.ink(resourcesProvider);
            int grayColor = LagramGraphite.secondary(resourcesProvider);
            iconView.setColorFilter(iconColor);
            titleView.setTextColor(textColor);
            valueView.setTextColor(grayColor);
            chevronPaint.setColor(grayColor);
            dividerPaint.setColor(Theme.getColor(Theme.key_divider, resourcesProvider));
            chevronView.invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            if (needDivider) {
                canvas.drawLine(dp(iconView.getVisibility() == VISIBLE ? 56 : 16), getMeasuredHeight() - 1, getMeasuredWidth() - dp(16), getMeasuredHeight() - 1, dividerPaint);
            }
        }

        public static class Factory extends UItem.UItemFactory<CompactDropdownCell> {
            static { setup(new Factory()); }

            @Override
            public CompactDropdownCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new CompactDropdownCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                final Utilities.Callback<Integer> cb = item.intCallback;
                ((CompactDropdownCell) view).bind(item.iconResId, item.text, item.texts, item.intValue, idx -> {
                    item.intValue = idx;
                    if (item.texts != null && idx >= 0 && idx < item.texts.length) {
                        item.textValue = item.texts[idx];
                    } else {
                        item.textValue = String.valueOf(idx);
                    }
                    if (cb != null) {
                        cb.run(idx);
                    }
                }, divider);
            }

            @Override
            public boolean isClickable() {
                return false;
            }

            public static UItem of(int id, int iconRes, CharSequence title, String[] options, int selectedIndex, Utilities.Callback<Integer> onSelected) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                item.iconResId = iconRes;
                item.text = title;
                item.texts = options;
                item.intValue = selectedIndex;
                item.textValue = (options != null && selectedIndex >= 0 && selectedIndex < options.length)
                        ? options[selectedIndex]
                        : String.valueOf(selectedIndex);
                item.intCallback = onSelected;
                return item;
            }
        }
    }
}
