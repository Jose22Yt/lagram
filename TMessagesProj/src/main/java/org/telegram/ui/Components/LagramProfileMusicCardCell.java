package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;

import java.util.Locale;

/**
 * SkyGram-inspired native Profile Music Card for Lagram.
 * Displays the contact's saved profile song with real album artwork extracted from
 * TLRPC.Document thumbs (and ID3 AudioInfo cover when playing), harmonized to the
 * contact's Telegram profile colors when no artwork is embedded.
 */
@SuppressLint("ViewConstructor")
public class LagramProfileMusicCardCell extends View implements NotificationCenter.NotificationCenterDelegate {

    public interface Delegate {
        void onPlayPauseClicked();
        void onCardClicked();
    }

    private static final int CARD_HEIGHT_DP = 88;
    private static final int SIDE_MARGIN_DP = 12;
    private static final float CARD_RADIUS_DP = 20f;
    private static final int COVER_SIZE_DP = 40;
    private static final float COVER_RADIUS_DP = 10f;
    private static final int PLAY_BTN_SIZE_DP = 34;

    private final ImageReceiver backdropImage = new ImageReceiver(this);
    private final ImageReceiver coverImage = new ImageReceiver(this);

    private final Paint fallbackBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cardRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coverFallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coverRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint playBtnPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint playIconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eqBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coverBitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    private final Path cardClipPath = new Path();
    private final Path coverClipPath = new Path();
    private final Path playTrianglePath = new Path();
    private final RectF cardRect = new RectF();
    private final RectF coverRect = new RectF();
    private final RectF playBtnRect = new RectF();
    private final RectF badgeRect = new RectF();
    private final RectF timeRect = new RectF();
    private final RectF progressTrackRect = new RectF();
    private final RectF progressFillRect = new RectF();
    private final RectF eqBarRect = new RectF();
    private final Rect srcBitmapRect = new Rect();

    private final Drawable musicNoteIcon;
    private final ButtonBounce cardBounce = new ButtonBounce(this);
    private final ButtonBounce playBounce = new ButtonBounce(this);

    private int currentAccount;
    private long currentDocumentId;
    @Nullable
    private TLRPC.Document currentDocument;
    private int durationSec;
    private boolean hasEmbeddedThumb;
    private boolean attachedToWindow;
    private boolean trackingPlayPress;

    private int profileColor1 = 0xFF3B5D9E;
    private int profileColor2 = 0xFF5A82CA;
    private int lastGradientW;
    private int lastGradientH;
    private int lastGradColor1;
    private int lastGradColor2;
    private int lastScrimH;

    private Text badgeText;
    private Text titleText;
    private Text artistText;
    private Text timeText;
    private String lastTimeLabel = "";

    private boolean isPlayingThis;
    private boolean isCurrentTrack;
    private float currentProgress;

    @Nullable
    private Delegate delegate;

