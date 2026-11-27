package io.captain.tools.core.system.telemetry

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import io.captain.tools.ZApp
import io.captain.tools.core.system.TaskScheduler
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicInteger

/**
 * Industrial-grade Telemetry & Diagnostics Core for Captain Tools.
 * Maintains an in-memory high-speed circular ring buffer (Zero Disk I/O overhead).
 */
object TelemetryManager {

    private const val MAX_EVENTS = 1000
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    // Performance Baselines
    private var appStartTimeMillis: Long = System.currentTimeMillis()
    private var appStartUptimeMillis: Long = SystemClock.uptimeMillis()
    private var coldStartTimeMs: Long = -1L
    private var isColdStartComplete = false

    // Telemetry Categories
    enum class Category(val tag: String, val icon: String) {
        BOOT("BOOT", "🚀"),
        LIFECYCLE("LIFECYCLE", "🔄"),
        EXPLORER("EXPLORER", "📂"),
        SCROLL("SCROLL", "🖱️"),
        EDITOR("EDITOR", "📝"),
        SYNTAX("SYNTAX", "🎨"),
        APK_STUDIO("APK_STUDIO", "🛠️"),
        MERGER("MERGER", "📦"),
        APPS("APPS", "📱"),
        DEBLOATER("DEBLOATER", "🗑️"),
        CLEANER("CLEANER", "🧹"),
        VIDEO("VIDEO", "🎬"),
        ERROR("ERROR", "❌"),
        GENERAL("GENERAL", "ℹ️")
    }

    data class TelemetryEvent(
        val timestamp: Long = System.currentTimeMillis(),
        val relativeUptimeMs: Long = SystemClock.uptimeMillis() - appStartUptimeMillis,
        val category: Category,
        val title: String,
        val detail: String = "",
        val durationMs: Long = -1L,
        val isError: Boolean = false,
        val stackTrace: String? = null
    ) {
        fun formattedTime(): String = timeFormat.format(Date(timestamp))

        fun toMarkdown(): String {
            val durationStr = if (durationMs >= 0) " (${durationMs}ms)" else ""
            val statusIcon = if (isError) "❌ [ERROR] " else ""
            val base = "- `[+${relativeUptimeMs}ms]` **${category.icon} [${category.tag}]** $statusIcon**$title**$durationStr"
            return if (detail.isNotEmpty()) "$base: $detail" else base
        }
    }

    private val ringBuffer = ConcurrentLinkedDeque<TelemetryEvent>()
    private val eventCounter = AtomicInteger(0)
    private val errorCounter = AtomicInteger(0)

    fun init(application: Application) {
        appStartTimeMillis = System.currentTimeMillis()
        appStartUptimeMillis = SystemClock.uptimeMillis()
        
        record(
            category = Category.BOOT,
            title = "ZApp Launched",
            detail = "Device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) | ABI: ${Build.SUPPORTED_ABIS[0]}"
        )

        setupLifecycleObserver(application)
    }

    fun markColdStartComplete() {
        if (!isColdStartComplete) {
            isColdStartComplete = true
            coldStartTimeMs = SystemClock.uptimeMillis() - appStartUptimeMillis
            record(
                category = Category.BOOT,
                title = "App Cold Start Render Complete",
                durationMs = coldStartTimeMs
            )
        }
    }

    fun record(
        category: Category,
        title: String,
        detail: String = "",
        durationMs: Long = -1L,
        isError: Boolean = false,
        throwable: Throwable? = null
    ) {
        try {
            val trace = throwable?.let {
                val sw = java.io.StringWriter()
                it.printStackTrace(java.io.PrintWriter(sw))
                sw.toString()
            }

            if (isError || throwable != null) {
                errorCounter.incrementAndGet()
            }

            val event = TelemetryEvent(
                category = category,
                title = title,
                detail = detail,
                durationMs = durationMs,
                isError = isError || throwable != null,
                stackTrace = trace
            )

            ringBuffer.add(event)
            eventCounter.incrementAndGet()

            // Keep buffer bounded
            while (ringBuffer.size > MAX_EVENTS) {
                ringBuffer.pollFirst()
            }
        } catch (_: Throwable) {
            // Failsafe: Telemetry never crashes the host application
        }
    }

