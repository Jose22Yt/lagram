/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;

import com.google.android.gms.cast.framework.CastContext;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.FileRefController;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.chromecast.ChromecastController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarMenuSlider;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.Forum.ForumUtilities;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.lagram.music.LagramMusicEngine;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Stories.recorder.SelectAudioAlert;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;

public class AudioPlayerAlert extends BottomSheet implements NotificationCenter.NotificationCenterDelegate {

    public static AudioPlayerAlert instance;

    /** All entry points share the same lifecycle and contain synchronous opening failures. */
    public static void open(Context context, Theme.ResourcesProvider resourcesProvider, BaseFragment host) {
        if (!AndroidUtilities.isSafeToShow(context) || instance != null && instance.isShowing()) return;
        if (LagramMusicEngine.get().openPlayer(context, host)) {
            return;
        }
        AudioPlayerAlert player = null;
        try {
            player = new AudioPlayerAlert(context, resourcesProvider);
            player.failureHost = host;
            if (host != null) {
                host.showDialog(player);
                // BaseFragment.showDialog logs and consumes RuntimeExceptions from show().
                if (player.openingFailure != null) {
                    reportOpenFailure(player, context, resourcesProvider, host, player.openingFailure);
                }
            } else {
                player.show();
            }
        } catch (RuntimeException | LinkageError error) {
            reportOpenFailure(player, context, resourcesProvider, host, error);
        }
    }

    private static void reportOpenFailure(AudioPlayerAlert player, Context context,
                                          Theme.ResourcesProvider resourcesProvider, BaseFragment host, Throwable error) {
        FileLog.e(error);
        if (player != null) {
            try {
                player.dismiss();
            } catch (RuntimeException cleanupError) {
                FileLog.e(cleanupError);
            }
        }
        final String diagnostic = android.util.Log.getStackTraceString(error);
        try {
            AlertDialog dialog = new AlertDialog.Builder(context, resourcesProvider)
                    .setTitle(getString(R.string.AppName))
                    .setMessage(getString(R.string.LagramPlayerOpenError))
                    .setPositiveButton(getString(R.string.LagramCopyDiagnostics),
                            (d, which) -> AndroidUtilities.addToClipboard(diagnostic))
                    .setNegativeButton(getString(R.string.OK), null)
                    .create();
            if (host != null && !host.isFinished) {
                host.showDialog(dialog);
            } else {
                dialog.show();
            }
        } catch (RuntimeException dialogError) {
            FileLog.e(dialogError);
        }
    }

    private Throwable openingFailure;
    private BaseFragment failureHost;

    private final int currentAccount;
    private final LaunchActivity parentActivity;
    private final LagramMusicPlusHelper.FullScreenPlayerView fullScreenPlayer;
    private final LagramMusicPlusHelper.LyricsSheetController lyricsSheetController = new LagramMusicPlusHelper.LyricsSheetController();
    private MessagesController.SavedMusicList savedMusicList;
    private boolean noforwards;
    private CastMediaRouteButton castItemButton;
    private ActionBarMenuSubItem castItem;
    private boolean castInitialized;

    private boolean isMyList() {
        return savedMusicList != null && savedMusicList.dialogId == UserConfig.getInstance(currentAccount).getClientUserId();
    }

    public AudioPlayerAlert(final Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context, true, resourcesProvider);
        doNotOverlayNavigationBar = true;
        fullWidth = true;
        fixNavigationBar();

        MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
        if (messageObject != null) {
            currentAccount = messageObject.currentAccount;
        } else {
            currentAccount = UserConfig.selectedAccount;
        }

        Activity activity = AndroidUtilities.findActivity(context);
        parentActivity = activity instanceof LaunchActivity ? (LaunchActivity) activity : LaunchActivity.instance;

        savedMusicList = MediaController.getInstance().getMusicList();

