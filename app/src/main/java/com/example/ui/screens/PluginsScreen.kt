package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CapabilityEntity
import com.example.data.local.PluginEntity
import com.example.data.model.AuthType
import com.example.data.model.CapabilityKind
import com.example.data.model.ConnectionStatus
import com.example.data.model.HubScope
import com.example.data.model.HubTemplates
import com.example.data.model.ManifestCapability
import com.example.data.model.PluginManifestParser
import com.example.data.model.TransportType
import com.example.data.model.TrustStatus
import com.example.security.PluginSecurityManager
import com.example.ui.HubUiState
import com.example.ui.components.CodeBlockView
import com.example.ui.components.StatusPill
import com.example.ui.components.TransportBadge
import com.example.ui.components.TrustBadge
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors

@Composable
fun PluginsScreen(
    state: HubUiState,
    showRegisterSheet: Boolean,
    onDismissRegisterSheet: () -> Unit,
    onOpenRegisterSheet: () -> Unit,
    onSelectPlugin: (String?) -> Unit,
    onSyncPlugin: (String) -> Unit,
    onApprovePlugin: (String, Set<String>) -> Unit,
    onSetPluginTrust: (String, TrustStatus) -> Unit,
    onUpdateScopes: (String, Set<String>) -> Unit,
    onRotateKey: (String, String) -> Unit,
    onDeletePlugin: (String) -> Unit,
    onRegisterFromForm: (String, String, String, String, TransportType, String, AuthType, String, String, Set<String>, List<ManifestCapability>, Boolean) -> Unit,
    onRegisterFromJson: (String, Boolean) -> Unit,
    onDiscoverManifest: (String, String) -> Unit,
    onImportOpenApi: (String, String) -> Unit,
    onStartLanScan: () -> Unit,
    onStopLanScan: () -> Unit,
    onRunConformance: (String) -> Unit,
    onClearConformance: () -> Unit,
    onToggleSandbox: (String, Boolean) -> Unit,
    onUpdateRateLimit: (String, Int) -> Unit,
    onUpdateCaCert: (String, String) -> Unit,
    onSetFailoverPeer: (String, String) -> Unit,
    onAcknowledgeDrift: (Long) -> Unit,
    onCopyText: (String, String) -> Unit,
    onRunToolFromPlugin: (CapabilityEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hub = LocalHubColors.current
    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Pending", "Trusted", "Built-in", "Remote", "Quarantined")

    val selectedPlugin = state.plugins.find { it.id == state.selectedPluginId }
    if (selectedPlugin != null) {
        BackHandler { onSelectPlugin(null) }
        PluginDetailView(
            plugin = selectedPlugin,
            capabilities = state.capabilities.filter { it.pluginId == selectedPlugin.id },
            meshPeers = state.meshPeers,
            isSyncing = state.isSyncingPluginId == selectedPlugin.id,
            isRunningConformance = state.isRunningConformance,
            conformanceReport = state.conformanceReport,
            port = state.settings.serverPort,
            onBack = { onSelectPlugin(null) },
            onSync = { onSyncPlugin(selectedPlugin.id) },
            onApprove = { scopes -> onApprovePlugin(selectedPlugin.id, scopes) },
            onSetTrust = { onSetPluginTrust(selectedPlugin.id, it) },
            onUpdateScopes = { onUpdateScopes(selectedPlugin.id, it) },
            onRotateKey = { onRotateKey(selectedPlugin.id, selectedPlugin.name) },
            onDelete = { onDeletePlugin(selectedPlugin.id) },
            onRunConformance = { onRunConformance(selectedPlugin.id) },
            onClearConformance = onClearConformance,
            onToggleSandbox = { onToggleSandbox(selectedPlugin.id, it) },
            onUpdateRateLimit = { onUpdateRateLimit(selectedPlugin.id, it) },
            onUpdateCaCert = { onUpdateCaCert(selectedPlugin.id, it) },
            onSetFailoverPeer = { onSetFailoverPeer(selectedPlugin.id, it) },
            onAcknowledgeDrift = onAcknowledgeDrift,
            onCopyText = onCopyText,
            onRunTool = onRunToolFromPlugin,
        )
        return
    }

    val filteredPlugins = remember(state.plugins, searchQuery, filter) {
        state.plugins.filter { p ->
            val matchFilter = when (filter) {
                "Pending" -> p.trustStatus == TrustStatus.PENDING_REVIEW.name
                "Trusted" -> p.trustStatus == TrustStatus.TRUSTED.name
                "Built-in" -> p.isBuiltIn
                "Remote" -> !p.isBuiltIn
                "Quarantined" -> p.trustStatus == TrustStatus.QUARANTINED.name || p.trustStatus == TrustStatus.REVOKED.name
                else -> true
            }
            val q = searchQuery.trim().lowercase()
            val matchQuery = q.isEmpty() || p.name.lowercase().contains(q) || p.id.lowercase().contains(q) ||
                p.vendor.lowercase().contains(q) || p.endpointUrl.lowercase().contains(q)
            matchFilter && matchQuery
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search plugins, endpoints, vendors…") },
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
                modifier = Modifier.fillMaxWidth().testTag("plugins_search_input"),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filters.forEach { label ->
                    val pendingCount = if (label == "Pending") state.plugins.count { it.trustStatus == TrustStatus.PENDING_REVIEW.name } else 0
                    FilterChip(
                        selected = filter == label,
                        onClick = { filter = label },
                        label = {
                            Text(if (pendingCount > 0) "$label ($pendingCount)" else label)
                        },
                    )
                }
            }
        }

        if (filteredPlugins.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Extension, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                    Text(stringResource(R.string.empty_plugins_title), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.empty_plugins_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = onOpenRegisterSheet, modifier = Modifier.padding(top = 8.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_register_plugin))
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(filteredPlugins, key = { it.id }) { plugin ->
                    val caps = state.capabilities.filter { it.pluginId == plugin.id }
                    val toolCount = caps.count { it.kind == CapabilityKind.TOOL.name }
                    val scopeCount = PluginSecurityManager.parseScopesCsv(plugin.approvedScopesCsv).size
                    PluginCard(
                        plugin = plugin,
                        toolCount = toolCount,
                        totalCapCount = caps.size,
                        scopeCount = scopeCount,
                        isSyncing = state.isSyncingPluginId == plugin.id,
                        onClick = { onSelectPlugin(plugin.id) },
                        onSync = { onSyncPlugin(plugin.id) },
                    )
                }
            }
        }
    }

    if (showRegisterSheet) {
        RegisterPluginSheet(
            isDiscovering = state.isDiscoveringManifest,
            lanServices = state.lanServices,
            isLanScanning = state.isLanScanning,
            onDismiss = {
                onStopLanScan()
                onDismissRegisterSheet()
            },
            onRegisterForm = { name, id, vendor, desc, tr, url, auth, header, secret, scopes, caps, trustNow ->
                onRegisterFromForm(name, id, vendor, desc, tr, url, auth, header, secret, scopes, caps, trustNow)
                onDismissRegisterSheet()
            },
            onRegisterJson = { json, trustNow ->
                onRegisterFromJson(json, trustNow)
                onDismissRegisterSheet()
            },
            onDiscoverUrl = { url, token ->
                onDiscoverManifest(url, token)
            },
            onImportOpenApi = { raw, baseUrl ->
                onImportOpenApi(raw, baseUrl)
                onDismissRegisterSheet()
            },
            onStartLanScan = onStartLanScan,
            onStopLanScan = onStopLanScan,
            hubPort = state.settings.serverPort,
            bootstrapToken = state.settings.bootstrapToken,
            onCopyText = onCopyText,
        )
    }
}

