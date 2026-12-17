package org.telegram.ui.QrShare;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;

import android.util.LruCache;

/**
 * The parts of the QR glass shared by every view that draws it (the QR screen, the scanner, the emoji islands): the top
 * sheen and the "Dark out" outline, both pre-rendered bitmaps drawn as plain bitmap draws — no gradient shaders, clip-out
 * paths or Plus blend on the GPU (each was a GPU program of its own, compiled on the screens' first open).
 * UI thread only.
 */
public final class QrGlass {

    private QrGlass() {
    }

    /** The rim of the big controls (close, bottom buttons): for glass drawn outside the QR screen (the passcode keys). */
    public static final int RIM_BIG = RimTune.BIG;
    public static final int RIM_SMALL = RimTune.SMALL;
    public static final int RIM_SHEET = RimTune.SHEET;
    public static final int RIM_SWATCH = RimTune.SWATCH;

    /** The white fill of the controls' glass on a dark scene. */
    public static int controlFill() {
        return ((int) (255 * RimTune.v[RimTune.FILL] / 100f + 0.5f) << 24) | 0xFFFFFF;
    }

    // ---- the sheen: white 25% (light scene) / 8% (dark scene, a faint top highlight) → 0 over the top 40dp, a 1 × 64
    // alpha ramp rendered once and stretched

    private static final float SHEEN_DP = 40;
    private static Bitmap sheenRamp;
    private static BitmapShader sheenShader;
    private static final Paint sheenPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final Paint sheenRoundPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final RectF sheenDst = new RectF();
    private static final Matrix sheenMatrix = new Matrix();

    private static Bitmap sheenRamp() {
        if (sheenRamp == null) {
            final int n = 64;
            final int[] px = new int[n];
            for (int j = 0; j < n; j++) px[j] = ((int) (0x40 * (1f - (j + 0.5f) / n) + 0.5f) << 24) | 0xFFFFFF;
            sheenRamp = Bitmap.createBitmap(px, 1, n, Bitmap.Config.ARGB_8888);
        }
        return sheenRamp;
    }

    private static int sheenAlpha(boolean light, float alpha) {
        return (int) (255 * Math.max(0f, Math.min(1f, alpha)) * (light ? 1f : 0x14 / (float) 0x40));
    }

    /** The sheen over the top of r, inside the caller's clip of the glass shape. */
    static void drawSheen(Canvas c, RectF r, boolean light, float alpha) {
        sheenDst.set(r.left, r.top, r.right, r.top + Math.min(r.height(), dp(SHEEN_DP)));
        sheenPaint.setAlpha(sheenAlpha(light, alpha));
        c.drawBitmap(sheenRamp(), null, sheenDst, sheenPaint);
    }

    private static Bitmap glassSheenRamp;
    private static BitmapShader glassSheenShader;
    private static final Paint glassSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    private static Bitmap glassSheenRamp() {
        if (glassSheenRamp == null) {
            final int n = 64;
            final int[] px = new int[n];
            for (int j = 0; j < n; j++) {
                final float t = 1f - (j + 0.5f) / n;
                px[j] = ((int) (0x40 * t * t + 0.5f) << 24) | 0xFFFFFF;
            }
            glassSheenRamp = Bitmap.createBitmap(px, 1, n, Bitmap.Config.ARGB_8888);
        }
        return glassSheenRamp;
    }

    /** Quadratic top/bottom glass sheen for light surfaces; dark glass stays pure smoked graphite (iOS 27/28). */
    public static void drawTopSheen(Canvas c, RectF r, float radius, boolean isDark, float alpha) {
        if (isDark || r.width() < 1f || r.height() < 1f || alpha <= 0.004f) return;
        final Bitmap ramp = glassSheenRamp();
        if (glassSheenShader == null) {
            glassSheenShader = new BitmapShader(ramp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            glassSheenPaint.setShader(glassSheenShader);
        }
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha));

        // 1) Upper glass highlight (quadratic t^2 falloff over top 38%, max 16dp)
        final float topHeight = Math.min(r.height() * 0.38f, dp(16));
        sheenMatrix.setScale(r.width() / ramp.getWidth(), Math.max(1f, topHeight) / ramp.getHeight());
        sheenMatrix.postTranslate(r.left, r.top);
        glassSheenShader.setLocalMatrix(sheenMatrix);
        glassSheenPaint.setAlpha((int) (255 * clampedAlpha * (isDark ? 0.56f : 0.88f)));
        c.drawRoundRect(r, radius, radius, glassSheenPaint);

