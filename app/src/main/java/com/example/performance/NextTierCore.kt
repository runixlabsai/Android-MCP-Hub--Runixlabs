package com.example.performance

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.example.data.local.TrafficLogEntity
import com.example.security.PluginSecurityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.InetAddress
import java.net.URI
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Internal Event-Driven Pub/Sub Bus for instant reactive route triggers.
 */
data class HubEvent(
    val topic: String, // KV_UPDATED, PLUGIN_DEGRADED, ANOMALY_SPIKE, SCHEMA_DRIFT, DLQ_ADDED, RECALIBRATED
    val sourceId: String,
    val summary: String,
    val payloadJson: String = "{}",
    val timestampMs: Long = System.currentTimeMillis(),
)

object HubEventBus {
    private val _events = MutableSharedFlow<HubEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<HubEvent> = _events.asSharedFlow()
    val publishedCount = AtomicLong(0L)

    fun publish(event: HubEvent) {
        publishedCount.incrementAndGet()
        _events.tryEmit(event)
    }
}

/**
 * On-device EWMA + Z-score anomaly detector per plugin (zero cloud overhead).
 */
data class AnomalyAlert(
    val pluginId: String,
    val metric: String,
    val value: Double,
    val baselineMean: Double,
    val zScore: Double,
    val detectedAtMs: Long = System.currentTimeMillis(),
)

class EwmaAnomalyDetector(private val alpha: Double = 0.2) {
    private data class Stats(
        var mean: Double = 0.0,
        var variance: Double = 100.0,
        var count: Int = 0,
    )

    private val statsByPlugin = ConcurrentHashMap<String, Stats>()
    private val recentAlerts = ConcurrentLinkedQueue<AnomalyAlert>()

    fun recordLatency(pluginId: String, latencyMs: Long): AnomalyAlert? {
        val x = latencyMs.coerceAtLeast(1L).toDouble()
        val s = statsByPlugin.getOrPut(pluginId) { Stats(mean = x, variance = max(25.0, x * 0.25)) }
        var alert: AnomalyAlert? = null
        synchronized(s) {
            if (s.count >= 6) {
                val std = sqrt(s.variance).coerceAtLeast(8.0)
                val z = (x - s.mean) / std
                if (z >= 3.2 && x > 120.0) {
                    alert = AnomalyAlert(
                        pluginId = pluginId,
                        metric = "latency_ms",
                        value = x,
                        baselineMean = s.mean,
                        zScore = z,
                    )
                }
            }
            val diff = x - s.mean
            s.mean += alpha * diff
            s.variance = (1.0 - alpha) * (s.variance + alpha * diff * diff)
            s.count++
        }
        alert?.let { a ->
            recentAlerts.add(a)
            while (recentAlerts.size > 40) recentAlerts.poll()
        }
        return alert
    }

    fun getRecentAlerts(): List<AnomalyAlert> = recentAlerts.toList().reversed()
    fun clearAlerts() = recentAlerts.clear()
    fun baselineMs(pluginId: String): Long = statsByPlugin[pluginId]?.mean?.toLong() ?: 0L
}

/**
 * Security shields: JSON-bomb guard, SSRF private-IP validator, output DLP scanner,
 * and local JSON Schema validation gate.
 */
object JsonSecurityAndSchemaGate {
    private const val MAX_DEPTH = 14
    private const val MAX_KEYS = 250

    private val piiRegexes = listOf(
        "SSN" to Regex("""\b\d{3}-\d{2}-\d{4}\b"""),
        "CREDIT_CARD" to Regex("""\b(?:\d[ -]*?){13,16}\b"""),
        "PRIVATE_KEY" to Regex("""-----BEGIN [A-Z ]*PRIVATE KEY-----"""),
    )

