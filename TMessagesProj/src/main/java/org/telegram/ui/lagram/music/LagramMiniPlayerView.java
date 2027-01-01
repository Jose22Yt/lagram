package org.telegram.ui.lagram.music;

import org.telegram.ui.lagram.LagramGraphite;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Minireproductor flotante tipo cápsula nativo de Lagram Music.
 * - Soporta Material 3 Expressive y PearlV4 en vivo.
 * - Incluye portada, título, artista, botón Play/Pause, botón de cierre/detención y barra de progreso.
 * - Evita invalidaciones y asignaciones innecesarias (umbral >= 0.5px en progreso y caché de textos).
 */
public final class LagramMiniPlayerView extends FrameLayout {

    public interface Listener {
        void onOpenPlayer();
        void onTogglePlayPause();
        void onClosePlayer();
    }

    private final LagramMusicSurface pillBg = new LagramMusicSurface(LagramMusicSurface.MODE_FLOATING_PILL);
    private final BackupImageView coverView;
    private final TextView titleView;
    private final TextView artistView;
    private final ImageView playPauseBtn;
    private final ImageView closeBtn;
    private final Paint progressTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Listener listener;
    private boolean dark = true;
    private final LagramCoverBinding artwork;
    private LagramMusicTrack track;
    private int themeAccent;
    private int accentColor = 0xFF38BDF8;
    private float progress = 0f;
    private float lastDrawnProgressPx = -1f;
    private String lastTitle = null;
    private String lastArtist = null;
    private boolean lastPlaying = false;
    private boolean initializedPlayIcon = false;

    public LagramMiniPlayerView(Context context) {
        super(context);
        setWillNotDraw(false);
        setBackground(pillBg);
        setClickable(true);
        setElevation(AndroidUtilities.dp(6));
        setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(10));

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        coverView = new BackupImageView(context);
        coverView.setRoundRadius(AndroidUtilities.dp(10));
        row.addView(coverView, LayoutHelper.createLinear(42, 42, 0, 0, 10, 0));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);

        titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        artistView = new TextView(context);
        artistView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(artistView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));

        row.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        playPauseBtn = new ImageView(context);
        playPauseBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        playPauseBtn.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8));
        playPauseBtn.setOnClickListener(v -> {
            if (listener != null) listener.onTogglePlayPause();
        });
        row.addView(playPauseBtn, LayoutHelper.createLinear(38, 38, 4, 0, 2, 0));

        closeBtn = new ImageView(context);
        closeBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        closeBtn.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8));
        closeBtn.setOnClickListener(v -> {
            if (listener != null) listener.onClosePlayer();
        });
        row.addView(closeBtn, LayoutHelper.createLinear(34, 34, 0, 0, 0, 0));

        addView(row, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

        setOnClickListener(v -> {
            if (listener != null) listener.onOpenPlayer();
        });

        artwork = new LagramCoverBinding(coverView, palette -> {
            if (accentColor != palette.accent) applyAccent(palette.accent);
        });
        applyTheme(true, accentColor);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void applyTheme(boolean dark, int accentColor) {
        boolean changed = this.dark != dark || themeAccent != accentColor;
        this.dark = dark;
        themeAccent = accentColor;
        applyAccent(changed || track == null ? LagramMusicColors.readable(themeAccent, dark) : this.accentColor);
        if (changed && track != null) bindArtwork();
    }

    private void bindArtwork() {
        artwork.bind(track, AndroidUtilities.dp(96), AndroidUtilities.dp(10), dark, themeAccent);
    }

    private void applyAccent(int accentColor) {
        this.accentColor = accentColor;
        boolean pearl = LagramConfig.isPearlV4DefaultStyle();
        pillBg.setPlaybackStyle(dark, pearl, accentColor);
        int textColor = pillBg.contentColor(dark ? 0xFFF8FAFC : 0xFF0F172A);
        int subColor = LagramGraphite.enabled() ? LagramGraphite.secondary(dark) : ColorUtils.setAlphaComponent(textColor, 175);
        titleView.setTextColor(textColor);
        artistView.setTextColor(subColor);
        closeBtn.setImageDrawable(LagramMusicIcons.create(LagramMusicIcons.ICON_CLOSE, subColor));
        progressTrackPaint.setColor(ColorUtils.setAlphaComponent(textColor, dark ? 34 : 24));
        progressFillPaint.setColor(accentColor);
        initializedPlayIcon = false;
        updatePlayIcon();
        invalidate();
    }

    public void bindState(LagramPlaybackState state) {
        if (state == null || state.currentTrack == null) {
            if (track != null) {
                track = null;
                artwork.clear();
            }
            setVisibility(View.GONE);
            return;
        }
        if (getVisibility() != View.VISIBLE) {
            setVisibility(View.VISIBLE);
        }

        LagramMusicTrack t = state.currentTrack;
        String title = !TextUtils.isEmpty(t.title) ? t.title : LocaleController.getString(R.string.LagramMusicUnknownTitle);
        String artist = !TextUtils.isEmpty(t.artist) ? t.artist : LocaleController.getString(R.string.LagramMusicUnknownArtist);
        if (!title.equals(lastTitle)) {
            lastTitle = title;
            titleView.setText(title);
        }
        if (!artist.equals(lastArtist)) {
            lastArtist = artist;
            artistView.setText(artist);
        }

        if (track == null || !track.key().equals(t.key()) || !TextUtils.equals(track.coverUrl, t.coverUrl)) {
            track = t;
            bindArtwork();
        } else {
            artwork.refreshEmbedded(t);
        }

        if (!initializedPlayIcon || lastPlaying != state.playing) {
            lastPlaying = state.playing;
            updatePlayIcon();
        }

        float p = state.progress01();
        float availW = Math.max(0f, getWidth() - AndroidUtilities.dp(24));
        float newPx = availW * p;
        if (Math.abs(newPx - lastDrawnProgressPx) >= 0.5f || p == 0f || p == 1f) {
            progress = p;
            lastDrawnProgressPx = newPx;
            invalidate();
        }
    }

    private void updatePlayIcon() {
        initializedPlayIcon = true;
        int iconColor = pillBg.contentColor(accentColor);
        playPauseBtn.setImageDrawable(LagramMusicIcons.create(
                lastPlaying ? LagramMusicIcons.ICON_PAUSE : LagramMusicIcons.ICON_PLAY,
                iconColor
        ));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float left = AndroidUtilities.dp(14);
        float right = w - AndroidUtilities.dp(14);
        float barH = AndroidUtilities.dpf2(2.4f);
        float bottom = h - AndroidUtilities.dp(3);
        float top = bottom - barH;
        float r = barH * 0.5f;
        canvas.drawRoundRect(left, top, right, bottom, r, r, progressTrackPaint);
        float fillRight = left + (right - left) * progress;
        if (fillRight > left + 0.5f) {
            canvas.drawRoundRect(left, top, fillRight, bottom, r, r, progressFillPaint);
        }
    }
}
