package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeneratedPolicyDraft
import com.example.ai.GeneratedRouteDraft
import com.example.ai.GovernanceAnalysisResult
import com.example.ai.GovernanceChatMessage
import com.example.data.repository.PendingToolApproval
import com.example.protocol.StdioServerEntry
import com.example.security.OAuthPkceManager
import com.example.data.local.CapabilityEntity
import com.example.data.local.CanaryConfigEntity
import com.example.data.local.ConfigSnapshotEntity
import com.example.data.local.ConnectionMemoryEntity
import com.example.data.local.DeadLetterEntity
import com.example.data.local.EventSubscriptionEntity
import com.example.data.local.GovernanceActionEntity
import com.example.data.local.MeshPeerEntity
import com.example.data.local.MetricRollupEntity
import com.example.data.local.PluginEntity
import com.example.data.local.PolicyRuleEntity
import com.example.data.local.RoutingRuleEntity
import com.example.data.local.ScheduledTriggerEntity
import com.example.data.local.SharedKvEntity
import com.example.data.local.SloRuleEntity
import com.example.data.local.TrafficLogEntity
import com.example.data.model.AuthType
import com.example.data.model.CapabilityKind
import com.example.data.model.ConnectionStatus
import com.example.data.model.HubScope
import com.example.data.model.ManifestCapability
import com.example.data.model.ParsedPluginManifest
import com.example.data.model.PluginManifestParser
import com.example.data.model.RouteExecutionReport
import com.example.data.model.RouteStep
import com.example.data.model.RouteTriggerType
import com.example.data.model.SystemHealthSnapshot
import com.example.data.model.TransportType
import com.example.data.model.TrustStatus
import com.example.data.preferences.HubSettings
import com.example.data.repository.HubRepository
import com.example.performance.AnomalyAlert
import com.example.performance.BenchmarkReport
import com.example.performance.ChaosRule
import com.example.performance.MtlsIdentityInfo
import com.example.performance.PerformanceTelemetrySnapshot
import com.example.performance.PoolDiagnosticsSnapshot
import com.example.protocol.LocalServerStatus
import com.example.protocol.McpCallResult
import com.example.security.IssuedPluginCredentials
import com.example.security.PolicyRuleType
import com.example.security.SessionTokenManager
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject

data class PendingShareAction(
    val text: String,
    val subject: String,
)

sealed interface HubNavEvent {
    data object OpenAiGovernance : HubNavEvent
    data object OpenBridges : HubNavEvent
    data object RequestPanicQuarantineConfirm : HubNavEvent
}

data class CredentialModalState(
    val pluginName: String,
    val pluginId: String,
    val credentials: IssuedPluginCredentials,
    val trustStatus: String,
)

data class HubUiState(
    val plugins: List<PluginEntity> = emptyList(),
    val capabilities: List<CapabilityEntity> = emptyList(),
    val routes: List<RoutingRuleEntity> = emptyList(),
    val logs: List<TrafficLogEntity> = emptyList(),
    val kvEntries: List<SharedKvEntity> = emptyList(),
    val settings: HubSettings = HubSettings(),
    val serverStatus: LocalServerStatus = LocalServerStatus(),
    val health: SystemHealthSnapshot = SystemHealthSnapshot(
        overallScore = 100,
        statusLabel = "Healthy",
        localServerRunning = false,
        localServerPort = 3847,
        uptimeSeconds = 0L,
        totalPlugins = 0,
        trustedPlugins = 0,
        pendingPlugins = 0,
        errorPlugins = 0,
        activeRoutes = 0,
        totalCalls = 0,
        errorCalls = 0,
        avgLatencyMs = 0L,
        batteryPercent = 100,
        memoryUsedMb = 0L,
        memoryMaxMb = 1L,
        networkOnline = true,
    ),
    val selectedPluginId: String? = null,
    val activeToolResult: McpCallResult? = null,
    val activeToolRunning: Boolean = false,
    val activeRouteReport: RouteExecutionReport? = null,
    val activeRouteRunning: Boolean = false,
    val isSyncingPluginId: String? = null,
    val issuedCredentialModal: CredentialModalState? = null,
    val pendingShareAction: PendingShareAction? = null,
    val discoveredManifestPreview: ParsedPluginManifest? = null,
    val isDiscoveringManifest: Boolean = false,
    val lanServices: List<com.example.protocol.DiscoveredLanService> = emptyList(),
    val isLanScanning: Boolean = false,
    val conformanceReport: com.example.protocol.ConformanceReport? = null,
    val isRunningConformance: Boolean = false,
    val meshPeers: List<MeshPeerEntity> = emptyList(),
    val policies: List<PolicyRuleEntity> = emptyList(),
    val issuedSessionToken: SessionTokenManager.SessionToken? = null,
    val isGossipingMesh: Boolean = false,
    val deadLetters: List<DeadLetterEntity> = emptyList(),
    val metricRollups: List<MetricRollupEntity> = emptyList(),
    val sloRules: List<SloRuleEntity> = emptyList(),
    val canaryConfigs: List<CanaryConfigEntity> = emptyList(),
    val scheduledTriggers: List<ScheduledTriggerEntity> = emptyList(),
    val perfTelemetry: PerformanceTelemetrySnapshot = PerformanceTelemetrySnapshot(),
    val benchmarkReport: BenchmarkReport? = null,
    val isBenchmarking: Boolean = false,
    val activeChaosPluginIds: Set<String> = emptySet(),
    val connectionMemories: List<ConnectionMemoryEntity> = emptyList(),
    val configSnapshots: List<ConfigSnapshotEntity> = emptyList(),
    val governanceActions: List<GovernanceActionEntity> = emptyList(),
    val eventSubscriptions: List<EventSubscriptionEntity> = emptyList(),
    val poolDiagnostics: PoolDiagnosticsSnapshot = PoolDiagnosticsSnapshot(),
    val recentAnomalies: List<AnomalyAlert> = emptyList(),
    val mtlsIdentity: MtlsIdentityInfo = MtlsIdentityInfo("mcp_hub_mtls_ecdsa_client", false, "ECDSA P-256", ""),
    val aiAnalysis: GovernanceAnalysisResult? = null,
    val isAnalyzingAi: Boolean = false,
    val aiError: String? = null,
    val advisorMessages: List<GovernanceChatMessage> = emptyList(),
    val isAdvisorStreaming: Boolean = false,
    val pendingApproval: PendingToolApproval? = null,
    val stdioImportEntries: List<StdioServerEntry> = emptyList(),
    val aiRouteDraft: GeneratedRouteDraft? = null,
    val aiPolicyDraft: GeneratedPolicyDraft? = null,
    val isGeneratingDraft: Boolean = false,
    val dbSearchResults: List<TrafficLogEntity> = emptyList(),
    val lastPulseEpochMs: Long = 0L,
)

class HubViewModel(application: Application) : AndroidViewModel(application) {
    val repository = HubRepository(application)

