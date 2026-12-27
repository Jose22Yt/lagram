package org.telegram.ui.lagram.music;

import org.telegram.ui.lagram.LagramGraphite;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.lagram.music.LagramMusicTrack.Playlist;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Hub nativo de música de Lagram 100% basado en `RecyclerView` heterogéneo + `DiffUtil`
 * con `RecycledViewPool` compartido para los carruseles horizontales, overlay de búsqueda
 * virtualizado con debounce de 300ms, `statusBarScrim` y `LagramMiniPlayerView` flotante.
 */
public final class LagramMusicHubView extends FrameLayout {

    public interface TelegramSearchCallback {
        void onResults(List<LagramMusicTrack> tracks);
    }

    public interface HostCallbacks {
        void onPlayTracks(List<LagramMusicTrack> tracks, int startIndex, String sourceLabel);
        void onOpenFullPlayer(android.view.View source);
        void onRequestRefreshChats();
        void onRequestLoadMoreChats();
        void onSearchTelegramMusic(String query, TelegramSearchCallback callback);
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CHIPS = 1;
    private static final int TYPE_LIKED_HERO = 2;
    private static final int TYPE_SECTION_TITLE = 3;
    private static final int TYPE_CAROUSEL_TRACKS = 4;
    private static final int TYPE_CAROUSEL_PLAYLISTS = 5;
    private static final int TYPE_CHAT_TRACK = 6;
    private static final int TYPE_EMPTY_HINT = 7;

    private static final class HubItem {
        final int type;
        final String id;
        final String title;
        final LagramMusicTrack track;
        final List<LagramMusicTrack> tracks;
        final List<Playlist> playlists;
        final int chatIndex;
        final int count;

        HubItem(int type, String id, String title, LagramMusicTrack track,
                List<LagramMusicTrack> tracks, List<Playlist> playlists, int chatIndex, int count) {
            this.type = type;
            this.id = id;
            this.title = title;
            this.track = track;
            this.tracks = tracks;
            this.playlists = playlists;
            this.chatIndex = chatIndex;
            this.count = count;
        }
    }

    private final LagramMusicRepository repo;
    private final HostCallbacks callbacks;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final RecyclerView.RecycledViewPool sharedCarouselPool = new RecyclerView.RecycledViewPool();

    private final View statusBarScrim;
    private final RecyclerView hubRecycler;
    private final HubAdapter hubAdapter;
    private final LagramMiniPlayerView miniPlayerView;

    private final FrameLayout searchOverlay;
    private final LinearLayout searchCol;
    private final ImageView searchBackBtn;
    private final ImageView searchClearBtn;
    private final EditText searchInput;
    private LagramPlaybackState lastPlaybackState;
    private final TextView searchChipAll;
    private final TextView searchChipLagram;
    private final TextView searchChipSc;
    private final TextView searchChipYtm;
    private final TextView searchStatusView;
    private final RecyclerView searchRecycler;
    private final SearchResultAdapter searchAdapter;
    private final ArrayList<LagramMusicTrack> tgSearchResults = new ArrayList<>();

    private final ArrayList<LagramMusicTrack> chatTracks = new ArrayList<>();
    private final ArrayList<LagramMusicTrack> onlineSearchResults = new ArrayList<>();

    private boolean dark = true;
    private int accentColor = 0xFF38BDF8;
    private int bgColor = 0xFF0E1117;
    private String selectedSource = LagramOnlineMusicService.SOURCE_ALL;
    private String activePlayingKey = null;
    private boolean searchingOnline = false;
    private boolean searchHadError = false;
    private int searchSeq = 0;
    private boolean destroyed = false;

    private final Runnable repoListener = this::rebuildHubItems;
    private final Runnable searchDebounceRunnable = this::executeSearchNow;

