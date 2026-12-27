package org.telegram.ui.lagram;

import org.telegram.ui.Components.blur3.drawable.PearlAmbient;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.MainTabsActivity;
import org.telegram.ui.lagram.music.LagramMusicEngine;
import org.telegram.ui.lagram.music.LagramMusicHubView;
import org.telegram.ui.lagram.music.LagramMusicTrack;
import org.telegram.ui.lagram.music.LagramPlaybackState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/**
 * Pestaña principal "Music" en `MainTabsActivity`, impulsada de forma 100 % nativa
 * por `org.telegram.ui.lagram.music.*` con soporte en tiempo real para temas claro/oscuro,
 * acentos dinámicos, Material 3 Expressive y PearlV4.
 */
public class LagramMusicTabFragment extends BaseFragment
        implements MainTabsActivity.TabFragmentDelegate,
        NotificationCenter.NotificationCenterDelegate,
        LagramMusicEngine.StateListener {

    private FrameLayout rootView;
    private LagramMusicHubView hubView;
    private final java.util.LinkedHashMap<String, MessageObject> messageCache = new java.util.LinkedHashMap<String, MessageObject>(160, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, MessageObject> eldest) {
            return size() > 160;
        }
    };
    private final ArrayList<LagramMusicTrack> loadedTracks = new ArrayList<>();
    private final HashSet<String> seenContentKeys = new HashSet<>();

    private boolean loadingChats = false;
    private boolean loadedOnce = false;
    private boolean hasMoreChats = true;
    private int searchReqId = 0;
    private int querySearchReqId = 0;
    private int querySearchGen = 0;
    private int lastOffsetRate = 0;
    private int lastOffsetId = 0;
    private TLRPC.InputPeer lastOffsetPeer = new TLRPC.TL_inputPeerEmpty();
    private int currentBgColor = 0;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        hasOwnBackground = true;
        getNotificationCenter().addObserver(this, NotificationCenter.messagePlayingDidStart);
        getNotificationCenter().addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        getNotificationCenter().addObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        getNotificationCenter().addObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewTheme);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.reloadInterface);
        return true;
    }

    @Override
    public void onFragmentDestroy() {
        if (searchReqId != 0) {
            ConnectionsManager.getInstance(currentAccount).cancelRequest(searchReqId, true);
            searchReqId = 0;
        }
        if (querySearchReqId != 0) {
            ConnectionsManager.getInstance(currentAccount).cancelRequest(querySearchReqId, true);
            querySearchReqId = 0;
        }
        LagramMusicEngine.get().removeListener(this);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingDidStart);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.reloadInterface);
        if (hubView != null) {
            hubView.destroy();
            hubView = null;
        }
        rootView = null;
        super.onFragmentDestroy();
    }

    @Override
    public View createView(Context context) {
        actionBar.setAddToContainer(false);
        rootView = new FrameLayout(context);

        hubView = new LagramMusicHubView(context, new LagramMusicHubView.HostCallbacks() {
            @Override
            public void onPlayTracks(List<LagramMusicTrack> tracks, int startIndex, String sourceLabel) {
                LagramMusicEngine.get().playTracks(context, tracks, startIndex, sourceLabel, messageCache);
            }

            @Override
            public void onOpenFullPlayer(android.view.View source) {
                LagramMusicEngine.get().openPlayer(context, LagramMusicTabFragment.this, source);
            }

            @Override
            public void onRequestRefreshChats() {
                resetAndLoadChatMusic();
            }

            @Override
            public void onRequestLoadMoreChats() {
                if (hasMoreChats && !loadingChats) {
                    loadChatMusicPage(false);
                }
            }

            @Override
            public void onSearchTelegramMusic(String query, LagramMusicHubView.TelegramSearchCallback callback) {
                searchTelegramMusicGlobal(query, callback);
            }
        });

        final int tabsReservePx = AndroidUtilities.dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS);
        hubView.setContentInsets(AndroidUtilities.statusBarHeight, tabsReservePx + AndroidUtilities.navigationBarHeight);

        rootView.setOnApplyWindowInsetsListener((v, insets) -> {
            if (hubView != null) {
                int top;
                int navBottom;
                int imeBottom = 0;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                    top = sys.top;
                    navBottom = sys.bottom;
                    imeBottom = ime.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    int rawBottom = insets.getSystemWindowInsetBottom();
                    if (rawBottom > AndroidUtilities.dp(100)) {
                        imeBottom = rawBottom;
                        navBottom = AndroidUtilities.navigationBarHeight;
                    } else {
                        navBottom = rawBottom;
                    }
                }
                boolean imeOpen = imeBottom > navBottom + AndroidUtilities.dp(48);
                hubView.setContentInsets(top, imeOpen ? imeBottom : (tabsReservePx + navBottom));
            }
            return insets;
        });

        rootView.addView(hubView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        fragmentView = rootView;
        applyCurrentTheme();

        if (!loadedTracks.isEmpty()) {
            hubView.setChatTracks(loadedTracks);
        }
        LagramMusicEngine.get().addListener(this);
        if (!loadedOnce) {
            loadChatMusicPage(true);
        }
        return fragmentView;
    }

    private void applyCurrentTheme() {
        if (hubView == null || rootView == null) return;
        LagramConfig.ensureLoaded();
        boolean dark = Theme.isCurrentThemeDark();
        boolean pearlV4 = LagramConfig.isPearlV4DefaultStyle();

        int bg;
        int accent;
        if (LagramConfig.isMaterialExpressiveEnabled()) {
            LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;
            bg = m3.surface(dark);
            accent = m3.m3Accent(dark) | 0xFF000000;
        } else {
            int themeAccent = Theme.getColor(Theme.key_chats_actionBackground);
            if (themeAccent == 0 || Color.alpha(themeAccent) <= 128) {
                themeAccent = Theme.getColor(Theme.key_featuredStickers_addButton);
            }
            accent = (themeAccent != 0 && Color.alpha(themeAccent) > 128)
                    ? (themeAccent | 0xFF000000)
                    : (dark ? 0xFF60A5FA : 0xFF2563EB);
            if (pearlV4) {
                bg = PearlAmbient.resolve(null, dark).background;
            } else {
                int nativeBg = Theme.getColor(Theme.key_windowBackgroundWhite);
                bg = (nativeBg != 0 && Color.alpha(nativeBg) > 0)
                        ? (nativeBg | 0xFF000000)
                        : (dark ? 0xFF1C242F : 0xFFFFFFFF);
            }
        }

        currentBgColor = bg;
        rootView.setBackgroundColor(bg);
        hubView.applyTheme(dark, bg, accent);
    }

    @Override
    public boolean isLightStatusBar() {
        return !Theme.isCurrentThemeDark();
    }

    @Override
    public int getNavigationBarColor() {
        return currentBgColor != 0 ? currentBgColor : Theme.getColor(Theme.key_windowBackgroundWhite);
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (hubView != null && hubView.isSearchActive()) {
            if (invoked) {
                hubView.closeSearchOverlayIfOpen();
            }
            return false;
        }
        return super.onBackPressed(invoked);
    }


    private void searchTelegramMusicGlobal(String query, LagramMusicHubView.TelegramSearchCallback callback) {
        final int gen = ++querySearchGen;
        if (querySearchReqId != 0) {
            ConnectionsManager.getInstance(currentAccount).cancelRequest(querySearchReqId, true);
            querySearchReqId = 0;
        }
        if (callback == null || query == null || query.trim().length() < 2) {
            if (callback != null) callback.onResults(new ArrayList<>());
            return;
        }
        TLRPC.TL_messages_searchGlobal req = new TLRPC.TL_messages_searchGlobal();
        req.q = query.trim();
        req.filter = new TLRPC.TL_inputMessagesFilterMusic();
        req.offset_peer = new TLRPC.TL_inputPeerEmpty();
        req.limit = 40;
        querySearchReqId = ConnectionsManager.getInstance(currentAccount).sendRequest(req, (response, error) -> {
            final ArrayList<LagramMusicTrack> found = new ArrayList<>();
            final HashMap<String, MessageObject> foundMap = new HashMap<>();
            if (response instanceof TLRPC.messages_Messages) {
                TLRPC.messages_Messages res = (TLRPC.messages_Messages) response;
                getMessagesController().putUsers(res.users, false);
                getMessagesController().putChats(res.chats, false);
                if (res.messages != null) {
                    LagramMusicEngine engine = LagramMusicEngine.get();
                    HashSet<String> seen = new HashSet<>();
                    for (int i = 0; i < res.messages.size(); i++) {
                        TLRPC.Message msg = res.messages.get(i);
                        MessageObject mo = new MessageObject(currentAccount, msg, false, true);
                        if (!mo.isMusic()) continue;
                        LagramMusicTrack t = engine.trackFromMessageObject(mo, false);
                        if (t != null && seen.add(t.contentKey())) {
                            foundMap.put(t.key(), mo);
                            found.add(t);
                        }
                    }
                }
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (gen != querySearchGen) return;
                querySearchReqId = 0;
                messageCache.putAll(foundMap);
                callback.onResults(found);
            });
        });
    }

    private void resetAndLoadChatMusic() {
        if (searchReqId != 0) {
            ConnectionsManager.getInstance(currentAccount).cancelRequest(searchReqId, true);
            searchReqId = 0;
        }
        loadingChats = false;
        hasMoreChats = true;
        lastOffsetRate = 0;
        lastOffsetId = 0;
        lastOffsetPeer = new TLRPC.TL_inputPeerEmpty();
        loadChatMusicPage(true);
    }

    private void loadChatMusicPage(boolean reset) {
        if (loadingChats) return;
        loadingChats = true;

        TLRPC.TL_messages_searchGlobal req = new TLRPC.TL_messages_searchGlobal();
        req.q = "";
        req.filter = new TLRPC.TL_inputMessagesFilterMusic();
        req.offset_rate = reset ? 0 : lastOffsetRate;
        req.offset_id = reset ? 0 : lastOffsetId;
        req.offset_peer = reset ? new TLRPC.TL_inputPeerEmpty() : lastOffsetPeer;
        req.limit = 50;

        searchReqId = ConnectionsManager.getInstance(currentAccount).sendRequest(req, (response, error) -> {
            final ArrayList<LagramMusicTrack> pageTracks = new ArrayList<>();
            final HashMap<String, MessageObject> pageMap = new HashMap<>();
            int nextRate = lastOffsetRate;
            int nextId = lastOffsetId;
            TLRPC.InputPeer nextPeer = lastOffsetPeer;
            boolean gotMore = false;

            if (response instanceof TLRPC.messages_Messages) {
                TLRPC.messages_Messages res = (TLRPC.messages_Messages) response;
                getMessagesController().putUsers(res.users, false);
                getMessagesController().putChats(res.chats, false);
                if (res.next_rate != 0) {
                    nextRate = res.next_rate;
                }
                if (res.messages != null && !res.messages.isEmpty()) {
                    gotMore = res.messages.size() >= 25;
                    TLRPC.Message lastMsg = res.messages.get(res.messages.size() - 1);
                    if (lastMsg != null) {
                        nextId = lastMsg.id;
                        long did = MessageObject.getDialogId(lastMsg);
                        TLRPC.InputPeer p = getMessagesController().getInputPeer(did);
                        if (p != null) nextPeer = p;
                    }
                    LagramMusicEngine engine = LagramMusicEngine.get();
                    for (int i = 0; i < res.messages.size(); i++) {
                        TLRPC.Message msg = res.messages.get(i);
                        MessageObject mo = new MessageObject(currentAccount, msg, false, true);
                        if (!mo.isMusic()) continue;
                        LagramMusicTrack t = engine.trackFromMessageObject(mo, false);
                        if (t != null) {
                            pageMap.put(t.key(), mo);
                            pageTracks.add(t);
                        }
                    }
                }
            }

            final int fRate = nextRate;
            final int fId = nextId;
            final TLRPC.InputPeer fPeer = nextPeer;
            final boolean fMore = gotMore;

            AndroidUtilities.runOnUIThread(() -> {
                loadingChats = false;
                searchReqId = 0;
                loadedOnce = true;
                lastOffsetRate = fRate;
                lastOffsetId = fId;
                lastOffsetPeer = fPeer;
                hasMoreChats = fMore;

                if (reset) {
                    messageCache.clear();
                    loadedTracks.clear();
                    seenContentKeys.clear();
                }
                for (LagramMusicTrack t : pageTracks) {
                    if (seenContentKeys.add(t.contentKey())) {
                        loadedTracks.add(t);
                        MessageObject mo = pageMap.get(t.key());
                        if (mo != null) {
                            messageCache.put(t.key(), mo);
                        }
                    }
                }
                if (hubView != null) {
                    hubView.setChatTracks(loadedTracks);
                }
            });
        });
    }

    @Override
    public void onPlaybackStateChanged(LagramPlaybackState state) {
        if (hubView != null) {
            hubView.bindPlaybackState(state);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.didSetNewTheme || id == NotificationCenter.reloadInterface) {
            applyCurrentTheme();
            return;
        }
        if (id == NotificationCenter.messagePlayingProgressDidChanged) {
            LagramMusicEngine.get().notifyTelegramProgressChanged();
        } else {
            LagramMusicEngine.get().notifyTelegramStateChanged();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        applyCurrentTheme();
        if (hubView != null) {
            hubView.bindPlaybackState(LagramMusicEngine.get().getState());
        }
    }

    @Override
    public boolean canParentTabsSlide(MotionEvent ev, boolean forward) {
        return hubView == null || !hubView.isTouchingHorizontalScroll(ev);
    }

    @Override
    public void onParentScrollToTop() {
        if (hubView != null) {
            hubView.scrollToTop();
        }
    }

    @Override
    public void onParentTabAppear() {
        applyCurrentTheme();
        if (hubView != null) {
            hubView.bindPlaybackState(LagramMusicEngine.get().getState());
        }
        if (!loadedOnce && !loadingChats) {
            loadChatMusicPage(true);
        }
    }
}
