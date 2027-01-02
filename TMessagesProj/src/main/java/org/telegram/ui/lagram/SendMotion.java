package org.telegram.ui.lagram;

/** Normalized coordinates, independent of refresh rate and system animator scales. */
public final class SendMotion {
    public static final int AUTO = 0, PLANE = 1, WAVE = 2, TRAIL = 3, ORIGINAL = 4, OFF = 5;
    // Keep the persisted 0..5 choices from build 7496.
    static final int GLIDER = 6, PULSE = 7, CASCADE = 8, SONAR = 9, ZIP = 10,
            LETTER = 11, COMET = 12, MAGNET = 13, PORTAL = 14, BALLOON = 15,
            AURORA = 16, LOOP = 17, DISC = 18, KEYS = 19, STARS = 20;
    static final int ALL = ((1 << (STARS + 1)) - 1) & ~((1 << OFF) | (1 << ORIGINAL) | 1);
    private static final int[] MS = {0,420,380,300,320,0,540,390,520,470,440,560,490,410,510,570,520,640,430,460,580};
    private int next = PLANE;

    static int sanitize(int mask) {
        return (mask & ALL) == 0 ? ALL : mask & ALL;
    }

    public int take(int choice) {
        return take(choice, ALL);
    }

    public int take(int choice, int mask) {
        if (choice != AUTO) return choice;
        mask = sanitize(mask);
        int available = mask & (-1 << next);
        int result = Integer.numberOfTrailingZeros(available == 0 ? mask : available);
        next = result == STARS ? PLANE : result + 1;
        return result;
    }

    public static int duration(int style) {
        return MS[style];
    }

    static float ease(float t, float a, float b) {
        float v = Math.max(0f, Math.min(1f, (t - a) / (b - a)));
        return v * v * (3 - 2 * v);
    }

    // Match the incoming slope, then coast to zero velocity at the handoff.
    // Keep the original clock and the timing of the launch and mid-flight.
    static float landing(float p) {
        if (p <= .84f || p >= 1) return p;
        float u = (p - .84f) / .16f;
        return p + (1 - p) * u * u;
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

    // Stagger only the vertical motion. Horizontal delays reverse short words
    // when the distance to the outgoing bubble exceeds the width of a glyph.
    static float waveLift(float p, int i, int count) {
        float phase = letter(p, i, count);
        if (phase <= 0 || phase >= 1) return 0;
        return (float) Math.sin(Math.PI * phase);
    }

    static float trailTime(float p, int index) {
        return Math.max(0, p - (index + 1) * .022f);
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
