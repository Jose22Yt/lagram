package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;

/**
 * Reusable autonomous AGSL PearlV4 liquid fusion morph controller for Lagram popup menus
 * (3-dot menus, option cards, back-history, notifications, mentions, translate, and share menus).
 *
 * Architecture:
 * - Zero-boxing VSYNC spring (LagramPopupSpring.ProgressDriver, 320/0.92 open, 480/0.96 close).
 * - Single-pass AGSL RuntimeShader metaball smin bridge (LagramLiquidSearchSurface) on API 33+,
 *   with automatic smooth Canvas fallback on Android < 13 or thermal throttle.
 * - Optional ComboCardDrawable upgrade for legacy 9-patch popups (preserves BlurredBackgroundDrawable).
 * - Automatic top-down / bottom-up and left / right anchor alignment via getLocationOnScreen.
 * - Transient overlay removed immediately on settle (0.0 ms GPU cost at rest) and cleaned up on detach.
 */
public final class LagramLiquidPopupMorph {

    private LagramLiquidPopupMorph() {}

    /**
     * Attaches autonomous AGSL liquid fusion to an already-shown ActionBarPopupWindow
     * (e.g. after showAtLocation or showAsDropDown).
     *
     * @param explicitHost      Optional FrameLayout host (e.g. fragmentView); falls back to window content root.
     * @param anchorView        The button/pill the menu emerges from.
     * @param popupWindow       The already-shown ActionBarPopupWindow.
     * @param cardView          The popup card view (typically ActionBarPopupWindowLayout).
     * @param resourcesProvider Optional theme provider for light/dark detection.
     * @param cardCornerRadius  Card corner radius in px (pass <= 0 for default dp(20)).
     * @param applyLiquidCardBg True to upgrade legacy 9-patch background to ComboCardDrawable on API 33+.
     * @return true if liquid morph was attached (caller should NOT call popupWindow.startAnimation()).
     */
    public static boolean attachToShownPopup(
            @Nullable View explicitHost,
            @Nullable View anchorView,
            @Nullable ActionBarPopupWindow popupWindow,
            @Nullable View cardView,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            float cardCornerRadius,
            boolean applyLiquidCardBg
    ) {
        if (anchorView == null || popupWindow == null || cardView == null || !anchorView.isAttachedToWindow()) {
            return false;
        }
        final ViewGroup hostGroup = resolveHostGroup(explicitHost, anchorView);
        if (hostGroup == null || !hostGroup.isAttachedToWindow()) {
            return false;
        }

        final float cardRad = cardCornerRadius > 0f ? cardCornerRadius : dp(20);
        final int subBgColor = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider);
        final boolean isDarkCard = AndroidUtilities.computePerceivedBrightness(subBgColor) < 0.721f;

        // Disable legacy XML / animator popup animations; we drive open & close via VSYNC spring.
        popupWindow.setAnimationStyle(0);
        popupWindow.setAnimationEnabled(false);

        // Hide card before first frame so there is zero Frame-0 flash before OnPreDraw runs.
        cardView.setAlpha(0f);

