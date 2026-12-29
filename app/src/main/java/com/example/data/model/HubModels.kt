package com.example.data.model

import org.json.JSONArray
import org.json.JSONObject

enum class TransportType(val label: String, val badge: String) {
    LOCAL_BUILTIN("Built-in Core", "LOCAL"),
    STREAMABLE_HTTP("Streamable HTTP", "HTTP"),
    HTTP_SSE("HTTP / SSE", "SSE"),
    WEBSOCKET("WebSocket", "WS"),
    REST_ADAPTER("REST Adapter", "REST"),
    ANDROID_INTENT("Intent Bridge", "INTENT"),
}

enum class TrustStatus(val label: String) {
    TRUSTED("Trusted"),
    PENDING_REVIEW("Pending"),
    QUARANTINED("Quarantined"),
    REVOKED("Revoked"),
}

enum class ConnectionStatus(val label: String) {
    CONNECTED("Online"),
    IDLE("Ready"),
    DEGRADED("Degraded"),
    ERROR("Error"),
    OFFLINE("Offline"),
}

enum class AuthType(val label: String) {
    NONE("None"),
    BEARER("Bearer Token"),
    API_KEY_HEADER("API Key Header"),
    HMAC_SIGNED("HMAC-SHA256"),
}

enum class CapabilityKind(val label: String) {
    TOOL("Tool"),
    RESOURCE("Resource"),
    PROMPT("Prompt"),
    EVENT("Event"),
}

enum class RouteTriggerType(val label: String, val badge: String) {
    MANUAL("Manual Trigger", "MANUAL"),
    SHARE_INTENT("Android Share Intent", "SHARE"),
    DEEP_LINK("Deep Link (mcphub://)", "LINK"),
    LOCAL_MCP_CALL("Loopback MCP Call", "RPC"),
    PLUGIN_EVENT("Plugin Event", "EVENT"),
}

enum class TrafficDirection(val label: String) {
    INBOUND("IN"),
    OUTBOUND("OUT"),
    INTERNAL("HUB"),
    ROUTE("ROUTE"),
}

enum class HubScope(val id: String, val title: String, val description: String) {
    KV_READ("kv:read", "Read Shared KV", "Read cross-app context values"),
    KV_WRITE("kv:write", "Write Shared KV", "Store and update shared context values"),
    HTTP_RELAY("http:relay", "HTTP Relay", "Dispatch outbound HTTP requests through hub"),
    INTENT_DISPATCH("intent:dispatch", "Intent Dispatch", "Send share/view intents to Android apps"),
    BRIDGE_TRIGGER("bridge:trigger", "Trigger Routes", "Invoke configured routing rules"),
    HUB_STATUS("hub:status", "Hub Status", "Inspect hub uptime and device telemetry"),
    PLUGIN_DISCOVER("plugins:discover", "Discover Plugins", "List trusted plugin metadata"),
    ;

    companion object {
        val ALL_IDS: Set<String> = entries.map { it.id }.toSet()
        fun fromId(id: String): HubScope? = entries.find { it.id == id }
    }
}

enum class HubWorkspace(val id: String, val label: String) {
    PERSONAL("personal", "Personal"),
    DEV_LAB("dev_lab", "Dev Lab"),
    PRODUCTION("production", "Production"),
}

data class RouteStep(
    val id: String,
    val label: String,
    val targetPluginId: String,
    val targetToolName: String,
    val argumentsTemplateJson: String,
    val outputKey: String = "result",
    val conditionContains: String = "",
    val maxRetries: Int = 0,
    val parallelGroup: Int = 0,
    val compensationPluginId: String = "",
    val compensationToolName: String = "",
    val compensationArgsJson: String = "{}",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("targetPluginId", targetPluginId)
        put("targetToolName", targetToolName)
        put("argumentsTemplateJson", argumentsTemplateJson)
        put("outputKey", outputKey)
        put("conditionContains", conditionContains)
        put("maxRetries", maxRetries)
        put("parallelGroup", parallelGroup)
        put("compensationPluginId", compensationPluginId)
        put("compensationToolName", compensationToolName)
        put("compensationArgsJson", compensationArgsJson)
    }

    companion object {
        fun fromJson(obj: JSONObject): RouteStep = RouteStep(
            id = obj.optString("id", "step_${System.nanoTime()}"),
            label = obj.optString("label", "Step"),
            targetPluginId = obj.optString("targetPluginId", ""),
            targetToolName = obj.optString("targetToolName", ""),
            argumentsTemplateJson = obj.optString("argumentsTemplateJson", "{}"),
            outputKey = obj.optString("outputKey", "result"),
            conditionContains = obj.optString("conditionContains", ""),
            maxRetries = obj.optInt("maxRetries", 0).coerceIn(0, 3),
            parallelGroup = obj.optInt("parallelGroup", 0).coerceIn(0, 10),
            compensationPluginId = obj.optString("compensationPluginId", ""),
            compensationToolName = obj.optString("compensationToolName", ""),
            compensationArgsJson = obj.optString("compensationArgsJson", "{}"),
        )

        fun listToJson(steps: List<RouteStep>): String = JSONArray().apply {
            steps.forEach { put(it.toJson()) }
        }.toString()

        fun listFromJson(raw: String): List<RouteStep> = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }
}

