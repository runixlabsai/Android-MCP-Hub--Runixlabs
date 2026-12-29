package com.example.performance

import com.example.protocol.McpCallResult
import com.example.security.PluginSecurityManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/**
 * Snapshot of live caching, single-flight coalescing, and bulkhead metrics.
 */
data class PerformanceTelemetrySnapshot(
    val cacheHits: Long = 0L,
    val cacheMisses: Long = 0L,
    val coalescedRequests: Long = 0L,
    val cachedEntries: Int = 0,
    val bulkheadRejections: Long = 0L,
    val idempotencyDedups: Long = 0L,
    val chaosFaultsInjected: Long = 0L,
    val warmWebSockets: Int = 0,
) {
    val hitRatePercent: Int
        get() {
            val total = cacheHits + cacheMisses
            return if (total <= 0L) 0 else ((cacheHits * 100L) / total).toInt()
        }
}

/**
 * Thread-safe TTL LRU response cache paired with single-flight in-flight request coalescing.
 */
class ResponseCacheAndCoalescer(private val maxEntries: Int = 128) {
    private data class CacheEntry(
        val pluginId: String,
        val result: McpCallResult,
        val expiresAtMs: Long,
    )

    private val cache = object : LinkedHashMap<String, CacheEntry>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean = size > maxEntries
    }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<McpCallResult>>()

    val hits = AtomicLong(0L)
    val misses = AtomicLong(0L)
    val coalesced = AtomicLong(0L)

    fun buildKey(pluginId: String, toolName: String, argsJson: String): String =
        "$pluginId:$toolName:${PluginSecurityManager.sha256Hex(argsJson.trim()).take(16)}"

    fun getCached(key: String, nowMs: Long = System.currentTimeMillis()): McpCallResult? {
        synchronized(cache) {
            val entry = cache[key] ?: return null
            if (nowMs > entry.expiresAtMs) {
                cache.remove(key)
                return null
            }
            hits.incrementAndGet()
            return entry.result
        }
    }

    fun putCached(key: String, pluginId: String, result: McpCallResult, ttlSeconds: Int) {
        if (!result.success || ttlSeconds <= 0) return
        val exp = System.currentTimeMillis() + (ttlSeconds.coerceIn(1, 3600) * 1000L)
        synchronized(cache) {
            cache[key] = CacheEntry(pluginId, result, exp)
        }
    }

    fun invalidatePlugin(pluginId: String) {
        synchronized(cache) {
            cache.entries.removeAll { it.value.pluginId == pluginId }
        }
    }

    fun clearAll() {
        synchronized(cache) { cache.clear() }
    }

    fun size(): Int = synchronized(cache) { cache.size }

    suspend fun executeSingleFlight(
        key: String,
        block: suspend () -> McpCallResult,
    ): McpCallResult {
        val existing = inFlight[key]
        if (existing != null) {
            coalesced.incrementAndGet()
            return existing.await()
        }
        val deferred = CompletableDeferred<McpCallResult>()
        val racer = inFlight.putIfAbsent(key, deferred)
        if (racer != null) {
            coalesced.incrementAndGet()
            return racer.await()
        }
        misses.incrementAndGet()
        return try {
            val res = block()
            deferred.complete(res)
            res
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            inFlight.remove(key, deferred)
        }
    }
}

/**
 * Per-plugin concurrency bulkhead isolation + rolling p95 adaptive timeout calculation.
 */
class BulkheadAndPriorityScheduler {
    private val semaphores = ConcurrentHashMap<String, Pair<Int, Semaphore>>()
    private val latencySamples = ConcurrentHashMap<String, ArrayDeque<Long>>()
    val rejections = AtomicLong(0L)

    suspend fun <T> withBulkhead(
        pluginId: String,
        maxConcurrency: Int,
        highPriority: Boolean = false,
        block: suspend () -> T,
    ): T? {
        val cap = maxConcurrency.coerceIn(1, 32)
        val sem = semaphores.compute(pluginId) { _, prev ->
            if (prev == null || prev.first != cap) cap to Semaphore(cap) else prev
        }!!.second

        val acquired = if (highPriority) {
            sem.acquire()
            true
        } else {
            sem.tryAcquire()
        }
        if (!acquired) {
            rejections.incrementAndGet()
            return null
        }
        return try {
            block()
        } finally {
            sem.release()
        }
    }

