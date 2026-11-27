package io.captain.tools.ui.dialog;

import android.app.Activity;
import android.content.DialogInterface;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import io.captain.tools.R;

public class AlertProgress {

    private static final long DOUBLE_PRESS_INTERVAL = 2000;
    private final Activity activity;
    private final AlertDialog alert;
    private final TextView tvMessage;
    private final TextView tvTitle;
    private final LinearProgressIndicator progress;
    private OnCancelListener cancelListener;
    private long lastBackPressTime = 0;

    public AlertProgress(Activity activity) {
        this.activity = activity;
        View view = View.inflate(activity, R.layout.dialog_alert_progress, null);
        tvMessage = view.findViewById(R.id.tvAlertMessage);
        progress = view.findViewById(R.id.alertProgress);
        tvTitle = view.findViewById(R.id.tvAlertTitle);

        alert = new MaterialAlertDialogBuilder(activity)
                .setCancelable(false)
                .setView(view)
                .create();
        
        setupBackPressCancellation();
    }

    private void setupBackPressCancellation() {
        alert.setOnKeyListener((dialog, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                long currentTime = System.currentTimeMillis();
                if (currentTime - lastBackPressTime < DOUBLE_PRESS_INTERVAL) {
                    if (cancelListener != null) {
                        cancelListener.onCancel();
                    }
                    dismiss();
                } else {
                    lastBackPressTime = currentTime;
                    Toast.makeText(activity, activity.getString(R.string.press_again_to_exit), Toast.LENGTH_SHORT).show();
                }
                return true;
            }
            return false;
        });
    }

    public void setOnCancelListener(OnCancelListener listener) {
        this.cancelListener = listener;
    }

    public void setProgress(final int value) {
        activity.runOnUiThread(() -> {
            progress.setVisibility(View.VISIBLE);
            progress.setProgress(value);
        });
    }

    public void setMax(final int max) {
        activity.runOnUiThread(() -> progress.setMax(max));
    }

    public boolean isShowing() {
        return alert != null && alert.isShowing();
    }

    public void setTitle(final String title) {
        activity.runOnUiThread(() -> {
            if (title == null || title.isEmpty()) {
                tvTitle.setVisibility(View.GONE);
            } else {
                tvTitle.setVisibility(View.VISIBLE);
                tvTitle.setText(title);
            }
        });
    }

    public void setMessage(final String message) {
        activity.runOnUiThread(() -> {
            if (message == null || message.isEmpty()) {
                tvMessage.setVisibility(View.GONE);
            } else {
                tvMessage.setVisibility(View.VISIBLE);
                tvMessage.setText(message);
            }
        });
    }

    public void setIndeterminate(final boolean bool) {
        activity.runOnUiThread(() -> progress.setIndeterminate(bool));
    }

    public void show() {
        activity.runOnUiThread(alert::show);
    }

    public void dismiss() {
        activity.runOnUiThread(alert::dismiss);
    }

    public interface OnCancelListener {
        void onCancel();
    }
}
