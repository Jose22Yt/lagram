package org.telegram.ui.Components.chat;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.RoundedCorner;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.BlurredBackgroundWithFadeDrawable;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.PearlV4;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.ui.Components.inset.InAppKeyboardInsetView;
import org.telegram.ui.Components.inset.WindowInsetsProvider;

public class ChatInputViewsContainer extends FrameLayout implements Theme.Colorable {
    public static final int INPUT_BUBBLE_RADIUS = 22;
    public static final int INPUT_KEYBOARD_RADIUS = 29;

    public static final int INPUT_BUBBLE_BOTTOM = 20;

    private WindowInsetsProvider windowInsetsProvider;

    private final View fadeView;
    private final FrameLayout inputIslandBubbleContainer;
    private final FrameLayout inAppKeyboardBubbleContainer;

    public ChatInputViewsContainer(@NonNull Context context) {
        super(context);
        setWillNotDraw(false);

        inputIslandBubbleContainer = new FrameLayout(context);
        addView(inputIslandBubbleContainer,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        inAppKeyboardBubbleContainer = new FrameLayout(context) {
            @Override
            public void addView(View child, int width, int height) {
                super.addView(child, width, height);
                checkViewsPositions();
            }
        };
        addView(inAppKeyboardBubbleContainer,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        fadeView = new View(context) {
            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                if (backgroundWithFadeDrawable != null) {
                    backgroundWithFadeDrawable.draw(canvas);
                }
                super.dispatchDraw(canvas);
            }
        };
    }

    public View getFadeView() {
        return fadeView;
    }

    public void setWindowInsetsProvider(WindowInsetsProvider windowInsetsProvider) {
        this.windowInsetsProvider = windowInsetsProvider;
    }



    public boolean drawInputBackground = true;
    public boolean splitIntoThreePills = false;
    public View threePillsSourceView;

    /** [DICTATION] draws the listening / enhancing glow right above the input island's glass. */
    public interface IslandDrawer {
        void draw(Canvas canvas, Rect island);
    }

    public IslandDrawer dictationDrawer; // [DICTATION]
    public IslandDrawer voiceRimDrawer; // [VOICE-RIM-WAVES] Night: the recording's light pulses along the island's rim
    public IslandDrawer aiGlowDrawer; // [AI-ALWAYS] subtle Night glint around the island while the AI rewrite runs
    public BlurredBackgroundDrawable blurredBackgroundDrawable;
    public Theme.ResourcesProvider pillResourcesProvider;
    private BlurredBackgroundDrawable leftPillDrawable;
    private BlurredBackgroundDrawable rightPillDrawable;
    private boolean centerPillGlassConfigured = false;
    private int lastVisL = -1, lastVisT = -1, lastVisR = -1, lastVisB = -1;
    private static final long SEND_LIQUID_DURATION_MS = 620L;
    private float sendLiquidPulse = 0f;
    private float sendLiquidSettleBounce = 0f;
    private float sendLiquidBlend = 0f;
    private float sendLiquidLastRightDx = 0f;
    private float sendLiquidLastEmojiDx = 0f;
    private long sendLiquidStartMs = 0L;
    private boolean sendLiquidRunning = false;
    private final RectF sendLiquidPillRect = new RectF();
    private View sendLiquidRightButton;
    private View sendLiquidEmojiButton;
    private final Runnable sendLiquidTick = this::stepSendLiquidPulse;

    public void triggerSendLiquidPulse(View rightButton, View emojiButton) {
        if (!splitIntoThreePills || !drawInputBackground || blurredBackgroundDrawable == null
                || !isAttachedToWindow()) {
            return;
        }
        cancelSendLiquidPulse();
        sendLiquidRightButton = rightButton;
        sendLiquidEmojiButton = emojiButton;
        sendLiquidStartMs = SystemClock.uptimeMillis();
        sendLiquidRunning = true;
        stepSendLiquidPulse();
    }

    private void stepSendLiquidPulse() {
        if (!sendLiquidRunning) {
            return;
        }
        final long elapsed = SystemClock.uptimeMillis() - sendLiquidStartMs;
        if (elapsed >= SEND_LIQUID_DURATION_MS || !isAttachedToWindow()) {
            sendLiquidRunning = false;
            resetSendLiquidState();
            return;
        }
        final float u = Math.max(0f, Math.min(1f, elapsed / (float) SEND_LIQUID_DURATION_MS));
        if (u < 0.34f) {
            // Phase 1 (0%..34%): Silky liquid surge — pill reaches smoothly over Send circle
            final float t = u / 0.34f;
            sendLiquidPulse = t < 0.5f
                    ? 4f * t * t * t
                    : 1f - (float) Math.pow(-2f * t + 2f, 3) * 0.5f;
            sendLiquidSettleBounce = 0f;
        } else if (u < 0.44f) {
            // Phase 2 (34%..44%): Brief molten fused crest
            sendLiquidPulse = 1f;
            sendLiquidSettleBounce = 0f;
        } else {
            // Phase 3 (44%..100%): Viscous HyperOS-style detachment + gentle cushioned snap-back
            final float t = (u - 0.44f) / 0.56f;
            final float c1 = 0.65f;
            final float c3 = c1 + 1f;
            final float tm1 = t - 1f;
            final float back = 1f + c3 * tm1 * tm1 * tm1 + c1 * tm1 * tm1;
            sendLiquidPulse = Math.max(0f, 1f - back);
            sendLiquidSettleBounce = Math.max(0f, back - 1f);
        }
        // Seamless fade-in / fade-out handoff to static PearlV4 drawables (zero pop at crest)
        final float fadeIn = Math.min(1f, u / 0.06f);
        final float fadeOut = Math.min(1f, (1f - u) / 0.08f);
        sendLiquidBlend = Math.max(0f, Math.min(fadeIn, fadeOut));

        // Delta-preserving GPU-only translationX (never clobbers Telegram's own padding/RTL offsets)
        if (sendLiquidRightButton != null) {
            final float newDx = -dp(3.0f) * sendLiquidPulse + dp(2.2f) * sendLiquidSettleBounce;
            sendLiquidRightButton.setTranslationX(
                    sendLiquidRightButton.getTranslationX() - sendLiquidLastRightDx + newDx);
            sendLiquidLastRightDx = newDx;
        }
        if (sendLiquidEmojiButton != null) {
            final float newDx = dp(2.6f) * sendLiquidPulse;
            sendLiquidEmojiButton.setTranslationX(
                    sendLiquidEmojiButton.getTranslationX() - sendLiquidLastEmojiDx + newDx);
            sendLiquidLastEmojiDx = newDx;
        }
        invalidate();
        postOnAnimation(sendLiquidTick);
    }

    public void cancelSendLiquidPulse() {
        removeCallbacks(sendLiquidTick);
        sendLiquidRunning = false;
        resetSendLiquidState();
    }

    private void resetSendLiquidState() {
        final boolean hadState = sendLiquidPulse != 0f || sendLiquidSettleBounce != 0f
                || sendLiquidBlend != 0f
                || sendLiquidLastRightDx != 0f || sendLiquidLastEmojiDx != 0f
                || sendLiquidRightButton != null || sendLiquidEmojiButton != null;
        sendLiquidPulse = 0f;
        sendLiquidSettleBounce = 0f;
        sendLiquidBlend = 0f;
        if (sendLiquidRightButton != null) {
            if (sendLiquidLastRightDx != 0f) {
                sendLiquidRightButton.setTranslationX(
                        sendLiquidRightButton.getTranslationX() - sendLiquidLastRightDx);
            }
            sendLiquidRightButton = null;
        }
        sendLiquidLastRightDx = 0f;
        if (sendLiquidEmojiButton != null) {
            if (sendLiquidLastEmojiDx != 0f) {
                sendLiquidEmojiButton.setTranslationX(
                        sendLiquidEmojiButton.getTranslationX() - sendLiquidLastEmojiDx);
            }
            sendLiquidEmojiButton = null;
        }
        sendLiquidLastEmojiDx = 0f;
        if (hadState) {
            invalidate();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        cancelSendLiquidPulse();
        cancelChannelSearchLiquidMorph();
        if (leftPillDrawable != null) {
            leftPillDrawable.discardDisplayList();
        }
        if (rightPillDrawable != null) {
            rightPillDrawable.discardDisplayList();
        }
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.discardDisplayList();
        }
        lastVisL = lastVisT = lastVisR = lastVisB = -1;
    }
    private BlurredBackgroundDrawable underKeyboardBackgroundDrawable;
    public void setInputIslandBubbleDrawable(BlurredBackgroundDrawable drawable) {
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.setLinkedDrawables((BlurredBackgroundDrawable[]) null);
            blurredBackgroundDrawable.clearReservedBounds();
        }
        if (leftPillDrawable != null) {
            leftPillDrawable.discardDisplayList();
        }
        if (rightPillDrawable != null) {
            rightPillDrawable.discardDisplayList();
        }
        blurredBackgroundDrawable = drawable;
        blurredBackgroundDrawable.setLiquidGlassEffectAllowed();
        blurredBackgroundDrawable.setPadding(dp(7));
        blurredBackgroundDrawable.setRadius(dp(INPUT_BUBBLE_RADIUS));
        leftPillDrawable = null;
        rightPillDrawable = null;
        centerPillGlassConfigured = false;
        lastVisL = lastVisT = lastVisR = lastVisB = -1;
    }

