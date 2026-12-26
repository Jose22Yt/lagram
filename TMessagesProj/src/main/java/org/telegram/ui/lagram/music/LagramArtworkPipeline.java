package org.telegram.ui.lagram.music;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.LruCache;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.BackupImageView;

import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pipeline nativo de portadas y extracción de paleta dinámica para Lagram Music.
 * - Caché LRU de placeholders y paletas de color.
 * - Extracción de paleta fuera del hilo UI (daemon dedicado) con copia segura para Bitmap HARDWARE.
 * - Enlace deduplicado en BackupImageView seguro para reciclaje de RecyclerView.
 */
public final class LagramArtworkPipeline {

    public static final class CoverPalette {
        public final int accent;
        public final int accentSoft;
        public final int onAccent;
        public final int bgBase;
        public final int bgTint;

        public CoverPalette(int accent, int accentSoft, int onAccent, int bgBase, int bgTint) {
            this.accent = accent;
            this.accentSoft = accentSoft;
            this.onAccent = onAccent;
            this.bgBase = bgBase;
            this.bgTint = bgTint;
        }
    }

    public interface PaletteCallback {
        void onPaletteReady(CoverPalette palette);
    }

    private static final LruCache<String, Drawable.ConstantState> PLACEHOLDER_CACHE = new LruCache<>(32);
    private static final LruCache<String, CoverPalette> PALETTE_CACHE = new LruCache<>(48);
    private static final WeakHashMap<BackupImageView, String> BOUND_KEYS = new WeakHashMap<>();

