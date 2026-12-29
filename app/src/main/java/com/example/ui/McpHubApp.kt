package com.example.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.CapabilityEntity
import com.example.data.local.RoutingRuleEntity
import com.example.ui.components.CodeBlockView
import com.example.ui.components.TransportBadge
import com.example.ui.screens.AiGovernanceScreen
import com.example.ui.screens.BridgesScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.MeshFederationScreen
import com.example.ui.screens.PerformanceLabScreen
import com.example.ui.screens.PluginsScreen
import com.example.ui.screens.PolicyEngineScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolsScreen
import com.example.protocol.HubConfigPortability
import com.example.security.OAuthPkceManager
import com.example.ui.theme.LocalHubColors
import kotlinx.coroutines.launch

enum class HubTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    HUB(R.string.nav_hub, Icons.Rounded.Hub, Icons.Outlined.Hub, "nav_hub"),
    PLUGINS(R.string.nav_plugins, Icons.Rounded.Extension, Icons.Outlined.Extension, "nav_plugins"),
    TOOLS(R.string.nav_tools, Icons.Rounded.Build, Icons.Outlined.Build, "nav_tools"),
    BRIDGES(R.string.nav_bridges, Icons.AutoMirrored.Rounded.AltRoute, Icons.AutoMirrored.Outlined.AltRoute, "nav_bridges"),
    LOGS(R.string.nav_logs, Icons.AutoMirrored.Rounded.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong, "nav_logs"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun McpHubApp(viewModel: HubViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by remember { mutableStateOf(HubTab.HUB) }
    var showSettings by remember { mutableStateOf(false) }
    var showMeshScreen by remember { mutableStateOf(false) }
    var showPoliciesScreen by remember { mutableStateOf(false) }
    var showPerfLab by remember { mutableStateOf(false) }
    var showAiGovernance by remember { mutableStateOf(false) }
    var showQrPairing by remember { mutableStateOf(false) }
    var showSessionTokenDialog by remember { mutableStateOf(false) }
    var showOAuthDialog by remember { mutableStateOf(false) }
    var showPanicConfirmDialog by remember { mutableStateOf(false) }
    var showBackupPassphraseDialog by remember { mutableStateOf(false) }
    var showRestorePassphraseDialog by remember { mutableStateOf(false) }
    var pendingBackupPassphrase by remember { mutableStateOf("") }
    var pendingEncryptedRestoreJson by remember { mutableStateOf<String?>(null) }
    var showRegisterSheet by remember { mutableStateOf(false) }
    var showRouteEditor by remember { mutableStateOf(false) }
    var editingRoute by remember { mutableStateOf<RoutingRuleEntity?>(null) }
    var pendingToolToRun by remember { mutableStateOf<CapabilityEntity?>(null) }

    val runWithBiometricIfEnabled: (String, () -> Unit) -> Unit = { title, action ->
        val activity = context as? androidx.fragment.app.FragmentActivity
        if (!state.settings.biometricLockEnabled || activity == null) {
            action()
        } else {
            val mgr = androidx.biometric.BiometricManager.from(context)
            val canAuth = mgr.canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            if (canAuth != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) {
                action()
            } else {
                val prompt = androidx.biometric.BiometricPrompt(
                    activity,
                    androidx.core.content.ContextCompat.getMainExecutor(context),
                    object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                            action()
                        }
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            viewModel.emitMessage("Auth cancelled: $errString")
                        }
                    },
                )
                val info = androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle("Confirm identity to modify Android-MCP-Hub--Runixlabs trust state")
                    .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    .build()
                prompt.authenticate(info)
            }
        }
    }

    val copyToClipboard: (String, String) -> Unit = { text, label ->
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        viewModel.emitMessage("Copied $label.")
    }

    val shareText: (String, String) -> Unit = { text, subject ->
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share via Android-MCP-Hub--Runixlabs"))
    }

    val gatewayNotifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.setForegroundGatewayEnabled(true)
        if (!granted) {
            viewModel.emitMessage("Gateway enabled; grant notification permission in system settings to show persistent status.")
        }
    }

    val toggleForegroundGatewayWithPermission: (Boolean) -> Unit = { enabled ->
        if (!enabled) {
            viewModel.setForegroundGatewayEnabled(false)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            gatewayNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.setForegroundGatewayEnabled(true)
        }
    }

    // Zero-permission Storage Access Framework launchers for JSON config & signed audit export
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = viewModel.getExportConfigJson()
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }.onSuccess {
                    viewModel.emitMessage("Exported hub configuration JSON.")
                }.onFailure {
                    viewModel.emitMessage("Export failed: ${it.message}")
                }
            }
        }
    }

    val auditExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = viewModel.getSignedAuditJson()
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }.onSuccess {
                    viewModel.emitMessage("Exported HMAC-SHA256 signed audit bundle.")
                }.onFailure {
                    viewModel.emitMessage("Audit export failed: ${it.message}")
                }
            }
        }
    }

    val signedWorkspaceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = viewModel.getSignedWorkspaceBundleJson(state.settings.activeWorkspaceId)
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }.onSuccess {
                    viewModel.emitMessage("Exported HMAC-SHA256 signed workspace bundle.")
                }.onFailure {
                    viewModel.emitMessage("Workspace export failed: ${it.message}")
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.onSuccess { raw ->
                if (raw.isNotBlank()) viewModel.importConfigJson(raw)
            }.onFailure {
                viewModel.emitMessage("Import failed: ${it.message}")
            }
        }
    }

    val otlpExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = viewModel.getOtlpExportJson()
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }.onSuccess {
                    viewModel.emitMessage("Exported OpenTelemetry OTLP/JSON traces.")
                }.onFailure {
                    viewModel.emitMessage("OTLP export failed: ${it.message}")
                }
            }
        }
    }

    val encryptedBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val pass = pendingBackupPassphrase
        if (uri != null && pass.length >= 6) {
            scope.launch {
                val res = viewModel.getEncryptedBackupJson(pass)
                pendingBackupPassphrase = ""
                res.onSuccess { enc ->
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(enc.toByteArray(Charsets.UTF_8)) }
                    }.onSuccess {
                        viewModel.emitMessage("Saved AES-256-GCM encrypted backup.")
                    }.onFailure {
                        viewModel.emitMessage("Write failed: ${it.message}")
                    }
                }.onFailure {
                    viewModel.emitMessage("Encryption failed: ${it.message}")
                }
            }
        }
    }

    val encryptedRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.onSuccess { raw ->
                if (raw.isNotBlank()) {
                    pendingEncryptedRestoreJson = raw
                    showRestorePassphraseDialog = true
                }
            }.onFailure {
                viewModel.emitMessage("Read failed: ${it.message}")
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.shareRequests.collect { req ->
            shareText(req.text, req.subject)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.navEvents.collect { event ->
            when (event) {
                HubNavEvent.OpenAiGovernance -> {
                    showSettings = false
                    showMeshScreen = false
                    showPoliciesScreen = false
                    showPerfLab = false
                    showAiGovernance = true
                }
                HubNavEvent.OpenBridges -> {
                    showSettings = false
                    showMeshScreen = false
                    showPoliciesScreen = false
                    showPerfLab = false
                    showAiGovernance = false
                    currentTab = HubTab.BRIDGES
                }
                HubNavEvent.RequestPanicQuarantineConfirm -> {
                    showPanicConfirmDialog = true
                }
            }
        }
    }

    if (showAiGovernance) {
        AiGovernanceScreen(
            state = state,
            onBack = { showAiGovernance = false },
            onRunAnalysis = viewModel::runAiGovernanceAnalysis,
            onApplyAction = viewModel::applyGovernanceAction,
            onDismissAction = viewModel::dismissGovernanceAction,
            onClearActions = viewModel::clearGovernanceActions,
            onDeleteMemory = viewModel::deleteConnectionMemory,
            onSendAdvisorMessage = viewModel::sendAdvisorMessage,
            onClearAdvisorChat = viewModel::clearAdvisorChat,
            onSaveSnapshot = viewModel::saveConfigSnapshot,
            onRestoreSnapshot = viewModel::restoreConfigSnapshot,
            onDeleteSnapshot = viewModel::deleteConfigSnapshot,
            onAddSubscription = viewModel::saveEventSubscription,
            onToggleSubscription = viewModel::toggleEventSubscription,
            onDeleteSubscription = viewModel::deleteEventSubscription,
            onClearAnomalies = viewModel::clearAnomalies,
            onGenerateMtlsIdentity = viewModel::generateMtlsIdentity,
            onToggleWatchdog = viewModel::setAiAutonomousWatchdog,
            onToggleSchemaValidation = viewModel::setSchemaValidationEnabled,
            onToggleSsrfShield = viewModel::setSsrfShieldEnabled,
            onToggleHedgedFailover = viewModel::setHedgedFailoverEnabled,
            onGenerateRoute = viewModel::generateRouteWithAi,
            onSaveRouteDraft = viewModel::saveAiRouteDraft,
            onGeneratePolicy = viewModel::generatePolicyWithAi,
            onSavePolicyDraft = viewModel::saveAiPolicyDraft,
            onClearDrafts = viewModel::clearAiDrafts,
            onOpenSettings = {
                showAiGovernance = false
                showSettings = true
            },
        )
    } else if (showPerfLab) {
        PerformanceLabScreen(
            state = state,
            onBack = { showPerfLab = false },
            onToggleResponseCache = viewModel::setResponseCacheEnabled,
            onToggleForegroundGateway = toggleForegroundGatewayWithPermission,
            onClearCache = viewModel::clearResponseCache,
            onCompactLogs = viewModel::compactLogs,
            onUpdatePluginPerf = viewModel::setPluginPerfConfig,
            onSetChaosRule = viewModel::setChaosRule,
            onRunBenchmark = viewModel::runBenchmark,
            onReplayDeadLetter = viewModel::replayDeadLetter,
            onResolveDeadLetter = viewModel::resolveDeadLetter,
            onClearDeadLetters = viewModel::clearDeadLetters,
            onSaveCanary = viewModel::saveCanaryConfig,
            onToggleCanary = viewModel::toggleCanaryConfig,
            onUpdateCanaryWeight = viewModel::updateCanaryWeight,
            onDeleteCanary = viewModel::deleteCanaryConfig,
            onSaveSlo = viewModel::saveSloRule,
            onToggleSlo = viewModel::toggleSloRule,
            onDeleteSlo = viewModel::deleteSloRule,
            onEvaluateSlos = viewModel::evaluateAllSlos,
            onSaveTrigger = viewModel::saveScheduledTrigger,
            onToggleTrigger = viewModel::toggleScheduledTrigger,
            onDeleteTrigger = viewModel::deleteScheduledTrigger,
            onFireTriggerNow = viewModel::fireScheduledTriggerNow,
        )
    } else if (showMeshScreen) {
        MeshFederationScreen(
            peers = state.meshPeers,
            isGossiping = state.isGossipingMesh,
            onBack = { showMeshScreen = false },
            onAddPeer = viewModel::saveMeshPeer,
            onSyncPeer = viewModel::syncMeshPeer,
            onGossipAll = viewModel::gossipAllPeers,
            onDeletePeer = viewModel::deleteMeshPeer,
        )
    } else if (showPoliciesScreen) {
        PolicyEngineScreen(
            policies = state.policies,
            onBack = { showPoliciesScreen = false },
            onAddPolicy = viewModel::savePolicyRule,
            onTogglePolicy = viewModel::togglePolicyRule,
            onDeletePolicy = viewModel::deletePolicyRule,
        )
    } else if (showSettings) {
        SettingsScreen(
            state = state,
            onBack = { showSettings = false },
            onUpdatePort = viewModel::setServerPort,
            onToggleAutoStart = viewModel::setAutoStart,
            onToggleRequireApproval = viewModel::setRequireApproval,
            onToggleRedactLogs = viewModel::setRedactLogs,
            onToggleBiometricLock = viewModel::setBiometricLock,
            onTogglePeriodicHealth = viewModel::setPeriodicHealth,
            onToggleSandboxGlobal = viewModel::setSandboxGlobalMode,
            onToggleResponseCache = viewModel::setResponseCacheEnabled,
            onToggleForegroundGateway = toggleForegroundGatewayWithPermission,
            onRotateBootstrapToken = {
                runWithBiometricIfEnabled("Rotate Bootstrap Token") { viewModel.rotateBootstrapToken() }
            },
            onSetTheme = viewModel::setThemePreference,
            onOpenQrPairing = { showQrPairing = true },
            onOpenMesh = { showMeshScreen = true },
            onOpenPolicies = { showPoliciesScreen = true },
            onOpenPerfLab = { showPerfLab = true },
            onOpenAiGovernance = { showAiGovernance = true },
            onToggleAiWatchdog = viewModel::setAiAutonomousWatchdog,
            onToggleSchemaValidation = viewModel::setSchemaValidationEnabled,
            onToggleSsrfShield = viewModel::setSsrfShieldEnabled,
            onToggleHedgedFailover = viewModel::setHedgedFailoverEnabled,
            onOpenOAuthPkce = { showOAuthDialog = true },
            onExportSignedWorkspace = { signedWorkspaceLauncher.launch("mcp-hub-workspace-signed.json") },
            onPanicQuarantine = { showPanicConfirmDialog = true },
            onMintSessionToken = { showSessionTokenDialog = true },
            onExportConfig = { exportLauncher.launch("mcp-hub-config.json") },
            onExportSignedAudit = { auditExportLauncher.launch("mcp-hub-audit-signed.json") },
            onExportOtlp = { otlpExportLauncher.launch("mcp-hub-traces-otlp.json") },
            onEncryptedBackup = { showBackupPassphraseDialog = true },
            onEncryptedRestore = { encryptedRestoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
            onImportConfig = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
            onCopyText = copyToClipboard,
            onMessage = viewModel::emitMessage,
        )
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp
            val pendingCount = state.health.pendingPlugins
            val errorCount = state.health.errorCalls

            val contentBody: @Composable (Modifier) -> Unit = { bodyMod ->
                Box(
                    modifier = bodyMod.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    val constrainedMod = if (useRail) Modifier.fillMaxSize().widthIn(max = 880.dp) else Modifier.fillMaxSize()
                    AnimatedContent(
                        targetState = currentTab,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "hub_tab_transition",
                    ) { tabTarget ->
                        when (tabTarget) {
                        HubTab.HUB -> DashboardScreen(
                            state = state,
                            onToggleServer = viewModel::toggleLocalServer,
                            onCopyText = copyToClipboard,
                            onOpenPlugins = { currentTab = HubTab.PLUGINS },
                            onOpenPluginDetail = { id ->
                                viewModel.selectPlugin(id)
                                currentTab = HubTab.PLUGINS
                            },
                            onOpenRegisterPlugin = {
                                currentTab = HubTab.PLUGINS
                                showRegisterSheet = true
                            },
                            onOpenRoutes = { currentTab = HubTab.BRIDGES },
                            onCreateRoute = {
                                currentTab = HubTab.BRIDGES
                                editingRoute = null
                                showRouteEditor = true
                            },
                            onRunRoute = { id -> viewModel.runRoute(id) },
                            onToggleRoute = viewModel::toggleRouteEnabled,
                            onOpenLogs = { currentTab = HubTab.LOGS },
                            onRunLoopbackTest = viewModel::triggerSampleLoopbackTest,
                            onOpenQrPairing = { showQrPairing = true },
                            onOpenMesh = { showMeshScreen = true },
                            onOpenPolicies = { showPoliciesScreen = true },
                            onOpenPerfLab = { showPerfLab = true },
                            onOpenAiGovernance = { showAiGovernance = true },
                            onSelectWorkspace = viewModel::setActiveWorkspace,
                            modifier = constrainedMod,
                        )
                        HubTab.PLUGINS -> PluginsScreen(
                            state = state,
                            showRegisterSheet = showRegisterSheet,
                            onDismissRegisterSheet = { showRegisterSheet = false },
                            onOpenRegisterSheet = { showRegisterSheet = true },
                            onSelectPlugin = viewModel::selectPlugin,
                            onSyncPlugin = viewModel::pingAndSyncPlugin,
                            onApprovePlugin = { id, scopes ->
                                runWithBiometricIfEnabled("Approve Plugin") { viewModel.approvePlugin(id, scopes) }
                            },
                            onSetPluginTrust = { id, trust ->
                                runWithBiometricIfEnabled("Change Plugin Trust") { viewModel.setPluginTrust(id, trust) }
                            },
                            onUpdateScopes = viewModel::updatePluginScopes,
                            onRotateKey = { id, name ->
                                runWithBiometricIfEnabled("Rotate Plugin Key") { viewModel.rotatePluginKey(id, name) }
                            },
                            onDeletePlugin = viewModel::deletePlugin,
                            onRegisterFromForm = viewModel::registerPluginFromForm,
                            onRegisterFromJson = viewModel::registerPluginFromJson,
                            onDiscoverManifest = viewModel::discoverManifest,
                            onImportOpenApi = viewModel::importOpenApiSpec,
                            onStartLanScan = viewModel::startLanScan,
                            onStopLanScan = viewModel::stopLanScan,
                            onRunConformance = viewModel::runConformanceTest,
                            onClearConformance = viewModel::clearConformanceReport,
                            onToggleSandbox = viewModel::setPluginSandbox,
                            onUpdateRateLimit = viewModel::setPluginRateLimit,
                            onUpdateCaCert = viewModel::updatePluginCaCert,
                            onSetFailoverPeer = viewModel::setPluginFailoverPeer,
                            onAcknowledgeDrift = viewModel::acknowledgeSchemaDrift,
                            onCopyText = copyToClipboard,
                            onRunToolFromPlugin = { cap ->
                                pendingToolToRun = cap
                                currentTab = HubTab.TOOLS
                            },
                            modifier = constrainedMod,
                        )
                        HubTab.TOOLS -> ToolsScreen(
                            state = state,
                            initialToolToRun = pendingToolToRun,
                            onConsumedInitialTool = { pendingToolToRun = null },
                            onExecuteTool = viewModel::executeTool,
                            onClearToolResult = viewModel::clearToolResult,
                            onUpsertKv = viewModel::upsertKv,
                            onDeleteKv = viewModel::deleteKv,
                            onCopyText = copyToClipboard,
                            onShareText = shareText,
                            modifier = constrainedMod,
                        )
                        HubTab.BRIDGES -> BridgesScreen(
                            state = state,
                            showEditorSheet = showRouteEditor,
                            editingRule = editingRoute,
                            onOpenEditor = { r ->
                                editingRoute = r
                                showRouteEditor = true
                            },
                            onDismissEditor = { showRouteEditor = false },
                            onSaveRule = viewModel::saveRoutingRule,
                            onToggleRule = viewModel::toggleRouteEnabled,
                            onDeleteRule = viewModel::deleteRoute,
                            onRunRule = viewModel::runRoute,
                            onClearReport = viewModel::clearRouteReport,
                            onCopyText = copyToClipboard,
                            modifier = constrainedMod,
                        )
                        HubTab.LOGS -> LogsScreen(
                            state = state,
                            onClearLogs = viewModel::clearLogs,
                            onReplayLog = viewModel::replayTrafficLog,
                            onSearchDb = viewModel::searchLogsInDb,
                            onClearDbSearch = viewModel::clearLogSearch,
                            onCopyText = copyToClipboard,
                            modifier = constrainedMod,
                        )
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                    ) {
                        Spacer(Modifier.height(12.dp))
                        HubTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    if (tab != HubTab.PLUGINS) viewModel.selectPlugin(null)
                                    currentTab = tab
                                },
                                icon = {
                                    TabIconWithBadge(tab, selected, pendingCount, errorCount)
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        val showMainTopBar = !(currentTab == HubTab.PLUGINS && state.selectedPluginId != null)
                        if (showMainTopBar) {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.background,
                                ),
                                title = {
                                    Column {
                                        Text(
                                            text = when (currentTab) {
                                                HubTab.HUB -> stringResource(R.string.app_name)
                                                HubTab.PLUGINS -> "Plugin Registry"
                                                HubTab.TOOLS -> "Tools & Context"
                                                HubTab.BRIDGES -> "Routing Rules"
                                                HubTab.LOGS -> "Traffic Inspector"
                                            },
                                            style = MaterialTheme.typography.titleLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = when (currentTab) {
                                                HubTab.HUB -> stringResource(R.string.hub_subtitle)
                                                HubTab.PLUGINS -> "${state.plugins.size} enrolled · ${state.health.trustedPlugins} trusted"
                                                HubTab.TOOLS -> "${state.capabilities.size} capabilities · ${state.kvEntries.size} KV keys"
                                                HubTab.BRIDGES -> "${state.health.activeRoutes} active cross-system routes"
                                                HubTab.LOGS -> "${state.logs.size} recent message frames"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                },
                                actions = {
                                    IconButton(
                                        onClick = { showSettings = true },
                                        modifier = Modifier.testTag("open_settings_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Settings,
                                            contentDescription = stringResource(R.string.cd_settings),
                                        )
                                    }
                                },
                            )
                        }
                    },
                    floatingActionButton = {
                        when {
                            currentTab == HubTab.PLUGINS && state.selectedPluginId == null -> {
                                FloatingActionButton(
                                    onClick = { showRegisterSheet = true },
                                    modifier = Modifier.testTag("fab_register_plugin"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.cd_add_plugin))
                                }
                            }
                            currentTab == HubTab.BRIDGES -> {
                                FloatingActionButton(
                                    onClick = {
                                        editingRoute = null
                                        showRouteEditor = true
                                    },
                                    modifier = Modifier.testTag("fab_new_bridge"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.cd_add_bridge))
                                }
                            }
                        }
                    },
                    bottomBar = {
                        if (!useRail && !(currentTab == HubTab.PLUGINS && state.selectedPluginId != null)) {
                            NavigationBar(
                                windowInsets = WindowInsets.navigationBars,
                            ) {
                                HubTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            if (tab != HubTab.PLUGINS) viewModel.selectPlugin(null)
                                            currentTab = tab
                                        },
                                        icon = {
                                            TabIconWithBadge(tab, selected, pendingCount, errorCount)
                                        },
                                        label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                        modifier = Modifier.testTag(tab.tag),
                                    )
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    contentBody(Modifier.padding(innerPadding))
                }
            }
        }
    }

    if (showQrPairing) {
        com.example.ui.components.QrPairingDialog(
            port = state.settings.serverPort,
            bootstrapToken = state.settings.bootstrapToken,
            workspaceId = state.settings.activeWorkspaceId,
            onDismiss = { showQrPairing = false },
            onCopyPayload = copyToClipboard,
        )
    }

    // One-time Issued Credentials Modal (API Key + HMAC-SHA256 Secret)
    val credModal = state.issuedCredentialModal
    if (credModal != null) {
        val hub = LocalHubColors.current
        AlertDialog(
            onDismissRequest = viewModel::dismissCredentialModal,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Plugin Credentials Issued")
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "${credModal.pluginName} (${credModal.pluginId}) · Status: ${credModal.trustStatus}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        "Store these securely now. The hub only retains the SHA-256 hash of the API key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = hub.warn,
                    )
                    CodeBlockView(
                        title = "PLUGIN API KEY (Authorization: Bearer)",
                        code = credModal.credentials.apiKeyPlain,
                        onCopy = { copyToClipboard(credModal.credentials.apiKeyPlain, "Plugin API key") },
                    )
                    CodeBlockView(
                        title = "HMAC-SHA256 SIGNING SECRET",
                        code = credModal.credentials.hmacSecret,
                        onCopy = { copyToClipboard(credModal.credentials.hmacSecret, "HMAC secret") },
                    )
                }
            },
            confirmButton = {
                Button(onClick = viewModel::dismissCredentialModal) { Text("Done") }
            },
        )
    }

    // Remote Discovered Manifest Security Approval Dialog
    val discovered = state.discoveredManifestPreview
    if (discovered != null) {
        AlertDialog(
            onDismissRequest = viewModel::clearDiscoveredManifest,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Review Discovered Plugin")
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TransportBadge(discovered.transport.name)
                        Text(discovered.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(discovered.description, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Endpoint: ${discovered.endpointUrl}\nCapabilities: ${discovered.capabilities.size}\nRequested Scopes: ${discovered.requestedScopes.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.registerPluginFromForm(
                        name = discovered.name,
                        id = discovered.id,
                        vendor = discovered.vendor,
                        description = discovered.description,
                        transport = discovered.transport,
                        endpointUrl = discovered.endpointUrl,
                        authType = discovered.authType,
                        authHeaderName = discovered.authHeaderName,
                        authSecretValue = "",
                        scopes = discovered.requestedScopes.toSet(),
                        capabilities = discovered.capabilities,
                        trustImmediately = true,
                    )
                    viewModel.clearDiscoveredManifest()
                }) { Text(stringResource(R.string.action_approve)) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::clearDiscoveredManifest) { Text(stringResource(R.string.action_reject)) }
            },
        )
    }

    // Incoming Android Share Intent Router Modal
    val pendingShare = state.pendingShareAction
    if (pendingShare != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissPendingShare,
            title = { Text("Route Shared Payload") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pendingShare.text.take(240), style = MaterialTheme.typography.bodySmall)
                    Text("Choose a routing rule to process this payload:", style = MaterialTheme.typography.labelLarge)
                    state.routes.filter { it.enabled }.forEach { rule ->
                        OutlinedButton(
                            onClick = { viewModel.consumePendingShare(rule.id) },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) { Text(rule.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.upsertKv("latest_android_share", pendingShare.text, "text/plain")
                            viewModel.dismissPendingShare()
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) { Text("Save directly to Shared KV") }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissPendingShare) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {},
        )
    }

    if (showSessionTokenDialog) {
        var subject by remember { mutableStateOf("ephemeral_agent") }
        var scopeText by remember { mutableStateOf("hub:status,kv:read") }
        var ttlText by remember { mutableStateOf("15") }
        AlertDialog(
            onDismissRequest = { showSessionTokenDialog = false },
            title = { Text("Mint Short-Lived Session Token") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject / Agent Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    androidx.compose.material3.OutlinedTextField(value = scopeText, onValueChange = { scopeText = it }, label = { Text("Scopes (comma-separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    androidx.compose.material3.OutlinedTextField(value = ttlText, onValueChange = { ttlText = it.filter(Char::isDigit).take(4) }, label = { Text("TTL (minutes)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.issueSessionToken(subject, scopeText, ttlText.toIntOrNull() ?: 15)
                    showSessionTokenDialog = false
                }) { Text("Mint Token") }
            },
            dismissButton = {
                TextButton(onClick = { showSessionTokenDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    val sessionTok = state.issuedSessionToken
    if (sessionTok != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissSessionToken,
            title = { Text("Session Token Issued") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Subject: ${sessionTok.subject} · Scope: ${sessionTok.scope}", style = MaterialTheme.typography.bodySmall)
                    CodeBlockView(
                        title = "EXPIRING HS256 BEARER TOKEN",
                        code = sessionTok.token,
                        onCopy = { copyToClipboard(sessionTok.token, "Session token") },
                    )
                }
            },
            confirmButton = { Button(onClick = viewModel::dismissSessionToken) { Text("Done") } },
        )
    }

    if (showBackupPassphraseDialog) {
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBackupPassphraseDialog = false },
            title = { Text("Encrypt Backup (AES-256-GCM)") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Passphrase (min 6 chars)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingBackupPassphrase = pass
                        showBackupPassphraseDialog = false
                        encryptedBackupLauncher.launch("mcp-hub-backup-encrypted.json")
                    },
                    enabled = pass.length >= 6,
                ) { Text("Save Backup") }
            },
            dismissButton = {
                TextButton(onClick = { showBackupPassphraseDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (showRestorePassphraseDialog && pendingEncryptedRestoreJson != null) {
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                showRestorePassphraseDialog = false
                pendingEncryptedRestoreJson = null
            },
            title = { Text("Decrypt & Restore Backup") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Backup Passphrase") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val raw = pendingEncryptedRestoreJson.orEmpty()
                        showRestorePassphraseDialog = false
                        pendingEncryptedRestoreJson = null
                        viewModel.restoreEncryptedBackup(raw, pass)
                    },
                    enabled = pass.length >= 6,
                ) { Text("Decrypt & Restore") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRestorePassphraseDialog = false
                    pendingEncryptedRestoreJson = null
                }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    // Human-in-the-Loop (HITL) Approval Dialog for REQUIRE_APPROVAL policy rules
    val hitl = state.pendingApproval
    if (hitl != null) {
        val hub = LocalHubColors.current
        AlertDialog(
            onDismissRequest = { viewModel.resolveToolApproval(false) },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = hub.warn)
                    Text("Approval Required")
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Policy '${hitl.policyName}' paused execution of:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${hitl.pluginId}.${hitl.toolName}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    CodeBlockView(
                        title = "TOOL ARGUMENTS",
                        code = hitl.argumentsJson.ifBlank { "{}" },
                        onCopy = { copyToClipboard(hitl.argumentsJson, "Tool arguments") },
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.resolveToolApproval(true)
                    },
                    modifier = Modifier.testTag("hitl_approve_button"),
                ) { Text(stringResource(R.string.hitl_approve)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.resolveToolApproval(false)
                    },
                    modifier = Modifier.testTag("hitl_deny_button"),
                ) { Text(stringResource(R.string.hitl_deny)) }
            },
        )
    }

    // Panic Quarantine Confirmation Dialog (protects shortcut and Settings trigger)
    if (showPanicConfirmDialog) {
        val hub = LocalHubColors.current
        AlertDialog(
            onDismissRequest = { showPanicConfirmDialog = false },
            title = { Text(stringResource(R.string.panic_dialog_title), color = hub.error) },
            text = { Text(stringResource(R.string.panic_dialog_body), style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showPanicConfirmDialog = false
                        runWithBiometricIfEnabled("Panic Quarantine All") {
                            viewModel.panicQuarantineAll()
                        }
                    },
                    modifier = Modifier.testTag("panic_confirm_button"),
                ) { Text(stringResource(R.string.panic_dialog_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showPanicConfirmDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    // Smart stdio mcpServers Importer & Streamable HTTP Bridge Script Kit
    if (state.stdioImportEntries.isNotEmpty()) {
        val hub = LocalHubColors.current
        AlertDialog(
            onDismissRequest = viewModel::clearStdioImportEntries,
            title = { Text("Desktop stdio Servers Detected") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Android cannot spawn desktop/Termux stdio subprocesses directly. Copy the generated Python Streamable HTTP bridge script for each server to connect over LAN/HTTPS safely.",
                        style = MaterialTheme.typography.bodySmall,
                        color = hub.warn,
                    )
                    state.stdioImportEntries.forEachIndexed { idx, entry ->
                        val script = remember(entry) { HubConfigPortability.generateStdioHttpBridgeScript(entry, port = 8787 + idx) }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${entry.name}  (${entry.command} ${entry.args.joinToString(" ")})".trim(),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            OutlinedButton(
                                onClick = { copyToClipboard(script, "${entry.name} HTTP bridge script") },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text("Copy Python HTTP Bridge (${entry.name})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = viewModel::clearStdioImportEntries) { Text("Done") }
            },
        )
    }

    // OAuth 2.1 + PKCE (S256) Browser Sign-In Dialog
    if (showOAuthDialog) {
        val externalPlugins = state.plugins.filter { !it.isBuiltIn }
        var pluginId by remember(externalPlugins) { mutableStateOf(externalPlugins.firstOrNull()?.id.orEmpty()) }
        var authEndpoint by remember { mutableStateOf("https://") }
        var tokenEndpoint by remember { mutableStateOf("https://") }
        var clientId by remember { mutableStateOf("") }
        var scopeText by remember { mutableStateOf("read write") }

        AlertDialog(
            onDismissRequest = { showOAuthDialog = false },
            title = { Text("OAuth 2.1 + PKCE Sign-In") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Redirect URI: ${OAuthPkceManager.DEFAULT_REDIRECT_URI} (RFC 7636 S256)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = pluginId,
                        onValueChange = { pluginId = it },
                        label = { Text("Target Plugin ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = authEndpoint,
                        onValueChange = { authEndpoint = it },
                        label = { Text("Authorization Endpoint URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = tokenEndpoint,
                        onValueChange = { tokenEndpoint = it },
                        label = { Text("Token Endpoint URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = clientId,
                        onValueChange = { clientId = it },
                        label = { Text("OAuth Client ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = scopeText,
                        onValueChange = { scopeText = it },
                        label = { Text("Scopes") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        runCatching {
                            val url = OAuthPkceManager.startPkceFlow(
                                pluginId = pluginId.trim(),
                                authEndpoint = authEndpoint.trim(),
                                tokenEndpoint = tokenEndpoint.trim(),
                                clientId = clientId.trim(),
                                scope = scopeText.trim(),
                            )
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            showOAuthDialog = false
                            viewModel.emitMessage("Opened browser for OAuth 2.1 + PKCE sign-in.")
                        }.onFailure {
                            viewModel.emitMessage("OAuth launch failed: ${it.message}")
                        }
                    },
                    enabled = pluginId.isNotBlank() &&
                        authEndpoint.startsWith("https://") &&
                        tokenEndpoint.startsWith("https://") &&
                        clientId.isNotBlank(),
                    modifier = Modifier.testTag("oauth_pkce_launch_button"),
                ) { Text("Sign In") }
            },
            dismissButton = {
                TextButton(onClick = { showOAuthDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun TabIconWithBadge(
    tab: HubTab,
    selected: Boolean,
    pendingPlugins: Int,
    errorCalls: Int,
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    when {
        tab == HubTab.PLUGINS && pendingPlugins > 0 -> {
            BadgedBox(badge = { Badge { Text("$pendingPlugins") } }) {
                Icon(icon, contentDescription = stringResource(tab.labelRes), modifier = Modifier.size(22.dp))
            }
        }
        tab == HubTab.LOGS && errorCalls > 0 -> {
            BadgedBox(badge = { Badge { Text("$errorCalls") } }) {
                Icon(icon, contentDescription = stringResource(tab.labelRes), modifier = Modifier.size(22.dp))
            }
        }
        else -> Icon(icon, contentDescription = stringResource(tab.labelRes), modifier = Modifier.size(22.dp))
    }
}
