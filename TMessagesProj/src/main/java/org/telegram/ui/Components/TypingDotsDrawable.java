/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Components;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.SystemClock;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;

public class TypingDotsDrawable extends StatusDrawable {

    private static final int CYCLE_MS = 1200;
    private final int currentAccount = UserConfig.selectedAccount;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean useThemeColor;
    private final Runnable retry = () -> {
        retryPending = false;
        checkUpdate();
    };
    private boolean retryPending;
    private boolean isChat;
    private boolean started;
    private boolean ignoreAnimationLocks;
    private long startedAt;

    public TypingDotsDrawable(boolean createPaint) {
        useThemeColor = !createPaint;
    }

    public void setIgnoreAnimationLocks() {
        ignoreAnimationLocks = true;
    }

    @Override
    public void setColor(int color) {
        if (!useThemeColor) {
            paint.setColor(color);
        }
    }

    @Override
    public void setIsChat(boolean value) {
        isChat = value;
    }

    @Override
    public void start() {
        if (started) return;
        startedAt = SystemClock.uptimeMillis();
        started = true;
        invalidateSelf();
    }

    @Override
    public void stop() {
        started = false;
        if (retryPending) {
            AndroidUtilities.cancelRunOnUIThread(retry);
            retryPending = false;
        }
    }

    @Override
    public void draw(Canvas canvas) {
        if (useThemeColor) {
            paint.setColor(Theme.chat_statusPaint.getColor());
        }
        float x = getBounds().left + getIntrinsicWidth() * .5f;
        float y = getBounds().top + AndroidUtilities.dp(isChat ? 8.5f : 9.3f);
        long elapsed = started ? SystemClock.uptimeMillis() - startedAt : 0;
        drawRings(canvas, paint, x, y, getIntrinsicWidth() / 22f, elapsed);
        checkUpdate();
    }

    // Style 19 uses a 22-unit canvas. Keep the existing 18dp inline text slot.
    static void drawRings(Canvas canvas, Paint paint, float x, float y, float unit, long elapsed) {
        final double phase = (elapsed % CYCLE_MS) / (double) CYCLE_MS;
        final int alpha = paint.getAlpha();
        paint.setStrokeWidth(1.25f * unit);
        for (int i = 0; i < 3; i++) {
            float wave = (float) (.5 + .5 * Math.cos(2 * Math.PI * (phase - i * .21)));
            float pulse = wave * wave;
            float cx = x + (i - 1) * 6.5f * unit;
            paint.setStyle(Paint.Style.STROKE);
            paint.setAlpha(Math.round(alpha * (.65f + .35f * pulse)));
            canvas.drawCircle(cx, y, (2.25f + .42f * pulse) * unit, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(alpha);
            if (pulse > 0) {
                canvas.drawCircle(cx, y, 2f * pulse * unit, paint);
            }
        }
    }

    private void checkUpdate() {
        if (!started) return;
        if (ignoreAnimationLocks || !NotificationCenter.getInstance(currentAccount).isAnimationInProgress()) {
            invalidateLimited();
        } else if (!retryPending) {
            retryPending = true;
            AndroidUtilities.runOnUIThread(retry, 100);
        }
    }

    public boolean isStarted() {
        return started;
    }

    @Override
    public void setAlpha(int alpha) {

    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        paint.setColorFilter(cf);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public int getIntrinsicWidth() {
        return AndroidUtilities.dp(18);
    }

    @Override
    public int getIntrinsicHeight() {
        return AndroidUtilities.dp(18);
    }
}
