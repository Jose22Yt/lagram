package org.telegram.ui.Components.music;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Modelos de datos y esquema JSON exacto de `MargyMusic$Track` y `MargyMusic$Playlist`
 * extraidos de `classes4.dex` (`margy_music.json`).
 */
public final class MargyMusicModels {

    public static final long LIKED_PLAYLIST_ID = 0L;

    /** Tipos MIME de audio aceptados por `MargyMusic`. */
    public static final String[] SUPPORTED_MIMES = {
            "audio/mpeg",
            "audio/mp4",
            "audio/aac",
            "audio/ogg",
            "audio/webm"
    };

    private MargyMusicModels() {}

    /** Representa una cancion de Telegram (`tg`) o de una fuente externa (`external`). */
    public static final class Track {
        // Campos Telegram
        public int account;
        public long dialogId;
        public int messageId;
        public String messageBase64; // clave JSON 'b' en el APK original

        // Campos externos / metadatos
        public String source;        // 's' (null/vacio/"tg" => pista de Telegram)
        public String extId;         // 'x'
        public String title;         // 't'
        public String artist;        // 'p'
        public int durationSec;      // 'u'
        public String coverUrl;      // 'c'
        public String streamUrl;     // 'w'
        public String localPath;     // 'l' (copia offline)

        public Track() {}

        public static Track fromTelegram(int account, long dialogId, int messageId,
                                         String title, String artist, int durationSec) {
            Track t = new Track();
            t.source = "tg";
            t.account = account;
            t.dialogId = dialogId;
            t.messageId = messageId;
            t.title = title != null ? title : "";
            t.artist = artist != null ? artist : "Artista desconocido";
            t.durationSec = Math.max(0, durationSec);
            return t;
        }

        public static Track fromExternal(String source, String extId, String title,
                                         String artist, int durationSec, String coverUrl, String streamUrl) {
            Track t = new Track();
            t.source = source;
            t.extId = extId;
            t.title = title != null ? title : "";
            t.artist = artist != null ? artist : "";
            t.durationSec = Math.max(0, durationSec);
            t.coverUrl = coverUrl;
            t.streamUrl = streamUrl;
            return t;
        }

        public boolean isExternal() {
            return source != null && !source.isEmpty() && !"tg".equals(source);
        }

        public String key() {
            if (isExternal()) {
                return source + ":" + (extId != null ? extId : title);
            }
            return "tg:" + account + "_" + dialogId + "_" + messageId;
        }

        public File localFile() {
            if (localPath == null || localPath.isEmpty()) return null;
            File f = new File(localPath);
            return f.exists() ? f : null;
        }

        public String formatDuration() {
            int m = Math.max(0, durationSec) / 60;
            int s = Math.max(0, durationSec) % 60;
            return m + ":" + (s < 10 ? "0" + s : String.valueOf(s));
        }

        public JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            if (isExternal()) {
                o.put("s", source);
                o.put("x", extId != null ? extId : "");
                o.put("t", title != null ? title : "");
                o.put("p", artist != null ? artist : "");
                o.put("u", durationSec);
                if (coverUrl != null) o.put("c", coverUrl);
                if (streamUrl != null) o.put("w", streamUrl);
            } else {
                o.put("a", account);
                o.put("d", dialogId);
                o.put("m", messageId);
                if (messageBase64 != null) o.put("b", messageBase64);
                if (title != null && !title.isEmpty()) o.put("t", title);
                if (artist != null && !artist.isEmpty()) o.put("p", artist);
                if (durationSec > 0) o.put("u", durationSec);
            }
            File lf = localFile();
            if (lf != null) o.put("l", lf.getAbsolutePath());
            return o;
        }

