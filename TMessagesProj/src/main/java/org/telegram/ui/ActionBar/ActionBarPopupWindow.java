/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Build;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.AnimationNotificationsLocker;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LagramThermalController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.utils.ViewOutlineProviderImpl;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.PopupSwipeBackLayout;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;

public class ActionBarPopupWindow extends PopupWindow {

    private static Method layoutInScreenMethod;
    private static final Field superListenerField;
    static final DecelerateInterpolator decelerateInterpolator = new DecelerateInterpolator();
    // Lagram 01 Liquid Jelly native GPU dual-spring constants (exact match to visual reference)
    static final float JELLY_OPEN_SX = 0.22f;
    static final float JELLY_OPEN_SY = 0.14f;
    static final float JELLY_HOT_S = 0.86f;
    static final float JELLY_STIFFNESS_X = 300f;
    static final float JELLY_DAMPING_X = 0.60f;
    static final float JELLY_STIFFNESS_Y = 480f;
    static final float JELLY_DAMPING_Y = 0.64f;
    static final float JELLY_OVERLAY_DAMPING_X = 0.56f;
    static final float JELLY_OVERLAY_DAMPING_Y = 0.62f;
    static final float JELLY_STIFFNESS_HOT = 900f;
    static final float JELLY_DAMPING_HOT = 1.0f;
    static final float JELLY_STIFFNESS_CLOSE = 820f;
    static final float JELLY_DAMPING_CLOSE = 0.96f;
    static final long JELLY_ALPHA_OPEN_MS = 90L;
    static final long JELLY_ALPHA_HOT_MS = 70L;
    static final long JELLY_ALPHA_CLOSE_MS = 110L;

    static void cancelLiquidJellySprings(@Nullable View target) {
        if (target == null) {
            return;
        }
        Object tag = target.getTag(R.id.lagram_jelly_springs_tag);
        if (tag instanceof SpringAnimation[]) {
            SpringAnimation[] springs = (SpringAnimation[]) tag;
            for (int i = 0; i < springs.length; i++) {
                if (springs[i] != null && springs[i].isRunning()) {
                    springs[i].cancel();
                }
            }
        }
    }

    static SpringAnimation[] ensureLiquidJellySprings(@NonNull View target) {
        Object tag = target.getTag(R.id.lagram_jelly_springs_tag);
        if (tag instanceof SpringAnimation[]) {
            return (SpringAnimation[]) tag;
        }
        SpringAnimation sx = new SpringAnimation(target, DynamicAnimation.SCALE_X, 1f).setMinimumVisibleChange(0.002f);
        SpringAnimation sy = new SpringAnimation(target, DynamicAnimation.SCALE_Y, 1f).setMinimumVisibleChange(0.002f);
        SpringAnimation tx = new SpringAnimation(target, DynamicAnimation.TRANSLATION_X, 0f).setMinimumVisibleChange(0.5f);
        SpringAnimation ty = new SpringAnimation(target, DynamicAnimation.TRANSLATION_Y, 0f).setMinimumVisibleChange(0.5f);
        SpringAnimation[] arr = new SpringAnimation[]{sx, sy, tx, ty};
        target.setTag(R.id.lagram_jelly_springs_tag, arr);
        return arr;
    }

    static void launchLiquidJellyOpen(@NonNull View target, boolean anchorRight, boolean fromBottom, boolean isOverlay) {
        final boolean hot = LagramThermalController.isHot();
        final SpringAnimation[] s = ensureLiquidJellySprings(target);
        final float sx0 = hot ? JELLY_HOT_S : JELLY_OPEN_SX;
        final float sy0 = hot ? JELLY_HOT_S : JELLY_OPEN_SY;
        final float tx0 = hot ? 0f : dp(anchorRight ? 10 : -10);
        final float ty0 = dp(fromBottom ? (hot ? 6 : 16) : (hot ? -6 : -16));
        final float kx = hot ? JELLY_STIFFNESS_HOT : JELLY_STIFFNESS_X;
        final float zx = hot ? JELLY_DAMPING_HOT : (isOverlay ? JELLY_OVERLAY_DAMPING_X : JELLY_DAMPING_X);
        final float ky = hot ? JELLY_STIFFNESS_HOT : JELLY_STIFFNESS_Y;
        final float zy = hot ? JELLY_DAMPING_HOT : (isOverlay ? JELLY_OVERLAY_DAMPING_Y : JELLY_DAMPING_Y);

        if (!s[0].isRunning()) {
            target.setScaleX(sx0);
            target.setScaleY(sy0);
            target.setTranslationX(tx0);
            target.setTranslationY(ty0);
            target.setAlpha(0f);
        }
        s[0].getSpring().setStiffness(kx).setDampingRatio(zx).setFinalPosition(1f);
        s[1].getSpring().setStiffness(ky).setDampingRatio(zy).setFinalPosition(1f);
        s[2].getSpring().setStiffness(kx).setDampingRatio(zx).setFinalPosition(0f);
        s[3].getSpring().setStiffness(ky).setDampingRatio(zy).setFinalPosition(0f);
        s[0].start();
        s[1].start();
        s[2].start();
        s[3].start();
    }

    static void launchLiquidJellyClose(@NonNull View target, boolean anchorRight, boolean fromBottom) {
        final SpringAnimation[] s = ensureLiquidJellySprings(target);
        final float txEnd = dp(anchorRight ? 8 : -8);
        final float tyEnd = dp(fromBottom ? 10 : -10);
        s[0].getSpring().setStiffness(JELLY_STIFFNESS_CLOSE).setDampingRatio(JELLY_DAMPING_CLOSE).setFinalPosition(0.28f);
        s[1].getSpring().setStiffness(JELLY_STIFFNESS_CLOSE).setDampingRatio(JELLY_DAMPING_CLOSE).setFinalPosition(0.22f);
        s[2].getSpring().setStiffness(JELLY_STIFFNESS_CLOSE).setDampingRatio(JELLY_DAMPING_CLOSE).setFinalPosition(txEnd);
        s[3].getSpring().setStiffness(JELLY_STIFFNESS_CLOSE).setDampingRatio(JELLY_DAMPING_CLOSE).setFinalPosition(tyEnd);
        s[0].start();
        s[1].start();
        s[2].start();
        s[3].start();
    }

