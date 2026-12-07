package org.telegram.ui.ActionBar;

import android.graphics.Matrix;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Android Path port of Telegram-iOS ChatMessageBubbleImages.swift (pinned in docs/native-bubbles.md).
 * Uses the original quadratic lower tail and subtractive upper ellipse, mirrored for incoming.
 * Scratch paths are reused; call only when the drawable's geometry changes.
 */
public final class LagramBubbleGeometry {
    private final Path tail = new Path();
    private final Path cutout = new Path();
    private final RectF rect = new RectF();
    private final Matrix mirror = new Matrix();
    private final float[] corners = new float[8];

    public void build(Path result, float left, float top, float right, float bottom,
                      float radius, float nearRadius, float density, boolean outgoing,
                      boolean mergedTop, boolean mergedBottom, boolean hasTail, boolean buttonsBottom) {
        build(result, left, top, right, bottom, radius, nearRadius, density, outgoing,
                mergedTop, mergedBottom, hasTail, buttonsBottom, true);
    }

    public void build(Path result, float left, float top, float right, float bottom,
                      float radius, float nearRadius, float density, boolean outgoing,
                      boolean mergedTop, boolean mergedBottom, boolean hasTail, boolean buttonsBottom,
                      boolean showTail) {
        result.rewind();
        if (right <= left || bottom <= top || density <= 0) return;
        // Work in outgoing coordinates; the final mirror preserves all four neighbor cases.
        float tailWidth = hasTail ? Math.min(6f * density, (right - left) / 4f) : 0f;
        float bodyRight = right - tailWidth;
        float limit = Math.max(0, Math.min(bodyRight - left, bottom - top) / 2f);
        float far = Math.max(0, Math.min(radius, limit));
        float near = Math.max(0, Math.min(nearRadius, far));
        corners[0] = corners[1] = far;
        corners[2] = corners[3] = mergedTop ? near : far;
        corners[4] = corners[5] = mergedBottom || buttonsBottom ? near : far;
        corners[6] = corners[7] = buttonsBottom ? near : far;
        rect.set(left, top, bodyRight, bottom);
        result.addRoundRect(rect, corners, Path.Direction.CW);

        if (hasTail && showTail && !mergedBottom && !buttonsBottom) {
            tail.rewind();
            if (radius >= 14f * density) {
                tail.moveTo(bodyRight - 9f * density, bottom - 8.5f * density);
                tail.quadTo(bodyRight - 9f * density, bottom,
                        bodyRight + 4.5f * density, bottom);
                tail.quadTo(bodyRight + 18f * density, bottom,
                        bodyRight + 18f * density, bottom - 8.5f * density);
                tail.close();
            } else {
                tail.addRect(bodyRight - 11f * density, bottom - 8.5f * density,
                        bodyRight + 18f * density, bottom, Path.Direction.CW);
            }
            result.op(tail, Path.Op.UNION);
            // Upstream fills these separately. Combining opposite windings in one path
            // cancels their overlap and leaves a notch in the tail at fractional densities.
            tail.rewind();
            tail.addRect(bodyRight - 16.5f * density, bottom - 17f * density,
                    bodyRight, bottom - 8f * density, Path.Direction.CW);
            result.op(tail, Path.Op.UNION);
            cutout.rewind();
            rect.set(bodyRight, bottom - 19f * density,
                    bodyRight + 23f * density, bottom + 2f * density);
            cutout.addOval(rect, Path.Direction.CW);
            result.op(cutout, Path.Op.DIFFERENCE);
            // The original 39x33 source canvas clips the tail to a six-point column.
            cutout.rewind();
            cutout.addRect(left, top, right, bottom, Path.Direction.CW);
            result.op(cutout, Path.Op.INTERSECT);
        }
        if (!outgoing) {
            mirror.setScale(-1f, 1f, (left + right) / 2f, 0f);
            result.transform(mirror);
        }
    }
    /** A centered stroke must not escape into the gap between adjacent bubbles. */
    public static void drawInnerStroke(Canvas canvas, Path outline, Paint paint) {
        int save = canvas.save();
        try {
            canvas.clipPath(outline);
            canvas.drawPath(outline, paint);
        } finally {
            canvas.restoreToCount(save);
        }
    }

}
