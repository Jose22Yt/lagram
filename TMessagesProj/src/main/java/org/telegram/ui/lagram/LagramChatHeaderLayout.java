package org.telegram.ui.lagram;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import org.telegram.messenger.AndroidUtilities;
import java.util.IdentityHashMap;

/** Layout-only adaptation: native click handlers and asynchronous menu visibility stay intact. */
public final class LagramChatHeaderLayout {
    private LagramChatHeaderLayout() {}

    public static final class AvatarPlacement {
        private ViewGroup.LayoutParams originalParams;
        private int originalIndex, originalAccessibility;
        private boolean originalClickable, moved;

        public void apply(View avatar, ViewGroup home, FrameLayout menu, boolean enabled) {
            if (moved == enabled) return;
            if (enabled) {
                originalParams = avatar.getLayoutParams();
                originalIndex = home.indexOfChild(avatar);
                originalClickable = avatar.isClickable();
                originalAccessibility = avatar.getImportantForAccessibility();
                home.removeView(avatar);
                avatar.setClickable(false);
                avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                menu.addView(avatar, new FrameLayout.LayoutParams(AndroidUtilities.dp(42), AndroidUtilities.dp(42), Gravity.CENTER));
            } else {
                if (avatar.getParent() instanceof ViewGroup) ((ViewGroup) avatar.getParent()).removeView(avatar);
                home.addView(avatar, Math.max(0, Math.min(originalIndex, home.getChildCount())), originalParams);
                avatar.setClickable(originalClickable);
                avatar.setImportantForAccessibility(originalAccessibility);
            }
            moved = enabled;
        }
    }

    public static final class MenuPlacement {
        private final IdentityHashMap<View, Integer> accessibility = new IdentityHashMap<>();

        public void updateAccessibility(ViewGroup menu, View peerItem, boolean compact) {
            for (int i = 0; i < menu.getChildCount(); i++) {
                View child = menu.getChildAt(i);
                if (compact && child != peerItem) {
                    if (!accessibility.containsKey(child)) accessibility.put(child, child.getImportantForAccessibility());
                    child.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                } else {
                    Integer original = accessibility.remove(child);
                    if (original != null) child.setImportantForAccessibility(original);
                }
            }
        }
    }

    public static void measureCompactMenu(ViewGroup menu, View peerItem, int height) {
        for (int i = 0; i < menu.getChildCount(); i++) {
            View child = menu.getChildAt(i);
            child.measure(View.MeasureSpec.makeMeasureSpec(child == peerItem ? AndroidUtilities.dp(48) : 0, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(child == peerItem ? height : 0, View.MeasureSpec.EXACTLY));
        }
    }

    public static void layoutCompactMenu(ViewGroup menu, View peerItem, int height) {
        for (int i = 0; i < menu.getChildCount(); i++) {
            View child = menu.getChildAt(i);
            if (child == peerItem) child.layout(AndroidUtilities.dp(5), 0, AndroidUtilities.dp(53), height);
            else child.layout(0, 0, 0, 0);
        }
    }

    /**
     * Maximum width of the center title pill when strictly centered on the bar midpoint without
     * overlapping either the left back pill (including unread counter) or the right avatar/menu.
     */
    public static int maxCenteredPillWidth(int barWidth, int leftInset, int rightInset) {
        final int symmetricSide = Math.max(leftInset, rightInset);
        return Math.max(0, barWidth - symmetricSide * 2);
    }

    /**
     * Computes the left coordinate of the separated chat header center pill so it stays anchored
     * to the horizontal midpoint of the bar regardless of unread badge expansion, while smoothly
     * blending to full available width during search/action mode and never overlapping side buttons.
     */
    public static int centeredPillLeft(int barWidth, int leftInset, int rightInset, int pillWidth, float expandFactor) {
        final int rightBound = barWidth - rightInset;
        final int centeredLeft = (barWidth - pillWidth) / 2;
        final int expandedLeft = (rightBound + leftInset - pillWidth) / 2;
        final int targetLeft = Math.round(centeredLeft + (expandedLeft - centeredLeft) * expandFactor);
        return Math.max(leftInset, Math.min(rightBound - pillWidth, targetLeft));
    }
}
