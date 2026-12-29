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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CanaryConfigEntity
import com.example.data.local.DeadLetterEntity
import com.example.data.local.PluginEntity
import com.example.data.local.ScheduledTriggerEntity
import com.example.data.local.SloRuleEntity
import com.example.performance.BenchmarkReport
import com.example.performance.ChaosRule
import com.example.ui.HubUiState
import com.example.ui.components.StatusPill
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerformanceLabScreen(
    state: HubUiState,
    onBack: () -> Unit,
    onToggleResponseCache: (Boolean) -> Unit,
    onToggleForegroundGateway: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onCompactLogs: (Int) -> Unit,
    onUpdatePluginPerf: (String, Int, Int) -> Unit,
    onSetChaosRule: (String, ChaosRule) -> Unit,
    onRunBenchmark: (String, String, String, Int, Int) -> Unit,
    onReplayDeadLetter: (DeadLetterEntity, String) -> Unit,
    onResolveDeadLetter: (Long) -> Unit,
    onClearDeadLetters: () -> Unit,
    onSaveCanary: (String, String, String, String, Int, Int, Boolean) -> Unit,
    onToggleCanary: (String, Boolean) -> Unit,
    onUpdateCanaryWeight: (String, Int) -> Unit,
    onDeleteCanary: (String) -> Unit,
    onSaveSlo: (String, String, Int, Long) -> Unit,
    onToggleSlo: (String, Boolean) -> Unit,
    onDeleteSlo: (String) -> Unit,
    onEvaluateSlos: () -> Unit,
    onSaveTrigger: (String, String, Int, String) -> Unit,
    onToggleTrigger: (String, Boolean) -> Unit,
    onDeleteTrigger: (String) -> Unit,
    onFireTriggerNow: (ScheduledTriggerEntity) -> Unit,
) {
    BackHandler(onBack = onBack)
    val hub = LocalHubColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Perf", "DLQ (${state.deadLetters.count { it.status == "OPEN" }})", "Canary", "SLO")

    var editingDlq by remember { mutableStateOf<DeadLetterEntity?>(null) }
    var tuningPlugin by remember { mutableStateOf<PluginEntity?>(null) }
    var chaosPlugin by remember { mutableStateOf<PluginEntity?>(null) }
    var showAddCanary by remember { mutableStateOf(false) }
    var showAddSlo by remember { mutableStateOf(false) }
    var showAddTrigger by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Performance & Resilience Lab") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("perf_lab_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("perf_tab_$idx"),
                    )
                }
            }

            when (selectedTab) {
                0 -> PerfAndChaosTab(
                    state = state,
                    onToggleResponseCache = onToggleResponseCache,
                    onToggleForegroundGateway = onToggleForegroundGateway,
                    onClearCache = onClearCache,
                    onCompactLogs = onCompactLogs,
                    onRunBenchmark = onRunBenchmark,
                    onTunePlugin = { tuningPlugin = it },
                    onConfigureChaos = { chaosPlugin = it },
                )
                1 -> DlqTab(
                    items = state.deadLetters,
                    onReplayClick = { editingDlq = it },
                    onResolve = onResolveDeadLetter,
                    onClearAll = onClearDeadLetters,
                )
                2 -> CanaryTab(
                    configs = state.canaryConfigs,
                    plugins = state.plugins,
                    onAddClick = { showAddCanary = true },
                    onToggle = onToggleCanary,
                    onWeightChange = onUpdateCanaryWeight,
                    onDelete = onDeleteCanary,
                )
                3 -> SloAndTriggersTab(
                    slos = state.sloRules,
                    triggers = state.scheduledTriggers,
                    onAddSlo = { showAddSlo = true },
                    onEvaluateSlos = onEvaluateSlos,
                    onToggleSlo = onToggleSlo,
                    onDeleteSlo = onDeleteSlo,
                    onAddTrigger = { showAddTrigger = true },
                    onToggleTrigger = onToggleTrigger,
                    onDeleteTrigger = onDeleteTrigger,
                    onFireTriggerNow = onFireTriggerNow,
                )
            }
        }
    }

    editingDlq?.let { item ->
        var argsText by remember(item.id) { mutableStateOf(item.argumentsJson) }
        AlertDialog(
            onDismissRequest = { editingDlq = null },
            title = { Text("Replay Dead-Letter") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${item.pluginId}.${item.toolName} (${item.errorMessage})", style = MaterialTheme.typography.bodySmall, color = hub.error)
                    OutlinedTextField(
                        value = argsText,
                        onValueChange = { argsText = it },
                        label = { Text("Arguments JSON") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onReplayDeadLetter(item, argsText)
                    editingDlq = null
                }) { Text("Replay Now") }
            },
            dismissButton = {
                TextButton(onClick = { editingDlq = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    tuningPlugin?.let { plugin ->
        var maxConc by remember(plugin.id) { mutableStateOf(plugin.maxConcurrency.toString()) }
        var ttlSec by remember(plugin.id) { mutableStateOf(plugin.cacheTtlSeconds.toString()) }
        AlertDialog(
            onDismissRequest = { tuningPlugin = null },
            title = { Text("Tune ${plugin.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = maxConc,
                        onValueChange = { maxConc = it.filter(Char::isDigit).take(2) },
                        label = { Text("Max Concurrency Bulkhead (1-32)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ttlSec,
                        onValueChange = { ttlSec = it.filter(Char::isDigit).take(4) },
                        label = { Text("Response Cache TTL Seconds (0 = off)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdatePluginPerf(plugin.id, maxConc.toIntOrNull() ?: 8, ttlSec.toIntOrNull() ?: 0)
                    tuningPlugin = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { tuningPlugin = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    chaosPlugin?.let { plugin ->
        val active = plugin.id in state.activeChaosPluginIds
        var enabled by remember(plugin.id) { mutableStateOf(active) }
        var latency by remember(plugin.id) { mutableStateOf("400") }
        var failPct by remember(plugin.id) { mutableStateOf("50") }
        var force503 by remember(plugin.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { chaosPlugin = null },
            title = { Text("Chaos Injection: ${plugin.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Enable fault injection")
                        Switch(checked = enabled, onCheckedChange = { enabled = it })
                    }
                    OutlinedTextField(
                        value = latency,
                        onValueChange = { latency = it.filter(Char::isDigit).take(4) },
                        label = { Text("Added Latency (ms)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = failPct,
                        onValueChange = { failPct = it.filter(Char::isDigit).take(3) },
                        label = { Text("Random Failure Rate (%)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Force HTTP 503 always")
                        Switch(checked = force503, onCheckedChange = { force503 = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSetChaosRule(
                        plugin.id,
                        ChaosRule(
                            enabled = enabled,
                            addedLatencyMs = latency.toLongOrNull() ?: 0L,
                            failureRatePct = (failPct.toIntOrNull() ?: 0).coerceIn(0, 100),
                            forceStatus503 = force503,
                        ),
                    )
                    chaosPlugin = null
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { chaosPlugin = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (showAddCanary) {
        var name by remember { mutableStateOf("") }
        var primaryId by remember { mutableStateOf(state.plugins.firstOrNull()?.id.orEmpty()) }
        var canaryId by remember { mutableStateOf(state.plugins.getOrNull(1)?.id ?: primaryId) }
        var toolName by remember { mutableStateOf("*") }
        var weight by remember { mutableStateOf("20") }
        var maxErr by remember { mutableStateOf("10") }
        var autoRollback by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showAddCanary = false },
            title = { Text("New Weighted Canary Split") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Canary Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = primaryId, onValueChange = { primaryId = it }, label = { Text("Primary Plugin ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = canaryId, onValueChange = { canaryId = it }, label = { Text("Canary Plugin ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = toolName, onValueChange = { toolName = it }, label = { Text("Tool Name (* for all)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = weight, onValueChange = { weight = it.filter(Char::isDigit).take(3) }, label = { Text("Weight %") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = maxErr, onValueChange = { maxErr = it.filter(Char::isDigit).take(3) }, label = { Text("Max Err %") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Auto-rollback on breach")
                        Switch(checked = autoRollback, onCheckedChange = { autoRollback = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveCanary(name, primaryId, canaryId, toolName, weight.toIntOrNull() ?: 20, maxErr.toIntOrNull() ?: 10, autoRollback)
                    showAddCanary = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showAddCanary = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (showAddSlo) {
        var name by remember { mutableStateOf("") }
        var pluginId by remember { mutableStateOf("*") }
        var maxErr by remember { mutableStateOf("5") }
        var maxP95 by remember { mutableStateOf("800") }
        AlertDialog(
            onDismissRequest = { showAddSlo = false },
            title = { Text("New SLO Alert Rule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("SLO Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pluginId, onValueChange = { pluginId = it }, label = { Text("Plugin ID (* for all)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = maxErr, onValueChange = { maxErr = it.filter(Char::isDigit).take(3) }, label = { Text("Max Err %") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = maxP95, onValueChange = { maxP95 = it.filter(Char::isDigit).take(5) }, label = { Text("Max p95 ms") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveSlo(name, pluginId, maxErr.toIntOrNull() ?: 5, maxP95.toLongOrNull() ?: 800L)
                    showAddSlo = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddSlo = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (showAddTrigger) {
        var selectedRuleIdx by remember { mutableIntStateOf(0) }
        var intervalText by remember { mutableStateOf("30") }
        var payloadText by remember { mutableStateOf("") }
        val rules = state.routes
        AlertDialog(
            onDismissRequest = { showAddTrigger = false },
            title = { Text("New Scheduled Route Trigger") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (rules.isEmpty()) {
                        Text("Create a routing rule first.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("Select Route:", style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rules.forEachIndexed { idx, r ->
                                FilterChip(
                                    selected = selectedRuleIdx == idx,
                                    onClick = { selectedRuleIdx = idx },
                                    label = { Text(r.name, maxLines = 1) },
                                )
                            }
                        }
                        OutlinedTextField(value = intervalText, onValueChange = { intervalText = it.filter(Char::isDigit).take(4) }, label = { Text("Interval Minutes (min 15)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = payloadText, onValueChange = { payloadText = it }, label = { Text("Input Payload (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = rules.isNotEmpty(),
                    onClick = {
                        val r = rules[selectedRuleIdx.coerceIn(0, rules.lastIndex)]
                        onSaveTrigger(r.id, r.name, intervalText.toIntOrNull() ?: 30, payloadText)
                        showAddTrigger = false
                    },
                ) { Text("Schedule") }
            },
            dismissButton = { TextButton(onClick = { showAddTrigger = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun PerfAndChaosTab(
    state: HubUiState,
    onToggleResponseCache: (Boolean) -> Unit,
    onToggleForegroundGateway: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onCompactLogs: (Int) -> Unit,
    onRunBenchmark: (String, String, String, Int, Int) -> Unit,
    onTunePlugin: (PluginEntity) -> Unit,
    onConfigureChaos: (PluginEntity) -> Unit,
) {
    val hub = LocalHubColors.current
    val tel = state.perfTelemetry
    val toolOptions = remember(state.capabilities) {
        state.capabilities.map { "${it.pluginId}.${it.name}" to it }.ifEmpty { emptyList() }
    }
    var selectedToolIdx by remember { mutableIntStateOf(0) }
    var reqCountText by remember { mutableStateOf("25") }
    var concText by remember { mutableStateOf("6") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Live Engine Telemetry KPIs
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Engine Telemetry", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PerfStatTile("Cache Hit", "${tel.hitRatePercent}%", hub.live, Modifier.weight(1f))
                        PerfStatTile("Coalesced", "${tel.coalescedRequests}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        PerfStatTile("Warm WS", "${tel.warmWebSockets}", hub.bridge, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PerfStatTile("Sheds", "${tel.bulkheadRejections}", if (tel.bulkheadRejections > 0) hub.warn else MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
                        PerfStatTile("Dedups", "${tel.idempotencyDedups}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        PerfStatTile("Chaos", "${tel.chaosFaultsInjected}", if (tel.chaosFaultsInjected > 0) hub.error else MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
                    }
                }
            }
        }

        // 2. Runtime Performance Switches & Maintenance
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Runtime Optimization", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Always-on Foreground Gateway", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Keep loopback server alive via dataSync notification.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = state.settings.foregroundGatewayEnabled, onCheckedChange = onToggleForegroundGateway)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("TTL LRU Cache & Single-Flight", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("${tel.cachedEntries} cached entries · ${tel.cacheHits} hits / ${tel.cacheMisses} misses", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = state.settings.responseCacheEnabled, onCheckedChange = onToggleResponseCache)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onClearCache, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Flush Cache")
                        }
                        OutlinedButton(onClick = { onCompactLogs(state.settings.logRetentionLimit.coerceAtMost(200)) }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Compact Logs")
                        }
                    }
                }
            }
        }

        // 3. Benchmark Load Runner
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Benchmark Load Runner", style = MaterialTheme.typography.titleMedium)
                    }
                    if (toolOptions.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            toolOptions.take(10).forEachIndexed { idx, (label, _) ->
                                FilterChip(
                                    selected = selectedToolIdx == idx,
                                    onClick = { selectedToolIdx = idx },
                                    label = { Text(label, maxLines = 1) },
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = reqCountText,
                            onValueChange = { reqCountText = it.filter(Char::isDigit).take(3) },
                            label = { Text("Requests (5-100)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = concText,
                            onValueChange = { concText = it.filter(Char::isDigit).take(2) },
                            label = { Text("Concurrency (1-16)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Button(
                        enabled = !state.isBenchmarking,
                        onClick = {
                            val chosen = toolOptions.getOrNull(selectedToolIdx)?.second
                            val pid = chosen?.pluginId ?: "hub_core"
                            val tname = chosen?.name ?: "echo"
                            val args = if (tname == "echo") """{"message":"bench"}""" else "{}"
                            onRunBenchmark(pid, tname, args, reqCountText.toIntOrNull() ?: 25, concText.toIntOrNull() ?: 6)
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("run_benchmark_button"),
                    ) {
                        if (state.isBenchmarking) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("Running Load Test…")
                        } else {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Run Benchmark")
                        }
                    }

                    state.benchmarkReport?.let { rep ->
                        BenchmarkReportCard(rep)
                    }
                }
            }
        }

        // 4. 1-Minute Rollup Summary
        if (state.metricRollups.isNotEmpty()) {
            item {
                val totalCalls = state.metricRollups.sumOf { it.callCount }
                val totalErrs = state.metricRollups.sumOf { it.errorCount }
                val totalBytes = state.metricRollups.sumOf { it.bytesTransferred }
                val avgLat = if (totalCalls > 0) state.metricRollups.sumOf { it.totalLatencyMs } / totalCalls else 0L
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("24h Bucketed Rollups (${state.metricRollups.size} buckets)", style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PerfStatTile("Calls", "$totalCalls", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                            PerfStatTile("Errors", "$totalErrs", if (totalErrs > 0) hub.error else hub.live, Modifier.weight(1f))
                            PerfStatTile("Avg ms", "${avgLat}ms", hub.bridge, Modifier.weight(1f))
                            PerfStatTile("KB", "${totalBytes / 1024}", hub.live, Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 5. Per-Plugin Bulkhead, Cache TTL & Chaos Controls
        item {
            Text("Per-Plugin Tuning & Chaos Injection", style = MaterialTheme.typography.titleMedium)
        }
        items(state.plugins, key = { it.id }) { plugin ->
            val chaosOn = plugin.id in state.activeChaosPluginIds
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (chaosOn) hub.error else hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(plugin.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (chaosOn) StatusPill("CHAOS", hub.error, hub.error.copy(alpha = 0.16f))
                        }
                        Text(
                            "Bulkhead: ${plugin.maxConcurrency} · Cache TTL: ${plugin.cacheTtlSeconds}s",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onTunePlugin(plugin) }) {
                        Icon(Icons.Rounded.Tune, contentDescription = "Tune ${plugin.name}")
                    }
                    IconButton(onClick = { onConfigureChaos(plugin) }) {
                        Icon(Icons.Rounded.Bolt, contentDescription = "Chaos ${plugin.name}", tint = if (chaosOn) hub.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun BenchmarkReportCard(report: BenchmarkReport) {
    val hub = LocalHubColors.current
    val maxBucket = (report.histogramBuckets.maxOrNull() ?: 1).coerceAtLeast(1)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(report.toolRef, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text("${"%.1f".format(report.rps)} RPS", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelMedium, color = hub.live)
            }
            Text(
                "p50 ${report.p50Ms}ms · p95 ${report.p95Ms}ms · p99 ${report.p99Ms}ms · err ${report.errorCount}/${report.totalRequests} · ΔHeap ${"%.1f".format(report.heapDeltaMb)}MB",
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().height(54.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                report.histogramBuckets.forEach { count ->
                    val frac = (count.toFloat() / maxBucket.toFloat()).coerceIn(0.08f, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((48 * frac).dp)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun PerfStatTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = accent, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun DlqTab(
    items: List<DeadLetterEntity>,
    onReplayClick: (DeadLetterEntity) -> Unit,
    onResolve: (Long) -> Unit,
    onClearAll: () -> Unit,
) {
    val hub = LocalHubColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${items.size} dead-letter item(s)", style = MaterialTheme.typography.titleMedium)
                if (items.isNotEmpty()) {
                    OutlinedButton(onClick = onClearAll, modifier = Modifier.height(48.dp)) {
                        Text("Purge All")
                    }
                }
            }
        }
        if (items.isEmpty()) {
            item {
                Text(
                    "No failed route steps queued. Permanent step failures automatically land here for inspection and safe replay.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(items, key = { it.id }) { item ->
            val pillColor = when (item.status) {
                "OPEN" -> hub.error
                "REPLAYED" -> hub.live
                else -> MaterialTheme.colorScheme.primary
            }
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.ruleName} → ${item.stepLabel}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        StatusPill(item.status, pillColor, pillColor.copy(alpha = 0.16f))
                    }
                    Text("${item.pluginId}.${item.toolName} · ${item.attempts} attempts · ${formatRelativeTime(item.createdAtMs)}", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(item.errorMessage, style = MaterialTheme.typography.bodySmall, color = hub.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onReplayClick(item) }, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit & Replay")
                        }
                        if (item.status == "OPEN") {
                            OutlinedButton(onClick = { onResolve(item.id) }, modifier = Modifier.height(48.dp)) {
                                Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Resolve")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CanaryTab(
    configs: List<CanaryConfigEntity>,
    plugins: List<PluginEntity>,
    onAddClick: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onWeightChange: (String, Int) -> Unit,
    onDelete: (String) -> Unit,
) {
    val hub = LocalHubColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Canary Traffic Splits", style = MaterialTheme.typography.titleMedium)
                    Text("${plugins.size} plugins available · Auto-rollback active", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = onAddClick, modifier = Modifier.height(48.dp).testTag("add_canary_button")) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Split")
                }
            }
        }
        items(configs, key = { it.id }) { cfg ->
            val errRate = if (cfg.canaryCalls > 0) (cfg.canaryErrors * 100) / cfg.canaryCalls else 0
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (cfg.rolledBack) hub.error else hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(cfg.name, style = MaterialTheme.typography.titleSmall)
                                if (cfg.rolledBack) StatusPill("ROLLED BACK", hub.error, hub.error.copy(alpha = 0.16f))
                            }
                            Text("${cfg.primaryPluginId} → ${cfg.canaryPluginId} (${cfg.toolName})", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = cfg.enabled, onCheckedChange = { onToggle(cfg.id, it) })
                    }
                    Text("Canary Weight: ${cfg.canaryWeightPct}% · Calls: ${cfg.primaryCalls} primary / ${cfg.canaryCalls} canary ($errRate% err, max ${cfg.maxErrorRatePct}%)", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = cfg.canaryWeightPct.toFloat(),
                        onValueChange = { onWeightChange(cfg.id, it.roundToInt()) },
                        valueRange = 0f..100f,
                        enabled = !cfg.rolledBack,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton(onClick = { onDelete(cfg.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete ${cfg.name}", tint = hub.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SloAndTriggersTab(
    slos: List<SloRuleEntity>,
    triggers: List<ScheduledTriggerEntity>,
    onAddSlo: () -> Unit,
    onEvaluateSlos: () -> Unit,
    onToggleSlo: (String, Boolean) -> Unit,
    onDeleteSlo: (String) -> Unit,
    onAddTrigger: () -> Unit,
    onToggleTrigger: (String, Boolean) -> Unit,
    onDeleteTrigger: (String) -> Unit,
    onFireTriggerNow: (ScheduledTriggerEntity) -> Unit,
) {
    val hub = LocalHubColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("SLO Alert Rules", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = onEvaluateSlos, modifier = Modifier.height(48.dp)) { Text("Check") }
                    Button(onClick = onAddSlo, modifier = Modifier.height(48.dp).testTag("add_slo_button")) { Text("Add SLO") }
                }
            }
        }
        items(slos, key = { it.id }) { slo ->
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (slo.breached) hub.error else hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (slo.breached) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = hub.error)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(slo.name, style = MaterialTheme.typography.titleSmall)
                        Text("Plugin: ${slo.pluginId} · MaxErr ${slo.maxErrorRatePct}% · MaxP95 ${slo.maxP95Ms}ms", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (slo.lastBreachDetail.isNotBlank()) {
                            Text(slo.lastBreachDetail, style = MaterialTheme.typography.bodySmall, color = if (slo.breached) hub.error else hub.live)
                        }
                    }
                    Switch(checked = slo.enabled, onCheckedChange = { onToggleSlo(slo.id, it) })
                    IconButton(onClick = { onDeleteSlo(slo.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete ${slo.name}", tint = hub.error)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Scheduled Triggers", style = MaterialTheme.typography.titleMedium)
                }
                Button(onClick = onAddTrigger, modifier = Modifier.height(48.dp).testTag("add_trigger_button")) { Text("Schedule") }
            }
        }
        items(triggers, key = { it.id }) { trig ->
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(trig.ruleName, style = MaterialTheme.typography.titleSmall)
                        Text("Every ${trig.intervalMinutes}m · ${trig.fireCount} runs", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onFireTriggerNow(trig) }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Run ${trig.ruleName}", tint = hub.live)
                    }
                    Switch(checked = trig.enabled, onCheckedChange = { onToggleTrigger(trig.id, it) })
                    IconButton(onClick = { onDeleteTrigger(trig.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete trigger", tint = hub.error)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
