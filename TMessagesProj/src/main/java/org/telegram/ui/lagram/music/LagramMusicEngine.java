package org.telegram.ui.lagram.music;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.core.graphics.ColorUtils;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;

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
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.CastMediaRouteButton;
import org.telegram.ui.Components.ShareAlert;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.lagram.music.LagramMusicTrack.Playlist;

import java.io.File;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Motor unificado reactivo nativo de Lagram Music.
 * Envuelve el motor real de audio de Telegram (`MediaController`) y un `ExoPlayer` dedicado
 * para pistas externas (SoundCloud / YouTube Music / Deezer / iTunes), exponiendo un único
 * `LagramPlaybackState` inmutable, caché LRU de `MessageObject` (cero Base64 en rutas calientes),
 * apertura de `LagramFullPlayerDialog` y las 9 acciones nativas de Telegram.
 */
public final class LagramMusicEngine {

    public interface StateListener {
        void onPlaybackStateChanged(LagramPlaybackState state);
    }

    private static final LagramMusicEngine INSTANCE = new LagramMusicEngine();
    private static final long EXT_POLL_MS = 220L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<StateListener> listeners = new CopyOnWriteArrayList<>();
    private final LruCache<String, MessageObject> messageCache = new LruCache<>(160);
    private final ExecutorService coverNetExec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "LagramExtCoverNet");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private final ArrayList<LagramMusicTrack> extQueue = new ArrayList<>();
    private final Random random = new Random();
    private ExoPlayer exoPlayer;
    private boolean extActive = false;
    private boolean extFallbackAttempted = false;
    private int extPlaySeq = 0;
    private int extIndex = -1;
    private int extRepeatMode = 0; // 0=off, 1=all, 2=one
    private boolean extShuffle = false;
    private String sourceLabel = "";
    private volatile Bitmap extCoverBitmap = null;
    private volatile String extCoverUrlLoaded = null;

    private WeakReference<LagramFullPlayerDialog> activeDialogRef = new WeakReference<>(null);
    private volatile LagramPlaybackState lastSnapshot = LagramPlaybackState.EMPTY;
    private String lastRecentPushedKey = null;
    private List<LagramMusicTrack> cachedTgQueue = Collections.emptyList();
    private int cachedTgQueueSize = -1;
    private long cachedTgFirstDocId = 0L;
    private long cachedTgLastDocId = 0L;
    private long cachedTgCurrentDialogId = 0L;
    private int cachedTgCurrentMsgId = 0;
    private LagramMusicTrack cachedTgCurrentTrack = null;
    private int cachedTgCurrentIndex = 0;

    private final Runnable extPollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!extActive || exoPlayer == null) return;
            publishState();
            if (exoPlayer.isPlaying()) {
                mainHandler.postDelayed(this, EXT_POLL_MS);
            }
        }
    };

    private LagramMusicEngine() {}

    public static LagramMusicEngine get() {
        return INSTANCE;
    }

    public void addListener(StateListener listener) {
        if (listener == null) return;
        listeners.addIfAbsent(listener);
        listener.onPlaybackStateChanged(getState());
    }

    public void removeListener(StateListener listener) {
        if (listener == null) return;
        listeners.remove(listener);
    }

    public void cacheMessageObject(LagramMusicTrack track, MessageObject mo) {
        if (track != null && mo != null) {
            messageCache.put(track.key(), mo);
        }
    }

    public MessageObject resolveMessageObject(LagramMusicTrack track) {
        if (track == null || track.isExternal()) return null;
        MessageObject cached = messageCache.get(track.key());
        if (cached != null) return cached;

        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        if (playing != null && playing.getDialogId() == track.dialogId && playing.getId() == track.messageId) {
            messageCache.put(track.key(), playing);
            return playing;
        }
        if (TextUtils.isEmpty(track.messageBase64)) return null;
        try {
            byte[] raw = Base64.decode(track.messageBase64, Base64.NO_WRAP);
            SerializedData sd = new SerializedData(raw);
            TLRPC.Message msg = TLRPC.Message.TLdeserialize(sd, sd.readInt32(false), false);
            sd.cleanup();
            if (msg != null) {
                MessageObject mo = new MessageObject(track.account, msg, false, false);
                messageCache.put(track.key(), mo);
                return mo;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public LagramMusicTrack trackFromMessageObject(MessageObject mo, boolean includeSerialized) {
        if (mo == null) return null;
        String b64 = null;
        if (includeSerialized && mo.messageOwner != null) {
            try {
                SerializedData sd = new SerializedData(mo.messageOwner.getObjectSize());
                mo.messageOwner.serializeToStream(sd);
                b64 = Base64.encodeToString(sd.toByteArray(), Base64.NO_WRAP);
                sd.cleanup();
            } catch (Throwable ignored) {
            }
        }
        String title = mo.getMusicTitle();
        String artist = mo.getMusicAuthor();
        int dur = (int) Math.max(0, mo.getDuration());
        TLRPC.Document doc = mo.getDocument();
        long docId = doc != null ? doc.id : 0L;
        LagramMusicTrack track = LagramMusicTrack.fromTelegram(
                mo.currentAccount, mo.getDialogId(), mo.getId(), docId,
                title, artist, dur, b64
        );
        messageCache.put(track.key(), mo);
        return track;
    }

    public boolean isExternalActive() {
        return extActive && extIndex >= 0 && extIndex < extQueue.size();
    }

    public Bitmap getCurrentCoverBitmap() {
        if (isExternalActive()) {
            return (extCoverBitmap != null && !extCoverBitmap.isRecycled()) ? extCoverBitmap : null;
        }
        AudioInfo info = MediaController.getInstance().getAudioInfo();
        if (info != null) {
            Bitmap bmp = info.getCover();
            if (bmp != null && !bmp.isRecycled()) return bmp;
            Bitmap small = info.getSmallCover();
            if (small != null && !small.isRecycled()) return small;
        }
        return null;
    }

    public LagramPlaybackState getState() {
        if (isExternalActive()) {
            LagramMusicTrack cur = extQueue.get(extIndex);
            long pos = exoPlayer != null ? Math.max(0L, exoPlayer.getCurrentPosition()) : 0L;
            long dur = exoPlayer != null ? Math.max(0L, exoPlayer.getDuration()) : 0L;
            if (dur <= 0 && cur.durationSec > 0) dur = cur.durationSec * 1000L;
            float buf = (exoPlayer != null && dur > 0)
                    ? Math.max(0f, Math.min(1f, (float) exoPlayer.getBufferedPosition() / (float) dur))
                    : 0f;
            boolean playing = exoPlayer != null && exoPlayer.isPlaying();
            LagramPlaybackState snap = new LagramPlaybackState(
                    cur, playing, pos, dur, buf,
                    Collections.unmodifiableList(new ArrayList<>(extQueue)),
                    extIndex,
                    TextUtils.isEmpty(sourceLabel) ? LocaleController.getString(R.string.LagramMusicOnline) : sourceLabel,
                    extShuffle, extRepeatMode, true
            );
            lastSnapshot = snap;
            return snap;
        }

        MediaController mc = MediaController.getInstance();
        MessageObject playingMo = mc.getPlayingMessageObject();
        if (playingMo == null || !playingMo.isMusic()) {
            lastSnapshot = LagramPlaybackState.EMPTY;
            return LagramPlaybackState.EMPTY;
        }

        List<MessageObject> tgQueue = mc.getActiveMusicQueue();
        int qSize = tgQueue != null ? tgQueue.size() : 0;
        long firstId = (qSize > 0 && tgQueue.get(0) != null) ? tgQueue.get(0).getId() : 0L;
        long lastId = (qSize > 0 && tgQueue.get(qSize - 1) != null) ? tgQueue.get(qSize - 1).getId() : 0L;
        long curDid = playingMo.getDialogId();
        int curMid = playingMo.getId();

        boolean sameTrack = cachedTgCurrentTrack != null
                && cachedTgCurrentDialogId == curDid
                && cachedTgCurrentMsgId == curMid;
        boolean sameQueue = qSize == cachedTgQueueSize
                && firstId == cachedTgFirstDocId
                && lastId == cachedTgLastDocId
                && !cachedTgQueue.isEmpty();

        LagramMusicTrack current = sameTrack ? cachedTgCurrentTrack : trackFromMessageObject(playingMo, false);
        List<LagramMusicTrack> mappedQueue;
        int curIdx;

        if (sameQueue && sameTrack) {
            mappedQueue = cachedTgQueue;
            curIdx = cachedTgCurrentIndex;
        } else {
            ArrayList<LagramMusicTrack> rebuilt = new ArrayList<>(Math.max(1, qSize));
            curIdx = -1;
            if (tgQueue != null && !tgQueue.isEmpty()) {
                for (int i = 0; i < tgQueue.size(); i++) {
                    MessageObject item = tgQueue.get(i);
                    if (item == null) continue;
                    LagramMusicTrack t = (item.getId() == curMid && item.getDialogId() == curDid)
                            ? current
                            : trackFromMessageObject(item, false);
                    rebuilt.add(t);
                    if (curIdx < 0 && item.getId() == curMid && item.getDialogId() == curDid) {
                        curIdx = rebuilt.size() - 1;
                    }
                }
            }
            if (rebuilt.isEmpty() && current != null) {
                rebuilt.add(current);
                curIdx = 0;
            }
            mappedQueue = Collections.unmodifiableList(rebuilt);
            cachedTgQueue = mappedQueue;
            cachedTgQueueSize = qSize;
            cachedTgFirstDocId = firstId;
            cachedTgLastDocId = lastId;
            cachedTgCurrentDialogId = curDid;
            cachedTgCurrentMsgId = curMid;
            cachedTgCurrentTrack = current;
            cachedTgCurrentIndex = Math.max(0, curIdx);
        }

        long durMs = (long) (Math.max(0, playingMo.getDuration()) * 1000.0);
        long posMs = (long) (durMs * Math.max(0f, Math.min(1f, playingMo.audioProgress)));
        if (playingMo.audioProgressSec > 0 && posMs == 0) {
            posMs = playingMo.audioProgressSec * 1000L;
        }
        boolean playing = !mc.isMessagePaused();
        LagramPlaybackState snap = new LagramPlaybackState(
                current, playing, posMs, durMs, playingMo.bufferedProgress,
                mappedQueue,
                Math.max(0, curIdx),
                TextUtils.isEmpty(sourceLabel) ? LocaleController.getString(R.string.LagramMusicFromChats) : sourceLabel,
                SharedConfig.shuffleMusic,
                SharedConfig.repeatMode,
                false
        );
        lastSnapshot = snap;
        return snap;
    }

    /** Ruta ultra-liviana exclusiva para ticks de progreso (cada 50 ms): cero Base64 y cero remapeo de cola. */
    public void notifyTelegramProgressChanged() {
        if (extActive) return;
        LagramPlaybackState prev = lastSnapshot;
        LagramPlaybackState st = getState();
        if (prev != null && st.currentTrack != null && prev.currentTrack != null
                && prev.currentTrack.key().equals(st.currentTrack.key())
                && prev.playing == st.playing
                && prev.positionMs == st.positionMs
                && Math.abs(prev.bufferedProgress - st.bufferedProgress) < 0.002f) {
            return;
        }
        for (StateListener l : listeners) {
            try {
                l.onPlaybackStateChanged(st);
            } catch (Throwable ignored) {
            }
        }
    }

    public void notifyTelegramStateChanged() {
        if (extActive) {
            MediaController mc = MediaController.getInstance();
            MessageObject cur = mc.getPlayingMessageObject();
            if (cur != null && cur.isMusic() && !mc.isMessagePaused()) {
                stopExternalInternal(false);
            }
        }
        LagramPlaybackState st = publishState();
        if (st.currentTrack != null && st.playing) {
            String tk = st.currentTrack.key();
            if (!tk.equals(lastRecentPushedKey)) {
                lastRecentPushedKey = tk;
                Context appCtx = ApplicationLoader.applicationContext;
                if (appCtx != null) {
                    LagramMusicTrack persistable = st.currentTrack;
                    if (!persistable.isExternal() && TextUtils.isEmpty(persistable.messageBase64)) {
                        MessageObject mo = MediaController.getInstance().getPlayingMessageObject();
                        if (mo != null) persistable = trackFromMessageObject(mo, true);
                    }
                    LagramMusicRepository.get(appCtx).pushRecent(persistable);
                }
            }
        }
    }

    private LagramPlaybackState publishState() {
        LagramPlaybackState st = getState();
        for (StateListener l : listeners) {
            try {
                l.onPlaybackStateChanged(st);
            } catch (Throwable ignored) {
            }
        }
        return st;
    }

    public void playTracks(Context ctx, List<LagramMusicTrack> list, int startIndex, String label, HashMap<String, MessageObject> extraCache) {
        if (list == null || list.isEmpty()) return;
        int safeIdx = Math.max(0, Math.min(startIndex, list.size() - 1));
        sourceLabel = label != null ? label : "";
        if (extraCache != null) {
            for (HashMap.Entry<String, MessageObject> e : extraCache.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    messageCache.put(e.getKey(), e.getValue());
                }
            }
        }

        LagramMusicTrack target = list.get(safeIdx);
        if (target.isExternal()) {
            playExternalQueue(ctx, list, safeIdx);
            return;
        }

        stopExternalInternal(false);
        ArrayList<MessageObject> tgList = new ArrayList<>();
        MessageObject startMo = null;
        for (int i = 0; i < list.size(); i++) {
            LagramMusicTrack t = list.get(i);
            if (t == null || t.isExternal()) continue;
            MessageObject mo = resolveMessageObject(t);
            if (mo != null) {
                tgList.add(mo);
                if (i == safeIdx) startMo = mo;
            }
        }
        if (startMo == null && !tgList.isEmpty()) {
            startMo = tgList.get(0);
        }
        if (startMo != null) {
            MediaController mc = MediaController.getInstance();
            mc.setPlaylist(tgList, startMo, 0, true, null);
            if (mc.isMessagePaused()) {
                mc.playMessage(startMo);
            }
            if (ctx != null) {
                LagramMusicRepository.get(ctx).pushRecent(trackFromMessageObject(startMo, true));
            }
            publishState();
        }
    }

    private void playExternalQueue(Context ctx, List<LagramMusicTrack> tracks, int startIndex) {
        try {
            MediaController mc = MediaController.getInstance();
            MessageObject cur = mc.getPlayingMessageObject();
            if (cur != null && !mc.isMessagePaused()) {
                mc.pauseMessage(cur);
            }
        } catch (Throwable ignored) {
        }

        extQueue.clear();
        for (LagramMusicTrack t : tracks) {
            if (t != null && t.isExternal()) {
                extQueue.add(t);
            }
        }
        if (extQueue.isEmpty()) return;
        LagramMusicTrack chosen = tracks.get(Math.max(0, Math.min(startIndex, tracks.size() - 1)));
        int mappedIdx = 0;
        for (int i = 0; i < extQueue.size(); i++) {
            if (extQueue.get(i).key().equals(chosen.key())) {
                mappedIdx = i;
                break;
            }
        }
        extIndex = mappedIdx;
        extActive = true;
        playCurrentExternal(ctx != null ? ctx : ApplicationLoader.applicationContext);
    }

    private void ensureExoPlayer(Context ctx) {
        if (exoPlayer != null) return;
        Context appCtx = ctx != null ? ctx.getApplicationContext() : ApplicationLoader.applicationContext;
        if (appCtx == null) return;
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();
        DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
                .setUserAgent("Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(8000)
                .setReadTimeoutMs(12000);
        exoPlayer = new ExoPlayer.Builder(appCtx)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(appCtx).setDataSourceFactory(httpFactory))
                .setAudioAttributes(attrs, true)
                .setHandleAudioBecomingNoisy(true)
                .build();
        exoPlayer.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                mainHandler.removeCallbacks(extPollRunnable);
                if (isPlaying && extActive) {
                    mainHandler.postDelayed(extPollRunnable, EXT_POLL_MS);
                }
                publishState();
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_ENDED && extActive) {
                    onExternalTrackEnded();
                } else {
                    mainHandler.removeCallbacks(extPollRunnable);
                    publishState();
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                if (!isExternalActive() || exoPlayer == null) return;
                if (!extFallbackAttempted) {
                    extFallbackAttempted = true;
                    final int expectedSeq = extPlaySeq;
                    final int expectedIdx = extIndex;
                    final LagramMusicTrack cur = extQueue.get(extIndex);
                    LagramOnlineMusicService.get().resolveFallbackStream(cur, fallbackUrl -> {
                        if (!extActive || extPlaySeq != expectedSeq || extIndex != expectedIdx || exoPlayer == null) return;
                        if (!TextUtils.isEmpty(fallbackUrl)) {
                            exoPlayer.setMediaItem(MediaItem.fromUri(fallbackUrl));
                            exoPlayer.prepare();
                            exoPlayer.play();
                            publishState();
                        }
                    });
                } else {
                    publishState();
                }
            }
        });
    }

    private void playCurrentExternal(Context ctx) {
        if (!isExternalActive()) return;
        ensureExoPlayer(ctx);
        final LagramMusicTrack track = extQueue.get(extIndex);
        if (ctx != null) {
            LagramMusicRepository.get(ctx).pushRecent(track);
        }
        loadExternalCoverAsync(track.coverUrl);
        publishState();

        extFallbackAttempted = false;
        final int expectedSeq = ++extPlaySeq;
        final int expectedIndex = extIndex;
        LagramOnlineMusicService.get().resolveStream(track, url -> {
            if (!extActive || extPlaySeq != expectedSeq || extIndex != expectedIndex || exoPlayer == null) return;
            if (TextUtils.isEmpty(url)) {
                Context appCtx = ApplicationLoader.applicationContext;
                if (appCtx != null) {
                    Toast.makeText(appCtx, LocaleController.getString(R.string.LagramMusicOnlineUnavailable), Toast.LENGTH_SHORT).show();
                }
                return;
            }
            exoPlayer.setMediaItem(MediaItem.fromUri(url));
            exoPlayer.prepare();
            exoPlayer.play();
            publishState();
        });
    }

    private void loadExternalCoverAsync(String url) {
        if (TextUtils.isEmpty(url)) {
            extCoverBitmap = null;
            extCoverUrlLoaded = null;
            return;
        }
        if (url.equals(extCoverUrlLoaded) && extCoverBitmap != null && !extCoverBitmap.isRecycled()) {
            return;
        }
        coverNetExec.execute(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(7000);
                try (InputStream in = conn.getInputStream();
                     java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream(16384)) {
                    byte[] buf = new byte[8192];
                    int read;
                    int total = 0;
                    while ((read = in.read(buf)) != -1 && total < 2 * 1024 * 1024) {
                        baos.write(buf, 0, read);
                        total += read;
                    }
                    byte[] bytes = baos.toByteArray();
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
                    int sample = 1;
                    while (opts.outWidth / sample > 512 || opts.outHeight / sample > 512) {
                        sample <<= 1;
                    }
                    opts.inJustDecodeBounds = false;
                    opts.inSampleSize = sample;
                    opts.inPreferredConfig = Bitmap.Config.RGB_565;
                    Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
                    if (bmp != null) {
                        extCoverBitmap = bmp;
                        extCoverUrlLoaded = url;
                        mainHandler.post(this::publishState);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private void onExternalTrackEnded() {
        if (!isExternalActive() || exoPlayer == null) return;
        if (extRepeatMode == 2) {
            exoPlayer.seekTo(0);
            exoPlayer.play();
            return;
        }
        if (extShuffle && extQueue.size() > 1) {
            extIndex = random.nextInt(extQueue.size());
            playCurrentExternal(ApplicationLoader.applicationContext);
            return;
        }
        if (extIndex + 1 < extQueue.size()) {
            extIndex++;
            playCurrentExternal(ApplicationLoader.applicationContext);
        } else if (extRepeatMode == 1 && !extQueue.isEmpty()) {
            extIndex = 0;
            playCurrentExternal(ApplicationLoader.applicationContext);
        } else {
            publishState();
        }
    }

    public void togglePlayPause() {
        if (isExternalActive()) {
            if (exoPlayer == null
                    || exoPlayer.getMediaItemCount() == 0
                    || exoPlayer.getPlaybackState() == Player.STATE_IDLE
                    || exoPlayer.getPlayerError() != null) {
                playCurrentExternal(ApplicationLoader.applicationContext);
                return;
            }
            if (exoPlayer.isPlaying()) {
                exoPlayer.pause();
            } else {
                try {
                    MediaController mc = MediaController.getInstance();
                    MessageObject cur = mc.getPlayingMessageObject();
                    if (cur != null && !mc.isMessagePaused()) {
                        mc.pauseMessage(cur);
                    }
                } catch (Throwable ignored) {
                }
                if (exoPlayer.getPlaybackState() == Player.STATE_ENDED) {
                    exoPlayer.seekTo(0);
                }
                exoPlayer.play();
            }
            publishState();
            return;
        }
        MediaController mc = MediaController.getInstance();
        MessageObject mo = mc.getPlayingMessageObject();
        if (mo == null) return;
        if (mc.isMessagePaused()) {
            mc.playMessage(mo);
        } else {
            mc.pauseMessage(mo);
        }
        publishState();
    }

    public void next() {
        if (isExternalActive()) {
            if (extQueue.isEmpty()) return;
            if (extShuffle && extQueue.size() > 1) {
                extIndex = random.nextInt(extQueue.size());
            } else {
                extIndex = (extIndex + 1) % extQueue.size();
            }
            playCurrentExternal(ApplicationLoader.applicationContext);
            return;
        }
        MediaController.getInstance().playNextMessage();
        publishState();
    }

    public void previous() {
        if (isExternalActive()) {
            if (exoPlayer != null && exoPlayer.getCurrentPosition() > 3500L) {
                exoPlayer.seekTo(0);
                publishState();
                return;
            }
            if (extQueue.isEmpty()) return;
            extIndex = (extIndex - 1 + extQueue.size()) % extQueue.size();
            playCurrentExternal(ApplicationLoader.applicationContext);
            return;
        }
        MediaController.getInstance().playPreviousMessage();
        publishState();
    }

    public void seekToProgress(float progress01) {
        float clamped = Math.max(0f, Math.min(1f, progress01));
        if (isExternalActive() && exoPlayer != null) {
            long dur = exoPlayer.getDuration();
            if (dur > 0) {
                exoPlayer.seekTo((long) (dur * clamped));
                publishState();
            }
            return;
        }
        MediaController mc = MediaController.getInstance();
        MessageObject mo = mc.getPlayingMessageObject();
        if (mo != null) {
            mc.seekToProgress(mo, clamped);
            publishState();
        }
    }

    public void seekToMs(long ms) {
        LagramPlaybackState st = getState();
        if (st.durationMs > 0) {
            seekToProgress((float) ms / (float) st.durationMs);
        }
    }

    public void playQueueIndex(int index) {
        if (isExternalActive()) {
            if (index >= 0 && index < extQueue.size()) {
                extIndex = index;
                playCurrentExternal(ApplicationLoader.applicationContext);
            }
            return;
        }
        MediaController mc = MediaController.getInstance();
        List<MessageObject> q = mc.getActiveMusicQueue();
        if (q != null && index >= 0 && index < q.size()) {
            mc.playMusicQueueItem(q.get(index));
            publishState();
        }
    }

    public void toggleShuffle() {
        if (isExternalActive()) {
            extShuffle = !extShuffle;
            publishState();
            return;
        }
        int nextOrder = SharedConfig.shuffleMusic ? 0 : 2;
        MediaController.getInstance().setPlaybackOrderType(nextOrder);
        publishState();
    }

    public void cycleRepeatMode() {
        if (isExternalActive()) {
            extRepeatMode = (extRepeatMode + 1) % 3;
            publishState();
            return;
        }
        int next = (SharedConfig.repeatMode + 1) % 3;
        SharedConfig.setRepeatMode(next);
        publishState();
    }

    public void stopAll() {
        stopExternalInternal(false);
        try {
            MediaController.getInstance().cleanupPlayer(true, true);
        } catch (Throwable ignored) {
        }
        publishState();
    }

    private void stopExternalInternal(boolean notify) {
        mainHandler.removeCallbacks(extPollRunnable);
        extPlaySeq++;
        extActive = false;
        extFallbackAttempted = false;
        extIndex = -1;
        extQueue.clear();
        if (exoPlayer != null) {
            try {
                exoPlayer.stop();
                exoPlayer.clearMediaItems();
            } catch (Throwable ignored) {
            }
        }
        if (notify) publishState();
    }

    public boolean openPlayer(Context context, BaseFragment host) {
        return openPlayer(context, host, null);
    }

    public boolean openPlayer(Context context, BaseFragment host, android.view.View source) {
        if (context == null || !AndroidUtilities.isSafeToShow(context)) return false;
        LagramPlaybackState st = getState();
        if (st.currentTrack == null) return false;
        LagramFullPlayerDialog existing = activeDialogRef.get();
        if (existing != null && existing.isShowing()) {
            return true;
        }
        try {
            LagramFullPlayerDialog dialog = new LagramFullPlayerDialog(context, host);
            dialog.setMotionOrigin(source);
            activeDialogRef = new WeakReference<>(dialog);
            dialog.show();
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    // ==================== 9 Acciones Nativas de Telegram ====================

    public void actionForward(Context context, BaseFragment hostFragment, MessageObject mo) {
        if (context == null || mo == null) return;
        try {
            ShareAlert alert = ShareAlert.createShareAlert(context, mo, null, false, null, false);
            if (hostFragment != null && !hostFragment.isFinished) {
                hostFragment.showDialog(alert);
            } else {
                alert.show();
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public void actionAddToProfile(Context context, MessageObject mo) {
        if (mo == null) return;
        TLRPC.Document doc = mo.getDocument();
        if (doc == null || doc.id == 0) return;
        int account = mo.currentAccount;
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

    public void actionSendToSavedMessages(Context context, MessageObject mo) {
        if (mo == null) return;
        int account = mo.currentAccount;
        try {
            ArrayList<MessageObject> list = new ArrayList<>(1);
            list.add(mo);
            SendMessagesHelper.getInstance(account).sendMessage(
                    list, UserConfig.getInstance(account).getClientUserId(),
                    false, false, true, 0, 0
            );
            if (context != null) {
                Toast.makeText(context, LocaleController.getString(R.string.FwdMessageToSavedMessages), Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public void actionSaveToMusic(Context context, MessageObject mo) {
        if (!(context instanceof Activity) || mo == null) return;
        try {
            File f = FileLoader.getInstance(mo.currentAccount).getPathToMessage(mo.messageOwner);
            if (f == null || !f.exists()) {
                Toast.makeText(context, LocaleController.getString(R.string.PleaseDownload), Toast.LENGTH_SHORT).show();
                return;
            }
            TLRPC.Document doc = mo.getDocument();
            String fileName = doc != null ? FileLoader.getDocumentFileName(doc) : f.getName();
            String mime = doc != null && !TextUtils.isEmpty(doc.mime_type) ? doc.mime_type : "audio/mpeg";
            MediaController.saveFile(f.getAbsolutePath(), (Activity) context, 3, fileName, mime, uri ->
                    AndroidUtilities.runOnUIThread(() ->
                            Toast.makeText(context, LocaleController.getString(R.string.SaveToMusic), Toast.LENGTH_SHORT).show()
                    )
            );
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public void actionShareFile(Context context, MessageObject mo) {
        if (context == null || mo == null) return;
        try {
            File f = FileLoader.getInstance(mo.currentAccount).getPathToMessage(mo.messageOwner);
            if (f == null || !f.exists()) {
                Toast.makeText(context, LocaleController.getString(R.string.PleaseDownload), Toast.LENGTH_SHORT).show();
                return;
            }
            Uri uri = FileProvider.getUriForFile(
                    ApplicationLoader.applicationContext,
                    ApplicationLoader.getApplicationId() + ".provider",
                    f
            );
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("audio/*");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(Intent.createChooser(intent, LocaleController.getString(R.string.ShareFile)));
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public void actionChromecast(Context context) {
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

    public void actionShowInChat(Context context, BaseFragment hostFragment, LagramMusicTrack track) {
        if (track == null || track.isExternal() || track.dialogId == 0) return;
        try {
            Bundle args = new Bundle();
            if (track.dialogId > 0) {
                args.putLong("user_id", track.dialogId);
            } else {
                args.putLong("chat_id", -track.dialogId);
            }
            if (track.messageId > 0) {
                args.putInt("message_id", track.messageId);
            }
            ChatActivity chat = new ChatActivity(args);
            if (hostFragment != null && !hostFragment.isFinished) {
                hostFragment.presentFragment(chat);
            } else if (context instanceof LaunchActivity) {
                ((LaunchActivity) context).presentFragment(chat);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public void actionToggleAmbientLight() {
        LagramConfig.setMusicAmbientLightEnabled(!LagramConfig.isMusicAmbientLightEnabled());
    }

    public void showAddToPlaylistSheet(Context context, LagramMusicTrack track) {
        if (context == null || track == null) return;
        LagramMusicRepository repo = LagramMusicRepository.get(context);
        boolean dark = Theme.isCurrentThemeDark();
        int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueButton);
        int textColor = dark ? 0xFFF1F5F9 : 0xFF0F172A;
        int subColor = ColorUtils.setAlphaComponent(textColor, 165);

        BottomSheet sheet = new BottomSheet(context, false);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(12), AndroidUtilities.dp(18), AndroidUtilities.dp(18));

        TextView header = new TextView(context);
        header.setText(LocaleController.getString(R.string.LagramMusicAddToPlaylist));
        header.setTextColor(textColor);
        header.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        header.setTypeface(AndroidUtilities.bold());
        container.addView(header);

        ScrollView scroll = new ScrollView(context);
        LinearLayout listLayout = new LinearLayout(context);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setPadding(0, AndroidUtilities.dp(10), 0, AndroidUtilities.dp(10));
        scroll.addView(listLayout);
        container.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Runnable rebuild = () -> {
            listLayout.removeAllViews();
            List<Playlist> playlists = repo.getPlaylists();
            for (Playlist pl : playlists) {
                if (pl.isLiked()) continue;
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12));
                GradientDrawable rowBg = new GradientDrawable();
                rowBg.setCornerRadius(AndroidUtilities.dp(14));
                rowBg.setColor(ColorUtils.setAlphaComponent(textColor, dark ? 18 : 10));
                row.setBackground(rowBg);

                boolean inPl = repo.isInPlaylist(pl.id, track);
                TextView nameTv = new TextView(context);
                nameTv.setText(pl.name);
                nameTv.setTextColor(textColor);
                nameTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
                nameTv.setTypeface(AndroidUtilities.bold());
                row.addView(nameTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                ImageView checkIv = new ImageView(context);
                checkIv.setImageDrawable(LagramMusicIcons.create(
                        inPl ? LagramMusicIcons.ICON_CHECK : LagramMusicIcons.ICON_PLUS,
                        inPl ? accent : subColor
                ));
                row.addView(checkIv, new LinearLayout.LayoutParams(AndroidUtilities.dp(22), AndroidUtilities.dp(22)));

                row.setOnClickListener(v -> {
                    if (repo.isInPlaylist(pl.id, track)) {
                        repo.removeFromPlaylist(pl.id, track);
                    } else {
                        repo.addToPlaylist(pl.id, track);
                    }
                    sheet.dismiss();
                });

                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = AndroidUtilities.dp(8);
                listLayout.addView(row, rlp);
            }
        };
        rebuild.run();

        TextView newBtn = new TextView(context);
        newBtn.setText("+ " + LocaleController.getString(R.string.LagramMusicNewPlaylist));
        newBtn.setTextColor(Color.WHITE);
        newBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        newBtn.setTypeface(AndroidUtilities.bold());
        newBtn.setGravity(Gravity.CENTER);
        newBtn.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(12));
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setCornerRadius(AndroidUtilities.dp(14));
        btnBg.setColor(accent);
        newBtn.setBackground(btnBg);
        newBtn.setOnClickListener(v -> showCreatePlaylistDialog(context, name -> {
            Playlist created = repo.createPlaylist(name);
            repo.addToPlaylist(created.id, track);
            sheet.dismiss();
        }));
        container.addView(newBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sheet.setCustomView(container);
        sheet.show();
    }

    public interface PlaylistNameCallback {
        void onNameConfirmed(String name);
    }

    public void showCreatePlaylistDialog(Context context, PlaylistNameCallback callback) {
        if (context == null || callback == null) return;
        EditText input = new EditText(context);
        input.setHint(LocaleController.getString(R.string.LagramMusicPlaylistName));
        input.setSingleLine(true);
        int pad = AndroidUtilities.dp(16);
        input.setPadding(pad, pad, pad, pad);

        AlertDialog.Builder b = new AlertDialog.Builder(context);
        b.setTitle(LocaleController.getString(R.string.LagramMusicNewPlaylist));
        b.setView(input);
        b.setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
            String n = input.getText() != null ? input.getText().toString().trim() : "";
            if (!n.isEmpty()) callback.onNameConfirmed(n);
        });
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        b.show();
    }
}
