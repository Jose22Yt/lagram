package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LagramThermalController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.ui.Components.wavy.MargeletWavyArc;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.PearlV4;
import org.telegram.ui.Components.blur3.drawable.LagramReferenceGlass;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.ui.lagram.LagramGlassContrastPolicy;
import org.telegram.utils.glass.GlassCaptureSourceCanvas;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.positions.GlassPositionsMerger;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.utils.glass.source.GlassSourceRenderNode;

import me.vkryl.core.BitwiseUtils;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Redesigned Lagram Music+ full-screen Liquid Glass player, full-screen synced LRC lyrics,
 * and sleep timer using the exact same Liquid Glass surface & GlassRimRenderer specular rim
 * as Lagram's chat bars.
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
    // Reopening lyrics while the same lookup is running must not enqueue another HTTP request.
    // Guarded by LYRICS_CACHE, including the cache check and completion handoff.
    private static final HashMap<String, ArrayList<Utilities.Callback<LyricsResult>>> LYRICS_IN_FLIGHT = new HashMap<>();
    private static final java.util.HashMap<String, Long> LYRICS_MISS_UNTIL = new java.util.HashMap<>();
    private static final ExecutorService LYRICS_EXECUTOR;
    static {
        ThreadPoolExecutor exec = new ThreadPoolExecutor(
                2, 2, 30L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                r -> {
                    Thread t = new Thread(r, "LagramLyricsNet");
                    t.setDaemon(true);
                    return t;
                }
        );
        exec.allowCoreThreadTimeOut(true);
        LYRICS_EXECUTOR = exec;
    }
    private static final Pattern LRC_TIME_PATTERN = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?]");
    private static final Pattern LRC_OFFSET_PATTERN = Pattern.compile("\\[offset:([+-]?\\d+)]", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLEAN_PARENS = Pattern.compile("(?i)\\s*\\([^)]*(?:official|video|audio|lyrics|hd|hq|remaster|visualizer|clip)[^)]*\\)");
    private static final Pattern CLEAN_BRACKETS = Pattern.compile("(?i)\\s*\\[[^\\]]*(?:official|video|audio|lyrics|hd|hq|remaster|visualizer|clip)[^\\]]*]");

    /**
     * Telegram-themed static surface with the native Lagram attached rim. The same rim is used by
     * search, chat controls, sheets and this player's circles, pills and queue search.
     */
    public static final class LagramGlassDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint domePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF edgeRect = new RectF();
        private final LagramReferenceGlass matte = new LagramReferenceGlass();
        private final boolean isCircle;
        private final float radiusPx;
        private int drawAlpha = 255;
        private int surfaceColor;
        private boolean hasAmbientColor;
        private boolean isDarkSurface = true;
        private int effectGeneration = -1;
        private float lastShaderTop = Float.NaN;
        private float lastShaderBottom = Float.NaN;
        private boolean lastShaderDark;

        public LagramGlassDrawable(int ambientColor, float radiusDp, boolean isCircle, boolean isDark, boolean prominent) {
            this.isCircle = isCircle;
            this.radiusPx = dp(radiusDp);
            edgePaint.setStyle(Paint.Style.STROKE);
            edgePaint.setStrokeWidth(dpf2(0.75f));
            updateStyle(ambientColor, isDark, prominent);
        }

        public void updateStyle(int ambientColor, boolean isDark, boolean prominent) {
            hasAmbientColor = Color.alpha(ambientColor) != 0;
            surfaceColor = hasAmbientColor ? ambientColor : Theme.getColor(Theme.key_dialogBackground);
            isDarkSurface = isDark;
            effectGeneration = -1;
            lastShaderTop = Float.NaN;
            updateSurfaceColor();
            invalidateSelf();
        }

        private void updateSurfaceColor() {
            int generation = org.telegram.utils.glass.GlassEngine.getGlassSettingsGenerationId();
            if (effectGeneration == generation) return;
            effectGeneration = generation;
            final boolean liquid = org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings().isLiquidGlassEnabled;
            if (isDarkSurface) {
                final int darkBase = hasAmbientColor
                        ? ColorUtils.blendARGB(0xFF282A2F, surfaceColor | 0xFF000000, 0.22f)
                        : 0xFF282A2F;
                fillPaint.setColor(Theme.multAlpha(darkBase, liquid ? 0.56f : 0.64f));
                edgePaint.setColor(0x28FFFFFF);
            } else {
                final int lightBase = hasAmbientColor
                        ? ColorUtils.blendARGB(0xFFF3F5F8, surfaceColor | 0xFF000000, 0.06f)
                        : 0xFFF3F5F8;
                fillPaint.setColor(Theme.multAlpha(lightBase, liquid ? 0.72f : 0.82f));
                edgePaint.setColor(0x1C000000);
            }
        }

        private void ensureDomeShader(float top, float bottom) {
            if (lastShaderTop == top && lastShaderBottom == bottom && lastShaderDark == isDarkSurface) {
                return;
            }
            lastShaderTop = top;
            lastShaderBottom = bottom;
            lastShaderDark = isDarkSurface;
            final int[] colors = isDarkSurface
                    ? new int[]{0x24FFFFFF, 0x08FFFFFF, 0x00000000, 0x18000000}
                    : new int[]{0x52FFFFFF, 0x16FFFFFF, 0x00000000, 0x0A0F172A};
            final float[] stops = new float[]{0f, 0.26f, 0.68f, 1f};
            domePaint.setShader(new android.graphics.LinearGradient(0f, top, 0f, bottom, colors, stops, android.graphics.Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            updateSurfaceColor();
            Rect b = getBounds();
            if (b.isEmpty() || drawAlpha <= 0) return;
            if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
                matte.drawMatte(canvas, b, AndroidUtilities.density, isDarkSurface, drawAlpha);
                return;
            }
            rect.set(b);
            final float r = isCircle ? Math.min(rect.width(), rect.height()) / 2f
                    : Math.min(radiusPx, Math.min(rect.width(), rect.height()) / 2f);
            ensureDomeShader(rect.top, rect.bottom);

            final int prevFillAlpha = fillPaint.getAlpha();
            final int prevEdgeAlpha = edgePaint.getAlpha();
            if (drawAlpha < 255) {
                fillPaint.setAlpha((prevFillAlpha * drawAlpha) / 255);
                edgePaint.setAlpha((prevEdgeAlpha * drawAlpha) / 255);
            }
            domePaint.setAlpha(drawAlpha);

            canvas.drawRoundRect(rect, r, r, fillPaint);
            canvas.drawRoundRect(rect, r, r, domePaint);
            org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.drawHairlineBorder(
                    canvas, rect, r, isDarkSurface, drawAlpha);

            fillPaint.setAlpha(prevFillAlpha);
            edgePaint.setAlpha(prevEdgeAlpha);
        }

        @Override
        public void setAlpha(int alpha) {
            drawAlpha = alpha;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    public static Drawable createGlassCircleDrawable(int ambientColor, boolean isDark, boolean prominent) {
        return new LagramGlassDrawable(ambientColor, 0f, true, isDark, prominent);
    }

    public static Drawable createGlassPillDrawable(int ambientColor, float radiusDp, boolean isDark) {
        return new LagramGlassDrawable(ambientColor, radiusDp, false, isDark, false);
    }

    private static boolean sameTrack(MessageObject first, MessageObject second) {
        return first == second || (first != null && second != null && first.currentAccount == second.currentAccount
                && first.getDialogId() == second.getDialogId() && first.getId() == second.getId()
                && first.eventId == second.eventId);
    }

    private static String trackTitle(MessageObject message) {
        String title = message.getMusicTitle();
        return TextUtils.isEmpty(title) ? LocaleController.getString(R.string.LagramMusicUnknownTitle) : title;
    }

    private static String trackArtist(MessageObject message) {
        String artist = message.getMusicAuthor();
        return TextUtils.isEmpty(artist) ? LocaleController.getString(R.string.LagramMusicUnknownArtist) : artist;
    }

    public static long getExactPlaybackPositionMs(MessageObject msg) {
        if (msg == null) return 0L;
        if (msg.audioPositionMs > 0 || msg.audioDurationMs > 0) {
            return Math.max(0L, msg.audioPositionMs);
        }
        return Math.max(0L, msg.audioProgressSec * 1000L);
    }

    public static String formatDurationMs(long ms) {
        if (ms < 0) ms = 0;
        long totalSec = ms / 1000L;
        long h = totalSec / 3600L;
        long m = (totalSec % 3600L) / 60L;
        long s = totalSec % 60L;
        if (h > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        }
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    private static long sleepEndUptimeMs = 0L;
    private static final Runnable SLEEP_STOP_RUNNABLE = () -> {
        sleepEndUptimeMs = 0L;
        MessageObject current = MediaController.getInstance().getPlayingMessageObject();
        if (current != null && current.isMusic() && !MediaController.getInstance().isMessagePaused()) {
            MediaController.getInstance().pauseMessage(current);
        }
    };

    private LagramMusicPlusHelper() {
    }

    public static void scheduleSleepTimer(int minutes) {
        AndroidUtilities.cancelRunOnUIThread(SLEEP_STOP_RUNNABLE);
        if (minutes <= 0) {
            sleepEndUptimeMs = 0L;
            return;
        }
        long delayMs = minutes * 60_000L;
        sleepEndUptimeMs = SystemClock.uptimeMillis() + delayMs;
        AndroidUtilities.runOnUIThread(SLEEP_STOP_RUNNABLE, delayMs);
    }

    public static void cancelSleepTimer() {
        scheduleSleepTimer(0);
    }

    public static boolean isSleepTimerActive() {
        return sleepEndUptimeMs > SystemClock.uptimeMillis();
    }

    public static String getSleepTimerSubtitle() {
        long remMs = sleepEndUptimeMs - SystemClock.uptimeMillis();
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
        Bitmap working = bitmap;
        Bitmap scaled = null;
        boolean copied = false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.getConfig() == Bitmap.Config.HARDWARE) {
                working = bitmap.copy(Bitmap.Config.ARGB_8888, false);
                if (working == null) return 0;
                copied = true;
            }
            scaled = Bitmap.createScaledBitmap(working, 8, 8, true);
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
            if (count == 0) return 0;
            return Color.rgb((int) (r / count), (int) (g / count), (int) (b / count));
        } catch (Throwable ignored) {
            return 0;
        } finally {
            if (scaled != null && scaled != working && scaled != bitmap && !scaled.isRecycled()) {
                scaled.recycle();
            }
            if (copied && working != bitmap && !working.isRecycled()) {
                working.recycle();
            }
        }
    }

    private static GradientDrawable createAmbientScreenBackground(int ambientColor, boolean isDark) {
        int baseBottom = isDark ? 0xFF0E1014 : 0xFFF2F4F8;
        int baseMid = isDark ? 0xFF161920 : 0xFFF7F9FC;
        int topColor;
        int midColor;
        if (ambientColor != 0) {
            topColor = ColorUtils.blendARGB(baseMid, ambientColor, isDark ? 0.42f : 0.22f);
            midColor = ColorUtils.blendARGB(baseBottom, ambientColor, isDark ? 0.18f : 0.08f);
        } else {
            topColor = isDark ? 0xFF1B1F28 : 0xFFE9EEF5;
            midColor = baseMid;
        }
        return new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{topColor, midColor, baseBottom});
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
        final String cacheKey = (artist + "\0" + title).toLowerCase(Locale.ROOT) + "\0" + Math.round(durSec);
        final long nowMs = android.os.SystemClock.elapsedRealtime();
        synchronized (LYRICS_CACHE) {
            LyricsResult cached = LYRICS_CACHE.get(cacheKey);
            if (cached != null) {
                AndroidUtilities.runOnUIThread(() -> callback.run(cached));
                return;
            }
            Long missUntil = LYRICS_MISS_UNTIL.get(cacheKey);
            if (missUntil != null) {
                if (nowMs < missUntil) {
                    AndroidUtilities.runOnUIThread(() -> callback.run(null));
                    return;
                }
                LYRICS_MISS_UNTIL.remove(cacheKey);
            }
            ArrayList<Utilities.Callback<LyricsResult>> pending = LYRICS_IN_FLIGHT.get(cacheKey);
            if (pending != null) {
                pending.add(callback);
                return;
            }
            pending = new ArrayList<>();
            pending.add(callback);
            LYRICS_IN_FLIGHT.put(cacheKey, pending);
        }

        LYRICS_EXECUTOR.execute(() -> {
            LyricsResult res = null;
            try {
                res = queryLrclibGet(title, artist, Math.round(durSec));
                if (res == null) {
                    res = queryLrclibSearch(title, artist);
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
            final ArrayList<Utilities.Callback<LyricsResult>> pending;
            synchronized (LYRICS_CACHE) {
                if (res != null && !res.lines.isEmpty()) {
                    LYRICS_CACHE.put(cacheKey, res);
                    LYRICS_MISS_UNTIL.remove(cacheKey);
                } else {
                    if (LYRICS_MISS_UNTIL.size() > 128) {
                        LYRICS_MISS_UNTIL.clear();
                    }
                    LYRICS_MISS_UNTIL.put(cacheKey, android.os.SystemClock.elapsedRealtime() + 120_000L);
                }
                pending = LYRICS_IN_FLIGHT.remove(cacheKey);
            }
            final LyricsResult finalRes = res;
            AndroidUtilities.runOnUIThread(() -> {
                if (pending != null) {
                    for (Utilities.Callback<LyricsResult> listener : pending) {
                        listener.run(finalRes);
                    }
                }
            });
        });
    }

    private static String cleanTrackQuery(String s) {
        if (s == null) return "";
        String out = CLEAN_PARENS.matcher(s).replaceAll("");
        out = CLEAN_BRACKETS.matcher(out).replaceAll("");
        return out.trim();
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
            conn.setRequestProperty("User-Agent", "Lagram-Android/13.4.6");
            conn.setRequestProperty("Accept-Encoding", "gzip");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                try (InputStream err = conn.getErrorStream()) {
                    if (err != null) {
                        byte[] skip = new byte[512];
                        while (err.read(skip) != -1) {}
                    }
                } catch (Throwable ignored) {}
                return null;
            }
            String enc = conn.getContentEncoding();
            boolean isGzip = enc != null && enc.toLowerCase(Locale.US).contains("gzip");
            StringBuilder sb = new StringBuilder(1024);
            try (InputStream rawIn = conn.getInputStream();
                 InputStream in = isGzip ? new GZIPInputStream(rawIn) : rawIn;
                 BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                final int maxChars = 512 * 1024;
                char[] buf = new char[2048];
                int n;
                while ((n = br.read(buf)) != -1) {
                    if (sb.length() + n > maxChars) {
                        return null;
                    }
                    sb.append(buf, 0, n);
                }
            }
            return sb.toString();
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    public static int findActiveLineIndex(List<LyricLine> lines, long posMs) {
        if (lines == null || lines.isEmpty()) return -1;
        int lo = 0, hi = lines.size() - 1, ans = -1;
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

    /** Crisp vector transport icon (prev / play / pause / next) so it looks razor-sharp at any DPI. */
    private static final class TransportGlyphView extends View {
        static final int TYPE_PREV = 0;
        static final int TYPE_PLAY_PAUSE = 1;
        static final int TYPE_NEXT = 2;

        private final int type;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rectF = new RectF();
        private boolean paused = true;

        TransportGlyphView(Context context, int type) {
            super(context);
            this.type = type;
            paint.setStyle(Paint.Style.FILL);
        }

        void setIconColor(int color) {
            paint.setColor(color);
            invalidate();
        }

        void setPaused(boolean paused) {
            if (this.paused != paused) {
                this.paused = paused;
                invalidate();
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            if (type == TYPE_PLAY_PAUSE) {
                if (paused) {
                    float sz = dp(11.5f);
                    float ox = dp(2f);
                    path.reset();
                    path.moveTo(cx - sz * 0.72f + ox, cy - sz);
                    path.lineTo(cx + sz * 0.95f + ox, cy);
                    path.lineTo(cx - sz * 0.72f + ox, cy + sz);
                    path.close();
                    canvas.drawPath(path, paint);
                } else {
                    float barW = dp(5.5f);
                    float barH = dp(21f);
                    float gap = dp(6f);
                    float r = dp(2.2f);
                    rectF.set(cx - gap / 2f - barW, cy - barH / 2f, cx - gap / 2f, cy + barH / 2f);
                    canvas.drawRoundRect(rectF, r, r, paint);
                    rectF.set(cx + gap / 2f, cy - barH / 2f, cx + gap / 2f + barW, cy + barH / 2f);
                    canvas.drawRoundRect(rectF, r, r, paint);
                }
            } else if (type == TYPE_PREV) {
                float h = dp(8.5f);
                float w = dp(9f);
                float barW = dp(2.8f);
                rectF.set(cx - w - barW * 0.4f, cy - h, cx - w + barW * 0.6f, cy + h);
                canvas.drawRoundRect(rectF, dp(1.2f), dp(1.2f), paint);
                path.reset();
                path.moveTo(cx - w + barW * 0.8f, cy);
                path.lineTo(cx + dp(1.5f), cy - h);
                path.lineTo(cx + dp(1.5f), cy + h);
                path.close();
                canvas.drawPath(path, paint);
                path.reset();
                path.moveTo(cx + dp(0.5f), cy);
                path.lineTo(cx + w + dp(1.5f), cy - h);
                path.lineTo(cx + w + dp(1.5f), cy + h);
                path.close();
                canvas.drawPath(path, paint);
            } else if (type == TYPE_NEXT) {
                float h = dp(8.5f);
                float w = dp(9f);
                float barW = dp(2.8f);
                path.reset();
                path.moveTo(cx - w - dp(1.5f), cy - h);
                path.lineTo(cx - dp(0.5f), cy);
                path.lineTo(cx - w - dp(1.5f), cy + h);
                path.close();
                canvas.drawPath(path, paint);
                path.reset();
                path.moveTo(cx - dp(1.5f), cy - h);
                path.lineTo(cx + w - barW * 0.8f, cy);
                path.lineTo(cx - dp(1.5f), cy + h);
                path.close();
                canvas.drawPath(path, paint);
                rectF.set(cx + w - barW * 0.6f, cy - h, cx + w + barW * 0.4f, cy + h);
                canvas.drawRoundRect(rectF, dp(1.2f), dp(1.2f), paint);
            }
        }
    }

    /** Sleek Liquid Glass interactive seek bar for the full-screen player. */
    private static final class GlassSeekBar extends View {
        interface Delegate {
            void onSeek(float progress);
        }

        private static final float WAVE_TRANSITION_MS = 350f;
        private static final float WAVE_SPEED_RAD_PER_SEC = 3.8f;
        private static final float TWO_PI = (float) (Math.PI * 2.0);

        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path wavePath = new Path();
        private float progress;
        private float progressBeforeDrag;
        private boolean dragging;
        private boolean playing;
        private float waveBlend;
        private float wavePhase;
        private long lastFrameMs;
        private Delegate delegate;

        GlassSeekBar(Context context) {
            super(context);
            trackPaint.setColor(0x38FFFFFF);
            fillPaint.setColor(0xFFFFFFFF);
            thumbPaint.setColor(0xFFFFFFFF);
            wavePaint.setStyle(Paint.Style.STROKE);
            wavePaint.setStrokeCap(Paint.Cap.ROUND);
            wavePaint.setStrokeJoin(Paint.Join.ROUND);
            wavePaint.setColor(0xFFFFFFFF);
        }

        void setColors(int trackColor, int fillColor) {
            trackPaint.setColor(trackColor);
            fillPaint.setColor(fillColor);
            wavePaint.setColor(fillColor);
            thumbPaint.setColor(fillColor);
            invalidate();
        }

        void setPlaying(boolean playing) {
            if (this.playing != playing) {
                this.playing = playing;
                lastFrameMs = 0L;
                if (isShown() && getWindowVisibility() == VISIBLE) {
                    invalidate();
                }
            }
        }

        void setDelegate(Delegate delegate) {
            this.delegate = delegate;
        }

        void setProgress(float p) {
            if (!dragging) {
                float nextProgress = Math.max(0f, Math.min(1f, p));
                if (progress != nextProgress) {
                    progress = nextProgress;
                    invalidate();
                }
            }
        }

        boolean isDragging() {
            return dragging;
        }

        void cancelDrag() {
            if (dragging) {
                dragging = false;
                progress = progressBeforeDrag;
                lastFrameMs = 0L;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                invalidate();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            if (dragging) {
                dragging = false;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
            }
            lastFrameMs = 0L;
            super.onDetachedFromWindow();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility != VISIBLE) {
                lastFrameMs = 0L;
            } else if (playing && !dragging) {
                invalidate();
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float pad = dp(8);
            float w = getWidth() - pad * 2;
            if (w <= 0) return;

            final boolean visible = isShown() && getWindowVisibility() == VISIBLE;
            final boolean allowWave = LagramConfig.isWavyMusicSeekBarEnabled()
                    && !LagramThermalController.isHot()
                    && MargeletWavyArc.isSystemAnimationsEnabled();
            final boolean wantWave = allowWave && playing && !dragging;
            final float targetBlend = wantWave ? 1f : 0f;

            if (visible && (wantWave || waveBlend != targetBlend)) {
                long now = SystemClock.uptimeMillis();
                long dtMs = lastFrameMs == 0L ? 0L : Math.min(50L, Math.max(0L, now - lastFrameMs));
                lastFrameMs = now;
                if (dtMs > 0L) {
                    float blendStep = dtMs / WAVE_TRANSITION_MS;
                    if (waveBlend < targetBlend) {
                        waveBlend = Math.min(targetBlend, waveBlend + blendStep);
                    } else if (waveBlend > targetBlend) {
                        waveBlend = Math.max(targetBlend, waveBlend - blendStep);
                    }
                    wavePhase += (dtMs / 1000f) * WAVE_SPEED_RAD_PER_SEC;
                    if (wavePhase >= TWO_PI) {
                        wavePhase -= TWO_PI;
                    }
                }
            } else {
                lastFrameMs = 0L;
                if (!allowWave) {
                    waveBlend = 0f;
                }
            }

            float cy = getHeight() / 2f;
            float barH = dragging ? dp(7f) : dp(4.5f);
            float r = barH / 2f;
            rect.set(pad, cy - barH / 2f, pad + w, cy + barH / 2f);
            canvas.drawRoundRect(rect, r, r, trackPaint);

            float fillEnd = pad + w * progress;
            float fillW = fillEnd - pad;
            float amp = dpf2(2.6f) * waveBlend;

            if (amp > 0.05f && fillW > barH) {
                float waveLen = dp(36f);
                float freq = TWO_PI / waveLen;
                float edgeLen = Math.min(dp(12f), fillW * 0.25f);
                float step = dp(2f);
                wavePaint.setStrokeWidth(barH);
                wavePath.rewind();
                wavePath.moveTo(pad, cy);
                for (float x = step; x < fillW; x += step) {
                    float taper = edgeLen > 0f ? Math.min(1f, Math.min(x, fillW - x) / edgeLen) : 1f;
                    float y = cy + (float) Math.sin(x * freq - wavePhase) * amp * taper;
                    wavePath.lineTo(pad + x, y);
                }
                wavePath.lineTo(fillEnd, cy);
                canvas.drawPath(wavePath, wavePaint);
            } else {
                rect.set(pad, cy - barH / 2f, Math.max(pad + barH, fillEnd), cy + barH / 2f);
                canvas.drawRoundRect(rect, r, r, fillPaint);
            }

            float thumbR = dragging ? dp(8f) : dp(5.5f);
            canvas.drawCircle(fillEnd, cy, thumbR, thumbPaint);

            if (visible && (wantWave || waveBlend != targetBlend)) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float pad = dp(8);
            float w = getWidth() - pad * 2;
            if (!isEnabled() || w <= 0) return false;
            float p = Math.max(0f, Math.min(1f, (event.getX() - pad) / w));
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    progressBeforeDrag = progress;
                    dragging = true;
                    lastFrameMs = 0L;
                    progress = p;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) return false;
                    progress = p;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    cancelDrag();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!dragging) return false;
                    dragging = false;
                    lastFrameMs = 0L;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    progress = p;
                    invalidate();
                    if (delegate != null) {
                        delegate.onSeek(progress);
                    }
                    return true;
            }
            return super.onTouchEvent(event);
        }
    }

    /**
     * Full-screen redesigned Liquid Glass Music Player hosted inside AudioPlayerAlert's root container.
     */
    public static final class FullScreenPlayerView extends FrameLayout {
        public interface Callbacks {
            void onDismissRequested();
            void onLyricsRequested();
            void onSleepTimerRequested();
            void onMoreOptionsRequested(View anchor);
            void onRenderFailure(Throwable error);
        }

        private final Theme.ResourcesProvider resourcesProvider;
        private final Callbacks callbacks;

        private final ImageView closeBtn;
        private final TextView queuePill;
        private final ImageView playlistBtn;
        private final FrameLayout coverCard;
        private final BackupImageView coverImage;
        private final ImageView coverPlaceholder;
        private final ScrollView scroller;
        private FrameLayout queuePanel;
        private ImageView queueBackBtn;
        private TextView queueTitleTv;
        private TextView queueShuffleBtn;
        private RecyclerView queueList;
        private EditText queueSearch;
        private QueueAdapter queueAdapter;
        private MessageObject currentTrack;
        private long displayedElapsed = -1;
        private long displayedDuration = -1;
        private float displayedSpeed = Float.NaN;
        private int displayedRepeatMode = Integer.MIN_VALUE;
        private int displayedRepeatColor;
        private final TextView titleTv;
        private final TextView artistTv;
        private final GlassSeekBar seekBar;
        private final TextView elapsedTv;
        private final TextView durationTv;
        private final TransportGlyphView prevBtn;
        private final TransportGlyphView playPauseBtn;
        private final TransportGlyphView nextBtn;
        private final TextView lyricsPill;
        private final ImageView repeatBtn;
        private final TextView speedPill;
        private final TextView timerPill;
        private final ImageView moreBtn;

        private final GlassEngine playerGlassEngine = new GlassEngine();
        private final GlassSourceColor playerColorSource = new GlassSourceColor();
        private final BlurredBackgroundDrawableViewFactory playerGlassFactory;
        private @Nullable GlassCaptureSourceCanvas playerCaptureCanvas;
        private final ArrayList<BlurredBackgroundDrawable> playerGlassDrawables = new ArrayList<>();
        private @Nullable Drawable ambientBackgroundDrawable;

        private int ambientColor;
        private boolean renderFailureReported;
        private Bitmap lastCoverBitmap;
        private AudioInfo lastArtworkInfo;
        private final float[] speedCycle = new float[]{1f, 1.25f, 1.5f, 2f, 0.75f};

        private final Runnable timerTicker = this::updateTimerLabel;
        private final Runnable artworkLoader = this::loadArtwork;
        private final Runnable queueSearchUpdater = () -> {
            if (queuePanel != null && queuePanel.getVisibility() == VISIBLE && queueAdapter != null) {
                queueAdapter.refresh();
            }
        };
        private int previousPlaybackOrder;
        private TextView orderButton;

        public FullScreenPlayerView(Context context, Theme.ResourcesProvider resourcesProvider, Callbacks callbacks) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            this.callbacks = callbacks;
            setClickable(true);
            setFocusable(true);
            setClipChildren(false);
            setClipToPadding(false);

            playerGlassEngine.setRoot(this);
            playerGlassEngine.setPositionsMerger(new GlassPositionsMerger(GlassPositionsMerger.Distance.INFINITE, GlassPositionsMerger.Distance.dp(48)));
            playerColorSource.setColor(Theme.isCurrentThemeDark() ? 0xFF161920 : 0xFFF7F9FC);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                playerCaptureCanvas = new GlassCaptureSourceCanvas();
                GlassSourceRenderNode glassNode = new GlassSourceRenderNode(playerColorSource);
                glassNode.setUnderSource(playerColorSource);
                glassNode.setGlassCaptureSourceCanvas(playerCaptureCanvas, GlassCaptureSourceCanvas.SourceIndex.GLASS);
                GlassSourceRenderNode frostedNode = new GlassSourceRenderNode(playerColorSource);
                frostedNode.setUnderSource(playerColorSource);
                frostedNode.setGlassCaptureSourceCanvas(playerCaptureCanvas, GlassCaptureSourceCanvas.SourceIndex.FROSTED_GLASS);
                playerGlassFactory = new BlurredBackgroundDrawableViewFactory(glassNode, frostedNode, playerColorSource);
                playerGlassFactory.setGlassEngine(playerGlassEngine);
                playerGlassFactory.setLiquidGlassEffectAllowed(true);
                playerCaptureCanvas.setRootView(this);
                playerCaptureCanvas.setAllowDownsample(true);
                playerCaptureCanvas.setCapture((canvas, position) -> {
                    if (ambientBackgroundDrawable != null) {
                        ambientBackgroundDrawable.setBounds(0, 0, getWidth(), getHeight());
                        ambientBackgroundDrawable.draw(canvas);
                    }
                });
                playerGlassEngine.setGlassInvalidationListener(flags -> {
                    if (playerCaptureCanvas == null || getWidth() <= 0 || getHeight() <= 0) {
                        return;
                    }
                    if (!GlassEngine.getCurrentGlassSettings().isBlurEnabled) {
                        return;
                    }
                    if (BitwiseUtils.hasFlag(flags, GlassEngine.FLAG_INVALIDATED_POSITIONS)
                            || BitwiseUtils.hasFlag(flags, GlassEngine.FLAG_INVALIDATED_SCROLL_EDGES)) {
                        playerCaptureCanvas.setPositions(playerGlassEngine.getAllVisibleDrawablesWithDisplayListPositionsMerged());
                    }
                    playerCaptureCanvas.setOffset(playerGlassEngine.getScrollOffsetX(), playerGlassEngine.getScrollOffsetY());
                    playerCaptureCanvas.invalidate();
                });
            } else {
                playerGlassFactory = new BlurredBackgroundDrawableViewFactory(playerColorSource);
                playerGlassFactory.setGlassEngine(playerGlassEngine);
            }

            boolean isDark = Theme.isCurrentThemeDark();
            int primaryInk = isDark ? Color.WHITE : 0xFF121418;
            int secondaryInk = ColorUtils.setAlphaComponent(primaryInk, 168);

            LinearLayout content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setClipChildren(false);
            content.setClipToPadding(false);
            int topInset = AndroidUtilities.statusBarHeight + dp(10);
            int bottomInset = AndroidUtilities.navigationBarHeight + dp(18);
            content.setPadding(dp(22), topInset, dp(22), bottomInset);
            scroller = new ScrollView(context);
            scroller.setFillViewport(true);
            scroller.setVerticalScrollBarEnabled(false);
            scroller.setClipChildren(false);
            scroller.setClipToPadding(false);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                scroller.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) ->
                        playerGlassEngine.onScrolled(scrollX - oldScrollX, scrollY - oldScrollY));
            }
            scroller.addView(content, new ScrollView.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            addView(scroller, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            // 1. Top bar
            LinearLayout topBar = new LinearLayout(context);
            topBar.setOrientation(LinearLayout.HORIZONTAL);
            topBar.setClipChildren(false);
            topBar.setClipToPadding(false);
            topBar.setGravity(Gravity.CENTER_VERTICAL);

            closeBtn = new ImageView(context);
            closeBtn.setScaleType(ImageView.ScaleType.CENTER);
            closeBtn.setImageResource(R.drawable.ic_ab_back);
            closeBtn.setRotation(-90f);
            closeBtn.setColorFilter(new PorterDuffColorFilter(primaryInk, PorterDuff.Mode.SRC_IN));
            ScaleStateListAnimator.apply(closeBtn, 0.08f, 1.5f);
            closeBtn.setOnClickListener(v -> {
                if (callbacks != null) callbacks.onDismissRequested();
            });
            topBar.addView(closeBtn, LayoutHelper.createLinear(42, 42));

            FrameLayout pillWrap = new FrameLayout(context);
            pillWrap.setClipChildren(false);
            pillWrap.setClipToPadding(false);
            queuePill = new TextView(context);
            queuePill.setText(LocaleController.getString(R.string.LagramMusicQueue));
            queuePill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
            queuePill.setTypeface(AndroidUtilities.bold());
            queuePill.setTextColor(primaryInk);
            queuePill.setGravity(Gravity.CENTER);
            queuePill.setPadding(dp(16), 0, dp(16), 0);
            queuePill.setSingleLine(true);
            ScaleStateListAnimator.apply(queuePill, 0.05f, 1.4f);
            queuePill.setOnClickListener(v -> openQueue());
            pillWrap.addView(queuePill, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 36, Gravity.CENTER));
            topBar.addView(pillWrap, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            playlistBtn = new ImageView(context);
            playlistBtn.setScaleType(ImageView.ScaleType.CENTER);
            playlistBtn.setImageResource(R.drawable.msg_list);
            playlistBtn.setColorFilter(new PorterDuffColorFilter(primaryInk, PorterDuff.Mode.SRC_IN));
            ScaleStateListAnimator.apply(playlistBtn, 0.08f, 1.5f);
            playlistBtn.setOnClickListener(v -> openQueue());
            topBar.addView(playlistBtn, LayoutHelper.createLinear(42, 42));
            content.addView(topBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            // 2. Hero album art centered
            FrameLayout coverStage = new FrameLayout(context) {
                @Override
                protected void onMeasure(int widthSpec, int heightSpec) {
                    int availableHeight = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                            ? dp(120) : MeasureSpec.getSize(heightSpec);
                    int side = Math.min(dp(286), Math.min(MeasureSpec.getSize(widthSpec), availableHeight));
                    ViewGroup.LayoutParams artwork = coverCard.getLayoutParams();
                    artwork.width = artwork.height = side;
                    super.onMeasure(widthSpec, heightSpec);
                }
            };
            coverStage.setMinimumHeight(dp(120));
            coverCard = new FrameLayout(context);
            coverCard.setElevation(dp(16));
            coverCard.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(24));
                }
            });
            coverCard.setClipToOutline(true);

            coverPlaceholder = new ImageView(context);
            coverPlaceholder.setScaleType(ImageView.ScaleType.CENTER);
            coverPlaceholder.setImageResource(R.drawable.music_empty);
            coverCard.addView(coverPlaceholder, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            coverImage = new BackupImageView(context);
            coverImage.getImageReceiver().setDelegate((receiver, set, thumb, fromCache) -> {
                if (set && receiver.getParentObject() == currentTrack) {
                    updateCoverAppearance(receiver.getBitmap());
                }
            });
            coverCard.addView(coverImage, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            // Keep album artwork crisp without milky overlay.

            coverStage.addView(coverCard, LayoutHelper.createFrame(0, 0, Gravity.CENTER));
            content.addView(coverStage, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 1f, 0, 14, 0, 14));

            // 3. Track title + artist + more menu circle
            LinearLayout metaRow = new LinearLayout(context);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setClipChildren(false);
            metaRow.setClipToPadding(false);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout metaText = new LinearLayout(context);
            metaText.setOrientation(LinearLayout.VERTICAL);

            titleTv = new TextView(context);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 21f);
            titleTv.setTypeface(AndroidUtilities.bold());
            titleTv.setTextColor(primaryInk);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            metaText.addView(titleTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            artistTv = new TextView(context);
            artistTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
            artistTv.setTextColor(secondaryInk);
            artistTv.setSingleLine(true);
            artistTv.setEllipsize(TextUtils.TruncateAt.END);
            metaText.addView(artistTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));

            metaRow.addView(metaText, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 12, 0));

            moreBtn = new ImageView(context);
            moreBtn.setScaleType(ImageView.ScaleType.CENTER);
            moreBtn.setImageResource(R.drawable.ic_ab_other);
            moreBtn.setColorFilter(new PorterDuffColorFilter(primaryInk, PorterDuff.Mode.SRC_IN));
            ScaleStateListAnimator.apply(moreBtn, 0.08f, 1.5f);
            moreBtn.setOnClickListener(v -> {
                if (callbacks != null) callbacks.onMoreOptionsRequested(v);
            });
            metaRow.addView(moreBtn, LayoutHelper.createLinear(38, 38));
            content.addView(metaRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 14));

            // 4. SeekBar + timestamps
            seekBar = new GlassSeekBar(context);
            seekBar.setDelegate(p -> {
                MediaController media = MediaController.getInstance();
                if (currentTrack != null && sameTrack(currentTrack, media.getPlayingMessageObject())) {
                    media.seekToProgress(currentTrack, p);
                }
            });
            content.addView(seekBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 28));

            LinearLayout timeRow = new LinearLayout(context);
            timeRow.setOrientation(LinearLayout.HORIZONTAL);
            timeRow.setPadding(dp(8), 0, dp(8), 0);

            elapsedTv = new TextView(context);
            elapsedTv.setText("0:00");
            elapsedTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
            elapsedTv.setTextColor(secondaryInk);
            timeRow.addView(elapsedTv, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            durationTv = new TextView(context);
            durationTv.setText("0:00");
            durationTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
            durationTv.setTextColor(secondaryInk);
            durationTv.setGravity(Gravity.END);
            timeRow.addView(durationTv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            content.addView(timeRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 18));

            // 5. Transport controls (Liquid Glass circles)
            LinearLayout transportRow = new LinearLayout(context);
            transportRow.setOrientation(LinearLayout.HORIZONTAL);
            transportRow.setClipChildren(false);
            transportRow.setClipToPadding(false);
            transportRow.setGravity(Gravity.CENTER);

            prevBtn = new TransportGlyphView(context, TransportGlyphView.TYPE_PREV);
            prevBtn.setIconColor(primaryInk);
            ScaleStateListAnimator.apply(prevBtn, 0.08f, 1.5f);
            prevBtn.setOnClickListener(v -> MediaController.getInstance().playPreviousMessage());
            transportRow.addView(prevBtn, LayoutHelper.createLinear(54, 54, 0, 0, 24, 0));

            playPauseBtn = new TransportGlyphView(context, TransportGlyphView.TYPE_PLAY_PAUSE);
            playPauseBtn.setIconColor(primaryInk);
            ScaleStateListAnimator.apply(playPauseBtn, 0.08f, 1.5f);
            playPauseBtn.setOnClickListener(v -> {
                MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                if (playing != null) {
                    if (MediaController.getInstance().isMessagePaused()) {
                        MediaController.getInstance().playMessage(playing);
                    } else {
                        MediaController.getInstance().pauseMessage(playing);
                    }
                    syncPlaybackState();
                }
            });
            transportRow.addView(playPauseBtn, LayoutHelper.createLinear(74, 74));

            nextBtn = new TransportGlyphView(context, TransportGlyphView.TYPE_NEXT);
            nextBtn.setIconColor(primaryInk);
            ScaleStateListAnimator.apply(nextBtn, 0.08f, 1.5f);
            nextBtn.setOnClickListener(v -> MediaController.getInstance().playNextMessage());
            transportRow.addView(nextBtn, LayoutHelper.createLinear(54, 54, 24, 0, 0, 0));

            content.addView(transportRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 22));

            // 6. Bottom Liquid Glass action pills
            LinearLayout actionsRow = new LinearLayout(context);
            actionsRow.setOrientation(LinearLayout.HORIZONTAL);
            actionsRow.setClipChildren(false);
            actionsRow.setClipToPadding(false);
            actionsRow.setGravity(Gravity.CENTER);

            lyricsPill = new TextView(context);
            lyricsPill.setText(LocaleController.getString(R.string.LagramMusicLyrics));
            lyricsPill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            lyricsPill.setTypeface(AndroidUtilities.bold());
            lyricsPill.setTextColor(primaryInk);
            lyricsPill.setGravity(Gravity.CENTER);
            lyricsPill.setSingleLine();
            lyricsPill.setEllipsize(TextUtils.TruncateAt.END);
            lyricsPill.setPadding(dp(12), 0, dp(12), 0);
            ScaleStateListAnimator.apply(lyricsPill, 0.06f, 1.4f);
            lyricsPill.setOnClickListener(v -> {
                if (callbacks != null) callbacks.onLyricsRequested();
            });
            actionsRow.addView(lyricsPill, LayoutHelper.createLinear(0, 44, 1f, 0, 0, 10, 0));

            repeatBtn = new ImageView(context);
            repeatBtn.setScaleType(ImageView.ScaleType.CENTER);
            repeatBtn.setImageResource(R.drawable.player_new_repeatall);
            ScaleStateListAnimator.apply(repeatBtn, 0.08f, 1.5f);
            repeatBtn.setOnClickListener(v -> {
                int nextMode = (SharedConfig.repeatMode + 1) % 3;
                SharedConfig.setRepeatMode(nextMode);
                updateRepeatIcon();
            });
            actionsRow.addView(repeatBtn, LayoutHelper.createLinear(44, 44, 0, 0, 10, 0));

            speedPill = new TextView(context);
            speedPill.setText("1x");
            speedPill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            speedPill.setTypeface(AndroidUtilities.bold());
            speedPill.setTextColor(primaryInk);
            speedPill.setGravity(Gravity.CENTER);
            speedPill.setSingleLine(true);
            speedPill.setMinWidth(dp(44));
            speedPill.setPadding(dp(14), 0, dp(14), 0);
            ScaleStateListAnimator.apply(speedPill, 0.06f, 1.4f);
            speedPill.setOnClickListener(v -> {
                float cur = MediaController.getInstance().getPlaybackSpeed(true);
                float next = 1f;
                for (int i = 0; i < speedCycle.length; i++) {
                    if (Math.abs(cur - speedCycle[i]) < 0.08f) {
                        next = speedCycle[(i + 1) % speedCycle.length];
                        break;
                    }
                }
                MediaController.getInstance().setPlaybackSpeed(true, next);
                updateSpeedLabel();
            });
            actionsRow.addView(speedPill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 44, 0, 0, 10, 0));

            timerPill = new TextView(context);
            timerPill.setText(LocaleController.getString(R.string.LagramMusicTimer));
            timerPill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            timerPill.setTypeface(AndroidUtilities.bold());
            timerPill.setTextColor(primaryInk);
            timerPill.setGravity(Gravity.CENTER);
            timerPill.setSingleLine();
            timerPill.setEllipsize(TextUtils.TruncateAt.END);
            timerPill.setPadding(dp(12), 0, dp(12), 0);
            ScaleStateListAnimator.apply(timerPill, 0.06f, 1.4f);
            timerPill.setOnClickListener(v -> {
                if (callbacks != null) callbacks.onSleepTimerRequested();
            });
            actionsRow.addView(timerPill, LayoutHelper.createLinear(0, 44, 1f));

            content.addView(actionsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            closeBtn.setContentDescription(LocaleController.getString(R.string.Close));
            playlistBtn.setContentDescription(LocaleController.getString(R.string.LagramMusicQueue));
            prevBtn.setContentDescription(LocaleController.getString(R.string.LagramMusicPrevious));
            nextBtn.setContentDescription(LocaleController.getString(R.string.LagramMusicNext));
            moreBtn.setContentDescription(LocaleController.getString(R.string.LagramMusicOptions));

            bindNativeGlass(closeBtn, 21f);
            bindNativeGlass(queuePill, 18f);
            bindNativeGlass(playlistBtn, 21f);
            bindNativeGlass(moreBtn, 19f);
            bindNativeGlass(prevBtn, 27f);
            bindNativeGlass(playPauseBtn, 37f);
            bindNativeGlass(nextBtn, 27f);
            bindNativeGlass(lyricsPill, 22f);
            bindNativeGlass(repeatBtn, 22f);
            bindNativeGlass(speedPill, 22f);
            bindNativeGlass(timerPill, 22f);

            applyLiquidGlassTheme(0);
        }

        private void bindNativeGlass(View view, float radiusDp) {
            bindNativeGlass(view, radiusDp, PearlV4.CONTROL);
        }

        private void bindNativeGlass(View view, float radiusDp, int pearlRole) {
            BlurredBackgroundDrawable d = playerGlassFactory.create(view, BlurredBackgroundProviderImpl.topPanel(resourcesProvider));
            d.setRadius(dp(radiusDp));
            d.setGlassLabRole(pearlRole, resourcesProvider);
            view.setBackground(d);
            playerGlassDrawables.add(d);
        }

        private boolean isDarkTheme() {
            return resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        }

        public void applyLiquidGlassTheme(int newAmbientColor) {
            ambientColor = newAmbientColor;
            boolean isDark = isDarkTheme();
            int primaryInk = isDark ? Color.WHITE : 0xFF121418;
            int secondaryInk = ColorUtils.setAlphaComponent(primaryInk, 168);
            ambientBackgroundDrawable = createAmbientScreenBackground(ambientColor, isDark);
            setBackground(ambientBackgroundDrawable);
            playerColorSource.setColor(isDark ? 0xFF161920 : 0xFFF7F9FC);

            closeBtn.setColorFilter(new PorterDuffColorFilter(primaryInk, PorterDuff.Mode.SRC_IN));
            playlistBtn.setColorFilter(new PorterDuffColorFilter(primaryInk, PorterDuff.Mode.SRC_IN));
            moreBtn.setColorFilter(new PorterDuffColorFilter(primaryInk, PorterDuff.Mode.SRC_IN));
            prevBtn.setIconColor(primaryInk);
            playPauseBtn.setIconColor(primaryInk);
            nextBtn.setIconColor(primaryInk);
            queuePill.setTextColor(primaryInk);
            lyricsPill.setTextColor(primaryInk);
            speedPill.setTextColor(primaryInk);
            timerPill.setTextColor(primaryInk);
            titleTv.setTextColor(primaryInk);
            artistTv.setTextColor(secondaryInk);
            elapsedTv.setTextColor(secondaryInk);
            durationTv.setTextColor(secondaryInk);

            for (int i = 0; i < playerGlassDrawables.size(); i++) {
                playerGlassDrawables.get(i).updateColors();
            }
            playerGlassEngine.invalidate();

            int trackColor = ColorUtils.setAlphaComponent(primaryInk, isDark ? 56 : 40);
            int fillColor = ambientColor != 0
                    ? ColorUtils.blendARGB(ambientColor, primaryInk, isDark ? 0.55f : 0.25f)
                    : primaryInk;
            seekBar.setColors(trackColor, fillColor);
            if (queuePanel != null) {
                queuePanel.setBackground(createAmbientScreenBackground(ambientColor, isDark));
            }
            if (queueBackBtn != null) {
                queueBackBtn.setColorFilter(primaryInk);
            }
            if (queueTitleTv != null) {
                queueTitleTv.setTextColor(primaryInk);
            }
            if (queueShuffleBtn != null) {
                queueShuffleBtn.setTextColor(SharedConfig.shuffleMusic
                        ? Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider) : primaryInk);
            }
            if (queueSearch != null) {
                queueSearch.setTextColor(primaryInk);
                queueSearch.setHintTextColor(secondaryInk);
            }
            if (orderButton != null) {
                updateQueueOrderButton();
            }
            if (queueAdapter != null && queuePanel != null && queuePanel.getVisibility() == VISIBLE) {
                queueAdapter.notifyDataSetChanged();
            }
            updateRepeatIcon();
            updateTimerLabel();
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            if (renderFailureReported) return;
            try {
                super.dispatchDraw(canvas);
            } catch (RuntimeException | LinkageError error) {
                if (callbacks == null) throw error;
                renderFailureReported = true;
                // Close/report outside the draw pass, without removing views during traversal.
                post(() -> callbacks.onRenderFailure(error));
            }
        }

        private void updateArtwork() {
            removeCallbacks(artworkLoader);
            lastArtworkInfo = null;
            coverImage.setImageDrawable(null);
            updateCoverAppearance(null);
            if (currentTrack != null) {
                post(artworkLoader);
            }
        }

        private void loadArtwork() {
            MessageObject message = currentTrack;
            if (message == null || !isAttachedToWindow()) {
                return;
            }
            try {
                loadArtwork(message);
            } catch (RuntimeException e) {
                FileLog.e(e);
                coverImage.setImageDrawable(null);
                updateCoverAppearance(null);
            }
        }

        private void loadArtwork(MessageObject message) {
            AudioInfo info = MediaController.getInstance().getAudioInfo();
            lastArtworkInfo = info;
            Bitmap embeddedCover = info != null ? info.getCover() : null;
            if (embeddedCover != null && !embeddedCover.isRecycled()) {
                coverImage.setImageBitmap(embeddedCover);
                updateCoverAppearance(embeddedCover);
            } else {
                String artwork = message.getArtworkUrl(false);
                ImageLocation primary = TextUtils.isEmpty(artwork) ? null : ImageLocation.getForPath(artwork);
                ImageLocation thumb = AudioPlayerAlert.getArtworkThumbImageLocation(message);
                if (primary != null || thumb != null) {
                    coverImage.setImage(primary, "360_360", thumb, "120_120", 0, message);
                    updateCoverAppearance(coverImage.getImageReceiver().getBitmap());
                }
            }
        }

        private void updateCoverAppearance(Bitmap bitmap) {
            bitmap = bitmap != null && !bitmap.isRecycled() ? bitmap : null;
            if (bitmap != lastCoverBitmap) {
                lastCoverBitmap = bitmap;
                applyLiquidGlassTheme(extractAmbientColor(bitmap));
                if (queuePanel != null) {
                    queuePanel.setBackground(createAmbientScreenBackground(ambientColor, isDarkTheme()));
                }
            }
            coverPlaceholder.setVisibility(bitmap == null ? VISIBLE : INVISIBLE);
        }

        public Bitmap getLastCoverBitmap() {
            return lastCoverBitmap;
        }

        public int getAmbientColor() {
            return ambientColor;
        }

        public void syncTrackInfo(@Nullable MessageObject message) {
            boolean changed = currentTrack != message;
            if (changed) {
                currentTrack = message;
                seekBar.cancelDrag();
                titleTv.setText(message != null ? trackTitle(message) : "");
                artistTv.setText(message != null ? trackArtist(message) : "");
                updateArtwork();
                refreshQueue();
            } else if (message != null && lastCoverBitmap == null
                    && MediaController.getInstance().getAudioInfo() != null
                    && MediaController.getInstance().getAudioInfo() != lastArtworkInfo) {
                // Retry when metadata arrives, not on every unrelated file notification.
                removeCallbacks(artworkLoader);
                post(artworkLoader);
            }
            updateProgress(message);
            syncPlaybackState();
            updateSpeedLabel();
            updateRepeatIcon();
            updateTimerLabel();
            moreBtn.setVisibility(message != null && message.eventId == 0 && message.getId() > -2000000000 ? VISIBLE : INVISIBLE);
            lyricsPill.setEnabled(message != null);
            prevBtn.setEnabled(message != null);
            nextBtn.setEnabled(message != null);
        }

        private void syncPlaybackState() {
            MediaController media = MediaController.getInstance();
            boolean canPlay = currentTrack != null && !media.isDownloadingCurrentMessage();
            boolean paused = !canPlay || media.isMessagePaused();
            playPauseBtn.setEnabled(canPlay);
            playPauseBtn.setPaused(paused);
            seekBar.setPlaying(!paused);
            playPauseBtn.setContentDescription(LocaleController.getString(paused ? R.string.AccActionPlay : R.string.AccActionPause));
            float targetScale = paused ? 0.92f : 1.0f;
            if (coverScale != targetScale) {
                coverScale = targetScale;
                coverCard.animate().scaleX(targetScale).scaleY(targetScale).setDuration(240).start();
            }
        }

        private float coverScale = 1f;

        public void updateProgress(MessageObject message) {
            long duration = message == null ? 0L : message.audioDurationMs > 0 ? message.audioDurationMs
                    : Math.max(0L, (long) (message.getDuration() * 1000.0));
            long position = Math.min(duration, getExactPlaybackPositionMs(message));
            if (displayedElapsed != position / 1000) {
                displayedElapsed = position / 1000;
                elapsedTv.setText(formatDurationMs(position));
            }
            if (displayedDuration != duration / 1000) {
                displayedDuration = duration / 1000;
                durationTv.setText(formatDurationMs(duration));
            }
            boolean seekable = duration > 0 && !MediaController.getInstance().isDownloadingCurrentMessage();
            if (!seekable) {
                seekBar.cancelDrag();
            }
            seekBar.setEnabled(seekable);
            seekBar.setProgress(duration > 0 ? position / (float) duration : 0f);
        }

        private void openQueue() {
            if (queuePanel == null) {
                createQueue();
            }
            queuePanel.setVisibility(VISIBLE);
            queuePanel.requestFocus();
            scroller.setVisibility(INVISIBLE);
            playerGlassEngine.invalidate();
            refreshQueue();
            int index = queueAdapter.indexOfCurrent();
            if (index >= 0) {
                queueList.scrollToPosition(index);
            }
        }

        public boolean closeQueue() {
            if (queuePanel == null || queuePanel.getVisibility() != VISIBLE) {
                return false;
            }
            if (queueSearch.hasFocus()) {
                AndroidUtilities.hideKeyboard(queueSearch);
                queueSearch.clearFocus();
            }
            removeCallbacks(queueSearchUpdater);
            queuePanel.setVisibility(GONE);
            queueSearch.setText("");
            scroller.setVisibility(VISIBLE);
            if (seekBar != null) {
                seekBar.invalidate();
            }
            playerGlassEngine.invalidate();
            return true;
        }

        private void createQueue() {
            Context context = getContext();
            boolean dark = isDarkTheme();
            int ink = dark ? Color.WHITE : 0xFF121418;
            queuePanel = new FrameLayout(context);
            queuePanel.setFocusableInTouchMode(true);
            queuePanel.setClipChildren(false);
            queuePanel.setClipToPadding(false);
            queuePanel.setBackground(createAmbientScreenBackground(ambientColor, dark));
            LinearLayout content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setClipChildren(false);
            content.setClipToPadding(false);
            content.setPadding(dp(22), AndroidUtilities.statusBarHeight + dp(10), dp(22), AndroidUtilities.navigationBarHeight + dp(18));
            queuePanel.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            LinearLayout header = new LinearLayout(context);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setClipChildren(false);
            header.setClipToPadding(false);
            queueBackBtn = new ImageView(context);
            queueBackBtn.setScaleType(ImageView.ScaleType.CENTER);
            queueBackBtn.setImageResource(R.drawable.ic_ab_back);
            queueBackBtn.setColorFilter(ink);
            bindNativeGlass(queueBackBtn, 22f);
            ScaleStateListAnimator.apply(queueBackBtn, 0.08f, 1.5f);
            queueBackBtn.setContentDescription(LocaleController.getString(R.string.Back));
            queueBackBtn.setOnClickListener(v -> closeQueue());
            header.addView(queueBackBtn, LayoutHelper.createLinear(44, 44));

            queueTitleTv = new TextView(context);
            queueTitleTv.setText(LocaleController.getString(R.string.LagramMusicQueue));
            queueTitleTv.setTextColor(ink);
            queueTitleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
            queueTitleTv.setTypeface(AndroidUtilities.bold());
            header.addView(queueTitleTv, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 14, 0, 10, 0));

            queueShuffleBtn = new TextView(context);
            queueShuffleBtn.setText(LocaleController.getString(R.string.LagramMusicShuffle));
            queueShuffleBtn.setTextColor(SharedConfig.shuffleMusic
                    ? Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider) : ink);
            queueShuffleBtn.setGravity(Gravity.CENTER);
            queueShuffleBtn.setSingleLine(true);
            queueShuffleBtn.setPadding(dp(16), 0, dp(16), 0);
            queueShuffleBtn.setSelected(SharedConfig.shuffleMusic);
            bindNativeGlass(queueShuffleBtn, 22f);
            ScaleStateListAnimator.apply(queueShuffleBtn, 0.06f, 1.4f);
            queueShuffleBtn.setOnClickListener(v -> {
                MediaController media = MediaController.getInstance();
                if (SharedConfig.shuffleMusic) {
                    media.setPlaybackOrderType(previousPlaybackOrder);
                } else {
                    previousPlaybackOrder = SharedConfig.playOrderReversed ? 1 : 0;
                    media.setPlaybackOrderType(2);
                }
                final int activeInk = isDarkTheme() ? Color.WHITE : 0xFF121418;
                queueShuffleBtn.setSelected(SharedConfig.shuffleMusic);
                queueShuffleBtn.setTextColor(SharedConfig.shuffleMusic
                        ? Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider) : activeInk);
                refreshQueue();
            });
            header.addView(queueShuffleBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 44));
            content.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

            orderButton = new TextView(context);
            orderButton.setText(LocaleController.getString(R.string.LagramMusicReverse));
            orderButton.setGravity(Gravity.CENTER_VERTICAL);
            orderButton.setPadding(dp(18), 0, dp(18), 0);
            bindNativeGlass(orderButton, 22f);
            ScaleStateListAnimator.apply(orderButton, 0.03f, 1.3f);
            updateQueueOrderButton();
            orderButton.setOnClickListener(v -> {
                MediaController.getInstance().setPlaybackOrderType(SharedConfig.playOrderReversed ? 0 : 1);
                refreshQueue();
            });
            content.addView(orderButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 0, 0, 0, 12));

            queueList = new RecyclerView(context);
            queueList.setLayoutManager(new LinearLayoutManager(context));
            queueList.setItemAnimator(null);
            queueList.setClipChildren(false);
            queueList.setClipToPadding(false);
            queueList.setAdapter(queueAdapter = new QueueAdapter());
            queueSearch = new EditText(context);
            queueSearch.setSingleLine();
            queueSearch.setGravity(Gravity.CENTER_VERTICAL);
            queueSearch.setHint(LocaleController.getString(R.string.Search));
            queueSearch.setTextColor(ink);
            queueSearch.setHintTextColor(ColorUtils.setAlphaComponent(ink, 168));
            queueSearch.setPadding(dp(18), 0, dp(18), 0);
            bindNativeGlass(queueSearch, 22f, PearlV4.FIELD);
            queueSearch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence text, int start, int before, int count) {
                    removeCallbacks(queueSearchUpdater);
                    if (queuePanel.getVisibility() == VISIBLE) {
                        postDelayed(queueSearchUpdater, 120);
                    }
                }

                @Override
                public void afterTextChanged(Editable text) {}
            });
            content.addView(queueSearch, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 0, 0, 0, 12));
            content.addView(queueList, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
            addView(queuePanel, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        }

        private void updateQueueOrderButton() {
            orderButton.setVisibility(SharedConfig.shuffleMusic ? GONE : VISIBLE);
            orderButton.setSelected(SharedConfig.playOrderReversed);
            orderButton.setTextColor(SharedConfig.playOrderReversed
                    ? Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider)
                    : isDarkTheme() ? Color.WHITE : 0xFF121418);
        }

        public void refreshQueue() {
            removeCallbacks(queueSearchUpdater);
            MediaController media = MediaController.getInstance();
            int count = media.getActiveMusicQueue().size();
            int playingIndex = media.getPlayingMessageObjectNum();
            if (!media.isMusicQueueForward()) {
                playingIndex = count - playingIndex - 1;
            }
            queuePill.setText(count > 1 && playingIndex >= 0 && playingIndex < count
                    ? LocaleController.formatString(R.string.LagramMusicQueuePosition, playingIndex + 1, count)
                    : LocaleController.getString(R.string.LagramMusicQueue));
            if (queuePanel != null && queuePanel.getVisibility() == VISIBLE) {
                updateQueueOrderButton();
                queueAdapter.refresh();
            }
        }

        private final class QueueAdapter extends RecyclerView.Adapter<QueueHolder> {
            private final ArrayList<MessageObject> tracks = new ArrayList<>();

            void refresh() {
                MediaController media = MediaController.getInstance();
                String query = queueSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
                List<MessageObject> queue = media.getActiveMusicQueue();
                if (queue.isEmpty() && currentTrack != null) {
                    queue = Collections.singletonList(currentTrack);
                }
                tracks.clear();
                for (MessageObject track : queue) {
                    if (query.isEmpty() || trackTitle(track).toLowerCase(Locale.ROOT).contains(query)
                            || trackArtist(track).toLowerCase(Locale.ROOT).contains(query)) {
                        tracks.add(track);
                    }
                }
                if (!media.isMusicQueueForward()) {
                    Collections.reverse(tracks);
                }
                notifyDataSetChanged();
            }

            int indexOfCurrent() {
                for (int i = 0; i < tracks.size(); i++) {
                    if (sameTrack(tracks.get(i), currentTrack)) {
                        return i;
                    }
                }
                return -1;
            }

            @Override
            public int getItemCount() {
                return tracks.size();
            }

            @NonNull
            @Override
            public QueueHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                return new QueueHolder(parent.getContext());
            }

            @Override
            public void onBindViewHolder(@NonNull QueueHolder holder, int position) {
                MessageObject track = tracks.get(position);
                holder.bind(track, sameTrack(currentTrack, track));
            }
        }

        private final class QueuePillDrawable extends Drawable {
            private final RectF body = new RectF();
            private final LagramReferenceGlass matte = new LagramReferenceGlass();
            private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private boolean dark;
            private boolean active;
            private int alpha = 255;

            void setStyle(boolean dark, boolean active) {
                if (this.dark != dark || this.active != active) {
                    this.dark = dark;
                    this.active = active;
                    invalidateSelf();
                }
            }

            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect b = getBounds();
                if (b.isEmpty()) return;
                body.set(b);
                float radius = body.height() * 0.5f;
                if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
                    matte.drawMatte(canvas, b, AndroidUtilities.density, dark, alpha);
                } else if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
                    PearlV4.SHARED.draw(null, canvas, body, radius, PearlV4.CONTROL, dark, alpha);
                } else {
                    activePaint.setColor(dark ? 0x1EFFFFFF : 0x12000000);
                    if (alpha < 255) {
                        activePaint.setAlpha(Math.round(activePaint.getAlpha() * (alpha / 255f)));
                    }
                    canvas.drawRoundRect(body, radius, radius, activePaint);
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.drawHairlineBorder(
                            canvas, body, radius, dark, alpha);
                }
                if (active) {
                    activePaint.setColor(dark ? 0x28FFFFFF : 0x18000000);
                    if (alpha < 255) {
                        activePaint.setAlpha(Math.round(activePaint.getAlpha() * (alpha / 255f)));
                    }
                    canvas.drawRoundRect(body, radius, radius, activePaint);
                }
            }

            @Override
            public void setAlpha(int alpha) {
                this.alpha = alpha;
                invalidateSelf();
            }

            @Override
            public void setColorFilter(@Nullable ColorFilter colorFilter) {}

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        }

        private final class QueueHolder extends RecyclerView.ViewHolder {
            private final TextView title;
            private final TextView artist;
            private final QueuePillDrawable rowBg = new QueuePillDrawable();
            private MessageObject boundMessage;

            QueueHolder(Context context) {
                super(new LinearLayout(context));
                LinearLayout row = (LinearLayout) itemView;
                row.setOrientation(LinearLayout.VERTICAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(58));
                row.setPadding(dp(22), dp(8), dp(22), dp(8));
                row.setBackground(rowBg);
                ScaleStateListAnimator.apply(row, 0.025f, 1.3f);
                row.setOnClickListener(v -> {
                    MessageObject msg = boundMessage;
                    if (msg != null && (sameTrack(msg, currentTrack) || MediaController.getInstance().playMusicQueueItem(msg))) {
                        closeQueue();
                    }
                });
                RecyclerView.LayoutParams layoutParams = new RecyclerView.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
                layoutParams.bottomMargin = dp(8);
                row.setLayoutParams(layoutParams);
                title = new TextView(context);
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
                title.setTypeface(AndroidUtilities.bold());
                title.setSingleLine();
                title.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                artist = new TextView(context);
                artist.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                artist.setSingleLine();
                artist.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(artist, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            }

            void bind(MessageObject message, boolean active) {
                boundMessage = message;
                boolean dark = isDarkTheme();
                int ink = dark ? Color.WHITE : 0xFF121418;
                title.setText(trackTitle(message));
                title.setTextColor(ink);
                artist.setText(trackArtist(message));
                artist.setTextColor(ColorUtils.setAlphaComponent(ink, 175));
                itemView.setSelected(active);
                rowBg.setStyle(dark, active);
            }
        }

        public void updateSpeedLabel() {
            float speed = MediaController.getInstance().getPlaybackSpeed(true);
            if (Float.compare(displayedSpeed, speed) == 0) return;
            // Two significant figures turned 1.25x into 1.3x; preserve preset precision.
            String label = String.format(Locale.US, "%.2f", speed);
            while (label.endsWith("0")) label = label.substring(0, label.length() - 1);
            if (label.endsWith(".")) label = label.substring(0, label.length() - 1);
            speedPill.setText(label + "x");
            displayedSpeed = speed;
        }

        public void updateRepeatIcon() {
            boolean isDark = isDarkTheme();
            int baseInk = isDark ? Color.WHITE : 0xFF121418;
            int mode = SharedConfig.repeatMode;
            int color = mode == 1 || mode == 2
                    ? Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider)
                    : ColorUtils.setAlphaComponent(baseInk, 150);
            if (displayedRepeatMode == mode && displayedRepeatColor == color) return;
            repeatBtn.setImageResource(mode == 2 ? R.drawable.player_new_repeatone : R.drawable.player_new_repeatall);
            repeatBtn.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
            displayedRepeatMode = mode;
            displayedRepeatColor = color;
        }

        public void updateTimerLabel() {
            removeCallbacks(timerTicker);
            String remaining = getSleepTimerSubtitle();
            CharSequence label = remaining == null ? LocaleController.getString(R.string.LagramMusicTimer) : remaining;
            if (!TextUtils.equals(timerPill.getText(), label)) {
                timerPill.setText(label);
            }
            timerPill.setTextColor(remaining != null ? Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider)
                    : isDarkTheme() ? Color.WHITE : 0xFF121418);
            if (remaining != null && isAttachedToWindow()) {
                postDelayed(timerTicker, 1000);
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            playerGlassEngine.setRoot(this);
            playerGlassEngine.invalidate();
            updateTimerLabel();
            if (currentTrack != null && lastCoverBitmap == null) {
                removeCallbacks(artworkLoader);
                post(artworkLoader);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            playerGlassEngine.setRoot(null);
            removeCallbacks(artworkLoader);
            removeCallbacks(timerTicker);
            removeCallbacks(queueSearchUpdater);
            coverCard.animate().cancel();
            seekBar.cancelDrag();
            for (int i = 0, n = playerGlassDrawables.size(); i < n; i++) {
                playerGlassDrawables.get(i).discardDisplayList();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && playerCaptureCanvas != null) {
                playerCaptureCanvas.discardDisplayLists();
            }
            lastCoverBitmap = null;
            super.onDetachedFromWindow();
        }
    }

    /**
     * Full-screen synced LRC lyrics viewer with ambient album-art gradient, Lagram Liquid Glass
     * header and controls, with seeking synced to the player clock.
     */
    public static final class LyricsSheetController {
        private Dialog dialog;
        private LinearLayout linesContainer;
        private ScrollView scrollView;
        private LyricsResult currentResult;
        private final ArrayList<TextView> lineViews = new ArrayList<>();
        private int activeIndex = -1;
        private int accentColor;
        private int normalTextColor;
        private TextView syncBadge;
        private TransportGlyphView miniPlayPause;
        private final AtomicInteger requestGeneration = new AtomicInteger(0);

        private MessageObject lyricsTrack;

        public void onTrackChanged(Context context, MessageObject message, int ambientColor,
                                   Bitmap cover, Theme.ResourcesProvider resourcesProvider) {
            if (dialog == null || !dialog.isShowing()) {
                return;
            }
            if (message == null) {
                dismiss();
            } else if (!sameTrack(lyricsTrack, message)) {
                show(context, message, ambientColor, cover, resourcesProvider);
            } else {
                onPlayStateChanged();
                updateProgress(getExactPlaybackPositionMs(message));
            }
        }

        public void show(Context context, MessageObject msg, int ambientColor, @Nullable Bitmap coverBitmap, Theme.ResourcesProvider resourcesProvider) {
            if (msg == null || context == null) return;
            dismiss();
            lyricsTrack = msg;

            final int gen = requestGeneration.incrementAndGet();
            boolean isDark = Theme.isCurrentThemeDark();
            normalTextColor = isDark ? Color.WHITE : 0xFF121418;
            accentColor = ambientColor != 0
                    ? ColorUtils.blendARGB(ambientColor, isDark ? Color.WHITE : 0xFF000000, isDark ? 0.55f : 0.15f)
                    : Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider);

            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setClipChildren(false);
            root.setClipToPadding(false);
            final Drawable lyricsAmbientBg = createAmbientScreenBackground(ambientColor, isDark);
            root.setBackground(lyricsAmbientBg);
            int topInset = AndroidUtilities.statusBarHeight + dp(12);
            int bottomInset = AndroidUtilities.navigationBarHeight + dp(18);
            root.setPadding(dp(20), topInset, dp(20), bottomInset);

            final GlassEngine lyricsGlassEngine = new GlassEngine();
            lyricsGlassEngine.setRoot(root);
            lyricsGlassEngine.setPositionsMerger(new GlassPositionsMerger(GlassPositionsMerger.Distance.INFINITE, GlassPositionsMerger.Distance.dp(48)));
            final GlassSourceColor lyricsColorSource = new GlassSourceColor();
            lyricsColorSource.setColor(isDark ? 0xFF161920 : 0xFFF7F9FC);
            final BlurredBackgroundDrawableViewFactory lyricsGlassFactory;
            final GlassCaptureSourceCanvas lyricsCapture;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                lyricsCapture = new GlassCaptureSourceCanvas();
                GlassSourceRenderNode gNode = new GlassSourceRenderNode(lyricsColorSource);
                gNode.setUnderSource(lyricsColorSource);
                gNode.setGlassCaptureSourceCanvas(lyricsCapture, GlassCaptureSourceCanvas.SourceIndex.GLASS);
                GlassSourceRenderNode fNode = new GlassSourceRenderNode(lyricsColorSource);
                fNode.setUnderSource(lyricsColorSource);
                fNode.setGlassCaptureSourceCanvas(lyricsCapture, GlassCaptureSourceCanvas.SourceIndex.FROSTED_GLASS);
                lyricsGlassFactory = new BlurredBackgroundDrawableViewFactory(gNode, fNode, lyricsColorSource);
                lyricsGlassFactory.setGlassEngine(lyricsGlassEngine);
                lyricsGlassFactory.setLiquidGlassEffectAllowed(true);
                lyricsCapture.setRootView(root);
                lyricsCapture.setAllowDownsample(true);
                lyricsCapture.setCapture((canvas, position) -> {
                    lyricsAmbientBg.setBounds(0, 0, root.getWidth(), root.getHeight());
                    lyricsAmbientBg.draw(canvas);
                });
                lyricsGlassEngine.setGlassInvalidationListener(flags -> {
                    if (root.getWidth() <= 0 || root.getHeight() <= 0 || !GlassEngine.getCurrentGlassSettings().isBlurEnabled) {
                        return;
                    }
                    if (BitwiseUtils.hasFlag(flags, GlassEngine.FLAG_INVALIDATED_POSITIONS)
                            || BitwiseUtils.hasFlag(flags, GlassEngine.FLAG_INVALIDATED_SCROLL_EDGES)) {
                        lyricsCapture.setPositions(lyricsGlassEngine.getAllVisibleDrawablesWithDisplayListPositionsMerged());
                    }
                    lyricsCapture.setOffset(lyricsGlassEngine.getScrollOffsetX(), lyricsGlassEngine.getScrollOffsetY());
                    lyricsCapture.invalidate();
                });
            } else {
                lyricsCapture = null;
                lyricsGlassFactory = new BlurredBackgroundDrawableViewFactory(lyricsColorSource);
                lyricsGlassFactory.setGlassEngine(lyricsGlassEngine);
            }

            // Header bar with mini cover + title/artist + sync badge + close Liquid Glass circle
            LinearLayout headerRow = new LinearLayout(context);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            headerRow.setClipChildren(false);
            headerRow.setClipToPadding(false);

            ImageView miniCover = new ImageView(context);
            miniCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            miniCover.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(10));
                }
            });
            miniCover.setClipToOutline(true);
            Bitmap coverToShow = coverBitmap;
            if (coverToShow == null) {
                AudioInfo info = MediaController.getInstance().getAudioInfo();
                if (info != null) coverToShow = info.getCover();
            }
            if (coverToShow != null && !coverToShow.isRecycled()) {
                miniCover.setImageBitmap(coverToShow);
            } else {
                miniCover.setImageResource(R.drawable.music_empty);
                miniCover.setScaleType(ImageView.ScaleType.CENTER);
                BlurredBackgroundDrawable miniCoverGlass = lyricsGlassFactory.create(miniCover, BlurredBackgroundProviderImpl.topPanel(resourcesProvider)).setRadius(dp(10));
                miniCoverGlass.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, resourcesProvider);
                miniCoverGlass.setReferenceCard();
                miniCover.setBackground(miniCoverGlass);
            }
            headerRow.addView(miniCover, LayoutHelper.createLinear(44, 44, 0, 0, 12, 0));

            LinearLayout headerText = new LinearLayout(context);
            headerText.setOrientation(LinearLayout.VERTICAL);

            TextView titleTv = new TextView(context);
            titleTv.setText(msg.getMusicTitle());
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16.5f);
            titleTv.setTypeface(AndroidUtilities.bold());
            titleTv.setTextColor(normalTextColor);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            headerText.addView(titleTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            TextView artistTv = new TextView(context);
            artistTv.setText(msg.getMusicAuthor());
            artistTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            artistTv.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, 165));
            artistTv.setSingleLine(true);
            artistTv.setEllipsize(TextUtils.TruncateAt.END);
            headerText.addView(artistTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

            headerRow.addView(headerText, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 8, 0));

            syncBadge = new TextView(context);
            syncBadge.setText("Sincronizada");
            syncBadge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f);
            syncBadge.setTypeface(AndroidUtilities.bold());
            syncBadge.setTextColor(normalTextColor);
            syncBadge.setGravity(Gravity.CENTER);
            syncBadge.setMinHeight(dp(26));
            syncBadge.setPadding(dp(12), dp(4), dp(12), dp(4));
            BlurredBackgroundDrawable syncBadgeGlass = lyricsGlassFactory.create(syncBadge, BlurredBackgroundProviderImpl.topPanel(resourcesProvider)).setRadius(dp(14));
            syncBadgeGlass.setGlassLabRole(PearlV4.CONTROL, resourcesProvider);
            syncBadge.setBackground(syncBadgeGlass);
            syncBadge.setVisibility(View.GONE);
            headerRow.addView(syncBadge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));

            ImageView closeBtn = new ImageView(context);
            closeBtn.setScaleType(ImageView.ScaleType.CENTER);
            closeBtn.setImageResource(R.drawable.ic_ab_back);
            closeBtn.setRotation(-90f);
            closeBtn.setColorFilter(new PorterDuffColorFilter(normalTextColor, PorterDuff.Mode.SRC_IN));
            BlurredBackgroundDrawable closeBtnGlass = lyricsGlassFactory.create(closeBtn, BlurredBackgroundProviderImpl.topPanel(resourcesProvider)).setRadius(dp(19));
            closeBtnGlass.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, resourcesProvider);
            closeBtn.setBackground(closeBtnGlass);
            ScaleStateListAnimator.apply(closeBtn, 0.08f, 1.5f);
            closeBtn.setOnClickListener(v -> dismiss());
            headerRow.addView(closeBtn, LayoutHelper.createLinear(38, 38));

            root.addView(headerRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

            // Full-screen lyrics scroll area
            scrollView = new ScrollView(context);
            scrollView.setVerticalScrollBarEnabled(false);
            linesContainer = new LinearLayout(context);
            linesContainer.setOrientation(LinearLayout.VERTICAL);
            linesContainer.setPadding(0, dp(24), 0, dp(120));
            scrollView.addView(linesContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            TextView loadingTv = new TextView(context);
            loadingTv.setText("Buscando letras sincronizadas...");
            loadingTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
            loadingTv.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, 160));
            loadingTv.setGravity(Gravity.CENTER);
            loadingTv.setPadding(0, dp(64), 0, dp(64));
            linesContainer.addView(loadingTv);

            root.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

            // Bottom floating Liquid Glass playback capsule
            LinearLayout miniControls = new LinearLayout(context);
            miniControls.setOrientation(LinearLayout.HORIZONTAL);
            miniControls.setGravity(Gravity.CENTER);
            miniControls.setPadding(dp(18), dp(8), dp(18), dp(8));
            BlurredBackgroundDrawable miniControlsGlass = lyricsGlassFactory.create(miniControls, BlurredBackgroundProviderImpl.topPanel(resourcesProvider)).setRadius(dp(33));
            miniControlsGlass.setGlassLabRole(PearlV4.CONTROL, resourcesProvider);
            miniControlsGlass.setReferencePanel();
            miniControls.setBackground(miniControlsGlass);

            TransportGlyphView miniPrev = new TransportGlyphView(context, TransportGlyphView.TYPE_PREV);
            miniPrev.setIconColor(normalTextColor);
            ScaleStateListAnimator.apply(miniPrev, 0.08f, 1.5f);
            miniPrev.setOnClickListener(v -> MediaController.getInstance().playPreviousMessage());
            miniControls.addView(miniPrev, LayoutHelper.createLinear(44, 44, 0, 0, 18, 0));

            miniPlayPause = new TransportGlyphView(context, TransportGlyphView.TYPE_PLAY_PAUSE);
            miniPlayPause.setIconColor(normalTextColor);
            miniPlayPause.setPaused(MediaController.getInstance().isMessagePaused());
            ScaleStateListAnimator.apply(miniPlayPause, 0.08f, 1.5f);
            miniPlayPause.setOnClickListener(v -> {
                MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                if (playing != null) {
                    if (MediaController.getInstance().isMessagePaused()) {
                        MediaController.getInstance().playMessage(playing);
                    } else {
                        MediaController.getInstance().pauseMessage(playing);
                    }
                    onPlayStateChanged();
                }
            });
            miniControls.addView(miniPlayPause, LayoutHelper.createLinear(50, 50));

            TransportGlyphView miniNext = new TransportGlyphView(context, TransportGlyphView.TYPE_NEXT);
            miniNext.setIconColor(normalTextColor);
            ScaleStateListAnimator.apply(miniNext, 0.08f, 1.5f);
            miniNext.setOnClickListener(v -> MediaController.getInstance().playNextMessage());
            miniControls.addView(miniNext, LayoutHelper.createLinear(44, 44, 18, 0, 0, 0));

            FrameLayout bottomBarWrap = new FrameLayout(context);
            bottomBarWrap.setClipChildren(false);
            bottomBarWrap.setClipToPadding(false);
            bottomBarWrap.addView(miniControls, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));
            root.addView(bottomBarWrap, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 0));

            dialog = new Dialog(context, android.R.style.Theme_Translucent_NoTitleBar);
            dialog.setContentView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            Window window = dialog.getWindow();
            if (window != null) {
                window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                window.setStatusBarColor(Color.TRANSPARENT);
                window.setNavigationBarColor(Color.TRANSPARENT);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    WindowManager.LayoutParams lp = window.getAttributes();
                    lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                    window.setAttributes(lp);
                }
            }
            dialog.setOnDismissListener(d -> {
                lyricsGlassEngine.setRoot(null);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lyricsCapture != null) {
                    lyricsCapture.discardDisplayLists();
                }
                if (dialog == d) {
                    dialog = null;
                    clearLyrics();
                }
            });
            Activity hostActivity = unwrapActivity(context);
            if (hostActivity != null && (hostActivity.isFinishing() || hostActivity.isDestroyed())) {
                lyricsGlassEngine.setRoot(null);
                dialog = null;
                clearLyrics();
                return;
            }
            try {
                dialog.show();
            } catch (Throwable t) {
                FileLog.e(t);
                lyricsGlassEngine.setRoot(null);
                dialog = null;
                clearLyrics();
                return;
            }

            fetchLyrics(msg, result -> {
                if (gen != requestGeneration.get() || dialog == null || !dialog.isShowing() || linesContainer == null) {
                    return;
                }
                linesContainer.removeAllViews();
                lineViews.clear();
                currentResult = result;
                if (result == null || result.lines.isEmpty()) {
                    if (syncBadge != null) syncBadge.setVisibility(View.GONE);
                    TextView emptyTv = new TextView(context);
                    emptyTv.setText("No se encontraron letras para esta pista.");
                    emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
                    emptyTv.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, 160));
                    emptyTv.setGravity(Gravity.CENTER);
                    emptyTv.setPadding(0, dp(64), 0, dp(64));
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
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, result.synced ? 21f : 17.5f);
                    tv.setTypeface(AndroidUtilities.bold());
                    tv.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, result.synced ? 105 : 225));
                    tv.setPadding(dp(4), dp(12), dp(4), dp(12));
                    if (result.synced && line.timeMs >= 0) {
                        tv.setOnClickListener(v -> {
                            MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                            long durMs = MediaController.getInstance().getDuration();
                            if (playing != null && durMs > 0) {
                                float progress = Math.min(1f, Math.max(0f, line.timeMs / (float) durMs));
                                if (sameTrack(lyricsTrack, playing)) {
                                    MediaController.getInstance().seekToProgress(playing, progress);
                                }
                            }
                        });
                    }
                    lineViews.add(tv);
                    linesContainer.addView(tv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                }
                MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                if (sameTrack(lyricsTrack, playing)) {
                    linesContainer.post(() -> {
                        if (gen == requestGeneration.get()) {
                            updateProgress(getExactPlaybackPositionMs(MediaController.getInstance().getPlayingMessageObject()));
                        }
                    });
                }
            });
        }

        public void onPlayStateChanged() {
            if (dialog == null || !dialog.isShowing()) {
                return;
            }
            if (miniPlayPause != null) {
                miniPlayPause.setPaused(MediaController.getInstance().isMessagePaused());
            }
        }

        public void updateProgress(long posMs) {
            if (dialog == null || !dialog.isShowing() || currentResult == null || !currentResult.synced || lineViews.isEmpty()) {
                return;
            }
            int idx = findActiveLineIndex(currentResult.lines, posMs);
            if (idx == activeIndex || idx >= lineViews.size()) {
                return;
            }
            if (activeIndex >= 0 && activeIndex < lineViews.size()) {
                TextView prev = lineViews.get(activeIndex);
                prev.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, 105));
                prev.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
            }
            activeIndex = idx;
            if (idx < 0) {
                return;
            }
            TextView cur = lineViews.get(idx);
            cur.setTextColor(accentColor);
            cur.setPivotX(0f);
            cur.animate().scaleX(1.04f).scaleY(1.04f).setDuration(180).start();
            if (scrollView != null && scrollView.getHeight() > 0) {
                int targetY = Math.max(0, cur.getTop() - scrollView.getHeight() / 3);
                scrollView.smoothScrollTo(0, targetY);
            }
        }

        private static @Nullable Activity unwrapActivity(Context context) {
            Context current = context;
            while (current instanceof ContextWrapper) {
                if (current instanceof Activity) {
                    return (Activity) current;
                }
                current = ((ContextWrapper) current).getBaseContext();
            }
            return null;
        }

        public void dismiss() {
            Dialog dismissed = dialog;
            dialog = null;
            clearLyrics();
            if (dismissed != null) {
                try {
                    if (dismissed.isShowing()) {
                        dismissed.dismiss();
                    }
                } catch (Throwable ignored) {}
            }
        }

        private void clearLyrics() {
            requestGeneration.incrementAndGet();
            lyricsTrack = null;
            for (int i = 0; i < lineViews.size(); i++) {
                lineViews.get(i).animate().cancel();
            }
            lineViews.clear();
            currentResult = null;
            activeIndex = -1;
            linesContainer = null;
            scrollView = null;
            syncBadge = null;
            miniPlayPause = null;
        }
    }
}
