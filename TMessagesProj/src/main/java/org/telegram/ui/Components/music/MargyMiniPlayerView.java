package org.telegram.ui.Components.music;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.MessageObject;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.blur3.drawable.PearlV4;
import org.telegram.ui.Components.music.MargyMusicModels.Track;

/**
 * Port fiel de `Lorg/telegram/ui/MargyMiniPlayer` (`classes5.dex`),
 * con portadas reales (`BackupImageView` + bitmap fallback), adaptado a PearlV4 y Material 3 Expressive.
 */
public class MargyMiniPlayerView extends LinearLayout {

    public interface Callbacks {
        void onOpenPlayer();
        void onPlayPause();
        void onNext();
        default void onClose() {}
    }

    private final float density;
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private final GradientDrawable coverBg;
    private final ImageView coverNote;
    private final BackupImageView coverBackup;
    private final ImageView coverImage;
    private final TextView titleView;
    private final TextView artistView;
    private final ImageView playView;
    private final ImageView nextView;
    private final ImageView closeView;
    private int iconColor = 0xFFEEF4F2;
    private int accentColor = 0xFF5AD6C6;
    private boolean darkMode = true;
    private boolean pearlV4Style = false;
    private float progress;
    private boolean playing;
    private Boolean lastIconPlaying;
    private String lastCoverTrackKey;
    private Callbacks callbacks;

