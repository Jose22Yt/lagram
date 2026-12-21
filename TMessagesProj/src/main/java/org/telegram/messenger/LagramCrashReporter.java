package org.telegram.messenger;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Process;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.ui.lagram.LagramCrashActivity;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.GlassSettings;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Native Lagram crash & diagnostics recorder.
 * Captures uncaught exceptions, non-fatal shader/rendering warnings, and active Lagram/Glass state
 * so errors can be copied in one tap from the isolated :lagram_crash viewer activity.
 */
public final class LagramCrashReporter {

    public static final String CRASH_PROCESS_SUFFIX = ":lagram_crash";
    private static final String CRASH_FILE_NAME = "lagram_last_crash.txt";
    private static final String PENDING_FLAG_NAME = "lagram_pending_crash.flag";
    private static final int MAX_EVENTS = 48;

    private static final long[] eventTimestamps = new long[MAX_EVENTS];
    private static final String[] eventTags = new String[MAX_EVENTS];
    private static final String[] eventDetails = new String[MAX_EVENTS];
    private static int eventHead = 0;
    private static int eventCount = 0;

    private static volatile boolean installed;
    private static volatile boolean pendingCrashChecked;
    private static volatile Context appContext;
    private static volatile String lastScreenName = "Unknown";

    private LagramCrashReporter() {
    }

    public static boolean isCrashProcess(@Nullable Context context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                String proc = Application.getProcessName();
                if (proc != null) {
                    return proc.endsWith(CRASH_PROCESS_SUFFIX);
                }
            }
            if (context != null) {
                ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) {
                    int pid = Process.myPid();
                    List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
                    if (procs != null) {
                        for (ActivityManager.RunningAppProcessInfo info : procs) {
                            if (info.pid == pid && info.processName != null) {
                                return info.processName.endsWith(CRASH_PROCESS_SUFFIX);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        return false;
    }

    public static void install(@NonNull Context context) {
        if (installed) {
            return;
        }
        installed = true;
        appContext = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                handleUncaughtException(thread, throwable);
            } catch (Throwable ignore) {
            } finally {
                if (previous != null) {
                    previous.uncaughtException(thread, throwable);
                } else {
                    Process.killProcess(Process.myPid());
                    System.exit(10);
                }
            }
        });
        logEvent("Boot", "LagramCrashReporter installed (API " + Build.VERSION.SDK_INT + ")");
    }

    public static void setLastScreen(@Nullable String screenName) {
        if (!TextUtils.isEmpty(screenName)) {
            lastScreenName = screenName;
        }
    }

    public static synchronized void logEvent(@NonNull String tag, @NonNull String detail) {
        // Store raw epoch ms to avoid initializing ICU/SimpleDateFormat on the main thread during cold start.
        eventTimestamps[eventHead] = System.currentTimeMillis();
        eventTags[eventHead] = tag;
        eventDetails[eventHead] = detail;
        eventHead = (eventHead + 1) % MAX_EVENTS;
        if (eventCount < MAX_EVENTS) {
            eventCount++;
        }
    }

    public static void logNonFatal(@NonNull String tag, @NonNull String contextMsg, @Nullable Throwable t) {
        String msg = contextMsg;
        if (t != null) {
            msg += " -> " + t.getClass().getSimpleName() + ": " + t.getMessage();
        }
        logEvent(tag, msg);
        if (t != null) {
            FileLog.e("[Lagram/" + tag + "] " + contextMsg, t);
        }
    }

