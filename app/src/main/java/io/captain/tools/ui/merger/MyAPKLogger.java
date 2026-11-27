package io.captain.tools.ui.merger;

import android.view.View;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import com.reandroid.apk.APKLogger;

public class MyAPKLogger implements APKLogger {
    private final ApkMergerActivity mainActivity;
    private final TextView logField;
    private final NestedScrollView scrollView;

    MyAPKLogger(ApkMergerActivity mainActivity, TextView logField, NestedScrollView scrollView) {
        this.mainActivity = mainActivity;
        this.logField = logField;
        this.scrollView = scrollView;
    }

    @Override
    public void logMessage(String s) {
        if (mainActivity.logEnabled) {
            String friendlyMessage = getFriendlyMessage(s);
            if (friendlyMessage != null) {
                mainActivity.getHandler().post(() -> {
                    if (logField != null) {
                        logField.append(new StringBuilder(friendlyMessage).append('\n'));
                    }
                    if (scrollView != null) {
                        scrollView.post(() -> scrollView.fullScroll(android.view.View.FOCUS_DOWN));
                    }
                });
            }
        }
    }

    private String getFriendlyMessage(String raw) {
        if (raw == null) return null;
        
        // Filter out highly technical messages
        if (raw.startsWith("MIME Type") || raw.startsWith("/") || raw.contains("modules:") || raw.contains("0x")) {
            return null;
        }

        // Map specific technical triggers to friendly strings
        if (raw.contains("Searching APK")) return mainActivity.getRss().getString(io.captain.tools.R.string.merger_searching);
        if (raw.contains("Sanitizing manifest")) return mainActivity.getRss().getString(io.captain.tools.R.string.merger_status_optimizing);
        if (raw.contains("Saving")) return mainActivity.getRss().getString(io.captain.tools.R.string.merger_status_merging);
        if (raw.contains("Signing")) return mainActivity.getRss().getString(io.captain.tools.R.string.merger_signing);
        if (raw.contains("Found modules")) return mainActivity.getRss().getString(io.captain.tools.R.string.merger_status_working);
        if (raw.contains("Removed-element")) return mainActivity.getRss().getString(io.captain.tools.R.string.merger_status_almost_done);

        return raw; // Fallback for messages that are already translated/friendly
    }

    @Override
    public void logError(String s, Throwable throwable) {
        mainActivity.showError(throwable);
    }

    @Override
    public void logVerbose(String s) {
        logMessage(s);
    }

    public void logMessage(int resourceId) {
        if (mainActivity.logEnabled) logMessage(mainActivity.getRss().getString(resourceId));
    }
}