    fun recordLog(tag: String, level: String, msg: String, throwable: Throwable? = null) {
        val cat = when {
            throwable != null || level == "ERROR" -> Category.ERROR
            tag.contains("NAV", ignoreCase = true) || tag.contains("FILE", ignoreCase = true) || tag.contains("EXPLORER", ignoreCase = true) -> Category.EXPLORER
            tag.contains("EDITOR", ignoreCase = true) || tag.contains("SYNTAX", ignoreCase = true) -> Category.EDITOR
            tag.contains("DEX", ignoreCase = true) || tag.contains("APK", ignoreCase = true) || tag.contains("MERGER", ignoreCase = true) -> Category.APK_STUDIO
            else -> Category.GENERAL
        }

        record(
            category = cat,
            title = "[$tag] $msg",
            isError = level == "ERROR" || throwable != null,
            throwable = throwable
        )
    }

    fun getEvents(): List<TelemetryEvent> = ringBuffer.toList()

    fun clearEvents() {
        ringBuffer.clear()
        eventCounter.set(0)
        errorCounter.set(0)
    }

    fun getErrorCount(): Int = errorCounter.get()
    fun getEventCount(): Int = ringBuffer.size
    fun getColdStartTimeMs(): Long = coldStartTimeMs

    /**
     * Measures memory statistics directly from Linux Debug runtime.
     */
    fun getMemoryStats(): String {
        val runtime = Runtime.getRuntime()
        val usedHeapMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val maxHeapMb = runtime.maxMemory() / (1024 * 1024)
        val nativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024 * 1024)
        return "Heap: ${usedHeapMb}MB / ${maxHeapMb}MB | Native: ${nativeHeapMb}MB"
    }

    /**
     * Exports full formatted Markdown ready to be pasted directly into an AI prompt.
     */
    fun exportMarkdownForAI(): String {
        val sb = StringBuilder()
        sb.append("# 🛠️ Captain Tools Diagnostics Report\n")
        sb.append("**Generated At:** ${timeFormat.format(Date())}\n\n")

        sb.append("## 📱 Device & Runtime Baseline\n")
        sb.append("- **Device:** ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})\n")
        sb.append("- **Android Version:** ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
        sb.append("- **Primary ABI:** ${Build.SUPPORTED_ABIS[0]}\n")
        sb.append("- **App Cold Start:** ${if (coldStartTimeMs >= 0) "${coldStartTimeMs}ms" else "In Progress"}\n")
        sb.append("- **Current RAM:** ${getMemoryStats()}\n")
        sb.append("- **Total Events Captured:** ${getEventCount()} (Errors: ${getErrorCount()})\n\n")

        val events = getEvents()
        val errors = events.filter { it.isError }

        if (errors.isNotEmpty()) {
            sb.append("## ❌ Critical Errors & Exceptions (${errors.size})\n")
            errors.takeLast(10).forEach { err ->
                sb.append("### ⚠️ ${err.title}\n")
                sb.append("- Time: `+${err.relativeUptimeMs}ms`\n")
                if (err.detail.isNotEmpty()) sb.append("- Detail: `${err.detail}`\n")
                if (!err.stackTrace.isNullOrEmpty()) {
                    sb.append("```\n").append(err.stackTrace).append("\n```\n")
                }
            }
            sb.append("\n")
        }

        sb.append("## ⏱️ Recent Execution Timeline (Last ${events.size.coerceAtMost(100)} Events)\n")
        events.takeLast(100).reversed().forEach { event ->
            sb.append(event.toMarkdown()).append("\n")
        }

        return sb.toString()
    }

    private fun setupLifecycleObserver(application: Application) {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private val createTimes = mutableMapOf<String, Long>()

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                val name = activity.javaClass.simpleName
                createTimes[name] = SystemClock.uptimeMillis()
                record(
                    category = Category.LIFECYCLE,
                    title = "Activity Created: $name",
                    detail = "TaskId: ${activity.taskId}"
                )
            }

            override fun onActivityResumed(activity: Activity) {
                val name = activity.javaClass.simpleName
                val startTime = createTimes[name]
                val duration = if (startTime != null) SystemClock.uptimeMillis() - startTime else -1L
                record(
                    category = Category.LIFECYCLE,
                    title = "Activity Resumed: $name",
                    durationMs = duration
                )
            }

            override fun onActivityPaused(activity: Activity) {
                record(Category.LIFECYCLE, "Activity Paused: ${activity.javaClass.simpleName}")
            }

            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {
                createTimes.remove(activity.javaClass.simpleName)
                record(Category.LIFECYCLE, "Activity Destroyed: ${activity.javaClass.simpleName}")
            }
            override fun onActivityStarted(activity: Activity) {}
        })
    }
}
