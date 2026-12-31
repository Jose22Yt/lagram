package org.telegram.ui.lagram.game;

import android.view.View;
import android.webkit.WebView;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 35, qualifiers = "mdpi",
        shadows = {MiniTest.Units.class, MiniTest.Chat.class, MiniTest.Fragment.class})
public class MiniTest {
    private static FrameLayout root;

    @Implements(value = AndroidUtilities.class, isInAndroidSdk = false)
    public static class Units {
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected static int dp(float v) { return (int) v; }
    }

    @Implements(value = BaseFragment.class, isInAndroidSdk = false)
    public static class Fragment {
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected View getFragmentView() { return root; }
        @Implementation protected int getCurrentAccount() { return 0; }
    }

    @Implements(value = ChatActivity.class, isInAndroidSdk = false)
    public static class Chat extends Fragment {
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected long getDialogId() { return 2L; }
    }

    @Test public void singleOwnerAndIdempotentClose() {
        var ctx = RuntimeEnvironment.getApplication();
        root = new FrameLayout(ctx);
        ChatActivity chat = Shadow.newInstanceOf(ChatActivity.class);
        ReflectionHelpers.setField(chat, "fragmentView", root);
        var game = new WebView(ctx);
        var holder = new FrameLayout(ctx);
        holder.addView(game);
        var bridge = new LagramFwGameBridge(ctx, holder, null, 1, "A", 2, "B", "1_2", true, 1);
        var mini = new LagramFwMini(chat, 2, game, bridge);
        assertFalse(mini.matches(3, 0));
        assertFalse(mini.matches(2, 1));
        assertTrue(chat.acceptFwMini(mini));
        assertFalse(chat.acceptFwMini(mini));
        mini.attachGame();
        mini.resumeInChat();
        assertSame(mini, game.getParent());
        assertSame(root, mini.getParent());
        assertEquals(0, holder.getChildCount());
        mini.pauseInChat();
        assertEquals(View.GONE, mini.getVisibility());
        mini.resumeInChat();
        assertSame(game, mini.game);
        assertEquals(1, root.getChildCount());
        mini.close();
        mini.close();
        assertNull(game.getParent());
        assertEquals(0, root.getChildCount());
        assertNull(ReflectionHelpers.getField(chat, "fwMini"));
        root = null;
    }
}
