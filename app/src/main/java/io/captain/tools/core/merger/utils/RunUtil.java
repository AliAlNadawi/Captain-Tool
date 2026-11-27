package io.captain.tools.core.merger.utils;


import android.os.Handler;
import android.text.TextUtils;
import android.widget.Toast;

import io.captain.tools.ui.merger.ApkMergerActivity;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class RunUtil {

    private final Handler handler;
    private final ApkMergerActivity context;
    private final CharSequence msg;
    
    private static final ExecutorService executor = Executors.newCachedThreadPool();
    private static Future<?> currentTask;

    public RunUtil(Handler handler, ApkMergerActivity context, CharSequence msg) {
        this.handler = handler;
        this.context = context;
        this.msg = msg;
    }

    public static void runInBackground(Runnable runnable) {
        try {
            executor.submit(runnable);
        } catch (Exception ignored) { }
    }
    
    public static void cancelCurrentTask() {
        if (currentTask != null && !currentTask.isDone()) {
            currentTask.cancel(true);
        }
    }

    public void runInBackground(Callable<Boolean> callable) {
        currentTask = executor.submit(() -> {
            try {
                Boolean success = callable.call();

                if (success && handler != null && !TextUtils.isEmpty(msg))
                    handler.post(() -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show());
            } catch (Exception e) {
                if (context != null) {
                    context.showError(e);
                }
            }
        });
    }

    public void runInBackground(Callable<Boolean> callable, Runnable doAfter, boolean onlyIfSuccessful) {
        currentTask = executor.submit(() -> {
            try {
                boolean result = callable.call();
                if (result && handler != null) {
                    handler.post(doAfter);
                } else if (!onlyIfSuccessful && handler != null) {
                    handler.post(doAfter);
                }
            } catch (Exception e) {
                if (context != null) {
                    context.showError(e);
                }
                if (!onlyIfSuccessful && handler != null) {
                    handler.post(doAfter);
                }
            }
        });
    }
}
