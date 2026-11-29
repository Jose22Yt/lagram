package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.CubicBezierInterpolator;

/**
 * Opexgram-inspired Scroll Edge Scale animation controller (port of gc/j.java).
 * Smoothly scales and compresses list items near the top and bottom visible scroll edges.
 */
public final class LagramScrollEdgeController {

    private static final float MIN_EDGE_SCALE = 0.90f;
    private static final int EDGE_ZONE_DP = 92;

    private LagramScrollEdgeController() {}

    public static void attach(RecyclerView recyclerView) {
        if (recyclerView == null) {
            return;
        }
        final boolean[] hasPendingResetAnim = new boolean[1];

        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (!LagramConfig.scrollEdgeScale) {
                    return;
                }
                if (dy != 0) {
                    if (hasPendingResetAnim[0]) {
                        cancelActiveResetAnimations(rv);
                        hasPendingResetAnim[0] = false;
                    }
                    applyEdgeScale(rv);
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (!LagramConfig.scrollEdgeScale) {
                    hasPendingResetAnim[0] = false;
                    resetAllChildren(rv);
                    return;
                }
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING && hasPendingResetAnim[0]) {
                    cancelActiveResetAnimations(rv);
                    hasPendingResetAnim[0] = false;
                } else if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    hasPendingResetAnim[0] = animateResetAllChildren(rv);
                }
            }
        });

        recyclerView.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
            @Override
            public void onChildViewAttachedToWindow(@NonNull View view) {
                if (LagramConfig.scrollEdgeScale && recyclerView.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) {
                    int rvHeight = recyclerView.getHeight();
                    if (rvHeight > 0) {
                        int topEdge = recyclerView.getPaddingTop();
                        int bottomEdge = rvHeight - recyclerView.getPaddingBottom();
                        float edgeZone = dp(EDGE_ZONE_DP);
                        if (edgeZone > 0f) {
                            applyChildScale(view, rvHeight * 0.65f, topEdge, bottomEdge, edgeZone);
                            return;
                        }
                    }
                }
                resetChild(view);
            }

            @Override
            public void onChildViewDetachedFromWindow(@NonNull View view) {
                resetChild(view);
            }
        });
    }

    private static void applyEdgeScale(RecyclerView rv) {
        final int rvHeight = rv.getHeight();
        if (rvHeight <= 0) {
            return;
        }
        final float edgeZone = dp(EDGE_ZONE_DP);
        if (edgeZone <= 0f) {
            return;
        }
        final int topEdge = rv.getPaddingTop();
        final int bottomEdge = rvHeight - rv.getPaddingBottom();
        final float maxChildHeight = rvHeight * 0.65f;

        final int count = rv.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = rv.getChildAt(i);
            if (child != null) {
                applyChildScale(child, maxChildHeight, topEdge, bottomEdge, edgeZone);
            }
        }
    }

    private static void applyChildScale(View child, float maxChildHeight, int topEdge, int bottomEdge, float edgeZone) {
        final int childHeight = child.getHeight();
        if (childHeight <= 0) {
            return;
        }
        // Avoid interfering with pinned headers or tall messages larger than 65% of the screen
        if (childHeight > maxChildHeight) {
            resetChild(child);
            return;
        }

        final float childCenterY = (child.getTop() + child.getBottom()) * 0.5f;
        final float distFromTop = childCenterY - topEdge;
        final float distFromBottom = bottomEdge - childCenterY;
        final float minDist = Math.min(distFromTop, distFromBottom);

        if (minDist >= edgeZone) {
            if (child.getScaleX() != 1f || child.getScaleY() != 1f) {
                child.setScaleX(1f);
                child.setScaleY(1f);
            }
            return;
        }

        final float t = Utilities.clamp(minDist / edgeZone, 1f, 0f);
        // Smooth cubic step t*t*(3 - 2*t)
        final float smooth = t * t * (3f - 2f * t);
        final float scale = MIN_EDGE_SCALE + (1f - MIN_EDGE_SCALE) * smooth;

        final float targetPivotX;
        if (child instanceof ChatMessageCell) {
            ChatMessageCell cell = (ChatMessageCell) child;
            boolean isOut = cell.getMessageObject() != null && cell.getMessageObject().isOutOwner();
            targetPivotX = isOut ? child.getWidth() * 0.82f : child.getWidth() * 0.18f;
        } else {
            targetPivotX = child.getWidth() * 0.5f;
        }
        if (Math.abs(child.getPivotX() - targetPivotX) > 1f) {
            child.setPivotX(targetPivotX);
        }

        final float targetPivotY = distFromTop < distFromBottom ? childHeight : 0f;
        if (Math.abs(child.getPivotY() - targetPivotY) > 1f) {
            child.setPivotY(targetPivotY);
        }
        if (Math.abs(child.getScaleX() - scale) > 0.002f) {
            child.setScaleX(scale);
            child.setScaleY(scale);
        }
    }

    private static void cancelActiveResetAnimations(RecyclerView rv) {
        final int count = rv.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = rv.getChildAt(i);
            if (child != null && (child.getScaleX() != 1f || child.getScaleY() != 1f)) {
                child.animate().cancel();
            }
        }
    }

    private static boolean animateResetAllChildren(RecyclerView rv) {
        final int count = rv.getChildCount();
        final long durationMs = LagramConfig.getScrollEdgeResetDurationMs();
        boolean startedAny = false;
        for (int i = 0; i < count; i++) {
            View child = rv.getChildAt(i);
            if (child != null && (Math.abs(child.getScaleX() - 1f) > 0.002f || Math.abs(child.getScaleY() - 1f) > 0.002f)) {
                child.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(durationMs)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                        .start();
                startedAny = true;
            }
        }
        return startedAny;
    }

    private static void resetAllChildren(RecyclerView rv) {
        final int count = rv.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = rv.getChildAt(i);
            if (child != null) {
                resetChild(child);
            }
        }
    }

    private static void resetChild(View child) {
        if (child.getScaleX() != 1f || child.getScaleY() != 1f) {
            child.animate().cancel();
            child.setScaleX(1f);
            child.setScaleY(1f);
        }
    }
}
