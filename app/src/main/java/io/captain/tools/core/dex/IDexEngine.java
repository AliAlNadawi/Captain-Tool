package io.captain.tools.core.dex;

/**
 * Standard contract for heavy DEX operations.
 * Supports cancellation, progress reporting, and error handling.
 */
public interface IDexEngine {

    interface ProgressListener {
        void onProgress(int current, int total, String message);
        void onSuccess(Object result);
        void onFailure(Exception e);
    }

    /**
     * Checks if the operation should stop.
     */
    boolean isCancelled();
}
