package com.example.performance

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

data class BenchmarkReport(
    val toolRef: String,
    val totalRequests: Int,
    val concurrency: Int,
    val successCount: Int,
    val errorCount: Int,
    val totalDurationMs: Long,
    val rps: Float,
    val p50Ms: Long,
    val p95Ms: Long,
    val p99Ms: Long,
    val minMs: Long,
    val maxMs: Long,
    val heapDeltaMb: Float,
    val histogramBuckets: List<Int>,
)

/**
 * Synthetic concurrency load-test runner measuring real throughput, tail latency percentiles,
 * error rate, and JVM heap delta against any registered plugin tool.
 */
object BenchmarkRunner {
    suspend fun run(
        toolRef: String,
        totalRequests: Int,
        concurrency: Int,
        invoke: suspend () -> Pair<Boolean, Long>,
    ): BenchmarkReport = coroutineScope {
        val safeTotal = totalRequests.coerceIn(5, 100)
        val safeConc = concurrency.coerceIn(1, 16)
        val sem = Semaphore(safeConc)
        val rt = Runtime.getRuntime()
        val heapBeforeMb = (rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f)
        val okCount = AtomicInteger(0)
        val errCount = AtomicInteger(0)
        val startMs = System.currentTimeMillis()

        val latencies = (1..safeTotal).map {
            async(Dispatchers.IO) {
                sem.withPermit {
                    val (ok, dur) = runCatching { invoke() }.getOrElse { false to 0L }
                    if (ok) okCount.incrementAndGet() else errCount.incrementAndGet()
                    dur.coerceAtLeast(1L)
                }
            }
        }.awaitAll().sorted()

        val totalMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val heapAfterMb = (rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f)
        val rps = (safeTotal.toFloat() / (totalMs.toFloat() / 1000f))

        fun pct(p: Double): Long = latencies[((latencies.size - 1) * p).toInt().coerceIn(0, latencies.lastIndex)]
        val minVal = latencies.firstOrNull() ?: 0L
        val maxVal = latencies.lastOrNull() ?: 1L
        val span = (maxVal - minVal).coerceAtLeast(1L)
        val buckets = IntArray(8)
        latencies.forEach { v ->
            val idx = (((v - minVal).toDouble() / span.toDouble()) * 7.0).toInt().coerceIn(0, 7)
            buckets[idx]++
        }

        BenchmarkReport(
            toolRef = toolRef,
            totalRequests = safeTotal,
            concurrency = safeConc,
            successCount = okCount.get(),
            errorCount = errCount.get(),
            totalDurationMs = totalMs,
            rps = rps,
            p50Ms = pct(0.50),
            p95Ms = pct(0.95),
            p99Ms = pct(0.99),
            minMs = minVal,
            maxMs = maxVal,
            heapDeltaMb = heapAfterMb - heapBeforeMb,
            histogramBuckets = buckets.toList(),
        )
    }
}
