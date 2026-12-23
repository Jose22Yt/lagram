package org.telegram.ui.Components.chat;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;

import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;

/** Observes, never consumes touches. The target stays locked until release. */
public final class LagramPillMotion implements Runnable {
    private final View host;
    private BlurredBackgroundDrawable target;
    private int pointer = -1;
    private float x,y,dx,dy,vx,vy;
    private long last;
    private final Rect content = new Rect();

    public LagramPillMotion(View host) { this.host = host; }

    private static boolean inside(BlurredBackgroundDrawable d, float x, float y) {
        if (d == null || d.getAlpha() == 0) return false;
        Rect r = d.getPaddedBounds();
        if (!r.contains((int)x,(int)y)) return false;
        float radius = Math.min(r.width(),r.height()) * .5f;
        float u = x - Math.max(r.left+radius,Math.min(r.right-radius,x));
        float v = y - Math.max(r.top+radius,Math.min(r.bottom-radius,y));
        return u*u + v*v <= radius*radius;
    }

    public void observe(MotionEvent e, BlurredBackgroundDrawable left,
                        BlurredBackgroundDrawable center, BlurredBackgroundDrawable right) {
        int action = e.getActionMasked();
        if (!org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) { reset(); return; }
        if (action == MotionEvent.ACTION_DOWN) {
            reset();
            x = e.getX();
            y = e.getY();
            target = inside(left,x,y) ? left : inside(right,x,y) ? right : inside(center,x,y) ? center : null;
            if (target != null) pointer = e.getPointerId(0);
        } else if (target != null && pointer >= 0) {
            int i = e.findPointerIndex(pointer);
            if (action == MotionEvent.ACTION_MOVE && i >= 0) {
                float scale = unit();
                dx = 37 * scale * (float)Math.tanh((e.getX(i)-x)/(102*scale));
                dy = 32 * scale * (float)Math.tanh((e.getY(i)-y)/(92*scale));
                host.invalidate();
            } else if (i < 0 || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                    || (action == MotionEvent.ACTION_POINTER_UP && e.getActionIndex() == i)) {
                pointer = -1;
                last = System.nanoTime();
                host.postOnAnimation(this);
            }
        }
    }

    private float unit() { return host.getResources().getDisplayMetrics().density / 1.5f; }

    public void reset() {
        if (target != null) {
            host.removeCallbacks(this);
            target = null;
            pointer = -1;
            dx = dy = vx = vy = 0;
            host.invalidate();
        }
    }

    @Override public void run() {
        if (!host.isAttachedToWindow() || target == null) { reset(); return; }
        long now = System.nanoTime();
        float steps = Math.min(4f,(now-last)*.000000060f);
        last = now;
        while (steps > 0) {
            float t = Math.min(1, steps);
            float friction = (float)Math.pow(.76,t);
            vx = (vx-.19f*dx*t)*friction;
            vy = (vy-.19f*dy*t)*friction;
            dx += vx*t;
            dy += vy*t;
            steps -= t;
        }
        if (Math.abs(dx)+Math.abs(dy)+Math.abs(vx)+Math.abs(vy) < .09f*unit()) reset();
        else { host.invalidate(); host.postOnAnimation(this); }
    }

    public boolean moving() { return target != null && (dx != 0 || dy != 0) && org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle(); }

    public int begin(Canvas c, BlurredBackgroundDrawable d) {
        if (!moving() || d != target) return -1;
        int count = c.save();
        Rect b = target.getPaddedBounds();
        float scale = unit();
        c.translate(dx,dy);
        c.scale(1+.004f*Math.abs(dx)/scale,1+.005f*Math.abs(dy)/scale,b.exactCenterX(),b.exactCenterY());
        return count;
    }

    public void draw(Canvas c, BlurredBackgroundDrawable d) {
        int save = begin(c,d);
        d.draw(c);
        if (save >= 0) c.restoreToCount(save);
    }

    Rect area() {
        content.set(target.getPaddedBounds());
        return content;
    }
    void transformContent(Canvas c) { begin(c,target); }
}
