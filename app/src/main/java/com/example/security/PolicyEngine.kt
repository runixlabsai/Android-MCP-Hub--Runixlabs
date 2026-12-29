package com.example.security

import com.example.data.local.PolicyRuleEntity
import org.json.JSONObject
import java.net.URI
import java.util.Calendar

enum class PolicyRuleType(val label: String, val badge: String) {
    HOST_ALLOWLIST("Host Allowlist", "HOST"),
    TIME_WINDOW("Time Window", "TIME"),
    CAPABILITY_LEASE("Temporary Lease", "LEASE"),
    DENY_TOOL("Deny Tool", "DENY"),
    REQUIRE_APPROVAL("Require Approval", "ASK"),
}

data class PolicyDecision(
    val allowed: Boolean,
    val matchedRuleName: String = "",
    val reason: String = "",
    val requiresApproval: Boolean = false,
)

/**
 * Declarative zero-trust policy engine (OPA-style) evaluated before tool execution
 * and outbound HTTP relay calls.
 */
object PolicyEngine {
    fun evaluate(
        rules: List<PolicyRuleEntity>,
        workspaceId: String,
        pluginId: String,
        toolName: String,
        argumentsJson: String,
        nowMs: Long = System.currentTimeMillis(),
    ): PolicyDecision {
        val activeRules = rules.filter {
            it.enabled && (it.workspaceId == workspaceId || it.workspaceId == "all")
        }
        if (activeRules.isEmpty()) return PolicyDecision(allowed = true)

        val fullToolRef = "$pluginId.$toolName"
        val argsObj = runCatching { JSONObject(argumentsJson.ifBlank { "{}" }) }.getOrNull()
        val targetHost = extractHost(argsObj?.optString("url").orEmpty())

        for (rule in activeRules) {
            val appliesToTarget = rule.targetPattern.isBlank() ||
                rule.targetPattern == "*" ||
                fullToolRef.contains(rule.targetPattern, ignoreCase = true) ||
                pluginId.equals(rule.targetPattern, ignoreCase = true)
            if (!appliesToTarget) continue

            when (runCatching { PolicyRuleType.valueOf(rule.ruleType) }.getOrNull()) {
                PolicyRuleType.DENY_TOOL -> {
                    return PolicyDecision(
                        allowed = false,
                        matchedRuleName = rule.name,
                        reason = "Blocked by DENY policy '${rule.name}' on $fullToolRef.",
                    )
                }
                PolicyRuleType.HOST_ALLOWLIST -> {
                    if (targetHost.isNotBlank()) {
                        val allowedHosts = rule.ruleValue.split(",")
                            .map { it.trim().lowercase() }
                            .filter { it.isNotEmpty() }
                        val hostAllowed = allowedHosts.any { pattern ->
                            targetHost == pattern || targetHost.endsWith(".$pattern")
                        }
                        if (allowedHosts.isNotEmpty() && !hostAllowed) {
                            return PolicyDecision(
                                allowed = false,
                                matchedRuleName = rule.name,
                                reason = "Host '$targetHost' blocked by allowlist '${rule.name}'.",
                            )
                        }
                    }
                }
                PolicyRuleType.TIME_WINDOW -> {
                    // Format: "HH-HH" (e.g., "09-18" means ALLOW only between 09:00 and 18:00)
                    val parts = rule.ruleValue.split("-").mapNotNull { it.trim().toIntOrNull() }
                    if (parts.size == 2) {
                        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
                        val hour = cal.get(Calendar.HOUR_OF_DAY)
                        val start = parts[0].coerceIn(0, 23)
                        val end = parts[1].coerceIn(0, 24)
                        val inside = if (start <= end) hour in start until end else (hour >= start || hour < end)
                        if (!inside) {
                            return PolicyDecision(
                                allowed = false,
                                matchedRuleName = rule.name,
                                reason = "Blocked outside allowed window ${start}:00–${end}:00 by '${rule.name}'.",
                            )
                        }
                    }
                }
                PolicyRuleType.CAPABILITY_LEASE -> {
                    if (rule.expiresAtMs > 0L && nowMs > rule.expiresAtMs) {
                        return PolicyDecision(
                            allowed = false,
                            matchedRuleName = rule.name,
                            reason = "Temporary capability lease '${rule.name}' expired.",
                        )
                    }
                }
                PolicyRuleType.REQUIRE_APPROVAL -> {
                    return PolicyDecision(
                        allowed = false,
                        matchedRuleName = rule.name,
                        reason = "Manual approval required by policy '${rule.name}' for $fullToolRef.",
                        requiresApproval = true,
                    )
                }
                null -> Unit
            }
        }
        return PolicyDecision(allowed = true)
    }

    private fun extractHost(url: String): String {
        if (url.isBlank()) return ""
        return runCatching { URI(url.trim()).host?.lowercase().orEmpty() }.getOrDefault("")
    }
}