    public LagramProfileMusicCardCell(Context context) {
        super(context);

        backdropImage.setAspectFit(false);
        backdropImage.setCrossfadeWithOldImage(true);
        backdropImage.setRoundRadius(dp(CARD_RADIUS_DP));

        coverImage.setAspectFit(false);
        coverImage.setCrossfadeWithOldImage(true);
        coverImage.setRoundRadius(dp(COVER_RADIUS_DP));

        pillBgPaint.setColor(0x62000000);
        pillRimPaint.setStyle(Paint.Style.STROKE);
        pillRimPaint.setStrokeWidth(dpf2(1f));
        pillRimPaint.setColor(0x28FFFFFF);

        cardRimPaint.setStyle(Paint.Style.STROKE);
        cardRimPaint.setStrokeWidth(dpf2(1f));
        cardRimPaint.setColor(0x2EFFFFFF);

        coverFallbackPaint.setColor(0x36FFFFFF);
        coverRimPaint.setStyle(Paint.Style.STROKE);
        coverRimPaint.setStrokeWidth(dpf2(1f));
        coverRimPaint.setColor(0x4DFFFFFF);

        playBtnPaint.setColor(Color.WHITE);
        playIconPaint.setColor(0xFF111318);
        playIconPaint.setStyle(Paint.Style.FILL);

        progressTrackPaint.setColor(0x38FFFFFF);
        progressFillPaint.setColor(Color.WHITE);
        eqBarPaint.setColor(Color.WHITE);

        musicNoteIcon = context.getResources().getDrawable(R.drawable.files_music).mutate();
        musicNoteIcon.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));

        String badgeLabel = getString(R.string.AccDescrProfileMusic);
        if (TextUtils.isEmpty(badgeLabel)) {
            badgeLabel = "Profile Music";
        }
        badgeText = new Text(badgeLabel, 9.5f, AndroidUtilities.bold());
        titleText = new Text("", 13.5f, AndroidUtilities.bold());
        artistText = new Text("", 11.5f);
        timeText = new Text("", 9.5f, AndroidUtilities.bold());
    }

    public void setDelegate(@Nullable Delegate delegate) {
        this.delegate = delegate;
    }

    public void setProfileColors(int color1, int color2) {
        if (color1 == 0 && color2 == 0) {
            color1 = 0xFF232832;
            color2 = 0xFF343C4A;
        } else if (color2 == 0) {
            color2 = color1;
        } else if (color1 == 0) {
            color1 = color2;
        }
        if (this.profileColor1 != color1 || this.profileColor2 != color2) {
            this.profileColor1 = color1;
            this.profileColor2 = color2;
            lastGradColor1 = 0;
            lastGradColor2 = 0;
            invalidate();
        }
    }

    public void setMusicDocument(int account, @Nullable TLRPC.Document document) {
        if (this.currentAccount != account && attachedToWindow) {
            unregisterObservers();
            this.currentAccount = account;
            registerObservers();
        } else {
            this.currentAccount = account;
        }
        backdropImage.setCurrentAccount(account);
        coverImage.setCurrentAccount(account);

        final long docId = document != null ? document.id : 0L;
        final boolean changed = docId != currentDocumentId || document != currentDocument;
        this.currentDocument = document;
        this.currentDocumentId = docId;

        if (document == null) {
            hasEmbeddedThumb = false;
            durationSec = 0;
            backdropImage.clearImage();
            coverImage.clearImage();
            titleText = new Text("", 13.5f, AndroidUtilities.bold());
            artistText = new Text("", 11.5f);
            lastTimeLabel = "";
            timeText = new Text("", 9.5f, AndroidUtilities.bold());
            updatePlaybackState();
            invalidate();
            return;
        }

        CharSequence rawTitle = ProfileMusicView.getTitle(document);
        CharSequence rawAuthor = ProfileMusicView.getAuthor(document);
        if (TextUtils.isEmpty(rawTitle)) {
            rawTitle = getString(R.string.AudioUnknownTitle);
        }
        if (TextUtils.isEmpty(rawAuthor)) {
            rawAuthor = getString(R.string.AudioUnknownArtist);
        }

        int dur = 0;
        if (document.attributes != null) {
            for (int i = 0; i < document.attributes.size(); i++) {
                TLRPC.DocumentAttribute attr = document.attributes.get(i);
                if (attr instanceof TLRPC.TL_documentAttributeAudio) {
                    dur = (int) Math.max(0, Math.round(attr.duration));
                    break;
                }
            }
        }
        durationSec = dur;

        titleText = new Text(rawTitle, 13.5f, AndroidUtilities.bold());
        artistText = new Text(rawAuthor, 11.5f);
        setContentDescription(getString(R.string.AccDescrProfileMusic) + " " + rawAuthor + " — " + rawTitle);

        if (changed) {
            loadArtworkForDocument(document);
        }
        updatePlaybackState();
        invalidate();
    }

    private void loadArtworkForDocument(@NonNull TLRPC.Document document) {
        TLRPC.PhotoSize bigThumb = null;
        TLRPC.PhotoSize smallThumb = null;
        if (document.thumbs != null && !document.thumbs.isEmpty()) {
            bigThumb = FileLoader.getClosestPhotoSizeWithSize(document.thumbs, 320);
            smallThumb = FileLoader.getClosestPhotoSizeWithSize(document.thumbs, 90);
            if (bigThumb instanceof TLRPC.TL_photoStrippedSize) {
                bigThumb = null;
            }
            if (smallThumb == bigThumb) {
                smallThumb = null;
            }
        }
        if (bigThumb != null) {
            hasEmbeddedThumb = true;
            ImageLocation bigLoc = ImageLocation.getForDocument(bigThumb, document);
            ImageLocation smallLoc = smallThumb != null ? ImageLocation.getForDocument(smallThumb, document) : null;
            backdropImage.setImage(bigLoc, "320_320", smallLoc, "90_90_b", null, 0, null, document, 1);
            coverImage.setImage(bigLoc, "120_120", smallLoc, "60_60_b", null, 0, null, document, 1);
        } else {
            hasEmbeddedThumb = false;
            backdropImage.clearImage();
            coverImage.clearImage();
        }
    }

    private void registerObservers() {
        NotificationCenter nc = NotificationCenter.getInstance(currentAccount);
        nc.addObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        nc.addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        nc.addObserver(this, NotificationCenter.messagePlayingDidStart);
        nc.addObserver(this, NotificationCenter.messagePlayingDidReset);
    }

    private void unregisterObservers() {
        NotificationCenter nc = NotificationCenter.getInstance(currentAccount);
        nc.removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        nc.removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        nc.removeObserver(this, NotificationCenter.messagePlayingDidStart);
        nc.removeObserver(this, NotificationCenter.messagePlayingDidReset);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attachedToWindow = true;
        backdropImage.onAttachedToWindow();
        coverImage.onAttachedToWindow();
        registerObservers();
        updatePlaybackState();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        attachedToWindow = false;
        trackingPlayPress = false;
        playBounce.setPressed(false);
        cardBounce.setPressed(false);
        unregisterObservers();
        backdropImage.onDetachedFromWindow();
        coverImage.onDetachedFromWindow();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (!attachedToWindow || account != currentAccount) {
            return;
        }
        final boolean prevPlaying = isPlayingThis;
        final boolean prevCurrent = isCurrentTrack;
        final float prevProg = currentProgress;
        final String prevTime = lastTimeLabel;
        updatePlaybackState();
        if (isPlayingThis != prevPlaying || isCurrentTrack != prevCurrent
                || Math.abs(currentProgress - prevProg) > 0.001f
                || !TextUtils.equals(lastTimeLabel, prevTime)) {
            invalidate();
        }
    }

    private void updatePlaybackState() {
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        boolean matches = false;
        if (playing != null && currentDocumentId != 0L) {
            TLRPC.Document playingDoc = playing.getDocument();
            if (playingDoc != null && playingDoc.id == currentDocumentId) {
                matches = true;
            }
        }
        isCurrentTrack = matches;
        if (matches) {
            isPlayingThis = !MediaController.getInstance().isMessagePaused();
            currentProgress = Utilities.clamp01(playing.audioProgress);
            int curSec = Math.max(0, playing.audioProgressSec);
            int totSec = durationSec > 0 ? durationSec : Math.max(curSec, (int) Math.round(playing.getDuration()));
            updateTimeLabel(totSec > 0 ? formatSec(curSec) + " / " + formatSec(totSec) : formatSec(curSec));
        } else {
            isPlayingThis = false;
            currentProgress = 0f;
            updateTimeLabel(durationSec > 0 ? formatSec(durationSec) : "");
        }
    }

    private void updateTimeLabel(@NonNull String label) {
        if (!TextUtils.equals(lastTimeLabel, label)) {
            lastTimeLabel = label;
            timeText = new Text(label, 9.5f, AndroidUtilities.bold());
        }
    }

    private static String formatSec(int totalSec) {
        int s = Math.max(0, totalSec);
        int mins = s / 60;
        int secs = s % 60;
        return String.format(Locale.US, "%d:%02d", mins, secs);
    }

    @Nullable
    private Bitmap getPlayingAudioCoverFallback() {
        if (!isCurrentTrack) {
            return null;
        }
        AudioInfo info = MediaController.getInstance().getAudioInfo();
        if (info == null) {
            return null;
        }
        Bitmap cover = info.getCover();
        if (cover == null || cover.isRecycled()) {
            cover = info.getSmallCover();
        }
        return cover != null && !cover.isRecycled() ? cover : null;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(
                MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dp(CARD_HEIGHT_DP), MeasureSpec.EXACTLY)
        );
    }

    private boolean isInPlayHitArea(float x, float y) {
        float slop = dp(8);
        return x >= playBtnRect.left - slop && x <= playBtnRect.right + slop
                && y >= playBtnRect.top - slop && y <= playBtnRect.bottom + slop;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        final float x = event.getX();
        final float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                trackingPlayPress = isInPlayHitArea(x, y);
                if (trackingPlayPress) {
                    playBounce.setPressed(true);
                } else {
                    cardBounce.setPressed(true);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (trackingPlayPress && !isInPlayHitArea(x, y)) {
                    playBounce.setPressed(false);
                } else if (!trackingPlayPress && !cardRect.contains(x, y)) {
                    cardBounce.setPressed(false);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (trackingPlayPress) {
                    boolean fire = playBounce.isPressed();
                    playBounce.setPressed(false);
                    trackingPlayPress = false;
                    if (fire && delegate != null) {
                        delegate.onPlayPauseClicked();
                    }
                } else {
                    boolean fire = cardBounce.isPressed();
                    cardBounce.setPressed(false);
                    if (fire && delegate != null) {
                        delegate.onCardClicked();
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                playBounce.setPressed(false);
                cardBounce.setPressed(false);
                trackingPlayPress = false;
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private void ensureShaders(int w, int h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        if (lastGradientW != w || lastGradientH != h || lastGradColor1 != profileColor1 || lastGradColor2 != profileColor2) {
            lastGradientW = w;
            lastGradientH = h;
            lastGradColor1 = profileColor1;
            lastGradColor2 = profileColor2;
            int topC = ColorUtils.blendARGB(profileColor2, 0xFF0E1117, 0.28f);
            int botC = ColorUtils.blendARGB(profileColor1, 0xFF0A0C10, 0.52f);
            fallbackBgPaint.setShader(new LinearGradient(
                    0f, 0f, w, h,
                    new int[]{topC, botC},
                    new float[]{0f, 1f},
                    Shader.TileMode.CLAMP
            ));
        }
        if (lastScrimH != h) {
            lastScrimH = h;
            scrimPaint.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    new int[]{0x48000000, 0x33000000, 0xD2000000},
                    new float[]{0f, 0.38f, 1f},
                    Shader.TileMode.CLAMP
            ));
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final int w = getWidth();
        final int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        final float sideMargin = dp(SIDE_MARGIN_DP);
        final float cardLeft = sideMargin;
        final float cardRight = Math.max(cardLeft + dp(40), w - sideMargin);
        final float cardW = cardRight - cardLeft;

        ensureShaders(Math.round(cardW), h);
        final float radius = dp(CARD_RADIUS_DP);
        cardRect.set(cardLeft, 0f, cardRight, h);

        final float cardScale = cardBounce.getScale(0.015f);
        canvas.save();
        if (cardScale != 1f) {
            canvas.scale(cardScale, cardScale, cardRect.centerX(), cardRect.centerY());
        }

        cardClipPath.rewind();
        cardClipPath.addRoundRect(cardRect, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(cardClipPath);

        // 1. Background layer: real album cover (from document.thumbs or playing AudioInfo) or tonal profile gradient
        Bitmap id3Fallback = (!hasEmbeddedThumb || !backdropImage.hasBitmapImage()) ? getPlayingAudioCoverFallback() : null;
        if (hasEmbeddedThumb && backdropImage.hasBitmapImage()) {
            backdropImage.setImageCoords(cardRect.left, cardRect.top, cardRect.width(), cardRect.height());
            backdropImage.draw(canvas);
        } else if (id3Fallback != null) {
            drawBitmapCenterCrop(canvas, id3Fallback, cardRect);
        } else {
            canvas.save();
            canvas.translate(cardRect.left, cardRect.top);
            canvas.drawRect(0f, 0f, cardRect.width(), cardRect.height(), fallbackBgPaint);
            canvas.restore();
        }

        // 2. Cinematic vertical readability scrim
        canvas.drawRect(cardRect, scrimPaint);

        // 3. Top row: compact left "Profile Music" glass pill + right duration pill
        final float padH = dp(10);
        final float topY = dp(8);
        final float pillH = dp(19);

        final float eqWidth = dp(9.5f);
        final float badgeW = dp(8) + eqWidth + dp(5) + badgeText.getWidth() + dp(8);
        badgeRect.set(cardLeft + padH, topY, cardLeft + padH + badgeW, topY + pillH);
        canvas.drawRoundRect(badgeRect, pillH * 0.5f, pillH * 0.5f, pillBgPaint);
        canvas.drawRoundRect(badgeRect, pillH * 0.5f, pillH * 0.5f, pillRimPaint);

        // Equalizer bars inside badge
        final float eqLeft = badgeRect.left + dp(7.5f);
        final float eqBottom = badgeRect.bottom - dp(5);
        final float eqMaxH = dp(8.5f);
        final float barW = dpf2(1.8f);
        final float barGap = dpf2(2.0f);
        final long nowMs = isPlayingThis ? SystemClock.uptimeMillis() : 0L;
        for (int i = 0; i < 3; i++) {
            float frac;
            if (isPlayingThis) {
                double phase = (nowMs / (180.0 + i * 35.0)) + i * 1.4;
                frac = 0.35f + 0.65f * (float) (0.5 + 0.5 * Math.sin(phase));
            } else {
                frac = i == 1 ? 0.92f : (i == 0 ? 0.58f : 0.72f);
            }
            float bh = Math.max(dpf2(2.2f), eqMaxH * frac);
            float bx = eqLeft + i * (barW + barGap);
            eqBarRect.set(bx, eqBottom - bh, bx + barW, eqBottom);
            canvas.drawRoundRect(eqBarRect, barW * 0.5f, barW * 0.5f, eqBarPaint);
        }
        badgeText.draw(canvas, eqLeft + eqWidth + dp(4.5f), badgeRect.centerY(), Color.WHITE, 0.95f);

        if (!TextUtils.isEmpty(lastTimeLabel)) {
            float tw = timeText.getWidth() + dp(14);
            timeRect.set(cardRight - padH - tw, topY, cardRight - padH, topY + pillH);
            canvas.drawRoundRect(timeRect, pillH * 0.5f, pillH * 0.5f, pillBgPaint);
            canvas.drawRoundRect(timeRect, pillH * 0.5f, pillH * 0.5f, pillRimPaint);
            timeText.draw(canvas, timeRect.left + dp(7), timeRect.centerY(), Color.WHITE, 0.92f);
        }

        // 4. Bottom row: compact 40dp square cover + title/artist + 34dp white Play/Pause orb
        final float coverSz = dp(COVER_SIZE_DP);
        final float coverTop = h - dp(10) - coverSz;
        coverRect.set(cardLeft + padH, coverTop, cardLeft + padH + coverSz, coverTop + coverSz);

        final float coverRadius = dp(COVER_RADIUS_DP);
        if (hasEmbeddedThumb && coverImage.hasBitmapImage()) {
            coverImage.setImageCoords(coverRect.left, coverRect.top, coverRect.width(), coverRect.height());
            coverImage.draw(canvas);
        } else if (id3Fallback != null) {
            coverClipPath.rewind();
            coverClipPath.addRoundRect(coverRect, coverRadius, coverRadius, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(coverClipPath);
            drawBitmapCenterCrop(canvas, id3Fallback, coverRect);
            canvas.restore();
        } else {
            canvas.drawRoundRect(coverRect, coverRadius, coverRadius, coverFallbackPaint);
            int iconSz = dp(18);
            int icLeft = Math.round(coverRect.centerX() - iconSz * 0.5f);
            int icTop = Math.round(coverRect.centerY() - iconSz * 0.5f);
            musicNoteIcon.setBounds(icLeft, icTop, icLeft + iconSz, icTop + iconSz);
            musicNoteIcon.draw(canvas);
        }
        canvas.drawRoundRect(coverRect, coverRadius, coverRadius, coverRimPaint);

        // Play/Pause button on right
        final float playSz = dp(PLAY_BTN_SIZE_DP);
        final float playCy = coverRect.centerY();
        playBtnRect.set(cardRight - padH - playSz, playCy - playSz * 0.5f, cardRight - padH, playCy + playSz * 0.5f);

        final float textLeft = coverRect.right + dp(10);
        final float textMaxW = Math.max(dp(40), playBtnRect.left - dp(10) - textLeft);
        titleText.ellipsize(textMaxW);
        artistText.ellipsize(textMaxW);
        titleText.draw(canvas, textLeft, coverRect.top + dp(13f), Color.WHITE, 1f);
        artistText.draw(canvas, textLeft, coverRect.top + dp(28.5f), Color.WHITE, 0.80f);

        final float pScale = playBounce.getScale(0.08f);
        canvas.save();
        if (pScale != 1f) {
            canvas.scale(pScale, pScale, playBtnRect.centerX(), playBtnRect.centerY());
        }
        canvas.drawOval(playBtnRect, playBtnPaint);
        if (isPlayingThis) {
            float bw = dpf2(3.0f);
            float bh = dpf2(11.5f);
            float gap = dpf2(3.2f);
            float cx = playBtnRect.centerX();
            float cy = playBtnRect.centerY();
            canvas.drawRoundRect(cx - gap * 0.5f - bw, cy - bh * 0.5f, cx - gap * 0.5f, cy + bh * 0.5f, dpf2(1.1f), dpf2(1.1f), playIconPaint);
            canvas.drawRoundRect(cx + gap * 0.5f, cy - bh * 0.5f, cx + gap * 0.5f + bw, cy + bh * 0.5f, dpf2(1.1f), dpf2(1.1f), playIconPaint);
        } else {
            float cx = playBtnRect.centerX() + dpf2(1.1f);
            float cy = playBtnRect.centerY();
            float triH = dpf2(5.8f);
            float triW = dpf2(9.4f);
            playTrianglePath.rewind();
            playTrianglePath.moveTo(cx - triW * 0.48f, cy - triH);
            playTrianglePath.lineTo(cx + triW * 0.56f, cy);
            playTrianglePath.lineTo(cx - triW * 0.48f, cy + triH);
            playTrianglePath.close();
            canvas.drawPath(playTrianglePath, playIconPaint);
        }
        canvas.restore();

        // 5. Bottom edge progress bar
        final float progH = dpf2(3f);
        progressTrackRect.set(cardLeft, h - progH, cardRight, h);
        canvas.drawRect(progressTrackRect, progressTrackPaint);
        if (isCurrentTrack && currentProgress > 0.001f) {
            progressFillRect.set(cardLeft, h - progH, cardLeft + cardW * currentProgress, h);
            canvas.drawRect(progressFillRect, progressFillPaint);
        }

        canvas.restore(); // end cardClipPath

        // 6. Crisp 1dp top-lit glass border around card
        final float inset = dpf2(0.5f);
        cardRect.inset(inset, inset);
        canvas.drawRoundRect(cardRect, radius, radius, cardRimPaint);

        canvas.restore(); // end cardScale

        if (isPlayingThis && attachedToWindow && getWindowVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
    }

    private void drawBitmapCenterCrop(@NonNull Canvas canvas, @NonNull Bitmap bmp, @NonNull RectF dst) {
        final int bw = bmp.getWidth();
        final int bh = bmp.getHeight();
        if (bw <= 0 || bh <= 0 || dst.width() <= 0f || dst.height() <= 0f) {
            return;
        }
        final float scale = Math.max(dst.width() / bw, dst.height() / bh);
        final float cropW = dst.width() / scale;
        final float cropH = dst.height() / scale;
        final int left = Math.max(0, Math.round((bw - cropW) * 0.5f));
        final int top = Math.max(0, Math.round((bh - cropH) * 0.5f));
        final int right = Math.min(bw, Math.round(left + cropW));
        final int bottom = Math.min(bh, Math.round(top + cropH));
        srcBitmapRect.set(left, top, right, bottom);
        canvas.drawBitmap(bmp, srcBitmapRect, dst, coverBitmapPaint);
    }
}
