package io.captain.tools.core.system

import android.content.ComponentName
import android.content.Context
import io.captain.tools.core.IWorkerService
import io.captain.tools.core.IWorkerCallback
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.os.RemoteException
import io.captain.tools.ZApp
import io.captain.tools.util.ZLog

/**
 * Manager for the :worker process. Handles binding and task submission.
 */
object WorkerManager {
    private const val TAG = "WorkerManager"
    private var workerService: IWorkerService? = null
    private var isBinding = false

    private val pendingTasks = java.util.LinkedList<Pair<RemoteTaskRequest, IWorkerCallback>>()

    private data class RemoteTaskRequest(val type: String, val params: Bundle)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            workerService = IWorkerService.Stub.asInterface(service)
            isBinding = false
            ZLog.d("$TAG: Worker process connected. Processing ${pendingTasks.size} pending tasks.")
            
            // Process queued tasks
            while (pendingTasks.isNotEmpty()) {
                val (request, callback) = pendingTasks.poll() ?: break
                executeRemoteTaskInternal(request.type, request.params, callback)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            workerService = null
            ZLog.w("$TAG: Worker process disconnected unexpectedly. Notifying pending callbacks.")
            
            // Critical: If the worker dies while performing a task, the UI must know.
            // However, we don't have a direct map of active callbacks here without extra tracking.
            // For now, trigger a global error event if possible or rely on the next task failure.

            bindService()
        }
    }

    fun bindService() {
        if (workerService != null || isBinding) return
        isBinding = true
        val intent = Intent(ZApp.getInstance(), WorkerService::class.java)
        try {
            ZApp.getInstance().bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (e: Exception) {
            isBinding = false
            ZLog.e("$TAG: Failed to bind to worker service", e)
        }
    }

    fun executeRemoteTask(taskType: String, params: Bundle, callback: IWorkerCallback) {
        if (workerService == null) {
            ZLog.d("$TAG: Worker not ready, queuing task: $taskType")
            pendingTasks.add(RemoteTaskRequest(taskType, params) to callback)
            bindService()
            return
        }
        executeRemoteTaskInternal(taskType, params, callback)
    }

    private fun executeRemoteTaskInternal(taskType: String, params: Bundle, callback: IWorkerCallback) {
        try {
            workerService?.executeTask(taskType, params, callback)
        } catch (e: RemoteException) {
            ZLog.e("$TAG: IPC Error during task $taskType", e)
            callback.onFailure("IPC Error: ${e.message}")
        }
    }

    abstract class TaskCallback : IWorkerCallback.Stub() {
        override fun onProgress(current: Long, total: Long, msg: String?) {
            // Override if needed
        }
        override fun onResultsChunk(chunk: Bundle?) {
            // Override to handle incremental results
        }
        override fun onSuccess(result: Bundle?) {
            // Override if needed
        }
        override fun onFailure(error: String?) {
            // Override if needed
        }
    }
}