        public static Track fromJson(JSONObject o) {
            if (o == null) return null;
            Track t = new Track();
            if (!o.isNull("s") && !"tg".equals(o.optString("s", "")) && o.has("x")) {
                t.source = o.optString("s", "");
                t.extId = o.optString("x", "");
                t.title = o.optString("t", "");
                t.artist = o.optString("p", "");
                t.durationSec = Math.max(0, o.optInt("u", 0));
                t.coverUrl = !o.isNull("c") ? o.optString("c", null) : null;
                t.streamUrl = !o.isNull("w") ? o.optString("w", null) : null;
            } else {
                t.source = "tg";
                t.account = o.optInt("a", 0);
                t.dialogId = o.optLong("d", 0L);
                t.messageId = o.optInt("m", 0);
                t.messageBase64 = !o.isNull("b") ? o.optString("b", null) : null;
                t.title = o.optString("t", "");
                t.artist = o.optString("p", "Artista desconocido");
                t.durationSec = Math.max(0, o.optInt("u", 0));
            }
            t.localPath = !o.isNull("l") ? o.optString("l", null) : null;
            return t;
        }
    }

    /** Playlist del usuario (o la lista especial `Liked songs`). */
    public static final class Playlist {
        public long id;
        public String name;
        public final ArrayList<Track> tracks = new ArrayList<>();

        public Playlist(long id, String name) {
            this.id = id;
            this.name = name != null ? name : "";
        }

        public boolean isLiked() {
            return id == LIKED_PLAYLIST_ID;
        }

        public boolean has(String key) {
            if (key == null) return false;
            for (int i = 0; i < tracks.size(); i++) {
                if (key.equals(tracks.get(i).key())) return true;
            }
            return false;
        }

        public boolean has(Track track) {
            return track != null && has(track.key());
        }

        public boolean remove(String key) {
            if (key == null) return false;
            for (int i = 0; i < tracks.size(); i++) {
                if (key.equals(tracks.get(i).key())) {
                    tracks.remove(i);
                    return true;
                }
            }
            return false;
        }

        public JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", name);
            JSONArray arr = new JSONArray();
            for (int i = 0; i < tracks.size(); i++) {
                arr.put(tracks.get(i).toJson());
            }
            o.put("tracks", arr);
            return o;
        }

        public static Playlist fromJson(JSONObject o) {
            if (o == null) return null;
            Playlist p = new Playlist(o.optLong("id", 0L), o.optString("name", ""));
            JSONArray arr = o.optJSONArray("tracks");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    Track t = Track.fromJson(arr.optJSONObject(i));
                    if (t != null) p.tracks.add(t);
                }
            }
            return p;
        }
    }

    /**
     * Interfaz opcional para conectar un proveedor de busqueda/recomendaciones externo
     * (reemplaza limpiamente al puente Chaquopy Python `margy_music_online.pyc` del APK).
     */
    public interface OnlineProvider {
        interface ResultCallback {
            void onResult(List<Track> tracks, String error);
        }
        void search(String query, int limit, ResultCallback cb);
        default void search(String query, String sourceFilter, int limit, ResultCallback cb) {
            search(query, limit, cb);
        }
        void recommend(List<Track> likedSeeds, int limit, ResultCallback cb);
    }

    /**
     * Puente con el reproductor real de Lagram (`MediaController`).
     */
    public interface PlaybackHost {
        void playQueue(List<Track> queue, int startIndex);
        void togglePlayPause();
        default void stopPlayback() {}
        void next();
        void previous();
        void seekTo(float progress01);
        boolean isPlaying();
        float getProgress();
        long getDurationMs();
        Track getCurrentTrack();
        void openInChat(Track track);
        void onTrackMoreMenu(Track track, android.view.View anchor);

        default void playQueue(List<Track> queue, int startIndex, String sourceLabel) {
            playQueue(queue, startIndex);
        }

        default List<Track> getQueue() {
            return java.util.Collections.emptyList();
        }

        default int getCurrentQueueIndex() {
            return -1;
        }

        default void playQueueIndex(int index) {}

        default String getQueueSourceLabel() {
            return null;
        }

        default boolean isShuffleEnabled() {
            return false;
        }

        default void toggleShuffle() {}

        default int getRepeatMode() {
            return 0;
        }

        default void cycleRepeatMode() {}

        default org.telegram.messenger.MessageObject resolveMessageObject(Track track) {
            return null;
        }
    }
}
