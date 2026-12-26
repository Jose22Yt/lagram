package org.telegram.ui.Components.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;

import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LagramThermalController;
import org.telegram.ui.Components.wavy.MargeletWavyArc;

/**
 * Barra ondulada de reproduccion (`MargyWavySeekBar`) incluida dentro del paquete de musica
 * para que `MargyFullPlayerDialog` funcione de forma autonoma.
 */
public class MargyWavySeekBarView extends View {

    public interface Listener {
        void onSeek(float progress);
    }

    private final float density;
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint inactivePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint timePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path wave = new Path();

    private Listener listener;
    private boolean playing;
    private boolean dragging;
    private float progress;
    private float dragProgress;
    private float amplitude;
    private float phase;
    private float thumbScale = 1f;
    private long lastFrame;
    private long durationMs;

    public MargyWavySeekBarView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;

        activePaint.setStyle(Paint.Style.STROKE);
        activePaint.setStrokeCap(Paint.Cap.ROUND);
        activePaint.setStrokeJoin(Paint.Join.ROUND);
        activePaint.setStrokeWidth(dp(4f));

        inactivePaint.setStyle(Paint.Style.STROKE);
        inactivePaint.setStrokeCap(Paint.Cap.ROUND);
        inactivePaint.setStrokeWidth(dp(4f));

        timePaint.setTextSize(dp(12f));
        timePaint.setFontFeatureSettings("tnum");

        setColors(0xFF5AD6C6, 0x33FFFFFF, 0xCCFFFFFF);
    }

    private int dp(float v) { return Math.round(v * density); }

    public void setColors(int activeColor, int inactiveColor, int textColor) {
        activePaint.setColor(activeColor);
        thumbPaint.setColor(activeColor);
        inactivePaint.setColor(inactiveColor);
        timePaint.setColor(textColor);
        invalidate();
    }

    public void setPlaying(boolean playing) {
        if (this.playing != playing) { this.playing = playing; invalidate(); }
    }

    public void setProgress(float progress) {
        this.progress = Math.max(0f, Math.min(1f, progress));
        if (!dragging) invalidate();
    }

    public void setDuration(long durationMs) {
        long clamped = Math.max(0L, durationMs);
        boolean hadDur = this.durationMs > 0;
        this.durationMs = clamped;
        if (hadDur != (clamped > 0)) {
            requestLayout();
        }
        invalidate();
    }

    public void setListener(Listener listener) { this.listener = listener; }

    private float trackLeft() { return dp(12f); }
    private float trackRight() { return getWidth() - dp(12f); }
    private float trackY() { return dp(18f); }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), durationMs > 0 ? dp(48f) : dp(36f));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float left = trackLeft();
        float span = Math.max(1f, trackRight() - left);
        float p = Math.max(0f, Math.min(1f, (event.getX() - left) / span));
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true; dragProgress = p;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                invalidate(); return true;
            case MotionEvent.ACTION_MOVE:
                dragProgress = p; invalidate(); return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false; progress = dragProgress;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (listener != null && event.getActionMasked() == MotionEvent.ACTION_UP) listener.onSeek(progress);
                invalidate(); return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.elapsedRealtime();
        float dt = lastFrame == 0L ? 0f : Math.min(64L, now - lastFrame);
        lastFrame = now;

        boolean waveAllowed = LagramConfig.isWavyMusicSeekBarEnabled()
                && !LagramThermalController.isHot()
                && MargeletWavyArc.isSystemAnimationsEnabled();
        float targetAmp = (playing && !dragging && waveAllowed) ? 1f : 0f;
        amplitude = amplitude < targetAmp
                ? Math.min(targetAmp, amplitude + dt / 350f)
                : Math.max(targetAmp, amplitude - dt / 350f);
        if (amplitude > 0f) {
            phase = (float) ((phase + dt * Math.PI * 2.0 / 1300.0) % (Math.PI * 2.0));
        }

        float targetScale = dragging ? 1.35f : 1f;
        if (thumbScale != targetScale) {
            float d = (dt / 150f) * 0.35f;
            thumbScale = thumbScale < targetScale ? Math.min(targetScale, thumbScale + d) : Math.max(targetScale, thumbScale - d);
        }

        float left = trackLeft(), right = trackRight(), y = trackY();
        float p = dragging ? dragProgress : progress;
        float tx = left + (right - left) * p;
        float thumbHalfW = dp(2.2f) * (1f + (thumbScale - 1f) * 0.5f);
        float thumbHalfH = dp(9f) * thumbScale;
        float gap = dp(5f);
        float activeEnd = tx - thumbHalfW - gap;

        if (activeEnd > left) {
            float segLen = activeEnd - left;
            if (amplitude <= 0.01f || segLen < dp(6f)) {
                canvas.drawLine(left, y, activeEnd, y, activePaint);
            } else {
                float wl = Math.max(1f, dp(24f));
                float maxA = dp(3.0f) * amplitude;
                float taper = Math.max(dp(2f), Math.min(dp(8f), segLen * 0.25f));
                float step = Math.max(1f, dp(1.5f));
                wave.rewind();
                boolean first = true;
                for (float x = left; ; x += step) {
                    float cx = Math.min(x, activeEnd);
                    float d0 = cx - left;
                    float env = Math.max(0f, Math.min(1f, Math.min(d0 / taper, (activeEnd - cx) / taper)));
                    float wy = y + (float) (maxA * env * Math.sin(d0 * Math.PI * 2.0 / wl - phase));
                    if (first) { wave.moveTo(cx, wy); first = false; } else wave.lineTo(cx, wy);
                    if (cx >= activeEnd) break;
                }
                canvas.drawPath(wave, activePaint);
            }
        }
        float inStart = tx + thumbHalfW + gap;
        if (inStart < right) canvas.drawLine(inStart, y, right, y, inactivePaint);
        canvas.drawRoundRect(
                tx - thumbHalfW, y - thumbHalfH,
                tx + thumbHalfW, y + thumbHalfH,
                thumbHalfW, thumbHalfW, thumbPaint);

        if (durationMs > 0) {
            long totalSec = Math.round(durationMs / 1000f);
            long cur = Math.min(totalSec, Math.round(durationMs * p / 1000f));
            long rem = Math.max(0L, totalSec - cur);
            String l = fmt(cur), r = "-" + fmt(rem);
            float ty = getHeight() - dp(6f);
            canvas.drawText(l, left - dp(2f), ty, timePaint);
            canvas.drawText(r, right + dp(2f) - timePaint.measureText(r), ty, timePaint);
        }

        boolean visible = isAttachedToWindow() && getWindowVisibility() == View.VISIBLE && isShown();
        if (visible && (amplitude > 0f || amplitude != targetAmp || thumbScale != targetScale)) {
            postInvalidateOnAnimation();
        } else {
            lastFrame = 0L;
        }
    }

    private static String fmt(long sec) {
        long m = sec / 60L, s = sec % 60L;
        return m + ":" + (s < 10 ? "0" + s : String.valueOf(s));
    }
}
