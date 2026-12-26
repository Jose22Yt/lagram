package org.telegram.ui.Components.music;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.music.MargyMusicModels.Track;

/**
 * Utilidades compartidas de portadas reales y paleta dinámica extraída del cover:
 * - Enlaza portadas reales en `BackupImageView` (miniaturas de documento Telegram,
 *   `audioCover`, `getArtworkUrl`, o `track.coverUrl` externo).
 * - Extrae un color de acento vibrante (seguro con `Bitmap.Config.HARDWARE`) con
 *   contraste garantizado para tema oscuro y claro.
 */
public final class MargyCoverArtHelper {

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

    private MargyCoverArtHelper() {}

    public static Drawable createPlaceholderDrawable(boolean dark, int accentColor, int radiusPx) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radiusPx);
        bg.setColor(ColorUtils.setAlphaComponent(accentColor, dark ? 42 : 28));
        return bg;
    }

    /**
     * Enlaza la portada real de una pista a un `BackupImageView` con fallback limpio.
     */
    public static void bindCover(
            BackupImageView imageView,
            Track track,
            MessageObject resolvedMessage,
            int targetPx,
            int roundRadiusPx,
            boolean dark,
            int accentColor
    ) {
        if (imageView == null) return;
        imageView.setRoundRadius(roundRadiusPx);
        Drawable placeholder = createPlaceholderDrawable(dark, accentColor, roundRadiusPx);
        String filter = targetPx > 0 ? (targetPx + "_" + targetPx) : "120_120";

        if (track == null && resolvedMessage == null) {
            imageView.clearImage();
            imageView.setImageDrawable(placeholder);
            return;
        }

        // 1. Portada externa (SoundCloud / YouTube Music / iTunes / Deezer)
        if (track != null && !TextUtils.isEmpty(track.coverUrl)) {
            ImageLocation loc = ImageLocation.getForPath(track.coverUrl);
            if (loc != null) {
                imageView.setImage(loc, filter, placeholder, track);
                return;
            }
        }

        // 2. Mensaje de Telegram (resuelto o deserializado)
        MessageObject mo = resolvedMessage;
        if (mo == null && track != null && !track.isExternal()) {
            MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
            if (playing != null && playing.getDialogId() == track.dialogId && playing.getId() == track.messageId) {
                mo = playing;
            } else {
                mo = MargyPlayerLauncher.messageObjectFromTrack(track);
            }
        }

        if (mo != null) {
            // 2a. Si es la pista actual y AudioInfo ya tiene cover decodificado
            MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
            if (playing != null && playing.getId() == mo.getId() && playing.getDialogId() == mo.getDialogId()) {
                try {
                    AudioInfo info = MediaController.getInstance().getAudioInfo();
                    if (info != null) {
                        Bitmap bmp = info.getCover();
                        if (bmp != null && !bmp.isRecycled()) {
                            imageView.setImageBitmap(bmp);
                            return;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }

            // 2b. Miniatura embebida en el documento Telegram
            TLRPC.Document doc = mo.getDocument();
            if (doc != null && doc.thumbs != null && !doc.thumbs.isEmpty()) {
                TLRPC.PhotoSize thumb = FileLoader.getClosestPhotoSizeWithSize(doc.thumbs, Math.max(160, targetPx));
                if (thumb != null) {
                    ImageLocation thumbLoc = ImageLocation.getForDocument(thumb, doc);
                    if (thumbLoc != null) {
                        imageView.setImage(thumbLoc, filter, placeholder, mo);
                        return;
                    }
                }
            }

            // 2c. Artwork URL remota/cacheada del MessageObject (iTunes/Telegram)
            try {
                String artUrl = mo.getArtworkUrl(targetPx < 240);
                if (!TextUtils.isEmpty(artUrl)) {
                    ImageLocation artLoc = ImageLocation.getForPath(artUrl);
                    if (artLoc != null) {
                        imageView.setImage(artLoc, filter, placeholder, mo);
                        return;
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        imageView.clearImage();
        imageView.setImageDrawable(placeholder);
    }

    /**
     * Crea una copia segura en software si el bitmap viene con `Bitmap.Config.HARDWARE`.
     */
    public static Bitmap ensureSoftwareBitmap(Bitmap source) {
        if (source == null || source.isRecycled()) return null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.getConfig() == Bitmap.Config.HARDWARE) {
            try {
                return source.copy(Bitmap.Config.ARGB_8888, false);
            } catch (Throwable ignored) {
                return null;
            }
        }
        return source;
    }

    /**
     * Extrae un color de acento vibrante del cover (estilo Margy Gram: dorado cálido en Levels, etc.)
     * manteniendo contraste accesible sobre fondo oscuro o claro.
     */
    public static int extractVibrantAccent(Bitmap cover, boolean dark, int fallbackAccent) {
        int safeFallback = fallbackAccent | 0xFF000000;
        Bitmap sw = ensureSoftwareBitmap(cover);
        if (sw == null || sw.getWidth() <= 0 || sw.getHeight() <= 0) {
            return safeFallback;
        }
        Bitmap scaled = null;
        try {
            int size = 36;
            scaled = Bitmap.createScaledBitmap(sw, size, size, true);
            int[] pixels = new int[size * size];
            scaled.getPixels(pixels, 0, size, 0, 0, size, size);

            // 24 cubetas de tono (15 grados cada una) ponderadas por saturación y luminancia útil
            float[] bucketWeight = new float[24];
            float[] bucketR = new float[24];
            float[] bucketG = new float[24];
            float[] bucketB = new float[24];
            float[] hsl = new float[3];

            for (int c : pixels) {
                int a = (c >>> 24) & 0xFF;
                if (a < 180) continue;
                int r = (c >>> 16) & 0xFF;
                int g = (c >>> 8) & 0xFF;
                int b = c & 0xFF;
                ColorUtils.RGBToHSL(r, g, b, hsl);
                float sat = hsl[1];
                float lum = hsl[2];
                if (sat < 0.16f || lum < 0.10f || lum > 0.90f) continue;

                float lumScore = 1f - Math.abs(lum - 0.52f) * 1.4f;
                float weight = (sat * sat) * Math.max(0.15f, lumScore);
                int idx = ((int) (hsl[0] / 15f)) % 24;
                if (idx < 0) idx += 24;
                bucketWeight[idx] += weight;
                bucketR[idx] += r * weight;
                bucketG[idx] += g * weight;
                bucketB[idx] += b * weight;
            }

            int bestIdx = -1;
            float bestWeight = 0f;
            for (int i = 0; i < 24; i++) {
                if (bucketWeight[i] > bestWeight) {
                    bestWeight = bucketWeight[i];
                    bestIdx = i;
                }
            }
            if (bestIdx < 0 || bestWeight < 1.5f) {
                return safeFallback;
            }

            int avgR = Math.min(255, Math.max(0, Math.round(bucketR[bestIdx] / bestWeight)));
            int avgG = Math.min(255, Math.max(0, Math.round(bucketG[bestIdx] / bestWeight)));
            int avgB = Math.min(255, Math.max(0, Math.round(bucketB[bestIdx] / bestWeight)));
            ColorUtils.RGBToHSL(avgR, avgG, avgB, hsl);

            // Realza saturación y ajusta luminancia para lectura nítida en dark/light
            hsl[1] = Math.max(0.45f, Math.min(0.88f, hsl[1] * 1.12f));
            if (dark) {
                hsl[2] = Math.max(0.56f, Math.min(0.74f, hsl[2] < 0.56f ? 0.62f : hsl[2]));
            } else {
                hsl[2] = Math.max(0.32f, Math.min(0.48f, hsl[2] > 0.48f ? 0.40f : hsl[2]));
            }

            int candidate = ColorUtils.HSLToColor(hsl) | 0xFF000000;
            int bgRef = dark ? 0xFF101318 : 0xFFF5F6F9;
            double contrast = ColorUtils.calculateContrast(candidate, bgRef);
            if (contrast < 3.6) {
                hsl[2] = dark ? 0.72f : 0.34f;
                candidate = ColorUtils.HSLToColor(hsl) | 0xFF000000;
            }
            return candidate;
        } catch (Throwable ignored) {
            return safeFallback;
        } finally {
            if (scaled != null && scaled != sw && !scaled.isRecycled()) {
                scaled.recycle();
            }
            if (sw != cover && !sw.isRecycled()) {
                sw.recycle();
            }
        }
    }

    /**
     * Construye la paleta completa del reproductor a partir del cover (o del tema si ambient=false).
     */
    public static CoverPalette computePalette(Bitmap cover, boolean dark, boolean ambientEnabled, int fallbackAccent) {
        int accent = ambientEnabled ? extractVibrantAccent(cover, dark, fallbackAccent) : (fallbackAccent | 0xFF000000);
        int bgBase = dark ? 0xFF0B0E13 : 0xFFF4F6FA;
        int bgTint = ambientEnabled
                ? ColorUtils.blendARGB(bgBase, accent, dark ? 0.14f : 0.08f)
                : bgBase;
        int accentSoft = ColorUtils.setAlphaComponent(accent, dark ? 52 : 34);
        double whiteContrast = ColorUtils.calculateContrast(Color.WHITE, accent);
        double blackContrast = ColorUtils.calculateContrast(0xFF101318, accent);
        int onAccent = whiteContrast >= blackContrast ? Color.WHITE : 0xFF101318;
        return new CoverPalette(accent, accentSoft, onAccent, bgBase, bgTint);
    }
}
