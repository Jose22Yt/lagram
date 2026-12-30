package org.telegram.ui.Components.blur3.drawable;

final class LagramRenderScale {
    private LagramRenderScale() {}

    static int choose(int width, int height, int thermalLimit) {
        int shortest = Math.min(width, height);
        if (shortest >= 96 && thermalLimit >= 8) return 8;
        if (shortest >= 72 && thermalLimit >= 6) return 6;
        if (shortest >= 48 && thermalLimit >= 4) return 4;
        return 1;
    }
}
