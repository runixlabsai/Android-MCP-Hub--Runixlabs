package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.data.local.MeshPeerEntity
import com.example.data.local.PolicyRuleEntity
import com.example.security.PolicyRuleType
import com.example.ui.components.StatusPill
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeshFederationScreen(
    peers: List<MeshPeerEntity>,
    isGossiping: Boolean,
    onBack: () -> Unit,
    onAddPeer: (String, String, String, Int, String) -> Unit,
    onSyncPeer: (String) -> Unit,
    onGossipAll: () -> Unit,
    onDeletePeer: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val hub = LocalHubColors.current
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Multi-Hub Mesh") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    IconButton(onClick = onGossipAll, enabled = !isGossiping && peers.isNotEmpty()) {
                        if (isGossiping) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Sync, contentDescription = "Gossip sync all peers")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Federated Hub Peers", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Link remote Android-MCP-Hub--Runixlabs nodes on LAN or HTTPS for gossip discovery and automatic tool failover when primary plugins fail.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { showAddDialog = true },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("add_mesh_peer_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Peer Hub")
                        }
                    }
                }
            }

            if (peers.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, hub.borderSubtle),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("No federated peers configured", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Add another Android-MCP-Hub--Runixlabs endpoint (e.g. http://192.168.1.40:3847) to sync plugins and enable failover.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(peers, key = { it.id }) { peer ->
                    val statusColor = when (peer.status) {
                        "CONNECTED" -> hub.live
                        "ERROR" -> hub.error
                        else -> MaterialTheme.colorScheme.primary
                    }
                    val statusContainer = when (peer.status) {
                        "CONNECTED" -> hub.liveContainer
                        "ERROR" -> hub.errorContainer
                        else -> MaterialTheme.colorScheme.primaryContainer
                    }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, hub.border),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(peer.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                StatusPill(peer.status, statusColor, statusContainer)
                            }
                            Text(peer.endpointUrl, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(
                                "Region: ${peer.region} · Priority: ${peer.priority} · ${peer.latencyMs}ms · ${peer.syncedPluginsCount} plugins · Synced ${formatRelativeTime(peer.lastGossipMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (peer.lastError.isNotBlank()) {
                                Text(peer.lastError, style = MaterialTheme.typography.bodySmall, color = hub.error)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onSyncPeer(peer.id) },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Gossip Sync")
                                }
                                IconButton(onClick = { onDeletePeer(peer.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_delete_item), tint = hub.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var region by remember { mutableStateOf("lan") }
        var priority by remember { mutableStateOf("10") }
        var token by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Mesh Peer Hub") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Peer Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Base URL *") }, placeholder = { Text("https://hub2.example.com") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = region, onValueChange = { region = it }, label = { Text("Region") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = priority, onValueChange = { priority = it.filter(Char::isDigit).take(2) }, label = { Text("Priority") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = token, onValueChange = { token = it }, label = { Text("Bearer Token (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddPeer(name, url, region, priority.toIntOrNull() ?: 10, token)
                        showAddDialog = false
                    },
                    enabled = name.isNotBlank() && url.isNotBlank(),
                ) { Text("Add & Sync") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PolicyEngineScreen(
    policies: List<PolicyRuleEntity>,
    onBack: () -> Unit,
    onAddPolicy: (String, PolicyRuleType, String, String, Int) -> Unit,
    onTogglePolicy: (String, Boolean) -> Unit,
    onDeletePolicy: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val hub = LocalHubColors.current
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Zero-Trust Policies") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Policy, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Declarative Rule Engine", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Enforced before every tool call and HTTP relay: restrict hosts, enforce time windows, grant expiring leases, or deny risky tools.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { showAddDialog = true },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("add_policy_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Policy Rule")
                        }
                    }
                }
            }

            items(policies, key = { it.id }) { rule ->
                val type = runCatching { PolicyRuleType.valueOf(rule.ruleType) }.getOrNull()
                val expired = rule.expiresAtMs > 0L && System.currentTimeMillis() > rule.expiresAtMs
                Card(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (expired) hub.warn else hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                StatusPill(
                                    label = type?.badge ?: "RULE",
                                    color = if (type == PolicyRuleType.DENY_TOOL) hub.error else MaterialTheme.colorScheme.primary,
                                    containerColor = if (type == PolicyRuleType.DENY_TOOL) hub.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                                    showDot = false,
                                )
                                Text(rule.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Switch(checked = rule.enabled, onCheckedChange = { onTogglePolicy(rule.id, it) })
                        }
                        Text(
                            "Target: ${rule.targetPattern.ifBlank { "*" }}" + if (rule.ruleValue.isNotBlank()) " · Value: ${rule.ruleValue}" else "",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val leaseInfo = if (rule.expiresAtMs > 0L) {
                                if (expired) "EXPIRED" else "Expires ${formatRelativeTime(rule.expiresAtMs)}"
                            } else ""
                            Text(
                                text = "Blocked hits: ${rule.hitCount}" + if (leaseInfo.isNotBlank()) " · $leaseInfo" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (expired) hub.warn else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                            )
                            IconButton(onClick = { onDeletePolicy(rule.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_delete_item), tint = hub.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var ruleType by remember { mutableStateOf(PolicyRuleType.HOST_ALLOWLIST) }
        var target by remember { mutableStateOf("hub_core.http_relay") }
        var value by remember { mutableStateOf("api.github.com") }
        var leaseMin by remember { mutableStateOf("30") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Create Zero-Trust Policy") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Rule Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PolicyRuleType.entries.forEach { t ->
                            FilterChip(
                                selected = ruleType == t,
                                onClick = {
                                    ruleType = t
                                    value = when (t) {
                                        PolicyRuleType.HOST_ALLOWLIST -> "api.github.com"
                                        PolicyRuleType.TIME_WINDOW -> "09-18"
                                        PolicyRuleType.CAPABILITY_LEASE -> ""
                                        PolicyRuleType.DENY_TOOL -> ""
                                        PolicyRuleType.REQUIRE_APPROVAL -> ""
                                    }
                                },
                                label = { Text(t.badge) },
                            )
                        }
                    }
                    OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("Target (plugin or plugin.tool, *=all)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    when (ruleType) {
                        PolicyRuleType.HOST_ALLOWLIST -> OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("Allowed hosts (comma-separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        PolicyRuleType.TIME_WINDOW -> OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("Allowed hours HH-HH (e.g. 09-18)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        PolicyRuleType.CAPABILITY_LEASE -> OutlinedTextField(value = leaseMin, onValueChange = { leaseMin = it.filter(Char::isDigit).take(4) }, label = { Text("Lease TTL (minutes)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        PolicyRuleType.DENY_TOOL -> Text("Any matching tool invocation will be immediately rejected with HTTP 403.", style = MaterialTheme.typography.bodySmall, color = hub.error)
                        PolicyRuleType.REQUIRE_APPROVAL -> Text("Matching calls pause for manual human approval before execution (60s timeout).", style = MaterialTheme.typography.bodySmall, color = hub.warn)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddPolicy(name, ruleType, target, value, leaseMin.toIntOrNull() ?: 30)
                        showAddDialog = false
                    },
                    enabled = name.isNotBlank(),
                ) { Text("Enable Rule") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
