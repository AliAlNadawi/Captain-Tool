package io.captain.tools.ui.dex;

import android.app.Activity;
import android.content.DialogInterface;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import io.captain.tools.R;
import io.captain.tools.ui.dex.utils.DexEditorUtil;

public class DexAlertProgress {

    private static final long DOUBLE_PRESS_INTERVAL = 2000;
    Activity activity;
    MaterialAlertDialogBuilder process;
    AlertDialog alert;
    TextView textview_mesage;
    TextView textview_title;
    LinearProgressIndicator progress;
    private OnCancelListener cancelListener;
    private long lastBackPressTime = 0;

    public DexAlertProgress(Activity activity) {
        this.activity = activity;
        process = new MaterialAlertDialogBuilder(activity);
        View view = View.inflate(activity, R.layout.dialog_elite_dex_progress, null);
        textview_mesage = view.findViewById(R.id.message);
        progress = view.findViewById(R.id.progress);
        textview_title = view.findViewById(R.id.title);

        process.setCancelable(false);
        process.setView(view);

        alert = process.create();
        setupBackPressCancellation();
    }

    private void setupBackPressCancellation() {
        alert.setOnKeyListener(new DialogInterface.OnKeyListener() {
            @Override
            public boolean onKey(DialogInterface dialog, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    long currentTime = System.currentTimeMillis();
                    if (currentTime - lastBackPressTime < DOUBLE_PRESS_INTERVAL) {
                        if (cancelListener != null) {
                            cancelListener.onCancel();
                        }
                        dismiss();
                    } else {
                        lastBackPressTime = currentTime;
                        DexEditorUtil.showMessage(activity, "Press back again to cancel");
                    }
                    return true;
                }
                return false;
            }
        });
    }

    public void setOnCancelListener(OnCancelListener listener) {
        this.cancelListener = listener;
    }

    public void setCancelable(boolean cancelable) {
        alert.setCancelable(cancelable);
    }

    public void setCanceledOnTouchOutside(boolean cancelable) {
        alert.setCanceledOnTouchOutside(cancelable);
    }

    public void setProgress(final int value) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                progress.setVisibility(View.VISIBLE);
                progress.setProgress(value);
            }
        });
    }

    public void setMax(final int max) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                progress.setMax(max);
            }
        });
    }

    public boolean isShowing() {
        return alert != null && alert.isShowing();
    }

    public void setTitle(final String title) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (title == null || title.isEmpty()) {
                    textview_title.setVisibility(View.GONE);
                } else {
                    textview_title.setVisibility(View.VISIBLE);
                    textview_title.setText(title);
                }
            }
        });
    }

    public void setMessage(final String message) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (message == null || message.isEmpty()) {
                    textview_mesage.setVisibility(View.GONE);
                } else {
                    textview_mesage.setVisibility(View.VISIBLE);
                    textview_mesage.setText(message);
                }
            }
        });
    }

    public void setProgress(final int value, final int max) {

        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                progress.setVisibility(View.VISIBLE);
                progress.setProgress(value);
                progress.setMax(max);
            }
        });
    }

    public void setIndeterminate(final boolean bool) {

        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                progress.setIndeterminate(bool);
            }
        });

    }

    public void show() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                alert.show();
            }
        });
    }

    public void dismiss() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                alert.dismiss();
            }
        });
    }

    public void setButton(int whichButton, CharSequence text, android.content.DialogInterface.OnClickListener listener) {
        process.setPositiveButton(text, listener);
        alert = process.create();
    }

    public interface OnCancelListener {
        void onCancel();
    }

}
