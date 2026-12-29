package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ConfigSnapshotEntity
import com.example.data.local.GovernanceActionEntity
import com.example.ui.HubUiState
import com.example.ui.components.StatusPill
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiGovernanceScreen(
    state: HubUiState,
    onBack: () -> Unit,
    onRunAnalysis: (autoApply: Boolean) -> Unit,
    onApplyAction: (GovernanceActionEntity) -> Unit,
    onDismissAction: (Long) -> Unit,
    onClearActions: () -> Unit,
    onDeleteMemory: (String) -> Unit,
    onSendAdvisorMessage: (String) -> Unit,
    onClearAdvisorChat: () -> Unit,
    onSaveSnapshot: (String) -> Unit,
    onRestoreSnapshot: (ConfigSnapshotEntity) -> Unit,
    onDeleteSnapshot: (Long) -> Unit,
    onAddSubscription: (topic: String, filterKey: String, ruleId: String, ruleName: String) -> Unit,
    onToggleSubscription: (String, Boolean) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    onClearAnomalies: () -> Unit,
    onGenerateMtlsIdentity: () -> Unit,
    onToggleWatchdog: (Boolean) -> Unit,
    onToggleSchemaValidation: (Boolean) -> Unit,
    onToggleSsrfShield: (Boolean) -> Unit,
    onToggleHedgedFailover: (Boolean) -> Unit,
    onGenerateRoute: (String) -> Unit,
    onSaveRouteDraft: () -> Unit,
    onGeneratePolicy: (String) -> Unit,
    onSavePolicyDraft: () -> Unit,
    onClearDrafts: () -> Unit,
    onOpenSettings: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Govern", "Memory", "Studio", "Chat", "Ops")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.ai_gov_title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${state.connectionMemories.size} remembered · ${state.governanceActions.count { it.status == "PROPOSED" }} pending",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("ai_gov_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title, maxLines = 1) },
                        modifier = Modifier.testTag("ai_gov_tab_${title.lowercase()}"),
                    )
                }
            }
            when (selectedTab) {
                0 -> GovernorTab(
                    state = state,
                    onRunAnalysis = onRunAnalysis,
                    onApplyAction = onApplyAction,
                    onDismissAction = onDismissAction,
                    onClearActions = onClearActions,
                    onToggleWatchdog = onToggleWatchdog,
                    onOpenSettings = onOpenSettings,
                )
                1 -> MemoryTab(
                    state = state,
                    onDeleteMemory = onDeleteMemory,
                )
                2 -> StudioTab(
                    state = state,
                    onGenerateRoute = onGenerateRoute,
                    onSaveRouteDraft = onSaveRouteDraft,
                    onGeneratePolicy = onGeneratePolicy,
                    onSavePolicyDraft = onSavePolicyDraft,
                    onClearDrafts = onClearDrafts,
                    onOpenSettings = onOpenSettings,
                )
                3 -> AdvisorTab(
                    state = state,
                    onSend = onSendAdvisorMessage,
                    onClear = onClearAdvisorChat,
                )
                else -> OpsTab(
                    state = state,
                    onSaveSnapshot = onSaveSnapshot,
                    onRestoreSnapshot = onRestoreSnapshot,
                    onDeleteSnapshot = onDeleteSnapshot,
                    onAddSubscription = onAddSubscription,
                    onToggleSubscription = onToggleSubscription,
                    onDeleteSubscription = onDeleteSubscription,
                    onClearAnomalies = onClearAnomalies,
                    onGenerateMtlsIdentity = onGenerateMtlsIdentity,
                    onToggleSchemaValidation = onToggleSchemaValidation,
                    onToggleSsrfShield = onToggleSsrfShield,
                    onToggleHedgedFailover = onToggleHedgedFailover,
                )
            }
        }
    }
}

