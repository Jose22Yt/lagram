package org.telegram.ui.Components.blur3.drawable;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LagramConfig;
import org.telegram.ui.ActionBar.Theme;

import java.util.WeakHashMap;

/** UI-thread palette shared by Pearl surfaces. Gesture coordinates never enter the color cache. */
public final class PearlAmbient {
    private static final PearlAmbient[] cache = new PearlAmbient[8];
    private static int next;
    private static float x = .28f, y = .10f;
    private static final WeakHashMap<View, Boolean> hosts = new WeakHashMap<>();

    public final int background, accent, onAccent, card, ink, light, top, bottom;
    final int selectedTop, selectedBottom;
    private static final int STEPS = 48;
    private final Shader[] surfaces = new Shader[STEPS + 1];
    private final Matrix surfaceMatrix = new Matrix();
    private int surfaceIntensity = -1;
    public final boolean dark;
    private final int tint;

    public static PearlAmbient resolve(Theme.ResourcesProvider provider, boolean night) {
        return resolve(provider, night, 0);
    }

    static PearlAmbient resolve(Theme.ResourcesProvider provider, boolean night, int hint) {
        int bg = night ? 0xff131419 : 0xfff5f3f0;
        int color = night ? 0xffbba5ff : 0xff6550a6;
        // Theme initializes its preferences eagerly. Pre-application previews use the fallback palette.
        if (provider != null || (ApplicationLoader.applicationContext != null && Theme.getCurrentTheme() != null)) {
            int themed = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
            // A local preview can explicitly request the opposite scheme.
            if (provider != null || Theme.isCurrentThemeDark() == night) bg = themed;
            int active = Theme.getColor(Theme.key_chats_actionBackground, provider);
            if (Color.alpha(active) < 128) active = Theme.getColor(Theme.key_featuredStickers_addButton, provider);
            if (Color.alpha(active) >= 128) color = active;
        }
        // Monet can style secondary controls, but the selected destination always
        // follows the Telegram theme supplied by the current screen.
        if (Color.alpha(hint) >= 24) bg = ColorUtils.compositeColors(hint, bg);
        return palette(bg, color, LagramConfig.pearlTint);
    }

    public static PearlAmbient palette(int bg, int color, int tint) {
        bg |= 0xff000000;
        color |= 0xff000000;
        for (PearlAmbient item : cache) {
            if (item != null && item.background == bg && item.accent == color && item.tint == tint) return item;
        }
        PearlAmbient item = new PearlAmbient(bg, color, tint);
        cache[next] = item;
        next = (next + 1) % cache.length;
        return item;
    }

    static void clearCache() {
        java.util.Arrays.fill(cache, null);
        next = 0;
    }

    private PearlAmbient(int bg, int color, int amount) {
        background = bg;
        accent = color;
        tint = amount;
        dark = ColorUtils.calculateLuminance(bg) < .179;
        ink = dark ? 0xFFF3F6FB : 0xFF111827;
        onAccent = ColorUtils.calculateLuminance(color) < .179 ? Color.WHITE : Color.BLACK;
        int base = contrast(color, onAccent, 4.9);
        selectedTop = contrast(
                ColorUtils.calculateLuminance(base) > 0.92
                        ? ColorUtils.blendARGB(base, Color.BLACK, .04f)
                        : ColorUtils.blendARGB(base, Color.WHITE, .04f),
                onAccent, 4.65);
        selectedBottom = contrast(ColorUtils.blendARGB(base, Color.BLACK, .12f), onAccent, 4.65);
        int ray = contrast(color, bg, dark ? 3.2 : 2.3);
        light = contrast(ray, ink, dark ? 3.4 : 4.2);
        // Subtle SDF body tint (0..0.50, default 0.26 = 26% matching PearlV4 SDF HTML).
        float fraction = Math.max(0f, Math.min(0.50f, amount * .01f));
        int cr = Color.red(color), cg = Color.green(color), cb = Color.blue(color);
        if (dark) {
            // Exact neutral PearlV4 night body L=82 -> 67 softly tinted at 0.45 * fraction.
            double tAmt = fraction;
            double bTop = 82.0 * 0.72, bBot = 67.0 * 0.76;
            top = Color.rgb(
                    clampByte((float) (bTop + ((bTop * 0.55 + cr * 0.45) - bTop) * tAmt)),
                    clampByte((float) (bTop + ((bTop * 0.55 + cg * 0.45) - bTop) * tAmt)),
                    clampByte((float) ((bTop + 1.0) + (((bTop + 1.0) * 0.55 + cb * 0.45) - (bTop + 1.0)) * tAmt)));
            bottom = Color.rgb(
                    clampByte((float) (bBot + ((bBot * 0.55 + cr * 0.45) - bBot) * tAmt)),
                    clampByte((float) (bBot + ((bBot * 0.55 + cg * 0.45) - bBot) * tAmt)),
                    clampByte((float) ((bBot + 1.0) + (((bBot + 1.0) * 0.55 + cb * 0.45) - (bBot + 1.0)) * tAmt)));
            int neutral = ColorUtils.blendARGB(bg, Color.WHITE, .04f);
            card = contrast(ColorUtils.blendARGB(neutral, color, fraction * .18f), ink, 5.8);
        } else {
            double tAmt = fraction * 0.65;
            double bTop = 248.0, bBot = 240.0;
            top = Color.rgb(
                    clampByte((float) ((bTop - 0.8) + ((255 * 0.72 + cr * 0.28) - (bTop - 0.8)) * tAmt)),
                    clampByte((float) (bTop + ((255 * 0.72 + cg * 0.28) - bTop) * tAmt)),
                    clampByte((float) ((bTop + 1.5) + ((255 * 0.72 + cb * 0.28) - (bTop + 1.5)) * tAmt)));
            bottom = Color.rgb(
                    clampByte((float) ((bBot - 0.8) + ((255 * 0.72 + cr * 0.28) - (bBot - 0.8)) * tAmt)),
                    clampByte((float) (bBot + ((255 * 0.72 + cg * 0.28) - bBot) * tAmt)),
                    clampByte((float) ((bBot + 1.5) + ((255 * 0.72 + cb * 0.28) - (bBot + 1.5)) * tAmt)));
            int neutral = ColorUtils.blendARGB(bg, Color.WHITE, .70f);
            card = contrast(ColorUtils.blendARGB(neutral, color, fraction * .14f), ink, 5.8);
        }
    }