    public void setUnderKeyboardBackgroundDrawable(BlurredBackgroundDrawable drawable) {
        underKeyboardBackgroundDrawable = drawable;
        underKeyboardBackgroundDrawable.enableInAppKeyboardOptimization();
        underKeyboardBackgroundDrawable.setRadius(dp(INPUT_KEYBOARD_RADIUS), dp(INPUT_KEYBOARD_RADIUS), 0, 0);
        underKeyboardBackgroundDrawable.setThickness(dp(32));
        underKeyboardBackgroundDrawable.setIntensity(0.4f);
    }

    /** also called on every theme update (Theme.Colorable) */
    @Override
    public void updateColors() {
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.updateColors();
        }
        if (underKeyboardBackgroundDrawable != null) {
            underKeyboardBackgroundDrawable.updateColors();
        }
        if (leftPillDrawable != null) {
            leftPillDrawable.updateColors();
        }
        if (rightPillDrawable != null) {
            rightPillDrawable.updateColors();
        }
        invalidate();
    }


    @NonNull
    public FrameLayout getInputIslandBubbleContainer() {
        return inputIslandBubbleContainer;
    }

    @NonNull
    public FrameLayout getInAppKeyboardBubbleContainer() {
        return inAppKeyboardBubbleContainer;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        checkViewsPositions();
        checkInAppKeyboardChild();
    }



    private void checkInAppKeyboardViewHeight() {
        LayoutParams lp = (LayoutParams) inAppKeyboardBubbleContainer.getLayoutParams();

        final int oldHeight = lp.height;
        final int newHeight = windowInsetsProvider.getInAppKeyboardRecommendedViewHeight();

        if (oldHeight != newHeight) {
            lp.height = newHeight;
            requestLayout();
        }
    }

    private final Path underKeyboardPath = new Path();
    private final float[] underKeyboardRadii = new float[8];

    private int currentBlurredHeight;
    private void checkBlurredHeight(boolean force) {
        checkViewsPositions();

        final int blurredHeight = inputBubbleHeightRound + dp(INPUT_BUBBLE_BOTTOM) + Math.round(maxBottomInset);
        if (currentBlurredHeight != blurredHeight || force) {
            currentBlurredHeight = blurredHeight;

            final int r = dp(INPUT_KEYBOARD_RADIUS);
            underKeyboardRadii[0] = underKeyboardRadii[1] = underKeyboardRadii[2] = underKeyboardRadii[3] = r;
            tmpRectF.set(0, getMeasuredHeight() - imeBottomInset, getMeasuredWidth(), getMeasuredHeight());
            underKeyboardPath.rewind();
            underKeyboardPath.addRoundRect(tmpRectF, underKeyboardRadii, Path.Direction.CW);
            underKeyboardPath.close();
            invalidate();
        }
    }

    private float maxBottomInset;
    private float imeBottomInset;
    private boolean needDrawInAppKeyboard;

    public void checkInsets() {
        maxBottomInset = windowInsetsProvider.getAnimatedMaxBottomInset();
        imeBottomInset = windowInsetsProvider.getAnimatedImeBottomInset();

        needDrawInAppKeyboard = windowInsetsProvider.inAppViewIsVisible();

        if ((inAppKeyboardBubbleContainer.getVisibility() == VISIBLE) != needDrawInAppKeyboard) {
            inAppKeyboardBubbleContainer.setVisibility(needDrawInAppKeyboard ? VISIBLE : GONE);
        }

        checkInAppKeyboardViewHeight();
        checkBlurredHeight(false);
        checkInAppKeyboardChild();

        if (underKeyboardBackgroundDrawable != null) {
            int leftBottomRadius = 0;
            int rightBottomRadius = 0;
            if (Build.VERSION.SDK_INT >= 31) {
                final WindowInsets insets = getRootWindowInsets();
                if (insets != null) {
                    final RoundedCorner bottomLeft = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT);
                    final RoundedCorner bottomRight = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT);
                    leftBottomRadius = bottomLeft == null ? 0 : bottomLeft.getRadius();
                    rightBottomRadius = bottomRight == null ? 0 : bottomRight.getRadius();
                }
            }
            underKeyboardBackgroundDrawable.setRadius(dp(INPUT_KEYBOARD_RADIUS), dp(INPUT_KEYBOARD_RADIUS), rightBottomRadius, leftBottomRadius, true);
        }
    }

    private void checkViewsPositions() {
        inputIslandBubbleContainer.setTranslationY(-maxBottomInset - dp(INPUT_BUBBLE_BOTTOM));
        inAppKeyboardBubbleContainer.setTranslationY(inAppKeyboardBubbleContainer.getMeasuredHeight() - imeBottomInset);
    }


    private void checkInAppKeyboardChild() {
        final int navbarHeight = windowInsetsProvider.getCurrentNavigationBarInset();
        final float keyboardHeight = windowInsetsProvider.getAnimatedImeBottomInset();

        for (int a = 0, N = inAppKeyboardBubbleContainer.getChildCount(); a < N; a++) {
            final View child = inAppKeyboardBubbleContainer.getChildAt(a);
            if (child instanceof InAppKeyboardInsetView) {
                InAppKeyboardInsetView insetView = (InAppKeyboardInsetView) child;
                insetView.applyNavigationBarHeight(navbarHeight);
                insetView.applyInAppKeyboardAnimatedHeight(keyboardHeight);
            }
        }
    }



    /* */

    private float inputBubbleOffsetLeft;
    private float inputBubbleOffsetRight;

    private float inputBubbleHeight;
    private int inputBubbleHeightRound;
    public void setInputBubbleHeight(float height) {
        inputBubbleHeight = height;
        inputBubbleHeightRound = Math.round(inputBubbleHeight);
        checkBlurredHeight(false);
    }

    public void setInputBubbleOffsets(float left, float right) {
        inputBubbleOffsetLeft = left;
        inputBubbleOffsetRight = right;
        invalidate();
    }

    public float getInputBubbleHeight() {
        return inputBubbleHeight;
    }

    public float getInputBubbleTop() {
        return getInputBubbleBottom() - getInputBubbleHeight();
    }

    public float getInputBubbleBottom() {
        return getMeasuredHeight() - maxBottomInset - dp(INPUT_BUBBLE_BOTTOM);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        checkBlurredHeight(true);
        checkDrawableBounds();
        checkViewsPositions();
        checkInAppKeyboardChild();
    }

    /* Render */

    private final Rect tmpRect = new Rect();
    private final RectF tmpRectF = new RectF();

    private void ensureSidePillDrawables() {
        if (blurredBackgroundDrawable == null || blurredBackgroundDrawable.getSource() == null) {
            return;
        }
        boolean created = false;
        if (leftPillDrawable == null) {
            final BlurredBackgroundProvider provider = BlurredBackgroundProviderImpl.bottomPanelChatActivity(pillResourcesProvider);
            leftPillDrawable = blurredBackgroundDrawable.createLinkedCopy();
            leftPillDrawable.setLiquidGlassEffectAllowed();
            leftPillDrawable.setColorProvider(provider);
            leftPillDrawable.setPadding(dp(7));
            leftPillDrawable.setRadius(dp(20));
            leftPillDrawable.setGlassLabRole(PearlV4.CONTROL, pillResourcesProvider);
            leftPillDrawable.setOutset(blurredBackgroundDrawable.getOutsetX(), blurredBackgroundDrawable.getOutsetY());
            leftPillDrawable.setAlpha(blurredBackgroundDrawable.getAlpha());
            created = true;
        }
        if (rightPillDrawable == null) {
            final BlurredBackgroundProvider provider = BlurredBackgroundProviderImpl.bottomPanelChatActivity(pillResourcesProvider);
            rightPillDrawable = blurredBackgroundDrawable.createLinkedCopy();
            rightPillDrawable.setLiquidGlassEffectAllowed();
            rightPillDrawable.setColorProvider(provider);
            rightPillDrawable.setPadding(dp(7));
            rightPillDrawable.setRadius(dp(20));
            rightPillDrawable.setGlassLabRole(PearlV4.CONTROL, pillResourcesProvider);
            rightPillDrawable.setOutset(blurredBackgroundDrawable.getOutsetX(), blurredBackgroundDrawable.getOutsetY());
            rightPillDrawable.setAlpha(blurredBackgroundDrawable.getAlpha());
            created = true;
        }
        if (!centerPillGlassConfigured || created) {
            centerPillGlassConfigured = true;
            blurredBackgroundDrawable.setLiquidGlassEffectAllowed();
            blurredBackgroundDrawable.setColorProvider(BlurredBackgroundProviderImpl.bottomPanelChatActivity(pillResourcesProvider));
            blurredBackgroundDrawable.setRadius(dp(20));
            blurredBackgroundDrawable.setGlassLabRole(PearlV4.FIELD, pillResourcesProvider);
            blurredBackgroundDrawable.setLinkedDrawables(leftPillDrawable, rightPillDrawable);
        }
    }
    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (underKeyboardBackgroundDrawable != null) {
            final int ukTop = getMeasuredHeight() - (int) imeBottomInset;
            final int ukRight = getMeasuredWidth();
            final int ukBottom = Math.max(getMeasuredHeight(), ukTop + dp(INPUT_KEYBOARD_RADIUS * 2));
            final Rect curBounds = underKeyboardBackgroundDrawable.getBounds();
            if (curBounds.left != 0 || curBounds.top != ukTop || curBounds.right != ukRight || curBounds.bottom != ukBottom) {
                underKeyboardBackgroundDrawable.setBounds(0, ukTop, ukRight, ukBottom);
            }
        }

        final int blurTop = getMeasuredHeight() - currentBlurredHeight;

        if (drawInputBackground && blurredBackgroundDrawable != null) {
            final boolean canSplitThreePills = splitIntoThreePills
                    && (threePillsSourceView == null
                        || (threePillsSourceView.getVisibility() == VISIBLE && threePillsSourceView.getAlpha() > 0.05f));
            final int pad = dp(7);
            final boolean narrowScreen = getMeasuredWidth() > 0 && getMeasuredWidth() < dp(365);
            final int extraInset = canSplitThreePills ? dp(narrowScreen ? 10 : 19) : 0;
            final int visL = Math.round(inputBubbleOffsetLeft) + pad + extraInset;
            final int visR = getMeasuredWidth() - Math.round(inputBubbleOffsetRight) - pad - extraInset;
            final int visB = blurTop + (int) bubbleInputTranlationY + inputBubbleHeightRound - dp(2);
            final int pillSize = dp(40);
            final int compactHeight = Math.max(pillSize, inputBubbleHeightRound - dp(6));
            final int visT = visB - compactHeight;
            final int gap = dp(6);

            if (canSplitThreePills && (visR - visL) >= dp(160) && inputBubbleHeightRound >= dp(36)) {
                ensureSidePillDrawables();
                final float ox = blurredBackgroundDrawable.getSourceOffsetX();
                final float oy = blurredBackgroundDrawable.getSourceOffsetY();
                final int alpha = blurredBackgroundDrawable.getAlpha();
                final boolean boundsChanged = visL != lastVisL || visT != lastVisT || visR != lastVisR || visB != lastVisB;

                // Left circular attach pill (40dp compact, independent RenderNode)
                if (leftPillDrawable != null) {
                    leftPillDrawable.setSourceOffset(ox, oy);
                    leftPillDrawable.setAlpha(alpha);
                    if (boundsChanged) {
                    tmpRect.set(visL, visB - pillSize, visL + pillSize, visB);
                    tmpRect.inset(-pad, -pad);
                    leftPillDrawable.setBounds(tmpRect);
                    }
                    leftPillDrawable.draw(canvas);
                }

                // Center text input pill (40dp compact height, grows upward on multiline)
                if (boundsChanged) {
                    tmpRect.set(visL + pillSize + gap, visT, visR - pillSize - gap, visB);
                    tmpRect.inset(-pad, -pad);
                    blurredBackgroundDrawable.setBounds(tmpRect);
                }
                if (rightPillDrawable != null) {
                    rightPillDrawable.setSourceOffset(ox, oy);
                    if (boundsChanged) {
                        tmpRect.set(visR - pillSize, visB - pillSize, visR, visB);
                        tmpRect.inset(-pad, -pad);
                        rightPillDrawable.setBounds(tmpRect);
                    }
                }

                if (sendLiquidBlend > 0.001f) {
                    final float blend = sendLiquidBlend;
                    final int bgAlpha = Math.round(alpha * (1f - blend));
                    if (bgAlpha > 0) {
                        blurredBackgroundDrawable.setAlpha(bgAlpha);
                        blurredBackgroundDrawable.draw(canvas);
                        blurredBackgroundDrawable.setAlpha(alpha);
                        if (rightPillDrawable != null) {
                            rightPillDrawable.setAlpha(bgAlpha);
                            rightPillDrawable.draw(canvas);
                            rightPillDrawable.setAlpha(alpha);
                        }
                    } else if (rightPillDrawable != null) {
                        rightPillDrawable.setAlpha(alpha);
                    }

                    final float baseR = pillSize * 0.5f;
                    final float pillLeft = visL + pillSize + gap;
                    final float pillRightIdle = visR - pillSize - gap;
                    final float pillRightFused = visR;
                    final float pillRight = pillRightIdle
                            + (pillRightFused - pillRightIdle) * sendLiquidPulse
                            - dp(3.2f) * sendLiquidSettleBounce;
                    sendLiquidPillRect.set(pillLeft, visT, Math.max(pillLeft + pillSize, pillRight), visB);

                    // Viscous bridge bell curve: 0 at idle & 0 at full flush crest (zero bulge),
                    // peaking generously during both fusion kiss and viscous droplet pinch-off.
                    final float bridgeBell = (float) Math.sin(Math.PI * sendLiquidPulse);
                    final float kMeta = dp(20f) * (float) Math.pow(Math.max(0f, bridgeBell), 0.82);

                    // Right circle pulls magnetically into the bridge, cushions gently outward on detach
                    final float rightBaseCx = visR - baseR;
                    final float circleCx = rightBaseCx
                            - dp(4.2f) * bridgeBell
                            + dp(2.8f) * sendLiquidSettleBounce;
                    final float circleCy = visB - baseR;
                    final float circleR = Math.max(1f, baseR - dp(0.8f) * sendLiquidPulse);

                    final boolean night = pillResourcesProvider != null
                            ? pillResourcesProvider.isDark()
                            : Theme.isCurrentThemeDark();
                    PearlV4.SHARED.drawLiquidSendBridge(
                            canvas, sendLiquidPillRect, dp(20),
                            circleCx, circleCy, circleR,
                            kMeta, night, (alpha / 255f) * blend
                    );
                } else {
                    blurredBackgroundDrawable.draw(canvas);
                    if (rightPillDrawable != null) {
                        rightPillDrawable.setAlpha(alpha);
                        rightPillDrawable.draw(canvas);
                    }
                }
                if (boundsChanged) {
                    lastVisL = visL; lastVisT = visT; lastVisR = visR; lastVisB = visB;
                    // Cover all three pills in a single GlassEngine capture rect so outer circular pills never clip
                    blurredBackgroundDrawable.setReservedBounds(visL, Math.min(visT, visB - pillSize), visR, visB);
                }
            } else {
                if (sendLiquidRunning || sendLiquidBlend > 0.001f) {
                    cancelSendLiquidPulse();
                }
                if (centerPillGlassConfigured) {
                    centerPillGlassConfigured = false;
                    lastVisL = -1;
                    blurredBackgroundDrawable.clearReservedBounds();
                    blurredBackgroundDrawable.setLinkedDrawables((BlurredBackgroundDrawable[]) null);
                    blurredBackgroundDrawable.setRadius(dp(INPUT_BUBBLE_RADIUS));
                }
                blurredBackgroundDrawable.setGlassLabRole(PearlV4.CONTROL, pillResourcesProvider);
                tmpRect.set(
                    Math.round(inputBubbleOffsetLeft),
                    0,
                    getMeasuredWidth() - Math.round(inputBubbleOffsetRight),
                    inputBubbleHeightRound
                );
                tmpRect.inset(0, -pad);
                tmpRect.offset(0, blurTop + (int) bubbleInputTranlationY);
                if (!blurredBackgroundDrawable.getBounds().equals(tmpRect)) {
                    blurredBackgroundDrawable.setBounds(tmpRect);
                }
                if (lagramChannelSearchActive && getMeasuredWidth() > dp(140) && inputBubbleHeightRound >= dp(36)) {
                    drawLagramChannelSearchLiquid(canvas, blurTop + (int) bubbleInputTranlationY, inputBubbleHeightRound);
                } else {
                    blurredBackgroundDrawable.draw(canvas);
                }
            }
            if (dictationDrawer != null) { // [DICTATION] glow above the island's glass, under its content
                dictationDrawer.draw(canvas, blurredBackgroundDrawable.getPaddedBounds());
            }
            if (voiceRimDrawer != null) { // [VOICE-RIM-WAVES] the same slot: above the glass, under the content
                voiceRimDrawer.draw(canvas, blurredBackgroundDrawable.getPaddedBounds());
            }
            if (aiGlowDrawer != null) { // [AI-ALWAYS]
                aiGlowDrawer.draw(canvas, blurredBackgroundDrawable.getPaddedBounds());
            }
        }
        if (needDrawInAppKeyboard) {
            underKeyboardBackgroundDrawable.draw(canvas);
        }

        super.dispatchDraw(canvas);
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        final boolean needClip = child == inAppKeyboardBubbleContainer;
        if (needClip) {
            canvas.save();
            canvas.clipPath(underKeyboardBackgroundDrawable.getPath());
        }

        final boolean result = super.drawChild(canvas, child, drawingTime);
        if (needClip) {
            canvas.restore();
        }

        return result;
    }





    private BlurredBackgroundWithFadeDrawable backgroundWithFadeDrawable;

    public void setBackgroundWithFadeDrawable(BlurredBackgroundWithFadeDrawable backgroundWithFadeDrawable) {
        this.backgroundWithFadeDrawable = backgroundWithFadeDrawable;
    }

    private float blurredBottomHeight;
    public void setBlurredBottomHeight(float height) {
        if (blurredBottomHeight != height) {
            blurredBottomHeight = height;
            checkDrawableBounds();
        }
    }

    private float bubbleInputTranlationY;
    public void setInputBubbleTranslationY(float translationY) {
        if (this.bubbleInputTranlationY == translationY) {
            return;
        }
        this.bubbleInputTranlationY = translationY;
        invalidate();
    }

    private int inputBubbleBaseAlpha = 255;
    private float inputBubbleExtraAlpha = 1f;

    /** Extra multiplier for the input island (New Voice preview splits it into separate islands). */
    public void setInputBubbleExtraAlpha(float extraAlpha) {
        if (inputBubbleExtraAlpha != extraAlpha) {
            inputBubbleExtraAlpha = extraAlpha;
            final int effectiveAlpha = (int) (inputBubbleBaseAlpha * inputBubbleExtraAlpha);
            if (blurredBackgroundDrawable != null) {
                blurredBackgroundDrawable.setAlpha(effectiveAlpha);
            }
            if (leftPillDrawable != null) {
                leftPillDrawable.setAlpha(effectiveAlpha);
            }
            if (rightPillDrawable != null) {
                rightPillDrawable.setAlpha(effectiveAlpha);
            }
            invalidate();
        }
    }

    public void setInputBubbleAlpha(int alpha) {
        inputBubbleBaseAlpha = alpha;
        final int effectiveAlpha = (int) (alpha * inputBubbleExtraAlpha);
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.setAlpha(effectiveAlpha);
        }
        if (leftPillDrawable != null) {
            leftPillDrawable.setAlpha(effectiveAlpha);
        }
        if (rightPillDrawable != null) {
            rightPillDrawable.setAlpha(effectiveAlpha);
        }
    }

    private void checkDrawableBounds() {
        if (backgroundWithFadeDrawable == null) {
            return;
        }

        final int oldBound = backgroundWithFadeDrawable.getBounds().top;
        final int newBound = getMeasuredHeight() - Math.round(blurredBottomHeight);

        if (oldBound != newBound) {
            backgroundWithFadeDrawable.setBounds(0, newBound, getMeasuredWidth(), getMeasuredHeight());
            fadeView.invalidate(0, Math.max(0, Math.min(oldBound, newBound)), getMeasuredWidth(), getMeasuredHeight());
            invalidate(0, Math.max(0, Math.min(oldBound, newBound)), getMeasuredWidth(), getMeasuredHeight());
        }
    }


    private boolean captured;

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        final int action = event.getAction();

        if (action == MotionEvent.ACTION_DOWN) {
            final int x = (int) event.getX();
            final int y = (int) event.getY();

            captured = blurredBackgroundDrawable != null && blurredBackgroundDrawable.getAlpha() == 255 && (
                    blurredBackgroundDrawable.getBounds().contains(x, y)
                    || (centerPillGlassConfigured && leftPillDrawable != null && leftPillDrawable.getBounds().contains(x, y))
                    || (centerPillGlassConfigured && rightPillDrawable != null && rightPillDrawable.getBounds().contains(x, y))
                )
                || underKeyboardBackgroundDrawable != null && underKeyboardBackgroundDrawable.getBounds().contains(x, y);

        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            captured = false;
        }

        return captured;
    }

    // Autonomous AGSL liquid fusion for Channel Bottom Bar ([Search] + [Center Pill] + [Mute] <-> [Wide Search Bar])
    private final org.telegram.ui.ActionBar.LagramPopupSpring.ProgressDriver lagramChannelSearchSpring =
            new org.telegram.ui.ActionBar.LagramPopupSpring.ProgressDriver();
    private final org.telegram.ui.ActionBar.LagramLiquidSearchSurface lagramChannelSearchSurface =
            new org.telegram.ui.ActionBar.LagramLiquidSearchSurface();
    private boolean lagramChannelSearchActive;
    private float lagramChannelSearchRaw;
    private float lagramChannelStartLeftInset;
    private float lagramChannelStartRightInset;
    @Nullable private View lagramChannelSearchContentView;
    @Nullable private View lagramChannelButtonsView;

    public void triggerLagramChannelSearchMorph(boolean opening, @Nullable View channelButtonsView, @Nullable View searchContentView) {
        if (!isAttachedToWindow() || getMeasuredWidth() <= dp(140)) {
            cancelChannelSearchLiquidMorph();
            return;
        }
        if (opening) {
            lagramChannelStartLeftInset = Math.max(dp(44), inputBubbleOffsetLeft);
            lagramChannelStartRightInset = Math.max(dp(44), inputBubbleOffsetRight);
        } else if (lagramChannelStartLeftInset <= 0f && lagramChannelStartRightInset <= 0f) {
            lagramChannelStartLeftInset = dp(48);
            lagramChannelStartRightInset = dp(48);
        }
        lagramChannelButtonsView = channelButtonsView;
        lagramChannelSearchContentView = searchContentView;
        lagramChannelSearchActive = true;
        final float startP = opening ? 0f : 1f;
        final float target = opening ? 1f : 0f;
        lagramChannelSearchRaw = startP;
        lagramChannelSearchSpring.setValue(startP);
        applyLagramChannelSearchContentAlpha(startP);
        invalidate();
        lagramChannelSearchSpring.animateTo(target, opening, progress -> {
            lagramChannelSearchRaw = progress;
            applyLagramChannelSearchContentAlpha(progress);
            invalidate();
        }, () -> {
            lagramChannelSearchRaw = target;
            lagramChannelSearchActive = false;
            restoreLagramChannelSearchViews();
            invalidate();
        });
    }

    public void cancelChannelSearchLiquidMorph() {
        lagramChannelSearchSpring.cancel();
        lagramChannelSearchActive = false;
        lagramChannelSearchRaw = 0f;
        restoreLagramChannelSearchViews();
    }

    private void applyLagramChannelSearchContentAlpha(float raw) {
        final float pc = Math.max(0f, Math.min(1f, raw));
        if (lagramChannelSearchContentView != null) {
            final float sAlpha = Math.max(0f, Math.min(1f, (pc - 0.30f) / 0.50f));
            lagramChannelSearchContentView.setAlpha(sAlpha);
        }
        if (lagramChannelButtonsView != null && lagramChannelButtonsView.getVisibility() == VISIBLE) {
            final float cAlpha = 1f - Math.min(1f, pc / 0.35f);
            lagramChannelButtonsView.setAlpha(cAlpha);
        }
    }

    private void restoreLagramChannelSearchViews() {
        if (lagramChannelSearchContentView != null) {
            lagramChannelSearchContentView.setAlpha(1f);
            lagramChannelSearchContentView = null;
        }
        if (lagramChannelButtonsView != null) {
            lagramChannelButtonsView.setAlpha(1f);
            lagramChannelButtonsView = null;
        }
    }

    private void drawLagramChannelSearchLiquid(@NonNull Canvas canvas, float topY, float heightPx) {
        final float pc = Math.max(0f, Math.min(1f, lagramChannelSearchRaw));
        final float w = getMeasuredWidth();
        final float pad = dp(7);
        final float pillH = Math.min(dp(44), Math.max(dp(40), heightPx - dp(4)));
        final float hy = pillH * 0.5f;
        final float cy = topY + heightPx * 0.5f;

        final float startAL = lagramChannelStartLeftInset + dp(1);
        final float startAR = w - lagramChannelStartRightInset - dp(1);
        final float endAL = pad;
        final float endAR = w - pad;

        final float pExpand = (float) Math.pow(pc, 0.80);
        final float curL = startAL + (endAL - startAL) * pExpand;
        final float curR = startAR + (endAR - startAR) * pExpand;
        final float aCx = (curL + curR) * 0.5f;
        final float aHx = Math.max(hy, (curR - curL) * 0.5f);

        final boolean hasC = lagramChannelStartLeftInset >= dp(28);
        final float cStartCx = pad + hy;
        final float cCx = cStartCx + dp(14) * pc;
        final float cR = hy * (1f - 0.50f * pc);

        final boolean hasB = lagramChannelStartRightInset >= dp(28);
        final float bStartCx = w - pad - hy;
        final float bCx = bStartCx - dp(14) * pc;
        final float bR = hy * (1f - 0.50f * pc);

        final float neckEnv = (float) Math.sin(pc * Math.PI);
        final float liquidK = dp(org.telegram.ui.ActionBar.LagramLiquidSearchSurface.LIQUID_K_DP);
        final float kAB = hasB ? liquidK * 1.45f * neckEnv : 0f;
        final float kAC = hasC ? liquidK * 1.45f * neckEnv : 0f;
        final boolean isNight = pillResourcesProvider != null ? pillResourcesProvider.isDark() : Theme.isCurrentThemeDark();

        lagramChannelSearchSurface.draw(
                canvas, (int) w,
                aCx, cy, aHx, hy,
                hasB ? bCx : 0f, cy, hasB ? bR : 0f, hasB ? bR : 0f,
                hasC ? cCx : 0f, cy, hasC ? cR : 0f, hasC ? cR : 0f,
                kAB, kAC, hasC, isNight
        );
    }
}
