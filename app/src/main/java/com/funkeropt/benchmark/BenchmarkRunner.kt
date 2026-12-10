package com.funkeropt.benchmark

import android.os.Debug
import com.funkeropt.core.ModAnalysisReport

/** Measures analysis duration and heap deltas; it never runs a destructive optimization. */
class BenchmarkRunner {
    data class Measurement(
        val label: String,
        val durationMs: Long,
        val javaHeapBefore: Long,
        val javaHeapAfter: Long,
        val nativeHeapBefore: Long,
        val nativeHeapAfter: Long,
        val files: Int,
        val imageCount: Int,
        val warningCount: Int
    ) {
        val javaHeapDelta: Long get() = javaHeapAfter - javaHeapBefore
        val nativeHeapDelta: Long get() = nativeHeapAfter - nativeHeapBefore
    }

    fun <T> measure(label: String, report: ModAnalysisReport? = null, block: () -> T): Pair<T, Measurement> {
        val runtime = Runtime.getRuntime()
        val javaBefore = runtime.totalMemory() - runtime.freeMemory()
        val nativeBefore = Debug.getNativeHeapAllocatedSize()
        val startedAtNanos = System.nanoTime()
        val value = block()
        val elapsed = ((System.nanoTime() - startedAtNanos) / 1_000_000L).coerceAtLeast(0)
        val javaAfter = runtime.totalMemory() - runtime.freeMemory()
        val nativeAfter = Debug.getNativeHeapAllocatedSize()
        return value to Measurement(
            label, elapsed, javaBefore, javaAfter, nativeBefore, nativeAfter,
            report?.filesInspected ?: 0, report?.images?.size ?: 0, report?.warnings?.size ?: 0
        )
    }

    fun compare(before: Measurement, after: Measurement): Comparison = Comparison(
        durationChangePercent = percentChange(before.durationMs, after.durationMs),
        javaHeapDeltaChangeBytes = after.javaHeapDelta - before.javaHeapDelta,
        nativeHeapDeltaChangeBytes = after.nativeHeapDelta - before.nativeHeapDelta,
        before = before,
        after = after
    )

    private fun percentChange(before: Long, after: Long): Double? =
        if (before <= 0) null else (after - before).toDouble() * 100.0 / before

    data class Comparison(
        val durationChangePercent: Double?,
        val javaHeapDeltaChangeBytes: Long,
        val nativeHeapDeltaChangeBytes: Long,
        val before: Measurement,
        val after: Measurement
    )
}
