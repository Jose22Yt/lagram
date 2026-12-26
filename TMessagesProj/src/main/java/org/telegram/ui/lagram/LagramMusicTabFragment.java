package org.telegram.ui.lagram;

import org.telegram.ui.ActionBar.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.blur3.drawable.PearlV4;
import org.telegram.ui.Components.music.MargyMusicHubView;
import org.telegram.ui.Components.music.MargyMusicModels.PlaybackHost;
import org.telegram.ui.Components.music.MargyMusicModels.Playlist;
import org.telegram.ui.Components.music.MargyMusicModels.Track;
import org.telegram.ui.Components.music.MargyExternalPlayer;
import org.telegram.ui.Components.music.MargyMusicStore;
import org.telegram.ui.Components.music.MargyOnlineMusicEngine;
import org.telegram.ui.Components.music.MargyPlayerLauncher;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.MainTabsActivity;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Pestaña principal "Music" en `MainTabsActivity`, basada 1:1 en `MargyMusicHubView`,
 * sincronizada en tiempo real con los temas claro/oscuro, acentos, PearlV4 (Grafito/Pearl)
 * y Material 3 Expressive de Lagram.
 */
public class LagramMusicTabFragment extends BaseFragment
        implements MainTabsActivity.TabFragmentDelegate, NotificationCenter.NotificationCenterDelegate {

    private FrameLayout rootView;
    private MargyMusicHubView hubView;
    private final HashMap<String, MessageObject> messageCache = new HashMap<>();
    private final ArrayList<Track> loadedTracks = new ArrayList<>();
    private boolean loadingChats = false;
    private boolean loadedOnce = false;
    private int searchReqId = 0;
    private int currentBgColor = 0;
    private String lastMiniCoverTrackKey = null;
    private final Runnable externalListener = () -> syncPlaybackState(true);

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
        MargyExternalPlayer.get().addListener(externalListener);
        return true;
    }

    @Override
    public void onFragmentDestroy() {
        if (searchReqId != 0) {
            ConnectionsManager.getInstance(currentAccount).cancelRequest(searchReqId, true);
            searchReqId = 0;
        }
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingDidStart);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.reloadInterface);
        MargyExternalPlayer.get().removeListener(externalListener);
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

        PlaybackHost host = MargyPlayerLauncher.createPlaybackHost(context, this, new MargyPlayerLauncher.MessageResolver() {
            @Override
            public MessageObject resolve(Track track) {
                if (track == null) return null;
                String key = track.key();
                MessageObject cached = messageCache.get(key);
                if (cached != null) return cached;
                MessageObject deserialized = MargyPlayerLauncher.messageObjectFromTrack(track);
                if (deserialized != null) {
                    messageCache.put(key, deserialized);
                }
                return deserialized;
            }
        });

        hubView = new MargyMusicHubView(context, host);
        hubView.setOnlineProvider(MargyOnlineMusicEngine.get());
        hubView.setOpenPlayerListener(new MargyMusicHubView.OpenPlayerListener() {
            @Override
            public void onOpenFullPlayer() {
                MargyPlayerLauncher.open(context, LagramMusicTabFragment.this);
            }
        });
        hubView.setPlaylistClickListener(new MargyMusicHubView.PlaylistClickListener() {
            @Override
            public void onOpenPlaylist(Playlist playlist) {
                showPlaylistDialog(context, playlist, host);
            }
        });

        final int tabsReservePx = AndroidUtilities.dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS);
        hubView.setContentInsets(AndroidUtilities.statusBarHeight, tabsReservePx + AndroidUtilities.navigationBarHeight);

        rootView.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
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
                    hubView.setImeVisible(imeOpen);
                }
                return insets;
            }
        });

        rootView.addView(hubView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        fragmentView = rootView;

        applyCurrentTheme();

        if (!loadedTracks.isEmpty()) {
            hubView.setChatTracks(loadedTracks);
        }
        syncPlaybackState();
        if (!loadedOnce) {
            loadChatMusic();
        }
        return fragmentView;
    }

    private void applyCurrentTheme() {
        if (hubView == null || rootView == null) return;
        LagramConfig.ensureLoaded();
        boolean dark = Theme.isCurrentThemeDark();
        boolean pearlV4 = LagramConfig.isPearlV4DefaultStyle();

        int bg;
        int card;
        int text;
        int sub;
        int accent;
        int onAccent;

        if (pearlV4) {
            int themeAccent = Theme.getColor(Theme.key_chats_actionBackground);
            if (themeAccent == 0 || Color.alpha(themeAccent) <= 128) {
                themeAccent = Theme.getColor(Theme.key_featuredStickers_addButton);
            }
            accent = (themeAccent != 0 && Color.alpha(themeAccent) > 128)
                    ? (themeAccent | 0xFF000000)
                    : (dark ? 0xFF60A5FA : 0xFF2563EB);
            int gradMid = ColorUtils.blendARGB(accent, Color.BLACK, 0.18f);
            double contrastWhite = ColorUtils.calculateContrast(Color.WHITE, gradMid);
            double contrastDark = ColorUtils.calculateContrast(0xFF101318, gradMid);
            onAccent = contrastWhite >= contrastDark ? Color.WHITE : 0xFF101318;

            if (dark) {
                bg = 0xFF0E1014;
                int resolved = PearlV4.SHARED.resolveCardFillColor(bg, true);
                card = ColorUtils.calculateContrast(resolved | 0xFF000000, bg) >= 1.15
                        ? (resolved | 0xFF000000)
                        : 0xFF1A1D24;
                text = 0xFFF1F5F9;
                sub = 0xFF9AA3B2;
            } else {
                bg = 0xFFF2F4F8;
                card = 0xFFFFFFFF;
                text = 0xFF14171C;
                sub = 0xFF636B78;
            }
        } else {
            LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;
            bg = m3.surface(dark);
            card = m3.cardColor(dark);
            text = m3.onSurface(dark);
            sub = m3.onSurfaceVariant(dark);
            accent = m3.m3Accent(dark) | 0xFF000000;
            int gradMid = ColorUtils.blendARGB(accent, Color.BLACK, 0.18f);
            int m3On = m3.onM3Accent(dark) | 0xFF000000;
            double contrastM3 = ColorUtils.calculateContrast(m3On, gradMid);
            double contrastWhite = ColorUtils.calculateContrast(Color.WHITE, gradMid);
            onAccent = contrastM3 >= 4.2 ? m3On : (contrastWhite >= 4.2 ? Color.WHITE : 0xFF101318);
        }

        currentBgColor = bg;
        rootView.setBackgroundColor(bg);
        hubView.applyStyle(bg, card, text, sub, accent, onAccent, dark, pearlV4);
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
                hubView.clearSearchIfActive();
                if (getParentActivity() != null) {
                    AndroidUtilities.hideKeyboard(hubView);
                }
            }
            return false;
        }
        return super.onBackPressed(invoked);
    }

    private void loadChatMusic() {
        if (loadingChats) return;
        loadingChats = true;

        TLRPC.TL_messages_searchGlobal req = new TLRPC.TL_messages_searchGlobal();
        req.q = "";
        req.filter = new TLRPC.TL_inputMessagesFilterMusic();
        req.offset_peer = new TLRPC.TL_inputPeerEmpty();
        req.limit = 100;

        searchReqId = ConnectionsManager.getInstance(currentAccount).sendRequest(req, (response, error) -> {
            final ArrayList<Track> fetched = new ArrayList<>();
            final HashMap<String, MessageObject> fetchedMap = new HashMap<>();

            if (response instanceof TLRPC.messages_Messages) {
                TLRPC.messages_Messages res = (TLRPC.messages_Messages) response;
                getMessagesController().putUsers(res.users, false);
                getMessagesController().putChats(res.chats, false);

                if (res.messages != null) {
                    for (int i = 0; i < res.messages.size(); i++) {
                        TLRPC.Message msg = res.messages.get(i);
                        MessageObject mo = new MessageObject(currentAccount, msg, false, true);
                        if (!mo.isMusic()) continue;
                        Track t = MargyPlayerLauncher.trackFromMessageObject(mo);
                        if (t != null) {
                            String key = t.key();
                            if (!fetchedMap.containsKey(key)) {
                                fetchedMap.put(key, mo);
                                fetched.add(t);
                            }
                        }
                    }
                }
            }

            AndroidUtilities.runOnUIThread(() -> {
                loadingChats = false;
                searchReqId = 0;
                loadedOnce = true;
                if (!fetched.isEmpty()) {
                    messageCache.clear();
                    messageCache.putAll(fetchedMap);
                    loadedTracks.clear();
                    loadedTracks.addAll(fetched);
                }
                if (hubView != null) {
                    hubView.setChatTracks(loadedTracks);
                }
            });
        });
    }

    private void showPlaylistDialog(final Context context, final Playlist playlist, final PlaybackHost host) {
        if (playlist == null || !AndroidUtilities.isSafeToShow(context)) return;
        final MargyMusicStore store = MargyMusicStore.get(context);
        final ArrayList<Track> tracks = new ArrayList<>(playlist.tracks);
        final String displayTitle = playlist.isLiked()
                ? LocaleController.getString(R.string.LagramMusicLikedSongs)
                : playlist.name;

        if (tracks.isEmpty()) {
            AlertDialog.Builder emptyBuilder = new AlertDialog.Builder(context)
                    .setTitle(displayTitle)
                    .setMessage(LocaleController.getString(R.string.LagramMusicPlaylistEmpty))
                    .setPositiveButton(LocaleController.getString(R.string.OK), null);
            if (!playlist.isLiked()) {
                emptyBuilder.setNeutralButton(LocaleController.getString(R.string.Delete), (d, w) -> store.deletePlaylist(playlist));
            }
            emptyBuilder.show();
            return;
        }

        CharSequence[] items = new CharSequence[tracks.size()];
        for (int i = 0; i < tracks.size(); i++) {
            Track t = tracks.get(i);
            String artist = (t.artist != null && !t.artist.isEmpty()) ? " — " + t.artist : "";
            items[i] = t.title + artist;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle(displayTitle)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which >= 0 && which < tracks.size()) {
                            if (host != null) {
                                host.playQueue(tracks, which, displayTitle);
                            }
                            syncPlaybackState();
                        }
                    }
                })
                .setNegativeButton(LocaleController.getString(R.string.Close), null);

        if (!playlist.isLiked()) {
            builder.setNeutralButton(LocaleController.getString(R.string.Delete), (d, w) -> store.deletePlaylist(playlist));
        }
        builder.show();
    }

    private void syncPlaybackState() {
        syncPlaybackState(true);
    }

    private void syncPlaybackState(boolean allowCoverRefresh) {
        if (hubView == null) return;
        hubView.syncMiniPlayer();
        if (!allowCoverRefresh) {
            return;
        }
        String curKey = hubView.getCurrentMiniTrackKey();
        if (curKey == null) {
            if (lastMiniCoverTrackKey != null) {
                lastMiniCoverTrackKey = null;
                hubView.setMiniPlayerCover(null);
            }
            return;
        }
        if (!curKey.equals(lastMiniCoverTrackKey)) {
            lastMiniCoverTrackKey = curKey;
            hubView.setMiniPlayerCover(MargyPlayerLauncher.resolveCurrentCoverBitmap());
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.didSetNewTheme || id == NotificationCenter.reloadInterface) {
            applyCurrentTheme();
            return;
        }
        if (id == NotificationCenter.messagePlayingDidStart) {
            MargyExternalPlayer.get().stopAndDeactivate();
            lastMiniCoverTrackKey = null;
            syncPlaybackState(true);
            MargyPlayerLauncher.refreshActiveDialog();
        } else if (id == NotificationCenter.messagePlayingDidReset) {
            lastMiniCoverTrackKey = null;
            syncPlaybackState(true);
            MargyPlayerLauncher.refreshActiveDialog();
        } else if (id == NotificationCenter.messagePlayingPlayStateChanged) {
            syncPlaybackState(true);
            MargyPlayerLauncher.refreshActiveDialog();
        } else if (id == NotificationCenter.messagePlayingProgressDidChanged) {
            syncPlaybackState(false);
            MargyPlayerLauncher.refreshActiveDialog();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        applyCurrentTheme();
        syncPlaybackState();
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
        syncPlaybackState();
        if (!loadedOnce && !loadingChats) {
            loadChatMusic();
        }
    }
}
