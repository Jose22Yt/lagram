package org.telegram.ui.lagram.music;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.lagram.music.LagramMusicTrack.Playlist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Repositorio nativo de biblioteca musical de Lagram (Favoritas, Listas, Recientes y rutas locales).
 * - Migra automáticamente datos previos de {@code <filesDir>/margy_music/margy_music.json}.
 * - Cero I/O en el hilo principal: lectura inicial y escrituras con debounce (350 ms) + {@code fsync()}
 *   corren en un {@link HandlerThread} dedicado sin tocar {@code Utilities.globalQueue}.
 * - Snapshots inmutables fuera del lock de memoria + notificaciones UI coalesced.
 */
public final class LagramMusicRepository {

    private static final int MAX_RECENT = 60;
    private static final long SAVE_DEBOUNCE_MS = 350L;

    private static volatile LagramMusicRepository instance;

    private final File storageFile;
    private final File legacyFile;
    private final Handler ioHandler;
    private final Object ioLock = new Object();

    private final Playlist liked = new Playlist(Playlist.LIKED_PLAYLIST_ID, "Liked songs");
    private final ArrayList<Playlist> playlists = new ArrayList<>();
    private final ArrayList<LagramMusicTrack> recent = new ArrayList<>();
    private final ConcurrentHashMap<String, String> localPaths = new ConcurrentHashMap<>();
    private final ArrayList<Runnable> listeners = new ArrayList<>();
    private final AtomicBoolean notifyPending = new AtomicBoolean(false);

    private long nextPlaylistId = 1L;
    private volatile boolean loaded = false;

    private final Runnable saveRunnable = this::writeToDiskSync;

    private LagramMusicRepository(Context ctx) {
        Context app = ctx.getApplicationContext();
        File dir = new File(app.getFilesDir(), "lagram_music");
        this.storageFile = new File(dir, "lagram_music.json");
        this.legacyFile = new File(new File(app.getFilesDir(), "margy_music"), "margy_music.json");

        HandlerThread thread = new HandlerThread("LagramMusicIO", android.os.Process.THREAD_PRIORITY_BACKGROUND);
        thread.start();
        this.ioHandler = new Handler(thread.getLooper());
        this.ioHandler.post(this::loadFromDiskAsync);
    }

    public static LagramMusicRepository get(Context ctx) {
        if (instance == null) {
            synchronized (LagramMusicRepository.class) {
                if (instance == null) {
                    instance = new LagramMusicRepository(ctx);
                }
            }
        }
        return instance;
    }

    public void addListener(Runnable r) {
        if (r == null) return;
        synchronized (listeners) {
            if (!listeners.contains(r)) listeners.add(r);
        }
    }

    public void removeListener(Runnable r) {
        if (r == null) return;
        synchronized (listeners) {
            listeners.remove(r);
        }
    }

    public synchronized boolean isLiked(LagramMusicTrack track) {
        return track != null && liked.has(track.key());
    }

    public synchronized boolean toggleLike(LagramMusicTrack track) {
        if (track == null) return false;
        boolean nowLiked;
        if (liked.has(track.key())) {
            liked.remove(track.key());
            nowLiked = false;
        } else {
            liked.tracks.add(0, track);
            nowLiked = true;
        }
        scheduleSaveAndNotify();
        return nowLiked;
    }

    public synchronized Playlist getLikedSnapshot() {
        return liked.snapshot();
    }

    public synchronized int getLikedCount() {
        return liked.tracks.size();
    }

    public synchronized List<Playlist> getPlaylists() {
        ArrayList<Playlist> out = new ArrayList<>(playlists.size());
        for (int i = 0; i < playlists.size(); i++) {
            out.add(playlists.get(i).snapshot());
        }
        return out;
    }

    public synchronized Playlist createPlaylist(String name) {
        String clean = name != null ? name.trim() : "";
        if (clean.isEmpty()) return null;
        Playlist p = new Playlist(nextPlaylistId++, clean);
        playlists.add(p);
        scheduleSaveAndNotify();
        return p.snapshot();
    }

