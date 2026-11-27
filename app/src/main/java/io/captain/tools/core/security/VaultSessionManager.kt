package io.captain.tools.core.security

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.*

/**
 * Manages the Secure Vault session and implements auto-lock logic.
 */
object VaultSessionManager : DefaultLifecycleObserver {

    @JvmStatic
    private var isUnlocked = false
    @JvmStatic
    private var lastBackgroundTime: Long = 0
    private const val AUTO_LOCK_TIMEOUT_MS = 30000L // 30 seconds

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var lockJob: Job? = null

    @JvmStatic
    fun init() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    @JvmStatic
    fun unlock() {
        isUnlocked = true
        lockJob?.cancel()
    }

    @JvmStatic
    fun lock() {
        isUnlocked = false
    }

    @JvmStatic
    fun isUnlocked(): Boolean {
        // If it was backgrounded for too long, auto-lock
        if (isUnlocked && lastBackgroundTime > 0) {
            val elapsed = System.currentTimeMillis() - lastBackgroundTime
            if (elapsed > AUTO_LOCK_TIMEOUT_MS) {
                lock()
            }
        }
        return isUnlocked
    }

    override fun onStop(owner: LifecycleOwner) {
        // App went to background
        lastBackgroundTime = System.currentTimeMillis()
        
        // Schedule a definitive lock after timeout if not already locked
        lockJob?.cancel()
        lockJob = scope.launch {
            delay(AUTO_LOCK_TIMEOUT_MS)
            lock()
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        // App returned to foreground
        if (lastBackgroundTime > 0) {
            val elapsed = System.currentTimeMillis() - lastBackgroundTime
            if (elapsed > AUTO_LOCK_TIMEOUT_MS) {
                lock()
            }
        }
        lastBackgroundTime = 0
        lockJob?.cancel()
    }
}
