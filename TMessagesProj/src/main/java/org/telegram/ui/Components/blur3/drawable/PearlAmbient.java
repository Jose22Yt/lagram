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
        if (LagramConfig.m3eDynamicWallpaperColor && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                && ApplicationLoader.applicationContext != null) {
            try {
                int sys = androidx.core.content.ContextCompat.getColor(
                        ApplicationLoader.applicationContext, android.R.color.system_accent1_500);
                if ((sys & 0x00FFFFFF) != 0) color = sys | 0xFF000000;
            } catch (Throwable ignored) {}
        }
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
        ink = dark ? Color.WHITE : Color.BLACK;
        onAccent = ColorUtils.calculateLuminance(color) < .179 ? Color.WHITE : Color.BLACK;
        // Keep the active accent vibrant and faithful to the theme (zero muddy wash-out).
        int base = contrast(color, onAccent, 4.9);
        selectedTop = contrast(
                ColorUtils.calculateLuminance(base) > 0.92
                        ? ColorUtils.blendARGB(base, Color.BLACK, .04f)
                        : ColorUtils.blendARGB(base, Color.WHITE, .04f),
                onAccent, 4.65);
        selectedBottom = contrast(ColorUtils.blendARGB(base, Color.BLACK, .10f), onAccent, 4.65);
        int ray = contrast(color, bg, dark ? 3.2 : 2.3);
        light = contrast(ray, ink, dark ? 3.4 : 4.2);
        float fraction = Math.max(0, Math.min(100, amount)) * .01f;
        // Deep OLED-friendly card surface bathed gently in the theme accent (zero washed-out grey).
        int neutral = ColorUtils.blendARGB(bg, Color.WHITE, dark ? .040f : .62f);
        card = contrast(ColorUtils.blendARGB(neutral, light, fraction * (dark ? .34f : .22f)), ink, 5.8);
        int ambient = ColorUtils.blendARGB(bg, light, fraction * (dark ? .62f : .42f));
        // Clean tonal neutral clearly separated from cards even at low tint (20%), fused with ambient accent.
        top = tone(dark ? 0xff2c2f34 : 0xfff3f4f7, ambient, fraction);
        bottom = tone(dark ? 0xff24262b : 0xffeceef2, ambient, fraction);
    }

    // One smooth gradient + wide soft ambient wash (no harsh white plastic bevel stripe or jumping dot).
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
            int high = ColorUtils.blendARGB(top, selectedTop, t);
            int low = ColorUtils.blendARGB(bottom, selectedBottom, t);
            int text = pillInk(t);
            // Soft optical crown (still far below the old harsh white ridge).
            int crest = ColorUtils.blendARGB(high, Color.WHITE, t > 0.5f ? .08f : .05f);
            int shoulder = ColorUtils.blendARGB(high, low, .34f);
            int ray = ColorUtils.blendARGB(light, accent, t * .60f);
            if (index == 0 || index == STEPS) {
                crest = contrast(crest, text, 4.65);
                ray = contrast(ray, text, 4.8);
            }
            Shader base = new LinearGradient(0, 0, 0, 1,
                    new int[]{crest, high, shoulder, low},
                    new float[]{0f, .05f, .15f, 1f}, Shader.TileMode.CLAMP);
            if (intensity > 0) {
                int glow = ColorUtils.setAlphaComponent(ray, Math.round(intensity * (dark ? .34f : .20f)));
                Shader reflection = new RadialGradient(0, 0f, 1.45f, glow, glow & 0xffffff, Shader.TileMode.CLAMP);
                shader = new android.graphics.ComposeShader(base, reflection, android.graphics.PorterDuff.Mode.SRC_OVER);
            } else {
                shader = base;
            }
            surfaces[index] = shader;
        }
        surfaceMatrix.setScale(width, height);
        surfaceMatrix.postTranslate(left + width * (.25f + x * .50f), topY);
        shader.setLocalMatrix(surfaceMatrix);
        return shader;
    }

    public int pillInk(float progress) {
        if (progress <= 0 || ink == onAccent) return ink;
        if (progress >= 1) return onAccent;
        int middle = ColorUtils.blendARGB(ColorUtils.blendARGB(top, bottom, .5f),
                ColorUtils.blendARGB(selectedTop, selectedBottom, .5f), progress);
        return ColorUtils.calculateLuminance(middle) < .179 ? Color.WHITE : Color.BLACK;
    }

    private int tone(int pearl, int ambient, float fraction) {
        int base = ColorUtils.blendARGB(pearl, ambient, .52f);
        return contrast(ColorUtils.blendARGB(base, light, fraction * (dark ? .44f : .26f)), ink, 6.0);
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
            draw(canvas, width, height, palette.light, alpha, palette.dark ? .0036f : .0022f);
        }

        /** Atmospheric top and bottom ambient accent pools matching the expressive reference design. */
        public void drawScreen(Canvas canvas, View host, Theme.ResourcesProvider provider, int alpha) {
            if (!LagramConfig.isPearlV4DefaultStyle()) return;
            observe(host);
            float w = host.getWidth(), h = host.getHeight();
            if (LagramConfig.pearlIntensity <= 0 || w <= 0 || h <= 0) return;
            PearlAmbient palette = resolve(provider, provider != null ? provider.isDark() : Theme.isCurrentThemeDark());
            prepare(palette.light);
            float intensity = LagramConfig.pearlIntensity * (palette.dark ? .0048f : .0028f);
            for (int i = 0; i < 2; i++) {
                boolean topEdge = i == 0;
                float reach = Math.min(w * .94f, h * .46f);
                matrix.setScale(w * 1.04f, reach);
                matrix.postTranslate(w * (.22f + x * .56f), topEdge ? 0 : h);
                paint.getShader().setLocalMatrix(matrix);
                paint.setAlpha(Math.min(255, Math.round(alpha * intensity * (.66f + .34f * (topEdge ? 1 - y : y)))));
                canvas.drawRect(0, topEdge ? 0 : h - reach, w, topEdge ? reach : h, paint);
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