    public synchronized void deletePlaylist(long playlistId) {
        if (playlistId == Playlist.LIKED_PLAYLIST_ID) return;
        boolean removed = false;
        for (int i = playlists.size() - 1; i >= 0; i--) {
            if (playlists.get(i).id == playlistId) {
                playlists.remove(i);
                removed = true;
            }
        }
        if (removed) scheduleSaveAndNotify();
    }

    public synchronized boolean addToPlaylist(long playlistId, LagramMusicTrack track) {
        if (track == null) return false;
        Playlist target = findPlaylistLocked(playlistId);
        if (target == null || target.has(track.key())) return false;
        target.tracks.add(0, track);
        scheduleSaveAndNotify();
        return true;
    }

    public synchronized boolean removeFromPlaylist(long playlistId, LagramMusicTrack track) {
        if (track == null) return false;
        Playlist target = findPlaylistLocked(playlistId);
        if (target == null) return false;
        if (target.remove(track.key())) {
            scheduleSaveAndNotify();
            return true;
        }
        return false;
    }

    public synchronized boolean isInPlaylist(long playlistId, LagramMusicTrack track) {
        if (track == null) return false;
        Playlist target = findPlaylistLocked(playlistId);
        return target != null && target.has(track.key());
    }

    private Playlist findPlaylistLocked(long playlistId) {
        if (playlistId == Playlist.LIKED_PLAYLIST_ID) return liked;
        for (int i = 0; i < playlists.size(); i++) {
            if (playlists.get(i).id == playlistId) return playlists.get(i);
        }
        return null;
    }

    public synchronized void pushRecent(LagramMusicTrack track) {
        if (track == null) return;
        String k = track.key();
        if (!recent.isEmpty() && k.equals(recent.get(0).key())) {
            return;
        }
        for (int i = recent.size() - 1; i >= 0; i--) {
            if (k.equals(recent.get(i).key())) recent.remove(i);
        }
        recent.add(0, track);
        while (recent.size() > MAX_RECENT) {
            recent.remove(recent.size() - 1);
        }
        scheduleSaveAndNotify();
    }

    public synchronized List<LagramMusicTrack> getRecent() {
        return new ArrayList<>(recent);
    }

    public void setLocalPath(LagramMusicTrack track, String path) {
        if (track == null) return;
        track.localPath = path;
        if (TextUtils.isEmpty(path)) {
            localPaths.remove(track.key());
        } else {
            localPaths.put(track.key(), path);
        }
        scheduleSaveOnly();
    }

    public String getLocalPath(String trackKey) {
        return trackKey != null ? localPaths.get(trackKey) : null;
    }

    public synchronized List<LagramMusicTrack> buildLocalForYou(List<LagramMusicTrack> chatPool, int limit) {
        if (chatPool == null || chatPool.isEmpty() || limit <= 0) return Collections.emptyList();
        HashSet<String> preferredArtists = new HashSet<>();
        for (int i = 0; i < liked.tracks.size(); i++) {
            addArtistToken(preferredArtists, liked.tracks.get(i).artist);
        }
        for (int i = 0; i < Math.min(12, recent.size()); i++) {
            addArtistToken(preferredArtists, recent.get(i).artist);
        }

        ArrayList<LagramMusicTrack> matched = new ArrayList<>();
        ArrayList<LagramMusicTrack> rest = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (int i = 0; i < chatPool.size(); i++) {
            LagramMusicTrack t = chatPool.get(i);
            if (t == null || !seen.add(t.contentKey())) continue;
            String a = t.artist != null ? t.artist.trim().toLowerCase(Locale.ROOT) : "";
            if (!a.isEmpty() && preferredArtists.contains(a)) {
                matched.add(t);
            } else {
                rest.add(t);
            }
        }
        ArrayList<LagramMusicTrack> out = new ArrayList<>(limit);
        for (int i = 0; i < matched.size() && out.size() < limit; i++) out.add(matched.get(i));
        for (int i = 0; i < rest.size() && out.size() < limit; i++) out.add(rest.get(i));
        return out;
    }

