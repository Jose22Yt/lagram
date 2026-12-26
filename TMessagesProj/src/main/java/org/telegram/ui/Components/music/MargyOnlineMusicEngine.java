package org.telegram.ui.Components.music;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.music.MargyMusicModels.OnlineProvider;
import org.telegram.ui.Components.music.MargyMusicModels.Track;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Motor puro Java de búsqueda, recomendaciones y resolución de stream para
 * SoundCloud (`api-v2`), YouTube Music (`Innertube WEB_REMIX`) y fallback confiable
 * de catálogo (Deezer / iTunes) — sin dependencias Python/Chaquopy.
 */
public final class MargyOnlineMusicEngine implements OnlineProvider {

    public static final String SOURCE_SOUNDCLOUD = "sc";
    public static final String SOURCE_YOUTUBE_MUSIC = "ytm";
    public static final String SOURCE_ITUNES = "itunes";
    public static final String SOURCE_DEEZER = "deezer";

    public interface StreamCallback {
        void onResolved(String streamUrl, String error);
    }

    private static final String UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
    private static final long CLIENT_ID_TTL_MS = 6L * 60L * 60L * 1000L;

    private static volatile MargyOnlineMusicEngine instance;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile String cachedSoundCloudClientId;
    private volatile long cachedClientIdAtMs;

    private MargyOnlineMusicEngine() {}

    public static MargyOnlineMusicEngine get() {
        if (instance == null) {
            synchronized (MargyOnlineMusicEngine.class) {
                if (instance == null) {
                    instance = new MargyOnlineMusicEngine();
                }
            }
        }
        return instance;
    }

    @Override
    public void search(String query, int limit, ResultCallback cb) {
        search(query, null, limit, cb);
    }

    @Override
    public void search(final String query, final String sourceFilter, final int limit, final ResultCallback cb) {
        if (cb == null) return;
        final String q = query != null ? query.trim() : "";
        if (q.isEmpty()) {
            postResult(cb, Collections.<Track>emptyList(), null);
            return;
        }
        final int maxItems = Math.max(5, Math.min(30, limit));
        Utilities.globalQueue.postRunnable(() -> {
            try {
                ArrayList<Track> out = new ArrayList<>();
                if (SOURCE_SOUNDCLOUD.equals(sourceFilter)) {
                    out.addAll(searchSoundCloudSync(q, maxItems));
                    if (out.isEmpty()) {
                        out.addAll(searchDeezerSync(q, maxItems, SOURCE_SOUNDCLOUD));
                    }
                } else if (SOURCE_YOUTUBE_MUSIC.equals(sourceFilter)) {
                    out.addAll(searchYouTubeMusicSync(q, maxItems));
                    if (out.isEmpty()) {
                        out.addAll(searchItunesSync(q, maxItems, SOURCE_YOUTUBE_MUSIC));
                    }
                } else {
                    int half = Math.max(4, maxItems / 2);
                    List<Track> sc = searchSoundCloudSync(q, half);
                    List<Track> ytm = searchYouTubeMusicSync(q, half);
                    int n = Math.max(sc.size(), ytm.size());
                    for (int i = 0; i < n && out.size() < maxItems; i++) {
                        if (i < sc.size()) out.add(sc.get(i));
                        if (i < ytm.size() && out.size() < maxItems) out.add(ytm.get(i));
                    }
                    if (out.isEmpty()) {
                        out.addAll(searchDeezerSync(q, maxItems, SOURCE_DEEZER));
                    }
                    if (out.isEmpty()) {
                        out.addAll(searchItunesSync(q, maxItems, SOURCE_ITUNES));
                    }
                }
                postResult(cb, deduplicate(out, maxItems), null);
            } catch (Throwable e) {
                postResult(cb, Collections.<Track>emptyList(), e.getMessage());
            }
        });
    }

