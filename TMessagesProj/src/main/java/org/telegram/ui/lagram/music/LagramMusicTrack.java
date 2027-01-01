package org.telegram.ui.lagram.music;

import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * Modelos livianos y nativos del sistema de música de Lagram:
 * - {@link LagramMusicTrack}: pista de Telegram o externa (SoundCloud, YouTube Music, Deezer, iTunes),
 *   sin I/O de disco en {@code toJson()} ni serialización Base64 en memoria caliente.
 * - {@link Playlist}: lista de reproducción o Favoritas (id = {@link #LIKED_PLAYLIST_ID}).
 * - Mantiene 100% compatibilidad con el esquema JSON guardado previamente.
 */
public final class LagramMusicTrack {

    public static final String SOURCE_TELEGRAM = "tg";

    public final String source;
    public final int account;
    public final long dialogId;
    public final int messageId;
    public final long documentId;
    public final String messageBase64;
    public final String extId;
    public final String title;
    public final String artist;
    public final int durationSec;
    public final String coverUrl;
    public final String streamUrl;
    public volatile String localPath;

    private transient String cachedKey;
    private transient String cachedContentKey;

    private LagramMusicTrack(
            String source,
            int account,
            long dialogId,
            int messageId,
            long documentId,
            String messageBase64,
            String extId,
            String title,
            String artist,
            int durationSec,
            String coverUrl,
            String streamUrl,
            String localPath
    ) {
        this.source = source != null ? source : "";
        this.account = account;
        this.dialogId = dialogId;
        this.messageId = messageId;
        this.documentId = documentId;
        this.messageBase64 = messageBase64;
        this.extId = extId != null ? extId : "";
        this.title = title != null ? title : "";
        this.artist = artist != null ? artist : "";
        this.durationSec = Math.max(0, durationSec);
        this.coverUrl = coverUrl;
        this.streamUrl = streamUrl;
        this.localPath = localPath;
    }

    public static LagramMusicTrack fromTelegram(
            int account,
            long dialogId,
            int messageId,
            long documentId,
            String title,
            String artist,
            int durationSec
    ) {
        return fromTelegram(account, dialogId, messageId, documentId, title, artist, durationSec, null);
    }

    public static LagramMusicTrack fromTelegram(
            int account,
            long dialogId,
            int messageId,
            long documentId,
            String title,
            String artist,
            int durationSec,
            String messageBase64
    ) {
        return new LagramMusicTrack(
                SOURCE_TELEGRAM, account, dialogId, messageId, documentId,
                messageBase64, "", title, artist, durationSec, null, null, null
        );
    }

    public static LagramMusicTrack fromMessageObject(MessageObject mo) {
        if (mo == null) return null;
        TLRPC.Document doc = mo.getDocument();
        long docId = doc != null ? doc.id : 0L;
        String t = mo.getMusicTitle();
        String a = mo.getMusicAuthor();
        int dur = Math.max(0, (int) Math.round(mo.getDuration()));
        return new LagramMusicTrack(
                SOURCE_TELEGRAM,
                mo.currentAccount,
                mo.getDialogId(),
                mo.getId(),
                docId,
                null,
                "",
                t != null ? t.trim() : "",
                a != null ? a.trim() : "",
                dur,
                null,
                null,
                null
        );
    }

    public static LagramMusicTrack fromExternal(
            String source,
            String extId,
            String title,
            String artist,
            int durationSec,
            String coverUrl,
            String streamUrl
    ) {
        return new LagramMusicTrack(
                source, 0, 0L, 0, 0L,
                null, extId, title, artist, durationSec, coverUrl, streamUrl, null
        );
    }

    public boolean isExternal() {
        return !TextUtils.isEmpty(source) && !SOURCE_TELEGRAM.equals(source);
    }

    boolean matchesTelegram(int account, long dialogId, int messageId) {
        return SOURCE_TELEGRAM.equals(source) && this.account == account
                && this.dialogId == dialogId && this.messageId == messageId;
    }

    public String key() {
        if (cachedKey == null) {
            if (isExternal()) {
                cachedKey = source + ":" + (!TextUtils.isEmpty(extId) ? extId : title);
            } else {
                cachedKey = "tg:" + account + "_" + dialogId + "_" + messageId;
            }
        }
        return cachedKey;
    }

    public String contentKey() {
        if (cachedContentKey == null) {
            if (isExternal()) {
                if (!TextUtils.isEmpty(extId)) {
                    cachedContentKey = source + ":" + extId;
                } else {
                    cachedContentKey = source + ":meta:" + norm(title) + "|" + norm(artist) + "|" + durationSec;
                }
            } else if (documentId != 0L) {
                cachedContentKey = "doc:" + documentId;
            } else if (durationSec > 0 && !TextUtils.isEmpty(title)) {
                cachedContentKey = "meta:" + norm(title) + "|" + norm(artist) + "|" + durationSec;
            } else {
                cachedContentKey = key();
            }
        }
        return cachedContentKey;
    }

    private static String norm(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    public File localFile() {
        String lp = localPath;
        if (TextUtils.isEmpty(lp)) return null;
        File f = new File(lp);
        return f.exists() && f.length() > 0 ? f : null;
    }

    public String formatDuration() {
        int s = Math.max(0, durationSec);
        int m = s / 60;
        int r = s % 60;
        return m + ":" + (r < 10 ? "0" + r : String.valueOf(r));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LagramMusicTrack)) return false;
        return key().equals(((LagramMusicTrack) o).key());
    }

    @Override
    public int hashCode() {
        return key().hashCode();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        if (isExternal()) {
            o.put("s", source);
            o.put("x", extId);
            o.put("t", title);
            o.put("p", artist);
            o.put("u", durationSec);
            if (!TextUtils.isEmpty(coverUrl)) o.put("c", coverUrl);
            if (!TextUtils.isEmpty(streamUrl)) o.put("w", streamUrl);
        } else {
            o.put("a", account);
            o.put("d", dialogId);
            o.put("m", messageId);
            if (documentId != 0L) o.put("docId", documentId);
            if (!TextUtils.isEmpty(messageBase64)) o.put("b", messageBase64);
            o.put("t", title);
            o.put("p", artist);
            o.put("u", durationSec);
        }
        String lp = localPath;
        if (!TextUtils.isEmpty(lp)) {
            o.put("l", lp);
        }
        return o;
    }

    public static LagramMusicTrack fromJson(JSONObject o) {
        if (o == null) return null;
        if (!o.isNull("s") && !SOURCE_TELEGRAM.equals(o.optString("s", "")) && o.has("x")) {
            return new LagramMusicTrack(
                    o.optString("s", ""),
                    0, 0L, 0, 0L,
                    null,
                    o.optString("x", ""),
                    o.optString("t", ""),
                    o.optString("p", ""),
                    o.optInt("u", 0),
                    o.isNull("c") ? null : o.optString("c", null),
                    o.isNull("w") ? null : o.optString("w", null),
                    o.isNull("l") ? null : o.optString("l", null)
            );
        }
        return new LagramMusicTrack(
                SOURCE_TELEGRAM,
                o.optInt("a", 0),
                o.optLong("d", 0L),
                o.optInt("m", 0),
                o.optLong("docId", 0L),
                o.isNull("b") ? null : o.optString("b", null),
                "",
                o.optString("t", ""),
                o.optString("p", ""),
                o.optInt("u", 0),
                null,
                null,
                o.isNull("l") ? null : o.optString("l", null)
        );
    }

    public static final class Playlist {
        public static final long LIKED_PLAYLIST_ID = 0L;

        public final long id;
        public String name;
        public final ArrayList<LagramMusicTrack> tracks = new ArrayList<>();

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
                LagramMusicTrack t = tracks.get(i);
                if (t != null && key.equals(t.key())) return true;
            }
            return false;
        }

        public boolean has(LagramMusicTrack track) {
            return track != null && has(track.key());
        }

        public boolean remove(String key) {
            if (key == null) return false;
            for (int i = tracks.size() - 1; i >= 0; i--) {
                LagramMusicTrack t = tracks.get(i);
                if (t != null && key.equals(t.key())) {
                    tracks.remove(i);
                    return true;
                }
            }
            return false;
        }

        public Playlist snapshot() {
            Playlist copy = new Playlist(id, name);
            copy.tracks.addAll(tracks);
            return copy;
        }

        public JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", name);
            JSONArray arr = new JSONArray();
            for (int i = 0; i < tracks.size(); i++) {
                LagramMusicTrack t = tracks.get(i);
                if (t != null) arr.put(t.toJson());
            }
            o.put("tracks", arr);
            return o;
        }

        public static Playlist fromJson(JSONObject o) {
            if (o == null) return null;
            Playlist p = new Playlist(o.optLong("id", 0L), o.optString("name", ""));
            JSONArray arr = o.optJSONArray("tracks");
            if (arr != null) {
                HashSet<String> seen = new HashSet<>();
                for (int i = 0; i < arr.length(); i++) {
                    LagramMusicTrack t = LagramMusicTrack.fromJson(arr.optJSONObject(i));
                    if (t != null && seen.add(t.key())) {
                        p.tracks.add(t);
                    }
                }
            }
            return p;
        }
    }

    public interface OnlineProvider {
        interface ResultCallback {
            void onResult(List<LagramMusicTrack> tracks, String error);
        }

        long search(String query, String sourceFilter, int limit, ResultCallback cb);

        long recommend(List<LagramMusicTrack> likedSeeds, int limit, ResultCallback cb);
    }
}