data class StepExecutionResult(
    val stepId: String,
    val label: String,
    val toolRef: String,
    val success: Boolean,
    val skipped: Boolean = false,
    val attempts: Int = 1,
    val durationMs: Long,
    val inputJson: String,
    val outputJson: String,
)

data class RouteExecutionReport(
    val ruleId: String,
    val ruleName: String,
    val success: Boolean,
    val totalDurationMs: Long,
    val steps: List<StepExecutionResult>,
)

/**
 * Universal Plugin Manifest (schema: "mcp-hub-plugin/v1")
 * Used for HTTP self-registration, remote URL discovery, Android Intent enrollment, and JSON import.
 */
data class ParsedPluginManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val vendor: String,
    val transport: TransportType,
    val endpointUrl: String,
    val authType: AuthType,
    val authHeaderName: String,
    val protocolVersion: String,
    val requestedScopes: List<String>,
    val capabilities: List<ManifestCapability>,
    val enrollmentSource: String,
)

data class ManifestCapability(
    val kind: CapabilityKind,
    val name: String,
    val description: String,
    val inputSchemaJson: String,
    val httpMethod: String = "POST",
    val pathSuffix: String = "",
)

data class PluginTemplate(
    val id: String,
    val name: String,
    val vendor: String,
    val description: String,
    val transport: TransportType,
    val defaultEndpoint: String,
    val defaultAuthType: AuthType,
    val defaultAuthHeader: String,
    val defaultScopes: List<String>,
    val sampleCapabilities: List<ManifestCapability>,
)

object PluginManifestParser {
    const val SCHEMA_VERSION = "mcp-hub-plugin/v1"

