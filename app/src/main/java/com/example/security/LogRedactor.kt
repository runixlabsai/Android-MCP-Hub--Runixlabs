package com.example.security

import com.example.data.local.PluginEntity
import com.example.data.local.TrafficLogEntity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Redacts sensitive credentials from traffic logs and exports signed compliance audit bundles.
 */
object LogRedactor {
    private val bearerRegex = Regex("""(Bearer\s+)[A-Za-z0-9._\-+/=]{8,}""", RegexOption.IGNORE_CASE)
    private val hubKeyRegex = Regex("""(mcph_(?:boot_)?[a-f0-9]{6})[a-f0-9]+""", RegexOption.IGNORE_CASE)
    private val hmacRegex = Regex("""(hmac_[a-f0-9]{6})[a-f0-9]+""", RegexOption.IGNORE_CASE)
    private val jsonSecretRegex = Regex(
        """("(?:api[_-]?key|secret|token|password|authorization|hmacSecret)"\s*:\s*")([^"]{6,})(")""",
        RegexOption.IGNORE_CASE,
    )

    fun redact(raw: String, enabled: Boolean = true): String {
        if (!enabled || raw.isBlank()) return raw
        var out = bearerRegex.replace(raw) { "${it.groupValues[1]}••••[REDACTED]" }
        out = hubKeyRegex.replace(out) { "${it.groupValues[1]}••••" }
        out = hmacRegex.replace(out) { "${it.groupValues[1]}••••" }
        out = jsonSecretRegex.replace(out) { "${it.groupValues[1]}[REDACTED]${it.groupValues[3]}" }
        return out
    }

    fun buildSignedAuditBundle(
        workspaceId: String,
        plugins: List<PluginEntity>,
        logs: List<TrafficLogEntity>,
        signingSecret: String,
    ): String {
        val pluginArr = JSONArray()
        plugins.forEach { p ->
            pluginArr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("trustStatus", p.trustStatus)
                    put("transport", p.transport)
                    put("approvedScopes", p.approvedScopesCsv)
                    put("signatureVerified", p.signatureVerified)
                    put("apiKeyPrefix", p.apiKeyPrefix)
                },
            )
        }
        val logArr = JSONArray()
        logs.take(250).forEach { l ->
            logArr.put(
                JSONObject().apply {
                    put("timestampMs", l.timestampMs)
                    put("direction", l.direction)
                    put("method", l.method)
                    put("source", l.sourceName)
                    put("target", l.targetName)
                    put("statusCode", l.statusCode)
                    put("success", l.success)
                    put("durationMs", l.durationMs)
                    put("requestRedacted", redact(l.requestJson, true))
                    put("responseRedacted", redact(l.responseJson, true))
                },
            )
        }
        val bodyObj = JSONObject().apply {
            put("auditSchema", "mcp-hub-audit/v1")
            put("workspace", workspaceId)
            put("exportedAtMs", System.currentTimeMillis())
            put("pluginsCount", plugins.size)
            put("logsCount", logArr.length())
            put("plugins", pluginArr)
            put("trafficLogs", logArr)
        }
        val payload = bodyObj.toString()
        val digest = PluginSecurityManager.sha256Hex(payload)
        val hmac = PluginSecurityManager.computeHmacSha256(signingSecret.ifBlank { "hub_audit" }, payload)
        return JSONObject().apply {
            put("audit", bodyObj)
            put(
                "integrity",
                JSONObject().apply {
                    put("sha256", digest)
                    put("hmacSha256", hmac)
                    put("redacted", true)
                },
            )
        }.toString(2)
    }
}
