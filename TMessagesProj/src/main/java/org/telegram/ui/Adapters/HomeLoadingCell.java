package org.telegram.ui.Adapters;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/** A real list row, independent of empty-view fades. No animator or per-frame polling. */
final class HomeLoadingCell extends FrameLayout {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextView status;
    private int rows;

    HomeLoadingCell(Context context) {
        super(context);
        setWillNotDraw(false);
        status = new TextView(context);
        status.setGravity(Gravity.CENTER);
        status.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(status, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 56, Gravity.TOP));
    }

    void bind(MessagesController controller) {
        boolean retry = controller.didHomeLoadFail();
        status.setVisibility(retry ? VISIBLE : GONE);
        status.setText(retry ? getString(R.string.Retry) : null);
        status.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));
        status.setOnClickListener(retry ? v -> controller.retryHomeLoad() : null);
        status.setClickable(retry);
        invalidate();
    }

    @Override
    protected void onMeasure(int width, int height) {
        int viewport = getParent() instanceof android.view.View ? ((android.view.View) getParent()).getHeight() : 0;
        if (viewport <= 0) viewport = getResources().getDisplayMetrics().heightPixels;
        rows = Math.max(1, Math.min(24, (viewport + dp(70) - 1) / dp(70)));
        int header = status.getVisibility() == VISIBLE ? dp(56) : 0;
        super.onMeasure(width, MeasureSpec.makeMeasureSpec(header + rows * dp(70), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int width = getWidth();
        if (width < dp(120)) return;
        canvas.save();
        if (LocaleController.isRTL) canvas.scale(-1, 1, width / 2f, 0);
        paint.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        int top = status.getVisibility() == VISIBLE ? dp(56) : 0;
        for (int i = 0; i < rows; i++) {
            float y = top + dp(35) + i * dp(70);
            paint.setAlpha(Math.max(25, 46 - i * 2));
            canvas.drawCircle(dp(38), y, dp(25), paint);
            float space = width - dp(94);
            canvas.drawRoundRect(dp(76), y - dp(15), dp(76) + space * (i % 2 == 0 ? .43f : .56f),
                    y - dp(4), dp(6), dp(6), paint);
            paint.setAlpha(Math.max(19, 34 - i * 2));
            canvas.drawRoundRect(dp(76), y + dp(6), dp(76) + space * (i % 3 == 0 ? .92f : .7f),
                    y + dp(15), dp(5), dp(5), paint);
        }
        canvas.restore();
    }
}
