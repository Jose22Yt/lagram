package org.telegram.ui.Components.music;

import android.app.Activity;
import org.telegram.ui.ActionBar.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.core.graphics.ColorUtils;

import com.google.android.gms.cast.framework.CastContext;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.messenger.chromecast.ChromecastController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CastMediaRouteButton;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ShareAlert;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.blur3.drawable.PearlV4;
import org.telegram.ui.Components.music.MargyMusicModels.PlaybackHost;
import org.telegram.ui.Components.music.MargyMusicModels.Playlist;
import org.telegram.ui.Components.music.MargyMusicModels.Track;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Puente compartido entre `MediaController` de Telegram/Lagram, `MargyExternalPlayer`
 * (SoundCloud / YouTube Music / catálogo online) y el reproductor completo (`MargyFullPlayerDialog`).
 */
public final class MargyPlayerLauncher {

    public interface MessageResolver {
        MessageObject resolve(Track track);
    }

    private static MargyLyricsEngine sharedLyricsEngine;
    private static WeakReference<MargyFullPlayerDialog> activeDialogRef;
    private static volatile String currentQueueSourceLabel;

    private MargyPlayerLauncher() {}

    public static synchronized MargyLyricsEngine getLyricsEngine(Context context) {
        if (sharedLyricsEngine == null) {
            Context appCtx = ApplicationLoader.applicationContext != null
                    ? ApplicationLoader.applicationContext
                    : context.getApplicationContext();
            sharedLyricsEngine = new MargyLyricsEngine(appCtx);
        }
        return sharedLyricsEngine;
    }

    public static String getQueueSourceLabel() {
        return currentQueueSourceLabel;
    }

    public static void setQueueSourceLabel(String label) {
        currentQueueSourceLabel = label;
    }

    public static Track trackFromMessageObject(MessageObject mo) {
        if (mo == null) return null;
        String title = mo.getMusicTitle();
        String author = mo.getMusicAuthor();
        String safeTitle = (title != null && !title.isEmpty()) ? title : LocaleController.getString(R.string.AudioUnknownTitle);
        String safeAuthor = (author != null && !author.isEmpty()) ? author : LocaleController.getString(R.string.AudioUnknownArtist);
        int durationSec = (int) Math.max(0, Math.round(mo.getDuration()));

        Track t = Track.fromTelegram(mo.currentAccount, mo.getDialogId(), mo.getId(), safeTitle, safeAuthor, durationSec);
        if (mo.messageOwner != null) {
            SerializedData data = null;
            try {
                data = new SerializedData(mo.messageOwner.getObjectSize());
                mo.messageOwner.serializeToStream(data);
                t.messageBase64 = Base64.encodeToString(data.toByteArray(), Base64.NO_WRAP);
            } catch (Throwable ignored) {
            } finally {
                if (data != null) data.cleanup();
            }
        }
        return t;
    }

    public static MessageObject messageObjectFromTrack(Track track) {
        if (track == null || track.isExternal() || track.messageBase64 == null || track.messageBase64.isEmpty()) {
            return null;
        }
        SerializedData data = null;
        try {
            byte[] bytes = Base64.decode(track.messageBase64, Base64.DEFAULT);
            if (bytes == null || bytes.length < 4) return null;
            data = new SerializedData(bytes);
            int constructor = data.readInt32(false);
            TLRPC.Message msg = TLRPC.Message.TLdeserialize(data, constructor, false);
            if (msg != null) {
                return new MessageObject(track.account, msg, false, true);
            }
        } catch (Throwable ignored) {
        } finally {
            if (data != null) data.cleanup();
        }
        return null;
    }