    public LagramMusicHubView(Context context, HostCallbacks callbacks) {
        super(context);
        this.repo = LagramMusicRepository.get(context);
        this.callbacks = callbacks;
        setClipChildren(true);
        setClipToPadding(false);

        // 1. RecyclerView principal del Hub
        hubRecycler = new RecyclerView(context);
        hubRecycler.setLayoutManager(new LinearLayoutManager(context));
        hubRecycler.setItemAnimator(null);
        hubRecycler.setClipToPadding(false);
        hubRecycler.setPadding(0, AndroidUtilities.statusBarHeight + AndroidUtilities.dp(8), 0, AndroidUtilities.dp(156));
        hubAdapter = new HubAdapter();
        hubRecycler.setAdapter(hubAdapter);
        hubRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 0 && callbacks != null) {
                    LinearLayoutManager lm = (LinearLayoutManager) rv.getLayoutManager();
                    if (lm != null && lm.findLastVisibleItemPosition() >= hubAdapter.getItemCount() - 6) {
                        callbacks.onRequestLoadMoreChats();
                    }
                }
            }
        });
        addView(hubRecycler, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        // 2. Scrim superior de barra de estado
        statusBarScrim = new View(context);
        addView(statusBarScrim, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, AndroidUtilities.statusBarHeight, Gravity.TOP));

        // 3. Overlay de búsqueda (RecyclerView virtualizado)
        searchOverlay = new FrameLayout(context);
        searchOverlay.setVisibility(View.GONE);
        searchOverlay.setClickable(true);

        searchCol = new LinearLayout(context);
        searchCol.setOrientation(LinearLayout.VERTICAL);
        searchCol.setPadding(AndroidUtilities.dp(16), AndroidUtilities.statusBarHeight + AndroidUtilities.dp(10), AndroidUtilities.dp(16), AndroidUtilities.dp(16));

        LinearLayout searchTopRow = new LinearLayout(context);
        searchTopRow.setOrientation(LinearLayout.HORIZONTAL);
        searchTopRow.setGravity(Gravity.CENTER_VERTICAL);

        searchBackBtn = new ImageView(context);
        searchBackBtn.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8));
        searchBackBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_BACK, 0xFFF8FAFC));
        searchBackBtn.setOnClickListener(v -> closeSearchOverlay());
        searchTopRow.addView(searchBackBtn, LayoutHelper.createLinear(40, 40, 0, 0, 6, 0));

        searchInput = new EditText(context);
        searchInput.setHint(LocaleController.getString(R.string.LagramMusicSearchHint));
        searchInput.setSingleLine(true);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        searchInput.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(10), AndroidUtilities.dp(14), AndroidUtilities.dp(10));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                boolean hasText = s != null && s.length() > 0;
                if (searchClearBtn != null) {
                    searchClearBtn.setVisibility(hasText ? View.VISIBLE : View.GONE);
                }
                mainHandler.removeCallbacks(searchDebounceRunnable);
                mainHandler.postDelayed(searchDebounceRunnable, 300L);
            }
        });
        searchTopRow.addView(searchInput, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        searchClearBtn = new ImageView(context);
        searchClearBtn.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8));
        searchClearBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_CLOSE, 0xFFF8FAFC));
        searchClearBtn.setVisibility(View.GONE);
        searchClearBtn.setOnClickListener(v -> {
            searchInput.setText("");
            searchInput.requestFocus();
        });
        searchTopRow.addView(searchClearBtn, LayoutHelper.createLinear(36, 36, 4, 0, 0, 0));
        searchCol.addView(searchTopRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        HorizontalScrollView searchChipsScroll = new HorizontalScrollView(context);
        searchChipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout searchChipsRow = new LinearLayout(context);
        searchChipsRow.setOrientation(LinearLayout.HORIZONTAL);
        searchChipsRow.setPadding(0, AndroidUtilities.dp(10), 0, AndroidUtilities.dp(2));
        searchChipAll = makeSearchChip(context, LocaleController.getString(R.string.LagramMusicAll), LagramOnlineMusicService.SOURCE_ALL);
        searchChipLagram = makeSearchChip(context, LocaleController.getString(R.string.LagramMusicSourceLagram), LagramMusicTrack.SOURCE_TELEGRAM);
        searchChipSc = makeSearchChip(context, LocaleController.getString(R.string.LagramMusicSourceSoundCloud), LagramOnlineMusicService.SOURCE_SOUNDCLOUD);
        searchChipYtm = makeSearchChip(context, LocaleController.getString(R.string.LagramMusicSourceYouTubeMusic), LagramOnlineMusicService.SOURCE_YOUTUBE_MUSIC);
        searchChipsRow.addView(searchChipAll, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
        searchChipsRow.addView(searchChipLagram, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
        searchChipsRow.addView(searchChipSc, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
        searchChipsRow.addView(searchChipYtm, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        searchChipsScroll.addView(searchChipsRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        searchCol.addView(searchChipsScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        searchStatusView = new TextView(context);
        searchStatusView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        searchStatusView.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(10), AndroidUtilities.dp(6), AndroidUtilities.dp(6));
        searchCol.addView(searchStatusView);

        searchRecycler = new RecyclerView(context);
        searchRecycler.setLayoutManager(new LinearLayoutManager(context));
        searchRecycler.setItemAnimator(null);
        searchAdapter = new SearchResultAdapter();
        searchRecycler.setAdapter(searchAdapter);
        searchCol.addView(searchRecycler, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        searchOverlay.addView(searchCol, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        addView(searchOverlay, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        // 4. Minireproductor flotante
        miniPlayerView = new LagramMiniPlayerView(context);
        miniPlayerView.setVisibility(View.GONE);
        miniPlayerView.setListener(new LagramMiniPlayerView.Listener() {
            @Override
            public void onOpenPlayer() {
                if (callbacks != null) callbacks.onOpenFullPlayer(miniPlayerView);
            }

            @Override
            public void onTogglePlayPause() {
                LagramMusicEngine.get().togglePlayPause();
            }

            @Override
            public void onClosePlayer() {
                LagramMusicEngine.get().stopAll();
            }
        });
        FrameLayout.LayoutParams miniLp = LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.BOTTOM, 14, 0, 14, 92
        );
        addView(miniPlayerView, miniLp);

        repo.addListener(repoListener);
        rebuildHubItems();
    }

    public void destroy() {
        destroyed = true;
        mainHandler.removeCallbacksAndMessages(null);
        LagramOnlineMusicService.get().cancelPendingSearches();
        repo.removeListener(repoListener);
    }


    public void setContentInsets(int topPx, int bottomPx) {
        ViewGroup.LayoutParams scrimLp = statusBarScrim.getLayoutParams();
        if (scrimLp != null && scrimLp.height != topPx) {
            scrimLp.height = topPx;
            statusBarScrim.setLayoutParams(scrimLp);
        }
        int miniMargin = Math.max(AndroidUtilities.dp(84), bottomPx + AndroidUtilities.dp(10));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) miniPlayerView.getLayoutParams();
        if (lp != null && lp.bottomMargin != miniMargin) {
            lp.bottomMargin = miniMargin;
            miniPlayerView.setLayoutParams(lp);
        }
        hubRecycler.setPadding(0, topPx + AndroidUtilities.dp(8), 0, miniMargin + AndroidUtilities.dp(76));
        searchCol.setPadding(AndroidUtilities.dp(16), topPx + AndroidUtilities.dp(10), AndroidUtilities.dp(16), Math.max(AndroidUtilities.dp(16), bottomPx + AndroidUtilities.dp(8)));
    }

    public boolean isSearchActive() {
        return searchOverlay.getVisibility() == View.VISIBLE;
    }

    public void scrollToTop() {
        if (hubRecycler != null) {
            hubRecycler.smoothScrollToPosition(0);
        }
    }

    public boolean isTouchingHorizontalScroll(MotionEvent ev) {
        if (ev == null || searchOverlay.getVisibility() == View.VISIBLE) return false;
        float x = ev.getRawX();
        float y = ev.getRawY();
        int[] loc = new int[2];
        for (int i = 0; i < hubRecycler.getChildCount(); i++) {
            View child = hubRecycler.getChildAt(i);
            if (child instanceof RecyclerView || child instanceof HorizontalScrollView) {
                child.getLocationOnScreen(loc);
                if (x >= loc[0] && x <= loc[0] + child.getWidth()
                        && y >= loc[1] && y <= loc[1] + child.getHeight()) {
                    return true;
                }
            }
        }
        return false;
    }

    public void setBottomInset(int bottomPx) {
        int miniMargin = Math.max(AndroidUtilities.dp(84), bottomPx + AndroidUtilities.dp(12));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) miniPlayerView.getLayoutParams();
        if (lp != null && lp.bottomMargin != miniMargin) {
            lp.bottomMargin = miniMargin;
            miniPlayerView.setLayoutParams(lp);
        }
        hubRecycler.setPadding(0, AndroidUtilities.statusBarHeight + AndroidUtilities.dp(8), 0, miniMargin + AndroidUtilities.dp(76));
    }

    public void applyTheme(boolean dark, int bgColor, int accentColor) {
        this.dark = dark;
        this.bgColor = bgColor;
        this.accentColor = accentColor;
        setBackgroundColor(bgColor);
        statusBarScrim.setBackgroundColor(ColorUtils.setAlphaComponent(bgColor, 225));
        searchOverlay.setBackgroundColor(bgColor);

        int fg = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
        int sub = LagramGraphite.enabled() ? LagramGraphite.secondary(dark) : ColorUtils.setAlphaComponent(fg, 165);
        searchBackBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_BACK, fg));
        searchClearBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_CLOSE, sub));
        searchInput.setTextColor(fg);
        searchInput.setHintTextColor(sub);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setCornerRadius(AndroidUtilities.dp(16));
        inputBg.setColor(LagramGraphite.enabled() ? LagramGraphite.surface(dark) : ColorUtils.setAlphaComponent(fg, dark ? 22 : 12));
        searchInput.setBackground(inputBg);
        searchStatusView.setTextColor(sub);

        updateSearchChipStyles();
        miniPlayerView.applyTheme(dark, accentColor);
        hubAdapter.notifyDataSetChanged();
        searchAdapter.notifyDataSetChanged();
    }

    public void setChatTracks(List<LagramMusicTrack> tracks) {
        chatTracks.clear();
        if (tracks != null) chatTracks.addAll(tracks);
        rebuildHubItems();
    }

    public void bindPlaybackState(LagramPlaybackState state) {
        lastPlaybackState = state;
        if (searchOverlay.getVisibility() == View.VISIBLE) {
            miniPlayerView.setVisibility(View.GONE);
        } else {
            miniPlayerView.bindState(state);
        }
        String newKey = (state != null && state.currentTrack != null) ? state.currentTrack.key() : null;
        if (!TextUtils.equals(activePlayingKey, newKey)) {
            String oldKey = activePlayingKey;
            activePlayingKey = newKey;
            hubAdapter.notifyTrackActiveChanged(oldKey, newKey);
        }
    }

    private TextView makeSearchChip(Context ctx, String label, String key) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(6), AndroidUtilities.dp(12), AndroidUtilities.dp(6));
        tv.setOnClickListener(v -> {
            selectedSource = key;
            updateSearchChipStyles();
            hubAdapter.notifyItemChanged(1);
            executeSearchNow();
        });
        return tv;
    }

    private void updateSearchChipStyles() {
        styleFilterChip(searchChipAll, LagramOnlineMusicService.SOURCE_ALL.equals(selectedSource));
        styleFilterChip(searchChipLagram, LagramMusicTrack.SOURCE_TELEGRAM.equals(selectedSource));
        styleFilterChip(searchChipSc, LagramOnlineMusicService.SOURCE_SOUNDCLOUD.equals(selectedSource));
        styleFilterChip(searchChipYtm, LagramOnlineMusicService.SOURCE_YOUTUBE_MUSIC.equals(selectedSource));
    }

    private void styleFilterChip(TextView tv, boolean active) {
        if (tv == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidUtilities.dp(16));
        int fg = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
        if (LagramGraphite.enabled()) {
            bg.setColor(active ? LagramGraphite.selected(dark) : LagramGraphite.surface(dark));
            tv.setTextColor(active ? LagramGraphite.ink(dark) : LagramGraphite.secondary(dark));
        } else if (active) {
            bg.setColor(accentColor);
            tv.setTextColor(ColorUtils.calculateLuminance(accentColor) > 0.45 ? 0xFF0E1117 : Color.WHITE);
        } else {
            bg.setColor(ColorUtils.setAlphaComponent(fg, dark ? 20 : 12));
            tv.setTextColor(ColorUtils.setAlphaComponent(fg, 200));
        }
        tv.setBackground(bg);
    }

    public void openSearchOverlay() {
        updateSearchChipStyles();
        searchOverlay.setVisibility(View.VISIBLE);
        miniPlayerView.setVisibility(View.GONE);
        searchInput.requestFocus();
        AndroidUtilities.showKeyboard(searchInput);
        executeSearchNow();
    }

    public boolean closeSearchOverlayIfOpen() {
        if (searchOverlay.getVisibility() == View.VISIBLE) {
            closeSearchOverlay();
            return true;
        }
        return false;
    }

    private void closeSearchOverlay() {
        searchSeq++;
        mainHandler.removeCallbacks(searchDebounceRunnable);
        AndroidUtilities.hideKeyboard(searchInput);
        searchOverlay.setVisibility(View.GONE);
        LagramOnlineMusicService.get().cancelPendingSearches();
        miniPlayerView.bindState(lastPlaybackState);
    }

    private void executeSearchNow() {
        if (destroyed || searchOverlay.getVisibility() != View.VISIBLE) return;
        String q = searchInput.getText() != null ? searchInput.getText().toString().trim() : "";
        String lower = q.toLowerCase(Locale.ROOT);

        ArrayList<LagramMusicTrack> localMatches = new ArrayList<>();
        if (!q.isEmpty()) {
            for (LagramMusicTrack t : chatTracks) {
                if (t == null) continue;
                boolean matchTitle = t.title != null && t.title.toLowerCase(Locale.ROOT).contains(lower);
                boolean matchArtist = t.artist != null && t.artist.toLowerCase(Locale.ROOT).contains(lower);
                if (matchTitle || matchArtist) {
                    localMatches.add(t);
                }
            }
        }

        if (q.length() < 2) {
            searchingOnline = false;
            searchHadError = false;
            onlineSearchResults.clear();
            searchStatusView.setText(LocaleController.getString(R.string.LagramMusicSearchHint));
            searchAdapter.submit(localMatches);
            return;
        }

        final int seq = ++searchSeq;
        final String sourceSnapshot = selectedSource;
        tgSearchResults.clear();
        tgSearchResults.addAll(localMatches);

        if (LagramMusicTrack.SOURCE_TELEGRAM.equals(sourceSnapshot)) {
            searchingOnline = false;
            onlineSearchResults.clear();
            searchStatusView.setText(LocaleController.getString(R.string.LagramMusicSearching));
            searchAdapter.submit(tgSearchResults);
            if (callbacks != null) {
                callbacks.onSearchTelegramMusic(q, remoteTg -> {
                    if (destroyed || seq != searchSeq) return;
                    ArrayList<LagramMusicTrack> mergedTg = mergeDistinctTracks(localMatches, remoteTg);
                    tgSearchResults.clear();
                    tgSearchResults.addAll(mergedTg);
                    searchStatusView.setText(mergedTg.isEmpty()
                            ? LocaleController.getString(R.string.LagramMusicNoResults)
                            : (mergedTg.size() == 1
                                ? LocaleController.formatString(R.string.LagramMusicTrackOne, 1)
                                : LocaleController.formatString(R.string.LagramMusicTracksMany, mergedTg.size())));
                    searchAdapter.submit(mergedTg);
                });
            }
            return;
        }

        searchingOnline = true;
        searchHadError = false;
        onlineSearchResults.clear();
        searchStatusView.setText(LocaleController.getString(R.string.LagramMusicSearching));
        searchAdapter.submit(LagramOnlineMusicService.SOURCE_ALL.equals(sourceSnapshot)
                ? localMatches : new ArrayList<>());

        if (LagramOnlineMusicService.SOURCE_ALL.equals(sourceSnapshot) && callbacks != null) {
            callbacks.onSearchTelegramMusic(q, remoteTg -> {
                if (destroyed || seq != searchSeq) return;
                ArrayList<LagramMusicTrack> mergedTg = mergeDistinctTracks(localMatches, remoteTg);
                tgSearchResults.clear();
                tgSearchResults.addAll(mergedTg);
                ArrayList<LagramMusicTrack> merged = mergeDistinctTracks(tgSearchResults, onlineSearchResults);
                if (!merged.isEmpty()) {
                    searchStatusView.setText(merged.size() == 1
                            ? LocaleController.formatString(R.string.LagramMusicTrackOne, 1)
                            : LocaleController.formatString(R.string.LagramMusicTracksMany, merged.size()));
                    searchAdapter.submit(merged);
                }
            });
        }

        LagramOnlineMusicService.get().search(q, sourceSnapshot, (results, error) -> {
            if (destroyed || seq != searchSeq) return;
            searchingOnline = false;
            searchHadError = error;
            onlineSearchResults.clear();
            if (results != null) onlineSearchResults.addAll(results);

            ArrayList<LagramMusicTrack> base = LagramOnlineMusicService.SOURCE_ALL.equals(sourceSnapshot)
                    ? tgSearchResults : new ArrayList<>();
            ArrayList<LagramMusicTrack> merged = mergeDistinctTracks(base, onlineSearchResults);
            if (merged.isEmpty()) {
                boolean offline = error && !ApplicationLoader.isNetworkOnline();
                searchStatusView.setText(offline
                        ? LocaleController.getString(R.string.LagramMusicOnlineUnavailable)
                        : LocaleController.getString(R.string.LagramMusicNoResults));
            } else {
                searchStatusView.setText(merged.size() == 1
                        ? LocaleController.formatString(R.string.LagramMusicTrackOne, 1)
                        : LocaleController.formatString(R.string.LagramMusicTracksMany, merged.size()));
            }
            searchAdapter.submit(merged);
        });
    }


    private static ArrayList<LagramMusicTrack> mergeDistinctTracks(
            List<LagramMusicTrack> first, List<LagramMusicTrack> second) {
        ArrayList<LagramMusicTrack> out = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        if (first != null) {
            for (LagramMusicTrack t : first) {
                if (t != null && seen.add(t.key())) out.add(t);
            }
        }
        if (second != null) {
            for (LagramMusicTrack t : second) {
                if (t != null && seen.add(t.key())) out.add(t);
            }
        }
        return out;
    }

    private void rebuildHubItems() {
        if (destroyed) return;
        ArrayList<HubItem> items = new ArrayList<>();
        items.add(new HubItem(TYPE_HEADER, "header", null, null, null, null, -1, 0));
        items.add(new HubItem(TYPE_CHIPS, "chips", null, null, null, null, -1, 0));

        int likedCount = repo.getLikedCount();
        items.add(new HubItem(TYPE_LIKED_HERO, "liked_hero", null, null, null, null, -1, likedCount));

        List<LagramMusicTrack> recent = repo.getRecent();
        if (!recent.isEmpty()) {
            items.add(new HubItem(TYPE_SECTION_TITLE, "sec_recent", LocaleController.getString(R.string.LagramMusicRecentlyPlayed), null, null, null, -1, recent.size()));
            items.add(new HubItem(TYPE_CAROUSEL_TRACKS, "car_recent", LocaleController.getString(R.string.LagramMusicRecentlyPlayed), null, recent, null, -1, recent.size()));
        }

        List<Playlist> allPlaylists = repo.getPlaylists();
        ArrayList<Playlist> userPlaylists = new ArrayList<>();
        for (Playlist p : allPlaylists) {
            if (!p.isLiked()) userPlaylists.add(p);
        }
        if (!userPlaylists.isEmpty()) {
            items.add(new HubItem(TYPE_SECTION_TITLE, "sec_playlists", LocaleController.getString(R.string.LagramMusicPlaylists), null, null, null, -1, userPlaylists.size()));
            items.add(new HubItem(TYPE_CAROUSEL_PLAYLISTS, "car_playlists", null, null, null, userPlaylists, -1, userPlaylists.size()));
        }

        List<LagramMusicTrack> forYou = repo.buildLocalForYou(chatTracks, 12);
        if (!forYou.isEmpty()) {
            items.add(new HubItem(TYPE_SECTION_TITLE, "sec_foryou", LocaleController.getString(R.string.LagramMusicForYou), null, null, null, -1, forYou.size()));
            items.add(new HubItem(TYPE_CAROUSEL_TRACKS, "car_foryou", LocaleController.getString(R.string.LagramMusicForYou), null, forYou, null, -1, forYou.size()));
        }

        items.add(new HubItem(TYPE_SECTION_TITLE, "sec_chats", LocaleController.getString(R.string.LagramMusicFromChats), null, null, null, -1, chatTracks.size()));
        if (chatTracks.isEmpty()) {
            items.add(new HubItem(TYPE_EMPTY_HINT, "empty_chats", LocaleController.getString(R.string.LagramMusicFromChatsEmpty), null, null, null, -1, 0));
        } else {
            for (int i = 0; i < chatTracks.size(); i++) {
                LagramMusicTrack t = chatTracks.get(i);
                items.add(new HubItem(TYPE_CHAT_TRACK, "chat_" + t.key() + "_" + i, null, t, null, null, i, 0));
            }
        }
        hubAdapter.submit(items);
    }

    private void showPlaylistDialog(Playlist playlist) {
        if (playlist == null) return;
        Context ctx = getContext();
        BottomSheet sheet = new BottomSheet(ctx, false);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(12), AndroidUtilities.dp(18), AndroidUtilities.dp(18));

        int fg = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
        int sub = LagramGraphite.enabled() ? LagramGraphite.secondary(dark) : ColorUtils.setAlphaComponent(fg, 165);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(ctx);
        title.setText(playlist.isLiked() ? LocaleController.getString(R.string.LagramMusicLikedSongs) : playlist.name);
        title.setTextColor(fg);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        title.setTypeface(AndroidUtilities.bold());
        header.addView(title, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        if (!playlist.isLiked()) {
            TextView del = new TextView(ctx);
            del.setText(LocaleController.getString(R.string.Delete));
            del.setTextColor(0xFFEF4444);
            del.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            del.setTypeface(AndroidUtilities.bold());
            del.setOnClickListener(v -> {
                repo.deletePlaylist(playlist.id);
                sheet.dismiss();
            });
            header.addView(del);
        }
        root.addView(header);

        if (playlist.tracks.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText(LocaleController.getString(R.string.LagramMusicPlaylistEmpty));
            empty.setTextColor(sub);
            empty.setPadding(0, AndroidUtilities.dp(18), 0, AndroidUtilities.dp(18));
            root.addView(empty);
        } else {
            RecyclerView rv = new RecyclerView(ctx);
            rv.setLayoutManager(new LinearLayoutManager(ctx));
            rv.setItemAnimator(null);
            SearchResultAdapter plAdapter = new SearchResultAdapter();
            plAdapter.setCustomSourceLabel(playlist.isLiked()
                    ? LocaleController.getString(R.string.LagramMusicLikedSongs)
                    : playlist.name);
            plAdapter.setOnTrackClicked((list, idx, lbl) -> {
                sheet.dismiss();
                if (callbacks != null) callbacks.onPlayTracks(list, idx, lbl);
            });
            plAdapter.submit(playlist.tracks);
            rv.setAdapter(plAdapter);
            root.addView(rv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(AndroidUtilities.dp(360), AndroidUtilities.dp(64 * playlist.tracks.size()))));
        }

        sheet.setCustomView(root);
        sheet.show();
    }

    // ==================== Hub Adapter ====================

    private final class HubAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private final ArrayList<HubItem> items = new ArrayList<>();

        void submit(List<HubItem> next) {
            final List<HubItem> oldList = new ArrayList<>(items);
            final List<HubItem> newList = new ArrayList<>(next);
            DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return oldList.size(); }
                @Override public int getNewListSize() { return newList.size(); }
                @Override public boolean areItemsTheSame(int o, int n) {
                    return oldList.get(o).id.equals(newList.get(n).id);
                }
                @Override public boolean areContentsTheSame(int o, int n) {
                    HubItem a = oldList.get(o);
                    HubItem b = newList.get(n);
                    if (a.type != b.type || a.count != b.count) return false;
                    if (!TextUtils.equals(a.title, b.title)) return false;
                    if (a.type == TYPE_CHAT_TRACK) {
                        return a.track != null && a.track.equals(b.track);
                    }
                    return a.type == TYPE_HEADER || a.type == TYPE_CHIPS || a.type == TYPE_EMPTY_HINT;
                }
            });
            items.clear();
            items.addAll(newList);
            diff.dispatchUpdatesTo(this);
        }

        @Override
        public int getItemViewType(int position) {
            return items.get(position).type;
        }

        void notifyTrackActiveChanged(String oldKey, String newKey) {
            for (int i = 0; i < items.size(); i++) {
                HubItem it = items.get(i);
                if (it.type == TYPE_CHAT_TRACK && it.track != null) {
                    String k = it.track.key();
                    if (TextUtils.equals(k, oldKey) || TextUtils.equals(k, newKey)) {
                        notifyItemChanged(i);
                    }
                }
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            switch (viewType) {
                case TYPE_HEADER:
                    return new HeaderVH(ctx);
                case TYPE_CHIPS:
                    return new ChipsVH(ctx);
                case TYPE_LIKED_HERO:
                    return new LikedHeroVH(ctx);
                case TYPE_SECTION_TITLE:
                    return new SectionTitleVH(ctx);
                case TYPE_CAROUSEL_TRACKS:
                    return new TrackCarouselVH(ctx);
                case TYPE_CAROUSEL_PLAYLISTS:
                    return new PlaylistCarouselVH(ctx);
                case TYPE_EMPTY_HINT:
                    return new EmptyHintVH(ctx);
                default:
                    return new ChatTrackVH(ctx);
            }
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            HubItem item = items.get(position);
            if (holder instanceof HeaderVH) {
                ((HeaderVH) holder).bind();
            } else if (holder instanceof ChipsVH) {
                ((ChipsVH) holder).bind();
            } else if (holder instanceof LikedHeroVH) {
                ((LikedHeroVH) holder).bind(item.count);
            } else if (holder instanceof SectionTitleVH) {
                ((SectionTitleVH) holder).bind(item.title);
            } else if (holder instanceof TrackCarouselVH) {
                ((TrackCarouselVH) holder).bind(item.tracks, item.title);
            } else if (holder instanceof PlaylistCarouselVH) {
                ((PlaylistCarouselVH) holder).bind(item.playlists);
            } else if (holder instanceof ChatTrackVH) {
                ((ChatTrackVH) holder).bind(item.track, item.chatIndex);
            } else if (holder instanceof EmptyHintVH) {
                ((EmptyHintVH) holder).bind(item.title);
            }
        }

        @Override
        public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
            if (holder instanceof ChatTrackVH) {
                LagramArtworkPipeline.clearBinding(((ChatTrackVH) holder).cover);
            }
        }
    }

    // ==================== Hub ViewHolders ====================

    private final class HeaderVH extends RecyclerView.ViewHolder {
        final TextView title;
        final LinearLayout searchPill;
        final TextView searchHint;
        final ImageView refreshBtn;
        final ImageView addPlaylistBtn;
        final LagramMusicSurface searchBg = new LagramMusicSurface(LagramMusicSurface.MODE_SEARCH_PILL);
        final LagramMusicSurface orbBg1 = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);
        final LagramMusicSurface orbBg2 = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);

        HeaderVH(Context ctx) {
            super(new LinearLayout(ctx));
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(6), AndroidUtilities.dp(16), AndroidUtilities.dp(8));
            root.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout top = new LinearLayout(ctx);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            title = new TextView(ctx);
            title.setText(LocaleController.getString(R.string.LagramTabMusic));
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 28);
            title.setTypeface(AndroidUtilities.bold());
            top.addView(title, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            refreshBtn = new ImageView(ctx);
            refreshBtn.setBackground(orbBg1);
            refreshBtn.setPadding(AndroidUtilities.dp(9), AndroidUtilities.dp(9), AndroidUtilities.dp(9), AndroidUtilities.dp(9));
            refreshBtn.setOnClickListener(v -> {
                if (callbacks != null) callbacks.onRequestRefreshChats();
            });
            top.addView(refreshBtn, LayoutHelper.createLinear(38, 38, 0, 0, 8, 0));

            addPlaylistBtn = new ImageView(ctx);
            addPlaylistBtn.setBackground(orbBg2);
            addPlaylistBtn.setPadding(AndroidUtilities.dp(9), AndroidUtilities.dp(9), AndroidUtilities.dp(9), AndroidUtilities.dp(9));
            addPlaylistBtn.setOnClickListener(v -> LagramMusicEngine.get().showCreatePlaylistDialog(ctx, repo::createPlaylist));
            top.addView(addPlaylistBtn, LayoutHelper.createLinear(38, 38));

            root.addView(top, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            searchPill = new LinearLayout(ctx);
            searchPill.setOrientation(LinearLayout.HORIZONTAL);
            searchPill.setGravity(Gravity.CENTER_VERTICAL);
            searchPill.setBackground(searchBg);
            searchPill.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(11), AndroidUtilities.dp(14), AndroidUtilities.dp(11));
            searchPill.setOnClickListener(v -> openSearchOverlay());

            ImageView sIcon = new ImageView(ctx);
            sIcon.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_SEARCH, 0xFF94A3B8));
            searchPill.addView(sIcon, LayoutHelper.createLinear(18, 18, 0, 0, 10, 0));

            searchHint = new TextView(ctx);
            searchHint.setText(LocaleController.getString(R.string.LagramMusicSearchHint));
            searchHint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            searchPill.addView(searchHint, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            root.addView(searchPill, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 0));
        }

        void bind() {
            boolean pearl = LagramConfig.isPearlV4DefaultStyle();
            int fg = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
            int sub = ColorUtils.setAlphaComponent(fg, 155);
            title.setTextColor(fg);
            searchHint.setTextColor(sub);
            searchBg.setStyle(dark, pearl, accentColor);
            orbBg1.setStyle(dark, pearl, accentColor);
            orbBg2.setStyle(dark, pearl, accentColor);
            refreshBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_REPEAT, orbBg1.contentColor(fg)));
            addPlaylistBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_PLUS, orbBg2.contentColor(fg)));
        }
    }

    private final class ChipsVH extends RecyclerView.ViewHolder {
        final TextView chipAll;
        final TextView chipLagram;
        final TextView chipSc;
        final TextView chipYtm;

        ChipsVH(Context ctx) {
            super(new HorizontalScrollView(ctx));
            HorizontalScrollView hsv = (HorizontalScrollView) itemView;
            hsv.setHorizontalScrollBarEnabled(false);
            hsv.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(2), AndroidUtilities.dp(16), AndroidUtilities.dp(10));

            chipAll = makeChip(ctx, LocaleController.getString(R.string.LagramMusicAll), LagramOnlineMusicService.SOURCE_ALL);
            chipLagram = makeChip(ctx, LocaleController.getString(R.string.LagramMusicSourceLagram), LagramMusicTrack.SOURCE_TELEGRAM);
            chipSc = makeChip(ctx, LocaleController.getString(R.string.LagramMusicSourceSoundCloud), LagramOnlineMusicService.SOURCE_SOUNDCLOUD);
            chipYtm = makeChip(ctx, LocaleController.getString(R.string.LagramMusicSourceYouTubeMusic), LagramOnlineMusicService.SOURCE_YOUTUBE_MUSIC);

            row.addView(chipAll, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
            row.addView(chipLagram, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
            row.addView(chipSc, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
            row.addView(chipYtm, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            hsv.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        private TextView makeChip(Context ctx, String label, String key) {
            TextView tv = new TextView(ctx);
            tv.setText(label);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            tv.setTypeface(AndroidUtilities.bold());
            tv.setPadding(AndroidUtilities.dp(13), AndroidUtilities.dp(7), AndroidUtilities.dp(13), AndroidUtilities.dp(7));
            tv.setOnClickListener(v -> {
                selectedSource = key;
                bind();
                updateSearchChipStyles();
                if (!LagramOnlineMusicService.SOURCE_ALL.equals(key) && !LagramMusicTrack.SOURCE_TELEGRAM.equals(key)) {
                    openSearchOverlay();
                }
            });
            return tv;
        }

        void bind() {
            styleChip(chipAll, LagramOnlineMusicService.SOURCE_ALL.equals(selectedSource));
            styleChip(chipLagram, LagramMusicTrack.SOURCE_TELEGRAM.equals(selectedSource));
            styleChip(chipSc, LagramOnlineMusicService.SOURCE_SOUNDCLOUD.equals(selectedSource));
            styleChip(chipYtm, LagramOnlineMusicService.SOURCE_YOUTUBE_MUSIC.equals(selectedSource));
        }

        private void styleChip(TextView tv, boolean active) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(AndroidUtilities.dp(16));
            int fg = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
            if (LagramConfig.isMaterialExpressiveEnabled()) {
                org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                        org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
                bg.setColor(active ? m3.secondaryContainer(dark) : m3.surfaceContainerHigh(dark));
                tv.setTextColor(active ? m3.onSecondaryContainer(dark) : m3.onSurface(dark));
            } else if (LagramGraphite.enabled()) {
                bg.setColor(active ? LagramGraphite.selected(dark) : LagramGraphite.surface(dark));
                tv.setTextColor(active ? LagramGraphite.ink(dark) : LagramGraphite.secondary(dark));
            } else if (active) {
                bg.setColor(accentColor);
                tv.setTextColor(ColorUtils.calculateLuminance(accentColor) > 0.45 ? 0xFF0E1117 : Color.WHITE);
            } else {
                bg.setColor(ColorUtils.setAlphaComponent(fg, dark ? 20 : 12));
                tv.setTextColor(ColorUtils.setAlphaComponent(fg, 200));
            }
            tv.setBackground(bg);
        }
    }

    private final class LikedHeroVH extends RecyclerView.ViewHolder {
        final LinearLayout card;
        final TextView title;
        final TextView sub;
        final ImageView playBtn;

        LikedHeroVH(Context ctx) {
            super(new FrameLayout(ctx));
            FrameLayout wrap = (FrameLayout) itemView;
            wrap.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(4), AndroidUtilities.dp(16), AndroidUtilities.dp(12));
            wrap.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(16), AndroidUtilities.dp(16), AndroidUtilities.dp(16));
            card.setOnClickListener(v -> showPlaylistDialog(repo.getLikedSnapshot()));

            ImageView heart = new ImageView(ctx);
            heart.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_HEART_FILL, Color.WHITE));
            card.addView(heart, LayoutHelper.createLinear(28, 28, 0, 0, 14, 0));

            LinearLayout texts = new LinearLayout(ctx);
            texts.setOrientation(LinearLayout.VERTICAL);
            title = new TextView(ctx);
            title.setText(LocaleController.getString(R.string.LagramMusicLikedSongs));
            title.setTextColor(Color.WHITE);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
            title.setTypeface(AndroidUtilities.bold());
            texts.addView(title);

            sub = new TextView(ctx);
            sub.setTextColor(0xDDF8FAFC);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            texts.addView(sub, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
            card.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            playBtn = new ImageView(ctx);
            playBtn.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(10), AndroidUtilities.dp(10), AndroidUtilities.dp(10));
            playBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_PLAY, Color.WHITE));
            playBtn.setOnClickListener(v -> {
                Playlist liked = repo.getLikedSnapshot();
                if (!liked.tracks.isEmpty() && callbacks != null) {
                    callbacks.onPlayTracks(liked.tracks, 0, LocaleController.getString(R.string.LagramMusicLikedSongs));
                }
            });
            card.addView(playBtn, LayoutHelper.createLinear(40, 40));

            wrap.addView(card, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        void bind(int count) {
            sub.setText(count == 1
                    ? LocaleController.formatString(R.string.LagramMusicSongOne, 1)
                    : LocaleController.formatString(R.string.LagramMusicSongsMany, count));
            int c1 = ColorUtils.blendARGB(accentColor, 0xFF7C3AED, 0.35f);
            int c2 = ColorUtils.blendARGB(accentColor, 0xFF0F172A, 0.45f);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
            bg.setCornerRadius(AndroidUtilities.dp(20));
            card.setBackground(bg);

            GradientDrawable playBg = new GradientDrawable();
            playBg.setShape(GradientDrawable.OVAL);
            playBg.setColor(0x38FFFFFF);
            playBtn.setBackground(playBg);
        }
    }

    private final class SectionTitleVH extends RecyclerView.ViewHolder {
        final TextView title;

        SectionTitleVH(Context ctx) {
            super(new TextView(ctx));
            title = (TextView) itemView;
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
            title.setTypeface(AndroidUtilities.bold());
            title.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(6));
            title.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void bind(String text) {
            title.setText(text);
            title.setTextColor(dark ? 0xFFF8FAFC : 0xFF0F172A);
        }
    }

    private final class TrackCarouselVH extends RecyclerView.ViewHolder {
        final RecyclerView rv;
        final HorizontalTrackAdapter adapter;

        TrackCarouselVH(Context ctx) {
            super(new RecyclerView(ctx));
            rv = (RecyclerView) itemView;
            rv.setLayoutManager(new LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false));
            rv.setRecycledViewPool(sharedCarouselPool);
            rv.setItemAnimator(null);
            rv.setClipToPadding(false);
            rv.setPadding(AndroidUtilities.dp(16), 0, AndroidUtilities.dp(16), AndroidUtilities.dp(8));
            rv.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(172)));
            adapter = new HorizontalTrackAdapter();
            rv.setAdapter(adapter);
        }

        void bind(List<LagramMusicTrack> list, String label) {
            adapter.submit(list, label);
        }
    }

    private final class HorizontalTrackAdapter extends RecyclerView.Adapter<HorizontalTrackAdapter.CardVH> {
        private final ArrayList<LagramMusicTrack> list = new ArrayList<>();
        private String label = "";

        void submit(List<LagramMusicTrack> next, String lbl) {
            label = lbl != null ? lbl : "";
            list.clear();
            if (next != null) list.addAll(next);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public CardVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(AndroidUtilities.dp(116), ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = AndroidUtilities.dp(12);
            card.setLayoutParams(lp);

            BackupImageView cover = new BackupImageView(ctx);
            cover.setRoundRadius(AndroidUtilities.dp(14));
            card.addView(cover, LayoutHelper.createLinear(116, 116));

            TextView t = new TextView(ctx);
            t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            t.setTypeface(AndroidUtilities.bold());
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(t, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));

            TextView a = new TextView(ctx);
            a.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
            a.setSingleLine(true);
            a.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(a, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));

            return new CardVH(card, cover, t, a);
        }

        @Override
        public void onBindViewHolder(@NonNull CardVH h, int pos) {
            LagramMusicTrack track = list.get(pos);
            int fg = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
            h.title.setText(track.title);
            h.title.setTextColor(fg);
            h.artist.setText(!TextUtils.isEmpty(track.artist) ? track.artist : LocaleController.getString(R.string.LagramMusicUnknownArtist));
            h.artist.setTextColor(ColorUtils.setAlphaComponent(fg, 160));
            LagramArtworkPipeline.bindCover(h.cover, track, null, AndroidUtilities.dp(140), AndroidUtilities.dp(14), dark, accentColor);
            h.itemView.setOnClickListener(v -> {
                int p = h.getAdapterPosition();
                if (p >= 0 && p < list.size() && callbacks != null) {
                    callbacks.onPlayTracks(list, p, label);
                }
            });
        }

        @Override
        public void onViewRecycled(@NonNull CardVH h) {
            LagramArtworkPipeline.clearBinding(h.cover);
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        final class CardVH extends RecyclerView.ViewHolder {
            final BackupImageView cover;
            final TextView title;
            final TextView artist;

            CardVH(View root, BackupImageView cover, TextView title, TextView artist) {
                super(root);
                this.cover = cover;
                this.title = title;
                this.artist = artist;
            }
        }
    }

    private final class PlaylistCarouselVH extends RecyclerView.ViewHolder {
        final RecyclerView rv;
        final PlaylistCarouselAdapter adapter;

        PlaylistCarouselVH(Context ctx) {
            super(new RecyclerView(ctx));
            rv = (RecyclerView) itemView;
            rv.setLayoutManager(new LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false));
            rv.setItemAnimator(null);
            rv.setClipToPadding(false);
            rv.setPadding(AndroidUtilities.dp(16), 0, AndroidUtilities.dp(16), AndroidUtilities.dp(8));
            rv.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(92)));
            adapter = new PlaylistCarouselAdapter();
            rv.setAdapter(adapter);
        }

        void bind(List<Playlist> list) {
            adapter.submit(list);
        }
    }

    private final class PlaylistCarouselAdapter extends RecyclerView.Adapter<PlaylistCarouselAdapter.PVH> {
        private final ArrayList<Playlist> list = new ArrayList<>();

        void submit(List<Playlist> next) {
            list.clear();
            if (next != null) list.addAll(next);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public PVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(12), AndroidUtilities.dp(14), AndroidUtilities.dp(12));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(AndroidUtilities.dp(150), AndroidUtilities.dp(76));
            lp.rightMargin = AndroidUtilities.dp(10);
            card.setLayoutParams(lp);

            TextView name = new TextView(ctx);
            name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            name.setTypeface(AndroidUtilities.bold());
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(name);

            TextView cnt = new TextView(ctx);
            cnt.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            card.addView(cnt, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));

            return new PVH(card, name, cnt);
        }

        @Override
        public void onBindViewHolder(@NonNull PVH h, int pos) {
            Playlist pl = list.get(pos);
            int fg = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(AndroidUtilities.dp(16));
            bg.setColor(LagramGraphite.enabled() ? LagramGraphite.surface(dark) : ColorUtils.setAlphaComponent(accentColor, dark ? 42 : 24));
            h.itemView.setBackground(bg);

            h.name.setText(pl.name);
            h.name.setTextColor(fg);
            int c = pl.tracks.size();
            h.cnt.setText(c == 1
                    ? LocaleController.formatString(R.string.LagramMusicSongOne, 1)
                    : LocaleController.formatString(R.string.LagramMusicSongsMany, c));
            h.cnt.setTextColor(LagramGraphite.enabled() ? LagramGraphite.secondary(dark) : ColorUtils.setAlphaComponent(fg, 165));
            h.itemView.setOnClickListener(v -> showPlaylistDialog(pl));
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        final class PVH extends RecyclerView.ViewHolder {
            final TextView name;
            final TextView cnt;

            PVH(View root, TextView name, TextView cnt) {
                super(root);
                this.name = name;
                this.cnt = cnt;
            }
        }
    }

    private final class ChatTrackVH extends RecyclerView.ViewHolder {
        final BackupImageView cover;
        final TextView title;
        final TextView sub;
        final ImageView more;

        ChatTrackVH(Context ctx) {
            super(new LinearLayout(ctx));
            LinearLayout row = (LinearLayout) itemView;
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(7), AndroidUtilities.dp(12), AndroidUtilities.dp(7));
            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(64)));

            cover = new BackupImageView(ctx);
            cover.setRoundRadius(AndroidUtilities.dp(10));
            row.addView(cover, LayoutHelper.createLinear(48, 48, 0, 0, 12, 0));

            LinearLayout texts = new LinearLayout(ctx);
            texts.setOrientation(LinearLayout.VERTICAL);

            title = new TextView(ctx);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            title.setTypeface(AndroidUtilities.bold());
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(title);

            sub = new TextView(ctx);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(sub, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
            row.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            more = new ImageView(ctx);
            more.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8));
            row.addView(more, LayoutHelper.createLinear(36, 36));
        }

        void bind(LagramMusicTrack t, int chatIdx) {
            if (t == null) return;
            boolean active = TextUtils.equals(activePlayingKey, t.key());
            int fg = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
            int subColor = ColorUtils.setAlphaComponent(fg, 165);

            title.setText(!TextUtils.isEmpty(t.title) ? t.title : LocaleController.getString(R.string.LagramMusicUnknownTitle));
            title.setTextColor(active ? accentColor : fg);
            String artist = !TextUtils.isEmpty(t.artist) ? t.artist : LocaleController.getString(R.string.LagramMusicUnknownArtist);
            String dur = t.formatDuration();
            sub.setText(dur.isEmpty() ? artist : (artist + " • " + dur));
            sub.setTextColor(active ? ColorUtils.setAlphaComponent(accentColor, 200) : subColor);
            more.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_PLAYLIST_ADD, subColor));
            more.setOnClickListener(v -> LagramMusicEngine.get().showAddToPlaylistSheet(getContext(), t));

            LagramArtworkPipeline.bindCover(cover, t, null, AndroidUtilities.dp(96), AndroidUtilities.dp(10), dark, accentColor);

            itemView.setOnClickListener(v -> {
                if (callbacks != null && chatIdx >= 0 && chatIdx < chatTracks.size()) {
                    callbacks.onPlayTracks(chatTracks, chatIdx, LocaleController.getString(R.string.LagramMusicFromChats));
                }
            });
        }
    }

    private final class EmptyHintVH extends RecyclerView.ViewHolder {
        final TextView tv;

        EmptyHintVH(Context ctx) {
            super(new TextView(ctx));
            tv = (TextView) itemView;
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(24), AndroidUtilities.dp(24), AndroidUtilities.dp(24));
            tv.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void bind(String text) {
            tv.setText(text);
            tv.setTextColor(ColorUtils.setAlphaComponent(dark ? 0xFFF8FAFC : 0xFF0F172A, 150));
        }
    }

    // ==================== Search / Playlist Result Adapter ====================

    private interface TrackClickCallback {
        void onClick(List<LagramMusicTrack> list, int idx, String label);
    }

    private final class SearchResultAdapter extends RecyclerView.Adapter<SearchResultAdapter.SVH> {
        private final ArrayList<LagramMusicTrack> items = new ArrayList<>();
        private String customSourceLabel = null;
        private TrackClickCallback customClick = null;

        void setCustomSourceLabel(String lbl) {
            this.customSourceLabel = lbl;
        }

        void setOnTrackClicked(TrackClickCallback cb) {
            this.customClick = cb;
        }

        void submit(List<LagramMusicTrack> next) {
            final List<LagramMusicTrack> oldList = new ArrayList<>(items);
            final List<LagramMusicTrack> newList = next != null ? new ArrayList<>(next) : Collections.emptyList();
            DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return oldList.size(); }
                @Override public int getNewListSize() { return newList.size(); }
                @Override public boolean areItemsTheSame(int o, int n) {
                    return oldList.get(o).key().equals(newList.get(n).key());
                }
                @Override public boolean areContentsTheSame(int o, int n) {
                    return oldList.get(o).equals(newList.get(n));
                }
            });
            items.clear();
            items.addAll(newList);
            diff.dispatchUpdatesTo(this);
        }

        @NonNull
        @Override
        public SVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(7), AndroidUtilities.dp(6), AndroidUtilities.dp(7));
            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(62)));

            BackupImageView cover = new BackupImageView(ctx);
            cover.setRoundRadius(AndroidUtilities.dp(10));
            row.addView(cover, LayoutHelper.createLinear(46, 46, 0, 0, 12, 0));

            LinearLayout texts = new LinearLayout(ctx);
            texts.setOrientation(LinearLayout.VERTICAL);

            TextView title = new TextView(ctx);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            title.setTypeface(AndroidUtilities.bold());
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(title);

            TextView sub = new TextView(ctx);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(sub, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

            row.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
            return new SVH(row, cover, title, sub);
        }

        @Override
        public void onBindViewHolder(@NonNull SVH h, int position) {
            LagramMusicTrack t = items.get(position);
            int fg = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
            int subColor = ColorUtils.setAlphaComponent(fg, 165);
            h.title.setText(t.title);
            h.title.setTextColor(fg);
            String artist = !TextUtils.isEmpty(t.artist) ? t.artist : LocaleController.getString(R.string.LagramMusicUnknownArtist);
            String dur = t.formatDuration();
            h.sub.setText(dur.isEmpty() ? artist : (artist + " • " + dur));
            h.sub.setTextColor(subColor);
            LagramArtworkPipeline.bindCover(h.cover, t, null, AndroidUtilities.dp(92), AndroidUtilities.dp(10), dark, accentColor);

            h.itemView.setOnClickListener(v -> {
                int p = h.getAdapterPosition();
                if (p < 0 || p >= items.size()) return;
                String lbl = customSourceLabel != null ? customSourceLabel : LocaleController.getString(R.string.LagramMusicOnline);
                ArrayList<LagramMusicTrack> snapshot = new ArrayList<>(items);
                if (customClick != null) {
                    customClick.onClick(snapshot, p, lbl);
                } else if (callbacks != null) {
                    callbacks.onPlayTracks(snapshot, p, lbl);
                    closeSearchOverlay();
                }
            });
        }

        @Override
        public void onViewRecycled(@NonNull SVH holder) {
            LagramArtworkPipeline.clearBinding(holder.cover);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class SVH extends RecyclerView.ViewHolder {
            final BackupImageView cover;
            final TextView title;
            final TextView sub;

            SVH(View root, BackupImageView cover, TextView title, TextView sub) {
                super(root);
                this.cover = cover;
                this.title = title;
                this.sub = sub;
            }
        }
    }
}
