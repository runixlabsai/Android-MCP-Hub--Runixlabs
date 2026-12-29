package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.CapabilityEntity
import com.example.data.local.RoutingRuleEntity
import com.example.data.model.CapabilityKind
import com.example.data.model.RouteExecutionReport
import com.example.data.model.RouteStep
import com.example.data.model.RouteTriggerType
import com.example.ui.HubUiState
import com.example.ui.components.CodeBlockView
import com.example.ui.components.StatusPill
import com.example.ui.components.VisualFlowCanvas
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.prettyJson
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors

@Composable
fun BridgesScreen(
    state: HubUiState,
    showEditorSheet: Boolean,
    editingRule: RoutingRuleEntity?,
    onOpenEditor: (RoutingRuleEntity?) -> Unit,
    onDismissEditor: () -> Unit,
    onSaveRule: (String?, String, String, RouteTriggerType, String, String, List<RouteStep>) -> Unit,
    onToggleRule: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit,
    onRunRule: (String, String) -> Unit,
    onClearReport: () -> Unit,
    onCopyText: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hub = LocalHubColors.current
    var runInputDialogRule by remember { mutableStateOf<RoutingRuleEntity?>(null) }
    var inspectedStep by remember { mutableStateOf<Pair<RouteStep, CapabilityEntity?>?>(null) }
    val driftedToolSet = remember(state.capabilities) {
        state.capabilities.filter { it.hasBreakingChange }.map { "${it.pluginId}.${it.name}" }.toSet()
    }

    if (state.routes.isEmpty()) {
        val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_empty_bridge) else null
        Box(modifier = modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    model = R.drawable.img_empty_bridge,
                    contentDescription = stringResource(R.string.cd_empty_bridges),
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth(0.75f).aspectRatio(4f / 3f).clip(RoundedCornerShape(18.dp)),
                )
                Text(stringResource(R.string.empty_bridges_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.empty_bridges_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { onOpenEditor(null) }, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_new_bridge))
                }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.routes, key = { it.id }) { rule ->
                RoutingRuleCard(
                    rule = rule,
                    driftedTools = driftedToolSet,
                    isRunning = state.activeRouteRunning,
                    onToggle = { onToggleRule(rule.id, it) },
                    onRun = {
                        if (rule.stepsJson.contains("{{input.text}}")) {
                            runInputDialogRule = rule
                        } else {
                            onRunRule(rule.id, "")
                        }
                    },
                    onInspectStep = { step ->
                        val cap = state.capabilities.find { it.pluginId == step.targetPluginId && it.name == step.targetToolName }
                        inspectedStep = step to cap
                    },
                    onEdit = { onOpenEditor(rule) },
                    onDelete = { onDeleteRule(rule.id) },
                )
            }
        }
    }

    if (showEditorSheet) {
        RoutingRuleEditorSheet(
            existing = editingRule,
            availableTools = state.capabilities.filter { it.kind == CapabilityKind.TOOL.name },
            onDismiss = onDismissEditor,
            onSave = { id, name, desc, trigger, key, sourcePluginId, steps ->
                onSaveRule(id, name, desc, trigger, key, sourcePluginId, steps)
                onDismissEditor()
            },
        )
    }

    val pendingRunRule = runInputDialogRule
    if (pendingRunRule != null) {
        var inputText by remember(pendingRunRule.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { runInputDialogRule = null },
            title = { Text("Run '${pendingRunRule.name}'") },
            text = {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("Input Payload ({{input.text}})") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRunRule(pendingRunRule.id, inputText)
                    runInputDialogRule = null
                }) { Text("Run Route") }
            },
            dismissButton = {
                TextButton(onClick = { runInputDialogRule = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    val report = state.activeRouteReport
    if (report != null) {
        RouteExecutionReportDialog(
            report = report,
            onDismiss = onClearReport,
            onCopyText = onCopyText,
        )
    }

    val nodePair = inspectedStep
    if (nodePair != null) {
        val (step, cap) = nodePair
        AlertDialog(
            onDismissRequest = { inspectedStep = null },
            title = { Text("Step Inspector: ${step.targetToolName}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "${step.targetPluginId}.${step.targetToolName}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (cap?.hasBreakingChange == true) {
                        StatusPill("SCHEMA DRIFT", hub.warn, hub.warnContainer)
                        Text(cap.breakingChangeSummary, style = MaterialTheme.typography.bodySmall, color = hub.warn)
                    }
                    if (step.conditionContains.isNotBlank()) {
                        Text("Branch Condition: contains '${step.conditionContains}'", style = MaterialTheme.typography.bodySmall)
                    }
                    if (step.parallelGroup > 0 || step.maxRetries > 0) {
                        Text("Fan-out group: ${step.parallelGroup} · Max retries: ${step.maxRetries}", style = MaterialTheme.typography.bodySmall)
                    }
                    CodeBlockView(
                        title = "ARGUMENTS TEMPLATE",
                        code = prettyJson(step.argumentsTemplateJson),
                        onCopy = { onCopyText(prettyJson(step.argumentsTemplateJson), "Step args") },
                    )
                    if (cap != null) {
                        CodeBlockView(
                            title = "SCHEMA (${cap.schemaHash.ifBlank { "v1" }})",
                            code = prettyJson(cap.inputSchemaJson),
                            onCopy = { onCopyText(prettyJson(cap.inputSchemaJson), "Schema JSON") },
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { inspectedStep = null }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
}

@Composable
private fun RoutingRuleCard(
    rule: RoutingRuleEntity,
    driftedTools: Set<String>,
    isRunning: Boolean,
    onToggle: (Boolean) -> Unit,
    onRun: () -> Unit,
    onInspectStep: (RouteStep) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val hub = LocalHubColors.current
    val steps = remember(rule.stepsJson) { RouteStep.listFromJson(rule.stepsJson) }
    val trigger = runCatching { RouteTriggerType.valueOf(rule.triggerType) }.getOrDefault(RouteTriggerType.MANUAL)
    var showFlowCanvas by remember(rule.id) { mutableStateOf(false) }
    val hasDrift = remember(steps, driftedTools) {
        steps.any { driftedTools.contains("${it.targetPluginId}.${it.targetToolName}") }
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, if (hasDrift) hub.warn else hub.border),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().testTag("route_card_${rule.id}"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(rule.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (rule.description.isNotBlank()) {
                        Text(rule.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Switch(checked = rule.enabled, onCheckedChange = onToggle)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = !showFlowCanvas, onClick = { showFlowCanvas = false }, label = { Text("List") })
                FilterChip(selected = showFlowCanvas, onClick = { showFlowCanvas = true }, label = { Text("Flow Graph") })
                if (hasDrift) {
                    StatusPill("DRIFT", hub.warn, hub.warnContainer)
                }
            }

            if (showFlowCanvas) {
                VisualFlowCanvas(
                    triggerLabel = trigger.badge,
                    steps = steps,
                    driftedTools = driftedTools,
                    onNodeTap = onInspectStep,
                )
            } else {
                // Visual flow diagram chips
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusPill(trigger.badge, hub.bridge, hub.bridgeContainer, showDot = false)
                    steps.forEach { step ->
                        val ref = "${step.targetPluginId}.${step.targetToolName}"
                        val drifted = driftedTools.contains(ref)
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                        Surface(
                            color = if (drifted) hub.warnContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(8.dp),
                            onClick = { onInspectStep(step) },
                        ) {
                            Text(
                                text = ref,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (drifted) hub.warn else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${rule.runCount} runs  ·  Last: ${rule.lastRunStatus} (${formatRelativeTime(rule.lastRunMs)})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit route", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_delete_item), tint = hub.error, modifier = Modifier.size(18.dp))
                    }
                    Button(
                        onClick = onRun,
                        enabled = !isRunning && rule.enabled,
                        modifier = Modifier.height(48.dp),
                    ) {
                        if (isRunning) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.cd_run_bridge), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Run")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RoutingRuleEditorSheet(
    existing: RoutingRuleEntity?,
    availableTools: List<CapabilityEntity>,
    onDismiss: () -> Unit,
    onSave: (String?, String, String, RouteTriggerType, String, String, List<RouteStep>) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var desc by remember { mutableStateOf(existing?.description.orEmpty()) }
    var trigger by remember {
        mutableStateOf(
            runCatching { RouteTriggerType.valueOf(existing?.triggerType ?: "MANUAL") }.getOrDefault(RouteTriggerType.MANUAL),
        )
    }
    var triggerKey by remember { mutableStateOf(existing?.triggerKey.orEmpty()) }
    val steps = remember {
        mutableStateListOf<RouteStep>().apply {
            val loaded = existing?.let { RouteStep.listFromJson(it.stepsJson) }.orEmpty()
            if (loaded.isNotEmpty()) addAll(loaded)
            else {
                val firstTool = availableTools.firstOrNull()
                add(
                    RouteStep(
                        id = "s_${System.currentTimeMillis()}",
                        label = "Step 1",
                        targetPluginId = firstTool?.pluginId ?: "hub_core",
                        targetToolName = firstTool?.name ?: "echo",
                        argumentsTemplateJson = """{"message":"{{input.text}}"}""",
                    ),
                )
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (existing == null) "Configure Routing Rule" else "Edit Routing Rule", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Route Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
            Text("Trigger Source", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RouteTriggerType.entries.forEach { t ->
                    FilterChip(selected = trigger == t, onClick = { trigger = t }, label = { Text(t.badge) })
                }
            }
            OutlinedTextField(value = triggerKey, onValueChange = { triggerKey = it }, label = { Text("Trigger Key / Event Name (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            Text("Pipeline Steps (${steps.size})", style = MaterialTheme.typography.titleMedium)
            steps.forEachIndexed { idx, step ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Step ${idx + 1}", style = MaterialTheme.typography.titleSmall)
                            if (steps.size > 1) {
                                IconButton(onClick = { steps.removeAt(idx) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove step", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Text("Select Target Tool", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            availableTools.forEach { tool ->
                                val selected = step.targetPluginId == tool.pluginId && step.targetToolName == tool.name
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        steps[idx] = step.copy(
                                            targetPluginId = tool.pluginId,
                                            targetToolName = tool.name,
                                            label = tool.name,
                                        )
                                    },
                                    label = { Text("${tool.pluginId}.${tool.name}") },
                                )
                            }
                        }
                        OutlinedTextField(
                            value = step.argumentsTemplateJson,
                            onValueChange = { steps[idx] = step.copy(argumentsTemplateJson = it) },
                            label = { Text("Arguments JSON Template") },
                            textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = step.conditionContains,
                            onValueChange = { steps[idx] = step.copy(conditionContains = it) },
                            label = { Text("Condition: run only if prev/input contains (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = step.maxRetries.toString(),
                                onValueChange = { v ->
                                    steps[idx] = step.copy(maxRetries = v.filter(Char::isDigit).toIntOrNull()?.coerceIn(0, 3) ?: 0)
                                },
                                label = { Text("Retries (0-3)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = step.parallelGroup.toString(),
                                onValueChange = { v ->
                                    steps[idx] = step.copy(parallelGroup = v.filter(Char::isDigit).toIntOrNull()?.coerceIn(0, 10) ?: 0)
                                },
                                label = { Text("Fan-Out Grp (0=seq)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("{{input.text}}", "{{prev.result}}").forEach { token ->
                                OutlinedButton(
                                    onClick = { steps[idx] = step.copy(argumentsTemplateJson = step.argumentsTemplateJson + token) },
                                    modifier = Modifier.height(48.dp),
                                ) { Text(token, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    val tool = availableTools.firstOrNull()
                    steps.add(
                        RouteStep(
                            id = "s_${System.nanoTime()}",
                            label = "Step ${steps.size + 1}",
                            targetPluginId = tool?.pluginId ?: "shared_kv",
                            targetToolName = tool?.name ?: "store_kv",
                            argumentsTemplateJson = """{"key":"route_out","value":"{{prev.result}}"}""",
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Add Pipeline Step")
            }

            Button(
                onClick = {
                    onSave(
                        existing?.id,
                        name,
                        desc,
                        trigger,
                        triggerKey,
                        steps.firstOrNull()?.targetPluginId ?: "hub_core",
                        steps.toList(),
                    )
                },
                enabled = name.isNotBlank() && steps.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_route_button"),
            ) {
                Text("Save Routing Rule")
            }
        }
    }
}

@Composable
private fun RouteExecutionReportDialog(
    report: RouteExecutionReport,
    onDismiss: () -> Unit,
    onCopyText: (String, String) -> Unit,
) {
    val hub = LocalHubColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = if (report.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = if (report.success) hub.live else hub.error,
                )
                Text("${report.ruleName} (${report.totalDurationMs}ms)", style = MaterialTheme.typography.titleMedium)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                report.steps.forEachIndexed { idx, s ->
                    val statusTag = when {
                        s.skipped -> "SKIPPED"
                        s.success -> "OK"
                        else -> "FAIL"
                    }
                    Text(
                        text = "${idx + 1}. ${s.toolRef} · $statusTag · ${s.attempts} try · ${s.durationMs}ms",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = when {
                            s.skipped -> hub.warn
                            s.success -> hub.live
                            else -> hub.error
                        },
                        fontWeight = FontWeight.SemiBold,
                    )
                    val out = prettyJson(s.outputJson)
                    CodeBlockView(
                        title = "STEP ${idx + 1} OUTPUT",
                        code = out,
                        onCopy = { onCopyText(out, "Step output") },
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
    )
}
