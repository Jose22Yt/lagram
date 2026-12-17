package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.SystemClock;
import android.text.Layout;
import android.text.TextPaint;
import android.view.Gravity;

import androidx.annotation.NonNull;

import org.telegram.ui.Components.EditTextBoldCursor;

/**
 * Native Lagram falling-letters delete effect for the chat input pill.
 *
 * Guarantees:
 * - Always-on native signature feel (zero settings overhead).
 * - Zero Editable/Span mutation (100% safe for IME composition, Spanish accents & emoji).
 * - Zero per-frame heap allocations (fixed 24-slot pool).
 * - Zero idle CPU/GPU cost (postOnAnimation runs only while letters are actively falling).
 * - Immune to ANIMATOR_DURATION_SCALE = 0 (SystemClock.uptimeMillis()).
 * - Harmonized with 3-pill liquid send fusion (suppresses post-send setText("") clear).
 */
public final class LagramFallingDeleteAnimator {

    private static final int MAX_GLYPHS = 24;
    private static final int MAX_DELETED_BURST = 24;
    private static final int MAX_EMIT_PER_EVENT = 8;

    private final EditTextBoldCursor view;
    private final FallingGlyph[] pool = new FallingGlyph[MAX_GLYPHS];
    private final TextPaint glyphPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final char[] charBuf = new char[2];

    private int activeCount = 0;
    private String lastText = "";
    private long lastStepMs = 0L;
    private long suppressClearUntilMs = 0L;
    private int rngState = 0x6D2B79F5;
    private boolean tickScheduled = false;
    private final Runnable tickRunnable = this::onFrameTick;

    private static final class FallingGlyph {
        float x;
        float y;
        float vx;
        float vy;
        float rot;
        float vRot;
        long startMs;
        long lifeMs;
        int color;
        char c0;
        char c1;
        int charLen;
        boolean active;
    }

    public LagramFallingDeleteAnimator(@NonNull EditTextBoldCursor view) {
        this.view = view;
        for (int i = 0; i < MAX_GLYPHS; i++) {
            pool[i] = new FallingGlyph();
        }
        CharSequence existing = view.getText();
        lastText = existing != null ? existing.toString() : "";
    }

    private float nextFloat() {
        int x = rngState;
        x ^= (x << 13);
        x ^= (x >>> 17);
        x ^= (x << 5);
        rngState = x;
        return ((x & 0x7FFFFFFF) / (float) 0x7FFFFFFF);
    }

    private float nextRange(float min, float max) {
        return min + (max - min) * nextFloat();
    }

    public void suppressPostSendClear() {
        suppressClearUntilMs = SystemClock.uptimeMillis() + 450L;
    }

    public void reset() {
        view.removeCallbacks(tickRunnable);
        tickScheduled = false;
        for (int i = 0; i < MAX_GLYPHS; i++) {
            pool[i].active = false;
        }
        activeCount = 0;
        lastStepMs = 0L;
        suppressClearUntilMs = 0L;
        CharSequence existing = view.getText();
        lastText = existing != null ? existing.toString() : "";
    }

    public void onDetachedFromWindow() {
        reset();
    }

    public void onTextChanged(CharSequence text, int start, int lengthBefore, int lengthAfter) {
        final String prev = lastText;
        final String cur = text != null ? text.toString() : "";
        lastText = cur;

        if (!view.isAttachedToWindow()) {
            return;
        }

        final long now = SystemClock.uptimeMillis();

        // Ignore post-send clear (ChatActivityEnterView calls setText("") after 0ms or 200ms)
        if (cur.isEmpty() && start == 0 && now <= suppressClearUntilMs) {
            suppressClearUntilMs = 0L;
            return;
        }

        // Only animate genuine character deletions (skip bulk clear/draft swaps and pure insertions)
        if (lengthBefore <= 0 || lengthAfter > 0 || lengthBefore > MAX_DELETED_BURST || prev.isEmpty()) {
            return;
        }

        final Layout layout = view.getLayout();
        if (layout == null) {
            return;
        }

        final int end = Math.min(prev.length(), start + lengthBefore);
        final int textColor = view.getCurrentTextColor();
        final float gravityFallbackX = Math.max(0f, view.getScrollX() + dp(12));
        final float gravityFallbackY = Math.max(dp(18), view.getScrollY() + view.getHeight() * 0.62f);

        int emitted = 0;
        int idx = start;
        while (idx < end && emitted < MAX_EMIT_PER_EVENT) {
            final char c0 = prev.charAt(idx);
            int charLen = 1;
            char c1 = 0;
            if (Character.isHighSurrogate(c0) && idx + 1 < end && Character.isLowSurrogate(prev.charAt(idx + 1))) {
                c1 = prev.charAt(idx + 1);
                charLen = 2;
            }
            if (!Character.isWhitespace(c0)) {
                float gx = gravityFallbackX;
                float baseline = gravityFallbackY;
                try {
                    final int safeOffset = Math.max(0, Math.min(idx, layout.getText().length()));
                    final int line = layout.getLineForOffset(safeOffset);
                    gx = layout.getPrimaryHorizontal(safeOffset);
                    baseline = layout.getLineBaseline(line);
                } catch (Throwable ignored) {
                }
                spawnFallingGlyph(gx, baseline, c0, c1, charLen, textColor, now);
                emitted++;
            }
            idx += charLen;
        }

        if (activeCount > 0) {
            scheduleTick();
        }
    }

