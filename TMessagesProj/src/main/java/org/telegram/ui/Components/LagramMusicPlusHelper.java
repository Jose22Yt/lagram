package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Native Music+ enhancement helper for Lagram's AudioPlayerAlert:
 * - Synced LRC / plain lyrics via lrclib.net with LRU cache
 * - Fast O(log N) active-line lookup & tap-to-seek
 * - Album-art ambient color extraction for Liquid Glass player backdrop
 * - Sleep timer controller
 */
public final class LagramMusicPlusHelper {

    public static final class LyricLine {
        public final long timeMs;
        public final String text;

        public LyricLine(long timeMs, String text) {
            this.timeMs = timeMs;
            this.text = text;
        }
    }

    public static final class LyricsResult {
        public final List<LyricLine> lines;
        public final boolean synced;

        public LyricsResult(List<LyricLine> lines, boolean synced) {
            this.lines = lines;
            this.synced = synced;
        }
    }

    private static final LruCache<String, LyricsResult> LYRICS_CACHE = new LruCache<>(100);
    private static final Pattern LRC_TIME_PATTERN = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?]");
    private static final Pattern LRC_OFFSET_PATTERN = Pattern.compile("\\[offset:([+-]?\\d+)]", Pattern.CASE_INSENSITIVE);

    public static long getExactPlaybackPositionMs(MessageObject msg) {
        if (msg == null) return 0L;
        long durMs = MediaController.getInstance().getDuration();
        if (durMs > 0 && msg.audioProgress >= 0f && msg.audioProgress <= 1f) {
            return (long) (msg.audioProgress * durMs);
        }
        return Math.max(0L, msg.audioProgressSec * 1000L);
    }

    public static GradientDrawable createGlassCircleDrawable(int ambientColor, boolean isDark, boolean prominent) {
        int base = ambientColor != 0
                ? ColorUtils.blendARGB(ambientColor, isDark ? Color.WHITE : Color.BLACK, isDark ? 0.18f : 0.08f)
                : (isDark ? 0xFFFFFFFF : 0xFF000000);
        int fillAlpha = prominent ? (isDark ? 48 : 28) : (isDark ? 22 : 14);
        int strokeAlpha = prominent ? (isDark ? 82 : 48) : (isDark ? 42 : 24);
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(ColorUtils.setAlphaComponent(base, fillAlpha));
        gd.setStroke(dp(1f), ColorUtils.setAlphaComponent(isDark ? Color.WHITE : base, strokeAlpha));
        return gd;
    }

    public static GradientDrawable createGlassPillDrawable(int ambientColor, float radiusDp, boolean isDark) {
        int base = ambientColor != 0
                ? ColorUtils.blendARGB(ambientColor, Color.WHITE, isDark ? 0.25f : 0.08f)
                : (isDark ? 0xFFFFFFFF : 0xFF000000);
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(dp(radiusDp));
        gd.setColor(ColorUtils.setAlphaComponent(base, isDark ? 34 : 18));
        gd.setStroke(dp(1f), ColorUtils.setAlphaComponent(isDark ? Color.WHITE : base, isDark ? 56 : 32));
        return gd;
    }

    private static long sleepEndElapsedMs = 0L;
    private static final Runnable SLEEP_STOP_RUNNABLE = () -> {
        sleepEndElapsedMs = 0L;
        MessageObject current = MediaController.getInstance().getPlayingMessageObject();
        if (current != null && !MediaController.getInstance().isMessagePaused()) {
            MediaController.getInstance().pauseMessage(current);
        }
    };

    private LagramMusicPlusHelper() {
    }

    public static void scheduleSleepTimer(int minutes) {
        AndroidUtilities.cancelRunOnUIThread(SLEEP_STOP_RUNNABLE);
        if (minutes <= 0) {
            sleepEndElapsedMs = 0L;
            return;
        }
        long delayMs = minutes * 60_000L;
        sleepEndElapsedMs = android.os.SystemClock.elapsedRealtime() + delayMs;
        AndroidUtilities.runOnUIThread(SLEEP_STOP_RUNNABLE, delayMs);
    }

    public static void cancelSleepTimer() {
        scheduleSleepTimer(0);
    }

    public static boolean isSleepTimerActive() {
        return sleepEndElapsedMs > android.os.SystemClock.elapsedRealtime();
    }

    public static String getSleepTimerSubtitle() {
        long remMs = sleepEndElapsedMs - android.os.SystemClock.elapsedRealtime();
        if (remMs <= 0) {
            return null;
        }
        long mins = Math.max(1L, (remMs + 59_999L) / 60_000L);
        return mins + " min";
    }

    public static int extractAmbientColor(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return 0;
        }
        try {
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 8, 8, true);
            long r = 0, g = 0, b = 0, count = 0;
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    int px = scaled.getPixel(x, y);
                    if (Color.alpha(px) < 128) continue;
                    r += Color.red(px);
                    g += Color.green(px);
                    b += Color.blue(px);
                    count++;
                }
            }
            if (scaled != bitmap) {
                scaled.recycle();
            }
            if (count == 0) return 0;
            return Color.rgb((int) (r / count), (int) (g / count), (int) (b / count));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static void fetchLyrics(MessageObject msg, Utilities.Callback<LyricsResult> callback) {
        if (msg == null || callback == null) {
            return;
        }
        final String title = cleanTrackQuery(msg.getMusicTitle());
        final String artist = cleanTrackQuery(msg.getMusicAuthor());
        final double durSec = msg.getDuration();
        if (TextUtils.isEmpty(title)) {
            AndroidUtilities.runOnUIThread(() -> callback.run(null));
            return;
        }
        final String cacheKey = (artist + "\0" + title).toLowerCase(Locale.ROOT);
        synchronized (LYRICS_CACHE) {
            LyricsResult cached = LYRICS_CACHE.get(cacheKey);
            if (cached != null) {
                AndroidUtilities.runOnUIThread(() -> callback.run(cached));
                return;
            }
        }

        Utilities.globalQueue.postRunnable(() -> {
            LyricsResult res = queryLrclibGet(title, artist, Math.round(durSec));
            if (res == null) {
                res = queryLrclibSearch(title, artist);
            }
            if (res != null && !res.lines.isEmpty()) {
                synchronized (LYRICS_CACHE) {
                    LYRICS_CACHE.put(cacheKey, res);
                }
            }
            final LyricsResult finalRes = res;
            AndroidUtilities.runOnUIThread(() -> callback.run(finalRes));
        });
    }

    private static String cleanTrackQuery(String s) {
        if (s == null) return "";
        return s.replaceAll("\\s*\\([^)]*(?:official|video|audio|lyrics|hd|hq|remaster)[^)]*\\)", "")
                .replaceAll("\\s*\\[[^\\]]*(?:official|video|audio|lyrics|hd|hq)[^\\]]*]", "")
                .trim();
    }

    private static LyricsResult queryLrclibGet(String title, String artist, long durationSec) {
        StringBuilder url = new StringBuilder("https://lrclib.net/api/get?track_name=");
        url.append(Uri.encode(title));
        if (!TextUtils.isEmpty(artist)) {
            url.append("&artist_name=").append(Uri.encode(artist));
        }
        if (durationSec > 0) {
            url.append("&duration=").append(durationSec);
        }
        String json = httpGet(url.toString());
        if (json == null) return null;
        try {
            JSONObject obj = new JSONObject(new JSONTokener(json));
            return parseLyricsJson(obj);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static LyricsResult queryLrclibSearch(String title, String artist) {
        String q = TextUtils.isEmpty(artist) ? title : (artist + " " + title);
        String url = "https://lrclib.net/api/search?q=" + Uri.encode(q);
        String json = httpGet(url);
        if (json == null) return null;
        try {
            JSONArray arr = new JSONArray(new JSONTokener(json));
            for (int i = 0; i < Math.min(arr.length(), 4); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                LyricsResult r = parseLyricsJson(obj);
                if (r != null && !r.lines.isEmpty()) {
                    return r;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static LyricsResult parseLyricsJson(JSONObject obj) {
        String synced = obj.optString("syncedLyrics", "");
        if (!TextUtils.isEmpty(synced) && !"null".equals(synced)) {
            List<LyricLine> lines = parseLrc(synced);
            if (!lines.isEmpty()) {
                return new LyricsResult(lines, true);
            }
        }
        String plain = obj.optString("plainLyrics", "");
        if (!TextUtils.isEmpty(plain) && !"null".equals(plain)) {
            List<LyricLine> lines = new ArrayList<>();
            for (String raw : plain.split("\\r?\\n")) {
                String t = raw.trim();
                if (!t.isEmpty()) {
                    lines.add(new LyricLine(-1L, t));
                }
            }
            if (!lines.isEmpty()) {
                return new LyricsResult(lines, false);
            }
        }
        return null;
    }

    private static List<LyricLine> parseLrc(String lrc) {
        long offsetMs = 0L;
        Matcher offM = LRC_OFFSET_PATTERN.matcher(lrc);
        if (offM.find()) {
            try {
                offsetMs = Long.parseLong(offM.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        ArrayList<LyricLine> out = new ArrayList<>();
        for (String rawLine : lrc.split("\\r?\\n")) {
            Matcher m = LRC_TIME_PATTERN.matcher(rawLine);
            ArrayList<Long> times = new ArrayList<>();
            int lastEnd = 0;
            while (m.find()) {
                long min = Long.parseLong(m.group(1));
                long sec = Long.parseLong(m.group(2));
                String msStr = m.group(3);
                long ms = 0;
                if (msStr != null) {
                    if (msStr.length() == 1) ms = Long.parseLong(msStr) * 100L;
                    else if (msStr.length() == 2) ms = Long.parseLong(msStr) * 10L;
                    else ms = Long.parseLong(msStr.substring(0, 3));
                }
                times.add(Math.max(0L, min * 60_000L + sec * 1000L + ms + offsetMs));
                lastEnd = m.end();
            }
            if (!times.isEmpty()) {
                String lyricText = rawLine.substring(lastEnd).trim();
                if (lyricText.isEmpty()) {
                    lyricText = "♪";
                }
                for (long t : times) {
                    out.add(new LyricLine(t, lyricText));
                }
            }
        }
        Collections.sort(out, Comparator.comparingLong(a -> a.timeMs));
        return out;
    }

    private static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URI(urlStr).toURL().openConnection();
            conn.setConnectTimeout(3500);
            conn.setReadTimeout(5000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "Lagram-Android/13.4.0");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                conn.disconnect();
                return null;
            }
            StringBuilder sb = new StringBuilder(1024);
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                char[] buf = new char[2048];
                int n;
                while ((n = br.read(buf)) != -1) {
                    sb.append(buf, 0, n);
                }
            }
            return sb.toString();
        } catch (Throwable ignored) {
            if (conn != null) conn.disconnect();
            return null;
        }
    }

    public static int findActiveLineIndex(List<LyricLine> lines, long posMs) {
        if (lines == null || lines.isEmpty()) return -1;
        int lo = 0, hi = lines.size() - 1, ans = 0;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).timeMs <= posMs) {
                ans = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return ans;
    }

    public static final class LyricsSheetController {
        private BottomSheet sheet;
        private LinearLayout linesContainer;
        private ScrollView scrollView;
        private LyricsResult currentResult;
        private final ArrayList<TextView> lineViews = new ArrayList<>();
        private int activeIndex = -1;
        private int accentColor;
        private int normalTextColor;
        private TextView syncBadge;

        private final Runnable syncTicker = new Runnable() {
            @Override
            public void run() {
                if (sheet == null || !sheet.isShowing()) {
                    return;
                }
                MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                if (playing != null && playing.isMusic()) {
                    updateProgress(getExactPlaybackPositionMs(playing));
                    if (!MediaController.getInstance().isMessagePaused()) {
                        AndroidUtilities.runOnUIThread(this, 120);
                    }
                }
            }
        };

        public void show(Context context, MessageObject msg, int ambientColor, Theme.ResourcesProvider resourcesProvider) {
            if (msg == null || context == null) return;
            dismiss();

            boolean isDark = Theme.isCurrentThemeDark();
            accentColor = ambientColor != 0
                    ? ColorUtils.blendARGB(ambientColor, Color.WHITE, isDark ? 0.38f : 0.1f)
                    : Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider);
            normalTextColor = Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider);

            BottomSheet.Builder builder = new BottomSheet.Builder(context, false, resourcesProvider);
            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(20), dp(12), dp(20), dp(18));

            int bgBase = Theme.getColor(Theme.key_dialogBackground, resourcesProvider);
            int topColor = ambientColor != 0
                    ? ColorUtils.blendARGB(bgBase, ambientColor, isDark ? 0.28f : 0.12f)
                    : bgBase;
            GradientDrawable gd = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{topColor, bgBase});
            gd.setCornerRadii(new float[]{dp(22), dp(22), dp(22), dp(22), 0, 0, 0, 0});
            gd.setStroke(dp(1f), ColorUtils.setAlphaComponent(isDark ? Color.WHITE : Color.BLACK, isDark ? 36 : 16));
            root.setBackground(gd);

            View handle = new View(context);
            handle.setBackground(Theme.createRoundRectDrawable(dp(2), ColorUtils.setAlphaComponent(normalTextColor, 56)));
            root.addView(handle, LayoutHelper.createLinear(38, 4, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 12));

            LinearLayout headerRow = new LinearLayout(context);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout headerText = new LinearLayout(context);
            headerText.setOrientation(LinearLayout.VERTICAL);

            TextView titleTv = new TextView(context);
            titleTv.setText(msg.getMusicTitle());
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
            titleTv.setTypeface(AndroidUtilities.bold());
            titleTv.setTextColor(normalTextColor);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            headerText.addView(titleTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            TextView artistTv = new TextView(context);
            artistTv.setText(msg.getMusicAuthor());
            artistTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            artistTv.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, 165));
            artistTv.setSingleLine(true);
            artistTv.setEllipsize(TextUtils.TruncateAt.END);
            headerText.addView(artistTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

            headerRow.addView(headerText, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 10, 0));

            syncBadge = new TextView(context);
            syncBadge.setText("Sincronizada");
            syncBadge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
            syncBadge.setTypeface(AndroidUtilities.bold());
            syncBadge.setTextColor(accentColor);
            syncBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
            syncBadge.setBackground(createGlassPillDrawable(ambientColor, 12f, isDark));
            syncBadge.setVisibility(View.GONE);
            headerRow.addView(syncBadge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            root.addView(headerRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

            scrollView = new ScrollView(context);
            scrollView.setVerticalScrollBarEnabled(false);
            linesContainer = new LinearLayout(context);
            linesContainer.setOrientation(LinearLayout.VERTICAL);
            linesContainer.setPadding(0, dp(8), 0, dp(24));
            scrollView.addView(linesContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            TextView loadingTv = new TextView(context);
            loadingTv.setText("Buscando letras sincronizadas...");
            loadingTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            loadingTv.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, 150));
            loadingTv.setGravity(Gravity.CENTER);
            loadingTv.setPadding(0, dp(36), 0, dp(36));
            linesContainer.addView(loadingTv);

            root.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 360));
            builder.setCustomView(root);
            sheet = builder.create();
            sheet.setOnDismissListener(d -> {
                AndroidUtilities.cancelRunOnUIThread(syncTicker);
                lineViews.clear();
                currentResult = null;
                activeIndex = -1;
            });
            sheet.show();

            fetchLyrics(msg, result -> {
                if (sheet == null || !sheet.isShowing() || linesContainer == null) return;
                linesContainer.removeAllViews();
                lineViews.clear();
                currentResult = result;
                if (result == null || result.lines.isEmpty()) {
                    if (syncBadge != null) syncBadge.setVisibility(View.GONE);
                    TextView emptyTv = new TextView(context);
                    emptyTv.setText("No se encontraron letras para esta pista.");
                    emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
                    emptyTv.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, 150));
                    emptyTv.setGravity(Gravity.CENTER);
                    emptyTv.setPadding(0, dp(36), 0, dp(36));
                    linesContainer.addView(emptyTv);
                    return;
                }
                if (syncBadge != null) {
                    syncBadge.setText(result.synced ? "Sincronizada" : "Letra");
                    syncBadge.setVisibility(View.VISIBLE);
                }
                for (int i = 0; i < result.lines.size(); i++) {
                    final LyricLine line = result.lines.get(i);
                    TextView tv = new TextView(context);
                    tv.setText(line.text);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, result.synced ? 17f : 15.5f);
                    tv.setTypeface(result.synced ? AndroidUtilities.bold() : null);
                    tv.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, result.synced ? 110 : 225));
                    tv.setPadding(dp(4), dp(9), dp(4), dp(9));
                    if (result.synced && line.timeMs >= 0) {
                        tv.setOnClickListener(v -> {
                            MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                            long durMs = MediaController.getInstance().getDuration();
                            if (playing != null && durMs > 0) {
                                float progress = Math.min(1f, Math.max(0f, line.timeMs / (float) durMs));
                                MediaController.getInstance().seekToProgress(playing, progress);
                                updateProgress(line.timeMs);
                            }
                        });
                    }
                    lineViews.add(tv);
                    linesContainer.addView(tv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                }
                MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                if (playing != null) {
                    updateProgress(getExactPlaybackPositionMs(playing));
                    if (result.synced && !MediaController.getInstance().isMessagePaused()) {
                        AndroidUtilities.cancelRunOnUIThread(syncTicker);
                        AndroidUtilities.runOnUIThread(syncTicker, 120);
                    }
                }
            });
        }

        public void onPlayStateChanged() {
            if (sheet == null || !sheet.isShowing() || currentResult == null || !currentResult.synced) {
                return;
            }
            AndroidUtilities.cancelRunOnUIThread(syncTicker);
            if (!MediaController.getInstance().isMessagePaused()) {
                AndroidUtilities.runOnUIThread(syncTicker, 120);
            }
        }

        public void updateProgress(long posMs) {
            if (sheet == null || !sheet.isShowing() || currentResult == null || !currentResult.synced || lineViews.isEmpty()) {
                return;
            }
            int idx = findActiveLineIndex(currentResult.lines, posMs);
            if (idx == activeIndex || idx < 0 || idx >= lineViews.size()) {
                return;
            }
            if (activeIndex >= 0 && activeIndex < lineViews.size()) {
                TextView prev = lineViews.get(activeIndex);
                prev.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, 110));
                prev.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
            }
            activeIndex = idx;
            TextView cur = lineViews.get(idx);
            cur.setTextColor(accentColor);
            cur.setPivotX(0f);
            cur.animate().scaleX(1.04f).scaleY(1.04f).setDuration(180).start();
            if (scrollView != null) {
                int targetY = Math.max(0, cur.getTop() - scrollView.getHeight() / 3);
                scrollView.smoothScrollTo(0, targetY);
            }
        }

        public void dismiss() {
            AndroidUtilities.cancelRunOnUIThread(syncTicker);
            if (sheet != null && sheet.isShowing()) {
                sheet.dismiss();
            }
            sheet = null;
        }
    }
}
