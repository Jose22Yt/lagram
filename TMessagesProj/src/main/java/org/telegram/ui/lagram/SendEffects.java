package org.telegram.ui.lagram;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import static org.telegram.ui.lagram.SendMotion.*;

/** One reusable set of drawing tools per flight. Geometry is in dp, relative
 * to a point 21dp inside the destination bubble at its vertical centre. */
final class SendEffects {
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path;
    private final int accent;
    private final int style;
    private static final int WHITE = 0xffffffff;
    private static final int[] RIBBONS = {0xff68d6fb, 0xffbc94ff, 0xffa4ed74};
    float mx, my, opacity, ink, scaleX, scaleY, reveal;
    private float dx, dy, phase, arc, q;

    SendEffects(int style, boolean dark) {
        this.style = style;
        path = style == GLIDER || style == LOOP || style == AURORA || style == DISC || style == LETTER
                ? new Path() : null;
        accent = dark ? 0xffa4ed74 : 0xff399541;
        brush.setStrokeCap(Paint.Cap.ROUND);
        brush.setStrokeJoin(Paint.Join.ROUND);
    }

    private static float sin(float turns) {
        return (float)Math.sin(Math.PI * turns);
    }

    private float window(float a, float b, float c, float d) {
        return ease(phase,a,b)*(1-ease(phase,c,d));
    }

    private float fold(float a, float b, float c, float d) {
        float amount = window(a,b,c,d);
        ink = 1-amount;
        opacity = ease(phase,c,d);
        scaleX = 1-.78f*amount;
        scaleY = 1-.5f*amount;
        return amount;
    }

    private float pathX(float t) {
        float x = dx*(1-ease(t,0,1));
        return style == LOOP ? x+29*sin(2*t)*sin(t) : x;
    }

    private float pathY(float t) {
        if (style == COMET) return dy*(1-t)-27*sin(1.35f*t)*sin(t);
        float y = dy*(1-ease(t,0,1));
        return style == LOOP ? y-49*sin(t)+18*sin(3*t) : y-28*sin(t);
    }

    private void fill(int color, float alpha) {
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(color);
        brush.setAlpha(Math.round(255*Math.min(1,Math.max(0,alpha))));
    }

    private void stroke(int color, float width, float alpha) {
        fill(color,alpha);
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(width);
    }

    private void oval(Canvas c, float x, float y, float rx, float ry, int color, float alpha) {
        stroke(color,1.6f,alpha);
        c.drawOval(x-rx,y-ry,x+rx,y+ry,brush);
    }

    private void ribbon(Canvas c, float lag, int index, int color, float width, float alpha) {
        if (alpha <= 0) return;
        path.rewind();
        for (int j=0; j<20; j++) {
            float u = Math.max(0,phase-lag*(1-j/19f));
            float x = pathX(u), y;
            if (style == AURORA) {
                y = dy*(1-ease(u,0,1)) + (8*(float)Math.sin(3*Math.PI*u+index*1.8)-22)*sin(u);
            } else {
                y = pathY(u);
            }
            if (style != AURORA && index == 1) {
                x -= 4;
                y += 6*sin(u);
            }
            if (j==0) path.moveTo(x,y);
            else path.lineTo(x,y);
        }
        stroke(color,width,alpha);
        c.drawPath(path,brush);
    }

    private void triangle(Canvas c, float x, float y, float a, float b, float u, float v, int color, float alpha) {
        path.rewind();
        path.moveTo(x,y);
        path.lineTo(a,b);
        path.lineTo(u,v);
        path.close();
        fill(color,alpha);
        c.drawPath(path,brush);
    }