    private void spawnFallingGlyph(float x, float baseline, char c0, char c1, int charLen, int color, long now) {
        FallingGlyph slot = null;
        long oldestMs = Long.MAX_VALUE;
        for (int i = 0; i < MAX_GLYPHS; i++) {
            if (!pool[i].active) {
                slot = pool[i];
                break;
            }
            if (pool[i].startMs < oldestMs) {
                oldestMs = pool[i].startMs;
                slot = pool[i];
            }
        }
        if (slot == null) return;
        if (!slot.active) {
            activeCount++;
        }
        slot.active = true;
        slot.x = x;
        slot.y = baseline;
        // Exact physics from Style #5 (Letras cayendo)
        slot.vx = nextRange(-dp(30), dp(34));
        slot.vy = nextRange(-dp(78), -dp(36));
        slot.rot = nextRange(-18f, 18f);
        slot.vRot = nextRange(-260f, 260f);
        slot.startMs = now;
        slot.lifeMs = (long) nextRange(440f, 620f);
        slot.color = color;
        slot.c0 = c0;
        slot.c1 = c1;
        slot.charLen = charLen;
    }

    public void draw(@NonNull Canvas canvas, int topPadding) {
        if (activeCount <= 0) {
            lastStepMs = 0L;
            return;
        }
        final long now = SystemClock.uptimeMillis();
        final float dt = lastStepMs > 0L
                ? Math.min(0.05f, Math.max(0.001f, (now - lastStepMs) / 1000f))
                : 0.016f;
        lastStepMs = now;

        final float gravity = dp(260);
        final float drag = (float) Math.pow(0.7, dt);
        final int padLeft = view.getTotalPaddingLeft();
        final int vOffset = getVerticalTextOffset(topPadding) + topPadding;

        glyphPaint.set(view.getPaint());

        canvas.save();
        canvas.translate(padLeft, vOffset);

        int remaining = 0;
        for (int i = 0; i < MAX_GLYPHS; i++) {
            final FallingGlyph g = pool[i];
            if (!g.active) continue;
            final long elapsed = now - g.startMs;
            if (elapsed >= g.lifeMs) {
                g.active = false;
                continue;
            }
            remaining++;

            g.vy += gravity * dt;
            g.x += g.vx * dt;
            g.y += g.vy * dt;
            g.rot += g.vRot * dt;
            g.vx *= drag;

            final float prog = elapsed / (float) g.lifeMs;
            final float alpha = Math.max(0f, 1f - prog * prog);
            final int a = Math.round(Color.alpha(g.color) * alpha);
            if (a <= 2) continue;

            final float scale = 1f - 0.25f * prog;
            charBuf[0] = g.c0;
            charBuf[1] = g.c1;

            canvas.save();
            canvas.translate(g.x, g.y);
            canvas.rotate(g.rot);
            canvas.scale(scale, scale);
            glyphPaint.setColor(g.color);
            glyphPaint.setAlpha(a);
            canvas.drawText(charBuf, 0, g.charLen, 0f, 0f, glyphPaint);
            canvas.restore();
        }

        canvas.restore();
        activeCount = remaining;
        if (activeCount == 0) {
            lastStepMs = 0L;
        }
    }

    private void onFrameTick() {
        tickScheduled = false;
        if (!view.isAttachedToWindow() || activeCount <= 0) {
            return;
        }
        view.invalidate();
        if (activeCount > 0) {
            scheduleTick();
        }
    }

    private void scheduleTick() {
        if (!tickScheduled && view.isAttachedToWindow()) {
            tickScheduled = true;
            view.postOnAnimation(tickRunnable);
        }
    }

    private int getVerticalTextOffset(int extPadTop) {
        if ((view.getGravity() & Gravity.VERTICAL_GRAVITY_MASK) != Gravity.TOP) {
            return Math.max(0, view.getTotalPaddingTop() - extPadTop);
        }
        return 0;
    }
}
