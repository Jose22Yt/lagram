package org.telegram.ui.Components.music;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Motor de **letras sincronizadas (LRC)** extraido de `Lorg/telegram/margelet/MargyLyrics`.
 *
 * Funciona 100% en Java puro (SIN Python):
 * - Consulta `https://lrclib.net/api/search?track_name=...&artist_name=...`
 * - Incluye las mismas 5 regex exactas de limpieza de titulo/artista del APK.
 * - Parsea marcas de tiempo `[mm:ss.xx]` con busqueda binaria de linea activa.
 * - Cache en memoria + disco (`margy_lyrics_v2`).
 */
public class MargyLyricsEngine {

    public static final class Line {
        public final long timeMs;
        public final String text;

        public Line(long timeMs, String text) {
            this.timeMs = timeMs;
            this.text = text;
        }
    }

    public static final class Lyrics {
        public final boolean synced;
        public final List<Line> lines;
        public final String source;

        public Lyrics(boolean synced, List<Line> lines, String source) {
            this.synced = synced;
            this.lines = lines;
            this.source = source;
        }

        public boolean isEmpty() {
            return lines == null || lines.isEmpty();
        }

        /** Indice de la linea activa para `positionMs` (`-1` si aun no empieza). */
        public int activeIndex(long positionMs) {
            if (!synced || lines == null || lines.isEmpty()) return -1;
            int lo = 0, hi = lines.size() - 1, ans = -1;
            while (lo <= hi) {
                int mid = (lo + hi) >>> 1;
                if (lines.get(mid).timeMs <= positionMs) {
                    ans = mid;
                    lo = mid + 1;
                } else {
                    hi = mid - 1;
                }
            }
            return ans;
        }
    }

    public interface Callback {
        void onResult(Lyrics lyrics);
    }

    // --- Regex exactas extraidas de MargyLyrics.<clinit> ---
    private static final Pattern INSTRUMENTAL = Pattern.compile(
            "(?i)instrumental|karaoke|off vocal|backing track");
    private static final Pattern BRACKET_JUNK = Pattern.compile(
            "(?i)\\s*[(\\[【][^)\\]】]*(feat|ft\\.|featuring|prod\\.|official|lyric|audio|video|visuali[sz]er|\\bmv\\b|m/v|\\bhd\\b|\\bhq\\b|\\b4k\\b|remaster|slowed|sped up|speed up|nightcore|reverb|bass boost|explicit|\\bclean\\b|\\bfrom\\b|\\bost\\b|soundtrack|radio edit|version|ver\\.)[^)\\]】]*[)\\]】]");
    private static final Pattern ANY_SQUARE = Pattern.compile(
            "\\s*[\\[【][^\\]】]*[\\]】]");
    private static final Pattern TAIL_FEAT = Pattern.compile(
            "(?i)\\s+(feat\\.?|ft\\.?|featuring)\\s+.*$");
    private static final Pattern TAIL_JUNK = Pattern.compile(
            "(?i)\\s*[-–—|]\\s*(official.*|lyrics?.*|audio|video|.*remaster.*|slowed.*|sped up.*|speed up.*|nightcore.*|from .*|topic)$");
    private static final Pattern TAIL_SPEED = Pattern.compile(
            "(?i)\\s*\\(?\\s*(slowed( \\+| and| &)? reverb|slowed|sped up|speed up|nightcore)\\s*\\)?\\s*$");
    private static final Pattern STAMP = Pattern.compile(
            "\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");

    private static final String LRCLIB_SEARCH = "https://lrclib.net/api/search?";
    private static final String USER_AGENT = "LagramMusic/1.0 (https://lrclib.net)";

    private final File cacheDir;
    private final HashMap<String, Lyrics> memory = new HashMap<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean isShutdown = false;

    public MargyLyricsEngine(Context context) {
        this.cacheDir = new File(context.getCacheDir(), "margy_lyrics_v2");
        if (!cacheDir.exists()) cacheDir.mkdirs();
    }

    public static String cleanTitle(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        s = BRACKET_JUNK.matcher(s).replaceAll("");
        s = ANY_SQUARE.matcher(s).replaceAll("");
        s = TAIL_FEAT.matcher(s).replaceAll("");
        s = TAIL_JUNK.matcher(s).replaceAll("");
        s = TAIL_SPEED.matcher(s).replaceAll("");
        return s.trim();
    }

