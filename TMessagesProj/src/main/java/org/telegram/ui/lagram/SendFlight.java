package org.telegram.ui.lagram;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.TextPaint;
import android.view.View;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.MessageDrawable;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.ui.lagram.SendMotion.*;

/** Shared by the real chat overlay and the local, inert settings conversation. */
public final class SendFlight {
    private static final String KEY = "lagramSendMotion";
    public static int choice() {
        int value = org.telegram.messenger.MessagesController.getGlobalMainSettings().getInt(KEY, AUTO);
        return value >= AUTO && value <= OFF ? value : AUTO;
    }

    static void choose(int value) {
        org.telegram.messenger.MessagesController.getGlobalMainSettings().edit().putInt(KEY, value).apply();
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable plane;
    private final int style;
    private final Theme.ResourcesProvider provider;
    private final float[] positions;
    private final String text;

    public SendFlight(View view, int style, Theme.ResourcesProvider provider, Layout layout) {
        this.style = style;
        this.provider = provider;
        text = layout.getText().toString();
        plane = style == PLANE ? view.getResources().getDrawable(R.drawable.send_plane_24).mutate() : null;
        if (plane != null) plane.setTint(Color.WHITE);
        // Never split surrogate pairs, combining marks or shaped scripts.
        if (style == WAVE && text.length() <= 48 && text.matches("[a-zA-Z0-9 áéíóúÁÉÍÓÚüÜñÑ¿?¡!.,:;_-]+")) {
            positions = new float[text.length()];
            for (int i = 0; i < positions.length; i++) positions[i] = layout.getPrimaryHorizontal(i);
        } else {
            positions = null;
        }
    }

    public float hintAlpha(float p) {
        return style == WAVE ? ease(p,.56f,.86f) : ease(p,.32f,.64f);
    }

    public void draw(Canvas c, ChatMessageCell cell, Layout layout, float sourceX, float sourceY,
                     float left, float top, float p) {
        final float tx = left + cell.getTextX(), ty = top + cell.getTextY();
        final float dx = sourceX - tx, dy = sourceY - ty;
        final float arc = (float) Math.sin(Math.PI * p);
        float mx = dx * (1 - x(style,p)), my = dy * (1 - y(style,p));
        if (style == ORIGINAL) {
            mx = dx * (1 - org.telegram.ui.Components.blur3.drawable.LagramMotion.dropletWidthProgress(p));
            my = dy * (1 - org.telegram.ui.Components.blur3.drawable.LagramMotion.dropletHeightProgress(p));
        }
        float jet = style == PLANE ? jet(p) : 0;
        if (style == PLANE) my -= dp(39) * arc;
        if (style == WAVE && positions == null) my -= dp(23) * arc;
        float alpha = body(style,p);
        int save = c.save();
        c.translate(left + mx, top + my);
        float pivot = cell.getBackgroundDrawableLeft();
        float center = (cell.getBackgroundDrawableTop() + cell.getBackgroundDrawableBottom()) * .5f;
        if (jet > 0) c.scale(1-.8f*jet,1-.8f*jet,pivot,center);
        if (alpha > 0) {
            MessageDrawable bubble = cell.getCurrentBackgroundDrawable(true);
            if (bubble != null) {
                bubble.setBounds(cell.getBackgroundDrawableLeft(),cell.getBackgroundDrawableTop(),
                        cell.getBackgroundDrawableRight(),cell.getBackgroundDrawableBottom());
                bubble.setAlpha(Math.round(255*alpha));
                bubble.setDrawFullBubble(true);
                bubble.draw(c);
                bubble.setDrawFullBubble(false);
                bubble.setAlpha(255);
            }
            if (p > .76f) cell.drawTime(c,ease(p,.76f,1),false);
        }
        TextPaint ink = layout.getPaint();
        int old = ink.getColor();
        int color = Theme.getColor(Theme.key_chat_messageTextOut,provider);
        if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()
                && !org.telegram.messenger.LagramConfig.glassMessages && !cell.isCompactMode()) {
            color = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.onM3OutBubble(
                    provider != null ? provider.isDark() : Theme.isCurrentThemeDark());
        }
        color = androidx.core.graphics.ColorUtils.blendARGB(Theme.getColor(Theme.key_chat_messagePanelText,provider),
                color, ease(p,0,.45f));
        ink.setColor(color);
        ink.setAlpha(Math.round(Color.alpha(color)*(1-jet)));
        c.translate(cell.getTextX(), cell.getTextY());
        if (positions != null && p < 1f) {
            for (int i=0; i<positions.length; i++) {
                float r = letter(p,i,positions.length);
                c.drawText(text,i,i+1,positions[i]+dx*(1-r)-mx,
                        layout.getLineBaseline(0)+dy*(1-r)-my-dp(23)*(float)Math.sin(Math.PI*r),ink);
            }
        } else if (jet < 1) {
            layout.draw(c);
        }
        ink.setColor(old);
        c.restoreToCount(save);
        float cx = left+mx+pivot, cy = top+my+center;
        if (jet > 0) {
            paint.setColor(0xff84c451);
            paint.setAlpha(Math.round(255*jet));
            int radius = dp(19.5f);
            c.drawCircle(cx+radius,cy,radius,paint);
            int x = Math.round(cx+radius), y = Math.round(cy), half = dp(12);
            plane.setBounds(x-half,y-half,x+half,y+half);
            plane.setAlpha(paint.getAlpha());
            plane.draw(c);
        } else if (style == TRAIL) {
            paint.setColor(0xffb6e784);
            for (int i=0;i<10;i++) {
                paint.setAlpha(Math.round(173*arc*(1-i/11f)));
                c.drawCircle(cx-dp(7*i),cy+dp(2*i),dp(2.5f),paint);
            }
        }
    }
}
