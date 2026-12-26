package org.telegram.ui.lagram.music;

import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio nativo de búsqueda y resolución de audio online para Lagram Music:
 * SoundCloud, YouTube Music, Deezer e iTunes, ejecutado en su propio pool daemon
 * con cancelación por generación, límite estricto de 4 MB y backoff de client_id.
 */
public final class LagramOnlineMusicService implements LagramMusicTrack.OnlineProvider {

    public interface SearchCallback {
        void onResults(List<LagramMusicTrack> results, boolean error);
    }

    public interface StreamCallback {
        void onResolved(String url);
    }

    public static final String SOURCE_ALL = "all";
    public static final String SOURCE_SOUNDCLOUD = "sc";
    public static final String SOURCE_YOUTUBE_MUSIC = "ytm";

    private static final int CONNECT_TIMEOUT_MS = 8500;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final int MAX_BODY_BYTES = 4 * 1024 * 1024;
    private static final long CLIENT_ID_RETRY_BACKOFF_MS = 3 * 60 * 1000L;

    private static final String UA_DESKTOP =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";
    private static final String UA_ANDROID_YT =
            "com.google.android.apps.youtube.music/6.42.52 (Linux; U; Android 14) gzip";

    private static final Pattern SC_SCRIPT_PATTERN =
            Pattern.compile("src=\"(https://a-v2\\.sndcdn\\.com/assets/[^\"]+\\.js)\"");
    private static final Pattern SC_CLIENT_ID_PATTERN =
            Pattern.compile("client_id\\s*[:=]\\s*\"([a-zA-Z0-9]{20,40})\"");

    private static final LagramOnlineMusicService INSTANCE = new LagramOnlineMusicService();

