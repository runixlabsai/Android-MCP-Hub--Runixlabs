package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "plugins")
data class PluginEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    val description: String,
    val vendor: String,
    val transport: String,
    val endpointUrl: String,
    val authType: String,
    val authHeaderName: String,
    val authSecretValue: String,
    val customHeadersJson: String = "{}",
    val protocolVersion: String = "2025-03-26",
    val trustStatus: String,
    val connectionStatus: String,
    val enabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val enrollmentSource: String = "Manual",
    val requestedScopesCsv: String = "",
    val approvedScopesCsv: String = "",
    val apiKeyPrefix: String = "",
    val apiKeyHash: String = "",
    val hmacSecret: String = "",
    val signatureVerified: Boolean = false,
    val lastLatencyMs: Long = 0L,
    val lastHeartbeatMs: Long = 0L,
    val lastError: String = "",
    val workspaceId: String = "personal",
    val rateLimitPerMin: Int = 60,
    val sandboxMode: Boolean = false,
    val caCertPem: String = "",
    val certFingerprint: String = "",
    val failoverPeerId: String = "",
    val maxConcurrency: Int = 8,
    val cacheTtlSeconds: Int = 0,
    val backupEndpointsCsv: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "capabilities",
    foreignKeys = [
        ForeignKey(
            entity = PluginEntity::class,
            parentColumns = ["id"],
            childColumns = ["pluginId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("pluginId")],
)
data class CapabilityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pluginId: String,
    val kind: String,
    val name: String,
    val description: String,
    val inputSchemaJson: String,
    val httpMethod: String = "POST",
    val pathSuffix: String = "",
    val invocationCount: Int = 0,
    val lastInvokedMs: Long = 0L,
    val schemaHash: String = "",
    val schemaHistoryJson: String = "[]",
    val hasBreakingChange: Boolean = false,
    val breakingChangeSummary: String = "",
)

@Entity(tableName = "routing_rules")
data class RoutingRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val triggerType: String,
    val triggerKey: String = "",
    val sourcePluginId: String = "local_intent_bridge",
    val stepsJson: String,
    val enabled: Boolean = true,
    val runCount: Int = 0,
    val lastRunStatus: String = "NEVER",
    val lastDurationMs: Long = 0L,
    val lastRunMs: Long = 0L,
    val workspaceId: String = "personal",
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "traffic_logs")
data class TrafficLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
    val direction: String,
    val method: String,
    val sourceName: String,
    val targetName: String,
    val pluginId: String = "",
    val statusCode: Int = 200,
    val success: Boolean = true,
    val durationMs: Long = 0L,
    val requestJson: String = "",
    val responseJson: String = "",
    val errorMessage: String = "",
    val workspaceId: String = "personal",
    val traceId: String = "",
    val spanId: String = "",
    val parentSpanId: String = "",
)

@Entity(tableName = "shared_kv")
data class SharedKvEntity(
    @PrimaryKey val key: String,
    val value: String,
    val contentType: String = "text/plain",
    val updatedBy: String = "hub_ui",
    val workspaceId: String = "personal",
    val updatedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "mesh_peers")
data class MeshPeerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val endpointUrl: String,
    val region: String = "lan",
    val fingerprint: String = "",
    val status: String = "IDLE",
    val latencyMs: Long = 0L,
    val syncedPluginsCount: Int = 0,
    val priority: Int = 10,
    val enabled: Boolean = true,
    val bearerToken: String = "",
    val lastGossipMs: Long = 0L,
    val lastError: String = "",
)

@Entity(tableName = "policy_rules")
data class PolicyRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val ruleType: String,
    val targetPattern: String = "*",
    val ruleValue: String = "",
    val workspaceId: String = "all",
    val expiresAtMs: Long = 0L,
    val enabled: Boolean = true,
    val hitCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "dead_letters")
data class DeadLetterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ruleId: String,
    val ruleName: String,
    val stepLabel: String,
    val pluginId: String,
    val toolName: String,
    val argumentsJson: String,
    val errorMessage: String,
    val attempts: Int = 1,
    val traceId: String = "",
    val status: String = "OPEN",
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "metric_rollups")
data class MetricRollupEntity(
    @PrimaryKey val bucketKey: String,
    val pluginId: String,
    val bucketStartMs: Long,
    val callCount: Int = 0,
    val errorCount: Int = 0,
    val totalLatencyMs: Long = 0L,
    val maxLatencyMs: Long = 0L,
    val bytesTransferred: Long = 0L,
)

@Entity(tableName = "slo_rules")
data class SloRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val pluginId: String,
    val maxErrorRatePct: Int = 5,
    val maxP95Ms: Long = 800L,
    val enabled: Boolean = true,
    val breached: Boolean = false,
    val lastEvaluatedMs: Long = 0L,
    val lastBreachDetail: String = "",
)

@Entity(tableName = "canary_configs")
data class CanaryConfigEntity(
    @PrimaryKey val id: String,
    val name: String,
    val primaryPluginId: String,
    val canaryPluginId: String,
    val toolName: String,
    val canaryWeightPct: Int = 10,
    val maxErrorRatePct: Int = 10,
    val autoRollback: Boolean = true,
    val enabled: Boolean = true,
    val rolledBack: Boolean = false,
    val primaryCalls: Int = 0,
    val canaryCalls: Int = 0,
    val canaryErrors: Int = 0,
    val shadowPluginId: String = "",
    val shadowPercent: Int = 0,
)

@Entity(tableName = "scheduled_triggers")
data class ScheduledTriggerEntity(
    @PrimaryKey val id: String,
    val ruleId: String,
    val ruleName: String,
    val intervalMinutes: Int = 30,
    val inputPayload: String = "",
    val enabled: Boolean = true,
    val lastFiredMs: Long = 0L,
    val fireCount: Int = 0,
)

@Entity(tableName = "connection_memory")
data class ConnectionMemoryEntity(
    @PrimaryKey val pluginId: String,
    val name: String,
    val transport: String,
    val endpointUrl: String,
    val lastTrustStatus: String,
    val lastConnectionStatus: String,
    val active: Boolean = true,
    val totalCalls: Int = 0,
    val successCalls: Int = 0,
    val failureCalls: Int = 0,
    val avgLatencyMs: Long = 0L,
    val peakLatencyMs: Long = 0L,
    val lastErrorSummary: String = "",
    val recalibrationCount: Int = 0,
    val lastRecalibrationNote: String = "",
    val provenFixesCsv: String = "",
    val firstSeenMs: Long = System.currentTimeMillis(),
    val lastSeenMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "config_snapshots")
data class ConfigSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val label: String,
    val bundleJson: String,
    val pluginCount: Int,
    val routeCount: Int,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "governance_actions")
data class GovernanceActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val actionType: String,
    val targetPluginId: String,
    val rationale: String,
    val parameterValue: String = "",
    val status: String = "PROPOSED", // PROPOSED, APPLIED, DISMISSED
    val source: String = "GEMINI_AI",
    val outcomeStatus: String = "", // IMPROVED, NEUTRAL, REGRESSED, ROLLED_BACK
    val outcomeNote: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "event_subscriptions")
data class EventSubscriptionEntity(
    @PrimaryKey val id: String,
    val topic: String, // KV_UPDATED, PLUGIN_DEGRADED, ANOMALY_SPIKE, SCHEMA_DRIFT, DLQ_ADDED
    val filterKey: String = "",
    val ruleId: String,
    val ruleName: String,
    val enabled: Boolean = true,
    val triggeredCount: Int = 0,
    val lastTriggeredMs: Long = 0L,
)
