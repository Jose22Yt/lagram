package org.telegram.ui.lagram.game;

import org.telegram.tlgen.*;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.EdgeToEdgeSupportMode;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Fullscreen edge-to-edge BaseFragment hosting the embedded Fire & Water game
 * bound strictly to the two users of the current 1-to-1 private chat.
 *
 * - Opens natively in SENSOR_LANDSCAPE by default (matches original game).
 * - User can still flip to portrait via the in-game rotate button.
 * - Restores LaGram's previous orientation on pause/close/destroy.
 * - Safe against WebView creation errors, double-close, and renderer kills.
 */
public class LagramFwGameFragment extends BaseFragment implements LagramFwGameBridge.HostCallback {

    private static final String VIRTUAL_HOST = "fwgame.lagram.local";
    private static final String ASSET_ROOT = "fw_game/";
    private static final int BG_COLOR = 0xFF0B0F17;

    private final long peerUserId;
    private final int requestedLevel;
    private WebView webView;
    private LagramFwMini restoringFrom;

    LagramFwGameFragment(long peer, LagramFwMini mini) {
        this(peer, 0);
        restoringFrom = mini;
    }
    private LagramFwGameBridge bridge;
    private boolean inviteSentRecently;
    private final Runnable resetInviteCooldown = () -> inviteSentRecently = false;
    private int insetLeft;
    private int insetTop;
    private int insetRight;
    private int insetBottom;
    private boolean pageReady;
    private boolean gamePaused;
    private Runnable detachThermal;
    private boolean thermalLimited;
    private boolean thermalWarm;

    // Register only for a visible game. Android delivers changes on the main thread.
    @android.annotation.TargetApi(29)
    private void watchThermal() {
        if (detachThermal != null || webView == null || gamePaused || closing) return;
        PowerManager power = (PowerManager) webView.getContext().getSystemService(Context.POWER_SERVICE);
        if (power == null) return;
        PowerManager.OnThermalStatusChangedListener listener = status -> {
            if (gamePaused || closing || webView == null || !pageReady) return;
            // Hysteresis avoids repeatedly reallocating the canvas near the threshold.
            boolean limited = status >= PowerManager.THERMAL_STATUS_MODERATE
                    || (thermalLimited && status == PowerManager.THERMAL_STATUS_LIGHT);
            boolean warm = status >= PowerManager.THERMAL_STATUS_LIGHT;
            if (thermalLimited == limited && thermalWarm == warm) return;
            webView.evaluateJavascript("window.__fwThermal && window.__fwThermal(" + limited + "," + warm + ");", null);
            thermalWarm = warm;
            thermalLimited = limited;
        };
        try {
            power.addThermalStatusListener(listener);
            detachThermal = () -> power.removeThermalStatusListener(listener);
        } catch (RuntimeException ignored) {
            // Some devices do not expose thermal notifications.
        }
    }

    private void stopThermal() {
        if (detachThermal == null) return;
        try {
            detachThermal.run();
        } catch (RuntimeException ignored) {
            // Service unavailable during teardown.
        }
        detachThermal = null;
    }

    private boolean closing;
    private boolean beforeCloseSent;
    private int preferredOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
    private int previousOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private boolean orientationSaved;
    private int previousCutoutMode = -1;
    private int previousSystemUiVisibility = -1;
    private android.media.AudioManager audioManager;
    private android.media.AudioFocusRequest audioFocusRequest;
    private boolean hasAudioFocus;
    private boolean focusGranted;
    private final android.media.AudioManager.OnAudioFocusChangeListener audioFocusListener = focusChange -> {
        boolean focused = focusChange == android.media.AudioManager.AUDIOFOCUS_GAIN
                || focusChange == android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                || focusChange == android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK;
        if (closing || gamePaused || !hasAudioFocus) return;
        if (focusChange == android.media.AudioManager.AUDIOFOCUS_LOSS) hasAudioFocus = false;
        focusGranted = focused;
        syncAudioFocus();
    };

