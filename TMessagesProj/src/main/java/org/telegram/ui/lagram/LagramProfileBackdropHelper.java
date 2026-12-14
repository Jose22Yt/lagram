package org.telegram.ui.lagram;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.palette.graphics.Palette;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Adaptive iOS-style profile backdrop color extractor & gradient palette resolver.
 * Extracts a harmonious two-tone radial backdrop from the profile avatar asynchronously
 * (off the UI thread) with an in-memory LRU cache so reopening profiles is instantaneous.
 */
public final class LagramProfileBackdropHelper {

    public interface Callback {
        void onColorsReady(int color1, int color2, int buttonColor);
    }

    private static final int SAMPLE_SIZE_PX = 32;
    private static final class PendingCallback {
        final boolean isDark;
        final Callback callback;

        PendingCallback(boolean isDark, Callback callback) {
            this.isDark = isDark;
            this.callback = callback;
        }
    }

    private static final Object CACHE_LOCK = new Object();
    private static final LruCache<Long, Integer> AVATAR_COLOR_CACHE = new LruCache<>(64);
    private static final HashMap<Long, ArrayList<PendingCallback>> IN_FLIGHT_CALLBACKS = new HashMap<>();

    private LagramProfileBackdropHelper() {}

    public static void clearCache() {
        synchronized (CACHE_LOCK) {
            AVATAR_COLOR_CACHE.evictAll();
            IN_FLIGHT_CALLBACKS.clear();
        }
    }

    /**
     * Resolves [color1 (outer), color2 (inner glow), buttonColor] for the given seed color.
     * Pure deterministic math: safe to call on any thread and unit-testable.
     */
    @NonNull
    public static int[] buildProfileGradient(int seedColor, boolean isDark) {
        return buildProfileGradient(seedColor, isDark, org.telegram.messenger.LagramConfig.profilePaletteStyle);
    }

    @NonNull
    public static int[] buildProfileGradient(int seedColor, boolean isDark, int paletteStyle) {
        final float[] hsv = rgbToHsv(seedColor);
        final float hue = hsv[0];
        float sat = Math.max(0.22f, Math.min(isDark ? 0.62f : 0.58f, hsv[1] < 0.08f ? 0.24f : hsv[1]));

        float outerVal = isDark ? 0.20f : 0.44f;
        float innerVal = isDark ? 0.38f : 0.64f;
        if (paletteStyle == org.telegram.messenger.LagramConfig.PROFILE_PALETTE_VIVID) {
            sat = Math.min(0.82f, Math.max(0.42f, sat * 1.32f));
            outerVal = isDark ? 0.24f : 0.48f;
            innerVal = isDark ? 0.46f : 0.70f;
        } else if (paletteStyle == org.telegram.messenger.LagramConfig.PROFILE_PALETTE_DARK) {
            sat = Math.min(0.54f, sat * 0.90f);
            outerVal = isDark ? 0.13f : 0.28f;
            innerVal = isDark ? 0.26f : 0.44f;
        } else if (paletteStyle == org.telegram.messenger.LagramConfig.PROFILE_PALETTE_MUTED) {
            sat = Math.max(0.14f, sat * 0.62f);
            outerVal = isDark ? 0.20f : 0.46f;
            innerVal = isDark ? 0.34f : 0.62f;
        }
        final float innerHue = (hue + 8f) % 360f;
        final float innerSat = Math.min(0.84f, sat * 1.12f);

        final int color1 = hsvToRgb(hue, sat, outerVal);
        final int color2 = hsvToRgb(innerHue, innerSat, innerVal);

        final int buttonBase = hsvToRgb(hue, Math.min(0.55f, sat), isDark ? 0.48f : 0.72f);
        final int buttonColor = (buttonBase & 0x00FFFFFF) | ((isDark ? 0x55 : 0x4A) << 24);
        return new int[]{color1, color2, buttonColor};
    }

    /**
     * Picks the best swatch color from an AndroidX Palette without allocating heavy objects.
     */
    public static int pickDominantColor(@Nullable Palette palette) {
        if (palette == null) {
            return 0;
        }
        Palette.Swatch swatch = palette.getVibrantSwatch();
        if (swatch == null) swatch = palette.getMutedSwatch();
        if (swatch == null) swatch = palette.getDarkVibrantSwatch();
        if (swatch == null) swatch = palette.getDominantSwatch();
        return swatch != null ? swatch.getRgb() : 0;
    }

    /**
     * Asynchronously resolves the adaptive backdrop colors for a profile avatar.
     */
    public static void resolveFromAvatar(long dialogId, @Nullable Bitmap bitmap, boolean isDark, @NonNull Callback callback) {
        resolveFromAvatar(dialogId, 0L, bitmap, isDark, callback);
    }

