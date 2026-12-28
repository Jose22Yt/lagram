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
    private LinearGradient idleGradient, selectedGradient;
    public final boolean dark;
    private final int tint;

    public static PearlAmbient resolve(Theme.ResourcesProvider provider, boolean night) {
        return resolve(provider, night, 0);
    }

    static PearlAmbient resolve(Theme.ResourcesProvider provider, boolean night, int hint) {
        int bg = night ? 0xff131419 : 0xfff5f3f0;
        int color = night ? 0xffbba5ff : 0xff6550a6;
        if (provider != null || Theme.getCurrentTheme() != null) {
            int themed = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
            // A local preview can explicitly request the opposite scheme.
            if (provider != null || Theme.isCurrentThemeDark() == night) bg = themed;
            int active = Theme.getColor(Theme.key_chats_actionBackground, provider);
            if (Color.alpha(active) < 128) active = Theme.getColor(Theme.key_featuredStickers_addButton, provider);
            if (Color.alpha(active) >= 128) color = active;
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

    private PearlAmbient(int bg, int color, int amount) {
        background = bg;
        accent = color;
        tint = amount;
        dark = ColorUtils.calculateLuminance(bg) < .179;
        ink = dark ? Color.WHITE : Color.BLACK;
        onAccent = ColorUtils.calculateLuminance(color) < .179 ? Color.WHITE : Color.BLACK;
        // Preserve hue even near the black/white text crossover. Keep a visible
        // falloff at both extremes, including pure black and pure white accents.
        int base = contrast(color, onAccent, 6.5);
        selectedTop = contrast(ColorUtils.blendARGB(base, Color.WHITE, .23f), onAccent, 5.1);
        selectedBottom = contrast(ColorUtils.blendARGB(base, Color.BLACK, .17f), onAccent, 5.1);
        int ray = contrast(color, bg, dark ? 3.3 : 2.4);
        light = contrast(ray, ink, dark ? 3.5 : 4.3);
        float fraction = Math.max(0, Math.min(100, amount)) * .01f;
        int neutral = ColorUtils.blendARGB(bg, Color.WHITE, dark ? .066f : .56f);
        card = contrast(ColorUtils.blendARGB(neutral, light, fraction * (dark ? .24f : .16f)), ink, 5.8);
        int ambient = ColorUtils.blendARGB(bg, light, fraction * .42f);
        // Endpoints of the original Pearl vertical falloff, without edge highlights.
        top = tone(dark ? 0xff525253 : 0xfff7f8fa, ambient, fraction);
        bottom = tone(dark ? 0xff434344 : 0xffeff0f2, ambient, fraction);
    }

    LinearGradient pillGradient(boolean selected) {
        if (selected) {
            if (selectedGradient == null) selectedGradient = new LinearGradient(0, 0, 0, 1,
                    selectedTop, selectedBottom, Shader.TileMode.CLAMP);
            return selectedGradient;
        }
        if (idleGradient == null) idleGradient = new LinearGradient(0, 0, 0, 1, top, bottom, Shader.TileMode.CLAMP);
        return idleGradient;
    }

    public int pillInk(float progress) {
        if (progress <= 0 || ink == onAccent) return ink;
        if (progress >= 1) return onAccent;
        int middle = ColorUtils.blendARGB(ColorUtils.blendARGB(top, bottom, .5f),
                ColorUtils.blendARGB(selectedTop, selectedBottom, .5f), progress);
        return ColorUtils.calculateLuminance(middle) < .179 ? Color.WHITE : Color.BLACK;
    }

    private int tone(int pearl, int ambient, float fraction) {
        int base = ColorUtils.blendARGB(pearl, ambient, .43f);
        return contrast(ColorUtils.blendARGB(base, light, fraction * (dark ? .33f : .28f)), ink, 6.0);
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
            draw(canvas, width, height, palette.light, alpha, palette.dark ? .00297f : .00189f);
        }

        /** Separate top and bottom pools keep the list centre quiet while the finger travels. */
        public void drawScreen(Canvas canvas, View host, Theme.ResourcesProvider provider, int alpha) {
            if (!LagramConfig.isPearlV4DefaultStyle()) return;
            observe(host);
            float w = host.getWidth(), h = host.getHeight();
            if (LagramConfig.pearlIntensity <= 0 || w <= 0 || h <= 0) return;
            PearlAmbient palette = resolve(provider, provider != null ? provider.isDark() : Theme.isCurrentThemeDark());
            prepare(palette.light);
            float intensity = LagramConfig.pearlIntensity * (palette.dark ? .0033f : .0021f);
            for (int i = 0; i < 2; i++) {
                boolean topEdge = i == 0;
                float reach = Math.min(w * .8f, h * .41f);
                matrix.setScale(w * .94f, reach);
                matrix.postTranslate(w * (.18f + x * .64f), topEdge ? 0 : h);
                paint.getShader().setLocalMatrix(matrix);
                paint.setAlpha(Math.round(alpha * intensity * (.60f + .40f * (topEdge ? 1 - y : y))));
                canvas.drawRect(0, topEdge ? 0 : h - reach, w, topEdge ? reach : h, paint);
            }
        }

        void draw(Canvas canvas, float width, float height, int color, int alpha, float strength) {
            if (LagramConfig.pearlIntensity <= 0 || alpha <= 0 || width <= 0 || height <= 0) return;
            prepare(color);
            float radius = Math.max(width, height) * .85f;
            matrix.setScale(radius, radius);
            matrix.postTranslate(width * x, height * y);
            paint.getShader().setLocalMatrix(matrix);
            paint.setAlpha(Math.round(alpha * LagramConfig.pearlIntensity * strength));
            canvas.drawRect(0, 0, width, height, paint);
        }
    }
}
