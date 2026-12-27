package org.telegram.ui.lagram.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;

import java.util.Locale;

/**
 * Barra de progreso ondulada (Material 3 Expressive) nativa de Lagram Music.
 * - Onda activa durante la reproducción; se aplana suavemente al pausar o arrastrar.
 * - Textos de tiempo cacheados por segundo entero (cero String.format por frame).
 * - Limpieza completa de callbacks en onDetachedFromWindow().
 */
public final class LagramWavySeekBar extends View {

    public interface OnSeekListener {
        void onSeek(float progress01);
    }

    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bufferPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint timePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();

    private OnSeekListener seekListener;
    private float progress = 0f;
    private float buffered = 0f;
    private long positionMs = 0L;
    private long durationMs = 0L;

    private boolean playing = false;
    private boolean dragging = false;
    private boolean attached = false;
    private boolean dark = true;
    private int accentColor = 0xFFE57373;

    private float wavePhase = 0f;
    private float waveAmpFactor = 0f;
    private long lastFrameMs = 0L;

    private int cachedElapsedSec = -1;
    private int cachedRemainingSec = -1;
    private String cachedElapsedText = "0:00";
    private String cachedRemainingText = "-0:00";

    private final float padPx;
    private final float trackYPx;
    private final float gapPx;
    private final float maxAmpPx;
    private final float waveLenPx;
    private final float stepPx;
    private final float twoPiOverWaveLen;
    private final float textYPx;
    private final float thumbWNormPx;
    private final float thumbWDragPx;
    private final float thumbHNormPx;
    private final float thumbHDragPx;

    private final Runnable animRunnable = new Runnable() {
        @Override
        public void run() {
            if (!attached || getVisibility() != VISIBLE) return;
            long now = SystemClock.uptimeMillis();
            float dt = lastFrameMs == 0L ? 0.016f : Math.min(0.05f, (now - lastFrameMs) / 1000f);
            lastFrameMs = now;

            boolean wantWave = playing && !dragging && LagramConfig.isWavyMusicSeekBarEnabled()
                    && !org.telegram.messenger.LagramThermalController.isHot();
            float targetAmp = wantWave ? 1f : 0f;
            waveAmpFactor += (targetAmp - waveAmpFactor) * Math.min(1f, dt * 10f);
            if (Math.abs(targetAmp - waveAmpFactor) < 0.005f) {
                waveAmpFactor = targetAmp;
            }
            if (waveAmpFactor > 0.005f) {
                wavePhase += dt * 4.4f;
            }

            invalidate();
            if (wantWave || waveAmpFactor > 0.005f) {
                postOnAnimation(this);
            }
        }
    };

    public LagramWavySeekBar(Context context) {
        super(context);
        padPx = AndroidUtilities.dp(4);
        trackYPx = AndroidUtilities.dp(15);
        gapPx = AndroidUtilities.dpf2(6.5f);
        maxAmpPx = AndroidUtilities.dpf2(3.8f);
        waveLenPx = AndroidUtilities.dpf2(26f);
        stepPx = AndroidUtilities.dpf2(4f);
        twoPiOverWaveLen = (float) (Math.PI * 2.0 / Math.max(1f, waveLenPx));
        textYPx = AndroidUtilities.dp(40);
        thumbWNormPx = AndroidUtilities.dpf2(4f);
        thumbWDragPx = AndroidUtilities.dpf2(5.2f);
        thumbHNormPx = AndroidUtilities.dpf2(16f);
        thumbHDragPx = AndroidUtilities.dpf2(20f);

        activePaint.setStyle(Paint.Style.STROKE);
        activePaint.setStrokeCap(Paint.Cap.ROUND);
        activePaint.setStrokeWidth(AndroidUtilities.dpf2(3.2f));

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setStrokeWidth(AndroidUtilities.dpf2(3.2f));

        bufferPaint.setStyle(Paint.Style.STROKE);
        bufferPaint.setStrokeCap(Paint.Cap.ROUND);
        bufferPaint.setStrokeWidth(AndroidUtilities.dpf2(3.2f));

        thumbPaint.setStyle(Paint.Style.FILL);
        timePaint.setTextSize(AndroidUtilities.dp(12));
        timePaint.setTypeface(AndroidUtilities.bold());
        applyColors();
    }

    public void setOnSeekListener(OnSeekListener listener) {
        this.seekListener = listener;
    }

    public void setStyle(boolean dark, int accentColor) {
        if (this.dark == dark && this.accentColor == accentColor) return;
        this.dark = dark;
        this.accentColor = accentColor;
        applyColors();
        invalidate();
    }

    public void setPlaying(boolean playing) {
        if (this.playing == playing) return;
        this.playing = playing;
        scheduleAnimIfNeeded();
    }