    fun parse(rawJson: String, enrollmentSource: String = "Manual JSON"): Result<ParsedPluginManifest> =
        runCatching {
            val obj = JSONObject(rawJson.trim())
            val rawName = obj.optString("name").trim()
            require(rawName.isNotEmpty()) { "Manifest must include a non-empty 'name'." }

            val id = obj.optString("id").trim()
                .lowercase()
                .replace(Regex("[^a-z0-9._-]"), "_")
                .ifEmpty {
                    rawName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                        .ifEmpty { "plugin_${System.currentTimeMillis() % 10000}" }
                }

            val transportStr = obj.optString("transport", "HTTP").uppercase()
            val transport = when {
                transportStr.contains("SSE") -> TransportType.HTTP_SSE
                transportStr.contains("WS") || transportStr.contains("WEB") -> TransportType.WEBSOCKET
                transportStr.contains("REST") -> TransportType.REST_ADAPTER
                transportStr.contains("INTENT") -> TransportType.ANDROID_INTENT
                transportStr.contains("LOCAL") -> TransportType.LOCAL_BUILTIN
                else -> TransportType.STREAMABLE_HTTP
            }

            val authObj = obj.optJSONObject("auth")
            val authStr = (authObj?.optString("type") ?: obj.optString("authType", "BEARER")).uppercase()
            val authType = when {
                authStr.contains("NONE") -> AuthType.NONE
                authStr.contains("HMAC") -> AuthType.HMAC_SIGNED
                authStr.contains("API") || authStr.contains("KEY") -> AuthType.API_KEY_HEADER
                else -> AuthType.BEARER
            }
            val authHeader = authObj?.optString("headerName", "Authorization")
                ?: obj.optString("authHeaderName", if (authType == AuthType.API_KEY_HEADER) "X-API-Key" else "Authorization")

            val scopes = mutableListOf<String>()
            val scopesArr = obj.optJSONArray("scopes") ?: obj.optJSONArray("requestedScopes")
            if (scopesArr != null) {
                for (i in 0 until scopesArr.length()) {
                    val s = scopesArr.optString(i).trim()
                    if (s.isNotEmpty()) scopes.add(s)
                }
            }
            if (scopes.isEmpty()) {
                scopes.add(HubScope.HUB_STATUS.id)
            }

            val capabilities = mutableListOf<ManifestCapability>()
            // Supports both unified "capabilities" object/array and top-level "tools"/"resources"/"prompts"
            val capObj = obj.optJSONObject("capabilities")
            if (capObj != null) {
                parseCapArray(capObj.optJSONArray("tools"), CapabilityKind.TOOL, capabilities)
                parseCapArray(capObj.optJSONArray("resources"), CapabilityKind.RESOURCE, capabilities)
                parseCapArray(capObj.optJSONArray("prompts"), CapabilityKind.PROMPT, capabilities)
                parseCapArray(capObj.optJSONArray("events"), CapabilityKind.EVENT, capabilities)
            }
            val capArr = obj.optJSONArray("capabilities")
            if (capArr != null) {
                for (i in 0 until capArr.length()) {
                    val item = capArr.optJSONObject(i) ?: continue
                    val kind = when (item.optString("kind", "TOOL").uppercase()) {
                        "RESOURCE" -> CapabilityKind.RESOURCE
                        "PROMPT" -> CapabilityKind.PROMPT
                        "EVENT" -> CapabilityKind.EVENT
                        else -> CapabilityKind.TOOL
                    }
                    capabilities.add(
                        ManifestCapability(
                            kind = kind,
                            name = item.optString("name", "capability_$i"),
                            description = item.optString("description", ""),
                            inputSchemaJson = item.optJSONObject("inputSchema")?.toString()
                                ?: """{"type":"object","properties":{}}""",
                            httpMethod = item.optString("method", "POST"),
                            pathSuffix = item.optString("path", ""),
                        ),
                    )
                }
            }
            parseCapArray(obj.optJSONArray("tools"), CapabilityKind.TOOL, capabilities)
            parseCapArray(obj.optJSONArray("resources"), CapabilityKind.RESOURCE, capabilities)
            parseCapArray(obj.optJSONArray("prompts"), CapabilityKind.PROMPT, capabilities)

            ParsedPluginManifest(
                id = id,
                name = rawName,
                version = obj.optString("version", "1.0.0"),
                description = obj.optString("description", "External Android-MCP-Hub--Runixlabs plugin"),
                vendor = obj.optString("vendor", "External App"),
                transport = transport,
                endpointUrl = obj.optString("endpoint", obj.optString("endpointUrl", "")).trim(),
                authType = authType,
                authHeaderName = authHeader,
                protocolVersion = obj.optString("protocolVersion", "2025-03-26"),
                requestedScopes = scopes.distinct(),
                capabilities = capabilities.distinctBy { "${it.kind.name}:${it.name}" },
                enrollmentSource = enrollmentSource,
            )
        }

    private fun parseCapArray(
        arr: JSONArray?,
        kind: CapabilityKind,
        out: MutableList<ManifestCapability>,
    ) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            when (val entry = arr.opt(i)) {
                is String -> out.add(
                    ManifestCapability(
                        kind = kind,
                        name = entry,
                        description = "",
                        inputSchemaJson = """{"type":"object","properties":{}}""",
                    ),
                )
                is JSONObject -> {
                    val name = entry.optString("name").trim()
                    if (name.isEmpty()) continue
                    out.add(
                        ManifestCapability(
                            kind = kind,
                            name = name,
                            description = entry.optString("description", ""),
                            inputSchemaJson = entry.optJSONObject("inputSchema")?.toString()
                                ?: """{"type":"object","properties":{}}""",
                            httpMethod = entry.optString("method", "POST"),
                            pathSuffix = entry.optString("path", ""),
                        ),
                    )
                }
            }
        }
    }

    fun sampleManifestJson(): String = """
        {
          "schema": "$SCHEMA_VERSION",
          "id": "custom_service",
          "name": "Custom Service",
          "version": "1.0.0",
          "vendor": "My Team",
          "description": "External program registered with Android-MCP-Hub--Runixlabs",
          "transport": "STREAMABLE_HTTP",
          "endpoint": "https://api.example.com/mcp",
          "auth": {
            "type": "BEARER",
            "headerName": "Authorization"
          },
          "scopes": ["hub:status", "kv:read"],
          "capabilities": {
            "tools": [
              {
                "name": "query_status",
                "description": "Returns service health and queue depth",
                "inputSchema": {
                  "type": "object",
                  "properties": {
                    "region": { "type": "string", "description": "Target region" }
                  }
                }
              }
            ]
          }
        }
    """.trimIndent()
}