    // Legacy spring constants kept for binary compatibility if referenced elsewhere
    private static final double LAGRAM_SPRING_ZETA = 0.68;
    private static final double LAGRAM_SPRING_OMEGA = 2.0 * Math.PI / 0.58;
    private static final double LAGRAM_SPRING_SQRT = Math.sqrt(1.0 - LAGRAM_SPRING_ZETA * LAGRAM_SPRING_ZETA);
    private static final double LAGRAM_SPRING_WD = LAGRAM_SPRING_OMEGA * LAGRAM_SPRING_SQRT;
    private static final double LAGRAM_SPRING_RATIO = LAGRAM_SPRING_ZETA / LAGRAM_SPRING_SQRT;
    private static final TimeInterpolator LAGRAM_ELASTIC_SPRING = t -> {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        final double env = Math.exp(-LAGRAM_SPRING_ZETA * LAGRAM_SPRING_OMEGA * t);
        return (float) (1.0 - env * (Math.cos(LAGRAM_SPRING_WD * t) + LAGRAM_SPRING_RATIO * Math.sin(LAGRAM_SPRING_WD * t)));
    };
    private AnimatorSet windowAnimatorSet;
    private boolean animationEnabled = true;
    private int dismissAnimationDuration = 150;
    private boolean isClosingAnimated;
    private int currentAccount = UserConfig.selectedAccount;
    private boolean pauseNotifications;
    private long outEmptyTime = -1;
    private boolean scaleOut;

    static {
        Field f = null;
        if (Build.VERSION.SDK_INT < 29) {
            try {
                f = PopupWindow.class.getDeclaredField("mOnScrollChangedListener");
                f.setAccessible(true);
            } catch (NoSuchFieldException e) {
                /* ignored */
            }
        }
        superListenerField = f;
    }

    private static final ViewTreeObserver.OnScrollChangedListener NOP = () -> {
        /* do nothing */
    };

    private ViewTreeObserver.OnScrollChangedListener mSuperScrollListener;
    private ViewTreeObserver mViewTreeObserver;
    private AnimationNotificationsLocker notificationsLocker = new AnimationNotificationsLocker();

    public void setScaleOut(boolean b) {
        scaleOut = b;
    }

    public interface OnDispatchKeyEventListener {
        void onDispatchKeyEvent(KeyEvent keyEvent);
    }

    public static class ActionBarPopupWindowLayout extends FrameLayout {
        public final static int FLAG_USE_SWIPEBACK = 1;
        public final static int FLAG_SHOWN_FROM_BOTTOM = 2;
        public final static int FLAG_DONT_USE_SCROLLVIEW = 4;
        public boolean updateAnimation;
        public boolean clipChildren;
        public boolean swipeBackGravityRight;
        public boolean swipeBackGravityBottom;

        private OnDispatchKeyEventListener mOnDispatchKeyEventListener;
        private float backScaleX = 1;
        private float backScaleY = 1;
        private boolean startAnimationPending = false;
        private int backAlpha = 255;
        private int lastStartedChild = 0;
        public boolean shownFromBottom;
        private boolean animationEnabled = true;
        private ArrayList<AnimatorSet> itemAnimators;
        private HashMap<View, Integer> positions = new HashMap<>();
        private int gapStartY = -1000000;
        private int gapEndY = -1000000;
        private final Rect bgPaddings = new Rect();
        private onSizeChangedListener onSizeChangedListener;
        private float reactionsEnterProgress = 1f;

        private PopupSwipeBackLayout swipeBackLayout;
        @Nullable
        private ScrollView scrollView;
        protected LinearLayout linearLayout;

        private int backgroundColor = Color.WHITE;
        protected Drawable backgroundDrawable;
        private Paint lagramFlatBgPaint;
        private org.telegram.ui.Components.blur3.drawable.GlassRimRenderer lagramPopupRimRenderer;
        private org.telegram.ui.Components.blur3.drawable.GlassRim lagramPopupRimDark;
        private org.telegram.ui.Components.blur3.drawable.GlassRim lagramPopupRimLight;
        private float[] lagramPopupRimRadii;

        private boolean fitItems;
        private final Theme.ResourcesProvider resourcesProvider;
        private View topView;
        protected ActionBarPopupWindow window;

        public int subtractBackgroundHeight;
        Rect rect;

        public Rect getPadding() {
            return bgPaddings;
        }

        public Theme.ResourcesProvider getResourcesProvider() {
            return resourcesProvider;
        }

        public ActionBarPopupWindowLayout(Context context) {
            this(context, null);
        }

        public ActionBarPopupWindowLayout(Context context, Theme.ResourcesProvider resourcesProvider) {
            this(context, R.drawable.popup_fixed_alert2, resourcesProvider);
        }

        public ActionBarPopupWindowLayout(Context context, int resId, Theme.ResourcesProvider resourcesProvider) {
            this(context, resId, resourcesProvider, 0);
        }

