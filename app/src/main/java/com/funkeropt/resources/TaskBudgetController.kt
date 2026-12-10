package com.funkeropt.resources

import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Cooperative task gate. Long-running workers must check checkpoints between files/frames. */
class TaskBudgetController(maxConcurrent: Int) {
    private val permits = Semaphore(maxConcurrent.coerceIn(1, 2), true)
    private val active = AtomicInteger(0)
    private val cancelled = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)

    data class Snapshot(val activeTasks: Int, val queuedTasks: Int, val cancelled: Boolean, val paused: Boolean)

    fun acquire() {
        check(!cancelled.get()) { "تم إلغاء المهمة" }
        permits.acquire()
        if (cancelled.get()) {
            permits.release()
            throw InterruptedException("تم إلغاء المهمة")
        }
        active.incrementAndGet()
    }

    fun release() {
        val previous = active.getAndUpdate { current -> if (current > 0) current - 1 else 0 }
        check(previous > 0) { "تم تحرير مورد لم يتم حجزه" }
        permits.release()
    }

    fun checkpoint() {
        if (cancelled.get()) throw InterruptedException("تم إلغاء المهمة")
        while (paused.get() && !cancelled.get()) Thread.sleep(100)
        if (cancelled.get()) throw InterruptedException("تم إلغاء المهمة")
    }

    fun pause() { paused.set(true) }
    fun resume() { paused.set(false) }
    fun cancel() { cancelled.set(true); paused.set(false) }
    fun snapshot(): Snapshot = Snapshot(active.get(), permits.queueLength, cancelled.get(), paused.get())
}
