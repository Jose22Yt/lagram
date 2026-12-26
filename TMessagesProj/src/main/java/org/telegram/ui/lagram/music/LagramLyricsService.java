package org.telegram.ui.lagram.music;

import android.content.Context;
import android.text.TextUtils;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.TranslateController;
import org.telegram.ui.Components.TranslateAlert2;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio nativo de letras sincronizadas (LRCLIB) + traducción en streaming para Lagram Music.
 * - Pool daemon dedicado de 2 hilos.
 * - Caché real LRU en memoria (64 entradas) + caché en disco `lagram_lyrics_v2`.
 * - Limpieza progresiva de metadatos (5 regex), filtro de instrumentales y validación sec < 60.
 */
public final class LagramLyricsService {

    public static final class LyricsLine {
        public final long timeMs;
        public final String text;
        public volatile String translated;

        public LyricsLine(long timeMs, String text) {
            this.timeMs = timeMs;
            this.text = text != null ? text : "";
        }
    }

    public static final class LyricsResult {
        public final List<LyricsLine> lines;
        public final boolean synced;

        public LyricsResult(List<LyricsLine> lines, boolean synced) {
            this.lines = lines != null ? lines : Collections.emptyList();
            this.synced = synced;
        }

        public boolean isEmpty() {
            return lines.isEmpty();
        }
    }

    public interface LyricsCallback {
        void onLyricsLoaded(LyricsResult result);
    }

    public interface TranslationProgressCallback {
        void onLineTranslated(int index, String translated);
        void onComplete();
    }

    private static final String LRCLIB_SEARCH = "https://lrclib.net/api/search?";
    private static final String USER_AGENT = "LagramMusic/2.0 (https://lrclib.net)";
    private static final int CONNECT_TIMEOUT_MS = 7500;
    private static final int READ_TIMEOUT_MS = 9000;
    private static final int MAX_BODY_BYTES = 2 * 1024 * 1024;

    private static final Pattern LRC_TIME_PATTERN = Pattern.compile("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?\\]");
    private static final Pattern PARENS_NOISE = Pattern.compile("\\s*[\\(\\[](?:official|video|audio|lyrics?|hd|hq|4k|remaster(?:ed)?|live|explicit|clean|visualizer|mv|topic|radio edit|version)[^\\)\\]]*[\\)\\]]", Pattern.CASE_INSENSITIVE);
    private static final Pattern FEAT_NOISE = Pattern.compile("\\s+(?:feat\\.?|ft\\.?|featuring|prod\\.?)\\s+.*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXT_NOISE = Pattern.compile("\\.(?:mp3|flac|m4a|ogg|opus|wav|aac)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s{2,}");
    private static final Pattern INSTRUMENTAL_TEXT = Pattern.compile("^\\s*(?:\\[?instrumental\\]?|♪+|♫+)\\s*$", Pattern.CASE_INSENSITIVE);

    private static final LagramLyricsService INSTANCE = new LagramLyricsService();

    private final AtomicInteger threadSeq = new AtomicInteger(1);
    private final ExecutorService pool = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "LagramLyricsNet-" + threadSeq.getAndIncrement());
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    private final LruCache<String, LyricsResult> memCache = new LruCache<>(64);
    private final AtomicLong activeGen = new AtomicLong(0);

    private LagramLyricsService() {}

    public static LagramLyricsService get() {
        return INSTANCE;
    }

    public void cancelActive() {
        activeGen.incrementAndGet();
    }

    public void fetchLyrics(LagramMusicTrack track, LyricsCallback callback) {
        if (callback == null) return;
        final long gen = activeGen.incrementAndGet();
        if (track == null || TextUtils.isEmpty(track.title)) {
            AndroidUtilities.runOnUIThread(() -> callback.onLyricsLoaded(new LyricsResult(Collections.emptyList(), false)));
            return;
        }

        final String cacheKey = normalizeKey(track.title, track.artist);
        LyricsResult mem = memCache.get(cacheKey);
        if (mem != null) {
            AndroidUtilities.runOnUIThread(() -> {
                if (activeGen.get() == gen) {
                    callback.onLyricsLoaded(mem);
                }
            });
            return;
        }

        pool.execute(() -> {
            if (activeGen.get() != gen) return;
            LyricsResult res = readDiskCache(cacheKey);
            if (res == null) {
                res = queryLrclibProgressive(track.title, track.artist, track.durationSec);
                if (res != null && !res.isEmpty()) {
                    writeDiskCache(cacheKey, res);
                }
            }
            if (res == null) {
                res = new LyricsResult(Collections.emptyList(), false);
            }
            memCache.put(cacheKey, res);
            final LyricsResult finalRes = res;
            AndroidUtilities.runOnUIThread(() -> {
                if (activeGen.get() == gen) {
                    callback.onLyricsLoaded(finalRes);
                }
            });
        });
    }

