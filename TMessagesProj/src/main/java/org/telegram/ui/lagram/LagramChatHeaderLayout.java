package org.telegram.ui.lagram;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import org.telegram.messenger.AndroidUtilities;
import java.util.IdentityHashMap;

/** Layout-only adaptation: native click handlers and asynchronous menu visibility stay intact. */
public final class LagramChatHeaderLayout {
    public static final int COMPACT_MENU_WIDTH_DP = 44;
    public static final int COMPACT_MENU_WITH_CALL_WIDTH_DP = 82;
    public static final int SEPARATED_AVATAR_SIZE_DP = 38;
    public static final int SEPARATED_AVATAR_WITH_CALL_SIZE_DP = 34;

    private LagramChatHeaderLayout() {}

    public static final int CALL = 1, VIDEO = 2, SEARCH = 4;
    public static final int FIRST_SHORTCUT_ID = -8137;

    // Reserve space for the back counter, title, avatar and overflow menu.
    public static int shortcuts(int widthDp, boolean integrated, int requested, int priority) {
        int available = widthDp - (integrated ? 190 : 236);
        int capacity = Math.max(1, Math.min(3, available / (integrated ? 38 : 48)));
        int visible = Integer.bitCount(priority) == 1 ? requested & priority & (CALL | VIDEO | SEARCH) : 0;
        for (int bit = CALL; bit <= SEARCH && Integer.bitCount(visible) < capacity; bit <<= 1) {
            visible |= requested & bit;
        }
        return visible;
    }

    private static boolean shortcut(View child, View primary) {
        if (child.getVisibility() != View.VISIBLE) return false;
        if (child == primary) return true;
        if (!(child.getTag() instanceof Integer)) return false;
        int id = (Integer) child.getTag();
        return id <= FIRST_SHORTCUT_ID && id >= FIRST_SHORTCUT_ID - 2;
    }

    public static int compactWidth(ViewGroup menu, View primary) {
        int count = 0;
        for (int i = 0; i < menu.getChildCount(); i++) {
            if (shortcut(menu.getChildAt(i), primary)) count++;
        }
        return COMPACT_MENU_WIDTH_DP + 38 * count;
    }

    public static final class AvatarPlacement {
        private ViewGroup.LayoutParams originalParams;
        private int originalIndex, originalAccessibility;
        private boolean originalClickable, moved;

        public void apply(View avatar, ViewGroup home, FrameLayout menu, boolean enabled) {
            apply(avatar, home, menu, enabled, SEPARATED_AVATAR_SIZE_DP);
        }

        public void apply(View avatar, ViewGroup home, FrameLayout menu, boolean enabled, int avatarSizeDp) {
            final int sizePx = AndroidUtilities.dp(avatarSizeDp);
            if (moved == enabled) {
                if (enabled) {
                    ViewGroup.LayoutParams lp = avatar.getLayoutParams();
                    if (lp != null && (lp.width != sizePx || lp.height != sizePx)) {
                        lp.width = sizePx;
                        lp.height = sizePx;
                        avatar.setLayoutParams(lp);
                    }
                }
                return;
            }
            if (enabled) {
                originalParams = avatar.getLayoutParams();
                originalIndex = home.indexOfChild(avatar);
                originalClickable = avatar.isClickable();
                originalAccessibility = avatar.getImportantForAccessibility();
                home.removeView(avatar);
                avatar.setClickable(false);
                avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                menu.addView(avatar, new FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER));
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
            updateAccessibility(menu, peerItem, null, compact);
        }

        public void updateAccessibility(ViewGroup menu, View peerItem, View quickCallItem, boolean compact) {
            if (!compact && accessibility.isEmpty()) {
                return;
            }
            final boolean keepCall = quickCallItem != null && quickCallItem.getVisibility() == View.VISIBLE;
            for (int i = 0; i < menu.getChildCount(); i++) {
                View child = menu.getChildAt(i);
                final boolean visibleInCompact = child == peerItem || (keepCall && shortcut(child, quickCallItem));
                if (compact && !visibleInCompact) {
                    if (!accessibility.containsKey(child)) accessibility.put(child, child.getImportantForAccessibility());
                    if (child.getImportantForAccessibility() != View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS) {
                        child.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                    }
                } else {
                    Integer original = accessibility.remove(child);
                    if (original != null && child.getImportantForAccessibility() != original) {
                        child.setImportantForAccessibility(original);
                    }
                }
            }
        }
    }

    public static void measureCompactMenu(ViewGroup menu, View peerItem, int height) {
        measureCompactMenu(menu, peerItem, null, height);
    }

    public static void measureCompactMenu(ViewGroup menu, View peerItem, View quickCallItem, int height) {
        final boolean hasCall = quickCallItem != null && quickCallItem.getVisibility() == View.VISIBLE;
        for (int i = 0; i < menu.getChildCount(); i++) {
            View child = menu.getChildAt(i);
            final int w;
            final int h;
            if (hasCall && shortcut(child, quickCallItem)) {
                w = AndroidUtilities.dp(38);
                h = height;
            } else if (child == peerItem) {
                w = AndroidUtilities.dp(hasCall ? 42 : COMPACT_MENU_WIDTH_DP);
                h = height;
            } else {
                w = 0;
                h = 0;
            }
            child.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            );
        }
    }

    public static void layoutCompactMenu(ViewGroup menu, View peerItem, int height) {
        layoutCompactMenu(menu, peerItem, null, height);
    }

    public static void layoutCompactMenu(ViewGroup menu, View peerItem, View quickCallItem, int height) {
        final boolean hasCall = quickCallItem != null && quickCallItem.getVisibility() == View.VISIBLE;
        int x = AndroidUtilities.dp(2);
        for (int i = 0; i < menu.getChildCount(); i++) {
            View child = menu.getChildAt(i);
            if (hasCall) {
                if (shortcut(child, quickCallItem)) {
                    child.layout(x, 0, x + AndroidUtilities.dp(38), height);
                    x += AndroidUtilities.dp(38);
                } else if (child == peerItem) {
                    child.layout(x, 0, x + AndroidUtilities.dp(42), height);
                } else {
                    child.layout(0, 0, 0, 0);
                }
            } else {
                if (child == peerItem) child.layout(0, 0, AndroidUtilities.dp(44), height);
                else child.layout(0, 0, 0, 0);
            }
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
     * Full horizontal space between the left back pill (including unread badge) and the right
     * avatar/menu, so long contact names or typing/sending status labels can expand into open
     * right-side space without colliding with either side.
     */
    public static int maxAvailablePillWidth(int barWidth, int leftInset, int rightInset) {
        return Math.max(0, barWidth - leftInset - rightInset);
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
