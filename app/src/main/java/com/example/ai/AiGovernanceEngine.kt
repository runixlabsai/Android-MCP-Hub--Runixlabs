package com.example.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiGovernanceEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class RecalibrationRecommendation(
    val actionType: String,
    val targetPluginId: String,
    val rationale: String,
    val parameterValue: String,
)

data class GovernanceAnalysisResult(
    val healthSummary: String,
    val overallRiskLevel: String,
    val recommendations: List<RecalibrationRecommendation>,
    val modelUsed: String,
)

data class GovernanceChatMessage(
    val role: String, // "user" or "model"
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class GeneratedRouteStepDraft(
    val label: String,
    val targetPluginId: String,
    val targetToolName: String,
    val argumentsTemplateJson: String,
    val conditionContains: String = "",
    val maxRetries: Int = 0,
    val compensationPluginId: String = "",
    val compensationToolName: String = "",
    val compensationArgsJson: String = "{}",
)

data class GeneratedRouteDraft(
    val name: String,
    val description: String,
    val triggerType: String,
    val steps: List<GeneratedRouteStepDraft>,
    val modelUsed: String,
)

data class GeneratedPolicyDraft(
    val name: String,
    val ruleType: String,
    val targetPattern: String,
    val ruleValue: String,
    val rationale: String,
    val modelUsed: String,
)

/**
 * Gemini-powered AI Governance & Real-Time Recalibration Engine using Firebase AI Logic.
 * Remembers all current & historical connections, detects root causes, proposes structured
 * recalibration plans, and powers interactive troubleshooting chat.
 */
class AiGovernanceEngine {

    private val recalibrationSchema = Schema.obj(
        properties = mapOf(
            "healthSummary" to Schema.string(description = "Concise 2-sentence diagnosis of current and historical connection health"),
            "overallRiskLevel" to Schema.enumeration(
                values = listOf("LOW", "MEDIUM", "HIGH", "CRITICAL"),
                description = "Overall operational risk level",
            ),
            "recommendations" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "actionType" to Schema.enumeration(
                            values = listOf(
                                "RESET_CIRCUIT",
                                "ENABLE_CACHE",
                                "TUNE_CONCURRENCY",
                                "ADJUST_RATE_LIMIT",
                                "ENABLE_SANDBOX",
                                "QUARANTINE_PLUGIN",
                                "FLUSH_CACHE",
                                "COMPACT_LOGS",
                                "REPLAY_DLQ",
                                "CREATE_SLO",
                                "NO_ACTION",
                            ),
                            description = "Executable recalibration action type",
                        ),
                        "targetPluginId" to Schema.string(description = "Target plugin ID or 'hub_global'"),
                        "rationale" to Schema.string(description = "Clear explanation referencing connection memory or metrics"),
                        "parameterValue" to Schema.string(description = "Optional numeric parameter (e.g., cache TTL seconds, max concurrency, rate limit)"),
                    ),
                    optionalProperties = listOf("parameterValue"),
                ),
                description = "Ordered list of highest-impact real-time recalibrations (max 5)",
            ),
        ),
    )

    private val systemPrompt = content {
        text(
            "You are the autonomous AI Governance & Integration Architect inside Android-MCP-Hub--Runixlabs on Android. " +
                "You analyze permanent connection memory (both active and previously removed plugins), open/half-open circuit breakers, " +
                "EWMA latency anomalies, schema drift flags, dead-letter queue failures, SLO breaches, and HTTP/2 pool telemetry. " +
                "Diagnose root causes concretely and recommend minimal, safe, targeted recalibrations to keep all integrations communicating seamlessly. " +
                "Never invent plugin IDs that are not present in the provided telemetry snapshot."
        )
    }

    private fun buildStructuredConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = recalibrationSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun buildChatConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryStructuredModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildStructuredConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt,
        )
    }

    private val fallbackStructuredModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildStructuredConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt,
        )
    }

    private val primaryChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildChatConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt,
        )
    }

    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildChatConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt,
        )
    }

    private val routeDraftSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Short clear route name"),
            "description" to Schema.string(description = "What this automated route does"),
            "triggerType" to Schema.enumeration(
                values = listOf("MANUAL", "SHARE_INTENT", "DEEP_LINK", "LOCAL_MCP_CALL", "PLUGIN_EVENT"),
                description = "How the route is triggered",
            ),
            "steps" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "label" to Schema.string(description = "Step display label"),
                        "targetPluginId" to Schema.string(description = "Existing plugin ID from catalog"),
                        "targetToolName" to Schema.string(description = "Existing tool name belonging to plugin"),
                        "argumentsTemplateJson" to Schema.string(description = "Valid JSON string arguments; may use {{input.text}} or {{prev.result}}"),
                        "conditionContains" to Schema.string(description = "Optional substring gate"),
                        "maxRetries" to Schema.integer(description = "Retry count 0 to 3"),
                        "compensationPluginId" to Schema.string(description = "Optional Saga rollback plugin ID"),
                        "compensationToolName" to Schema.string(description = "Optional Saga rollback tool name"),
                        "compensationArgsJson" to Schema.string(description = "Optional Saga rollback JSON arguments"),
                    ),
                    optionalProperties = listOf(
                        "conditionContains",
                        "maxRetries",
                        "compensationPluginId",
                        "compensationToolName",
                        "compensationArgsJson",
                    ),
                ),
            ),
        ),
    )

    private val policyDraftSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Concise policy title"),
            "ruleType" to Schema.enumeration(
                values = listOf("HOST_ALLOWLIST", "TIME_WINDOW", "CAPABILITY_LEASE", "DENY_TOOL", "REQUIRE_APPROVAL"),
                description = "Policy enforcement type",
            ),
            "targetPattern" to Schema.string(description = "Plugin ID, 'plugin.tool', or '*'"),
            "ruleValue" to Schema.string(description = "Comma-separated hosts, 'HH-HH' window, or empty"),
            "rationale" to Schema.string(description = "One-sentence explanation of protection"),
        ),
    )

    private fun buildSchemaConfig(schema: Schema, level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = schema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryRouteModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildSchemaConfig(routeDraftSchema, ThinkingLevel.LOW),
            systemInstruction = systemPrompt,
        )
    }

    private val fallbackRouteModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildSchemaConfig(routeDraftSchema, ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt,
        )
    }

    private val primaryPolicyModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildSchemaConfig(policyDraftSchema, ThinkingLevel.LOW),
            systemInstruction = systemPrompt,
        )
    }

    private val fallbackPolicyModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildSchemaConfig(policyDraftSchema, ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt,
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, "gemini-4-hydrogen") }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; failing over to gemini-3.5-flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, "gemini-3.5-flash-lite") }
    }

    suspend fun analyzeAndPlanRecalibration(contextSnapshotJson: String): GovernanceAnalysisResult {
        val prompt = """
            Analyze this live Android-MCP-Hub--Runixlabs telemetry and permanent connection memory snapshot.
            Identify current or recurring integration issues and return up to 5 actionable recalibrations.
            Snapshot JSON:
            $contextSnapshotJson
        """.trimIndent()

        return runWithFallback(primaryStructuredModel, fallbackStructuredModel) { model, modelId ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            val raw = buffer.toString()
            if (raw.isBlank()) error("Gemini returned an empty governance plan.")
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("recommendations")
            val recs = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        add(
                            RecalibrationRecommendation(
                                actionType = item.optString("actionType", "NO_ACTION"),
                                targetPluginId = item.optString("targetPluginId", "hub_global"),
                                rationale = item.optString("rationale", ""),
                                parameterValue = item.optString("parameterValue", ""),
                            ),
                        )
                    }
                }
            }
            GovernanceAnalysisResult(
                healthSummary = obj.optString("healthSummary", "Analysis completed."),
                overallRiskLevel = obj.optString("overallRiskLevel", "LOW"),
                recommendations = recs,
                modelUsed = modelId,
            )
        }
    }

    suspend fun streamAdvisorReply(
        history: List<GovernanceChatMessage>,
        userQuestion: String,
        liveContextJson: String,
        onDelta: (String) -> Unit,
    ): String {
        val chatHistory = history.takeLast(12).map { msg ->
            content(role = msg.role) { text(msg.text) }
        }
        val groundedPrompt = """
            [LIVE HUB & CONNECTION MEMORY SNAPSHOT]
            $liveContextJson
            [/SNAPSHOT]

            User Question: $userQuestion
        """.trimIndent()

        return runWithFallback(primaryChatModel, fallbackChatModel) { model, _ ->
            val chat = model.startChat(history = chatHistory)
            val out = StringBuilder()
            chat.sendMessageStream(groundedPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    out.append(delta)
                    onDelta(out.toString())
                }
            }
            out.toString()
        }
    }

    suspend fun generateRouteFromPrompt(
        userPrompt: String,
        catalogJson: String,
    ): GeneratedRouteDraft {
        val prompt = """
            Design a safe, executable Android-MCP-Hub--Runixlabs routing rule for the user's request.
            Use ONLY plugin IDs and tool names present in the catalog below. Include Saga compensation only if appropriate.
            Catalog JSON:
            $catalogJson

            Request: $userPrompt
        """.trimIndent()
        return runWithFallback(primaryRouteModel, fallbackRouteModel) { model, modelId ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { buf.append(it.text.orEmpty()) }
            val raw = buf.toString()
            if (raw.isBlank()) error("Gemini returned an empty route draft.")
            val obj = JSONObject(raw)
            val stepsArr = obj.optJSONArray("steps")
            val steps = buildList {
                if (stepsArr != null) {
                    for (i in 0 until stepsArr.length()) {
                        val s = stepsArr.optJSONObject(i) ?: continue
                        add(
                            GeneratedRouteStepDraft(
                                label = s.optString("label", "Step ${i + 1}"),
                                targetPluginId = s.optString("targetPluginId", "hub_core"),
                                targetToolName = s.optString("targetToolName", "echo"),
                                argumentsTemplateJson = s.optString("argumentsTemplateJson", "{}"),
                                conditionContains = s.optString("conditionContains", ""),
                                maxRetries = s.optInt("maxRetries", 0).coerceIn(0, 3),
                                compensationPluginId = s.optString("compensationPluginId", ""),
                                compensationToolName = s.optString("compensationToolName", ""),
                                compensationArgsJson = s.optString("compensationArgsJson", "{}"),
                            ),
                        )
                    }
                }
            }
            require(steps.isNotEmpty()) { "Generated route had zero steps." }
            GeneratedRouteDraft(
                name = obj.optString("name", "AI Generated Route"),
                description = obj.optString("description", userPrompt.take(120)),
                triggerType = obj.optString("triggerType", "MANUAL"),
                steps = steps,
                modelUsed = modelId,
            )
        }
    }

    suspend fun generatePolicyFromPrompt(
        userPrompt: String,
        pluginsJson: String,
    ): GeneratedPolicyDraft {
        val prompt = """
            Compile the user's security intent into one declarative Zero-Trust policy rule.
            For HOST_ALLOWLIST, ruleValue is comma-separated hostnames.
            For TIME_WINDOW, ruleValue is 'HH-HH' (24h).
            For DENY_TOOL or REQUIRE_APPROVAL, targetPattern matches plugin ID or 'plugin.tool' (or '*').
            Plugins JSON:
            $pluginsJson

            Intent: $userPrompt
        """.trimIndent()
        return runWithFallback(primaryPolicyModel, fallbackPolicyModel) { model, modelId ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { buf.append(it.text.orEmpty()) }
            val raw = buf.toString()
            if (raw.isBlank()) error("Gemini returned an empty policy draft.")
            val obj = JSONObject(raw)
            GeneratedPolicyDraft(
                name = obj.optString("name", "AI Policy Rule"),
                ruleType = obj.optString("ruleType", "REQUIRE_APPROVAL"),
                targetPattern = obj.optString("targetPattern", "*"),
                ruleValue = obj.optString("ruleValue", ""),
                rationale = obj.optString("rationale", ""),
                modelUsed = modelId,
            )
        }
    }
}
