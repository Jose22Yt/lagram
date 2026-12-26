package org.telegram.ui.Components.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.music.MargyMusicModels.Track;

/**
 * Port fiel de `Lorg/telegram/ui/MargyTrackCell` (`classes5.dex`) con portadas reales
 * enlazadas mediante `BackupImageView` + `MargyCoverArtHelper`.
 */
public class MargyTrackRowView extends LinearLayout {

    public interface Callbacks {
        void onPlay(Track track);
        void onLike(Track track);
        void onMore(Track track, View anchor);
    }

    private final float density;
    private final Paint tilePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tilePath = new Path();
    private final RectF tileRect = new RectF();
    private final float[] radii = new float[8];

    private final FrameLayout coverBox;
    private final GradientDrawable coverBg;
    private final ImageView coverPlaceholder;
    private final BackupImageView coverImage;
    private final TextView titleView;
    private final TextView subtitleView;
    private final ImageView likeView;
    private final ImageView moreView;

    private boolean tile = true;
    private boolean first;
    private boolean last;
    private int cachedPathW = -1;
    private int cachedPathH = -1;
    private boolean cachedFirst;
    private boolean cachedLast;
    private boolean darkMode = true;
    private boolean pearlV4Style = false;
    private int cardColor = 0xFF1A2220;
    private int textColor = 0xFFEEF4F2;
    private int subColor = 0xFF93A59E;
    private int accentColor = 0xFF5AD6C6;
    private Track track;
    private boolean liked;
    private Callbacks callbacks;

    public MargyTrackRowView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(dp(64f));
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(true);
        setPadding(dp(26f), dp(8f), dp(18f), dp(10f));

        // Cover 46x46dp redondeado 12dp con portada real via BackupImageView
        coverBox = new FrameLayout(context);
        coverBg = new GradientDrawable();
        coverBg.setColor(0xFF282B31);
        coverBg.setCornerRadius(dp(12f));
        coverBox.setBackground(coverBg);
        coverBox.setClipToOutline(true);

