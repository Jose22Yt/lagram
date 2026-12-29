/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.replaceArrows;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import org.telegram.messenger.LagramConfig;
import org.telegram.ui.lagram.LagramGraphite;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Business.BusinessLinksController;
import org.telegram.ui.BotProfileWidgetActivity;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.Forum.ForumUtilities;
import org.telegram.ui.ProfileActivity;
import org.telegram.ui.Stories.StoriesUtilities;
import org.telegram.ui.TopicsFragment;
import org.telegram.ui.community.CommunityArrowDrawable;

import java.util.concurrent.atomic.AtomicReference;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;

public class ChatAvatarContainer extends FrameLayout implements FactorAnimator.Target, NotificationCenter.NotificationCenterDelegate, Theme.Colorable {

    private static final int ANIMATOR_ID_TIME_ITEM_VISIBLE = 0;
    private final BoolAnimator animatorTimeVisible = new BoolAnimator(ANIMATOR_ID_TIME_ITEM_VISIBLE, this, CubicBezierInterpolator.EASE_OUT_QUINT, 320);

    public boolean allowDrawStories;
    private Integer storiesForceState;
    private int avatarSizeInDp = 42;
    private final Paint carbonRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    public boolean usesCarbonHeader() { return lagramHeaderSettingsApplied && parentFragment != null; }

    private void updateCarbonInk() {
        if (!usesCarbonHeader()) return;
        boolean dark = LagramGraphite.dark(resourcesProvider);
        boolean tinted = LagramConfig.carbonHeaderTint;
        int fg = tinted ? LagramGraphite.onAccent(LagramGraphite.accent(resourcesProvider)) : LagramGraphite.ink(dark);
        int status = tinted ? fg : LagramConfig.carbonStatusAccent ? LagramGraphite.accent(resourcesProvider) : LagramGraphite.secondary(dark);
        if (titleTextView != null) titleTextView.setTextColor(fg);
        if (subtitleTextView != null) subtitleTextView.setTextColor(status);
        if (animatedSubtitleTextView != null) animatedSubtitleTextView.setTextColor(status);
    }
    private boolean carbonDuo() { return lagramHeaderSettingsApplied && !separatedAvatar && LagramConfig.carbonHeader==2 && hasVisibleAvatar(); }
    private int carbonRadius() { return dp(LagramConfig.carbonAvatarShape==0 ? 24 : LagramConfig.carbonAvatarShape==1 ? 11 : 0); }
    public BackupImageView avatarImageView;
    private boolean avatarImageIsHidden;
    private SimpleTextView titleTextView;
    private AtomicReference<SimpleTextView> titleTextLargerCopyView = new AtomicReference<>();
    private SimpleTextView subtitleTextView;
    private AnimatedTextView animatedSubtitleTextView;
    private AtomicReference<SimpleTextView> subtitleTextLargerCopyView = new AtomicReference<>();
    private ImageView timeItem;
    private ImageView communityItem;
    private ImageView starBgItem, starFgItem;
    private TimerDrawable timerDrawable;
    private ChatActivity parentFragment;
    private StatusDrawable[] statusDrawables = new StatusDrawable[6];
    private AvatarDrawable avatarDrawable = new AvatarDrawable();
    private int currentAccount = UserConfig.selectedAccount;
    private boolean occupyStatusBar = true;
    private int leftPadding = dp(8);
    private int rightAvatarPadding = 0;
    StatusDrawable currentTypingDrawable;

    private int lastWidth = -1;
    private int largerWidth = -1;


    private AnimatorSet titleAnimation;

    private boolean[] isOnline = new boolean[1];
    public boolean[] statusMadeShorter = new boolean[1];

    private boolean secretChatTimer;

    private int onlineCount = -1;
    private int currentConnectionState;
    private CharSequence lastSubtitle;
    private int lastSubtitleColorKey = -1;
    private Integer overrideSubtitleColor;

    private SharedMediaLayout.SharedMediaPreloader sharedMediaPreloader;
    private Theme.ResourcesProvider resourcesProvider;

    public boolean allowShorterStatus = false;
    public boolean premiumIconHiddable = false;

    private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable emojiStatusDrawable;
    private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable botVerificationDrawable;

    protected boolean useAnimatedSubtitle() {
        return false;
    }

    public void hideSubtitle() {
        if (getSubtitleTextView() != null) {
            getSubtitleTextView().setVisibility(View.GONE);
        }
    }

    public void setStoriesForceState(Integer storiesForceState) {
        this.storiesForceState = storiesForceState;
    }

    private class SimpleTextConnectedView extends SimpleTextView {

        private AtomicReference<SimpleTextView> reference;
        public SimpleTextConnectedView(Context context, AtomicReference<SimpleTextView> reference) {
            super(context);
            this.reference = reference;
        }

        @Override
        public void setTranslationY(float translationY) {
            if (reference != null) {
                SimpleTextView connected = reference.get();
                if (connected != null) {
                    connected.setTranslationY(translationY);
                }
            }
            super.setTranslationY(translationY);
        }

        @Override
        public boolean setText(CharSequence value) {
            if (reference != null) {
                SimpleTextView connected = reference.get();
                if (connected != null) {
                    connected.setText(value);
                }
            }
            return super.setText(value);
        }
    }

    public ChatAvatarContainer(Context context, BaseFragment baseFragment, boolean needTime) {
        this(context, baseFragment, needTime, null);
    }