    private val _selectedPluginId = MutableStateFlow<String?>(null)
    private val _activeToolResult = MutableStateFlow<McpCallResult?>(null)
    private val _activeToolRunning = MutableStateFlow(false)
    private val _activeRouteReport = MutableStateFlow<RouteExecutionReport?>(null)
    private val _activeRouteRunning = MutableStateFlow(false)
    private val _isSyncingPluginId = MutableStateFlow<String?>(null)
    private val _issuedCredentialModal = MutableStateFlow<CredentialModalState?>(null)
    private val _pendingShareAction = MutableStateFlow<PendingShareAction?>(null)
    private val _discoveredManifestPreview = MutableStateFlow<ParsedPluginManifest?>(null)
    private val _isDiscoveringManifest = MutableStateFlow(false)
    private val _conformanceReport = MutableStateFlow<com.example.protocol.ConformanceReport?>(null)
    private val _isRunningConformance = MutableStateFlow(false)
    private val _issuedSessionToken = MutableStateFlow<SessionTokenManager.SessionToken?>(null)
    private val _isGossipingMesh = MutableStateFlow(false)
    private val _benchmarkReport = MutableStateFlow<BenchmarkReport?>(null)
    private val _isBenchmarking = MutableStateFlow(false)
    private val _activeChaosPluginIds = MutableStateFlow<Set<String>>(emptySet())
    private val _aiAnalysis = MutableStateFlow<GovernanceAnalysisResult?>(null)
    private val _isAnalyzingAi = MutableStateFlow(false)
    private val _aiError = MutableStateFlow<String?>(null)
    private val _advisorMessages = MutableStateFlow<List<GovernanceChatMessage>>(emptyList())
    private val _isAdvisorStreaming = MutableStateFlow(false)
    private val _mtlsIdentity = MutableStateFlow(repository.getMtlsIdentity())
    private val _stdioImportEntries = MutableStateFlow<List<StdioServerEntry>>(emptyList())
    private val _aiRouteDraft = MutableStateFlow<GeneratedRouteDraft?>(null)
    private val _aiPolicyDraft = MutableStateFlow<GeneratedPolicyDraft?>(null)
    private val _isGeneratingDraft = MutableStateFlow(false)
    private val _dbSearchResults = MutableStateFlow<List<TrafficLogEntity>>(emptyList())
    private val _pulseTick = MutableStateFlow(0L)
    private val _uptimeTick = MutableStateFlow(0L)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _shareRequests = MutableSharedFlow<PendingShareAction>(extraBufferCapacity = 4)
    val shareRequests: SharedFlow<PendingShareAction> = _shareRequests.asSharedFlow()

    private val _navEvents = MutableSharedFlow<HubNavEvent>(extraBufferCapacity = 8)
    val navEvents: SharedFlow<HubNavEvent> = _navEvents.asSharedFlow()

    init {
        repository.onShareDispatchRequest = { text, subject ->
            _shareRequests.tryEmit(PendingShareAction(text, subject))
        }
        viewModelScope.launch {
            repository.initializeHub()
        }
        viewModelScope.launch {
            while (true) {
                _uptimeTick.value = System.currentTimeMillis()
                delay(2000L)
            }
        }
    }

    private data class CoreDataBundle(
        val plugins: List<PluginEntity>,
        val capabilities: List<CapabilityEntity>,
        val routes: List<RoutingRuleEntity>,
        val logs: List<TrafficLogEntity>,
        val kvEntries: List<SharedKvEntity>,
    )

    private data class RuntimeBundle(
        val settings: HubSettings,
        val serverStatus: LocalServerStatus,
        val selectedPluginId: String?,
        val tick: Long,
        val pulse: Long,
    )

    private data class ActionBundle(
        val toolResult: McpCallResult?,
        val toolRunning: Boolean,
        val routeReport: RouteExecutionReport?,
        val routeRunning: Boolean,
        val syncingPluginId: String?,
        val credModal: CredentialModalState?,
        val shareAction: PendingShareAction?,
        val discovered: ParsedPluginManifest?,
        val isDiscovering: Boolean,
    )

    private val coreDataFlow = combine(
        repository.pluginsFlow,
        repository.capabilitiesFlow,
        repository.routesFlow,
        repository.trafficLogsFlow,
        repository.sharedKvFlow,
    ) { plugins, caps, routes, logs, kv ->
        CoreDataBundle(plugins, caps, routes, logs, kv)
    }

    private val runtimeFlow = combine(
        repository.settingsFlow,
        repository.serverStatusFlow,
        _selectedPluginId,
        _uptimeTick,
        _pulseTick,
    ) { settings, status, selectedId, tick, pulse ->
        RuntimeBundle(settings, status, selectedId, tick, pulse)
    }

    private val actionFlow = combine(
        combine(_activeToolResult, _activeToolRunning, _activeRouteReport, _activeRouteRunning) { tr, trun, rr, rrun ->
            listOf<Any?>(tr, trun, rr, rrun)
        },
        combine(_isSyncingPluginId, _issuedCredentialModal, _pendingShareAction, _discoveredManifestPreview, _isDiscoveringManifest) { s, c, p, d, isD ->
            listOf<Any?>(s, c, p, d, isD)
        },
    ) { a, b ->
        ActionBundle(
            toolResult = a[0] as? McpCallResult,
            toolRunning = a[1] as Boolean,
            routeReport = a[2] as? RouteExecutionReport,
            routeRunning = a[3] as Boolean,
            syncingPluginId = b[0] as? String,
            credModal = b[1] as? CredentialModalState,
            shareAction = b[2] as? PendingShareAction,
            discovered = b[3] as? ParsedPluginManifest,
            isDiscovering = b[4] as Boolean,
        )
    }

    private val extrasFlow = combine(
        repository.lanDiscovery.services,
        repository.lanDiscovery.isScanning,
        _conformanceReport,
        _isRunningConformance,
    ) { lan, scanning, conf, runningConf ->
        listOf<Any?>(lan, scanning, conf, runningConf)
    }

    private val governanceFlow = combine(
        repository.meshPeersFlow,
        repository.policiesFlow,
        _issuedSessionToken,
        _isGossipingMesh,
    ) { peers, policies, sessionTok, gossiping ->
        listOf<Any?>(peers, policies, sessionTok, gossiping)
    }

    private data class PerfDbBundle(
        val deadLetters: List<DeadLetterEntity>,
        val metricRollups: List<MetricRollupEntity>,
        val sloRules: List<SloRuleEntity>,
        val canaryConfigs: List<CanaryConfigEntity>,
        val scheduledTriggers: List<ScheduledTriggerEntity>,
    )

    private val perfDbFlow = combine(
        repository.deadLettersFlow,
        repository.metricRollupsFlow,
        repository.sloRulesFlow,
        repository.canaryConfigsFlow,
        repository.scheduledTriggersFlow,
    ) { dlq, rollups, slos, canaries, triggers ->
        PerfDbBundle(dlq, rollups, slos, canaries, triggers)
    }

    private val perfCombinedFlow = combine(
        perfDbFlow,
        _benchmarkReport,
        _isBenchmarking,
        _activeChaosPluginIds,
    ) { perfDb, bench, isBench, chaosIds ->
        listOf<Any?>(perfDb, bench, isBench, chaosIds)
    }

    private val baseUiFlow = combine(coreDataFlow, runtimeFlow, actionFlow, extrasFlow, governanceFlow) { core, rt, act, ext, gov ->
        val health = computeHealth(core, rt.serverStatus, rt.settings)
        @Suppress("UNCHECKED_CAST")
        HubUiState(
            plugins = core.plugins,
            capabilities = core.capabilities,
            routes = core.routes,
            logs = core.logs,
            kvEntries = core.kvEntries,
            settings = rt.settings,
            serverStatus = rt.serverStatus,
            health = health,
            selectedPluginId = rt.selectedPluginId,
            activeToolResult = act.toolResult,
            activeToolRunning = act.toolRunning,
            activeRouteReport = act.routeReport,
            activeRouteRunning = act.routeRunning,
            isSyncingPluginId = act.syncingPluginId,
            issuedCredentialModal = act.credModal,
            pendingShareAction = act.shareAction,
            discoveredManifestPreview = act.discovered,
            isDiscoveringManifest = act.isDiscovering,
            lanServices = ext[0] as List<com.example.protocol.DiscoveredLanService>,
            isLanScanning = ext[1] as Boolean,
            conformanceReport = ext[2] as? com.example.protocol.ConformanceReport,
            isRunningConformance = ext[3] as Boolean,
            meshPeers = gov[0] as List<MeshPeerEntity>,
            policies = gov[1] as List<PolicyRuleEntity>,
            issuedSessionToken = gov[2] as? SessionTokenManager.SessionToken,
            isGossipingMesh = gov[3] as Boolean,
            lastPulseEpochMs = rt.pulse,
        )
    }

