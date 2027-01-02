package org.telegram.ui.lagram;

/** Normalized coordinates, independent of refresh rate and system animator scales. */
public final class SendMotion {
    public static final int AUTO = 0, PLANE = 1, WAVE = 2, TRAIL = 3, ORIGINAL = 4, OFF = 5;
    private static final int[] MS = {0, 420, 380, 300, 320, 0};
    private int next = PLANE;

    public int take(int choice) {
        if (choice != AUTO) return choice;
        int result = next;
        next = next == TRAIL ? PLANE : next + 1;
        return result;
    }

    public static int duration(int style) {
        return MS[style];
    }

    static float ease(float t, float a, float b) {
        float v = Math.max(0f, Math.min(1f, (t - a) / (b - a)));
        return v * v * (3 - 2 * v);
    }

    static float x(int style, float p) {
        return style == TRAIL ? 1 - (1 - p*p) * (1 - ease(p,.64f,1)) : ease(p,0,1);
    }

    static float y(int style, float p) {
        return style == TRAIL ? 1 - (1-p)*(1-p) : ease(p,0,1);
    }

    static float letter(float p, int i, int count) {
        float delay = .36f * i / Math.max(1, count - 1);
        return ease(p, delay, .64f + delay);
    }

    static float jet(float p) {
        return ease(p,.08f,.32f) * (1 - ease(p,.68f,.92f));
    }

    static float body(int style, float p) {
        if (style == PLANE) return ease(p,.65f,.95f);
        if (style == WAVE) return ease(p,.55f,.95f);
        return ease(p,.08f,.55f);
    }
}
