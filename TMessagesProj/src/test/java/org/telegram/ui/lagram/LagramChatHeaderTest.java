package org.telegram.ui.lagram;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;
import android.widget.FrameLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35, shadows = LagramChatHeaderTest.DisplayBootstrap.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LagramChatHeaderTest {
    @Implements(value = AndroidUtilities.class, isInAndroidSdk = false)
    public static class DisplayBootstrap {
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected static android.graphics.Typeface bold() {
            return android.graphics.Typeface.DEFAULT_BOLD;
        }
    }

    @Test public void badgeUsesNeutralThemeColorsAndRemainsInsideBackPillAtEveryDensity() {
        LagramConfig.ensureLoaded();
        boolean pearl = LagramConfig.pearlV4StyleEnabled;
        boolean material = LagramConfig.materialExpressiveStyleEnabled;
        float previousDensity = AndroidUtilities.density;
        try {
            LagramConfig.pearlV4StyleEnabled = false;
            LagramConfig.materialExpressiveStyleEnabled = false;
            checkBadge(true);
            LagramConfig.pearlV4StyleEnabled = true;
            checkBadge(true);
            LagramConfig.pearlV4StyleEnabled = false;
            LagramConfig.materialExpressiveStyleEnabled = true;
            checkBadge(true);
        } finally {
            LagramConfig.pearlV4StyleEnabled = pearl;
            LagramConfig.materialExpressiveStyleEnabled = material;
            AndroidUtilities.density = previousDensity;
        }
    }

    private void checkBadge(boolean graphite) {
        for (float density : new float[]{1, 1.5f, 2.625f, 3, 4}) {
            AndroidUtilities.density = density;
            for (int count : new int[]{1, 9, 79, 999, Integer.MAX_VALUE}) {
                LagramChatHeaderBadge badge = new LagramChatHeaderBadge();
                badge.setCount(count);
                int width = AndroidUtilities.dp(58) + badge.getExtraWidth();
                for (boolean dark : new boolean[]{false, true}) {
                    Bitmap bitmap = Bitmap.createBitmap(width, AndroidUtilities.dp(56), Bitmap.Config.ARGB_8888);
                    badge.draw(new Canvas(bitmap), AndroidUtilities.dpf2(28), dark, 1);
                    // Sample inside the badge, away from the glyphs and antialiased corners.
                    int pixel = bitmap.getPixel(AndroidUtilities.dp(40), AndroidUtilities.dp(20));
                    int expectedLight = 0xFF2481CC;
                    try {
                        if (org.telegram.ui.ActionBar.Theme.getCurrentTheme() != null) {
                            int c = org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_chats_unreadCounter);
                            if ((c & 0x00FFFFFF) != 0) {
                                expectedLight = c | 0xFF000000;
                            }
                        }
                    } catch (Throwable ignored) {}
                    int expected = graphite ? (dark ? 0xFFF7F7F7 : 0xFF171717)
                            : (dark ? Color.WHITE : expectedLight);
                    assertEquals(expected, pixel);
                    for (int y = 0; y < bitmap.getHeight(); y++) {
                        assertEquals(0, Color.alpha(bitmap.getPixel(width - 1, y)));
                        assertEquals(0, Color.alpha(bitmap.getPixel(AndroidUtilities.dp(30), y)));
                    }
                    bitmap.eraseColor(Color.TRANSPARENT);
                    badge.draw(new Canvas(bitmap), AndroidUtilities.dpf2(28), dark, 0);
                    assertEquals(0, Color.alpha(bitmap.getPixel(AndroidUtilities.dp(40), AndroidUtilities.dp(20))));
                    bitmap.recycle();
                }
            }
        }
    }

    @Test public void noUnreadChatsRemovesBadgeAndRestoresCircleWidth() {
        AndroidUtilities.density = 3;
        LagramChatHeaderBadge badge = new LagramChatHeaderBadge();
        assertEquals(0, badge.getExtraWidth());
        badge.setCount(79);
        assertTrue(badge.getExtraWidth() > 0);
        badge.setCount(-1);
        assertEquals(0, badge.getExtraWidth());
    }

    @Test public void switchingStylesPreservesSameAvatarItsListenerAndOriginalLayout() {
        AndroidUtilities.density = 2;
        FrameLayout home = new FrameLayout(RuntimeEnvironment.getApplication());
        FrameLayout menu = new FrameLayout(home.getContext());
        View avatar = new View(home.getContext());
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(84, 84);
        home.addView(avatar, params);
        final int[] profileClicks = {0};
        avatar.setOnClickListener(v -> profileClicks[0]++);
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        LagramChatHeaderLayout.AvatarPlacement placement = new LagramChatHeaderLayout.AvatarPlacement();
        for (int i = 0; i < 5; i++) {
            placement.apply(avatar, home, menu, true);
            placement.apply(avatar, home, menu, true);
            assertSame(menu, avatar.getParent());
            assertEquals(1, menu.getChildCount());
            assertFalse(avatar.isClickable());
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, avatar.getImportantForAccessibility());
            placement.apply(avatar, home, menu, false);
            assertSame(home, avatar.getParent());
            assertSame(params, avatar.getLayoutParams());
            assertTrue(avatar.isClickable());
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_YES, avatar.getImportantForAccessibility());
            avatar.performClick();
        }
        assertEquals(5, profileClicks[0]);
    }

    @Test public void compactMenuRetainsNativeVisibilityAndClickHandlersAndRestoresAccessibility() {
        AndroidUtilities.density = 2;
        FrameLayout menu = new FrameLayout(RuntimeEnvironment.getApplication());
        View search = new View(menu.getContext()), call = new View(menu.getContext()), more = new View(menu.getContext());
        menu.addView(search); menu.addView(call); menu.addView(more);
        call.setVisibility(View.GONE);
        final int[] menuClicks = {0};
        more.setOnClickListener(v -> menuClicks[0]++);
        LagramChatHeaderLayout.MenuPlacement placement = new LagramChatHeaderLayout.MenuPlacement();
        placement.updateAccessibility(menu, more, true);
        LagramChatHeaderLayout.measureCompactMenu(menu, more, 112);
        LagramChatHeaderLayout.layoutCompactMenu(menu, more, 112);
        assertEquals(88, more.getWidth());
        assertEquals(0, search.getWidth());
        assertEquals(View.VISIBLE, search.getVisibility());
        assertEquals(View.GONE, call.getVisibility());
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, search.getImportantForAccessibility());
        more.performClick();
        assertEquals(1, menuClicks[0]);
        // Simulate native call-availability update while the compact header is active.
        call.setVisibility(View.VISIBLE);
        placement.updateAccessibility(menu, more, false);
        assertEquals(View.VISIBLE, call.getVisibility());
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO, search.getImportantForAccessibility());
    }

    @Test public void separatedHeaderTitlePillExpandsIntoOpenRightSpaceWhenUnreadBadgeIsWide() {
        final int barWidth = 1080;
        final int leftWithWideBadge = 312; // back pill + 377 badge
        final int rightInset = 156;
        final int available = LagramChatHeaderLayout.maxAvailablePillWidth(barWidth, leftWithWideBadge, rightInset);
        assertEquals(barWidth - leftWithWideBadge - rightInset, available);
        assertTrue(available > LagramChatHeaderLayout.maxCenteredPillWidth(barWidth, leftWithWideBadge, rightInset));
        final int wideStatusPill = Math.min(available, 560);
        final int left = LagramChatHeaderLayout.centeredPillLeft(barWidth, leftWithWideBadge, rightInset, wideStatusPill, 0f);
        assertTrue("Must not overlap left back pill", left >= leftWithWideBadge);
        assertTrue("Must not overlap right avatar", left + wideStatusPill <= barWidth - rightInset);
    }

    @Test public void separatedHeaderTitlePillStaysFixedCenteredWhenUnreadCounterAppears() {
        final int barWidth = 1080;
        final int rightInset = 156; // 52dp @ 3x
        final int baseLeftInset = 156;
        final int desiredPillWidth = 480;

        int baseMaxW = LagramChatHeaderLayout.maxCenteredPillWidth(barWidth, baseLeftInset, rightInset);
        int baseWidth = Math.min(baseMaxW, desiredPillWidth);
        int baseLeft = LagramChatHeaderLayout.centeredPillLeft(barWidth, baseLeftInset, rightInset, baseWidth, 0f);
        assertEquals(barWidth / 2, baseLeft + baseWidth / 2);

        for (int badgeExtra : new int[]{60, 96, 132, 168}) {
            int leftWithBadge = baseLeftInset + badgeExtra;
            int maxW = LagramChatHeaderLayout.maxCenteredPillWidth(barWidth, leftWithBadge, rightInset);
            int pillW = Math.min(maxW, desiredPillWidth);
            int left = LagramChatHeaderLayout.centeredPillLeft(barWidth, leftWithBadge, rightInset, pillW, 0f);
            assertEquals("Center must stay locked at bar midpoint", barWidth / 2, left + pillW / 2);
            assertTrue("Must not overlap back pill", left >= leftWithBadge);
            assertTrue("Must not overlap right avatar", left + pillW <= barWidth - rightInset);
        }
    }

    @Test public void compactMenuUnifiedCallAndAvatarCapsuleLayoutsWithoutOverlap() {
        AndroidUtilities.density = 2;
        FrameLayout menu = new FrameLayout(RuntimeEnvironment.getApplication());
        View search = new View(menu.getContext()), call = new View(menu.getContext()), more = new View(menu.getContext());
        menu.addView(search); menu.addView(call); menu.addView(more);
        call.setVisibility(View.VISIBLE);
        LagramChatHeaderLayout.MenuPlacement placement = new LagramChatHeaderLayout.MenuPlacement();
        placement.updateAccessibility(menu, more, call, true);
        LagramChatHeaderLayout.measureCompactMenu(menu, more, call, 112);
        LagramChatHeaderLayout.layoutCompactMenu(menu, more, call, 112);
        assertEquals(76, call.getWidth());
        assertEquals(84, more.getWidth());
        assertEquals(0, search.getWidth());
        assertTrue(call.getRight() <= more.getLeft());
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO, call.getImportantForAccessibility());
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, search.getImportantForAccessibility());
    }

    @Test public void shortcutsRespectWidthAndLastEnabledAction() {
        for (int mask = 1; mask <= 7; mask++) {
            for (int priority : new int[]{1,2,4}) {
                int visible = LagramChatHeaderLayout.shortcuts(320, false, mask, priority);
                assertEquals(1, Integer.bitCount(visible));
                assertEquals(mask & priority, visible & priority);
                assertEquals(visible, visible & mask);
                assertEquals(mask, LagramChatHeaderLayout.shortcuts(430,true,mask,priority));
            }
        }
    }

    @Test public void groupedActionsFitInsideMeasuredMenu() {
        AndroidUtilities.density = 2;
        FrameLayout menu = new FrameLayout(RuntimeEnvironment.getApplication());
        View avatar = new View(menu.getContext());
        for (int k = 0; k < 3; k++) {
            View action = new View(menu.getContext());
            action.setTag(LagramChatHeaderLayout.FIRST_SHORTCUT_ID-k);
            menu.addView(action);
        }
        menu.addView(avatar);
        View primary = menu.getChildAt(0);
        LagramChatHeaderLayout.measureCompactMenu(menu, avatar, primary, 100);
        LagramChatHeaderLayout.layoutCompactMenu(menu, avatar, primary, 100);
        for (int i=1; i<4; i++) assertTrue(menu.getChildAt(i-1).getRight() <= menu.getChildAt(i).getLeft());
        assertTrue(avatar.getRight() <= 2 * LagramChatHeaderLayout.compactWidth(menu,primary));
    }
}
