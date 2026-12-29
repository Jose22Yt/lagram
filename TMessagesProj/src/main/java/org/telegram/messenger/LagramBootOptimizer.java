package org.telegram.messenger;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewTreeObserver;
import android.window.SplashScreenView;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Cold-start accelerator for Lagram:
 * 1) Background Linux page-cache prefetch of SharedPreferences and cache4.db head pages during attachBaseContext().
 * 2) Frame 0-1 GPU blur deferral gate (solid PearlV4 on Frame 0, live backdrop blur on Frame 2) to eliminate
 *    RenderThread postAndWait shader-compilation stalls during initial draw, with a safety watchdog.
 * 3) Autonomous VSYNC SplashScreen exit dissolve (125 ms, immune to Android 0x animator duration scale).
 */
public final class LagramBootOptimizer {

    private static final long BLUR_DEFER_WATCHDOG_MS = 340L;
    private static final long SPLASH_EXIT_DURATION_MS = 125L;
    private static final int PREFETCH_BUFFER_BYTES = 64 * 1024;
    private static final int CACHE_DB_PREFETCH_BYTES = 3 * 1024 * 1024;
    private static final int CACHE_WAL_PREFETCH_BYTES = 1024 * 1024;

    private static final AtomicBoolean prefetchStarted = new AtomicBoolean(false);
    private static final AtomicBoolean coldStartConsumed = new AtomicBoolean(false);

    private static volatile boolean deferFirstFrameBlur;
    private static final ArrayList<Runnable> blurUnlockListeners = new ArrayList<>(4);
    private static Handler mainHandler;

    private LagramBootOptimizer() {}

    public static void onAttachBaseContext(@NonNull Context base) {
        if (!isMainProcess(base)) {
            return;
        }
        if (!prefetchStarted.compareAndSet(false, true)) {
            return;
        }
        final Thread t = new Thread(() -> {
            final File dataDir;
            try {
                final File filesDir = base.getFilesDir();
                dataDir = filesDir != null ? filesDir.getParentFile() : null;
            } catch (Throwable ignore) {
                return;
            }
            if (dataDir != null) {
                prefetchCriticalFiles(dataDir);
            }
        }, "lagram-boot-prefetch");
        t.setDaemon(true);
        t.start();
    }

