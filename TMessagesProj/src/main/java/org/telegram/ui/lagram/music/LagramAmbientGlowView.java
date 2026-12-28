package org.telegram.ui.lagram.music;

import org.telegram.ui.Components.blur3.drawable.PearlAmbient;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LagramThermalController;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fondo ambiental dinámico nativo de Lagram Music:
 * - Extrae 4 focos cromáticos en un hilo daemon dedicado reutilizando búferes (cero GC).
 * - Respeta `LagramConfig.isMusicAmbientLightEnabled()` y `LagramThermalController.isHot()`.
 * - Anima a ritmo suave (~24 fps cuando está activo) y se detiene al salir de ventana.
 */
public final class LagramAmbientGlowView extends View {

    private static final int GRID = 64;
    private static final long FRAME_INTERVAL_MS = 42L;

    private static final ExecutorService GLOW_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "LagramAmbientGlow");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    // Búferes reutilizados exclusivamente dentro del hilo único GLOW_EXEC
    private static final int[] PIXEL_BUF = new int[GRID * GRID];

    private final Paint basePaint = new Paint(Paint.DITHER_FLAG);
    private final Paint[] orbPaints = new Paint[4];
    private final Matrix[] orbMatrices = new Matrix[4];
    private final int[] targetColors = new int[]{0xFF334155, 0xFF1E293B, 0xFF0F172A, 0xFF1E1B4B};
    private final int[] currentColors = new int[]{0xFF334155, 0xFF1E293B, 0xFF0F172A, 0xFF1E1B4B};

    private final AtomicInteger extractGen = new AtomicInteger(0);
    private int lastBitmapIdentity = 0;
    private int lastBitmapGenId = -1;

    private boolean dark = true;
    private boolean playing = false;
    private boolean attached = false;
    private final float[][] anchors = new float[4][2];
    private float phase = 0f;
    private long lastTickMs = 0L;

    private static boolean isAmbientActive() {
        if (!LagramConfig.isMusicAmbientLightEnabled()) {
            return false;
        }
        return currentSurfaceStyle() != 2 || LagramConfig.pearlIntensity > 0;
    }

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!attached || !isShown()) return;
            if (!isAmbientActive() || LagramThermalController.isHot()) {
                return;
            }
            long now = SystemClock.uptimeMillis();
            float dt = lastTickMs == 0 ? 0.04f : Math.min(0.1f, (now - lastTickMs) / 1000f);
            lastTickMs = now;
            boolean motion = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive
                    .getAnimationScale(getContext()) > .01f;
            if (motion) phase += dt * (playing ? 0.42f : 0.14f);

            boolean colorChanged = false;
            for (int i = 0; i < 4; i++) {
                int cur = currentColors[i];
                int tgt = targetColors[i];
                if (cur != tgt) {
                    int dr = Math.abs(((cur >> 16) & 0xFF) - ((tgt >> 16) & 0xFF));
                    int dg = Math.abs(((cur >> 8) & 0xFF) - ((tgt >> 8) & 0xFF));
                    int db = Math.abs((cur & 0xFF) - (tgt & 0xFF));
                    int da = Math.abs(((cur >>> 24) & 0xFF) - ((tgt >>> 24) & 0xFF));
                    if (!motion || (dr <= 2 && dg <= 2 && db <= 2 && da <= 2)) {
                        currentColors[i] = tgt;
                    } else {
                        currentColors[i] = ColorUtils.blendARGB(cur, tgt, 0.14f);
                    }
                    colorChanged = true;
                }
            }
            if (colorChanged) {
                rebuildOrbShaders();
            }
            invalidate();
            if (motion && (playing || colorChanged)) {
                postDelayed(this, FRAME_INTERVAL_MS);
            }
        }
    };

    public LagramAmbientGlowView(Context context) {
        super(context);
        for (int i = 0; i < 4; i++) {
            orbPaints[i] = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            orbMatrices[i] = new Matrix();
        }
        rebuildOrbShaders();
    }

    public void setDark(boolean dark) {
        if (this.dark == dark) return;
        this.dark = dark;
        rebuildBaseShader();
        rebuildOrbShaders();
        invalidate();
    }

    public void setPlaying(boolean playing) {
        if (this.playing == playing) return;
        this.playing = playing;
        scheduleTickIfNeeded();
    }

    public void setFallbackAccent(int accent) {
        rebuildBaseShader();
        targetColors[0] = accent;
        targetColors[1] = ColorUtils.blendARGB(accent, dark ? 0xFF1E293B : 0xFFE2E8F0, 0.45f);
        targetColors[2] = ColorUtils.blendARGB(accent, dark ? 0xFF0F172A : 0xFFF1F5F9, 0.65f);
        targetColors[3] = ColorUtils.blendARGB(accent, dark ? 0xFF312E81 : 0xFFCBD5E1, 0.50f);
        final boolean animate = attached && isShown()
                && isAmbientActive() && !LagramThermalController.isHot()
                && org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive
                        .getAnimationScale(getContext()) > .01f;
        if (!animate) {
            System.arraycopy(targetColors, 0, currentColors, 0, 4);
            rebuildOrbShaders();
        }
        scheduleTickIfNeeded();
        invalidate();
    }

    public void updateFromBitmap(Bitmap source) {
        if (source == null || source.isRecycled()) return;
        int identity = System.identityHashCode(source);
        int genId = source.getGenerationId();
        if (identity == lastBitmapIdentity && genId == lastBitmapGenId) {
            return;
        }
        lastBitmapIdentity = identity;
        lastBitmapGenId = genId;

        final Bitmap sample = createSmallSoftwareCopy(source);
        if (sample == null) return;
        final int gen = extractGen.incrementAndGet();

        GLOW_EXEC.execute(() -> {
            int[] extracted = new int[4];
            try {
                sample.getPixels(PIXEL_BUF, 0, GRID, 0, 0, GRID, GRID);
                extracted[0] = sampleQuadrant(0, 0, GRID / 2, GRID / 2);
                extracted[1] = sampleQuadrant(GRID / 2, 0, GRID, GRID / 2);
                extracted[2] = sampleQuadrant(0, GRID / 2, GRID / 2, GRID);
                extracted[3] = sampleQuadrant(GRID / 2, GRID / 2, GRID, GRID);
            } catch (Throwable ignored) {
                return;
            } finally {
                if (!sample.isRecycled()) sample.recycle();
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (extractGen.get() != gen) return;
                System.arraycopy(extracted, 0, targetColors, 0, 4);
                scheduleTickIfNeeded();
                invalidate();
            });
        });
    }

    public void refreshAmbientSetting() {
        scheduleTickIfNeeded();
        invalidate();
    }

    private static Bitmap createSmallSoftwareCopy(Bitmap source) {
        try {
            Bitmap readable = source;
            boolean recycleReadable = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.getConfig() == Bitmap.Config.HARDWARE) {
                readable = source.copy(Bitmap.Config.ARGB_8888, false);
                recycleReadable = true;
            }
            if (readable == null || readable.isRecycled()) return null;
            Bitmap small = Bitmap.createBitmap(GRID, GRID, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            c.drawBitmap(readable, null, new android.graphics.Rect(0, 0, GRID, GRID), null);
            if (recycleReadable && !readable.isRecycled()) readable.recycle();
            return small;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int sampleQuadrant(int x0, int y0, int x1, int y1) {
        double r = 0, g = 0, b = 0, wSum = 0;
        float[] hsl = new float[3];
        for (int y = y0; y < y1; y++) {
            int row = y * GRID;
            for (int x = x0; x < x1; x++) {
                int p = PIXEL_BUF[row + x];
                ColorUtils.colorToHSL(p, hsl);
                float weight = 0.35f + hsl[1] * 1.4f;
                r += Color.red(p) * weight;
                g += Color.green(p) * weight;
                b += Color.blue(p) * weight;
                wSum += weight;
            }
        }
        if (wSum <= 0) return 0xFF334155;
        return Color.rgb(
                Math.min(255, Math.max(0, (int) (r / wSum))),
                Math.min(255, Math.max(0, (int) (g / wSum))),
                Math.min(255, Math.max(0, (int) (b / wSum)))
        );
    }

    private static int currentSurfaceStyle() {
        if (LagramConfig.isPearlV4DefaultStyle()) return 2;
        if (LagramConfig.isMaterialExpressiveEnabled()) return 1;
        return 0;
    }

    private void rebuildBaseShader() {
        int h = Math.max(1, getHeight());
        int top = dark ? 0xFF0C0F16 : 0xFFF5F7FB;
        int bottom = dark ? 0xFF07090D : 0xFFEAEFF6;
        final int style = currentSurfaceStyle();
        if (style == 2) {
            PearlAmbient colors = PearlAmbient.resolve(null, dark);
            top = colors.card;
            bottom = colors.background;
        } else if (style == 1) {
            org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            top = m3.surfaceContainer(dark);
            bottom = m3.surface(dark);
        }
        basePaint.setShader(new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP));
    }

    private int lastTuning = -1, lastAccent, lastSurfaceStyle = -1;

    private int resolveStyleAccent(int style) {
        if (style == 1) {
            return org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.m3Accent(dark);
        }
        if (style == 2) {
            return org.telegram.ui.Components.blur3.drawable.PearlV4.ambientAccent(dark);
        }
        return 0;
    }

    private void rebuildOrbShaders() {
        final int style = currentSurfaceStyle();
        lastSurfaceStyle = style;
        lastTuning = LagramConfig.liquidGlassTuningVersion;
        lastAccent = resolveStyleAccent(style);
        final int alpha;
        if (style == 2) {
            alpha = Math.min(220, Math.round((dark ? 1.77f : 1.35f) * LagramConfig.pearlIntensity));
        } else if (style == 1) {
            alpha = dark ? 132 : 104;
        } else {
            alpha = dark ? 115 : 88;
        }
        final PearlAmbient pearlPalette = style == 2 ? PearlAmbient.resolve(null, dark) : null;
        for (int i = 0; i < 4; i++) {
            int baseColor = currentColors[i];
            if (style == 2) {
                baseColor = ColorUtils.blendARGB(baseColor, lastAccent,
                        LagramConfig.pearlTint * (i == 0 || i == 3 ? .008f : .004f));
                baseColor = PearlAmbient.contrast(baseColor, pearlPalette.ink, 4.5);
            } else if (style == 1) {
                baseColor = ColorUtils.blendARGB(baseColor, lastAccent, i == 0 || i == 3 ? 0.30f : 0.16f);
            }
            int c0 = ColorUtils.setAlphaComponent(baseColor, alpha);
            int c1 = ColorUtils.setAlphaComponent(baseColor, alpha / 3);
            orbPaints[i].setShader(new RadialGradient(
                    0f, 0f, 1f,
                    new int[]{c0, c1, Color.TRANSPARENT},
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP
            ));
        }
    }

    private void scheduleTickIfNeeded() {
        removeCallbacks(tickRunnable);
        if (attached && isShown()
                && isAmbientActive()
                && !LagramThermalController.isHot()) {
            lastTickMs = SystemClock.uptimeMillis();
            post(tickRunnable);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildBaseShader();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        scheduleTickIfNeeded();
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        removeCallbacks(tickRunnable);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && isShown()) {
            scheduleTickIfNeeded();
        } else if (visibility != VISIBLE) {
            removeCallbacks(tickRunnable);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        final int style = currentSurfaceStyle();
        final int accentNow = resolveStyleAccent(style);
        if (lastSurfaceStyle != style || lastTuning != LagramConfig.liquidGlassTuningVersion || lastAccent != accentNow) {
            rebuildBaseShader();
            rebuildOrbShaders();
        }
        canvas.drawRect(0, 0, w, h, basePaint);

        if (!isAmbientActive()) {
            return;
        }
        float radius = Math.max(w, h) * 0.62f;
        anchors[0][0] = 0.24f + (float) Math.sin(phase) * 0.14f;
        anchors[0][1] = 0.22f + (float) Math.cos(phase * 0.8f) * 0.10f;
        anchors[1][0] = 0.78f + (float) Math.cos(phase * 0.9f) * 0.14f;
        anchors[1][1] = 0.28f + (float) Math.sin(phase * 0.7f) * 0.12f;
        anchors[2][0] = 0.28f + (float) Math.cos(phase * 0.65f) * 0.16f;
        anchors[2][1] = 0.74f + (float) Math.sin(phase * 0.85f) * 0.10f;
        anchors[3][0] = 0.74f + (float) Math.sin(phase * 0.75f) * 0.14f;
        anchors[3][1] = 0.78f + (float) Math.cos(phase * 0.6f) * 0.12f;

        for (int i = 0; i < 4; i++) {
            float cx = w * anchors[i][0];
            float cy = h * anchors[i][1];
            orbMatrices[i].reset();
            orbMatrices[i].setScale(radius, radius);
            orbMatrices[i].postTranslate(cx, cy);
            Shader s = orbPaints[i].getShader();
            if (s != null) {
                s.setLocalMatrix(orbMatrices[i]);
            }
            canvas.drawCircle(cx, cy, radius, orbPaints[i]);
        }
    }
}
