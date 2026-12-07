package org.telegram.ui.lagram;

import android.graphics.RectF;

/** Layout of the classic profile actions, independent of the number of available actions. */
public final class LagramProfileLayout {
    private LagramProfileLayout() {}

    public static void actionCircle(RectF slot, RectF out, float density) {
        // Reserve the caption even during collapse; never turn a circle into an oval
        // or let it overlap the caption or its neighbouring action.
        float diameter = Math.max(0f, Math.min(48f * density,
                Math.min(slot.width() - 6f * density, slot.height() - 20f * density)));
        float left = slot.centerX() - diameter * .5f;
        out.set(left, slot.top, left + diameter, slot.top + diameter);
    }
}
