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
    private static final java.util.regex.Pattern SIMPLE = java.util.regex.Pattern.compile("[a-zA-Z0-9 áéíóúÁÉÍÓÚüÜñÑ¿?¡!.,:;_-]+");
    private static final String KEY = "lagramSendMotion";
    public static int choice() {
        int value = org.telegram.messenger.MessagesController.getGlobalMainSettings().getInt(KEY, AUTO);
        return value >= AUTO && value <= STARS ? value : AUTO;
    }

    public static int selection() {
        return sanitize(org.telegram.messenger.MessagesController.getGlobalMainSettings()
                .getInt(KEY + "Mask", ALL));
    }

    static void setSelection(int mask) {
        org.telegram.messenger.MessagesController.getGlobalMainSettings().edit()
                .putInt(KEY + "Mask", sanitize(mask)).putInt(KEY, AUTO).apply();
    }

    static void choose(int value) {
        org.telegram.messenger.MessagesController.getGlobalMainSettings().edit().putInt(KEY, value).apply();
    }

    private final Paint paint;
    private final Drawable plane;
    private final int style;
    private final int inputColor, bubbleColor;
    private final float[] positions;
    private final String text;
    private final float sourceScale;
    private final SendEffects effects;
    private final float density;

    public SendFlight(View view, int style, Theme.ResourcesProvider provider, Layout layout, float sourceScale) {
        this.sourceScale = sourceScale;
        density = view.getResources().getDisplayMetrics().density;
        effects = style >= GLIDER ? new SendEffects(style,
                provider != null ? provider.isDark() : Theme.isCurrentThemeDark()) : null;
        this.style = style;
        paint = style == PLANE || style == TRAIL ? new Paint(Paint.ANTI_ALIAS_FLAG) : null;
        int color = Theme.getColor(Theme.key_chat_messageTextOut,provider);
        if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()
                && !org.telegram.messenger.LagramConfig.glassMessages) {
            color = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.onM3OutBubble(
                    provider != null ? provider.isDark() : Theme.isCurrentThemeDark());
        }
        bubbleColor = color;
        inputColor = Theme.getColor(Theme.key_chat_messagePanelText,provider);
        text = layout.getText().toString();
        plane = style == PLANE ? view.getResources().getDrawable(R.drawable.send_plane_24).mutate() : null;
        if (plane != null) plane.setTint(Color.WHITE);
        // Never split surrogate pairs, combining marks or shaped scripts.
        if ((style == WAVE || style == CASCADE || style == KEYS) && text.length() <= 48 && SIMPLE.matcher(text).matches()) {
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
        if (style != ORIGINAL) p = landing(p);
        float textY = cell.getTextY() + cell.transitionYOffsetForDrawables;
        org.telegram.messenger.MessageObject msg = cell.getMessageObject();
        if (msg == null) return;
        if (msg.textLayoutBlocks != null && !msg.textLayoutBlocks.isEmpty()) {
            org.telegram.messenger.MessageObject.TextLayoutBlock block = msg.textLayoutBlocks.get(0);
            textY += block.padTop + block.textYOffset(msg.textLayoutBlocks, cell.getTransitionParams());
        }
        final float tx = left + cell.getTextX(), ty = top + textY;
        final float dx = sourceX - tx, dy = sourceY - ty;
        final float arc = effects == null ? (float) Math.sin(Math.PI * p) : 0;
        float mx = dx * (1 - x(style,p)), my = dy * (1 - y(style,p));
        if (style == ORIGINAL) {
            mx = dx * (1 - org.telegram.ui.Components.blur3.drawable.LagramMotion.dropletWidthProgress(p));
            my = dy * (1 - org.telegram.ui.Components.blur3.drawable.LagramMotion.dropletHeightProgress(p));
        }
        float jet = style == PLANE ? jet(p) : 0;
        if (style == PLANE) my -= dp(39) * arc;
        if (style == WAVE && positions == null) my -= dp(23) * arc;
        float alpha = body(style,p);
        float pivot = cell.getBackgroundDrawableLeft();
        float center = (cell.getBackgroundDrawableTop() + cell.getBackgroundDrawableBottom()) * .5f;
        if (effects != null) {
            int layer = c.save();
            c.translate(left + pivot + 21*density, top + center);
            c.scale(density,density);
            effects.draw(c,p,dx/density,dy/density,(cell.getBackgroundDrawableRight()-pivot)/density);
            c.restoreToCount(layer);
            mx = effects.mx*density;
            my = effects.my*density;
            alpha = effects.opacity;
        }
        int save = c.save();
        c.translate(left + mx, top + my);
        if (effects != null) c.scale(effects.scaleX,effects.scaleY,pivot+21*density,center);
        // Collapse around the plane's centre rather than the left edge.
        if (jet > 0) c.scale(1-.8f*jet,1-.8f*jet,pivot+dp(19.5f),center);
        if (alpha > 0) {
            MessageDrawable bubble = cell.getCurrentBackgroundDrawable(true);
            if (bubble != null) {
                // Anchor glass and gradients to the moving row, including its translation.
                // Select the drawable first: it can change as adjacent messages arrive.
                cell.setBackgroundTopY(Math.round(cell.getY() + my));
                bubble.setBounds(cell.getBackgroundDrawableLeft(),cell.getBackgroundDrawableTop(),
                        cell.getBackgroundDrawableRight(),cell.getBackgroundDrawableBottom());
                bubble.setAlpha(Math.round(255*alpha));
                bubble.setDrawFullBubble(true);
                try {
                    bubble.draw(c);
                } finally {
                    bubble.setDrawFullBubble(false);
                    bubble.setAlpha(255);
                }
            }
            float timeAlpha = timeOpacity(p,alpha);
            if (timeAlpha > 0) cell.drawTime(c,timeAlpha,false);
        }
        TextPaint ink = layout.getPaint();
        int old = ink.getColor();
        // A pale outgoing theme may use white text in the field and dark text
        // in the bubble. Keep the field colour until the bubble actually forms.
        int color = androidx.core.graphics.ColorUtils.blendARGB(inputColor,bubbleColor,ease(alpha,0,.85f));
        ink.setColor(color);
        ink.setAlpha(Math.round(Color.alpha(color)*(effects == null ? 1-jet : effects.ink)));
        c.translate(cell.getTextX(), textY);
        float fontScale = 1 + (sourceScale - 1) * (1 - ease(p,0,1));
        c.scale(fontScale,fontScale,0,layout.getLineBaseline(0));
        try {
            if (style == PORTAL && effects.reveal < 1) {
                clipPortal(c,layout,p,effects.reveal);
            }
            if (ink.getAlpha() > 0) drawLetters(c,layout,text,positions,p,23*density/fontScale,style);
        } finally {
            ink.setColor(old);
            c.restoreToCount(save);
        }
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
            float edge = left + (dx > 0 ? cell.getBackgroundDrawableRight() : pivot);
            float lastX = edge + mx, lastY = cy;
            float gap = dp(4);
            for (int i=0;i<10;i++) {
                // Sample the same curve behind the bubble, even for leftward sends.
                float previous = trailTime(p,i);
                float px = edge + dx * (1 - x(TRAIL,previous));
                float py = top + center + dy * (1 - y(TRAIL,previous));
                float sx = px - lastX, sy = py - lastY;
                if (sx*sx + sy*sy < gap*gap) continue;
                lastX = px;
                lastY = py;
                paint.setAlpha(Math.round(173*arc*(1-i/11f)));
                c.drawCircle(px,py,dp(2.5f)*(1-i*.045f),paint);
            }
        }
    }

    static float timeOpacity(float progress, float opacity) {
        return ease(progress,.76f,1) * opacity;
    }

    static void clipPortal(Canvas canvas, Layout layout, float p, float reveal) {
        // Only clip the moving edge. A fixed clip on the opposite side cuts
        // accents and overhanging glyphs, especially in italic fonts.
        float left = layout.getLineLeft(0), right = layout.getLineRight(0);
        float visible = (right-left)*reveal;
        float pad = layout.getPaint().getTextSize();
        canvas.clipRect(p < .5f ? left-pad : right-visible, -pad,
                p < .5f ? left+visible : right+pad, layout.getHeight()+pad);
    }

    static void drawLetters(Canvas c, Layout layout, String text, float[] positions, float p, float height, int style) {
        if (positions == null || p <= 0 || p >= 1) {
            layout.draw(c);
            return;
        }
        float baseline = layout.getLineBaseline(0);
        for (int i = 0; i < positions.length; i++) {
            float u = i / (float)Math.max(1,positions.length-1);
            float lift;
            if (style == CASCADE) {
                float r = ease(p,.26f+u*.31f,.65f+u*.33f);
                lift = height*(float)Math.sin(Math.PI*r);
            } else if (style == KEYS) {
                float r = ease(p,.35f*u,.57f+.35f*u);
                lift = height*(18f/23f)*(float)Math.abs(Math.sin(2*Math.PI*r))*(1-r);
            } else {
                lift = height * waveLift(p, i, positions.length);
            }
            c.drawText(text, i, i+1, positions[i], baseline-lift, layout.getPaint());
        }
    }
}
