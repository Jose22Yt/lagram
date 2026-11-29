package org.telegram.ui.lagram;

/**
 * Stable WCAG contrast policy for Lagram Liquid Glass and frosted surfaces.
 * Resolves translucent tints and foreground ink colors deterministically over any wallpaper
 * (pure black to pure white) without screen captures or per-frame color flips.
 */
public final class LagramGlassContrastPolicy {

    public static final int MIN_LIGHT_ALPHA = 184;

    private LagramGlassContrastPolicy() {}

    /**
     * Resolves a translucent frosted glass surface tint with guaranteed contrast stability
     * against both light and dark chat wallpapers.
     */
    public static int frostedSurface(int color) {
        if ((color >>> 24) == 0) {
            return color;
        }
        int alpha = Math.max(MIN_LIGHT_ALPHA, color >>> 24);
        if (luminance(color) >= 0.30) {
            return lightSurface(color, alpha);
        }
        int base = color | 0xFF000000;
        if (luminance(composite((base & 0xFFFFFF) | (alpha << 24), 0xFFFFFFFF)) <= 0.18) {
            return (base & 0xFFFFFF) | (alpha << 24);
        }
        double lo = 0.0;
        double hi = 1.0;
        for (int i = 0; i < 12; i++) {
            double amount = (lo + hi) * 0.5;
            int candidate = (mix(base, 0xFF000000, amount) & 0xFFFFFF) | (alpha << 24);
            if (luminance(composite(candidate, 0xFFFFFFFF)) <= 0.18) {
                hi = amount;
            } else {
                lo = amount;
            }
        }
        return (mix(base, 0xFF000000, hi) & 0xFFFFFF) | (alpha << 24);
    }

    /**
     * Ensures a light frosted surface stays bright enough even over a pitch-black backdrop.
     */
    public static int lightSurface(int color, int requestedAlpha) {
        int alpha = Math.max(MIN_LIGHT_ALPHA, Math.min(255, requestedAlpha));
        int base = color | 0xFF000000;
        int surface = (base & 0xFFFFFF) | (alpha << 24);
        if (luminance(composite(surface, 0xFF000000)) >= 0.30) {
            return surface;
        }
        double lo = 0.0;
        double hi = 1.0;
        for (int i = 0; i < 12; i++) {
            double amount = (lo + hi) * 0.5;
            int candidate = (mix(base, 0xFFFFFFFF, amount) & 0xFFFFFF) | (alpha << 24);
            if (luminance(composite(candidate, 0xFF000000)) >= 0.30) {
                hi = amount;
            } else {
                lo = amount;
            }
        }
        return (mix(base, 0xFFFFFFFF, hi) & 0xFFFFFF) | (alpha << 24);
    }

    /**
     * Adjusts a foreground text/icon color only as much as needed to guarantee >= 4.5:1 WCAG
     * contrast over the given translucent glass surface regardless of the wallpaper behind it.
     */
    public static int readableInk(int original, int surface) {
        int color = original | 0xFF000000;
        if (minimumContrast(color, surface) >= 4.5) {
            return color;
        }
        int target = minimumContrast(0xFF000000, surface) >= minimumContrast(0xFFFFFFFF, surface)
                ? 0xFF000000
                : 0xFFFFFFFF;
        double lo = 0.0;
        double hi = 1.0;
        for (int i = 0; i < 12; i++) {
            double amount = (lo + hi) * 0.5;
            if (minimumContrast(mix(color, target, amount), surface) >= 4.5) {
                hi = amount;
            } else {
                lo = amount;
            }
        }
        return mix(color, target, hi);
    }

    /**
     * Worst-case WCAG contrast ratio of an opaque foreground ink over a translucent surface
     * across all possible backdrops from #000000 to #FFFFFF.
     */
    public static double minimumContrast(int ink, int surface) {
        double low = luminance(composite(surface, 0xFF000000));
        double high = luminance(composite(surface, 0xFFFFFFFF));
        double foreground = luminance(ink);
        if (foreground >= low && foreground <= high) {
            return 1.0;
        }
        return Math.min(
                contrast(ink, composite(surface, 0xFF000000)),
                contrast(ink, composite(surface, 0xFFFFFFFF))
        );
    }

    public static int composite(int front, int back) {
        int alpha = front >>> 24;
        int r = (((front >>> 16) & 255) * alpha + ((back >>> 16) & 255) * (255 - alpha) + 127) / 255;
        int g = (((front >>> 8) & 255) * alpha + ((back >>> 8) & 255) * (255 - alpha) + 127) / 255;
        int b = ((front & 255) * alpha + (back & 255) * (255 - alpha) + 127) / 255;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    public static double contrast(int first, int second) {
        double a = luminance(first);
        double b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    public static boolean isDarkSurface(int color) {
        return luminance(color) < 0.30;
    }

    public static double luminance(int color) {
        return 0.2126 * linear((color >>> 16) & 255)
                + 0.7152 * linear((color >>> 8) & 255)
                + 0.0722 * linear(color & 255);
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private static int mix(int from, int to, double amount) {
        int r = (int) Math.round(((from >>> 16) & 255) * (1.0 - amount) + ((to >>> 16) & 255) * amount);
        int g = (int) Math.round(((from >>> 8) & 255) * (1.0 - amount) + ((to >>> 8) & 255) * amount);
        int b = (int) Math.round((from & 255) * (1.0 - amount) + (to & 255) * amount);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
