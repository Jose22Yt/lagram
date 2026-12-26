package org.telegram.ui.Components.music;

import android.content.Context;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.ui.Components.music.MargyMusicModels.Playlist;
import org.telegram.ui.Components.music.MargyMusicModels.Track;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Almacen persistente del sistema de musica (`margy_music.json`).
 *
 * Administra:
 * - `liked` (Liked songs — con cache offline local opcional).
 * - `playlists` (crear, renombrar, eliminar, reordenar, agregar/quitar pistas).
 * - `recent` (historial reciente para recomendaciones).
 * - `locals` (mapa clave -> ruta local descargada para reproduccion offline).
 * - Recomendaciones locales "For you" basadas en artistas de tus likes + canciones de chats.
 */
public class MargyMusicStore {

    private static final String FILE_NAME = "margy_music.json";
    private static final int MAX_RECENT = 60;

    private static volatile MargyMusicStore instance;

    private final File storageFile;
    private final ArrayList<Playlist> playlists = new ArrayList<>();
    private final Playlist liked = new Playlist(MargyMusicModels.LIKED_PLAYLIST_ID, "Liked songs");
    private final ArrayList<Track> recent = new ArrayList<>();
    private final ConcurrentHashMap<String, String> locals = new ConcurrentHashMap<>();
    private final ArrayList<Runnable> listeners = new ArrayList<>();
    private long nextPlaylistId = 1L;
    private boolean loaded;

    private MargyMusicStore(Context context) {
        File dir = new File(context.getFilesDir(), "margy_music");
        if (!dir.exists()) dir.mkdirs();
        storageFile = new File(dir, FILE_NAME);
        load();
    }