    public static String cleanArtist(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.equalsIgnoreCase("Artista desconocido") || s.equalsIgnoreCase("Unknown artist")) return "";
        s = TAIL_FEAT.matcher(s).replaceAll("");
        s = TAIL_JUNK.matcher(s).replaceAll("");
        return s.trim();
    }

    public void fetch(final String rawTitle, final String rawArtist, final int durationSec, final Callback cb) {
        if (cb == null || isShutdown) return;
        final String title = cleanTitle(rawTitle);
        final String artist = cleanArtist(rawArtist);
        if (title.isEmpty()) {
            mainHandler.post(new Runnable() {
                @Override public void run() { cb.onResult(null); }
            });
            return;
        }
        final String cacheKey = sha1(title.toLowerCase(Locale.ROOT) + "|" + artist.toLowerCase(Locale.ROOT) + "|" + durationSec);
        synchronized (memory) {
            if (memory.containsKey(cacheKey)) {
                final Lyrics cached = memory.get(cacheKey);
                mainHandler.post(new Runnable() {
                    @Override public void run() { cb.onResult(cached); }
                });
                return;
            }
        }
        try {
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    if (isShutdown) return;
                    Lyrics res = readDiskCache(cacheKey);
                    if (res == null) {
                        res = queryLrclib(title, artist, durationSec);
                        if (res != null && !res.isEmpty()) {
                            writeDiskCache(cacheKey, res);
                        }
                    }
                    if (res != null) {
                        synchronized (memory) {
                            if (memory.size() >= 64) memory.clear();
                            memory.put(cacheKey, res);
                        }
                    }
                    if (isShutdown) return;
                    final Lyrics finalRes = res;
                    mainHandler.post(new Runnable() {
                        @Override public void run() { if (!isShutdown) cb.onResult(finalRes); }
                    });
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private Lyrics queryLrclib(String title, String artist, int durationSec) {
        String effTitle = title;
        String effArtist = artist;
        // Si el artista viene vacio y el titulo tiene formato "Artista - Cancion", dividirlo
        if (effArtist.isEmpty() && effTitle.contains(" - ")) {
            int dash = effTitle.indexOf(" - ");
            String left = cleanArtist(effTitle.substring(0, dash));
            String right = cleanTitle(effTitle.substring(dash + 3));
            if (!left.isEmpty() && !right.isEmpty()) {
                effArtist = left;
                effTitle = right;
            }
        }
        try {
            // 1) Busqueda exacta por track_name + artist_name
            StringBuilder q1 = new StringBuilder(LRCLIB_SEARCH);
            q1.append("track_name=").append(URLEncoder.encode(effTitle, "UTF-8"));
            if (!effArtist.isEmpty()) {
                q1.append("&artist_name=").append(URLEncoder.encode(effArtist, "UTF-8"));
            }
            Lyrics res = queryLrclibUrl(q1.toString(), durationSec);
            if (res != null) return res;

            // 2) Fallback: busqueda libre q="artist title" (cubre colaboraciones / alias)
            if (!effArtist.isEmpty()) {
                String q2 = LRCLIB_SEARCH + "q=" + URLEncoder.encode(effArtist + " " + effTitle, "UTF-8");
                res = queryLrclibUrl(q2, durationSec);
                if (res != null) return res;
            }

            // 3) Fallback: solo por track_name (cuando el artista en Telegram tiene ruido/etiquetas)
            if (!effArtist.isEmpty()) {
                String q3 = LRCLIB_SEARCH + "track_name=" + URLEncoder.encode(effTitle, "UTF-8");
                res = queryLrclibUrl(q3, durationSec);
                if (res != null) return res;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Lyrics queryLrclibUrl(String urlStr, int durationSec) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            if (conn.getResponseCode() != 200) return null;

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (InputStream is = conn.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            }

            JSONArray arr = new JSONArray(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            JSONObject best = null;
            int bestScore = Integer.MIN_VALUE;

            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null) continue;
                String tn = item.optString("trackName", "");
                if (INSTRUMENTAL.matcher(tn).find()) continue;
                String synced = item.isNull("syncedLyrics") ? "" : item.optString("syncedLyrics", "");
                String plain = item.isNull("plainLyrics") ? "" : item.optString("plainLyrics", "");
                if (synced.isEmpty() && plain.isEmpty()) continue;

                int score = synced.isEmpty() ? 0 : 100;
                int dur = item.optInt("duration", 0);
                if (durationSec > 0 && dur > 0) {
                    int diff = Math.abs(dur - durationSec);
                    score -= Math.min(60, diff * 2);
                }
                if (score > bestScore) {
                    bestScore = score;
                    best = item;
                }
            }
            if (best == null) return null;
            String synced = best.isNull("syncedLyrics") ? "" : best.optString("syncedLyrics", "");
            if (!synced.isEmpty()) {
                List<Line> parsed = parseLrc(synced);
                if (!parsed.isEmpty()) return new Lyrics(true, parsed, "LRCLIB");
            }
            String plain = best.isNull("plainLyrics") ? "" : best.optString("plainLyrics", "");
            if (!plain.isEmpty()) {
                List<Line> lines = new ArrayList<>();
                for (String row : plain.split("\\r?\\n")) {
                    String trim = row.trim();
                    if (!trim.isEmpty()) lines.add(new Line(-1L, trim));
                }
                if (!lines.isEmpty()) return new Lyrics(false, lines, "LRCLIB");
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    public static List<Line> parseLrc(String lrc) {
        List<Line> out = new ArrayList<>();
        if (lrc == null) return out;
        for (String rawLine : lrc.split("\\r?\\n")) {
            Matcher m = STAMP.matcher(rawLine);
            List<Long> stamps = new ArrayList<>();
            int lastEnd = 0;
            while (m.find()) {
                long min = Long.parseLong(m.group(1));
                long sec = Long.parseLong(m.group(2));
                String frac = m.group(3);
                long ms = 0L;
                if (frac != null) {
                    if (frac.length() == 1) ms = Long.parseLong(frac) * 100L;
                    else if (frac.length() == 2) ms = Long.parseLong(frac) * 10L;
                    else ms = Long.parseLong(frac.substring(0, 3));
                }
                stamps.add(min * 60_000L + sec * 1_000L + ms);
                lastEnd = m.end();
            }
            if (stamps.isEmpty()) continue;
            String text = rawLine.substring(lastEnd).trim();
            if (text.isEmpty()) continue;
            for (Long ts : stamps) {
                out.add(new Line(ts, text));
            }
        }
        Collections.sort(out, new Comparator<Line>() {
            @Override public int compare(Line a, Line b) {
                return Long.compare(a.timeMs, b.timeMs);
            }
        });
        return out;
    }

    private Lyrics readDiskCache(String key) {
        File f = new File(cacheDir, key + ".json");
        if (!f.exists()) return null;
        try (FileInputStream fis = new FileInputStream(f)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
            JSONObject o = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            boolean synced = o.optBoolean("synced", false);
            String src = o.optString("source", "LRCLIB");
            JSONArray arr = o.optJSONArray("lines");
            List<Line> lines = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject lo = arr.optJSONObject(i);
                    if (lo != null) lines.add(new Line(lo.optLong("t", -1L), lo.optString("s", "")));
                }
            }
            return lines.isEmpty() ? null : new Lyrics(synced, lines, src);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void writeDiskCache(String key, Lyrics lyr) {
        try {
            JSONObject o = new JSONObject();
            o.put("synced", lyr.synced);
            o.put("source", lyr.source);
            JSONArray arr = new JSONArray();
            for (Line l : lyr.lines) {
                JSONObject lo = new JSONObject();
                lo.put("t", l.timeMs);
                lo.put("s", l.text);
                arr.put(lo);
            }
            o.put("lines", arr);
            File target = new File(cacheDir, key + ".json");
            File tmp = new File(cacheDir, key + ".json.tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(o.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(target)) {
                try (FileOutputStream fos = new FileOutputStream(target)) {
                    fos.write(o.toString().getBytes(StandardCharsets.UTF_8));
                }
                tmp.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    private static String sha1(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Throwable e) {
            return Integer.toHexString(input.hashCode());
        }
    }

    public void shutdown() {
        isShutdown = true;
        mainHandler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
    }
}