    fun checkJsonBomb(rawJson: String): String? {
        if (rawJson.length > 512_000) return "Payload exceeds 512 KB limit"
        if (rawJson.isBlank()) return null
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return null
        var keyCount = 0
        fun walk(node: Any?, depth: Int): String? {
            if (depth > MAX_DEPTH) return "JSON nesting exceeds max depth ($MAX_DEPTH)"
            when (node) {
                is JSONObject -> {
                    keyCount += node.length()
                    if (keyCount > MAX_KEYS) return "JSON key count exceeds limit ($MAX_KEYS)"
                    val it = node.keys()
                    while (it.hasNext()) {
                        walk(node.opt(it.next()), depth + 1)?.let { return it }
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        walk(node.opt(i), depth + 1)?.let { return it }
                    }
                }
            }
            return null
        }
        return runCatching {
            val parsed = JSONTokener(trimmed).nextValue()
            walk(parsed, 1)
        }.getOrNull()
    }

    fun validateAgainstSchema(argsJson: String, schemaJson: String): String? {
        if (schemaJson.isBlank() || argsJson.isBlank()) return null
        return runCatching {
            val schema = JSONObject(schemaJson)
            val args = JSONObject(argsJson)
            val required = schema.optJSONArray("required")
            if (required != null) {
                for (i in 0 until required.length()) {
                    val field = required.optString(i)
                    if (field.isNotBlank() && (!args.has(field) || args.isNull(field))) {
                        return "Schema gate: missing required field '$field'"
                    }
                }
            }
            val props = schema.optJSONObject("properties") ?: return null
            val keys = args.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val propSpec = props.optJSONObject(k) ?: continue
                val expectedType = propSpec.optString("type").lowercase()
                val v = args.opt(k) ?: continue
                val typeOk = when (expectedType) {
                    "string" -> v is String
                    "integer" -> v is Int || v is Long
                    "number" -> v is Number
                    "boolean" -> v is Boolean
                    "object" -> v is JSONObject
                    "array" -> v is JSONArray
                    else -> true
                }
                if (!typeOk) return "Schema gate: field '$k' expected $expectedType"
            }
            null
        }.getOrNull()
    }

    fun isSsrfBlocked(urlStr: String, allowLoopback: Boolean = true): Boolean {
        val host = runCatching { URI(urlStr.trim()).host?.lowercase().orEmpty() }.getOrDefault("")
        if (host.isBlank()) return false
        if (host == "169.254.169.254" || host == "metadata.google.internal") return true
        if (allowLoopback && (host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2")) return false
        return runCatching {
            val addr = InetAddress.getByName(host)
            addr.isLinkLocalAddress || (!allowLoopback && (addr.isLoopbackAddress || addr.isSiteLocalAddress))
        }.getOrDefault(false)
    }

    fun scanDlpFindings(payload: String): List<String> {
        if (payload.isBlank()) return emptyList()
        return piiRegexes.mapNotNull { (label, rx) ->
            if (rx.containsMatchIn(payload)) label else null
        }
    }
}

/**
 * Hardware-backed Android Keystore ECDSA P-256 client identity for mutual TLS authentication.
 */
data class MtlsIdentityInfo(
    val alias: String,
    val exists: Boolean,
    val algorithm: String,
    val publicKeyFingerprint: String,
)

object HardwareMtlsIdentity {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "mcp_hub_mtls_ecdsa_client"

    fun inspectOrStatus(): MtlsIdentityInfo = runCatching {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (!ks.containsAlias(ALIAS)) {
            MtlsIdentityInfo(ALIAS, false, "ECDSA P-256", "")
        } else {
            val cert = ks.getCertificate(ALIAS)
            val fp = cert?.encoded?.let {
                PluginSecurityManager.sha256Hex(it.joinToString("") { b -> "%02x".format(b) }).take(24).uppercase()
            }.orEmpty()
            MtlsIdentityInfo(ALIAS, true, "ECDSA P-256 (Keystore)", fp)
        }
    }.getOrElse {
        MtlsIdentityInfo(ALIAS, false, "ECDSA P-256", "")
    }

    fun generateKeypair(): Result<MtlsIdentityInfo> = runCatching {
        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
        )
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(false)
            .build()
        kpg.initialize(spec)
        val pair = kpg.generateKeyPair()
        val fp = PluginSecurityManager.sha256Hex(
            pair.public.encoded.joinToString("") { b -> "%02x".format(b) },
        ).take(24).uppercase()
        MtlsIdentityInfo(ALIAS, true, "ECDSA P-256 (Keystore)", fp)
    }
}