    public static Bitmap resolveCurrentCoverBitmap() {
        if (MargyExternalPlayer.get().isActive()) {
            Bitmap extCover = MargyExternalPlayer.get().getCurrentCoverBitmap();
            if (extCover != null && !extCover.isRecycled()) {
                return extCover;
            }
        }
        try {
            AudioInfo info = MediaController.getInstance().getAudioInfo();
            if (info != null) {
                Bitmap cover = info.getCover();
                if (cover != null && !cover.isRecycled()) {
                    return cover;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static PlaybackHost createPlaybackHost(final Context context, final BaseFragment hostFragment, final MessageResolver resolver) {
        return new PlaybackHost() {
            @Override
            public void playQueue(List<Track> tracks, int startIndex) {
                playQueue(tracks, startIndex, null);
            }

            @Override
            public void playQueue(List<Track> tracks, int startIndex, String sourceLabel) {
                if (tracks == null || tracks.isEmpty()) return;
                if (!TextUtils.isEmpty(sourceLabel)) {
                    currentQueueSourceLabel = sourceLabel;
                }
                int safeStart = Math.max(0, Math.min(startIndex, tracks.size() - 1));
                Track target = tracks.get(safeStart);

                if (target != null && target.isExternal()) {
                    ArrayList<Track> extOnly = new ArrayList<>();
                    int extStart = 0;
                    for (int i = 0; i < tracks.size(); i++) {
                        Track t = tracks.get(i);
                        if (t != null && t.isExternal()) {
                            if (i == safeStart) extStart = extOnly.size();
                            extOnly.add(t);
                        }
                    }
                    if (!extOnly.isEmpty()) {
                        MargyExternalPlayer.get().playQueue(context, extOnly, extStart);
                        return;
                    }
                }

                // Pista de Telegram: detener reproductor externo si estaba activo
                if (MargyExternalPlayer.get().isActive()) {
                    MargyExternalPlayer.get().stopAndDeactivate();
                }

                ArrayList<MessageObject> list = new ArrayList<>();
                int playIdx = -1;
                for (int i = 0; i < tracks.size(); i++) {
                    Track tr = tracks.get(i);
                    if (tr == null || tr.isExternal()) continue;
                    MessageObject mo = resolver != null ? resolver.resolve(tr) : null;
                    if (mo == null) {
                        mo = messageObjectFromTrack(tr);
                    }
                    if (mo != null) {
                        if (i == safeStart) playIdx = list.size();
                        list.add(mo);
                    }
                }
                if (!list.isEmpty()) {
                    if (playIdx < 0 || playIdx >= list.size()) playIdx = 0;
                    MessageObject startMo = list.get(playIdx);
                    Track startTrack = trackFromMessageObject(startMo);
                    if (startTrack != null && context != null) {
                        MargyMusicStore.get(context).pushRecent(startTrack);
                    }
                    MediaController.getInstance().setPlaylist(list, startMo, 0, true, null);
                }
            }

            @Override
            public void stopPlayback() {
                MargyExternalPlayer.get().stopAndDeactivate();
                try {
                    MediaController.getInstance().cleanupPlayer(true, true);
                } catch (Throwable ignored) {
                }
            }

            @Override
            public void togglePlayPause() {
                if (MargyExternalPlayer.get().isActive()) {
                    MargyExternalPlayer.get().togglePlayPause();
                    return;
                }
                MediaController mc = MediaController.getInstance();
                MessageObject cur = mc.getPlayingMessageObject();
                if (cur == null) return;
                if (mc.isMessagePaused()) {
                    mc.playMessage(cur);
                } else {
                    mc.pauseMessage(cur);
                }
            }

            @Override
            public void next() {
                if (MargyExternalPlayer.get().isActive()) {
                    MargyExternalPlayer.get().next();
                    return;
                }
                MediaController.getInstance().playNextMessage();
            }

            @Override
            public void previous() {
                if (MargyExternalPlayer.get().isActive()) {
                    MargyExternalPlayer.get().previous();
                    return;
                }
                MediaController.getInstance().playPreviousMessage();
            }

            @Override
            public void seekTo(float progress01) {
                if (MargyExternalPlayer.get().isActive()) {
                    MargyExternalPlayer.get().seekTo(progress01);
                    return;
                }
                MessageObject cur = MediaController.getInstance().getPlayingMessageObject();
                if (cur != null) {
                    MediaController.getInstance().seekToProgress(cur, Math.max(0f, Math.min(1f, progress01)));
                }
            }

            @Override
            public boolean isPlaying() {
                if (MargyExternalPlayer.get().isActive()) {
                    return MargyExternalPlayer.get().isPlaying();
                }
                MediaController mc = MediaController.getInstance();
                return mc.getPlayingMessageObject() != null && !mc.isMessagePaused();
            }

            @Override
            public float getProgress() {
                if (MargyExternalPlayer.get().isActive()) {
                    return MargyExternalPlayer.get().getProgress();
                }
                MessageObject cur = MediaController.getInstance().getPlayingMessageObject();
                return cur != null ? Math.max(0f, Math.min(1f, cur.audioProgress)) : 0f;
            }

            @Override
            public long getDurationMs() {
                if (MargyExternalPlayer.get().isActive()) {
                    return MargyExternalPlayer.get().getDurationMs();
                }
                MessageObject cur = MediaController.getInstance().getPlayingMessageObject();
                return cur != null ? Math.max(0L, Math.round(cur.getDuration() * 1000.0)) : 0L;
            }

            @Override
            public Track getCurrentTrack() {
                if (MargyExternalPlayer.get().isActive()) {
                    return MargyExternalPlayer.get().getCurrentTrack();
                }
                MessageObject cur = MediaController.getInstance().getPlayingMessageObject();
                return trackFromMessageObject(cur);
            }

            @Override
            public List<Track> getQueue() {
                if (MargyExternalPlayer.get().isActive()) {
                    return MargyExternalPlayer.get().getQueue();
                }
                List<MessageObject> activeQueue = MediaController.getInstance().getActiveMusicQueue();
                if (activeQueue == null || activeQueue.isEmpty()) {
                    MessageObject cur = MediaController.getInstance().getPlayingMessageObject();
                    if (cur != null) {
                        Track t = trackFromMessageObject(cur);
                        return t != null ? Collections.singletonList(t) : Collections.<Track>emptyList();
                    }
                    return Collections.emptyList();
                }
                ArrayList<Track> out = new ArrayList<>(activeQueue.size());
                for (int i = 0; i < activeQueue.size(); i++) {
                    Track t = trackFromMessageObject(activeQueue.get(i));
                    if (t != null) out.add(t);
                }
                return out;
            }

            @Override
            public int getCurrentQueueIndex() {
                if (MargyExternalPlayer.get().isActive()) {
                    return MargyExternalPlayer.get().getCurrentIndex();
                }
                MessageObject cur = MediaController.getInstance().getPlayingMessageObject();
                List<MessageObject> activeQueue = MediaController.getInstance().getActiveMusicQueue();
                if (cur == null || activeQueue == null) return -1;
                for (int i = 0; i < activeQueue.size(); i++) {
                    MessageObject item = activeQueue.get(i);
                    if (item != null && item.getId() == cur.getId() && item.getDialogId() == cur.getDialogId()) {
                        return i;
                    }
                }
                return -1;
            }

            @Override
            public void playQueueIndex(int index) {
                if (MargyExternalPlayer.get().isActive()) {
                    MargyExternalPlayer.get().playIndex(context, index);
                    return;
                }
                List<MessageObject> activeQueue = MediaController.getInstance().getActiveMusicQueue();
                if (activeQueue != null && index >= 0 && index < activeQueue.size()) {
                    MessageObject target = activeQueue.get(index);
                    if (target != null) {
                        MediaController.getInstance().playMusicQueueItem(target);
                    }
                }
            }

            @Override
            public String getQueueSourceLabel() {
                return currentQueueSourceLabel;
            }

            @Override
            public boolean isShuffleEnabled() {
                return SharedConfig.shuffleMusic;
            }

            @Override
            public void toggleShuffle() {
                int nextOrder = SharedConfig.shuffleMusic ? 0 : 2;
                MediaController.getInstance().setPlaybackOrderType(nextOrder);
            }

            @Override
            public int getRepeatMode() {
                return SharedConfig.repeatMode;
            }

            @Override
            public void cycleRepeatMode() {
                int next = (SharedConfig.repeatMode + 1) % 3;
                SharedConfig.setRepeatMode(next);
            }

            @Override
            public MessageObject resolveMessageObject(Track track) {
                if (track == null || track.isExternal()) return null;
                if (resolver != null) {
                    MessageObject mo = resolver.resolve(track);
                    if (mo != null) return mo;
                }
                MessageObject cur = MediaController.getInstance().getPlayingMessageObject();
                if (cur != null && cur.getDialogId() == track.dialogId && cur.getId() == track.messageId) {
                    return cur;
                }
                List<MessageObject> q = MediaController.getInstance().getActiveMusicQueue();
                if (q != null) {
                    for (int i = 0; i < q.size(); i++) {
                        MessageObject item = q.get(i);
                        if (item != null && item.getDialogId() == track.dialogId && item.getId() == track.messageId) {
                            return item;
                        }
                    }
                }
                return messageObjectFromTrack(track);
            }

            @Override
            public void openInChat(Track track) {
                if (track == null || track.dialogId == 0 || track.messageId == 0) return;
                MargyPlayerLauncher.openInChat(context, hostFragment, track.dialogId, track.messageId);
            }

            @Override
            public void onTrackMoreMenu(Track track, View anchor) {
                if (track == null || !AndroidUtilities.isSafeToShow(context)) return;
                showTrackOptionsDialog(context, hostFragment, track);
            }
        };
    }

    // ---- 9 Acciones reales del menú overflow (paridad con AudioPlayerAlert + Margy Gram) ----

    public static void actionForward(Context context, BaseFragment hostFragment, Track track, MessageObject mo) {
        if (!AndroidUtilities.isSafeToShow(context)) return;
        if (mo != null) {
            try {
                ShareAlert alert = ShareAlert.createShareAlert(context, mo, null, false, null, false);
                if (alert != null) {
                    if (hostFragment != null && !hostFragment.isFinished) {
                        hostFragment.showDialog(alert);
                    } else {
                        alert.show();
                    }
                    return;
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
        actionShare(context, track, mo);
    }

    public static void actionAddToProfile(final Context context, final MessageObject mo) {
        if (mo == null) return;
        final TLRPC.Document doc = mo.getDocument();
        if (doc == null || doc.id == 0) return;
        final int account = mo.currentAccount;
        try {
            TLRPC.TL_account_saveMusic req = new TLRPC.TL_account_saveMusic();
            req.unsave = false;
            req.id = new TLRPC.TL_inputDocument();
            req.id.id = doc.id;
            req.id.access_hash = doc.access_hash;
            req.id.file_reference = doc.file_reference != null ? doc.file_reference : new byte[0];
            ConnectionsManager.getInstance(account).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
                if (err == null) {
                    try {
                        MessagesController.getInstance(account).getSavedMusicIds().update(doc.id, true);
                        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.profileMusicUpdated);
                    } catch (Throwable ignored) {
                    }
                    Context appCtx = ApplicationLoader.applicationContext;
                    if (appCtx != null) {
                        Toast.makeText(appCtx, LocaleController.getString(R.string.AudioAddToProfile), Toast.LENGTH_SHORT).show();
                    }
                }
            }));
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void actionSaveToSavedMessages(Context context, MessageObject mo) {
        if (mo == null) return;
        try {
            int account = mo.currentAccount;
            ArrayList<MessageObject> list = new ArrayList<>();
            list.add(mo);
            long selfId = UserConfig.getInstance(account).getClientUserId();
            SendMessagesHelper.getInstance(account).sendMessage(list, selfId, false, false, true, 0, 0);
            if (context != null) {
                Toast.makeText(context, LocaleController.getString(R.string.SavedMessages), Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void actionSaveToMusicFolder(final Context context, final MessageObject mo) {
        if (mo == null || !(context instanceof Activity)) return;
        try {
            int account = mo.currentAccount;
            String path = mo.messageOwner != null ? mo.messageOwner.attachPath : null;
            if (TextUtils.isEmpty(path) || !new File(path).exists()) {
                File f = FileLoader.getInstance(account).getPathToMessage(mo.messageOwner);
                if (f != null) path = f.getAbsolutePath();
            }
            if (TextUtils.isEmpty(path)) return;
            String fileName = mo.getFileName();
            String mime = mo.getDocument() != null ? mo.getDocument().mime_type : "audio/mpeg";
            MediaController.saveFile(path, (Activity) context, 3, fileName, mime, uri -> AndroidUtilities.runOnUIThread(() -> {
                Context appCtx = ApplicationLoader.applicationContext;
                if (appCtx != null) {
                    Toast.makeText(appCtx, LocaleController.getString(R.string.SaveToMusic), Toast.LENGTH_SHORT).show();
                }
            }));
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void actionShare(Context context, Track track, MessageObject mo) {
        if (context == null) return;
        try {
            if (mo != null) {
                int account = mo.currentAccount;
                File f = null;
                if (mo.messageOwner != null && !TextUtils.isEmpty(mo.messageOwner.attachPath)) {
                    f = new File(mo.messageOwner.attachPath);
                }
                if (f == null || !f.exists()) {
                    f = FileLoader.getInstance(account).getPathToMessage(mo.messageOwner);
                }
                if (f != null && f.exists()) {
                    Intent intent = new Intent(Intent.ACTION_SEND);
                    String mime = mo.getDocument() != null && !TextUtils.isEmpty(mo.getDocument().mime_type)
                            ? mo.getDocument().mime_type : "audio/*";
                    intent.setType(mime);
                    Uri uri = FileProvider.getUriForFile(
                            ApplicationLoader.applicationContext,
                            ApplicationLoader.getApplicationId() + ".provider",
                            f
                    );
                    intent.putExtra(Intent.EXTRA_STREAM, uri);
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    context.startActivity(Intent.createChooser(intent, LocaleController.getString(R.string.ShareFile)));
                    return;
                }
            }
            if (track != null) {
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("text/plain");
                StringBuilder text = new StringBuilder();
                if (!TextUtils.isEmpty(track.artist)) text.append(track.artist).append(" — ");
                if (!TextUtils.isEmpty(track.title)) text.append(track.title);
                if (!TextUtils.isEmpty(track.streamUrl) && track.streamUrl.startsWith("http")) {
                    text.append("\n").append(track.streamUrl);
                }
                share.putExtra(Intent.EXTRA_TEXT, text.toString());
                context.startActivity(Intent.createChooser(share, LocaleController.getString(R.string.ShareFile)));
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void actionChromecast(Context context) {
        if (context == null) return;
        try {
            ChromecastController.getInstance().setCurrentMediaAndCastIfNeeded(
                    MediaController.getInstance().getCurrentChromecastMedia()
            );
            CastMediaRouteButton btn = new CastMediaRouteButton(context);
            CastContext castContext = CastContext.getSharedInstance(context);
            if (castContext != null) {
                btn.setRouteSelector(castContext.getMergedSelector());
            }
            btn.performClick();
        } catch (Throwable e) {
            FileLog.e(e);
            Toast.makeText(context, LocaleController.getString(R.string.VideoPlayerChromecast), Toast.LENGTH_SHORT).show();
        }
    }

    public static void showTrackOptionsDialog(final Context context, final BaseFragment hostFragment, final Track track) {
        if (track == null || !AndroidUtilities.isSafeToShow(context)) return;
        final MargyMusicStore store = MargyMusicStore.get(context);
        final boolean liked = store.isLiked(track);
        final boolean hasChat = track.dialogId != 0 && track.messageId != 0;

        final ArrayList<String> labels = new ArrayList<>();
        final ArrayList<Integer> actions = new ArrayList<>();

        labels.add(LocaleController.getString(liked ? R.string.LagramMusicRemoveLiked : R.string.LagramMusicAddLiked));
        actions.add(0);

        labels.add(LocaleController.getString(R.string.LagramMusicAddToPlaylist));
        actions.add(1);

        if (hasChat) {
            labels.add(LocaleController.getString(R.string.LagramMusicGoToChat));
            actions.add(2);
        }

        labels.add(LocaleController.getString(R.string.ShareFile));
        actions.add(3);

        new AlertDialog.Builder(context)
                .setTitle(track.title != null && !track.title.isEmpty() ? track.title : LocaleController.getString(R.string.LagramTabMusic))
                .setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> {
                    if (which < 0 || which >= actions.size()) return;
                    int action = actions.get(which);
                    if (action == 0) {
                        store.toggleLike(track);
                    } else if (action == 1) {
                        showAddToPlaylistBottomSheet(context, store, track, null);
                    } else if (action == 2) {
                        openInChat(context, hostFragment, track.dialogId, track.messageId);
                    } else if (action == 3) {
                        actionShare(context, track, messageObjectFromTrack(track));
                    }
                })
                .show();
    }

    /**
     * Hoja inferior estilizada "Add to playlist" (paridad exacta con Margy Gram + PearlV4 / M3E).
     */
    public static void showAddToPlaylistBottomSheet(final Context context, final MargyMusicStore store, final Track track, final Runnable onChanged) {
        if (track == null || store == null || !AndroidUtilities.isSafeToShow(context)) return;
        final boolean dark = Theme.isCurrentThemeDark();
        final boolean pearlV4 = LagramConfig.isPearlV4DefaultStyle();
        final int textPrimary = pearlV4
                ? (dark ? 0xFFF4F6FA : 0xFF141820)
                : LagramMaterial3Expressive.SHARED.onSurface(dark);
        final int textSecondary = pearlV4
                ? (dark ? 0xFFA2ABBA : 0xFF5D6676)
                : LagramMaterial3Expressive.SHARED.onSurfaceVariant(dark);
        final int accent = pearlV4
                ? (Theme.getColor(Theme.key_windowBackgroundWhiteBlueButton) | 0xFF000000)
                : (LagramMaterial3Expressive.SHARED.m3Accent(dark) | 0xFF000000);
        final int sheetBg = pearlV4
                ? (dark ? 0xFF171A21 : 0xFFF6F7FA)
                : LagramMaterial3Expressive.SHARED.surfaceContainerHigh(dark);

        final BottomSheet sheet = new BottomSheet(context, false);
        sheet.fixNavigationBar(sheetBg);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(14), AndroidUtilities.dp(18), AndroidUtilities.dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(sheetBg);
        bg.setCornerRadii(new float[]{
                AndroidUtilities.dp(24), AndroidUtilities.dp(24),
                AndroidUtilities.dp(24), AndroidUtilities.dp(24),
                0, 0, 0, 0
        });
        root.setBackground(bg);

        // Handle pill
        View handle = new View(context);
        GradientDrawable hd = new GradientDrawable();
        hd.setColor(ColorUtils.setAlphaComponent(textSecondary, 90));
        hd.setCornerRadius(AndroidUtilities.dp(2));
        handle.setBackground(hd);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(AndroidUtilities.dp(36), AndroidUtilities.dp(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = AndroidUtilities.dp(12);
        root.addView(handle, hlp);

        TextView title = new TextView(context);
        title.setText(LocaleController.getString(R.string.LagramMusicAddToPlaylist));
        title.setTextColor(textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = AndroidUtilities.dp(12);
        root.addView(title, tlp);

        ScrollView scroll = new ScrollView(context);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Fila "+ New playlist"
        LinearLayout newRow = buildSheetRow(context, MargyMusicIcons.ICON_PLUS,
                LocaleController.getString(R.string.LagramMusicNewPlaylist), null,
                accent, textPrimary, textSecondary, false, dark, pearlV4);
        newRow.setOnClickListener(v -> {
            sheet.dismiss();
            final FrameLayout wrap = new FrameLayout(context);
            wrap.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(8), AndroidUtilities.dp(24), AndroidUtilities.dp(4));
            final EditText input = new EditText(context);
            input.setHint(LocaleController.getString(R.string.LagramMusicPlaylistName));
            input.setSingleLine(true);
            input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            input.setTextColor(textPrimary);
            input.setHintTextColor(textSecondary);
            input.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(12), AndroidUtilities.dp(14), AndroidUtilities.dp(12));
            GradientDrawable fieldBg = new GradientDrawable();
            fieldBg.setCornerRadius(AndroidUtilities.dp(14));
            fieldBg.setColor(pearlV4
                    ? (dark ? 0xFF23262E : 0xFFEBEEF4)
                    : LagramMaterial3Expressive.SHARED.surfaceContainerHighest(dark));
            fieldBg.setStroke(Math.max(1, AndroidUtilities.dp(1)), pearlV4
                    ? (dark ? 0x2AFFFFFF : 0x1E000000)
                    : LagramMaterial3Expressive.SHARED.outlineVariant(dark));
            input.setBackground(fieldBg);
            wrap.addView(input, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            new AlertDialog.Builder(context)
                    .setTitle(LocaleController.getString(R.string.LagramMusicNewPlaylist))
                    .setView(wrap)
                    .setPositiveButton(LocaleController.getString(R.string.Create), (d, w) -> {
                        Playlist created = store.createPlaylist(input.getText().toString());
                        if (created != null) {
                            store.add(created, track);
                            if (onChanged != null) onChanged.run();
                        }
                    })
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .show();
        });
        list.addView(newRow);

        // Playlists existentes
        List<Playlist> playlists = store.getPlaylists();
        for (int i = 0; i < playlists.size(); i++) {
            final Playlist p = playlists.get(i);
            final boolean alreadyIn = p.has(track);
            String sub = p.tracks.size() == 1
                    ? LocaleController.getString(R.string.LagramMusicTrackOne)
                    : LocaleController.formatString(R.string.LagramMusicTracksMany, p.tracks.size());
            LinearLayout row = buildSheetRow(context,
                    alreadyIn ? MargyMusicIcons.ICON_CHECK : MargyMusicIcons.ICON_NOTE,
                    p.name, sub,
                    alreadyIn ? accent : textPrimary, textPrimary, textSecondary, alreadyIn, dark, pearlV4);
            row.setOnClickListener(v -> {
                if (alreadyIn) {
                    store.remove(p, track);
                } else {
                    store.add(p, track);
                }
                if (onChanged != null) onChanged.run();
                sheet.dismiss();
            });
            list.addView(row);
        }

        sheet.setCustomView(root);
        sheet.show();
    }

    private static LinearLayout buildSheetRow(
            Context ctx, int iconType, String title, String subtitle,
            int iconColor, int textPrimary, int textSecondary, boolean active,
            boolean dark, boolean pearlV4
    ) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(10), AndroidUtilities.dp(10), AndroidUtilities.dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = AndroidUtilities.dp(6);
        row.setLayoutParams(lp);

        MargySurfaceDrawable rowBg = new MargySurfaceDrawable(MargySurfaceDrawable.MODE_SEARCH_PILL);
        rowBg.setStyle(dark, pearlV4, iconColor);
        rowBg.setActive(active);
        row.setBackground(rowBg);

        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(MargyMusicIcons.create(iconType, iconColor));
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(AndroidUtilities.dp(24), AndroidUtilities.dp(24));
        ilp.rightMargin = AndroidUtilities.dp(12);
        row.addView(iv, ilp);

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextColor(textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        texts.addView(tv);
        if (!TextUtils.isEmpty(subtitle)) {
            TextView sv = new TextView(ctx);
            sv.setText(subtitle);
            sv.setTextColor(textSecondary);
            sv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            texts.addView(sv);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    public static void openInChat(Context context, BaseFragment hostFragment, long dialogId, int msgId) {
        if (dialogId == 0 || msgId == 0) return;
        Bundle args = new Bundle();
        if (dialogId > 0) {
            args.putLong("user_id", dialogId);
        } else {
            args.putLong("chat_id", -dialogId);
        }
        args.putInt("message_id", msgId);
        ChatActivity chat = new ChatActivity(args);
        if (hostFragment != null && !hostFragment.isFinished) {
            hostFragment.presentFragment(chat);
        } else if (context instanceof LaunchActivity) {
            ((LaunchActivity) context).presentFragment(chat);
        }
    }

    public static boolean isShowing() {
        MargyFullPlayerDialog dlg = activeDialogRef != null ? activeDialogRef.get() : null;
        return dlg != null && dlg.isShowing();
    }

    public static void refreshActiveDialog() {
        MargyFullPlayerDialog dlg = activeDialogRef != null ? activeDialogRef.get() : null;
        if (dlg != null && dlg.isShowing()) {
            dlg.setCoverBitmap(resolveCurrentCoverBitmap());
            dlg.refreshNow();
        }
    }

    /**
     * Abre `MargyFullPlayerDialog` conectado al `MediaController` o `MargyExternalPlayer` activo.
     */
    public static boolean open(Context context, BaseFragment hostFragment) {
        if (!AndroidUtilities.isSafeToShow(context)) return false;
        if (isShowing()) {
            refreshActiveDialog();
            return true;
        }
        boolean hasExternal = MargyExternalPlayer.get().isActive();
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        if (!hasExternal && (playing == null || playing.isVoice() || playing.isRoundVideo())) {
            return false;
        }
        try {
            PlaybackHost host = createPlaybackHost(context, hostFragment, null);
            MargyMusicStore store = MargyMusicStore.get(context);
            MargyLyricsEngine lyricsEngine = getLyricsEngine(context);

            final MargyFullPlayerDialog dialog = new MargyFullPlayerDialog(context, hostFragment, host, store, lyricsEngine);
            dialog.setOnTrackChangedListener(track -> dialog.setCoverBitmap(resolveCurrentCoverBitmap()));
            dialog.setOnDismissListener(d -> {
                if (activeDialogRef != null && activeDialogRef.get() == dialog) {
                    activeDialogRef = null;
                }
            });
            dialog.setCoverBitmap(resolveCurrentCoverBitmap());
            activeDialogRef = new WeakReference<>(dialog);
            if (hostFragment != null && !hostFragment.isFinished) {
                hostFragment.showDialog(dialog);
            } else {
                dialog.show();
            }
            if (!dialog.isShowing()) {
                activeDialogRef = null;
                return false;
            }
            return true;
        } catch (Throwable error) {
            FileLog.e(error);
            activeDialogRef = null;
            return false;
        }
    }
}
