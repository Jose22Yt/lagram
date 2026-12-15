package org.telegram.ui.QrShare;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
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
 * Shared Sculpted 3D Top-Lit rim & top-sheen renderer for Lagram floating pills, circles, and sheets.
 * Every rim is baked once per geometry into a 9-patch bitmap (LRU cached) with top-lip-only specular light
 * that wraps the upper curved shoulders and fades smoothly to 0% along the sides and bottom.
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

    /** Top-only quadratic sculpted dome sheen (no bottom reflection) reinforcing 3D top-lit curvature. */
    public static void drawTopSheen(Canvas c, RectF r, float radius, boolean isDark, float alpha) {
        if (r.width() < 1f || r.height() < 1f || alpha <= 0.004f) return;
        final Bitmap ramp = glassSheenRamp();
        if (glassSheenShader == null) {
            glassSheenShader = new BitmapShader(ramp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            glassSheenPaint.setShader(glassSheenShader);
        }
        final float clampedAlpha = Math.max(0f, Math.min(1f, alpha));
        final float topHeight = Math.min(r.height() * 0.36f, dp(15));
        sheenMatrix.setScale(r.width() / ramp.getWidth(), Math.max(1f, topHeight) / ramp.getHeight());
        sheenMatrix.postTranslate(r.left, r.top);
        glassSheenShader.setLocalMatrix(sheenMatrix);
        glassSheenPaint.setAlpha((int) (255 * clampedAlpha * (isDark ? 0.22f : 0.58f)));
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

    // ---- Sculpted 3D Top-Lit Rim (9-patch LRU cached): crisp top-lip & upper-shoulder specular highlight ONLY,
    // fading smoothly to 0% on sides and bottom, paired with a grounded bottom micro-contact edge.

    private static final LruCache<Long, Bitmap> rimBakes = new LruCache<Long, Bitmap>(2 * 1024 * 1024) {
        @Override protected int sizeOf(Long key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private static SweepGradient sculptedTopDarkSweep;
    private static SweepGradient sculptedBotDarkSweep;
    private static SweepGradient sculptedTopLightSweep;
    private static SweepGradient sculptedBotLightSweep;
    private static int rimVersion = -1;
    private static final Paint rimPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final Rect rimSrc = new Rect();
    private static final RectF rimDst = new RectF();
    private static final int[] rimSx = new int[4], rimSy = new int[4];
    private static final float[] rimDx = new float[4], rimDy = new float[4];

    /**
     * Sculpted 3D Top-Lit Light Mode rim (9-patch cached): pure white specular catchlight on the top lip
     * and upper curved shoulders only (0% on sides & bottom) + ultra-subtle cool-slate bottom contact.
     */
    public static boolean drawRim(Canvas c, RectF r, float radius, int grp, float alpha) {
        if (!QrRender.hasNodes()) return false;
        if (alpha <= 0.004f) return true;
        ensureRims();
        final float gl = r.left, gt = r.top, gr = r.right, gbt = r.bottom;
        final float w = gr - gl, h = gbt - gt;
        if (w < 1f || h < 1f) return true;
        final float rg = Math.min(Math.max(0f, radius), Math.min(w, h) / 2f);
        final float outerW = dpf2(0.6f);
        final int pad = (int) Math.ceil(outerW) + 2;
        final int corner = (int) Math.ceil(rg + dpf2(3.0f)) + 1;
        final int rw = Math.round(w), rh = Math.round(h);
        final boolean sliceX = rw >= 2 * corner + 2, sliceY = rh >= 2 * corner + 2;
        final int ew = sliceX ? 2 * corner + 2 : rw, eh = sliceY ? 2 * corner + 2 : rh;
        long key = 0xcbf29ce484222325L;
        key = mix(key, 41);
        key = mix(key, grp);
        key = mix(key, Math.round(rg * 4));
        key = mix(key, ew);
        key = mix(key, eh);
        key = mix(key, Float.floatToIntBits(outerW));
        Bitmap b = rimBakes.get(key);
        if (b == null) {
            b = bakeLightRim(rg, ew, eh, pad, outerW);
            rimBakes.put(key, b);
        }
        drawNinePatch(c, b, gl, gt, gr, gbt, pad, corner, sliceX, sliceY, alpha);
        return true;
    }

    /**
     * Sculpted 3D Top-Lit Dark Mode rim (9-patch cached): cool-white specular catchlight on the top lip
     * and upper curved shoulders only (0% on sides & bottom) + subtle dark bottom anchor.
     */
    public static boolean drawDarkRim(Canvas c, RectF r, float radius, float alpha) {
        if (!QrRender.hasNodes()) return false;
        if (alpha <= 0.004f) return true;
        ensureRims();
        final float gl = r.left, gt = r.top, gr = r.right, gbt = r.bottom;
        final float w = gr - gl, h = gbt - gt;
        if (w < 1f || h < 1f) return true;
        final float rg = Math.min(Math.max(0f, radius), Math.min(w, h) / 2f);
        final float outerW = dpf2(0.65f);
        final int pad = (int) Math.ceil(outerW) + 2;
        final int corner = (int) Math.ceil(rg + dpf2(3.0f)) + 1;
        final int rw = Math.round(w), rh = Math.round(h);
        final boolean sliceX = rw >= 2 * corner + 2, sliceY = rh >= 2 * corner + 2;
        final int ew = sliceX ? 2 * corner + 2 : rw, eh = sliceY ? 2 * corner + 2 : rh;
        long key = 0x517cc1b727220a95L;
        key = mix(key, 42);
        key = mix(key, Math.round(rg * 4));
        key = mix(key, ew);
        key = mix(key, eh);
        key = mix(key, Float.floatToIntBits(outerW));
        Bitmap b = rimBakes.get(key);
        if (b == null) {
            b = bakeDarkRim(rg, ew, eh, pad, outerW);
            rimBakes.put(key, b);
        }
        drawNinePatch(c, b, gl, gt, gr, gbt, pad, corner, sliceX, sliceY, alpha);
        return true;
    }

    private static void drawNinePatch(Canvas c, Bitmap b, float gl, float gt, float gr, float gbt,
                                      int pad, int corner, boolean sliceX, boolean sliceY, float alpha) {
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
    }

    private static Bitmap bakeDarkRim(float rg, int ew, int eh, int pad, float outerW) {
        final Bitmap b = Bitmap.createBitmap(ew + 2 * pad, eh + 2 * pad, Bitmap.Config.ARGB_8888);
        final Canvas cv = new Canvas(b);
        final RectF e = new RectF(pad, pad, pad + ew, pad + eh);

        final Matrix lm = new Matrix();
        lm.setScale(e.width() / Math.max(1f, e.height()), 1f);
        lm.postTranslate(e.centerX(), e.centerY());
        sculptedTopDarkSweep.setLocalMatrix(lm);
        sculptedBotDarkSweep.setLocalMatrix(lm);

        // 1) Grounded dark bottom-only micro-anchor (0% on top & sides)
        final Paint botPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        botPaint.setStyle(Paint.Style.STROKE);
        botPaint.setStrokeWidth(outerW);
        botPaint.setShader(sculptedBotDarkSweep);
        botPaint.setAlpha(74);
        final RectF rr = new RectF(e);
        rr.inset(-outerW / 2f, -outerW / 2f);
        cv.drawRoundRect(rr, rg + outerW / 2f, rg + outerW / 2f, botPaint);

        // 2) Top-lip & upper-shoulder specular highlight ONLY (0% on sides & bottom)
        final Path clip = new Path();
        clip.addRoundRect(e, rg, rg, Path.Direction.CW);
        final Paint topPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        topPaint.setStyle(Paint.Style.STROKE);
        topPaint.setShader(sculptedTopDarkSweep);

        cv.save();
        cv.clipPath(clip);
        // Soft tonal 3D pillow bevel that fuses seamlessly into the smoked graphite body (NO hard white glass wire)
        topPaint.setMaskFilter(new BlurMaskFilter(dpf2(2.6f), BlurMaskFilter.Blur.NORMAL));
        topPaint.setStrokeWidth(dpf2(4.6f));
        topPaint.setAlpha(58);
        cv.drawRoundRect(e, rg, rg, topPaint);

        // Delicate melted tonal highlight along top-left & bottom-right curves (~0.9dp soft feather, warm-neutral graphite #A8A8A5)
        topPaint.setMaskFilter(new BlurMaskFilter(dpf2(0.85f), BlurMaskFilter.Blur.NORMAL));
        topPaint.setStrokeWidth(dpf2(1.6f));
        topPaint.setAlpha(74);
        cv.drawRoundRect(e, rg, rg, topPaint);
        cv.restore();

        b.prepareToDraw();
        return b;
    }

    private static Bitmap bakeLightRim(float rg, int ew, int eh, int pad, float outerW) {
        final Bitmap b = Bitmap.createBitmap(ew + 2 * pad, eh + 2 * pad, Bitmap.Config.ARGB_8888);
        final Canvas cv = new Canvas(b);
        final RectF e = new RectF(pad, pad, pad + ew, pad + eh);

        final Matrix lm = new Matrix();
        lm.setScale(e.width() / Math.max(1f, e.height()), 1f);
        lm.postTranslate(e.centerX(), e.centerY());
        sculptedTopLightSweep.setLocalMatrix(lm);
        sculptedBotLightSweep.setLocalMatrix(lm);

        // 1) Ultra-subtle cool-slate bottom-only micro-contact so Light Mode pills separate even over white backgrounds
        final Paint botPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        botPaint.setStyle(Paint.Style.STROKE);
        botPaint.setStrokeWidth(outerW);
        botPaint.setShader(sculptedBotLightSweep);
        botPaint.setAlpha(28);
        final RectF rr = new RectF(e);
        rr.inset(-outerW / 2f, -outerW / 2f);
        cv.drawRoundRect(rr, rg + outerW / 2f, rg + outerW / 2f, botPaint);

        // 2) Pure-white top-lip & upper-shoulder specular highlight ONLY (0% on sides & bottom)
        final Path clip = new Path();
        clip.addRoundRect(e, rg, rg, Path.Direction.CW);
        final Paint topPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        topPaint.setStyle(Paint.Style.STROKE);
        topPaint.setShader(sculptedTopLightSweep);

        cv.save();
        cv.clipPath(clip);
        // Soft 3D pearl pillow bevel that melts smoothly into the frosted white body (NO hard wireframe stroke)
        topPaint.setMaskFilter(new BlurMaskFilter(dpf2(2.8f), BlurMaskFilter.Blur.NORMAL));
        topPaint.setStrokeWidth(dpf2(5.0f));
        topPaint.setAlpha(130);
        cv.drawRoundRect(e, rg, rg, topPaint);

        // Silky melted pure-white top-left & bottom-right pillow highlight
        topPaint.setMaskFilter(new BlurMaskFilter(dpf2(0.9f), BlurMaskFilter.Blur.NORMAL));
        topPaint.setStrokeWidth(dpf2(1.8f));
        topPaint.setAlpha(190);
        cv.drawRoundRect(e, rg, rg, topPaint);
        cv.restore();

        b.prepareToDraw();
        return b;
    }

    private static long mix(long key, int value) {
        return (key ^ value) * 0x100000001b3L;
    }

    /** Builds the top-lip-only (0% on sides & bottom) and bottom-contact-only angular sweeps. */
    private static void ensureRims() {
        if (rimVersion == RimTune.version && sculptedTopDarkSweep != null) return;
        rimVersion = RimTune.version;
        rimBakes.evictAll();
        final int n = 73;
        final int[] topDarkCols = new int[n];
        final int[] botDarkCols = new int[n];
        final int[] topLightCols = new int[n];
        final int[] botLightCols = new int[n];
        final float[] pos = new float[n];
        for (int i = 0; i < n; i++) {
            final double th = Math.toRadians(i * 5);
            // Android SweepGradient: 0° = 3h right, 45° = 4:30 bottom-right, 135° = 7:30 bottom-left, 225° = 10:30 top-left, 315° = 1:30 top-right
            final float dTL = (float) Math.cos(th - Math.toRadians(225.0)); // +1 at top-left (10:30)
            final float dBR = (float) Math.cos(th - Math.toRadians(45.0));  // +1 at bottom-right (4:30)
            final float sn = (float) Math.sin(th); // +1 at bottom (6h)

            // Tight diagonal corner-arc specular rim matching 63088.jpg / 63090.jpg:
            // concentrated at top-left (10:30) + bottom-right (4:30), fading cleanly to 0% at top-right (1:30) & bottom-left (7:30).
            final float tlDark = dTL > 0f ? (float) Math.pow(dTL, 3.2) : 0f;
            final float brDark = dBR > 0f ? 0.82f * (float) Math.pow(dBR, 3.4) : 0f;
            final float topDarkA = Math.min(1f, tlDark + brDark);

            final float tlLight = dTL > 0f ? (float) Math.pow(dTL, 2.8) : 0f;
            final float brLight = dBR > 0f ? 0.84f * (float) Math.pow(dBR, 3.0) : 0f;
            final float topLightA = Math.min(1f, tlLight + brLight);

            // Subtle bottom-only micro-contact anchor
            final float botDarkA = sn > 0f ? (float) Math.pow(sn, 1.8) : 0f;
            final float botLightA = sn > 0f ? (float) Math.pow(sn, 1.7) : 0f;

            topDarkCols[i] = (((int) (255 * topDarkA + 0.5f)) << 24) | 0xB4B4B0;
            botDarkCols[i] = ((int) (255 * botDarkA + 0.5f)) << 24;
            topLightCols[i] = (((int) (255 * topLightA + 0.5f)) << 24) | 0xFFFFFF;
            botLightCols[i] = (((int) (255 * botLightA + 0.5f)) << 24) | 0x0F172A;
            pos[i] = i / (float) (n - 1);
        }
        sculptedTopDarkSweep = new SweepGradient(0, 0, topDarkCols, pos);
        sculptedBotDarkSweep = new SweepGradient(0, 0, botDarkCols, pos);
        sculptedTopLightSweep = new SweepGradient(0, 0, topLightCols, pos);
        sculptedBotLightSweep = new SweepGradient(0, 0, botLightCols, pos);
    }
}
