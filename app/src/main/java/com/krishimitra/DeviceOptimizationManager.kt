package com.krishimitra

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

/**
 * Device Optimization Manager
 * Handles memory management, thread pooling, and lifecycle-aware resource cleanup
 */
object DeviceOptimizationManager {

    private val activeBitmaps = ConcurrentHashMap<String, WeakReference<Any>>()
    private val TAG = "DeviceOptimization"

    // ═══════════════════════════════════════════════════════════════════════════
    // MEMORY MANAGEMENT
    // ═══════════════════════════════════════════════════════════════════════════

    fun isLowMemoryDevice(context: Context): Boolean {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        return memInfo.lowMemory
    }

    fun getAvailableMemoryMB(context: Context): Long {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        return memInfo.availMem / (1024 * 1024)
    }

    fun getTotalMemoryMB(context: Context): Long {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        return memInfo.totalMem / (1024 * 1024)
    }

    fun getAppMemoryUsageMB(): Long {
        val runtime = Runtime.getRuntime()
        val usedMemory = runtime.totalMemory() - runtime.freeMemory()
        return usedMemory / (1024 * 1024)
    }

    fun getMaxMemoryMB(): Long {
        val runtime = Runtime.getRuntime()
        return runtime.maxMemory() / (1024 * 1024)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // NATIVE MEMORY (Leaked objects detection)
    // ═══════════════════════════════════════════════════════════════════════════

    fun getNativeHeapMemoryMB(): Long {
        return Debug.getNativeHeapSize() / (1024 * 1024)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // SAFE RESOURCE CLEANUP
    // ═══════════════════════════════════════════════════════════════════════════

    fun registerBitmapForTracking(id: String, bitmap: Any) {
        activeBitmaps[id] = WeakReference(bitmap)
    }

    fun unregisterBitmap(id: String) {
        activeBitmaps.remove(id)
    }

    fun clearAllTrackedBitmaps() {
        activeBitmaps.clear()
    }

    fun getTrackedResourceCount(): Int = activeBitmaps.size

    // ═══════════════════════════════════════════════════════════════════════════
    // MAIN THREAD SAFETY
    // ═══════════════════════════════════════════════════════════════════════════

    fun runOnMainThread(block: () -> Unit) {
        if (Looper.getMainLooper().thread == Thread.currentThread()) {
            block()
        } else {
            Handler(Looper.getMainLooper()).post(block)
        }
    }

    fun postDelayed(delayMs: Long, block: () -> Unit) {
        Handler(Looper.getMainLooper()).postDelayed(block, delayMs)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // LIFECYCLE-AWARE CLEANUP
    // ═══════════════════════════════════════════════════════════════════════════

    fun observeLifecycle(
        lifecycleOwner: LifecycleOwner,
        onDestroy: () -> Unit
    ) {
        lifecycleOwner.lifecycle.addObserver(object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                if (event == Lifecycle.Event.ON_DESTROY) {
                    onDestroy()
                    source.lifecycle.removeObserver(this)
                }
            }
        })
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // DEVICE CAPABILITY CHECK
    // ═══════════════════════════════════════════════════════════════════════════

    fun canRunHeavyOperations(context: Context): Boolean {
        val availableMemory = getAvailableMemoryMB(context)
        val appMemory = getAppMemoryUsageMB()
        return availableMemory > 200 && appMemory < (getMaxMemoryMB() * 0.8)
    }

    fun getOptimalImageQuality(context: Context): Int {
        return when {
            isLowMemoryDevice(context) -> 50
            getAvailableMemoryMB(context) < 300 -> 75
            else -> 95
        }
    }

    fun getOptimalThreadCount(): Int {
        return when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.N -> 2
            else -> Runtime.getRuntime().availableProcessors().coerceAtMost(4)
        }
    }
}