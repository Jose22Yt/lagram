package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.app.Dialog;
import android.content.Context;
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
import android.text.TextUtils;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.GlassRim;
import org.telegram.ui.Components.blur3.drawable.GlassRimRenderer;
import org.telegram.ui.lagram.LagramGlassContrastPolicy;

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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
    private static final ExecutorService LYRICS_EXECUTOR = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "LagramLyricsNet");
        t.setDaemon(true);
        return t;
    });
    private static final Pattern LRC_TIME_PATTERN = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?]");
    private static final Pattern LRC_OFFSET_PATTERN = Pattern.compile("\\[offset:([+-]?\\d+)]", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLEAN_PARENS = Pattern.compile("(?i)\\s*\\([^)]*(?:official|video|audio|lyrics|hd|hq|remaster|visualizer|clip)[^)]*\\)");
    private static final Pattern CLEAN_BRACKETS = Pattern.compile("(?i)\\s*\\[[^\\]]*(?:official|video|audio|lyrics|hd|hq|remaster|visualizer|clip)[^\\]]*]");

    /**
     * Exact Lagram Liquid Glass surface matching BlurredBackgroundProviderImpl.bottomPanelChatActivity:
     * dark charcoal #23252A @ 0.74f (or light frosted) + GlassRimRenderer specular top/bottom crescents.
     */
    public static final class LagramGlassDrawable extends Drawable {
        private final GlassRimRenderer rimRenderer = new GlassRimRenderer();
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float[] radii = new float[8];
        private final boolean isCircle;
        private final float radiusPx;
        private GlassRim rim;
        private int drawAlpha = 255;

        public LagramGlassDrawable(int ambientColor, float radiusDp, boolean isCircle, boolean isDark, boolean prominent) {
            this.isCircle = isCircle;
            this.radiusPx = dp(radiusDp);
            updateStyle(ambientColor, isDark, prominent);
        }

        public void updateStyle(int ambientColor, boolean isDark, boolean prominent) {
            int baseSurface;
            if (isDark) {
                int charcoal = 0xFF23252A;
                if (ambientColor != 0) {
                    charcoal = ColorUtils.blendARGB(charcoal, ambientColor, prominent ? 0.22f : 0.10f);
                }
                baseSurface = LagramGlassContrastPolicy.frostedSurface(Theme.multAlpha(charcoal, prominent ? 0.84f : 0.74f));
            } else {
                int light = 0xFFF4F6FA;
                if (ambientColor != 0) {
                    light = ColorUtils.blendARGB(light, ambientColor, prominent ? 0.14f : 0.06f);
                }
                baseSurface = LagramGlassContrastPolicy.frostedSurface(Theme.multAlpha(light, prominent ? 0.90f : 0.82f));
            }
            fillPaint.setColor(baseSurface);

            int topStroke = isDark ? (prominent ? 0x5CFFFFFF : 0x46FFFFFF) : 0xFFFFFFFF;
            int bottomStroke = isDark ? (prominent ? 0x42FFFFFF : 0x32FFFFFF) : 0xE6FFFFFF;
            rim = GlassRim.of(GlassRim.LIGHT_TOP, dpf2(0.75f), topStroke, dpf2(0.65f), bottomStroke, 0f, 0);
            invalidateSelf();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty() || drawAlpha <= 0) return;
            rect.set(b);
            float r = isCircle ? Math.min(rect.width(), rect.height()) / 2f : Math.min(radiusPx, Math.min(rect.width(), rect.height()) / 2f);
            for (int i = 0; i < 8; i++) {
                radii[i] = r;
            }
            int prevAlpha = fillPaint.getAlpha();
            if (drawAlpha < 255) {
                fillPaint.setAlpha((prevAlpha * drawAlpha) / 255);
            }
            canvas.drawRoundRect(rect, r, r, fillPaint);
            fillPaint.setAlpha(prevAlpha);
            if (rim != null) {
                rimRenderer.draw(canvas, rect.left, rect.top, rect.right, rect.bottom, radii, rim, drawAlpha / 255f);
            }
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

    public static long getExactPlaybackPositionMs(MessageObject msg) {
        if (msg == null) return 0L;
        long durMs = MediaController.getInstance().getDuration();
        if (durMs > 0 && msg.audioProgress >= 0f && msg.audioProgress <= 1f) {
            return (long) (msg.audioProgress * durMs);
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
        if (current != null && !MediaController.getInstance().isMessagePaused()) {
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
        boolean copied = false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.getConfig() == Bitmap.Config.HARDWARE) {
                working = bitmap.copy(Bitmap.Config.ARGB_8888, false);
                if (working == null) return 0;
                copied = true;
            }
            Bitmap scaled = Bitmap.createScaledBitmap(working, 8, 8, true);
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
            if (scaled != working) {
                scaled.recycle();
            }
            if (copied && working != bitmap) {
                working.recycle();
            }
            if (count == 0) return 0;
            return Color.rgb((int) (r / count), (int) (g / count), (int) (b / count));
        } catch (Throwable ignored) {
            if (copied && working != bitmap && !working.isRecycled()) {
                working.recycle();
            }
            return 0;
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
        final String cacheKey = (artist + "\0" + title).toLowerCase(Locale.ROOT);
        synchronized (LYRICS_CACHE) {
            LyricsResult cached = LYRICS_CACHE.get(cacheKey);
            if (cached != null) {
                AndroidUtilities.runOnUIThread(() -> callback.run(cached));
                return;
            }
        }

        LYRICS_EXECUTOR.execute(() -> {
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

        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float progress;
        private boolean dragging;
        private Delegate delegate;

        GlassSeekBar(Context context) {
            super(context);
            trackPaint.setColor(0x38FFFFFF);
            fillPaint.setColor(0xFFFFFFFF);
            thumbPaint.setColor(0xFFFFFFFF);
        }

        void setColors(int trackColor, int fillColor) {
            trackPaint.setColor(trackColor);
            fillPaint.setColor(fillColor);
            thumbPaint.setColor(fillColor);
            invalidate();
        }

        void setDelegate(Delegate delegate) {
            this.delegate = delegate;
        }

        void setProgress(float p) {
            if (!dragging) {
                progress = Math.max(0f, Math.min(1f, p));
                invalidate();
            }
        }

        boolean isDragging() {
            return dragging;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float pad = dp(8);
            float w = getWidth() - pad * 2;
            if (w <= 0) return;
            float cy = getHeight() / 2f;
            float barH = dragging ? dp(7f) : dp(4.5f);
            float r = barH / 2f;
            rect.set(pad, cy - barH / 2f, pad + w, cy + barH / 2f);
            canvas.drawRoundRect(rect, r, r, trackPaint);
            float fillEnd = pad + w * progress;
            rect.set(pad, cy - barH / 2f, Math.max(pad + barH, fillEnd), cy + barH / 2f);
            canvas.drawRoundRect(rect, r, r, fillPaint);
            float thumbR = dragging ? dp(8f) : dp(5.5f);
            canvas.drawCircle(fillEnd, cy, thumbR, thumbPaint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float pad = dp(8);
            float w = getWidth() - pad * 2;
            if (w <= 0) return false;
            float p = Math.max(0f, Math.min(1f, (event.getX() - pad) / w));
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    progress = p;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    progress = p;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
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
            void onTogglePlaylistRequested();
            void onLyricsRequested();
            void onSleepTimerRequested();
            void onMoreOptionsRequested(View anchor);
        }

        private final Theme.ResourcesProvider resourcesProvider;
        private final Callbacks callbacks;

        private final ImageView closeBtn;
        private final TextView queuePill;
        private final ImageView playlistBtn;
        private final FrameLayout coverCard;
        private final ImageView coverImage;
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

        private int ambientColor;
        private Bitmap lastCoverBitmap;
        private final float[] speedCycle = new float[]{1f, 1.25f, 1.5f, 2f, 0.75f};

        private final Runnable progressTicker = new Runnable() {
            @Override
            public void run() {
                if (getVisibility() != VISIBLE || !isAttachedToWindow()) return;
                MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                if (playing != null && playing.isMusic()) {
                    updateProgress(playing);
                    if (!MediaController.getInstance().isMessagePaused()) {
                        AndroidUtilities.runOnUIThread(this, 250);
                    }
                }
            }
        };

        public FullScreenPlayerView(Context context, Theme.ResourcesProvider resourcesProvider, Callbacks callbacks) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            this.callbacks = callbacks;
            setClickable(true);
            setFocusable(true);

            boolean isDark = Theme.isCurrentThemeDark();
            int primaryInk = isDark ? Color.WHITE : 0xFF121418;
            int secondaryInk = ColorUtils.setAlphaComponent(primaryInk, 168);

            LinearLayout content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            int topInset = AndroidUtilities.statusBarHeight + dp(10);
            int bottomInset = AndroidUtilities.navigationBarHeight + dp(18);
            content.setPadding(dp(22), topInset, dp(22), bottomInset);
            addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            // 1. Top bar
            LinearLayout topBar = new LinearLayout(context);
            topBar.setOrientation(LinearLayout.HORIZONTAL);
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
            queuePill = new TextView(context);
            queuePill.setText("Reproduciendo");
            queuePill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
            queuePill.setTypeface(AndroidUtilities.bold());
            queuePill.setTextColor(primaryInk);
            queuePill.setGravity(Gravity.CENTER);
            queuePill.setPadding(dp(14), dp(7), dp(14), dp(7));
            queuePill.setSingleLine(true);
            ScaleStateListAnimator.apply(queuePill, 0.05f, 1.4f);
            queuePill.setOnClickListener(v -> {
                if (callbacks != null) callbacks.onTogglePlaylistRequested();
            });
            pillWrap.addView(queuePill, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));
            topBar.addView(pillWrap, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            playlistBtn = new ImageView(context);
            playlistBtn.setScaleType(ImageView.ScaleType.CENTER);
            playlistBtn.setImageResource(R.drawable.msg_list);
            playlistBtn.setColorFilter(new PorterDuffColorFilter(primaryInk, PorterDuff.Mode.SRC_IN));
            ScaleStateListAnimator.apply(playlistBtn, 0.08f, 1.5f);
            playlistBtn.setOnClickListener(v -> {
                if (callbacks != null) callbacks.onTogglePlaylistRequested();
            });
            topBar.addView(playlistBtn, LayoutHelper.createLinear(42, 42));
            content.addView(topBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            // 2. Hero album art centered
            FrameLayout coverStage = new FrameLayout(context);
            int maxCoverDp = Math.min(286, Math.max(210, (int) (AndroidUtilities.displaySize.x / AndroidUtilities.density) - 68));
            coverCard = new FrameLayout(context);
            coverCard.setElevation(dp(16));
            coverCard.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(24));
                }
            });
            coverCard.setClipToOutline(true);

            coverImage = new ImageView(context);
            coverImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            coverImage.setImageResource(R.drawable.music_empty);
            coverCard.addView(coverImage, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            View coverRimOverlay = new View(context);
            coverRimOverlay.setBackground(new LagramGlassDrawable(0, 24f, false, isDark, false));
            coverRimOverlay.setAlpha(0.28f);
            coverCard.addView(coverRimOverlay, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            coverStage.addView(coverCard, LayoutHelper.createFrame(maxCoverDp, maxCoverDp, Gravity.CENTER));
            content.addView(coverStage, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f, 0, 14, 0, 14));

            // 3. Track title + artist + more menu circle
            LinearLayout metaRow = new LinearLayout(context);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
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
                MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                if (playing != null) {
                    MediaController.getInstance().seekToProgress(playing, p);
                    updateProgress(playing);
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
            actionsRow.setGravity(Gravity.CENTER);

            lyricsPill = new TextView(context);
            lyricsPill.setText("Letras");
            lyricsPill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            lyricsPill.setTypeface(AndroidUtilities.bold());
            lyricsPill.setTextColor(primaryInk);
            lyricsPill.setGravity(Gravity.CENTER);
            lyricsPill.setPadding(dp(16), dp(10), dp(16), dp(10));
            ScaleStateListAnimator.apply(lyricsPill, 0.06f, 1.4f);
            lyricsPill.setOnClickListener(v -> {
                if (callbacks != null) callbacks.onLyricsRequested();
            });
            actionsRow.addView(lyricsPill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 0, 0, 10, 0));

            repeatBtn = new ImageView(context);
            repeatBtn.setScaleType(ImageView.ScaleType.CENTER);
            repeatBtn.setImageResource(R.drawable.player_new_repeatall);
            ScaleStateListAnimator.apply(repeatBtn, 0.08f, 1.5f);
            repeatBtn.setOnClickListener(v -> {
                int nextMode = (SharedConfig.repeatMode + 1) % 3;
                SharedConfig.setRepeatMode(nextMode);
                updateRepeatIcon();
            });
            actionsRow.addView(repeatBtn, LayoutHelper.createLinear(40, 40, 0, 0, 10, 0));

            speedPill = new TextView(context);
            speedPill.setText("1x");
            speedPill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            speedPill.setTypeface(AndroidUtilities.bold());
            speedPill.setTextColor(primaryInk);
            speedPill.setGravity(Gravity.CENTER);
            speedPill.setPadding(dp(14), dp(10), dp(14), dp(10));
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
            actionsRow.addView(speedPill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 0, 0, 10, 0));

            timerPill = new TextView(context);
            timerPill.setText("Timer");
            timerPill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            timerPill.setTypeface(AndroidUtilities.bold());
            timerPill.setTextColor(primaryInk);
            timerPill.setGravity(Gravity.CENTER);
            timerPill.setPadding(dp(14), dp(10), dp(14), dp(10));
            ScaleStateListAnimator.apply(timerPill, 0.06f, 1.4f);
            timerPill.setOnClickListener(v -> {
                if (callbacks != null) callbacks.onSleepTimerRequested();
            });
            actionsRow.addView(timerPill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40));

            content.addView(actionsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            applyLiquidGlassTheme(0);
            syncTrackInfo(null);
        }

        public void applyLiquidGlassTheme(int newAmbientColor) {
            ambientColor = newAmbientColor;
            boolean isDark = Theme.isCurrentThemeDark();
            int primaryInk = isDark ? Color.WHITE : 0xFF121418;
            setBackground(createAmbientScreenBackground(ambientColor, isDark));

            closeBtn.setBackground(createGlassCircleDrawable(ambientColor, isDark, false));
            queuePill.setBackground(createGlassPillDrawable(ambientColor, 18f, isDark));
            playlistBtn.setBackground(createGlassCircleDrawable(ambientColor, isDark, false));
            moreBtn.setBackground(createGlassCircleDrawable(ambientColor, isDark, false));
            prevBtn.setBackground(createGlassCircleDrawable(ambientColor, isDark, false));
            playPauseBtn.setBackground(createGlassCircleDrawable(ambientColor, isDark, true));
            nextBtn.setBackground(createGlassCircleDrawable(ambientColor, isDark, false));
            lyricsPill.setBackground(createGlassPillDrawable(ambientColor, 20f, isDark));
            repeatBtn.setBackground(createGlassCircleDrawable(ambientColor, isDark, false));
            speedPill.setBackground(createGlassPillDrawable(ambientColor, 20f, isDark));
            timerPill.setBackground(createGlassPillDrawable(ambientColor, 20f, isDark));

            int trackColor = ColorUtils.setAlphaComponent(primaryInk, isDark ? 56 : 40);
            int fillColor = ambientColor != 0
                    ? ColorUtils.blendARGB(ambientColor, primaryInk, isDark ? 0.55f : 0.25f)
                    : primaryInk;
            seekBar.setColors(trackColor, fillColor);
            updateRepeatIcon();
            updateTimerLabel();
        }

        public void updateCover(Bitmap b) {
            lastCoverBitmap = b;
            if (b != null && !b.isRecycled()) {
                coverImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
                coverImage.setColorFilter(null);
                coverImage.setImageBitmap(b);
            } else {
                AudioInfo info = MediaController.getInstance().getAudioInfo();
                Bitmap fallback = info != null ? info.getCover() : null;
                if (fallback != null && !fallback.isRecycled()) {
                    lastCoverBitmap = fallback;
                    coverImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    coverImage.setColorFilter(null);
                    coverImage.setImageBitmap(fallback);
                } else {
                    coverImage.setScaleType(ImageView.ScaleType.CENTER);
                    coverImage.setImageResource(R.drawable.music_empty);
                    coverImage.setColorFilter(new PorterDuffColorFilter(Theme.isCurrentThemeDark() ? 0x66FFFFFF : 0x55000000, PorterDuff.Mode.SRC_IN));
                }
            }
            applyLiquidGlassTheme(extractAmbientColor(lastCoverBitmap));
        }

        public Bitmap getLastCoverBitmap() {
            return lastCoverBitmap;
        }

        public void syncTrackInfo(@Nullable Bitmap optionalCover) {
            MessageObject msg = MediaController.getInstance().getPlayingMessageObject();
            if (msg == null) return;
            String title = msg.getMusicTitle();
            String author = msg.getMusicAuthor();
            titleTv.setText(TextUtils.isEmpty(title) ? "Sin título" : title);
            artistTv.setText(TextUtils.isEmpty(author) ? "Artista desconocido" : author);

            ArrayList<MessageObject> list = MediaController.getInstance().getPlaylist();
            if (list != null && list.size() > 1) {
                int idx = list.indexOf(msg);
                if (idx >= 0) {
                    queuePill.setText("Cola · " + (idx + 1) + " / " + list.size());
                } else {
                    queuePill.setText("Cola · " + list.size());
                }
            } else {
                queuePill.setText("Reproduciendo");
            }

            if (optionalCover != null) {
                updateCover(optionalCover);
            } else {
                AudioInfo info = MediaController.getInstance().getAudioInfo();
                if (info != null && info.getCover() != null) {
                    updateCover(info.getCover());
                }
            }
            updateProgress(msg);
            syncPlaybackState();
            updateSpeedLabel();
            updateRepeatIcon();
            updateTimerLabel();
        }

        public void syncPlaybackState() {
            boolean paused = MediaController.getInstance().isMessagePaused();
            playPauseBtn.setPaused(paused);
            float targetScale = paused ? 0.92f : 1.0f;
            coverCard.animate().scaleX(targetScale).scaleY(targetScale).setDuration(240).start();
            AndroidUtilities.cancelRunOnUIThread(progressTicker);
            if (!paused && getVisibility() == VISIBLE) {
                AndroidUtilities.runOnUIThread(progressTicker, 250);
            }
        }

        public void updateProgress(MessageObject msg) {
            if (msg == null) return;
            long durMs = MediaController.getInstance().getDuration();
            if (durMs <= 0) {
                durMs = (long) (msg.getDuration() * 1000.0);
            }
            long posMs = getExactPlaybackPositionMs(msg);
            elapsedTv.setText(formatDurationMs(posMs));
            durationTv.setText(formatDurationMs(durMs));
            if (durMs > 0 && !seekBar.isDragging()) {
                seekBar.setProgress(posMs / (float) durMs);
            }
        }

        public void updateSpeedLabel() {
            float speed = MediaController.getInstance().getPlaybackSpeed(true);
            if (Math.abs(speed - Math.round(speed)) < 0.05f) {
                speedPill.setText(Math.round(speed) + "x");
            } else {
                speedPill.setText(String.format(Locale.US, "%.2gx", speed));
            }
        }

        public void updateRepeatIcon() {
            boolean isDark = Theme.isCurrentThemeDark();
            int baseInk = isDark ? Color.WHITE : 0xFF121418;
            int activeInk = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider);
            if (SharedConfig.repeatMode == 2) {
                repeatBtn.setImageResource(R.drawable.player_new_repeatone);
                repeatBtn.setColorFilter(new PorterDuffColorFilter(activeInk, PorterDuff.Mode.SRC_IN));
            } else if (SharedConfig.repeatMode == 1) {
                repeatBtn.setImageResource(R.drawable.player_new_repeatall);
                repeatBtn.setColorFilter(new PorterDuffColorFilter(activeInk, PorterDuff.Mode.SRC_IN));
            } else {
                repeatBtn.setImageResource(R.drawable.player_new_repeatall);
                repeatBtn.setColorFilter(new PorterDuffColorFilter(ColorUtils.setAlphaComponent(baseInk, 150), PorterDuff.Mode.SRC_IN));
            }
        }

        public void updateTimerLabel() {
            String sub = getSleepTimerSubtitle();
            if (sub != null) {
                timerPill.setText(sub);
                timerPill.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider));
            } else {
                timerPill.setText("Timer");
                timerPill.setTextColor(Theme.isCurrentThemeDark() ? Color.WHITE : 0xFF121418);
            }
        }

        public void stopTicker() {
            AndroidUtilities.cancelRunOnUIThread(progressTicker);
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            stopTicker();
        }
    }

    /**
     * Full-screen synced LRC lyrics viewer with ambient album-art gradient, Lagram Liquid Glass
     * header/mini-controls, tap-to-seek, and 120ms high-precision sync.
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

        private final Runnable syncTicker = new Runnable() {
            @Override
            public void run() {
                if (dialog == null || !dialog.isShowing()) {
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
            show(context, msg, ambientColor, null, resourcesProvider);
        }

        public void show(Context context, MessageObject msg, int ambientColor, @Nullable Bitmap coverBitmap, Theme.ResourcesProvider resourcesProvider) {
            if (msg == null || context == null) return;
            dismiss();

            final int gen = requestGeneration.incrementAndGet();
            boolean isDark = Theme.isCurrentThemeDark();
            normalTextColor = isDark ? Color.WHITE : 0xFF121418;
            accentColor = ambientColor != 0
                    ? ColorUtils.blendARGB(ambientColor, isDark ? Color.WHITE : 0xFF000000, isDark ? 0.55f : 0.15f)
                    : Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider);

            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackground(createAmbientScreenBackground(ambientColor, isDark));
            int topInset = AndroidUtilities.statusBarHeight + dp(12);
            int bottomInset = AndroidUtilities.navigationBarHeight + dp(18);
            root.setPadding(dp(20), topInset, dp(20), bottomInset);

            // Header bar with mini cover + title/artist + sync badge + close Liquid Glass circle
            LinearLayout headerRow = new LinearLayout(context);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);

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
                miniCover.setBackground(createGlassPillDrawable(ambientColor, 10f, isDark));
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
            syncBadge.setPadding(dp(10), dp(5), dp(10), dp(5));
            syncBadge.setBackground(createGlassPillDrawable(ambientColor, 14f, isDark));
            syncBadge.setVisibility(View.GONE);
            headerRow.addView(syncBadge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));

            ImageView closeBtn = new ImageView(context);
            closeBtn.setScaleType(ImageView.ScaleType.CENTER);
            closeBtn.setImageResource(R.drawable.ic_ab_back);
            closeBtn.setRotation(-90f);
            closeBtn.setColorFilter(new PorterDuffColorFilter(normalTextColor, PorterDuff.Mode.SRC_IN));
            closeBtn.setBackground(createGlassCircleDrawable(ambientColor, isDark, false));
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
            miniControls.setBackground(createGlassPillDrawable(ambientColor, 28f, isDark));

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
                AndroidUtilities.cancelRunOnUIThread(syncTicker);
                requestGeneration.incrementAndGet();
                lineViews.clear();
                currentResult = null;
                activeIndex = -1;
            });
            dialog.show();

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
                    final long initialPos = getExactPlaybackPositionMs(playing);
                    linesContainer.post(() -> {
                        activeIndex = -1;
                        updateProgress(initialPos);
                    });
                    if (result.synced && !MediaController.getInstance().isMessagePaused()) {
                        AndroidUtilities.cancelRunOnUIThread(syncTicker);
                        AndroidUtilities.runOnUIThread(syncTicker, 120);
                    }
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
            if (currentResult == null || !currentResult.synced) {
                return;
            }
            AndroidUtilities.cancelRunOnUIThread(syncTicker);
            if (!MediaController.getInstance().isMessagePaused()) {
                AndroidUtilities.runOnUIThread(syncTicker, 120);
            }
        }

        public void updateProgress(long posMs) {
            if (dialog == null || !dialog.isShowing() || currentResult == null || !currentResult.synced || lineViews.isEmpty()) {
                return;
            }
            int idx = findActiveLineIndex(currentResult.lines, posMs);
            if (idx == activeIndex || idx < 0 || idx >= lineViews.size()) {
                return;
            }
            if (activeIndex >= 0 && activeIndex < lineViews.size()) {
                TextView prev = lineViews.get(activeIndex);
                prev.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, 105));
                prev.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
            }
            activeIndex = idx;
            TextView cur = lineViews.get(idx);
            cur.setTextColor(accentColor);
            cur.setPivotX(0f);
            cur.animate().scaleX(1.04f).scaleY(1.04f).setDuration(180).start();
            if (scrollView != null && scrollView.getHeight() > 0) {
                int targetY = Math.max(0, cur.getTop() - scrollView.getHeight() / 3);
                scrollView.smoothScrollTo(0, targetY);
            }
        }

        public void dismiss() {
            AndroidUtilities.cancelRunOnUIThread(syncTicker);
            requestGeneration.incrementAndGet();
            if (dialog != null && dialog.isShowing()) {
                dialog.dismiss();
            }
            dialog = null;
        }
    }
}
