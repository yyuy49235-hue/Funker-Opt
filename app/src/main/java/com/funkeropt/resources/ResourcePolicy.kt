package com.funkeropt.resources

import android.app.ActivityManager
import android.content.Context
import android.os.Debug

/** Runtime budget controller designed for memory-constrained Android devices. */
class ResourcePolicy(private val context: Context) {
    enum class Mode { AUTO, MANUAL }
    enum class Priority { LOW, NORMAL, HIGH }

    data class Settings(
        val mode: Mode = Mode.AUTO,
        val maxHeapPercent: Int = 35,
        val maxConcurrentTasks: Int = 1,
        val priority: Priority = Priority.NORMAL,
        val cacheMegabytes: Int = 32,
        val pauseWhenLowMemory: Boolean = true
    ) {
        fun validated() = copy(
            maxHeapPercent = maxHeapPercent.coerceIn(10, 70),
            maxConcurrentTasks = maxConcurrentTasks.coerceIn(1, 2),
            cacheMegabytes = cacheMegabytes.coerceIn(4, 256)
        )
    }

    data class Snapshot(
        val appHeapUsedBytes: Long,
        val appHeapMaxBytes: Long,
        val deviceAvailableBytes: Long,
        val deviceLowMemory: Boolean,
        val safeWorkingSetBytes: Long,
        val recommendedWorkers: Int
    )

    fun snapshot(settings: Settings): Snapshot {
        val validated = settings.validated()
        val runtime = Runtime.getRuntime()
        val used = runtime.totalMemory() - runtime.freeMemory()
        val maxHeap = runtime.maxMemory()
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
        val percentBudget = maxHeap * validated.maxHeapPercent / 100
        val deviceBudget = memory.availMem / 5
        val budget = minOf(percentBudget, deviceBudget).coerceAtLeast(8L * 1024 * 1024)
        val availableInApp = (budget - used).coerceAtLeast(0)
        val workers = if (validated.mode == Mode.MANUAL) validated.maxConcurrentTasks else {
            if (memory.lowMemory || availableInApp < 64L * 1024 * 1024) 1 else 2
        }
        return Snapshot(used, maxHeap, memory.availMem, memory.lowMemory, availableInApp, workers)
    }

    fun shouldPause(snapshot: Snapshot, settings: Settings): Boolean =
        settings.pauseWhenLowMemory && (snapshot.deviceLowMemory || snapshot.safeWorkingSetBytes < 16L * 1024 * 1024)

    fun estimateBitmapBytes(width: Int, height: Int, bytesPerPixel: Int = 4): Long =
        width.toLong().coerceAtLeast(0) * height.toLong().coerceAtLeast(0) * bytesPerPixel.coerceAtLeast(1)

    fun canDecode(width: Int, height: Int, settings: Settings): Boolean {
        val state = snapshot(settings)
        val estimate = estimateBitmapBytes(width, height) * 2 // source + destination during transform
        return estimate <= state.safeWorkingSetBytes && !state.deviceLowMemory
    }

    fun debugMemoryBytes(): Long = Debug.getNativeHeapAllocatedSize()
}