    public static void resolveFromAvatar(long dialogId, long photoId, @Nullable Bitmap bitmap, boolean isDark, @NonNull Callback callback) {
        final long cacheKey = photoId != 0L ? (dialogId ^ (photoId * 0x9E3779B97F4A7C15L)) : dialogId;
        final Integer cached;
        synchronized (CACHE_LOCK) {
            cached = AVATAR_COLOR_CACHE.get(cacheKey);
        }
        if (cached != null && cached != 0) {
            final int[] colors = buildProfileGradient(cached, isDark);
            callback.onColorsReady(colors[0], colors[1], colors[2]);
            return;
        }
        if (bitmap == null || bitmap.isRecycled() || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0) {
            return;
        }
        synchronized (CACHE_LOCK) {
            ArrayList<PendingCallback> pending = IN_FLIGHT_CALLBACKS.get(cacheKey);
            if (pending != null) {
                pending.add(new PendingCallback(isDark, callback));
                return;
            }
            pending = new ArrayList<>(1);
            pending.add(new PendingCallback(isDark, callback));
            IN_FLIGHT_CALLBACKS.put(cacheKey, pending);
        }
        Bitmap softwareCopy = null;
        final Bitmap sample;
        try {
            Bitmap source = bitmap;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.getConfig() == Bitmap.Config.HARDWARE) {
                softwareCopy = bitmap.copy(Bitmap.Config.ARGB_8888, false);
                if (softwareCopy == null) {
                    synchronized (CACHE_LOCK) {
                        IN_FLIGHT_CALLBACKS.remove(cacheKey);
                    }
                    return;
                }
                source = softwareCopy;
            }
            sample = Bitmap.createScaledBitmap(source, SAMPLE_SIZE_PX, SAMPLE_SIZE_PX, false);
            if (softwareCopy != null && softwareCopy != sample && !softwareCopy.isRecycled()) {
                softwareCopy.recycle();
                softwareCopy = null;
            }
        } catch (Throwable ignore) {
            if (softwareCopy != null && !softwareCopy.isRecycled()) {
                softwareCopy.recycle();
            }
            synchronized (CACHE_LOCK) {
                IN_FLIGHT_CALLBACKS.remove(cacheKey);
            }
            return;
        }
        final Bitmap sampleRef = sample;
        Utilities.globalQueue.postRunnable(() -> {
            int seed = 0;
            try {
                final Palette palette = Palette.from(sampleRef).maximumColorCount(12).generate();
                seed = pickDominantColor(palette);
            } catch (Throwable ignore) {
            } finally {
                if (sampleRef != bitmap && !sampleRef.isRecycled()) {
                    sampleRef.recycle();
                }
            }
            final ArrayList<PendingCallback> listeners;
            synchronized (CACHE_LOCK) {
                if (seed != 0) {
                    AVATAR_COLOR_CACHE.put(cacheKey, seed);
                }
                listeners = IN_FLIGHT_CALLBACKS.remove(cacheKey);
            }
            if (seed != 0 && listeners != null && !listeners.isEmpty()) {
                final int resolvedSeed = seed;
                AndroidUtilities.runOnUIThread(() -> {
                    for (int i = 0; i < listeners.size(); i++) {
                        PendingCallback req = listeners.get(i);
                        int[] colors = buildProfileGradient(resolvedSeed, req.isDark);
                        req.callback.onColorsReady(colors[0], colors[1], colors[2]);
                    }
                });
            }
        });
    }

    static float[] rgbToHsv(int rgb) {
        final float r = ((rgb >>> 16) & 0xFF) / 255f;
        final float g = ((rgb >>> 8) & 0xFF) / 255f;
        final float b = (rgb & 0xFF) / 255f;

        final float max = Math.max(r, Math.max(g, b));
        final float min = Math.min(r, Math.min(g, b));
        final float delta = max - min;

        float h;
        if (delta == 0f) {
            h = 0f;
        } else if (max == r) {
            h = 60f * (((g - b) / delta) % 6f);
        } else if (max == g) {
            h = 60f * (((b - r) / delta) + 2f);
        } else {
            h = 60f * (((r - g) / delta) + 4f);
        }
        if (h < 0f) {
            h += 360f;
        }
        final float s = max == 0f ? 0f : delta / max;
        return new float[]{h, s, max};
    }

    static int hsvToRgb(float h, float s, float v) {
        final float c = v * s;
        final float x = c * (1f - Math.abs(((h / 60f) % 2f) - 1f));
        final float m = v - c;
        float r, g, b;
        if (h < 60f) {
            r = c; g = x; b = 0f;
        } else if (h < 120f) {
            r = x; g = c; b = 0f;
        } else if (h < 180f) {
            r = 0f; g = c; b = x;
        } else if (h < 240f) {
            r = 0f; g = x; b = c;
        } else if (h < 300f) {
            r = x; g = 0f; b = c;
        } else {
            r = c; g = 0f; b = x;
        }
        final int ri = Math.max(0, Math.min(255, Math.round((r + m) * 255f)));
        final int gi = Math.max(0, Math.min(255, Math.round((g + m) * 255f)));
        final int bi = Math.max(0, Math.min(255, Math.round((b + m) * 255f)));
        return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
    }
}
