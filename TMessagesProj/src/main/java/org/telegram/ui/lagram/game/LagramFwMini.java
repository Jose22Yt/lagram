package org.telegram.ui.lagram.game;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.telegram.ui.ChatActivity;

import static org.telegram.messenger.AndroidUtilities.dp;

/** A single live WebView owned exclusively by its originating chat while minimized. */
public final class LagramFwMini extends FrameLayout {
    private final ChatActivity chat;
    private final long peer;
    private final int account;
    WebView game;
    LagramFwGameBridge bridge;
    private float downX, downY, startX, startY;
    private boolean dragging, restoring;

    LagramFwMini(ChatActivity chat, long peer, WebView game, LagramFwGameBridge bridge) {
        super(game.getContext());
        this.chat = chat;
        this.peer = peer;
        this.account = chat.getCurrentAccount();
        this.game = game;
        this.bridge = bridge;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xff162234);
        bg.setCornerRadius(dp(15));
        setBackground(bg);
        setClipToOutline(true);
        setElevation(dp(5));
        TextView expand = button("↗  Ampliar", "Ampliar partida");
        expand.setOnClickListener(v -> expand());
        expand.setOnTouchListener(this::move);
        LayoutParams bar = new LayoutParams(LayoutParams.MATCH_PARENT, dp(40));
        bar.rightMargin = dp(44);
        addView(expand, bar);
        TextView close = button("×", "Cerrar partida");
        close.setTextSize(24);
        close.setOnClickListener(v -> close());
        addView(close, new LayoutParams(dp(44), dp(40), Gravity.RIGHT));
        addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> clamp(getTranslationX(), getTranslationY()));
    }

    private TextView button(String label, String description) {
        TextView v = new TextView(getContext());
        v.setText(label);
        v.setTextColor(0xffffffff);
        v.setTextSize(14);
        v.setGravity(Gravity.CENTER);
        v.setContentDescription(description);
        return v;
    }

    private void clamp(float x, float y) {
        if (!(getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) getParent();
        setTranslationX(Math.max(dp(6) - getLeft(), Math.min(parent.getWidth() - getRight() - dp(6), x)));
        setTranslationY(Math.max(0, Math.min(parent.getHeight() - getBottom() - dp(68), y)));
    }

    private boolean move(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX();
                downY = e.getRawY();
                startX = getTranslationX();
                startY = getTranslationY();
                dragging = false;
                requestDisallowInterceptTouchEvent(true);
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                if (!dragging && Math.hypot(dx, dy) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) dragging = true;
                if (dragging) clamp(startX + dx, startY + dy);
                break;
            case MotionEvent.ACTION_UP:
                if (!dragging) v.performClick();
                break;
        }
        return true;
    }

    void attachGame() {
        bridge.release();
        game.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest req) { return true; }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (view == game) dispose(true);
                return true;
            }
        });
        game.setFocusable(false);
        game.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        game.evaluateJavascript("window.__fwMini?.(true)", null);
        ((ViewGroup) game.getParent()).removeView(game);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        lp.topMargin = dp(40);
        addView(game, lp);
        View cover = new View(getContext());
        cover.setOnClickListener(v -> expand());
        cover.setOnTouchListener(this::move);
        cover.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(cover, new LayoutParams(lp));
    }

    public void resumeInChat() {
        if (game == null) return;
        if (!matches(chat.getDialogId(), chat.getCurrentAccount()) || !(chat.getFragmentView() instanceof FrameLayout)) {
            close();
            return;
        }
        FrameLayout parent = (FrameLayout) chat.getFragmentView();
        if (getParent() != parent) {
            if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
            LayoutParams lp = new LayoutParams(dp(188), dp(228), Gravity.TOP | Gravity.RIGHT);
            lp.topMargin = lp.rightMargin = dp(10);
            parent.addView(this, lp);
        }
        restoring = false;
        setVisibility(VISIBLE);
        game.onResume();
        game.evaluateJavascript("window.__fwOnResume?.()", null);
    }

    public void pauseInChat() {
        if (game == null) return;
        setVisibility(GONE);
        game.evaluateJavascript("window.__fwOnPause?.()", null);
        game.onPause();
    }

    public boolean matches(long id, int owner) {
        return game != null && id == peer && owner == account;
    }

    public void expand() {
        if (restoring || !chat.isLastFragment() || !matches(chat.getDialogId(), chat.getCurrentAccount())) return;
        restoring = true;
        if (!chat.presentFragment(new LagramFwGameFragment(peer, this))) restoring = false;
    }

    void detachGame() {
        chat.clearFwMini(this);
        if (game != null) removeView(game);
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        game = null;
        bridge = null;
    }

    public void close() { dispose(false); }

    private void dispose(boolean gone) {
        if (game == null) return;
        WebView old = game;
        if (!gone) old.evaluateJavascript("window.__fwBeforeClose?.()", null);
        detachGame();
        old.destroy();
    }
}