    fun recordLatency(pluginId: String, latencyMs: Long) {
        val q = latencySamples.getOrPut(pluginId) { ArrayDeque(40) }
        synchronized(q) {
            if (q.size >= 40) q.removeFirst()
            q.addLast(latencyMs.coerceAtLeast(1L))
        }
    }

    fun adaptiveTimeoutMs(pluginId: String, floorMs: Long = 6_000L, ceilingMs: Long = 25_000L): Long {
        val q = latencySamples[pluginId] ?: return 15_000L
        val sorted = synchronized(q) { q.toList().sorted() }
        if (sorted.size < 5) return 15_000L
        val p95 = sorted[((sorted.size - 1) * 0.95).toInt()]
        return (p95 * 4L).coerceIn(floorMs, ceilingMs)
    }

    fun rollingP95(pluginId: String): Long {
        val q = latencySamples[pluginId] ?: return 0L
        val sorted = synchronized(q) { q.toList().sorted() }
        if (sorted.isEmpty()) return 0L
        return sorted[((sorted.size - 1) * 0.95).toInt()]
    }
}

/**
 * Prevents retried mutating tool invocations carrying an idempotency key from double-executing.
 */
class IdempotencyGuard(private val ttlMs: Long = 300_000L) {
    private val seen = ConcurrentHashMap<String, Pair<McpCallResult, Long>>()
    val dedups = AtomicLong(0L)

    fun check(key: String?): McpCallResult? {
        if (key.isNullOrBlank()) return null
        val now = System.currentTimeMillis()
        val entry = seen[key] ?: return null
        if (now > entry.second) {
            seen.remove(key)
            return null
        }
        dedups.incrementAndGet()
        return entry.first
    }

    fun record(key: String?, result: McpCallResult) {
        if (key.isNullOrBlank() || !result.success) return
        if (seen.size > 256) {
            val now = System.currentTimeMillis()
            seen.entries.removeIf { now > it.value.second }
        }
        seen[key] = result to (System.currentTimeMillis() + ttlMs)
    }
}

/**
 * Controlled chaos fault-injection settings per plugin for resilience testing.
 */
data class ChaosRule(
    val enabled: Boolean = false,
    val addedLatencyMs: Long = 0L,
    val failureRatePct: Int = 0,
    val forceStatus503: Boolean = false,
)

class ChaosInjector {
    private val rules = ConcurrentHashMap<String, ChaosRule>()
    val faultsInjected = AtomicLong(0L)

    fun setRule(pluginId: String, rule: ChaosRule) {
        if (!rule.enabled) rules.remove(pluginId) else rules[pluginId] = rule
    }

    fun getRule(pluginId: String): ChaosRule = rules[pluginId] ?: ChaosRule()
    fun activePluginIds(): Set<String> = rules.keys.toSet()

    suspend fun maybeInject(pluginId: String): McpCallResult? {
        val rule = rules[pluginId] ?: return null
        if (!rule.enabled) return null
        if (rule.addedLatencyMs > 0L) delay(rule.addedLatencyMs.coerceIn(0L, 5000L))
        val shouldFail = rule.forceStatus503 || (rule.failureRatePct > 0 && Random.nextInt(100) < rule.failureRatePct)
        if (!shouldFail) return null
        faultsInjected.incrementAndGet()
        return McpCallResult(
            success = false,
            statusCode = 503,
            durationMs = rule.addedLatencyMs.coerceAtLeast(1L),
            requestJson = "{}",
            responseJson = """{"error":"Chaos fault injected (HTTP 503)","plugin":"$pluginId"}""",
            errorMessage = "Chaos fault injected",
        )
    }
}

/**
 * Safe lightweight JSONPath extractor for route templates (supports `{{json:a.b.0.c}}`).
 */
object JsonPathLite {
    fun resolveExpression(jsonString: String, path: String): String = runCatching {
        var current: Any? = JSONObject(jsonString.trim())
        path.split(".").forEach { seg ->
            val key = seg.trim()
            if (key.isEmpty()) return@forEach
            current = when (current) {
                is JSONObject -> (current as JSONObject).opt(key)
                is JSONArray -> key.toIntOrNull()?.let { idx -> (current as JSONArray).opt(idx) }
                else -> null
            }
        }
        current?.toString().orEmpty()
    }.getOrDefault("")
}
