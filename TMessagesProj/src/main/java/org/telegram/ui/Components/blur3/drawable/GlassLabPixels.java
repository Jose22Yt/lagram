package org.telegram.ui.Components.blur3.drawable;

/**
 * Lagram 07 Smoked Crystal + P3 Corte de Horizonte fallback relief renderer.
 * Used only when the native 1x GPU AGSL shader is unavailable (e.g. software canvas / pre-API 33).
 * Straight-alpha ARGB, one design unit = 1/3 dp, ZERO external shadow, ZERO 360° side border.
 */
public final class GlassLabPixels {
    public static final int CONTROL = 1, FIELD = 2, CARD = 3;

    private GlassLabPixels() {}

    private static double clamp(double v) {
        return v <= 0.0 ? 0.0 : (v >= 1.0 ? 1.0 : v);
    }

    private static double smoothstep(double a, double b, double x) {
        final double t = clamp((x - a) / (b - a));
        return t * t * (3.0 - 2.0 * t);
    }

    private static int byteValue(double v) {
        return (int) Math.rint(255.0 * clamp(v));
    }

    public static int padding(double scale) {
        return (int) Math.ceil(2.0 * scale);
    }

    /** Width, height and radius are physical pixels. The returned buffer includes padding on each side. */
    public static int[] render(int width, int height, double radius, double scale, int kind, boolean dark, boolean live) {
        return render(width, height, radius, scale, kind, dark, live, 1.0, 1.0);
    }

    /**
     * Width, height and radius are physical pixels.
     * whiteScale scales the P3 luminous upper horizon; blackScale scales the P3 lower inner optical lip.
     */
    public static int[] render(int width, int height, double radius, double scale, int kind, boolean dark, boolean live, double whiteScale, double blackScale) {
        if (width < 1 || height < 1 || !(scale > 0) || radius <= 0 || width > 8192 || height > 8192 ||
                scale > 8 || (long) width * height > 4000000L) {
            throw new IllegalArgumentException("Invalid glass bounds");
        }
        final double topMul = Math.max(0.0, Math.min(1.5, whiteScale));
        final double botMul = Math.max(0.0, Math.min(1.5, blackScale));
        final int pad = padding(scale);
        final int stride = width + 2 * pad;
        final int rows = height + 2 * pad;
        final int[] argb = new int[rows * stride];

        final double invScale = 1.0 / scale;
        // scale = density / 3.0 -> 3 design units = 1 dp
        final double w = width * invScale;
        final double h = height * invScale;
        final double halfW = w * 0.5;
        final double halfH = h * 0.5;
        final double r = Math.min(radius * invScale, Math.min(w, h) * 0.5);

        final double bodyAlpha = dark ? 0.58 : 0.34;
        final double bodyColor = dark ? (28.0 / 255.0) : 0.955;

        for (int j = 0; j < rows; j++) {
            final double y = (j - pad + 0.5) * invScale;
            final double yOff = y - halfH;
            final double dy = Math.max(0.0, Math.abs(yOff) - halfH + r);
            final double signY = yOff < 0.0 ? -1.0 : (yOff > 0.0 ? 1.0 : 0.0);
            final int rowOffset = j * stride;

            for (int i = 0; i < stride; i++) {
                final double x = (i - pad + 0.5) * invScale;
                final double xOff = x - halfW;
                final double dx = Math.max(0.0, Math.abs(xOff) - halfW + r);

                final double len = (dx > 0.0 && dy > 0.0) ? Math.sqrt(dx * dx + dy * dy) : (dx + dy);
                final double dUnits = r - len;
                if (dUnits < -1.5) continue;

                final double tCov = clamp(0.5 + dUnits * scale);
                final double coverage = tCov * tCov * (3.0 - 2.0 * tCov);
                if (coverage <= 0.001) continue;

                // Distance inward in dp (1 dp = 3 design units)
                final double dDp = Math.max(0.0, dUnits) / 3.0;
                double shine = 0.0;
                double darkLip = 0.0;

                if (dDp < 5.5) {
                    final double ny = (len > 0.001 && dy > 0.0) ? (signY * dy / len) : 0.0;
                    final double up = 0.5 - 0.5 * ny;
                    final double topHalf = smoothstep(0.52, 0.96, up);
                    final double botHalf = smoothstep(0.52, 0.96, 1.0 - up);

                    final double filT = (dDp - 0.72) / 0.55;
                    final double fil = Math.exp(-(filT * filT));
                    final double topShine = clamp(topHalf * 0.68 * fil * (dark ? 0.54 : 0.96) * topMul);

                    final double rebT = (dDp - 1.95) / 0.85;
                    final double innerBounce = clamp(botHalf * Math.exp(-(rebT * rebT)) * (dark ? 0.10 : 0.14) * topMul);
                    shine = clamp(topShine + innerBounce);

                    final double lipT = (dDp - 0.62) / 0.52;
                    darkLip = clamp(botHalf * Math.exp(-(lipT * lipT)) * (dark ? 0.36 : 0.24) * botMul);
                }

                if (live) {
                    final double a = clamp((shine + darkLip) * coverage);
                    if (a <= 0.002) continue;
                    final double c = clamp(shine / Math.max(shine + darkLip, 0.001));
                    final int g = byteValue(c);
                    argb[rowOffset + i] = (byteValue(a) << 24) | (g * 0x010101);
                } else {
                    double c = bodyColor + (1.0 - bodyColor) * shine;
                    c = clamp(c * (1.0 - darkLip));
                    final double a = clamp((bodyAlpha + (1.0 - bodyAlpha) * Math.max(shine * 0.85, darkLip * 0.75)) * coverage);
                    final int g = byteValue(c);
                    argb[rowOffset + i] = (byteValue(a) << 24) | (g * 0x010101);
                }
            }
        }
        return argb;
    }
}
