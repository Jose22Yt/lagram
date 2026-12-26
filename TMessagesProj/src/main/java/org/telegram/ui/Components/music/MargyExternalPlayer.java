package org.telegram.ui.Components.music;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.music.MargyMusicModels.Track;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Reproductor ligero basado en Media3 `ExoPlayer` para pistas externas
 * (SoundCloud, YouTube Music, Deezer, iTunes) integrado con el Music Hub y
 * `MargyFullPlayerDialog` sin solaparse con `MediaController` de Telegram.
 */
public final class MargyExternalPlayer {

    private static volatile MargyExternalPlayer instance;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ArrayList<Track> queue = new ArrayList<>();
    private final ArrayList<Runnable> listeners = new ArrayList<>();
    private final Random random = new Random();

    private ExoPlayer player;
    private int currentIndex = -1;
    private boolean active = false;
    private volatile Bitmap currentCoverBitmap;
    private volatile String currentCoverUrl;
    private int requestSeq = 0;

    private MargyExternalPlayer() {}

    public static MargyExternalPlayer get() {
        if (instance == null) {
            synchronized (MargyExternalPlayer.class) {
                if (instance == null) {
                    instance = new MargyExternalPlayer();
                }
            }
        }
        return instance;
    }

    public void addListener(Runnable r) {
        synchronized (listeners) {
            if (r != null && !listeners.contains(r)) listeners.add(r);
        }
    }

    public void removeListener(Runnable r) {
        synchronized (listeners) {
            listeners.remove(r);
        }
    }

    private void notifyListeners() {
        mainHandler.post(() -> {
            ArrayList<Runnable> copy;
            synchronized (listeners) {
                copy = new ArrayList<>(listeners);
            }
            for (int i = 0; i < copy.size(); i++) {
                copy.get(i).run();
            }
            MargyPlayerLauncher.refreshActiveDialog();
        });
    }

