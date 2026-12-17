package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.SystemClock;
import android.text.Editable;
import android.text.Layout;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.view.Gravity;

import androidx.annotation.NonNull;

import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.TextStyleSpan;

/**
 * Native Lagram falling-letters delete effect for the chat input pill.
 *
 * Performance & safety guarantees:
 * - Zero String allocations on typing (hooks beforeTextChanged directly; no text.toString() copy).
 * - Automatically respects EditTextBoldCursor.setTextWatchersSuppressed(true) on draft swaps.
 * - Captures exact glyph (x, baseline) from Layout BEFORE deletion (accurate even at multiline wraps).
 * - Zero Editable/Span mutation (100% safe for GBoard/SwiftKey/Samsung IME, accents & emoji).
 * - Zero per-frame heap allocations (fixed 24-slot pool).
 * - Zero idle CPU/GPU cost (postOnAnimation ticks strictly while letters are falling).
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
    private long lastStepMs = 0L;
    private long suppressClearUntilMs = 0L;
    private int rngState = 0x6D2B79F5;
    private boolean tickScheduled = false;
    private boolean watcherAttached = false;
    private int programmaticSetTextDepth = 0;
    private final Runnable tickRunnable = this::onFrameTick;

    private final TextWatcher deleteWatcher = new TextWatcher() {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            onBeforeTextChanged(s, start, count, after);
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }

        @Override
        public void afterTextChanged(Editable s) {
        }
    };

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
        attachWatcher();
    }

    private void attachWatcher() {
        if (!watcherAttached) {
            watcherAttached = true;
            view.addTextChangedListener(deleteWatcher);
        }
    }

    public void detach() {
        reset();
        if (watcherAttached) {
            watcherAttached = false;
            view.removeTextChangedListener(deleteWatcher);
        }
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

    public void beginProgrammaticSetText() {
        programmaticSetTextDepth++;
    }

    public void endProgrammaticSetText() {
        if (programmaticSetTextDepth > 0) {
            programmaticSetTextDepth--;
        }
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
    }

    public void onDetachedFromWindow() {
        reset();
    }

    private void onBeforeTextChanged(CharSequence s, int start, int count, int after) {
        // Fast path: ignore programmatic setText(), insertions, replacements, or empty source (0 allocations)
        if (programmaticSetTextDepth > 0 || count <= 0 || after != 0 || count > MAX_DELETED_BURST
                || s == null || s.length() == 0) {
            return;
        }
        if (!view.isAttachedToWindow()) {
            return;
        }

        final long now = SystemClock.uptimeMillis();
        // Suppress false falling letters when ChatActivityEnterView clears sent text (0ms or 200ms)
        if (start == 0 && count == s.length() && now <= suppressClearUntilMs) {
            suppressClearUntilMs = 0L;
            return;
        }

        final Layout layout = view.getLayout();
        if (layout == null) {
            return;
        }

        final int safeStart = Math.max(0, start);
        final int end = Math.min(s.length(), safeStart + count);
        if (safeStart >= end) {
            return;
        }

        final int textColor = view.getCurrentTextColor();
        final CharSequence layoutText = layout.getText();
        final int layoutLen = layoutText != null ? layoutText.length() : 0;
        final float fallbackX = Math.max(0f, view.getScrollX() + dp(12));
        final float fallbackY = Math.max(dp(18), view.getScrollY() + view.getHeight() * 0.62f);

        int emitted = 0;
        int idx = safeStart;
        while (idx < end && emitted < MAX_EMIT_PER_EVENT) {
            final char c0 = s.charAt(idx);
            int charLen = 1;
            char c1 = 0;
            if (Character.isHighSurrogate(c0) && idx + 1 < end && Character.isLowSurrogate(s.charAt(idx + 1))) {
                c1 = s.charAt(idx + 1);
                charLen = 2;
            }
            if (!shouldSkipGlyph(s, idx, c0)) {
                float gx = fallbackX;
                float baseline = fallbackY;
                try {
                    final int safeOffset = Math.max(0, Math.min(idx, layoutLen));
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
        glyphPaint.setShader(null);
        glyphPaint.setMaskFilter(null);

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

    private static boolean shouldSkipGlyph(CharSequence s, int idx, char c0) {
        if (Character.isWhitespace(c0) || Character.isLowSurrogate(c0)
                || c0 == '\uFFFC' || c0 == '\u200D'
                || c0 == '\uFE0E' || c0 == '\uFE0F'
                || Character.getType(c0) == Character.FORMAT) {
            return true;
        }
        // Never reveal characters inside an unrevealed spoiler while falling
        if (s instanceof Spanned) {
            TextStyleSpan[] spans = ((Spanned) s).getSpans(idx, idx + 1, TextStyleSpan.class);
            if (spans != null) {
                for (int i = 0; i < spans.length; i++) {
                    TextStyleSpan span = spans[i];
                    if (span != null && span.isSpoiler() && !span.isSpoilerRevealed()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private int getVerticalTextOffset(int extPadTop) {
        if ((view.getGravity() & Gravity.VERTICAL_GRAVITY_MASK) != Gravity.TOP) {
            return Math.max(0, view.getTotalPaddingTop() - extPadTop);
        }
        return 0;
    }
}