        containerView = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec,
                        MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(heightMeasureSpec), MeasureSpec.EXACTLY));
            }
        };
        fullScreenPlayer = new LagramMusicPlusHelper.FullScreenPlayerView(context, resourcesProvider, new LagramMusicPlusHelper.FullScreenPlayerView.Callbacks() {
            @Override
            public void onDismissRequested() {
                dismiss();
            }

            @Override
            public void onRenderFailure(Throwable error) {
                if (!isDismissed()) {
                    reportOpenFailure(AudioPlayerAlert.this, getContext(), resourcesProvider, failureHost, error);
                }
            }

            @Override
            public void onLyricsRequested() {
                MessageObject current = MediaController.getInstance().getPlayingMessageObject();
                if (current != null && current.isMusic()) {
                    lyricsSheetController.show(getContext(), current, fullScreenPlayer.getAmbientColor(),
                            fullScreenPlayer.getLastCoverBitmap(), resourcesProvider);
                }
            }

            @Override
            public void onSleepTimerRequested() {
                showSleepTimerDialog();
            }

            @Override
            public void onMoreOptionsRequested(View anchor) {
                showMenuOptions(anchor);
            }
        });
        containerView.addView(fullScreenPlayer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.messagePlayingDidStart);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.messagePlayingDidSeek);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.fileLoaded);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.musicDidLoad);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.moreMusicDidLoad);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.musicIdsLoaded);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.musicListLoaded);
        NotificationCenter.getGlobalInstance().addWeakObserver(this, NotificationCenter.messagePlayingSpeedChanged);
    }

    @Override
    public int getContainerViewHeight() {
        return fullScreenPlayer != null ? fullScreenPlayer.getMeasuredHeight() : 0;
    }

    public void updateColors() {
        if (castItem != null) {
            castItem.setEnabledByColor(castItemButton != null && castItemButton.isConnected(), getThemedColor(Theme.key_actionBarDefaultSubmenuItem), getThemedColor(Theme.key_actionBarDefaultSubmenuItemIcon), getThemedColor(Theme.key_featuredStickers_addButton));
            castItem.setSelectorColor(castItemButton != null && castItemButton.isConnected() ? Theme.multAlpha(getThemedColor(Theme.key_featuredStickers_addButton), .10f) : getThemedColor(Theme.key_listSelector));
        }
    }

    private void onSubItemClick(int id) {
        final MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
        if (messageObject == null || parentActivity == null) {
            return;
        }
        if (id == 1) {
            forward(messageObject);
        } else if (id == 2) {
            share(messageObject);
        } else if (id == 4) {
            if (UserConfig.selectedAccount != currentAccount) {
                parentActivity.switchToAccount(currentAccount, true);
            }

            Bundle args = new Bundle();
            long did = messageObject.getDialogId();
            if (DialogObject.isEncryptedDialog(did)) {
                args.putInt("enc_id", DialogObject.getEncryptedChatId(did));
            } else if (DialogObject.isUserDialog(did)) {
                args.putLong("user_id", did);
            } else {
                TLGen_Chat chat = MessagesController.getInstance(currentAccount).getChat(-did);
                if (chat != null && chat.migrated_to != null) {
                    args.putLong("migrated_to", did);
                    did = -chat.migrated_to.channel_id;
                }
                args.putLong("chat_id", -did);
            }
            args.putInt("message_id", messageObject.getId());
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.closeChats);
            parentActivity.presentFragment(new ChatActivity(args), false, false);
            dismiss();
        } else if (id == 5) {
            saveToMusic(messageObject);
        } else if (id == 6) {
            ChromecastController.getInstance().setCurrentMediaAndCastIfNeeded(MediaController.getInstance().getCurrentChromecastMedia());
            castItemButton.performClick();
        } else if (id == 7) {
            saveToProfile(messageObject, false, () -> {
                if (savedMusicList != null) {
                    savedMusicList.remove(messageObject);
                    if (savedMusicList.list.isEmpty()) {
                        MediaController.getInstance().cleanup();
                        dismiss();
                    } else {
                        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.musicListLoaded, savedMusicList);
                    }
                }
            }, false);
        } else if (id == 8) {
            new SelectAudioAlert(getContext(), true, null, audio -> {
                if (audio == null || savedMusicList == null) return;
                final TLRPC.Document document = audio.getDocument();
                if (document == null) return;
                if (document.id != 0) {
                    final TLMethod_account_saveMusic req = new TLMethod_account_saveMusic();
                    req.id = new TLGen_InputDocument_inputDocument();
                    req.id.id = document.id;
                    req.id.access_hash = document.access_hash;
                    req.id.file_reference = document.file_reference;
                    if (savedMusicList != null) {
                        savedMusicList.add(document);
                    }
                    refreshProfileQueue();
                    ConnectionsManager.getInstance(currentAccount).sendRequest(req, null);
                    return;
                }
                final String localPath = audio.messageOwner != null ? audio.messageOwner.attachPath : null;
                final File localFile = TextUtils.isEmpty(localPath) ? null : new File(localPath);
                if (localFile == null || !localFile.isFile()) {
                    BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                            .createSimpleBulletin(R.raw.ic_mute, getString(R.string.PleaseDownload)).show();
                    return;
                }
                // Validate before scheduling the spinner: a missing file must not leave it open.
                final AlertDialog progressDialog = new AlertDialog(getContext(), AlertDialog.ALERT_TYPE_SPINNER);
                progressDialog.showDelayed(180);
                FileLoader.getInstance(currentAccount).uploadFile(localFile.getAbsolutePath(), file -> {
                    if (file == null) {
                        progressDialog.dismiss();
                        return;
                    }
                    final TLMethod_messages_uploadMedia req = new TLMethod_messages_uploadMedia();
                    req.peer = MessagesController.getInstance(currentAccount).getInputPeer(UserConfig.getInstance(currentAccount).getClientUserId());
                    req.media = new TLRPC.TL_inputMediaUploadedDocument();
                    req.media.file = file;
                    req.media.mime_type = document.mime_type;
                    req.media.attributes.addAll(document.attributes);
                    ConnectionsManager.getInstance(currentAccount).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
                        progressDialog.dismiss();
                        if (res instanceof TLRPC.TL_messageMediaDocument) {
                            final TLRPC.TL_messageMediaDocument r = (TLRPC.TL_messageMediaDocument) res;

                            final TLMethod_account_saveMusic req2 = new TLMethod_account_saveMusic();
                            req2.id = new TLGen_InputDocument_inputDocument();
                            req2.id.id = r.document.id;
                            req2.id.access_hash = r.document.access_hash;
                            req2.id.file_reference = r.document.file_reference;
                            if (savedMusicList != null) {
                                savedMusicList.add(r.document);
                            }
                            refreshProfileQueue();
                            ConnectionsManager.getInstance(currentAccount).sendRequest(req2, null);
                        }
                    }));
                });
            }, null).withoutSavedMusic().show();
        }
    }

    private void refreshProfileQueue() {
        if (savedMusicList != null && MediaController.getInstance().getMusicList() == savedMusicList) {
            ArrayList<MessageObject> playlist = MediaController.getInstance().getPlaylist();
            playlist.clear();
            playlist.addAll(savedMusicList.list);
            fullScreenPlayer.refreshQueue();
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (isDismissed() || fullScreenPlayer == null) {
            return;
        }
        if (id == NotificationCenter.messagePlayingDidStart || id == NotificationCenter.messagePlayingPlayStateChanged
                || id == NotificationCenter.messagePlayingDidReset) {
            updateTitle(id == NotificationCenter.messagePlayingDidReset && args.length > 1 && Boolean.TRUE.equals(args[1]));
        } else if (id == NotificationCenter.messagePlayingProgressDidChanged || id == NotificationCenter.messagePlayingDidSeek) {
            MessageObject message = MediaController.getInstance().getPlayingMessageObject();
            if (message != null && message.isMusic() && message.currentAccount == account && args.length > 0
                    && args[0] instanceof Integer && message.getId() == (Integer) args[0]) {
                fullScreenPlayer.updateProgress(message);
                lyricsSheetController.updateProgress(LagramMusicPlusHelper.getExactPlaybackPositionMs(message));
            }
        } else if (id == NotificationCenter.messagePlayingSpeedChanged) {
            fullScreenPlayer.updateSpeedLabel();
        } else if (id == NotificationCenter.musicDidLoad || id == NotificationCenter.moreMusicDidLoad
                || id == NotificationCenter.musicListLoaded) {
            savedMusicList = MediaController.getInstance().currentSavedMusicList;
            fullScreenPlayer.refreshQueue();
        } else if (id == NotificationCenter.fileLoaded || id == NotificationCenter.musicIdsLoaded) {
            updateTitle(false);
        }
    }

    @Override
    protected boolean canDismissWithSwipe() {
        return false;
    }

    @Override
    public void dismiss() {
        lyricsSheetController.dismiss();
        super.dismiss();
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingDidStart);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingDidSeek);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.fileLoaded);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.musicDidLoad);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.moreMusicDidLoad);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.musicIdsLoaded);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.musicListLoaded);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.messagePlayingSpeedChanged);
        if (instance == this) {
            instance = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (fullScreenPlayer == null || !fullScreenPlayer.closeQueue()) {
            super.onBackPressed();
        }
    }

    public void updateRepeatButton() {
        if (fullScreenPlayer != null) {
            fullScreenPlayer.updateRepeatIcon();
            fullScreenPlayer.refreshQueue();
        }
    }

    private void updateTitle(boolean shutdown) {
        MessageObject message = MediaController.getInstance().getPlayingMessageObject();
        if ((message == null && shutdown) || (message != null && (!message.isMusic() || message.currentAccount != currentAccount))) {
            dismiss();
            return;
        }
        if (message != null) {
            noforwards = message.messageOwner.noforwards
                    || MessagesController.getInstance(currentAccount).isPeerNoForwards(message.getDialogId());
        }
        fullScreenPlayer.syncTrackInfo(message);
        lyricsSheetController.onTrackChanged(getContext(), message, fullScreenPlayer.getAmbientColor(),
                fullScreenPlayer.getLastCoverBitmap(), resourcesProvider);
    }

    static ImageLocation getArtworkThumbImageLocation(MessageObject messageObject) {
        final TLRPC.Document document = messageObject.getDocument();
        TLRPC.PhotoSize thumb = document != null ? FileLoader.getClosestPhotoSizeWithSize(document.thumbs, 360) : null;
        if (!(thumb instanceof TLRPC.TL_photoSize) && !(thumb instanceof TLRPC.TL_photoSizeProgressive)) {
            thumb = null;
        }
        if (thumb != null) {
            return ImageLocation.getForDocument(thumb, document);
        }
        final String smallArtworkUrl = messageObject.getArtworkUrl(true);
        if (smallArtworkUrl != null) {
            return ImageLocation.getForPath(smallArtworkUrl);
        }
        return null;
    }

    private void saveToProfile(MessageObject messageObject, boolean save, Runnable done, boolean triedFileRef) {
        final TLRPC.Document document = messageObject.getDocument();
        if (document == null) {
            return;
        }
        final long documentId = document.id;
        final TLMethod_account_saveMusic req = new TLMethod_account_saveMusic();
        req.unsave = !save;
        req.id = new TLGen_InputDocument_inputDocument();
        req.id.id = documentId;
        req.id.access_hash = document.access_hash;
        req.id.file_reference = document.file_reference;
        if (req.id.file_reference == null) {
            req.id.file_reference = new byte[0];
        }
        ConnectionsManager.getInstance(currentAccount).sendRequest(req, (res, err) -> {
            if (err != null && FileRefController.isFileRefError(err.text)) {
                if (triedFileRef || messageObject.getId() < 0) {
                    AndroidUtilities.runOnUIThread(() -> {
                        BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                            .showForError(err);
                    });
                    return;
                }
                if (messageObject.getDialogId() >= 0) {
                    final int msg_id = messageObject.getId();
                    final TLMethod_messages_getMessages fileRefReq = new TLMethod_messages_getMessages();
                    fileRefReq.id.add(MessagesController.getInputMessage(msg_id));
                    ConnectionsManager.getInstance(currentAccount).sendRequest(fileRefReq, (res1, err1) -> {
                        if (res1 instanceof TLGen_messages_Messages) {
                            final TLGen_messages_Messages r = (TLGen_messages_Messages) res1;
                            TLRPC.Message message = null;
                            for (int i = 0; i < r.messages.size(); ++i) {
                                if (r.messages.get(i).id == msg_id) {
                                    message = r.messages.get(i);
                                    break;
                                }
                            }
                            if (message != null) {
                                saveToProfile(new MessageObject(currentAccount, message, false, true), save, done, true);
                            } else {
                                AndroidUtilities.runOnUIThread(() -> {
                                    BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                                        .createErrorBulletin(LocaleController.formatString(R.string.UnknownErrorCode, "CLIENT_MESSAGE_NOT_FOUND"))
                                        .show();
                                });
                            }
                        } else if (err1 != null) {
                            AndroidUtilities.runOnUIThread(() -> {
                                BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                                    .showForError(err1);
                            });
                        }
                    });
                } else {
                    final int msg_id = messageObject.getId();
                    final TLMethod_channels_getMessages fileRefReq = new TLMethod_channels_getMessages();
                    fileRefReq.channel = MessagesController.getInstance(currentAccount).getInputChannel(-messageObject.getDialogId());
                    fileRefReq.id.add(MessagesController.getInputMessage(msg_id));
                    ConnectionsManager.getInstance(currentAccount).sendRequest(fileRefReq, (res1, err1) -> {
                        if (res1 instanceof TLGen_messages_Messages) {
                            final TLGen_messages_Messages r = (TLGen_messages_Messages) res1;
                            TLRPC.Message message = null;
                            for (int i = 0; i < r.messages.size(); ++i) {
                                if (r.messages.get(i).id == msg_id) {
                                    message = r.messages.get(i);
                                    break;
                                }
                            }
                            if (message != null) {
                                saveToProfile(new MessageObject(currentAccount, message, false, true), save, done, true);
                            } else {
                                AndroidUtilities.runOnUIThread(() -> {
                                    BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                                        .createErrorBulletin(LocaleController.formatString(R.string.UnknownErrorCode, "CLIENT_MESSAGE_NOT_FOUND"))
                                        .show();
                                });
                            }
                        } else if (err1 != null) {
                            AndroidUtilities.runOnUIThread(() -> {
                                BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                                    .showForError(err1);
                            });
                        }
                    });
                }
                return;
            } else if (err != null) {
                AndroidUtilities.runOnUIThread(() -> {
                    BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                        .showForError(err);
                });
            }

            AndroidUtilities.runOnUIThread(() -> {
                MessagesController.getInstance(currentAccount)
                    .getSavedMusicIds()
                    .update(documentId, save);
                final long selfId = UserConfig.getInstance(currentAccount).getClientUserId();
                final TLGen_UserFull userInfo = MessagesController.getInstance(currentAccount).getUserFull(selfId);
                if (userInfo != null) {
                    if (save) {
                        userInfo.flags2 |= TLObject.FLAG_21;
                        userInfo.saved_music = document;
                    } else if (userInfo.saved_music != null && userInfo.saved_music.id == documentId) {
                        userInfo.flags2 &=~ TLObject.FLAG_21;
                        userInfo.saved_music = null;
                    }
                    MessagesStorage.getInstance(currentAccount).updateUserInfo(userInfo, true);
                    NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.profileMusicUpdated, selfId);
                }
                if (done != null) {
                    done.run();
                }
            });
        });
    }

    private CastMediaRouteButton getCastButton() {
        if (!castInitialized) {
            castInitialized = true;
            try {
                CastMediaRouteButton button = new CastMediaRouteButton(getContext()) {
                    @Override
                    public void stateUpdated(boolean connected) {
                        updateColors();
                    }
                };
                button.setRouteSelector(CastContext.getSharedInstance(getContext()).getMergedSelector());
                button.setVisibility(View.INVISIBLE);
                castItemButton = button;
            } catch (Exception | LinkageError e) {
                FileLog.e(e);
            }
        }
        return castItemButton;
    }

    private void showMenuOptions(View v) {
        final MessageObject messageObject = MediaController.getInstance().getPlayingMessageObject();
        if (messageObject == null) {
            return;
        }

        final ItemOptions o = ItemOptions.makeOptions(getContainer(), resourcesProvider, v, true);
        ItemOptions o2 = buildSaveOptions(o, messageObject);
        if (!isMyList()) {
            o.addIf(!noforwards, R.drawable.msg_stories_save, getString(R.string.AudioSaveTo), () -> o.openSwipeback(o2));
            if (!noforwards && o.getLast() != null)
                o.getLast().setRightIcon(R.drawable.msg_arrowright);
            o.addGap();
        }

        o.addIf(!noforwards, R.drawable.msg_forward, getString(R.string.Forward), () -> {
            o.dismiss();
            onSubItemClick(1);
        });
        o.addIf(!noforwards, R.drawable.msg_shareout, getString(R.string.ShareFile), () -> {
            o.dismiss();
            onSubItemClick(2);
        });
        o.addIf(messageObject.getId() > 0, R.drawable.msg_message, getString(R.string.ShowInChat), () -> {
            o.dismiss();
            onSubItemClick(4);
        });
        if (getCastButton() != null) {
            castItem = o.add();
            castItem.setTextAndIcon(getString(R.string.VideoPlayerChromecast), R.drawable.menu_video_chromecast);
            castItem.setOnClickListener(v2 -> {
                o.dismiss();
                onSubItemClick(6);
            });
            AndroidUtilities.removeFromParent(castItemButton);
            castItem.addView(castItemButton, 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            updateColors();
        }
        if (isMyList()) {
            o.add(R.drawable.msg_add, getString(R.string.MessageAddMusic), () -> {
                o.dismiss();
                onSubItemClick(8);
            });
        }
        String sleepLabel = LagramMusicPlusHelper.isSleepTimerActive()
                ? "Temporizador (" + LagramMusicPlusHelper.getSleepTimerSubtitle() + ")"
                : "Temporizador de apagado";
        o.add(R.drawable.msg_recent, sleepLabel, () -> {
            o.dismiss();
            showSleepTimerDialog();
        });
        o.addIf(isMyList(), R.drawable.msg_delete, getString(R.string.ProfilePlaylistRemoveFromProfile), true, () -> {
            o.dismiss();
            onSubItemClick(7);
        });
        o.show();
    }

    private void showSleepTimerDialog() {
        if (getContext() == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext(), resourcesProvider);
        builder.setTitle("Temporizador de apagado");
        final String[] labels = LagramMusicPlusHelper.isSleepTimerActive()
                ? new String[]{"15 minutos", "30 minutos", "45 minutos", "60 minutos", "Desactivar temporizador"}
                : new String[]{"15 minutos", "30 minutos", "45 minutos", "60 minutos"};
        final int[] mins = new int[]{15, 30, 45, 60, 0};
        builder.setItems(labels, (dialog, which) -> {
            int chosen = mins[which];
            LagramMusicPlusHelper.scheduleSleepTimer(chosen);
            if (fullScreenPlayer != null) {
                fullScreenPlayer.updateTimerLabel();
            }
            String msg = chosen > 0 ? ("Temporizador activado: " + chosen + " min") : "Temporizador desactivado";
            BulletinFactory.of((FrameLayout) containerView, resourcesProvider).createSimpleBulletin(R.raw.ic_mute, msg).show();
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.show();
    }

    private ItemOptions buildSaveOptions(ItemOptions o, MessageObject messageObject) {
        final MessagesController.SavedMusicIds musicIds = MessagesController.getInstance(currentAccount).getSavedMusicIds();
        final TLRPC.Document document = messageObject.getDocument();
        final long documentId = document != null ? document.id : 0;

        final ItemOptions o2 = o.makeSwipeback();
        o2.add(R.drawable.ic_ab_back, getString(R.string.Back), o::closeSwipeback);
        o2.addGap();
        o2.addIf(!musicIds.ids.contains(documentId), R.drawable.left_status_profile, getString(R.string.AudioSaveToMyProfile), () -> {
            saveToProfile(messageObject, true, () -> {
                BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                        .createSimpleBulletin(R.raw.saved_messages, getString(R.string.AudioSaveToMyProfileSaved))
                        .show();
                o.dismiss();
            }, false);
        });
        o2.add(R.drawable.msg_saved, getString(R.string.AudioSaveToSavedMessages), () -> {
            forward(messageObject, UserConfig.getInstance(currentAccount).getClientUserId());
            o.dismiss();

            BulletinFactory.of((FrameLayout) containerView, resourcesProvider)
                    .createSimpleBulletin(R.raw.saved_messages, getString(R.string.AudioSaveToSavedMessagesSaved))
                    .show();
        });
        o2.add(R.drawable.menu_download_round, getString(R.string.AudioSaveToMusicFolder), () -> {
            saveToMusic(messageObject);
            o.dismiss();
        });
        o2.addGap();
        o2.addText(getString(R.string.AudioSaveToInfo), 12, dp(200));
        return o2;
    }

    private void saveToMusic(MessageObject messageObject) {
        if (Build.VERSION.SDK_INT >= 23 && (Build.VERSION.SDK_INT <= 28 || BuildVars.NO_SCOPED_STORAGE) && parentActivity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            parentActivity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
            return;
        }
        String fileName = FileLoader.getDocumentFileName(messageObject.getDocument());
        if (TextUtils.isEmpty(fileName)) {
            fileName = messageObject.getFileName();
        }
        String path = messageObject.messageOwner.attachPath;
        if (path != null && path.length() > 0) {
            File temp = new File(path);
            if (!temp.exists()) {
                path = null;
            }
        }
        if (path == null || path.length() == 0) {
            path = FileLoader.getInstance(currentAccount).getPathToMessage(messageObject.messageOwner).toString();
        }
        MediaController.saveFile(path, parentActivity, 3, fileName, messageObject.getDocument() != null ? messageObject.getDocument().mime_type : "", uri -> BulletinFactory.of((FrameLayout) containerView, resourcesProvider).createDownloadBulletin(BulletinFactory.FileType.AUDIO).show());
    }

    private void share(MessageObject messageObject) {
        try {
            File f = null;
            boolean isVideo = false;

            if (!TextUtils.isEmpty(messageObject.messageOwner.attachPath)) {
                f = new File(messageObject.messageOwner.attachPath);
                if (!f.exists()) {
                    f = null;
                }
            }
            if (f == null) {
                f = FileLoader.getInstance(currentAccount).getPathToMessage(messageObject.messageOwner);
            }

            if (f.exists()) {
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType(messageObject.getMimeType());
                if (Build.VERSION.SDK_INT >= 24) {
                    try {
                        intent.putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(ApplicationLoader.applicationContext, ApplicationLoader.getApplicationId() + ".provider", f));
                        intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (Exception ignore) {
                        intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f));
                    }
                } else {
                    intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f));
                }

                parentActivity.startActivityForResult(Intent.createChooser(intent, LocaleController.getString(R.string.ShareFile)), 500);
            } else {
                AlertDialog.Builder builder = new AlertDialog.Builder(parentActivity);
                builder.setTitle(LocaleController.getString(R.string.AppName));
                builder.setPositiveButton(LocaleController.getString(R.string.OK), null);
                builder.setMessage(LocaleController.getString(R.string.PleaseDownload));
                builder.show();
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    @Override
    public void show() {
        openingFailure = null;
        try {
            super.show();
            if (isShowing()) {
                instance = this;
                updateTitle(false);
            }
        } catch (RuntimeException | LinkageError error) {
            openingFailure = error;
            throw error;
        }
    }

    private void forward(MessageObject messageObject, long dialogId) {
        if (UserConfig.selectedAccount != currentAccount) {
            parentActivity.switchToAccount(currentAccount, true);
        }
        final ArrayList<MessageObject> fmessages;
        final TLRPC.TL_document document;
        if (messageObject.getId() < 0) {
            fmessages = null;
            if (!(messageObject.getDocument() instanceof TLRPC.TL_document)) {
                return;
            }
            document = (TLRPC.TL_document) messageObject.getDocument();
        } else {
            fmessages = new ArrayList<>();
            fmessages.add(messageObject);
            document = null;
        }
        if (fmessages != null) {
            SendMessagesHelper.getInstance(currentAccount).sendMessage(fmessages, dialogId, false, false, true, 0, 0);
        } else {
            SendMessagesHelper.getInstance(currentAccount).sendMessage(SendMessagesHelper.SendMessageParams.of(document, null, messageObject.messageOwner.attachPath, dialogId, null, null, null, null, null, null, true, 0, 0, 0, savedMusicList, null, false, false));
        }
        final BaseFragment lastFragment = LaunchActivity.getLastFragment();
        if (lastFragment != null) {
            BulletinFactory.of(lastFragment)
                .createSimpleBulletin(
                    R.raw.forward,
                    dialogId == UserConfig.getInstance(currentAccount).getClientUserId() ?
                        LocaleController.getString(R.string.FwdMessageToSavedMessages) :
                    dialogId > 0 ?
                        LocaleController.formatString(R.string.FwdMessageToUser, DialogObject.getShortName(dialogId)) :
                        LocaleController.formatString(R.string.FwdMessageToGroup, DialogObject.getShortName(dialogId))
                )
                .show();
        }
    }

    private void forward(MessageObject messageObject) {
        if (UserConfig.selectedAccount != currentAccount) {
            parentActivity.switchToAccount(currentAccount, true);
        }
        Bundle args = new Bundle();
        args.putBoolean("onlySelect", true);
        args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_FORWARD);
        args.putBoolean("canSelectTopics", true);
        DialogsActivity fragment = new DialogsActivity(args);
        final ArrayList<MessageObject> fmessages;
        final TLRPC.TL_document document;
        if (messageObject.getId() < 0) {
            fmessages = null;
            if (!(messageObject.getDocument() instanceof TLRPC.TL_document)) {
                return;
            }
            document = (TLRPC.TL_document) messageObject.getDocument();
        } else {
            fmessages = new ArrayList<>();
            fmessages.add(messageObject);
            document = null;
        }
        fragment.setDelegate((fragment1, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topicsFragment) -> {
            if (dids.size() > 1 || dids.get(0).dialogId == UserConfig.getInstance(currentAccount).getClientUserId() || message != null || fmessages == null) {
                for (int a = 0; a < dids.size(); a++) {
                    long did = dids.get(a).dialogId;
                    if (message != null) {
                        SendMessagesHelper.getInstance(currentAccount).sendMessage(SendMessagesHelper.SendMessageParams.of(message.toString(), did, null, null, null, true, null, null, null, true, 0, 0, null, false));
                    }
                    if (fmessages != null) {
                        SendMessagesHelper.getInstance(currentAccount).sendMessage(fmessages, did, false, false, true, 0, 0);
                    } else {
                        SendMessagesHelper.getInstance(currentAccount).sendMessage(SendMessagesHelper.SendMessageParams.of(document, null, messageObject.messageOwner.attachPath, did, null, null, null, null, null, null, notify, scheduleDate, 0, 0, savedMusicList, null, false, false));
                    }
                }
                fragment1.finishFragment();
                final BaseFragment lastFragment = LaunchActivity.getLastFragment();
                if (lastFragment != null) {
                    BulletinFactory.of(lastFragment)
                        .createSimpleBulletin(
                            R.raw.forward,
                            dids.size() == 1 && dids.get(0).dialogId == UserConfig.getInstance(currentAccount).getClientUserId() ?
                                LocaleController.getString(R.string.FwdMessageToSavedMessages) :
                            dids.size() == 1 && dids.get(0).dialogId > 0 ?
                                LocaleController.formatString(R.string.FwdMessageToUser, DialogObject.getShortName(dids.get(0).dialogId)) :
                            dids.size() == 1 && dids.get(0).dialogId < 0 ?
                                LocaleController.formatString(R.string.FwdMessageToGroup, DialogObject.getShortName(dids.get(0).dialogId)) :
                            LocaleController.formatPluralStringComma("FwdMessageToManyChats", dids.size())
                        )
                        .show();
                }
            } else {
                MessagesStorage.TopicKey topicKey = dids.get(0);
                long did = topicKey.dialogId;
                Bundle args1 = new Bundle();
                args1.putBoolean("scrollToTopOnResume", true);
                if (DialogObject.isEncryptedDialog(did)) {
                    args1.putInt("enc_id", DialogObject.getEncryptedChatId(did));
                } else if (DialogObject.isUserDialog(did)) {
                    args1.putLong("user_id", did);
                } else {
                    args1.putLong("chat_id", -did);
                }
                ChatActivity chatActivity = new ChatActivity(args1);
                if (topicKey.topicId != 0) {
                    ForumUtilities.applyTopic(chatActivity, topicKey);
                }
                if (parentActivity.presentFragment(chatActivity, true, false)) {
                    chatActivity.showFieldPanelForForward(true, fmessages);
                    if (topicKey.topicId != 0) {
                        fragment1.removeSelfFromStack();
                    }
                } else {
                    fragment1.finishFragment();
                }
            }
            return true;
        });
        parentActivity.presentFragment(fragment);
        dismiss();
    }

    public abstract static class ClippingTextViewSwitcher extends FrameLayout {

        private final TextView[] textViews = new TextView[2];
        private final float[] clipProgress = new float[]{0f, 0.75f};
        private final int gradientSize = dp(24);

        private final Matrix gradientMatrix;
        private final Paint gradientPaint;
        private final Paint erasePaint;

        private int activeIndex;
        private AnimatorSet animatorSet;
        private LinearGradient gradientShader;
        private int stableOffest = -1;
        private final RectF rectF = new RectF();
        private int rightPadding;

        public ClippingTextViewSwitcher(@NonNull Context context) {
            super(context);
            for (int i = 0; i < 2; i++) {
                textViews[i] = createTextView();
                if (i == 1) {
                    textViews[i].setAlpha(0f);
                    textViews[i].setVisibility(GONE);
                }
                addView(textViews[i], LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT));
            }
            gradientMatrix = new Matrix();
            gradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            gradientPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            erasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            erasePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            gradientShader = new LinearGradient(gradientSize, 0, 0, 0, 0, 0xFF000000, Shader.TileMode.CLAMP);
            gradientPaint.setShader(gradientShader);
        }

        private boolean isCenter;

        public void setIsCenter() {
            isCenter = true;
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (isCenter) {
                for (int a = 0; a < textViews.length; a++) {
                    View v = textViews[a];
                    if (v == null) continue;
                    if (v.getMeasuredWidth() < getMeasuredWidth()) {
                        int l = (getMeasuredWidth() - v.getMeasuredWidth()) / 2;
                        v.layout(l, 0, l + v.getMeasuredWidth(), v.getMeasuredHeight());
                    }
                }
            }
        }

        @Override
        protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
            final int index = child == textViews[0] ? 0 : 1;
            final boolean result;
            boolean hasStableRect = false;

            if (isCenter) {
                stableOffest = -1;
            }

            if (stableOffest > 0) {
                for (TextView tv : textViews) {
                    if (tv instanceof MarqueeTextView && ((MarqueeTextView) tv).isNeedMarquee()) {
                        stableOffest = -1;
                        break;
                    }
                }
            }

            if (stableOffest > 0 && textViews[activeIndex].getAlpha() != 1f && textViews[activeIndex].getLayout() != null) {
                float x1 = textViews[activeIndex].getLayout().getPrimaryHorizontal(0);
                float x2 = textViews[activeIndex].getLayout().getPrimaryHorizontal(stableOffest);
                hasStableRect = true;
                if (x1 == x2) {
                    hasStableRect = false;
                } else if (x2 > x1) {
                    rectF.set(x1, 0, x2, getMeasuredHeight());
                } else {
                    rectF.set(x2, 0, x1, getMeasuredHeight());
                }

                if (hasStableRect && index == activeIndex) {
                    canvas.save();
                    canvas.clipRect(rectF);
                    textViews[0].draw(canvas);
                    canvas.restore();
                }
            }
            if (clipProgress[index] > 0f || hasStableRect) {
                final int width = Math.min(child.getWidth(), getWidth()); // - rightPadding;
                final int height = Math.min(child.getHeight(), getHeight());
                final int saveCount = canvas.saveLayer(0, 0, width, height, null, Canvas.ALL_SAVE_FLAG);
                result = super.drawChild(canvas, child, drawingTime);
                final float gradientStart = width * (1f - clipProgress[index]);
                final float gradientEnd = gradientStart + gradientSize;
                gradientMatrix.setTranslate(gradientStart, 0);
                gradientShader.setLocalMatrix(gradientMatrix);
                canvas.drawRect(gradientStart, 0, gradientEnd, height, gradientPaint);
                if (width > gradientEnd) {
                    canvas.drawRect(gradientEnd, 0, width, height, erasePaint);
                }
                if (hasStableRect) {
                    canvas.drawRect(rectF, erasePaint);
                }
                canvas.restoreToCount(saveCount);
            } else {
                result = super.drawChild(canvas, child, drawingTime);
            }
            return result;
        }

        public void setText(CharSequence text) {
            setText(text, true);
        }

        public void setText(CharSequence text, boolean animated) {
            final CharSequence currentText = textViews[activeIndex].getText();

            if (TextUtils.isEmpty(currentText) || !animated) {
                textViews[activeIndex].setText(text);
                return;
            } else if (TextUtils.equals(text, currentText)) {
                return;
            }

            stableOffest = 0;
            int n = Math.min(text.length(), currentText.length());
            for (int i = 0; i < n; i++) {
                if (text.charAt(i) != currentText.charAt(i)) {
                    break;
                }
                stableOffest++;
            }
            if (stableOffest <= 3) {
                stableOffest = -1;
            }

            final int index = activeIndex == 0 ? 1 : 0;
            final int prevIndex = activeIndex;
            activeIndex = index;

            if (animatorSet != null) {
                animatorSet.cancel();
            }
            animatorSet = new AnimatorSet();
            animatorSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    textViews[prevIndex].setVisibility(GONE);
                }
            });

            textViews[index].setText(text);
            textViews[index].bringToFront();
            textViews[index].setVisibility(VISIBLE);

            final int duration = 300;

            final ValueAnimator collapseAnimator = ValueAnimator.ofFloat(clipProgress[prevIndex], 0.75f);
            collapseAnimator.setDuration(duration / 3 * 2); // 0.66
            collapseAnimator.addUpdateListener(a -> {
                clipProgress[prevIndex] = (float) a.getAnimatedValue();
                invalidate();
            });

            final ValueAnimator expandAnimator = ValueAnimator.ofFloat(clipProgress[index], 0f);
            expandAnimator.setStartDelay(duration / 3); // 0.33
            expandAnimator.setDuration(duration / 3 * 2); // 0.66
            expandAnimator.addUpdateListener(a -> {
                clipProgress[index] = (float) a.getAnimatedValue();
                invalidate();
            });

            final ObjectAnimator fadeOutAnimator = ObjectAnimator.ofFloat(textViews[prevIndex], View.ALPHA, 0f);
            fadeOutAnimator.setStartDelay(duration / 4); // 0.25
            fadeOutAnimator.setDuration(duration / 2); // 0.5

            final ObjectAnimator fadeInAnimator = ObjectAnimator.ofFloat(textViews[index], View.ALPHA, 1f);
            fadeInAnimator.setStartDelay(duration / 4); // 0.25
            fadeInAnimator.setDuration(duration / 2); // 0.5

            animatorSet.playTogether(collapseAnimator, expandAnimator, fadeOutAnimator, fadeInAnimator);
            animatorSet.start();
        }

        public TextView getTextView() {
            return textViews[activeIndex];
        }

        public TextView getNextTextView() {
            return textViews[activeIndex == 0 ? 1 : 0];
        }

        public int getCustomPaddingRight() {
            return rightPadding;
        }

        public void setCustomPaddingRight(int padding) {
            rightPadding = padding;
            for (TextView tv : textViews) {
                if (tv instanceof MarqueeTextView) {
                    ((MarqueeTextView) tv).setCustomPaddingRight(padding);
                }
            }
            invalidate();
        }

        protected abstract TextView createTextView();
    }

    @Override
    protected boolean isTouchOutside(float x, float y) {
        if (topBulletinContainer != null && topBulletinContainer.getChildCount() > 0) {
            View bulletinLayout = topBulletinContainer.getChildAt(0);
            if (
                    y >= topBulletinContainer.getY() + bulletinLayout.getY() &&
                            y <= topBulletinContainer.getY() + bulletinLayout.getY() + bulletinLayout.getHeight() &&
                            x >= topBulletinContainer.getX() + bulletinLayout.getX() &&
                            x <= topBulletinContainer.getX() + bulletinLayout.getX() + bulletinLayout.getWidth()
            )
                return false;
        }
        return y < containerView.getTop() || y > containerView.getBottom()
                || x < containerView.getLeft() || x > containerView.getRight();
    }

    @Override
    public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        if (fullScreenPlayer != null) {
            fullScreenPlayer.applyLiquidGlassTheme(fullScreenPlayer.getAmbientColor());
        }
        updateColors();
    }

    /** theme editor: colors this page shows (former ThemeDescription keys) */
    @Override
    public void addThemeColorKeys(HashSet<Integer> keys) {
        super.addThemeColorKeys(keys);
        keys.add(Theme.key_divider);
        keys.add(Theme.key_player_background);
        keys.add(Theme.key_player_progress);
        keys.add(Theme.key_player_progressCachedBackground);
        keys.add(Theme.key_chat_inAudioProgress);
        keys.add(Theme.key_chat_inAudioSelectedProgress);
        keys.add(Theme.key_windowBackgroundWhiteGrayText2);
        keys.add(Theme.key_chat_inMediaIconSelected);
        keys.add(Theme.key_chat_inMediaIcon);
        keys.add(Theme.key_chat_inLoaderSelected);
        keys.add(Theme.key_chat_outLoader);
        keys.add(Theme.key_chat_inLoader);
    }
}