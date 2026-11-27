package io.captain.tools.core.dex

import io.captain.tools.util.ZLog
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock

/**
 * Global coordinator to prevent race conditions during heavy APK operations.
 * Ensures that saving DEX, ARSC, or building APKs happens sequentially.
 */
object ExecutionLock {

    enum class State {
        IDLE,
        SAVING_DEX,
        SAVING_ARSC,
        BUILDING_APK,
        PROCESSING
    }

    private val currentState = AtomicReference(State.IDLE)
    private val lock = ReentrantLock()

    /**
     * Tries to acquire the lock for a specific operation with a timeout.
     */
    @JvmStatic
    @JvmOverloads
    fun tryLock(state: State, timeoutMs: Long = 0): Boolean {
        return try {
            if (lock.tryLock(timeoutMs, TimeUnit.MILLISECONDS)) {
                currentState.set(state)
                true
            } else {
                false
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    /**
     * Releases the lock and returns state to IDLE.
     */
    @JvmStatic
    fun unlock() {
        val threadName = Thread.currentThread().name
        if (lock.isHeldByCurrentThread) {
            if (lock.holdCount == 1) {
                ZLog.d("[UNLOCK] State: ${currentState.get()} -> IDLE | Thread: $threadName")
                currentState.set(State.IDLE)
            }
            lock.unlock()
        } else {
            ZLog.e("[UNLOCK_FAILED] Thread NOT owner! State: ${currentState.get()} | Thread: $threadName")
        }
    }

    /**
     * Returns the current operation state.
     */
    @JvmStatic
    fun getCurrentState(): State = currentState.get()

    /**
     * Returns whether any operation is currently active.
     */
    @JvmStatic
    fun isBusy(): Boolean = currentState.get() != State.IDLE
}