        public ActionBarPopupWindowLayout(Context context, int resId, Theme.ResourcesProvider resourcesProvider, int flags) {
            super(context);
            this.resourcesProvider = resourcesProvider = Theme.getWindowsProvider(resourcesProvider);

            if (resId != 0) {
                backgroundDrawable = getResources().getDrawable(resId).mutate();
                setPadding(dp(8), dp(8), dp(8), dp(8));
            }
            if (backgroundDrawable != null) {
                backgroundDrawable.getPadding(bgPaddings);
                ThemeBind.backgroundColor(this, Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider);
            }


            setWillNotDraw(false);

            if ((flags & FLAG_SHOWN_FROM_BOTTOM) > 0) {
                shownFromBottom = true;
            }

            if ((flags & FLAG_USE_SWIPEBACK) > 0) {
                swipeBackLayout = new PopupSwipeBackLayout(context, resourcesProvider);
                addView(swipeBackLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            }

            if ((flags & FLAG_DONT_USE_SCROLLVIEW) == 0) {
                try {
                    scrollView = new ScrollView(context);
                    scrollView.getViewTreeObserver().addOnScrollChangedListener(new ViewTreeObserver.OnScrollChangedListener() {
                        @Override
                        public void onScrollChanged() {
                            invalidate();
                        }
                    });
                    scrollView.setVerticalScrollBarEnabled(false);
                    if (swipeBackLayout != null) {
                        swipeBackLayout.addView(scrollView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, shownFromBottom ? Gravity.BOTTOM : Gravity.TOP));
                    } else {
                        addView(scrollView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
            }

            linearLayout = new LinearLayout(context) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    if (fitItems) {
                        int maxWidth = 0;
                        int fixWidth = 0;
                        gapStartY = -1000000;
                        gapEndY = -1000000;
                        ArrayList<View> viewsToFix = null;
                        for (int a = 0, N = getChildCount(); a < N; a++) {
                            View view = getChildAt(a);
                            if (view.getVisibility() == GONE) {
                                continue;
                            }
                            Object tag = view.getTag(R.id.width_tag);
                            Object tag2 = view.getTag(R.id.object_tag);
                            Object fitToWidth = view.getTag(R.id.fit_width_tag);
                            if (tag != null) {
                                view.getLayoutParams().width = LayoutHelper.WRAP_CONTENT;
                            }
                            measureChildWithMargins(view, widthMeasureSpec, 0, heightMeasureSpec, 0);
                            if (fitToWidth != null) {

                            } else if (!(tag instanceof Integer) && tag2 == null) {
                                maxWidth = Math.max(maxWidth, view.getMeasuredWidth());
                                continue;
                            } else if (tag instanceof Integer) {
                                fixWidth = Math.max((Integer) tag, view.getMeasuredWidth());
                                gapStartY = view.getMeasuredHeight();
                                gapEndY = gapStartY + dp(6);
                            }
                            if (viewsToFix == null) {
                                viewsToFix = new ArrayList<>();
                            }
                            viewsToFix.add(view);
                        }
                        if (viewsToFix != null) {
                            for (int a = 0, N = viewsToFix.size(); a < N; a++) {
                                viewsToFix.get(a).getLayoutParams().width = Math.max(maxWidth, fixWidth);
                            }
                        }
                    }
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                }

                @Override
                protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
                    if (child instanceof GapView && backgroundDrawable != null) {
                        return false;
                    }
                    return super.drawChild(canvas, child, drawingTime);
                }
            };
            linearLayout.setOrientation(LinearLayout.VERTICAL);
            if (scrollView != null) {
                scrollView.addView(linearLayout, new ScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else if (swipeBackLayout != null) {
                swipeBackLayout.addView(linearLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, shownFromBottom ? Gravity.BOTTOM : Gravity.TOP));
            } else {
                addView(linearLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            }
        }

        @Nullable
        public PopupSwipeBackLayout getSwipeBack() {
            return swipeBackLayout;
        }

        public int addViewToSwipeBack(View v) {
            swipeBackLayout.addView(v, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, shownFromBottom ? Gravity.BOTTOM : Gravity.TOP));
            return swipeBackLayout.getChildCount() - 1;
        }

        public void setFitItems(boolean value) {
            fitItems = value;
        }

        public void setShownFromBottom(boolean value) {
            shownFromBottom = value;
        }

        public void setDispatchKeyEventListener(OnDispatchKeyEventListener listener) {
            mOnDispatchKeyEventListener = listener;
        }

        public int getBackgroundColor() {
            return backgroundColor;
        }

        public void setBackgroundColor(int color) {
            if (!org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings().isBlurEnabled
                    && color != 0 && Color.alpha(color) >= 240) {
                final boolean isDarkMenu = AndroidUtilities.computePerceivedBrightness(color) < 0.721f;
                color = org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl.getNoEffectsSurfaceColor(isDarkMenu, true);
            }
            if (backgroundColor != color && backgroundDrawable != null) {
                backgroundDrawable.setColorFilter(new PorterDuffColorFilter(backgroundColor = color, PorterDuff.Mode.MULTIPLY));
            }
        }

        @Keep
        public void setBackAlpha(int value) {
            if (backAlpha != value) {
                invalidate();
            }
            backAlpha = value;
        }

        @Keep
        public int getBackAlpha() {
            return backAlpha;
        }

        @Keep
        public void setBackScaleX(float value) {
            if (backScaleX != value) {
                backScaleX = value;
                invalidate();
                if (onSizeChangedListener != null) {
                    onSizeChangedListener.onSizeChanged();
                }
            }
        }

        @Keep
        public void setBackScaleY(float value) {
            if (backScaleY != value) {
                backScaleY = value;
                if (animationEnabled && updateAnimation) {
                    int height = getMeasuredHeight() - dp(16);
                    if (shownFromBottom) {
                        for (int a = lastStartedChild; a >= 0; a--) {
                            View child = getItemAt(a);
                            if (child == null || child.getVisibility() != VISIBLE || child instanceof GapView) {
                                continue;
                            }
                            Integer position = positions.get(child);
                            if (position != null && height - (position * dp(48) + dp(32)) > value * height) {
                                break;
                            }
                            lastStartedChild = a - 1;
                            startChildAnimation(child);
                        }
                    } else {
                        int count = getItemsCount();
                        int h = 0;
                        for (int a = 0; a < count; a++) {
                            View child = getItemAt(a);
                            if (child.getVisibility() != VISIBLE) {
                                continue;
                            }
                            h += child.getMeasuredHeight();
                            if (a < lastStartedChild) {
                                continue;
                            }
                            Integer position = positions.get(child);
                            if (position != null && h - dp(24) > value * height) {
                                break;
                            }
                            lastStartedChild = a + 1;
                            startChildAnimation(child);
                        }
                    }
                }
                invalidate();
                if (onSizeChangedListener != null) {
                    onSizeChangedListener.onSizeChanged();
                }
            }
        }

        @Override
        public void setBackgroundDrawable(Drawable drawable) {
            backgroundColor = Color.WHITE;
            backgroundDrawable = drawable;
            if (drawable instanceof BlurredBackgroundDrawable) {
                final BlurredBackgroundDrawable glass = (BlurredBackgroundDrawable) drawable;
                glass.setRadius(dp(20));
                glass.setLiquidGlassEffectAllowed();
            }
            if (backgroundDrawable != null) {
                backgroundDrawable.getPadding(bgPaddings);
            } else {
                bgPaddings.setEmpty();
            }
        }

        private void startChildAnimation(View child) {
            if (animationEnabled) {
                AnimatorSet animatorSet = new AnimatorSet();
                animatorSet.playTogether(
                        ObjectAnimator.ofFloat(child, View.ALPHA, 0f, child.isEnabled() ? 1f : 0.5f),
                        ObjectAnimator.ofFloat(child, View.TRANSLATION_Y, dp(shownFromBottom ? 6 : -6), 0));
                animatorSet.setDuration(180);
                animatorSet.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        itemAnimators.remove(animatorSet);

                        if (child instanceof ActionBarMenuSubItem) {
                            ((ActionBarMenuSubItem) child).onItemShown();
                        }
                    }
                });
                animatorSet.setInterpolator(decelerateInterpolator);
                animatorSet.start();
                if (itemAnimators == null) {
                    itemAnimators = new ArrayList<>();
                }
                itemAnimators.add(animatorSet);
            }
        }

        public void setAnimationEnabled(boolean value) {
            animationEnabled = value;
        }

        @Override
        public void addView(View child) {
            linearLayout.addView(child);
        }

        public void addView(View child, LinearLayout.LayoutParams layoutParams) {
            linearLayout.addView(child, layoutParams);
        }

        public int getViewsCount() {
            return linearLayout.getChildCount();
        }

        public int precalculateHeight() {
            int MOST_SPEC = View.MeasureSpec.makeMeasureSpec(dp(1000), View.MeasureSpec.AT_MOST);
            linearLayout.measure(MOST_SPEC, MOST_SPEC);
            return linearLayout.getMeasuredHeight();
        }

        public void removeInnerViews() {
            linearLayout.removeAllViews();
        }

        public float getBackScaleX() {
            return backScaleX;
        }

        public float getBackScaleY() {
            return backScaleY;
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (mOnDispatchKeyEventListener != null) {
                mOnDispatchKeyEventListener.onDispatchKeyEvent(event);
            }
            return super.dispatchKeyEvent(event);
        }

        Path path;

        @Override
        protected void dispatchDraw(Canvas canvas) {
            if (swipeBackGravityRight) {
                setTranslationX(getMeasuredWidth() * (1f - backScaleX));
                if (topView != null) {
                    topView.setTranslationX(getMeasuredWidth() * (1f - backScaleX));
                    topView.setAlpha(1f - swipeBackLayout.transitionProgress);
                    float h = topView.getMeasuredHeight() - dp(16);
                    float yOffset = -h * swipeBackLayout.transitionProgress;
                    topView.setTranslationY(yOffset);
                    setTranslationY(yOffset);
                }
            }
            if (swipeBackGravityBottom) {
                setTranslationY(getMeasuredHeight() * (1f - backScaleY));
            }
            if (backgroundDrawable != null) {
                int start = gapStartY - (scrollView == null ? 0 : scrollView.getScrollY());
                int end = gapEndY - (scrollView == null ? 0 : scrollView.getScrollY());
                boolean hasGap = false;
                for (int i = 0; i < linearLayout.getChildCount(); i++) {
                    if (linearLayout.getChildAt(i) instanceof GapView && linearLayout.getChildAt(i).getVisibility() == View.VISIBLE) {
                        hasGap = true;
                        break;
                    }
                }
                for (int a = 0; a < 2; a++) {
                    if (a == 1 && start < -dp(16)) {
                        break;
                    }
                    int saveCount = canvas.getSaveCount();
                    boolean applyAlpha = true;
                    if (hasGap && backAlpha != 255) {
                        canvas.saveLayerAlpha(0, bgPaddings.top, getMeasuredWidth(), getMeasuredHeight(), backAlpha, Canvas.ALL_SAVE_FLAG);
                        applyAlpha = false;
                    }  else if (gapStartY != -1000000) {
                        canvas.save();
                        canvas.clipRect(0, bgPaddings.top, getMeasuredWidth(), getMeasuredHeight());
                    }
                    backgroundDrawable.setAlpha(applyAlpha ? backAlpha : 255);
                    if (shownFromBottom) {
                        final int height = getMeasuredHeight();
                        AndroidUtilities.rectTmp2.set(0, (int) (height * (1.0f - backScaleY)), (int) (getMeasuredWidth() * backScaleX), height);
                    } else {
                        if (start > -dp(16)) {
                            int h = (int) (getMeasuredHeight() * backScaleY);
                            if (a == 0) {
                                if (swipeBackLayout != null && swipeBackLayout.stickToRight) {
                                    AndroidUtilities.rectTmp2.set(getMeasuredWidth() - (int) (getMeasuredWidth() * backScaleX), (scrollView == null ? 0 : -scrollView.getScrollY()) + (gapStartY != -1000000 ? dp(1) : 0), getMeasuredWidth(), (gapStartY != -1000000 ? Math.min(h, start + dp(16)) : h) - subtractBackgroundHeight);
                                } else {
                                    AndroidUtilities.rectTmp2.set(0, (scrollView == null ? 0 : -scrollView.getScrollY()) + (gapStartY != -1000000 ? dp(1) : 0), (int) (getMeasuredWidth() * backScaleX), (gapStartY != -1000000 ? Math.min(h, start + dp(16)) : h) - subtractBackgroundHeight);
                                }
                            } else {
                                if (h < end) {
                                    if (gapStartY != -1000000) {
                                        canvas.restore();
                                    }
                                    continue;
                                }
                                if (swipeBackLayout != null && swipeBackLayout.stickToRight) {
                                    AndroidUtilities.rectTmp2.set(getMeasuredWidth() - (int) (getMeasuredWidth() * backScaleX), end, getMeasuredWidth(), h - subtractBackgroundHeight);
                                } else {
                                    AndroidUtilities.rectTmp2.set(0, end, (int) (getMeasuredWidth() * backScaleX), h - subtractBackgroundHeight);
                                }
                            }
                        } else {
                            if (swipeBackLayout != null && swipeBackLayout.stickToRight) {
                                AndroidUtilities.rectTmp2.set(getMeasuredWidth() - (int) (getMeasuredWidth() * backScaleX), (gapStartY < 0 ? 0 : -dp(16)), getMeasuredWidth(), (int) (getMeasuredHeight() * backScaleY) - subtractBackgroundHeight);
                            } else {
                                AndroidUtilities.rectTmp2.set(0, (gapStartY < 0 ? 0 : -dp(16)), (int) (getMeasuredWidth() * backScaleX), (int) (getMeasuredHeight() * backScaleY) - subtractBackgroundHeight);
                            }
                        }
                    }
                    if (reactionsEnterProgress != 1f) {
                        if (rect == null) {
                            rect = new Rect();
                        }
                        rect.set(AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.top, AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.top);
                        AndroidUtilities.lerp(rect, AndroidUtilities.rectTmp2, reactionsEnterProgress, AndroidUtilities.rectTmp2);
                    }
                    backgroundDrawable.setBounds(AndroidUtilities.rectTmp2);
                    final boolean isNinePatchPopupBg = backgroundDrawable instanceof android.graphics.drawable.NinePatchDrawable;
                    final org.telegram.utils.glass.GlassSettings popupGs = org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
                    final boolean isDarkPopup = (backgroundColor != 0 && backgroundColor != Color.WHITE)
                            ? AndroidUtilities.computePerceivedBrightness(backgroundColor) < 0.721f
                            : (resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark());
                    if (isNinePatchPopupBg && !popupGs.isBlurEnabled && !popupGs.isLiquidGlassEnabled) {
                        if (lagramFlatBgPaint == null) {
                            lagramFlatBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                        }
                        final int flatColor = org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl.getNoEffectsSurfaceColor(isDarkPopup, true);
                        lagramFlatBgPaint.setColor(flatColor);
                        lagramFlatBgPaint.setAlpha(applyAlpha ? backAlpha : 255);
                        AndroidUtilities.rectTmp.set(
                                AndroidUtilities.rectTmp2.left + bgPaddings.left,
                                AndroidUtilities.rectTmp2.top + bgPaddings.top,
                                AndroidUtilities.rectTmp2.right - bgPaddings.right,
                                AndroidUtilities.rectTmp2.bottom - bgPaddings.bottom
                        );
                        canvas.drawRoundRect(AndroidUtilities.rectTmp, dp(12), dp(12), lagramFlatBgPaint);
                    } else {
                        backgroundDrawable.draw(canvas);
                        if (false && isNinePatchPopupBg && popupGs.isLiquidGlassEnabled) {
                            final float rimScale = Math.max(0f, Math.min(2f, org.telegram.messenger.LagramConfig.glassTopBottomWhiteRim / 100f));
                            if (rimScale > 0.005f) {
                                if (lagramPopupRimRenderer == null) {
                                    lagramPopupRimRenderer = new org.telegram.ui.Components.blur3.drawable.GlassRimRenderer();
                                    final float rad = dp(12);
                                    lagramPopupRimRadii = new float[]{rad, rad, rad, rad, rad, rad, rad, rad};
                                }
                                final org.telegram.ui.Components.blur3.drawable.GlassRim rim;
                                if (isDarkPopup) {
                                    if (lagramPopupRimDark == null) {
                                        lagramPopupRimDark = org.telegram.ui.Components.blur3.drawable.GlassRim.of(
                                                135f, AndroidUtilities.dpf2(0.75f), 0x46FFFFFF, AndroidUtilities.dpf2(0.65f), 0x32FFFFFF, 0f, 0);
                                    }
                                    rim = lagramPopupRimDark;
                                } else {
                                    if (lagramPopupRimLight == null) {
                                        lagramPopupRimLight = org.telegram.ui.Components.blur3.drawable.GlassRim.of(
                                                135f, AndroidUtilities.dpf2(0.75f), 0xFFFFFFFF, AndroidUtilities.dpf2(0.65f), 0xE6FFFFFF, 0f, 0);
                                    }
                                    rim = lagramPopupRimLight;
                                }
                                final float baseAlpha = (applyAlpha ? backAlpha : 255) / 255f;
                                lagramPopupRimRenderer.draw(
                                        canvas,
                                        AndroidUtilities.rectTmp2.left + bgPaddings.left,
                                        AndroidUtilities.rectTmp2.top + bgPaddings.top,
                                        AndroidUtilities.rectTmp2.right - bgPaddings.right,
                                        AndroidUtilities.rectTmp2.bottom - bgPaddings.bottom,
                                        lagramPopupRimRadii,
                                        rim,
                                        Math.min(1f, baseAlpha * 0.45f * rimScale)
                                );
                            }
                        }
                    }
                    if (clipChildren) {
                        AndroidUtilities.rectTmp2.left += bgPaddings.left;
                        AndroidUtilities.rectTmp2.top += bgPaddings.top;
                        AndroidUtilities.rectTmp2.right -= bgPaddings.right;
                        AndroidUtilities.rectTmp2.bottom -= bgPaddings.bottom;
                        canvas.clipRect(AndroidUtilities.rectTmp2);
                    }
                    if (hasGap) {
                        canvas.save();
                        AndroidUtilities.rectTmp.set(backgroundDrawable.getBounds());
                        AndroidUtilities.rectTmp.inset(dp(8), dp(8));
                        if (path == null) {
                            path = new Path();
                        } else {
                            path.rewind();
                        }
                        path.addRoundRect(AndroidUtilities.rectTmp, dp(12), dp(12), Path.Direction.CW);
                        canvas.clipPath(path);
                        for (int i = 0; i < linearLayout.getChildCount(); i++) {
                            if (linearLayout.getChildAt(i) instanceof GapView && linearLayout.getChildAt(i).getVisibility() == View.VISIBLE) {
                                canvas.save();
                                float x = 0, y = 0;
                                GapView child = (GapView) linearLayout.getChildAt(i);
                                View view = child;
                                while (view != this) {
                                    x += view.getX();
                                    y += view.getY();
                                    view = (View) view.getParent();
                                    if (view == null) {
                                        break;
                                    }
                                }
                                canvas.translate(x, y * (scrollView == null ? 1f : scrollView.getScaleY()) - (scrollView == null ? 0 : scrollView.getScrollY()));
                                child.draw(canvas);
                                canvas.restore();
                            }
                        }
                        canvas.restore();
                    }
                    canvas.restoreToCount(saveCount);
                }
            }
            if (reactionsEnterProgress != 1f) {
                canvas.saveLayerAlpha((float) AndroidUtilities.rectTmp2.left, (float) AndroidUtilities.rectTmp2.top, AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.bottom, (int) (255 * reactionsEnterProgress), Canvas.ALL_SAVE_FLAG);
                float scale = 0.5f + reactionsEnterProgress * 0.5f;
                canvas.scale(scale, scale, AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.top);
                super.dispatchDraw(canvas);
                canvas.restore();
            } else {
                super.dispatchDraw(canvas);
            }
        }

        public Drawable getBackgroundDrawable() {
            return backgroundDrawable;
        }

        public int getItemsCount() {
            return linearLayout.getChildCount();
        }

        /**
         * The rows of a glass menu go to the top and bottom edges of its shape with an inset there: the first and last
         * rows grow by it (padded by it, their content stays), so their ripples reach the edges; an edge that is not a
         * row is padded instead. The same on the nested pages; 0 takes it off.
         */
        public void setEdgeRowsInset(int inset) {
            View first = null, last = null;
            for (int a = 0, N = linearLayout.getChildCount(); a < N; a++) {
                final View child = linearLayout.getChildAt(a);
                if (child instanceof ActionBarMenuSubItem) {
                    ((ActionBarMenuSubItem) child).setEdgeInsets(0, 0);
                }
                if (child.getVisibility() != GONE) {
                    if (first == null) {
                        first = child;
                    }
                    last = child;
                }
            }
            int paddingTop = 0, paddingBottom = 0;
            if (inset > 0 && first != null) {
                final int top = first instanceof ActionBarMenuSubItem ? inset : 0;
                final int bottom = last instanceof ActionBarMenuSubItem ? inset : 0;
                paddingTop = inset - top;
                paddingBottom = inset - bottom;
                if (first == last) {
                    if (top > 0 || bottom > 0) {
                        ((ActionBarMenuSubItem) first).setEdgeInsets(top, bottom);
                    }
                } else {
                    if (top > 0) {
                        ((ActionBarMenuSubItem) first).setEdgeInsets(top, 0);
                    }
                    if (bottom > 0) {
                        ((ActionBarMenuSubItem) last).setEdgeInsets(0, bottom);
                    }
                }
            }
            linearLayout.setPadding(linearLayout.getPaddingLeft(), paddingTop, linearLayout.getPaddingRight(), paddingBottom);
            if (swipeBackLayout != null) {
                for (int i = 1; i < swipeBackLayout.getChildCount(); i++) {
                    if (swipeBackLayout.getChildAt(i) instanceof ActionBarPopupWindowLayout) {
                        ((ActionBarPopupWindowLayout) swipeBackLayout.getChildAt(i)).setEdgeRowsInset(inset);
                    }
                }
            }
        }

        public View getItemAt(int index) {
            return linearLayout.getChildAt(index);
        }

        public void scrollToTop() {
            if (scrollView != null) {
                scrollView.scrollTo(0, 0);
            }
        }

        public void setupRadialSelectors(int color) {
            int count = linearLayout.getChildCount();
            for (int a = 0; a < count; a++) {
                View child = linearLayout.getChildAt(a);
                child.setBackground(Theme.createRadSelectorDrawable(color, a == 0 ? 6 : 0, a == count - 1 ? 6 : 0));
            }
        }

        public void updateRadialSelectors() {
            int count = linearLayout.getChildCount();
            View firstVisible = null;
            View lastVisible = null;
            for (int a = 0; a < count; a++) {
                View child = linearLayout.getChildAt(a);
                if (child.getVisibility() != View.VISIBLE) {
                    continue;
                }
                if (firstVisible == null) {
                    firstVisible = child;
                }
                lastVisible = child;
            }

            boolean prevGap = false;
            for (int a = 0; a < count; a++) {
                View child = linearLayout.getChildAt(a);
                if (child.getVisibility() != View.VISIBLE) {
                    continue;
                }
                Object tag = child.getTag(R.id.object_tag);
                if (child instanceof ActionBarMenuSubItem) {
                    ((ActionBarMenuSubItem) child).updateSelectorBackground(child == firstVisible || prevGap, child == lastVisible);
                }
                if (tag != null) {
                    prevGap = true;
                } else {
                    prevGap = false;
                }
            }
        }

        protected int getThemedColor(int key) {
            return Theme.getColor(key, resourcesProvider);
        }

        public void setOnSizeChangedListener(ActionBarPopupWindow.onSizeChangedListener onSizeChangedListener) {
            this.onSizeChangedListener = onSizeChangedListener;
        }

        public int getVisibleHeight() {
            return (int) (getMeasuredHeight() * backScaleY);
        }

        public void setTopView(View topView) {
            this.topView = topView;
        }

        public void setSwipeBackForegroundColor(int color) {
            getSwipeBack().setForegroundColor(color);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            if (swipeBackLayout != null) {
                swipeBackLayout.invalidateTransforms(!startAnimationPending);
            }
        }

        public void setParentWindow(ActionBarPopupWindow popupWindow) {
            window = popupWindow;
        }

        public void setReactionsTransitionProgress(float transitionEnterProgress) {
            this.reactionsEnterProgress = transitionEnterProgress;
            invalidate();
        }
    }

    public ActionBarPopupWindow() {
        super();
        init();
    }

    public ActionBarPopupWindow(Context context) {
        super(context);
        init();
    }

    public ActionBarPopupWindow(int width, int height) {
        super(width, height);
        init();
    }

    public ActionBarPopupWindow(View contentView) {
        super(contentView);
        init();
    }

    public ActionBarPopupWindow(View contentView, int width, int height, boolean focusable) {
        super(contentView, width, height, focusable);
        init();
    }

    public ActionBarPopupWindow(View contentView, int width, int height) {
        super(contentView, width, height);
        init();
    }

    public void setAnimationEnabled(boolean value) {
        animationEnabled = value;
    }

    // [NEWS-PREVIEW] kept, so another interceptor can run before it (PopupWindow has no getter)
    private View.OnTouchListener touchInterceptor;

    @Override
    public void setTouchInterceptor(View.OnTouchListener l) {
        touchInterceptor = l;
        super.setTouchInterceptor(l);
    }

    public View.OnTouchListener getTouchInterceptor() {
        return touchInterceptor;
    }

    @SuppressWarnings("PrivateAPI")
    public void setLayoutInScreen(boolean value) {
        try {
            if (layoutInScreenMethod == null) {
                layoutInScreenMethod = PopupWindow.class.getDeclaredMethod("setLayoutInScreenEnabled", boolean.class);
                layoutInScreenMethod.setAccessible(true);
            }
            layoutInScreenMethod.invoke(this, true);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private void init() {
        View contentView = getContentView();
        if (contentView instanceof ActionBarPopupWindowLayout && ((ActionBarPopupWindowLayout) contentView).getSwipeBack() != null) {
            setTouchInterceptor((v, e) -> {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    Drawable backgroundDrawable = ((ActionBarPopupWindowLayout) contentView).getBackgroundDrawable();
                    AndroidUtilities.rectTmp.set(backgroundDrawable.getBounds());
                    AndroidUtilities.rectTmp.offset(contentView.getX(), contentView.getY());
                    if (!AndroidUtilities.rectTmp.contains(e.getX(), e.getY())) {
                        dismiss();
                        return true;
                    }
                }
                return false;
            });
        }
        if (superListenerField != null) {
            try {
                mSuperScrollListener = (ViewTreeObserver.OnScrollChangedListener) superListenerField.get(this);
                superListenerField.set(this, NOP);
            } catch (Exception e) {
                mSuperScrollListener = null;
            }
        }
    }

    public void setDismissAnimationDuration(int value) {
        dismissAnimationDuration = value;
    }

    private void unregisterListener() {
        if (mSuperScrollListener != null && mViewTreeObserver != null) {
            if (mViewTreeObserver.isAlive()) {
                mViewTreeObserver.removeOnScrollChangedListener(mSuperScrollListener);
            }
            mViewTreeObserver = null;
        }
    }

    private void registerListener(View anchor) {
        if (mSuperScrollListener != null) {
            ViewTreeObserver vto = (anchor.getWindowToken() != null) ? anchor.getViewTreeObserver() : null;
            if (vto != mViewTreeObserver) {
                if (mViewTreeObserver != null && mViewTreeObserver.isAlive()) {
                    mViewTreeObserver.removeOnScrollChangedListener(mSuperScrollListener);
                }
                if ((mViewTreeObserver = vto) != null) {
                    vto.addOnScrollChangedListener(mSuperScrollListener);
                }
            }
        }
    }

    public void dimBehind() {
        dimBehind(0.2f);
    }

    public void dimBehind(float amount) {
        View container = getContentView().getRootView();
        Context context = getContentView().getContext();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) container.getLayoutParams();
        p.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        p.dimAmount = amount;
        wm.updateViewLayout(container, p);
    }

    public void setFocusableFlag(boolean enable) {
        View container = getContentView().getRootView();
        Context context = getContentView().getContext();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) container.getLayoutParams();

        if (p != null) {
            if (enable) {
                p.flags |= WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
            } else {
                p.flags &= ~WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
            }
            wm.updateViewLayout(container, p);
        }
    }

    private void dismissDim() {
        View container = getContentView().getRootView();
        Context context = getContentView().getContext();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);

        if (container.getLayoutParams() == null || !(container.getLayoutParams() instanceof WindowManager.LayoutParams)) {
            return;
        }
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) container.getLayoutParams();
        try {
            if ((p.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0) {
                p.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                p.dimAmount = 0.0f;
                wm.updateViewLayout(container, p);
            }
        } catch (Exception e) {

        }
    }

    @Override
    public void showAsDropDown(View anchor, int xoff, int yoff) {
        try {
            super.showAsDropDown(anchor, xoff, yoff);
            registerListener(anchor);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public static AnimatorSet startAnimation(ActionBarPopupWindowLayout content) {
        // Lagram 01 Liquid Jelly: 1 frozen RenderNode (0 invalidate, 0 saveLayerAlpha, 0 child animators)
        content.startAnimationPending = false;
        content.updateAnimation = false;
        content.clipChildren = false;
        content.setClipChildren(false);
        content.setClipToPadding(false);
        float finalScaleY = 1f;
        if (content.getSwipeBack() != null) {
            content.getSwipeBack().invalidateTransforms();
            finalScaleY = content.backScaleY;
        }
        content.backScaleY = finalScaleY;
        content.backAlpha = 255;

        final int count = content.getItemsCount();
        content.positions.clear();
        for (int a = 0; a < count; a++) {
            View child = content.getItemAt(a);
            if (child instanceof GapView) {
                continue;
            }
            child.setTranslationY(0f);
            child.setAlpha(child.isEnabled() ? 1f : 0.5f);
            if (child instanceof ActionBarMenuSubItem) {
                ((ActionBarMenuSubItem) child).onItemShown();
            }
        }

        final int mw = content.getMeasuredWidth();
        final int mh = content.getMeasuredHeight();
        final boolean anchorRight = !LocaleController.isRTL;
        content.setPivotX(anchorRight ? Math.max(0, mw - dp(22)) : dp(22));
        content.setPivotY(content.shownFromBottom ? mh : 0f);

        launchLiquidJellyOpen(content, anchorRight, content.shownFromBottom, false);

        final boolean hot = LagramThermalController.isHot();
        AnimatorSet windowAnimatorSet = new AnimatorSet();
        ObjectAnimator alphaAnim = ObjectAnimator.ofFloat(content, View.ALPHA, content.getAlpha(), 1.0f);
        alphaAnim.setInterpolator(decelerateInterpolator);
        windowAnimatorSet.playTogether(alphaAnim);
        windowAnimatorSet.setDuration(hot ? JELLY_ALPHA_HOT_MS : JELLY_ALPHA_OPEN_MS);
        windowAnimatorSet.start();
        return windowAnimatorSet;
    }

    public void startAnimation() {
        if (animationEnabled) {
            if (windowAnimatorSet != null) {
                return;
            }

            ViewGroup viewGroup = (ViewGroup) getContentView();
            if (viewGroup != null) {
                viewGroup.setClipChildren(false);
                viewGroup.setClipToPadding(false);
            }
            ActionBarPopupWindowLayout content = null;
            if (viewGroup instanceof ActionBarPopupWindowLayout) {
                content = (ActionBarPopupWindowLayout) viewGroup;
            } else if (viewGroup != null) {
                for (int i = 0; i < viewGroup.getChildCount(); i++) {
                    if (viewGroup.getChildAt(i) instanceof ActionBarPopupWindowLayout) {
                        content = (ActionBarPopupWindowLayout) viewGroup.getChildAt(i);
                    }
                }
            }
            if (content == null) {
                return;
            }
            windowAnimatorSet = startAnimation(content);
            windowAnimatorSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    windowAnimatorSet = null;
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    windowAnimatorSet = null;
                }
            });
        }
    }

    @Override
    public void update(View anchor, int xoff, int yoff, int width, int height) {
        super.update(anchor, xoff, yoff, width, height);
        registerListener(anchor);
    }

    @Override
    public void update(View anchor, int width, int height) {
        super.update(anchor, width, height);
        registerListener(anchor);
    }

    @Override
    public void showAtLocation(View parent, int gravity, int x, int y) {
        super.showAtLocation(parent, gravity, x, y);
        unregisterListener();
    }

    @Override
    public void dismiss() {
        dismiss(true);
    }

    public void setPauseNotifications(boolean value) {
        pauseNotifications = value;
    }

    public void dismiss(boolean animated) {
        setFocusable(false);
        dismissDim();
        if (windowAnimatorSet != null) {
            if (animated && isClosingAnimated) {
                return;
            }
            windowAnimatorSet.cancel();
            windowAnimatorSet = null;
        }
        isClosingAnimated = false;
        if (animationEnabled && animated) {
            isClosingAnimated = true;
            ViewGroup viewGroup = (ViewGroup) getContentView();
            ActionBarPopupWindowLayout content = null;
            if (viewGroup instanceof ActionBarPopupWindowLayout) {
                content = (ActionBarPopupWindowLayout) viewGroup;
            } else {
                for (int i = 0; i < viewGroup.getChildCount(); i++) {
                    if (viewGroup.getChildAt(i) instanceof ActionBarPopupWindowLayout) {
                        content = (ActionBarPopupWindowLayout) viewGroup.getChildAt(i);
                    }
                }
            }
            if (content != null) {
                if (content.itemAnimators != null && !content.itemAnimators.isEmpty()) {
                    for (int a = 0, N = content.itemAnimators.size(); a < N; a++) {
                        AnimatorSet animatorSet = content.itemAnimators.get(a);
                        animatorSet.removeAllListeners();
                        animatorSet.cancel();
                    }
                    content.itemAnimators.clear();
                }
            }
            final View animTarget = content != null ? content : viewGroup;
            final boolean fromBottom = content != null && content.shownFromBottom;
            final boolean anchorRight = !LocaleController.isRTL;
            windowAnimatorSet = new AnimatorSet();
            if (outEmptyTime > 0) {
                cancelLiquidJellySprings(animTarget);
                windowAnimatorSet.playTogether(ValueAnimator.ofFloat(0, 1f));
                windowAnimatorSet.setDuration(outEmptyTime);
            } else {
                final int aw = animTarget.getWidth() > 0 ? animTarget.getWidth() : animTarget.getMeasuredWidth();
                final int ah = animTarget.getHeight() > 0 ? animTarget.getHeight() : animTarget.getMeasuredHeight();
                animTarget.setPivotX(anchorRight ? Math.max(0, aw - dp(22)) : dp(22));
                animTarget.setPivotY(fromBottom ? ah : 0f);
                // Redirect live Liquid Jelly springs smoothly into fast close (interruptible!)
                launchLiquidJellyClose(animTarget, anchorRight, fromBottom);
                ObjectAnimator closeAlpha = ObjectAnimator.ofFloat(animTarget, View.ALPHA, animTarget.getAlpha(), 0.0f);
                closeAlpha.setInterpolator(CubicBezierInterpolator.EASE_OUT);
                windowAnimatorSet.playTogether(closeAlpha);
                windowAnimatorSet.setDuration(Math.min(dismissAnimationDuration, JELLY_ALPHA_CLOSE_MS));
            }

            windowAnimatorSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    windowAnimatorSet = null;
                    isClosingAnimated = false;
                    cancelLiquidJellySprings(animTarget);
                    animTarget.setScaleX(1.0f);
                    animTarget.setScaleY(1.0f);
                    animTarget.setTranslationX(0.0f);
                    animTarget.setTranslationY(0.0f);
                    animTarget.setAlpha(1.0f);
                    setFocusable(false);
                    try {
                        ActionBarPopupWindow.super.dismiss();
                    } catch (Exception ignore) {

                    }
                    unregisterListener();
                    if (pauseNotifications) {
                        notificationsLocker.unlock();
                    }
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    cancelLiquidJellySprings(animTarget);
                    animTarget.setScaleX(1.0f);
                    animTarget.setScaleY(1.0f);
                    animTarget.setTranslationX(0.0f);
                    animTarget.setTranslationY(0.0f);
                }
            });
            if (pauseNotifications) {
                notificationsLocker.lock();
            }
            windowAnimatorSet.start();
        } else {
            View cv = getContentView();
            if (cv != null) {
                cancelLiquidJellySprings(cv);
                cv.setScaleX(1.0f);
                cv.setScaleY(1.0f);
                cv.setTranslationX(0.0f);
                cv.setTranslationY(0.0f);
                cv.setAlpha(1.0f);
                if (cv instanceof ViewGroup) {
                    ViewGroup vg = (ViewGroup) cv;
                    for (int i = 0; i < vg.getChildCount(); i++) {
                        View child = vg.getChildAt(i);
                        if (child instanceof ActionBarPopupWindowLayout) {
                            cancelLiquidJellySprings(child);
                            child.setScaleX(1.0f);
                            child.setScaleY(1.0f);
                            child.setTranslationX(0.0f);
                            child.setTranslationY(0.0f);
                            child.setAlpha(1.0f);
                        }
                    }
                }
            }
            try {
                super.dismiss();
            } catch (Exception ignore) {

            }
            unregisterListener();
        }
    }

    public void setEmptyOutAnimation(long time) {
        outEmptyTime = time;
    }

    public interface onSizeChangedListener {
        void onSizeChanged();
    }

    public static class GapView extends FrameLayout {

        Drawable shadowDrawable;

        public GapView(Context context, Theme.ResourcesProvider resourcesProvider) {
            this(context, resourcesProvider, Theme.key_actionBarDefaultSubmenuSeparator);
        }

        public GapView(Context context, int color, int shadowColor) {
            super(context);
            this.shadowDrawable = Theme.getThemedDrawable(getContext(), R.drawable.greydivider, shadowColor);
            setBackgroundColor(color);
        }

        public GapView(Context context, Theme.ResourcesProvider resourcesProvider, int colorKey) {
            this(context, Theme.getColor(colorKey, resourcesProvider), Theme.getColor(Theme.key_windowBackgroundGrayShadow, resourcesProvider));
        }

        public void setColor(int color) {
            setBackgroundColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (shadowDrawable != null) {
                shadowDrawable.setBounds(0, 0, getWidth(), getHeight());
                shadowDrawable.draw(canvas);
            }
        }
    }
}
