package com.example.protocol

import com.example.data.local.TrafficLogEntity
import com.example.security.PluginSecurityManager
import org.json.JSONArray
import org.json.JSONObject

data class TraceContextIds(
    val traceId: String,
    val spanId: String,
    val parentSpanId: String = "",
) {
    /** W3C Trace Context standard header: 00-{traceId}-{spanId}-01 */
    val traceParentHeader: String get() = "00-$traceId-$spanId-01"
}

/**
 * Generates W3C traceparent correlation IDs and exports OpenTelemetry OTLP/JSON span bundles.
 */
object OtlpExporter {
    fun newTrace(): TraceContextIds = TraceContextIds(
        traceId = PluginSecurityManager.generateHex(16),
        spanId = PluginSecurityManager.generateHex(8),
    )

    fun childSpan(parent: TraceContextIds): TraceContextIds = TraceContextIds(
        traceId = parent.traceId,
        spanId = PluginSecurityManager.generateHex(8),
        parentSpanId = parent.spanId,
    )

    fun exportOtlpJson(logs: List<TrafficLogEntity>, serviceName: String = "mcp-master-hub"): String {
        val spans = JSONArray()
        logs.take(300).forEach { log ->
            val startNanos = (log.timestampMs * 1_000_000L).coerceAtLeast(0L)
            val endNanos = startNanos + (log.durationMs.coerceAtLeast(1L) * 1_000_000L)
            spans.put(
                JSONObject().apply {
                    put("traceId", log.traceId.ifBlank { PluginSecurityManager.sha256Hex("t:${log.id}").take(32) })
                    put("spanId", log.spanId.ifBlank { PluginSecurityManager.sha256Hex("s:${log.id}").take(16) })
                    if (log.parentSpanId.isNotBlank()) put("parentSpanId", log.parentSpanId)
                    put("name", log.method)
                    put("kind", if (log.direction == "INBOUND") 2 else 3)
                    put("startTimeUnixNano", startNanos.toString())
                    put("endTimeUnixNano", endNanos.toString())
                    put(
                        "status",
                        JSONObject().apply {
                            put("code", if (log.success) 1 else 2)
                            if (log.errorMessage.isNotBlank()) put("message", log.errorMessage)
                        },
                    )
                    put(
                        "attributes",
                        JSONArray().apply {
                            put(attr("mcp.source", log.sourceName))
                            put(attr("mcp.target", log.targetName))
                            put(attr("mcp.plugin_id", log.pluginId))
                            put(attr("http.status_code", log.statusCode.toString()))
                            put(attr("mcp.workspace", log.workspaceId))
                        },
                    )
                },
            )
        }

        val resourceSpan = JSONObject().apply {
            put(
                "resource",
                JSONObject().put("attributes", JSONArray().put(attr("service.name", serviceName))),
            )
            put(
                "scopeSpans",
                JSONArray().put(
                    JSONObject().apply {
                        put("scope", JSONObject().put("name", "com.aistudio.mcphub").put("version", "2.0.0"))
                        put("spans", spans)
                    },
                ),
            )
        }

        return JSONObject().put("resourceSpans", JSONArray().put(resourceSpan)).toString(2)
    }

    private fun attr(key: String, value: String): JSONObject = JSONObject().apply {
        put("key", key)
        put("value", JSONObject().put("stringValue", value))
    }
}