        // 2) Subtle lower inner reflection (quadratic t^2 falloff over bottom 22%, max 9dp)
        final float bottomHeight = Math.min(r.height() * 0.22f, dp(9));
        sheenMatrix.setScale(r.width() / ramp.getWidth(), -Math.max(1f, bottomHeight) / ramp.getHeight());
        sheenMatrix.postTranslate(r.left, r.bottom);
        glassSheenShader.setLocalMatrix(sheenMatrix);
        glassSheenPaint.setAlpha((int) (255 * clampedAlpha * (isDark ? 0.26f : 0.38f)));
        c.drawRoundRect(r, radius, radius, glassSheenPaint);
    }

    /** The sheen of a rounded rect without a clip: the ramp as a shader of the rounded rect itself. */
    public static void drawSheenRound(Canvas c, RectF r, float radius, boolean light, float alpha) {
        final Bitmap ramp = sheenRamp();
        if (sheenShader == null) {
            sheenShader = new BitmapShader(ramp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); // below the ramp: 0
            sheenRoundPaint.setShader(sheenShader);
        }
        sheenMatrix.setScale(r.width() / ramp.getWidth(), Math.min(r.height(), dp(SHEEN_DP)) / ramp.getHeight());
        sheenMatrix.postTranslate(r.left, r.top);
        sheenShader.setLocalMatrix(sheenMatrix);
        sheenRoundPaint.setAlpha(sheenAlpha(light, alpha));
        c.drawRoundRect(r, radius, radius, sheenRoundPaint);
    }

    // ---- the outline (rounded rects, Android 10+): the dark ring and both white crescents rendered once per group /
    // radius / size into a bitmap and drawn in 9 slices (the corners as they are, the straight parts stretched). The
    // light is from above (no tilt), the crescents plain white at their level (the Plus of a grey of it, over the glass)

    private static final LruCache<Long, Bitmap> rimBakes = new LruCache<Long, Bitmap>(2 * 1024 * 1024) {
        @Override protected int sizeOf(Long key, Bitmap value) {
            return value.getByteCount();
        }
    };

    public static void clearCache() {
        rimBakes.evictAll();
    }
    private static final SweepGradient[] rimSweeps = new SweepGradient[RimTune.NG];
    private static final SweepGradient[] rimLightSweeps = new SweepGradient[RimTune.NG];
    private static SweepGradient darkBevelSweep;
    private static SweepGradient darkHairlineSweep;
    private static int rimVersion = -1;
    private static final Paint rimPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final Rect rimSrc = new Rect();
    private static final RectF rimDst = new RectF();
    private static final int[] rimSx = new int[4], rimSy = new int[4];
    private static final float[] rimDx = new float[4], rimDy = new float[4];

    /**
     * The outline of the rounded rect (r, radius) in group grp. False where it is not baked (before Android 10: no Plus
     * there, the crescents are tinted per scene): the caller draws it itself.
     */
    public static boolean drawRim(Canvas c, RectF r, float radius, int grp, float alpha) {
        if (!QrRender.hasNodes()) return false;
        if (alpha <= 0.004f) return true;
        ensureRims();
        final float[] gk = RimTune.g[grp];
        final float inset = dpf2(gk[RimTune.INSET]); // < 0: the outline's geometry grows
        final float gl = r.left + inset, gt = r.top + inset, gr = r.right - inset, gbt = r.bottom - inset;
        final float w = gr - gl, h = gbt - gt;
        if (w < 1f || h < 1f) return true;
        final float rg = Math.min(Math.max(0f, radius - inset), Math.min(w, h) / 2f);
        final float dw = dpf2(gk[RimTune.D_W]), t = Math.max(dpf2(gk[RimTune.T_TOP]), dpf2(gk[RimTune.T_BOT]));
        final int pad = (int) Math.ceil(dw) + 2;
        // a corner slice reaches past the arc and the crescents' taper (else the stretched rows would carry a sliver)
        final int corner = (int) Math.ceil(rg + t) + 1;
        final int rw = Math.round(w), rh = Math.round(h);
        final boolean sliceX = rw >= 2 * corner + 2, sliceY = rh >= 2 * corner + 2;
        final int ew = sliceX ? 2 * corner + 2 : rw, eh = sliceY ? 2 * corner + 2 : rh;
        // Density/stroke geometry is part of the cache identity too: two controls with
        // equal pixel bounds can have different dp widths after a density change.
        long key = 0xcbf29ce484222325L;
        key = mix(key, grp);
        key = mix(key, Math.round(rg * 4));
        key = mix(key, ew);
        key = mix(key, eh);
        key = mix(key, Float.floatToIntBits(dw));
        key = mix(key, Float.floatToIntBits(dpf2(gk[RimTune.T_TOP])));
        key = mix(key, Float.floatToIntBits(dpf2(gk[RimTune.T_BOT])));
        Bitmap b = rimBakes.get(key);
        if (b == null) {
            b = bakeRim(grp, rg, ew, eh, pad);
            rimBakes.put(key, b);
        }
        final int nw = b.getWidth(), nh = b.getHeight();
        final int nx = sliceX ? 3 : 1, ny = sliceY ? 3 : 1;
        rimSx[0] = 0;
        rimDx[0] = gl - pad;
        if (sliceX) {
            rimSx[1] = pad + corner;
            rimSx[2] = nw - pad - corner;
            rimDx[1] = gl + corner;
            rimDx[2] = gr - corner;
        }
        rimSx[nx] = nw;
        rimDx[nx] = gr + pad;
        rimSy[0] = 0;
        rimDy[0] = gt - pad;
        if (sliceY) {
            rimSy[1] = pad + corner;
            rimSy[2] = nh - pad - corner;
            rimDy[1] = gt + corner;
            rimDy[2] = gbt - corner;
        }
        rimSy[ny] = nh;
        rimDy[ny] = gbt + pad;
        rimPaint.setAlpha((int) (255 * Math.min(1f, alpha)));
        for (int j = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++) {
                rimSrc.set(rimSx[i], rimSy[j], rimSx[i + 1], rimSy[j + 1]);
                rimDst.set(rimDx[i], rimDy[j], rimDx[i + 1], rimDy[j + 1]);
                c.drawBitmap(b, rimSrc, rimDst, rimPaint);
            }
        }
        return true;
    }

    /**
     * Dedicated iOS 27 Dark Glass rim: 3D molded inner bevel (4.5dp/2.4dp/1.1dp) + crisp 0.55dp hairline
     * concentrated top/bottom (~8-deg diagonal, quiet dark sides) + 0.45dp outer dark anchor, 9-patch cached.
     */
    public static boolean drawDarkRim(Canvas c, RectF r, float radius, float alpha) {
        if (!QrRender.hasNodes()) return false;
        if (alpha <= 0.004f) return true;
        ensureRims();
        final float gl = r.left, gt = r.top, gr = r.right, gbt = r.bottom;
        final float w = gr - gl, h = gbt - gt;
        if (w < 1f || h < 1f) return true;
        final float rg = Math.min(Math.max(0f, radius), Math.min(w, h) / 2f);
        final float strokeW = dpf2(0.55f);
        final float outerW = dpf2(0.45f);
        final int pad = (int) Math.ceil(outerW) + 2;
        final int corner = (int) Math.ceil(rg + dpf2(4.8f)) + 1;
        final int rw = Math.round(w), rh = Math.round(h);
        final boolean sliceX = rw >= 2 * corner + 2, sliceY = rh >= 2 * corner + 2;
        final int ew = sliceX ? 2 * corner + 2 : rw, eh = sliceY ? 2 * corner + 2 : rh;
        long key = 0x517cc1b727220a95L;
        key = mix(key, 99);
        key = mix(key, Math.round(rg * 4));
        key = mix(key, ew);
        key = mix(key, eh);
        key = mix(key, Float.floatToIntBits(strokeW));
        Bitmap b = rimBakes.get(key);
        if (b == null) {
            b = bakeDarkRim(rg, ew, eh, pad, strokeW, outerW);
            rimBakes.put(key, b);
        }
        final int nw = b.getWidth(), nh = b.getHeight();
        final int nx = sliceX ? 3 : 1, ny = sliceY ? 3 : 1;
        rimSx[0] = 0;
        rimDx[0] = gl - pad;
        if (sliceX) {
            rimSx[1] = pad + corner;
            rimSx[2] = nw - pad - corner;
            rimDx[1] = gl + corner;
            rimDx[2] = gr - corner;
        }
        rimSx[nx] = nw;
        rimDx[nx] = gr + pad;
        rimSy[0] = 0;
        rimDy[0] = gt - pad;
        if (sliceY) {
            rimSy[1] = pad + corner;
            rimSy[2] = nh - pad - corner;
            rimDy[1] = gt + corner;
            rimDy[2] = gbt - corner;
        }
        rimSy[ny] = nh;
        rimDy[ny] = gbt + pad;
        rimPaint.setAlpha((int) (255 * Math.min(1f, alpha)));
        for (int j = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++) {
                rimSrc.set(rimSx[i], rimSy[j], rimSx[i + 1], rimSy[j + 1]);
                rimDst.set(rimDx[i], rimDy[j], rimDx[i + 1], rimDy[j + 1]);
                c.drawBitmap(b, rimSrc, rimDst, rimPaint);
            }
        }
        return true;
    }

    private static Bitmap bakeDarkRim(float rg, int ew, int eh, int pad, float strokeW, float outerW) {
        final Bitmap b = Bitmap.createBitmap(ew + 2 * pad, eh + 2 * pad, Bitmap.Config.ARGB_8888);
        final Canvas cv = new Canvas(b);
        final RectF e = new RectF(pad, pad, pad + ew, pad + eh);
        // 1) subtle outer dark hairline so dark glass still separates cleanly over bright photos
        final Paint outer = new Paint(Paint.ANTI_ALIAS_FLAG);
        outer.setStyle(Paint.Style.STROKE);
        outer.setStrokeWidth(outerW);
        outer.setColor(0x2E000000);
        final RectF rr = new RectF(e);
        rr.inset(-outerW / 2f, -outerW / 2f);
        cv.drawRoundRect(rr, rg + outerW / 2f, rg + outerW / 2f, outer);

        // 2) 3D molded inner bevel glow + refraction shoulder + crisp 0.55dp hairline (matched to iOS 27 dark glass)
        final Matrix lm = new Matrix();
        lm.setScale(e.width() / Math.max(1f, e.height()), 1f);
        lm.postTranslate(e.centerX(), e.centerY());
        darkBevelSweep.setLocalMatrix(lm);
        darkHairlineSweep.setLocalMatrix(lm);

        final Path clip = new Path();
        clip.addRoundRect(e, rg, rg, Path.Direction.CW);
        final Paint inner = new Paint(Paint.ANTI_ALIAS_FLAG);
        inner.setStyle(Paint.Style.STROKE);

        cv.save();
        cv.clipPath(clip);
        // Wide soft 3D bevel (~4.5dp & ~2.4dp inward, drops to 6% on sides)
        inner.setShader(darkBevelSweep);
        inner.setStrokeWidth(dpf2(9.0f));
        inner.setAlpha(12);
        cv.drawRoundRect(e, rg, rg, inner);

        inner.setStrokeWidth(dpf2(4.8f));
        inner.setAlpha(13);
        cv.drawRoundRect(e, rg, rg, inner);

        // Inner refraction shoulder (~1.1dp inward)
        inner.setStrokeWidth(dpf2(2.2f));
        inner.setAlpha(24);
        cv.drawRoundRect(e, rg, rg, inner);

        // Crisp 0.55dp edge hairline (quiet 14% whisper on sides, full glow top & bottom)
        inner.setShader(darkHairlineSweep);
        inner.setStrokeWidth(strokeW * 2f);
        inner.setAlpha(34);
        cv.drawRoundRect(e, rg, rg, inner);
        cv.restore();

        b.prepareToDraw();
        return b;
    }

    private static long mix(long key, int value) {
        return (key ^ value) * 0x100000001b3L;
    }

    /** The dark ring's sweeps a(θ) = tb + (dA − tb)·|cos θ|^exp (73 stops, every 5°), black at that alpha; per group. */
    private static void ensureRims() {
        if (rimVersion == RimTune.version) return;
        rimVersion = RimTune.version;
        rimBakes.evictAll();
        final int n = 73;
        for (int k = 0; k < RimTune.NG; k++) {
            final float[] gk = RimTune.g[k];
            final int[] cols = new int[n];
            final int[] lightCols = new int[n];
            final float[] pos = new float[n];
            for (int i = 0; i < n; i++) {
                final double th = Math.toRadians(i * 5);
                final float side = (float) Math.pow(Math.abs(Math.cos(th)), gk[RimTune.D_EXP]);
                final float sn = (float) Math.sin(th); // + = bottom
                final float tb = (sn < 0 ? gk[RimTune.D_TOP] : gk[RimTune.D_BOT]) / 100f;
                final float a = Math.max(0f, Math.min(1f, tb + (gk[RimTune.D_A] / 100f - tb) * side));
                cols[i] = ((int) (255 * a + 0.5f)) << 24;
                // Smooth angular fade |sin θ|^2.4 on top/bottom white rims so tips melt into sides without sharp moons
                final float crestFade = (float) Math.pow(Math.abs(sn), 2.4);
                final float la = Math.max(0f, Math.min(1f, ((sn < 0 ? gk[RimTune.A_TOP] : gk[RimTune.A_BOT]) / 100f) * crestFade));
                lightCols[i] = (((int) (255 * la + 0.5f)) << 24) | 0xFFFFFF;
                pos[i] = i / (float) (n - 1);
            }
            rimSweeps[k] = new SweepGradient(0, 0, cols, pos);
            rimLightSweeps[k] = new SweepGradient(0, 0, lightCols, pos);
        }
        // iOS 27 dark glass sweeps: top/bottom concentrated glow with subtle ~8° diagonal lean, quiet dark sides
        final int[] bevelCols = new int[n];
        final int[] hlCols = new int[n];
        final float[] darkPos = new float[n];
        for (int i = 0; i < n; i++) {
            final double th = Math.toRadians(i * 5);
            final float cs = (float) Math.cos(th);
            final float sn = (float) Math.sin(th); // - = top, + = bottom
            final float topLobe = (float) Math.pow(Math.max(0f, -sn * 0.96f - cs * 0.14f), 1.9);
            final float botLobe = (float) Math.pow(Math.max(0f, sn * 0.96f + cs * 0.14f), 1.9);
            final float crest = Math.max(topLobe, 0.82f * botLobe);
            final float bevelA = Math.min(1f, 0.06f + 0.94f * crest);
            final float hlA = Math.min(1f, 0.14f + 0.86f * crest);
            bevelCols[i] = (((int) (255 * bevelA + 0.5f)) << 24) | 0xFFFFFF;
            hlCols[i] = (((int) (255 * hlA + 0.5f)) << 24) | 0xFFFFFF;
            darkPos[i] = i / (float) (n - 1);
        }
        darkBevelSweep = new SweepGradient(0, 0, bevelCols, darkPos);
        darkHairlineSweep = new SweepGradient(0, 0, hlCols, darkPos);
    }

    /** The outline of a rounded rect ew × eh (radius rg), with pad px around for the ring outside. */
    private static Bitmap bakeRim(int grp, float rg, int ew, int eh, int pad) {
        final float[] gk = RimTune.g[grp];
        final Bitmap b = Bitmap.createBitmap(ew + 2 * pad, eh + 2 * pad, Bitmap.Config.ARGB_8888);
        final Canvas cv = new Canvas(b);
        final RectF e = new RectF(pad, pad, pad + ew, pad + eh);
        // 1) the dark ring outside: the sweep a(θ), black at that alpha
        final float dw = dpf2(gk[RimTune.D_W]);
        if (dw > 0.05f) {
            final Matrix m = new Matrix();
            m.setScale(e.width() / Math.max(1f, e.height()), 1f);
            m.postTranslate(e.centerX(), e.centerY());
            final SweepGradient sweep = rimSweeps[grp];
            sweep.setLocalMatrix(m);
            final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dw);
            ring.setShader(sweep);
            final RectF rr = new RectF(e);
            rr.inset(-dw / 2f, -dw / 2f);
            cv.drawRoundRect(rr, rg + dw / 2f, rg + dw / 2f, ring);
        }
        // 2) feathered inner white top/bottom highlights faded angularly (|sin θ|^2.4 -> 0 at sides, no sharp moon tips)
        final float maxCrestW = Math.max(dpf2(gk[RimTune.T_TOP]), dpf2(gk[RimTune.T_BOT]));
        if (maxCrestW > 0.1f && (gk[RimTune.A_TOP] > 0.4f || gk[RimTune.A_BOT] > 0.4f)) {
            final Matrix lm = new Matrix();
            lm.setScale(e.width() / Math.max(1f, e.height()), 1f);
            lm.postTranslate(e.centerX(), e.centerY());
            final SweepGradient lightSweep = rimLightSweeps[grp];
            lightSweep.setLocalMatrix(lm);

            final Path clip = new Path();
            clip.addRoundRect(e, rg, rg, Path.Direction.CW);
            final Paint lightStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            lightStroke.setStyle(Paint.Style.STROKE);
            lightStroke.setShader(lightSweep);

            cv.save();
            cv.clipPath(clip);
            // Soft outer-to-inner feather: wider subtle band + tighter bright edge inside the clip
            lightStroke.setStrokeWidth(maxCrestW * 2.2f);
            lightStroke.setAlpha(155);
            cv.drawRoundRect(e, rg, rg, lightStroke);

            lightStroke.setStrokeWidth(maxCrestW * 1.35f);
            lightStroke.setAlpha(205);
            cv.drawRoundRect(e, rg, rg, lightStroke);
            cv.restore();
        }
        b.prepareToDraw();
        return b;
    }
}
