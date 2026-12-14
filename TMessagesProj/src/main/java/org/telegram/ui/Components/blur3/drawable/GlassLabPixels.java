package org.telegram.ui.Components.blur3.drawable;

/** Lagram Glass Lab v40 (iOS 27 circular capsule). Straight-alpha ARGB, one design unit = 1/3 dp. */
public final class GlassLabPixels {
    public static final int CONTROL = 1, FIELD = 2, CARD = 3;

    private GlassLabPixels() {}

    private static double clamp(double v) {
        return v <= 0.0 ? 0.0 : (v >= 1.0 ? 1.0 : v);
    }

    private static double sq(double v) {
        return v * v;
    }

    private static int byteValue(double v) {
        return (int) Math.rint(255.0 * clamp(v));
    }

    public static int padding(double scale) {
        return (int) Math.ceil(5.0 * scale);
    }

    /** Width, height and radius are physical pixels. The returned buffer includes padding on each side. */
    public static int[] render(int width, int height, double radius, double scale, int kind, boolean dark, boolean live) {
        return render(width, height, radius, scale, kind, dark, live, 1.0, 1.0);
    }

    /** Width, height and radius are physical pixels. Scales specular rim shine and lateral shadow/outer contrast. */
    public static int[] render(int width, int height, double radius, double scale, int kind, boolean dark, boolean live, double whiteScale, double blackScale) {
        if (width < 1 || height < 1 || !(scale > 0) || radius <= 0 || width > 8192 || height > 8192 ||
                scale > 8 || (long) width * height > 4000000L) {
            throw new IllegalArgumentException("Invalid glass bounds");
        }
        final double wScale = Math.max(0.0, Math.min(1.5, whiteScale));
        final double bScale = Math.max(0.0, Math.min(1.5, blackScale));
        final int pad = padding(scale);
        final int stride = width + 2 * pad;
        final int rows = height + 2 * pad;
        final int[] argb = new int[rows * stride];

        final double invScale = 1.0 / scale;
        final double w = width * invScale;
        final double h = height * invScale;
        final double halfW = w * 0.5;
        final double halfH = h * 0.5;
        final double invW = 1.0 / w;
        final double r = Math.min(radius * invScale, Math.min(w, h) * 0.5);

        final boolean disk = width == height;
        final boolean field = kind == FIELD;
        final boolean card = kind == CARD;
        final double top = card ? 0.53 : field ? 0.51 : disk ? 0.59 : 0.57;
        final double bottom = card ? 0.48 : field ? 0.59 : disk ? 0.50 : 0.48;
        final double topMinusBottom = top - bottom;
        final double exponent = card ? 2.46 : 2.0;
        final double invExponent = 1.0 / exponent;
        final double expMinus1 = exponent - 1.0;

        final double sigma = Math.sqrt((dark ? 1.48 : 1.92) + 1.0 / (scale * scale * 6.0));
        final double invSigma = 1.0 / sigma;
        final double lineAmp = (dark ? 1.23 : 1.39) * invSigma;
        final double wash = card ? 0.425 : 0.4;
        final int flat = live ? 0 : (dark ? 0xd1272727 : (byteValue(wash) << 24) | 0xffffff);

        final double axialExp = dark ? 1.42 : 0.94;
        final double cardDarkBase = card ? 6.8 : 5.3;
        final double darkGrayBase = 0.82 * 39.0 / 255.0;
        final double liveDarkColor = darkGrayBase + 0.145 * 0.18 / 0.07;
        final double liveScale = dark ? (0.07 / 0.18) : 1.0;
        final double inv11 = 1.0 / 11.0;
        final double inv18 = 1.0 / 1.8;
        final double inv160 = 1.0 / 160.0;
        final double inv13 = 1.0 / 13.0;
        final double inv155 = 1.0 / 1.55;

        for (int j = 0; j < rows; j++) {
            final double y = (j - pad + 0.5) * invScale;
            final double yOff = y - halfH;
            final double dy = Math.max(0.0, Math.abs(yOff) - halfH + r);
            final double signY = yOff < 0.0 ? -1.0 : (yOff > 0.0 ? 1.0 : 0.0);
            final int rowOffset = j * stride;

            boolean reuse = false;
            double base = 0.0, gain = 0.0, transmission = 0.0, ink = 0.0;

            for (int i = 0; i < stride; i++) {
                final int index = rowOffset + i;
                final double x = (i - pad + 0.5) * invScale;
                final double xOff = x - halfW;
                final double dx = Math.max(0.0, Math.abs(xOff) - halfW + r);
                final boolean cached = dx == 0.0 && reuse;

                if (!cached) {
                    final double len;
                    if (dx > 0.0 && dy > 0.0) {
                        len = card
                            ? Math.pow(Math.pow(dx, exponent) + Math.pow(dy, exponent), invExponent)
                            : Math.sqrt(dx * dx + dy * dy);
                    } else {
                        len = dx + dy;
                    }
                    final double d = r - len;
                    if (d < -5.0) continue;
                    if (d > 48.0) {
                        if (flat != 0) argb[index] = flat;
                        continue;
                    }

                    final double nx, ny, norm;
                    if (card) {
                        final double signX = xOff < 0.0 ? -1.0 : (xOff > 0.0 ? 1.0 : 0.0);
                        nx = dx == 0.0 ? 0.0 : signX * Math.pow(dx / len, expMinus1);
                        ny = dy == 0.0 ? 0.0 : signY * Math.pow(dy / len, expMinus1);
                        final double n = Math.hypot(nx, ny);
                        norm = n == 0.0 ? 1.0 : n;
                    } else if (len > 0.0) {
                        final double invLen = 1.0 / len;
                        final double signX = xOff < 0.0 ? -1.0 : (xOff > 0.0 ? 1.0 : 0.0);
                        nx = dx == 0.0 ? 0.0 : signX * dx * invLen;
                        ny = dy == 0.0 ? 0.0 : signY * dy * invLen;
                        norm = 1.0;
                    } else {
                        nx = 0.0;
                        ny = 0.0;
                        norm = 1.0;
                    }

                    final double invNorm = 1.0 / norm;
                    final double side = sq(nx * invNorm);
                    final double up = 0.5 - 0.5 * (ny * invNorm);
                    final double depth = Math.max(0.0, d) * invNorm;
                    final double edge = Math.exp(-depth * inv11);
                    final double t = clamp(0.5 + d * scale * invNorm);
                    final double coverage = t * t * (3.0 - 2.0 * t);
                    final double outer = clamp(((dark
                        ? 0.07 + 0.34 * side + 0.045 * (1.0 - up)
                        : 0.018 + 0.355 * side + 0.012 * (1.0 - up)) * Math.exp(-sq((d + 0.85) * inv155))) * bScale);
                    if (coverage == 0.0 && outer < 0.002) continue;

                    final double line = Math.exp(-sq((depth - 1.45) * invSigma)) * lineAmp;
                    final double shoulder = Math.exp(-depth / (dark ? up * 4.0 + cardDarkBase : 6.5 + 2.5 * up));
                    final double oneMinusSide = Math.max(0.0, 1.0 - side);
                    final double axial = Math.pow(oneMinusSide, axialExp);
                    final double filament = bottom + topMinusBottom * up;
                    final double along = dx == 0.0 ? 0.5 : x * invW;
                    final double key = up * (1.0 - along) + (1.0 - up) * along;
                    double bVal = (float) (axial * (filament * (0.94 + 0.12 * key) * line + (0.138 + 0.049 * up) * shoulder)
                        + (dark ? 0.0 : axial * (0.084 * line + 0.062 * shoulder))
                        + 0.045 * edge * (1.0 - side));
                    if (!dark && bVal > 0.95) bVal = (float) 0.95;
                    base = bVal;
                    gain = dx == 0.0 ? filament * 0.12 * (1.0 - 2.0 * up) * line : 0.0;

                    final double occ = side * (12.0 * Math.exp(-depth * inv18) + 3.8 * edge)
                        + axial * (2.1 + 2.7 * up) * Math.exp(-sq((depth - 16.0) * 0.1));
                    final double roll = depth * inv13;
                    final double shadow = clamp((occ * inv160 + (dark ? 0.0 : 0.014 * axial * sq(roll) * Math.exp(2.0 - 2.0 * roll))) * bScale);
                    transmission = (float) (coverage * (1.0 - shadow));
                    ink = (float) (shadow * coverage + outer * (1.0 - coverage));
                    reuse = dx == 0.0;
                }

                double shine = (cached ? (float) (base + gain * (x * invW - 0.5)) : base) * wScale;
                if (!dark && shine > 0.98) shine = 0.98;
                else if (dark && shine > 1.35) shine = 1.35;
                if (live) {
                    // Source-over factorization of V40. Shading and highlights stay at
                    // display resolution even when the live capture is downsampled.
                    final double light = transmission * shine * liveScale;
                    final double alpha = light + ink;
                    final double color = dark ? liveDarkColor : 1.0;
                    final int gray = alpha > 0.0 ? byteValue(color * light / alpha) : 0;
                    argb[index] = (byteValue(alpha) << 24) | (gray * 0x010101);
                } else {
                    final double white = transmission * (dark ? darkGrayBase + 0.145 * shine : wash + (1.0 - wash) * shine);
                    final double alpha = (dark ? transmission * (0.82 + 0.07 * shine) : white) + ink;
                    final int gray = alpha > 0.0 ? byteValue(white / alpha) : 0;
                    argb[index] = (byteValue(alpha) << 24) | (gray * 0x010101);
                }
            }
        }
        return argb;
    }
}
