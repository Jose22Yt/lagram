package org.telegram.ui.lagram;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import org.telegram.messenger.AndroidUtilities;

/** Exact Glass Lab V33 unread-chat pill badge (18dp height, 27dp min-width, #040404 light / #FFFFFF dark). */
public final class LagramChatHeaderBadge {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private String text = "";
    private int count;

    public void setCount(int count) {
        count = Math.max(0, count);
        if (this.count == count) return;
        this.count = count;
        text = count > 999 ? "999+" : Integer.toString(count);
    }

    public int getExtraWidth() {
        if (count == 0) return 0;
        paint.setTextSize(AndroidUtilities.dpf2(13));
        paint.setTypeface(AndroidUtilities.bold());
        int pillW = Math.max(AndroidUtilities.dp(27), (int) Math.ceil(paint.measureText(text)) + AndroidUtilities.dp(10));
        return Math.max(AndroidUtilities.dp(24), pillW - AndroidUtilities.dp(3));
    }

    public void draw(Canvas canvas, float centerY, boolean dark, float alpha) {
        if (count == 0 || alpha <= 0) return;
        paint.setTextSize(AndroidUtilities.dpf2(13));
        paint.setTypeface(AndroidUtilities.bold());
        float height = AndroidUtilities.dpf2(18);
        float pillW = Math.max(AndroidUtilities.dpf2(27), paint.measureText(text) + AndroidUtilities.dpf2(10));
        float left = AndroidUtilities.dpf2(37);
        rect.set(left, centerY - height / 2f, left + pillW, centerY + height / 2f);
        paint.setColor(dark ? 0xFFFFFFFF : 0xFF040404);
        paint.setAlpha((int) (255 * alpha));
        canvas.drawRoundRect(rect, height / 2f, height / 2f, paint);
        paint.setColor(dark ? 0xFF08080A : 0xFFFFFFFF);
        paint.setAlpha((int) (255 * alpha));
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(text, rect.centerX(), centerY - (paint.ascent() + paint.descent()) / 2f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }
}