    public void setProgress(long posMs, long durMs, float buffered01) {
        if (dragging) return;
        this.positionMs = Math.max(0L, posMs);
        this.durationMs = Math.max(0L, durMs);
        this.progress = durMs > 0 ? Math.max(0f, Math.min(1f, (float) posMs / (float) durMs)) : 0f;
        this.buffered = Math.max(0f, Math.min(1f, buffered01));
        updateTimeLabels();
        invalidate();
    }

    private void applyColors() {
        activePaint.setColor(accentColor);
        thumbPaint.setColor(accentColor);
        int baseText = dark ? 0xFFFFFFFF : 0xFF0F172A;
        trackPaint.setColor(ColorUtils.setAlphaComponent(baseText, dark ? 52 : 36));
        bufferPaint.setColor(ColorUtils.setAlphaComponent(baseText, dark ? 92 : 68));
        timePaint.setColor(ColorUtils.setAlphaComponent(baseText, dark ? 185 : 165));
    }

    private void updateTimeLabels() {
        int elapsed = (int) (positionMs / 1000L);
        int remaining = Math.max(0, (int) ((durationMs - positionMs) / 1000L));
        if (elapsed != cachedElapsedSec) {
            cachedElapsedSec = elapsed;
            cachedElapsedText = formatTime(elapsed, false);
        }
        if (remaining != cachedRemainingSec) {
            cachedRemainingSec = remaining;
            cachedRemainingText = formatTime(remaining, true);
        }
    }

    private static String formatTime(int sec, boolean negative) {
        int s = Math.max(0, sec);
        int m = s / 60;
        int r = s % 60;
        return (negative ? "-" : "") + String.format(Locale.ROOT, "%d:%02d", m, r);
    }

    private void scheduleAnimIfNeeded() {
        removeCallbacks(animRunnable);
        if (attached && getVisibility() == VISIBLE) {
            lastFrameMs = SystemClock.uptimeMillis();
            postOnAnimation(animRunnable);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        scheduleAnimIfNeeded();
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        removeCallbacks(animRunnable);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(w, AndroidUtilities.dp(46));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        int pad = AndroidUtilities.dp(4);
        int avail = Math.max(1, getWidth() - pad * 2);
        float p = Math.max(0f, Math.min(1f, (event.getX() - pad) / avail));
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                progress = p;
                positionMs = (long) (durationMs * p);
                updateTimeLabels();
                scheduleAnimIfNeeded();
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                progress = p;
                positionMs = (long) (durationMs * p);
                updateTimeLabels();
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                if (event.getActionMasked() == MotionEvent.ACTION_UP && seekListener != null) {
                    seekListener.onSeek(progress);
                }
                scheduleAnimIfNeeded();
                invalidate();
                return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        if (w <= 0) return;

        float left = padPx;
        float right = w - padPx;
        float trackY = trackYPx;
        float span = Math.max(1f, right - left);
        float thumbX = left + span * progress;
        float gap = gapPx;

        // Pista inactiva a la derecha del thumb
        float inactiveStart = Math.min(right, thumbX + gap);
        if (inactiveStart < right) {
            canvas.drawLine(inactiveStart, trackY, right, trackY, trackPaint);
            float bufX = left + span * buffered;
            if (bufX > inactiveStart) {
                canvas.drawLine(inactiveStart, trackY, Math.min(right, bufX), trackY, bufferPaint);
            }
        }

        // Pista activa ondulada a la izquierda del thumb
        float activeEnd = Math.max(left, thumbX - gap);
        if (activeEnd > left) {
            float amp = maxAmpPx * waveAmpFactor;
            if (amp <= 0.15f) {
                canvas.drawLine(left, trackY, activeEnd, trackY, activePaint);
            } else {
                wavePath.rewind();
                float x = left;
                boolean first = true;
                while (x <= activeEnd) {
                    float dx = x - left;
                    float edgeFade = Math.min(1f, Math.min(dx / 14f, (activeEnd - x) / 14f));
                    float y = trackY + (float) Math.sin(dx * twoPiOverWaveLen + wavePhase) * amp * edgeFade;
                    if (first) {
                        wavePath.moveTo(x, y);
                        first = false;
                    } else {
                        wavePath.lineTo(x, y);
                    }
                    x += stepPx;
                }
                wavePath.lineTo(activeEnd, trackY);
                canvas.drawPath(wavePath, activePaint);
            }
        }

        // Indicador vertical redondeado (estilo M3E)
        float thumbW = dragging ? thumbWDragPx : thumbWNormPx;
        float thumbH = dragging ? thumbHDragPx : thumbHNormPx;
        canvas.drawRoundRect(
                thumbX - thumbW * 0.5f,
                trackY - thumbH * 0.5f,
                thumbX + thumbW * 0.5f,
                trackY + thumbH * 0.5f,
                thumbW * 0.5f,
                thumbW * 0.5f,
                thumbPaint
        );

        // Etiquetas de tiempo
        timePaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(cachedElapsedText, left, textYPx, timePaint);
        timePaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(cachedRemainingText, right, textYPx, timePaint);
    }
}
