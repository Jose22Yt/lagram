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
    private float cachedTextWidth;
    private float cachedDensity = -1f;

    public void setCount(int count) {
        count = Math.max(0, count);
        if (this.count == count && cachedDensity == AndroidUtilities.density) return;
        this.count = count;
        text = count > 999 ? "999+" : (count > 0 ? Integer.toString(count) : "");
        cachedTextWidth = -1f;
        ensureMeasured();
    }

    private void ensureMeasured() {
        if (cachedDensity == AndroidUtilities.density && (count == 0 || cachedTextWidth > 0f)) {
            return;
        }
        cachedDensity = AndroidUtilities.density;
        paint.setTextSize(AndroidUtilities.dpf2(13));
        paint.setTypeface(AndroidUtilities.bold());
        cachedTextWidth = count > 0 ? paint.measureText(text) : 0f;
    }

    public int getExtraWidth() {
        if (count == 0) return 0;
        ensureMeasured();
        int pillW = Math.max(AndroidUtilities.dp(27), (int) Math.ceil(cachedTextWidth) + AndroidUtilities.dp(10));
        return Math.max(AndroidUtilities.dp(20), pillW - AndroidUtilities.dp(7));
    }

    public void draw(Canvas canvas, float centerY, boolean dark, float alpha) {
        if (count == 0 || alpha <= 0) return;
        ensureMeasured();
        float height = AndroidUtilities.dpf2(18);
        float pillW = Math.max(AndroidUtilities.dpf2(27), cachedTextWidth + AndroidUtilities.dpf2(10));
        float left = AndroidUtilities.dpf2(32);
        rect.set(left, centerY - height / 2f, left + pillW, centerY + height / 2f);
        paint.setColor(LagramGraphite.enabled() ? LagramGraphite.ink(dark) : (dark ? 0xFFFFFFFF : resolveLightBadgeColor()));
        paint.setAlpha((int) (255 * alpha));
        canvas.drawRoundRect(rect, height / 2f, height / 2f, paint);
        paint.setColor(LagramGraphite.enabled() ? LagramGraphite.surface(dark) : (dark ? 0xFF08080A : 0xFFFFFFFF));
        paint.setAlpha((int) (255 * alpha));
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(text, rect.centerX(), centerY - (paint.ascent() + paint.descent()) / 2f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private static int resolveLightBadgeColor() {
        try {
            if (org.telegram.ui.ActionBar.Theme.getCurrentTheme() != null) {
                int c = org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_chats_unreadCounter);
                if ((c & 0x00FFFFFF) != 0) {
                    return c | 0xFF000000;
                }
            }
        } catch (Throwable ignored) {
        }
        return 0xFF2481CC;
    }
}