    private data class AiDbBundle(
        val memories: List<ConnectionMemoryEntity>,
        val snapshots: List<ConfigSnapshotEntity>,
        val actions: List<GovernanceActionEntity>,
        val subscriptions: List<EventSubscriptionEntity>,
    )

    private val aiDbFlow = combine(
        repository.connectionMemoriesFlow,
        repository.configSnapshotsFlow,
        repository.governanceActionsFlow,
        repository.eventSubscriptionsFlow,
    ) { memories, snapshots, actions, subs ->
        AiDbBundle(memories, snapshots, actions, subs)
    }

    private data class AiRuntimeBundle(
        val analysis: GovernanceAnalysisResult?,
        val analyzing: Boolean,
        val error: String?,
        val messages: List<GovernanceChatMessage>,
        val streaming: Boolean,
    )

    private val aiRuntimeFlow = combine(
        _aiAnalysis,
        _isAnalyzingAi,
        _aiError,
        _advisorMessages,
        _isAdvisorStreaming,
    ) { analysis, analyzing, err, msgs, streaming ->
        AiRuntimeBundle(analysis, analyzing, err, msgs, streaming)
    }

    private val aiCombinedFlow = combine(aiDbFlow, aiRuntimeFlow, _mtlsIdentity) { dbBundle, rtBundle, mtls ->
        Triple(dbBundle, rtBundle, mtls)
    }

    private data class ExtraFeaturesBundle(
        val pendingApproval: PendingToolApproval?,
        val stdioEntries: List<StdioServerEntry>,
        val routeDraft: GeneratedRouteDraft?,
        val policyDraft: GeneratedPolicyDraft?,
        val generatingDraft: Boolean,
        val dbSearch: List<TrafficLogEntity>,
    )

    private val extraFeaturesFlow = combine(
        repository.pendingApprovalFlow,
        _stdioImportEntries,
        combine(_aiRouteDraft, _aiPolicyDraft, _isGeneratingDraft) { r, p, g -> Triple(r, p, g) },
        _dbSearchResults,
    ) { approval, stdio, drafts, search ->
        ExtraFeaturesBundle(approval, stdio, drafts.first, drafts.second, drafts.third, search)
    }