@Composable
private fun PluginCard(
    plugin: PluginEntity,
    toolCount: Int,
    totalCapCount: Int,
    scopeCount: Int,
    isSyncing: Boolean,
    onClick: () -> Unit,
    onSync: () -> Unit,
) {
    val hub = LocalHubColors.current
    val statusDot = when {
        plugin.connectionStatus == ConnectionStatus.ERROR.name -> hub.error
        plugin.trustStatus == TrustStatus.PENDING_REVIEW.name -> hub.warn
        plugin.connectionStatus == ConnectionStatus.CONNECTED.name -> hub.live
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (plugin.trustStatus == TrustStatus.PENDING_REVIEW.name) hub.warn.copy(alpha = 0.65f) else hub.border,
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag("plugin_card_${plugin.id}"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(statusDot))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = plugin.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${plugin.vendor}  ·  v${plugin.version}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = onSync, enabled = !isSyncing) {
                    if (isSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = stringResource(R.string.cd_refresh_plugin),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TransportBadge(plugin.transport)
                TrustBadge(plugin.trustStatus)
                if (plugin.lastLatencyMs > 0L) {
                    StatusPill("${plugin.lastLatencyMs}ms", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, showDot = false)
                }
            }

            if (plugin.endpointUrl.isNotBlank()) {
                Text(
                    text = plugin.endpointUrl,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$toolCount tools ($totalCapCount caps)  ·  $scopeCount scopes  ·  Key ${plugin.apiKeyPrefix.ifBlank { "—" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            if (plugin.lastError.isNotBlank()) {
                Text(
                    text = "Error: ${plugin.lastError}",
                    style = MaterialTheme.typography.labelSmall,
                    color = hub.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PluginDetailView(
    plugin: PluginEntity,
    capabilities: List<CapabilityEntity>,
    isSyncing: Boolean,
    isRunningConformance: Boolean,
    conformanceReport: com.example.protocol.ConformanceReport?,
    port: Int,
    onBack: () -> Unit,
    onSync: () -> Unit,
    onApprove: (Set<String>) -> Unit,
    onSetTrust: (TrustStatus) -> Unit,
    onUpdateScopes: (Set<String>) -> Unit,
    onRotateKey: () -> Unit,
    onDelete: () -> Unit,
    onRunConformance: () -> Unit,
    onClearConformance: () -> Unit,
    onToggleSandbox: (Boolean) -> Unit,
    onUpdateRateLimit: (Int) -> Unit,
    onUpdateCaCert: (String) -> Unit,
    onSetFailoverPeer: (String) -> Unit,
    onAcknowledgeDrift: (Long) -> Unit,
    onCopyText: (String, String) -> Unit,
    onRunTool: (CapabilityEntity) -> Unit,
    meshPeers: List<com.example.data.local.MeshPeerEntity> = emptyList(),
) {
    val hub = LocalHubColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var approvedScopes by remember(plugin.id, plugin.approvedScopesCsv) {
        mutableStateOf(
            PluginSecurityManager.parseScopesCsv(
                plugin.approvedScopesCsv.ifBlank { plugin.requestedScopesCsv },
            ),
        )
    }
    var rateLimitInput by remember(plugin.id, plugin.rateLimitPerMin) {
        mutableStateOf(plugin.rateLimitPerMin.toString())
    }
    var caPemInput by remember(plugin.id, plugin.caCertPem) { mutableStateOf(plugin.caCertPem) }
    val certPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.onSuccess { pem ->
                if (pem.isNotBlank()) {
                    caPemInput = pem
                    onUpdateCaCert(pem)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(plugin.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    IconButton(onClick = onSync, enabled = !isSyncing) {
                        if (isSyncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.cd_refresh_plugin))
                    }
                    if (!plugin.isBuiltIn) {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_delete_item), tint = hub.error)
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            TransportBadge(plugin.transport)
                            TrustBadge(plugin.trustStatus)
                            StatusPill(
                                label = "Source: ${plugin.enrollmentSource}",
                                color = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                showDot = false,
                            )
                        }
                        Text(plugin.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            text = "ID: ${plugin.id}  ·  v${plugin.version}\nEndpoint: ${plugin.endpointUrl.ifBlank { "—" }}\nAuth: ${plugin.authType} (${plugin.authHeaderName})\nAPI Key Prefix: ${plugin.apiKeyPrefix.ifBlank { "—" }}\nLast Heartbeat: ${formatRelativeTime(plugin.lastHeartbeatMs)}  ·  HMAC Verified: ${plugin.signatureVerified}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Conformance Suite, Sandbox & Rate Limit Controls
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Diagnostics & Guardrails", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Sandbox Mock Responder", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text("Return synthetic JSON responses for offline testing.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            androidx.compose.material3.Switch(checked = plugin.sandboxMode, onCheckedChange = onToggleSandbox)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = rateLimitInput,
                                onValueChange = { rateLimitInput = it.filter(Char::isDigit).take(4) },
                                label = { Text("Rate Limit (req/min)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = { rateLimitInput.toIntOrNull()?.let(onUpdateRateLimit) },
                                modifier = Modifier.height(52.dp),
                            ) { Text("Set") }
                        }
                        Button(
                            onClick = onRunConformance,
                            enabled = !isRunningConformance,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            if (isRunningConformance) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Run Protocol Conformance Test")
                        }
                    }
                }
            }

            // Security Trust Controls
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Security & Trust Controls", style = MaterialTheme.typography.titleMedium)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (plugin.trustStatus != TrustStatus.TRUSTED.name) {
                                Button(onClick = { onApprove(approvedScopes) }) {
                                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_approve))
                                }
                            }
                            if (!plugin.isBuiltIn && plugin.trustStatus == TrustStatus.TRUSTED.name) {
                                OutlinedButton(onClick = { onSetTrust(TrustStatus.QUARANTINED) }) {
                                    Text(stringResource(R.string.action_quarantine))
                                }
                            }
                            if (!plugin.isBuiltIn && plugin.trustStatus != TrustStatus.REVOKED.name) {
                                OutlinedButton(onClick = { onSetTrust(TrustStatus.REVOKED) }) {
                                    Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(16.dp), tint = hub.error)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_revoke), color = hub.error)
                                }
                            }
                            OutlinedButton(onClick = onRotateKey) {
                                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_rotate_key))
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        Text("Capability Scopes", style = MaterialTheme.typography.titleSmall)
                        HubScope.entries.forEach { scope ->
                            val checked = approvedScopes.contains(scope.id)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        val next = if (isChecked) approvedScopes + scope.id else approvedScopes - scope.id
                                        approvedScopes = next
                                        onUpdateScopes(next)
                                    },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${scope.title} (${scope.id})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(scope.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            // Heartbeat / Connection Snippet
            item {
                val snippet = """
                    curl -X POST http://127.0.0.1:$port/plugins/${plugin.id}/heartbeat \
                      -H "Authorization: Bearer <API_KEY>" \
                      -H "Content-Type: application/json" \
                      -d '{"status":"ok"}'
                """.trimIndent()
                CodeBlockView(
                    title = "PLUGIN HEARTBEAT ENDPOINT",
                    code = snippet,
                    onCopy = { onCopyText(snippet, "Heartbeat curl command") },
                )
            }

            // mTLS Custom CA Cert & Failover Mesh Peer
            if (!plugin.isBuiltIn) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, hub.border),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("mTLS / Custom CA & Failover", style = MaterialTheme.typography.titleMedium)
                            if (plugin.certFingerprint.isNotBlank()) {
                                StatusPill("CA SHA-256: ${plugin.certFingerprint}", hub.live, hub.liveContainer, showDot = false)
                            }
                            OutlinedTextField(
                                value = caPemInput,
                                onValueChange = { caPemInput = it },
                                label = { Text("Custom CA PEM Certificate") },
                                placeholder = { Text("-----BEGIN CERTIFICATE-----") },
                                textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                minLines = 3,
                                maxLines = 5,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { certPicker.launch(arrayOf("*/*")) },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) { Text("Import .pem") }
                                Button(
                                    onClick = { onUpdateCaCert(caPemInput) },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) { Text("Save CA") }
                            }
                            if (meshPeers.isNotEmpty()) {
                                Text("Failover Mesh Peer", style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = plugin.failoverPeerId.isBlank(),
                                        onClick = { onSetFailoverPeer("") },
                                        label = { Text("None") },
                                    )
                                    meshPeers.forEach { peer ->
                                        FilterChip(
                                            selected = plugin.failoverPeerId == peer.id,
                                            onClick = { onSetFailoverPeer(peer.id) },
                                            label = { Text(peer.name) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Advertised Capabilities
            item {
                Text("Advertised Capabilities (${capabilities.size})", style = MaterialTheme.typography.titleLarge)
            }
            items(capabilities, key = { it.id }) { cap ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (cap.hasBreakingChange) hub.warn else hub.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusPill(cap.kind, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, showDot = false)
                                    Text(cap.name, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                    if (cap.schemaHash.isNotBlank()) {
                                        Text("#${cap.schemaHash.take(6)}", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (cap.description.isNotBlank()) {
                                    Text(cap.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (cap.kind == CapabilityKind.TOOL.name) {
                                IconButton(onClick = { onRunTool(cap) }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_execute), tint = hub.live)
                                }
                            }
                        }
                        if (cap.hasBreakingChange) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Schema Drift: ${cap.breakingChangeSummary}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = hub.warn,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { onAcknowledgeDrift(cap.id) }) {
                                    Text("Ack")
                                }
                            }
                        }
                    }
                }
            }
            if (conformanceReport != null && conformanceReport.pluginId == plugin.id) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, if (conformanceReport.score >= 80) hub.live else hub.warn),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Conformance Grade: ${conformanceReport.grade} (${conformanceReport.score}%)", style = MaterialTheme.typography.titleMedium, color = if (conformanceReport.score >= 80) hub.live else hub.warn)
                                IconButton(onClick = onClearConformance) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                                }
                            }
                            conformanceReport.checks.forEach { chk ->
                                Text(
                                    text = "${if (chk.passed) "✓" else "✗"} ${chk.name} — ${chk.detail}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (chk.passed) hub.live else hub.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RegisterPluginSheet(
    isDiscovering: Boolean,
    lanServices: List<com.example.protocol.DiscoveredLanService>,
    isLanScanning: Boolean,
    hubPort: Int,
    bootstrapToken: String,
    onDismiss: () -> Unit,
    onRegisterForm: (String, String, String, String, TransportType, String, AuthType, String, String, Set<String>, List<ManifestCapability>, Boolean) -> Unit,
    onRegisterJson: (String, Boolean) -> Unit,
    onDiscoverUrl: (String, String) -> Unit,
    onImportOpenApi: (String, String) -> Unit,
    onStartLanScan: () -> Unit,
    onStopLanScan: () -> Unit,
    onCopyText: (String, String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Form", "Templates", "Manifest", "OpenAPI", "LAN")

    var name by remember { mutableStateOf("") }
    var id by remember { mutableStateOf("") }
    var vendor by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }
    var transport by remember { mutableStateOf(TransportType.STREAMABLE_HTTP) }
    var authType by remember { mutableStateOf(AuthType.BEARER) }
    var authHeader by remember { mutableStateOf("Authorization") }
    var authSecret by remember { mutableStateOf("") }
    var selectedScopes by remember { mutableStateOf(setOf(HubScope.HUB_STATUS.id, HubScope.KV_READ.id)) }
    var manifestJson by remember { mutableStateOf(PluginManifestParser.sampleManifestJson()) }
    var openApiJson by remember { mutableStateOf("") }
    var discoverUrl by remember { mutableStateOf("") }
    var discoverToken by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Register Universal Plugin", style = MaterialTheme.typography.headlineSmall)
            PrimaryTabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { idx, label ->
                    Tab(selected = tab == idx, onClick = { tab = idx }, text = { Text(label, maxLines = 1) })
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (tab) {
                    0 -> {
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Plugin Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = id, onValueChange = { id = it }, label = { Text("Plugin ID (optional slug)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = vendor, onValueChange = { vendor = it }, label = { Text("Vendor / App Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, label = { Text("Endpoint URL *") }, placeholder = { Text("https://api.example.com/mcp") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("Transport Protocol", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                TransportType.STREAMABLE_HTTP,
                                TransportType.HTTP_SSE,
                                TransportType.WEBSOCKET,
                                TransportType.REST_ADAPTER,
                            ).forEach { t ->
                                FilterChip(selected = transport == t, onClick = { transport = t }, label = { Text(t.badge) })
                            }
                        }
                        Text("Authentication Mode", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AuthType.entries.forEach { a ->
                                FilterChip(selected = authType == a, onClick = { authType = a }, label = { Text(a.label) })
                            }
                        }
                        if (authType == AuthType.BEARER || authType == AuthType.API_KEY_HEADER) {
                            OutlinedTextField(value = authHeader, onValueChange = { authHeader = it }, label = { Text("Auth Header Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = authSecret, onValueChange = { authSecret = it }, label = { Text("Secret / Token (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                        Text("Requested Hub Scopes", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            HubScope.entries.forEach { s ->
                                val sel = selectedScopes.contains(s.id)
                                FilterChip(
                                    selected = sel,
                                    onClick = { selectedScopes = if (sel) selectedScopes - s.id else selectedScopes + s.id },
                                    label = { Text(s.id) },
                                )
                            }
                        }
                        Button(
                            onClick = {
                                onRegisterForm(name, id, vendor, desc, transport, endpoint, authType, authHeader, authSecret, selectedScopes, emptyList(), true)
                            },
                            enabled = name.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("submit_register_plugin"),
                        ) {
                            Text("Register & Issue API Key")
                        }
                    }
                    1 -> {
                        HubTemplates.pluginTemplates.forEach { tpl ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    name = tpl.name
                                    vendor = tpl.vendor
                                    desc = tpl.description
                                    transport = tpl.transport
                                    endpoint = tpl.defaultEndpoint
                                    authType = tpl.defaultAuthType
                                    authHeader = tpl.defaultAuthHeader
                                    selectedScopes = tpl.defaultScopes.toSet()
                                    tab = 0
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        TransportBadge(tpl.transport.name)
                                        Text(tpl.name, style = MaterialTheme.typography.titleSmall)
                                    }
                                    Text(tpl.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(tpl.defaultEndpoint, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                    2 -> {
                        Text(
                            "Paste any mcp-hub-plugin/v1 manifest JSON to register capabilities & scopes:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = manifestJson,
                            onValueChange = { manifestJson = it },
                            minLines = 8,
                            maxLines = 14,
                            textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onRegisterJson(manifestJson, false) },
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Text("Queue Review")
                            }
                            Button(
                                onClick = { onRegisterJson(manifestJson, true) },
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Text("Trust & Add")
                            }
                        }
                    }
                    3 -> {
                        Text(
                            "Paste an OpenAPI 3.x / Swagger 2.x JSON spec to convert its endpoints into typed MCP tools:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = openApiJson,
                            onValueChange = { openApiJson = it },
                            label = { Text("OpenAPI / Swagger JSON") },
                            minLines = 6,
                            maxLines = 10,
                            textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = { onImportOpenApi(openApiJson, discoverUrl) },
                            enabled = openApiJson.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) { Text("Import OpenAPI as MCP Tools") }

                        Spacer(Modifier.height(6.dp))
                        Text("Or discover a remote mcp-plugin.json URL:", style = MaterialTheme.typography.labelLarge)
                        OutlinedTextField(
                            value = discoverUrl,
                            onValueChange = { discoverUrl = it },
                            label = { Text("Manifest JSON URL") },
                            placeholder = { Text("https://app.example.com/.well-known/mcp-plugin.json") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = discoverToken,
                            onValueChange = { discoverToken = it },
                            label = { Text("Optional Bearer Token") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = { onDiscoverUrl(discoverUrl, discoverToken) },
                            enabled = discoverUrl.isNotBlank() && !isDiscovering,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            if (isDiscovering) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Rounded.TravelExplore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Discover & Preview Manifest")
                        }
                    }
                    4 -> {
                        Text(
                            "Scan your local Wi-Fi network via mDNS/NSD for _mcp._tcp, _mcphub._tcp, or compatible HTTP services.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = if (isLanScanning) onStopLanScan else onStartLanScan,
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Text(if (isLanScanning) "Stop Scan" else "Scan Local Network")
                            }
                        }
                        if (lanServices.isEmpty()) {
                            Text(
                                text = if (isLanScanning) "Listening for MCP services on LAN…" else "No LAN services discovered yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            lanServices.forEach { svc ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(12.dp),
                                    onClick = {
                                        name = svc.serviceName
                                        endpoint = svc.endpointUrl
                                        transport = TransportType.STREAMABLE_HTTP
                                        authType = AuthType.NONE
                                        tab = 0
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text(svc.serviceName, style = MaterialTheme.typography.titleSmall)
                                        Text(svc.endpointUrl, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                        val selfEnrollCurl = "curl -X POST http://127.0.0.1:$hubPort/plugins/register -H \"Authorization: Bearer ${bootstrapToken.take(16)}…\" -H \"Content-Type: application/json\" -d @manifest.json"
                        CodeBlockView(
                            title = "EXTERNAL SELF-ENROLLMENT ENDPOINT",
                            code = selfEnrollCurl,
                            onCopy = { onCopyText(selfEnrollCurl, "Enrollment command") },
                        )
                    }
                }
            }
        }
    }
}