        final ViewTreeObserver vto = cardView.getViewTreeObserver();
        final boolean[] started = new boolean[]{false};
        final ViewTreeObserver.OnPreDrawListener preDrawListener = new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (cardView.getViewTreeObserver().isAlive()) {
                    cardView.getViewTreeObserver().removeOnPreDrawListener(this);
                }
                if (started[0]) {
                    return true;
                }
                started[0] = true;
                if (!cardView.isAttachedToWindow() || !hostGroup.isAttachedToWindow() || !anchorView.isAttachedToWindow()
                        || cardView.getWidth() <= 0 || cardView.getHeight() <= 0) {
                    cardView.setAlpha(1f);
                    return true;
                }
                startMorph(hostGroup, anchorView, popupWindow, cardView, cardRad, isDarkCard, applyLiquidCardBg);
                return true;
            }
        };
        vto.addOnPreDrawListener(preDrawListener);

        // Fallback safety: if card detaches before OnPreDraw ever fires, remove listener and restore alpha.
        cardView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {}

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.removeOnAttachStateChangeListener(this);
                if (!started[0]) {
                    started[0] = true;
                    if (v.getViewTreeObserver().isAlive()) {
                        v.getViewTreeObserver().removeOnPreDrawListener(preDrawListener);
                    }
                    v.setAlpha(1f);
                }
            }
        });
        return true;
    }

    /**
     * Convenience helper that shows {@code popupWindow} at (popupX, popupY) and attaches
     * autonomous AGSL liquid fusion from {@code anchorView}.
     */
    public static boolean showAtLocation(
            @Nullable View explicitHost,
            @Nullable View anchorView,
            @Nullable ActionBarPopupWindow popupWindow,
            @Nullable View cardView,
            @Nullable View parentForShow,
            int gravity,
            int popupX,
            int popupY,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            float cardCornerRadius,
            boolean applyLiquidCardBg
    ) {
        if (popupWindow == null || parentForShow == null) {
            return false;
        }
        final boolean canMorph = anchorView != null && cardView != null
                && anchorView.isAttachedToWindow()
                && resolveHostGroup(explicitHost, anchorView) != null;
        if (canMorph) {
            popupWindow.setAnimationStyle(0);
            popupWindow.setAnimationEnabled(false);
        }
        popupWindow.showAtLocation(parentForShow, gravity, popupX, popupY);
        if (canMorph) {
            return attachToShownPopup(explicitHost, anchorView, popupWindow, cardView, resourcesProvider, cardCornerRadius, applyLiquidCardBg);
        }
        return false;
    }

    @Nullable
    private static ViewGroup resolveHostGroup(@Nullable View explicitHost, @NonNull View anchorView) {
        if (explicitHost instanceof FrameLayout && explicitHost.isAttachedToWindow()) {
            return (ViewGroup) explicitHost;
        }
        final View root = anchorView.getRootView();
        if (root != null) {
            final View content = root.findViewById(android.R.id.content);
            if (content instanceof ViewGroup && content.isAttachedToWindow()) {
                return (ViewGroup) content;
            }
            if (root instanceof FrameLayout && root.isAttachedToWindow()) {
                return (ViewGroup) root;
            }
        }
        if (explicitHost instanceof ViewGroup && explicitHost.isAttachedToWindow()) {
            return (ViewGroup) explicitHost;
        }
        return null;
    }

    @Nullable
    private static Drawable resolveActiveBackground(@NonNull View cardView) {
        if (cardView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout) {
            final Drawable d = ((ActionBarPopupWindow.ActionBarPopupWindowLayout) cardView).backgroundDrawable;
            if (d != null) {
                return d;
            }
        }
        return cardView.getBackground();
    }

    private static void setCardBackgroundAlpha(@NonNull View cardView, int alpha) {
        if (cardView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout) {
            final ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout =
                    (ActionBarPopupWindow.ActionBarPopupWindowLayout) cardView;
            popupLayout.setBackAlpha(alpha);
            if (popupLayout.backgroundDrawable != null) {
                popupLayout.backgroundDrawable.setAlpha(alpha);
            }
        }
        final Drawable viewBg = cardView.getBackground();
        if (viewBg != null) {
            viewBg.setAlpha(alpha);
        }
        cardView.invalidate();
    }

    private static void startMorph(
            @NonNull ViewGroup hostGroup,
            @NonNull View anchorView,
            @NonNull ActionBarPopupWindow popupWindow,
            @NonNull View cardView,
            float cardRad,
            boolean isDarkCard,
            boolean applyLiquidCardBg
    ) {
        final int[] hostScreen = new int[2];
        final int[] hostWin = new int[2];
        final int[] anchorScreen = new int[2];
        final int[] cardScreen = new int[2];
        hostGroup.getLocationOnScreen(hostScreen);
        hostGroup.getLocationInWindow(hostWin);
        anchorView.getLocationOnScreen(anchorScreen);
        cardView.getLocationOnScreen(cardScreen);

        final int lw = cardView.getWidth();
        final int lh = cardView.getHeight();
        final float cardOriginX = cardScreen[0] - hostScreen[0];
        final float cardOriginY = cardScreen[1] - hostScreen[1];

        if (applyLiquidCardBg && LagramLiquidMenuSurface.isDeviceSupported()) {
            final Drawable existingBg = resolveActiveBackground(cardView);
            if (!(existingBg instanceof BlurredBackgroundDrawable)) {
                final float winLeft = hostWin[0] + cardOriginX;
                final float winTop = hostWin[1] + cardOriginY;
                final Drawable liquidCardBg = LagramLiquidMenuSurface.createCardDrawable(
                        hostGroup, winLeft, winTop, isDarkCard, cardRad
                );
                if (liquidCardBg != null) {
                    if (cardView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout) {
                        ((ActionBarPopupWindow.ActionBarPopupWindowLayout) cardView).setBackgroundDrawable(liquidCardBg);
                    } else {
                        cardView.setBackground(liquidCardBg);
                    }
                }
            }
        }

        final Rect bgPad = new Rect();
        final Drawable activeBg = resolveActiveBackground(cardView);
        if (activeBg != null) {
            activeBg.getPadding(bgPad);
        }

        final float anchorW = Math.max(dp(24), anchorView.getWidth());
        final float anchorH = Math.max(dp(24), anchorView.getHeight());
        final float anchorCx = (anchorScreen[0] - hostScreen[0]) + anchorView.getWidth() * 0.5f;
        final float anchorCy = (anchorScreen[1] - hostScreen[1]) + anchorView.getHeight() * 0.5f;
        final float anchorR = Math.max(dp(12), Math.min(dp(22), Math.min(anchorW, anchorH) * 0.44f));

        final float endL = cardOriginX + bgPad.left;
        final float endT = cardOriginY + bgPad.top;
        final float endR = cardOriginX + lw - bgPad.right;
        final float endB = cardOriginY + lh - bgPad.bottom;
        final float endW = Math.max(anchorR * 2f, endR - endL);
        final float endH = Math.max(anchorR * 2f, endB - endT);
        final float endCx = (endL + endR) * 0.5f;
        final float endCy = (endT + endB) * 0.5f;

        final boolean anchorRight = anchorCx >= endCx;
        final boolean fromBottom = endCy < anchorCy;

        final LagramPopupSpring.ProgressDriver liquidSpring = new LagramPopupSpring.ProgressDriver();
        final LagramLiquidSearchSurface liquidSurface = new LagramLiquidSearchSurface();
        final float[] liquidRaw = new float[]{0f};
        final Rect clipRect = new Rect();
        final Runnable[] pendingDismiss = new Runnable[1];
        final float liquidK = dp(LagramLiquidSearchSurface.LIQUID_K_DP);

        final View overlayView = new View(hostGroup.getContext()) {
            @Override
            protected void onDraw(Canvas canvas) {
                final float pmc = Math.max(0f, Math.min(1f, liquidRaw[0]));
                final float pExpand = (float) Math.pow(pmc, 0.85);
                final float pH = (float) Math.pow(pmc, 0.92);
                final float pDir = (float) Math.pow(pmc, 1.20);

                final float curW = anchorR * 2f + (endW - anchorR * 2f) * pExpand;
                final float curH = anchorR * 2f + (endH - anchorR * 2f) * pH;

                final float curL;
                if (anchorRight) {
                    final float startR = anchorCx + anchorR;
                    final float curR = startR + (endR - startR) * pExpand;
                    curL = curR - curW;
                } else {
                    final float startL = anchorCx - anchorR;
                    curL = startL + (endL - startL) * pExpand;
                }

                final float curT;
                if (fromBottom) {
                    final float startB = anchorCy + anchorR;
                    final float curB = startB + (endB - startB) * pDir;
                    curT = curB - curH;
                } else {
                    final float startT = anchorCy - anchorR;
                    curT = startT + (endT - startT) * pDir;
                }

                final float cardCx = curL + curW * 0.5f;
                final float cardCy = curT + curH * 0.5f;
                final float curCorner = anchorR + (cardRad - anchorR) * pmc;
                final float bridgeEnv = (float) Math.sin(pmc * Math.PI);
                final boolean hasCard = pmc > 0.002f;
                final float kCard = hasCard ? liquidK * 1.55f * bridgeEnv : 0f;

                liquidSurface.draw(
                        canvas, getWidth(),
                        anchorCx, anchorCy, anchorR, anchorR,
                        0f, 0f, 0f, 0f,
                        cardCx, cardCy, curW * 0.5f, curH * 0.5f,
                        0f, kCard, curCorner, hasCard, isDarkCard
                );
            }
        };
        overlayView.setClickable(false);
        overlayView.setFocusable(false);
        overlayView.setTranslationZ(dp(14));

        final Runnable removeOverlay = () -> {
            if (overlayView.getParent() instanceof ViewGroup) {
                ((ViewGroup) overlayView.getParent()).removeView(overlayView);
            }
        };

        final LagramPopupSpring.ProgressListener applyFrame = raw -> {
            liquidRaw[0] = raw;
            overlayView.invalidate();
            final float pmc = Math.max(0f, Math.min(1f, raw));
            final float pExpand = (float) Math.pow(pmc, 0.85);
            final float pH = (float) Math.pow(pmc, 0.92);
            final float pDir = (float) Math.pow(pmc, 1.20);

            final float curW = anchorR * 2f + (endW - anchorR * 2f) * pExpand;
            final float curH = anchorR * 2f + (endH - anchorR * 2f) * pH;

            final float curL;
            if (anchorRight) {
                final float startR = anchorCx + anchorR;
                final float curR = startR + (endR - startR) * pExpand;
                curL = curR - curW;
            } else {
                final float startL = anchorCx - anchorR;
                curL = startL + (endL - startL) * pExpand;
            }

            final float curT;
            if (fromBottom) {
                final float startB = anchorCy + anchorR;
                final float curB = startB + (endB - startB) * pDir;
                curT = curB - curH;
            } else {
                final float startT = anchorCy - anchorR;
                curT = startT + (endT - startT) * pDir;
            }

            final int cL = Math.round(curL - cardOriginX);
            final int cT = Math.round(curT - cardOriginY);
            final int cR = Math.round(curL + curW - cardOriginX);
            final int cB = Math.round(curT + curH - cardOriginY);
            clipRect.set(cL, cT, Math.max(cL, cR), Math.max(cT, cB));
            cardView.setClipBounds(clipRect);
            cardView.setAlpha(Math.max(0f, Math.min(1f, (pmc - 0.30f) / 0.50f)));
        };

        cardView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {}

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.removeOnAttachStateChangeListener(this);
                liquidSpring.cancel();
                removeOverlay.run();
                cardView.setClipBounds(null);
                cardView.setAlpha(1f);
                setCardBackgroundAlpha(cardView, 255);
                final Runnable fin = pendingDismiss[0];
                pendingDismiss[0] = null;
                if (fin != null) {
                    fin.run();
                }
            }
        });

        popupWindow.setLiquidMorphCallback(onFinished -> {
            if (!hostGroup.isAttachedToWindow()) {
                liquidSpring.cancel();
                removeOverlay.run();
                cardView.setClipBounds(null);
                cardView.setAlpha(1f);
                setCardBackgroundAlpha(cardView, 255);
                onFinished.run();
                return;
            }
            pendingDismiss[0] = onFinished;
            setCardBackgroundAlpha(cardView, 0);
            if (overlayView.getParent() == null) {
                hostGroup.addView(overlayView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            }
            liquidSpring.setValue(1f);
            applyFrame.onProgress(1f);
            liquidSpring.animateTo(0f, false, applyFrame, () -> {
                removeOverlay.run();
                cardView.setClipBounds(null);
                cardView.setAlpha(1f);
                setCardBackgroundAlpha(cardView, 255);
                final Runnable fin = pendingDismiss[0];
                pendingDismiss[0] = null;
                if (fin != null) {
                    fin.run();
                }
            });
        });

        setCardBackgroundAlpha(cardView, 0);
        hostGroup.addView(overlayView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        liquidSpring.setValue(0f);
        applyFrame.onProgress(0f);
        liquidSpring.animateTo(1f, true, applyFrame, () -> {
            cardView.setClipBounds(null);
            cardView.setAlpha(1f);
            setCardBackgroundAlpha(cardView, 255);
            removeOverlay.run();
        });
    }
}