    private static void handleUncaughtException(@Nullable Thread thread, @Nullable Throwable throwable) {
        final Context ctx = appContext;
        if (ctx == null) {
            return;
        }
        final String threadName = thread != null ? thread.getName() : "unknown";
        final String report = buildReport(ctx, "CRASH INESPERADO (" + threadName + ")", throwable);
        writeFile(new File(ctx.getFilesDir(), CRASH_FILE_NAME), report);
        writeFile(new File(ctx.getFilesDir(), PENDING_FLAG_NAME), "1");

        try {
            Intent intent = new Intent(ctx, LagramCrashActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            intent.putExtra(LagramCrashActivity.EXTRA_REPORT, clampForBinder(report));
            intent.putExtra(LagramCrashActivity.EXTRA_IS_CRASH, true);
            ctx.startActivity(intent);
        } catch (Throwable ignore) {
            // Fallback: LaunchActivity.onResume() will read PENDING_FLAG_NAME on next launch.
        }
    }

    private static final int MAX_BINDER_REPORT_CHARS = 48_000;

    private static String clampForBinder(@Nullable String text) {
        if (text == null || text.length() <= MAX_BINDER_REPORT_CHARS) {
            return text;
        }
        return text.substring(0, MAX_BINDER_REPORT_CHARS) + "\n\n... [truncado por límite IPC; ver archivo completo]";
    }

    public static void clearPendingFlag(@Nullable Context context) {
        if (context == null) {
            return;
        }
        try {
            //noinspection ResultOfMethodCallIgnored
            new File(context.getFilesDir(), PENDING_FLAG_NAME).delete();
        } catch (Throwable ignore) {
        }
    }

    public static void checkAndShowPendingCrash(@Nullable Activity activity) {
        if (activity == null || pendingCrashChecked) {
            return;
        }
        pendingCrashChecked = true;
        final Context appCtx = activity.getApplicationContext();
        final java.lang.ref.WeakReference<Activity> activityRef = new java.lang.ref.WeakReference<>(activity);
        Utilities.globalQueue.postRunnable(() -> {
            try {
                File flag = new File(appCtx.getFilesDir(), PENDING_FLAG_NAME);
                if (!flag.exists()) {
                    return;
                }
                // Clear flag immediately to avoid any loop
                //noinspection ResultOfMethodCallIgnored
                flag.delete();
                final String saved = readLastCrash(appCtx);
                if (TextUtils.isEmpty(saved)) {
                    return;
                }
                AndroidUtilities.runOnUIThread(() -> {
                    try {
                        Activity act = activityRef.get();
                        if (act == null || act.isFinishing() || act.isDestroyed()) {
                            return;
                        }
                        Intent intent = new Intent(act, LagramCrashActivity.class);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        intent.putExtra(LagramCrashActivity.EXTRA_REPORT, clampForBinder(saved));
                        intent.putExtra(LagramCrashActivity.EXTRA_IS_CRASH, true);
                        act.startActivity(intent);
                    } catch (Throwable ignore) {
                    }
                });
            } catch (Throwable ignore) {
            }
        });
    }

    public static void openDiagnosticsViewer(@Nullable Context context) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        final boolean wasActivity = context instanceof Activity;
        final java.lang.ref.WeakReference<Context> ctxRef = new java.lang.ref.WeakReference<>(context);
        Utilities.globalQueue.postRunnable(() -> {
            try {
                final String lastCrash = readLastCrash(appCtx);
                AndroidUtilities.runOnUIThread(() -> {
                    try {
                        Context target = ctxRef.get();
                        if (wasActivity && target == null) {
                            return;
                        }
                        if (target instanceof Activity && (((Activity) target).isFinishing() || ((Activity) target).isDestroyed())) {
                            return;
                        }
                        if (target == null) {
                            target = appCtx;
                        }
                        StringBuilder sb = new StringBuilder();
                        sb.append(buildReport(target, "DIAGNÓSTICO EN VIVO DE LAGRAM", null));
                        if (!TextUtils.isEmpty(lastCrash)) {
                            sb.append("\n\n================ ÚLTIMO CRASH REGISTRADO ================\n");
                            sb.append(lastCrash);
                        }
                        Intent intent = new Intent(target, LagramCrashActivity.class);
                        if (!(target instanceof Activity)) {
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        }
                        intent.putExtra(LagramCrashActivity.EXTRA_REPORT, clampForBinder(sb.toString()));
                        intent.putExtra(LagramCrashActivity.EXTRA_IS_CRASH, false);
                        target.startActivity(intent);
                    } catch (Throwable t) {
                        FileLog.e(t);
                    }
                });
            } catch (Throwable t) {
                FileLog.e(t);
            }
        });
    }

    @Nullable
    public static String readLastCrash(@NonNull Context context) {
        File f = new File(context.getFilesDir(), CRASH_FILE_NAME);
        if (!f.exists()) {
            return null;
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString().trim();
        } catch (Throwable ignore) {
            return null;
        }
    }