    @Override
    public void recommend(final List<Track> likedSeeds, final int limit, final ResultCallback cb) {
        if (cb == null) return;
        final int maxItems = Math.max(6, Math.min(20, limit));
        Utilities.globalQueue.postRunnable(() -> {
            try {
                HashSet<String> seenKeys = new HashSet<>();
                ArrayList<String> artistQueries = new ArrayList<>();
                if (likedSeeds != null) {
                    for (Track t : likedSeeds) {
                        if (t == null) continue;
                        seenKeys.add(normTitleKey(t.title, t.artist));
                        if (!TextUtils.isEmpty(t.artist)) {
                            String a = t.artist.trim();
                            String low = a.toLowerCase();
                            if (a.length() >= 3 && !low.contains("unknown") && !low.contains("desconocido")
                                    && !artistQueries.contains(a)) {
                                artistQueries.add(a);
                            }
                        }
                    }
                }
                if (artistQueries.isEmpty()) {
                    artistQueries.add("Avicii");
                    artistQueries.add("Daft Punk");
                    artistQueries.add("The Weeknd");
                }
                Collections.shuffle(artistQueries);
                int queryCount = Math.min(3, artistQueries.size());
                int perQuery = Math.max(4, (maxItems + queryCount - 1) / queryCount + 2);

                ArrayList<Track> collected = new ArrayList<>();
                for (int i = 0; i < queryCount; i++) {
                    String q = artistQueries.get(i);
                    List<Track> batch = searchDeezerSync(q, perQuery, SOURCE_DEEZER);
                    if (batch.isEmpty()) {
                        batch = searchItunesSync(q, perQuery, SOURCE_ITUNES);
                    }
                    for (Track tr : batch) {
                        String nk = normTitleKey(tr.title, tr.artist);
                        if (!seenKeys.contains(nk)) {
                            seenKeys.add(nk);
                            collected.add(tr);
                        }
                    }
                }
                Collections.shuffle(collected);
                if (collected.size() > maxItems) {
                    collected = new ArrayList<>(collected.subList(0, maxItems));
                }
                postResult(cb, collected, null);
            } catch (Throwable e) {
                postResult(cb, Collections.<Track>emptyList(), e.getMessage());
            }
        });
    }

    /**
     * Resuelve la URL reproducible directa de una pista externa (SoundCloud, YouTube Music, Deezer o iTunes).
     */
    public void resolveStreamUrl(final Track track, final StreamCallback cb) {
        if (cb == null) return;
        if (track == null) {
            postStream(cb, null, "empty_track");
            return;
        }
        // Si ya es una URL directa de audio (Deezer / iTunes / MP3 / M4A)
        if (!TextUtils.isEmpty(track.streamUrl)
                && !track.streamUrl.contains("api-v2.soundcloud.com/media/")
                && !track.streamUrl.startsWith("ytm://")) {
            postStream(cb, track.streamUrl, null);
            return;
        }

        Utilities.globalQueue.postRunnable(() -> {
            try {
                String resolved = null;
                if (SOURCE_SOUNDCLOUD.equals(track.source) && !TextUtils.isEmpty(track.streamUrl)
                        && track.streamUrl.contains("api-v2.soundcloud.com/media/")) {
                    resolved = resolveSoundCloudMediaUrlSync(track.streamUrl);
                } else if (SOURCE_YOUTUBE_MUSIC.equals(track.source) && !TextUtils.isEmpty(track.extId)) {
                    resolved = resolveYouTubeAudioUrlSync(track.extId);
                }

                // Fallback limpio por título + artista vía Deezer/iTunes para que nunca quede mudo
                if (TextUtils.isEmpty(resolved)) {
                    String q = ((track.artist != null ? track.artist : "") + " " + (track.title != null ? track.title : "")).trim();
                    if (!q.isEmpty()) {
                        List<Track> fb = searchDeezerSync(q, 2, SOURCE_DEEZER);
                        if (!fb.isEmpty() && !TextUtils.isEmpty(fb.get(0).streamUrl)) {
                            resolved = fb.get(0).streamUrl;
                        } else {
                            List<Track> fb2 = searchItunesSync(q, 2, SOURCE_ITUNES);
                            if (!fb2.isEmpty() && !TextUtils.isEmpty(fb2.get(0).streamUrl)) {
                                resolved = fb2.get(0).streamUrl;
                            }
                        }
                    }
                }

                if (!TextUtils.isEmpty(resolved)) {
                    postStream(cb, resolved, null);
                } else {
                    postStream(cb, null, "stream_unavailable");
                }
            } catch (Throwable e) {
                postStream(cb, null, e.getMessage());
            }
        });
    }