    public static MargyMusicStore get(Context context) {
        if (instance == null) {
            synchronized (MargyMusicStore.class) {
                if (instance == null) {
                    instance = new MargyMusicStore(context.getApplicationContext());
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

    private final Runnable saveRunnable = this::save;

    private void saveAsync() {
        Utilities.globalQueue.cancelRunnable(saveRunnable);
        Utilities.globalQueue.postRunnable(saveRunnable);
    }

    private void notifyChanged() {
        saveAsync();
        ArrayList<Runnable> copy;
        synchronized (listeners) {
            copy = new ArrayList<>(listeners);
        }
        AndroidUtilities.runOnUIThread(() -> {
            for (int i = 0; i < copy.size(); i++) {
                copy.get(i).run();
            }
        });
    }

    public synchronized Playlist getLiked() {
        return liked;
    }

    public synchronized List<Playlist> getPlaylists() {
        return Collections.unmodifiableList(new ArrayList<>(playlists));
    }

    public synchronized List<Track> getRecent() {
        return Collections.unmodifiableList(new ArrayList<>(recent));
    }

    public synchronized Playlist getPlaylistById(long id) {
        if (id == MargyMusicModels.LIKED_PLAYLIST_ID) return liked;
        for (int i = 0; i < playlists.size(); i++) {
            if (playlists.get(i).id == id) return playlists.get(i);
        }
        return null;
    }

    public synchronized boolean isLiked(Track track) {
        return track != null && liked.has(track);
    }

    /** Alterna Me gusta y devuelve `true` si quedo en `Liked songs`. */
    public boolean toggleLike(Track track) {
        if (track == null) return false;
        boolean nowLiked;
        synchronized (this) {
            if (liked.has(track)) {
                liked.remove(track.key());
                nowLiked = false;
            } else {
                liked.tracks.add(0, track);
                nowLiked = true;
            }
        }
        notifyChanged();
        return nowLiked;
    }

    public Playlist createPlaylist(String name) {
        String clean = name != null ? name.trim() : "";
        if (clean.isEmpty()) return null;
        Playlist p;
        synchronized (this) {
            p = new Playlist(nextPlaylistId++, clean);
            playlists.add(p);
        }
        notifyChanged();
        return p;
    }

    public void renamePlaylist(Playlist p, String newName) {
        if (p == null || p.isLiked() || newName == null || newName.trim().isEmpty()) return;
        synchronized (this) {
            p.name = newName.trim();
        }
        notifyChanged();
    }

    public void deletePlaylist(Playlist p) {
        if (p == null || p.isLiked()) return;
        boolean removed;
        synchronized (this) {
            removed = playlists.remove(p);
        }
        if (removed) {
            notifyChanged();
        }
    }

    public boolean add(Playlist p, Track track) {
        if (p == null || track == null) return false;
        synchronized (this) {
            if (p.has(track)) return false;
            p.tracks.add(0, track);
        }
        notifyChanged();
        return true;
    }

    public boolean remove(Playlist p, Track track) {
        if (p == null || track == null) return false;
        String k = track.key();
        boolean removed = false;
        synchronized (this) {
            for (int i = 0; i < p.tracks.size(); i++) {
                if (k.equals(p.tracks.get(i).key())) {
                    p.tracks.remove(i);
                    removed = true;
                    break;
                }
            }
        }
        if (removed) {
            notifyChanged();
        }
        return removed;
    }

    public void pushRecent(Track track) {
        if (track == null) return;
        String k = track.key();
        synchronized (this) {
            for (int i = recent.size() - 1; i >= 0; i--) {
                if (k.equals(recent.get(i).key())) recent.remove(i);
            }
            recent.add(0, track);
            while (recent.size() > MAX_RECENT) {
                recent.remove(recent.size() - 1);
            }
        }
        notifyChanged();
    }

    public void setLocalPath(Track track, String absolutePath) {
        if (track == null) return;
        synchronized (this) {
            track.localPath = absolutePath;
            if (absolutePath != null && !absolutePath.isEmpty()) {
                locals.put(track.key(), absolutePath);
            } else {
                locals.remove(track.key());
            }
        }
        saveAsync();
    }

    public synchronized String getLocalPath(Track track) {
        return track == null ? null : locals.get(track.key());
    }

    /**
     * Recomendaciones locales "For you": cuando el usuario tiene >= 2 likes,
     * sugiere pistas de `chatTracks` del mismo artista o palabras clave del titulo
     * que aun no esten en `liked`.
     */
    public synchronized ArrayList<Track> buildLocalForYou(List<Track> chatTracks, int maxCount) {
        ArrayList<Track> out = new ArrayList<>();
        if (liked.tracks.size() < 2 || chatTracks == null || chatTracks.isEmpty()) {
            return out;
        }
        HashSet<String> artists = new HashSet<>();
        for (Track t : liked.tracks) {
            if (t.artist != null) {
                String a = t.artist.trim().toLowerCase();
                if (a.length() >= 3 && !a.contains("desconocido") && !a.contains("unknown")) {
                    artists.add(a);
                }
            }
        }
        for (Track candidate : chatTracks) {
            if (out.size() >= maxCount) break;
            if (candidate == null || liked.has(candidate)) continue;
            String ca = candidate.artist != null ? candidate.artist.trim().toLowerCase() : "";
            if (ca.isEmpty()) continue;
            boolean match = false;
            for (String a : artists) {
                if (ca.contains(a) || a.contains(ca)) {
                    match = true;
                    break;
                }
            }
            if (match) out.add(candidate);
        }
        return out;
    }

    public synchronized void load() {
        if (loaded) return;
        loaded = true;
        if (!storageFile.exists()) return;
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (FileInputStream fis = new FileInputStream(storageFile)) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
            }

            JSONObject root = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            JSONObject locObj = root.optJSONObject("locals");
            if (locObj != null) {
                Iterator<String> it = locObj.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    locals.put(k, locObj.optString(k, ""));
                }
            }

            playlists.clear();
            JSONArray pArr = root.optJSONArray("playlists");
            if (pArr != null) {
                for (int i = 0; i < pArr.length(); i++) {
                    Playlist p = Playlist.fromJson(pArr.optJSONObject(i));
                    if (p != null) {
                        playlists.add(p);
                        if (p.id >= nextPlaylistId) nextPlaylistId = p.id + 1L;
                    }
                }
            }

            liked.tracks.clear();
            JSONArray lArr = root.optJSONArray("liked");
            if (lArr != null) {
                for (int i = 0; i < lArr.length(); i++) {
                    Track t = Track.fromJson(lArr.optJSONObject(i));
                    if (t != null) liked.tracks.add(t);
                }
            }

            recent.clear();
            JSONArray rArr = root.optJSONArray("recent");
            if (rArr != null) {
                for (int i = 0; i < rArr.length(); i++) {
                    Track t = Track.fromJson(rArr.optJSONObject(i));
                    if (t != null) recent.add(t);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public synchronized void save() {
        try {
            JSONObject root = new JSONObject();
            JSONArray pArr = new JSONArray();
            for (int i = 0; i < playlists.size(); i++) {
                pArr.put(playlists.get(i).toJson());
            }
            root.put("playlists", pArr);

            JSONArray lArr = new JSONArray();
            for (int i = 0; i < liked.tracks.size(); i++) {
                lArr.put(liked.tracks.get(i).toJson());
            }
            root.put("liked", lArr);

            JSONArray rArr = new JSONArray();
            for (int i = 0; i < recent.size(); i++) {
                rArr.put(recent.get(i).toJson());
            }
            root.put("recent", rArr);

            JSONObject locObj = new JSONObject();
            for (Map.Entry<String, String> e : locals.entrySet()) {
                locObj.put(e.getKey(), e.getValue());
            }
            root.put("locals", locObj);

            byte[] payload = root.toString().getBytes(StandardCharsets.UTF_8);
            File tmp = new File(storageFile.getParentFile(), FILE_NAME + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(payload);
                fos.flush();
            }
            if (!tmp.renameTo(storageFile)) {
                try (FileOutputStream fallback = new FileOutputStream(storageFile)) {
                    fallback.write(payload);
                    fallback.flush();
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