/**
 * Bounded inbound backpressure queue with jittered Retry-After guidance.
 */
class BackpressureQueue(private val maxInFlight: Int = 32) {
    private val current = AtomicInteger(0)
    val rejected = AtomicLong(0L)

    fun tryEnter(): Boolean {
        val now = current.incrementAndGet()
        if (now > maxInFlight) {
            current.decrementAndGet()
            rejected.incrementAndGet()
            return false
        }
        return true
    }

    fun exit() {
        val v = current.decrementAndGet()
        if (v < 0) current.set(0)
    }

    fun jitteredRetryAfterSec(): Int = 1 + Random.nextInt(3)
    fun currentDepth(): Int = current.get().coerceAtLeast(0)
}

/**
 * Batched off-hot-path ring buffer for traffic log writes.
 */
class BatchedLogBuffer(
    private val flushIntervalMs: Long = 1500L,
    private val maxBatchSize: Int = 24,
) {
    private val queue = ConcurrentLinkedQueue<TrafficLogEntity>()
    val flushedBatches = AtomicLong(0L)

    fun enqueue(entry: TrafficLogEntity) {
        queue.add(entry)
    }

    fun drain(): List<TrafficLogEntity> {
        val out = mutableListOf<TrafficLogEntity>()
        while (out.size < maxBatchSize) {
            val next = queue.poll() ?: break
            out.add(next)
        }
        return out
    }

    fun pendingCount(): Int = queue.size

    fun startFlusher(scope: CoroutineScope, onFlush: suspend (List<TrafficLogEntity>) -> Unit) {
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(flushIntervalMs)
                val batch = drain()
                if (batch.isNotEmpty()) {
                    runCatching { onFlush(batch) }
                    flushedBatches.incrementAndGet()
                }
            }
        }
    }
}

/**
 * Least-latency EWMA endpoint balancer for multi-endpoint plugins.
 */
class EwmaEndpointBalancer {
    private val ewmaMs = ConcurrentHashMap<String, Double>()

    fun selectBest(primary: String, backupsCsv: String): List<String> {
        val all = buildList {
            if (primary.isNotBlank()) add(primary.trim())
            backupsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach {
                if (it !in this) add(it)
            }
        }
        if (all.size <= 1) return all
        return all.sortedBy { ewmaMs[it] ?: 150.0 }
    }

    fun record(endpoint: String, latencyMs: Long, success: Boolean) {
        val sample = if (success) latencyMs.coerceAtLeast(1L).toDouble() else 5_000.0
        ewmaMs.compute(endpoint) { _, prev ->
            if (prev == null) sample else (0.3 * sample) + (0.7 * prev)
        }
    }
}

/**
 * Live connection pool & wire-level diagnostics snapshot.
 */
data class PoolDiagnosticsSnapshot(
    val idleConnections: Int = 0,
    val totalConnections: Int = 0,
    val runningCalls: Int = 0,
    val queuedCalls: Int = 0,
    val warmWebSockets: Int = 0,
    val lastHandshakeMs: Long = 0L,
    val backpressureDepth: Int = 0,
    val backpressureRejected: Long = 0L,
    val pendingLogFlush: Int = 0,
    val flushedLogBatches: Long = 0L,
    val pubSubEventsEmitted: Long = 0L,
    val heapUsedMb: Long = 0L,
    val heapMaxMb: Long = 1L,
)
