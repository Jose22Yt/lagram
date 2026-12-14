package org.telegram.ui.Stars;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.ui.Stars.StarsController.findAttribute;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.ButtonBounce;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.ProfileActivity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

public class ProfileGiftsView extends View implements NotificationCenter.NotificationCenterDelegate {

    private final int currentAccount;
    private final long dialogId;
    private final View avatarContainer;
    private final ProfileActivity.AvatarImageView avatarImage;
    private final Theme.ResourcesProvider resourcesProvider;

    private final Paint bubbleTintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleGlassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleSpecularPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bubbleSpecularRect = new RectF();

    private boolean active = true;
    public void setActive(boolean f) {
        this.active = f;
    }

    public ProfileGiftsView(Context context, int currentAccount, long dialogId, @NonNull View avatarContainer, ProfileActivity.AvatarImageView avatarImage, Theme.ResourcesProvider resourcesProvider) {
        super(context);

        this.currentAccount = currentAccount;
        this.dialogId = dialogId;

        this.avatarContainer = avatarContainer;
        this.avatarImage = avatarImage;

        this.resourcesProvider = resourcesProvider;
        bubbleTintPaint.setStyle(Paint.Style.FILL);
        bubbleGlassPaint.setStyle(Paint.Style.FILL);
        bubbleGlassPaint.setColor(0x26FFFFFF);
        bubbleSpecularPaint.setStyle(Paint.Style.FILL);
        bubbleSpecularPaint.setColor(0x66FFFFFF);
        bubbleRimPaint.setStyle(Paint.Style.STROKE);
        bubbleRimPaint.setStrokeWidth(dpf2(1.1f));
        bubbleRimPaint.setColor(0x88FFFFFF);
    }

    public float expandProgress, collapseProgress;
    public boolean isOpening;

    public void setExpandProgress(float progress) {
        if (this.expandProgress != progress) {
            this.expandProgress = progress;
            invalidate();
        }
    }

    public void setCollapseProgress(float progress, boolean isOpening) {
        this.isOpening = isOpening;
        float newProgress = Utilities.clamp01((progress - 0.3f) / 0.7f);
        if (this.collapseProgress != newProgress) {
            this.collapseProgress = newProgress;
            invalidate();
        }
    }

    private float actionBarProgress;

    public void setActionBarActionMode(float progress) {
//        if (Theme.isCurrentThemeDark()) {
//            return;
//        }
        actionBarProgress = progress;
        invalidate();
    }


    private float left, right, cy;
    private float expandY, maxExpandY;
    private final AnimatedFloat rightAnimated = new AnimatedFloat(this, 0, 350, CubicBezierInterpolator.EASE_OUT_QUINT);

    public void setBounds(float left, float right, float cy, boolean animated, int maxExpandY) {
        boolean changed = Math.abs(left - this.left) > 0.1f || Math.abs(right - this.right) > 0.1f || Math.abs(cy - this.cy) > 0.1f;
        this.left = left;
        this.right = right;
        if (!animated) {
            this.rightAnimated.set(this.right, true);
        }
        this.cy = cy;
        this.maxExpandY = maxExpandY + cy;
        if (changed) {
            invalidate();
        }
    }

    public void setExpandCoords(float y) {
        this.expandY = y;
        invalidate();
    }

    private float progressToInsets = 1f;

    public void setProgressToStoriesInsets(float progressToInsets) {
        if (this.progressToInsets == progressToInsets) {
            return;
        }
        this.progressToInsets = progressToInsets;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();

        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.starUserGiftsLoaded);

