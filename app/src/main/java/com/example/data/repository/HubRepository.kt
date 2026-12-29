package com.example.data.repository

import android.content.Context
import com.example.ai.AiGovernanceContextBuilder
import com.example.ai.AiGovernanceEngine
import com.example.ai.GovernanceAnalysisResult
import com.example.ai.GovernanceChatMessage
import com.example.data.local.CapabilityEntity
import com.example.data.local.CanaryConfigEntity
import com.example.data.local.ConfigSnapshotEntity
import com.example.data.local.ConnectionMemoryEntity
import com.example.data.local.DeadLetterEntity
import com.example.data.local.EventSubscriptionEntity
import com.example.data.local.GovernanceActionEntity
import com.example.data.local.HubDatabase
import com.example.data.local.HubSeeder
import com.example.data.local.MeshPeerEntity
import com.example.data.local.MetricRollupEntity
import com.example.data.local.PluginEntity
import com.example.data.local.PolicyRuleEntity
import com.example.data.local.RoutingRuleEntity
import com.example.data.local.ScheduledTriggerEntity
import com.example.data.local.SharedKvEntity
import com.example.data.local.SloRuleEntity
import com.example.data.local.TrafficLogEntity
import com.example.data.model.CapabilityKind
import com.example.data.model.ConnectionStatus
import com.example.data.model.ParsedPluginManifest
import com.example.data.model.RouteExecutionReport
import com.example.data.model.RouteStep
import com.example.data.model.StepExecutionResult
import com.example.data.model.TrafficDirection
import com.example.data.model.TransportType
import com.example.data.model.TrustStatus
import com.example.data.preferences.HubPreferences
import com.example.data.preferences.HubSettings
import com.example.performance.AnomalyAlert
import com.example.performance.BackpressureQueue
import com.example.performance.BatchedLogBuffer
import com.example.performance.BenchmarkReport
import com.example.performance.BenchmarkRunner
import com.example.performance.BulkheadAndPriorityScheduler
import com.example.performance.ChaosInjector
import com.example.performance.ChaosRule
import com.example.performance.EwmaAnomalyDetector
import com.example.performance.EwmaEndpointBalancer
import com.example.performance.HardwareMtlsIdentity
import com.example.performance.HubEvent
import com.example.performance.HubEventBus
import com.example.performance.IdempotencyGuard
import com.example.performance.JsonPathLite
import com.example.performance.JsonSecurityAndSchemaGate
import com.example.performance.MtlsIdentityInfo
import com.example.performance.PerformanceTelemetrySnapshot
import com.example.performance.PoolDiagnosticsSnapshot
import com.example.performance.ResponseCacheAndCoalescer
import com.example.protocol.ConformanceReport
import com.example.protocol.ConformanceTester
import com.example.protocol.DeviceTelemetry
import com.example.protocol.HubConfigPortability
import com.example.protocol.LanDiscoveryManager
import com.example.protocol.LocalHubRequestHandler
import com.example.protocol.LocalMcpServer
import com.example.protocol.McpCallResult
import com.example.protocol.McpProtocolClient
import com.example.protocol.OpenApiImporter
import com.example.protocol.OtlpExporter
import com.example.protocol.SchemaDiffEngine
import com.example.protocol.TraceContextIds
import com.example.security.EncryptedBackupManager
import com.example.security.IssuedPluginCredentials
import com.example.security.KeystoreVault
import com.example.security.LogRedactor
import com.example.security.MtlsHelper
import com.example.ai.GeneratedPolicyDraft
import com.example.ai.GeneratedRouteDraft
import com.example.data.model.RouteTriggerType
import com.example.protocol.BundleImportAnalysis
import com.example.security.PluginSecurityManager
import com.example.security.PolicyEngine
import com.example.security.RateLimiterAndGuard
import com.example.security.SessionTokenManager
import com.example.system.HubGatewayService
import com.example.system.HubHealthWorker
import com.example.system.HubNotificationHelper
import com.example.system.HubStatusWidget
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

data class PluginRegistrationResult(
    val plugin: PluginEntity,
    val issuedCredentials: IssuedPluginCredentials,
)

data class PendingToolApproval(
    val id: String,
    val pluginId: String,
    val pluginName: String,
    val toolName: String,
    val argumentsJson: String,
    val policyName: String,
    val reason: String,
)

