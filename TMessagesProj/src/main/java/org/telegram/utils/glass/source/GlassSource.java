package org.telegram.utils.glass.source;

import android.graphics.Canvas;

import androidx.annotation.NonNull;

public interface GlassSource {
    void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom);

    // Unfiltered capture when available. Ordinary sources keep their normal draw contract.
    default void drawReference(Canvas canvas, float left, float top, float right, float bottom) {
        draw(canvas, left, top, right, bottom);
    }

    default long getGenerationId() {
        return 0;
    }
}