    private static int clampByte(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }

    // Fallback shader matching the sculpted graphite/pearl SDF tone for non-bitmap callers.
    Shader surface(float progress, float left, float topY, float width, float height) {
        int intensity = LagramConfig.pearlIntensity;
        if (surfaceIntensity != intensity) {
            java.util.Arrays.fill(surfaces, null);
            surfaceIntensity = intensity;
        }
        int index = Math.round(Math.max(0f, Math.min(1f, progress)) * STEPS);
        Shader shader = surfaces[index];
        if (shader == null) {
            float t = (float) index / STEPS;
            int high = ColorUtils.blendARGB(top, ColorUtils.blendARGB(top, accent, dark ? .30f : .18f), t);
            int low = ColorUtils.blendARGB(bottom, ColorUtils.blendARGB(bottom, accent, dark ? .30f : .18f), t);
            int crest = ColorUtils.blendARGB(high, Color.WHITE, dark ? .20f : .10f);
            Shader base = new LinearGradient(0, 0, 0, 1,
                    new int[]{crest, high, low},
                    new float[]{0f, .14f, 1f}, Shader.TileMode.CLAMP);
            if (intensity > 0) {
                int specAlpha = Math.min(72, Math.round(intensity * (dark ? .72f : .50f)));
                int glow = ColorUtils.setAlphaComponent(Color.WHITE, specAlpha);
                Shader reflection = new RadialGradient(0f, 0f, 1.1f, glow, glow & 0xffffff, Shader.TileMode.CLAMP);
                shader = new android.graphics.ComposeShader(base, reflection, android.graphics.PorterDuff.Mode.SRC_OVER);
            } else {
                shader = base;
            }
            surfaces[index] = shader;
        }
        surfaceMatrix.setScale(width, height);
        surfaceMatrix.postTranslate(left + width * (.16f + x * .30f), topY);
        shader.setLocalMatrix(surfaceMatrix);
        return shader;
    }

    private Shader selection;
    private int selectionBody;

    private void prepareSelection() {
        if (selection != null) return;
        // Leave headroom for the matte and blurred scene below the translucent accent.
        selectionBody = contrast(accent, onAccent, onAccent == Color.BLACK ? 7.4 : 8.6);
        int high = ColorUtils.blendARGB(selectionBody, Color.WHITE, .08f);
        int shoulder = ColorUtils.blendARGB(selectionBody, Color.BLACK, .055f);
        int low = ColorUtils.blendARGB(selectionBody, Color.BLACK, .105f);
        int crest = ColorUtils.blendARGB(high, Color.WHITE, .50f);
        selection = new LinearGradient(0, 0, 0, 1,
                new int[]{crest, high, shoulder, selectionBody, low},
                new float[]{0, .075f, .15f, .52f, 1}, Shader.TileMode.CLAMP);
    }

    Shader selectionShader(float topY, float height) {
        prepareSelection();
        surfaceMatrix.setScale(1f, height);
        surfaceMatrix.postTranslate(0, topY);
        selection.setLocalMatrix(surfaceMatrix);
        return selection;
    }