    private static final ExecutorService PALETTE_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "LagramCoverPalette");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private LagramArtworkPipeline() {}

    public static Drawable createPlaceholderDrawable(boolean dark, int accentColor, int radiusPx) {
        String key = (dark ? "D:" : "L:") + accentColor + ":" + radiusPx;
        Drawable.ConstantState cs = PLACEHOLDER_CACHE.get(key);
        if (cs != null) {
            Drawable cached = cs.newDrawable();
            if (cached != null) return cached;
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radiusPx);
        bg.setColor(ColorUtils.setAlphaComponent(accentColor, dark ? 42 : 28));
        int noteColor = ColorUtils.setAlphaComponent(dark ? 0xFFE2E8F0 : 0xFF475569, dark ? 140 : 155);
        Drawable note = LagramMusicIcons.create(LagramMusicIcons.ICON_NOTE, noteColor);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{bg, note});
        int inset = Math.max(8, radiusPx);
        ld.setLayerInset(1, inset, inset, inset, inset);
        Drawable.ConstantState newCs = ld.getConstantState();
        if (newCs != null) {
            PLACEHOLDER_CACHE.put(key, newCs);
        }
        return ld;
    }

    public static void clearBinding(BackupImageView imageView) {
        if (imageView == null) return;
        BOUND_KEYS.remove(imageView);
        imageView.clearImage();
    }

    public static void bindCover(
            BackupImageView imageView,
            LagramMusicTrack track,
            MessageObject resolvedMessage,
            int targetPx,
            int roundRadiusPx,
            boolean dark,
            int accentColor
    ) {
        if (imageView == null) return;
        imageView.setRoundRadius(roundRadiusPx);
        imageView.getImageReceiver().setAspectFit(false);

        if (track == null && resolvedMessage == null) {
            BOUND_KEYS.remove(imageView);
            imageView.clearImage();
            imageView.setImageDrawable(createPlaceholderDrawable(dark, accentColor, roundRadiusPx));
            return;
        }

        String trackId = track != null ? track.key() : ("mo:" + resolvedMessage.getDialogId() + ":" + resolvedMessage.getId());
        String bindKey = trackId + "|" + targetPx + "|" + roundRadiusPx + "|" + (dark ? 1 : 0) + "|" + accentColor;
        String prevKey = BOUND_KEYS.get(imageView);
        if (bindKey.equals(prevKey) && imageView.getImageReceiver().hasImageSet()) {
            return;
        }
        BOUND_KEYS.put(imageView, bindKey);

        Drawable placeholder = createPlaceholderDrawable(dark, accentColor, roundRadiusPx);
        String filter = targetPx > 0 ? (targetPx + "_" + targetPx) : "120_120";

        // 1. Portada externa (SoundCloud / YouTube Music / iTunes / Deezer)
        if (track != null && !TextUtils.isEmpty(track.coverUrl)) {
            ImageLocation loc = ImageLocation.getForPath(track.coverUrl);
            if (loc != null) {
                imageView.setImage(loc, filter, placeholder, track);
                return;
            }
        }

        // 2. Mensaje de Telegram (en memoria o caché LRU de LagramMusicEngine)
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        MessageObject mo = resolvedMessage;
        if (mo == null && track != null && !track.isExternal()) {
            if (playing != null && playing.getDialogId() == track.dialogId && playing.getId() == track.messageId) {
                mo = playing;
            } else {
                mo = LagramMusicEngine.get().resolveMessageObject(track);
            }
        }

        if (mo != null) {
            if (playing != null && playing.getId() == mo.getId() && playing.getDialogId() == mo.getDialogId()) {
                AudioInfo info = MediaController.getInstance().getAudioInfo();
                if (info != null) {
                    Bitmap coverBmp = info.getCover();
                    if (coverBmp != null && !coverBmp.isRecycled()) {
                        imageView.clearImage();
                        imageView.setImageBitmap(coverBmp);
                        return;
                    }
                    Bitmap smallBmp = info.getSmallCover();
                    if (smallBmp != null && !smallBmp.isRecycled()) {
                        imageView.clearImage();
                        imageView.setImageBitmap(smallBmp);
                        return;
                    }
                }
            }

            TLRPC.Document doc = mo.getDocument();
            if (doc != null && doc.thumbs != null && !doc.thumbs.isEmpty()) {
                TLRPC.PhotoSize thumb = FileLoader.getClosestPhotoSizeWithSize(doc.thumbs, Math.max(targetPx, 160));
                if (thumb != null) {
                    ImageLocation loc = ImageLocation.getForDocument(thumb, doc);
                    if (loc != null) {
                        imageView.setImage(loc, filter, placeholder, mo);
                        return;
                    }
                }
            }

            String artworkUrl = mo.getArtworkUrl(targetPx <= 160);
            if (!TextUtils.isEmpty(artworkUrl)) {
                ImageLocation loc = ImageLocation.getForPath(artworkUrl);
                if (loc != null) {
                    imageView.setImage(loc, filter, placeholder, mo);
                    return;
                }
            }
        }

        imageView.clearImage();
        imageView.setImageDrawable(placeholder);
    }

    public static CoverPalette fallbackPalette(boolean dark, int fallbackAccent) {
        return buildPalette(fallbackAccent, dark);
    }

    public static void extractPaletteAsync(
            Bitmap source,
            String cacheKey,
            boolean dark,
            int fallbackAccent,
            PaletteCallback callback
    ) {
        if (callback == null) return;
        final String fullKey = (dark ? "D:" : "L:") + (cacheKey != null ? cacheKey : "");
        if (!TextUtils.isEmpty(cacheKey)) {
            CoverPalette cached = PALETTE_CACHE.get(fullKey);
            if (cached != null) {
                callback.onPaletteReady(cached);
                return;
            }
        }
        if (source == null || source.isRecycled()) {
            callback.onPaletteReady(buildPalette(fallbackAccent, dark));
            return;
        }

        final Bitmap safeSample = createSampleBitmapOnUi(source);
        if (safeSample == null) {
            callback.onPaletteReady(buildPalette(fallbackAccent, dark));
            return;
        }

        PALETTE_EXEC.execute(() -> {
            CoverPalette palette;
            try {
                int accent = pickDominantVibrant(safeSample, fallbackAccent);
                palette = buildPalette(accent, dark);
                if (!TextUtils.isEmpty(cacheKey)) {
                    PALETTE_CACHE.put(fullKey, palette);
                }
            } catch (Throwable ignored) {
                palette = buildPalette(fallbackAccent, dark);
            } finally {
                if (!safeSample.isRecycled()) {
                    safeSample.recycle();
                }
            }
            final CoverPalette out = palette;
            AndroidUtilities.runOnUIThread(() -> callback.onPaletteReady(out));
        });
    }

    private static Bitmap createSampleBitmapOnUi(Bitmap source) {
        try {
            Bitmap readable = source;
            boolean needRecycleReadable = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.getConfig() == Bitmap.Config.HARDWARE) {
                readable = source.copy(Bitmap.Config.ARGB_8888, false);
                needRecycleReadable = true;
            }
            if (readable == null || readable.isRecycled()) return null;
            Bitmap small = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            c.drawBitmap(readable, null, new android.graphics.Rect(0, 0, 24, 24), null);
            if (needRecycleReadable && !readable.isRecycled()) {
                readable.recycle();
            }
            return small;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int pickDominantVibrant(Bitmap small, int fallbackAccent) {
        int w = small.getWidth();
        int h = small.getHeight();
        int[] pixels = new int[w * h];
        small.getPixels(pixels, 0, w, 0, 0, w, h);

        float[] hsl = new float[3];
        int bestColor = fallbackAccent;
        float bestScore = -1f;
        double sumR = 0, sumG = 0, sumB = 0;
        int count = 0;

        for (int p : pixels) {
            if (Color.alpha(p) < 120) continue;
            sumR += Color.red(p);
            sumG += Color.green(p);
            sumB += Color.blue(p);
            count++;

            ColorUtils.colorToHSL(p, hsl);
            float sat = hsl[1];
            float lum = hsl[2];
            if (lum < 0.14f || lum > 0.88f) continue;
            float score = sat * 1.45f + (1f - Math.abs(lum - 0.52f)) * 0.65f;
            if (score > bestScore) {
                bestScore = score;
                bestColor = p;
            }
        }

        if (bestScore < 0.25f && count > 0) {
            int avg = Color.rgb((int) (sumR / count), (int) (sumG / count), (int) (sumB / count));
            ColorUtils.colorToHSL(avg, hsl);
            if (hsl[1] > 0.12f) {
                bestColor = avg;
            }
        }
        return bestColor;
    }

    private static CoverPalette buildPalette(int rawAccent, boolean dark) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(rawAccent, hsl);
        hsl[1] = Math.max(0.36f, Math.min(0.86f, hsl[1]));
        hsl[2] = dark
                ? Math.max(0.56f, Math.min(0.74f, hsl[2]))
                : Math.max(0.34f, Math.min(0.50f, hsl[2]));
        int accent = ColorUtils.HSLToColor(hsl);
        int accentSoft = ColorUtils.setAlphaComponent(accent, dark ? 58 : 38);
        int onAccent = ColorUtils.calculateLuminance(accent) > 0.42 ? 0xFF0E1117 : 0xFFFFFFFF;

        int bgBase = dark ? 0xFF0B0D12 : 0xFFF4F6FA;
        int bgTint = ColorUtils.blendARGB(bgBase, accent, dark ? 0.22f : 0.14f);
        return new CoverPalette(accent, accentSoft, onAccent, bgBase, bgTint);
    }
}