    private static boolean isMainProcess(@NonNull Context ctx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                final String proc = Application.getProcessName();
                final String pkg = ctx.getPackageName();
                return proc != null && proc.equals(pkg);
            } catch (Throwable ignore) {
                return true;
            }
        }
        return true;
    }

    private static void prefetchCriticalFiles(@NonNull File dataDir) {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        } catch (Throwable ignore) {
        }
        final byte[] buf = new byte[PREFETCH_BUFFER_BYTES];
        final File prefsDir = new File(dataDir, "shared_prefs");
        prefetchFile(new File(prefsDir, "mainconfig.xml"), 256 * 1024, buf);
        prefetchFile(new File(prefsDir, "userconfing.xml"), 128 * 1024, buf);
        prefetchFile(new File(prefsDir, "lagram_config.xml"), 128 * 1024, buf);
        prefetchFile(new File(prefsDir, "themeconfig.xml"), 256 * 1024, buf);
        prefetchFile(new File(prefsDir, "systemConfig.xml"), 64 * 1024, buf);
        prefetchFile(new File(prefsDir, "Notifications.xml"), 640 * 1024, buf);
        prefetchFile(new File(prefsDir, "drafts.xml"), 640 * 1024, buf);

        final File filesDir = new File(dataDir, "files");
        prefetchFile(new File(filesDir, "cache4.db"), CACHE_DB_PREFETCH_BYTES, buf);
        prefetchFile(new File(filesDir, "cache4.db-wal"), CACHE_WAL_PREFETCH_BYTES, buf);
    }

    private static void prefetchFile(@NonNull File file, int maxBytes, @NonNull byte[] buf) {
        if (coldStartConsumed.get() || !file.isFile()) {
            return;
        }
        int remaining = maxBytes;
        try (FileInputStream fis = new FileInputStream(file)) {
            while (remaining > 0 && !coldStartConsumed.get()) {
                final int toRead = Math.min(buf.length, remaining);
                final int read = fis.read(buf, 0, toRead);
                if (read <= 0) {
                    break;
                }
                remaining -= read;
            }
        } catch (Throwable ignore) {
        }
    }

    /**
     * Arms the one-shot Frame 0-1 GPU blur deferral gate on cold launch and schedules unlock on Frame 2
     * (plus reportFullyDrawn()), backed by a safety watchdog.
     */
    public static void onLaunchActivityColdStart(@NonNull Activity activity, @NonNull View rootView) {
        if (!coldStartConsumed.compareAndSet(false, true)) {
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            scheduleReportFullyDrawn(activity, rootView);
            return;
        }
        deferFirstFrameBlur = true;
        final Handler h = getMainHandler();
        final ViewTreeObserver.OnDrawListener[] holder = new ViewTreeObserver.OnDrawListener[1];
        final Runnable watchdog = () -> {
            final ViewTreeObserver.OnDrawListener pending = holder[0];
            holder[0] = null;
            if (pending != null) {
                final ViewTreeObserver cur = rootView.getViewTreeObserver();
                if (cur != null && cur.isAlive()) {
                    cur.removeOnDrawListener(pending);
                }
            }
            unlockFirstFrameBlur(activity);
        };
        // A busy onCreate can consume the entire timeout before the first traversal.
        h.post(() -> {
            if (deferFirstFrameBlur) {
                h.postDelayed(watchdog, BLUR_DEFER_WATCHDOG_MS);
            }
        });

        final ViewTreeObserver vto = rootView.getViewTreeObserver();
        if (vto != null && vto.isAlive()) {
            holder[0] = () -> {
                final ViewTreeObserver.OnDrawListener self = holder[0];
                if (self == null) {
                    return;
                }
                holder[0] = null;
                h.post(() -> {
                    final ViewTreeObserver cur = rootView.getViewTreeObserver();
                    if (cur != null && cur.isAlive()) {
                        cur.removeOnDrawListener(self);
                    }
                    // Wait 1 extra VSYNC so Frame 0 finishes submitting to RenderThread cleanly before enabling live blur.
                    Choreographer.getInstance().postFrameCallback(frameTimeNanos -> {
                        h.removeCallbacks(watchdog);
                        unlockFirstFrameBlur(activity);
                    });
                });
            };
            vto.addOnDrawListener(holder[0]);
        }
    }

    private static void scheduleReportFullyDrawn(@NonNull Activity activity, @NonNull View rootView) {
        rootView.post(() -> {
            try {
                if (!activity.isFinishing() && !activity.isDestroyed()) {
                    activity.reportFullyDrawn();
                }
            } catch (Throwable ignore) {
            }
        });
    }

    public static boolean isDeferringFirstFrameBlur() {
        return deferFirstFrameBlur;
    }

    public static void registerBlurUnlockListener(@NonNull Runnable listener) {
        if (!deferFirstFrameBlur) {
            listener.run();
            return;
        }
        if (!blurUnlockListeners.contains(listener)) {
            blurUnlockListeners.add(listener);
        }
    }

    private static void unlockFirstFrameBlur(@NonNull Activity activity) {
        if (!deferFirstFrameBlur) {
            return;
        }
        deferFirstFrameBlur = false;
        if (!blurUnlockListeners.isEmpty()) {
            final ArrayList<Runnable> pending = new ArrayList<>(blurUnlockListeners);
            blurUnlockListeners.clear();
            for (int i = 0, n = pending.size(); i < n; i++) {
                try {
                    pending.get(i).run();
                } catch (Throwable ignore) {
                }
            }
        }
        try {
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                activity.reportFullyDrawn();
            }
        } catch (Throwable ignore) {
        }
    }

    /**
     * Installs the autonomous 125 ms VSYNC dissolve + subtle 1.00 -> 1.045 scale lift on Android 12+,
     * isolating {@link SplashScreenView} in an inner helper so ART verification stays clean on API 23-30.
     */
    public static void installSplashExit(@NonNull Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Api31Splash.install(activity);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private static final class Api31Splash {
        static void install(@NonNull Activity activity) {
            activity.getSplashScreen().setOnExitAnimationListener(Api31Splash::animateSplashExit);
        }

        static void animateSplashExit(@NonNull SplashScreenView splashScreenView) {
        try {
            final long startMs = SystemClock.uptimeMillis();
            final boolean[] finished = new boolean[1];
            final int prevLayer = splashScreenView.getLayerType();
            splashScreenView.setLayerType(View.LAYER_TYPE_HARDWARE, null);

            final Runnable cleanup = () -> {
                if (finished[0]) {
                    return;
                }
                finished[0] = true;
                try {
                    splashScreenView.setLayerType(prevLayer, null);
                } catch (Throwable ignore) {
                }
                try {
                    splashScreenView.remove();
                } catch (Throwable ignore) {
                }
            };

            splashScreenView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(@NonNull View v) {}

                @Override
                public void onViewDetachedFromWindow(@NonNull View v) {
                    finished[0] = true;
                }
            });

            final Choreographer choreographer = Choreographer.getInstance();
            final Choreographer.FrameCallback[] cb = new Choreographer.FrameCallback[1];
            cb[0] = frameTimeNanos -> {
                if (finished[0] || !splashScreenView.isAttachedToWindow()) {
                    cleanup.run();
                    return;
                }
                final float raw = Math.min(1f, Math.max(0f,
                        (SystemClock.uptimeMillis() - startMs) / (float) SPLASH_EXIT_DURATION_MS));
                final float inv = 1f - raw;
                final float eased = 1f - inv * inv * inv; // cubic ease-out
                splashScreenView.setAlpha(1f - eased);
                final float scale = 1f + 0.045f * eased;
                splashScreenView.setScaleX(scale);
                splashScreenView.setScaleY(scale);
                if (raw >= 1f) {
                    cleanup.run();
                } else {
                    choreographer.postFrameCallback(cb[0]);
                }
            };
            choreographer.postFrameCallback(cb[0]);
        } catch (Throwable ignore) {
            try {
                splashScreenView.remove();
            } catch (Throwable ignore2) {
            }
        }
        }
    }

    private static Handler getMainHandler() {
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        return mainHandler;
    }
}
