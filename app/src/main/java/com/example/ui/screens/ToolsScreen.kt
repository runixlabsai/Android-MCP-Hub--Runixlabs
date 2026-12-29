package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CapabilityEntity
import com.example.data.local.SharedKvEntity
import com.example.data.model.CapabilityKind
import com.example.protocol.McpCallResult
import com.example.ui.HubUiState
import com.example.ui.components.CodeBlockView
import com.example.ui.components.StatusPill
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.prettyJson
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors
import org.json.JSONObject

private data class SchemaField(
    val name: String,
    val type: String,
    val description: String,
)

private fun parseSchemaFields(schemaJson: String): List<SchemaField> = runCatching {
    val obj = JSONObject(schemaJson.ifBlank { "{}" })
    val props = obj.optJSONObject("properties") ?: return emptyList()
    buildList {
        props.keys().forEach { key ->
            val p = props.optJSONObject(key)
            add(
                SchemaField(
                    name = key,
                    type = p?.optString("type", "string") ?: "string",
                    description = p?.optString("description", "") ?: "",
                ),
            )
        }
    }
}.getOrDefault(emptyList())

@Composable
fun ToolsScreen(
    state: HubUiState,
    initialToolToRun: CapabilityEntity?,
    onConsumedInitialTool: () -> Unit,
    onExecuteTool: (pluginId: String, toolName: String, argsJson: String) -> Unit,
    onClearToolResult: () -> Unit,
    onUpsertKv: (String, String, String) -> Unit,
    onDeleteKv: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onShareText: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hub = LocalHubColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var kindFilter by remember { mutableStateOf("ALL") }
    var runnerTarget by remember { mutableStateOf<CapabilityEntity?>(null) }
    var showKvDialog by remember { mutableStateOf(false) }
    var editKvItem by remember { mutableStateOf<SharedKvEntity?>(null) }

    LaunchedEffect(initialToolToRun) {
        if (initialToolToRun != null) {
            selectedTab = 0
            runnerTarget = initialToolToRun
            onClearToolResult()
            onConsumedInitialTool()
        }
    }

    val pluginNameMap = remember(state.plugins) { state.plugins.associate { it.id to it.name } }
    val filteredCaps = remember(state.capabilities, searchQuery, kindFilter) {
        state.capabilities.filter { cap ->
            val matchKind = kindFilter == "ALL" || cap.kind == kindFilter
            val q = searchQuery.trim().lowercase()
            val matchQuery = q.isEmpty() || cap.name.lowercase().contains(q) ||
                cap.pluginId.lowercase().contains(q) || cap.description.lowercase().contains(q)
            matchKind && matchQuery
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Capabilities (${state.capabilities.size})") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Shared KV (${state.kvEntries.size})") })
        }

        if (selectedTab == 0) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search tools, resources, prompts…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.cd_search)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("ALL" to "All", "TOOL" to "Tools", "RESOURCE" to "Resources", "PROMPT" to "Prompts", "EVENT" to "Events").forEach { (key, label) ->
                        FilterChip(selected = kindFilter == key, onClick = { kindFilter = key }, label = { Text(label) })
                    }
                }
            }

            if (filteredCaps.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                        Text(stringResource(R.string.empty_tools_title), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.empty_tools_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filteredCaps, key = { it.id }) { cap ->
                        val isTool = cap.kind == CapabilityKind.TOOL.name
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, hub.border),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            onClick = {
                                if (isTool) {
                                    onClearToolResult()
                                    runnerTarget = cap
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("cap_card_${cap.pluginId}_${cap.name}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusPill(
                                            label = cap.kind,
                                            color = if (isTool) MaterialTheme.colorScheme.primary else hub.bridge,
                                            containerColor = if (isTool) MaterialTheme.colorScheme.primaryContainer else hub.bridgeContainer,
                                            showDot = false,
                                        )
                                        Text(
                                            text = "${cap.pluginId}.${cap.name}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (cap.description.isNotBlank()) {
                                        Text(cap.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(
                                        text = "${pluginNameMap[cap.pluginId] ?: cap.pluginId}  ·  ${cap.invocationCount} calls",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (isTool) {
                                    IconButton(
                                        onClick = {
                                            onClearToolResult()
                                            runnerTarget = cap
                                        },
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_execute), tint = hub.live)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Shared KV Blackboard Tab
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Cross-app context blackboard", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        onClick = {
                            editKvItem = null
                            showKvDialog = true
                        },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Entry")
                    }
                }

                if (state.kvEntries.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                            Text(stringResource(R.string.empty_kv_title), style = MaterialTheme.typography.titleLarge)
                            Text(stringResource(R.string.empty_kv_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(state.kvEntries, key = { it.key }) { entry ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, hub.border),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                onClick = {
                                    editKvItem = entry
                                    showKvDialog = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = entry.key,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = entry.value,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "by ${entry.updatedBy}  ·  ${formatRelativeTime(entry.updatedAtMs)}  ·  use {{kv.${entry.key}}}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { onDeleteKv(entry.key) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_delete_item), tint = hub.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val activeTarget = runnerTarget
    if (activeTarget != null) {
        ToolRunnerSheet(
            cap = activeTarget,
            result = state.activeToolResult,
            isRunning = state.activeToolRunning,
            onDismiss = { runnerTarget = null },
            onExecute = { argsJson -> onExecuteTool(activeTarget.pluginId, activeTarget.name, argsJson) },
            onCopyText = onCopyText,
            onShareText = onShareText,
        )
    }

    if (showKvDialog) {
        KvEditorDialog(
            existing = editKvItem,
            onDismiss = { showKvDialog = false },
            onSave = { k, v, ct ->
                onUpsertKv(k, v, ct)
                showKvDialog = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolRunnerSheet(
    cap: CapabilityEntity,
    result: McpCallResult?,
    isRunning: Boolean,
    onDismiss: () -> Unit,
    onExecute: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onShareText: (String, String) -> Unit,
) {
    val hub = LocalHubColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fields = remember(cap.inputSchemaJson) { parseSchemaFields(cap.inputSchemaJson) }
    var rawMode by remember { mutableStateOf(fields.isEmpty()) }
    var rawJson by remember(cap.id) { mutableStateOf("{}") }
    val fieldValues = remember(cap.id) { mutableStateMapOf<String, String>() }
    val boolValues = remember(cap.id) { mutableStateMapOf<String, Boolean>() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("${cap.pluginId}.${cap.name}", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.titleLarge)
            if (cap.description.isNotBlank()) {
                Text(cap.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (fields.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Input Parameters", style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { rawMode = !rawMode }) {
                        Text(if (rawMode) "Use Form" else "Raw JSON")
                    }
                }
            }

            if (rawMode || fields.isEmpty()) {
                OutlinedTextField(
                    value = rawJson,
                    onValueChange = { rawJson = it },
                    label = { Text("Arguments JSON") },
                    minLines = 3,
                    maxLines = 8,
                    textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                fields.forEach { field ->
                    if (field.type == "boolean") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(field.name, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelMedium)
                                if (field.description.isNotBlank()) {
                                    Text(field.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Switch(
                                checked = boolValues[field.name] ?: false,
                                onCheckedChange = { boolValues[field.name] = it },
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = fieldValues[field.name].orEmpty(),
                            onValueChange = { fieldValues[field.name] = it },
                            label = { Text("${field.name} (${field.type})") },
                            supportingText = if (field.description.isNotBlank()) {
                                { Text(field.description) }
                            } else null,
                            singleLine = field.name != "body" && field.name != "value" && field.name != "payload" && field.name != "text",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val argsStr = if (rawMode || fields.isEmpty()) {
                        rawJson.ifBlank { "{}" }
                    } else {
                        JSONObject().apply {
                            fields.forEach { f ->
                                when (f.type) {
                                    "boolean" -> put(f.name, boolValues[f.name] ?: false)
                                    "number", "integer" -> {
                                        val v = fieldValues[f.name]?.toDoubleOrNull()
                                        if (v != null) put(f.name, v)
                                    }
                                    else -> {
                                        val v = fieldValues[f.name].orEmpty()
                                        if (v.isNotEmpty()) put(f.name, v)
                                    }
                                }
                            }
                        }.toString()
                    }
                    onExecute(argsStr)
                },
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("execute_tool_button"),
            ) {
                if (isRunning) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_execute))
            }

            if (result != null) {
                Surface(
                    color = if (result.success) hub.liveContainer else hub.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (result.success) "SUCCESS · HTTP ${result.statusCode}" else "ERROR · HTTP ${result.statusCode}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (result.success) hub.live else hub.error,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${result.durationMs}ms",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                val pretty = prettyJson(result.responseJson)
                CodeBlockView(
                    title = "RESPONSE PAYLOAD",
                    code = pretty,
                    onCopy = { onCopyText(pretty, "Tool output JSON") },
                )
                OutlinedButton(
                    onClick = { onShareText(pretty, "${cap.pluginId}.${cap.name} output") },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.cd_share_output), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share via Android Intent")
                }
            }
        }
    }
}

@Composable
private fun KvEditorDialog(
    existing: SharedKvEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var key by remember { mutableStateOf(existing?.key.orEmpty()) }
    var value by remember { mutableStateOf(existing?.value.orEmpty()) }
    var contentType by remember { mutableStateOf(existing?.contentType ?: "text/plain") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Shared Context Key" else "Edit Shared Context Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("Key *") },
                    enabled = existing == null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Value") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = contentType,
                    onValueChange = { contentType = it },
                    label = { Text("Content-Type") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(key, value, contentType) }, enabled = key.isNotBlank()) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