    public MargyMiniPlayerView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);
        setClickable(true);
        setPadding(dp(12f), dp(8f), dp(10f), dp(10f));
        setMinimumHeight(dp(58f));
        setElevation(dp(6f));
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int w = view.getWidth();
                int h = view.getHeight();
                if (w > 0 && h > 0) {
                    outline.setRoundRect(0, 0, w, h, h * 0.5f);
                }
            }
        });

        bgPaint.setColor(0xFF1F2A27);
        barPaint.setColor(accentColor);

        FrameLayout cover = new FrameLayout(context);
        coverBg = new GradientDrawable();
        coverBg.setColor(0xFF2B3A35);
        coverBg.setCornerRadius(dp(14f));
        cover.setBackground(coverBg);
        cover.setClipToOutline(true);

        coverNote = new ImageView(context);
        coverNote.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_NOTE, 0xFF8AA39B));
        cover.addView(coverNote, new FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER));

        coverBackup = new BackupImageView(context);
        coverBackup.setRoundRadius(dp(14f));
        cover.addView(coverBackup, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        coverImage = new ImageView(context);
        coverImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverImage.setVisibility(GONE);
        cover.addView(coverImage, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LayoutParams covLp = new LayoutParams(dp(40f), dp(40f));
        covLp.rightMargin = dp(10f);
        addView(cover, covLp);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        titleView = new TextView(context);
        titleView.setTextColor(0xFFEEF4F2);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        titleView.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(titleView);

        artistView = new TextView(context);
        artistView.setTextColor(0xFF9DB0AA);
        artistView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(artistView);
        addView(texts, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        playView = makeButton(context, MargyMusicIcons.ICON_PLAY);
        playView.setOnClickListener(v -> { if (callbacks != null) callbacks.onPlayPause(); });
        addView(playView, new LayoutParams(dp(40f), dp(40f)));

        nextView = makeButton(context, MargyMusicIcons.ICON_NEXT);
        nextView.setOnClickListener(v -> { if (callbacks != null) callbacks.onNext(); });
        addView(nextView, new LayoutParams(dp(36f), dp(40f)));

        closeView = makeButton(context, MargyMusicIcons.ICON_CLOSE);
        closeView.setOnClickListener(v -> { if (callbacks != null) callbacks.onClose(); });
        addView(closeView, new LayoutParams(dp(34f), dp(40f)));

        setOnClickListener(v -> { if (callbacks != null) callbacks.onOpenPlayer(); });
    }

    private int dp(float v) { return Math.round(v * density); }

    private ImageView makeButton(Context ctx, int iconType) {
        ImageView iv = new ImageView(ctx);
        int p = dp(9f);
        iv.setPadding(p, p, p, p);
        iv.setImageDrawable(MargyMusicIcons.create(iconType, iconColor));
        return iv;
    }

    public void setCallbacks(Callbacks callbacks) { this.callbacks = callbacks; }

    public void setCoverBitmap(Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) {
            coverImage.setImageBitmap(bitmap);
            coverImage.setVisibility(VISIBLE);
        } else {
            coverImage.setImageDrawable(null);
            coverImage.setVisibility(GONE);
        }
    }

    public void setColors(int bgColor, int accentColor, int textColor, int subColor) {
        boolean inferredDark = (0.299 * Color.red(bgColor) + 0.587 * Color.green(bgColor) + 0.114 * Color.blue(bgColor)) <= 140;
        setStyle(bgColor, accentColor, textColor, subColor, inferredDark, false);
    }

    public void setStyle(int bgColor, int accentColor, int textColor, int subColor, boolean dark, boolean pearlV4) {
        this.darkMode = dark;
        this.pearlV4Style = pearlV4;
        this.accentColor = accentColor;
        bgPaint.setColor(bgColor);
        barPaint.setColor(accentColor);
        iconColor = textColor;
        titleView.setTextColor(textColor);
        artistView.setTextColor(subColor);

        int coverFill;
        int noteColor;
        if (pearlV4) {
            coverFill = dark ? 0xFF2A2D33 : 0xFFE6EAF0;
            noteColor = dark ? 0xFF9AA3B2 : 0xFF5C6675;
        } else {
            coverFill = LagramMaterial3Expressive.SHARED.surfaceContainerHighest(dark);
            noteColor = LagramMaterial3Expressive.SHARED.onSurfaceVariant(dark);
        }
        coverBg.setColor(coverFill);
        coverNote.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_NOTE, noteColor));
        playView.setImageDrawable(MargyMusicIcons.create(playing ? MargyMusicIcons.ICON_PAUSE : MargyMusicIcons.ICON_PLAY, iconColor));
        nextView.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_NEXT, iconColor));
        closeView.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_CLOSE, subColor));
        setElevation(pearlV4 ? dp(4f) : dp(6f));
        invalidateOutline();
        invalidate();
    }

    public void update(Track track, boolean playing, float progress01) {
        update(track, null, playing, progress01);
    }

    public void update(Track track, MessageObject resolvedMessage, boolean playing, float progress01) {
        this.playing = playing;
        this.progress = Math.max(0f, Math.min(1f, progress01));
        if (track == null) {
            lastCoverTrackKey = null;
            setVisibility(GONE);
            return;
        }
        setVisibility(VISIBLE);
        titleView.setText(track.title);
        artistView.setText(track.artist);
        String key = track.key();
        if (!key.equals(lastCoverTrackKey)) {
            lastCoverTrackKey = key;
            coverImage.setImageDrawable(null);
            coverImage.setVisibility(GONE);
            MargyCoverArtHelper.bindCover(coverBackup, track, resolvedMessage, dp(40f), dp(14f), darkMode, accentColor);
        }
        if (lastIconPlaying == null || lastIconPlaying.booleanValue() != playing) {
            lastIconPlaying = playing;
            playView.setImageDrawable(MargyMusicIcons.create(playing ? MargyMusicIcons.ICON_PAUSE : MargyMusicIcons.ICON_PLAY, iconColor));
        }
        invalidate();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float r = h * 0.5f;
        rect.set(0f, 0f, w, h);

        if (pearlV4Style) {
            // Base opaca Grafito/Pearl para evitar que el texto de la lista traspase el mini-reproductor
            bgPaint.setColor(darkMode ? 0xF51A1D24 : 0xF7F7F9FC);
            canvas.drawRoundRect(rect, r, r, bgPaint);
            PearlV4.SHARED.drawChip(canvas, rect, darkMode, 0.96f);
        } else {
            LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;
            bgPaint.setColor(m3.surfaceContainerHighest(darkMode) | 0xFF000000);
            canvas.drawRoundRect(rect, r, r, bgPaint);
            m3.drawHairlineBorder(canvas, rect, r, darkMode, 255);
        }

        if (isPressed()) {
            int ink = darkMode ? Color.WHITE : Color.BLACK;
            bgPaint.setColor(ColorUtils.setAlphaComponent(ink, darkMode ? 24 : 16));
            canvas.drawRoundRect(rect, r, r, bgPaint);
        }

        if (progress > 0f) {
            float inset = Math.max(dp(24f), r);
            float barH = dp(3f);
            float avail = Math.max(0f, w - inset * 2f);
            float pw = avail * progress;
            if (pw > 0.5f) {
                float bottomPad = dp(2f);
                rect.set(inset, h - barH - bottomPad, inset + pw, h - bottomPad);
                canvas.drawRoundRect(rect, barH * 0.5f, barH * 0.5f, barPaint);
            }
        }
        super.onDraw(canvas);
    }
}
