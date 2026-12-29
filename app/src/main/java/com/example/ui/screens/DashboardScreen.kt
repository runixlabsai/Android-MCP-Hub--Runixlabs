package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.example.data.local.PluginEntity
import com.example.data.local.RoutingRuleEntity
import com.example.data.local.TrafficLogEntity
import com.example.data.model.ConnectionStatus
import com.example.data.model.RouteStep
import com.example.data.model.TrustStatus
import com.example.ui.HubUiState
import com.example.ui.components.DirectionBadge
import com.example.ui.components.HealthGaugeArc
import com.example.ui.components.HubTopologyCanvas
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TransportBadge
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.formatUptime
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors

@Composable
fun DashboardScreen(
    state: HubUiState,
    onToggleServer: () -> Unit,
    onCopyText: (String, String) -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenPluginDetail: (String) -> Unit,
    onOpenRegisterPlugin: () -> Unit,
    onOpenRoutes: () -> Unit,
    onCreateRoute: () -> Unit,
    onRunRoute: (String) -> Unit,
    onToggleRoute: (String, Boolean) -> Unit,
    onOpenLogs: () -> Unit,
    onRunLoopbackTest: () -> Unit,
    onOpenQrPairing: () -> Unit,
    onOpenMesh: () -> Unit,
    onOpenPolicies: () -> Unit,
    onOpenPerfLab: () -> Unit,
    onOpenAiGovernance: () -> Unit,
    onSelectWorkspace: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hub = LocalHubColors.current
    val health = state.health
    val endpoint = "http://127.0.0.1:${health.localServerPort}/mcp"
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_hub_topology) else null

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 0. Multi-Workspace Profile Switcher & QR Quick Action
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                com.example.data.model.HubWorkspace.entries.forEach { ws ->
                    androidx.compose.material3.FilterChip(
                        selected = state.settings.activeWorkspaceId == ws.id,
                        onClick = { onSelectWorkspace(ws.id) },
                        label = { Text(ws.label) },
                    )
                }
                if (state.settings.sandboxGlobalMode) {
                    StatusPill("SANDBOX ON", hub.warn, hub.warnContainer)
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenQrPairing,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text("Pair QR")
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenMesh,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text("Mesh (${state.meshPeers.size})")
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenPolicies,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text("Policies (${state.policies.count { it.enabled }})")
                }
                val openDlq = state.deadLetters.count { it.status == "OPEN" }
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenPerfLab,
                    modifier = Modifier.height(48.dp).testTag("open_perf_lab_chip"),
                ) {
                    Text(if (openDlq > 0) "Perf Lab ($openDlq)" else "Perf Lab")
                }
                val pendingAi = state.governanceActions.count { it.status == "PROPOSED" }
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenAiGovernance,
                    modifier = Modifier.height(48.dp).testTag("open_ai_gov_chip"),
                ) {
                    Text(if (pendingAi > 0) "AI Governor ($pendingAi)" else "AI Governor")
                }
            }
        }

        // 0b. First-run dismissible Quick Start Checklist
        item {
            var dismissedChecklist by rememberSaveable { mutableStateOf(false) }
            val stepServerDone = health.localServerRunning
            val stepPluginDone = state.plugins.any { !it.isBuiltIn }
            val stepAiDone = state.aiAnalysis != null || state.governanceActions.isNotEmpty()
            val allDone = stepServerDone && stepPluginDone && stepAiDone
            if (!dismissedChecklist && !allDone) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth().testTag("onboarding_checklist_card"),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(stringResource(R.string.onboarding_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(
                                onClick = { dismissedChecklist = true },
                                modifier = Modifier.testTag("dismiss_onboarding_button"),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.onboarding_dismiss), modifier = Modifier.size(18.dp))
                            }
                        }
                        QuickStartRow(stringResource(R.string.onboarding_step_server), stepServerDone, onToggleServer)
                        QuickStartRow(stringResource(R.string.onboarding_step_plugin), stepPluginDone, onOpenRegisterPlugin)
                        QuickStartRow(stringResource(R.string.onboarding_step_ai), stepAiDone, onOpenAiGovernance)
                    }
                }
            }
        }

        // 1. Hero Gateway Card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(modifier = Modifier.fillMaxWidth().height(196.dp)) {
                    AsyncImage(
                        model = R.drawable.img_hub_topology,
                        contentDescription = stringResource(R.string.cd_hub_topology),
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xBB080D16),
                                        Color(0xE80B0F17),
                                        Color(0xF80B0F17),
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(
                                label = if (health.localServerRunning) stringResource(R.string.server_running) else stringResource(R.string.server_stopped),
                                color = if (health.localServerRunning) hub.live else hub.warn,
                                containerColor = if (health.localServerRunning) hub.liveContainer else hub.warnContainer,
                            )
                            Text(
                                text = "UP ${formatUptime(health.uptimeSeconds)}  ·  ${state.serverStatus.handledRequests} REQ",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFCBD5E1),
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.hub_title),
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = endpoint,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF67E8F9),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                IconButton(
                                    onClick = { onCopyText(endpoint, "Endpoint URL") },
                                    modifier = Modifier.testTag("copy_endpoint_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = stringResource(R.string.cd_copy_endpoint),
                                        tint = Color(0xFF67E8F9),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onToggleServer,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (health.localServerRunning) Color(0xFF1F2937) else MaterialTheme.colorScheme.primary,
                                    contentColor = if (health.localServerRunning) Color.White else MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier.testTag("toggle_server_button").height(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = stringResource(R.string.cd_toggle_server),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (health.localServerRunning) stringResource(R.string.action_stop) else stringResource(R.string.action_start))
                            }
                            FilledTonalButton(
                                onClick = onRunLoopbackTest,
                                modifier = Modifier.testTag("loopback_test_button").height(48.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Self-Test")
                            }
                        }
                    }
                }
            }
        }

        // 2. Pending Enrollment Security Alert
        if (health.pendingPlugins > 0) {
            item {
                Surface(
                    color = hub.warnContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, hub.warn.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenPlugins)
                        .testTag("pending_plugins_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GppMaybe,
                            contentDescription = stringResource(R.string.cd_pending_review),
                            tint = hub.warn,
                            modifier = Modifier.size(24.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${health.pendingPlugins} plugin(s) awaiting security review",
                                style = MaterialTheme.typography.titleSmall,
                                color = hub.warn,
                            )
                            Text(
                                text = "Inspect manifest scopes and approve or reject enrollment.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = "Review",
                            style = MaterialTheme.typography.labelLarge,
                            color = hub.warn,
                        )
                    }
                }
            }
        }

        // 3. System Health Status Panel
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, hub.border),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        HealthGaugeArc(score = health.overallScore, statusLabel = health.statusLabel)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "System Health",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MiniMetricChip(Icons.Rounded.Speed, "${health.avgLatencyMs}ms avg")
                                MiniMetricChip(
                                    if (health.networkOnline) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                                    if (health.networkOnline) "Net OK" else "Offline",
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MiniMetricChip(Icons.Rounded.BatteryChargingFull, "${health.batteryPercent}%")
                                MiniMetricChip(Icons.Rounded.Memory, "${health.memoryUsedMb}/${health.memoryMaxMb}MB")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KpiTile("Trusted", "${health.trustedPlugins}/${health.totalPlugins}", hub.live, Modifier.weight(1f))
                        KpiTile("Routes", "${health.activeRoutes}", hub.bridge, Modifier.weight(1f))
                        KpiTile("Messages", "${health.totalCalls}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        KpiTile("Errors", "${health.errorCalls}", if (health.errorCalls > 0) hub.error else hub.live, Modifier.weight(1f))
                    }
                }
            }
        }

        // 4. Latency & Throughput Chart
        item {
            com.example.ui.components.LatencyMetricsCard(logs = state.logs)
        }

        // 5. Quick Actions Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickActionTile(
                    icon = Icons.Rounded.Add,
                    label = "Register Plugin",
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = onOpenRegisterPlugin,
                    modifier = Modifier.weight(1f).testTag("quick_register_plugin"),
                )
                QuickActionTile(
                    icon = Icons.AutoMirrored.Rounded.AltRoute,
                    label = "New Route",
                    accent = hub.bridge,
                    onClick = onCreateRoute,
                    modifier = Modifier.weight(1f).testTag("quick_new_route"),
                )
            }
        }

        // 5. Active Integrations Visual Topology
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "Active Integrations",
                    subtitle = "${health.trustedPlugins} trusted plugins orbiting hub core",
                    actionLabel = "All Plugins",
                    onAction = onOpenPlugins,
                )
                HubTopologyCanvas(
                    plugins = state.plugins,
                    serverRunning = health.localServerRunning,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.plugins.forEach { plugin ->
                        IntegrationChip(
                            plugin = plugin,
                            onClick = { onOpenPluginDetail(plugin.id) },
                        )
                    }
                }
            }
        }

        // 6. Routing Rules Strip
        item {
            SectionHeader(
                title = "Routing Rules",
                subtitle = "Configure cross-system message pipelines",
                actionLabel = "Manage",
                onAction = onOpenRoutes,
            )
        }
        items(state.routes.take(3), key = { it.id }) { rule ->
            DashboardRouteRow(
                rule = rule,
                onToggle = { onToggleRoute(rule.id, it) },
                onRun = { onRunRoute(rule.id) },
                onClick = onOpenRoutes,
            )
        }

        // 7. Real-Time Message Passing Feed
        item {
            SectionHeader(
                title = "Live Message Passing",
                subtitle = "Recent JSON-RPC, loopback & routing frames",
                actionLabel = "Inspector",
                onAction = onOpenLogs,
            )
        }
        items(state.logs.take(5), key = { it.id }) { log ->
            CompactTrafficRow(log = log, onClick = onOpenLogs)
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MiniMetricChip(icon: ImageVector, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
        Text(label, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun KpiTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = accent,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, LocalHubColors.current.border),
        onClick = onClick,
        modifier = modifier.height(54.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        }
    }
}

