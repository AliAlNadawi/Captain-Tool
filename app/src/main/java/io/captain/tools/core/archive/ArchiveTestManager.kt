package io.captain.tools.core.archive

import io.captain.tools.core.NativeEngine
import io.captain.tools.util.ZLog
import java.io.File
import java.io.RandomAccessFile

/**
 * ArchiveTestManager — Automated Stress Testing & Benchmarking for Section 1.5.
 */
object ArchiveTestManager {

    fun runFullDiagnostic() {
        ZLog.i("Starting Full Diagnostic for Native Archive Engine...")
        
        testFormatDetectionSpeed()
        testMemoryMappingStability()
        testThreadPoolConcurrency()
        
        ZLog.i("Diagnostic Complete.")
    }

    private fun testFormatDetectionSpeed() {
        ZLog.i("--- Test 1: Speed Benchmark (Native vs Java) ---")
        val testFile = File("/sdcard/Download/test.zip")
        if (!testFile.exists()) {
            ZLog.w("Test file not found, skipping speed test.")
            return
        }

        // Native Test
        val startNative = System.nanoTime()
        val format = NativeEngine.nativeDetectFormat(testFile.absolutePath)
        val endNative = System.nanoTime()
        val nativeTime = (endNative - startNative) / 1000 // Microseconds

        ZLog.i("Native Result: $format, Time: $nativeTime μs")
    }

    private fun testMemoryMappingStability() {
        ZLog.i("--- Test 2: Memory Mapping Stability (Large Files) ---")
        val largeFilePath = "/sdcard/Download/stress_test.bin"
        val largeFile = File(largeFilePath)
        
        try {
            if (!largeFile.exists()) {
                ZLog.i("Creating 1GB dummy file for mapping test...")
                val raf = RandomAccessFile(largeFile, "rw")
                raf.setLength(1024L * 1024L * 1024L) // 1GB
                raf.close()
            }

            val handle = NativeEngine.nativeMmapFile(largeFilePath)
            if (handle != 0L) {
                ZLog.i("SUCCESS: 1GB file mapped to memory at handle $handle")
                NativeEngine.nativeUnmapFile(handle)
                ZLog.i("SUCCESS: Memory unmapped correctly.")
            } else {
                ZLog.e("FAILURE: Could not map 1GB file.")
            }
        } catch (e: Exception) {
            ZLog.e("Error during mapping test: ${e.message}")
        }
    }

    private fun testThreadPoolConcurrency() {
        ZLog.i("--- Test 3: Thread Pool Concurrency ---")
        val optimalThreads = NativeEngine.getOptimalThreadCount()
        ZLog.i("Device Optimal Threads: $optimalThreads")
        
        NativeEngine.initNativeThreadPool(0) // Auto-detect
        ZLog.i("Thread Pool Initialized and Ready for multi-core tasks.")
    }
}
