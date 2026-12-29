package com.example.ai

import com.example.data.local.CapabilityEntity
import com.example.data.local.ConnectionMemoryEntity
import com.example.data.local.DeadLetterEntity
import com.example.data.local.PluginEntity
import com.example.data.local.SloRuleEntity
import com.example.performance.AnomalyAlert
import com.example.performance.PoolDiagnosticsSnapshot
import com.example.security.CircuitState
import org.json.JSONArray
import org.json.JSONObject

object AiGovernanceContextBuilder {
    fun buildSnapshotJson(
        plugins: List<PluginEntity>,
        memories: List<ConnectionMemoryEntity>,
        capabilities: List<CapabilityEntity>,
        deadLetters: List<DeadLetterEntity>,
        sloRules: List<SloRuleEntity>,
        openCircuits: Map<String, CircuitState>,
        anomalies: List<AnomalyAlert>,
        pool: PoolDiagnosticsSnapshot,
        cacheHitPct: Int,
        logCount: Int,
    ): String = JSONObject().apply {
        put("activePlugins", JSONArray().apply {
            plugins.forEach { p ->
                put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("transport", p.transport)
                        put("trust", p.trustStatus)
                        put("status", p.connectionStatus)
                        put("latencyMs", p.lastLatencyMs)
                        put("rateLimitPerMin", p.rateLimitPerMin)
                        put("maxConcurrency", p.maxConcurrency)
                        put("cacheTtlSec", p.cacheTtlSeconds)
                        put("sandbox", p.sandboxMode)
                        put("circuit", openCircuits[p.id]?.name ?: "CLOSED")
                        if (p.lastError.isNotBlank()) put("lastError", p.lastError.take(160))
                    },
                )
            }
        })
        put("connectionMemory", JSONArray().apply {
            memories.take(40).forEach { m ->
                put(
                    JSONObject().apply {
                        put("pluginId", m.pluginId)
                        put("name", m.name)
                        put("active", m.active)
                        put("totalCalls", m.totalCalls)
                        put("failures", m.failureCalls)
                        put("avgMs", m.avgLatencyMs)
                        put("peakMs", m.peakLatencyMs)
                        put("recalibrations", m.recalibrationCount)
                        if (m.provenFixesCsv.isNotBlank()) put("provenFixes", m.provenFixesCsv)
                        if (m.lastErrorSummary.isNotBlank()) put("lastError", m.lastErrorSummary.take(140))
                    },
                )
            }
        })
        put("driftedCapabilities", JSONArray().apply {
            capabilities.filter { it.hasBreakingChange }.forEach {
                put("${it.pluginId}.${it.name}: ${it.breakingChangeSummary}")
            }
        })
        put("openDeadLetters", deadLetters.count { it.status == "OPEN" })
        put("breachedSlos", JSONArray().apply {
            sloRules.filter { it.breached }.forEach {
                put("${it.name} (${it.pluginId}): ${it.lastBreachDetail}")
            }
        })
        put("anomalies", JSONArray().apply {
            anomalies.take(8).forEach {
                put("${it.pluginId} ${it.metric}=${it.value.toLong()} (base=${it.baselineMean.toLong()}, z=${"%.1f".format(it.zScore)})")
            }
        })
        put("pool", JSONObject().apply {
            put("idleConns", pool.idleConnections)
            put("totalConns", pool.totalConnections)
            put("warmWs", pool.warmWebSockets)
            put("lastHandshakeMs", pool.lastHandshakeMs)
            put("backpressureDepth", pool.backpressureDepth)
            put("backpressureRejected", pool.backpressureRejected)
            put("heapUsedMb", pool.heapUsedMb)
            put("heapMaxMb", pool.heapMaxMb)
            put("cacheHitPct", cacheHitPct)
            put("logCount", logCount)
        })
    }.toString()
}
