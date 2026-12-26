package org.telegram.ui.Components.music;

import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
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
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.blur3.drawable.PearlV4;
import org.telegram.ui.Components.music.MargyMusicModels.OnlineProvider;
import org.telegram.ui.Components.music.MargyMusicModels.PlaybackHost;
import org.telegram.ui.Components.music.MargyMusicModels.Playlist;
import org.telegram.ui.Components.music.MargyMusicModels.Track;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pantalla completa **"Music"** con paridad 1:1 con Margy Gram:
 * - Header "Music" + bolita `+`
 * - Píldora de búsqueda -> modo búsqueda a pantalla completa con 3 fuentes (`Lagram`, `SoundCloud`, `YouTube Music`)
 * - Tarjeta hero `Liked songs`
 * - Carrusel horizontal `Recently played` con portadas cuadradas reales y botón `All`
 * - Carrusel horizontal `Playlists` (`New playlist` + listas del usuario)
 * - Carrusel horizontal `For you` con portadas cuadradas reales y botón `Refresh`
 * - Lista agrupada `From your chats` con portadas reales
 * - Mini reproductor flotante adaptado a **PearlV4** (Grafito/Pearl) y **Material 3 Expressive**
 */
public class MargyMusicHubView extends FrameLayout {

    public interface PlaylistClickListener {
        void onOpenPlaylist(Playlist playlist);
    }

    public interface OpenPlayerListener {
        void onOpenFullPlayer();
    }

    private static final int SEARCH_SRC_LAGRAM = 0;
    private static final int SEARCH_SRC_SOUNDCLOUD = 1;
    private static final int SEARCH_SRC_YTM = 2;
    private static final int CHAT_PAGE_SIZE = 30;

    private final float density;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final MargyMusicStore store;
    private final MargyLyricsEngine lyricsEngine;
    private final PlaybackHost playbackHost;
    private OnlineProvider onlineProvider;
    private PlaylistClickListener playlistClickListener;
    private OpenPlayerListener openPlayerListener;

    // Home view
    private final ScrollView scrollView;
    private final LinearLayout contentStack;
    private final TextView headerTitleView;
    private final FrameLayout addBtn;
    private final MargySurfaceDrawable addBtnBg;
    private final ImageView addBtnIcon;
    private final LinearLayout searchTriggerBox;
    private final MargySurfaceDrawable searchTriggerBg;
    private final ImageView searchTriggerIcon;
    private final TextView searchTriggerHint;
    private final LikedCardView likedCard;
    private final TextView likedSubView;

    private final LinearLayout recentSectionHeader;
    private final HorizontalScrollView recentScroll;
    private final LinearLayout recentRow;

    private final HorizontalScrollView playlistsScroll;
    private final LinearLayout playlistRow;

    private final HorizontalScrollView forYouScroll;
    private final LinearLayout forYouRow;

    private final LinearLayout chatsContainer;
    private final ArrayList<TextView> sectionTitles = new ArrayList<>();
    private final ArrayList<TextView> sectionActions = new ArrayList<>();

    // Full-screen Search mode overlay
    private final LinearLayout searchOverlay;
    private final FrameLayout searchBackBtn;
    private final MargySurfaceDrawable searchBackBg;
    private final ImageView searchBackIcon;
    private final LinearLayout searchInputBox;
    private final MargySurfaceDrawable searchInputBg;
    private final EditText searchInput;
    private final HorizontalScrollView searchPillsScroll;
    private final LinearLayout searchPillsRow;
    private final TextView[] sourcePills = new TextView[3];
    private final MargySurfaceDrawable[] sourcePillBgs = new MargySurfaceDrawable[3];
    private final ScrollView searchResultsScroll;
    private final LinearLayout searchResultsContainer;
    private final TextView searchEmptyView;
    private boolean searchModeActive = false;
    private int activeSearchSource = SEARCH_SRC_LAGRAM;
    private int searchSeq = 0;
    private Runnable pendingSearchRunnable;

    // Mini player
    private final MargyMiniPlayerView miniPlayer;
    private boolean imeVisible = false;
    private int topInsetPx = 0;
    private int bottomInsetPx = 0;

    private final ArrayList<Track> chatTracks = new ArrayList<>();
    private final ArrayList<Track> forYouTracks = new ArrayList<>();
    private String currentQuery = "";

    private int bgColor = 0xFF141517;
    private int cardColor = 0xFF202226;
    private int textColor = 0xFFF2F4F7;
    private int subColor = 0xFF9AA1AC;
    private int accentColor = 0xFF5AD6C6;
    private int onAccentColor = 0xFF08201C;
    private boolean darkMode = true;
    private boolean pearlV4Style = true;
    private boolean styleApplied = false;
    private int renderedChatCount = 0;

    private final Runnable storeListener = this::refreshStoreDrivenSections;