        for (Gift gift : gifts) {
            gift.emojiDrawable.addView(this);
        }

        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (pressedGift != null) {
            pressedGift.isDragging = false;
            pressedGift.bounce.setPressed(false);
            pressedGift = null;
        }
        isDraggingGift = false;

        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.starUserGiftsLoaded);

        for (Gift gift : gifts) {
            gift.emojiDrawable.removeView(this);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.starUserGiftsLoaded) {
            if ((long) args[0] == dialogId) {
                update();
            }
        }
    }

    public final class Gift {

        public final long id;
        public final TLRPC.Document document;
        public final long documentId;
        public final int color;
        public final String slug;
        private StarsReactionsSheet.Particles particles;

        public int position = -1;

        public Gift(TL_stars.TL_starGiftUnique gift) {
            id = gift.id;
            document = gift.getDocument();
            documentId = document == null ? 0 : document.id;
            final TL_stars.starGiftAttributeBackdrop backdrop = findAttribute(gift.attributes, TL_stars.starGiftAttributeBackdrop.class);
            color = backdrop.center_color | 0xFF000000;
            slug = gift.slug;
            initParticles();
        }

        public Gift(TLRPC.TL_emojiStatusCollectible status) {
            id = status.collectible_id;
            document = null;
            documentId = status.document_id;
            color = status.center_color | 0xFF000000;
            slug = status.slug;
            initParticles();
        }

        private void initParticles() {
            particles = new StarsReactionsSheet.Particles(StarsReactionsSheet.Particles.TYPE_RADIAL, 6);
            final float gsz = dp(36);
            particles.bounds.set(-gsz / 2.0f, -gsz / 2.0f, gsz / 2.0f, gsz / 2.0f);
        }

        public boolean equals(Gift b) {
            return b != null && b.id == id;
        }

        public RadialGradient gradient;
        public final Matrix gradientMatrix = new Matrix();
        public Paint gradientPaint;
        public AnimatedEmojiDrawable emojiDrawable;
        public AnimatedFloat animatedFloat;

        public final RectF bounds = new RectF();
        public final ButtonBounce bounce = new ButtonBounce(ProfileGiftsView.this);
        public float dragOffsetX, dragOffsetY;
        public float velX, velY;
        public boolean isDragging;

        public void copy(Gift b) {
            gradient = b.gradient;
            emojiDrawable = b.emojiDrawable;
            gradientPaint = b.gradientPaint;
            animatedFloat = b.animatedFloat;
            particles = b.particles;
            position = b.position;
            dragOffsetX = b.dragOffsetX;
            dragOffsetY = b.dragOffsetY;
            velX = b.velX;
            velY = b.velY;
            isDragging = b.isDragging;
        }

        public void draw(
                Canvas canvas,
                float cx, float cy,
                float ascale, float rotate,
                float alpha,
                float gradientAlpha
        ) {
            if (alpha <= 0.0f) return;
            final boolean drawBubble = LagramConfig.profileV2Enabled && LagramConfig.profileFloatingGiftBubbles;
            final float bubbleScale = drawBubble ? LagramConfig.getProfileGiftBubbleScale() : 1.0f;
            final float gsz = dp(45) * bubbleScale;
            bounds.set(cx - gsz / 2, cy - gsz / 2, cx + gsz / 2, cy + gsz / 2);
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(rotate);
            final float scale = ascale * bubbleScale * bounce.getScale(0.1f);
            canvas.scale(scale, scale);
            if (drawBubble) {
                final org.telegram.utils.glass.GlassSettings gs = org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
                final boolean blurOn = gs != null && gs.isBlurEnabled;
                final boolean glassOn = blurOn && gs.isLiquidGlassEnabled;
                final float r = dpf2(20.5f);
                if (!blurOn) {
                    // Sin desenfoque / Sin Glass: clean flat tinted pill with zero fake glass highlights or rims
                    bubbleTintPaint.setColor((color & 0x00FFFFFF) | (Math.round(0x4C * alpha) << 24));
                    canvas.drawCircle(0f, 0f, r, bubbleTintPaint);
                } else {
                    bubbleTintPaint.setColor((color & 0x00FFFFFF) | (Math.round(0x3E * alpha) << 24));
                    canvas.drawCircle(0f, 0f, r, bubbleTintPaint);
                    if (glassOn) {
                        bubbleGlassPaint.setAlpha(Math.round(0x24 * alpha));
                        canvas.drawCircle(0f, 0f, r, bubbleGlassPaint);
                        bubbleSpecularRect.set(-r * 0.62f, -r * 0.78f, r * 0.28f, -r * 0.26f);
                        bubbleSpecularPaint.setAlpha(Math.round(0x52 * alpha));
                        canvas.save();
                        canvas.rotate(-24f);
                        canvas.drawOval(bubbleSpecularRect, bubbleSpecularPaint);
                        canvas.restore();
                    }
                    final int rimStyle = LagramConfig.profileRimStyle;
                    if (rimStyle != LagramConfig.PROFILE_RIM_OFF) {
                        final boolean bright = glassOn && rimStyle == LagramConfig.PROFILE_RIM_BRIGHT;
                        bubbleRimPaint.setStrokeWidth(dpf2(bright ? 1.25f : 0.95f));
                        bubbleRimPaint.setAlpha(Math.round((bright ? 0xB8 : (glassOn ? 0x7A : 0x48)) * alpha));
                        canvas.drawCircle(0f, 0f, r - dpf2(0.55f), bubbleRimPaint);
                    }
                }
            }
            particles.process();
            particles.draw(canvas, color, alpha);
            if (gradientPaint != null) {
                gradientPaint.setAlpha((int) (0xFF * alpha * gradientAlpha * (drawBubble ? 0.65f : 1.0f)));
                final float baseSz = dp(45);
                canvas.drawRect(-baseSz / 2.0f, -baseSz / 2.0f, baseSz / 2.0f, baseSz / 2.0f, gradientPaint);
            }
            if (emojiDrawable != null) {
                final int sz = dp(24);
                emojiDrawable.setBounds(-sz / 2, -sz / 2, sz / 2, sz / 2);
                emojiDrawable.setAlpha((int) (0xFF * alpha));
                emojiDrawable.draw(canvas);
            }
            canvas.restore();
        }
    }

    private StarsController.GiftsList list;

    public final ArrayList<Gift> oldGifts = new ArrayList<>();
    public final ArrayList<Gift> gifts = new ArrayList<>();
    public final HashSet<Long> giftIds = new HashSet<>();
    public int maxCount;

    public void update() {
        if (!MessagesController.getInstance(currentAccount).config.enableGiftsInProfile.get()) {
            return;
        }

        maxCount = MessagesController.getInstance(currentAccount).config.stargiftsPinnedToTopLimit.get();
        oldGifts.clear();
        oldGifts.addAll(gifts);
        gifts.clear();
        giftIds.clear();

        final TLRPC.EmojiStatus emojiStatus;
        if (dialogId >= 0) {
            final TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(dialogId);
            emojiStatus = user == null ? null : user.emoji_status;
        } else {
            final TLRPC.User chat = MessagesController.getInstance(currentAccount).getUser(-dialogId);
            emojiStatus = chat == null ? null : chat.emoji_status;
        }
        if (emojiStatus instanceof TLRPC.TL_emojiStatusCollectible) {
            giftIds.add(((TLRPC.TL_emojiStatusCollectible) emojiStatus).collectible_id);
        }
        list = StarsController.getInstance(currentAccount).getProfileGiftsList(dialogId);
        if (list != null) {
            for (int i = 0; i < list.gifts.size(); i++) {
                final TL_stars.SavedStarGift savedGift = list.gifts.get(i);
                if (!savedGift.unsaved && savedGift.pinned_to_top && savedGift.gift instanceof TL_stars.TL_starGiftUnique) {
                    final Gift gift = new Gift((TL_stars.TL_starGiftUnique) savedGift.gift);
                    if (!giftIds.contains(gift.id)) {
                        gifts.add(gift);
                        giftIds.add(gift.id);
                    }
                }
            }
        }

        boolean changed = false;
        if (gifts.size() != oldGifts.size()) {
            changed = true;
        } else for (int i = 0; i < gifts.size(); i++) {
            if (!gifts.get(i).equals(oldGifts.get(i))) {
                changed = true;
                break;
            }
        }

        for (int i = 0; i < gifts.size(); i++) {
            final Gift g = gifts.get(i);
            Gift oldGift = null;
            for (int j = 0; j < oldGifts.size(); ++j) {
                if (oldGifts.get(j).id == g.id) {
                    oldGift = oldGifts.get(j);
                    break;
                }
            }

            if (oldGift != null) {
                g.copy(oldGift);
            } else {
                g.gradient = new RadialGradient(0, 0, dp(22.5f), new int[]{g.color, Theme.multAlpha(g.color, 0.0f)}, new float[]{0, 1}, Shader.TileMode.CLAMP);
                g.gradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.gradientPaint.setShader(g.gradient);
                if (g.document != null) {
                    g.emojiDrawable = AnimatedEmojiDrawable.make(currentAccount, AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, g.document);
                } else {
                    g.emojiDrawable = AnimatedEmojiDrawable.make(currentAccount, AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, g.documentId);
                }
                g.animatedFloat = new AnimatedFloat(this, 0, 320, null);
                g.animatedFloat.force(0.0f);
                if (isAttachedToWindow()) {
                    g.emojiDrawable.addView(this);
                }
            }
        }

        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < maxCount; i++) {
            positions.add(i);
        }

        for (int i = 0; i < oldGifts.size(); i++) {
            final Gift g = oldGifts.get(i);
            Gift newGift = null;
            for (int j = 0; j < gifts.size(); ++j) {
                if (gifts.get(j).id == g.id) {
                    newGift = gifts.get(j);
                    break;
                }
            }
            if (newGift == null) {
                g.emojiDrawable.removeView(this);
                g.emojiDrawable = null;
                g.gradient = null;
            } else {
                positions.remove((Object) g.position);
            }
        }

        if (!positions.isEmpty()) {
            BagRandomizer<Integer> bagRandomizer = new BagRandomizer<>(positions);
            for (int i = 0; i < gifts.size(); ++i) {
                final Gift g = gifts.get(i);
                if (g.position == -1) {
                    g.position = bagRandomizer.next();
                }
            }
        }

        if (changed)
            invalidate();
    }

    private final TimeInterpolator giftCollapseXInterpolator = new DecelerateInterpolator();
    private final TimeInterpolator giftCollapseYInterpolator = new LinearInterpolator();

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (gifts.isEmpty() || expandProgress >= 1.0f || collapseProgress <= 0f) return;

        final float realX = avatarContainer.getX();
        final float realY = avatarContainer.getY();
        final float realW = (avatarContainer.getWidth()) * avatarContainer.getScaleX();
        final float realH = (avatarContainer.getHeight()) * avatarContainer.getScaleY();

        final float sz = dpf2(96);
        final float ax = Math.min(realX, (getWidth() - sz) / 2f);
        final float ay = Math.max(realY, (maxExpandY - sz) / 2f);
        final float aw = Math.max(realW, sz);
        final float ah = Math.max(realH, sz);


        canvas.save();
        canvas.clipRect(0, 0, getWidth(), expandY);

        final float acx = ax + aw / 2.0f;
        final float acy = ay + ah / 2.0f;

        final float realCX = realX + realW / 2.0f;
        final float realCY = realY + realH / 2.0f;

        float expandScale = expandY / maxExpandY;
        float closedAlpha = Utilities.clamp01((expandY - (AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight())) / dp(50));
        LagramConfig.ensureLoaded();
        final boolean bubblesOn = LagramConfig.profileV2Enabled && LagramConfig.profileFloatingGiftBubbles;
        final float orbitRadiusScale = bubblesOn ? LagramConfig.getProfileGiftOrbitRadiusScale() : 1.0f;
        final float orbitSpeedScale = bubblesOn ? LagramConfig.getProfileGiftOrbitSpeedScale() : 1.0f;
        final boolean musicPlaying = LagramConfig.profileV2Enabled && LagramConfig.profileMusicSync
                && MediaController.getInstance().getPlayingMessageObject() != null
                && !MediaController.getInstance().isMessagePaused();
        final double floatTimeSec = (android.os.SystemClock.uptimeMillis() % 600000L) / 1000.0;
        final float floatEnvelope = (1.0f - expandProgress) * (1.0f - actionBarProgress) * closedAlpha;
        boolean animateFloating = false;
        boolean animateSpring = false;

        for (int i = 0; i < gifts.size(); ++i) {
            final Gift gift = gifts.get(i);
            final float enter = gift.animatedFloat.set(1.0f);
            float scale = lerp(0.5f, 1.0f, enter);
            final float alpha = enter * floatEnvelope;

            float gx, gy;
            float delayValue;

            switch (gift.position) {
                case 0: // left
                    gx = acx / 2f - (dp(20) * expandScale);
                    gy = acy - dp(13);
                    delayValue = 1.6f;
                    break;
                case 1: // top left
                    gx = acx * 2f / 3f - (dp(6) * expandScale);
                    gy = ay - dp(4);
                    delayValue = 0;
                    break;
                case 2: // bottom left
                    gx = acx * 2f / 3f - (dp(12) * expandScale);
                    gy = ay + ah - dp(16);
                    delayValue = 0.9f;
                    break;
                case 3: // right
                    gx = acx * 1.5f + (dp(20) * expandScale);
                    gy = acy - dp(13);
                    delayValue = 1.6f;
                    break;
                case 4: // top right
                    gx = acx * 4f / 3f + (dp(12) * expandScale);
                    gy = ay - dp(4);
                    delayValue = 0.9f;
                    break;
                default: // bottom right
                    gx = acx * 4f / 3f + (dp(12) * expandScale);
                    gy = ay + ah - dp(16);
                    delayValue = 0;
                    break;
            }

            final float collapseProgressWithEnter;
            if (isOpening || enter >= 1f) {
                collapseProgressWithEnter = collapseProgress;
            } else {
                collapseProgressWithEnter = Math.min(enter, collapseProgress);
            }

            final float delayFraction = 0.2f;
            final float maxDelayFraction = 1.6f * delayFraction;
            final float intervalFraction = 1f - maxDelayFraction;

            float delay = delayValue * delayFraction;
            float collapse = collapseProgressWithEnter >= 1f - delay ? 1f
                    : Utilities.clamp01((collapseProgressWithEnter - maxDelayFraction + delay) / intervalFraction);
            if (collapse < 1f) {
                gx = AndroidUtilities.lerp(realCX, gx, giftCollapseXInterpolator.getInterpolation(collapse));
                gy = AndroidUtilities.lerp(realCY, gy, giftCollapseYInterpolator.getInterpolation(collapse));
                scale = AndroidUtilities.lerp(scale / 2f, scale, collapse);
            }

            if (orbitRadiusScale != 1.0f && collapse > 0.01f) {
                gx = acx + (gx - acx) * AndroidUtilities.lerp(1.0f, orbitRadiusScale, collapse);
                gy = acy + (gy - acy) * AndroidUtilities.lerp(1.0f, orbitRadiusScale, collapse);
            }

            // Smooth organic floating motion + optional spring drag return & music beat bounce
            final float giftFloatFactor = collapse * floatEnvelope;
            float rotation = 0f;
            if (giftFloatFactor > 0.02f) {
                final double phase = gift.position * 1.15 + i * 0.45;
                final double t = floatTimeSec * orbitSpeedScale;
                gx += (float) (Math.cos(t * 1.15 + phase) * dp(3.5f)) * giftFloatFactor;
                gy += (float) (Math.sin(t * 1.65 + phase) * dp(4.5f)) * giftFloatFactor;
                rotation = (float) (Math.sin(t * 1.10 + phase) * 4.0f) * giftFloatFactor;
                animateFloating = true;
            }
            if (musicPlaying && giftFloatFactor > 0.02f) {
                final float beat = (float) Math.pow(0.5 + 0.5 * Math.sin(floatTimeSec * Math.PI * 4.133 + i * 0.42), 4.0);
                scale *= (1.0f + 0.10f * beat * giftFloatFactor);
                gy -= dp(3.5f) * beat * giftFloatFactor;
                animateFloating = true;
            }
            if (!gift.isDragging && (Math.abs(gift.dragOffsetX) > 0.15f || Math.abs(gift.dragOffsetY) > 0.15f
                    || Math.abs(gift.velX) > 0.15f || Math.abs(gift.velY) > 0.15f)) {
                gift.velX = (gift.velX - gift.dragOffsetX * 0.16f) * 0.78f;
                gift.velY = (gift.velY - gift.dragOffsetY * 0.16f) * 0.78f;
                gift.dragOffsetX += gift.velX;
                gift.dragOffsetY += gift.velY;
                animateSpring = true;
            } else if (!gift.isDragging) {
                gift.dragOffsetX = 0f;
                gift.dragOffsetY = 0f;
                gift.velX = 0f;
                gift.velY = 0f;
            }
            gx += gift.dragOffsetX;
            gy += gift.dragOffsetY;

            gift.draw(canvas, gx, gy, scale, rotation, alpha, 1f);
        }

        canvas.restore();
        if (isAttachedToWindow() && hasWindowFocus() && isShown() && getAlpha() > 0.01f
                && (animateSpring || (animateFloating && org.telegram.messenger.LiteMode.isEnabled(org.telegram.messenger.LiteMode.FLAG_ANIMATED_EMOJI_CHAT)))) {
            postInvalidateOnAnimation();
        }
    }

    public Gift getGiftUnder(float x, float y) {
        for (int i = 0; i < gifts.size(); ++i) {
            if (gifts.get(i).bounds.contains(x, y))
                return gifts.get(i);
        }
        return null;
    }

    private Gift pressedGift;
    private float dragDownX, dragDownY, dragLastX, dragLastY;
    private boolean isDraggingGift;

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!active) return false;
        final float x = event.getX();
        final float y = event.getY();
        final boolean allowDrag = LagramConfig.profileV2Enabled
                && LagramConfig.profileFloatingGiftBubbles
                && LagramConfig.profileGiftInteractiveDrag;
        final Gift hit = getGiftUnder(x, y);
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            pressedGift = hit;
            isDraggingGift = false;
            if (pressedGift != null) {
                dragDownX = dragLastX = x;
                dragDownY = dragLastY = y;
                pressedGift.bounce.setPressed(true);
            }
        } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
            if (pressedGift != null) {
                if (allowDrag) {
                    if (!isDraggingGift && (Math.abs(x - dragDownX) > dp(6) || Math.abs(y - dragDownY) > dp(6))) {
                        isDraggingGift = true;
                        pressedGift.isDragging = true;
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    }
                    if (isDraggingGift) {
                        final float dx = x - dragLastX;
                        final float dy = y - dragLastY;
                        final float maxDisp = dp(96);
                        pressedGift.dragOffsetX = Utilities.clamp(pressedGift.dragOffsetX + dx, maxDisp, -maxDisp);
                        pressedGift.dragOffsetY = Utilities.clamp(pressedGift.dragOffsetY + dy, maxDisp, -maxDisp);
                        pressedGift.velX = dx * 0.85f;
                        pressedGift.velY = dy * 0.85f;
                        dragLastX = x;
                        dragLastY = y;
                        invalidate();
                        return true;
                    }
                } else if (pressedGift != hit) {
                    pressedGift.bounce.setPressed(false);
                    pressedGift = null;
                }
            }
        } else if (event.getAction() == MotionEvent.ACTION_UP) {
            if (pressedGift != null) {
                if (isDraggingGift) {
                    pressedGift.isDragging = false;
                    isDraggingGift = false;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    invalidate();
                } else {
                    onGiftClick(pressedGift);
                }
                pressedGift.bounce.setPressed(false);
                pressedGift = null;
                return true;
            }
        } else if (event.getAction() == MotionEvent.ACTION_CANCEL) {
            if (pressedGift != null) {
                if (isDraggingGift) {
                    pressedGift.isDragging = false;
                    isDraggingGift = false;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    invalidate();
                }
                pressedGift.bounce.setPressed(false);
                pressedGift = null;
            }
        }
        return pressedGift != null;
    }

    public void onGiftClick(Gift gift) {
        Browser.openUrl(getContext(), "https://t.me/nft/" + gift.slug);
    }
}