    public ChatAvatarContainer(Context context, BaseFragment baseFragment, boolean needTime, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        if (baseFragment != null) currentAccount = baseFragment.getCurrentAccount();
        if (baseFragment instanceof ChatActivity) {
            parentFragment = (ChatActivity) baseFragment;
        }

        final boolean avatarClickable = parentFragment != null && (parentFragment.getChatMode() == 0 || parentFragment.getChatMode() == ChatActivity.MODE_SUGGESTIONS) && !UserObject.isReplyUser(parentFragment.getCurrentUser()) && (parentFragment.getCurrentUser() == null || parentFragment.getCurrentUser().id != UserObject.VERIFY);
        avatarImageView = new BackupImageView(context) {

            StoriesUtilities.AvatarStoryParams params = new StoriesUtilities.AvatarStoryParams(true) {
                @Override
                public void openStory(long dialogId, Runnable onDone) {
                    baseFragment.getOrCreateStoryViewer().open(getContext(), dialogId, (dialogId1, messageId, storyId, type, holder) -> {
                        holder.crossfadeToAvatarImage = holder.storyImage = imageReceiver;
                        holder.params = params;
                        holder.isLive = params.drawnLive;
                        holder.view = avatarImageView;
                        holder.alpha = avatarImageView.getAlpha();
                        holder.clipTop = 0;
                        holder.clipBottom = AndroidUtilities.displaySize.y;
                        holder.clipParent = (View) getParent();
                        return true;
                    });
                }
            };

            @Override
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                if (avatarClickable && getImageReceiver().hasNotThumb()) {
                    info.setText(getString(R.string.AccDescrProfilePicture));
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, getString(R.string.Open)));
                } else {
                    info.setVisibleToUser(false);
                }
            }

            @Override
            protected void onDraw(Canvas canvas) {
                if (allowDrawStories && !separatedAvatar && animatedEmojiDrawable == null) {
                    params.originalAvatarRect.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
                    params.drawSegments = true;
                    params.drawInside = true;
                    params.resourcesProvider = resourcesProvider;
                    if (storiesForceState != null) {
                        params.forceState = storiesForceState;
                    }

                    long dialogId = 0;
                    if (parentFragment != null) {
                        dialogId = parentFragment.getDialogId();
                    } else if (baseFragment instanceof TopicsFragment) {
                        dialogId = ((TopicsFragment) baseFragment).getDialogId();
                    }

                    StoriesUtilities.drawAvatarWithStory(dialogId, canvas, imageReceiver, params);
                } else {
                    super.onDraw(canvas);
                }
                if (lagramHeaderSettingsApplied && LagramConfig.carbonRing) {
                    carbonRingPaint.setStyle(Paint.Style.STROKE);
                    carbonRingPaint.setStrokeWidth(dp(2));
                    carbonRingPaint.setColor(LagramGraphite.accent(resourcesProvider));
                    int pad = dp(1);
                    canvas.drawRoundRect(pad,pad,getWidth()-pad,getHeight()-pad,carbonRadius(),carbonRadius(),carbonRingPaint);
                }
                if (org.telegram.messenger.LagramConfig.chatHeaderOnlineDot && lagramUserOnline && getMeasuredWidth() > 0 && getMeasuredHeight() > 0) {
                    if (lagramOnlineDotPaint == null) {
                        lagramOnlineDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                        lagramOnlineDotPaint.setColor(0xFF4ADE80);
                        lagramOnlineRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    }
                    final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                    lagramOnlineRingPaint.setColor(isDark ? 0xFF14181F : 0xFFFFFFFF);
                    final float size = Math.min(getMeasuredWidth(), getMeasuredHeight());
                    final float dotR = Math.max(dp(3.5f), size * 0.135f);
                    final float ringR = dotR + dp(1.8f);
                    final float cx = getMeasuredWidth() - ringR + dp(0.6f);
                    final float cy = getMeasuredHeight() - ringR + dp(0.6f);
                    canvas.drawCircle(cx, cy, ringR, lagramOnlineRingPaint);
                    canvas.drawCircle(cx, cy, dotR, lagramOnlineDotPaint);
                }
            }

            @Override
            public boolean onTouchEvent(MotionEvent event) {
                if (allowDrawStories && !separatedAvatar) {
                    if (params.checkOnTouchEvent(event, this)) {
                        return true;
                    }
                }
                return super.onTouchEvent(event);
            }
        };
        if (baseFragment instanceof ChatActivity || baseFragment instanceof TopicsFragment) {
            if (parentFragment == null || (parentFragment.getChatMode() != ChatActivity.MODE_QUICK_REPLIES && parentFragment.getChatMode() != ChatActivity.MODE_WELCOME_MESSAGES && parentFragment.getChatMode() != ChatActivity.MODE_EDIT_BUSINESS_LINK) && parentFragment.getChatMode() != ChatActivity.MODE_SUGGESTIONS && !parentFragment.isInBotForumMode()) {
                sharedMediaPreloader = new SharedMediaLayout.SharedMediaPreloader(baseFragment);
            }
            avatarImageIsHidden = parentFragment != null && (
                parentFragment.isThreadChat() && !parentFragment.isReplyChatComment() ||
                parentFragment.getChatMode() == ChatActivity.MODE_PINNED ||
                parentFragment.getChatMode() == ChatActivity.MODE_QUICK_REPLIES ||
                parentFragment.getChatMode() == ChatActivity.MODE_WELCOME_MESSAGES ||
                parentFragment.getChatMode() == ChatActivity.MODE_EDIT_BUSINESS_LINK
            );
            if (avatarImageIsHidden) {
                avatarImageView.setVisibility(GONE);
            }
        }
        avatarImageView.setContentDescription(getString(R.string.AccDescrProfilePicture));
        avatarImageView.setRoundRadius(dp(21));
        addView(avatarImageView);
        if (avatarClickable) {
            ScaleStateListAnimator.apply(avatarImageView, .06f, 1.4f);
            avatarImageView.setOnClickListener(v -> {
                if (!onAvatarClick()) {
                    openProfile(true);
                }
            });
        } else {
            ScaleStateListAnimator.apply(this, .04f, 1.5f);
        }

        titleTextView = new SimpleTextConnectedView(context, titleTextLargerCopyView);
        titleTextView.setEllipsizeByGradient(true);
        ThemeBind.textColor(titleTextView, Theme.key_actionBarDefaultTitle, resourcesProvider);
        titleTextView.setTextSize(18);
        titleTextView.setGravity(Gravity.LEFT);
        titleTextView.setTypeface(AndroidUtilities.bold());
        titleTextView.setLeftDrawableTopPadding(-dp(1.3f));
        titleTextView.setCanHideRightDrawable(false);
        titleTextView.setRightDrawableOutside(true);
        titleTextView.setPadding(0, dp(6), 0, dp(12));
        addView(titleTextView);

        if (useAnimatedSubtitle()) {
            animatedSubtitleTextView = new AnimatedTextView(context, true, true, true);
            animatedSubtitleTextView.setAnimationProperties(.3f, 0, 320, CubicBezierInterpolator.EASE_OUT_QUINT);
            animatedSubtitleTextView.setEllipsizeByGradient(true);
            ThemeBind.textColor(animatedSubtitleTextView, Theme.key_actionBarDefaultSubtitle, resourcesProvider);
            animatedSubtitleTextView.setTag(Theme.key_actionBarDefaultSubtitle);
            animatedSubtitleTextView.setTextSize(dp(14));
            animatedSubtitleTextView.setGravity(Gravity.LEFT);
            animatedSubtitleTextView.setPadding(0, 0, dp(10), 0);
            animatedSubtitleTextView.setTranslationY(-dp(1));
            addView(animatedSubtitleTextView);
        } else {
            subtitleTextView = new SimpleTextConnectedView(context, subtitleTextLargerCopyView);
            subtitleTextView.setEllipsizeByGradient(true);
            ThemeBind.textColor(subtitleTextView, Theme.key_actionBarDefaultSubtitle, resourcesProvider);
            subtitleTextView.setTag(Theme.key_actionBarDefaultSubtitle);
            subtitleTextView.setTextSize(14);
            subtitleTextView.setGravity(Gravity.LEFT);
            subtitleTextView.setPadding(0, 0, dp(10), 0);
            addView(subtitleTextView);
        }

        if (parentFragment != null) {
            communityItem = new ImageView(context);
            communityItem.setScaleType(ImageView.ScaleType.CENTER);
            communityItem.setVisibility(GONE);
            communityItem.setImageDrawable(new CommunityArrowDrawable());
            addView(communityItem);

            timeItem = new ImageView(context);
            timeItem.setScaleType(ImageView.ScaleType.CENTER);
            timeItem.setVisibility(GONE);
            timeItem.setImageDrawable(timerDrawable = new TimerDrawable(context, resourcesProvider));
            timerDrawable.setBackgroundColor(0);
            addView(timeItem);
            secretChatTimer = needTime;

            timeItem.setOnClickListener(v -> {
                if (secretChatTimer) {
                    parentFragment.showDialog(AlertsCreator.createTTLAlert(getContext(), parentFragment.getCurrentEncryptedChat(), resourcesProvider).create());
                } else {
                    openSetTimer();
                }
            });
            if (secretChatTimer) {
                timeItem.setContentDescription(getString(R.string.SetTimer));
            } else {
                timeItem.setContentDescription(getString(R.string.AccAutoDeleteTimer));
            }

            starBgItem = new ImageView(context);
            starBgItem.setImageResource(R.drawable.star_small_outline);
            ThemeBind.colorFilter(starBgItem, Theme.key_actionBarDefault, resourcesProvider, PorterDuff.Mode.SRC_IN);
            starBgItem.setAlpha(0.0f);
            starBgItem.setVisibility(View.INVISIBLE);
            starBgItem.setScaleY(0.0f);
            starBgItem.setScaleX(0.0f);
            addView(starBgItem);

            starFgItem = new ImageView(context);
            starFgItem.setImageResource(R.drawable.star_small_inner);
            starFgItem.setAlpha(0.0f);
            starFgItem.setVisibility(View.INVISIBLE);
            starFgItem.setScaleY(0.0f);
            starFgItem.setScaleX(0.0f);
            addView(starFgItem);
        }

        if (parentFragment != null && (parentFragment.getChatMode() == 0 || parentFragment.getChatMode() == ChatActivity.MODE_SUGGESTIONS || parentFragment.getChatMode() == ChatActivity.MODE_SAVED)) {
            if ((!parentFragment.isThreadChat() || parentFragment.isTopic || parentFragment.isComments) && !UserObject.isReplyUser(parentFragment.getCurrentUser()) && (parentFragment.getCurrentUser() == null || parentFragment.getCurrentUser().id != UserObject.VERIFY)) {
                setOnClickListener(v -> {
                    openProfile(false);
                });
            }

            TLRPC.Chat chat = parentFragment.getCurrentChat();
            statusDrawables[0] = new TypingDotsDrawable(true);
            statusDrawables[1] = new RecordStatusDrawable(true);
            statusDrawables[2] = new SendingFileDrawable(true);
            statusDrawables[3] = new PlayingGameDrawable(false, resourcesProvider);
            statusDrawables[4] = new RoundStatusDrawable(true);
            statusDrawables[5] = new ChoosingStickerStatusDrawable(true);
            for (int a = 0; a < statusDrawables.length; a++) {
                statusDrawables[a].setIsChat(chat != null);
            }
        }

        emojiStatusDrawable = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(titleTextView, dp(24));
        botVerificationDrawable = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(titleTextView, dp(17));
    }

    public ButtonBounce bounce = new ButtonBounce(this);
    private Runnable onLongClick = () -> {
        pressed = false;
        bounce.setPressed(false);
        if (canSearch()) {
            openSearch();
        }
    };

    private boolean pressed;
    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN && canSearch()) {
            pressed = true;
            bounce.setPressed(true);
            AndroidUtilities.cancelRunOnUIThread(this.onLongClick);
            AndroidUtilities.runOnUIThread(this.onLongClick, ViewConfiguration.getLongPressTimeout());
            return true;
        } else if (ev.getAction() == MotionEvent.ACTION_UP || ev.getAction() == MotionEvent.ACTION_CANCEL) {
            if (pressed) {
                bounce.setPressed(false);
                pressed = false;
                AndroidUtilities.cancelRunOnUIThread(this.onLongClick);
                if (isClickable() && ev.getAction() == MotionEvent.ACTION_UP) {
                    openProfile(false);
                }
            }
        }
        return super.onTouchEvent(ev);
    }

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        bounce.setPressed(pressed);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        canvas.save();
        final float s = bounce.getScale(.02f);
        canvas.scale(s, s, getPivotX(), getHeight() - ActionBar.getCurrentActionBarHeight() / 2f);
        super.dispatchDraw(canvas);
        canvas.restore();
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        if (separatedAvatar && isAvatarAccessory(child)) return false;
        if (child == avatarImageView) {
            final boolean hasTimer = timeItem != null && timeItem.getVisibility() == VISIBLE;
            final boolean hasCommunity = communityItem != null && communityItem.getVisibility() == VISIBLE;
            if (hasTimer || hasCommunity) {
                AndroidUtilities.rectTmp.set(child.getX(), child.getY(), child.getX() + child.getWidth(), child.getY() + child.getHeight());
                AndroidUtilities.rectTmp.inset(-dp(3), -dp(3));
                canvas.saveLayer(AndroidUtilities.rectTmp, null);
                final boolean b = super.drawChild(canvas, child, drawingTime);
                if (hasTimer) {
                    final float cx = timeItem.getX() + timeItem.getWidth() / 2f;
                    final float cy = timeItem.getY() + timeItem.getHeight() / 2f;
                    final float r = dpf2(12f) * timeItem.getScaleX();
                    canvas.drawCircle(cx, cy - dpf2(0.33f), r, Theme.PAINT_CLEAR);
                }
                if (hasCommunity) {
                    final float cx = communityItem.getX() + communityItem.getWidth() / 2f;
                    final float cy = communityItem.getY() + communityItem.getHeight() / 2f;
                    final float r = dpf2(7.66f) * communityItem.getScaleX();
                    canvas.drawCircle(cx, cy, r, Theme.PAINT_CLEAR);
                }
                canvas.restore();
                return b;
            }
        }
        return super.drawChild(canvas, child, drawingTime);
    }

    public boolean ignoreTouches;
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ignoreTouches) return false;
        return super.dispatchTouchEvent(ev);
    }

    protected boolean canSearch() {
        return false;
    }

    protected void openSearch() {

    }

    protected boolean onAvatarClick() {
        return false;
    }

    public void setOverrideSubtitleColor(Integer overrideSubtitleColor) {
        this.overrideSubtitleColor = overrideSubtitleColor;
    }

    public boolean openSetTimer() {
        if (parentFragment.getParentActivity() == null) {
            return false;
        }
        TLRPC.Chat chat = parentFragment.getCurrentChat();
        if (chat != null && !ChatObject.canUserDoAdminAction(chat, ChatObject.ACTION_DELETE_MESSAGES)) {
            if (animatorTimeVisible.getValue()) {
                parentFragment.showTimerHint();
            }
            return false;
        }
        TLRPC.ChatFull chatInfo = parentFragment.getCurrentChatInfo();
        TLRPC.UserFull userInfo = parentFragment.getCurrentUserInfo();
        int ttl = 0;
        if (userInfo != null) {
            ttl = userInfo.ttl_period;
        } else if (chatInfo != null) {
            ttl = chatInfo.ttl_period;
        }

        ActionBarPopupWindow[] scrimPopupWindow = new ActionBarPopupWindow[1];
        AutoDeletePopupWrapper autoDeletePopupWrapper = new AutoDeletePopupWrapper(getContext(), null, new AutoDeletePopupWrapper.Callback() {
            @Override
            public void dismiss() {
                if (scrimPopupWindow[0] != null) {
                    scrimPopupWindow[0].dismiss();
                }
            }

            @Override
            public void setAutoDeleteHistory(int time, int action) {
                if (parentFragment == null) {
                    return;
                }
                parentFragment.getMessagesController().setDialogHistoryTTL(parentFragment.getDialogId(), time);
                TLRPC.ChatFull chatInfo = parentFragment.getCurrentChatInfo();
                TLRPC.UserFull userInfo = parentFragment.getCurrentUserInfo();
                if (userInfo != null || chatInfo != null) {
                    UndoView undoView = parentFragment.getUndoView();
                    if (undoView != null) {
                        undoView.showWithAction(parentFragment.getDialogId(), action, parentFragment.getCurrentUser(), userInfo != null ? userInfo.ttl_period : chatInfo.ttl_period, null, null);
                    }
                }

            }
        }, true, 0, resourcesProvider);
        autoDeletePopupWrapper.updateItems(ttl);

        scrimPopupWindow[0] = new ActionBarPopupWindow(autoDeletePopupWrapper.windowLayout, LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT) {
            @Override
            public void dismiss() {
                super.dismiss();
                if (parentFragment != null) {
                    parentFragment.dimBehindView(false);
                }
            }
        };
        scrimPopupWindow[0].setPauseNotifications(true);
        scrimPopupWindow[0].setDismissAnimationDuration(220);
        scrimPopupWindow[0].setOutsideTouchable(true);
        scrimPopupWindow[0].setClippingEnabled(true);
        scrimPopupWindow[0].setAnimationStyle(R.style.PopupContextAnimation);
        scrimPopupWindow[0].setFocusable(true);
        autoDeletePopupWrapper.windowLayout.measure(View.MeasureSpec.makeMeasureSpec(dp(1000), View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(dp(1000), View.MeasureSpec.AT_MOST));
        scrimPopupWindow[0].setInputMethodMode(ActionBarPopupWindow.INPUT_METHOD_NOT_NEEDED);
        scrimPopupWindow[0].getContentView().setFocusableInTouchMode(true);
        scrimPopupWindow[0].showAtLocation(avatarImageView, 0, (int) (avatarImageView.getX() + getX()), (int) avatarImageView.getY());
        parentFragment.dimBehindView(true);
        return true;
    }

    public void openProfile(boolean byAvatar) {
        openProfile(byAvatar, true, false);
    }

    public void openProfile(boolean byAvatar, boolean fromChatAnimation, boolean removeLast) {
        if (byAvatar && (AndroidUtilities.isTablet() || AndroidUtilities.displaySize.x > AndroidUtilities.displaySize.y || !avatarImageView.getImageReceiver().hasNotThumb())) {
            byAvatar = false;
        }
        TLRPC.User user = parentFragment.getCurrentUser();
        TLRPC.Chat chat = parentFragment.getCurrentChat();
        final boolean monoforum = chat != null && chat.monoforum;
        if (chat != null && chat.monoforum) {
            TLRPC.Chat channel = parentFragment.getMessagesController().getChat(chat.linked_monoforum_id);
            if (channel == null) return;
            chat = channel;
            if (parentFragment.getSendMonoForumPeerId() != 0) {
                TLRPC.User fromUser = parentFragment.getMessagesController().getUser(parentFragment.getSendMonoForumPeerId());
                if (fromUser != null) {
                    user = fromUser;
                    chat = null;
                }
            }
        }
        ImageReceiver imageReceiver = avatarImageView.getImageReceiver();
        String key = imageReceiver.getImageKey();
        ImageLoader imageLoader = ImageLoader.getInstance();
        if (key != null && !imageLoader.isInMemCache(key, false)) {
            Drawable drawable = imageReceiver.getDrawable();
            if (drawable instanceof BitmapDrawable && !(drawable instanceof AnimatedFileDrawable)) {
                imageLoader.putImageToCache((BitmapDrawable) drawable, key, false);
            }
        }

        if (parentFragment.isComments) {
            if (chat == null) return;
            parentFragment.presentFragment(ProfileActivity.of(-chat.id), removeLast);
            return;
        }

        if (user != null) {
            if (user.id == UserObject.VERIFY) {
                return;
            }
            Bundle args = new Bundle();
            if (UserObject.isUserSelf(user)) {
                if (!sharedMediaPreloader.hasSharedMedia()) {
                    return;
                }
                args.putLong("dialog_id", parentFragment.getDialogId());
                if (parentFragment.getChatMode() == ChatActivity.MODE_SAVED) {
                    args.putLong("topic_id", parentFragment.getSavedDialogId());
                }
                MediaActivity fragment = new MediaActivity(args, sharedMediaPreloader);
                fragment.setChatInfo(parentFragment.getCurrentChatInfo());
                parentFragment.presentFragment(fragment, removeLast);
            } else {
                // A bot with a profile page (bot_profile_widget): the page grows out of this header.
                if (parentFragment.getChatMode() == 0 && !monoforum && !UserObject.isBotForum(user)) {
                    final BotProfileWidgetActivity page = BotProfileWidgetActivity.of(parentFragment.getCurrentAccount(), user.id);
                    if (page != null) {
                        parentFragment.presentFragment(page, removeLast);
                        return;
                    }
                }
                if (parentFragment.getChatMode() == ChatActivity.MODE_SAVED) {
                    long dialogId = parentFragment.getSavedDialogId();
                    args.putBoolean("saved", true);
                    if (dialogId >= 0) {
                        args.putLong("user_id", dialogId);
                    } else {
                        args.putLong("chat_id", -dialogId);
                    }
                } else {
                    args.putLong("user_id", user.id);
                    if (timeItem != null && !monoforum) {
                        args.putLong("dialog_id", parentFragment.getDialogId());
                    }
                }
                if (UserObject.isBotForum(user)) {
                    args.putLong("topic_id", parentFragment.getTopicId());
                }
                args.putBoolean("reportSpam", parentFragment.hasReportSpam());
                args.putInt("actionBarColor", getThemedColor(Theme.key_actionBarDefault));
                final ProfileActivity fragment = new ProfileActivity(args, sharedMediaPreloader);
                if (!monoforum) {
                    fragment.setUserInfo(parentFragment.getCurrentUserInfo(), parentFragment.profileChannelMessageFetcher, parentFragment.birthdayAssetsFetcher);
                }
                if (fromChatAnimation) {
                    fragment.setPlayProfileAnimation(byAvatar ? 2 : 1);
                }
                parentFragment.presentFragment(fragment, removeLast);
            }
        } else if (chat != null) {
            Bundle args = new Bundle();
            args.putLong("chat_id", chat.id);
            if (parentFragment.getChatMode() == ChatActivity.MODE_SAVED) {
                args.putLong("topic_id", parentFragment.getSavedDialogId());
            } else if (parentFragment.isTopic) {
                args.putLong("topic_id", parentFragment.getThreadMessage().getId());
            }
            final ProfileActivity fragment = new ProfileActivity(args, sharedMediaPreloader);
            if (!monoforum) {
                fragment.setChatInfo(parentFragment.getCurrentChatInfo());
            }
            if (fromChatAnimation) {
                fragment.setPlayProfileAnimation(byAvatar ? 2 : 1);
            }
            parentFragment.presentFragment(fragment, removeLast);
        }
    }

    public void setOccupyStatusBar(boolean value) {
        occupyStatusBar = value;
    }

    public void setTitleColors(int title, int subtitle) {
        // caller-owned colors (re-applied by the caller's theme hook): drop the default-key bindings
        ThemeBind.clear(titleTextView);
        ThemeBind.clear(subtitleTextView);
        titleTextView.setTextColor(title);
        subtitleTextView.setTextColor(subtitle);
        subtitleTextView.setTag(subtitle);
    }

    private static final float GLASS_SUBTITLE_SIZE_DP = 11f;
    private static final int GLASS_TEXT_END_PADDING_DP = 12;
    private static final int GLASS_MIN_TEXT_WIDTH_DP = 68;

    private int maxGlassWidth;
    private int lastNotifiedVisualWidth = -1;
    public void setMaxGlassWidth(int maxGlassWidth) {
        if (this.maxGlassWidth != maxGlassWidth) {
            this.maxGlassWidth = maxGlassWidth;
            requestLayout();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int width = MeasureSpec.getSize(widthMeasureSpec);
        final int textStart = getTextStart();
        final int visualWidth = glassMode ? getVisualWidth() : width;
        final int cardWidth = glassMode && maxGlassWidth > 0 ? Math.min(maxGlassWidth, visualWidth) : visualWidth;
        final int textEnd = glassMode
                ? Math.min(width, leftPadding - dp(3) + cardWidth) - dp(GLASS_TEXT_END_PADDING_DP)
                : width - dp(8);
        final int subtitleAvailableWidth = Math.max(glassMode ? 0 : dp(40), textEnd - textStart - (carbonDuo() ? dp(47) : 0));
        final int titleAvailableWidth = glassMode ? subtitleAvailableWidth
                : Math.max(dp(40), textEnd - textStart - (hasOutsideTitleBadge() ? dp(12) : 0));
        if (avatarImageView.getParent() == this) {
            avatarImageView.measure(MeasureSpec.makeMeasureSpec(dp(avatarSizeInDp) - 2, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(avatarSizeInDp) - 2, MeasureSpec.EXACTLY));
        }
        titleTextView.measure(MeasureSpec.makeMeasureSpec(titleAvailableWidth, separatedAvatar ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(24 + 8), MeasureSpec.AT_MOST));
        if (subtitleTextView != null) {
            if (glassMode) {
                final boolean hasLeftDrawable = subtitleTextView.getLeftDrawable() != null || currentTypingDrawable != null;
                final float subNeedWidth = getSubtitleExactWidth();
                final boolean overflow = subNeedWidth > subtitleAvailableWidth + 1;
                // SimpleTextView only reserves leftDrawable width when Gravity.LEFT is active.
                subtitleTextView.setGravity((overflow || hasLeftDrawable || usesCarbonHeader() && LagramConfig.carbonAlignment==1) ? Gravity.LEFT : Gravity.CENTER_HORIZONTAL);
                subtitleTextView.setEllipsizeByGradient(overflow);
            }
            subtitleTextView.measure(MeasureSpec.makeMeasureSpec(subtitleAvailableWidth, separatedAvatar ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.AT_MOST));
        } else if (animatedSubtitleTextView != null) {
            if (glassMode) {
                final float subW = Math.max(
                        animatedSubtitleTextView.getDrawable().getWidth(),
                        animatedSubtitleTextView.getDrawable().getCurrentWidth());
                final boolean overflow = subW > subtitleAvailableWidth + 1;
                animatedSubtitleTextView.setGravity(overflow || usesCarbonHeader() && LagramConfig.carbonAlignment==1 ? Gravity.LEFT : Gravity.CENTER_HORIZONTAL);
                animatedSubtitleTextView.setEllipsizeByGradient(overflow);
            }
            animatedSubtitleTextView.measure(MeasureSpec.makeMeasureSpec(subtitleAvailableWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.AT_MOST));
        }
        if (communityItem != null) {
            communityItem.measure(MeasureSpec.makeMeasureSpec(dp(14), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(14), MeasureSpec.EXACTLY));
        }
        if (timeItem != null) {
            timeItem.measure(MeasureSpec.makeMeasureSpec(dp(34), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(34), MeasureSpec.EXACTLY));
        }
        if (starBgItem != null) {
            starBgItem.measure(MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.EXACTLY));
        }
        if (starFgItem != null) {
            starFgItem.measure(MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(width, MeasureSpec.getSize(heightMeasureSpec));
        if (lastWidth != -1 && lastWidth != width && lastWidth > width) {
            fadeOutToLessWidth(lastWidth);
        }
        SimpleTextView titleTextLargerCopyView = this.titleTextLargerCopyView.get();
        if (titleTextLargerCopyView != null) {
            int largerAvailableWidth = largerWidth - dp((avatarImageView.getVisibility() == VISIBLE ? 54 : 0) + 16);
            titleTextLargerCopyView.measure(MeasureSpec.makeMeasureSpec(largerAvailableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(24), MeasureSpec.AT_MOST));
        }
        final SimpleTextView subtitleCopy = subtitleTextLargerCopyView.get();
        if (glassMode && subtitleCopy != null) {
            subtitleCopy.measure(MeasureSpec.makeMeasureSpec(subtitleAvailableWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.AT_MOST));
        }
        lastWidth = width;
        if (glassMode && actionBar != null) {
            if (lastNotifiedVisualWidth != visualWidth) {
                lastNotifiedVisualWidth = visualWidth;
                post(() -> {
                    if (actionBar != null) {
                        actionBar.checkAvatarContainerWidth(false);
                    }
                });
            }
        }
    }

    private void fadeOutToLessWidth(int largerWidth) {
        this.largerWidth = largerWidth;
        SimpleTextView titleTextLargerCopyView = this.titleTextLargerCopyView.get();
        if (titleTextLargerCopyView != null) {
            removeView(titleTextLargerCopyView);
        }
        titleTextLargerCopyView = new SimpleTextView(getContext());
        this.titleTextLargerCopyView.set(titleTextLargerCopyView);
        ThemeBind.textColor(titleTextLargerCopyView, Theme.key_actionBarDefaultTitle, resourcesProvider);
        titleTextLargerCopyView.setTextSizePx(dp(glassMode ? 15f : 18));
        titleTextLargerCopyView.setGravity(Gravity.LEFT);
        titleTextLargerCopyView.setTypeface(AndroidUtilities.bold());
        titleTextLargerCopyView.setLeftDrawableTopPadding(-dp(1.3f));
        titleTextLargerCopyView.setRightDrawable(titleTextView.getRightDrawable());
        titleTextLargerCopyView.setRightDrawable2(titleTextView.getRightDrawable2());
        titleTextLargerCopyView.setRightDrawableOutside(titleTextView.getRightDrawableOutside());
        titleTextLargerCopyView.setLeftDrawable(titleTextView.getLeftDrawable());
        titleTextLargerCopyView.setText(titleTextView.getText());
        titleTextLargerCopyView.animate().alpha(0).setDuration(350).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).withEndAction(() -> {
            SimpleTextView titleTextLargerCopyView2 = this.titleTextLargerCopyView.get();
            if (titleTextLargerCopyView2 != null) {
                removeView(titleTextLargerCopyView2);
                this.titleTextLargerCopyView.set(null);
            }
        }).start();
        addView(titleTextLargerCopyView);

        SimpleTextView subtitleTextLargerCopyView = this.subtitleTextLargerCopyView.get();
        if (subtitleTextLargerCopyView != null) {
            removeView(subtitleTextLargerCopyView);
        }
        subtitleTextLargerCopyView = new SimpleTextView(getContext());
        this.subtitleTextLargerCopyView.set(subtitleTextLargerCopyView);
        ThemeBind.textColor(subtitleTextLargerCopyView, Theme.key_actionBarDefaultSubtitle, resourcesProvider);
        subtitleTextLargerCopyView.setTag(Theme.key_actionBarDefaultSubtitle);
        subtitleTextLargerCopyView.setTextSizePx(dp(glassMode ? GLASS_SUBTITLE_SIZE_DP : 14));
        subtitleTextLargerCopyView.setGravity(glassMode ? Gravity.CENTER_HORIZONTAL : Gravity.LEFT);
        if (subtitleTextView != null) {
            subtitleTextLargerCopyView.setText(subtitleTextView.getText());
        } else if (animatedSubtitleTextView != null) {
            subtitleTextLargerCopyView.setText(animatedSubtitleTextView.getText());
        }
        subtitleTextLargerCopyView.animate().alpha(0).setDuration(350).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).withEndAction(() -> {
            SimpleTextView subtitleTextLargerCopyView2 = this.subtitleTextLargerCopyView.get();
            if (subtitleTextLargerCopyView2 != null) {
                removeView(subtitleTextLargerCopyView2);
                this.subtitleTextLargerCopyView.set(null);
                if (!allowDrawStories) {
                    setClipChildren(true);
                }
            }
        }).start();
        addView(subtitleTextLargerCopyView);

        setClipChildren(false);
    }

    private boolean glassMode;
    public void setGlassMode() {
        if (titleTextView != null) {
            titleTextView.setTextSizePx(dp(15f));
        }
        if (subtitleTextView != null) {
            subtitleTextView.setTextSizePx(dp(GLASS_SUBTITLE_SIZE_DP));
            subtitleTextView.setGravity(Gravity.CENTER_HORIZONTAL);
            subtitleTextView.setPadding(0, 0, 0, 0);
            subtitleTextView.setEllipsizeByGradient(false);
        }
        if (animatedSubtitleTextView != null) {
            animatedSubtitleTextView.setTextSize(dp(GLASS_SUBTITLE_SIZE_DP));
            animatedSubtitleTextView.setGravity(Gravity.CENTER_HORIZONTAL);
            animatedSubtitleTextView.setPadding(0, 0, 0, 0);
            animatedSubtitleTextView.setEllipsizeByGradient(false);
        }
        glassMode = true;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        final int actionBarHeight = ActionBar.getCurrentActionBarHeight();
        final int viewTop = (actionBarHeight - (lagramHeaderSettingsApplied ? dp(42) : avatarImageView.getMeasuredHeight()+2)) / 2 + (occupyStatusBar ? AndroidUtilities.statusBarHeight : 0);
        final int subtitleTop = viewTop + dp(glassMode ? 22.5f : 24);

        if (avatarImageView.getParent() == this) {
            int x = carbonDuo() ? leftPadding + Math.min(getVisualWidth(),maxGlassWidth>0 ? maxGlassWidth : getWidth()) - dp(47) : leftPadding + 1;
            int y = viewTop + (lagramHeaderSettingsApplied ? (dp(42)-avatarImageView.getMeasuredHeight())/2 : 1);
            avatarImageView.layout(x,y,x+avatarImageView.getMeasuredWidth(),y+avatarImageView.getMeasuredHeight());
        }
        final int l = getTextStart();
        SimpleTextView titleTextLargerCopyView = this.titleTextLargerCopyView.get();
        final int titleTopOffset = dp(glassMode ? 4f : 1.66f);
        if (getSubtitleTextView().getVisibility() != GONE) {
            titleTextView.layout(l, viewTop + titleTopOffset - titleTextView.getPaddingTop(), l + titleTextView.getMeasuredWidth(), viewTop + titleTextView.getTextHeight() + titleTopOffset - titleTextView.getPaddingTop() + titleTextView.getPaddingBottom());
            if (titleTextLargerCopyView != null) {
                titleTextLargerCopyView.layout(l, viewTop + titleTopOffset, l + titleTextLargerCopyView.getMeasuredWidth(), viewTop + titleTextLargerCopyView.getTextHeight() + titleTopOffset);
            }
        } else {
            final int singleTitleTop = dp(glassMode ? 11.5f : 11);
            titleTextView.layout(l, viewTop + singleTitleTop - titleTextView.getPaddingTop(), l + titleTextView.getMeasuredWidth(), viewTop + titleTextView.getTextHeight() + singleTitleTop - titleTextView.getPaddingTop() + titleTextView.getPaddingBottom());
            if (titleTextLargerCopyView != null) {
                titleTextLargerCopyView.layout(l, viewTop + dp(10), l + titleTextLargerCopyView.getMeasuredWidth(), viewTop + titleTextLargerCopyView.getTextHeight() + dp(10));
            }
        }
        if (communityItem != null) {
            communityItem.layout(
                leftPadding + dp(29f),
                viewTop + dp(27.33f),
                leftPadding + dp(29f) + communityItem.getMeasuredWidth(),
                viewTop + dp(27.33f) + communityItem.getMeasuredHeight());
        }
        if (timeItem != null) {
            timeItem.layout(
                leftPadding + dp(19.333f),
                viewTop - dp(8),
                leftPadding + dp(19.333f) + timeItem.getMeasuredWidth(),
                viewTop - dp(8) + timeItem.getMeasuredHeight()
            );
        }
        if (starBgItem != null) {
            starBgItem.layout(leftPadding + dp(28), viewTop + dp(24), leftPadding + dp(28) + starBgItem.getMeasuredWidth(), viewTop + dp(24) + starBgItem.getMeasuredHeight());
        }
        if (starFgItem != null) {
            starFgItem.layout(leftPadding + dp(28), viewTop + dp(24), leftPadding + dp(28) + starFgItem.getMeasuredWidth(), viewTop + dp(24) + starFgItem.getMeasuredHeight());
        }
        if (subtitleTextView != null) {
            subtitleTextView.layout(l, subtitleTop, l + subtitleTextView.getMeasuredWidth(), subtitleTop + subtitleTextView.getTextHeight());
        } else if (animatedSubtitleTextView != null) {
            animatedSubtitleTextView.layout(l, subtitleTop, l + animatedSubtitleTextView.getMeasuredWidth(), subtitleTop + animatedSubtitleTextView.getTextHeight());
        }
        SimpleTextView subtitleTextLargerCopyView = this.subtitleTextLargerCopyView.get();
        if (subtitleTextLargerCopyView != null) {
            subtitleTextLargerCopyView.layout(l, subtitleTop, l + subtitleTextLargerCopyView.getMeasuredWidth(), subtitleTop + subtitleTextLargerCopyView.getTextHeight());
        }
        if (separatedAvatar) {
            if (timeItem != null) timeItem.layout(0, 0, 0, 0);
            if (communityItem != null) communityItem.layout(0, 0, 0, 0);
            if (starBgItem != null) starBgItem.layout(0, 0, 0, 0);
            if (starFgItem != null) starFgItem.layout(0, 0, 0, 0);
        }
    }

    public void setLeftPadding(int value) {
        leftPadding = value;
    }

    public int getLeftPadding() {
        return leftPadding;
    }

    public void setRightAvatarPadding(int value) {
        if (rightAvatarPadding != value) {
            rightAvatarPadding = value;
            requestLayout();
            checkActionBar(true);
        }
    }

    public void setCommunityItemVisible(boolean visible) {
        if (communityItem != null) {
            communityItem.setVisibility(visible && !avatarImageIsHidden ? VISIBLE : GONE);
        }
    }


    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == ANIMATOR_ID_TIME_ITEM_VISIBLE) {
            if (timeItem != null) {
                timeItem.setAlpha(factor);
                timeItem.setScaleX(factor * 0.85f);
                timeItem.setScaleY(factor * 0.85f);
                timeItem.setVisibility(factor > 0 ? VISIBLE : GONE);
            }
        }
    }


    public void showTimeItem(boolean animated) {
        animatorTimeVisible.setValue(true, animated);
    }

    public void hideTimeItem(boolean animated) {
        animatorTimeVisible.setValue(false, animated);
    }

    public void setTime(int value, boolean animated) {
        if (timerDrawable == null) {
            return;
        }
        boolean show = !stars;
        if (value == 0 && !secretChatTimer) {
            show = false;
            return;
        }
        if (show) {
            showTimeItem(animated);
            timerDrawable.setTime(value);
        } else {
            hideTimeItem(animated);
        }
    }

    public boolean stars;
    public void setStars(boolean stars, boolean animated) {
        if (starBgItem == null || starFgItem == null) return;
        this.stars = stars;
        if (!animated) {
            starBgItem.setVisibility(stars ? VISIBLE : INVISIBLE);
            starBgItem.setAlpha(stars ? 1f : 0f);
            starBgItem.setScaleX(stars ? 1.1f : 0f);
            starBgItem.setScaleY(stars ? 1.1f : 0f);
            starFgItem.setVisibility(stars ? VISIBLE : INVISIBLE);
            starFgItem.setAlpha(stars ? 1f : 0f);
            starFgItem.setScaleX(stars ? 1f : 0f);
            starFgItem.setScaleY(stars ? 1f : 0f);
        } else {
            if (stars) {
                starBgItem.setVisibility(VISIBLE);
                starFgItem.setVisibility(VISIBLE);
            }
            starBgItem.animate().alpha(stars ? 1f : 0f).scaleX(stars ? 1.1f : 0f).scaleY(stars ? 1.1f : 0f).withEndAction(() -> {
                if (!stars) {
                    starBgItem.setVisibility(INVISIBLE);
                }
            }).start();
            starFgItem.animate().alpha(stars ? 1f : 0f).scaleX(stars ? 1f : 0f).scaleY(stars ? 1f : 0f).withEndAction(() -> {
                if (!stars) {
                    starFgItem.setVisibility(INVISIBLE);
                }
            }).start();
        }
    }

    private boolean rightDrawableIsScamOrVerified = false;
    private boolean rightDrawableIsScam = false;
    private String rightDrawableContentDescription = null;
    private String rightDrawable2ContentDescription = null;

    public void setTitleIcons(Drawable leftIcon, Drawable mutedIcon) {
        titleTextView.setLeftDrawable(leftIcon);
        if (!rightDrawableIsScamOrVerified && !rightDrawableIsScam) {
            if (mutedIcon != null) {
                rightDrawable2ContentDescription = getString(R.string.NotificationsMuted);
            } else {
                rightDrawable2ContentDescription = null;
            }
            titleTextView.setRightDrawable2(mutedIcon);
        }
        checkActionBar(true);
    }

    public AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable getBotVerificationDrawable(long icon, boolean animated) {
        if (icon == 0) {
            return null;
        }
        botVerificationDrawable.set(icon, animated);
        botVerificationDrawable.setColor(getThemedColor(Theme.key_profile_verifiedBackground));
        botVerificationDrawable.offset(0, dp(1));
        return botVerificationDrawable;
    }

    public void setTitle(CharSequence value) {
        setTitle(value, false, false, false, false, null, false);
    }

    public void setTitle(CharSequence value, boolean scam, boolean fake, boolean verified, boolean premium, TLRPC.EmojiStatus emojiStatus, boolean animated) {
        setTitle(value, scam, fake, false, verified, premium, emojiStatus, animated);
    }

    public void setTitle(CharSequence value, boolean scam, boolean fake, boolean spam, boolean verified, boolean premium, TLRPC.EmojiStatus emojiStatus, boolean animated) {
        if (value != null) {
            value = Emoji.replaceEmoji(value, titleTextView.getPaint().getFontMetricsInt(), false);
        }
        titleTextView.setText(value);
        rightDrawableIsScam = false;
        if (scam || fake || spam) {
            rightDrawableIsScam = true;
            final int type = scam ? ScamDrawable.TYPE_SCAM : fake ? ScamDrawable.TYPE_FAKE : ScamDrawable.TYPE_SPAM;
            if (!(titleTextView.getRightDrawable2() instanceof ScamDrawable) || ((ScamDrawable) titleTextView.getRightDrawable2()).getType() != type) {
                ScamDrawable drawable = new ScamDrawable(11, type);
                drawable.setColor(getThemedColor(type == ScamDrawable.TYPE_SPAM ? Theme.key_text_RedRegular : Theme.key_actionBarDefaultSubtitle));
                titleTextView.setRightDrawable2(drawable);
//                titleTextView.setRightPadding(0);
                rightDrawable2ContentDescription = getString(type == ScamDrawable.TYPE_SPAM ? R.string.SpamBadge : R.string.ScamMessage);
                rightDrawableIsScamOrVerified = true;
            }
        } else if (verified) {
            verifiedBackground = getResources().getDrawable(R.drawable.verified_area).mutate();
            ThemeBind.drawableColorFilter(this, verifiedBackground, Theme.key_profile_verifiedBackground, resourcesProvider, PorterDuff.Mode.MULTIPLY);
            verifiedCheck = getResources().getDrawable(R.drawable.verified_check).mutate();
            ThemeBind.drawableColorFilter(this, verifiedCheck, Theme.key_profile_verifiedCheck, resourcesProvider, PorterDuff.Mode.MULTIPLY);
            Drawable verifiedDrawable = new CombinedDrawable(verifiedBackground, verifiedCheck);
            titleTextView.setRightDrawable2(verifiedDrawable);
            rightDrawableIsScamOrVerified = true;
            rightDrawable2ContentDescription = getString(R.string.AccDescrVerified);
        } else if (titleTextView.getRightDrawable2() instanceof ScamDrawable) {
            titleTextView.setRightDrawable2(null);
            rightDrawableIsScamOrVerified = false;
            rightDrawable2ContentDescription = null;
        }
        if (premium || DialogObject.getEmojiStatusDocumentId(emojiStatus) != 0) {
            if (titleTextView.getRightDrawable() instanceof AnimatedEmojiDrawable.WrapSizeDrawable &&
                ((AnimatedEmojiDrawable.WrapSizeDrawable) titleTextView.getRightDrawable()).getDrawable() instanceof AnimatedEmojiDrawable) {
                ((AnimatedEmojiDrawable) ((AnimatedEmojiDrawable.WrapSizeDrawable) titleTextView.getRightDrawable()).getDrawable()).removeView(titleTextView);
            }
            if (DialogObject.getEmojiStatusDocumentId(emojiStatus) != 0) {
                emojiStatusDrawable.set(DialogObject.getEmojiStatusDocumentId(emojiStatus), animated);
            } else if (premium) {
                emojiStatusDefaultDrawable = ContextCompat.getDrawable(ApplicationLoader.applicationContext, R.drawable.msg_premium_liststar).mutate();
                ThemeBind.drawableColorFilter(this, emojiStatusDefaultDrawable, Theme.key_profile_verifiedBackground, resourcesProvider, PorterDuff.Mode.MULTIPLY);
                emojiStatusDrawable.set(emojiStatusDefaultDrawable, animated);
            } else {
                emojiStatusDrawable.set((Drawable) null, animated);
            }
            emojiStatusDrawable.setColor(getThemedColor(Theme.key_profile_verifiedBackground));
            titleTextView.setRightDrawable(emojiStatusDrawable);
            rightDrawableIsScamOrVerified = false;
            rightDrawableContentDescription = getString(R.string.AccDescrPremium);
        } else {
            titleTextView.setRightDrawable(null);
            rightDrawableContentDescription = null;
        }
        checkActionBar(animated);
    }

    private Drawable emojiStatusDefaultDrawable;
    private Drawable verifiedBackground;
    private Drawable verifiedCheck;


    public void setSubtitle(CharSequence value) {
        if (lastSubtitle == null) {
            if (subtitleTextView != null) {
                subtitleTextView.setText(value);
            } else if (animatedSubtitleTextView != null) {
                animatedSubtitleTextView.setText(value);
            }
        } else {
            lastSubtitle = value;
        }
        applyLagramSubtitleVisibility();
        checkActionBar(true);
    }

    public ImageView getTimeItem() {
        return timeItem;
    }

    public SimpleTextView getTitleTextView() {
        return titleTextView;
    }

    public View getSubtitleTextView() {
        if (subtitleTextView != null) {
            return subtitleTextView;
        }
        if (animatedSubtitleTextView != null) {
            return animatedSubtitleTextView;
        }
        return null;
    }

    public TextPaint getSubtitlePaint() {
        return subtitleTextView != null ? subtitleTextView.getTextPaint() : animatedSubtitleTextView.getPaint();
    }

    public void onDestroy() {
        if (sharedMediaPreloader != null) {
            sharedMediaPreloader.onDestroy(parentFragment);
        }
    }

    private void setTypingAnimation(boolean start) {
        if (subtitleTextView == null) return;
        if (start) {
            try {
                int type = subtitleIsThinkingBot ? 0 : MessagesController.getInstance(currentAccount).getPrintingStringType(parentFragment.getDialogId(), parentFragment.getThreadId());
                if (statusDrawables[type] == null) return;
                if (type == 5) {
                    subtitleTextView.replaceTextWithDrawable(statusDrawables[type], "**oo**");
                    statusDrawables[type].setColor(getThemedColor(Theme.key_chat_status));
                    subtitleTextView.setLeftDrawable(null);
                } else {
                    subtitleTextView.replaceTextWithDrawable(null, null);
                    statusDrawables[type].setColor(getThemedColor(Theme.key_chat_status));
                    subtitleTextView.setLeftDrawable(statusDrawables[type]);
                }
                currentTypingDrawable = statusDrawables[type];
                for (int a = 0; a < statusDrawables.length; a++) {
                    if (statusDrawables[a] == null) continue;
                    if (a == type) {
                        statusDrawables[a].start();
                    } else {
                        statusDrawables[a].stop();
                    }
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        } else {
            currentTypingDrawable = null;
            subtitleTextView.setLeftDrawable(null);
            subtitleTextView.replaceTextWithDrawable(null, null);
            for (int a = 0; a < statusDrawables.length; a++) {
                if (statusDrawables[a] != null) {
                    statusDrawables[a].stop();
                }
            }
        }
        if (glassMode) {
            requestLayout();
            checkActionBar(true);
        }
    }

    public void updateSubtitle() {
        updateSubtitle(false);
    }

    private boolean subtitleIsThinkingBot;

    private boolean showingSavedMessagesHint;

    public void updateSubtitle(boolean animated) {
        if (parentFragment == null) {
            return;
        }
        if (parentFragment.getChatMode() == ChatActivity.MODE_EDIT_BUSINESS_LINK) {
            setSubtitle(BusinessLinksController.stripHttps(parentFragment.businessLink.link));
            return;
        }
        TLRPC.User user = parentFragment.getCurrentUser();
        TLRPC.Chat chat = parentFragment.getCurrentChat();
        boolean showSavedMessagesHint = (
            UserObject.isUserSelf(user) &&
            parentFragment.getChatMode() == ChatActivity.MODE_DEFAULT &&
            parentFragment.getMessagesController().getSavedMessagesController().getAllCount() >= 3 &&
            (showingSavedMessagesHint || (MessagesController.getGlobalMainSettings().getInt("savedmsgschatshint", 0) < 3))
        );
        if ((UserObject.isUserSelf(user) && !showSavedMessagesHint || UserObject.isReplyUser(user) || user != null && user.id == UserObject.VERIFY || parentFragment.getChatMode() != 0 && parentFragment.getChatMode() != ChatActivity.MODE_SUGGESTIONS) && parentFragment.getChatMode() != ChatActivity.MODE_SAVED) {
            if (getSubtitleTextView().getVisibility() != GONE) {
                getSubtitleTextView().setVisibility(GONE);
            }
            return;
        } else if (showSavedMessagesHint) {
            if (getSubtitleTextView().getVisibility() != VISIBLE) {
                getSubtitleTextView().setVisibility(VISIBLE);
            }
            if (!showingSavedMessagesHint) {
                MessagesController.getGlobalMainSettings().edit().putInt(
                    "savedmsgschatshint", MessagesController.getGlobalMainSettings().getInt("savedmsgschatshint", 0) + 1
                ).apply();
                showingSavedMessagesHint = true;
            }
        }

        subtitleIsThinkingBot = false;
        CharSequence printString = MessagesController.getInstance(currentAccount).getPrintingString(parentFragment.getDialogId(), parentFragment.getThreadId(), false);
        if (printString == null && UserObject.isBotForum(user)) {
            //if (BotForumHelper.getInstance(currentAccount).isThinking(user.id, (int) parentFragment.getTopicId())) {
            //    printString = "thinking";
            //    subtitleIsThinkingBot = true;
            //}
        }

        if (printString != null) {
            printString = TextUtils.replace(printString, new String[]{"..."}, new String[]{""});
        }
        CharSequence newSubtitle;
        boolean useOnlineColor = false;
        if (printString == null || printString.length() == 0 || ChatObject.isChannel(chat) && !chat.megagroup) {
            if (parentFragment.isThreadChat() && !parentFragment.isTopic) {
                if (titleTextView.getTag() != null) {
                    return;
                }
                titleTextView.setTag(1);
                if (titleAnimation != null) {
                    titleAnimation.cancel();
                    titleAnimation = null;
                }
                if (animated) {
                    titleAnimation = new AnimatorSet();
                    titleAnimation.playTogether(
                        ObjectAnimator.ofFloat(titleTextView, View.TRANSLATION_Y, dp(9.7f)),
                        ObjectAnimator.ofFloat(getSubtitleTextView(), View.ALPHA, 0.0f)
                    );
                    titleAnimation.addListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationCancel(Animator animation) {
                            titleAnimation = null;
                        }

                        @Override
                        public void onAnimationEnd(Animator animation) {
                            if (titleAnimation == animation) {
                                getSubtitleTextView().setVisibility(INVISIBLE);
                                titleAnimation = null;
                            }
                        }
                    });
                    titleAnimation.setDuration(180);
                    titleAnimation.start();
                } else {
                    titleTextView.setTranslationY(dp(9.7f));
                    getSubtitleTextView().setAlpha(0.0f);
                    getSubtitleTextView().setVisibility(INVISIBLE);
                }
                return;
            }
            setTypingAnimation(false);
            if (parentFragment.getChatMode() == ChatActivity.MODE_SUGGESTIONS) {
                if (parentFragment.isSubscriberSuggestions) {
                    newSubtitle = getString(R.string.ChatMessageSuggestions);
                } else {
                    final long dialogId = parentFragment.getTopicId();
                    if (dialogId == 0) {
                        int topicsCount = parentFragment.getMessagesController().getTopicsController().getTopicsCount(-parentFragment.getDialogId());
                        if (topicsCount > 0) {
                            newSubtitle = LocaleController.formatPluralStringComma("Chats", topicsCount);
                        } else {
                            newSubtitle = getString(R.string.ChatMessageSuggestions);
                        }
                    } else {
                        TLRPC.TL_forumTopic topic = MessagesController.getInstance(currentAccount).getTopicsController().findTopic(chat.id, parentFragment.getTopicId());
                        int count = 0;
                        if (topic != null) {
                            count = topic.totalMessagesCount;
                        }
                        if (count > 0) {
                            newSubtitle = LocaleController.formatPluralString("messages", count, count);
                        } else {
                            newSubtitle = LocaleController.formatString(R.string.TopicProfileStatus, ForumUtilities.getMonoForumTitle(currentAccount, chat));
                        }
                    }
                }
            } else if (parentFragment.getChatMode() == ChatActivity.MODE_SAVED) {
                int messagesCount = parentFragment.getMessagesController().getSavedMessagesController().getMessagesCount(parentFragment.getSavedDialogId());
                newSubtitle = LocaleController.formatPluralString("SavedMessagesCount", Math.max(1, messagesCount));
            } else if (parentFragment.isTopic && chat != null) {
                TLRPC.TL_forumTopic topic = MessagesController.getInstance(currentAccount).getTopicsController().findTopic(chat.id, parentFragment.getTopicId());
                int count = 0;
                if (topic != null) {
                    count = topic.totalMessagesCount - 1;
                }
                if (count > 0) {
                    newSubtitle = LocaleController.formatPluralString("messages", count, count);
                } else {
                    newSubtitle = LocaleController.formatString(R.string.TopicProfileStatus, chat.title);
                }
            } else if (chat != null) {
                TLRPC.ChatFull info = parentFragment.getCurrentChatInfo();
                newSubtitle = getChatSubtitle(chat, info, onlineCount);
            } else if (user != null) {
                TLRPC.User newUser = MessagesController.getInstance(currentAccount).getUser(user.id);
                if (newUser != null) {
                    user = newUser;
                }
                CharSequence newStatus;
                if (UserObject.isReplyUser(user)) {
                    newStatus = "";
                } else if (user.id == UserObject.VERIFY) {
                    newStatus = "";//LocaleController.getString(R.string.VerifyCodesNotifications);
                } else if (user.id == UserConfig.getInstance(currentAccount).getClientUserId()) {
                    if (showSavedMessagesHint) {
                        newStatus = replaceArrows(getString(R.string.SavedMessagesViewAsChatsHint), false);
                    } else {
                        newStatus = getString(R.string.ChatYourSelf);
                    }
                } else if (user.id == 333000 || user.id == 777000 || user.id == 42777) {
                    newStatus = getString(R.string.ServiceNotifications);
                } else if (MessagesController.isSupportUser(user)) {
                    newStatus = getString(R.string.SupportStatus);
                } else if (user.bot && user.bot_active_users != 0) {
                    newStatus = LocaleController.formatPluralStringComma("BotUsers", user.bot_active_users, ',');
                } else if (user.bot) {
                    newStatus = UserObject.getBotStatus(user);
                } else {
                    isOnline[0] = false;
                    newStatus = LocaleController.formatUserStatus(currentAccount, user, isOnline, allowShorterStatus ? statusMadeShorter : null);
                    useOnlineColor = isOnline[0];
                    if (glassMode && !useOnlineColor && newStatus != null) {
                        newStatus = formatCompactGlassStatus(newStatus);
                    }
                }
                newSubtitle = newStatus;
            } else {
                newSubtitle = "";
            }
        } else {
            if (parentFragment.isThreadChat()) {
                if (titleTextView.getTag() != null) {
                    titleTextView.setTag(null);
                    getSubtitleTextView().setVisibility(VISIBLE);
                    if (titleAnimation != null) {
                        titleAnimation.cancel();
                        titleAnimation = null;
                    }
                    if (animated) {
                        titleAnimation = new AnimatorSet();
                        titleAnimation.playTogether(
                                ObjectAnimator.ofFloat(titleTextView, View.TRANSLATION_Y, 0),
                                ObjectAnimator.ofFloat(getSubtitleTextView(), View.ALPHA, 1.0f));
                        titleAnimation.addListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                titleAnimation = null;
                            }
                        });
                        titleAnimation.setDuration(180);
                        titleAnimation.start();
                    } else {
                        titleTextView.setTranslationY(0.0f);
                        getSubtitleTextView().setAlpha(1.0f);
                    }
                }
            }
            newSubtitle = printString;
            Integer type = MessagesController.getInstance(currentAccount).getPrintingStringType(parentFragment.getDialogId(), parentFragment.getThreadId());
            if (type != null && type == 5) {
                newSubtitle = Emoji.replaceEmoji(newSubtitle, getSubtitlePaint().getFontMetricsInt(), false);
            }
            useOnlineColor = true;
            setTypingAnimation(true);
        }
        lastSubtitleColorKey = lagramHeaderSettingsApplied
                ? (LagramConfig.carbonStatusAccent ? Theme.key_chats_actionBackground : Theme.key_actionBarDefaultSubtitle)
                : useOnlineColor ? Theme.key_chat_status : Theme.key_actionBarDefaultSubtitle;
        if (lastSubtitle == null) {
            if (subtitleTextView != null) {
                subtitleTextView.setText(newSubtitle);
                if (overrideSubtitleColor == null) {
                    ThemeBind.textColor(subtitleTextView, lastSubtitleColorKey, resourcesProvider);
                    subtitleTextView.setTag(lastSubtitleColorKey);
                } else {
                    subtitleTextView.setTextColor(overrideSubtitleColor);
                }
            } else {
                animatedSubtitleTextView.setText(newSubtitle, animated);
                if (overrideSubtitleColor == null) {
                    ThemeBind.textColor(animatedSubtitleTextView, lastSubtitleColorKey, resourcesProvider);
                    animatedSubtitleTextView.setTag(lastSubtitleColorKey);
                } else {
                    animatedSubtitleTextView.setTextColor(overrideSubtitleColor);
                }
            }
        } else {
            lastSubtitle = newSubtitle;
        }
        if (LagramConfig.carbonHeaderTint) updateCarbonInk();
        lagramSubtitleActiveStatus = useOnlineColor;
        if (parentFragment != null) {
            TLRPC.User currentUser = parentFragment.getCurrentUser();
            boolean online = currentUser != null && !currentUser.bot && !UserObject.isUserSelf(currentUser)
                    && !UserObject.isReplyUser(currentUser) && !UserObject.isAnonymous(currentUser)
                    && currentUser.status != null && currentUser.status.expires > ConnectionsManager.getInstance(currentAccount).getCurrentTime();
            setLagramOnlineState(online);
        }
        applyLagramSubtitleVisibility();
        checkActionBar(animated);
    }

    public static CharSequence getChatSubtitle(TLRPC.Chat chat, TLRPC.ChatFull info, int onlineCount) {
        CharSequence newSubtitle = null;
        if (ChatObject.isChannel(chat)) {
            if (info != null && info.participants_count != 0) {
                if (chat.megagroup) {
                    if (onlineCount > 1) {
                        newSubtitle = String.format("%s, %s", LocaleController.formatPluralString("Members", info.participants_count), LocaleController.formatPluralString("OnlineCount", Math.min(onlineCount, info.participants_count)));
                    } else {
                        newSubtitle = LocaleController.formatPluralString("Members", info.participants_count);
                    }
                } else {
                    int[] result = new int[1];
                    boolean ignoreShort = AndroidUtilities.isAccessibilityScreenReaderEnabled();
                    String shortNumber = ignoreShort ? String.valueOf(result[0] = info.participants_count) : LocaleController.formatShortNumber(info.participants_count, result);
                    if (chat.megagroup) {
                        newSubtitle = LocaleController.formatPluralString("Members", result[0]).replace(String.format("%d", result[0]), shortNumber);
                    } else {
                        newSubtitle = LocaleController.formatPluralString("Subscribers", result[0]).replace(String.format("%d", result[0]), shortNumber);
                    }
                }
            } else {
                if (chat.megagroup) {
                    if (info == null) {
                        newSubtitle = getString(R.string.Loading).toLowerCase();
                    } else {
                        if (chat.has_geo) {
                            newSubtitle = getString(R.string.MegaLocation).toLowerCase();
                        } else if (ChatObject.isPublic(chat)) {
                            newSubtitle = getString(R.string.MegaPublic).toLowerCase();
                        } else {
                            newSubtitle = getString(R.string.MegaPrivate).toLowerCase();
                        }
                    }
                } else {
                    if (ChatObject.isPublic(chat)) {
                        newSubtitle = getString(R.string.ChannelPublic).toLowerCase();
                    } else {
                        newSubtitle = getString(R.string.ChannelPrivate).toLowerCase();
                    }
                }
            }
        } else {
            if (ChatObject.isKickedFromChat(chat)) {
                newSubtitle = getString(R.string.YouWereKicked);
            } else if (ChatObject.isLeftFromChat(chat)) {
                newSubtitle = getString(R.string.YouLeft);
            } else {
                int count = chat.participants_count;
                if (info != null && info.participants != null) {
                    count = info.participants.participants.size();
                }
                if (onlineCount > 1 && count != 0) {
                    newSubtitle = String.format("%s, %s", LocaleController.formatPluralString("Members", count), LocaleController.formatPluralString("OnlineCount", onlineCount));
                } else {
                    newSubtitle = LocaleController.formatPluralString("Members", count);
                }
            }
        }
        return newSubtitle;
    }

    public int getLastSubtitleColorKey() {
        return lastSubtitleColorKey;
    }

    public void setChatAvatar(TLRPC.Chat chat) {
        setLagramOnlineState(false);
        avatarDrawable.setInfo(currentAccount, chat);
        if (avatarImageView != null) {
            avatarImageView.setForUserOrChat(chat, avatarDrawable);
            final int separatedRadius = dp(lagramCompactWithCall
                    ? org.telegram.ui.lagram.LagramChatHeaderLayout.SEPARATED_AVATAR_WITH_CALL_SIZE_DP
                    : org.telegram.ui.lagram.LagramChatHeaderLayout.SEPARATED_AVATAR_SIZE_DP) / 2;
            avatarImageView.setRoundRadius(!separatedAvatar && ChatObject.isForum(chat) ? dp(ChatObject.hasStories(chat) ? 11 : 16) : (separatedAvatar ? separatedRadius : dp(21)));
        }
    }

    public void setUserAvatar(TLRPC.User user) {
        setUserAvatar(user, false);
    }

    public void setUserAvatar(TLRPC.User user, boolean showSelf) {
        boolean isOnline = user != null && !user.bot && !UserObject.isUserSelf(user)
                && !UserObject.isReplyUser(user) && !UserObject.isAnonymous(user)
                && user.status != null && user.status.expires > ConnectionsManager.getInstance(currentAccount).getCurrentTime();
        setLagramOnlineState(isOnline);
        avatarDrawable.setInfo(currentAccount, user);
        if (UserObject.isReplyUser(user)) {
            avatarDrawable.setAvatarType(AvatarDrawable.AVATAR_TYPE_REPLIES);
            avatarDrawable.setScaleSize(.8f);
            if (avatarImageView != null) {
                avatarImageView.setImage(null, null, avatarDrawable, user);
            }
        } else if (UserObject.isAnonymous(user)) {
            avatarDrawable.setAvatarType(AvatarDrawable.AVATAR_TYPE_ANONYMOUS);
            avatarDrawable.setScaleSize(.8f);
            if (avatarImageView != null) {
                avatarImageView.setImage(null, null, avatarDrawable, user);
            }
        } else if (UserObject.isUserSelf(user) && !showSelf) {
            avatarDrawable.setAvatarType(AvatarDrawable.AVATAR_TYPE_SAVED);
            avatarDrawable.setScaleSize(.8f);
            if (avatarImageView != null) {
                avatarImageView.setImage(null, null, avatarDrawable, user);
            }
        } else {
            avatarDrawable.setScaleSize(1f);
            if (avatarImageView != null) {
                avatarImageView.setForUserOrChat(user, avatarDrawable);
            }
        }
    }

    public void checkAndUpdateAvatar() {
        if (parentFragment == null) {
            return;
        }

        TLRPC.User user = parentFragment.getCurrentUser();
        TLRPC.Chat chat = parentFragment.getCurrentChat();
        if (parentFragment.getChatMode() == ChatActivity.MODE_SAVED) {
            long dialogId = parentFragment.getSavedDialogId();
            if (dialogId >= 0) {
                user = parentFragment.getMessagesController().getUser(dialogId);
                chat = null;
            } else {
                user = null;
                chat = parentFragment.getMessagesController().getChat(-dialogId);
            }
        }
        if (user != null) {
            avatarDrawable.setInfo(currentAccount, user);
            if (UserObject.isReplyUser(user)) {
                avatarDrawable.setScaleSize(.8f);
                avatarDrawable.setAvatarType(AvatarDrawable.AVATAR_TYPE_REPLIES);
                if (avatarImageView != null) {
                    avatarImageView.setAnimatedEmojiDrawable(null);
                    avatarImageView.setImage(null, null, avatarDrawable, user);
                }
            } else if (UserObject.isAnonymous(user)) {
                avatarDrawable.setScaleSize(.8f);
                avatarDrawable.setAvatarType(AvatarDrawable.AVATAR_TYPE_ANONYMOUS);
                if (avatarImageView != null) {
                    avatarImageView.setAnimatedEmojiDrawable(null);
                    avatarImageView.setImage(null, null, avatarDrawable, user);
                }
            } else if (UserObject.isUserSelf(user) && parentFragment.getChatMode() == ChatActivity.MODE_SAVED) {
                avatarDrawable.setScaleSize(.8f);
                avatarDrawable.setAvatarType(AvatarDrawable.AVATAR_TYPE_MY_NOTES);
                if (avatarImageView != null) {
                    avatarImageView.setAnimatedEmojiDrawable(null);
                    avatarImageView.setImage(null, null, avatarDrawable, user);
                }
            } else if (UserObject.isUserSelf(user)) {
                avatarDrawable.setScaleSize(.8f);
                avatarDrawable.setAvatarType(AvatarDrawable.AVATAR_TYPE_SAVED);
                if (avatarImageView != null) {
                    avatarImageView.setAnimatedEmojiDrawable(null);
                    avatarImageView.setImage(null, null, avatarDrawable, user);
                }
            } else {
                avatarDrawable.setScaleSize(1f);
                if (avatarImageView != null) {
                    avatarImageView.setAnimatedEmojiDrawable(null);
                    avatarImageView.imageReceiver.setForUserOrChat(user, avatarDrawable,  null, true, VectorAvatarThumbDrawable.TYPE_STATIC, false);
                }
            }
        } else if (ChatObject.isMonoForum(chat)) {
            final long dialogId = parentFragment.getTopicId();
            if (ChatObject.canManageMonoForum(currentAccount, chat) && dialogId != 0) {
                if (dialogId > 0) {
                    final TLRPC.User user2 = parentFragment.getMessagesController().getUser(dialogId);
                    avatarDrawable.setInfo(user2);
                    avatarImageView.setAnimatedEmojiDrawable(null);
                    avatarImageView.setForUserOrChat(user2, avatarDrawable);
                } else {
                    final TLRPC.Chat chat2 = parentFragment.getMessagesController().getChat(-dialogId);
                    avatarDrawable.setInfo(chat2);
                    avatarImageView.setAnimatedEmojiDrawable(null);
                    avatarImageView.setForUserOrChat(chat2, avatarDrawable);
                }
            } else {
                avatarImageView.setAnimatedEmojiDrawable(null);
                ForumUtilities.setMonoForumAvatar(currentAccount, chat, avatarDrawable, avatarImageView);
            }
            avatarImageView.setRoundRadius(dp(21));
        } else if (chat != null) {
            avatarDrawable.setScaleSize(1f);
            avatarDrawable.setInfo(currentAccount, chat);

            if (avatarImageView != null) {
                avatarImageView.setAnimatedEmojiDrawable(null);
                avatarImageView.setForUserOrChat(chat, avatarDrawable);
                avatarImageView.setRoundRadius(!separatedAvatar && chat.forum ? dp(ChatObject.hasStories(chat) ? 11 : 16) : dp(21));
            }
        }
    }

    public void updateOnlineCount() {
        if (parentFragment == null) {
            return;
        }
        onlineCount = 0;
        TLRPC.ChatFull info = parentFragment.getCurrentChatInfo();
        if (info == null) {
            return;
        }
        int currentTime = ConnectionsManager.getInstance(currentAccount).getCurrentTime();
        if (info instanceof TLRPC.TL_chatFull || info instanceof TLRPC.TL_channelFull && info.participants_count <= 200 && info.participants != null) {
            for (int a = 0; a < info.participants.participants.size(); a++) {
                TLRPC.ChatParticipant participant = info.participants.participants.get(a);
                TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(participant.user_id);
                if (user != null && user.status != null && (user.status.expires > currentTime || user.id == UserConfig.getInstance(currentAccount).getClientUserId()) && user.status.expires > 10000) {
                    onlineCount++;
                }
            }
        } else if (info instanceof TLRPC.TL_channelFull && info.participants_count > 200) {
            onlineCount = info.online_count;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (parentFragment != null) {
            NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.didUpdateConnectionState);
            NotificationCenter.getGlobalInstance().addWeakObserver(this, NotificationCenter.emojiLoaded);
            if (parentFragment.getChatMode() == ChatActivity.MODE_SAVED) {
                NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.savedMessagesDialogsUpdate);
            }
            currentConnectionState = ConnectionsManager.getInstance(currentAccount).getConnectionState();
            updateCurrentConnectionState();
            }
        if (emojiStatusDrawable != null) {
            emojiStatusDrawable.attach();
        }
        if (botVerificationDrawable != null) {
            botVerificationDrawable.attach();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (parentFragment != null) {
            NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.didUpdateConnectionState);
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.emojiLoaded);
            if (parentFragment.getChatMode() == ChatActivity.MODE_SAVED) {
                NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.savedMessagesDialogsUpdate);
            }
        }
        if (emojiStatusDrawable != null) {
            emojiStatusDrawable.detach();
        }
        if (botVerificationDrawable != null) {
            botVerificationDrawable.detach();
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.didUpdateConnectionState) {
            int state = ConnectionsManager.getInstance(currentAccount).getConnectionState();
            if (currentConnectionState != state) {
                currentConnectionState = state;
                updateCurrentConnectionState();
            }
        } else if (id == NotificationCenter.emojiLoaded) {
            if (titleTextView != null) {
                titleTextView.invalidate();
            }
            if (getSubtitleTextView() != null) {
                getSubtitleTextView().invalidate();
            }
            invalidate();
        } else if (id == NotificationCenter.savedMessagesDialogsUpdate) {
            updateSubtitle(true);
        }
    }

    private void updateCurrentConnectionState() {
        String title = null;
        if (currentConnectionState == ConnectionsManager.ConnectionStateWaitingForNetwork) {
            title = getString(R.string.WaitingForNetwork);
        } else if (currentConnectionState == ConnectionsManager.ConnectionStateConnecting) {
            title = getString(R.string.Connecting);
        } else if (currentConnectionState == ConnectionsManager.ConnectionStateUpdating) {
            title = getString(R.string.Updating);
        } else if (currentConnectionState == ConnectionsManager.ConnectionStateConnectingToProxy) {
            title = getString(R.string.ConnectingToProxy);
        }
        if (title == null) {
            if (lastSubtitle != null) {
                if (subtitleTextView != null) {
                    subtitleTextView.setText(lastSubtitle);
                    lastSubtitle = null;
                    if (overrideSubtitleColor != null) {
                        subtitleTextView.setTextColor(overrideSubtitleColor);
                    } else if (lastSubtitleColorKey >= 0) {
                        ThemeBind.textColor(subtitleTextView, lastSubtitleColorKey, resourcesProvider);
                        subtitleTextView.setTag(lastSubtitleColorKey);
                    }
                } else if (animatedSubtitleTextView != null) {
                    animatedSubtitleTextView.setText(lastSubtitle, !LocaleController.isRTL);
                    lastSubtitle = null;
                    if (overrideSubtitleColor != null) {
                        animatedSubtitleTextView.setTextColor(overrideSubtitleColor);
                    } else if (lastSubtitleColorKey >= 0) {
                        ThemeBind.textColor(animatedSubtitleTextView, lastSubtitleColorKey, resourcesProvider);
                        animatedSubtitleTextView.setTag(lastSubtitleColorKey);
                    }
                }
            }
        } else {
            if (subtitleTextView != null) {
                if (lastSubtitle == null) {
                    lastSubtitle = subtitleTextView.getText();
                }
                subtitleTextView.setText(title);
                if (overrideSubtitleColor != null) {
                    subtitleTextView.setTextColor(overrideSubtitleColor);
                } else {
                    ThemeBind.textColor(subtitleTextView, Theme.key_actionBarDefaultSubtitle, resourcesProvider);
                    subtitleTextView.setTag(Theme.key_actionBarDefaultSubtitle);
                }
            } else if (animatedSubtitleTextView != null) {
                if (lastSubtitle == null) {
                    lastSubtitle = animatedSubtitleTextView.getText();
                }
                animatedSubtitleTextView.setText(title, !LocaleController.isRTL);
                if (overrideSubtitleColor != null) {
                    animatedSubtitleTextView.setTextColor(overrideSubtitleColor);
                } else {
                    ThemeBind.textColor(animatedSubtitleTextView, Theme.key_actionBarDefaultSubtitle, resourcesProvider);
                    animatedSubtitleTextView.setTag(Theme.key_actionBarDefaultSubtitle);
                }
            }
        }
        checkActionBar(true);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        StringBuilder sb = new StringBuilder();
        sb.append(titleTextView.getText());
        if (rightDrawableContentDescription != null) {
            sb.append(", ");
            sb.append(rightDrawableContentDescription);
        }
        if (rightDrawable2ContentDescription != null) {
            sb.append(", ");
            sb.append(rightDrawable2ContentDescription);
        }
        sb.append("\n");
        if (subtitleTextView != null) {
            sb.append(subtitleTextView.getText());
        } else if (animatedSubtitleTextView != null) {
            sb.append(animatedSubtitleTextView.getText());
        }
        info.setContentDescription(sb);
        if (info.isClickable()) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, getString(R.string.OpenProfile)));
        }
    }

    public SharedMediaLayout.SharedMediaPreloader getSharedMediaPreloader() {
        return sharedMediaPreloader;
    }

    public BackupImageView getAvatarImageView() {
        return avatarImageView;
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    // updateColors runs on every theme frame: reuse the filters while their color is unchanged
    private PorterDuffColorFilter verifiedBackgroundFilter, verifiedCheckFilter;
    private int verifiedBackgroundFilterColor, verifiedCheckFilterColor;

    private PorterDuffColorFilter verifiedBackgroundFilter() {
        final int color = getThemedColor(Theme.key_profile_verifiedBackground);
        if (verifiedBackgroundFilter == null || color != verifiedBackgroundFilterColor) {
            verifiedBackgroundFilter = new PorterDuffColorFilter(verifiedBackgroundFilterColor = color, PorterDuff.Mode.MULTIPLY);
        }
        return verifiedBackgroundFilter;
    }

    /** also called on every theme update (Theme.Colorable) */
    @Override
    public void updateColors() {
        updateCarbonInk();
        if (currentTypingDrawable != null) {
            currentTypingDrawable.setColor(getThemedColor(Theme.key_chat_status));
        }
        if (emojiStatusDefaultDrawable != null) {
            emojiStatusDefaultDrawable.setColorFilter(verifiedBackgroundFilter());
        }
        if (botVerificationDrawable != null) {
            botVerificationDrawable.setColor(getThemedColor(Theme.key_profile_verifiedBackground));
        }
        if (emojiStatusDrawable != null) {
            emojiStatusDrawable.setColor(getThemedColor(Theme.key_profile_verifiedBackground));
        }
        if (verifiedBackground != null) {
            verifiedBackground.setColorFilter(verifiedBackgroundFilter());
        }
        if (verifiedCheck != null) {
            final int checkColor = getThemedColor(Theme.key_profile_verifiedCheck);
            if (verifiedCheckFilter == null || checkColor != verifiedCheckFilterColor) {
                verifiedCheckFilter = new PorterDuffColorFilter(verifiedCheckFilterColor = checkColor, PorterDuff.Mode.MULTIPLY);
            }
            verifiedCheck.setColorFilter(verifiedCheckFilter);
        }
        try {
            if (titleTextView != null && titleTextView.getRightDrawable2() instanceof ScamDrawable) {
                final ScamDrawable scamDrawable = (ScamDrawable) titleTextView.getRightDrawable2();
                scamDrawable.setColor(getThemedColor(scamDrawable.getType() == ScamDrawable.TYPE_SPAM ? Theme.key_text_RedRegular : Theme.key_actionBarDefaultSubtitle));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        invalidate();
    }

    private ActionBar actionBar;

    public void setActionBar(ActionBar actionBar) {
        this.actionBar = actionBar;
        if (actionBar != null) {
            actionBar.checkAvatarContainerWidth(false);
        }
    }

    private void checkActionBar(boolean animated) {
        if (actionBar != null) {
            actionBar.checkAvatarContainerWidth(animated);
        }
    }

    private boolean separatedAvatar;
    private final org.telegram.ui.lagram.LagramChatHeaderLayout.AvatarPlacement avatarPlacement =
            new org.telegram.ui.lagram.LagramChatHeaderLayout.AvatarPlacement();

    private boolean isAvatarAccessory(View view) {
        return view != null && (view == timeItem || view == communityItem || view == starBgItem || view == starFgItem);
    }

    private boolean lagramUserOnline;
    private boolean lagramSubtitleActiveStatus;
    private boolean lagramCompactWithCall;
    private boolean lagramHeaderSettingsApplied;
    private int lagramLastSubtitleMode = Integer.MIN_VALUE;
    private boolean lagramLastOnlineDot;
    private Paint lagramOnlineDotPaint;
    private Paint lagramOnlineRingPaint;

    public void setLagramOnlineState(boolean online) {
        if (lagramUserOnline == online) return;
        lagramUserOnline = online;
        if (avatarImageView != null) {
            avatarImageView.invalidate();
        }
    }

    public void applyLagramHeaderSettings() {
        if (titleTextView != null) {
            titleTextView.setTextSizePx(dp(LagramConfig.carbonTitle));
            titleTextView.setTypeface(LagramConfig.carbonBold ? AndroidUtilities.bold() : android.graphics.Typeface.DEFAULT);
            titleTextView.setGravity(LagramConfig.carbonAlignment==0 ? Gravity.CENTER_HORIZONTAL : Gravity.LEFT);
        }
        int statusKey = LagramConfig.carbonStatusAccent ? Theme.key_chats_actionBackground : Theme.key_actionBarDefaultSubtitle;
        if (subtitleTextView!=null) {
            subtitleTextView.setTextSizePx(dp(LagramConfig.carbonSubtitle));
            if (overrideSubtitleColor==null) ThemeBind.textColor(subtitleTextView,statusKey,resourcesProvider);
        }
        if (animatedSubtitleTextView!=null) {
            animatedSubtitleTextView.setTextSize(dp(LagramConfig.carbonSubtitle));
            if (overrideSubtitleColor==null) ThemeBind.textColor(animatedSubtitleTextView,statusKey,resourcesProvider);
        }
        avatarSizeInDp = LagramConfig.carbonAvatar;
        if (avatarImageView!=null) avatarImageView.setRoundRadius(carbonRadius());
        final int subtitleMode = org.telegram.messenger.LagramConfig.chatHeaderSubtitleMode;
        final boolean onlineDot = org.telegram.messenger.LagramConfig.chatHeaderOnlineDot;
        final boolean visChanged = applyLagramSubtitleVisibility();
        final boolean settingsChanged = !lagramHeaderSettingsApplied
                || lagramLastSubtitleMode != subtitleMode
                || lagramLastOnlineDot != onlineDot;
        lagramHeaderSettingsApplied = true;
        updateCarbonInk();
        requestLayout();
        lagramLastSubtitleMode = subtitleMode;
        lagramLastOnlineDot = onlineDot;
        if (settingsChanged && avatarImageView != null) {
            avatarImageView.invalidate();
        }
        if (visChanged || settingsChanged) {
            requestLayout();
            checkActionBar(false);
        }
    }

    private boolean applyLagramSubtitleVisibility() {
        View sub = getSubtitleTextView();
        if (sub == null) return false;
        if (parentFragment == null && !glassMode && !separatedAvatar) return false;
        final CharSequence currentText;
        if (subtitleTextView != null) {
            currentText = subtitleTextView.getText();
        } else if (animatedSubtitleTextView != null) {
            currentText = animatedSubtitleTextView.getText();
        } else {
            currentText = null;
        }
        final boolean hasText = !TextUtils.isEmpty(currentText) || !TextUtils.isEmpty(lastSubtitle);
        final int mode = org.telegram.messenger.LagramConfig.chatHeaderSubtitleMode;
        final boolean shouldShow;
        if (!hasText) {
            shouldShow = false;
        } else if (mode == org.telegram.messenger.LagramConfig.CHAT_HEADER_SUBTITLE_HIDDEN) {
            shouldShow = false;
        } else if (mode == org.telegram.messenger.LagramConfig.CHAT_HEADER_SUBTITLE_ONLINE_ONLY) {
            shouldShow = lagramUserOnline || lagramSubtitleActiveStatus;
        } else {
            shouldShow = true;
        }
        final int targetVis = shouldShow ? VISIBLE : GONE;
        if (sub.getVisibility() != targetVis) {
            sub.setVisibility(targetVis);
            requestLayout();
            return true;
        }
        return false;
    }

    public void setSeparatedAvatar(boolean enabled, FrameLayout menuItem) {
        setSeparatedAvatar(enabled, menuItem, false);
    }

    public void setSeparatedAvatar(boolean enabled, FrameLayout menuItem, boolean compactWithCall) {
        final boolean targetCompactCall = enabled && compactWithCall;
        final int avatarSizeDp = targetCompactCall
                ? Math.min(LagramConfig.carbonAvatar, org.telegram.ui.lagram.LagramChatHeaderLayout.SEPARATED_AVATAR_WITH_CALL_SIZE_DP)
                : LagramConfig.carbonAvatar;
        if (separatedAvatar == enabled && lagramCompactWithCall == targetCompactCall) {
            if (enabled) avatarPlacement.apply(avatarImageView, this, menuItem, true, avatarSizeDp);
            return;
        }
        separatedAvatar = enabled;
        lagramCompactWithCall = targetCompactCall;
        avatarPlacement.apply(avatarImageView, this, menuItem, enabled, avatarSizeDp);
        if (enabled) avatarImageView.setRoundRadius(dp(avatarSizeDp) / 2);
        else if (parentFragment != null && parentFragment.getCurrentChat() != null) setChatAvatar(parentFragment.getCurrentChat());
        else avatarImageView.setRoundRadius(dp(21));
        titleTextView.setGravity(enabled ? Gravity.CENTER_HORIZONTAL : Gravity.LEFT);
        applyLagramSubtitleVisibility();
        requestLayout();
        checkActionBar(false);
    }

    public boolean hasSeparatedAvatar() {
        return separatedAvatar;
    }

    public boolean hasVisibleAvatar() {
        return !separatedAvatar && avatarImageView != null && avatarImageView.getVisibility() == VISIBLE;
    }

    private static final java.util.regex.Pattern P_LAST_SEEN = java.util.regex.Pattern.compile("^(?:últ\\.?\\s*vez|última\\s+vez|ult\\.?\\s*vez|last\\s+seen)\\s+", java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
    private static final java.util.regex.Pattern P_AT_PREFIX = java.util.regex.Pattern.compile("^(?:a\\s+las|at|el)\\s+", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_HOY_A_LAS = java.util.regex.Pattern.compile("^hoy\\s+a\\s+las\\s+", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_AYER_A_LAS = java.util.regex.Pattern.compile("^ayer\\s+a\\s+las\\s+", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_TODAY_AT = java.util.regex.Pattern.compile("^today\\s+at\\s+", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_YESTERDAY_AT = java.util.regex.Pattern.compile("^yesterday\\s+at\\s+", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_MID_A_LAS = java.util.regex.Pattern.compile("\\s+a\\s+las\\s+", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_MID_AT = java.util.regex.Pattern.compile("\\s+at\\s+", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_MINUTOS = java.util.regex.Pattern.compile("\\bminutos?\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_MINUTES = java.util.regex.Pattern.compile("\\bminutes?\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_SEGUNDOS = java.util.regex.Pattern.compile("\\bsegundos?\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_SECONDS = java.util.regex.Pattern.compile("\\bseconds?\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_HORAS = java.util.regex.Pattern.compile("\\bhoras?\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_HOURS = java.util.regex.Pattern.compile("\\bhours?\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_HACE_SEMANA = java.util.regex.Pattern.compile("^hace\\s+una\\s+semana$", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_HACE_MES = java.util.regex.Pattern.compile("^hace\\s+un\\s+mes$", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_HACE_MUCHO = java.util.regex.Pattern.compile("^hace\\s+mucho\\s+tiempo$", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_LONG_AGO = java.util.regex.Pattern.compile("^a\\s+long\\s+time\\s+ago$", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_WITHIN_WEEK = java.util.regex.Pattern.compile("^within\\s+a\\s+week$", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern P_WITHIN_MONTH = java.util.regex.Pattern.compile("^within\\s+a\\s+month$", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static String lastCompactStatusIn;
    private static String lastCompactStatusOut;

    private static CharSequence formatCompactGlassStatus(CharSequence status) {
        final String raw = status.toString().trim();
        if (raw.isEmpty()) {
            return status;
        }
        if (raw.equals(lastCompactStatusIn) && lastCompactStatusOut != null) {
            return lastCompactStatusOut;
        }
        String s = P_LAST_SEEN.matcher(raw).replaceFirst("");
        s = P_AT_PREFIX.matcher(s).replaceFirst("");
        s = P_HOY_A_LAS.matcher(s).replaceFirst("hoy ");
        s = P_AYER_A_LAS.matcher(s).replaceFirst("ayer ");
        s = P_TODAY_AT.matcher(s).replaceFirst("today ");
        s = P_YESTERDAY_AT.matcher(s).replaceFirst("yesterday ");
        s = P_MID_A_LAS.matcher(s).replaceAll(" ");
        s = P_MID_AT.matcher(s).replaceAll(" ");
        s = P_MINUTOS.matcher(s).replaceAll("min");
        s = P_MINUTES.matcher(s).replaceAll("min");
        s = P_SEGUNDOS.matcher(s).replaceAll("seg");
        s = P_SECONDS.matcher(s).replaceAll("s");
        s = P_HORAS.matcher(s).replaceAll("h");
        s = P_HOURS.matcher(s).replaceAll("h");
        s = P_HACE_SEMANA.matcher(s).replaceFirst("esta semana");
        s = P_HACE_MES.matcher(s).replaceFirst("este mes");
        s = P_HACE_MUCHO.matcher(s).replaceFirst("hace mucho");
        s = P_LONG_AGO.matcher(s).replaceFirst("long ago");
        s = P_WITHIN_WEEK.matcher(s).replaceFirst("this week");
        s = P_WITHIN_MONTH.matcher(s).replaceFirst("this month");
        s = s.trim();
        lastCompactStatusIn = raw;
        lastCompactStatusOut = s;
        return s;
    }

    private int getTextStart() {
        return leftPadding + (hasVisibleAvatar() && !carbonDuo() ? dp(glassMode ? 47 : 55) : dp(glassMode ? 12 : 1)) + rightAvatarPadding;
    }

    private boolean hasOutsideTitleBadge() {
        return titleTextView.getRightDrawableOutside()
                && (titleTextView.getRightDrawable() != null || titleTextView.getRightDrawable2() != null);
    }

    private float getSubtitleExactWidth() {
        if (subtitleTextView != null) {
            float w = subtitleTextView.getExactWidth();
            if (subtitleTextView.getLeftDrawable() != null || currentTypingDrawable != null) {
                w += dp(8);
            }
            return w;
        } else if (animatedSubtitleTextView != null) {
            return Math.max(
                    animatedSubtitleTextView.getDrawable().getWidth(),
                    animatedSubtitleTextView.getDrawable().getCurrentWidth());
        }
        return 0f;
    }

    public int getVisualWidth() {
        final boolean hasTitle = titleTextView.getVisibility() == VISIBLE;
        float titleWidth = hasTitle ? titleTextView.getExactWidth() : 0;
        if (glassMode) {
            // SimpleTextView already includes the badges in the exact width and reserves them during measurement.
            if (hasTitle && titleTextView.getSideDrawablesSize() > 0) {
                titleWidth += dp(4);
            }
            float glassContentWidth = titleWidth;
            if (subtitleTextView != null && subtitleTextView.getVisibility() == VISIBLE) {
                glassContentWidth = Math.max(glassContentWidth, getSubtitleExactWidth());
            } else if (animatedSubtitleTextView != null && animatedSubtitleTextView.getVisibility() == VISIBLE) {
                glassContentWidth = Math.max(glassContentWidth, Math.max(
                        animatedSubtitleTextView.getDrawable().getWidth(),
                        animatedSubtitleTextView.getDrawable().getCurrentWidth()));
            }
            return dp(3) + getTextStart() - leftPadding + dp(GLASS_TEXT_END_PADDING_DP) + (carbonDuo() ? dp(47) : 0)
                    + Math.max(dp(GLASS_MIN_TEXT_WIDTH_DP), (int) Math.ceil(glassContentWidth));
        }

        float contentWidth = titleWidth;
        if (hasTitle && titleTextView.getRightDrawableOutside()) {
            if (titleTextView.getRightDrawable() != null) {
                contentWidth += titleTextView.getRightDrawable().getIntrinsicWidth() + dp(4);
            }
            if (titleTextView.getRightDrawable2() != null) {
                contentWidth += titleTextView.getRightDrawable2().getIntrinsicWidth() + dp(4);
            }
        }
        if (subtitleTextView != null && subtitleTextView.getVisibility() == VISIBLE) {
            contentWidth = Math.max(contentWidth, subtitleTextView.getExactWidth());
        } else if (animatedSubtitleTextView != null && animatedSubtitleTextView.getVisibility() == VISIBLE) {
            contentWidth = Math.max(contentWidth, Math.max(
                    animatedSubtitleTextView.getDrawable().getWidth(),
                    animatedSubtitleTextView.getDrawable().getCurrentWidth()));
        }

        final int horizontalPadding = hasVisibleAvatar()
                ? dp(3 + 47f + 12) + rightAvatarPadding
                : dp(3 + 12 + 12) + rightAvatarPadding;
        final int minWidth = hasVisibleAvatar() ? dp(88) : dp(56);
        return Math.max(minWidth, (int) Math.ceil(contentWidth + horizontalPadding));
    }
}
