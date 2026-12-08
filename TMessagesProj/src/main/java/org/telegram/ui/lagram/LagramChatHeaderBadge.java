package org.telegram.ui.lagram;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import org.telegram.messenger.AndroidUtilities;

/** Neutral unread-chat badge; independent of accent colors and Telegram blur settings. */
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
        return AndroidUtilities.dp(4) + Math.max(AndroidUtilities.dp(22), (int) Math.ceil(paint.measureText(text)) + AndroidUtilities.dp(12));
    }
    public void draw(Canvas canvas, float centerY, boolean dark, float alpha) {
        if (count == 0 || alpha <= 0) return;
        float height = AndroidUtilities.dpf2(22), left = AndroidUtilities.dpf2(39);
        rect.set(left, centerY - height / 2, left + getExtraWidth() - AndroidUtilities.dp(4), centerY + height / 2);
        paint.setColor(dark ? 0xffffffff : 0xff202020);
        paint.setAlpha((int) (255 * alpha));
        canvas.drawRoundRect(rect, height / 2, height / 2, paint);
        paint.setColor(dark ? 0xff202020 : 0xffffffff);
        paint.setAlpha((int) (255 * alpha));
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(text, rect.centerX(), centerY - (paint.ascent() + paint.descent()) / 2, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }
}