    public static void clearLastCrash(@NonNull Context context) {
        try {
            //noinspection ResultOfMethodCallIgnored
            new File(context.getFilesDir(), CRASH_FILE_NAME).delete();
            //noinspection ResultOfMethodCallIgnored
            new File(context.getFilesDir(), PENDING_FLAG_NAME).delete();
        } catch (Throwable ignore) {
        }
    }

    /**
     * Safe-mode recovery callable even from the isolated :lagram_crash process:
     * turns off Blur and Liquid Glass in mainconfig so a rendering crash never traps the user.
     */
    public static void disableGlassAndBlurSafeMode(@NonNull Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences("mainconfig", Context.MODE_PRIVATE);
            int value = prefs.getInt("lite_mode6", -1);
            if (value == -1) {
                value = LiteMode.PRESET_HIGH;
            }
            int updated = value & ~LiteMode.FLAG_CHAT_BLUR & ~LiteMode.FLAG_LIQUID_GLASS;
            prefs.edit().putInt("lite_mode6", updated).apply();
        } catch (Throwable ignore) {
        }
    }

    @NonNull
    public static String buildReport(@NonNull Context context, @NonNull String title, @Nullable Throwable error) {
        StringBuilder sb = new StringBuilder(2048);
        String now = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        sb.append("=== LAGRAM DIAGNOSTICS REPORT ===\n");
        sb.append("Tipo: ").append(title).append('\n');
        sb.append("Fecha: ").append(now).append('\n');
        sb.append("App: Lagram ").append(BuildVars.BUILD_VERSION_STRING).append("\n");
        sb.append("Dispositivo: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" | Android ").append(Build.VERSION.RELEASE)
                .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        if (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) {
            sb.append("ABI: ").append(Build.SUPPORTED_ABIS[0]).append('\n');
        }
        sb.append("Última pantalla: ").append(lastScreenName).append('\n');

        try {
            GlassSettings gs = GlassEngine.getCurrentGlassSettings();
            sb.append("Glass/Blur: blur=").append(gs != null && gs.isBlurEnabled)
                    .append(", liquidGlass=").append(gs != null && gs.isLiquidGlassEnabled)
                    .append(", glassTuningV=").append(LagramConfig.liquidGlassTuningVersion)
                    .append('\n');
            sb.append("Perfil V2: enabled=").append(LagramConfig.profileV2Enabled)
                    .append(", circularBtns=").append(LagramConfig.profileCircularButtons)
                    .append(", rimStyle=").append(LagramConfig.profileRimStyle)
                    .append(", giftBubbles=").append(LagramConfig.profileFloatingGiftBubbles)
                    .append('\n');
            sb.append("Rendimiento: perfClass=").append(SharedConfig.getDevicePerformanceClass())
                    .append(", forcePerf=").append(LagramConfig.forcePerformanceClass)
                    .append('\n');
        } catch (Throwable ignore) {
        }

        if (error != null) {
            sb.append("\n--- EXCEPCIÓN Y STACK TRACE ---\n");
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            error.printStackTrace(pw);
            pw.flush();
            sb.append(sw.toString());
        }

        sb.append("\n--- EVENTOS RECIENTES DE LAGRAM ---\n");
        synchronized (LagramCrashReporter.class) {
            if (eventCount == 0) {
                sb.append("(sin eventos registrados)\n");
            } else {
                SimpleDateFormat eventFmt = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
                Date tmpDate = new Date();
                int start = (eventHead - eventCount + MAX_EVENTS) % MAX_EVENTS;
                for (int i = 0; i < eventCount; i++) {
                    int idx = (start + i) % MAX_EVENTS;
                    String tag = eventTags[idx];
                    String detail = eventDetails[idx];
                    if (tag != null && detail != null) {
                        tmpDate.setTime(eventTimestamps[idx]);
                        sb.append(eventFmt.format(tmpDate)).append(" [").append(tag).append("] ").append(detail).append('\n');
                    }
                }
            }
        }
        return sb.toString();
    }

    private static void writeFile(@NonNull File file, @NonNull String content) {
        try (FileOutputStream fos = new FileOutputStream(file, false)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } catch (Throwable ignore) {
        }
    }
}