    public MargyMusicHubView(Context context, PlaybackHost playbackHost) {
        super(context);
        this.density = context.getResources().getDisplayMetrics().density;
        this.playbackHost = playbackHost;
        this.store = MargyMusicStore.get(context);
        this.lyricsEngine = MargyPlayerLauncher.getLyricsEngine(context);
        setBackgroundColor(bgColor);
        setClipChildren(false);
        setClipToPadding(false);

        // ---- HOME VIEW ----
        scrollView = new ScrollView(context);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setClipToPadding(false);

        contentStack = new LinearLayout(context);
        contentStack.setOrientation(LinearLayout.VERTICAL);
        contentStack.setPadding(0, dp(18f), 0, dp(112f));

        scrollView.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (renderedChatCount < chatTracks.size() && contentStack != null) {
                int contentBottom = contentStack.getHeight();
                int visibleBottom = scrollY + scrollView.getHeight();
                if (contentBottom > 0 && visibleBottom >= contentBottom - dp(420f)) {
                    appendNextChatPage();
                }
            }
        });

        // 1. Header: "Music" + bolita '+'
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18f), dp(8f), dp(16f), dp(14f));
        header.setClipChildren(false);
        header.setClipToPadding(false);

        headerTitleView = new TextView(context);
        headerTitleView.setText(LocaleController.getString(R.string.LagramTabMusic));
        headerTitleView.setTextColor(textColor);
        headerTitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 28f);
        headerTitleView.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        header.addView(headerTitleView, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        addBtn = new FrameLayout(context);
        addBtnBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_PRIMARY);
        addBtnBg.setStyle(darkMode, pearlV4Style, accentColor);
        addBtn.setBackground(addBtnBg);
        addBtn.setClickable(true);
        addBtn.setFocusable(true);
        addBtnIcon = new ImageView(context);
        addBtnIcon.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_PLUS, accentColor));
        addBtn.addView(addBtnIcon, new FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER));
        addBtn.setOnClickListener(v -> promptCreatePlaylist());
        header.addView(addBtn, new LinearLayout.LayoutParams(dp(42f), dp(42f)));
        contentStack.addView(header);

        // 2. Search pill trigger -> abre modo búsqueda a pantalla completa
        searchTriggerBox = new LinearLayout(context);
        searchTriggerBox.setOrientation(LinearLayout.HORIZONTAL);
        searchTriggerBox.setGravity(Gravity.CENTER_VERTICAL);
        searchTriggerBox.setPadding(dp(16f), 0, dp(16f), 0);
        searchTriggerBox.setClickable(true);
        searchTriggerBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_SEARCH_PILL);
        searchTriggerBg.setStyle(darkMode, pearlV4Style, accentColor);
        searchTriggerBox.setBackground(searchTriggerBg);
        searchTriggerBox.setOnClickListener(v -> openSearchMode());

        searchTriggerIcon = new ImageView(context);
        searchTriggerIcon.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_SEARCH, subColor));
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(dp(20f), dp(20f));
        siLp.rightMargin = dp(10f);
        searchTriggerBox.addView(searchTriggerIcon, siLp);

        searchTriggerHint = new TextView(context);
        searchTriggerHint.setText(LocaleController.getString(R.string.LagramMusicSearchHint));
        searchTriggerHint.setTextColor(subColor);
        searchTriggerHint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
        searchTriggerHint.setSingleLine(true);
        searchTriggerBox.addView(searchTriggerHint, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(48f));
        sbLp.setMargins(dp(16f), 0, dp(16f), dp(16f));
        contentStack.addView(searchTriggerBox, sbLp);

        // 3. Liked songs gradient card
        likedCard = new LikedCardView(context);
        likedSubView = likedCard.subtitle;
        likedCard.setOnClickListener(v -> {
            if (playlistClickListener != null) playlistClickListener.onOpenPlaylist(store.getLiked());
        });
        contentStack.addView(likedCard, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(112f)));

        // 4. Recently played horizontal square carousel + "All"
        recentSectionHeader = makeSectionHeader(
                LocaleController.getString(R.string.LagramMusicRecentlyPlayed),
                LocaleController.getString(R.string.LagramMusicAll),
                v -> showAllRecentDialog()
        );
        contentStack.addView(recentSectionHeader);
        recentScroll = new HorizontalScrollView(context);
        recentScroll.setHorizontalScrollBarEnabled(false);
        recentRow = new LinearLayout(context);
        recentRow.setOrientation(LinearLayout.HORIZONTAL);
        recentRow.setPadding(dp(16f), dp(4f), dp(16f), dp(10f));
        recentScroll.addView(recentRow);
        contentStack.addView(recentScroll);

        // 5. Playlists carousel
        contentStack.addView(makeSectionHeader(LocaleController.getString(R.string.LagramMusicPlaylists), null, null));
        playlistsScroll = new HorizontalScrollView(context);
        playlistsScroll.setHorizontalScrollBarEnabled(false);
        playlistRow = new LinearLayout(context);
        playlistRow.setOrientation(LinearLayout.HORIZONTAL);
        playlistRow.setPadding(dp(16f), dp(4f), dp(16f), dp(10f));
        playlistsScroll.addView(playlistRow);
        contentStack.addView(playlistsScroll);

        // 6. For you horizontal square carousel + "Refresh"
        contentStack.addView(makeSectionHeader(
                LocaleController.getString(R.string.LagramMusicForYou),
                LocaleController.getString(R.string.LagramMusicRefresh),
                v -> refreshForYou()
        ));
        forYouScroll = new HorizontalScrollView(context);
        forYouScroll.setHorizontalScrollBarEnabled(false);
        forYouRow = new LinearLayout(context);
        forYouRow.setOrientation(LinearLayout.HORIZONTAL);
        forYouRow.setPadding(dp(16f), dp(4f), dp(16f), dp(10f));
        forYouScroll.addView(forYouRow);
        contentStack.addView(forYouScroll);

        // 7. From your chats
        contentStack.addView(makeSectionHeader(LocaleController.getString(R.string.LagramMusicFromChats), null, null));
        chatsContainer = new LinearLayout(context);
        chatsContainer.setOrientation(LinearLayout.VERTICAL);
        contentStack.addView(chatsContainer);

        scrollView.addView(contentStack);
        addView(scrollView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // ---- FULL-SCREEN SEARCH OVERLAY ----
        searchOverlay = new LinearLayout(context);
        searchOverlay.setOrientation(LinearLayout.VERTICAL);
        searchOverlay.setBackgroundColor(bgColor);
        searchOverlay.setVisibility(GONE);
        searchOverlay.setClickable(true);

        LinearLayout searchTop = new LinearLayout(context);
        searchTop.setOrientation(LinearLayout.HORIZONTAL);
        searchTop.setGravity(Gravity.CENTER_VERTICAL);
        searchTop.setPadding(dp(14f), dp(10f), dp(16f), dp(10f));

        searchBackBtn = new FrameLayout(context);
        searchBackBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_SECONDARY);
        searchBackBg.setStyle(darkMode, pearlV4Style, accentColor);
        searchBackBtn.setBackground(searchBackBg);
        searchBackBtn.setClickable(true);
        searchBackIcon = new ImageView(context);
        searchBackIcon.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_BACK, textColor));
        searchBackBtn.addView(searchBackIcon, new FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER));
        searchBackBtn.setOnClickListener(v -> closeSearchMode());
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(42f), dp(42f));
        backLp.rightMargin = dp(10f);
        searchTop.addView(searchBackBtn, backLp);

        searchInputBox = new LinearLayout(context);
        searchInputBox.setOrientation(LinearLayout.HORIZONTAL);
        searchInputBox.setGravity(Gravity.CENTER_VERTICAL);
        searchInputBox.setPadding(dp(16f), 0, dp(14f), 0);
        searchInputBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_SEARCH_PILL);
        searchInputBg.setStyle(darkMode, pearlV4Style, accentColor);
        searchInputBg.setFocused(true);
        searchInputBox.setBackground(searchInputBg);

        searchInput = new EditText(context);
        searchInput.setBackground(null);
        searchInput.setHint(LocaleController.getString(R.string.LagramMusicSearchHint));
        searchInput.setHintTextColor(subColor);
        searchInput.setTextColor(textColor);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
        searchInput.setSingleLine(true);
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                currentQuery = s != null ? s.toString().trim() : "";
                scheduleSearch();
            }
        });
        searchInputBox.addView(searchInput, new LinearLayout.LayoutParams(0, dp(46f), 1f));
        searchTop.addView(searchInputBox, new LinearLayout.LayoutParams(0, dp(46f), 1f));
        searchOverlay.addView(searchTop);

        // 3 píldoras de fuente: Lagram | SoundCloud | YouTube Music
        searchPillsScroll = new HorizontalScrollView(context);
        searchPillsScroll.setHorizontalScrollBarEnabled(false);
        searchPillsRow = new LinearLayout(context);
        searchPillsRow.setOrientation(LinearLayout.HORIZONTAL);
        searchPillsRow.setPadding(dp(16f), dp(2f), dp(16f), dp(12f));

        String[] pillLabels = new String[]{
                LocaleController.getString(R.string.LagramMusicSourceLagram),
                LocaleController.getString(R.string.LagramMusicSourceSoundCloud),
                LocaleController.getString(R.string.LagramMusicSourceYouTubeMusic)
        };
        for (int i = 0; i < 3; i++) {
            final int srcIdx = i;
            TextView pill = new TextView(context);
            pill.setText(pillLabels[i]);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            pill.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(dp(16f), dp(8f), dp(16f), dp(8f));
            MargySurfaceDrawable pBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_SEARCH_PILL);
            pBg.setStyle(darkMode, pearlV4Style, accentColor);
            pBg.setActive(i == activeSearchSource);
            pill.setBackground(pBg);
            pill.setOnClickListener(v -> {
                if (activeSearchSource != srcIdx) {
                    activeSearchSource = srcIdx;
                    updateSourcePillStyles();
                    scheduleSearch();
                }
            });
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(36f));
            plp.rightMargin = dp(8f);
            searchPillsRow.addView(pill, plp);
            sourcePills[i] = pill;
            sourcePillBgs[i] = pBg;
        }
        searchPillsScroll.addView(searchPillsRow);
        searchOverlay.addView(searchPillsScroll);

        searchResultsScroll = new ScrollView(context);
        searchResultsScroll.setVerticalScrollBarEnabled(false);
        searchResultsContainer = new LinearLayout(context);
        searchResultsContainer.setOrientation(LinearLayout.VERTICAL);
        searchResultsContainer.setPadding(0, dp(4f), 0, dp(112f));

        searchEmptyView = new TextView(context);
        searchEmptyView.setText(LocaleController.getString(R.string.LagramMusicSearchEmpty));
        searchEmptyView.setTextColor(subColor);
        searchEmptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        searchEmptyView.setGravity(Gravity.CENTER);
        searchEmptyView.setPadding(dp(32f), dp(64f), dp(32f), dp(32f));
        searchResultsContainer.addView(searchEmptyView);

        searchResultsScroll.addView(searchResultsContainer);
        searchOverlay.addView(searchResultsScroll, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        addView(searchOverlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // ---- MINI PLAYER FLOTANTE ----
        miniPlayer = new MargyMiniPlayerView(context);
        miniPlayer.setVisibility(GONE);
        miniPlayer.setCallbacks(new MargyMiniPlayerView.Callbacks() {
            @Override public void onOpenPlayer() {
                if (openPlayerListener != null) {
                    openPlayerListener.onOpenFullPlayer();
                } else if (playbackHost != null && playbackHost.getCurrentTrack() != null) {
                    new MargyFullPlayerDialog(getContext(), playbackHost, store, lyricsEngine).show();
                }
            }
            @Override public void onPlayPause() { if (playbackHost != null) playbackHost.togglePlayPause(); syncMiniPlayer(); }
            @Override public void onNext() { if (playbackHost != null) playbackHost.next(); syncMiniPlayer(); }
            @Override public void onClose() { if (playbackHost != null) playbackHost.stopPlayback(); syncMiniPlayer(); }
        });
        LayoutParams mpLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        mpLp.setMargins(dp(14f), 0, dp(14f), dp(18f));
        addView(miniPlayer, mpLp);

        refreshAll();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        store.addListener(storeListener);
        refreshStoreDrivenSections();
    }

    @Override
    protected void onDetachedFromWindow() {
        store.removeListener(storeListener);
        if (pendingSearchRunnable != null) {
            handler.removeCallbacks(pendingSearchRunnable);
            pendingSearchRunnable = null;
        }
        super.onDetachedFromWindow();
    }

    private int dp(float v) { return Math.round(v * density); }

    public void setOnlineProvider(OnlineProvider provider) {
        this.onlineProvider = provider;
        refreshForYou();
    }

    public void setPlaylistClickListener(PlaylistClickListener l) { this.playlistClickListener = l; }
    public void setOpenPlayerListener(OpenPlayerListener l) { this.openPlayerListener = l; }

    public void applyTheme(int bg, int card, int text, int sub, int accent, int onAccent) {
        boolean inferredDark = (0.299 * Color.red(bg) + 0.587 * Color.green(bg) + 0.114 * Color.blue(bg)) <= 140;
        applyStyle(bg, card, text, sub, accent, onAccent, inferredDark, false);
    }

    public void applyStyle(int bg, int card, int text, int sub, int accent, int onAccent, boolean dark, boolean pearlV4) {
        if (styleApplied
                && this.bgColor == bg
                && this.cardColor == card
                && this.textColor == text
                && this.subColor == sub
                && this.accentColor == accent
                && this.onAccentColor == onAccent
                && this.darkMode == dark
                && this.pearlV4Style == pearlV4) {
            return;
        }
        this.styleApplied = true;
        this.bgColor = bg;
        this.cardColor = card;
        this.textColor = text;
        this.subColor = sub;
        this.accentColor = accent;
        this.onAccentColor = onAccent;
        this.darkMode = dark;
        this.pearlV4Style = pearlV4;

        setBackgroundColor(bg);
        searchOverlay.setBackgroundColor(bg);
        headerTitleView.setTextColor(text);

        int orbInk = pearlV4 ? text : LagramMaterial3Expressive.SHARED.onPrimaryContainer(dark);
        addBtnBg.setStyle(dark, pearlV4, accent);
        addBtnIcon.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_PLUS, orbInk));
        searchTriggerBg.setStyle(dark, pearlV4, accent);
        searchTriggerIcon.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_SEARCH, sub));
        searchTriggerHint.setTextColor(sub);

        searchBackBg.setStyle(dark, pearlV4, accent);
        searchBackIcon.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_BACK, text));
        searchInputBg.setStyle(dark, pearlV4, accent);
        searchInput.setTextColor(text);
        searchInput.setHintTextColor(sub);
        searchEmptyView.setTextColor(sub);
        updateSourcePillStyles();

        likedCard.applyStyle(accent, onAccent, dark, pearlV4);
        for (int i = 0; i < sectionTitles.size(); i++) {
            sectionTitles.get(i).setTextColor(text);
        }
        for (int i = 0; i < sectionActions.size(); i++) {
            sectionActions.get(i).setTextColor(accent);
        }
        miniPlayer.setStyle(card, accent, text, sub, dark, pearlV4);
        refreshAll();
    }

    private void updateSourcePillStyles() {
        for (int i = 0; i < sourcePills.length; i++) {
            boolean active = (i == activeSearchSource);
            sourcePillBgs[i].setStyle(darkMode, pearlV4Style, accentColor);
            sourcePillBgs[i].setActive(active);
            int activeTextCol = pearlV4Style
                    ? accentColor
                    : LagramMaterial3Expressive.SHARED.onPrimaryContainer(darkMode);
            sourcePills[i].setTextColor(active ? activeTextCol : subColor);
        }
    }

    public void setContentInsets(int topPx, int bottomPx) {
        this.topInsetPx = Math.max(0, topPx);
        this.bottomInsetPx = Math.max(0, bottomPx);
        int topPad = Math.max(dp(18f), this.topInsetPx + dp(10f));
        int botPad = Math.max(dp(112f), this.bottomInsetPx + dp(86f));
        contentStack.setPadding(0, topPad, 0, botPad);
        searchOverlay.setPadding(0, this.topInsetPx, 0, 0);
        searchResultsContainer.setPadding(0, dp(4f), 0, botPad);
        LayoutParams mpLp = (LayoutParams) miniPlayer.getLayoutParams();
        int targetMargin = Math.max(dp(18f), this.bottomInsetPx + dp(12f));
        if (mpLp != null && mpLp.bottomMargin != targetMargin) {
            mpLp.bottomMargin = targetMargin;
            miniPlayer.setLayoutParams(mpLp);
        }
    }

    public void setImeVisible(boolean imeVisible) {
        if (this.imeVisible == imeVisible) return;
        this.imeVisible = imeVisible;
        syncMiniPlayer();
    }

    public void setMiniPlayerCover(Bitmap bitmap) {
        miniPlayer.setCoverBitmap(bitmap);
    }

    public boolean isSearchActive() {
        return searchModeActive;
    }

    public boolean clearSearchIfActive() {
        if (searchModeActive) {
            closeSearchMode();
            return true;
        }
        return false;
    }

    private void openSearchMode() {
        if (searchModeActive) return;
        searchModeActive = true;
        searchOverlay.animate().cancel();
        searchOverlay.setVisibility(VISIBLE);
        searchOverlay.setAlpha(0f);
        searchOverlay.animate().alpha(1f).setDuration(180L).start();
        searchInput.requestFocus();
        AndroidUtilities.showKeyboard(searchInput);
        if (!currentQuery.isEmpty()) {
            scheduleSearch();
        }
    }

    private void closeSearchMode() {
        if (!searchModeActive) return;
        searchModeActive = false;
        searchOverlay.animate().cancel();
        searchOverlay.setAlpha(1f);
        searchInput.setText("");
        searchInput.clearFocus();
        AndroidUtilities.hideKeyboard(searchInput);
        searchOverlay.setVisibility(GONE);
    }

    public boolean isTouchingHorizontalScroll(MotionEvent ev) {
        if (ev == null) return false;
        if (searchModeActive) {
            return true;
        }
        return isPointInsideView(ev, miniPlayer)
                || isPointInsideView(ev, recentScroll)
                || isPointInsideView(ev, playlistsScroll)
                || isPointInsideView(ev, forYouScroll);
    }

    private static boolean isPointInsideView(MotionEvent ev, View v) {
        if (v == null || v.getVisibility() != VISIBLE) return false;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        float rx = ev.getRawX();
        float ry = ev.getRawY();
        return rx >= loc[0] && rx <= loc[0] + v.getWidth() && ry >= loc[1] && ry <= loc[1] + v.getHeight();
    }

    public void scrollToTop() {
        if (searchModeActive) {
            searchResultsScroll.smoothScrollTo(0, 0);
        } else {
            scrollView.smoothScrollTo(0, 0);
        }
    }

    public void setChatTracks(List<Track> tracks) {
        chatTracks.clear();
        if (tracks != null) chatTracks.addAll(tracks);
        refreshForYou();
        renderChats();
    }

    public String getCurrentMiniTrackKey() {
        if (playbackHost == null) return null;
        Track cur = playbackHost.getCurrentTrack();
        return cur != null ? cur.key() : null;
    }

    public void syncMiniPlayer() {
        if (playbackHost == null) return;
        if (imeVisible) {
            miniPlayer.setVisibility(GONE);
            return;
        }
        Track cur = playbackHost.getCurrentTrack();
        MessageObject mo = cur != null ? playbackHost.resolveMessageObject(cur) : null;
        miniPlayer.update(cur, mo, playbackHost.isPlaying(), playbackHost.getProgress());
    }

    public void destroy() {
        store.removeListener(storeListener);
        if (pendingSearchRunnable != null) {
            handler.removeCallbacks(pendingSearchRunnable);
            pendingSearchRunnable = null;
        }
    }

    private void refreshStoreDrivenSections() {
        int count = store.getLiked().tracks.size();
        likedSubView.setText(count == 1
                ? LocaleController.getString(R.string.LagramMusicSongOne)
                : LocaleController.formatString(R.string.LagramMusicSongsMany, count));
        renderRecent();
        renderPlaylists();
        syncLikedStatesInContainer(chatsContainer);
        if (searchModeActive) {
            syncLikedStatesInContainer(searchResultsContainer);
        }
        syncMiniPlayer();
    }

    private void syncLikedStatesInContainer(LinearLayout container) {
        if (container == null) return;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (child instanceof MargyTrackRowView) {
                MargyTrackRowView row = (MargyTrackRowView) child;
                Track t = row.getTrack();
                if (t != null) {
                    row.setLiked(store.isLiked(t));
                }
            }
        }
    }

    private void refreshAll() {
        int count = store.getLiked().tracks.size();
        likedSubView.setText(count == 1
                ? LocaleController.getString(R.string.LagramMusicSongOne)
                : LocaleController.formatString(R.string.LagramMusicSongsMany, count));
        renderRecent();
        renderPlaylists();
        renderForYou();
        renderChats();
        syncMiniPlayer();
    }

    private void refreshForYou() {
        List<Track> local = store.buildLocalForYou(chatTracks, 12);
        if (onlineProvider != null) {
            ArrayList<Track> seeds = new ArrayList<>(store.getLiked().tracks);
            if (seeds.isEmpty()) seeds.addAll(store.getRecent());
            if (seeds.isEmpty() && !chatTracks.isEmpty()) {
                seeds.addAll(chatTracks.subList(0, Math.min(4, chatTracks.size())));
            }
            onlineProvider.recommend(seeds, 12, (tracks, error) -> {
                forYouTracks.clear();
                if (tracks != null && !tracks.isEmpty()) {
                    forYouTracks.addAll(tracks);
                } else {
                    forYouTracks.addAll(local);
                }
                renderForYou();
            });
        } else {
            forYouTracks.clear();
            forYouTracks.addAll(local);
            renderForYou();
        }
    }

    private void scheduleSearch() {
        if (pendingSearchRunnable != null) {
            handler.removeCallbacks(pendingSearchRunnable);
        }
        final String q = currentQuery;
        final int src = activeSearchSource;
        final int seq = ++searchSeq;
        if (q.isEmpty()) {
            renderSearchEmpty(LocaleController.getString(R.string.LagramMusicSearchEmpty));
            return;
        }
        if (src == SEARCH_SRC_LAGRAM) {
            ArrayList<Track> matched = new ArrayList<>();
            String low = q.toLowerCase(Locale.ROOT);
            for (Track t : chatTracks) {
                if ((t.title != null && t.title.toLowerCase(Locale.ROOT).contains(low))
                        || (t.artist != null && t.artist.toLowerCase(Locale.ROOT).contains(low))) {
                    matched.add(t);
                }
            }
            renderSearchResults(matched, LocaleController.getString(R.string.LagramMusicSourceLagram));
            return;
        }
        pendingSearchRunnable = () -> {
            if (onlineProvider == null) {
                renderSearchEmpty(LocaleController.getString(R.string.LagramMusicOnlineUnavailable));
                return;
            }
            renderSearchEmpty(LocaleController.getString(R.string.LagramMusicSearching));
            String filter = src == SEARCH_SRC_SOUNDCLOUD
                    ? MargyOnlineMusicEngine.SOURCE_SOUNDCLOUD
                    : MargyOnlineMusicEngine.SOURCE_YOUTUBE_MUSIC;
            String label = src == SEARCH_SRC_SOUNDCLOUD
                    ? LocaleController.getString(R.string.LagramMusicSourceSoundCloud)
                    : LocaleController.getString(R.string.LagramMusicSourceYouTubeMusic);
            onlineProvider.search(q, filter, 16, (tracks, error) -> {
                if (seq != searchSeq) return;
                if (tracks == null || tracks.isEmpty()) {
                    renderSearchEmpty(LocaleController.getString(R.string.LagramMusicNoResults));
                } else {
                    renderSearchResults(tracks, label);
                }
            });
        };
        handler.postDelayed(pendingSearchRunnable, 300L);
    }

    private void renderSearchEmpty(String msg) {
        searchResultsContainer.removeAllViews();
        searchEmptyView.setText(msg);
        searchResultsContainer.addView(searchEmptyView);
    }

    private void renderSearchResults(final List<Track> results, final String sourceLabel) {
        searchResultsContainer.removeAllViews();
        if (results == null || results.isEmpty()) {
            renderSearchEmpty(LocaleController.getString(R.string.LagramMusicNoResults));
            return;
        }
        for (int i = 0; i < results.size(); i++) {
            final int idx = i;
            final Track t = results.get(i);
            MargyTrackRowView row = new MargyTrackRowView(getContext());
            row.setStyle(cardColor, textColor, subColor, accentColor, darkMode, pearlV4Style);
            MessageObject mo = playbackHost != null ? playbackHost.resolveMessageObject(t) : null;
            row.bind(t, mo, store.isLiked(t), i == 0, i == results.size() - 1);
            row.setCallbacks(new MargyTrackRowView.Callbacks() {
                @Override public void onPlay(Track tr) {
                    store.pushRecent(tr);
                    if (playbackHost != null) playbackHost.playQueue(results, idx, sourceLabel);
                    syncMiniPlayer();
                }
                @Override public void onLike(Track tr) { store.toggleLike(tr); }
                @Override public void onMore(Track tr, View anchor) {
                    if (playbackHost != null) playbackHost.onTrackMoreMenu(tr, anchor);
                }
            });
            searchResultsContainer.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
    }

    private LinearLayout makeSectionHeader(String title, String action, OnClickListener onAction) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18f), dp(18f), dp(18f), dp(8f));
        TextView tv = new TextView(getContext());
        tv.setText(title);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
        tv.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        sectionTitles.add(tv);
        row.addView(tv, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        if (action != null && onAction != null) {
            TextView act = new TextView(getContext());
            act.setText(action);
            act.setTextColor(accentColor);
            act.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            act.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            act.setPadding(dp(8f), dp(4f), dp(2f), dp(4f));
            act.setOnClickListener(onAction);
            sectionActions.add(act);
            row.addView(act);
        }
        return row;
    }

    private void renderRecent() {
        List<Track> recents = store.getRecent();
        boolean show = !recents.isEmpty();
        recentSectionHeader.setVisibility(show ? VISIBLE : GONE);
        recentScroll.setVisibility(show ? VISIBLE : GONE);
        recentRow.removeAllViews();
        if (!show) return;

        int max = Math.min(12, recents.size());
        final List<Track> slice = new ArrayList<>(recents.subList(0, max));
        String sourceLabel = LocaleController.getString(R.string.LagramMusicRecentlyPlayed);
        for (int i = 0; i < slice.size(); i++) {
            final int idx = i;
            Track t = slice.get(i);
            recentRow.addView(makeSquareTrackCard(t, () -> {
                if (playbackHost != null) playbackHost.playQueue(slice, idx, sourceLabel);
                syncMiniPlayer();
            }));
        }
    }

    private void renderForYou() {
        forYouRow.removeAllViews();
        if (forYouTracks.isEmpty()) {
            TextView hint = new TextView(getContext());
            hint.setText(LocaleController.getString(R.string.LagramMusicForYouEmpty));
            hint.setTextColor(subColor);
            hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            hint.setPadding(dp(4f), dp(6f), dp(18f), dp(6f));
            forYouRow.addView(hint);
            return;
        }
        final List<Track> copy = new ArrayList<>(forYouTracks);
        String sourceLabel = LocaleController.getString(R.string.LagramMusicForYou);
        for (int i = 0; i < copy.size(); i++) {
            final int idx = i;
            Track t = copy.get(i);
            forYouRow.addView(makeSquareTrackCard(t, () -> {
                store.pushRecent(t);
                if (playbackHost != null) playbackHost.playQueue(copy, idx, sourceLabel);
                syncMiniPlayer();
            }));
        }
    }

    private View makeSquareTrackCard(final Track track, final Runnable onClick) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(124f), LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(12f);
        card.setLayoutParams(lp);
        card.setOnClickListener(v -> { if (onClick != null) onClick.run(); });

        FrameLayout coverBox = new FrameLayout(getContext());
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(pearlV4Style ? (darkMode ? 0xFF262A32 : 0xFFE6EAF2) : LagramMaterial3Expressive.SHARED.surfaceContainerHigh(darkMode));
        cbg.setCornerRadius(dp(18f));
        coverBox.setBackground(cbg);
        coverBox.setClipToOutline(true);

        ImageView note = new ImageView(getContext());
        note.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_NOTE, subColor));
        coverBox.addView(note, new FrameLayout.LayoutParams(dp(34f), dp(34f), Gravity.CENTER));

        BackupImageView coverImg = new BackupImageView(getContext());
        coverImg.setRoundRadius(dp(18f));
        MessageObject mo = playbackHost != null ? playbackHost.resolveMessageObject(track) : null;
        MargyCoverArtHelper.bindCover(coverImg, track, mo, dp(124f), dp(18f), darkMode, accentColor);
        coverBox.addView(coverImg, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        card.addView(coverBox, new LinearLayout.LayoutParams(dp(124f), dp(124f)));

        TextView title = new TextView(getContext());
        title.setText(!TextUtils.isEmpty(track.title) ? track.title : LocaleController.getString(R.string.LagramMusicUnknownTitle));
        title.setTextColor(textColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(7f);
        card.addView(title, tlp);

        TextView artist = new TextView(getContext());
        artist.setText(!TextUtils.isEmpty(track.artist) ? track.artist : LocaleController.getString(R.string.LagramMusicUnknownArtist));
        artist.setTextColor(subColor);
        artist.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(artist);

        return card;
    }

    private void renderPlaylists() {
        playlistRow.removeAllViews();
        playlistRow.addView(makePlaylistCard(LocaleController.getString(R.string.LagramMusicNewPlaylist), "", true, this::promptCreatePlaylist));
        List<Playlist> list = store.getPlaylists();
        for (int i = 0; i < list.size(); i++) {
            final Playlist p = list.get(i);
            String sub = p.tracks.size() == 1
                    ? LocaleController.getString(R.string.LagramMusicTrackOne)
                    : LocaleController.formatString(R.string.LagramMusicTracksMany, p.tracks.size());
            playlistRow.addView(makePlaylistCard(p.name, sub, false, () -> {
                if (playlistClickListener != null) playlistClickListener.onOpenPlaylist(p);
            }));
        }
    }

    private View makePlaylistCard(String title, String sub, boolean isNew, final Runnable onClick) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14f), dp(14f), dp(14f), dp(14f));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(24f));
        if (pearlV4Style) {
            int pFill = isNew
                    ? ColorUtils.blendARGB(cardColor, accentColor, darkMode ? 0.16f : 0.10f)
                    : cardColor;
            bg.setColor(pFill);
            bg.setStroke(Math.max(1, dp(0.75f)), darkMode ? 0x26FFFFFF : 0x16000000);
        } else {
            LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;
            bg.setColor(isNew ? m3.secondaryContainer(darkMode) : m3.surfaceContainerHigh(darkMode));
            bg.setStroke(Math.max(1, dp(1f)), m3.outlineVariant(darkMode));
        }
        card.setBackground(bg);
        card.setOnClickListener(v -> { if (onClick != null) onClick.run(); });

        ImageView ic = new ImageView(getContext());
        int icColor = isNew
                ? (pearlV4Style ? accentColor : LagramMaterial3Expressive.SHARED.onSecondaryContainer(darkMode))
                : textColor;
        ic.setImageDrawable(MargyMusicIcons.create(isNew ? MargyMusicIcons.ICON_PLUS : MargyMusicIcons.ICON_NOTE, icColor));
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(26f), dp(26f));
        icLp.bottomMargin = dp(10f);
        card.addView(ic, icLp);

        TextView tv = new TextView(getContext());
        tv.setText(title);
        tv.setTextColor((isNew && !pearlV4Style) ? LagramMaterial3Expressive.SHARED.onSecondaryContainer(darkMode) : textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        tv.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(tv);

        if (!sub.isEmpty()) {
            TextView sv = new TextView(getContext());
            sv.setText(sub);
            sv.setTextColor(subColor);
            sv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
            card.addView(sv);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(128f), dp(112f));
        lp.rightMargin = dp(10f);
        card.setLayoutParams(lp);
        return card;
    }

    private void renderChats() {
        chatsContainer.removeAllViews();
        renderedChatCount = 0;
        if (chatTracks.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setText(LocaleController.getString(R.string.LagramMusicFromChatsEmpty));
            empty.setTextColor(subColor);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            empty.setPadding(dp(18f), dp(6f), dp(18f), dp(16f));
            chatsContainer.addView(empty);
            return;
        }
        appendNextChatPage();
    }

    private void appendNextChatPage() {
        if (renderedChatCount >= chatTracks.size()) return;
        int start = renderedChatCount;
        int end = Math.min(chatTracks.size(), start + CHAT_PAGE_SIZE);
        String sourceLabel = LocaleController.getString(R.string.LagramMusicFromChats);
        for (int i = start; i < end; i++) {
            final int idx = i;
            Track t = chatTracks.get(i);
            MargyTrackRowView row = new MargyTrackRowView(getContext());
            row.setStyle(cardColor, textColor, subColor, accentColor, darkMode, pearlV4Style);
            MessageObject mo = playbackHost != null ? playbackHost.resolveMessageObject(t) : null;
            row.bind(t, mo, store.isLiked(t), i == 0, i == chatTracks.size() - 1);
            row.setCallbacks(new MargyTrackRowView.Callbacks() {
                @Override public void onPlay(Track tr) {
                    store.pushRecent(tr);
                    if (playbackHost != null) playbackHost.playQueue(chatTracks, idx, sourceLabel);
                    syncMiniPlayer();
                }
                @Override public void onLike(Track tr) { store.toggleLike(tr); }
                @Override public void onMore(Track tr, View anchor) {
                    if (playbackHost != null) playbackHost.onTrackMoreMenu(tr, anchor);
                }
            });
            chatsContainer.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
        renderedChatCount = end;
    }

    private void showAllRecentDialog() {
        final List<Track> recents = store.getRecent();
        if (recents.isEmpty()) return;
        CharSequence[] items = new CharSequence[recents.size()];
        for (int i = 0; i < recents.size(); i++) {
            Track t = recents.get(i);
            items[i] = t.title + (!TextUtils.isEmpty(t.artist) ? " — " + t.artist : "");
        }
        String label = LocaleController.getString(R.string.LagramMusicRecentlyPlayed);
        new AlertDialog.Builder(getContext())
                .setTitle(label)
                .setItems(items, (dialog, which) -> {
                    if (which >= 0 && which < recents.size() && playbackHost != null) {
                        playbackHost.playQueue(recents, which, label);
                        syncMiniPlayer();
                    }
                })
                .setNegativeButton(LocaleController.getString(R.string.Close), null)
                .show();
    }

    private void promptCreatePlaylist() {
        final Context ctx = getContext();
        final FrameLayout wrap = new FrameLayout(ctx);
        wrap.setPadding(dp(24f), dp(8f), dp(24f), dp(4f));
        final EditText input = new EditText(ctx);
        input.setHint(LocaleController.getString(R.string.LagramMusicPlaylistName));
        input.setSingleLine(true);
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
        input.setTextColor(textColor);
        input.setHintTextColor(subColor);
        input.setPadding(dp(14f), dp(12f), dp(14f), dp(12f));
        GradientDrawable fieldBg = new GradientDrawable();
        fieldBg.setCornerRadius(dp(14f));
        fieldBg.setColor(pearlV4Style
                ? (darkMode ? 0xFF23262E : 0xFFEBEEF4)
                : LagramMaterial3Expressive.SHARED.surfaceContainerHighest(darkMode));
        fieldBg.setStroke(Math.max(1, dp(1f)), pearlV4Style
                ? (darkMode ? 0x2AFFFFFF : 0x1E000000)
                : LagramMaterial3Expressive.SHARED.outlineVariant(darkMode));
        input.setBackground(fieldBg);
        wrap.addView(input, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(ctx)
                .setTitle(LocaleController.getString(R.string.LagramMusicNewPlaylist))
                .setView(wrap)
                .setPositiveButton(LocaleController.getString(R.string.Create), (d, w) -> store.createPlaylist(input.getText().toString()))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    /** Tarjeta hero `Liked songs` con radio 28dp y gradiente adaptativo. */
    private final class LikedCardView extends LinearLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final TextView title;
        private final TextView subtitle;
        private final ImageView heart;
        private int gradStart = 0xFF4BA89B;
        private int gradEnd = 0xFF1A433E;
        private int borderCol = 0x26FFFFFF;

        LikedCardView(Context ctx) {
            super(ctx);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setWillNotDraw(false);
            setClickable(true);
            setPadding(dp(34f), dp(18f), dp(34f), dp(18f));
            strokePaint.setStyle(Paint.Style.STROKE);

            heart = new ImageView(ctx);
            heart.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_HEART_FILL, onAccentColor));
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(36f), dp(36f));
            hLp.rightMargin = dp(16f);
            addView(heart, hLp);

            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(VERTICAL);
            title = new TextView(ctx);
            title.setText(LocaleController.getString(R.string.LagramMusicLikedSongs));
            title.setTextColor(onAccentColor);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19f);
            title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            col.addView(title);

            subtitle = new TextView(ctx);
            subtitle.setText(LocaleController.formatString(R.string.LagramMusicSongsMany, 0));
            subtitle.setTextColor(ColorUtils.setAlphaComponent(onAccentColor, 200));
            subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            col.addView(subtitle);
            addView(col);
        }

        private boolean cardDark = true;
        private boolean cardPearlV4 = false;

        void applyStyle(int accent, int onAccent, boolean dark, boolean pearlV4) {
            this.cardDark = dark;
            this.cardPearlV4 = pearlV4;
            int ink;
            int heartCol;
            if (pearlV4) {
                int base = dark ? 0xFF1C1F26 : 0xFFFFFFFF;
                this.gradStart = ColorUtils.blendARGB(base, accent | 0xFF000000, dark ? 0.36f : 0.16f);
                this.gradEnd = ColorUtils.blendARGB(base, accent | 0xFF000000, dark ? 0.14f : 0.06f);
                this.borderCol = dark ? 0x2EFFFFFF : 0x1E000000;
                ink = dark ? 0xFFF4F6FA : 0xFF14171C;
                heartCol = accent | 0xFF000000;
            } else {
                LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;
                int pCont = m3.primaryContainer(dark);
                int sCont = m3.secondaryContainer(dark);
                this.gradStart = pCont;
                this.gradEnd = ColorUtils.blendARGB(pCont, sCont, 0.50f);
                this.borderCol = m3.outlineVariant(dark);
                ink = m3.onPrimaryContainer(dark);
                // Guarantee WCAG contrast against both gradient endpoints
                double minC = Math.min(ColorUtils.calculateContrast(ink, gradStart),
                        ColorUtils.calculateContrast(ink, gradEnd));
                if (minC < 4.5) {
                    double wC = Math.min(ColorUtils.calculateContrast(Color.WHITE, gradStart),
                            ColorUtils.calculateContrast(Color.WHITE, gradEnd));
                    double dC = Math.min(ColorUtils.calculateContrast(0xFF101318, gradStart),
                            ColorUtils.calculateContrast(0xFF101318, gradEnd));
                    ink = wC >= dC ? Color.WHITE : 0xFF101318;
                }
                heartCol = ink;
            }
            title.setTextColor(ink);
            subtitle.setTextColor(ColorUtils.setAlphaComponent(ink, 210));
            heart.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_HEART_FILL, heartCol));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float m = dp(16f);
            float r = dp(28f);
            rect.set(m, dp(4f), getWidth() - m, getHeight() - dp(4f));
            paint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    gradStart, gradEnd, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(rect, r, r, paint);
            if (cardPearlV4) {
                PearlV4.SHARED.drawChip(canvas, rect, cardDark, 0.42f, r);
            } else {
                LagramMaterial3Expressive.SHARED.drawHairlineBorder(canvas, rect, r, cardDark, 255);
            }
            super.onDraw(canvas);
        }
    }
}