    // ---- SoundCloud api-v2 ----

    private String ensureSoundCloudClientIdSync() {
        long now = System.currentTimeMillis();
        if (!TextUtils.isEmpty(cachedSoundCloudClientId) && (now - cachedClientIdAtMs) < CLIENT_ID_TTL_MS) {
            return cachedSoundCloudClientId;
        }
        try {
            String html = httpGet("https://soundcloud.com/");
            if (TextUtils.isEmpty(html)) return null;
            Pattern scriptPat = Pattern.compile("src=\"(https://a-v2\\.sndcdn\\.com/assets/[^\"]+\\.js)\"");
            Matcher m = scriptPat.matcher(html);
            ArrayList<String> scripts = new ArrayList<>();
            while (m.find()) {
                scripts.add(m.group(1));
            }
            Pattern cidPat = Pattern.compile("client_id\\s*[:=]\\s*\"([a-zA-Z0-9]{24,40})\"");
            for (int i = scripts.size() - 1; i >= Math.max(0, scripts.size() - 4); i--) {
                String js = httpGet(scripts.get(i));
                if (TextUtils.isEmpty(js)) continue;
                Matcher cm = cidPat.matcher(js);
                if (cm.find()) {
                    cachedSoundCloudClientId = cm.group(1);
                    cachedClientIdAtMs = now;
                    return cachedSoundCloudClientId;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private List<Track> searchSoundCloudSync(String query, int limit) {
        ArrayList<Track> out = new ArrayList<>();
        try {
            String cid = ensureSoundCloudClientIdSync();
            if (TextUtils.isEmpty(cid)) return out;
            String url = "https://api-v2.soundcloud.com/search/tracks?q="
                    + URLEncoder.encode(query, "UTF-8")
                    + "&client_id=" + URLEncoder.encode(cid, "UTF-8")
                    + "&limit=" + limit;
            String body = httpGet(url);
            if (TextUtils.isEmpty(body)) return out;
            JSONObject root = new JSONObject(body);
            JSONArray col = root.optJSONArray("collection");
            if (col == null) return out;
            for (int i = 0; i < col.length(); i++) {
                JSONObject item = col.optJSONObject(i);
                if (item == null) continue;
                String id = String.valueOf(item.optLong("id", 0L));
                String title = item.optString("title", "").trim();
                if (title.isEmpty()) continue;
                JSONObject user = item.optJSONObject("user");
                String artist = user != null ? user.optString("username", "").trim() : "";
                int durSec = Math.max(0, (int) (item.optLong("duration", 0L) / 1000L));
                String art = optStr(item, "artwork_url");
                if (TextUtils.isEmpty(art) && user != null) {
                    art = optStr(user, "avatar_url");
                }
                if (!TextUtils.isEmpty(art)) {
                    art = art.replace("-large.", "-t500x500.");
                }
                String transcodingUrl = null;
                JSONObject media = item.optJSONObject("media");
                JSONArray transcodings = media != null ? media.optJSONArray("transcodings") : null;
                if (transcodings != null) {
                    for (int j = 0; j < transcodings.length(); j++) {
                        JSONObject tr = transcodings.optJSONObject(j);
                        if (tr == null) continue;
                        JSONObject fmt = tr.optJSONObject("format");
                        String proto = fmt != null ? fmt.optString("protocol", "") : "";
                        String u = tr.optString("url", "");
                        if ("progressive".equals(proto) && !u.isEmpty()) {
                            transcodingUrl = u;
                            break;
                        }
                        if (transcodingUrl == null && !u.isEmpty()) {
                            transcodingUrl = u;
                        }
                    }
                }
                out.add(Track.fromExternal(SOURCE_SOUNDCLOUD, id, title, artist, durSec, art, transcodingUrl));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private String resolveSoundCloudMediaUrlSync(String transcodingUrl) {
        try {
            String cid = ensureSoundCloudClientIdSync();
            if (TextUtils.isEmpty(cid)) return null;
            String sep = transcodingUrl.contains("?") ? "&" : "?";
            String body = httpGet(transcodingUrl + sep + "client_id=" + URLEncoder.encode(cid, "UTF-8"));
            if (TextUtils.isEmpty(body)) return null;
            JSONObject obj = new JSONObject(body);
            return obj.optString("url", null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ---- YouTube Music Innertube WEB_REMIX ----

    private List<Track> searchYouTubeMusicSync(String query, int limit) {
        ArrayList<Track> out = new ArrayList<>();
        try {
            JSONObject payload = new JSONObject();
            JSONObject ctx = new JSONObject();
            JSONObject client = new JSONObject();
            client.put("clientName", "WEB_REMIX");
            client.put("clientVersion", "1.20250501.01.00");
            client.put("hl", "en");
            client.put("gl", "US");
            ctx.put("client", client);
            payload.put("context", ctx);
            payload.put("query", query);
            payload.put("params", "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D");

            String body = httpPostJson("https://music.youtube.com/youtubei/v1/search?prettyPrint=false", payload.toString());
            if (TextUtils.isEmpty(body)) return out;
            JSONObject root = new JSONObject(body);
            collectYtmItemsRecursive(root, out, limit);
        } catch (Throwable ignored) {
        }
        return out;
    }

    private void collectYtmItemsRecursive(Object node, List<Track> out, int limit) {
        if (node == null || out.size() >= limit) return;
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            JSONObject renderer = obj.optJSONObject("musicResponsiveListItemRenderer");
            if (renderer != null) {
                Track parsed = parseYtmRenderer(renderer);
                if (parsed != null) {
                    out.add(parsed);
                    if (out.size() >= limit) return;
                }
            }
            JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length() && out.size() < limit; i++) {
                    String k = names.optString(i);
                    if ("musicResponsiveListItemRenderer".equals(k)) continue;
                    collectYtmItemsRecursive(obj.opt(k), out, limit);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length() && out.size() < limit; i++) {
                collectYtmItemsRecursive(arr.opt(i), out, limit);
            }
        }
    }

    private Track parseYtmRenderer(JSONObject r) {
        try {
            String videoId = null;
            JSONObject playlistItemData = r.optJSONObject("playlistItemData");
            if (playlistItemData != null) {
                videoId = playlistItemData.optString("videoId", null);
            }
            if (TextUtils.isEmpty(videoId)) return null;

            String title = "";
            String artist = "";
            int durSec = 0;
            JSONArray flex = r.optJSONArray("flexColumns");
            if (flex != null && flex.length() > 0) {
                title = extractRunsText(flex.optJSONObject(0));
                if (flex.length() > 1) {
                    String sub = extractRunsText(flex.optJSONObject(1));
                    String[] parts = sub.split("•");
                    if (parts.length > 0) {
                        artist = parts[0].trim();
                        if (("Song".equalsIgnoreCase(artist) || "Canción".equalsIgnoreCase(artist)) && parts.length > 1) {
                            artist = parts[1].trim();
                        }
                    }
                    if (parts.length > 1) {
                        durSec = parseDurationText(parts[parts.length - 1].trim());
                    }
                }
            }
            if (TextUtils.isEmpty(title)) return null;

            String thumbUrl = null;
            JSONObject thumbObj = r.optJSONObject("thumbnail");
            JSONObject musicThumb = thumbObj != null ? thumbObj.optJSONObject("musicThumbnailRenderer") : null;
            JSONObject innerThumb = musicThumb != null ? musicThumb.optJSONObject("thumbnail") : null;
            JSONArray thumbs = innerThumb != null ? innerThumb.optJSONArray("thumbnails") : null;
            if (thumbs != null && thumbs.length() > 0) {
                JSONObject last = thumbs.optJSONObject(thumbs.length() - 1);
                if (last != null) thumbUrl = last.optString("url", null);
            }
            if (TextUtils.isEmpty(thumbUrl)) {
                thumbUrl = "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
            }

            return Track.fromExternal(SOURCE_YOUTUBE_MUSIC, videoId, title, artist, durSec, thumbUrl, "ytm://" + videoId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String resolveYouTubeAudioUrlSync(String videoId) {
        try {
            JSONObject payload = new JSONObject();
            JSONObject ctx = new JSONObject();
            JSONObject client = new JSONObject();
            client.put("clientName", "ANDROID_MUSIC");
            client.put("clientVersion", "7.11.50");
            client.put("androidSdkVersion", 34);
            ctx.put("client", client);
            payload.put("context", ctx);
            payload.put("videoId", videoId);

            String body = httpPostJson("https://music.youtube.com/youtubei/v1/player?prettyPrint=false", payload.toString());
            if (TextUtils.isEmpty(body)) return null;
            JSONObject root = new JSONObject(body);
            JSONObject streaming = root.optJSONObject("streamingData");
            if (streaming == null) return null;
            JSONArray adaptive = streaming.optJSONArray("adaptiveFormats");
            if (adaptive != null) {
                String bestUrl = null;
                int bestBitrate = -1;
                for (int i = 0; i < adaptive.length(); i++) {
                    JSONObject f = adaptive.optJSONObject(i);
                    if (f == null) continue;
                    String mime = f.optString("mimeType", "");
                    String url = f.optString("url", "");
                    if (mime.startsWith("audio/") && !url.isEmpty()) {
                        int br = f.optInt("bitrate", 0);
                        if (br > bestBitrate) {
                            bestBitrate = br;
                            bestUrl = url;
                        }
                    }
                }
                if (!TextUtils.isEmpty(bestUrl)) return bestUrl;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    // ---- Deezer / iTunes fallback confiable ----

    private List<Track> searchDeezerSync(String query, int limit, String tagSource) {
        ArrayList<Track> out = new ArrayList<>();
        try {
            String url = "https://api.deezer.com/search?q=" + URLEncoder.encode(query, "UTF-8") + "&limit=" + limit;
            String body = httpGet(url);
            if (TextUtils.isEmpty(body)) return out;
            JSONObject root = new JSONObject(body);
            JSONArray data = root.optJSONArray("data");
            if (data == null) return out;
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item == null) continue;
                String id = String.valueOf(item.optLong("id", 0L));
                String title = item.optString("title", "").trim();
                JSONObject artistObj = item.optJSONObject("artist");
                String artist = artistObj != null ? artistObj.optString("name", "").trim() : "";
                int dur = Math.max(0, item.optInt("duration", 0));
                JSONObject albumObj = item.optJSONObject("album");
                String cover = albumObj != null ? albumObj.optString("cover_big", albumObj.optString("cover_medium", null)) : null;
                String preview = item.optString("preview", null);
                if (!title.isEmpty()) {
                    out.add(Track.fromExternal(tagSource, id, title, artist, dur, cover, preview));
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private List<Track> searchItunesSync(String query, int limit, String tagSource) {
        ArrayList<Track> out = new ArrayList<>();
        try {
            String url = "https://itunes.apple.com/search?media=music&entity=song&limit=" + limit
                    + "&term=" + URLEncoder.encode(query, "UTF-8");
            String body = httpGet(url);
            if (TextUtils.isEmpty(body)) return out;
            JSONObject root = new JSONObject(body);
            JSONArray arr = root.optJSONArray("results");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null) continue;
                String id = String.valueOf(item.optLong("trackId", i));
                String title = item.optString("trackName", "").trim();
                String artist = item.optString("artistName", "").trim();
                int dur = Math.max(0, (int) (item.optLong("trackTimeMillis", 0L) / 1000L));
                String art = item.optString("artworkUrl100", null);
                if (!TextUtils.isEmpty(art)) {
                    art = art.replace("100x100bb", "500x500bb");
                }
                String preview = item.optString("previewUrl", null);
                if (!title.isEmpty()) {
                    out.add(Track.fromExternal(tagSource, id, title, artist, dur, art, preview));
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    // ---- Utilidades ----

    private static String extractRunsText(JSONObject flexCol) {
        if (flexCol == null) return "";
        JSONObject inner = flexCol.optJSONObject("musicResponsiveListItemFlexColumnRenderer");
        JSONObject text = inner != null ? inner.optJSONObject("text") : null;
        JSONArray runs = text != null ? text.optJSONArray("runs") : null;
        if (runs == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) {
            JSONObject r = runs.optJSONObject(i);
            if (r != null) sb.append(r.optString("text", ""));
        }
        return sb.toString().trim();
    }

    private static int parseDurationText(String s) {
        if (TextUtils.isEmpty(s) || !s.contains(":")) return 0;
        String[] parts = s.split(":");
        try {
            if (parts.length == 2) {
                return Integer.parseInt(parts[0].trim()) * 60 + Integer.parseInt(parts[1].trim());
            } else if (parts.length == 3) {
                return Integer.parseInt(parts[0].trim()) * 3600 + Integer.parseInt(parts[1].trim()) * 60 + Integer.parseInt(parts[2].trim());
            }
        } catch (NumberFormatException ignored) {
        }
        return 0;
    }

    private static String normTitleKey(String title, String artist) {
        String t = title != null ? title.toLowerCase().replaceAll("[^a-z0-9]", "") : "";
        String a = artist != null ? artist.toLowerCase().replaceAll("[^a-z0-9]", "") : "";
        return a + "|" + t;
    }

    private static List<Track> deduplicate(List<Track> input, int limit) {
        ArrayList<Track> out = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (Track t : input) {
            if (t == null) continue;
            String k = normTitleKey(t.title, t.artist);
            if (seen.add(k)) {
                out.add(t);
                if (out.size() >= limit) break;
            }
        }
        return out;
    }

    private static String optStr(JSONObject o, String k) {
        return (o == null || o.isNull(k)) ? null : o.optString(k, null);
    }

    private String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(10000);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", UA);
        conn.setRequestProperty("Accept", "application/json, text/plain, */*");
        try {
            int code = conn.getResponseCode();
            if (code == 401 || code == 403) {
                if (urlStr.contains("api-v2.soundcloud.com")) {
                    cachedSoundCloudClientId = null;
                }
                return null;
            }
            if (code < 200 || code >= 300) return null;
            InputStream is = conn.getInputStream();
            if (is == null) return null;
            return readAll(is);
        } finally {
            conn.disconnect();
        }
    }

    private static String httpPostJson(String urlStr, String jsonBody) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(10000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("User-Agent", UA);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("Origin", "https://music.youtube.com");
        conn.setRequestProperty("Referer", "https://music.youtube.com/");
        byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(bytes);
            os.flush();
        }
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return null;
            InputStream is = conn.getInputStream();
            if (is == null) return null;
            return readAll(is);
        } finally {
            conn.disconnect();
        }
    }

    private static String readAll(InputStream is) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    private void postResult(ResultCallback cb, List<Track> tracks, String error) {
        mainHandler.post(() -> cb.onResult(tracks, error));
    }

    private void postStream(StreamCallback cb, String url, String error) {
        mainHandler.post(() -> cb.onResolved(url, error));
    }
}