        coverPlaceholder = new ImageView(context);
        coverPlaceholder.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_NOTE, 0xFF9AA3B2));
        coverBox.addView(coverPlaceholder, new FrameLayout.LayoutParams(dp(22f), dp(22f), Gravity.CENTER));

        coverImage = new BackupImageView(context);
        coverImage.setRoundRadius(dp(12f));
        coverBox.addView(coverImage, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LayoutParams coverLp = new LayoutParams(dp(46f), dp(46f));
        coverLp.rightMargin = dp(12f);
        addView(coverBox, coverLp);

        // Textos titulo + artista · duracion
        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        titleView = new TextView(context);
        titleView.setTextColor(textColor);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
        titleView.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(titleView);

        subtitleView = new TextView(context);
        subtitleView.setTextColor(subColor);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams subLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2f);
        texts.addView(subtitleView, subLp);
        addView(texts, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        // Boton corazon (like)
        likeView = new ImageView(context);
        int lpPad = dp(9f);
        likeView.setPadding(lpPad, lpPad, lpPad, lpPad);
        likeView.setOnClickListener(v -> {
            if (callbacks != null && track != null) callbacks.onLike(track);
        });
        addView(likeView, new LayoutParams(dp(40f), dp(40f)));

        // Boton menu ⋮
        moreView = new ImageView(context);
        moreView.setPadding(lpPad, lpPad, lpPad, lpPad);
        moreView.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_MORE, subColor));
        moreView.setOnClickListener(v -> {
            if (callbacks != null && track != null) callbacks.onMore(track, v);
        });
        addView(moreView, new LayoutParams(dp(36f), dp(40f)));

        setOnClickListener(v -> {
            if (callbacks != null && track != null) callbacks.onPlay(track);
        });
        updateLikeIcon();
    }

    private int dp(float v) { return Math.round(v * density); }

    public void setCallbacks(Callbacks callbacks) {
        this.callbacks = callbacks;
    }

    public void setTileEnabled(boolean enabled) {
        this.tile = enabled;
        invalidate();
    }

    public void setColors(int cardColor, int textColor, int subColor, int accentColor) {
        boolean inferredDark = (0.299 * Color.red(cardColor) + 0.587 * Color.green(cardColor) + 0.114 * Color.blue(cardColor)) <= 140;
        setStyle(cardColor, textColor, subColor, accentColor, inferredDark, false);
    }

    public void setStyle(int cardColor, int textColor, int subColor, int accentColor, boolean dark, boolean pearlV4) {
        this.darkMode = dark;
        this.pearlV4Style = pearlV4;
        this.cardColor = cardColor;
        this.textColor = textColor;
        this.subColor = subColor;
        this.accentColor = accentColor;
        titleView.setTextColor(textColor);
        subtitleView.setTextColor(subColor);
        int coverFill;
        int noteCol;
        if (pearlV4) {
            coverFill = dark ? 0xFF2A2D33 : 0xFFE8ECF2;
            noteCol = dark ? 0xFF9AA3B2 : 0xFF5C6675;
        } else {
            coverFill = LagramMaterial3Expressive.SHARED.surfaceContainerHigh(dark);
            noteCol = LagramMaterial3Expressive.SHARED.onSurfaceVariant(dark);
        }
        coverBg.setColor(coverFill);
        coverPlaceholder.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_NOTE, noteCol));
        moreView.setImageDrawable(MargyMusicIcons.create(MargyMusicIcons.ICON_MORE, subColor));
        updateLikeIcon();
        invalidate();
    }

    public void bind(Track track, boolean liked, boolean isFirst, boolean isLast) {
        bind(track, null, liked, isFirst, isLast);
    }

    public void bind(Track track, MessageObject resolvedMessage, boolean liked, boolean isFirst, boolean isLast) {
        if (track == null) return;
        this.track = track;
        this.liked = liked;
        this.first = isFirst;
        this.last = isLast;
        titleView.setText(track.title != null && !track.title.isEmpty() ? track.title : LocaleController.getString(R.string.LagramMusicUnknownTitle));
        String artist = (track.artist != null && !track.artist.isEmpty()) ? track.artist : LocaleController.getString(R.string.LagramMusicUnknownArtist);
        String sub = track.durationSec > 0 ? artist + " · " + track.formatDuration() : artist;
        subtitleView.setText(sub);
        MargyCoverArtHelper.bindCover(coverImage, track, resolvedMessage, dp(46f), dp(12f), darkMode, accentColor);
        updateLikeIcon();
        invalidate();
    }

    public FrameLayout getCoverBox() {
        return coverBox;
    }

    public Track getTrack() {
        return track;
    }

    public void setLiked(boolean liked) {
        if (this.liked != liked) {
            this.liked = liked;
            updateLikeIcon();
        }
    }

    private void updateLikeIcon() {
        int icon = liked ? MargyMusicIcons.ICON_HEART_FILL : MargyMusicIcons.ICON_HEART_OUTLINE;
        int col = liked ? accentColor : textColor;
        likeView.setImageDrawable(MargyMusicIcons.create(icon, col));
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (tile) {
            int w = getWidth();
            int h = getHeight();
            if (w != cachedPathW || h != cachedPathH || first != cachedFirst || last != cachedLast) {
                cachedPathW = w;
                cachedPathH = h;
                cachedFirst = first;
                cachedLast = last;
                float outer = dp(LagramMaterial3Expressive.CARD_OUTER_RADIUS_DP);
                float inner = dp(LagramMaterial3Expressive.CARD_INNER_RADIUS_DP);
                float topR = first ? outer : inner;
                float botR = last ? outer : inner;
                radii[0] = topR; radii[1] = topR;
                radii[2] = topR; radii[3] = topR;
                radii[4] = botR; radii[5] = botR;
                radii[6] = botR; radii[7] = botR;

                float side = dp(16f);
                float bottomGap = last ? 0f : dp(2f);
                tileRect.set(side, 0f, w - side, h - bottomGap);
                tilePath.rewind();
                tilePath.addRoundRect(tileRect, radii, Path.Direction.CW);
            }

            tilePaint.setColor(cardColor);
            canvas.drawPath(tilePath, tilePaint);

            if (!pearlV4Style) {
                LagramMaterial3Expressive.SHARED.drawHairlineBorderRadii(canvas, tileRect, radii, darkMode, 255);
            }

            if (isPressed()) {
                int pressCol = Color.argb(Math.round(255 * 0.07f),
                        Color.red(textColor), Color.green(textColor), Color.blue(textColor));
                tilePaint.setColor(pressCol);
                canvas.drawPath(tilePath, tilePaint);
            }
        }
        super.onDraw(canvas);
    }
}