    private void ensurePlayer(Context ctx) {
        if (player != null) return;
        Context app = ApplicationLoader.applicationContext != null
                ? ApplicationLoader.applicationContext
                : (ctx != null ? ctx.getApplicationContext() : null);
        if (app == null) return;
        player = new ExoPlayer.Builder(app).build();
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();
        player.setAudioAttributes(attrs, true);
        player.setHandleAudioBecomingNoisy(true);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_ENDED && active) {
                    if (SharedConfig.repeatMode == 2) {
                        player.seekTo(0);
                        player.play();
                    } else {
                        next();
                    }
                }
                notifyListeners();
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                notifyListeners();
            }
        });
    }

    public boolean isActive() {
        return active && currentIndex >= 0 && currentIndex < queue.size();
    }

    public Track getCurrentTrack() {
        if (!isActive()) return null;
        return queue.get(currentIndex);
    }

    public List<Track> getQueue() {
        return Collections.unmodifiableList(new ArrayList<>(queue));
    }

    public int getCurrentIndex() {
        return currentIndex;
    }

    public Bitmap getCurrentCoverBitmap() {
        return (currentCoverBitmap != null && !currentCoverBitmap.isRecycled()) ? currentCoverBitmap : null;
    }

    public void playQueue(Context ctx, List<Track> tracks, int startIndex) {
        if (tracks == null || tracks.isEmpty()) return;
        // Pausa MediaController de Telegram para evitar audio superpuesto
        try {
            MediaController mc = MediaController.getInstance();
            MessageObject cur = mc.getPlayingMessageObject();
            if (cur != null && !mc.isMessagePaused()) {
                mc.pauseMessage(cur);
            }
        } catch (Throwable ignored) {
        }

        queue.clear();
        queue.addAll(tracks);
        currentIndex = Math.max(0, Math.min(startIndex, queue.size() - 1));
        active = true;
        playCurrent(ctx);
    }

    public void playIndex(Context ctx, int index) {
        if (index < 0 || index >= queue.size()) return;
        currentIndex = index;
        active = true;
        playCurrent(ctx);
    }

    private static void pauseTelegramMediaController() {
        try {
            MediaController mc = MediaController.getInstance();
            MessageObject cur = mc.getPlayingMessageObject();
            if (cur != null && !mc.isMessagePaused()) {
                mc.pauseMessage(cur);
            }
        } catch (Throwable ignored) {
        }
    }

    private void playCurrent(Context ctx) {
        if (currentIndex < 0 || currentIndex >= queue.size()) return;
        pauseTelegramMediaController();
        ensurePlayer(ctx);
        final Track track = queue.get(currentIndex);
        final int seq = ++requestSeq;

        if (ctx != null) {
            MargyMusicStore.get(ctx).pushRecent(track);
        }
        loadCoverAsync(track.coverUrl);
        notifyListeners();

        MargyOnlineMusicEngine.get().resolveStreamUrl(track, (streamUrl, error) -> {
            if (seq != requestSeq || !active || player == null) return;
            if (TextUtils.isEmpty(streamUrl)) return;
            try {
                player.setMediaItem(MediaItem.fromUri(streamUrl));
                player.prepare();
                player.play();
                notifyListeners();
            } catch (Throwable ignored) {
            }
        });
    }

    public void togglePlayPause() {
        if (!isActive() || player == null) return;
        if (player.isPlaying()) {
            player.pause();
        } else {
            pauseTelegramMediaController();
            player.play();
        }
        notifyListeners();
    }

    public void next() {
        if (!isActive() || queue.isEmpty()) return;
        if (SharedConfig.shuffleMusic && queue.size() > 1) {
            int nextIdx = currentIndex;
            for (int tries = 0; tries < 6 && nextIdx == currentIndex; tries++) {
                nextIdx = random.nextInt(queue.size());
            }
            currentIndex = nextIdx;
        } else {
            int nextIdx = currentIndex + 1;
            if (nextIdx >= queue.size()) {
                if (SharedConfig.repeatMode == 1) {
                    nextIdx = 0;
                } else {
                    if (player != null) player.pause();
                    notifyListeners();
                    return;
                }
            }
            currentIndex = nextIdx;
        }
        playCurrent(ApplicationLoader.applicationContext);
    }

    public void previous() {
        if (!isActive() || queue.isEmpty()) return;
        if (player != null && player.getCurrentPosition() > 3500L) {
            player.seekTo(0);
            notifyListeners();
            return;
        }
        int prevIdx = currentIndex - 1;
        if (prevIdx < 0) {
            prevIdx = SharedConfig.repeatMode == 1 ? (queue.size() - 1) : 0;
        }
        currentIndex = prevIdx;
        playCurrent(ApplicationLoader.applicationContext);
    }

    public void seekTo(float progress01) {
        if (!isActive() || player == null) return;
        long dur = getDurationMs();
        if (dur > 0) {
            long target = Math.round(Math.max(0f, Math.min(1f, progress01)) * dur);
            player.seekTo(target);
            notifyListeners();
        }
    }

    public boolean isPlaying() {
        return isActive() && player != null && player.isPlaying();
    }

    public long getDurationMs() {
        if (!isActive()) return 0L;
        if (player != null) {
            long d = player.getDuration();
            if (d > 0 && d != C.TIME_UNSET) return d;
        }
        Track t = getCurrentTrack();
        return t != null ? Math.max(0L, t.durationSec * 1000L) : 0L;
    }

    public float getProgress() {
        if (!isActive() || player == null) return 0f;
        long dur = getDurationMs();
        if (dur <= 0L) return 0f;
        return Math.max(0f, Math.min(1f, player.getCurrentPosition() / (float) dur));
    }

    public void stopAndDeactivate() {
        if (!active && player == null) return;
        active = false;
        requestSeq++;
        final ExoPlayer toRelease = player;
        player = null;
        if (toRelease != null) {
            Runnable releaseTask = () -> {
                try {
                    toRelease.pause();
                    toRelease.stop();
                    toRelease.clearMediaItems();
                    toRelease.release();
                } catch (Throwable ignored) {
                }
            };
            if (Looper.myLooper() == Looper.getMainLooper()) {
                releaseTask.run();
            } else {
                mainHandler.post(releaseTask);
            }
        }
        notifyListeners();
    }

    private void loadCoverAsync(final String url) {
        if (TextUtils.isEmpty(url)) {
            currentCoverUrl = null;
            currentCoverBitmap = null;
            return;
        }
        if (url.equals(currentCoverUrl) && currentCoverBitmap != null && !currentCoverBitmap.isRecycled()) {
            return;
        }
        currentCoverUrl = url;
        currentCoverBitmap = null;
        Utilities.globalQueue.postRunnable(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(8000);
                try (InputStream is = conn.getInputStream()) {
                    final Bitmap bmp = BitmapFactory.decodeStream(is);
                    if (bmp != null && url.equals(currentCoverUrl)) {
                        mainHandler.post(() -> {
                            currentCoverBitmap = bmp;
                            notifyListeners();
                        });
                    }
                } finally {
                    conn.disconnect();
                }
            } catch (Throwable ignored) {
            }
        });
    }
}
