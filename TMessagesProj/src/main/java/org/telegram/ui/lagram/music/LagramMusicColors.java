package org.telegram.ui.lagram.music;

/** Pure sRGB operations shared by both player sizes. */
final class LagramMusicColors {
    private LagramMusicColors() {}

    // Vote by hue, so a tiny logo cannot win just because it is saturated.
    static int dominant(int[] pixels, int fallback) {
        int[] votes = new int[24], reds = new int[24], greens = new int[24], blues = new int[24];
        int best = 0;
        for (int pixel : pixels) {
            if ((pixel >>> 24) < 128) continue;
            int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
            int high = Math.max(r, Math.max(g, b)), low = Math.min(r, Math.min(g, b));
            int range = high - low;
            if (range < 24 || high < 48 || low > 219) continue;
            float hue = high == r ? (g-b)/(float)range
                    : high == g ? 2 + (b-r)/(float)range : 4 + (r-g)/(float)range;
            int bin = (Math.round(4 * hue) + 24) % 24;
            int weight = 64 + range;
            votes[bin] += weight;
            reds[bin] += r * weight;
            greens[bin] += g * weight;
            blues[bin] += b * weight;
            if (votes[bin] > votes[best]) best = bin;
        }
        int total = votes[best];
        if (total == 0 || total < pixels.length * 2) return fallback;
        return 0xff000000 | (reds[best]/total << 16) | (greens[best]/total << 8) | blues[best]/total;
    }

    private static double channel(int value) {
        double x = (value & 255) / 255.0;
        return x <= .04045 ? x / 12.92 : Math.pow((x + .055) / 1.055, 2.4);
    }

    static double luminance(int c) {
        return .2126 * channel(c >> 16) + .7152 * channel(c >> 8) + .0722 * channel(c);
    }

    // Leave headroom for the ambient gradient and tinted surfaces.
    static int readable(int color, boolean night) {
        int target = night ? 255 : 0;
        for (int i = 0; i <= 20; i++) {
            int r = ((color >> 16 & 255) * (20-i) + target*i) / 20;
            int g = ((color >> 8 & 255) * (20-i) + target*i) / 20;
            int b = ((color & 255) * (20-i) + target*i) / 20;
            int c = 0xff000000 | r << 16 | g << 8 | b;
            double y = luminance(c);
            if (night ? y >= .48 : y <= .105) return c;
        }
        return night ? 0xffffffff : 0xff000000;
    }
}