data class SystemHealthSnapshot(
    val overallScore: Int,
    val statusLabel: String,
    val localServerRunning: Boolean,
    val localServerPort: Int,
    val uptimeSeconds: Long,
    val totalPlugins: Int,
    val trustedPlugins: Int,
    val pendingPlugins: Int,
    val errorPlugins: Int,
    val activeRoutes: Int,
    val totalCalls: Int,
    val errorCalls: Int,
    val avgLatencyMs: Long,
    val batteryPercent: Int,
    val memoryUsedMb: Long,
    val memoryMaxMb: Long,
    val networkOnline: Boolean,
)

object HubTemplates {
    val pluginTemplates: List<PluginTemplate> = listOf(
        PluginTemplate(
            id = "tpl_github_mcp",
            name = "GitHub MCP Server",
            vendor = "GitHub / Remote MCP",
            description = "Repositories, issues, pull requests & code search over Streamable HTTP.",
            transport = TransportType.STREAMABLE_HTTP,
            defaultEndpoint = "https://api.githubcopilot.com/mcp/",
            defaultAuthType = AuthType.BEARER,
            defaultAuthHeader = "Authorization",
            defaultScopes = listOf(HubScope.BRIDGE_TRIGGER.id, HubScope.KV_READ.id),
            sampleCapabilities = listOf(
                ManifestCapability(
                    CapabilityKind.TOOL,
                    "list_issues",
                    "List open issues in a repository",
                    """{"type":"object","properties":{"owner":{"type":"string"},"repo":{"type":"string"}}}""",
                ),
            ),
        ),
        PluginTemplate(
            id = "tpl_local_dev",
            name = "Local Dev MCP (10.0.2.2)",
            vendor = "Desktop / Emulator Host",
            description = "Connect to an MCP server running on your host workstation via loopback.",
            transport = TransportType.STREAMABLE_HTTP,
            defaultEndpoint = "http://10.0.2.2:3000/mcp",
            defaultAuthType = AuthType.NONE,
            defaultAuthHeader = "Authorization",
            defaultScopes = listOf(HubScope.HUB_STATUS.id, HubScope.KV_READ.id, HubScope.KV_WRITE.id),
            sampleCapabilities = emptyList(),
        ),
        PluginTemplate(
            id = "tpl_rest_webhook",
            name = "REST / Webhook Adapter",
            vendor = "Universal HTTP Bridge",
            description = "Wrap any REST API or webhook endpoint as a callable MCP tool.",
            transport = TransportType.REST_ADAPTER,
            defaultEndpoint = "https://httpbin.org/post",
            defaultAuthType = AuthType.NONE,
            defaultAuthHeader = "Authorization",
            defaultScopes = listOf(HubScope.HTTP_RELAY.id),
            sampleCapabilities = listOf(
                ManifestCapability(
                    CapabilityKind.TOOL,
                    "send_event",
                    "POST JSON event payload to endpoint",
                    """{"type":"object","properties":{"event":{"type":"string"},"message":{"type":"string"}}}""",
                    httpMethod = "POST",
                ),
            ),
        ),
        PluginTemplate(
            id = "tpl_sse_stream",
            name = "HTTP / SSE MCP Node",
            vendor = "Server-Sent Events",
            description = "Connect to a legacy or streaming SSE-based MCP endpoint.",
            transport = TransportType.HTTP_SSE,
            defaultEndpoint = "http://10.0.2.2:8080/sse",
            defaultAuthType = AuthType.BEARER,
            defaultAuthHeader = "Authorization",
            defaultScopes = listOf(HubScope.HUB_STATUS.id),
            sampleCapabilities = emptyList(),
        ),
        PluginTemplate(
            id = "tpl_ws_bridge",
            name = "WebSocket Realtime Plugin",
            vendor = "Bidirectional WS",
            description = "Low-latency JSON-RPC 2.0 messaging over WebSocket (ws:// or wss://).",
            transport = TransportType.WEBSOCKET,
            defaultEndpoint = "wss://echo.websocket.events",
            defaultAuthType = AuthType.API_KEY_HEADER,
            defaultAuthHeader = "X-API-Key",
            defaultScopes = listOf(HubScope.BRIDGE_TRIGGER.id),
            sampleCapabilities = emptyList(),
        ),
    )
}