@Composable
private fun IntegrationChip(plugin: PluginEntity, onClick: () -> Unit) {
    val hub = LocalHubColors.current
    val dotColor = when {
        plugin.connectionStatus == ConnectionStatus.ERROR.name -> hub.error
        plugin.trustStatus == TrustStatus.PENDING_REVIEW.name -> hub.warn
        plugin.connectionStatus == ConnectionStatus.CONNECTED.name -> hub.live
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, hub.border),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            Text(
                text = plugin.name,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            TransportBadge(plugin.transport)
        }
    }
}

@Composable
private fun DashboardRouteRow(
    rule: RoutingRuleEntity,
    onToggle: (Boolean) -> Unit,
    onRun: () -> Unit,
    onClick: () -> Unit,
) {
    val hub = LocalHubColors.current
    val stepCount = RouteStep.listFromJson(rule.stepsJson).size
    OutlinedCard(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, hub.border),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = rule.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${rule.triggerType}  ·  $stepCount step(s)  ·  ${rule.runCount} runs",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            IconButton(onClick = onRun) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.cd_run_bridge),
                    tint = hub.live,
                )
            }
            Switch(checked = rule.enabled, onCheckedChange = onToggle)
        }
    }
}

@Composable
fun CompactTrafficRow(log: TrafficLogEntity, onClick: () -> Unit) {
    val hub = LocalHubColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, hub.borderSubtle),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DirectionBadge(log.direction)
                    Text(
                        text = log.method,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${log.sourceName} → ${log.targetName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${log.durationMs}ms",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = formatRelativeTime(log.timestampMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun QuickStartRow(
    label: String,
    done: Boolean,
    onClick: () -> Unit,
) {
    val hub = LocalHubColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = !done, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = if (done) "Completed" else "Pending",
            tint = if (done) hub.live else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (done) FontWeight.Normal else FontWeight.Medium,
            color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

