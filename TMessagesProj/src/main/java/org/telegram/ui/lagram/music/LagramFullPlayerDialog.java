package org.telegram.ui.lagram.music;

import org.telegram.ui.Components.blur3.drawable.PearlAmbient;
import org.telegram.ui.lagram.LagramGraphite;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.lagram.music.LagramArtworkPipeline.CoverPalette;
import org.telegram.ui.lagram.music.LagramLyricsService.LyricsLine;
import org.telegram.ui.lagram.music.LagramLyricsService.LyricsResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reproductor a pantalla completa nativo de Lagram Music.
 * - Portada con escala elástica play/pause + paleta dinámica + luz ambiental (`LagramAmbientGlowView`).
 * - Cola virtualizada con `RecyclerView` + `DiffUtil` + limpieza en `onViewRecycled` (cero congelamientos).
 * - Letras sincronizadas virtualizadas con `RecyclerView`, cooldown de scroll manual (3.5s) y traducción en streaming.
 * - Barra ondulada (`LagramWavySeekBar`), botón morph (`LagramMorphButton`) y 9 acciones nativas de Telegram.
 */
public final class LagramFullPlayerDialog extends Dialog
        implements LagramMusicEngine.StateListener, NotificationCenter.NotificationCenterDelegate {

    private static final int MODE_COVER = 0;
    private static final int MODE_LYRICS = 1;
    private static final int MODE_QUEUE = 2;
    private static final long MANUAL_SCROLL_COOLDOWN_MS = 3500L;

    private final BaseFragment hostFragment;
    private final LagramMusicRepository repo;
    private final int currentAccount = UserConfig.selectedAccount;

    private FrameLayout rootLayout;
    private android.graphics.Rect motionOrigin;
    private boolean collapsing;

    void setMotionOrigin(View source) {
        if (source == null || !source.isShown() || !LagramConfig.isPearlV4DefaultStyle()
                || org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive
                        .getAnimationScale(source.getContext()) <= .01f) return;
        android.graphics.Rect bounds = new android.graphics.Rect();
        if (source.getGlobalVisibleRect(bounds) && !bounds.isEmpty()) motionOrigin = bounds;
    }

    private void transitionPlayer(boolean expand) {
        if (motionOrigin == null || !isShowing() || rootLayout.getWidth() == 0 || rootLayout.getHeight() == 0) {
            if (!expand) dismiss();
            return;
        }
        float width = rootLayout.getWidth(), height = rootLayout.getHeight();
        float dy = motionOrigin.exactCenterY() - height / 2;
        float dx = motionOrigin.exactCenterX() - width / 2;
        float sx = Math.min(1f, motionOrigin.width() / width);
        float sy = Math.min(1f, motionOrigin.height() / height);
        rootLayout.animate().cancel();
        if (expand) {
            rootLayout.setScaleX(sx);
            rootLayout.setScaleY(sy);
            rootLayout.setTranslationX(dx);
            rootLayout.setTranslationY(dy);
            rootLayout.setAlpha(.4f);
        }
        android.view.ViewPropertyAnimator animator = rootLayout.animate()
                .scaleX(expand ? 1f : sx).scaleY(expand ? 1f : sy)
                .translationX(expand ? 0 : dx).translationY(expand ? 0 : dy)
                .alpha(expand ? 1f : 0f).setDuration(expand ? 360 : 210)
                .setInterpolator(org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.EMPHASIZED_DECELERATE);
        if (!expand) animator.withEndAction(this::dismiss);
        animator.start();
    }

    private void collapsePlayer() {
        if (collapsing) return;
        collapsing = true;
        transitionPlayer(false);
    }

    @Override
    public void onBackPressed() {
        if (motionOrigin != null) collapsePlayer();
        else super.onBackPressed();
    }

    private LagramAmbientGlowView ambientView;
    private TextView nowPlayingLabel;
    private TextView headerSubtitleView;
    private ImageView closeBtn;
    private ImageView moreBtn;

    private FrameLayout stageContainer;
    private FrameLayout coverContainer;
    private BackupImageView bigCoverView;

    private LinearLayout lyricsContainer;
    private TextView lyricsStatusView;
    private TextView lyricsTranslateBtn;
    private RecyclerView lyricsRecycler;
    private LyricsAdapter lyricsAdapter;

    private LinearLayout queueContainer;
    private TextView queueCountView;
    private RecyclerView queueRecycler;
    private QueueAdapter queueAdapter;

    private TextView titleView;
    private TextView artistView;
    private ImageView likeBtn;
    private LagramWavySeekBar seekBar;
    private ImageView shuffleBtn;
    private ImageView prevBtn;
    private LagramMorphButton playPauseBtn;
    private ImageView nextBtn;
    private ImageView repeatBtn;

    private ImageView playlistBtn;
    private LinearLayout modePill;
    private TextView lyricsTabBtn;
    private TextView queueTabBtn;
    private ImageView shareBtn;

    private final LagramMusicSurface closeSurface = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);
    private final LagramMusicSurface moreSurface = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);
    private final LagramMusicSurface likeSurface = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);
    private final LagramMusicSurface shuffleSurface = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);
    private final LagramMusicSurface prevSurface = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);
    private final LagramMusicSurface nextSurface = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);
    private final LagramMusicSurface repeatSurface = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);
    private final LagramMusicSurface playlistSurface = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);
    private final LagramMusicSurface shareSurface = new LagramMusicSurface(LagramMusicSurface.MODE_ORB_SECONDARY);
    private final LagramMusicSurface modePillSurface = new LagramMusicSurface(LagramMusicSurface.MODE_FLOATING_PILL);

    private boolean dark = true;
    private CoverPalette palette;
    private int currentMode = MODE_COVER;
    private LagramPlaybackState currentState = LagramPlaybackState.EMPTY;
    private String lastTrackKey = null;
    private boolean lastCoverPlaying = false;
    private boolean hasRenderedOnce = false;
    private String lastTitleText = null;
    private String lastArtistText = null;
    private String lastSourceLabel = null;
    private int lastQueueCount = -1;
    private List<LagramMusicTrack> lastQueueRef = null;
    private int lastQueueActiveIdx = -1;
    private boolean lastShuffleState = false;
    private int lastRepeatState = -1;
    private Boolean lastLikedState = null;

    private LyricsResult lyricsResult = null;
    private String lyricsTrackKey = null;
    private boolean lyricsLoading = false;
    private boolean showTranslatedLyrics = false;
    private AtomicBoolean translateCancelFlag = new AtomicBoolean(false);
    private long lastLyricsManualScrollMs = 0L;
    private int activeLyricIndex = -1;

    private final Runnable repoListener = () -> { lastLikedState = null; updateLikeButton(); };

    public LagramFullPlayerDialog(Context context, BaseFragment hostFragment) {
        super(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        this.hostFragment = hostFragment;
        this.repo = LagramMusicRepository.get(context);
        this.dark = Theme.isCurrentThemeDark();
        int fallbackAccent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueButton);
        this.palette = LagramArtworkPipeline.fallbackPalette(dark, fallbackAccent);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (getWindow() != null) PearlAmbient.track(getWindow().getDecorView(), event);
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window w = getWindow();
        if (w != null) {
            w.requestFeature(Window.FEATURE_NO_TITLE);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                w.setDecorFitsSystemWindows(false);
            }
        }

        buildUi(getContext());
        setContentView(rootLayout);
        if (motionOrigin != null) {
            if (w != null) w.setWindowAnimations(0);
            rootLayout.post(() -> {
                if (!collapsing) transitionPlayer(true);
            });
        }
        applyVisualStyle();

        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingDidStart);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewTheme);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.reloadInterface);

        repo.addListener(repoListener);
        LagramMusicEngine.get().addListener(this);
    }

    @Override
    public void dismiss() {
        if (rootLayout != null) rootLayout.animate().cancel();
        translateCancelFlag.set(true);
        LagramLyricsService.get().cancelActive();
        LagramMusicEngine.get().removeListener(this);
        repo.removeListener(repoListener);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingDidStart);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.reloadInterface);
        if (bigCoverView != null) {
            bigCoverView.animate().cancel();
            LagramArtworkPipeline.clearBinding(bigCoverView);
        }
        super.dismiss();
    }

    private void buildUi(Context ctx) {
        rootLayout = new FrameLayout(ctx);

        ambientView = new LagramAmbientGlowView(ctx);
        rootLayout.addView(ambientView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        int topPad = AndroidUtilities.statusBarHeight + AndroidUtilities.dp(10);
        int botPad = AndroidUtilities.navigationBarHeight + AndroidUtilities.dp(14);
        content.setPadding(AndroidUtilities.dp(20), topPad, AndroidUtilities.dp(20), botPad);
        rootLayout.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        // 1. Barra superior
        LinearLayout topBar = new LinearLayout(ctx);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        closeBtn = createOrbButton(ctx, closeSurface, 42, v -> collapsePlayer());
        topBar.addView(closeBtn, LayoutHelper.createLinear(42, 42));

        LinearLayout headerTitles = new LinearLayout(ctx);
        headerTitles.setOrientation(LinearLayout.VERTICAL);
        headerTitles.setGravity(Gravity.CENTER_HORIZONTAL);

        nowPlayingLabel = new TextView(ctx);
        nowPlayingLabel.setText(LocaleController.getString(R.string.LagramMusicNowPlaying));
        nowPlayingLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        nowPlayingLabel.setTextColor(ColorUtils.setAlphaComponent(dark ? 0xFFFFFFFF : 0xFF0F172A, 175));
        nowPlayingLabel.setGravity(Gravity.CENTER);
        headerTitles.addView(nowPlayingLabel);

        headerSubtitleView = new TextView(ctx);
        headerSubtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        headerSubtitleView.setTypeface(AndroidUtilities.bold());
        headerSubtitleView.setSingleLine(true);
        headerSubtitleView.setEllipsize(TextUtils.TruncateAt.END);
        headerSubtitleView.setGravity(Gravity.CENTER);
        headerTitles.addView(headerSubtitleView);

        topBar.addView(headerTitles, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 8, 0, 8, 0));

        moreBtn = createOrbButton(ctx, moreSurface, 42, this::showOverflowMenu);
        topBar.addView(moreBtn, LayoutHelper.createLinear(42, 42));

        content.addView(topBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // 2. Escenario central (Portada / Letras / Cola)
        stageContainer = new FrameLayout(ctx);
        content.addView(stageContainer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f, 0, 12, 0, 12));

        // 2a. Vista de portada
        coverContainer = new FrameLayout(ctx);
        bigCoverView = new BackupImageView(ctx);
        bigCoverView.setRoundRadius(AndroidUtilities.dp(22));
        bigCoverView.setElevation(AndroidUtilities.dp(12));
        int maxByHeight = Math.max(AndroidUtilities.dp(180), (int) (AndroidUtilities.displaySize.y * 0.36f));
        int coverSize = Math.min(AndroidUtilities.dp(310), Math.min(AndroidUtilities.displaySize.x - AndroidUtilities.dp(56), maxByHeight));
        coverContainer.addView(bigCoverView, new FrameLayout.LayoutParams(coverSize, coverSize, Gravity.CENTER));
        stageContainer.addView(coverContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        // 2b. Vista de letras (RecyclerView virtualizado)
        lyricsContainer = new LinearLayout(ctx);
        lyricsContainer.setOrientation(LinearLayout.VERTICAL);
        lyricsContainer.setVisibility(View.GONE);

        LinearLayout lyricsHeader = new LinearLayout(ctx);
        lyricsHeader.setOrientation(LinearLayout.HORIZONTAL);
        lyricsHeader.setGravity(Gravity.CENTER_VERTICAL);
        lyricsStatusView = new TextView(ctx);
        lyricsStatusView.setText(LocaleController.getString(R.string.LagramMusicLyrics));
        lyricsStatusView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        lyricsStatusView.setTypeface(AndroidUtilities.bold());
        lyricsHeader.addView(lyricsStatusView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        lyricsTranslateBtn = new TextView(ctx);
        lyricsTranslateBtn.setText(LocaleController.getString(R.string.TranslateMessage));
        lyricsTranslateBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        lyricsTranslateBtn.setTypeface(AndroidUtilities.bold());
        lyricsTranslateBtn.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(6), AndroidUtilities.dp(12), AndroidUtilities.dp(6));
        lyricsTranslateBtn.setOnClickListener(v -> toggleLyricsTranslation());
        lyricsHeader.addView(lyricsTranslateBtn);
        lyricsContainer.addView(lyricsHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        lyricsRecycler = new RecyclerView(ctx);
        lyricsRecycler.setLayoutManager(new LinearLayoutManager(ctx));
        lyricsRecycler.setItemAnimator(null);
        lyricsRecycler.setOverScrollMode(View.OVER_SCROLL_NEVER);
        lyricsAdapter = new LyricsAdapter();
        lyricsRecycler.setAdapter(lyricsAdapter);
        lyricsRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    lastLyricsManualScrollMs = SystemClock.uptimeMillis();
                }
            }
        });
        lyricsContainer.addView(lyricsRecycler, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
        stageContainer.addView(lyricsContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        // 2c. Vista de cola (RecyclerView + DiffUtil)
        queueContainer = new LinearLayout(ctx);
        queueContainer.setOrientation(LinearLayout.VERTICAL);
        queueContainer.setVisibility(View.GONE);

        LinearLayout queueHeader = new LinearLayout(ctx);
        queueHeader.setOrientation(LinearLayout.HORIZONTAL);
        queueHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView queueTitle = new TextView(ctx);
        queueTitle.setText(LocaleController.getString(R.string.LagramMusicQueue));
        queueTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        queueTitle.setTypeface(AndroidUtilities.bold());
        queueTitle.setTextColor(dark ? 0xFFFFFFFF : 0xFF0F172A);
        queueHeader.addView(queueTitle, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        queueCountView = new TextView(ctx);
        queueCountView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        queueHeader.addView(queueCountView);
        queueContainer.addView(queueHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        queueRecycler = new RecyclerView(ctx);
        queueRecycler.setLayoutManager(new LinearLayoutManager(ctx));
        queueRecycler.setItemAnimator(null);
        queueRecycler.setHasFixedSize(true);
        queueAdapter = new QueueAdapter();
        queueRecycler.setAdapter(queueAdapter);
        queueContainer.addView(queueRecycler, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
        stageContainer.addView(queueContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        // 3. Título, artista y corazón
        LinearLayout infoRow = new LinearLayout(ctx);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);
        infoRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout trackTexts = new LinearLayout(ctx);
        trackTexts.setOrientation(LinearLayout.VERTICAL);

        titleView = new TextView(ctx);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        trackTexts.addView(titleView);

        artistView = new TextView(ctx);
        artistView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        trackTexts.addView(artistView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        infoRow.addView(trackTexts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 12, 0));

        likeBtn = createOrbButton(ctx, likeSurface, 44, v -> {
            if (currentState.currentTrack != null) {
                LagramMusicTrack toSave = currentState.currentTrack;
                if (!toSave.isExternal() && TextUtils.isEmpty(toSave.messageBase64)) {
                    MessageObject mo = MediaController.getInstance().getPlayingMessageObject();
                    if (mo != null) toSave = LagramMusicEngine.get().trackFromMessageObject(mo, true);
                }
                repo.toggleLike(toSave);
                updateLikeButton();
            }
        });
        infoRow.addView(likeBtn, LayoutHelper.createLinear(44, 44));
        content.addView(infoRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // 4. Barra de progreso ondulada
        seekBar = new LagramWavySeekBar(ctx);
        seekBar.setOnSeekListener(p -> LagramMusicEngine.get().seekToProgress(p));
        content.addView(seekBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 6));

        // 5. Controles de transporte
        LinearLayout controlsRow = new LinearLayout(ctx);
        controlsRow.setOrientation(LinearLayout.HORIZONTAL);
        controlsRow.setGravity(Gravity.CENTER);

        shuffleBtn = createOrbButton(ctx, shuffleSurface, 44, v -> LagramMusicEngine.get().toggleShuffle());
        prevBtn = createOrbButton(ctx, prevSurface, 50, v -> LagramMusicEngine.get().previous());
        playPauseBtn = new LagramMorphButton(ctx);
        playPauseBtn.setOnClickListener(v -> LagramMusicEngine.get().togglePlayPause());
        nextBtn = createOrbButton(ctx, nextSurface, 50, v -> LagramMusicEngine.get().next());
        repeatBtn = createOrbButton(ctx, repeatSurface, 44, v -> LagramMusicEngine.get().cycleRepeatMode());

        controlsRow.addView(shuffleBtn, LayoutHelper.createLinear(44, 44, 0, 0, 12, 0));
        controlsRow.addView(prevBtn, LayoutHelper.createLinear(50, 50, 0, 0, 14, 0));
        controlsRow.addView(playPauseBtn, LayoutHelper.createLinear(74, 74));
        controlsRow.addView(nextBtn, LayoutHelper.createLinear(50, 50, 14, 0, 0, 0));
        controlsRow.addView(repeatBtn, LayoutHelper.createLinear(44, 44, 12, 0, 0, 0));
        content.addView(controlsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 14));

        // 6. Barra inferior: Playlists | [Letras | Cola] | Compartir
        LinearLayout bottomRow = new LinearLayout(ctx);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setGravity(Gravity.CENTER_VERTICAL);

        playlistBtn = createOrbButton(ctx, playlistSurface, 44, v -> {
            if (currentState.currentTrack != null) {
                LagramMusicEngine.get().showAddToPlaylistSheet(getContext(), currentState.currentTrack);
            }
        });
        bottomRow.addView(playlistBtn, LayoutHelper.createLinear(44, 44));

        FrameLayout centerWrap = new FrameLayout(ctx);
        modePill = new LinearLayout(ctx);
        modePill.setOrientation(LinearLayout.HORIZONTAL);
        modePill.setBackground(modePillSurface);
        modePill.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(4), AndroidUtilities.dp(4), AndroidUtilities.dp(4));

        lyricsTabBtn = createSegmentTab(ctx, LocaleController.getString(R.string.LagramMusicLyrics), v ->
                setMode(currentMode == MODE_LYRICS ? MODE_COVER : MODE_LYRICS));
        queueTabBtn = createSegmentTab(ctx, LocaleController.getString(R.string.LagramMusicQueue), v ->
                setMode(currentMode == MODE_QUEUE ? MODE_COVER : MODE_QUEUE));
        modePill.addView(lyricsTabBtn);
        modePill.addView(queueTabBtn);

        centerWrap.addView(modePill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        bottomRow.addView(centerWrap, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        shareBtn = createOrbButton(ctx, shareSurface, 44, v -> {
            MessageObject mo = currentPlayingMessageObject();
            if (mo != null) {
                LagramMusicEngine.get().actionForward(getContext(), hostFragment, mo);
            }
        });
        bottomRow.addView(shareBtn, LayoutHelper.createLinear(44, 44));
        content.addView(bottomRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private ImageView createOrbButton(Context ctx, LagramMusicSurface bg, int dp, View.OnClickListener click) {
        ImageView iv = new ImageView(ctx);
        iv.setBackground(bg);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = AndroidUtilities.dp(dp >= 50 ? 13 : 11);
        iv.setPadding(pad, pad, pad, pad);
        iv.setOnClickListener(click);
        return iv;
    }

    private TextView createSegmentTab(Context ctx, String text, View.OnClickListener click) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(8), AndroidUtilities.dp(18), AndroidUtilities.dp(8));
        tv.setOnClickListener(click);
        return tv;
    }

    private void setMode(int mode) {
        if (currentMode == mode) return;
        currentMode = mode;
        coverContainer.setVisibility(mode == MODE_COVER ? View.VISIBLE : View.GONE);
        lyricsContainer.setVisibility(mode == MODE_LYRICS ? View.VISIBLE : View.GONE);
        queueContainer.setVisibility(mode == MODE_QUEUE ? View.VISIBLE : View.GONE);
        updateSegmentTabStyles();
        if (mode == MODE_LYRICS) {
            ensureLyricsLoaded();
        } else if (mode == MODE_QUEUE) {
            queueAdapter.submit(currentState.queue, currentState.currentIndex);
            if (currentState.currentIndex >= 0 && currentState.currentIndex < currentState.queue.size()) {
                queueRecycler.scrollToPosition(currentState.currentIndex);
            }
        }
    }

    private void applyVisualStyle() {
        dark = Theme.isCurrentThemeDark();
        boolean pearl = LagramConfig.isPearlV4DefaultStyle();
        boolean graphite = LagramGraphite.enabled();
        PearlAmbient theme = pearl ? PearlAmbient.resolve(null, dark) : null;
        int accent = graphite ? LagramGraphite.ink(dark) : (pearl ? theme.accent : palette.accent);
        int onAccent = graphite ? LagramGraphite.surface(dark) : (pearl ? theme.onAccent : palette.onAccent);
        int fg = graphite ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
        int fgSub = graphite ? LagramGraphite.secondary(dark) : ColorUtils.setAlphaComponent(fg, 175);

        ambientView.setDark(dark);
        ambientView.setFallbackAccent(accent);

        closeSurface.setStyle(dark, pearl, accent);
        moreSurface.setStyle(dark, pearl, accent);
        likeSurface.setStyle(dark, pearl, accent);
        shuffleSurface.setStyle(dark, pearl, accent);
        prevSurface.setStyle(dark, pearl, accent);
        nextSurface.setStyle(dark, pearl, accent);
        repeatSurface.setStyle(dark, pearl, accent);
        playlistSurface.setStyle(dark, pearl, accent);
        shareSurface.setStyle(dark, pearl, accent);
        modePillSurface.setStyle(dark, pearl, accent);

        closeBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_DOWN, closeSurface.contentColor(fg)));
        moreBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_MORE, moreSurface.contentColor(fg)));
        prevBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_PREV, prevSurface.contentColor(fg)));
        nextBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_NEXT, nextSurface.contentColor(fg)));
        playlistBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_PLAYLIST_ADD, playlistSurface.contentColor(fg)));
        shareBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_SHARE, shareSurface.contentColor(fg)));

        headerSubtitleView.setTextColor(fg);
        titleView.setTextColor(fg);
        if (nowPlayingLabel != null) nowPlayingLabel.setTextColor(fgSub);
        artistView.setTextColor(fgSub);
        queueCountView.setTextColor(fgSub);
        lyricsStatusView.setTextColor(fg);

        seekBar.setStyle(dark, accent);
        playPauseBtn.setColors(accent, onAccent);

        lastRepeatState = -1;
        lastLikedState = null;
        updateControlStates();
        updateLikeButton();
        updateSegmentTabStyles();
        updateTranslateBtnStyle();
        queueAdapter.notifyDataSetChanged();
        lyricsAdapter.notifyDataSetChanged();
    }

    private void updateSegmentTabStyles() {
        int fg = dark ? 0xFFF8FAFC : 0xFF0F172A;
        int fgSub = ColorUtils.setAlphaComponent(fg, 180);
        styleSegmentTab(lyricsTabBtn, currentMode == MODE_LYRICS, palette.accent, fgSub);
        styleSegmentTab(queueTabBtn, currentMode == MODE_QUEUE, palette.accent, fgSub);
    }

    private void styleSegmentTab(TextView tv, boolean active, int accent, int inactiveColor) {
        if (LagramGraphite.enabled()) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(AndroidUtilities.dp(18));
            bg.setColor(active ? LagramGraphite.selected(dark) : LagramGraphite.surface(dark));
            tv.setBackground(bg);
            tv.setTextColor(active ? LagramGraphite.ink(dark) : LagramGraphite.secondary(dark));
        } else if (LagramConfig.isPearlV4DefaultStyle()) {
            PearlAmbient colors = PearlAmbient.resolve(null, dark);
            tv.setBackground(new org.telegram.ui.Components.blur3.drawable.PearlV4.OptionBackground(
                    null, AndroidUtilities.dp(18), active));
            tv.setTextColor(colors.pillInk(active ? 1f : 0f));
        } else if (active) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(AndroidUtilities.dp(18));
            bg.setColor(ColorUtils.setAlphaComponent(accent, dark ? 70 : 48));
            tv.setBackground(bg);
            tv.setTextColor(accent);
        } else {
            tv.setBackground(null);
            tv.setTextColor(inactiveColor);
        }
    }

    private void updateTranslateBtnStyle() {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidUtilities.dp(14));
        if (LagramGraphite.enabled()) {
            bg.setColor(showTranslatedLyrics ? LagramGraphite.selected(dark) : LagramGraphite.surface(dark));
            lyricsTranslateBtn.setBackground(bg);
            lyricsTranslateBtn.setTextColor(LagramGraphite.ink(dark));
            return;
        }
        bg.setColor(showTranslatedLyrics
                ? ColorUtils.setAlphaComponent(palette.accent, dark ? 75 : 50)
                : ColorUtils.setAlphaComponent(dark ? 0xFFFFFFFF : 0xFF0F172A, 22));
        lyricsTranslateBtn.setBackground(bg);
        lyricsTranslateBtn.setTextColor(showTranslatedLyrics ? palette.accent : (dark ? 0xFFE2E8F0 : 0xFF334155));
    }

    private void updateLikeButton() {
        boolean liked = currentState.currentTrack != null && repo.isLiked(currentState.currentTrack);
        if (lastLikedState != null && lastLikedState == liked) {
            return;
        }
        lastLikedState = liked;
        likeSurface.setActive(liked);
        int fg = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
        int activeInk = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : palette.accent;
        likeBtn.setImageDrawable(LagramMusicIcons.create(
                liked ? LagramMusicIcons.ICON_HEART_FILL : LagramMusicIcons.ICON_HEART_OUTLINE,
                likeSurface.contentColor(liked ? activeInk : fg)
        ));
    }

    private void updateControlStates() {
        if (lastRepeatState == currentState.repeatMode && lastShuffleState == currentState.shuffle) {
            return;
        }
        lastShuffleState = currentState.shuffle;
        lastRepeatState = currentState.repeatMode;
        int fg = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
        int activeInk = LagramGraphite.enabled() ? LagramGraphite.ink(dark) : palette.accent;
        shuffleSurface.setActive(currentState.shuffle);
        shuffleBtn.setImageDrawable(LagramMusicIcons.create(
                LagramMusicIcons.ICON_SHUFFLE,
                shuffleSurface.contentColor(currentState.shuffle ? activeInk : fg)
        ));
        boolean repActive = currentState.repeatMode > 0;
        repeatSurface.setActive(repActive);
        repeatBtn.setImageDrawable(LagramMusicIcons.create(
                currentState.repeatMode == 2 ? LagramMusicIcons.ICON_REPEAT_ONE : LagramMusicIcons.ICON_REPEAT,
                repeatSurface.contentColor(repActive ? activeInk : fg)
        ));
    }

    @Override
    public void onPlaybackStateChanged(LagramPlaybackState state) {
        if (state == null || state.currentTrack == null) {
            if (isShowing()) dismiss();
            return;
        }
        currentState = state;
        LagramMusicTrack t = state.currentTrack;

        String srcLbl = state.sourceLabel != null ? state.sourceLabel : "";
        if (!srcLbl.equals(lastSourceLabel)) {
            lastSourceLabel = srcLbl;
            headerSubtitleView.setText(srcLbl);
        }
        String titleStr = !TextUtils.isEmpty(t.title) ? t.title : LocaleController.getString(R.string.LagramMusicUnknownTitle);
        if (!titleStr.equals(lastTitleText)) {
            lastTitleText = titleStr;
            titleView.setText(titleStr);
        }
        String artistStr = !TextUtils.isEmpty(t.artist) ? t.artist : LocaleController.getString(R.string.LagramMusicUnknownArtist);
        if (!artistStr.equals(lastArtistText)) {
            lastArtistText = artistStr;
            artistView.setText(artistStr);
        }

        seekBar.setPlaying(state.playing);
        seekBar.setProgress(state.positionMs, state.durationMs, state.bufferedProgress);

        if (!hasRenderedOnce || lastCoverPlaying != state.playing) {
            playPauseBtn.setPlaying(state.playing, hasRenderedOnce);
            ambientView.setPlaying(state.playing);
            lastCoverPlaying = state.playing;
            float sc = state.playing ? 1f : 0.90f;
            if (hasRenderedOnce) {
                bigCoverView.animate().scaleX(sc).scaleY(sc).setDuration(240).start();
            } else {
                bigCoverView.setScaleX(sc);
                bigCoverView.setScaleY(sc);
            }
            hasRenderedOnce = true;
        }

        int qSize = state.queue.size();
        if (qSize != lastQueueCount) {
            lastQueueCount = qSize;
            queueCountView.setText(qSize == 1
                    ? LocaleController.formatString(R.string.LagramMusicTrackOne, 1)
                    : LocaleController.formatString(R.string.LagramMusicTracksMany, qSize));
        }
        if (currentMode == MODE_QUEUE && (state.queue != lastQueueRef || state.currentIndex != lastQueueActiveIdx)) {
            lastQueueRef = state.queue;
            lastQueueActiveIdx = state.currentIndex;
            queueAdapter.submit(state.queue, state.currentIndex);
        }

        updateControlStates();

        String trackKey = t.key();
        if (!trackKey.equals(lastTrackKey)) {
            lastTrackKey = trackKey;
            lastLikedState = null;
            updateLikeButton();
            LagramArtworkPipeline.bindCover(
                    bigCoverView, t, null,
                    AndroidUtilities.dp(320), AndroidUtilities.dp(22),
                    dark, palette.accent
            );
            refreshCoverPaletteAndGlow(trackKey);
            if (currentMode == MODE_LYRICS) {
                ensureLyricsLoaded();
            }
        }

        if (currentMode == MODE_LYRICS && lyricsResult != null && lyricsResult.synced) {
            int idx = LagramLyricsService.findActiveLineIndex(lyricsResult.lines, state.positionMs);
            if (idx != activeLyricIndex) {
                int old = activeLyricIndex;
                activeLyricIndex = idx;
                if (old >= 0) lyricsAdapter.notifyItemChanged(old);
                if (idx >= 0) {
                    lyricsAdapter.notifyItemChanged(idx);
                    if ((SystemClock.uptimeMillis() - lastLyricsManualScrollMs) > MANUAL_SCROLL_COOLDOWN_MS) {
                        lyricsRecycler.smoothScrollToPosition(Math.max(0, idx));
                    }
                }
            }
        }
    }

    private void refreshCoverPaletteAndGlow(String trackKey) {
        Bitmap bmp = LagramMusicEngine.get().getCurrentCoverBitmap();
        if (bmp == null && bigCoverView.getImageReceiver() != null) {
            bmp = bigCoverView.getImageReceiver().getBitmap();
        }
        int fallbackAccent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueButton);
        if (bmp != null && !bmp.isRecycled()) {
            ambientView.updateFromBitmap(bmp);
            LagramArtworkPipeline.extractPaletteAsync(bmp, trackKey, dark, fallbackAccent, p -> {
                if (!isShowing()) return;
                palette = p;
                applyVisualStyle();
            });
        } else {
            palette = LagramArtworkPipeline.fallbackPalette(dark, fallbackAccent);
            applyVisualStyle();
        }
    }

    private void ensureLyricsLoaded() {
        LagramMusicTrack t = currentState.currentTrack;
        if (t == null) return;
        String key = t.key();
        if (key.equals(lyricsTrackKey) && (lyricsLoading || lyricsResult != null)) {
            return;
        }
        lyricsTrackKey = key;
        lyricsLoading = true;
        lyricsResult = null;
        activeLyricIndex = -1;
        translateCancelFlag.set(true);
        translateCancelFlag = new AtomicBoolean(false);
        lyricsStatusView.setText(LocaleController.getString(R.string.LagramMusicSearchingLyrics));
        lyricsAdapter.setLines(Collections.emptyList());

        LagramLyricsService.get().fetchLyrics(t, result -> {
            if (!isShowing() || !key.equals(lyricsTrackKey)) return;
            lyricsLoading = false;
            lyricsResult = result;
            if (result == null || result.isEmpty()) {
                lyricsStatusView.setText(LocaleController.getString(R.string.LagramMusicNoLyrics));
                lyricsAdapter.setLines(Collections.emptyList());
            } else {
                lyricsStatusView.setText(LocaleController.getString(R.string.LagramMusicLyrics));
                lyricsAdapter.setLines(result.lines);
                if (showTranslatedLyrics) {
                    startLyricsTranslation();
                }
            }
        });
    }

    private void toggleLyricsTranslation() {
        lastLyricsManualScrollMs = SystemClock.uptimeMillis();
        showTranslatedLyrics = !showTranslatedLyrics;
        updateTranslateBtnStyle();
        if (showTranslatedLyrics) {
            startLyricsTranslation();
        } else {
            translateCancelFlag.set(true);
            lyricsAdapter.notifyDataSetChanged();
        }
    }

    private void startLyricsTranslation() {
        if (lyricsResult == null || lyricsResult.isEmpty()) return;
        translateCancelFlag.set(true);
        translateCancelFlag = new AtomicBoolean(false);
        lyricsTranslateBtn.setText(LocaleController.getString(R.string.LagramMusicTranslating));
        LagramLyricsService.translateLines(lyricsResult.lines, translateCancelFlag, new LagramLyricsService.TranslationProgressCallback() {
            @Override
            public void onLineTranslated(int index, String translated) {
                if (isShowing() && showTranslatedLyrics) {
                    lyricsAdapter.notifyItemChanged(index);
                }
            }

            @Override
            public void onComplete() {
                if (isShowing()) {
                    lyricsTranslateBtn.setText(LocaleController.getString(R.string.TranslateMessage));
                }
            }
        });
    }

    private MessageObject currentPlayingMessageObject() {
        if (currentState.externalActive || currentState.currentTrack == null) return null;
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        if (playing != null) return playing;
        return LagramMusicEngine.get().resolveMessageObject(currentState.currentTrack);
    }

    private void showOverflowMenu(View anchor) {
        PopupMenu menu = new PopupMenu(getContext(), anchor);
        MessageObject mo = currentPlayingMessageObject();
        LagramMusicTrack t = currentState.currentTrack;

        if (mo != null) {
            menu.getMenu().add(0, 1, 0, LocaleController.getString(R.string.Forward));
            menu.getMenu().add(0, 2, 1, LocaleController.getString(R.string.AudioAddToProfile));
            menu.getMenu().add(0, 3, 2, LocaleController.getString(R.string.FwdMessageToSavedMessages));
            menu.getMenu().add(0, 4, 3, LocaleController.getString(R.string.SaveToMusic));
            menu.getMenu().add(0, 5, 4, LocaleController.getString(R.string.ShareFile));
            menu.getMenu().add(0, 6, 5, LocaleController.getString(R.string.VideoPlayerChromecast));
            menu.getMenu().add(0, 7, 6, LocaleController.getString(R.string.LagramMusicGoToChat));
        }
        menu.getMenu().add(0, 8, 7, LocaleController.getString(R.string.LagramMusicAmbientLight));
        if (t != null) {
            menu.getMenu().add(0, 9, 8, LocaleController.getString(R.string.LagramMusicAddToPlaylist));
        }

        menu.setOnMenuItemClickListener(item -> {
            LagramMusicEngine engine = LagramMusicEngine.get();
            switch (item.getItemId()) {
                case 1:
                    engine.actionForward(getContext(), hostFragment, mo);
                    return true;
                case 2:
                    engine.actionAddToProfile(getContext(), mo);
                    return true;
                case 3:
                    engine.actionSendToSavedMessages(getContext(), mo);
                    return true;
                case 4:
                    engine.actionSaveToMusic(getContext(), mo);
                    return true;
                case 5:
                    engine.actionShareFile(getContext(), mo);
                    return true;
                case 6:
                    engine.actionChromecast(getContext());
                    return true;
                case 7:
                    dismiss();
                    engine.actionShowInChat(getContext(), hostFragment, t);
                    return true;
                case 8:
                    engine.actionToggleAmbientLight();
                    ambientView.refreshAmbientSetting();
                    return true;
                case 9:
                    engine.showAddToPlaylistSheet(getContext(), t);
                    return true;
            }
            return false;
        });
        menu.show();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.didSetNewTheme || id == NotificationCenter.reloadInterface) {
            applyVisualStyle();
        } else if (id == NotificationCenter.messagePlayingProgressDidChanged) {
            LagramMusicEngine.get().notifyTelegramProgressChanged();
        } else {
            LagramMusicEngine.get().notifyTelegramStateChanged();
        }
    }

    // ==================== Queue RecyclerView + DiffUtil ====================

    private final class QueueAdapter extends RecyclerView.Adapter<QueueAdapter.VH> {

        private final ArrayList<LagramMusicTrack> items = new ArrayList<>();
        private int activeIndex = -1;

        void submit(List<LagramMusicTrack> next, int nextActiveIndex) {
            final List<LagramMusicTrack> oldList = new ArrayList<>(items);
            final List<LagramMusicTrack> newList = next != null ? new ArrayList<>(next) : Collections.emptyList();
            final int oldActive = activeIndex;
            activeIndex = nextActiveIndex;

            DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override
                public int getOldListSize() { return oldList.size(); }
                @Override
                public int getNewListSize() { return newList.size(); }
                @Override
                public boolean areItemsTheSame(int o, int n) {
                    return oldList.get(o).key().equals(newList.get(n).key());
                }
                @Override
                public boolean areContentsTheSame(int o, int n) {
                    return oldList.get(o).equals(newList.get(n)) && (o == oldActive) == (n == nextActiveIndex);
                }
            });
            items.clear();
            items.addAll(newList);
            diff.dispatchUpdatesTo(this);
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(7), AndroidUtilities.dp(8), AndroidUtilities.dp(7));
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
            return new VH(row, cover, title, sub);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            LagramMusicTrack t = items.get(position);
            boolean isActive = position == activeIndex;
            boolean graphite = LagramGraphite.enabled();
            int fg = graphite ? LagramGraphite.ink(dark) : (dark ? 0xFFF8FAFC : 0xFF0F172A);
            int subColor = graphite ? LagramGraphite.secondary(dark) : ColorUtils.setAlphaComponent(fg, 165);
            int activeAccent = graphite ? LagramGraphite.ink(dark) : palette.accent;

            h.title.setText(!TextUtils.isEmpty(t.title) ? t.title : LocaleController.getString(R.string.LagramMusicUnknownTitle));
            h.title.setTextColor(isActive ? activeAccent : fg);

            String artist = !TextUtils.isEmpty(t.artist) ? t.artist : LocaleController.getString(R.string.LagramMusicUnknownArtist);
            String dur = t.formatDuration();
            h.sub.setText(dur.isEmpty() ? artist : (artist + " • " + dur));
            h.sub.setTextColor(isActive ? (graphite ? LagramGraphite.secondary(dark) : ColorUtils.setAlphaComponent(palette.accent, 210)) : subColor);

            if (isActive) {
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(AndroidUtilities.dp(14));
                bg.setColor(graphite ? LagramGraphite.selected(dark) : ColorUtils.setAlphaComponent(palette.accent, dark ? 44 : 28));
                h.itemView.setBackground(bg);
            } else {
                h.itemView.setBackground(null);
            }

            LagramArtworkPipeline.bindCover(
                    h.cover, t, null,
                    AndroidUtilities.dp(92), AndroidUtilities.dp(10),
                    dark, activeAccent
            );

            h.itemView.setOnClickListener(v -> {
                int pos = h.getAdapterPosition();
                if (pos >= 0 && pos < items.size()) {
                    LagramMusicEngine.get().playQueueIndex(pos);
                }
            });
        }

        @Override
        public void onViewRecycled(@NonNull VH holder) {
            LagramArtworkPipeline.clearBinding(holder.cover);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final BackupImageView cover;
            final TextView title;
            final TextView sub;

            VH(View root, BackupImageView cover, TextView title, TextView sub) {
                super(root);
                this.cover = cover;
                this.title = title;
                this.sub = sub;
            }
        }
    }

    // ==================== Lyrics RecyclerView ====================

    private final class LyricsAdapter extends RecyclerView.Adapter<LyricsAdapter.VH> {

        private final ArrayList<LyricsLine> lines = new ArrayList<>();

        void setLines(List<LyricsLine> list) {
            lines.clear();
            if (list != null) lines.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            LinearLayout box = new LinearLayout(ctx);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(8), AndroidUtilities.dp(4), AndroidUtilities.dp(8));
            box.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView main = new TextView(ctx);
            main.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
            main.setTypeface(AndroidUtilities.bold());
            box.addView(main);

            TextView trans = new TextView(ctx);
            trans.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            trans.setVisibility(View.GONE);
            box.addView(trans, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));

            return new VH(box, main, trans);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            LyricsLine l = lines.get(position);
            boolean active = position == activeLyricIndex;
            int fg = dark ? 0xFFFFFFFF : 0xFF0F172A;
            h.main.setText(l.text);
            h.main.setTextColor(active ? fg : ColorUtils.setAlphaComponent(fg, dark ? 115 : 105));
            h.main.setScaleX(active ? 1.02f : 1f);
            h.main.setScaleY(active ? 1.02f : 1f);

            if (showTranslatedLyrics && !TextUtils.isEmpty(l.translated)) {
                h.trans.setVisibility(View.VISIBLE);
                h.trans.setText(l.translated);
                int transColor = LagramGraphite.enabled()
                        ? (active ? LagramGraphite.ink(dark) : LagramGraphite.secondary(dark))
                        : (active ? palette.accent : ColorUtils.setAlphaComponent(palette.accent, 155));
                h.trans.setTextColor(transColor);
            } else {
                h.trans.setVisibility(View.GONE);
            }

            h.itemView.setOnClickListener(v -> {
                if (l.timeMs >= 0) {
                    LagramMusicEngine.get().seekToMs(l.timeMs);
                }
            });
        }

        @Override
        public int getItemCount() {
            return lines.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final TextView main;
            final TextView trans;

            VH(View root, TextView main, TextView trans) {
                super(root);
                this.main = main;
                this.trans = trans;
            }
        }
    }
}
