package org.telegram.ui.lagram;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.LagramCrashReporter;

/**
 * Lightweight isolated crash & diagnostics viewer running in :lagram_crash.
 * Zero dependency on Telegram native libs, Theme, or Blur/Glass so it always opens cleanly.
 */
public class LagramCrashActivity extends Activity {

    public static final String EXTRA_REPORT = "lagram_crash_report";
    public static final String EXTRA_IS_CRASH = "lagram_is_crash";

    private String reportText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(0xFF0E1117);
            getWindow().setNavigationBarColor(0xFF0E1117);
        }

        reportText = getIntent() != null ? getIntent().getStringExtra(EXTRA_REPORT) : null;
        final boolean isCrash = getIntent() != null && getIntent().getBooleanExtra(EXTRA_IS_CRASH, false);
        if (isCrash) {
            // Crash viewer is already on screen; clear pending flag so tapping Restart won't re-open it.
            LagramCrashReporter.clearPendingFlag(this);
        }
        if (TextUtils.isEmpty(reportText)) {
            reportText = LagramCrashReporter.readLastCrash(this);
        }
        if (TextUtils.isEmpty(reportText)) {
            reportText = "No hay registros de errores recientes en Lagram.";
        }

        final float density = getResources().getDisplayMetrics().density;
        final int pad = Math.round(16 * density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0E1117);
        final int defaultTopPad = Math.round(28 * density);
        root.setPadding(pad, defaultTopPad, pad, pad);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                final int topInset = Math.max(defaultTopPad, insets.getSystemWindowInsetTop() + Math.round(12 * density));
                final int bottomInset = Math.max(pad, insets.getSystemWindowInsetBottom() + pad);
                v.setPadding(pad + insets.getSystemWindowInsetLeft(), topInset, pad + insets.getSystemWindowInsetRight(), bottomInset);
                return insets;
            });
        }

        // Title
        TextView titleView = new TextView(this);
        titleView.setText(isCrash ? "Lagram detectó un cierre inesperado" : "Diagnóstico y logs de Lagram");
        titleView.setTextColor(0xFFFFFFFF);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(titleView);

        TextView subtitleView = new TextView(this);
        subtitleView.setText(isCrash
                ? "Copia este registro exacto para diagnosticar y corregir el fallo. Si el cierre ocurrió al activar Glass o desenfoque, puedes desactivarlos en modo seguro."
                : "Estado actual de Lagram, eventos internos recientes y último cierre registrado.");
        subtitleView.setTextColor(0xFF9BA7B8);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Math.round(6 * density);
        subLp.bottomMargin = Math.round(12 * density);
        root.addView(subtitleView, subLp);

        // Scrollable monospace log container
        ScrollView scrollView = new ScrollView(this);
        GradientDrawable logBg = new GradientDrawable();
        logBg.setColor(0xFF161B22);
        logBg.setCornerRadius(14 * density);
        logBg.setStroke(Math.max(1, Math.round(density)), 0xFF2B3442);
        scrollView.setBackground(logBg);
        int innerPad = Math.round(12 * density);
        scrollView.setPadding(innerPad, innerPad, innerPad, innerPad);

        TextView logText = new TextView(this);
        logText.setText(reportText);
        logText.setTextColor(0xFFE6EDF3);
        logText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        logText.setTypeface(Typeface.MONOSPACE);
        logText.setTextIsSelectable(true);
        scrollView.addView(logText);

        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(scrollView, scrollLp);

        // Primary action row: Copy + Share
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams row1Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        row1Lp.topMargin = Math.round(12 * density);
        root.addView(row1, row1Lp);

        TextView copyBtn = makeButton("Copiar log", 0xFF2F81F7, 0xFFFFFFFF, density);
        copyBtn.setOnClickListener(v -> copyToClipboard());
        LinearLayout.LayoutParams btnLp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btnLp1.rightMargin = Math.round(8 * density);
        row1.addView(copyBtn, btnLp1);

        TextView shareBtn = makeButton("Compartir", 0xFF21262D, 0xFFE6EDF3, density);
        shareBtn.setOnClickListener(v -> shareLog());
        LinearLayout.LayoutParams btnLp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row1.addView(shareBtn, btnLp2);

        // Safe-mode Glass/Blur disable button when crash occurred
        if (isCrash) {
            TextView safeBtn = makeButton("Desactivar Glass/Blur y reiniciar", 0xFFD29922, 0xFF0E1117, density);
            safeBtn.setOnClickListener(v -> {
                LagramCrashReporter.disableGlassAndBlurSafeMode(this);
                Toast.makeText(this, "Glass y desenfoque desactivados. Reiniciando Lagram...", Toast.LENGTH_SHORT).show();
                restartApp();
            });
            LinearLayout.LayoutParams safeLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            safeLp.topMargin = Math.round(8 * density);
            root.addView(safeBtn, safeLp);
        }

        // Bottom row: Restart or Close
        TextView closeBtn = makeButton(isCrash ? "Reiniciar Lagram" : "Cerrar", 0xFF30363D, 0xFFFFFFFF, density);
        closeBtn.setOnClickListener(v -> {
            if (isCrash) {
                restartApp();
            } else {
                finish();
            }
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        closeLp.topMargin = Math.round(8 * density);
        root.addView(closeBtn, closeLp);

        setContentView(root);
    }

    private TextView makeButton(String label, int bgColor, int textColor, float density) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        int pv = Math.round(12 * density);
        int ph = Math.round(14 * density);
        btn.setPadding(ph, pv, ph, pv);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(12 * density);
        btn.setBackground(bg);
        btn.setClickable(true);
        btn.setFocusable(true);
        return btn;
    }

    private void copyToClipboard() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Lagram Crash Log", reportText));
                Toast.makeText(this, "Log copiado al portapapeles", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignore) {
        }
    }

    private void shareLog() {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, "Lagram Crash Log");
            send.putExtra(Intent.EXTRA_TEXT, reportText);
            startActivity(Intent.createChooser(send, "Compartir log de Lagram"));
        } catch (Throwable ignore) {
        }
    }

    private void restartApp() {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(launch);
            }
        } catch (Throwable ignore) {
        }
        finish();
    }
}