    private static void addArtistToken(HashSet<String> set, String artist) {
        if (TextUtils.isEmpty(artist)) return;
        String low = artist.trim().toLowerCase(Locale.ROOT);
        if (low.length() >= 3 && !low.contains("unknown") && !low.contains("desconocido")) {
            set.add(low);
        }
    }

    private void scheduleSaveOnly() {
        ioHandler.removeCallbacks(saveRunnable);
        ioHandler.postDelayed(saveRunnable, SAVE_DEBOUNCE_MS);
    }

    private void scheduleSaveAndNotify() {
        scheduleSaveOnly();
        dispatchListenersCoalesced();
    }

    private void dispatchListenersCoalesced() {
        if (notifyPending.compareAndSet(false, true)) {
            AndroidUtilities.runOnUIThread(() -> {
                notifyPending.set(false);
                ArrayList<Runnable> copy;
                synchronized (listeners) {
                    if (listeners.isEmpty()) return;
                    copy = new ArrayList<>(listeners);
                }
                for (int i = 0; i < copy.size(); i++) {
                    try {
                        copy.get(i).run();
                    } catch (Throwable ignored) {
                    }
                }
            });
        }
    }

    private void loadFromDiskAsync() {
        synchronized (ioLock) {
            File source = storageFile.exists() ? storageFile : (legacyFile.exists() ? legacyFile : null);
            if (source == null) {
                loaded = true;
                return;
            }
            boolean migratedFromLegacy = (source == legacyFile);
            try {
                String raw = readUtf8(source);
                if (!TextUtils.isEmpty(raw)) {
                    JSONObject root = new JSONObject(raw);
                    ArrayList<LagramMusicTrack> parsedLiked = new ArrayList<>();
                    JSONArray likedArr = root.optJSONArray("liked");
                    if (likedArr != null) {
                        HashSet<String> seen = new HashSet<>();
                        for (int i = 0; i < likedArr.length(); i++) {
                            LagramMusicTrack t = LagramMusicTrack.fromJson(likedArr.optJSONObject(i));
                            if (t != null && seen.add(t.key())) parsedLiked.add(t);
                        }
                    }

                    ArrayList<Playlist> parsedPlaylists = new ArrayList<>();
                    long maxId = 0L;
                    JSONArray plArr = root.optJSONArray("playlists");
                    if (plArr != null) {
                        for (int i = 0; i < plArr.length(); i++) {
                            Playlist p = Playlist.fromJson(plArr.optJSONObject(i));
                            if (p != null && !p.isLiked()) {
                                parsedPlaylists.add(p);
                                if (p.id > maxId) maxId = p.id;
                            }
                        }
                    }

                    ArrayList<LagramMusicTrack> parsedRecent = new ArrayList<>();
                    JSONArray recArr = root.optJSONArray("recent");
                    if (recArr != null) {
                        HashSet<String> seen = new HashSet<>();
                        for (int i = 0; i < recArr.length() && parsedRecent.size() < MAX_RECENT; i++) {
                            LagramMusicTrack t = LagramMusicTrack.fromJson(recArr.optJSONObject(i));
                            if (t != null && seen.add(t.key())) parsedRecent.add(t);
                        }
                    }

                    HashMap<String, String> parsedLocals = new HashMap<>();
                    JSONObject locObj = root.optJSONObject("locals");
                    if (locObj != null) {
                        Iterator<String> it = locObj.keys();
                        while (it.hasNext()) {
                            String k = it.next();
                            String v = locObj.optString(k, null);
                            if (!TextUtils.isEmpty(v)) parsedLocals.put(k, v);
                        }
                    }

                    synchronized (this) {
                        // Mezclar preservando mutaciones hechas antes de terminar la carga inicial
                        if (liked.tracks.isEmpty()) {
                            liked.tracks.addAll(parsedLiked);
                        } else {
                            for (int i = 0; i < parsedLiked.size(); i++) {
                                LagramMusicTrack t = parsedLiked.get(i);
                                if (!liked.has(t.key())) liked.tracks.add(t);
                            }
                        }
                        if (playlists.isEmpty()) {
                            playlists.addAll(parsedPlaylists);
                        } else {
                            for (int i = 0; i < parsedPlaylists.size(); i++) {
                                Playlist p = parsedPlaylists.get(i);
                                if (findPlaylistLocked(p.id) == null) playlists.add(p);
                            }
                        }
                        nextPlaylistId = Math.max(nextPlaylistId, maxId + 1L);
                        if (recent.isEmpty()) {
                            recent.addAll(parsedRecent);
                        } else {
                            HashSet<String> existing = new HashSet<>();
                            for (int i = 0; i < recent.size(); i++) existing.add(recent.get(i).key());
                            for (int i = 0; i < parsedRecent.size() && recent.size() < MAX_RECENT; i++) {
                                LagramMusicTrack t = parsedRecent.get(i);
                                if (existing.add(t.key())) recent.add(t);
                            }
                        }
                        for (Map.Entry<String, String> e : parsedLocals.entrySet()) {
                            localPaths.putIfAbsent(e.getKey(), e.getValue());
                        }
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                loaded = true;
            }
            if (migratedFromLegacy) {
                writeToDiskSync();
            }
            dispatchListenersCoalesced();
        }
    }

    private void writeToDiskSync() {
        List<LagramMusicTrack> likedSnap;
        List<Playlist> playlistsSnap;
        List<LagramMusicTrack> recentSnap;
        Map<String, String> localsSnap;
        synchronized (this) {
            likedSnap = new ArrayList<>(liked.tracks);
            playlistsSnap = new ArrayList<>(playlists.size());
            for (int i = 0; i < playlists.size(); i++) {
                playlistsSnap.add(playlists.get(i).snapshot());
            }
            recentSnap = new ArrayList<>(recent);
            localsSnap = new HashMap<>(localPaths);
        }

        synchronized (ioLock) {
            try {
                File parent = storageFile.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                JSONObject root = new JSONObject();

                JSONArray likedArr = new JSONArray();
                for (int i = 0; i < likedSnap.size(); i++) likedArr.put(likedSnap.get(i).toJson());
                root.put("liked", likedArr);

                JSONArray plArr = new JSONArray();
                for (int i = 0; i < playlistsSnap.size(); i++) plArr.put(playlistsSnap.get(i).toJson());
                root.put("playlists", plArr);

                JSONArray recArr = new JSONArray();
                for (int i = 0; i < recentSnap.size(); i++) recArr.put(recentSnap.get(i).toJson());
                root.put("recent", recArr);

                JSONObject locObj = new JSONObject();
                for (Map.Entry<String, String> e : localsSnap.entrySet()) {
                    locObj.put(e.getKey(), e.getValue());
                }
                root.put("locals", locObj);

                byte[] bytes = root.toString().getBytes(StandardCharsets.UTF_8);
                File tmp = new File(parent, "lagram_music.json.tmp");
                try (FileOutputStream fos = new FileOutputStream(tmp)) {
                    fos.write(bytes);
                    fos.flush();
                    try {
                        fos.getFD().sync();
                    } catch (Throwable ignored) {
                    }
                }
                if (!tmp.renameTo(storageFile)) {
                    try (FileOutputStream fos = new FileOutputStream(storageFile)) {
                        fos.write(bytes);
                        fos.flush();
                        try {
                            fos.getFD().sync();
                        } catch (Throwable ignored) {
                        }
                    }
                    tmp.delete();
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
    }

    private static String readUtf8(File file) throws Exception {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
