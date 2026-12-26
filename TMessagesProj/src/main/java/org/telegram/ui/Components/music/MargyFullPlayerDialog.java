package org.telegram.ui.Components.music;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.TranslateController;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.TranslateAlert2;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.blur3.drawable.PearlV4;
import org.telegram.ui.Components.music.MargyCoverArtHelper.CoverPalette;
import org.telegram.ui.Components.music.MargyLyricsEngine.Line;
import org.telegram.ui.Components.music.MargyLyricsEngine.Lyrics;
import org.telegram.ui.Components.music.MargyMusicModels.PlaybackHost;
import org.telegram.ui.Components.music.MargyMusicModels.Track;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reproductor a pantalla completa con paridad 1:1 con Margy Gram:
 * - Paleta dinámica extraída de la portada (respetando toggle `Ambient light`, PearlV4 y Material 3 Expressive)
 * - Barra superior: `⌄` + encabezado de 2 líneas (`Now playing` + fuente de cola) + `⋮` menú de 9 acciones reales
 * - Portada real (`BackupImageView` + bitmap), panel `Lyrics` con `lrclib.net` + traducción inline `文A` gratuita
 *   (`TranslateAlert2.fastStreamBatchAlternativeTranslate`) y panel `Queue` interactivo con portadas reales
 * - Fila de 5 controles de transporte (`Shuffle`, `Prev`, `Play/Pause` morph, `Next`, `Repeat`)
 * - Barra inferior: `≡+` Add to playlist, píldora segmentada `[ Lyrics | Queue ]`, y `➤` Share/Forward
 */
public class MargyFullPlayerDialog extends Dialog implements NotificationCenter.NotificationCenterDelegate {

    private static final int MODE_COVER = 0;
    private static final int MODE_LYRICS = 1;
    private static final int MODE_QUEUE = 2;

    private final float density;
    private final BaseFragment hostFragment;
    private final PlaybackHost host;
    private final MargyMusicStore store;
    private final MargyLyricsEngine lyricsEngine;
    private final Handler handler = new Handler(Looper.getMainLooper());

    public interface OnTrackChangedListener {
        void onTrackChanged(Track track);
    }

    private FrameLayout rootLayout;
    private MargyPlayerAmbientView ambientView;

    // Top bar
    private ImageView closeBtn;
    private MargySurfaceDrawable closeOrbBg;
    private TextView topTitleLabel;
    private TextView topSourceLabel;
    private ImageView moreBtn;
    private MargySurfaceDrawable moreOrbBg;

    // Center panels: Cover / Lyrics / Queue
    private FrameLayout coverFrame;
    private GradientDrawable coverFrameBg;
    private BackupImageView coverBackup;
    private ImageView coverImage;
    private ImageView coverNotePlaceholder;

    private LinearLayout lyricsPanel;
    private TextView lyricsTitleView;
    private TextView lyricsProviderView;
    private ImageView translateLyricsBtn;
    private MargySurfaceDrawable translateOrbBg;
    private ScrollView lyricsScroll;
    private LinearLayout lyricsContainer;

    private LinearLayout queuePanel;
    private TextView queueTitleView;
    private TextView queueCountView;
    private ScrollView queueScroll;
    private LinearLayout queueContainer;

    // Track info + like
    private TextView titleView;
    private TextView artistView;
    private ImageView likeBtn;
    private MargySurfaceDrawable likeOrbBg;

    // Seekbar
    private MargyWavySeekBarView seekBar;

    // 5-button transport row
    private ImageView shuffleBtn;
    private MargySurfaceDrawable shuffleOrbBg;
    private ImageView prevBtn;
    private MargySurfaceDrawable prevOrbBg;
    private MargyMorphButton playBtn;
    private ImageView nextBtn;
    private MargySurfaceDrawable nextOrbBg;
    private ImageView repeatBtn;
    private MargySurfaceDrawable repeatOrbBg;

    // Bottom action bar
    private ImageView addPlaylistBtn;
    private MargySurfaceDrawable addPlaylistOrbBg;
    private LinearLayout segmentedPill;
    private MargySurfaceDrawable segmentedPillBg;
    private TextView segLyricsBtn;
    private TextView segQueueBtn;
    private ImageView shareBtn;
    private MargySurfaceDrawable shareOrbBg;

    private int centerMode = MODE_COVER;
    private Lyrics currentLyrics;
    private boolean lyricsTranslated = false;
    private AtomicBoolean translateCancel;
    private final ArrayList<TextView> lyricOriginalViews = new ArrayList<>();
    private final ArrayList<TextView> lyricTranslatedViews = new ArrayList<>();
    private final ArrayList<String> translatedLines = new ArrayList<>();

    private Track lastTrack;
    private Bitmap pendingCover;
    private OnTrackChangedListener trackChangedListener;
    private int lastActiveLyricIdx = -2;
    private Boolean lastLikedState;
    private Boolean lastPlayingState;
    private Boolean lastShuffleState;
    private Integer lastRepeatState;
    private boolean observersRegistered = false;

