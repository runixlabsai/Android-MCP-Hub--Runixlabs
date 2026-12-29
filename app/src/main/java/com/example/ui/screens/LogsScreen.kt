package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.TrafficLogEntity
import com.example.ui.HubUiState
import com.example.ui.components.CodeBlockView
import com.example.ui.components.DirectionBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.prettyJson
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors

import androidx.compose.ui.platform.testTag
import com.example.protocol.DiffKind
import com.example.protocol.JsonDiffUtil

@Composable
fun LogsScreen(
    state: HubUiState,
    onClearLogs: () -> Unit,
    onReplayLog: (TrafficLogEntity, String) -> Unit,
    onSearchDb: (String) -> Unit,
    onClearDbSearch: () -> Unit,
    onCopyText: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hub = LocalHubColors.current
    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("ALL") }
    var viewTraces by remember { mutableStateOf(false) }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    var replayTarget by remember { mutableStateOf<TrafficLogEntity?>(null) }
    var diffBaseLog by remember { mutableStateOf<TrafficLogEntity?>(null) }
    var diffCompareLog by remember { mutableStateOf<TrafficLogEntity?>(null) }
    var usingDbSearch by remember { mutableStateOf(false) }

    val filters = listOf("ALL" to "All", "OK" to "OK", "ERR" to "Errors", "INBOUND" to "IN", "OUTBOUND" to "OUT", "ROUTE" to "ROUTE", "INTERNAL" to "HUB")
    val sourceLogs = if (usingDbSearch && searchQuery.isNotBlank()) state.dbSearchResults else state.logs
    val filtered = remember(sourceLogs, searchQuery, filter, usingDbSearch) {
        sourceLogs.filter { log ->
            val matchFilter = when (filter) {
                "OK" -> log.success
                "ERR" -> !log.success
                "INBOUND", "OUTBOUND", "ROUTE", "INTERNAL" -> log.direction == filter
                else -> true
            }
            val q = searchQuery.trim().lowercase()
            val matchQ = usingDbSearch || q.isEmpty() || log.method.lowercase().contains(q) ||
                log.sourceName.lowercase().contains(q) || log.targetName.lowercase().contains(q) ||
                log.requestJson.lowercase().contains(q) || log.responseJson.lowercase().contains(q)
            matchFilter && matchQ
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filter methods, payloads, nodes…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.cd_search)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = {
                                searchQuery = ""
                                usingDbSearch = false
                                onClearDbSearch()
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("logs_search_input"),
                )
                IconButton(onClick = onClearLogs) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = stringResource(R.string.action_clear_logs), tint = hub.error)
                }
            }
            if (diffBaseLog != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Diff baseline: ${diffBaseLog?.method} — pick another frame to compare",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = { diffBaseLog = null }) { Text("Cancel") }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = !viewTraces, onClick = { viewTraces = false }, label = { Text("Frames") })
                FilterChip(selected = viewTraces, onClick = { viewTraces = true }, label = { Text("Traces") })
                if (searchQuery.isNotBlank() && !viewTraces) {
                    FilterChip(
                        selected = usingDbSearch,
                        onClick = {
                            if (usingDbSearch) {
                                usingDbSearch = false
                                onClearDbSearch()
                            } else {
                                usingDbSearch = true
                                onSearchDb(searchQuery)
                            }
                        },
                        label = { Text(if (usingDbSearch) "DB (${state.dbSearchResults.size})" else "Search Full DB") },
                        modifier = Modifier.testTag("logs_db_search_chip"),
                    )
                }
                if (!viewTraces) {
                    filters.forEach { (key, label) ->
                        FilterChip(selected = filter == key, onClick = { filter = key }, label = { Text(label) })
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                    Text(stringResource(R.string.empty_logs_title), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.empty_logs_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else if (viewTraces) {
            val traceGroups = remember(state.logs) {
                state.logs
                    .groupBy { it.traceId.ifBlank { "span-${it.id}" } }
                    .entries
                    .sortedByDescending { e -> e.value.maxOf { it.timestampMs } }
                    .take(40)
            }
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(traceGroups, key = { it.key }) { (traceId, spans) ->
                    TraceWaterfallCard(traceId = traceId, spans = spans.sortedBy { it.timestampMs }, onCopyText = onCopyText)
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { it.id }) { log ->
                    ExpandableTrafficCard(
                        log = log,
                        expanded = expandedId == log.id,
                        isDiffBase = diffBaseLog?.id == log.id,
                        diffSelecting = diffBaseLog != null && diffBaseLog?.id != log.id,
                        onToggle = { expandedId = if (expandedId == log.id) null else log.id },
                        onReplay = { replayTarget = log },
                        onDiffAction = {
                            val base = diffBaseLog
                            when {
                                base == null -> diffBaseLog = log
                                base.id == log.id -> diffBaseLog = null
                                else -> diffCompareLog = log
                            }
                        },
                        onCopyText = onCopyText,
                    )
                }
            }
        }
    }

    val target = replayTarget
    if (target != null) {
        var editedReq by remember(target.id) { mutableStateOf(prettyJson(target.requestJson)) }
        AlertDialog(
            onDismissRequest = { replayTarget = null },
            title = { Text("Edit & Replay Frame") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${target.method} → ${target.targetName}", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(
                        value = editedReq,
                        onValueChange = { editedReq = it },
                        label = { Text("Request Payload JSON") },
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onReplayLog(target, editedReq)
                    replayTarget = null
                }) { Text("Replay Now") }
            },
            dismissButton = {
                TextButton(onClick = { replayTarget = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    val left = diffBaseLog
    val right = diffCompareLog
    if (left != null && right != null) {
        val diffLines = remember(left.id, right.id) {
            JsonDiffUtil.diff(left.responseJson, right.responseJson)
        }
        AlertDialog(
            onDismissRequest = { diffCompareLog = null },
            title = { Text("Response JSON Diff") },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        Text(
                            "A: ${left.targetName} (${left.durationMs}ms) vs B: ${right.targetName} (${right.durationMs}ms)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(diffLines) { line ->
                        val (prefix, color) = when (line.kind) {
                            DiffKind.ADDED -> "+ " to hub.live
                            DiffKind.REMOVED -> "- " to hub.error
                            DiffKind.CHANGED -> "~ " to hub.warn
                            DiffKind.SAME -> "  " to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val detail = when (line.kind) {
                            DiffKind.CHANGED -> "${line.leftValue} → ${line.rightValue}"
                            DiffKind.ADDED -> line.rightValue
                            DiffKind.REMOVED -> line.leftValue
                            DiffKind.SAME -> line.leftValue
                        }
                        Text(
                            text = "$prefix${line.path}: $detail",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = color,
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    diffCompareLog = null
                    diffBaseLog = null
                }) { Text("Done") }
            },
            dismissButton = {
                TextButton(onClick = { diffCompareLog = null }) { Text("Pick Another") }
            },
        )
    }
}

@Composable
private fun ExpandableTrafficCard(
    log: TrafficLogEntity,
    expanded: Boolean,
    isDiffBase: Boolean,
    diffSelecting: Boolean,
    onToggle: () -> Unit,
    onReplay: () -> Unit,
    onDiffAction: () -> Unit,
    onCopyText: (String, String) -> Unit,
) {
    val hub = LocalHubColors.current
    Card(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (log.success) hub.border else hub.error.copy(alpha = 0.5f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (log.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = if (log.success) hub.live else hub.error,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        DirectionBadge(log.direction)
                        StatusPill(
                            label = "${log.statusCode}",
                            color = if (log.success) hub.live else hub.error,
                            containerColor = if (log.success) hub.liveContainer else hub.errorContainer,
                            showDot = false,
                        )
                        Text(
                            text = "${log.durationMs}ms",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = log.method,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${log.sourceName} → ${log.targetName}  ·  ${formatRelativeTime(log.timestampMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (log.traceId.isNotBlank()) {
                        Text(
                            text = "traceparent: ${log.traceId.take(12)}… · span: ${log.spanId.take(8)}" +
                                if (log.parentSpanId.isNotBlank()) " · parent: ${log.parentSpanId.take(8)}" else "",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (log.errorMessage.isNotBlank()) {
                        Text("Error: ${log.errorMessage}", style = MaterialTheme.typography.bodySmall, color = hub.error)
                    }
                    val req = prettyJson(log.requestJson)
                    val resp = prettyJson(log.responseJson)
                    CodeBlockView("REQUEST FRAME", req, onCopy = { onCopyText(req, "Request JSON") })
                    CodeBlockView("RESPONSE FRAME", resp, onCopy = { onCopyText(resp, "Response JSON") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (log.pluginId.isNotBlank()) {
                            OutlinedButton(onClick = onReplay, modifier = Modifier.weight(1f).height(48.dp)) {
                                Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Replay", maxLines = 1)
                            }
                        }
                        OutlinedButton(onClick = onDiffAction, modifier = Modifier.weight(1f).height(48.dp).testTag("log_diff_btn_${log.id}")) {
                            Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                when {
                                    isDiffBase -> "Selected"
                                    diffSelecting -> "Compare"
                                    else -> "Diff"
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TraceWaterfallCard(
    traceId: String,
    spans: List<TrafficLogEntity>,
    onCopyText: (String, String) -> Unit,
) {
    val hub = LocalHubColors.current
    val maxDuration = spans.maxOf { it.durationMs }.coerceAtLeast(1L)
    val totalMs = spans.sumOf { it.durationMs }
    val allOk = spans.all { it.success }

    Card(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (allOk) hub.border else hub.error.copy(alpha = 0.55f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = { onCopyText(traceId, "W3C Trace ID") },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "TRACE ${traceId.take(16)}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                StatusPill(
                    label = "${spans.size} spans · ${totalMs}ms",
                    color = if (allOk) hub.live else hub.error,
                    containerColor = if (allOk) hub.liveContainer else hub.errorContainer,
                    showDot = false,
                )
            }
            spans.forEach { span ->
                val isChild = span.parentSpanId.isNotBlank()
                val frac = (span.durationMs.toFloat() / maxDuration.toFloat()).coerceIn(0.08f, 1f)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = if (isChild) 14.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${if (isChild) "└ " else ""}${span.method}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${span.durationMs}ms",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (span.success) MaterialTheme.colorScheme.primary else hub.error,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (span.success) MaterialTheme.colorScheme.primary else hub.error),
                        )
                    }
                }
            }
        }
    }
}