    private void syncAudioFocus() {
        if (!closing && pageReady && webView != null) {
            try {
                webView.evaluateJavascript("window.__fwAudioFocus && window.__fwAudioFocus(" + (focusGranted && !gamePaused) + ");", null);
            } catch (Throwable ignore) {
                // ignore during teardown
            }
        }
    }

    private void requestGameAudioFocus(Context context) {
        if (hasAudioFocus || context == null || closing) {
            return;
        }
        try {
            if (audioManager == null) {
                audioManager = (android.media.AudioManager) context.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
            }
            if (audioManager == null) {
                return;
            }
            int res;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (audioFocusRequest == null) {
                    android.media.AudioAttributes attrs = new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_GAME)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build();
                    audioFocusRequest = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                            .setAudioAttributes(attrs)
                            .setOnAudioFocusChangeListener(audioFocusListener)
                            .build();
                }
                res = audioManager.requestAudioFocus(audioFocusRequest);
            } else {
                res = audioManager.requestAudioFocus(
                        audioFocusListener,
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                );
            }
            focusGranted = hasAudioFocus = res == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } catch (Throwable ignore) {
            // ignore on restricted audio hosts
        }
    }

    private void abandonGameAudioFocus() {
        focusGranted = false;
        if (!hasAudioFocus || audioManager == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(audioFocusRequest);
            } else {
                audioManager.abandonAudioFocus(audioFocusListener);
            }
        } catch (Throwable ignore) {
            // ignore
        } finally {
            hasAudioFocus = false;
        }
    }

    public LagramFwGameFragment(long peerUserId) {
        this(peerUserId, 0);
    }

    public LagramFwGameFragment(long peerUserId, int requestedLevel) {
        super();
        this.peerUserId = peerUserId;
        this.requestedLevel = requestedLevel;
        this.hasOwnBackground = true;
    }

    @Override
    public EdgeToEdgeSupportMode getEdgeToEdgeSupportMode() {
        return EdgeToEdgeSupportMode.FULL;
    }

    @Override
    public boolean isLightStatusBar() {
        return false;
    }

    @Override
    public int getNavigationBarColor() {
        return BG_COLOR;
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        insetLeft = left;
        insetTop = top;
        insetRight = right;
        insetBottom = bottom;
        pushInsetsToWeb();
    }

    private void pushInsetsToWeb() {
        if (!pageReady || webView == null || closing) {
            return;
        }
        try {
            float d = Math.max(1f, webView.getResources().getDisplayMetrics().density);
            String js = String.format(
                    Locale.US,
                    "(function(s){s.setProperty('--safe-t','%.1fpx');s.setProperty('--safe-b','%.1fpx');s.setProperty('--safe-l','%.1fpx');s.setProperty('--safe-r','%.1fpx');window.dispatchEvent(new Event('resize'));})(document.documentElement.style);",
                    insetTop / d, insetBottom / d, insetLeft / d, insetRight / d
            );
            webView.evaluateJavascript(js, null);
        } catch (Throwable ignore) {
            // ignore if WebView is tearing down
        }
    }

    private void closeSafely() {
        if (closing) {
            return;
        }
        closing = true;
        abandonGameAudioFocus();
        exitImmersiveMode();
        restoreOrientation();
        if (!beforeCloseSent && webView != null && pageReady) {
            beforeCloseSent = true;
            try {
                webView.evaluateJavascript("window.__fwBeforeClose && window.__fwBeforeClose();", null);
            } catch (Throwable ignore) {
                // ignore
            }
        }
        if (!isFinishing()) {
            finishFragment();
        }
    }

    private void applyGameOrientation() {
        Activity act = getParentActivity();
        if (act == null || closing) {
            return;
        }
        try {
            if (!orientationSaved) {
                previousOrientation = act.getRequestedOrientation();
                orientationSaved = true;
            }
            act.setRequestedOrientation(preferredOrientation);
        } catch (Throwable ignore) {
            // ignore on locked/restricted window managers
        }
    }

    private void restoreOrientation() {
        Activity act = getParentActivity();
        if (act != null && orientationSaved) {
            try {
                act.setRequestedOrientation(previousOrientation);
            } catch (Throwable ignore) {
                // ignore
            }
            orientationSaved = false;
        }
    }

    private void enterImmersiveMode() {
        Activity act = getParentActivity();
        if (act == null || closing) {
            return;
        }
        try {
            Window window = act.getWindow();
            if (window == null) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                WindowManager.LayoutParams lp = window.getAttributes();
                if (previousCutoutMode == -1) {
                    previousCutoutMode = lp.layoutInDisplayCutoutMode;
                }
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                window.setAttributes(lp);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowInsetsController controller = window.getInsetsController();
                if (controller != null) {
                    controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                }
            } else {
                window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                View decor = window.getDecorView();
                if (previousSystemUiVisibility == -1) {
                    previousSystemUiVisibility = decor.getSystemUiVisibility();
                }
                decor.setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_FULLSCREEN
                );
            }
        } catch (Throwable ignore) {
            // ignore on restricted windows
        }
    }

    private void exitImmersiveMode() {
        Activity act = getParentActivity();
        if (act == null) {
            return;
        }
        try {
            Window window = act.getWindow();
            if (window == null) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && previousCutoutMode != -1) {
                WindowManager.LayoutParams lp = window.getAttributes();
                lp.layoutInDisplayCutoutMode = previousCutoutMode;
                window.setAttributes(lp);
                previousCutoutMode = -1;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowInsetsController controller = window.getInsetsController();
                if (controller != null) {
                    controller.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                }
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                View decor = window.getDecorView();
                if (previousSystemUiVisibility != -1) {
                    decor.setSystemUiVisibility(previousSystemUiVisibility);
                    previousSystemUiVisibility = -1;
                } else {
                    decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
                }
            }
        } catch (Throwable ignore) {
            // ignore
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    public View createView(Context context) {
        if (actionBar != null) {
            actionBar.setAddToContainer(false);
        }

        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(BG_COLOR);
        root.setKeepScreenOn(!gamePaused);
        root.setHapticFeedbackEnabled(true);
        fragmentView = root;

        TLGen_User me = getUserConfig() != null ? getUserConfig().getCurrentUser() : null;
        TLGen_User peer = getMessagesController() != null ? getMessagesController().getUser(peerUserId) : null;
        long myId = getUserConfig() != null ? getUserConfig().getClientUserId() : 0;
        if (myId <= 0 || peerUserId <= 0 || myId == peerUserId) {
            root.post(this::closeSafely);
            return fragmentView;
        }

        if (restoringFrom != null && restoringFrom.matches(peerUserId, currentAccount)) {
            webView = restoringFrom.game;
            bridge = restoringFrom.bridge;
            restoringFrom.detachGame();
            restoringFrom = null;
            bridge.bind(root, this);
            bindClient(context, LagramFwGameHelper.assetPrefix(context));
            webView.setFocusableInTouchMode(true);
            webView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            root.addView(webView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            pageReady = true;
            webView.onResume();
            webView.evaluateJavascript("window.__fwMini?.(false);window.__fwOnResume?.()", null);
            applyGameOrientation();
            enterImmersiveMode();
            pushInsetsToWeb();
            return root;
        }
        String myName = LagramFwGameHelper.getDisplayName(me, LocaleController.getString(R.string.LagramFwGameYou));
        String peerName = LagramFwGameHelper.getDisplayName(peer, LocaleController.getString(R.string.LagramFwGameContact));
        String pairId = LagramFwGameHelper.computePairId(myId, peerUserId);
        String serverUrl = LagramFwGameHelper.getServerUrl(context);
        boolean isDark = Theme.isCurrentThemeDark();

        try {
            webView = new WebView(context);
        } catch (Throwable t) {
            // Graceful fallback if Android System WebView is unavailable/updating
            root.post(this::closeSafely);
            return fragmentView;
        }

        webView.setBackgroundColor(Color.parseColor("#0b0f17"));
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setLongClickable(false);
        webView.setOnLongClickListener(v -> true);
        webView.setHapticFeedbackEnabled(false);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setLoadWithOverviewMode(false);
        settings.setUseWideViewPort(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        // Version the entire module tree, without clearing other WebViews' cache.
        final String assetPrefix = LagramFwGameHelper.assetPrefix(context);
        settings.setMixedContentMode(
                serverUrl.startsWith("ws://")
                        ? WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        : WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        );

        bindClient(context, assetPrefix);

        bridge = new LagramFwGameBridge(
                context,
                root,
                this,
                myId,
                myName,
                peerUserId,
                peerName,
                pairId,
                isDark,
                requestedLevel
        );
        webView.addJavascriptInterface(bridge, "LagramFwBridge");

        root.addView(webView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        applyGameOrientation();
        enterImmersiveMode();
        webView.loadUrl("https://" + VIRTUAL_HOST + assetPrefix + "index.html");
        return fragmentView;
    }

    private void bindClient(Context context, String assetPrefix) {
        final AssetManager assets = context.getAssets();
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri != null && VIRTUAL_HOST.equalsIgnoreCase(uri.getHost())) {
                    String path = uri.getPath();
                    return serveAsset(assets, path != null && path.startsWith(assetPrefix)
                            ? path.substring(assetPrefix.length()) : path);
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                return uri == null || !VIRTUAL_HOST.equalsIgnoreCase(uri.getHost());
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (!closing && url != null && url.startsWith("https://" + VIRTUAL_HOST)) {
                    pageReady = true;
                    syncAudioFocus();
                    pushInsetsToWeb();
                    if (gamePaused) {
                        view.evaluateJavascript("window.__fwOnPause && window.__fwOnPause();", null);
                    } else if (Build.VERSION.SDK_INT >= 29) {
                        watchThermal();
                    }
                }
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    // Prevent app crash if OS low-memory killer terminates WebView renderer
                    if (view == webView) {
                        ViewGroup parent = (ViewGroup) view.getParent();
                        if (parent != null) {
                            parent.removeView(view);
                        }
                        try {
                            view.destroy();
                        } catch (Throwable ignore) {
                            // ignore
                        }
                        webView = null;
                        closeSafely();
                    }
                    return true;
                }
                return false;
            }
        });

    }

    private WebResourceResponse serveAsset(AssetManager assets, String rawPath) {
        String rel = rawPath == null ? "index.html" : rawPath.replaceFirst("^/+", "");
        if (rel.isEmpty()) {
            rel = "index.html";
        }
        if (rel.contains("..")) {
            return new WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", null, null);
        }
        try {
            InputStream stream = assets.open(ASSET_ROOT + rel);
            String mime = guessMime(rel);
            String encoding = isBinaryMime(mime) ? null : "utf-8";
            Map<String, String> headers = new HashMap<>();
            headers.put("Cache-Control", "no-cache");
            return new WebResourceResponse(mime, encoding, 200, "OK", headers, stream);
        } catch (IOException e) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, null);
        }
    }

    private boolean isBinaryMime(String mime) {
        return mime.startsWith("image/") || mime.equals("application/octet-stream");
    }

    private String guessMime(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html")) return "text/html";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "application/javascript";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".webp")) return "image/webp";
        return "application/octet-stream";
    }

    @Override
    public void onInviteRequested(int levelNum) {
        if (closing || isFinishing() || peerUserId <= 0 || fragmentView == null || inviteSentRecently) {
            return;
        }
        inviteSentRecently = true;
        TLGen_User me = getUserConfig() != null ? getUserConfig().getCurrentUser() : null;
        String myName = LagramFwGameHelper.getDisplayName(me, "");
        String text = LagramFwGameHelper.buildInviteText(myName, levelNum);
        SendMessagesHelper.getInstance(currentAccount).sendMessage(
                SendMessagesHelper.SendMessageParams.of(text, peerUserId)
        );
        fragmentView.postDelayed(resetInviteCooldown, 2000);
    }

    @Override
    public void onMinimizeRequested() {
        if (closing || gamePaused || !pageReady || webView == null || !isLastFragment()
                || isFinishing() || getParentLayout().checkTransitionAnimation()) return;
        BaseFragment previous = getParentLayout().getBackgroundFragment();
        if (!(previous instanceof org.telegram.ui.ChatActivity) || previous.getCurrentAccount() != currentAccount) return;
        org.telegram.ui.ChatActivity chat = (org.telegram.ui.ChatActivity) previous;
        LagramFwMini mini = new LagramFwMini(chat, peerUserId, webView, bridge);
        if (!chat.acceptFwMini(mini)) return;
        closing = true;
        stopThermal();
        abandonGameAudioFocus();
        mini.attachGame();
        webView = null;
        bridge = null;
        pageReady = false;
        finishFragment(false);
    }

    @Override
    public void onCloseRequested() {
        closeSafely();
    }

    @Override
    public void onToggleOrientationRequested() {
        if (closing) {
            return;
        }
        Activity act = getParentActivity();
        if (act == null) {
            return;
        }
        int cur = act.getResources().getConfiguration().orientation;
        preferredOrientation = (cur == Configuration.ORIENTATION_LANDSCAPE)
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        applyGameOrientation();
    }

    @Override
    public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        super.onTransitionAnimationEnd(isOpen, backward);
        if (isOpen && !closing) {
            enterImmersiveMode();
            if (webView != null && pageReady) {
                webView.postDelayed(this::pushInsetsToWeb, 60);
            }
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (!closing) {
            enterImmersiveMode();
        }
        if (webView != null && pageReady && !closing) {
            webView.postDelayed(this::pushInsetsToWeb, 80);
        }
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (invoked) {
            if (closing) {
                return false;
            }
            if (webView != null && pageReady) {
                try {
                    webView.evaluateJavascript("window.__fwHandleBack ? window.__fwHandleBack() : false;", val -> {
                        if (!closing && !"true".equals(val)) {
                            closeSafely();
                        }
                    });
                    return false;
                } catch (Throwable ignore) {
                    // fall through to closeSafely
                }
            }
            closeSafely();
            return false;
        }
        return super.onBackPressed(false);
    }

    @Override
    public boolean isSwipeBackEnabled(MotionEvent event) {
        return false;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (closing) {
            return;
        }
        applyGameOrientation();
        enterImmersiveMode();
        if (webView != null) {
            gamePaused = false;
            requestGameAudioFocus(webView.getContext());
            if (fragmentView != null) fragmentView.setKeepScreenOn(true);
            webView.onResume();
            syncAudioFocus();
            if (pageReady && Build.VERSION.SDK_INT >= 29) watchThermal();
            if (pageReady) {
                try {
                    webView.evaluateJavascript("window.__fwOnResume && window.__fwOnResume();", null);
                } catch (Throwable ignore) {
                    // ignore
                }
                webView.postDelayed(this::pushInsetsToWeb, 100);
            }
        }
    }

    @Override
    public void onPause() {
        gamePaused = true;
        stopThermal();
        abandonGameAudioFocus();
        if (fragmentView != null) fragmentView.setKeepScreenOn(false);
        if (webView != null) {
            if (pageReady) {
                try {
                    webView.evaluateJavascript("window.__fwOnPause && window.__fwOnPause();", null);
                } catch (Throwable ignore) {
                    // ignore
                }
            }
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    public void onFragmentDestroy() {
        closing = true;
        pageReady = false;
        stopThermal();
        abandonGameAudioFocus();
        audioFocusRequest = null;
        audioManager = null;
        exitImmersiveMode();
        restoreOrientation();
        if (fragmentView != null) {
            fragmentView.removeCallbacks(resetInviteCooldown);
        }
        if (bridge != null) {
            bridge.release();
            bridge = null;
        }
        if (webView != null) {
            if (!beforeCloseSent) {
                beforeCloseSent = true;
                try {
                    webView.evaluateJavascript("window.__fwBeforeClose && window.__fwBeforeClose();", null);
                } catch (Throwable ignore) {
                    // ignore
                }
            }
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) {
                parent.removeView(webView);
            }
            webView.setWebViewClient(null);
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.clearHistory();
            webView.removeJavascriptInterface("LagramFwBridge");
            webView.destroy();
            webView = null;
        }
        super.onFragmentDestroy();
    }
}