    public int pillInk(float progress) {
        if (progress <= 0f) return ink;
        if (progress >= 1f) return onAccent;
        if (dark == (onAccent == Color.WHITE)) return onAccent;
        prepareSelection();
        int middle = ColorUtils.blendARGB(dark ? 0xff464647 : 0xffeeeeef, selectionBody, progress * .84f);
        return ColorUtils.calculateLuminance(middle) < .179 ? Color.WHITE : Color.BLACK;
    }

    public static int contrast(int color, int bg, double ratio) {
        bg |= 0xff000000;
        color |= 0xff000000;
        if (ColorUtils.calculateContrast(color, bg) >= ratio) return color;
        int end = ColorUtils.calculateLuminance(bg) < .179 ? Color.WHITE : Color.BLACK;
        float lo = 0, hi = 1;
        for (int i = 0; i < 9; i++) {
            float mid = (lo + hi) * .5f;
            if (ColorUtils.calculateContrast(ColorUtils.blendARGB(color, end, mid), bg) >= ratio) hi = mid;
            else lo = mid;
        }
        return ColorUtils.blendARGB(color, end, hi);
    }

    public static void observe(View view) {
        if (view != null && !hosts.containsKey(view)) hosts.put(view, Boolean.TRUE);
    }

    public static void track(View root, MotionEvent event) {
        int action = event.getActionMasked();
        if ((action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_MOVE)
                || LagramConfig.pearlIntensity == 0 || !LagramConfig.isPearlV4DefaultStyle()
                || root.getWidth() <= 0 || root.getHeight() <= 0
                || LagramMaterial3Expressive.getAnimationScale(root.getContext()) <= .01f) return;
        float nx = Math.max(0, Math.min(1, event.getX() / root.getWidth()));
        float ny = Math.max(0, Math.min(1, event.getY() / root.getHeight()));
        if (Math.abs(nx - x) + Math.abs(ny - y) < .012f) return;
        x = nx;
        y = ny;
        for (View view : hosts.keySet()) {
            if (view != null && view.isShown() && view.getRootView() == root) view.postInvalidateOnAnimation();
        }
    }

    /** One shader per surface. Dragging moves the matrix without regenerating a texture. */
    public static final class Glow {
        private final Matrix matrix = new Matrix();
        private final Paint paint = new Paint(Paint.DITHER_FLAG);
        private int lastColor;

        private void prepare(int color) {
            if (lastColor != color) {
                lastColor = color;
                paint.setShader(new RadialGradient(0, 0, 1, lastColor, lastColor & 0xffffff, Shader.TileMode.CLAMP));
            }
        }

        public void draw(Canvas canvas, float width, float height, PearlAmbient palette, int alpha) {
            draw(canvas, width, height, palette.background, alpha, palette.dark ? .002f : .0012f);
        }

        /** A subtle reflection of the surface tone. Never project the accent across the screen. */
        public void drawScreen(Canvas canvas, View host, Theme.ResourcesProvider provider, int alpha) {
            if (!LagramConfig.isPearlV4DefaultStyle()) return;
            observe(host);
            float w = host.getWidth(), h = host.getHeight();
            if (LagramConfig.pearlIntensity <= 0 || w <= 0 || h <= 0) return;
            PearlAmbient palette = resolve(provider, provider != null ? provider.isDark() : Theme.isCurrentThemeDark());
            prepare(palette.background);
            float intensity = LagramConfig.pearlIntensity * (palette.dark ? .0015f : .001f);
            for (int i = 0; i < 2; i++) {
                boolean topLeft = i == 0;
                float cx = w * (topLeft ? (.18f + x * .08f) : (.78f + x * .08f));
                float cy = h * (topLeft ? (.16f + y * .06f) : (.76f + y * .06f));
                float rx = w * (topLeft ? .78f : .82f);
                float ry = h * (topLeft ? .48f : .52f);
                matrix.setScale(rx, ry);
                matrix.postTranslate(cx, cy);
                paint.getShader().setLocalMatrix(matrix);
                float poolBias = topLeft ? .95f : .88f;
                paint.setAlpha(Math.min(255, Math.round(alpha * intensity * poolBias)));
                canvas.drawRect(0, 0, w, h, paint);
            }
        }

        void draw(Canvas canvas, float width, float height, int color, int alpha, float strength) {
            if (LagramConfig.pearlIntensity <= 0 || alpha <= 0 || width <= 0 || height <= 0) return;
            prepare(color);
            float radius = Math.max(width, height) * .95f;
            matrix.setScale(radius, radius);
            matrix.postTranslate(width * x, height * y);
            paint.getShader().setLocalMatrix(matrix);
            paint.setAlpha(Math.min(255, Math.round(alpha * LagramConfig.pearlIntensity * strength)));
            canvas.drawRect(0, 0, width, height, paint);
        }
    }
}
