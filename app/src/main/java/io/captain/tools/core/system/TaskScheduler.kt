package io.captain.tools.core.system

import android.os.Handler
import android.os.Looper
import io.captain.tools.util.ZLog
import kotlinx.coroutines.*
import java.lang.ref.WeakReference
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Smart background task scheduler powered by Kotlin Coroutines.
 * Optimized for high-concurrency Android APK operations.
 */
object TaskScheduler {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        ZLog.e("TaskScheduler: Uncaught exception in coroutine scope", throwable)
    }
    private val schedulerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)
    private val activeTasks = AtomicInteger(0)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val tasksByTag = ConcurrentHashMap<String, MutableSet<Task>>()

    enum class Priority(val value: Int) {
        CRITICAL(0), // Save, Build
        HIGH(1),     // Search, Index
        LOW(2);      // Pre-parsing, Caching
    }

    abstract class Task @JvmOverloads constructor(
        val name: String,
        val priority: Priority,
        val tag: String? = null
    ) : Runnable, Comparable<Task> {
        
        private val timestamp = System.currentTimeMillis()
        private val taskId = idGenerator.incrementAndGet()
        private val _isCancelled = AtomicBoolean(false)
        private var lifecycleRef: WeakReference<Any>? = null
        
        // Internal job to track coroutine execution
        internal var job: Job? = null

        companion object {
            private val idGenerator = AtomicLong(0)
        }

        fun bind(lifecycleObject: Any): Task {
            this.lifecycleRef = WeakReference(lifecycleObject)
            return this
        }

        protected fun isLifecycleAlive(): Boolean {
            return lifecycleRef == null || lifecycleRef?.get() != null
        }

        fun runOnUiThread(r: Runnable) {
            runOnMain {
                if (isLifecycleAlive() && !isCancelled()) {
                    r.run()
                }
            }
        }

        fun cancel() {
            _isCancelled.set(true)
            job?.cancel()
        }

        fun isCancelled(): Boolean = _isCancelled.get()

        override fun compareTo(other: Task): Int {
            return if (this.priority != other.priority) {
                this.priority.value.compareTo(other.priority.value)
            } else {
                this.timestamp.compareTo(other.timestamp)
            }
        }

        @Throws(Exception::class)
        abstract fun onExecute()
        
        open fun onError(e: Exception) {}
        open fun onFinished() {}

        override fun run() {
            if (isCancelled()) {
                activeTasks.decrementAndGet()
                removeTaskFromMap(this)
                return
            }

            try {
                onExecute()
            } catch (e: Exception) {
                if (!isCancelled()) {
                    ZLog.e("Task #$taskId ($name) failed", e)
                    onError(e)
                }
            } finally {
                onFinished()
                activeTasks.decrementAndGet()
                removeTaskFromMap(this)
            }
        }
    }

    @JvmStatic
    fun submit(task: Task) {
        if (task.tag != null) {
            tasksByTag.getOrPut(task.tag) { Collections.newSetFromMap(ConcurrentHashMap()) }.add(task)
        }
        
        activeTasks.incrementAndGet()
        
        // Launch using Coroutines but keeping Task object for legacy Java compatibility
        task.job = schedulerScope.launch(
            when(task.priority) {
                Priority.CRITICAL -> Dispatchers.IO
                else -> Dispatchers.Default
            }
        ) {
            task.run()
        }
    }

    @JvmStatic
    fun cancelByTag(tag: String?) {
        if (tag == null) return
        tasksByTag.remove(tag)?.forEach { it.cancel() }
    }

    @JvmStatic
    fun isBusy(): Boolean = activeTasks.get() > 0

    @JvmStatic
    fun runOnMain(r: Runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try { r.run() } catch (e: Exception) { ZLog.e("UI Thread Crash", e) }
        } else {
            mainHandler.post {
                try { r.run() } catch (e: Exception) { ZLog.e("UI Thread Crash", e) }
            }
        }
    }

    // DSL-like helper for Kotlin
    fun runOnMain(block: () -> Unit) {
        runOnMain(Runnable { block() })
    }

    private fun removeTaskFromMap(task: Task) {
        task.tag?.let { tag ->
            val set = tasksByTag[tag]
            set?.remove(task)
            if (set?.isEmpty() == true) tasksByTag.remove(tag)
        }
    }
}