    val uiState: StateFlow<HubUiState> = combine(baseUiFlow, perfCombinedFlow, aiCombinedFlow, extraFeaturesFlow) { base, perf, ai, ex ->
        val perfDb = perf[0] as PerfDbBundle
        val (aiDb, aiRt, mtls) = ai
        @Suppress("UNCHECKED_CAST")
        base.copy(
            deadLetters = perfDb.deadLetters,
            metricRollups = perfDb.metricRollups,
            sloRules = perfDb.sloRules,
            canaryConfigs = perfDb.canaryConfigs,
            scheduledTriggers = perfDb.scheduledTriggers,
            perfTelemetry = repository.getPerformanceTelemetry(),
            benchmarkReport = perf[1] as? BenchmarkReport,
            isBenchmarking = perf[2] as Boolean,
            activeChaosPluginIds = perf[3] as Set<String>,
            connectionMemories = aiDb.memories,
            configSnapshots = aiDb.snapshots,
            governanceActions = aiDb.actions,
            eventSubscriptions = aiDb.subscriptions,
            poolDiagnostics = repository.getPoolDiagnostics(),
            recentAnomalies = repository.getRecentAnomalies(),
            mtlsIdentity = mtls,
            aiAnalysis = aiRt.analysis,
            isAnalyzingAi = aiRt.analyzing,
            aiError = aiRt.error,
            advisorMessages = aiRt.messages,
            isAdvisorStreaming = aiRt.streaming,
            pendingApproval = ex.pendingApproval,
            stdioImportEntries = ex.stdioEntries,
            aiRouteDraft = ex.routeDraft,
            aiPolicyDraft = ex.policyDraft,
            isGeneratingDraft = ex.generatingDraft,
            dbSearchResults = ex.dbSearch,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HubUiState(),
    )

    private fun computeHealth(
        core: CoreDataBundle,
        server: LocalServerStatus,
        settings: HubSettings,
    ): SystemHealthSnapshot {
        val telemetry = repository.readDeviceTelemetry()
        val trusted = core.plugins.count { it.trustStatus == TrustStatus.TRUSTED.name }
        val pending = core.plugins.count { it.trustStatus == TrustStatus.PENDING_REVIEW.name }
        val errors = core.plugins.count { it.connectionStatus == ConnectionStatus.ERROR.name }
        val recentCalls = core.logs.size
        val errorCalls = core.logs.count { !it.success }
        val avgLatency = if (core.logs.isNotEmpty()) {
            core.logs.map { it.durationMs }.average().toLong()
        } else 0L

        var score = 100
        if (!server.running) score -= 22
        score -= (errors * 12)
        score -= (pending * 4)
        if (recentCalls >= 4) {
            val errorRate = errorCalls.toDouble() / recentCalls.toDouble()
            score -= (errorRate * 30).toInt()
        }
        if (!telemetry.networkOnline) score -= 6
        val finalScore = score.coerceIn(10, 100)
        val label = when {
            finalScore >= 88 -> "Healthy"
            finalScore >= 65 -> "Degraded"
            else -> "Attention"
        }
        val uptimeSec = if (server.running && server.startedAtMs > 0L) {
            ((System.currentTimeMillis() - server.startedAtMs) / 1000L).coerceAtLeast(0L)
        } else 0L

        return SystemHealthSnapshot(
            overallScore = finalScore,
            statusLabel = label,
            localServerRunning = server.running,
            localServerPort = if (server.running) server.port else settings.serverPort,
            uptimeSeconds = uptimeSec,
            totalPlugins = core.plugins.size,
            trustedPlugins = trusted,
            pendingPlugins = pending,
            errorPlugins = errors,
            activeRoutes = core.routes.count { it.enabled },
            totalCalls = recentCalls,
            errorCalls = errorCalls,
            avgLatencyMs = avgLatency,
            batteryPercent = telemetry.batteryPercent,
            memoryUsedMb = telemetry.memoryUsedMb,
            memoryMaxMb = telemetry.memoryMaxMb,
            networkOnline = telemetry.networkOnline,
        )
    }

    fun selectPlugin(id: String?) {
        _selectedPluginId.value = id
    }

    fun toggleLocalServer() {
        val current = uiState.value.serverStatus
        val port = uiState.value.settings.serverPort
        if (current.running) {
            repository.stopLocalServer()
            emitMessage("Loopback MCP server stopped.")
        } else {
            repository.startLocalServer(port)
            emitMessage("Loopback MCP server started on 127.0.0.1:$port")
        }
        _pulseTick.value = System.currentTimeMillis()
    }

    fun registerPluginFromForm(
        name: String,
        id: String,
        vendor: String,
        description: String,
        transport: TransportType,
        endpointUrl: String,
        authType: AuthType,
        authHeaderName: String,
        authSecretValue: String,
        scopes: Set<String>,
        capabilities: List<ManifestCapability>,
        trustImmediately: Boolean = true,
    ) {
        viewModelScope.launch {
            val cleanId = id.trim().lowercase().replace(Regex("[^a-z0-9._-]"), "_")
                .ifEmpty { name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_') }
                .ifEmpty { "plugin_${System.currentTimeMillis() % 10000}" }
            val manifest = ParsedPluginManifest(
                id = cleanId,
                name = name.trim().ifEmpty { cleanId },
                version = "1.0.0",
                description = description.trim().ifEmpty { "Registered ${transport.label} plugin" },
                vendor = vendor.trim().ifEmpty { "External App" },
                transport = transport,
                endpointUrl = endpointUrl.trim(),
                authType = authType,
                authHeaderName = authHeaderName.trim().ifEmpty { "Authorization" },
                protocolVersion = "2025-03-26",
                requestedScopes = scopes.ifEmpty { setOf(HubScope.HUB_STATUS.id) }.toList(),
                capabilities = capabilities,
                enrollmentSource = "Hub Registry",
            )
            val result = repository.registerPlugin(
                manifest = manifest,
                authSecretValue = authSecretValue.trim(),
                trustImmediately = trustImmediately,
                approvedScopes = scopes,
            )
            _issuedCredentialModal.value = CredentialModalState(
                pluginName = result.plugin.name,
                pluginId = result.plugin.id,
                credentials = result.issuedCredentials,
                trustStatus = result.plugin.trustStatus,
            )
            _pulseTick.value = System.currentTimeMillis()
            emitMessage("Plugin '${result.plugin.name}' registered.")
        }
    }

    fun registerPluginFromJson(rawJson: String, trustImmediately: Boolean = false) {
        viewModelScope.launch {
            val parsed = PluginManifestParser.parse(rawJson, enrollmentSource = "Manifest JSON")
            parsed.onSuccess { manifest ->
                val result = repository.registerPlugin(
                    manifest = manifest,
                    trustImmediately = trustImmediately,
                    approvedScopes = if (trustImmediately) manifest.requestedScopes.toSet() else emptySet(),
                )
                _issuedCredentialModal.value = CredentialModalState(
                    pluginName = result.plugin.name,
                    pluginId = result.plugin.id,
                    credentials = result.issuedCredentials,
                    trustStatus = result.plugin.trustStatus,
                )
                _pulseTick.value = System.currentTimeMillis()
                emitMessage(
                    if (trustImmediately) "Registered '${manifest.name}'."
                    else "Enrolled '${manifest.name}' into Pending Review.",
                )
            }.onFailure { err ->
                emitMessage("Manifest error: ${err.message}")
            }
        }
    }

    fun discoverManifest(url: String, bearerToken: String = "") {
        if (url.isBlank()) {
            emitMessage("Enter a manifest URL first.")
            return
        }
        viewModelScope.launch {
            _isDiscoveringManifest.value = true
            _discoveredManifestPreview.value = null
            val res = repository.discoverRemoteManifest(url.trim(), bearerToken.trim())
            _isDiscoveringManifest.value = false
            res.onSuccess {
                _discoveredManifestPreview.value = it
                emitMessage("Manifest discovered: ${it.name} (${it.capabilities.size} capabilities)")
            }.onFailure {
                emitMessage("Discovery failed: ${it.message}")
            }
        }
    }

    fun clearDiscoveredManifest() {
        _discoveredManifestPreview.value = null
    }

    fun dismissCredentialModal() {
        _issuedCredentialModal.value = null
    }

    fun approvePlugin(pluginId: String, scopes: Set<String>) {
        viewModelScope.launch {
            repository.approvePlugin(pluginId, scopes)
            _pulseTick.value = System.currentTimeMillis()
            emitMessage("Plugin approved & trusted.")
        }
    }

    fun setPluginTrust(pluginId: String, status: TrustStatus) {
        viewModelScope.launch {
            repository.setPluginTrust(pluginId, status)
            _pulseTick.value = System.currentTimeMillis()
            emitMessage("Plugin status updated to ${status.label}.")
        }
    }

    fun updatePluginScopes(pluginId: String, scopes: Set<String>) {
        viewModelScope.launch {
            repository.updatePluginScopes(pluginId, scopes)
            emitMessage("Approved scopes updated.")
        }
    }

    fun rotatePluginKey(pluginId: String, pluginName: String) {
        viewModelScope.launch {
            val fresh = repository.rotatePluginCredentials(pluginId)
            if (fresh != null) {
                _issuedCredentialModal.value = CredentialModalState(
                    pluginName = pluginName,
                    pluginId = pluginId,
                    credentials = fresh,
                    trustStatus = TrustStatus.TRUSTED.name,
                )
                emitMessage("Rotated API key & HMAC secret for $pluginName.")
            }
        }
    }

    fun deletePlugin(pluginId: String) {
        viewModelScope.launch {
            repository.deletePlugin(pluginId)
            if (_selectedPluginId.value == pluginId) _selectedPluginId.value = null
            emitMessage("Plugin removed from registry.")
        }
    }

    fun pingAndSyncPlugin(pluginId: String) {
        viewModelScope.launch {
            _isSyncingPluginId.value = pluginId
            val res = repository.pingAndSyncPlugin(pluginId)
            _isSyncingPluginId.value = null
            _pulseTick.value = System.currentTimeMillis()
            if (res.success) {
                emitMessage("Synced in ${res.durationMs}ms (HTTP ${res.statusCode})")
            } else {
                emitMessage("Connection check failed: ${res.errorMessage.ifBlank { "HTTP ${res.statusCode}" }}")
            }
        }
    }

    fun executeTool(pluginId: String, toolName: String, argsJson: String) {
        viewModelScope.launch {
            _activeToolRunning.value = true
            _activeToolResult.value = null
            val res = repository.executeTool(pluginId, toolName, argsJson)
            _activeToolResult.value = res
            _activeToolRunning.value = false
            _pulseTick.value = System.currentTimeMillis()
        }
    }

    fun clearToolResult() {
        _activeToolResult.value = null
    }

    fun saveRoutingRule(
        id: String?,
        name: String,
        description: String,
        triggerType: RouteTriggerType,
        triggerKey: String,
        sourcePluginId: String,
        steps: List<RouteStep>,
    ) {
        viewModelScope.launch {
            val cleanId = id?.takeIf { it.isNotBlank() }
                ?: "route_${name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}_${System.currentTimeMillis() % 1000}"
            repository.saveRoutingRule(
                RoutingRuleEntity(
                    id = cleanId,
                    name = name.trim(),
                    description = description.trim(),
                    triggerType = triggerType.name,
                    triggerKey = triggerKey.trim(),
                    sourcePluginId = sourcePluginId,
                    stepsJson = RouteStep.listToJson(steps),
                    enabled = true,
                ),
            )
            _pulseTick.value = System.currentTimeMillis()
            emitMessage("Routing rule '${name.trim()}' saved.")
        }
    }

    fun toggleRouteEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.setRoutingRuleEnabled(id, enabled)
        }
    }

    fun deleteRoute(id: String) {
        viewModelScope.launch {
            repository.deleteRoutingRule(id)
            emitMessage("Routing rule deleted.")
        }
    }

    fun runRoute(ruleId: String, inputText: String = "") {
        viewModelScope.launch {
            _activeRouteRunning.value = true
            _activeRouteReport.value = null
            val report = repository.runRoutingRule(ruleId, inputText)
            _activeRouteReport.value = report
            _activeRouteRunning.value = false
            _pulseTick.value = System.currentTimeMillis()
            emitMessage(
                if (report.success) "Route '${report.ruleName}' completed (${report.totalDurationMs}ms)."
                else "Route '${report.ruleName}' failed.",
            )
        }
    }

    fun clearRouteReport() {
        _activeRouteReport.value = null
    }

    fun upsertKv(key: String, value: String, contentType: String = "text/plain") {
        if (key.isBlank()) {
            emitMessage("Key cannot be empty.")
            return
        }
        viewModelScope.launch {
            repository.upsertKv(key, value, contentType)
            emitMessage("Saved KV '$key'.")
        }
    }

