package io.captain.tools.core;

import android.os.Bundle;
import io.captain.tools.core.IWorkerCallback;

interface IWorkerService {
    void executeTask(String taskType, in Bundle params, IWorkerCallback callback);
    void cancelTask(long taskId);
}