@Composable
private fun GovernorTab(
    state: HubUiState,
    onRunAnalysis: (Boolean) -> Unit,
    onApplyAction: (GovernanceActionEntity) -> Unit,
    onDismissAction: (Long) -> Unit,
    onClearActions: () -> Unit,
    onToggleWatchdog: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val hub = LocalHubColors.current
    val haptic = LocalHapticFeedback.current
    val analysis = state.aiAnalysis

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Real-Time AI Calibration", style = MaterialTheme.typography.titleMedium)
                        }
                        if (analysis != null) {
                            val (fg, bg) = when (analysis.overallRiskLevel.uppercase()) {
                                "CRITICAL", "HIGH" -> hub.error to hub.errorContainer
                                "MEDIUM" -> hub.warn to hub.warnContainer
                                else -> hub.live to hub.liveContainer
                            }
                            StatusPill(analysis.overallRiskLevel.uppercase(), fg, bg)
                        }
                    }
                    Text(
                        text = analysis?.healthSummary
                            ?: "Inspects active and archived connections, circuit breakers, EWMA anomalies, schema drift, SLOs, and HTTP/2 pool telemetry to propose safe recalibrations.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (analysis != null) {
                        Text(
                            text = "Model: ${analysis.modelUsed}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Autonomous Anomaly Watchdog", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Auto-recalibrates on Z-score latency spikes (debounced 5m).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.settings.aiAutonomousWatchdog,
                            onCheckedChange = onToggleWatchdog,
                            modifier = Modifier.testTag("toggle_ai_watchdog"),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onRunAnalysis(false) },
                            enabled = !state.isAnalyzingAi,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("ai_analyze_button"),
                        ) {
                            if (state.isAnalyzingAi) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Analyzing…")
                            } else {
                                Text("Analyze Hub")
                            }
                        }
                        OutlinedButton(
                            onClick = { onRunAnalysis(true) },
                            enabled = !state.isAnalyzingAi,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("ai_auto_recalibrate_button"),
                        ) {
                            Text("Auto-Recalibrate")
                        }
                    }
                }
            }
        }

        if (state.isAnalyzingAi) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth().testTag("ai_analyzing_banner"),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.ai_gov_analyzing_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        if (!state.aiError.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = hub.errorContainer,
                    border = BorderStroke(1.dp, hub.error.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = hub.error, modifier = Modifier.size(20.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(text = state.aiError, style = MaterialTheme.typography.bodySmall, color = hub.error)
                                Text(text = stringResource(R.string.ai_error_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        TextButton(onClick = onOpenSettings, modifier = Modifier.height(48.dp)) {
                            Text(stringResource(R.string.ai_open_settings))
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Recalibration Queue & History", style = MaterialTheme.typography.titleMedium)
                if (state.governanceActions.isNotEmpty()) {
                    TextButton(onClick = onClearActions, modifier = Modifier.height(48.dp)) {
                        Text("Clear")
                    }
                }
            }
        }

        if (state.governanceActions.isEmpty()) {
            item {
                Text(
                    "No recalibrations recorded yet. Tap Analyze Hub to run a live Gemini diagnostic.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(state.governanceActions, key = { it.id }) { action ->
                val (fg, bg) = when (action.status) {
                    "APPLIED" -> hub.live to hub.liveContainer
                    "DISMISSED" -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
                    else -> hub.warn to hub.warnContainer
                }
                Card(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${action.actionType} → ${action.targetPluginId}",
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = JetBrainsMonoFontFamily,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            StatusPill(action.status, fg, bg)
                        }
                        Text(action.rationale, style = MaterialTheme.typography.bodySmall)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = buildString {
                                    append(action.source)
                                    if (action.parameterValue.isNotBlank()) append(" · param=${action.parameterValue}")
                                    append(" · ${formatRelativeTime(action.createdAtMs)}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (action.outcomeStatus.isNotBlank()) {
                                val (ofg, obg) = when (action.outcomeStatus.uppercase()) {
                                    "IMPROVED" -> hub.live to hub.liveContainer
                                    "ROLLED_BACK", "REGRESSED" -> hub.error to hub.errorContainer
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
                                }
                                StatusPill(action.outcomeStatus.uppercase(), ofg, obg)
                            }
                        }
                        if (action.outcomeNote.isNotBlank()) {
                            Text(
                                text = "Outcome: ${action.outcomeNote}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (action.status == "PROPOSED") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onApplyAction(action)
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("apply_gov_${action.id}"),
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Apply")
                                }
                                OutlinedButton(
                                    onClick = { onDismissAction(action.id) },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Dismiss")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryTab(
    state: HubUiState,
    onDeleteMemory: (String) -> Unit,
) {
    val hub = LocalHubColors.current
    val activeCount = state.connectionMemories.count { it.active }
    val archivedCount = state.connectionMemories.count { !it.active }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Permanent Connection Memory", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Retains every current & previously removed integration for AI root-cause diagnosis.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill("$activeCount ACTIVE", hub.live, hub.liveContainer)
                StatusPill("$archivedCount ARCHIVED", MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
            }
        }
        if (state.connectionMemories.isEmpty()) {
            item {
                Text(
                    "Connection memory is empty. Register or invoke plugins to build history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(state.connectionMemories, key = { it.pluginId }) { mem ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(mem.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${mem.pluginId} · ${mem.transport}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            StatusPill(
                                label = if (mem.active) "ACTIVE" else "ARCHIVED",
                                color = if (mem.active) hub.live else MaterialTheme.colorScheme.onSurfaceVariant,
                                containerColor = if (mem.active) hub.liveContainer else MaterialTheme.colorScheme.surfaceVariant,
                            )
                        }
                        if (mem.endpointUrl.isNotBlank()) {
                            Text(
                                mem.endpointUrl,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("Calls: ${mem.totalCalls}", style = MaterialTheme.typography.labelMedium)
                            Text("OK: ${mem.successCalls}", style = MaterialTheme.typography.labelMedium, color = hub.live)
                            Text("Err: ${mem.failureCalls}", style = MaterialTheme.typography.labelMedium, color = if (mem.failureCalls > 0) hub.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Avg/Pk: ${mem.avgLatencyMs}/${mem.peakLatencyMs}ms", style = MaterialTheme.typography.labelMedium)
                        }
                        if (mem.recalibrationCount > 0) {
                            Text(
                                "Recalibrated ${mem.recalibrationCount}x · ${mem.lastRecalibrationNote}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (mem.provenFixesCsv.isNotBlank()) {
                            Text(
                                "Proven fixes: ${mem.provenFixesCsv}",
                                style = MaterialTheme.typography.labelSmall,
                                color = hub.live,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (mem.lastErrorSummary.isNotBlank()) {
                            Text(
                                "Last error: ${mem.lastErrorSummary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = hub.error,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Last seen ${formatRelativeTime(mem.lastSeenMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = { onDeleteMemory(mem.pluginId) },
                                modifier = Modifier.height(48.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Forget")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdvisorTab(
    state: HubUiState,
    onSend: (String) -> Unit,
    onClear: () -> Unit,
) {
    val hub = LocalHubColors.current
    var draft by remember { mutableStateOf("") }
    val quickPrompts = listOf(
        "Which integrations are unstable right now?",
        "Compare active vs archived connection health",
        "Suggest cache & concurrency tuning",
        "Why might a circuit breaker trip?",
    )

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickPrompts.forEach { qp ->
                        FilterChip(
                            selected = false,
                            onClick = { onSend(qp) },
                            label = { Text(qp, maxLines = 1) },
                            enabled = !state.isAdvisorStreaming,
                        )
                    }
                }
            }
            if (!state.aiError.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = hub.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(state.aiError, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = hub.error)
                    }
                }
            }
            if (state.advisorMessages.isEmpty()) {
                item {
                    Text(
                        "Ask Gemini about any live plugin, historical failure, routing bottleneck, or recalibration strategy. Every reply is grounded with your current telemetry snapshot.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(state.advisorMessages.size) { idx ->
                    val msg = state.advisorMessages[idx]
                    val isUser = msg.role == "user"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.88f)
                                .background(
                                    color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .padding(12.dp),
                        ) {
                            Text(
                                text = msg.text.ifBlank { "Thinking…" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        Surface(
            tonalElevation = 2.dp,
            border = BorderStroke(1.dp, hub.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Ask AI Governance Advisor…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("advisor_input"),
                )
                if (state.advisorMessages.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear chat")
                    }
                }
                IconButton(
                    onClick = {
                        if (draft.isNotBlank()) {
                            onSend(draft)
                            draft = ""
                        }
                    },
                    enabled = !state.isAdvisorStreaming && draft.isNotBlank(),
                    modifier = Modifier.testTag("advisor_send_button"),
                ) {
                    if (state.isAdvisorStreaming) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
                    }
                }
            }
        }
    }
}

@Composable
private fun OpsTab(
    state: HubUiState,
    onSaveSnapshot: (String) -> Unit,
    onRestoreSnapshot: (ConfigSnapshotEntity) -> Unit,
    onDeleteSnapshot: (Long) -> Unit,
    onAddSubscription: (String, String, String, String) -> Unit,
    onToggleSubscription: (String, Boolean) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    onClearAnomalies: () -> Unit,
    onGenerateMtlsIdentity: () -> Unit,
    onToggleSchemaValidation: (Boolean) -> Unit,
    onToggleSsrfShield: (Boolean) -> Unit,
    onToggleHedgedFailover: (Boolean) -> Unit,
) {
    val hub = LocalHubColors.current
    val pool = state.poolDiagnostics
    var snapLabel by remember { mutableStateOf("") }
    var subTopic by remember { mutableStateOf("ANOMALY_SPIKE") }
    var subFilter by remember { mutableStateOf("") }
    val topics = listOf("KV_UPDATED", "PLUGIN_DEGRADED", "ANOMALY_SPIKE", "DLQ_ADDED", "RECALIBRATED")
    val firstRule = state.routes.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Wire & Connection Pool Diagnostics
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Live Pool & Wire Diagnostics", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "HTTP/2 pool: ${pool.idleConnections} idle / ${pool.totalConnections} total · Calls: ${pool.runningCalls} run / ${pool.queuedCalls} q",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(
                        "Warm WS: ${pool.warmWebSockets} · Handshake: ${pool.lastHandshakeMs}ms · Pub/Sub: ${pool.pubSubEventsEmitted}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(
                        "Backpressure: ${pool.backpressureDepth} active (${pool.backpressureRejected} shed) · Log buffer: ${pool.pendingLogFlush} pend / ${pool.flushedLogBatches} flushes",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(
                        "JVM Heap: ${pool.heapUsedMb} MB / ${pool.heapMaxMb} MB",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // 2. Runtime Security & Resilience Shields
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Runtime Shields & Failover", style = MaterialTheme.typography.titleMedium)
                    }
                    GovToggleRow("JSON Schema Validation Gate", "Reject malformed tool args locally (HTTP 422).", state.settings.schemaValidationEnabled, onToggleSchemaValidation)
                    GovToggleRow("SSRF Private-IP Shield", "Block cloud metadata & link-local targets on http_relay.", state.settings.ssrfShieldEnabled, onToggleSsrfShield)
                    GovToggleRow("Hedged Speculative Failover", "Race backup mesh peer if primary stalls past 1/3 timeout.", state.settings.hedgedFailoverEnabled, onToggleHedgedFailover)
                }
            }
        }

        // 3. Hardware ECDSA mTLS Identity
        item {
            val mtls = state.mtlsIdentity
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Hardware mTLS Client Identity", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        if (mtls.exists) "Keystore ECDSA P-256 active · FP: ${mtls.publicKeyFingerprint}" else "No hardware ECDSA keypair generated yet.",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (mtls.exists) hub.live else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = onGenerateMtlsIdentity,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("gen_mtls_identity"),
                    ) {
                        Text(if (mtls.exists) "Rotate ECDSA Keypair" else "Generate ECDSA Keypair")
                    }
                }
            }
        }

        // 4. Event-Driven Pub/Sub Subscriptions
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Event Pub/Sub Triggers", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        topics.forEach { t ->
                            FilterChip(
                                selected = subTopic == t,
                                onClick = { subTopic = t },
                                label = { Text(t, maxLines = 1) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = subFilter,
                        onValueChange = { subFilter = it },
                        label = { Text("Optional source/keyword filter") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            if (firstRule != null) {
                                onAddSubscription(subTopic, subFilter, firstRule.id, firstRule.name)
                                subFilter = ""
                            }
                        },
                        enabled = firstRule != null,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("add_event_sub_button"),
                    ) {
                        Text(if (firstRule != null) "Subscribe → ${firstRule.name}" else "Create a Routing Rule First")
                    }
                    state.eventSubscriptions.forEach { sub ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("${sub.topic} → ${sub.ruleName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text("filter='${sub.filterKey.ifBlank { "*" }}' · fired ${sub.triggeredCount}x", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = sub.enabled, onCheckedChange = { onToggleSubscription(sub.id, it) })
                            IconButton(onClick = { onDeleteSubscription(sub.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete subscription")
                            }
                        }
                    }
                }
            }
        }

        // 5. Config Snapshots & One-Tap Rollback
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Config Snapshots & Rollback", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = snapLabel,
                            onValueChange = { snapLabel = it },
                            label = { Text("Snapshot label") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                onSaveSnapshot(snapLabel)
                                snapLabel = ""
                            },
                            modifier = Modifier.height(52.dp).testTag("save_snapshot_button"),
                        ) { Text("Save") }
                    }
                    if (state.configSnapshots.isEmpty()) {
                        Text("Auto-snapshots are created before plugin removals, route edits, and AI recalibrations.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        state.configSnapshots.take(8).forEach { snap ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(snap.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${snap.pluginCount} plugins · ${snap.routeCount} routes · ${formatRelativeTime(snap.createdAtMs)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onRestoreSnapshot(snap) }) {
                                    Icon(Icons.Rounded.Restore, contentDescription = "Restore snapshot")
                                }
                                IconButton(onClick = { onDeleteSnapshot(snap.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete snapshot")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. On-Device EWMA Anomalies
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("EWMA Latency Anomalies (${state.recentAnomalies.size})", style = MaterialTheme.typography.titleMedium)
                        if (state.recentAnomalies.isNotEmpty()) {
                            TextButton(onClick = onClearAnomalies, modifier = Modifier.height(48.dp)) { Text("Clear") }
                        }
                    }
                    if (state.recentAnomalies.isEmpty()) {
                        Text("No Z-score latency spikes detected.", style = MaterialTheme.typography.bodySmall, color = hub.live)
                    } else {
                        state.recentAnomalies.take(6).forEach { a ->
                            Text(
                                "${a.pluginId}: ${a.value.toLong()}ms (base ${a.baselineMean.toLong()}ms, z=${"%.1f".format(a.zScore)})",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = hub.warn,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GovToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun StudioTab(
    state: HubUiState,
    onGenerateRoute: (String) -> Unit,
    onSaveRouteDraft: () -> Unit,
    onGeneratePolicy: (String) -> Unit,
    onSavePolicyDraft: () -> Unit,
    onClearDrafts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val hub = LocalHubColors.current
    val haptic = LocalHapticFeedback.current
    var routePrompt by remember { mutableStateOf("") }
    var policyPrompt by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.isGeneratingDraft) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth().testTag("ai_drafting_banner"),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.ai_gov_drafting_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        if (!state.aiError.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = hub.errorContainer,
                    border = BorderStroke(1.dp, hub.error.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = hub.error, modifier = Modifier.size(20.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(state.aiError, style = MaterialTheme.typography.bodySmall, color = hub.error)
                                Text(stringResource(R.string.ai_error_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        TextButton(onClick = onOpenSettings, modifier = Modifier.height(48.dp)) {
                            Text(stringResource(R.string.ai_open_settings))
                        }
                    }
                }
            }
        }

        // Natural-Language Route Architect
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("AI Route Architect", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Describe a multi-step integration workflow in plain English. Gemini compiles it into a validated DAG routing rule using your enrolled plugins.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = routePrompt,
                        onValueChange = { routePrompt = it },
                        label = { Text("Workflow description") },
                        placeholder = { Text("e.g. Check battery & network, store snapshot in KV, then relay summary") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("ai_route_prompt_input"),
                    )
                    Button(
                        onClick = { onGenerateRoute(routePrompt) },
                        enabled = !state.isGeneratingDraft && routePrompt.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ai_generate_route_button"),
                    ) {
                        if (state.isGeneratingDraft) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("Drafting…")
                        } else {
                            Text("Generate Route Draft")
                        }
                    }

                    val rDraft = state.aiRouteDraft
                    if (rDraft != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, hub.border),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(rDraft.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(rDraft.description, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "Trigger: ${rDraft.triggerType} · ${rDraft.steps.size} step(s) · ${rDraft.modelUsed}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                rDraft.steps.forEachIndexed { idx, step ->
                                    Text(
                                        "${idx + 1}. ${step.label} → ${step.targetPluginId}.${step.targetToolName}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                    Button(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onSaveRouteDraft()
                                        },
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("ai_save_route_button"),
                                    ) { Text("Save Route") }
                                    OutlinedButton(
                                        onClick = onClearDrafts,
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) { Text("Discard") }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Natural-Language Zero-Trust Policy Compiler
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("AI Policy Compiler", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Translate a plain-English security rule into an enforceable Zero-Trust policy (including REQUIRE_APPROVAL human-in-the-loop gates).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = policyPrompt,
                        onValueChange = { policyPrompt = it },
                        label = { Text("Policy intent") },
                        placeholder = { Text("e.g. Require manual approval before calling http_relay") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("ai_policy_prompt_input"),
                    )
                    Button(
                        onClick = { onGeneratePolicy(policyPrompt) },
                        enabled = !state.isGeneratingDraft && policyPrompt.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ai_compile_policy_button"),
                    ) {
                        if (state.isGeneratingDraft) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("Compiling…")
                        } else {
                            Text("Compile Policy Draft")
                        }
                    }

                    val pDraft = state.aiPolicyDraft
                    if (pDraft != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, hub.border),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(pDraft.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    StatusPill(pDraft.ruleType, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                                }
                                Text(
                                    "pattern='${pDraft.targetPattern}' · value='${pDraft.ruleValue}'",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(pDraft.rationale, style = MaterialTheme.typography.bodySmall)
                                Text("Model: ${pDraft.modelUsed}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                    Button(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onSavePolicyDraft()
                                        },
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("ai_save_policy_button"),
                                    ) { Text("Save Policy") }
                                    OutlinedButton(
                                        onClick = onClearDrafts,
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) { Text("Discard") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
