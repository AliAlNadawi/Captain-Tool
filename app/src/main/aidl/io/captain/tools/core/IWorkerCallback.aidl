package io.captain.tools.core;

import android.os.Bundle;

interface IWorkerCallback {
    void onProgress(long current, long total, String msg);
    void onResultsChunk(in Bundle chunk);
    void onSuccess(in Bundle result);
    void onFailure(String error);
}