class HubRepository(
    private val appContext: Context,
    private val db: HubDatabase = HubDatabase.getInstance(appContext),
    val prefs: HubPreferences = HubPreferences(appContext),
) : LocalHubRequestHandler {

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val protocolClient = McpProtocolClient(appContext.applicationContext)
    val localServer = LocalMcpServer(repoScope, this)
    val lanDiscovery = LanDiscoveryManager(appContext.applicationContext)

    val responseCache = ResponseCacheAndCoalescer()
    val bulkhead = BulkheadAndPriorityScheduler()
    val idempotency = IdempotencyGuard()
    val chaos = ChaosInjector()
    val aiEngine = AiGovernanceEngine()
    val anomalyDetector = EwmaAnomalyDetector()
    val backpressure = BackpressureQueue(32)
    val logBuffer = BatchedLogBuffer()
    val endpointBalancer = EwmaEndpointBalancer()

    private val backgroundLoopsStarted = AtomicBoolean(false)
    private val lastAutoWatchdogRunMs = AtomicLong(0L)
    private val lastPruneTimeMs = AtomicLong(0L)

    private val _pendingApproval = MutableStateFlow<PendingToolApproval?>(null)
    val pendingApprovalFlow: StateFlow<PendingToolApproval?> = _pendingApproval.asStateFlow()
    @Volatile
    private var activeApprovalDeferred: CompletableDeferred<Boolean>? = null

    fun resolveToolApproval(approved: Boolean) {
        activeApprovalDeferred?.complete(approved)
        activeApprovalDeferred = null
        _pendingApproval.value = null
    }

    val pluginsFlow: Flow<List<PluginEntity>> = db.pluginDao().observeAll()
    val capabilitiesFlow: Flow<List<CapabilityEntity>> = db.capabilityDao().observeAll()
    val routesFlow: Flow<List<RoutingRuleEntity>> = db.routingRuleDao().observeAll()
    val trafficLogsFlow: Flow<List<TrafficLogEntity>> = db.trafficLogDao().observeRecent()
    val sharedKvFlow: Flow<List<SharedKvEntity>> = db.sharedKvDao().observeAll()
    val meshPeersFlow: Flow<List<MeshPeerEntity>> = db.meshPeerDao().observeAll()
    val policiesFlow: Flow<List<PolicyRuleEntity>> = db.policyRuleDao().observeAll()
    val deadLettersFlow: Flow<List<DeadLetterEntity>> = db.deadLetterDao().observeAll()
    val metricRollupsFlow: Flow<List<MetricRollupEntity>> = db.metricRollupDao().observeRecent()
    val sloRulesFlow: Flow<List<SloRuleEntity>> = db.sloRuleDao().observeAll()
    val canaryConfigsFlow: Flow<List<CanaryConfigEntity>> = db.canaryConfigDao().observeAll()
    val scheduledTriggersFlow: Flow<List<ScheduledTriggerEntity>> = db.scheduledTriggerDao().observeAll()
    val connectionMemoriesFlow: Flow<List<ConnectionMemoryEntity>> = db.connectionMemoryDao().observeAll()
    val configSnapshotsFlow: Flow<List<ConfigSnapshotEntity>> = db.configSnapshotDao().observeAll()
    val governanceActionsFlow: Flow<List<GovernanceActionEntity>> = db.governanceActionDao().observeAll()
    val eventSubscriptionsFlow: Flow<List<EventSubscriptionEntity>> = db.eventSubscriptionDao().observeAll()
    val settingsFlow: Flow<HubSettings> = prefs.settingsFlow
    val serverStatusFlow = localServer.status

    @Volatile
    var onShareDispatchRequest: ((text: String, subject: String) -> Unit)? = null

    fun getPerformanceTelemetry(): PerformanceTelemetrySnapshot = PerformanceTelemetrySnapshot(
        cacheHits = responseCache.hits.get(),
        cacheMisses = responseCache.misses.get(),
        coalescedRequests = responseCache.coalesced.get(),
        cachedEntries = responseCache.size(),
        bulkheadRejections = bulkhead.rejections.get(),
        idempotencyDedups = idempotency.dedups.get(),
        chaosFaultsInjected = chaos.faultsInjected.get(),
        warmWebSockets = protocolClient.warmSocketCount(),
    )

    fun getPoolDiagnostics(): PoolDiagnosticsSnapshot {
        val rt = Runtime.getRuntime()
        return PoolDiagnosticsSnapshot(
            idleConnections = protocolClient.idleConnectionCount(),
            totalConnections = protocolClient.totalConnectionCount(),
            runningCalls = protocolClient.runningCallCount(),
            queuedCalls = protocolClient.queuedCallCount(),
            warmWebSockets = protocolClient.warmSocketCount(),
            lastHandshakeMs = protocolClient.lastHandshakeDurationMs(),
            backpressureDepth = backpressure.currentDepth(),
            backpressureRejected = backpressure.rejected.get(),
            pendingLogFlush = logBuffer.pendingCount(),
            flushedLogBatches = logBuffer.flushedBatches.get(),
            pubSubEventsEmitted = HubEventBus.publishedCount.get(),
            heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L),
            heapMaxMb = (rt.maxMemory() / (1024L * 1024L)).coerceAtLeast(1L),
        )
    }

    fun getRecentAnomalies(): List<AnomalyAlert> = anomalyDetector.getRecentAlerts()
    fun clearAnomalies() = anomalyDetector.clearAlerts()
    fun getMtlsIdentity(): MtlsIdentityInfo = HardwareMtlsIdentity.inspectOrStatus()
    fun generateMtlsIdentity(): Result<MtlsIdentityInfo> = HardwareMtlsIdentity.generateKeypair()
    suspend fun searchTrafficLogs(query: String): List<TrafficLogEntity> =
        if (query.isBlank()) emptyList() else db.trafficLogDao().searchLogs(query.trim())

    suspend fun initializeHub() {
        val token = prefs.ensureBootstrapToken()
        val settings = prefs.settingsFlow.first()
        HubSeeder.seedIfEmpty(db, settings.serverPort)
        syncConnectionMemorySnapshot()
        if (backgroundLoopsStarted.compareAndSet(false, true)) {
            logBuffer.startFlusher(repoScope) { batch ->
                db.trafficLogDao().insertAll(batch)
                val now = System.currentTimeMillis()
                if (now - lastPruneTimeMs.get() > 15_000L) {
                    lastPruneTimeMs.set(now)
                    val retention = prefs.settingsFlow.first().logRetentionLimit.coerceIn(100, 5000)
                    db.trafficLogDao().pruneTo(retention)
                }
            }
            repoScope.launch {
                HubEventBus.events.collect { event ->
                    val subs = db.eventSubscriptionDao().getEnabledOnce().filter {
                        it.topic.equals(event.topic, ignoreCase = true) &&
                            (it.filterKey.isBlank() ||
                                event.sourceId.contains(it.filterKey, ignoreCase = true) ||
                                event.summary.contains(it.filterKey, ignoreCase = true))
                    }
                    val now = System.currentTimeMillis()
                    subs.forEach { sub ->
                        db.eventSubscriptionDao().recordTrigger(sub.id, now)
                        launch {
                            runRoutingRule(sub.ruleId, event.summary)
                        }
                    }
                }
            }
        }
        if (settings.autoStartServer && token.isNotBlank()) {
            localServer.start(settings.serverPort)
            if (settings.foregroundGatewayEnabled) {
                HubGatewayService.start(appContext, settings.serverPort)
            }
        }
        if (settings.periodicHealthEnabled) {
            HubHealthWorker.schedule(appContext, settings.healthCheckIntervalMinutes)
        }
        pushWidgetStatus()
    }

    private suspend fun syncConnectionMemorySnapshot() {
        val now = System.currentTimeMillis()
        db.pluginDao().getAllOnce().forEach { p ->
            val existing = db.connectionMemoryDao().getById(p.id)
            if (existing == null) {
                db.connectionMemoryDao().upsert(
                    ConnectionMemoryEntity(
                        pluginId = p.id,
                        name = p.name,
                        transport = p.transport,
                        endpointUrl = p.endpointUrl,
                        lastTrustStatus = p.trustStatus,
                        lastConnectionStatus = p.connectionStatus,
                        active = true,
                        firstSeenMs = p.createdAtMs.takeIf { it > 0L } ?: now,
                        lastSeenMs = now,
                    ),
                )
            } else if (!existing.active || existing.endpointUrl != p.endpointUrl || existing.lastTrustStatus != p.trustStatus) {
                db.connectionMemoryDao().upsert(
                    existing.copy(
                        name = p.name,
                        transport = p.transport,
                        endpointUrl = p.endpointUrl,
                        lastTrustStatus = p.trustStatus,
                        lastConnectionStatus = p.connectionStatus,
                        active = true,
                        lastSeenMs = now,
                    ),
                )
            }
        }
    }

    fun startLocalServer(port: Int) {
        localServer.start(port)
        repoScope.launch {
            if (prefs.settingsFlow.first().foregroundGatewayEnabled) {
                HubGatewayService.start(appContext, port)
            }
        }
        HubStatusWidget.pushUpdate(appContext, "Listening on :$port", "LIVE")
    }

    fun stopLocalServer() {
        localServer.stop()
        HubGatewayService.stop(appContext)
        HubStatusWidget.pushUpdate(appContext, "Server stopped", "IDLE")
    }

    fun closeWarmSockets() {
        protocolClient.closeWarmSockets()
    }

    fun readDeviceTelemetry(): DeviceTelemetry = protocolClient.readDeviceTelemetry()

    suspend fun registerPlugin(
        manifest: ParsedPluginManifest,
        authSecretValue: String = "",
        customHeadersJson: String = "{}",
        trustImmediately: Boolean = true,
        approvedScopes: Set<String> = manifest.requestedScopes.toSet(),
        workspaceId: String? = null,
    ): PluginRegistrationResult {
        val settings = prefs.settingsFlow.first()
        val targetWorkspace = workspaceId ?: settings.activeWorkspaceId
        val creds = PluginSecurityManager.issueCredentials()
        val now = System.currentTimeMillis()
        val trust = if (trustImmediately) TrustStatus.TRUSTED else TrustStatus.PENDING_REVIEW
        val conn = if (trustImmediately) ConnectionStatus.IDLE else ConnectionStatus.OFFLINE
        val safeApproved = if (trustImmediately) approvedScopes else emptySet()

        // Encrypt sensitive auth secret and HMAC secret using Hardware-Backed Android Keystore
        val encryptedSecret = KeystoreVault.encrypt(authSecretValue)
        val encryptedHmac = KeystoreVault.encrypt(creds.hmacSecret)

        val entity = PluginEntity(
            id = manifest.id,
            name = manifest.name,
            version = manifest.version,
            description = manifest.description,
            vendor = manifest.vendor,
            transport = manifest.transport.name,
            endpointUrl = manifest.endpointUrl,
            authType = manifest.authType.name,
            authHeaderName = manifest.authHeaderName,
            authSecretValue = encryptedSecret,
            customHeadersJson = customHeadersJson.ifBlank { "{}" },
            protocolVersion = manifest.protocolVersion,
            trustStatus = trust.name,
            connectionStatus = conn.name,
            enabled = true,
            isBuiltIn = false,
            enrollmentSource = manifest.enrollmentSource,
            requestedScopesCsv = manifest.requestedScopes.joinToString(","),
            approvedScopesCsv = safeApproved.joinToString(","),
            apiKeyPrefix = creds.prefix,
            apiKeyHash = creds.apiKeyHash,
            hmacSecret = encryptedHmac,
            signatureVerified = trustImmediately,
            lastLatencyMs = 0L,
            lastHeartbeatMs = now,
            workspaceId = targetWorkspace,
            createdAtMs = now,
        )

        db.pluginDao().upsert(entity)
        db.capabilityDao().deleteForPlugin(entity.id)
        if (manifest.capabilities.isNotEmpty()) {
            db.capabilityDao().insertAll(
                manifest.capabilities.map { cap ->
                    val hash = SchemaDiffEngine.hashSchema(cap.inputSchemaJson)
                    CapabilityEntity(
                        pluginId = entity.id,
                        kind = cap.kind.name,
                        name = cap.name,
                        description = cap.description,
                        inputSchemaJson = cap.inputSchemaJson,
                        httpMethod = cap.httpMethod,
                        pathSuffix = cap.pathSuffix,
                        schemaHash = hash,
                        schemaHistoryJson = SchemaDiffEngine.appendHistory("[]", hash, cap.inputSchemaJson),
                    )
                },
            )
        }

        if (!trustImmediately) {
            HubNotificationHelper.postAlert(
                appContext,
                2001,
                "Plugin Awaiting Review",
                "${entity.name} enrolled via ${manifest.enrollmentSource}.",
            )
        }

        recordTraffic(
            direction = if (manifest.enrollmentSource.contains("Loopback") || manifest.enrollmentSource.contains("Intent")) {
                TrafficDirection.INBOUND
            } else {
                TrafficDirection.INTERNAL
            },
            method = "plugins/register",
            sourceName = manifest.enrollmentSource,
            targetName = entity.name,
            pluginId = entity.id,
            statusCode = if (trustImmediately) 201 else 202,
            success = true,
            durationMs = 6L,
            requestJson = JSONObject().apply {
                put("id", manifest.id)
                put("name", manifest.name)
                put("transport", manifest.transport.name)
                put("workspace", targetWorkspace)
                put("scopes", JSONArray(manifest.requestedScopes))
                put("capabilitiesCount", manifest.capabilities.size)
            }.toString(),
            responseJson = JSONObject().apply {
                put("pluginId", entity.id)
                put("trustStatus", trust.name)
                put("apiKeyPrefix", creds.prefix)
                put("vaultEncrypted", KeystoreVault.isEncrypted(encryptedHmac))
            }.toString(),
        )
        val prevMem = db.connectionMemoryDao().getById(entity.id)
        db.connectionMemoryDao().upsert(
            (prevMem ?: ConnectionMemoryEntity(
                pluginId = entity.id,
                name = entity.name,
                transport = entity.transport,
                endpointUrl = entity.endpointUrl,
                lastTrustStatus = entity.trustStatus,
                lastConnectionStatus = entity.connectionStatus,
                firstSeenMs = now,
            )).copy(
                name = entity.name,
                transport = entity.transport,
                endpointUrl = entity.endpointUrl,
                lastTrustStatus = entity.trustStatus,
                lastConnectionStatus = entity.connectionStatus,
                active = true,
                lastSeenMs = now,
            ),
        )
        HubEventBus.publish(HubEvent("PLUGIN_REGISTERED", entity.id, "Plugin '${entity.name}' enrolled (${trust.name})"))
        pushWidgetStatus()
        return PluginRegistrationResult(entity, creds)
    }

    suspend fun importOpenApiSpec(rawJson: String, fallbackUrl: String = ""): Result<PluginRegistrationResult> {
        val parsed = OpenApiImporter.parseOpenApiSpec(rawJson, fallbackUrl)
        return parsed.map { manifest ->
            registerPlugin(manifest, trustImmediately = true)
        }
    }

    suspend fun runConformanceTest(pluginId: String): ConformanceReport? {
        val rawPlugin = db.pluginDao().getById(pluginId) ?: return null
        val decrypted = decryptPluginSecrets(rawPlugin)
        val caps = db.capabilityDao().getForPluginOnce(pluginId)
        val report = ConformanceTester.runSuite(decrypted, protocolClient, caps.size)
        recordTraffic(
            direction = TrafficDirection.INTERNAL,
            method = "plugins/conformance",
            sourceName = "Conformance Suite",
            targetName = rawPlugin.name,
            pluginId = pluginId,
            statusCode = 200,
            success = report.score >= 60,
            durationMs = report.checks.sumOf { it.latencyMs },
            requestJson = """{"pluginId":"$pluginId"}""",
            responseJson = JSONObject().put("grade", report.grade).put("score", report.score).toString(),
        )
        return report
    }

    suspend fun discoverRemoteManifest(url: String, bearerToken: String): Result<ParsedPluginManifest> =
        protocolClient.fetchRemoteManifest(url, bearerToken)

    suspend fun approvePlugin(pluginId: String, approvedScopes: Set<String>) {
        db.pluginDao().updateTrust(
            id = pluginId,
            status = TrustStatus.TRUSTED.name,
            approvedScopes = approvedScopes.joinToString(","),
            connStatus = ConnectionStatus.IDLE.name,
        )
        val p = db.pluginDao().getById(pluginId)
        recordTraffic(
            direction = TrafficDirection.INTERNAL,
            method = "plugins/approve",
            sourceName = "Security Admin",
            targetName = p?.name ?: pluginId,
            pluginId = pluginId,
            statusCode = 200,
            success = true,
            durationMs = 2L,
            requestJson = JSONObject().put("approvedScopes", JSONArray(approvedScopes.toList())).toString(),
            responseJson = """{"trustStatus":"TRUSTED"}""",
        )
        pushWidgetStatus()
    }

    suspend fun setPluginTrust(pluginId: String, status: TrustStatus) {
        val p = db.pluginDao().getById(pluginId) ?: return
        val approved = if (status == TrustStatus.TRUSTED) {
            p.approvedScopesCsv.ifBlank { p.requestedScopesCsv }
        } else if (status == TrustStatus.REVOKED) "" else p.approvedScopesCsv
        val conn = when (status) {
            TrustStatus.TRUSTED -> if (p.isBuiltIn) ConnectionStatus.CONNECTED.name else ConnectionStatus.IDLE.name
            TrustStatus.QUARANTINED -> ConnectionStatus.DEGRADED.name
            TrustStatus.REVOKED, TrustStatus.PENDING_REVIEW -> ConnectionStatus.OFFLINE.name
        }
        db.pluginDao().updateTrust(pluginId, status.name, approved, conn)
        recordTraffic(
            direction = TrafficDirection.INTERNAL,
            method = "plugins/trust/${status.name.lowercase()}",
            sourceName = "Security Admin",
            targetName = p.name,
            pluginId = pluginId,
            statusCode = 200,
            success = true,
            durationMs = 1L,
            requestJson = """{"pluginId":"$pluginId"}""",
            responseJson = """{"trustStatus":"${status.name}"}""",
        )
        pushWidgetStatus()
    }

    suspend fun setPluginSandbox(pluginId: String, enabled: Boolean) {
        val p = db.pluginDao().getById(pluginId) ?: return
        db.pluginDao().update(p.copy(sandboxMode = enabled))
    }

    suspend fun setPluginRateLimit(pluginId: String, maxPerMin: Int) {
        val p = db.pluginDao().getById(pluginId) ?: return
        db.pluginDao().update(p.copy(rateLimitPerMin = maxPerMin.coerceIn(1, 1000)))
    }

    suspend fun updatePluginScopes(pluginId: String, scopes: Set<String>) {
        val p = db.pluginDao().getById(pluginId) ?: return
        db.pluginDao().update(p.copy(approvedScopesCsv = scopes.joinToString(",")))
    }

    suspend fun updatePluginCaCert(pluginId: String, caCertPem: String): String {
        val p = db.pluginDao().getById(pluginId) ?: return ""
        val trimmed = caCertPem.trim()
        val fp = if (trimmed.isNotBlank()) MtlsHelper.certFingerprint(trimmed) else ""
        db.pluginDao().update(p.copy(caCertPem = trimmed, certFingerprint = fp))
        return fp
    }

    suspend fun setPluginFailoverPeer(pluginId: String, peerId: String) {
        val p = db.pluginDao().getById(pluginId) ?: return
        db.pluginDao().update(p.copy(failoverPeerId = peerId))
    }

    suspend fun acknowledgeSchemaDrift(capabilityId: Long) {
        db.capabilityDao().clearBreakingFlag(capabilityId)
    }

    suspend fun rotatePluginCredentials(pluginId: String): IssuedPluginCredentials? {
        val p = db.pluginDao().getById(pluginId) ?: return null
        val fresh = PluginSecurityManager.issueCredentials()
        val encHmac = KeystoreVault.encrypt(fresh.hmacSecret)
        db.pluginDao().rotateCredentials(pluginId, fresh.prefix, fresh.apiKeyHash, encHmac)
        recordTraffic(
            direction = TrafficDirection.INTERNAL,
            method = "plugins/rotate_key",
            sourceName = "Security Admin",
            targetName = p.name,
            pluginId = pluginId,
            statusCode = 200,
            success = true,
            durationMs = 2L,
            requestJson = """{"pluginId":"$pluginId"}""",
            responseJson = """{"newPrefix":"${fresh.prefix}","encryptedAtRest":true}""",
        )
        return fresh
    }

    suspend fun deletePlugin(pluginId: String) {
        val p = db.pluginDao().getById(pluginId) ?: return
        if (p.isBuiltIn) return
        saveConfigSnapshot("Before removing ${p.name}")
        db.connectionMemoryDao().markArchived(pluginId, System.currentTimeMillis())
        db.pluginDao().deleteById(pluginId)
        recordTraffic(
            direction = TrafficDirection.INTERNAL,
            method = "plugins/unregister",
            sourceName = "Security Admin",
            targetName = p.name,
            pluginId = pluginId,
            statusCode = 200,
            success = true,
            durationMs = 1L,
            requestJson = """{"pluginId":"$pluginId"}""",
            responseJson = """{"deleted":true,"archivedInMemory":true}""",
        )
        pushWidgetStatus()
    }

    suspend fun pingAndSyncPlugin(pluginId: String): McpCallResult {
        val rawPlugin = db.pluginDao().getById(pluginId)
            ?: return McpCallResult(false, 404, 0, "{}", """{"error":"Plugin not found"}""", "Plugin not found")
        val plugin = decryptPluginSecrets(rawPlugin)

        if (plugin.isBuiltIn) {
            val now = System.currentTimeMillis()
            val statusJson = protocolClient.buildDeviceStatusJson(
                uptimeSeconds = uptimeSeconds(),
                port = localServer.status.value.port,
                pluginCount = db.pluginDao().getAllOnce().size,
                includeMemory = true,
            )
            db.pluginDao().updateHealth(plugin.id, ConnectionStatus.CONNECTED.name, 1L, now, "")
            recordTraffic(
                direction = TrafficDirection.INTERNAL,
                method = "ping",
                sourceName = "Android-MCP-Hub--Runixlabs",
                targetName = plugin.name,
                pluginId = plugin.id,
                statusCode = 200,
                success = true,
                durationMs = 1L,
                requestJson = """{"jsonrpc":"2.0","method":"ping"}""",
                responseJson = statusJson,
            )
            return McpCallResult(true, 200, 1L, """{"method":"ping"}""", statusJson)
        }

        val initResult = protocolClient.pingAndInitialize(plugin)
        val now = System.currentTimeMillis()
        val connStatus = if (initResult.success) ConnectionStatus.CONNECTED else ConnectionStatus.ERROR
        db.pluginDao().updateHealth(plugin.id, connStatus.name, initResult.durationMs, now, initResult.errorMessage)
        recordTraffic(
            direction = TrafficDirection.OUTBOUND,
            method = "initialize",
            sourceName = "Android-MCP-Hub--Runixlabs",
            targetName = plugin.name,
            pluginId = plugin.id,
            statusCode = initResult.statusCode,
            success = initResult.success,
            durationMs = initResult.durationMs,
            requestJson = initResult.requestJson,
            responseJson = initResult.responseJson,
            errorMessage = initResult.errorMessage,
        )

        if (initResult.success && plugin.transport != TransportType.REST_ADAPTER.name) {
            val (capResult, caps) = protocolClient.listCapabilities(plugin)
            if (caps.isNotEmpty()) {
                val previousByKey = db.capabilityDao().getForPluginOnce(plugin.id)
                    .associateBy { "${it.kind}:${it.name}" }
                var breakingCount = 0
                val updatedEntities = caps.map { incoming ->
                    val prev = previousByKey["${incoming.kind.name}:${incoming.name}"]
                    if (prev == null) {
                        val hash = SchemaDiffEngine.hashSchema(incoming.inputSchemaJson)
                        CapabilityEntity(
                            pluginId = plugin.id,
                            kind = incoming.kind.name,
                            name = incoming.name,
                            description = incoming.description,
                            inputSchemaJson = incoming.inputSchemaJson,
                            schemaHash = hash,
                            schemaHistoryJson = SchemaDiffEngine.appendHistory("[]", hash, incoming.inputSchemaJson),
                        )
                    } else {
                        val diff = SchemaDiffEngine.diffSchemas(prev.inputSchemaJson, incoming.inputSchemaJson)
                        if (diff.isBreaking) breakingCount++
                        val nextHistory = if (diff.hasChanges) {
                            SchemaDiffEngine.appendHistory(prev.schemaHistoryJson, diff.newHash, incoming.inputSchemaJson)
                        } else prev.schemaHistoryJson
                        CapabilityEntity(
                            pluginId = plugin.id,
                            kind = incoming.kind.name,
                            name = incoming.name,
                            description = incoming.description,
                            inputSchemaJson = incoming.inputSchemaJson,
                            httpMethod = prev.httpMethod,
                            pathSuffix = prev.pathSuffix,
                            invocationCount = prev.invocationCount,
                            lastInvokedMs = prev.lastInvokedMs,
                            schemaHash = diff.newHash,
                            schemaHistoryJson = nextHistory,
                            hasBreakingChange = prev.hasBreakingChange || diff.isBreaking,
                            breakingChangeSummary = if (diff.isBreaking) diff.summary else prev.breakingChangeSummary,
                        )
                    }
                }
                db.capabilityDao().deleteForPlugin(plugin.id)
                db.capabilityDao().insertAll(updatedEntities)
                if (breakingCount > 0) {
                    HubNotificationHelper.postAlert(
                        appContext,
                        2003,
                        "Schema Drift Detected",
                        "${plugin.name}: $breakingCount capability schema(s) had breaking changes.",
                    )
                }
            }
            recordTraffic(
                direction = TrafficDirection.OUTBOUND,
                method = "tools/list",
                sourceName = "Android-MCP-Hub--Runixlabs",
                targetName = plugin.name,
                pluginId = plugin.id,
                statusCode = capResult.statusCode,
                success = capResult.success,
                durationMs = capResult.durationMs,
                requestJson = capResult.requestJson,
                responseJson = capResult.responseJson,
                errorMessage = capResult.errorMessage,
            )
        }
        pushWidgetStatus()
        return initResult
    }

    suspend fun executeTool(
        pluginId: String,
        toolName: String,
        argumentsJson: String,
        sourceLabel: String = "Tool Runner",
        traceContext: TraceContextIds = OtlpExporter.newTrace(),
        idempotencyKey: String? = null,
        highPriority: Boolean = false,
    ): McpCallResult {
        if (!backpressure.tryEnter()) {
            val retryAfter = backpressure.jitteredRetryAfterSec()
            val msg = "Backpressure queue saturated; Retry-After: ${retryAfter}s"
            return McpCallResult(false, 503, 1L, argumentsJson, """{"error":"$msg","retryAfterSec":$retryAfter}""", msg)
        }
        try {
            val start = System.currentTimeMillis()
            val settings = prefs.settingsFlow.first()

            // 0. JSON-bomb depth/key/size guard
            JsonSecurityAndSchemaGate.checkJsonBomb(argumentsJson)?.let { bombReason ->
                return McpCallResult(false, 413, 1L, argumentsJson.take(256), """{"error":"$bombReason"}""", bombReason)
            }

            // 0b. SSRF private-IP / metadata shield for http_relay
            if (settings.ssrfShieldEnabled && pluginId == "hub_core" && toolName == "http_relay") {
                val targetUrl = runCatching { JSONObject(argumentsJson).optString("url") }.getOrDefault("")
                if (targetUrl.isNotBlank() && JsonSecurityAndSchemaGate.isSsrfBlocked(targetUrl)) {
                    val msg = "SSRF shield blocked restricted target URL."
                    recordTraffic(TrafficDirection.INTERNAL, "security/ssrf:$toolName", sourceLabel, "Local Hub Core", pluginId, 403, false, 1L, argumentsJson, """{"error":"$msg"}""", msg, traceContext)
                    return McpCallResult(false, 403, 1L, argumentsJson, """{"error":"$msg"}""", msg)
                }
            }

            // 1. Idempotency guard — prevent double execution on retried calls
            idempotency.check(idempotencyKey)?.let { deduped ->
                return deduped
            }

            val initialRawPlugin = db.pluginDao().getById(pluginId)
                ?: return McpCallResult(false, 404, 0, argumentsJson, """{"error":"Plugin '$pluginId' not found"}""", "Plugin not found")

            // 1b. Local JSON Schema validation gate
            val capForGate = db.capabilityDao().getForPluginOnce(pluginId).find { it.name == toolName }
            if (settings.schemaValidationEnabled && capForGate != null) {
                JsonSecurityAndSchemaGate.validateAgainstSchema(argumentsJson, capForGate.inputSchemaJson)?.let { schemaErr ->
                    recordTraffic(TrafficDirection.INTERNAL, "schema/reject:$toolName", sourceLabel, initialRawPlugin.name, pluginId, 422, false, 1L, argumentsJson, """{"error":"$schemaErr"}""", schemaErr, traceContext)
                    return McpCallResult(false, 422, 1L, argumentsJson, """{"error":"$schemaErr"}""", schemaErr)
                }
            }

        // 2. Weighted Canary Routing with automatic rollback
        var activeCanary: CanaryConfigEntity? = null
        var routedToCanary = false
        var effectivePluginId = pluginId
        var rawPlugin = initialRawPlugin

        val matchingCanary = db.canaryConfigDao().getAllOnce().firstOrNull {
            it.enabled && !it.rolledBack && it.primaryPluginId == pluginId &&
                (it.toolName == toolName || it.toolName == "*" || it.toolName.isBlank())
        }
        if (matchingCanary != null) {
            activeCanary = matchingCanary
            val pickCanary = Random.nextInt(100) < matchingCanary.canaryWeightPct.coerceIn(0, 100)
            if (pickCanary) {
                val canaryPlugin = db.pluginDao().getById(matchingCanary.canaryPluginId)
                if (canaryPlugin != null && canaryPlugin.trustStatus == TrustStatus.TRUSTED.name) {
                    routedToCanary = true
                    effectivePluginId = canaryPlugin.id
                    rawPlugin = canaryPlugin
                }
            }
        }

        if (rawPlugin.trustStatus != TrustStatus.TRUSTED.name) {
            val msg = "Blocked: plugin '${rawPlugin.name}' trust status is ${rawPlugin.trustStatus}"
            recordTraffic(TrafficDirection.INTERNAL, "tools/call:$toolName", sourceLabel, rawPlugin.name, effectivePluginId, 403, false, 1L, argumentsJson, """{"error":"$msg"}""", msg, traceContext)
            return McpCallResult(false, 403, 1L, argumentsJson, """{"error":"$msg"}""", msg)
        }

        // Evaluate declarative Zero-Trust Policy Engine
        val policyRules = db.policyRuleDao().getAllOnce()
        val policyDecision = PolicyEngine.evaluate(
            rules = policyRules,
            workspaceId = settings.activeWorkspaceId,
            pluginId = effectivePluginId,
            toolName = toolName,
            argumentsJson = argumentsJson,
        )
        if (!policyDecision.allowed) {
            if (policyDecision.matchedRuleName.isNotBlank()) {
                db.policyRuleDao().incrementHitByName(policyDecision.matchedRuleName)
            }
            if (policyDecision.requiresApproval) {
                val deferred = CompletableDeferred<Boolean>()
                activeApprovalDeferred = deferred
                _pendingApproval.value = PendingToolApproval(
                    id = "hitl_${System.currentTimeMillis()}",
                    pluginId = effectivePluginId,
                    pluginName = rawPlugin.name,
                    toolName = toolName,
                    argumentsJson = argumentsJson.take(1500),
                    policyName = policyDecision.matchedRuleName,
                    reason = policyDecision.reason,
                )
                val approved = withTimeoutOrNull(60_000L) { deferred.await() } ?: false
                if (activeApprovalDeferred === deferred) activeApprovalDeferred = null
                if (_pendingApproval.value?.pluginId == effectivePluginId) _pendingApproval.value = null
                if (!approved) {
                    val msg = "Denied or timed out during human-in-the-loop review ('${policyDecision.matchedRuleName}')."
                    recordTraffic(TrafficDirection.INTERNAL, "policy/hitl_deny:$toolName", sourceLabel, rawPlugin.name, effectivePluginId, 403, false, 1L, argumentsJson, """{"policyBlocked":true,"hitlDenied":true}""", msg, traceContext)
                    return McpCallResult(false, 403, 1L, argumentsJson, """{"error":"$msg"}""", msg)
                }
            } else {
                val msg = policyDecision.reason
                recordTraffic(TrafficDirection.INTERNAL, "policy/deny:$toolName", sourceLabel, rawPlugin.name, effectivePluginId, 403, false, 1L, argumentsJson, """{"policyBlocked":true,"rule":"${policyDecision.matchedRuleName}","reason":"$msg"}""", msg, traceContext)
                return McpCallResult(false, 403, 1L, argumentsJson, """{"error":"$msg","policy":"${policyDecision.matchedRuleName}"}""", msg)
            }
        }

        // Enforce circuit breaker & rate limiter
        if (!rawPlugin.isBuiltIn && RateLimiterAndGuard.isCircuitOpen(effectivePluginId)) {
            val msg = "Circuit breaker OPEN for '${rawPlugin.name}' after repeated errors."
            recordTraffic(TrafficDirection.INTERNAL, "tools/call:$toolName", sourceLabel, rawPlugin.name, effectivePluginId, 503, false, 1L, argumentsJson, """{"error":"$msg"}""", msg, traceContext)
            return McpCallResult(false, 503, 1L, argumentsJson, """{"error":"$msg"}""", msg)
        }
        if (!RateLimiterAndGuard.allowRequest(effectivePluginId, rawPlugin.rateLimitPerMin)) {
            val msg = "Rate limit exceeded (${rawPlugin.rateLimitPerMin}/min) for '${rawPlugin.name}'."
            recordTraffic(TrafficDirection.INTERNAL, "tools/call:$toolName", sourceLabel, rawPlugin.name, effectivePluginId, 429, false, 1L, argumentsJson, """{"error":"$msg"}""", msg, traceContext)
            return McpCallResult(false, 429, 1L, argumentsJson, """{"error":"$msg"}""", msg)
        }

        // 3. Chaos fault-injection hook for resilience testing
        chaos.maybeInject(effectivePluginId)?.let { fault ->
            recordTraffic(TrafficDirection.INTERNAL, "chaos:$toolName", sourceLabel, rawPlugin.name, effectivePluginId, fault.statusCode, false, fault.durationMs, argumentsJson, fault.responseJson, fault.errorMessage, traceContext)
            recordMetricRollup(effectivePluginId, fault.durationMs, true, (argumentsJson.length + fault.responseJson.length).toLong())
            if (activeCanary != null) updateCanaryStats(activeCanary, routedToCanary, false)
            return fault
        }

        // Built-in Sandbox / Mock Responder for offline testing
        if (rawPlugin.sandboxMode || (settings.sandboxGlobalMode && !rawPlugin.isBuiltIn)) {
            val mockResp = JSONObject().apply {
                put("sandbox", true)
                put("plugin", rawPlugin.id)
                put("tool", toolName)
                put("traceId", traceContext.traceId)
                put("echoArgs", runCatching { JSONObject(argumentsJson) }.getOrDefault(argumentsJson))
                put("note", "Synthetic response from Hub Sandbox Responder")
                put("timestampMs", System.currentTimeMillis())
            }.toString(2)
            recordTraffic(TrafficDirection.INTERNAL, "sandbox:$toolName", sourceLabel, rawPlugin.name, effectivePluginId, 200, true, 4L, argumentsJson, mockResp, "", traceContext)
            recordMetricRollup(effectivePluginId, 4L, false, (argumentsJson.length + mockResp.length).toLong())
            val res = McpCallResult(true, 200, 4L, argumentsJson, mockResp)
            idempotency.record(idempotencyKey, res)
            if (activeCanary != null) updateCanaryStats(activeCanary, routedToCanary, true)
            return res
        }

        // 4. TTL LRU Response Cache & single-flight coalescing
        val builtInCacheable = rawPlugin.isBuiltIn && toolName in setOf("device_status", "list_plugins", "read_kv", "list_kv", "echo")
        val effectiveTtl = when {
            !settings.responseCacheEnabled -> 0
            rawPlugin.cacheTtlSeconds > 0 -> rawPlugin.cacheTtlSeconds
            builtInCacheable -> 5
            else -> 0
        }
        val cacheKey = responseCache.buildKey(effectivePluginId, toolName, argumentsJson)
        if (effectiveTtl > 0) {
            responseCache.getCached(cacheKey)?.let { cached ->
                return cached.copy(durationMs = 0L)
            }
        }

        val plugin = decryptPluginSecrets(rawPlugin)
        var targetLabel = if (routedToCanary) "${plugin.name} [CANARY]" else plugin.name
        val adaptiveTimeout = bulkhead.adaptiveTimeoutMs(effectivePluginId)

        val invokeCore: suspend () -> McpCallResult = {
            if (plugin.isBuiltIn) {
                executeBuiltInTool(plugin.id, toolName, argumentsJson, traceContext)
            } else {
                val cap = capForGate ?: db.capabilityDao().getForPluginOnce(effectivePluginId).find { it.name == toolName }
                val candidateEndpoints = endpointBalancer.selectBest(plugin.endpointUrl, plugin.backupEndpointsCsv)
                val primaryEndpoint = candidateEndpoints.firstOrNull() ?: plugin.endpointUrl

                suspend fun callEndpoint(endpointUrl: String): McpCallResult {
                    val epStart = System.currentTimeMillis()
                    val epRes = protocolClient.callRemoteTool(
                        plugin = plugin.copy(endpointUrl = endpointUrl),
                        toolName = toolName,
                        argumentsJson = argumentsJson,
                        httpMethod = cap?.httpMethod ?: "POST",
                        pathSuffix = cap?.pathSuffix.orEmpty(),
                        traceContext = traceContext,
                        callTimeoutMs = adaptiveTimeout,
                    )
                    endpointBalancer.record(endpointUrl, System.currentTimeMillis() - epStart, epRes.success)
                    return epRes
                }

                suspend fun callFailoverPeer(peerId: String): McpCallResult? {
                    val peer = db.meshPeerDao().getById(peerId) ?: return null
                    if (!peer.enabled) return null
                    val peerPlugin = plugin.copy(
                        endpointUrl = peer.endpointUrl.trimEnd('/') + "/mcp",
                        transport = TransportType.STREAMABLE_HTTP.name,
                        authType = if (peer.bearerToken.isNotBlank()) "BEARER" else "NONE",
                        authSecretValue = KeystoreVault.decrypt(peer.bearerToken),
                    )
                    val failoverRes = protocolClient.callRemoteTool(
                        plugin = peerPlugin,
                        toolName = "$effectivePluginId.$toolName",
                        argumentsJson = argumentsJson,
                        traceContext = OtlpExporter.childSpan(traceContext),
                        callTimeoutMs = adaptiveTimeout,
                    )
                    return if (failoverRes.success) {
                        targetLabel = "${plugin.name} (via ${peer.name})"
                        failoverRes
                    } else null
                }

                var res: McpCallResult
                if (settings.hedgedFailoverEnabled && plugin.failoverPeerId.isNotBlank()) {
                    res = coroutineScope {
                        val primaryDeferred = async(Dispatchers.IO) { callEndpoint(primaryEndpoint) }
                        val hedgeDelayMs = (adaptiveTimeout / 3L).coerceIn(250L, 650L)
                        val hedgeDeferred = async(Dispatchers.IO) {
                            delay(hedgeDelayMs)
                            if (primaryDeferred.isCompleted) null else callFailoverPeer(plugin.failoverPeerId)
                        }
                        val first = primaryDeferred.await()
                        if (first.success) {
                            hedgeDeferred.cancel()
                            first
                        } else {
                            hedgeDeferred.await() ?: callFailoverPeer(plugin.failoverPeerId) ?: first
                        }
                    }
                } else {
                    res = callEndpoint(primaryEndpoint)
                    if (!res.success && candidateEndpoints.size > 1) {
                        for (backup in candidateEndpoints.drop(1)) {
                            val bRes = callEndpoint(backup)
                            if (bRes.success) {
                                res = bRes
                                targetLabel = "${plugin.name} (backup)"
                                break
                            }
                        }
                    }
                    if (!res.success && plugin.failoverPeerId.isNotBlank()) {
                        callFailoverPeer(plugin.failoverPeerId)?.let { res = it }
                    }
                }
                res
            }
        }

        // 5. Per-plugin concurrency bulkhead isolation + single-flight coalescing
        val resultOrNull = bulkhead.withBulkhead(effectivePluginId, rawPlugin.maxConcurrency, highPriority) {
            if (effectiveTtl > 0) {
                val singleFlightRes = responseCache.executeSingleFlight(cacheKey, invokeCore)
                responseCache.putCached(cacheKey, effectivePluginId, singleFlightRes, effectiveTtl)
                singleFlightRes
            } else {
                invokeCore()
            }
        }
        if (resultOrNull == null) {
            val msg = "Bulkhead saturated (max ${rawPlugin.maxConcurrency}) for '${rawPlugin.name}'; Retry-After: 1s"
            recordTraffic(TrafficDirection.INTERNAL, "bulkhead/shed:$toolName", sourceLabel, rawPlugin.name, effectivePluginId, 503, false, 1L, argumentsJson, """{"error":"$msg","retryAfterSec":1}""", msg, traceContext)
            recordMetricRollup(effectivePluginId, 1L, true, argumentsJson.length.toLong())
            return McpCallResult(false, 503, 1L, argumentsJson, """{"error":"$msg"}""", msg)
        }
        val result = resultOrNull

        // 5b. Async shadow traffic mirroring (non-blocking)
        if (activeCanary != null && activeCanary.shadowPluginId.isNotBlank() &&
            activeCanary.shadowPercent > 0 && Random.nextInt(100) < activeCanary.shadowPercent
        ) {
            val shadowId = activeCanary.shadowPluginId
            repoScope.launch {
                val shadowPlugin = db.pluginDao().getById(shadowId)
                if (shadowPlugin != null && shadowPlugin.trustStatus == TrustStatus.TRUSTED.name) {
                    val sRes = protocolClient.callRemoteTool(
                        plugin = decryptPluginSecrets(shadowPlugin),
                        toolName = toolName,
                        argumentsJson = argumentsJson,
                        traceContext = OtlpExporter.childSpan(traceContext),
                        callTimeoutMs = 5_000L,
                    )
                    recordTraffic(
                        direction = TrafficDirection.OUTBOUND,
                        method = "shadow:$toolName",
                        sourceName = "Shadow Mirror",
                        targetName = "${shadowPlugin.name} [SHADOW]",
                        pluginId = shadowId,
                        statusCode = sRes.statusCode,
                        success = sRes.success,
                        durationMs = sRes.durationMs,
                        requestJson = argumentsJson,
                        responseJson = sRes.responseJson,
                        errorMessage = sRes.errorMessage,
                        traceContext = traceContext,
                    )
                }
            }
        }

        // 5c. Non-blocking DLP scan notice
        val dlpHits = JsonSecurityAndSchemaGate.scanDlpFindings(result.responseJson)
        val dlpNote = if (dlpHits.isNotEmpty()) "DLP notice: detected ${dlpHits.joinToString(",")}" else result.errorMessage

        val now = System.currentTimeMillis()
        val elapsedMs = result.durationMs.coerceAtLeast(now - start)
        bulkhead.recordLatency(effectivePluginId, elapsedMs)
        idempotency.record(idempotencyKey, result)
        db.capabilityDao().recordInvocation(effectivePluginId, toolName, now)
        updateConnectionMemory(rawPlugin, result.success, elapsedMs, result.errorMessage)

        val anomaly = anomalyDetector.recordLatency(effectivePluginId, elapsedMs)
        if (anomaly != null) {
            HubEventBus.publish(
                HubEvent(
                    topic = "ANOMALY_SPIKE",
                    sourceId = effectivePluginId,
                    summary = "${rawPlugin.name} latency spike ${anomaly.value.toLong()}ms (z=${"%.1f".format(anomaly.zScore)})",
                ),
            )
            if (settings.aiAutonomousWatchdog) {
                val lastRun = lastAutoWatchdogRunMs.get()
                if (now - lastRun > 300_000L && lastAutoWatchdogRunMs.compareAndSet(lastRun, now)) {
                    repoScope.launch {
                        runAiGovernanceAnalysis(autoApply = true)
                    }
                }
            }
        }

        if (!plugin.isBuiltIn) {
            val tripped = RateLimiterAndGuard.recordOutcome(effectivePluginId, result.success, now)
            val connStatus = when {
                result.success -> ConnectionStatus.CONNECTED.name
                tripped -> ConnectionStatus.DEGRADED.name
                else -> ConnectionStatus.ERROR.name
            }
            db.pluginDao().updateHealth(plugin.id, connStatus, elapsedMs, now, result.errorMessage)
            if (tripped) {
                HubEventBus.publish(
                    HubEvent("PLUGIN_DEGRADED", plugin.id, "${plugin.name} circuit tripped after repeated failures"),
                )
                HubNotificationHelper.postAlert(
                    appContext,
                    2002,
                    "Circuit Breaker Tripped",
                    "${plugin.name} paused with exponential backoff after consecutive failures.",
                )
            }
        }

        if (activeCanary != null) updateCanaryStats(activeCanary, routedToCanary, result.success)
        recordMetricRollup(effectivePluginId, elapsedMs, !result.success, (result.requestJson.length + result.responseJson.length).toLong())
        evaluateSlosForPlugin(effectivePluginId)

        recordTraffic(
            direction = if (plugin.isBuiltIn) TrafficDirection.INTERNAL else TrafficDirection.OUTBOUND,
            method = "tools/call:$toolName",
            sourceName = sourceLabel,
            targetName = targetLabel,
            pluginId = effectivePluginId,
            statusCode = result.statusCode,
            success = result.success,
            durationMs = elapsedMs,
            requestJson = result.requestJson,
            responseJson = result.responseJson,
            errorMessage = dlpNote,
            traceContext = traceContext,
        )
        return result
        } finally {
            backpressure.exit()
        }
    }

    private suspend fun updateCanaryStats(config: CanaryConfigEntity, wasCanary: Boolean, success: Boolean) {
        if (!wasCanary) {
            db.canaryConfigDao().recordPrimaryCall(config.id)
            return
        }
        val errInc = if (success) 0 else 1
        db.canaryConfigDao().recordCanaryCall(config.id, errInc)
        val totalCanary = config.canaryCalls + 1
        val totalErrs = config.canaryErrors + errInc
        if (config.autoRollback && totalCanary >= 5) {
            val rate = (totalErrs * 100) / totalCanary
            if (rate > config.maxErrorRatePct) {
                db.canaryConfigDao().triggerRollback(config.id)
                HubNotificationHelper.postAlert(
                    appContext,
                    2010,
                    "Canary Auto-Rolled Back",
                    "'${config.name}' hit $rate% error rate (limit ${config.maxErrorRatePct}%).",
                )
            }
        }
    }

    suspend fun replayTrafficLog(log: TrafficLogEntity, editedRequestJson: String): McpCallResult {
        val method = log.method
        return when {
            method.startsWith("tools/call:") && log.pluginId.isNotBlank() -> {
                val tool = method.removePrefix("tools/call:")
                executeTool(log.pluginId, tool, editedRequestJson, sourceLabel = "Traffic Replay")
            }
            log.pluginId.isNotBlank() -> {
                pingAndSyncPlugin(log.pluginId)
            }
            else -> McpCallResult(false, 400, 0L, editedRequestJson, """{"error":"This frame cannot be replayed directly."}""", "Not replayable")
        }
    }

    private suspend fun executeBuiltInTool(
        pluginId: String,
        toolName: String,
        argumentsJson: String,
        traceContext: TraceContextIds,
    ): McpCallResult {
        val start = System.currentTimeMillis()
        val args = runCatching { JSONObject(argumentsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        return when ("$pluginId.$toolName") {
            "hub_core.device_status" -> {
                val out = protocolClient.buildDeviceStatusJson(
                    uptimeSeconds = uptimeSeconds(),
                    port = localServer.status.value.port,
                    pluginCount = db.pluginDao().getAllOnce().size,
                    includeMemory = args.optBoolean("includeMemory", true),
                )
                McpCallResult(true, 200, System.currentTimeMillis() - start, argumentsJson, out)
            }
            "hub_core.echo" -> {
                val out = JSONObject().apply {
                    put("echo", args.optString("message", ""))
                    if (args.has("tag")) put("tag", args.optString("tag"))
                    put("server", "Android-MCP-Hub--Runixlabs")
                    put("traceId", traceContext.traceId)
                    put("timestampMs", System.currentTimeMillis())
                }.toString(2)
                McpCallResult(true, 200, System.currentTimeMillis() - start, argumentsJson, out)
            }
            "hub_core.transform_json" -> {
                val payload = args.optString("payload", "")
                val label = args.optString("label", "data").ifBlank { "data" }
                val out = JSONObject().apply {
                    put(label, runCatching { JSONObject(payload) }.getOrDefault(payload))
                    put("normalizedBy", "hub_core.transform_json")
                    put("length", payload.length)
                    put("timestampMs", System.currentTimeMillis())
                }.toString(2)
                McpCallResult(true, 200, System.currentTimeMillis() - start, argumentsJson, out)
            }
            "hub_core.http_relay" -> {
                val url = args.optString("url").trim()
                if (url.isEmpty()) {
                    McpCallResult(false, 400, 1L, argumentsJson, """{"error":"Missing 'url' argument"}""", "Missing url")
                } else {
                    protocolClient.executeOutboundRelay(url, args.optString("method", "GET"), args.optString("body", ""), traceContext)
                }
            }
            "hub_core.list_plugins" -> {
                val trustedOnly = args.optBoolean("trustedOnly", false)
                val list = db.pluginDao().getAllOnce().filter { !trustedOnly || it.trustStatus == TrustStatus.TRUSTED.name }
                val arr = JSONArray()
                list.forEach { p ->
                    arr.put(
                        JSONObject().apply {
                            put("id", p.id)
                            put("name", p.name)
                            put("transport", p.transport)
                            put("trustStatus", p.trustStatus)
                            put("connectionStatus", p.connectionStatus)
                            put("workspace", p.workspaceId)
                        },
                    )
                }
                McpCallResult(true, 200, System.currentTimeMillis() - start, argumentsJson, JSONObject().put("plugins", arr).toString(2))
            }
            "shared_kv.store_kv" -> {
                val key = args.optString("key").trim()
                val value = args.optString("value", "")
                val ct = args.optString("contentType", "text/plain")
                val ws = prefs.settingsFlow.first().activeWorkspaceId
                if (key.isEmpty()) {
                    McpCallResult(false, 400, 1L, argumentsJson, """{"error":"Missing 'key'"}""", "Missing key")
                } else {
                    db.sharedKvDao().upsert(SharedKvEntity(key, value, ct, "shared_kv.store_kv", ws, System.currentTimeMillis()))
                    McpCallResult(true, 200, System.currentTimeMillis() - start, argumentsJson, JSONObject().put("stored", true).put("key", key).put("bytes", value.length).toString(2))
                }
            }
            "shared_kv.read_kv" -> {
                val key = args.optString("key").trim()
                val item = db.sharedKvDao().get(key)
                if (item == null) {
                    McpCallResult(false, 404, 1L, argumentsJson, """{"error":"Key not found: $key"}""", "Key not found")
                } else {
                    val out = JSONObject().apply {
                        put("key", item.key)
                        put("value", item.value)
                        put("contentType", item.contentType)
                        put("updatedBy", item.updatedBy)
                        put("updatedAtMs", item.updatedAtMs)
                    }.toString(2)
                    McpCallResult(true, 200, System.currentTimeMillis() - start, argumentsJson, out)
                }
            }
            "shared_kv.list_kv" -> {
                val arr = JSONArray()
                db.sharedKvDao().getAllOnce().forEach {
                    arr.put(JSONObject().put("key", it.key).put("workspace", it.workspaceId).put("updatedAtMs", it.updatedAtMs))
                }
                McpCallResult(true, 200, System.currentTimeMillis() - start, argumentsJson, JSONObject().put("entries", arr).toString(2))
            }
            "intent_gateway.dispatch_share" -> {
                val text = args.optString("text", "")
                val subject = args.optString("subject", "Android-MCP-Hub--Runixlabs Payload")
                withContext(Dispatchers.Main) { onShareDispatchRequest?.invoke(text, subject) }
                McpCallResult(true, 200, System.currentTimeMillis() - start, argumentsJson, JSONObject().put("dispatched", true).put("length", text.length).toString(2))
            }
            else -> McpCallResult(false, 404, System.currentTimeMillis() - start, argumentsJson, """{"error":"Built-in tool not found: $pluginId.$toolName"}""", "Tool not found")
        }
    }

    /**
     * Executes multi-step routing rules with conditional branching (`conditionContains`),
     * exponential-backoff retries (`maxRetries`), and parallel fan-out groups (`parallelGroup > 0`).
     */
    suspend fun runRoutingRule(ruleId: String, initialInputText: String = ""): RouteExecutionReport = coroutineScope {
        val rule = db.routingRuleDao().getById(ruleId)
            ?: return@coroutineScope RouteExecutionReport(ruleId, "Unknown", false, 0L, emptyList())
        val steps = RouteStep.listFromJson(rule.stepsJson)
        val totalStart = System.currentTimeMillis()
        val rootTrace = OtlpExporter.newTrace()
        val kvSnapshot = db.sharedKvDao().getAllOnce().associate { it.key to it.value }
        var prevResult = initialInputText
        val stepResults = mutableListOf<StepExecutionResult>()
        val completedForSaga = mutableListOf<RouteStep>()
        var allOk = true

        var i = 0
        while (i < steps.size) {
            val step = steps[i]
            if (step.parallelGroup > 0) {
                val groupId = step.parallelGroup
                val batch = mutableListOf<RouteStep>()
                while (i < steps.size && steps[i].parallelGroup == groupId) {
                    batch.add(steps[i])
                    i++
                }
                val currentPrev = prevResult
                val batchResults = batch.map { s ->
                    async(Dispatchers.IO) {
                        s to executeRouteStep(s, rule.id, rule.name, initialInputText, currentPrev, kvSnapshot, OtlpExporter.childSpan(rootTrace))
                    }
                }.awaitAll()
                batchResults.forEach { (s, r) ->
                    stepResults.add(r)
                    if (r.success && !r.skipped) completedForSaga.add(s)
                }
                val aggregated = JSONArray().apply {
                    batchResults.forEach { (_, it) -> put(JSONObject().put("step", it.label).put("ok", it.success).put("output", it.outputJson)) }
                }.toString()
                prevResult = aggregated
                if (batchResults.any { (_, it) -> !it.success && !it.skipped }) {
                    allOk = false
                    break
                }
            } else {
                val res = executeRouteStep(step, rule.id, rule.name, initialInputText, prevResult, kvSnapshot, OtlpExporter.childSpan(rootTrace))
                stepResults.add(res)
                if (!res.skipped) {
                    if (res.success) {
                        completedForSaga.add(step)
                        prevResult = res.outputJson
                    } else {
                        allOk = false
                        break
                    }
                }
                i++
            }
        }

        // Saga compensating rollbacks in reverse order when a multi-step route fails
        if (!allOk) {
            for (doneStep in completedForSaga.asReversed()) {
                if (doneStep.compensationPluginId.isNotBlank() && doneStep.compensationToolName.isNotBlank()) {
                    val compArgs = resolveTemplate(
                        doneStep.compensationArgsJson.ifBlank { "{}" },
                        initialInputText,
                        prevResult,
                        kvSnapshot,
                    )
                    val compRes = executeTool(
                        pluginId = doneStep.compensationPluginId,
                        toolName = doneStep.compensationToolName,
                        argumentsJson = compArgs,
                        sourceLabel = "Saga Rollback: ${rule.name}",
                        traceContext = OtlpExporter.childSpan(rootTrace),
                        highPriority = true,
                    )
                    stepResults.add(
                        StepExecutionResult(
                            stepId = "${doneStep.id}_rollback",
                            label = "Rollback: ${doneStep.label}",
                            toolRef = "${doneStep.compensationPluginId}.${doneStep.compensationToolName}",
                            success = compRes.success,
                            skipped = false,
                            attempts = 1,
                            durationMs = compRes.durationMs,
                            inputJson = compArgs,
                            outputJson = compRes.responseJson,
                        ),
                    )
                }
            }
        }

        val totalMs = System.currentTimeMillis() - totalStart
        db.routingRuleDao().recordRun(rule.id, if (allOk) "SUCCESS" else "ERROR", totalMs, System.currentTimeMillis())

        recordTraffic(
            direction = TrafficDirection.ROUTE,
            method = "route/${rule.id}",
            sourceName = rule.triggerType,
            targetName = rule.name,
            pluginId = rule.sourcePluginId,
            statusCode = if (allOk) 200 else 500,
            success = allOk,
            durationMs = totalMs,
            requestJson = JSONObject().put("input", initialInputText).put("stepsCount", steps.size).put("traceId", rootTrace.traceId).toString(),
            responseJson = JSONObject().put("success", allOk).put("stepsCompleted", stepResults.size).toString(),
            traceContext = rootTrace,
        )
        RouteExecutionReport(rule.id, rule.name, allOk, totalMs, stepResults)
    }

    private suspend fun executeRouteStep(
        step: RouteStep,
        ruleId: String,
        ruleName: String,
        initialInput: String,
        prevResult: String,
        kv: Map<String, String>,
        traceContext: TraceContextIds,
    ): StepExecutionResult {
        if (step.conditionContains.isNotBlank() &&
            !prevResult.contains(step.conditionContains, ignoreCase = true) &&
            !initialInput.contains(step.conditionContains, ignoreCase = true)
        ) {
            return StepExecutionResult(
                stepId = step.id,
                label = step.label,
                toolRef = "${step.targetPluginId}.${step.targetToolName}",
                success = true,
                skipped = true,
                attempts = 0,
                durationMs = 0L,
                inputJson = "{}",
                outputJson = """{"skipped":true,"reason":"Condition '${step.conditionContains}' did not match"}""",
            )
        }

        val resolvedArgs = resolveTemplate(step.argumentsTemplateJson, initialInput, prevResult, kv)
        var attempts = 0
        var lastRes = McpCallResult(false, 500, 0L, resolvedArgs, """{"error":"Not run"}""", "Not run")
        val maxAttempts = 1 + step.maxRetries.coerceIn(0, 3)
        val idemKey = "$ruleId:${step.id}:${initialInput.hashCode()}"

        while (attempts < maxAttempts) {
            attempts++
            lastRes = executeTool(
                pluginId = step.targetPluginId,
                toolName = step.targetToolName,
                argumentsJson = resolvedArgs,
                sourceLabel = "Route: $ruleName",
                traceContext = traceContext,
                idempotencyKey = idemKey,
            )
            if (lastRes.success) break
            if (attempts < maxAttempts) delay(250L * attempts)
        }

        if (!lastRes.success) {
            db.deadLetterDao().insert(
                DeadLetterEntity(
                    ruleId = ruleId,
                    ruleName = ruleName,
                    stepLabel = step.label,
                    pluginId = step.targetPluginId,
                    toolName = step.targetToolName,
                    argumentsJson = resolvedArgs,
                    errorMessage = lastRes.errorMessage.ifBlank { "HTTP ${lastRes.statusCode}" },
                    attempts = attempts,
                    traceId = traceContext.traceId,
                ),
            )
            HubEventBus.publish(
                HubEvent("DLQ_ADDED", step.targetPluginId, "DLQ: ${step.label} failed (${lastRes.statusCode})"),
            )
        }

        return StepExecutionResult(
            stepId = step.id,
            label = step.label,
            toolRef = "${step.targetPluginId}.${step.targetToolName}",
            success = lastRes.success,
            skipped = false,
            attempts = attempts,
            durationMs = lastRes.durationMs,
            inputJson = resolvedArgs,
            outputJson = lastRes.responseJson,
        )
    }

    private fun resolveTemplate(
        template: String,
        inputText: String,
        prevResult: String,
        kv: Map<String, String>,
    ): String {
        fun escapeForJsonString(v: String): String =
            v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r")
        var out = template
            .replace("{{input.text}}", escapeForJsonString(inputText))
            .replace("{{prev.result}}", escapeForJsonString(prevResult))
        kv.forEach { (k, v) -> out = out.replace("{{kv.$k}}", escapeForJsonString(v)) }
        // Lightweight JSONPath substitution: {{json:a.b.0.c}}
        out = Regex("""\{\{json:([a-zA-Z0-9_.\s]+)\}\}""").replace(out) { m ->
            val extracted = JsonPathLite.resolveExpression(prevResult, m.groupValues[1])
            escapeForJsonString(extracted)
        }
        return out
    }

    private fun decryptPluginSecrets(entity: PluginEntity): PluginEntity = entity.copy(
        authSecretValue = KeystoreVault.decrypt(entity.authSecretValue),
        hmacSecret = KeystoreVault.decrypt(entity.hmacSecret),
    )

    suspend fun saveRoutingRule(rule: RoutingRuleEntity) {
        saveConfigSnapshot("Route: ${rule.name}")
        val ws = prefs.settingsFlow.first().activeWorkspaceId
        db.routingRuleDao().upsert(rule.copy(workspaceId = ws))
    }

    suspend fun setRoutingRuleEnabled(id: String, enabled: Boolean) = db.routingRuleDao().setEnabled(id, enabled)
    suspend fun deleteRoutingRule(id: String) = db.routingRuleDao().deleteById(id)

    suspend fun upsertKv(key: String, value: String, contentType: String = "text/plain") {
        val ws = prefs.settingsFlow.first().activeWorkspaceId
        val cleanKey = key.trim()
        db.sharedKvDao().upsert(SharedKvEntity(cleanKey, value, contentType, "hub_ui", ws, System.currentTimeMillis()))
        HubEventBus.publish(HubEvent("KV_UPDATED", cleanKey, "KV '$cleanKey' updated"))
    }

    suspend fun deleteKv(key: String) = db.sharedKvDao().delete(key)
    suspend fun clearLogs() = db.trafficLogDao().clearAll()

    suspend fun exportConfigJson(): String {
        val settings = prefs.settingsFlow.first()
        return HubConfigPortability.exportBundleJson(settings.serverPort, db.pluginDao().getAllOnce(), db.routingRuleDao().getAllOnce())
    }

    suspend fun exportSignedAuditJson(): String {
        val settings = prefs.settingsFlow.first()
        val token = prefs.ensureBootstrapToken()
        return LogRedactor.buildSignedAuditBundle(
            workspaceId = settings.activeWorkspaceId,
            plugins = db.pluginDao().getAllOnce(),
            logs = db.trafficLogDao().observeRecent().first(),
            signingSecret = token,
        )
    }

    suspend fun exportSignedWorkspaceBundleJson(workspaceName: String): String {
        val settings = prefs.settingsFlow.first()
        val token = prefs.ensureBootstrapToken()
        return HubConfigPortability.exportSignedWorkspaceBundle(
            port = settings.serverPort,
            plugins = db.pluginDao().getAllOnce(),
            routes = db.routingRuleDao().getAllOnce(),
            policies = db.policyRuleDao().getAllOnce(),
            sloRules = db.sloRuleDao().getAllOnce(),
            workspaceName = workspaceName.ifBlank { settings.activeWorkspaceId },
            signingSecret = token,
        )
    }

    suspend fun importConfigWithAnalysis(rawJson: String): Result<BundleImportAnalysis> {
        val secret = prefs.ensureBootstrapToken()
        val analyzed = HubConfigPortability.analyzeImportedBundle(rawJson, secret)
        return analyzed.map { analysis ->
            analysis.manifests.forEach { registerPlugin(it, trustImmediately = false) }
            analysis.routes.forEach { db.routingRuleDao().upsert(it) }
            analysis.policies.forEach { db.policyRuleDao().upsert(it) }
            analysis.sloRules.forEach { db.sloRuleDao().upsert(it) }
            analysis
        }
    }

    suspend fun importConfigJson(rawJson: String): Result<String> {
        return importConfigWithAnalysis(rawJson).map { a ->
            val sigPart = when (a.signatureValid) {
                true -> " · Signature VERIFIED"
                false -> " · Signature INVALID (check signing key)"
                null -> ""
            }
            val stdioPart = if (a.stdioEntries.isNotEmpty()) {
                " · ${a.stdioEntries.size} stdio server(s) detected (bridge required)"
            } else ""
            "Imported ${a.manifests.size} plugin(s), ${a.routes.size} route(s), ${a.policies.size} policy(s)$sigPart$stdioPart"
        }
    }

    suspend fun exportOtlpJson(): String =
        OtlpExporter.exportOtlpJson(db.trafficLogDao().observeRecent().first())

    suspend fun exportEncryptedBackup(passphrase: String): Result<String> = runCatching {
        val plain = exportConfigJson()
        EncryptedBackupManager.encryptBackup(plain, passphrase)
    }

    suspend fun restoreEncryptedBackup(encryptedJson: String, passphrase: String): Result<String> {
        val decrypted = EncryptedBackupManager.decryptBackup(encryptedJson, passphrase)
        return decrypted.fold(
            onSuccess = { importConfigJson(it) },
            onFailure = { Result.failure(it) },
        )
    }

    suspend fun issueSessionToken(subject: String, scope: String, ttlMinutes: Int): SessionTokenManager.SessionToken {
        val secret = prefs.ensureBootstrapToken()
        return SessionTokenManager.issueShortLivedToken(subject, scope, secret, ttlMinutes)
    }

    // ---- Mesh Federation CRUD & Gossip ----
    suspend fun saveMeshPeer(peer: MeshPeerEntity) {
        val encToken = KeystoreVault.encrypt(peer.bearerToken)
        db.meshPeerDao().upsert(peer.copy(bearerToken = encToken))
    }

    suspend fun deleteMeshPeer(id: String) = db.meshPeerDao().deleteById(id)

    suspend fun syncMeshPeer(peerId: String): Boolean {
        val peer = db.meshPeerDao().getById(peerId) ?: return false
        val token = KeystoreVault.decrypt(peer.bearerToken)
        val (ok, latencyMs, payload) = protocolClient.gossipPeerHub(peer.endpointUrl, token)
        val count = payload.optInt("syncedPluginsCount", peer.syncedPluginsCount)
        val err = if (ok) "" else payload.optString("error", "Unreachable")
        db.meshPeerDao().updateGossip(peerId, if (ok) "CONNECTED" else "ERROR", latencyMs, count, System.currentTimeMillis(), err)
        recordTraffic(
            direction = TrafficDirection.OUTBOUND,
            method = "mesh/gossip",
            sourceName = "Mesh Federation",
            targetName = peer.name,
            pluginId = "hub_core",
            statusCode = if (ok) 200 else 503,
            success = ok,
            durationMs = latencyMs,
            requestJson = """{"endpoint":"${peer.endpointUrl}"}""",
            responseJson = payload.toString(),
            errorMessage = err,
        )
        return ok
    }

    suspend fun gossipAllPeers(): Pair<Int, Int> {
        val peers = db.meshPeerDao().getAllOnce().filter { it.enabled }
        var okCount = 0
        peers.forEach { if (syncMeshPeer(it.id)) okCount++ }
        return okCount to peers.size
    }

    // ---- Performance Lab, DLQ, Rollups, SLOs, Canaries & Triggers ----
    private suspend fun recordMetricRollup(pluginId: String, latencyMs: Long, isError: Boolean, bytes: Long) {
        val bucketMs = (System.currentTimeMillis() / 60_000L) * 60_000L
        val key = "$pluginId:$bucketMs"
        val prev = db.metricRollupDao().getByKey(key)
        val next = MetricRollupEntity(
            bucketKey = key,
            pluginId = pluginId,
            bucketStartMs = bucketMs,
            callCount = (prev?.callCount ?: 0) + 1,
            errorCount = (prev?.errorCount ?: 0) + if (isError) 1 else 0,
            totalLatencyMs = (prev?.totalLatencyMs ?: 0L) + latencyMs.coerceAtLeast(0L),
            maxLatencyMs = maxOf(prev?.maxLatencyMs ?: 0L, latencyMs),
            bytesTransferred = (prev?.bytesTransferred ?: 0L) + bytes.coerceAtLeast(0L),
        )
        db.metricRollupDao().upsert(next)
        db.metricRollupDao().pruneBefore(System.currentTimeMillis() - 86_400_000L)
    }

    private suspend fun evaluateSlosForPlugin(pluginId: String) {
        val now = System.currentTimeMillis()
        val rules = db.sloRuleDao().getAllOnce().filter {
            it.enabled && (it.pluginId == pluginId || it.pluginId == "*")
        }
        if (rules.isEmpty()) return
        val recentBuckets = db.metricRollupDao().getRecentForPlugin(pluginId)
        val totalCalls = recentBuckets.sumOf { it.callCount }
        val totalErrors = recentBuckets.sumOf { it.errorCount }
        val errPct = if (totalCalls > 0) (totalErrors * 100) / totalCalls else 0
        val p95 = bulkhead.rollingP95(pluginId)
        rules.forEach { rule ->
            val errBreach = totalCalls >= 3 && errPct > rule.maxErrorRatePct
            val latBreach = p95 > rule.maxP95Ms
            val breached = errBreach || latBreach
            val detail = when {
                errBreach && latBreach -> "Err $errPct% > ${rule.maxErrorRatePct}% & p95 ${p95}ms > ${rule.maxP95Ms}ms"
                errBreach -> "Error rate $errPct% exceeds ${rule.maxErrorRatePct}%"
                latBreach -> "p95 ${p95}ms exceeds ${rule.maxP95Ms}ms"
                else -> "OK (Err $errPct%, p95 ${p95}ms)"
            }
            db.sloRuleDao().updateStatus(rule.id, breached, now, detail)
            if (breached && !rule.breached) {
                HubNotificationHelper.postAlert(
                    appContext,
                    2020 + (rule.id.hashCode() and 0x3F),
                    "SLO Breach: ${rule.name}",
                    detail,
                )
            }
        }
    }

    suspend fun evaluateAllSlos() {
        val plugins = db.pluginDao().getAllOnce().map { it.id }.toSet()
        plugins.forEach { evaluateSlosForPlugin(it) }
    }

    suspend fun replayDeadLetter(item: DeadLetterEntity, editedArgs: String): McpCallResult {
        val res = executeTool(
            pluginId = item.pluginId,
            toolName = item.toolName,
            argumentsJson = editedArgs.ifBlank { item.argumentsJson },
            sourceLabel = "DLQ Replay",
            highPriority = true,
        )
        db.deadLetterDao().updateStatus(item.id, if (res.success) "REPLAYED" else "OPEN")
        return res
    }

    suspend fun resolveDeadLetter(id: Long) = db.deadLetterDao().updateStatus(id, "RESOLVED")
    suspend fun clearDeadLetters() = db.deadLetterDao().clearAll()

    suspend fun saveSloRule(rule: SloRuleEntity) = db.sloRuleDao().upsert(rule)
    suspend fun toggleSloRule(id: String, enabled: Boolean) = db.sloRuleDao().setEnabled(id, enabled)
    suspend fun deleteSloRule(id: String) = db.sloRuleDao().deleteById(id)

    suspend fun saveCanaryConfig(config: CanaryConfigEntity) = db.canaryConfigDao().upsert(config)
    suspend fun toggleCanaryConfig(id: String, enabled: Boolean) = db.canaryConfigDao().setEnabled(id, enabled)
    suspend fun updateCanaryWeight(id: String, weight: Int) = db.canaryConfigDao().updateWeight(id, weight.coerceIn(0, 100))
    suspend fun deleteCanaryConfig(id: String) = db.canaryConfigDao().deleteById(id)

    suspend fun saveScheduledTrigger(trigger: ScheduledTriggerEntity) = db.scheduledTriggerDao().upsert(trigger)
    suspend fun toggleScheduledTrigger(id: String, enabled: Boolean) = db.scheduledTriggerDao().setEnabled(id, enabled)
    suspend fun deleteScheduledTrigger(id: String) = db.scheduledTriggerDao().deleteById(id)

    suspend fun fireScheduledTriggerNow(trigger: ScheduledTriggerEntity): RouteExecutionReport {
        db.scheduledTriggerDao().recordFire(trigger.id, System.currentTimeMillis())
        return runRoutingRule(trigger.ruleId, trigger.inputPayload)
    }

    fun setChaosRule(pluginId: String, rule: ChaosRule) = chaos.setRule(pluginId, rule)
    fun getChaosRule(pluginId: String): ChaosRule = chaos.getRule(pluginId)
    fun clearResponseCache() = responseCache.clearAll()

    suspend fun compactLogs(keepCount: Int): Int {
        db.trafficLogDao().pruneTo(keepCount.coerceIn(25, 5000))
        return db.trafficLogDao().countAll()
    }

    suspend fun getLogCount(): Int = db.trafficLogDao().countAll()

    suspend fun setPluginPerfConfig(pluginId: String, maxConcurrency: Int, cacheTtlSeconds: Int) {
        val p = db.pluginDao().getById(pluginId) ?: return
        db.pluginDao().update(
            p.copy(
                maxConcurrency = maxConcurrency.coerceIn(1, 32),
                cacheTtlSeconds = cacheTtlSeconds.coerceIn(0, 3600),
            ),
        )
        responseCache.invalidatePlugin(pluginId)
    }

    suspend fun setResponseCacheEnabled(enabled: Boolean) {
        prefs.setResponseCacheEnabled(enabled)
        if (!enabled) responseCache.clearAll()
    }

    suspend fun setForegroundGatewayEnabled(enabled: Boolean) {
        prefs.setForegroundGatewayEnabled(enabled)
        val port = prefs.settingsFlow.first().serverPort
        if (enabled && localServer.status.value.running) {
            HubGatewayService.start(appContext, port)
        } else if (!enabled) {
            HubGatewayService.stop(appContext)
        }
    }

    suspend fun setLogRetentionLimit(limit: Int) {
        prefs.setLogRetentionLimit(limit)
        db.trafficLogDao().pruneTo(limit.coerceIn(100, 5000))
    }

    suspend fun runBenchmark(
        pluginId: String,
        toolName: String,
        argsJson: String,
        totalRequests: Int,
        concurrency: Int,
    ): BenchmarkReport = BenchmarkRunner.run(
        toolRef = "$pluginId.$toolName",
        totalRequests = totalRequests,
        concurrency = concurrency,
    ) {
        val res = executeTool(
            pluginId = pluginId,
            toolName = toolName,
            argumentsJson = argsJson,
            sourceLabel = "Benchmark Runner",
        )
        res.success to res.durationMs
    }

    // ---- Zero-Trust Policy Engine CRUD ----
    suspend fun savePolicyRule(rule: PolicyRuleEntity) {
        saveConfigSnapshot("Policy: ${rule.name}")
        db.policyRuleDao().upsert(rule)
    }
    suspend fun togglePolicyRule(id: String, enabled: Boolean) = db.policyRuleDao().setEnabled(id, enabled)
    suspend fun deletePolicyRule(id: String) = db.policyRuleDao().deleteById(id)

    // ---- AI Governance, Connection Memory, Snapshots & Pub/Sub ----
    private suspend fun updateConnectionMemory(
        plugin: PluginEntity,
        success: Boolean,
        latencyMs: Long,
        errorMessage: String,
    ) {
        val now = System.currentTimeMillis()
        val prev = db.connectionMemoryDao().getById(plugin.id)
        val total = (prev?.totalCalls ?: 0) + 1
        val succ = (prev?.successCalls ?: 0) + if (success) 1 else 0
        val fail = (prev?.failureCalls ?: 0) + if (success) 0 else 1
        val avg = if (prev == null || prev.totalCalls == 0) latencyMs
        else ((prev.avgLatencyMs * prev.totalCalls) + latencyMs) / total
        val peak = maxOf(prev?.peakLatencyMs ?: 0L, latencyMs)
        db.connectionMemoryDao().upsert(
            ConnectionMemoryEntity(
                pluginId = plugin.id,
                name = plugin.name,
                transport = plugin.transport,
                endpointUrl = plugin.endpointUrl,
                lastTrustStatus = plugin.trustStatus,
                lastConnectionStatus = if (success) ConnectionStatus.CONNECTED.name else ConnectionStatus.ERROR.name,
                active = true,
                totalCalls = total,
                successCalls = succ,
                failureCalls = fail,
                avgLatencyMs = avg,
                peakLatencyMs = peak,
                lastErrorSummary = if (success) (prev?.lastErrorSummary.orEmpty()) else errorMessage.take(200),
                recalibrationCount = prev?.recalibrationCount ?: 0,
                lastRecalibrationNote = prev?.lastRecalibrationNote.orEmpty(),
                firstSeenMs = prev?.firstSeenMs ?: plugin.createdAtMs.takeIf { it > 0L } ?: now,
                lastSeenMs = now,
            ),
        )
    }

    private suspend fun buildLiveGovernanceSnapshotJson(): String {
        val plugins = db.pluginDao().getAllOnce()
        val memories = db.connectionMemoryDao().getAllOnce()
        val caps = db.capabilityDao().getAllOnce()
        val dlq = db.deadLetterDao().observeAll().first()
        val slos = db.sloRuleDao().getAllOnce()
        val perf = getPerformanceTelemetry()
        val totalCache = perf.cacheHits + perf.cacheMisses
        val hitPct = if (totalCache > 0L) ((perf.cacheHits * 100L) / totalCache).toInt() else 0
        return AiGovernanceContextBuilder.buildSnapshotJson(
            plugins = plugins,
            memories = memories,
            capabilities = caps,
            deadLetters = dlq,
            sloRules = slos,
            openCircuits = RateLimiterAndGuard.openCircuitsSnapshot(),
            anomalies = anomalyDetector.getRecentAlerts(),
            pool = getPoolDiagnostics(),
            cacheHitPct = hitPct,
            logCount = db.trafficLogDao().countAll(),
        )
    }

    suspend fun runAiGovernanceAnalysis(autoApply: Boolean = false): Result<GovernanceAnalysisResult> {
        return try {
            val snapshotJson = buildLiveGovernanceSnapshotJson()
            val result = aiEngine.analyzeAndPlanRecalibration(snapshotJson)
            result.recommendations.forEach { rec ->
                if (rec.actionType != "NO_ACTION") {
                    val row = GovernanceActionEntity(
                        actionType = rec.actionType,
                        targetPluginId = rec.targetPluginId,
                        rationale = rec.rationale,
                        parameterValue = rec.parameterValue,
                        status = "PROPOSED",
                        source = "GEMINI (${result.modelUsed})",
                    )
                    val id = db.governanceActionDao().insert(row)
                    if (autoApply) {
                        applyGovernanceAction(row.copy(id = id))
                    }
                }
            }
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun applyGovernanceAction(action: GovernanceActionEntity) {
        saveConfigSnapshot("Before AI ${action.actionType}")
        val pid = action.targetPluginId
        val beforePlugin = if (pid != "hub_global") db.pluginDao().getById(pid) else null
        val wasHealthy = beforePlugin?.connectionStatus == ConnectionStatus.CONNECTED.name
        val beforeLatency = beforePlugin?.lastLatencyMs ?: 0L
        val paramNum = action.parameterValue.filter { it.isDigit() }.toIntOrNull()
        val note = when (action.actionType) {
            "RESET_CIRCUIT" -> {
                if (pid == "hub_global") {
                    RateLimiterAndGuard.openCircuitsSnapshot().keys.forEach { RateLimiterAndGuard.forceClose(it) }
                    "Reset all open circuit breakers"
                } else {
                    RateLimiterAndGuard.forceClose(pid)
                    "Closed circuit breaker for $pid"
                }
            }
            "ENABLE_CACHE" -> {
                val ttl = (paramNum ?: 15).coerceIn(5, 300)
                setPluginPerfConfig(pid, beforePlugin?.maxConcurrency ?: 4, ttl)
                "Set cache TTL to ${ttl}s"
            }
            "TUNE_CONCURRENCY" -> {
                val conc = (paramNum ?: 4).coerceIn(1, 32)
                setPluginPerfConfig(pid, conc, beforePlugin?.cacheTtlSeconds ?: 0)
                "Tuned bulkhead concurrency to $conc"
            }
            "ADJUST_RATE_LIMIT" -> {
                val rpm = (paramNum ?: 60).coerceIn(5, 600)
                beforePlugin?.let { db.pluginDao().update(it.copy(rateLimitPerMin = rpm)) }
                "Adjusted rate limit to $rpm/min"
            }
            "ENABLE_SANDBOX" -> {
                beforePlugin?.let { db.pluginDao().update(it.copy(sandboxMode = true)) }
                "Enabled sandbox isolation mode"
            }
            "QUARANTINE_PLUGIN" -> {
                beforePlugin?.let {
                    if (!it.isBuiltIn) db.pluginDao().update(it.copy(trustStatus = TrustStatus.QUARANTINED.name))
                }
                "Quarantined plugin for safety"
            }
            "FLUSH_CACHE" -> {
                responseCache.clearAll()
                "Flushed global LRU response cache"
            }
            "COMPACT_LOGS" -> {
                val keep = (paramNum ?: 200).coerceIn(50, 2000)
                compactLogs(keep)
                "Compacted traffic logs to latest $keep"
            }
            "REPLAY_DLQ" -> {
                val open = db.deadLetterDao().observeAll().first().filter { it.status == "OPEN" }.take(5)
                open.forEach { replayDeadLetter(it, it.argumentsJson) }
                "Replayed ${open.size} open dead-letter job(s)"
            }
            "CREATE_SLO" -> {
                val p95 = (paramNum ?: 800).coerceIn(100, 10_000).toLong()
                saveSloRule(
                    SloRuleEntity(
                        id = "slo_ai_${System.currentTimeMillis() % 100000}",
                        name = "AI Guard: $pid",
                        pluginId = pid.ifBlank { "*" },
                        maxErrorRatePct = 10,
                        maxP95Ms = p95,
                    ),
                )
                "Created SLO guardrail (p95 <= ${p95}ms)"
            }
            else -> "Marked applied"
        }

        // Closed-loop verification: re-probe target plugin and auto-rollback if health regresses
        var outcomeStatus = "APPLIED"
        var outcomeNote = note
        if (beforePlugin != null && action.actionType !in setOf("QUARANTINE_PLUGIN", "ENABLE_SANDBOX", "COMPACT_LOGS", "FLUSH_CACHE")) {
            val probe = pingAndSyncPlugin(beforePlugin.id)
            if (!probe.success && wasHealthy) {
                db.pluginDao().update(beforePlugin)
                outcomeStatus = "ROLLED_BACK"
                outcomeNote = "Auto-rolled back: post-probe failed (${probe.errorMessage.take(80)})"
            } else if (probe.success) {
                val delta = if (beforeLatency > 0L) beforeLatency - probe.durationMs else 0L
                outcomeStatus = if (!wasHealthy || delta >= 10L) "IMPROVED" else "NEUTRAL"
                outcomeNote = if (delta > 0L) "$note · probe OK (-${delta}ms)" else "$note · probe OK (${probe.durationMs}ms)"
            }
        }

        db.governanceActionDao().updateOutcome(action.id, "APPLIED", outcomeStatus, outcomeNote)
        if (pid != "hub_global") {
            db.connectionMemoryDao().getById(pid)?.let { mem ->
                val updatedFixes = if (outcomeStatus == "IMPROVED") {
                    (mem.provenFixesCsv.split(",").filter { it.isNotBlank() } + action.actionType)
                        .distinct()
                        .takeLast(6)
                        .joinToString(",")
                } else mem.provenFixesCsv
                db.connectionMemoryDao().upsert(
                    mem.copy(
                        recalibrationCount = mem.recalibrationCount + 1,
                        lastRecalibrationNote = outcomeNote,
                        provenFixesCsv = updatedFixes,
                        lastSeenMs = System.currentTimeMillis(),
                    ),
                )
            }
        }
        HubEventBus.publish(HubEvent("RECALIBRATED", pid, outcomeNote))
    }

    suspend fun generateRouteWithAi(userPrompt: String): Result<GeneratedRouteDraft> {
        return try {
            val plugins = db.pluginDao().getAllOnce().filter { it.enabled && it.trustStatus == TrustStatus.TRUSTED.name }
            val caps = db.capabilityDao().getAllOnce().filter { it.kind == CapabilityKind.TOOL.name }
            val catalog = JSONObject().apply {
                put("tools", JSONArray().apply {
                    caps.filter { c -> plugins.any { it.id == c.pluginId } }.forEach { c ->
                        put(JSONObject().put("pluginId", c.pluginId).put("toolName", c.name).put("desc", c.description))
                    }
                })
            }.toString()
            Result.success(aiEngine.generateRouteFromPrompt(userPrompt, catalog))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveGeneratedRouteDraft(draft: GeneratedRouteDraft): RoutingRuleEntity {
        val steps = draft.steps.mapIndexed { idx, s ->
            RouteStep(
                id = "ai_s_${idx + 1}",
                label = s.label,
                targetPluginId = s.targetPluginId,
                targetToolName = s.targetToolName,
                argumentsTemplateJson = s.argumentsTemplateJson,
                conditionContains = s.conditionContains,
                maxRetries = s.maxRetries,
                compensationPluginId = s.compensationPluginId,
                compensationToolName = s.compensationToolName,
                compensationArgsJson = s.compensationArgsJson,
            )
        }
        val entity = RoutingRuleEntity(
            id = "route_ai_${System.currentTimeMillis() % 100000}",
            name = draft.name,
            description = "${draft.description} (AI: ${draft.modelUsed})",
            triggerType = runCatching { RouteTriggerType.valueOf(draft.triggerType).name }.getOrDefault(RouteTriggerType.MANUAL.name),
            triggerKey = "ai_generated",
            sourcePluginId = steps.firstOrNull()?.targetPluginId ?: "hub_core",
            stepsJson = RouteStep.listToJson(steps),
            enabled = true,
            workspaceId = prefs.settingsFlow.first().activeWorkspaceId,
        )
        saveRoutingRule(entity)
        return entity
    }

    suspend fun generatePolicyWithAi(userPrompt: String): Result<GeneratedPolicyDraft> {
        return try {
            val pluginsJson = JSONArray().apply {
                db.pluginDao().getAllOnce().forEach { p ->
                    put(JSONObject().put("id", p.id).put("name", p.name))
                }
            }.toString()
            Result.success(aiEngine.generatePolicyFromPrompt(userPrompt, pluginsJson))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveGeneratedPolicyDraft(draft: GeneratedPolicyDraft): PolicyRuleEntity {
        val entity = PolicyRuleEntity(
            id = "pol_ai_${System.currentTimeMillis() % 100000}",
            name = draft.name,
            ruleType = draft.ruleType,
            targetPattern = draft.targetPattern,
            ruleValue = draft.ruleValue,
            workspaceId = prefs.settingsFlow.first().activeWorkspaceId,
            enabled = true,
        )
        savePolicyRule(entity)
        return entity
    }

    suspend fun applyOAuthAccessToken(pluginId: String, accessToken: String) {
        val p = db.pluginDao().getById(pluginId) ?: return
        db.pluginDao().update(
            p.copy(
                authType = "BEARER",
                authHeaderName = "Authorization",
                authSecretValue = KeystoreVault.encrypt(accessToken),
            ),
        )
        HubEventBus.publish(HubEvent("OAUTH_CONNECTED", pluginId, "OAuth PKCE token encrypted & attached to ${p.name}"))
    }

    suspend fun panicQuarantineAll(): Int {
        saveConfigSnapshot("Before Panic Quarantine")
        val targets = db.pluginDao().getAllOnce().filter { !it.isBuiltIn && it.trustStatus == TrustStatus.TRUSTED.name }
        targets.forEach { p ->
            db.pluginDao().update(p.copy(trustStatus = TrustStatus.QUARANTINED.name, connectionStatus = ConnectionStatus.OFFLINE.name))
        }
        closeWarmSockets()
        HubEventBus.publish(HubEvent("PLUGIN_DEGRADED", "hub_global", "Panic Quarantine isolated ${targets.size} external plugin(s)"))
        pushWidgetStatus()
        return targets.size
    }

    suspend fun dismissGovernanceAction(id: Long) = db.governanceActionDao().updateStatus(id, "DISMISSED")
    suspend fun clearGovernanceActions() = db.governanceActionDao().clearAll()
    suspend fun deleteConnectionMemory(pluginId: String) = db.connectionMemoryDao().deleteById(pluginId)

    suspend fun saveConfigSnapshot(label: String) {
        val plugins = db.pluginDao().getAllOnce()
        val routes = db.routingRuleDao().getAllOnce()
        val bundle = HubConfigPortability.exportBundleJson(prefs.settingsFlow.first().serverPort, plugins, routes)
        db.configSnapshotDao().insert(
            ConfigSnapshotEntity(
                label = label.take(80),
                bundleJson = bundle,
                pluginCount = plugins.size,
                routeCount = routes.size,
            ),
        )
    }

    suspend fun restoreConfigSnapshot(snapshot: ConfigSnapshotEntity): Result<String> =
        importConfigJson(snapshot.bundleJson)

    suspend fun deleteConfigSnapshot(id: Long) = db.configSnapshotDao().deleteById(id)

    suspend fun saveEventSubscription(sub: EventSubscriptionEntity) = db.eventSubscriptionDao().upsert(sub)
    suspend fun toggleEventSubscription(id: String, enabled: Boolean) = db.eventSubscriptionDao().setEnabled(id, enabled)
    suspend fun deleteEventSubscription(id: String) = db.eventSubscriptionDao().deleteById(id)

    suspend fun streamGovernanceChat(
        history: List<GovernanceChatMessage>,
        question: String,
        onDelta: (String) -> Unit,
    ): Result<String> {
        return try {
            val snapshot = buildLiveGovernanceSnapshotJson()
            val full = aiEngine.streamAdvisorReply(history, question, snapshot, onDelta)
            Result.success(full)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setAiAutonomousWatchdog(enabled: Boolean) = prefs.setAiAutonomousWatchdog(enabled)
    suspend fun setSchemaValidationEnabled(enabled: Boolean) = prefs.setSchemaValidationEnabled(enabled)
    suspend fun setSsrfShieldEnabled(enabled: Boolean) = prefs.setSsrfShieldEnabled(enabled)
    suspend fun setHedgedFailoverEnabled(enabled: Boolean) = prefs.setHedgedFailoverEnabled(enabled)

    suspend fun setServerPort(port: Int) {
        prefs.setServerPort(port)
        val core = db.pluginDao().getById("hub_core")
        if (core != null) db.pluginDao().update(core.copy(endpointUrl = "http://127.0.0.1:$port/mcp"))
        if (localServer.status.value.running) localServer.start(port)
    }

    suspend fun setAutoStartServer(enabled: Boolean) = prefs.setAutoStart(enabled)
    suspend fun setRequireApproval(enabled: Boolean) = prefs.setRequireApproval(enabled)
    suspend fun setRedactLogs(enabled: Boolean) = prefs.setRedactLogs(enabled)
    suspend fun setBiometricLock(enabled: Boolean) = prefs.setBiometricLock(enabled)
    suspend fun setSandboxGlobalMode(enabled: Boolean) = prefs.setSandboxGlobalMode(enabled)
    suspend fun setActiveWorkspace(workspaceId: String) = prefs.setActiveWorkspace(workspaceId)

    suspend fun setPeriodicHealth(enabled: Boolean, intervalMinutes: Long) {
        prefs.setPeriodicHealth(enabled, intervalMinutes)
        if (enabled) HubHealthWorker.schedule(appContext, intervalMinutes)
        else HubHealthWorker.cancel(appContext)
    }

    suspend fun rotateBootstrapToken(): String = prefs.rotateBootstrapToken()
    suspend fun setThemePreference(pref: ThemePreference) = prefs.setThemePreference(pref)

    private suspend fun pushWidgetStatus() {
        val all = db.pluginDao().getAllOnce()
        val trusted = all.count { it.trustStatus == TrustStatus.TRUSTED.name }
        val errs = all.count { it.connectionStatus == ConnectionStatus.ERROR.name }
        val badge = if (!localServer.status.value.running) "IDLE" else if (errs > 0) "WARN" else "LIVE"
        HubStatusWidget.pushUpdate(appContext, "$trusted trusted · $errs err", badge)
    }

    suspend fun recordTraffic(
        direction: TrafficDirection,
        method: String,
        sourceName: String,
        targetName: String,
        pluginId: String,
        statusCode: Int,
        success: Boolean,
        durationMs: Long,
        requestJson: String,
        responseJson: String,
        errorMessage: String = "",
        traceContext: TraceContextIds? = null,
    ) {
        val settings = prefs.settingsFlow.first()
        val safeReq = LogRedactor.redact(requestJson.take(8000), settings.redactLogs)
        val safeResp = LogRedactor.redact(responseJson.take(8000), settings.redactLogs)
        val trace = traceContext ?: OtlpExporter.newTrace()
        val entry = TrafficLogEntity(
            timestampMs = System.currentTimeMillis(),
            direction = direction.name,
            method = method,
            sourceName = sourceName,
            targetName = targetName,
            pluginId = pluginId,
            statusCode = statusCode,
            success = success,
            durationMs = durationMs,
            requestJson = safeReq,
            responseJson = safeResp,
            errorMessage = errorMessage,
            workspaceId = settings.activeWorkspaceId,
            traceId = trace.traceId,
            spanId = trace.spanId,
            parentSpanId = trace.parentSpanId,
        )
        if (backgroundLoopsStarted.get()) {
            logBuffer.enqueue(entry)
        } else {
            db.trafficLogDao().insert(entry)
        }
    }

    private fun uptimeSeconds(): Long {
        val started = localServer.status.value.startedAtMs
        return if (localServer.status.value.running && started > 0L) {
            ((System.currentTimeMillis() - started) / 1000L).coerceAtLeast(0L)
        } else 0L
    }

    // ---- LocalHubRequestHandler implementation ----

    override suspend fun getBootstrapToken(): String = prefs.ensureBootstrapToken()
    override suspend fun isApprovalRequired(): Boolean = prefs.settingsFlow.first().requireApprovalForEnrollment

    override suspend fun getPluginsSnapshotJson(): JSONArray {
        val arr = JSONArray()
        db.pluginDao().getAllOnce().forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("version", p.version)
                    put("transport", p.transport)
                    put("trustStatus", p.trustStatus)
                    put("connectionStatus", p.connectionStatus)
                    put("workspace", p.workspaceId)
                    put("scopes", JSONArray(PluginSecurityManager.parseScopesCsv(p.approvedScopesCsv).toList()))
                    put("lastHeartbeatMs", p.lastHeartbeatMs)
                },
            )
        }
        return arr
    }

    override suspend fun getToolsSnapshotJson(): JSONArray {
        val arr = JSONArray()
        val trustedIds = db.pluginDao().getAllOnce()
            .filter { it.trustStatus == TrustStatus.TRUSTED.name && it.enabled }
            .map { it.id }
            .toSet()
        db.capabilityDao().getAllOnce()
            .filter { it.kind == CapabilityKind.TOOL.name && it.pluginId in trustedIds }
            .forEach { cap ->
                arr.put(
                    JSONObject().apply {
                        put("name", "${cap.pluginId}.${cap.name}")
                        put("description", cap.description)
                        put("inputSchema", runCatching { JSONObject(cap.inputSchemaJson) }.getOrDefault(JSONObject()))
                    },
                )
            }
        return arr
    }

    override suspend fun handlePluginSelfRegister(manifest: ParsedPluginManifest, autoApprove: Boolean): JSONObject {
        val res = registerPlugin(manifest, trustImmediately = autoApprove)
        return JSONObject().apply {
            put("pluginId", res.plugin.id)
            put("trustStatus", res.plugin.trustStatus)
            put("apiKey", res.issuedCredentials.apiKeyPlain)
            put("hmacSecret", res.issuedCredentials.hmacSecret)
            put("approvedScopes", JSONArray(PluginSecurityManager.parseScopesCsv(res.plugin.approvedScopesCsv).toList()))
            put("message", if (autoApprove) "Plugin registered and trusted." else "Plugin enrolled. Waiting for admin approval in Android-MCP-Hub--Runixlabs UI.")
        }
    }

    override suspend fun handlePluginHeartbeat(
        pluginId: String,
        apiKeyPlain: String,
        signatureHeader: String,
        rawBody: String,
    ): Pair<Int, JSONObject> {
        val p = db.pluginDao().getById(pluginId) ?: return 404 to JSONObject().put("error", "Plugin not found")
        val providedHash = PluginSecurityManager.sha256Hex(apiKeyPlain)
        if (apiKeyPlain.isBlank() || !PluginSecurityManager.constantTimeEquals(p.apiKeyHash, providedHash)) {
            return 401 to JSONObject().put("error", "Invalid plugin API key")
        }
        val plainHmac = KeystoreVault.decrypt(p.hmacSecret)
        val sigOk = if (signatureHeader.isNotBlank()) {
            PluginSecurityManager.verifyHmacSha256(plainHmac, rawBody, signatureHeader)
        } else false
        if (signatureHeader.isNotBlank() && !sigOk) {
            return 403 to JSONObject().put("error", "Invalid HMAC-SHA256 signature")
        }
        val now = System.currentTimeMillis()
        db.pluginDao().update(
            p.copy(
                connectionStatus = if (p.trustStatus == TrustStatus.TRUSTED.name) ConnectionStatus.CONNECTED.name else p.connectionStatus,
                lastHeartbeatMs = now,
                signatureVerified = p.signatureVerified || sigOk,
            ),
        )
        return 200 to JSONObject().apply {
            put("pluginId", p.id)
            put("trustStatus", p.trustStatus)
            put("signatureVerified", sigOk)
            put("serverTimeMs", now)
        }
    }

    override suspend fun handleMcpToolCall(pluginName: String, argsJson: String, callerLabel: String): Pair<Boolean, String> {
        val dot = pluginName.indexOf('.')
        if (dot <= 0) return false to "Tool name must be namespaced as '<pluginId>.<toolName>'"
        val res = executeTool(pluginName.substring(0, dot), pluginName.substring(dot + 1), argsJson, sourceLabel = "Loopback ($callerLabel)")
        return res.success to res.responseJson
    }

    override suspend fun recordInboundLog(method: String, source: String, statusCode: Int, ok: Boolean, durationMs: Long, req: String, resp: String, traceParent: String) {
        val traceCtx = parseTraceParent(traceParent) ?: OtlpExporter.newTrace()
        recordTraffic(TrafficDirection.INBOUND, method, source, "Local Hub Server", "hub_core", statusCode, ok, durationMs, req, resp, "", traceCtx)
    }

    private fun parseTraceParent(header: String): TraceContextIds? {
        val parts = header.trim().split("-")
        if (parts.size < 4 || parts[1].length != 32 || parts[2].length != 16) return null
        return OtlpExporter.childSpan(TraceContextIds(parts[1], parts[2]))
    }

    override suspend fun validateApiKeyOrBootstrap(authHeader: String): String? {
        val raw = authHeader.removePrefix("Bearer ").trim()
        if (raw.isBlank()) return null
        val bootstrap = prefs.ensureBootstrapToken()
        if (PluginSecurityManager.constantTimeEquals(bootstrap, raw)) return "BootstrapAdmin"
        val sessionClaims = SessionTokenManager.verifyToken(raw, bootstrap)
        if (sessionClaims != null) return "Session:${sessionClaims.optString("sub", "ephemeral")}"
        val hash = PluginSecurityManager.sha256Hex(raw)
        val plugin = db.pluginDao().getByApiKeyHash(hash) ?: return null
        return if (plugin.trustStatus == TrustStatus.TRUSTED.name) plugin.name else null
    }

    override suspend fun getMeshPeersSnapshotJson(): JSONArray {
        val arr = JSONArray()
        db.meshPeerDao().getAllOnce().forEach { peer ->
            arr.put(
                JSONObject().apply {
                    put("id", peer.id)
                    put("name", peer.name)
                    put("endpointUrl", peer.endpointUrl)
                    put("region", peer.region)
                    put("status", peer.status)
                    put("latencyMs", peer.latencyMs)
                    put("priority", peer.priority)
                },
            )
        }
        return arr
    }

    override suspend fun handleMeshGossip(rawBody: String): JSONObject {
        val incoming = runCatching { JSONObject(rawBody.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        val peerName = incoming.optString("hub", "Remote Peer")
        return JSONObject().apply {
            put("acknowledged", true)
            put("peer", peerName)
            put("localPlugins", db.pluginDao().getAllOnce().size)
            put("knownPeers", db.meshPeerDao().getAllOnce().size)
            put("timestampMs", System.currentTimeMillis())
        }
    }
}