    public static void translateLines(
            List<LyricsLine> lines,
            AtomicBoolean cancelFlag,
            TranslationProgressCallback callback
    ) {
        if (lines == null || lines.isEmpty() || callback == null) return;
        String targetLang = null;
        try {
            targetLang = TranslateAlert2.normalizeFastLang(TranslateController.currentLanguage());
        } catch (Throwable ignored) {
        }
        if (TextUtils.isEmpty(targetLang)) {
            targetLang = "es";
        }

        ArrayList<String> texts = new ArrayList<>(lines.size());
        for (LyricsLine l : lines) {
            texts.add(l.text != null ? l.text : "");
        }
        try {
            TranslateAlert2.fastStreamBatchAlternativeTranslate(
                    texts,
                    targetLang,
                    cancelFlag,
                    (idx, translated) -> {
                        if (cancelFlag != null && cancelFlag.get()) return;
                        if (idx >= 0 && idx < lines.size() && !TextUtils.isEmpty(translated)) {
                            lines.get(idx).translated = translated;
                            AndroidUtilities.runOnUIThread(() -> callback.onLineTranslated(idx, translated));
                        }
                    },
                    (ok, rateLimited) -> AndroidUtilities.runOnUIThread(callback::onComplete)
            );
        } catch (Throwable ignored) {
            AndroidUtilities.runOnUIThread(callback::onComplete);
        }
    }

