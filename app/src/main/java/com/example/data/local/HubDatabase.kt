package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.AuthType
import com.example.data.model.CapabilityKind
import com.example.data.model.ConnectionStatus
import com.example.data.model.HubScope
import com.example.data.model.RouteStep
import com.example.data.model.RouteTriggerType
import com.example.data.model.TrafficDirection
import com.example.data.model.TransportType
import com.example.data.model.TrustStatus
import com.example.security.PluginSecurityManager

@Database(
    entities = [
        PluginEntity::class,
        CapabilityEntity::class,
        RoutingRuleEntity::class,
        TrafficLogEntity::class,
        SharedKvEntity::class,
        MeshPeerEntity::class,
        PolicyRuleEntity::class,
        DeadLetterEntity::class,
        MetricRollupEntity::class,
        SloRuleEntity::class,
        CanaryConfigEntity::class,
        ScheduledTriggerEntity::class,
        ConnectionMemoryEntity::class,
        ConfigSnapshotEntity::class,
        GovernanceActionEntity::class,
        EventSubscriptionEntity::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class HubDatabase : RoomDatabase() {
    abstract fun pluginDao(): PluginDao
    abstract fun capabilityDao(): CapabilityDao
    abstract fun routingRuleDao(): RoutingRuleDao
    abstract fun trafficLogDao(): TrafficLogDao
    abstract fun sharedKvDao(): SharedKvDao
    abstract fun meshPeerDao(): MeshPeerDao
    abstract fun policyRuleDao(): PolicyRuleDao
    abstract fun deadLetterDao(): DeadLetterDao
    abstract fun metricRollupDao(): MetricRollupDao
    abstract fun sloRuleDao(): SloRuleDao
    abstract fun canaryConfigDao(): CanaryConfigDao
    abstract fun scheduledTriggerDao(): ScheduledTriggerDao
    abstract fun connectionMemoryDao(): ConnectionMemoryDao
    abstract fun configSnapshotDao(): ConfigSnapshotDao
    abstract fun governanceActionDao(): GovernanceActionDao
    abstract fun eventSubscriptionDao(): EventSubscriptionDao

    companion object {
        @Volatile
        private var INSTANCE: HubDatabase? = null

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE connection_memory ADD COLUMN provenFixesCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE governance_actions ADD COLUMN outcomeStatus TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE governance_actions ADD COLUMN outcomeNote TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): HubDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HubDatabase::class.java,
                    "mcp_master_hub.db",
                ).setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(MIGRATION_5_6)
                    .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2, 3, 4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

object HubSeeder {
    suspend fun seedIfEmpty(db: HubDatabase, port: Int) {
        val existing = db.pluginDao().getAllOnce()
        if (existing.isNotEmpty()) return

        val now = System.currentTimeMillis()
        val coreCreds = PluginSecurityManager.issueCredentials()
        val kvCreds = PluginSecurityManager.issueCredentials()
        val intentCreds = PluginSecurityManager.issueCredentials()

        val coreScopes = listOf(
            HubScope.HUB_STATUS.id,
            HubScope.HTTP_RELAY.id,
            HubScope.PLUGIN_DISCOVER.id,
        ).joinToString(",")

        val kvScopes = listOf(
            HubScope.KV_READ.id,
            HubScope.KV_WRITE.id,
        ).joinToString(",")

        val intentScopes = listOf(
            HubScope.INTENT_DISPATCH.id,
            HubScope.BRIDGE_TRIGGER.id,
        ).joinToString(",")

        db.pluginDao().upsert(
            PluginEntity(
                id = "hub_core",
                name = "Local Hub Core",
                version = "1.0.0",
                description = "Built-in loopback MCP JSON-RPC 2.0 gateway providing telemetry, HTTP relay, JSON transforms, and echo diagnostics.",
                vendor = "Android-MCP-Hub--Runixlabs",
                transport = TransportType.LOCAL_BUILTIN.name,
                endpointUrl = "http://127.0.0.1:$port/mcp",
                authType = AuthType.BEARER.name,
                authHeaderName = "Authorization",
                authSecretValue = "",
                protocolVersion = "2025-03-26",
                trustStatus = TrustStatus.TRUSTED.name,
                connectionStatus = ConnectionStatus.CONNECTED.name,
                enabled = true,
                isBuiltIn = true,
                enrollmentSource = "Built-in System",
                requestedScopesCsv = coreScopes,
                approvedScopesCsv = coreScopes,
                apiKeyPrefix = coreCreds.prefix,
                apiKeyHash = coreCreds.apiKeyHash,
                hmacSecret = coreCreds.hmacSecret,
                signatureVerified = true,
                lastLatencyMs = 1L,
                lastHeartbeatMs = now,
                createdAtMs = now,
            ),
        )

        db.pluginDao().upsert(
            PluginEntity(
                id = "shared_kv",
                name = "Shared Context KV",
                version = "1.0.0",
                description = "Persistent key-value blackboard so integrated apps, scripts, and routing rules can exchange shared state securely.",
                vendor = "Android-MCP-Hub--Runixlabs",
                transport = TransportType.LOCAL_BUILTIN.name,
                endpointUrl = "local://hub/shared-kv",
                authType = AuthType.NONE.name,
                authHeaderName = "Authorization",
                authSecretValue = "",
                protocolVersion = "2025-03-26",
                trustStatus = TrustStatus.TRUSTED.name,
                connectionStatus = ConnectionStatus.CONNECTED.name,
                enabled = true,
                isBuiltIn = true,
                enrollmentSource = "Built-in System",
                requestedScopesCsv = kvScopes,
                approvedScopesCsv = kvScopes,
                apiKeyPrefix = kvCreds.prefix,
                apiKeyHash = kvCreds.apiKeyHash,
                hmacSecret = kvCreds.hmacSecret,
                signatureVerified = true,
                lastLatencyMs = 2L,
                lastHeartbeatMs = now,
                createdAtMs = now,
            ),
        )

        db.pluginDao().upsert(
            PluginEntity(
                id = "intent_gateway",
                name = "Android Intent Gateway",
                version = "1.0.0",
                description = "Zero-permission Intent & Deep Link router connecting external Android apps via ACTION_SEND and mcphub:// links.",
                vendor = "Android-MCP-Hub--Runixlabs",
                transport = TransportType.ANDROID_INTENT.name,
                endpointUrl = "mcphub://register",
                authType = AuthType.HMAC_SIGNED.name,
                authHeaderName = "X-Hub-Signature",
                authSecretValue = "",
                protocolVersion = "2025-03-26",
                trustStatus = TrustStatus.TRUSTED.name,
                connectionStatus = ConnectionStatus.CONNECTED.name,
                enabled = true,
                isBuiltIn = true,
                enrollmentSource = "Built-in System",
                requestedScopesCsv = intentScopes,
                approvedScopesCsv = intentScopes,
                apiKeyPrefix = intentCreds.prefix,
                apiKeyHash = intentCreds.apiKeyHash,
                hmacSecret = intentCreds.hmacSecret,
                signatureVerified = true,
                lastLatencyMs = 1L,
                lastHeartbeatMs = now,
                createdAtMs = now,
            ),
        )

        db.capabilityDao().insertAll(
            listOf(
                CapabilityEntity(
                    pluginId = "hub_core",
                    kind = CapabilityKind.TOOL.name,
                    name = "device_status",
                    description = "Read live Android battery, memory, network state, and hub uptime.",
                    inputSchemaJson = """{"type":"object","properties":{"includeMemory":{"type":"boolean","description":"Include JVM heap usage details"}}}""",
                ),
                CapabilityEntity(
                    pluginId = "hub_core",
                    kind = CapabilityKind.TOOL.name,
                    name = "echo",
                    description = "Echo back any JSON message with server timestamp and request ID.",
                    inputSchemaJson = """{"type":"object","properties":{"message":{"type":"string","description":"Message to echo back"},"tag":{"type":"string","description":"Optional correlation tag"}}}""",
                ),
                CapabilityEntity(
                    pluginId = "hub_core",
                    kind = CapabilityKind.TOOL.name,
                    name = "transform_json",
                    description = "Map or format input text into a normalized JSON envelope.",
                    inputSchemaJson = """{"type":"object","properties":{"payload":{"type":"string","description":"Input text or JSON string"},"label":{"type":"string","description":"Target field label"}}}""",
                ),
                CapabilityEntity(
                    pluginId = "hub_core",
                    kind = CapabilityKind.TOOL.name,
                    name = "http_relay",
                    description = "Execute a real outbound HTTPS request to an external API or webhook.",
                    inputSchemaJson = """{"type":"object","properties":{"url":{"type":"string","description":"Target HTTPS URL"},"method":{"type":"string","description":"GET, POST, or PUT"},"body":{"type":"string","description":"Optional JSON body"}}}""",
                ),
                CapabilityEntity(
                    pluginId = "hub_core",
                    kind = CapabilityKind.TOOL.name,
                    name = "list_plugins",
                    description = "Return metadata and trust status for all registered hub plugins.",
                    inputSchemaJson = """{"type":"object","properties":{"trustedOnly":{"type":"boolean","description":"Filter to trusted plugins only"}}}""",
                ),
                CapabilityEntity(
                    pluginId = "hub_core",
                    kind = CapabilityKind.RESOURCE.name,
                    name = "hub://registry/manifest",
                    description = "Universal plugin registration schema (mcp-hub-plugin/v1).",
                    inputSchemaJson = """{"type":"object","properties":{}}""",
                ),
                CapabilityEntity(
                    pluginId = "hub_core",
                    kind = CapabilityKind.PROMPT.name,
                    name = "integration_blueprint",
                    description = "Prompt template for onboarding an external program to the hub.",
                    inputSchemaJson = """{"type":"object","properties":{"systemName":{"type":"string","description":"Name of system to integrate"}}}""",
                ),
                CapabilityEntity(
                    pluginId = "shared_kv",
                    kind = CapabilityKind.TOOL.name,
                    name = "store_kv",
                    description = "Save a key-value entry in the persistent cross-app context store.",
                    inputSchemaJson = """{"type":"object","properties":{"key":{"type":"string","description":"Context key"},"value":{"type":"string","description":"Stored value"},"contentType":{"type":"string","description":"MIME type, e.g. application/json"}}}""",
                ),
                CapabilityEntity(
                    pluginId = "shared_kv",
                    kind = CapabilityKind.TOOL.name,
                    name = "read_kv",
                    description = "Read a value from the shared context blackboard by key.",
                    inputSchemaJson = """{"type":"object","properties":{"key":{"type":"string","description":"Context key to read"}}}""",
                ),
                CapabilityEntity(
                    pluginId = "shared_kv",
                    kind = CapabilityKind.TOOL.name,
                    name = "list_kv",
                    description = "List all keys currently stored in the shared context blackboard.",
                    inputSchemaJson = """{"type":"object","properties":{}}""",
                ),
                CapabilityEntity(
                    pluginId = "intent_gateway",
                    kind = CapabilityKind.TOOL.name,
                    name = "dispatch_share",
                    description = "Open the Android Share Sheet to send routed output to any installed app.",
                    inputSchemaJson = """{"type":"object","properties":{"text":{"type":"string","description":"Text or JSON payload to share"},"subject":{"type":"string","description":"Optional share subject"}}}""",
                ),
                CapabilityEntity(
                    pluginId = "intent_gateway",
                    kind = CapabilityKind.EVENT.name,
                    name = "on_share_received",
                    description = "Fires when another Android app shares text or JSON to Android-MCP-Hub--Runixlabs.",
                    inputSchemaJson = """{"type":"object","properties":{"text":{"type":"string"}}}""",
                ),
            ),
        )

        db.routingRuleDao().upsert(
            RoutingRuleEntity(
                id = "route_telemetry_snapshot",
                name = "Telemetry Snapshot → Shared KV",
                description = "Captures live Android device & hub health and persists it into Shared Context KV for connected plugins.",
                triggerType = RouteTriggerType.MANUAL.name,
                triggerKey = "telemetry_sync",
                sourcePluginId = "hub_core",
                stepsJson = RouteStep.listToJson(
                    listOf(
                        RouteStep(
                            id = "s1",
                            label = "Read Device Status",
                            targetPluginId = "hub_core",
                            targetToolName = "device_status",
                            argumentsTemplateJson = """{"includeMemory":true}""",
                            outputKey = "health",
                        ),
                        RouteStep(
                            id = "s2",
                            label = "Persist Snapshot",
                            targetPluginId = "shared_kv",
                            targetToolName = "store_kv",
                            argumentsTemplateJson = """{"key":"last_health_snapshot","value":"{{prev.result}}","contentType":"application/json"}""",
                            outputKey = "saved",
                        ),
                    ),
                ),
                enabled = true,
                createdAtMs = now,
            ),
        )

        db.routingRuleDao().upsert(
            RoutingRuleEntity(
                id = "route_share_capture",
                name = "Android Share → Normalize & Save",
                description = "Receives shared text or JSON from any Android app, normalizes it, and stores it in Shared Context KV.",
                triggerType = RouteTriggerType.SHARE_INTENT.name,
                triggerKey = "ACTION_SEND",
                sourcePluginId = "intent_gateway",
                stepsJson = RouteStep.listToJson(
                    listOf(
                        RouteStep(
                            id = "s1",
                            label = "Transform Payload",
                            targetPluginId = "hub_core",
                            targetToolName = "transform_json",
                            argumentsTemplateJson = """{"payload":"{{input.text}}","label":"shared_item"}""",
                            outputKey = "normalized",
                        ),
                        RouteStep(
                            id = "s2",
                            label = "Store Context",
                            targetPluginId = "shared_kv",
                            targetToolName = "store_kv",
                            argumentsTemplateJson = """{"key":"latest_share","value":"{{prev.result}}","contentType":"application/json"}""",
                            outputKey = "stored",
                        ),
                    ),
                ),
                enabled = true,
                createdAtMs = now,
            ),
        )

        db.sharedKvDao().upsert(
            SharedKvEntity(
                key = "hub_protocol_version",
                value = "2025-03-26",
                contentType = "text/plain",
                updatedBy = "hub_core",
                updatedAtMs = now,
            ),
        )
        db.sharedKvDao().upsert(
            SharedKvEntity(
                key = "registry_schema",
                value = "mcp-hub-plugin/v1",
                contentType = "text/plain",
                updatedBy = "hub_core",
                updatedAtMs = now,
            ),
        )

        db.trafficLogDao().insert(
            TrafficLogEntity(
                timestampMs = now,
                direction = TrafficDirection.INTERNAL.name,
                method = "hub/initialize",
                sourceName = "System Boot",
                targetName = "Local Hub Core",
                pluginId = "hub_core",
                statusCode = 200,
                success = true,
                durationMs = 4L,
                requestJson = """{"jsonrpc":"2.0","method":"hub/initialize","params":{"protocolVersion":"2025-03-26"}}""",
                responseJson = """{"jsonrpc":"2.0","result":{"registry":"mcp-hub-plugin/v1","builtInPlugins":3,"status":"READY"}}""",
            ),
        )

        db.policyRuleDao().upsert(
            PolicyRuleEntity(
                id = "policy_example_host_allowlist",
                name = "Relay Host Allowlist (Example)",
                ruleType = "HOST_ALLOWLIST",
                targetPattern = "hub_core.http_relay",
                ruleValue = "api.github.com, httpbin.org",
                workspaceId = "all",
                enabled = false,
                createdAtMs = now,
            ),
        )
    }
}