    void draw(Canvas c, float p, float fromX, float fromY, float width) {
        phase = p;
        dx = fromX;
        dy = fromY;
        q = ease(p,0,1);
        arc = sin(p);
        mx = dx*(1-q);
        my = dy*(1-q);
        opacity = ease(p,.18f,.7f);
        scaleX = scaleY = ink = reveal = 1;
        if (p <= 0 || p >= 1) return;
        int save = c.save();
        float amount, r, t;
        switch (style) {
            case GLIDER:
            case LOOP:
                amount = fold(.02f,.22f,.69f,.94f);
                mx = pathX(p);
                my = pathY(p);
                ribbon(c,.28f,0,accent,2,amount*.85f);
                ribbon(c,.19f,1,0xffeefede,1,amount*.8f);
                c.translate(mx,my);
                c.rotate(style==LOOP ? 360*q-16 : -32+51*q);
                triangle(c,-21,-5,21,-14,5,18,0xff98df62,amount);
                triangle(c,-21,-5,21,-14,-6,2,0xfff3ffea,amount);
                triangle(c,-6,2,-7,12,13,-8,0xff4fa847,amount);
                break;
            case PULSE:
                amount = fold(0,.23f,.63f,.89f);
                t = 1-Math.max(0,q-.32f);
                for (int i=0;i<5;i++) {
                    stroke(accent,12-2*i,.09f*amount*(i+1));
                    c.drawLine(dx*t,dy*t,mx,my,brush);
                }
                fill(WHITE,amount);
                c.drawCircle(mx,my,4,brush);
                break;
            case CASCADE:
                my -= 37*arc;
                opacity = ease(p,.52f,.94f);
                break;
            case SONAR:
                r = ease(p,0,.57f);
                mx = dx*(1-r);
                my = dy*(1-r);
                opacity = r;
                for (int i=0;i<3;i++) {
                    t = ease(p,.44f+i*.09f,.84f+i*.08f);
                    if (t <= 0 || t >= 1) continue;
                    oval(c,width*.5f-21,0,width*.48f+24*t,18+20*t,accent,sin(t));
                }
                break;
            case ZIP:
                amount = window(.03f,.31f,.55f,.9f);
                my -= 14*arc;
                opacity = ease(p,.67f,.88f);
                fill(0xff4c9f42,amount);
                for (int k=-1;k<=1;k+=2) {
                    c.save();
                    c.translate(mx+width*.5f-21,my+k*(10+13*amount));
                    c.rotate(k*5*amount);
                    c.drawRoundRect(-width*.5f,-8,width*.5f,8,8,8,brush);
                    c.restore();
                }
                break;
            case LETTER:
                amount = fold(.04f,.29f,.59f,.94f);
                my -= 18*arc;
                c.translate(mx,my);
                c.rotate(-15*arc);
                fill(0xff71c04d,amount);
                c.drawRoundRect(-22,-14,22,14,5,5,brush);
                triangle(c,-21,-12,0,4-26*ease(p,.49f,.78f),21,-12,0xfff0ffe6,amount);
                stroke(0xffeafde3,1,amount);
                c.drawLine(-21,12,-5,0,brush);
                c.drawLine(21,12,5,0,brush);
                break;
            case COMET:
                amount = fold(0,.25f,.63f,.96f);
                mx = pathX(p);
                my = pathY(p);
                if (amount <= 0) break;
                for (int i=21;i>=0;i--) {
                    t = p-i*.017f;
                    if (t<0) continue;
                    float weight = 1-i/22f;
                    fill(i<2?0xffddffc5:0xff87db59,amount*weight);
                    c.drawCircle(pathX(t),pathY(t),12*weight,brush);
                }
                fill(WHITE,amount);
                c.drawCircle(mx,my,6,brush);
                break;
            case MAGNET:
                r = (1-p*p*p)*(1-ease(p,.6f,.85f));
                mx = dx*r-9*arc;
                my = dy*r-12*arc;
                opacity = ease(p,.58f,.9f);
                for (int i=0;i<4;i++) {
                    t = (p*2+i*.25f)%1;
                    oval(c,0,0,3+9*(1-t),4+20*(1-t),accent,arc*sin(t));
                }
                break;
            case PORTAL:
                r = ease(p,0,.48f);
                t = ease(p,.51f,1);
                amount = window(0,.21f,.72f,1);
                mx = p<.5f ? dx+34*r : -24*(1-t);
                my = p<.5f ? dy-6*r : 0;
                opacity = t;
                ink = 1-ease(p,.16f,.46f)+ease(p,.53f,.84f);
                reveal = p<.5f ? 1-r : t;
                for (int i=0;i<3;i++) {
                    oval(c,dx+23,dy-4,4+i*2,18+i*4,0xff8be6fb,amount*(1-i*.3f));
                    oval(c,-12,0,4+i*2,18+i*4,accent,amount*(1-i*.3f));
                }
                break;
            case BALLOON:
                amount = window(0,.25f,.61f,.92f);
                mx += 10*sin(2*p);
                my -= 14*arc;
                opacity = ease(p,.38f,.9f);
                c.translate(mx+5,my-18);
                stroke(0xffb2db8e,1,amount);
                c.drawLine(0,0,-4,-12,brush);
                c.drawLine(-4,-12,0,-26,brush);
                c.translate(0,-34);
                c.rotate(12*arc);
                fill(0xff97d95c,amount);
                c.drawOval(-13,-16,13,16,brush);
                stroke(WHITE,3,amount);
                c.drawLine(-7,-6,-5,-9,brush);
                break;
            case AURORA:
                for (int i=0;i<3;i++) ribbon(c,.36f,i,RIBBONS[i],3,arc*.84f);
                my -= 22*arc;
                opacity = ease(p,.2f,.58f);
                break;
            case DISC:
                amount = fold(.03f,.25f,.61f,.94f);
                c.translate(mx,my);
                c.rotate(540*q);
                fill(0xff548f40,amount);
                c.drawCircle(0,0,17,brush);
                oval(c,0,0,17,17,0xffbaff8b,amount);
                oval(c,0,0,11,11,0xff8fda78,amount);
                fill(WHITE,amount);
                c.drawCircle(0,0,4,brush);
                triangle(c,0,-6,-5,-15,6,-15,0xffd3ffb9,amount);
                break;
            case KEYS:
                mx = dx*(1-ease(p,.18f,1));
                opacity = ease(p,.4f,.92f);
                break;
            case STARS:
                amount = fold(.02f,.27f,.6f,.93f);
                my -= 16*arc;
                float lastX=0,lastY=0;
                for (int i=0;i<7;i++) {
                    float u = i/6f-.5f;
                    float x = mx+u*94*amount;
                    float y = my+(float)Math.sin(2*Math.PI*u+p*6)*18*amount;
                    if (i>0) {
                        stroke(accent,1,amount*.9f);
                        c.drawLine(lastX,lastY,x,y,brush);
                    }
                    fill(accent,amount);
                    c.drawCircle(x,y,4,brush);
                    fill(WHITE,amount);
                    c.drawCircle(x,y,2,brush);
                    lastX=x;
                    lastY=y;
                }
                break;
        }
        c.restoreToCount(save);
    }
}