    fun deleteKv(key: String) {
        viewModelScope.launch {
            repository.deleteKv(key)
            emitMessage("Deleted KV '$key'.")
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearLogs()
            emitMessage("Traffic logs cleared.")
        }
    }

    fun setServerPort(port: Int) {
        viewModelScope.launch {
            repository.setServerPort(port)
            emitMessage("Loopback port set to $port.")
        }
    }

    fun setAutoStart(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoStartServer(enabled) }
    }

    fun setRequireApproval(enabled: Boolean) {
        viewModelScope.launch {
            repository.setRequireApproval(enabled)
            emitMessage(if (enabled) "Zero-trust approval enabled." else "Auto-approve enrollment enabled.")
        }
    }

    fun rotateBootstrapToken() {
        viewModelScope.launch {
            repository.rotateBootstrapToken()
            emitMessage("Bootstrap enrollment token rotated.")
        }
    }

    fun setThemePreference(pref: ThemePreference) {
        viewModelScope.launch { repository.setThemePreference(pref) }
    }

    suspend fun getExportConfigJson(): String = repository.exportConfigJson()
    suspend fun getSignedWorkspaceBundleJson(name: String): String = repository.exportSignedWorkspaceBundleJson(name)

    fun importConfigJson(rawJson: String) {
        viewModelScope.launch {
            repository.importConfigWithAnalysis(rawJson).fold(
                onSuccess = { analysis ->
                    if (analysis.stdioEntries.isNotEmpty()) {
                        _stdioImportEntries.value = analysis.stdioEntries
                    }
                    val sigMsg = when (analysis.signatureValid) {
                        true -> " · Signature VERIFIED"
                        false -> " · Signature INVALID"
                        null -> ""
                    }
                    val stdioMsg = if (analysis.stdioEntries.isNotEmpty()) {
                        " · ${analysis.stdioEntries.size} stdio server(s) need HTTP bridge"
                    } else ""
                    emitMessage(
                        "Imported ${analysis.manifests.size} plugin(s), ${analysis.routes.size} route(s), ${analysis.policies.size} policy(s)$sigMsg$stdioMsg",
                    )
                },
                onFailure = { emitMessage("Import failed: ${it.message}") },
            )
        }
    }

    fun clearStdioImportEntries() {
        _stdioImportEntries.value = emptyList()
    }

    fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim()
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().ifBlank { "Shared Intent" }
                if (text.isEmpty()) return
                // Check if the shared text is a Plugin Manifest JSON
                if (text.startsWith("{") && text.contains("capabilities") && text.contains("name")) {
                    registerPluginFromJson(text, trustImmediately = false)
                } else {
                    _pendingShareAction.value = PendingShareAction(text, subject)
                }
            }
            Intent.ACTION_VIEW -> {
                val uri: Uri = intent.data ?: return
                if (uri.scheme != "mcphub") return
                when (uri.host?.lowercase()) {
                    "register" -> {
                        val manifestUrl = uri.getQueryParameter("manifestUrl")
                        val manifestB64 = uri.getQueryParameter("manifest")
                        if (!manifestUrl.isNullOrBlank()) {
                            discoverManifest(manifestUrl)
                        } else if (!manifestB64.isNullOrBlank()) {
                            val decoded = runCatching {
                                String(Base64.decode(manifestB64, Base64.URL_SAFE or Base64.NO_WRAP))
                            }.getOrElse { manifestB64 }
                            registerPluginFromJson(decoded, trustImmediately = false)
                        }
                    }
                    "call" -> {
                        val toolRef = uri.getQueryParameter("tool") ?: return
                        val args = uri.getQueryParameter("args") ?: "{}"
                        val dot = toolRef.indexOf('.')
                        if (dot > 0) {
                            executeTool(toolRef.substring(0, dot), toolRef.substring(dot + 1), args)
                            emitMessage("Triggered deep link call: $toolRef")
                        }
                    }
                    "bridge", "route" -> {
                        val routeId = uri.getQueryParameter("id") ?: return
                        val input = uri.getQueryParameter("input").orEmpty()
                        _navEvents.tryEmit(HubNavEvent.OpenBridges)
                        runRoute(routeId, input)
                    }
                    "ai-analyze" -> {
                        _navEvents.tryEmit(HubNavEvent.OpenAiGovernance)
                        runAiGovernanceAnalysis(autoApply = false)
                    }
                    "panic-quarantine" -> {
                        _navEvents.tryEmit(HubNavEvent.RequestPanicQuarantineConfirm)
                    }
                    "oauth" -> {
                        val code = uri.getQueryParameter("code").orEmpty()
                        val state = uri.getQueryParameter("state").orEmpty()
                        if (code.isNotBlank() && state.isNotBlank()) {
                            viewModelScope.launch {
                                OAuthPkceManager.handleCallback(code, state).fold(
                                    onSuccess = { (pluginId, token) ->
                                        repository.applyOAuthAccessToken(pluginId, token)
                                        emitMessage("OAuth PKCE connected & token encrypted for '$pluginId'.")
                                    },
                                    onFailure = { err ->
                                        emitMessage("OAuth failed: ${err.message}")
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun consumePendingShare(runRouteId: String?) {
        val pending = _pendingShareAction.value ?: return
        _pendingShareAction.value = null
        if (!runRouteId.isNullOrBlank()) {
            runRoute(runRouteId, pending.text)
        }
    }

    fun dismissPendingShare() {
        _pendingShareAction.value = null
    }

    fun triggerSampleLoopbackTest() {
        viewModelScope.launch {
            val port = uiState.value.settings.serverPort
            val token = repository.getBootstrapToken()
            val payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", 99)
                put("method", "tools/call")
                put(
                    "params",
                    JSONObject().apply {
                        put("name", "hub_core.echo")
                        put("arguments", JSONObject().put("message", "Hello from Android-MCP-Hub--Runixlabs Loopback!").put("tag", "self_test"))
                    },
                )
            }.toString()
            val tempPlugin = PluginEntity(
                id = "loopback_selftest",
                name = "Loopback Self-Test",
                version = "1.0.0",
                description = "",
                vendor = "",
                transport = TransportType.STREAMABLE_HTTP.name,
                endpointUrl = "http://127.0.0.1:$port/mcp",
                authType = AuthType.BEARER.name,
                authHeaderName = "Authorization",
                authSecretValue = token,
                trustStatus = TrustStatus.TRUSTED.name,
                connectionStatus = ConnectionStatus.CONNECTED.name,
            )
            val res = repository.protocolClient.callRemoteTool(
                tempPlugin,
                "hub_core.echo",
                """{"message":"Loopback ping OK","tag":"self_test"}""",
            )
            _activeToolResult.value = res
            _pulseTick.value = System.currentTimeMillis()
            if (res.success) {
                emitMessage("Loopback JSON-RPC verified (${res.durationMs}ms).")
            } else {
                emitMessage("Loopback test failed — is the local server running?")
            }
            // Note: raw payload already exercised inside callRemoteTool
            payload.length
        }
    }

    fun importOpenApiSpec(rawJson: String, fallbackUrl: String = "") {
        viewModelScope.launch {
            val res = repository.importOpenApiSpec(rawJson, fallbackUrl)
            res.onSuccess { reg ->
                _issuedCredentialModal.value = CredentialModalState(
                    pluginName = reg.plugin.name,
                    pluginId = reg.plugin.id,
                    credentials = reg.issuedCredentials,
                    trustStatus = reg.plugin.trustStatus,
                )
                emitMessage("Imported OpenAPI service '${reg.plugin.name}'.")
            }.onFailure {
                emitMessage("OpenAPI import failed: ${it.message}")
            }
        }
    }

    fun startLanScan() {
        repository.lanDiscovery.startScan()
        emitMessage("Scanning local Wi-Fi (mDNS/NSD) for MCP servers…")
    }

    fun stopLanScan() {
        repository.lanDiscovery.stopScan()
    }

    fun runConformanceTest(pluginId: String) {
        viewModelScope.launch {
            _isRunningConformance.value = true
            _conformanceReport.value = null
            val report = repository.runConformanceTest(pluginId)
            _conformanceReport.value = report
            _isRunningConformance.value = false
            if (report != null) {
                emitMessage("Conformance grade: ${report.grade} (${report.score}%)")
            }
        }
    }

    fun clearConformanceReport() {
        _conformanceReport.value = null
    }

    fun replayTrafficLog(log: TrafficLogEntity, editedRequestJson: String) {
        viewModelScope.launch {
            val res = repository.replayTrafficLog(log, editedRequestJson)
            emitMessage(if (res.success) "Replayed OK (${res.durationMs}ms)" else "Replay failed: ${res.errorMessage}")
        }
    }

    fun setPluginSandbox(pluginId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.setPluginSandbox(pluginId, enabled)
            emitMessage(if (enabled) "Sandbox mock responder enabled." else "Live transport restored.")
        }
    }

    fun setPluginRateLimit(pluginId: String, maxPerMin: Int) {
        viewModelScope.launch {
            repository.setPluginRateLimit(pluginId, maxPerMin)
            emitMessage("Rate limit set to $maxPerMin req/min.")
        }
    }

    fun setRedactLogs(enabled: Boolean) {
        viewModelScope.launch {
            repository.setRedactLogs(enabled)
            emitMessage(if (enabled) "Auto secret redaction enabled." else "Log redaction disabled.")
        }
    }

    fun setBiometricLock(enabled: Boolean) {
        viewModelScope.launch {
            repository.setBiometricLock(enabled)
            emitMessage(if (enabled) "Biometric gate enabled for sensitive actions." else "Biometric gate disabled.")
        }
    }

    fun setPeriodicHealth(enabled: Boolean, intervalMinutes: Long) {
        viewModelScope.launch {
            repository.setPeriodicHealth(enabled, intervalMinutes)
            emitMessage(if (enabled) "Background health checks every ${intervalMinutes}m." else "Background checks paused.")
        }
    }

    fun setSandboxGlobalMode(enabled: Boolean) {
        viewModelScope.launch {
            repository.setSandboxGlobalMode(enabled)
            emitMessage(if (enabled) "Global sandbox mode ON." else "Global sandbox mode OFF.")
        }
    }

    fun setActiveWorkspace(workspaceId: String) {
        viewModelScope.launch {
            repository.setActiveWorkspace(workspaceId)
            emitMessage("Switched workspace to ${workspaceId.uppercase()}.")
        }
    }

    suspend fun getSignedAuditJson(): String = repository.exportSignedAuditJson()
    suspend fun getOtlpExportJson(): String = repository.exportOtlpJson()

    suspend fun getEncryptedBackupJson(passphrase: String): Result<String> =
        repository.exportEncryptedBackup(passphrase)

    fun restoreEncryptedBackup(encryptedJson: String, passphrase: String) {
        viewModelScope.launch {
            val res = repository.restoreEncryptedBackup(encryptedJson, passphrase)
            res.onSuccess { emitMessage("Restored encrypted backup: $it") }
                .onFailure { emitMessage("Decrypt/restore failed: ${it.message ?: "Wrong passphrase"}") }
        }
    }

    fun issueSessionToken(subject: String, scope: String, ttlMinutes: Int) {
        viewModelScope.launch {
            val tok = repository.issueSessionToken(
                subject.ifBlank { "ephemeral_agent" },
                scope.ifBlank { "hub:status,kv:read" },
                ttlMinutes,
            )
            _issuedSessionToken.value = tok
            emitMessage("Minted ${ttlMinutes}m HS256 session token.")
        }
    }

    fun dismissSessionToken() {
        _issuedSessionToken.value = null
    }

    fun updatePluginCaCert(pluginId: String, pem: String) {
        viewModelScope.launch {
            val fp = repository.updatePluginCaCert(pluginId, pem)
            emitMessage(
                when {
                    pem.isBlank() -> "Cleared custom CA certificate."
                    fp.isNotBlank() -> "Custom CA saved (SHA-256: $fp)."
                    else -> "Invalid PEM certificate format."
                },
            )
        }
    }

    fun setPluginFailoverPeer(pluginId: String, peerId: String) {
        viewModelScope.launch {
            repository.setPluginFailoverPeer(pluginId, peerId)
            emitMessage(if (peerId.isBlank()) "Failover mesh peer cleared." else "Failover mesh peer linked.")
        }
    }

    fun acknowledgeSchemaDrift(capabilityId: Long) {
        viewModelScope.launch {
            repository.acknowledgeSchemaDrift(capabilityId)
            emitMessage("Schema drift acknowledged.")
        }
    }

    fun saveMeshPeer(name: String, endpointUrl: String, region: String, priority: Int, bearerToken: String) {
        if (name.isBlank() || endpointUrl.isBlank()) {
            emitMessage("Peer name and URL are required.")
            return
        }
        viewModelScope.launch {
            val id = "peer_${name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}_${System.currentTimeMillis() % 1000}"
            repository.saveMeshPeer(
                MeshPeerEntity(
                    id = id,
                    name = name.trim(),
                    endpointUrl = endpointUrl.trim().trimEnd('/'),
                    region = region.ifBlank { "lan" }.trim(),
                    priority = priority.coerceIn(1, 99),
                    bearerToken = bearerToken.trim(),
                ),
            )
            emitMessage("Added mesh peer '${name.trim()}'.")
            syncMeshPeer(id)
        }
    }

    fun syncMeshPeer(peerId: String) {
        viewModelScope.launch {
            val ok = repository.syncMeshPeer(peerId)
            emitMessage(if (ok) "Mesh peer gossip sync OK." else "Mesh peer unreachable.")
        }
    }

    fun gossipAllPeers() {
        viewModelScope.launch {
            _isGossipingMesh.value = true
            val (ok, total) = repository.gossipAllPeers()
            _isGossipingMesh.value = false
            emitMessage("Mesh gossip complete: $ok/$total peers online.")
        }
    }

    fun deleteMeshPeer(id: String) {
        viewModelScope.launch {
            repository.deleteMeshPeer(id)
            emitMessage("Mesh peer removed.")
        }
    }

    fun savePolicyRule(
        name: String,
        ruleType: PolicyRuleType,
        targetPattern: String,
        ruleValue: String,
        leaseMinutes: Int,
    ) {
        if (name.isBlank()) {
            emitMessage("Policy name is required.")
            return
        }
        viewModelScope.launch {
            val id = "pol_${System.currentTimeMillis() % 100000}"
            val exp = if (ruleType == PolicyRuleType.CAPABILITY_LEASE) {
                System.currentTimeMillis() + leaseMinutes.coerceIn(1, 1440) * 60_000L
            } else 0L
            repository.savePolicyRule(
                PolicyRuleEntity(
                    id = id,
                    name = name.trim(),
                    ruleType = ruleType.name,
                    targetPattern = targetPattern.ifBlank { "*" }.trim(),
                    ruleValue = ruleValue.trim(),
                    workspaceId = "all",
                    expiresAtMs = exp,
                    enabled = true,
                ),
            )
            emitMessage("Zero-trust policy '${name.trim()}' active.")
        }
    }

    fun togglePolicyRule(id: String, enabled: Boolean) {
        viewModelScope.launch { repository.togglePolicyRule(id, enabled) }
    }

    fun deletePolicyRule(id: String) {
        viewModelScope.launch {
            repository.deletePolicyRule(id)
            emitMessage("Policy removed.")
        }
    }

    // ---- Performance Lab, DLQ, SLO, Canary, Triggers & Chaos Actions ----
    fun setResponseCacheEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setResponseCacheEnabled(enabled)
            _pulseTick.value = System.currentTimeMillis()
            emitMessage(if (enabled) "TTL LRU cache & single-flight ON." else "Response cache disabled & cleared.")
        }
    }

    fun setForegroundGatewayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setForegroundGatewayEnabled(enabled)
            emitMessage(if (enabled) "Always-on Foreground Gateway enabled." else "Foreground Gateway disabled.")
        }
    }

    fun setLogRetentionLimit(limit: Int) {
        viewModelScope.launch {
            repository.setLogRetentionLimit(limit)
            emitMessage("Log retention cap set to $limit frames.")
        }
    }

    fun clearResponseCache() {
        repository.clearResponseCache()
        _pulseTick.value = System.currentTimeMillis()
        emitMessage("Response cache flushed.")
    }

    fun compactLogs(keepCount: Int) {
        viewModelScope.launch {
            val remaining = repository.compactLogs(keepCount)
            emitMessage("Compacted traffic logs ($remaining kept).")
        }
    }

    fun setPluginPerfConfig(pluginId: String, maxConcurrency: Int, cacheTtlSeconds: Int) {
        viewModelScope.launch {
            repository.setPluginPerfConfig(pluginId, maxConcurrency, cacheTtlSeconds)
            emitMessage("Updated concurrency=$maxConcurrency, cacheTTL=${cacheTtlSeconds}s.")
        }
    }

    fun setChaosRule(pluginId: String, rule: ChaosRule) {
        repository.setChaosRule(pluginId, rule)
        _activeChaosPluginIds.value = repository.chaos.activePluginIds()
        _pulseTick.value = System.currentTimeMillis()
        emitMessage(if (rule.enabled) "Chaos fault injection ACTIVE on $pluginId." else "Chaos cleared on $pluginId.")
    }

    fun runBenchmark(pluginId: String, toolName: String, argsJson: String, totalRequests: Int, concurrency: Int) {
        viewModelScope.launch {
            _isBenchmarking.value = true
            _benchmarkReport.value = null
            val report = repository.runBenchmark(pluginId, toolName, argsJson, totalRequests, concurrency)
            _benchmarkReport.value = report
            _isBenchmarking.value = false
            _pulseTick.value = System.currentTimeMillis()
            emitMessage("Benchmark done: ${"%.1f".format(report.rps)} RPS, p95=${report.p95Ms}ms.")
        }
    }

    fun replayDeadLetter(item: DeadLetterEntity, editedArgs: String) {
        viewModelScope.launch {
            val res = repository.replayDeadLetter(item, editedArgs)
            _pulseTick.value = System.currentTimeMillis()
            emitMessage(if (res.success) "DLQ item replayed OK (${res.durationMs}ms)." else "DLQ replay failed: ${res.errorMessage}")
        }
    }

    fun resolveDeadLetter(id: Long) {
        viewModelScope.launch {
            repository.resolveDeadLetter(id)
            emitMessage("DLQ item marked resolved.")
        }
    }

    fun clearDeadLetters() {
        viewModelScope.launch {
            repository.clearDeadLetters()
            emitMessage("Dead-letter queue purged.")
        }
    }

    fun saveSloRule(name: String, pluginId: String, maxErrorRatePct: Int, maxP95Ms: Long) {
        if (name.isBlank()) {
            emitMessage("SLO name is required.")
            return
        }
        viewModelScope.launch {
            val id = "slo_${System.currentTimeMillis() % 100000}"
            repository.saveSloRule(
                SloRuleEntity(
                    id = id,
                    name = name.trim(),
                    pluginId = pluginId.ifBlank { "*" },
                    maxErrorRatePct = maxErrorRatePct.coerceIn(1, 100),
                    maxP95Ms = maxP95Ms.coerceIn(50L, 30_000L),
                    enabled = true,
                ),
            )
            repository.evaluateAllSlos()
            emitMessage("SLO rule '${name.trim()}' active.")
        }
    }

    fun toggleSloRule(id: String, enabled: Boolean) {
        viewModelScope.launch { repository.toggleSloRule(id, enabled) }
    }

    fun deleteSloRule(id: String) {
        viewModelScope.launch {
            repository.deleteSloRule(id)
            emitMessage("SLO rule deleted.")
        }
    }

    fun evaluateAllSlos() {
        viewModelScope.launch {
            repository.evaluateAllSlos()
            emitMessage("Evaluated all SLO rules.")
        }
    }

    fun saveCanaryConfig(
        name: String,
        primaryPluginId: String,
        canaryPluginId: String,
        toolName: String,
        weightPct: Int,
        maxErrorRatePct: Int,
        autoRollback: Boolean,
    ) {
        if (name.isBlank() || primaryPluginId.isBlank() || canaryPluginId.isBlank()) {
            emitMessage("Name, primary, and canary plugins are required.")
            return
        }
        viewModelScope.launch {
            val id = "can_${System.currentTimeMillis() % 100000}"
            repository.saveCanaryConfig(
                CanaryConfigEntity(
                    id = id,
                    name = name.trim(),
                    primaryPluginId = primaryPluginId,
                    canaryPluginId = canaryPluginId,
                    toolName = toolName.ifBlank { "*" }.trim(),
                    canaryWeightPct = weightPct.coerceIn(0, 100),
                    maxErrorRatePct = maxErrorRatePct.coerceIn(1, 100),
                    autoRollback = autoRollback,
                    enabled = true,
                ),
            )
            emitMessage("Canary split '${name.trim()}' active ($weightPct%).")
        }
    }

    fun toggleCanaryConfig(id: String, enabled: Boolean) {
        viewModelScope.launch { repository.toggleCanaryConfig(id, enabled) }
    }

    fun updateCanaryWeight(id: String, weight: Int) {
        viewModelScope.launch { repository.updateCanaryWeight(id, weight) }
    }

    fun deleteCanaryConfig(id: String) {
        viewModelScope.launch {
            repository.deleteCanaryConfig(id)
            emitMessage("Canary config removed.")
        }
    }

    fun saveScheduledTrigger(ruleId: String, ruleName: String, intervalMinutes: Int, inputPayload: String) {
        viewModelScope.launch {
            val id = "trig_${System.currentTimeMillis() % 100000}"
            repository.saveScheduledTrigger(
                ScheduledTriggerEntity(
                    id = id,
                    ruleId = ruleId,
                    ruleName = ruleName,
                    intervalMinutes = intervalMinutes.coerceIn(15, 1440),
                    inputPayload = inputPayload,
                    enabled = true,
                ),
            )
            emitMessage("Scheduled trigger saved (${intervalMinutes.coerceIn(15, 1440)}m).")
        }
    }

    fun toggleScheduledTrigger(id: String, enabled: Boolean) {
        viewModelScope.launch { repository.toggleScheduledTrigger(id, enabled) }
    }

    fun deleteScheduledTrigger(id: String) {
        viewModelScope.launch {
            repository.deleteScheduledTrigger(id)
            emitMessage("Scheduled trigger deleted.")
        }
    }

    fun fireScheduledTriggerNow(trigger: ScheduledTriggerEntity) {
        viewModelScope.launch {
            val report = repository.fireScheduledTriggerNow(trigger)
            _pulseTick.value = System.currentTimeMillis()
            emitMessage(if (report.success) "Trigger fired OK (${report.totalDurationMs}ms)." else "Trigger run failed.")
        }
    }

    // ---- AI Governance, Connection Memory, Snapshots, Pub/Sub & Security Shields ----
    fun runAiGovernanceAnalysis(autoApply: Boolean = false) {
        if (_isAnalyzingAi.value) return
        viewModelScope.launch {
            _isAnalyzingAi.value = true
            _aiError.value = null
            try {
                repository.runAiGovernanceAnalysis(autoApply).fold(
                    onSuccess = { res ->
                        _aiAnalysis.value = res
                        emitMessage("AI Governance scan complete (${res.overallRiskLevel} risk, ${res.recommendations.size} recs).")
                    },
                    onFailure = { err ->
                        _aiError.value = err.message ?: "Gemini analysis failed."
                        emitMessage("AI scan error: ${err.message ?: "unknown"}")
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAnalyzingAi.value = false
            }
        }
    }

    fun applyGovernanceAction(action: GovernanceActionEntity) {
        viewModelScope.launch {
            repository.applyGovernanceAction(action)
            emitMessage("Applied recalibration: ${action.actionType} on ${action.targetPluginId}")
        }
    }

    fun dismissGovernanceAction(id: Long) {
        viewModelScope.launch { repository.dismissGovernanceAction(id) }
    }

    fun clearGovernanceActions() {
        viewModelScope.launch {
            repository.clearGovernanceActions()
            emitMessage("Cleared AI governance history.")
        }
    }

    fun deleteConnectionMemory(pluginId: String) {
        viewModelScope.launch {
            repository.deleteConnectionMemory(pluginId)
            emitMessage("Removed '$pluginId' from connection memory.")
        }
    }

    fun sendAdvisorMessage(question: String) {
        val clean = question.trim()
        if (clean.isEmpty() || _isAdvisorStreaming.value) return
        viewModelScope.launch {
            _aiError.value = null
            val prior = _advisorMessages.value
            val userMsg = GovernanceChatMessage(role = "user", text = clean)
            val placeholder = GovernanceChatMessage(role = "model", text = "")
            _advisorMessages.value = prior + userMsg + placeholder
            _isAdvisorStreaming.value = true
            try {
                repository.streamGovernanceChat(prior, clean) { partial ->
                    _advisorMessages.value = prior + userMsg + GovernanceChatMessage(role = "model", text = partial)
                }.onFailure { err ->
                    _aiError.value = err.message ?: "Gemini advisor request failed."
                    _advisorMessages.value = prior + userMsg
                    emitMessage("Advisor error: ${err.message ?: "unknown"}")
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAdvisorStreaming.value = false
            }
        }
    }

    fun clearAdvisorChat() {
        _advisorMessages.value = emptyList()
        _aiError.value = null
    }

    fun saveConfigSnapshot(label: String) {
        viewModelScope.launch {
            val clean = label.trim().ifBlank { "Manual snapshot" }
            repository.saveConfigSnapshot(clean)
            emitMessage("Saved snapshot '$clean'.")
        }
    }

    fun restoreConfigSnapshot(snapshot: ConfigSnapshotEntity) {
        viewModelScope.launch {
            repository.restoreConfigSnapshot(snapshot).fold(
                onSuccess = { msg -> emitMessage("Restored: $msg") },
                onFailure = { err -> emitMessage("Restore failed: ${err.message}") },
            )
        }
    }

    fun deleteConfigSnapshot(id: Long) {
        viewModelScope.launch {
            repository.deleteConfigSnapshot(id)
            emitMessage("Snapshot deleted.")
        }
    }

    fun saveEventSubscription(topic: String, filterKey: String, ruleId: String, ruleName: String) {
        viewModelScope.launch {
            val id = "sub_${System.currentTimeMillis() % 100000}"
            repository.saveEventSubscription(
                EventSubscriptionEntity(
                    id = id,
                    topic = topic,
                    filterKey = filterKey.trim(),
                    ruleId = ruleId,
                    ruleName = ruleName,
                    enabled = true,
                ),
            )
            emitMessage("Subscribed $topic → $ruleName")
        }
    }

    fun toggleEventSubscription(id: String, enabled: Boolean) {
        viewModelScope.launch { repository.toggleEventSubscription(id, enabled) }
    }

    fun deleteEventSubscription(id: String) {
        viewModelScope.launch {
            repository.deleteEventSubscription(id)
            emitMessage("Event subscription removed.")
        }
    }

    fun clearAnomalies() {
        repository.clearAnomalies()
        _pulseTick.value = System.currentTimeMillis()
        emitMessage("Anomaly alerts cleared.")
    }

    fun generateMtlsIdentity() {
        viewModelScope.launch {
            repository.generateMtlsIdentity().fold(
                onSuccess = { info ->
                    _mtlsIdentity.value = info
                    emitMessage("Generated ECDSA P-256 mTLS keypair in Android Keystore.")
                },
                onFailure = { err ->
                    emitMessage("Keygen failed: ${err.message}")
                },
            )
        }
    }

    fun setAiAutonomousWatchdog(enabled: Boolean) {
        viewModelScope.launch { repository.setAiAutonomousWatchdog(enabled) }
    }

    fun setSchemaValidationEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setSchemaValidationEnabled(enabled) }
    }

    fun setSsrfShieldEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setSsrfShieldEnabled(enabled) }
    }

    fun setHedgedFailoverEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setHedgedFailoverEnabled(enabled) }
    }

    fun resolveToolApproval(approved: Boolean) {
        repository.resolveToolApproval(approved)
    }

    fun generateRouteWithAi(prompt: String) {
        if (prompt.isBlank() || _isGeneratingDraft.value) return
        viewModelScope.launch {
            _isGeneratingDraft.value = true
            _aiError.value = null
            try {
                repository.generateRouteWithAi(prompt.trim()).fold(
                    onSuccess = { _aiRouteDraft.value = it },
                    onFailure = {
                        _aiError.value = it.message ?: "Route generation failed."
                        emitMessage("Route architect error: ${it.message}")
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isGeneratingDraft.value = false
            }
        }
    }

    fun saveAiRouteDraft() {
        val draft = _aiRouteDraft.value ?: return
        viewModelScope.launch {
            val saved = repository.saveGeneratedRouteDraft(draft)
            _aiRouteDraft.value = null
            emitMessage("Saved AI route '${saved.name}'.")
        }
    }

    fun generatePolicyWithAi(prompt: String) {
        if (prompt.isBlank() || _isGeneratingDraft.value) return
        viewModelScope.launch {
            _isGeneratingDraft.value = true
            _aiError.value = null
            try {
                repository.generatePolicyWithAi(prompt.trim()).fold(
                    onSuccess = { _aiPolicyDraft.value = it },
                    onFailure = {
                        _aiError.value = it.message ?: "Policy compilation failed."
                        emitMessage("Policy compiler error: ${it.message}")
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isGeneratingDraft.value = false
            }
        }
    }

    fun saveAiPolicyDraft() {
        val draft = _aiPolicyDraft.value ?: return
        viewModelScope.launch {
            val saved = repository.saveGeneratedPolicyDraft(draft)
            _aiPolicyDraft.value = null
            emitMessage("Saved AI policy '${saved.name}'.")
        }
    }

    fun clearAiDrafts() {
        _aiRouteDraft.value = null
        _aiPolicyDraft.value = null
    }

    fun searchLogsInDb(query: String) {
        viewModelScope.launch {
            _dbSearchResults.value = repository.searchTrafficLogs(query)
        }
    }

    fun clearLogSearch() {
        _dbSearchResults.value = emptyList()
    }

    fun panicQuarantineAll() {
        viewModelScope.launch {
            val count = repository.panicQuarantineAll()
            emitMessage("Panic Quarantine isolated $count external plugin(s).")
        }
    }

    fun emitMessage(msg: String) {
        _messages.tryEmit(msg)
    }

    override fun onCleared() {
        super.onCleared()
        repository.lanDiscovery.stopScan()
        repository.closeWarmSockets()
        repository.stopLocalServer()
    }
}