    private final AtomicInteger threadSeq = new AtomicInteger(1);
    private final ExecutorService netPool = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "LagramOnlineNet-" + threadSeq.getAndIncrement());
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    private final AtomicLong searchGen = new AtomicLong(0);
    private volatile String cachedSoundCloudClientId = null;
    private volatile long lastClientIdFailMs = 0L;

    private LagramOnlineMusicService() {}

    public static LagramOnlineMusicService get() {
        return INSTANCE;
    }

    public long cancelPendingSearches() {
        return searchGen.incrementAndGet();
    }

    @Override
    public long search(String query, String sourceFilter, int limit, ResultCallback cb) {
        final long gen = searchGen.get() + 1L;
        search(query, sourceFilter, (results, error) -> {
            if (cb != null) {
                cb.onResult(results != null ? results : new ArrayList<>(), error ? "network_error" : null);
            }
        });
        return gen;
    }

    @Override
    public long recommend(List<LagramMusicTrack> likedSeeds, int limit, ResultCallback cb) {
        String q = "";
        if (likedSeeds != null && !likedSeeds.isEmpty()) {
            LagramMusicTrack seed = likedSeeds.get(0);
            if (seed != null) {
                q = !TextUtils.isEmpty(seed.artist) ? seed.artist : seed.title;
            }
        }
        if (TextUtils.isEmpty(q)) {
            if (cb != null) {
                AndroidUtilities.runOnUIThread(() -> cb.onResult(new ArrayList<>(), null));
            }
            return searchGen.get();
        }
        return search(q, SOURCE_ALL, limit, cb);
    }

    public void search(String query, String sourceFilter, SearchCallback callback) {
        if (callback == null) return;
        final String clean = query != null ? query.trim() : "";
        final String filter = TextUtils.isEmpty(sourceFilter) ? SOURCE_ALL : sourceFilter;
        final long gen = searchGen.incrementAndGet();

        if (clean.length() < 2) {
            AndroidUtilities.runOnUIThread(() -> callback.onResults(new ArrayList<>(), false));
            return;
        }

        netPool.execute(() -> {
            if (searchGen.get() != gen) return;
            ArrayList<LagramMusicTrack> results = new ArrayList<>();
            boolean anySuccess = false;
            try {
                if (SOURCE_SOUNDCLOUD.equals(filter)) {
                    List<LagramMusicTrack> sc = searchSoundCloud(clean, 18);
                    if (sc != null) {
                        results.addAll(sc);
                        anySuccess = true;
                    }
                    if (results.isEmpty()) {
                        List<LagramMusicTrack> dz = searchDeezer(clean, 10);
                        if (dz != null && !dz.isEmpty()) {
                            results.addAll(dz);
                            anySuccess = true;
                        }
                    }
                } else if (SOURCE_YOUTUBE_MUSIC.equals(filter)) {
                    List<LagramMusicTrack> ytm = searchYouTubeMusic(clean, 18);
                    if (ytm != null) {
                        results.addAll(ytm);
                        anySuccess = true;
                    }
                    if (results.isEmpty()) {
                        List<LagramMusicTrack> it = searchItunes(clean, 10);
                        if (it != null && !it.isEmpty()) {
                            results.addAll(it);
                            anySuccess = true;
                        }
                    }
                } else {
                    List<LagramMusicTrack> ytm = searchYouTubeMusic(clean, 10);
                    if (ytm != null) {
                        results.addAll(ytm);
                        anySuccess = true;
                    }
                    if (searchGen.get() != gen) return;
                    List<LagramMusicTrack> sc = searchSoundCloud(clean, 10);
                    if (sc != null) {
                        results.addAll(sc);
                        anySuccess = true;
                    }
                    if (results.isEmpty() && searchGen.get() == gen) {
                        List<LagramMusicTrack> dz = searchDeezer(clean, 10);
                        if (dz != null) {
                            results.addAll(dz);
                            anySuccess = true;
                        }
                    }
                    if (results.isEmpty() && searchGen.get() == gen) {
                        List<LagramMusicTrack> it = searchItunes(clean, 10);
                        if (it != null) {
                            results.addAll(it);
                            anySuccess = true;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }

            if (searchGen.get() != gen) return;
            final ArrayList<LagramMusicTrack> dedup = deduplicate(results);
            final boolean err = !anySuccess && dedup.isEmpty();
            AndroidUtilities.runOnUIThread(() -> {
                if (searchGen.get() == gen) {
                    callback.onResults(dedup, err);
                }
            });
        });
    }

    public void resolveStream(LagramMusicTrack track, StreamCallback callback) {
        if (callback == null) return;
        if (track == null) {
            AndroidUtilities.runOnUIThread(() -> callback.onResolved(null));
            return;
        }
        if (!TextUtils.isEmpty(track.streamUrl) && !track.streamUrl.contains("api-v2.soundcloud.com/media/")) {
            final String direct = track.streamUrl;
            AndroidUtilities.runOnUIThread(() -> callback.onResolved(direct));
            return;
        }
        netPool.execute(() -> {
            String resolved = null;
            try {
                if (SOURCE_SOUNDCLOUD.equals(track.source)) {
                    resolved = resolveSoundCloudStream(track);
                } else if (SOURCE_YOUTUBE_MUSIC.equals(track.source)) {
                    resolved = resolveYouTubeStream(track.extId);
                }
                if (TextUtils.isEmpty(resolved) && !TextUtils.isEmpty(track.streamUrl)) {
                    resolved = track.streamUrl;
                }
            } catch (Throwable ignored) {
            }
            final String out = resolved;
            AndroidUtilities.runOnUIThread(() -> callback.onResolved(out));
        });
    }

    private String ensureSoundCloudClientId() {
        String existing = cachedSoundCloudClientId;
        if (!TextUtils.isEmpty(existing)) return existing;
        long now = System.currentTimeMillis();
        if (lastClientIdFailMs > 0 && (now - lastClientIdFailMs) < CLIENT_ID_RETRY_BACKOFF_MS) {
            return null;
        }
        synchronized (this) {
            if (!TextUtils.isEmpty(cachedSoundCloudClientId)) return cachedSoundCloudClientId;
            if (lastClientIdFailMs > 0 && (System.currentTimeMillis() - lastClientIdFailMs) < CLIENT_ID_RETRY_BACKOFF_MS) {
                return null;
            }
            try {
                String html = httpGet("https://soundcloud.com/");
                if (!TextUtils.isEmpty(html)) {
                    Matcher m = SC_SCRIPT_PATTERN.matcher(html);
                    ArrayList<String> scripts = new ArrayList<>();
                    while (m.find()) {
                        scripts.add(m.group(1));
                    }
                    int checked = 0;
                    for (int i = scripts.size() - 1; i >= 0 && checked < 5; i--, checked++) {
                        String js = httpGet(scripts.get(i));
                        if (TextUtils.isEmpty(js)) continue;
                        Matcher cm = SC_CLIENT_ID_PATTERN.matcher(js);
                        if (cm.find()) {
                            cachedSoundCloudClientId = cm.group(1);
                            lastClientIdFailMs = 0L;
                            return cachedSoundCloudClientId;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            lastClientIdFailMs = System.currentTimeMillis();
            return null;
        }
    }

    private List<LagramMusicTrack> searchSoundCloud(String query, int limit) {
        String clientId = ensureSoundCloudClientId();
        if (TextUtils.isEmpty(clientId)) return null;
        try {
            String url = "https://api-v2.soundcloud.com/search/tracks?q="
                    + URLEncoder.encode(query, "UTF-8")
                    + "&client_id=" + URLEncoder.encode(clientId, "UTF-8")
                    + "&limit=" + limit;
            String body = httpGet(url);
            if (TextUtils.isEmpty(body)) return null;
            JSONObject root = new JSONObject(body);
            JSONArray col = root.optJSONArray("collection");
            if (col == null) return new ArrayList<>();
            ArrayList<LagramMusicTrack> out = new ArrayList<>(col.length());
            for (int i = 0; i < col.length(); i++) {
                JSONObject item = col.optJSONObject(i);
                if (item == null) continue;
                String id = String.valueOf(item.optLong("id", 0));
                if ("0".equals(id)) continue;
                String title = item.optString("title", "").trim();
                if (title.isEmpty()) continue;
                JSONObject user = item.optJSONObject("user");
                String artist = user != null ? user.optString("username", "").trim() : "";
                int durationSec = (int) (item.optLong("duration", 0) / 1000L);
                String artwork = item.optString("artwork_url", "");
                if (artwork.contains("-large")) {
                    artwork = artwork.replace("-large", "-t500x500");
                }
                String transcodingUrl = pickSoundCloudTranscoding(item.optJSONObject("media"));
                if (TextUtils.isEmpty(transcodingUrl)) continue;
                out.add(LagramMusicTrack.fromExternal(
                        SOURCE_SOUNDCLOUD, id, title, artist, durationSec, artwork, transcodingUrl
                ));
            }
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String pickSoundCloudTranscoding(JSONObject media) {
        if (media == null) return null;
        JSONArray arr = media.optJSONArray("transcodings");
        if (arr == null) return null;
        String hlsFallback = null;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject t = arr.optJSONObject(i);
            if (t == null) continue;
            String url = t.optString("url", "");
            if (TextUtils.isEmpty(url)) continue;
            JSONObject fmt = t.optJSONObject("format");
            String proto = fmt != null ? fmt.optString("protocol", "") : "";
            if ("progressive".equalsIgnoreCase(proto)) {
                return url;
            }
            if (hlsFallback == null && "hls".equalsIgnoreCase(proto)) {
                hlsFallback = url;
            }
        }
        return hlsFallback;
    }

    private String resolveSoundCloudStream(LagramMusicTrack track) {
        String clientId = ensureSoundCloudClientId();
        if (TextUtils.isEmpty(clientId) || TextUtils.isEmpty(track.streamUrl)) return null;
        try {
            String sep = track.streamUrl.contains("?") ? "&" : "?";
            String body = httpGet(track.streamUrl + sep + "client_id=" + URLEncoder.encode(clientId, "UTF-8"));
            if (TextUtils.isEmpty(body)) return null;
            JSONObject o = new JSONObject(body);
            String u = o.optString("url", "");
            return TextUtils.isEmpty(u) ? null : u;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private List<LagramMusicTrack> searchYouTubeMusic(String query, int limit) {
        try {
            JSONObject client = new JSONObject();
            client.put("clientName", "WEB_REMIX");
            client.put("clientVersion", "1.20240715.01.00");
            client.put("hl", "en");
            client.put("gl", "US");
            JSONObject context = new JSONObject();
            context.put("client", client);
            JSONObject payload = new JSONObject();
            payload.put("context", context);
            payload.put("query", query);
            payload.put("params", "EgWKAQIIAWoMEAMQBBAJEAoQBRAV");

            String body = httpPostJson(
                    "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
                    payload.toString(),
                    UA_DESKTOP
            );
            if (TextUtils.isEmpty(body)) return null;
            JSONObject root = new JSONObject(body);
            ArrayList<LagramMusicTrack> out = new ArrayList<>();
            extractYtmItems(root, out, limit);
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void extractYtmItems(Object node, List<LagramMusicTrack> out, int limit) {
        if (node == null || out.size() >= limit) return;
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            JSONObject renderer = obj.optJSONObject("musicResponsiveListItemRenderer");
            if (renderer != null) {
                LagramMusicTrack track = parseYtmRenderer(renderer);
                if (track != null) {
                    out.add(track);
                    if (out.size() >= limit) return;
                }
            }
            JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length() && out.size() < limit; i++) {
                    String k = names.optString(i);
                    extractYtmItems(obj.opt(k), out, limit);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length() && out.size() < limit; i++) {
                extractYtmItems(arr.opt(i), out, limit);
            }
        }
    }

    private LagramMusicTrack parseYtmRenderer(JSONObject renderer) {
        String videoId = findFirstVideoId(renderer);
        if (TextUtils.isEmpty(videoId)) return null;

        JSONArray flexCols = renderer.optJSONArray("flexColumns");
        if (flexCols == null || flexCols.length() == 0) return null;

        String title = extractRunsText(flexCols.optJSONObject(0));
        if (TextUtils.isEmpty(title)) return null;

        String artist = "";
        int durationSec = 0;
        if (flexCols.length() > 1) {
            String sub = extractRunsText(flexCols.optJSONObject(1));
            if (!TextUtils.isEmpty(sub)) {
                String[] parts = sub.split("•");
                for (String p : parts) {
                    String s = p.trim();
                    if (s.isEmpty()) continue;
                    int parsedDur = parseDurationSeconds(s);
                    if (parsedDur > 0) {
                        durationSec = parsedDur;
                    } else if (artist.isEmpty() && !s.equalsIgnoreCase("Song") && !s.equalsIgnoreCase("Video")) {
                        artist = s;
                    }
                }
            }
        }
        String thumb = "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
        return LagramMusicTrack.fromExternal(SOURCE_YOUTUBE_MUSIC, videoId, title, artist, durationSec, thumb, "");
    }

    private String findFirstVideoId(Object node) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            String vid = o.optString("videoId", "");
            if (vid.length() == 11) return vid;
            JSONArray names = o.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String found = findFirstVideoId(o.opt(names.optString(i)));
                    if (found != null) return found;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                String found = findFirstVideoId(a.opt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private String extractRunsText(JSONObject flexCol) {
        if (flexCol == null) return "";
        JSONObject r = flexCol.optJSONObject("musicResponsiveListItemFlexColumnRenderer");
        if (r == null) return "";
        JSONObject text = r.optJSONObject("text");
        if (text == null) return "";
        JSONArray runs = text.optJSONArray("runs");
        if (runs == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) {
            JSONObject run = runs.optJSONObject(i);
            if (run != null) sb.append(run.optString("text", ""));
        }
        return sb.toString().trim();
    }

    private int parseDurationSeconds(String s) {
        if (!s.matches("\\d{1,2}:\\d{2}(:\\d{2})?")) return 0;
        String[] parts = s.split(":");
        try {
            if (parts.length == 2) {
                return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
            }
            if (parts.length == 3) {
                return Integer.parseInt(parts[0]) * 3600 + Integer.parseInt(parts[1]) * 60 + Integer.parseInt(parts[2]);
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private String resolveYouTubeStream(String videoId) {
        if (TextUtils.isEmpty(videoId)) return null;
        try {
            JSONObject client = new JSONObject();
            client.put("clientName", "ANDROID_MUSIC");
            client.put("clientVersion", "6.42.52");
            client.put("androidSdkVersion", 34);
            client.put("hl", "en");
            client.put("gl", "US");
            JSONObject context = new JSONObject();
            context.put("client", client);
            JSONObject payload = new JSONObject();
            payload.put("context", context);
            payload.put("videoId", videoId);

            String body = httpPostJson(
                    "https://music.youtube.com/youtubei/v1/player?prettyPrint=false",
                    payload.toString(),
                    UA_ANDROID_YT
            );
            if (TextUtils.isEmpty(body)) return null;
            JSONObject root = new JSONObject(body);
            JSONObject sd = root.optJSONObject("streamingData");
            if (sd == null) return null;

            String bestUrl = pickBestAudioFormat(sd.optJSONArray("adaptiveFormats"));
            if (!TextUtils.isEmpty(bestUrl)) return bestUrl;
            return pickBestAudioFormat(sd.optJSONArray("formats"));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String pickBestAudioFormat(JSONArray formats) {
        if (formats == null) return null;
        String bestUrl = null;
        int bestBitrate = -1;
        for (int i = 0; i < formats.length(); i++) {
            JSONObject f = formats.optJSONObject(i);
            if (f == null) continue;
            String url = f.optString("url", "");
            if (TextUtils.isEmpty(url)) continue;
            String mime = f.optString("mimeType", "").toLowerCase(Locale.ROOT);
            if (!mime.startsWith("audio/") && bestUrl != null) continue;
            int br = f.optInt("bitrate", 0);
            if (mime.startsWith("audio/") && br > bestBitrate) {
                bestBitrate = br;
                bestUrl = url;
            } else if (bestUrl == null) {
                bestUrl = url;
            }
        }
        return bestUrl;
    }

    private List<LagramMusicTrack> searchDeezer(String query, int limit) {
        try {
            String url = "https://api.deezer.com/search?q=" + URLEncoder.encode(query, "UTF-8") + "&limit=" + limit;
            String body = httpGet(url);
            if (TextUtils.isEmpty(body)) return null;
            JSONObject root = new JSONObject(body);
            JSONArray data = root.optJSONArray("data");
            if (data == null) return new ArrayList<>();
            ArrayList<LagramMusicTrack> out = new ArrayList<>(data.length());
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item == null) continue;
                String preview = item.optString("preview", "");
                if (TextUtils.isEmpty(preview)) continue;
                String id = String.valueOf(item.optLong("id", 0));
                String title = item.optString("title", "").trim();
                JSONObject artistObj = item.optJSONObject("artist");
                String artist = artistObj != null ? artistObj.optString("name", "").trim() : "";
                JSONObject albumObj = item.optJSONObject("album");
                String cover = albumObj != null ? albumObj.optString("cover_big", albumObj.optString("cover_medium", "")) : "";
                int dur = item.optInt("duration", 30);
                out.add(LagramMusicTrack.fromExternal("dz", id, title, artist, dur, cover, preview));
            }
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private List<LagramMusicTrack> searchItunes(String query, int limit) {
        try {
            String url = "https://itunes.apple.com/search?media=music&entity=song&limit=" + limit
                    + "&term=" + URLEncoder.encode(query, "UTF-8");
            String body = httpGet(url);
            if (TextUtils.isEmpty(body)) return null;
            JSONObject root = new JSONObject(body);
            JSONArray results = root.optJSONArray("results");
            if (results == null) return new ArrayList<>();
            ArrayList<LagramMusicTrack> out = new ArrayList<>(results.length());
            for (int i = 0; i < results.length(); i++) {
                JSONObject item = results.optJSONObject(i);
                if (item == null) continue;
                String preview = item.optString("previewUrl", "");
                if (TextUtils.isEmpty(preview)) continue;
                String id = String.valueOf(item.optLong("trackId", 0));
                String title = item.optString("trackName", "").trim();
                String artist = item.optString("artistName", "").trim();
                String art = item.optString("artworkUrl100", "").replace("100x100", "500x500");
                int dur = (int) (item.optLong("trackTimeMillis", 30000L) / 1000L);
                out.add(LagramMusicTrack.fromExternal("it", id, title, artist, dur, art, preview));
            }
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private ArrayList<LagramMusicTrack> deduplicate(List<LagramMusicTrack> list) {
        Map<String, LagramMusicTrack> map = new LinkedHashMap<>();
        for (LagramMusicTrack t : list) {
            if (t == null) continue;
            String k = t.source + ":" + t.extId;
            if (!map.containsKey(k)) {
                map.put(k, t);
            }
        }
        return new ArrayList<>(map.values());
    }

    private String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", UA_DESKTOP);
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                drainQuietly(conn.getErrorStream());
                return null;
            }
            return readBounded(conn.getInputStream());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private String httpPostJson(String urlStr, String jsonBody, String ua) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", ua);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Origin", "https://music.youtube.com");
            conn.setRequestProperty("Referer", "https://music.youtube.com/");
            byte[] data = jsonBody.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(data);
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                drainQuietly(conn.getErrorStream());
                return null;
            }
            return readBounded(conn.getInputStream());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readBounded(InputStream raw) throws Exception {
        if (raw == null) return null;
        try (InputStream in = new BufferedInputStream(raw);
             ByteArrayOutputStream out = new ByteArrayOutputStream(8192)) {
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > MAX_BODY_BYTES) break;
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        }
    }

    private static void drainQuietly(InputStream in) {
        if (in == null) return;
        try (InputStream s = in) {
            byte[] buf = new byte[1024];
            int read = 0;
            while (read < 8192 && s.read(buf) != -1) {
                read += 1024;
            }
        } catch (Throwable ignored) {
        }
    }
}