    private boolean darkMode = true;
    private boolean pearlV4Style = true;
    private int primaryInk = Color.WHITE;
    private int secondaryInk = 0xB8EEF4F2;
    private int orbIconInk = Color.WHITE;
    private int accentColor = 0xFF5AD6C6;
    private int onAccentColor = 0xFF08201C;

    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            if (!isShowing()) return;
            syncUi();
            handler.postDelayed(this, 250L);
        }
    };

    public MargyFullPlayerDialog(Context context, PlaybackHost host,
                                 MargyMusicStore store, MargyLyricsEngine lyricsEngine) {
        this(context, null, host, store, lyricsEngine);
    }

    public MargyFullPlayerDialog(Context context, BaseFragment hostFragment, PlaybackHost host,
                                 MargyMusicStore store, MargyLyricsEngine lyricsEngine) {
        super(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        this.density = context.getResources().getDisplayMetrics().density;
        this.hostFragment = hostFragment;
        this.host = host;
        this.store = store;
        this.lyricsEngine = lyricsEngine;
    }

    private int dp(float v) { return Math.round(v * density); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Context ctx = getContext();

        rootLayout = new FrameLayout(ctx);

        ambientView = new MargyPlayerAmbientView(ctx);
        ambientView.setAmbientEnabled(LagramConfig.isMusicAmbientLightEnabled());
        rootLayout.addView(ambientView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        final int padH = dp(22f);
        final int baseTop = dp(32f);
        final int baseBot = dp(24f);
        col.setPadding(padH, baseTop, padH, baseBot);
        rootLayout.setOnApplyWindowInsetsListener((v, insets) -> {
            int topInset = insets.getSystemWindowInsetTop();
            int botInset = insets.getSystemWindowInsetBottom();
            col.setPadding(padH, Math.max(baseTop, topInset + dp(10f)), padH, Math.max(baseBot, botInset + dp(14f)));
            return insets;
        });

        // 1. TOP BAR: [⌄]   Now playing / Source   [⋮]
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setClipChildren(false);
        top.setClipToPadding(false);

        closeOrbBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_SECONDARY);
        closeBtn = makeOrbBtn(ctx, MargyMusicIcons.ICON_DOWN, closeOrbBg, dp(10f));
        closeBtn.setOnClickListener(v -> dismiss());
        top.addView(closeBtn, new LinearLayout.LayoutParams(dp(42f), dp(42f)));

        LinearLayout topTitles = new LinearLayout(ctx);
        topTitles.setOrientation(LinearLayout.VERTICAL);
        topTitles.setGravity(Gravity.CENTER);
        topTitleLabel = new TextView(ctx);
        topTitleLabel.setText(LocaleController.getString(R.string.LagramMusicNowPlaying));
        topTitleLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        topTitleLabel.setGravity(Gravity.CENTER);
        topTitles.addView(topTitleLabel);

        topSourceLabel = new TextView(ctx);
        topSourceLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        topSourceLabel.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        topSourceLabel.setGravity(Gravity.CENTER);
        topSourceLabel.setSingleLine(true);
        topSourceLabel.setEllipsize(TextUtils.TruncateAt.END);
        topTitles.addView(topSourceLabel);
        top.addView(topTitles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        moreOrbBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_SECONDARY);
        moreBtn = makeOrbBtn(ctx, MargyMusicIcons.ICON_MORE, moreOrbBg, dp(10f));
        moreBtn.setOnClickListener(this::showOverflowMenu);
        top.addView(moreBtn, new LinearLayout.LayoutParams(dp(42f), dp(42f)));
        col.addView(top, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // 2. CENTER AREA (Cover / Lyrics / Queue)
        FrameLayout centerHost = new FrameLayout(ctx);
        centerHost.setClipChildren(false);
        centerHost.setClipToPadding(false);

        // 2a. Cover (cuadrado responsivo que se adapta a pantallas compactas)
        coverFrame = new FrameLayout(ctx) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int availW = MeasureSpec.getSize(widthMeasureSpec);
                int availH = MeasureSpec.getSize(heightMeasureSpec);
                int maxSide = dp(276f);
                int side = maxSide;
                if (availW > 0) side = Math.min(side, availW);
                if (availH > 0) side = Math.min(side, availH);
                side = Math.max(dp(160f), side);
                int exact = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY);
                super.onMeasure(exact, exact);
            }
        };
        coverFrameBg = new GradientDrawable();
        coverFrameBg.setCornerRadius(dp(28f));
        coverFrame.setBackground(coverFrameBg);
        coverFrame.setClipToOutline(true);
        coverFrame.setElevation(dp(16f));

        coverNotePlaceholder = new ImageView(ctx);
        coverFrame.addView(coverNotePlaceholder, new FrameLayout.LayoutParams(dp(72f), dp(72f), Gravity.CENTER));

        coverBackup = new BackupImageView(ctx);
        coverBackup.setRoundRadius(dp(28f));
        coverFrame.addView(coverBackup, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        coverImage = new ImageView(ctx);
        coverImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverImage.setVisibility(View.GONE);
        coverFrame.addView(coverImage, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        centerHost.addView(coverFrame, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        // 2b. Lyrics panel (header "Lyrics" + "lrclib.net" + 文A translate orb + scrollable lines)
        lyricsPanel = new LinearLayout(ctx);
        lyricsPanel.setOrientation(LinearLayout.VERTICAL);
        lyricsPanel.setVisibility(View.GONE);

        LinearLayout lyrHeader = new LinearLayout(ctx);
        lyrHeader.setOrientation(LinearLayout.HORIZONTAL);
        lyrHeader.setGravity(Gravity.CENTER_VERTICAL);
        lyrHeader.setPadding(dp(4f), dp(6f), dp(4f), dp(10f));

        LinearLayout lyrTitleCol = new LinearLayout(ctx);
        lyrTitleCol.setOrientation(LinearLayout.VERTICAL);
        lyricsTitleView = new TextView(ctx);
        lyricsTitleView.setText(LocaleController.getString(R.string.LagramMusicLyrics));
        lyricsTitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
        lyricsTitleView.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        lyrTitleCol.addView(lyricsTitleView);

        lyricsProviderView = new TextView(ctx);
        lyricsProviderView.setText("lrclib.net");
        lyricsProviderView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        lyrTitleCol.addView(lyricsProviderView);
        lyrHeader.addView(lyrTitleCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        translateOrbBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_SECONDARY);
        translateLyricsBtn = makeOrbBtn(ctx, MargyMusicIcons.ICON_TRANSLATE, translateOrbBg, dp(9f));
        translateLyricsBtn.setOnClickListener(v -> toggleLyricsTranslation());
        lyrHeader.addView(translateLyricsBtn, new LinearLayout.LayoutParams(dp(40f), dp(40f)));
        lyricsPanel.addView(lyrHeader);

        lyricsScroll = new ScrollView(ctx);
        lyricsScroll.setVerticalScrollBarEnabled(false);
        lyricsContainer = new LinearLayout(ctx);
        lyricsContainer.setOrientation(LinearLayout.VERTICAL);
        lyricsContainer.setPadding(dp(4f), dp(4f), dp(4f), dp(16f));
        lyricsScroll.addView(lyricsContainer);
        lyricsPanel.addView(lyricsScroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        centerHost.addView(lyricsPanel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 2c. Queue panel
        queuePanel = new LinearLayout(ctx);
        queuePanel.setOrientation(LinearLayout.VERTICAL);
        queuePanel.setVisibility(View.GONE);

        LinearLayout qHeader = new LinearLayout(ctx);
        qHeader.setOrientation(LinearLayout.HORIZONTAL);
        qHeader.setGravity(Gravity.CENTER_VERTICAL);
        qHeader.setPadding(dp(4f), dp(6f), dp(4f), dp(10f));
        queueTitleView = new TextView(ctx);
        queueTitleView.setText(LocaleController.getString(R.string.LagramMusicQueue));
        queueTitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
        queueTitleView.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        qHeader.addView(queueTitleView, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        queueCountView = new TextView(ctx);
        queueCountView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        qHeader.addView(queueCountView);
        queuePanel.addView(qHeader);

        queueScroll = new ScrollView(ctx);
        queueScroll.setVerticalScrollBarEnabled(false);
        queueContainer = new LinearLayout(ctx);
        queueContainer.setOrientation(LinearLayout.VERTICAL);
        queueScroll.addView(queueContainer);
        queuePanel.addView(queueScroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        centerHost.addView(queuePanel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams centerLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        centerLp.topMargin = dp(10f);
        centerLp.bottomMargin = dp(12f);
        col.addView(centerHost, centerLp);

        // 3. INFO + LIKE ORB
        LinearLayout infoRow = new LinearLayout(ctx);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);
        infoRow.setGravity(Gravity.CENTER_VERTICAL);
        infoRow.setClipChildren(false);
        infoRow.setClipToPadding(false);

        LinearLayout tcol = new LinearLayout(ctx);
        tcol.setOrientation(LinearLayout.VERTICAL);
        titleView = new TextView(ctx);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 21f);
        titleView.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        tcol.addView(titleView);

        artistView = new TextView(ctx);
        artistView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        tcol.addView(artistView);
        LinearLayout.LayoutParams tcolLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tcolLp.rightMargin = dp(12f);
        infoRow.addView(tcol, tcolLp);

        likeOrbBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_SECONDARY);
        likeBtn = makeOrbBtn(ctx, MargyMusicIcons.ICON_HEART_OUTLINE, likeOrbBg, dp(10f));
        likeBtn.setOnClickListener(v -> {
            Track t = host.getCurrentTrack();
            if (t != null) {
                store.toggleLike(t);
                syncUi();
            }
        });
        infoRow.addView(likeBtn, new LinearLayout.LayoutParams(dp(44f), dp(44f)));
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        infoLp.bottomMargin = dp(10f);
        col.addView(infoRow, infoLp);

        // 4. WAVY SEEKBAR
        seekBar = new MargyWavySeekBarView(ctx);
        seekBar.setListener(p -> host.seekTo(p));
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52f));
        skLp.bottomMargin = dp(14f);
        col.addView(seekBar, skLp);

        // 5. 5-BUTTON TRANSPORT ROW: [Shuffle] [Prev] [Play/Pause] [Next] [Repeat]
        LinearLayout ctrls = new LinearLayout(ctx);
        ctrls.setOrientation(LinearLayout.HORIZONTAL);
        ctrls.setGravity(Gravity.CENTER);
        ctrls.setClipChildren(false);
        ctrls.setClipToPadding(false);

        shuffleOrbBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_SECONDARY);
        shuffleBtn = makeOrbBtn(ctx, MargyMusicIcons.ICON_SHUFFLE, shuffleOrbBg, dp(10f));
        shuffleBtn.setOnClickListener(v -> {
            host.toggleShuffle();
            lastShuffleState = null;
            syncUi();
        });
        ctrls.addView(shuffleBtn, new LinearLayout.LayoutParams(dp(42f), dp(42f)));

        prevOrbBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_SECONDARY);
        prevBtn = makeOrbBtn(ctx, MargyMusicIcons.ICON_PREV, prevOrbBg, dp(12f));
        prevBtn.setOnClickListener(v -> { host.previous(); syncUi(); });
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(dp(50f), dp(50f));
        prevLp.leftMargin = dp(12f);
        ctrls.addView(prevBtn, prevLp);

        playBtn = new MargyMorphButton(ctx, dp(28f));
        playBtn.setOnClickListener(v -> { host.togglePlayPause(); syncUi(); });
        LinearLayout.LayoutParams plLp = new LinearLayout.LayoutParams(dp(70f), dp(70f));
        plLp.setMargins(dp(16f), 0, dp(16f), 0);
        ctrls.addView(playBtn, plLp);

        nextOrbBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_SECONDARY);
        nextBtn = makeOrbBtn(ctx, MargyMusicIcons.ICON_NEXT, nextOrbBg, dp(12f));
        nextBtn.setOnClickListener(v -> { host.next(); syncUi(); });
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(dp(50f), dp(50f));
        nextLp.rightMargin = dp(12f);
        ctrls.addView(nextBtn, nextLp);

        repeatOrbBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_SECONDARY);
        repeatBtn = makeOrbBtn(ctx, MargyMusicIcons.ICON_REPEAT, repeatOrbBg, dp(10f));
        repeatBtn.setOnClickListener(v -> {
            host.cycleRepeatMode();
            lastRepeatState = null;
            syncUi();
        });
        ctrls.addView(repeatBtn, new LinearLayout.LayoutParams(dp(42f), dp(42f)));

        LinearLayout.LayoutParams ctrlLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ctrlLp.bottomMargin = dp(18f);
        col.addView(ctrls, ctrlLp);

        // 6. BOTTOM ACTION BAR: [≡+]   [ Lyrics | Queue ]   [➤]
        LinearLayout bottomBar = new LinearLayout(ctx);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setClipChildren(false);
        bottomBar.setClipToPadding(false);

        addPlaylistOrbBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_SECONDARY);
        addPlaylistBtn = makeOrbBtn(ctx, MargyMusicIcons.ICON_PLAYLIST_ADD, addPlaylistOrbBg, dp(10f));
        addPlaylistBtn.setOnClickListener(v -> {
            Track t = host.getCurrentTrack();
            if (t != null) {
                MargyPlayerLauncher.showAddToPlaylistBottomSheet(getContext(), store, t, null);
            }
        });
        bottomBar.addView(addPlaylistBtn, new LinearLayout.LayoutParams(dp(42f), dp(42f)));

        View spacerL = new View(ctx);
        bottomBar.addView(spacerL, new LinearLayout.LayoutParams(0, 1, 1f));

        segmentedPill = new LinearLayout(ctx);
        segmentedPill.setOrientation(LinearLayout.HORIZONTAL);
        segmentedPill.setGravity(Gravity.CENTER_VERTICAL);
        segmentedPill.setPadding(dp(4f), dp(4f), dp(4f), dp(4f));
        segmentedPillBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_SEARCH_PILL);
        segmentedPill.setBackground(segmentedPillBg);

        segLyricsBtn = makeSegmentTab(ctx, LocaleController.getString(R.string.LagramMusicLyrics));
        segLyricsBtn.setOnClickListener(v -> setCenterMode(centerMode == MODE_LYRICS ? MODE_COVER : MODE_LYRICS));
        segmentedPill.addView(segLyricsBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34f)));

        segQueueBtn = makeSegmentTab(ctx, LocaleController.getString(R.string.LagramMusicQueue));
        segQueueBtn.setOnClickListener(v -> setCenterMode(centerMode == MODE_QUEUE ? MODE_COVER : MODE_QUEUE));
        segmentedPill.addView(segQueueBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34f)));

        bottomBar.addView(segmentedPill, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(42f)));

        View spacerR = new View(ctx);
        bottomBar.addView(spacerR, new LinearLayout.LayoutParams(0, 1, 1f));

        shareOrbBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_ORB_SECONDARY);
        shareBtn = makeOrbBtn(ctx, MargyMusicIcons.ICON_SHARE, shareOrbBg, dp(10f));
        shareBtn.setOnClickListener(v -> {
            Track t = host.getCurrentTrack();
            MessageObject mo = t != null ? host.resolveMessageObject(t) : null;
            MargyPlayerLauncher.actionForward(getContext(), hostFragment, t, mo);
        });
        bottomBar.addView(shareBtn, new LinearLayout.LayoutParams(dp(42f), dp(42f)));

        col.addView(bottomBar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        rootLayout.addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        setContentView(rootLayout);
        applyLagramTheme();
        if (pendingCover != null && !pendingCover.isRecycled()) {
            applyCoverBitmap(pendingCover);
        }
        syncUi();
    }

    private TextView makeSegmentTab(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        tv.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(dp(16f), 0, dp(16f), 0);
        return tv;
    }

    private void setCenterMode(int mode) {
        this.centerMode = mode;
        coverFrame.setVisibility(mode == MODE_COVER ? View.VISIBLE : View.GONE);
        lyricsPanel.setVisibility(mode == MODE_LYRICS ? View.VISIBLE : View.GONE);
        queuePanel.setVisibility(mode == MODE_QUEUE ? View.VISIBLE : View.GONE);
        updateSegmentedPillStyle();
        if (mode == MODE_LYRICS && currentLyrics != null && currentLyrics.synced) {
            lastActiveLyricIdx = -2;
            highlightLyric(currentLyrics.activeIndex((long) (host.getDurationMs() * host.getProgress())));
        } else if (mode == MODE_QUEUE) {
            renderQueue();
        }
    }

    private void updateSegmentedPillStyle() {
        if (segLyricsBtn == null || segQueueBtn == null) return;
        styleSegment(segLyricsBtn, centerMode == MODE_LYRICS);
        styleSegment(segQueueBtn, centerMode == MODE_QUEUE);
    }

    private void styleSegment(TextView tv, boolean active) {
        if (active) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(17f));
            bg.setColor(ColorUtils.setAlphaComponent(accentColor, darkMode ? 76 : 44));
            tv.setBackground(bg);
            tv.setTextColor(accentColor);
        } else {
            tv.setBackground(null);
            tv.setTextColor(secondaryInk);
        }
    }

    private void showOverflowMenu(View anchor) {
        final Track track = host.getCurrentTrack();
        final MessageObject mo = track != null ? host.resolveMessageObject(track) : null;
        final boolean isTg = mo != null;
        final boolean hasChat = track != null && track.dialogId != 0 && track.messageId != 0;
        final boolean ambientOn = LagramConfig.isMusicAmbientLightEnabled();

        final ArrayList<CharSequence> labels = new ArrayList<>();
        final ArrayList<Integer> ids = new ArrayList<>();
        labels.add(LocaleController.getString(R.string.Forward)); ids.add(1);
        if (isTg) {
            labels.add(LocaleController.getString(R.string.AudioAddToProfile)); ids.add(2);
            labels.add(LocaleController.getString(R.string.SavedMessages)); ids.add(3);
            labels.add(LocaleController.getString(R.string.SaveToMusic)); ids.add(4);
        }
        labels.add(LocaleController.getString(R.string.ShareFile)); ids.add(5);
        labels.add(LocaleController.getString(R.string.VideoPlayerChromecast)); ids.add(6);
        if (hasChat) {
            labels.add(LocaleController.getString(R.string.ShowInChat)); ids.add(7);
        }
        labels.add(LocaleController.getString(R.string.LagramMusicAmbientLight) + (ambientOn ? " ✓" : "")); ids.add(8);
        labels.add(LocaleController.getString(R.string.LagramMusicPlaylists)); ids.add(9);

        String dlgTitle = (track != null && !TextUtils.isEmpty(track.title))
                ? track.title
                : LocaleController.getString(R.string.LagramTabMusic);
        new AlertDialog.Builder(getContext())
                .setTitle(dlgTitle)
                .setItems(labels.toArray(new CharSequence[0]), (d, which) -> {
                    if (which < 0 || which >= ids.size()) return;
                    switch (ids.get(which)) {
                        case 1:
                            MargyPlayerLauncher.actionForward(getContext(), hostFragment, track, mo);
                            break;
                        case 2:
                            MargyPlayerLauncher.actionAddToProfile(getContext(), mo);
                            break;
                        case 3:
                            MargyPlayerLauncher.actionSaveToSavedMessages(getContext(), mo);
                            break;
                        case 4:
                            MargyPlayerLauncher.actionSaveToMusicFolder(getContext(), mo);
                            break;
                        case 5:
                            MargyPlayerLauncher.actionShare(getContext(), track, mo);
                            break;
                        case 6:
                            MargyPlayerLauncher.actionChromecast(getContext());
                            break;
                        case 7:
                            dismiss();
                            if (track != null) {
                                MargyPlayerLauncher.openInChat(getContext(), hostFragment, track.dialogId, track.messageId);
                            }
                            break;
                        case 8:
                            boolean nextAmbient = !LagramConfig.isMusicAmbientLightEnabled();
                            LagramConfig.setMusicAmbientLightEnabled(nextAmbient);
                            if (ambientView != null) {
                                ambientView.setAmbientEnabled(nextAmbient);
                            }
                            applyLagramTheme();
                            break;
                        case 9:
                            if (track != null) {
                                MargyPlayerLauncher.showAddToPlaylistBottomSheet(getContext(), store, track, null);
                            }
                            break;
                    }
                })
                .show();
    }

    private void applyLagramTheme() {
        if (rootLayout == null) return;
        LagramConfig.ensureLoaded();
        darkMode = Theme.isCurrentThemeDark();
        pearlV4Style = LagramConfig.isPearlV4DefaultStyle();
        boolean ambientOn = LagramConfig.isMusicAmbientLightEnabled();

        int fallbackAccent;
        if (pearlV4Style) {
            int themeAccent = Theme.getColor(Theme.key_chats_actionBackground);
            if (themeAccent == 0 || Color.alpha(themeAccent) <= 128) {
                themeAccent = Theme.getColor(Theme.key_featuredStickers_addButton);
            }
            fallbackAccent = (themeAccent != 0 && Color.alpha(themeAccent) > 128)
                    ? (themeAccent | 0xFF000000)
                    : (darkMode ? 0xFF60A5FA : 0xFF2563EB);
        } else {
            fallbackAccent = LagramMaterial3Expressive.SHARED.m3Accent(darkMode) | 0xFF000000;
        }

        // Paleta dinámica extraída de la portada cuando Ambient light está activo
        CoverPalette palette = MargyCoverArtHelper.computePalette(pendingCover, darkMode, ambientOn, fallbackAccent);
        accentColor = palette.accent;
        onAccentColor = palette.onAccent;

        int bg;
        int coverBgCol;
        int noteCol;
        if (pearlV4Style) {
            bg = ambientOn ? palette.bgTint : (darkMode ? 0xFF0F1115 : 0xFFF2F4F8);
            primaryInk = darkMode ? 0xFFF3F6FA : 0xFF14171C;
            secondaryInk = darkMode ? 0xB8DCE3EE : 0xB8556070;
            orbIconInk = primaryInk;
            coverBgCol = darkMode ? 0xFF23262C : 0xFFE6EAF2;
            noteCol = darkMode ? 0xFF8D96A5 : 0xFF5D6777;
        } else {
            LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;
            bg = ambientOn ? ColorUtils.blendARGB(m3.surface(darkMode), accentColor, darkMode ? 0.14f : 0.08f) : m3.surface(darkMode);
            primaryInk = m3.onSurface(darkMode);
            secondaryInk = m3.onSurfaceVariant(darkMode);
            orbIconInk = m3.onSecondaryContainer(darkMode);
            coverBgCol = m3.surfaceContainerHigh(darkMode);
            noteCol = m3.onSurfaceVariant(darkMode);
        }

        rootLayout.setBackgroundColor(bg);
        if (ambientView != null) {
            ambientView.setStrength(darkMode ? 0.62f : 0.28f);
            ambientView.setAmbientEnabled(ambientOn);
        }
        Window win = getWindow();
        if (win != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            View decor = win.getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (darkMode) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }

        // Top bar
        closeOrbBg.setStyle(darkMode, pearlV4Style, accentColor);
        closeBtn.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_DOWN, orbIconInk));
        topTitleLabel.setTextColor(secondaryInk);
        topSourceLabel.setTextColor(primaryInk);
        moreOrbBg.setStyle(darkMode, pearlV4Style, accentColor);
        moreBtn.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_MORE, orbIconInk));

        // Cover & panels
        coverFrameBg.setColor(coverBgCol);
        coverFrameBg.setStroke(Math.max(1, dp(1f)),
                pearlV4Style ? (darkMode ? 0x26FFFFFF : 0x1A000000)
                        : ColorUtils.setAlphaComponent(LagramMaterial3Expressive.SHARED.outlineVariant(darkMode), darkMode ? 120 : 95));
        coverNotePlaceholder.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_NOTE, noteCol));

        lyricsTitleView.setTextColor(primaryInk);
        lyricsProviderView.setTextColor(secondaryInk);
        translateOrbBg.setStyle(darkMode, pearlV4Style, accentColor);
        translateOrbBg.setActive(lyricsTranslated);
        translateLyricsBtn.setImageDrawable(MargyMusicIcons.create(
                MargyMusicIcons.ICON_TRANSLATE, lyricsTranslated ? accentColor : orbIconInk));

        queueTitleView.setTextColor(primaryInk);
        queueCountView.setTextColor(secondaryInk);

        // Info & seekbar
        titleView.setTextColor(primaryInk);
        artistView.setTextColor(secondaryInk);
        likeOrbBg.setStyle(darkMode, pearlV4Style, accentColor);
        seekBar.setColors(accentColor, ColorUtils.setAlphaComponent(primaryInk, darkMode ? 70 : 54), secondaryInk);

        // Transport
        shuffleOrbBg.setStyle(darkMode, pearlV4Style, accentColor);
        prevOrbBg.setStyle(darkMode, pearlV4Style, accentColor);
        prevBtn.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_PREV, orbIconInk));
        playBtn.setColors(accentColor, onAccentColor);
        playBtn.setBorder(pearlV4Style ? (darkMode ? 0x38FFFFFF : 0x22000000) : Color.TRANSPARENT, pearlV4Style ? Math.max(1f, dp(1f)) : 0f);
        playBtn.setElevation(pearlV4Style ? dp(6f) : dp(8f));
        lastPlayingState = null;
        nextOrbBg.setStyle(darkMode, pearlV4Style, accentColor);
        nextBtn.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_NEXT, orbIconInk));
        repeatOrbBg.setStyle(darkMode, pearlV4Style, accentColor);

        // Bottom bar
        addPlaylistOrbBg.setStyle(darkMode, pearlV4Style, accentColor);
        addPlaylistBtn.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_PLAYLIST_ADD, orbIconInk));
        segmentedPillBg.setStyle(darkMode, pearlV4Style, accentColor);
        updateSegmentedPillStyle();
        shareOrbBg.setStyle(darkMode, pearlV4Style, accentColor);
        shareBtn.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_SHARE, orbIconInk));

        lastLikedState = null;
        lastShuffleState = null;
        lastRepeatState = null;
        if (currentLyrics != null) {
            renderLyrics();
        }
        if (centerMode == MODE_QUEUE) {
            renderQueue();
        }
    }

    private ImageView makeOrbBtn(Context ctx, int iconType, MargySurfaceDrawable bg, int padPx) {
        ImageView iv = new ImageView(ctx);
        iv.setPadding(padPx, padPx, padPx, padPx);
        iv.setImageDrawable(MargyMusicIcons.create(iconType, orbIconInk));
        iv.setBackground(bg);
        iv.setClickable(true);
        iv.setFocusable(true);
        return iv;
    }

    public void setOnTrackChangedListener(OnTrackChangedListener listener) {
        this.trackChangedListener = listener;
    }

    public void refreshNow() {
        if (isShowing()) {
            syncUi();
        }
    }

    public void setCoverBitmap(Bitmap bitmap) {
        this.pendingCover = bitmap;
        applyCoverBitmap(bitmap);
        if (rootLayout != null) {
            applyLagramTheme();
        }
    }

    private void applyCoverBitmap(Bitmap bitmap) {
        if (ambientView != null) {
            ambientView.setSource(bitmap);
        }
        if (coverImage != null) {
            if (bitmap != null && !bitmap.isRecycled()) {
                coverImage.setImageBitmap(bitmap);
                coverImage.setVisibility(View.VISIBLE);
                if (coverNotePlaceholder != null) coverNotePlaceholder.setVisibility(View.GONE);
            } else {
                coverImage.setImageDrawable(null);
                coverImage.setVisibility(View.GONE);
                if (coverNotePlaceholder != null) coverNotePlaceholder.setVisibility(View.VISIBLE);
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!observersRegistered) {
            observersRegistered = true;
            NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewTheme);
            NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.reloadInterface);
        }
        applyLagramTheme();
        handler.removeCallbacks(progressTick);
        handler.post(progressTick);
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(progressTick);
        cancelLyricsTranslation();
        if (observersRegistered) {
            observersRegistered = false;
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.reloadInterface);
        }
        super.onStop();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.didSetNewTheme || id == NotificationCenter.reloadInterface) {
            applyLagramTheme();
            syncUi();
        }
    }

    private void syncUi() {
        if (titleView == null) return;
        Track cur = host.getCurrentTrack();
        if (cur == null) return;

        String srcLabel = host.getQueueSourceLabel();
        if (TextUtils.isEmpty(srcLabel)) {
            srcLabel = cur.isExternal()
                    ? LocaleController.getString(R.string.LagramMusicOnline)
                    : LocaleController.getString(R.string.LagramMusicFromChats);
        }
        topSourceLabel.setText(srcLabel);

        boolean trackChanged = lastTrack == null || !cur.key().equals(lastTrack.key());
        if (trackChanged) {
            lastTrack = cur;
            titleView.setText(cur.title);
            artistView.setText(cur.artist);
            if (coverImage != null) {
                coverImage.setImageDrawable(null);
                coverImage.setVisibility(View.GONE);
            }
            if (coverNotePlaceholder != null) {
                coverNotePlaceholder.setVisibility(View.VISIBLE);
            }
            MessageObject mo = host.resolveMessageObject(cur);
            MargyCoverArtHelper.bindCover(coverBackup, cur, mo, dp(268f), dp(28f), darkMode, accentColor);
            if (trackChangedListener != null) {
                trackChangedListener.onTrackChanged(cur);
            }
            cancelLyricsTranslation();
            lyricsTranslated = false;
            translatedLines.clear();
            loadLyrics(cur);
            if (centerMode == MODE_QUEUE) {
                renderQueue();
            }
        }

        boolean playing = host.isPlaying();
        long dur = host.getDurationMs();
        float prog = host.getProgress();
        seekBar.setDuration(dur);
        seekBar.setProgress(prog);
        seekBar.setPlaying(playing);
        int activeOrbInk = pearlV4Style
                ? accentColor
                : LagramMaterial3Expressive.SHARED.onPrimaryContainer(darkMode);
        if (lastPlayingState == null || lastPlayingState.booleanValue() != playing) {
            boolean animateState = lastPlayingState != null;
            lastPlayingState = playing;
            playBtn.setIconAnimated(MargyMusicIcons.create(
                    playing ? MargyMusicIcons.ICON_PAUSE : MargyMusicIcons.ICON_PLAY, onAccentColor), animateState);
            playBtn.setShape(playing ? 0.30f : 0.50f, 0.24f, animateState);
            if (coverFrame != null) {
                float targetCoverScale = playing ? 1.0f : 0.90f;
                coverFrame.animate().cancel();
                if (animateState) {
                    coverFrame.animate()
                            .scaleX(targetCoverScale)
                            .scaleY(targetCoverScale)
                            .setDuration(260L)
                            .setInterpolator(LagramMaterial3Expressive.EMPHASIZED_DECELERATE)
                            .start();
                } else {
                    coverFrame.setScaleX(targetCoverScale);
                    coverFrame.setScaleY(targetCoverScale);
                }
            }
        }

        boolean liked = store.isLiked(cur);
        if (lastLikedState == null || lastLikedState.booleanValue() != liked) {
            lastLikedState = liked;
            likeOrbBg.setActive(liked);
            likeBtn.setImageDrawable(MargyMusicIcons.create(
                    liked ? MargyMusicIcons.ICON_HEART_FILL : MargyMusicIcons.ICON_HEART_OUTLINE,
                    liked ? activeOrbInk : orbIconInk));
        }

        boolean shuf = host.isShuffleEnabled();
        if (lastShuffleState == null || lastShuffleState.booleanValue() != shuf) {
            lastShuffleState = shuf;
            shuffleOrbBg.setActive(shuf);
            shuffleBtn.setImageDrawable(MargyMusicIcons.create(
                    MargyMusicIcons.ICON_SHUFFLE, shuf ? activeOrbInk : orbIconInk));
        }

        int rep = host.getRepeatMode();
        if (lastRepeatState == null || lastRepeatState.intValue() != rep) {
            lastRepeatState = rep;
            repeatOrbBg.setActive(rep > 0);
            int repIcon = rep == 2 ? MargyMusicIcons.ICON_REPEAT_ONE : MargyMusicIcons.ICON_REPEAT;
            repeatBtn.setImageDrawable(MargyMusicIcons.create(repIcon, rep > 0 ? activeOrbInk : orbIconInk));
        }

        if (centerMode == MODE_LYRICS && currentLyrics != null && currentLyrics.synced) {
            highlightLyric(currentLyrics.activeIndex((long) (dur * prog)));
        }
    }

    private void loadLyrics(final Track track) {
        currentLyrics = null;
        lastActiveLyricIdx = -2;
        lyricOriginalViews.clear();
        lyricTranslatedViews.clear();
        lyricsContainer.removeAllViews();
        TextView loading = new TextView(getContext());
        loading.setText(LocaleController.getString(R.string.LagramMusicSearchingLyrics));
        loading.setTextColor(secondaryInk);
        loading.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
        lyricsContainer.addView(loading);

        lyricsEngine.fetch(track.title, track.artist, track.durationSec, lyrics -> {
            if (lastTrack == null || !track.key().equals(lastTrack.key())) return;
            currentLyrics = lyrics;
            renderLyrics();
        });
    }

    private void renderLyrics() {
        if (lyricsContainer == null) return;
        lyricsContainer.removeAllViews();
        lyricOriginalViews.clear();
        lyricTranslatedViews.clear();
        lastActiveLyricIdx = -2;
        translateOrbBg.setActive(lyricsTranslated);
        translateLyricsBtn.setImageDrawable(MargyMusicIcons.create(
                MargyMusicIcons.ICON_TRANSLATE, lyricsTranslated ? accentColor : orbIconInk));

        if (currentLyrics == null || currentLyrics.lines.isEmpty()) {
            TextView tv = new TextView(getContext());
            tv.setText(LocaleController.getString(R.string.LagramMusicNoLyrics));
            tv.setTextColor(secondaryInk);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
            lyricsContainer.addView(tv);
            return;
        }
        for (int i = 0; i < currentLyrics.lines.size(); i++) {
            final Line line = currentLyrics.lines.get(i);
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(7f), 0, dp(7f));
            if (currentLyrics.synced && line.timeMs >= 0) {
                row.setOnClickListener(v -> {
                    long dur = host.getDurationMs();
                    if (dur > 0) host.seekTo(line.timeMs / (float) dur);
                });
            }

            TextView orig = new TextView(getContext());
            orig.setText(line.text);
            orig.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f);
            orig.setTextColor(ColorUtils.setAlphaComponent(primaryInk, 150));
            orig.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            row.addView(orig);
            lyricOriginalViews.add(orig);

            TextView trans = new TextView(getContext());
            trans.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            trans.setTextColor(ColorUtils.setAlphaComponent(accentColor, 225));
            String existingTr = (i < translatedLines.size()) ? translatedLines.get(i) : null;
            if (lyricsTranslated && !TextUtils.isEmpty(existingTr)) {
                trans.setText(existingTr);
                trans.setVisibility(View.VISIBLE);
            } else {
                trans.setVisibility(View.GONE);
            }
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = dp(2f);
            row.addView(trans, tlp);
            lyricTranslatedViews.add(trans);

            lyricsContainer.addView(row);
        }

        // Footer "Lyrics: lrclib.net"
        TextView footer = new TextView(getContext());
        footer.setText("Lyrics: lrclib.net");
        footer.setTextColor(ColorUtils.setAlphaComponent(secondaryInk, 165));
        footer.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        footer.setPadding(0, dp(16f), 0, dp(8f));
        lyricsContainer.addView(footer);
    }

    private void toggleLyricsTranslation() {
        if (currentLyrics == null || currentLyrics.lines.isEmpty()) return;
        lyricsTranslated = !lyricsTranslated;
        translateOrbBg.setActive(lyricsTranslated);
        translateLyricsBtn.setImageDrawable(MargyMusicIcons.create(
                MargyMusicIcons.ICON_TRANSLATE, lyricsTranslated ? accentColor : orbIconInk));

        if (!lyricsTranslated) {
            cancelLyricsTranslation();
            for (int i = 0; i < lyricTranslatedViews.size(); i++) {
                lyricTranslatedViews.get(i).setVisibility(View.GONE);
            }
            return;
        }

        // Si ya tenemos traducciones cacheadas en memoria para esta canción, muéstralas al instante
        if (translatedLines.size() == currentLyrics.lines.size()) {
            for (int i = 0; i < lyricTranslatedViews.size(); i++) {
                String tr = translatedLines.get(i);
                TextView tv = lyricTranslatedViews.get(i);
                if (!TextUtils.isEmpty(tr)) {
                    tv.setText(tr);
                    tv.setVisibility(View.VISIBLE);
                }
            }
            return;
        }

        // Traduce en streaming por lotes sin requerir Telegram Premium
        cancelLyricsTranslation();
        final AtomicBoolean cancelFlag = new AtomicBoolean(false);
        translateCancel = cancelFlag;

        ArrayList<String> texts = new ArrayList<>(currentLyrics.lines.size());
        translatedLines.clear();
        for (int i = 0; i < currentLyrics.lines.size(); i++) {
            texts.add(currentLyrics.lines.get(i).text);
            translatedLines.add("");
        }

        String toLng = TranslateAlert2.normalizeFastLang(TranslateController.currentLanguage());
        if (TextUtils.isEmpty(toLng)) toLng = "es";

        TranslateAlert2.fastStreamBatchAlternativeTranslate(
                texts,
                toLng,
                cancelFlag,
                (index, translated) -> {
                    if (cancelFlag.get() || !lyricsTranslated) return;
                    if (index != null && index >= 0 && index < translatedLines.size() && !TextUtils.isEmpty(translated)) {
                        translatedLines.set(index, translated);
                        if (index < lyricTranslatedViews.size()) {
                            TextView tv = lyricTranslatedViews.get(index);
                            tv.setText(translated);
                            tv.setVisibility(View.VISIBLE);
                        }
                    }
                },
                (allOk, anyOk) -> {}
        );
    }

    private void cancelLyricsTranslation() {
        if (translateCancel != null) {
            translateCancel.set(true);
            translateCancel = null;
        }
    }

    private void highlightLyric(int idx) {
        if (idx == lastActiveLyricIdx) return;
        lastActiveLyricIdx = idx;
        int dim = ColorUtils.setAlphaComponent(primaryInk, 125);
        for (int i = 0; i < lyricOriginalViews.size(); i++) {
            TextView tv = lyricOriginalViews.get(i);
            boolean active = (i == idx);
            tv.setTextColor(active ? primaryInk : dim);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, active ? 19.5f : 16.5f);
            if (active && lyricsScroll != null) {
                View row = (View) tv.getParent();
                if (row != null) {
                    int targetY = Math.max(0, row.getTop() - lyricsScroll.getHeight() / 3);
                    lyricsScroll.smoothScrollTo(0, targetY);
                }
            }
        }
    }

    private void renderQueue() {
        if (queueContainer == null) return;
        queueContainer.removeAllViews();
        List<Track> queue = host.getQueue();
        int curIdx = host.getCurrentQueueIndex();
        queueCountView.setText(queue.size() == 1
                ? LocaleController.getString(R.string.LagramMusicTrackOne)
                : LocaleController.formatString(R.string.LagramMusicTracksMany, queue.size()));

        if (queue.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setText(LocaleController.getString(R.string.LagramMusicQueueEmpty));
            empty.setTextColor(secondaryInk);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
            empty.setPadding(dp(4f), dp(12f), dp(4f), dp(12f));
            queueContainer.addView(empty);
            return;
        }

        for (int i = 0; i < queue.size(); i++) {
            final int idx = i;
            final Track t = queue.get(i);
            final boolean isCurrent = (i == curIdx);

            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8f), dp(8f), dp(8f), dp(8f));
            row.setClickable(true);
            if (isCurrent) {
                GradientDrawable hi = new GradientDrawable();
                hi.setCornerRadius(dp(14f));
                hi.setColor(ColorUtils.setAlphaComponent(accentColor, darkMode ? 52 : 34));
                row.setBackground(hi);
            }
            row.setOnClickListener(v -> {
                host.playQueueIndex(idx);
                syncUi();
                renderQueue();
            });

            BackupImageView thumb = new BackupImageView(getContext());
            thumb.setRoundRadius(dp(10f));
            MessageObject mo = host.resolveMessageObject(t);
            MargyCoverArtHelper.bindCover(thumb, t, mo, dp(42f), dp(10f), darkMode, accentColor);
            LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(dp(42f), dp(42f));
            thLp.rightMargin = dp(10f);
            row.addView(thumb, thLp);

            LinearLayout texts = new LinearLayout(getContext());
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView tv = new TextView(getContext());
            tv.setText(!TextUtils.isEmpty(t.title) ? t.title : LocaleController.getString(R.string.LagramMusicUnknownTitle));
            tv.setTextColor(isCurrent ? accentColor : primaryInk);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
            tv.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(tv);

            TextView sv = new TextView(getContext());
            String artist = !TextUtils.isEmpty(t.artist) ? t.artist : LocaleController.getString(R.string.LagramMusicUnknownArtist);
            sv.setText(t.durationSec > 0 ? artist + " · " + t.formatDuration() : artist);
            sv.setTextColor(secondaryInk);
            sv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
            sv.setSingleLine(true);
            sv.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(sv);
            row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            queueContainer.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }
}