    public static int findActiveLineIndex(List<LyricsLine> lines, long positionMs) {
        if (lines == null || lines.isEmpty()) return -1;
        int lo = 0;
        int hi = lines.size() - 1;
        int best = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            long t = lines.get(mid).timeMs;
            if (t <= positionMs) {
                best = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return best;
    }

    private LyricsResult queryLrclibProgressive(String rawTitle, String rawArtist, int durationSec) {
        String cleanTitle = cleanMetadata(rawTitle);
        String cleanArtist = cleanMetadata(rawArtist);

        // 1. Búsqueda exacta track_name + artist_name
        if (!TextUtils.isEmpty(cleanTitle) && !TextUtils.isEmpty(cleanArtist)) {
            LyricsResult r = queryEndpoint("track_name=" + enc(cleanTitle) + "&artist_name=" + enc(cleanArtist), durationSec);
            if (r != null && !r.isEmpty()) return r;
        }

        // 2. Fallback: si el título tiene "Artista - Canción", separar
        int dash = cleanTitle.indexOf(" - ");
        if (dash > 1 && dash + 3 < cleanTitle.length()) {
            String left = cleanTitle.substring(0, dash).trim();
            String right = cleanTitle.substring(dash + 3).trim();
            LyricsResult r = queryEndpoint("track_name=" + enc(right) + "&artist_name=" + enc(left), durationSec);
            if (r != null && !r.isEmpty()) return r;
        }

        // 3. Fallback general por q=
        String q = (cleanTitle + " " + cleanArtist).trim();
        if (!TextUtils.isEmpty(q)) {
            LyricsResult r = queryEndpoint("q=" + enc(q), durationSec);
            if (r != null && !r.isEmpty()) return r;
        }
        return null;
    }

    private LyricsResult queryEndpoint(String queryParams, int durationSec) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(LRCLIB_SEARCH + queryParams).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept", "application/json");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return null;

            String body;
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 ByteArrayOutputStream out = new ByteArrayOutputStream(4096)) {
                byte[] buf = new byte[4096];
                int total = 0;
                int n;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > MAX_BODY_BYTES) break;
                    out.write(buf, 0, n);
                }
                body = out.toString("UTF-8");
            }
            if (TextUtils.isEmpty(body)) return null;

            JSONArray arr = new JSONArray(body);
            JSONObject bestSynced = null;
            int bestSyncedDiff = Integer.MAX_VALUE;
            JSONObject bestPlain = null;
            int bestPlainDiff = Integer.MAX_VALUE;

            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null || item.optBoolean("instrumental", false)) continue;
                int itemDur = item.optInt("duration", 0);
                int diff = durationSec > 0 && itemDur > 0 ? Math.abs(itemDur - durationSec) : 0;

                String synced = item.optString("syncedLyrics", "").trim();
                if (!synced.isEmpty() && !INSTRUMENTAL_TEXT.matcher(synced).matches()) {
                    if (diff < bestSyncedDiff) {
                        bestSyncedDiff = diff;
                        bestSynced = item;
                    }
                } else {
                    String plain = item.optString("plainLyrics", "").trim();
                    if (!plain.isEmpty() && !INSTRUMENTAL_TEXT.matcher(plain).matches()) {
                        if (diff < bestPlainDiff) {
                            bestPlainDiff = diff;
                            bestPlain = item;
                        }
                    }
                }
            }

            if (bestSynced != null) {
                List<LyricsLine> parsed = parseLrc(bestSynced.optString("syncedLyrics", ""));
                if (!parsed.isEmpty()) {
                    return new LyricsResult(parsed, true);
                }
            }
            if (bestPlain != null) {
                List<LyricsLine> parsed = parsePlain(bestPlain.optString("plainLyrics", ""));
                if (!parsed.isEmpty()) {
                    return new LyricsResult(parsed, false);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static List<LyricsLine> parseLrc(String lrc) {
        ArrayList<LyricsLine> out = new ArrayList<>();
        if (TextUtils.isEmpty(lrc)) return out;
        String[] rawLines = lrc.split("\\r?\\n");
        for (String line : rawLines) {
            Matcher m = LRC_TIME_PATTERN.matcher(line);
            ArrayList<Long> times = new ArrayList<>(2);
            int lastEnd = 0;
            while (m.find()) {
                try {
                    int min = Integer.parseInt(m.group(1));
                    int sec = Integer.parseInt(m.group(2));
                    if (sec >= 60) continue;
                    int ms = 0;
                    String frac = m.group(3);
                    if (frac != null) {
                        if (frac.length() == 1) ms = Integer.parseInt(frac) * 100;
                        else if (frac.length() == 2) ms = Integer.parseInt(frac) * 10;
                        else ms = Integer.parseInt(frac.substring(0, 3));
                    }
                    times.add(min * 60_000L + sec * 1000L + ms);
                    lastEnd = m.end();
                } catch (Throwable ignored) {
                }
            }
            if (times.isEmpty()) continue;
            String text = line.substring(lastEnd).trim();
            if (text.isEmpty() || INSTRUMENTAL_TEXT.matcher(text).matches()) continue;
            for (long t : times) {
                out.add(new LyricsLine(t, text));
            }
        }
        Collections.sort(out, Comparator.comparingLong(a -> a.timeMs));
        return out;
    }

    private static List<LyricsLine> parsePlain(String plain) {
        ArrayList<LyricsLine> out = new ArrayList<>();
        if (TextUtils.isEmpty(plain)) return out;
        String[] rawLines = plain.split("\\r?\\n");
        for (String line : rawLines) {
            String t = line.trim();
            if (!t.isEmpty() && !INSTRUMENTAL_TEXT.matcher(t).matches()) {
                out.add(new LyricsLine(-1L, t));
            }
        }
        return out;
    }

    private static String cleanMetadata(String raw) {
        if (TextUtils.isEmpty(raw)) return "";
        String s = EXT_NOISE.matcher(raw).replaceAll("");
        s = PARENS_NOISE.matcher(s).replaceAll("");
        s = FEAT_NOISE.matcher(s).replaceAll("");
        s = s.replace('_', ' ');
        s = MULTI_SPACE.matcher(s).replaceAll(" ").trim();
        return s;
    }

    private static String normalizeKey(String title, String artist) {
        return (cleanMetadata(title) + "|" + cleanMetadata(artist)).toLowerCase(Locale.ROOT);
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Throwable e) {
            return s;
        }
    }

    private static File cacheFileFor(String key) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return null;
        File dir = new File(ctx.getFilesDir(), "lagram_lyrics_v2");
        if (!dir.exists()) dir.mkdirs();
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(32);
            for (int i = 0; i < 16; i++) {
                sb.append(String.format(Locale.ROOT, "%02x", dig[i] & 0xFF));
            }
            return new File(dir, sb.toString() + ".json");
        } catch (Throwable e) {
            return new File(dir, Integer.toHexString(key.hashCode()) + ".json");
        }
    }

    private static LyricsResult readDiskCache(String key) {
        File f = cacheFileFor(key);
        if (f == null || !f.exists() || f.length() == 0) return null;
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) out.write(buf, 0, n);
            JSONObject root = new JSONObject(out.toString("UTF-8"));
            boolean synced = root.optBoolean("synced", false);
            JSONArray arr = root.optJSONArray("lines");
            ArrayList<LyricsLine> list = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) {
                        list.add(new LyricsLine(o.optLong("t", -1L), o.optString("s", "")));
                    }
                }
            }
            return list.isEmpty() ? null : new LyricsResult(list, synced);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void writeDiskCache(String key, LyricsResult res) {
        File f = cacheFileFor(key);
        if (f == null || res == null || res.isEmpty()) return;
        try {
            JSONObject root = new JSONObject();
            root.put("synced", res.synced);
            JSONArray arr = new JSONArray();
            for (LyricsLine l : res.lines) {
                JSONObject o = new JSONObject();
                o.put("t", l.timeMs);
                o.put("s", l.text);
                arr.put(o);
            }
            root.put("lines", arr);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {
        }
    }
}
