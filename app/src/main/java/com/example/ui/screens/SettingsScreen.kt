package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.protocol.HubConfigPortability
import com.example.ui.HubUiState
import com.example.ui.components.CodeBlockView
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors
import com.example.ui.theme.ThemePreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: HubUiState,
    onBack: () -> Unit,
    onUpdatePort: (Int) -> Unit,
    onToggleAutoStart: (Boolean) -> Unit,
    onToggleRequireApproval: (Boolean) -> Unit,
    onToggleRedactLogs: (Boolean) -> Unit,
    onToggleBiometricLock: (Boolean) -> Unit,
    onTogglePeriodicHealth: (Boolean, Long) -> Unit,
    onToggleSandboxGlobal: (Boolean) -> Unit,
    onToggleResponseCache: (Boolean) -> Unit,
    onToggleForegroundGateway: (Boolean) -> Unit,
    onRotateBootstrapToken: () -> Unit,
    onSetTheme: (ThemePreference) -> Unit,
    onOpenQrPairing: () -> Unit,
    onOpenMesh: () -> Unit,
    onOpenPolicies: () -> Unit,
    onOpenPerfLab: () -> Unit,
    onOpenAiGovernance: () -> Unit,
    onToggleAiWatchdog: (Boolean) -> Unit,
    onToggleSchemaValidation: (Boolean) -> Unit,
    onToggleSsrfShield: (Boolean) -> Unit,
    onToggleHedgedFailover: (Boolean) -> Unit,
    onOpenOAuthPkce: () -> Unit,
    onExportSignedWorkspace: () -> Unit,
    onPanicQuarantine: () -> Unit,
    onMintSessionToken: () -> Unit,
    onExportConfig: () -> Unit,
    onExportSignedAudit: () -> Unit,
    onExportOtlp: () -> Unit,
    onEncryptedBackup: () -> Unit,
    onEncryptedRestore: () -> Unit,
    onImportConfig: () -> Unit,
    onCopyText: (String, String) -> Unit,
    onMessage: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val hub = LocalHubColors.current
    var portInput by remember(state.settings.serverPort) { mutableStateOf(state.settings.serverPort.toString()) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onMessage(if (granted) "Health & security alerts enabled." else "Notification permission denied.")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Loopback Gateway Server & Background Health
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Loopback MCP Gateway", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = portInput,
                                onValueChange = { portInput = it.filter(Char::isDigit).take(5) },
                                label = { Text("127.0.0.1 Port") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = { portInput.toIntOrNull()?.let(onUpdatePort) },
                                modifier = Modifier.height(52.dp),
                            ) { Text("Apply") }
                        }
                        SettingToggleRow(
                            title = "Auto-start on launch",
                            subtitle = "Start loopback HTTP server when hub opens.",
                            checked = state.settings.autoStartServer,
                            onCheckedChange = onToggleAutoStart,
                        )
                        SettingToggleRow(
                            title = "Background health sweeps",
                            subtitle = "WorkManager checks trusted nodes every ${state.settings.healthCheckIntervalMinutes}m.",
                            checked = state.settings.periodicHealthEnabled,
                            onCheckedChange = { onTogglePeriodicHealth(it, state.settings.healthCheckIntervalMinutes) },
                        )
                        SettingToggleRow(
                            title = "Global Sandbox Responder",
                            subtitle = "Serve synthetic mock JSON for all remote plugins offline.",
                            checked = state.settings.sandboxGlobalMode,
                            onCheckedChange = onToggleSandboxGlobal,
                        )
                        SettingToggleRow(
                            title = "Always-on Foreground Gateway",
                            subtitle = "Persistent dataSync notification keeps loopback gateway alive.",
                            checked = state.settings.foregroundGatewayEnabled,
                            onCheckedChange = onToggleForegroundGateway,
                        )
                        SettingToggleRow(
                            title = "TTL LRU Cache & Single-Flight",
                            subtitle = "Deduplicate in-flight requests and cache idempotent calls.",
                            checked = state.settings.responseCacheEnabled,
                            onCheckedChange = onToggleResponseCache,
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            OutlinedButton(
                                onClick = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Enable Health & Approval Alerts")
                            }
                        }
                    }
                }
            }

            // 2. Hardware Security Vault, Biometrics & Redaction
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Zero-Trust Vault & Guardrails", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Plugin secrets and HMAC keys are encrypted at rest with Android Keystore AES-256-GCM.",
                            style = MaterialTheme.typography.bodySmall,
                            color = hub.live,
                        )
                        SettingToggleRow(
                            title = "Require manual plugin approval",
                            subtitle = "Hold new self-registered plugins in Pending Review.",
                            checked = state.settings.requireApprovalForEnrollment,
                            onCheckedChange = onToggleRequireApproval,
                        )
                        SettingToggleRow(
                            title = "Auto-redact secrets in logs",
                            subtitle = "Mask Bearer tokens, mcph_ keys, and HMAC secrets.",
                            checked = state.settings.redactLogs,
                            onCheckedChange = onToggleRedactLogs,
                        )
                        SettingToggleRow(
                            title = "Biometric gate for trust actions",
                            subtitle = "Require fingerprint/face check before approving or rotating keys.",
                            checked = state.settings.biometricLockEnabled,
                            onCheckedChange = onToggleBiometricLock,
                        )
                        Text("Master Bootstrap Enrollment Token", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = state.settings.bootstrapToken.ifBlank { "Generating…" },
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onCopyText(state.settings.bootstrapToken, "Bootstrap token") },
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy")
                            }
                            Button(
                                onClick = onRotateBootstrapToken,
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Rotate")
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenQrPairing,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Show Instant Pairing QR Code")
                        }
                        OutlinedButton(
                            onClick = onMintSessionToken,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Mint Short-Lived Session Token")
                        }
                        OutlinedButton(
                            onClick = onOpenOAuthPkce,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_oauth_pkce"),
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("OAuth 2.1 + PKCE Sign-In")
                        }
                        OutlinedButton(
                            onClick = onPanicQuarantine,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_panic_quarantine"),
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp), tint = hub.error)
                            Spacer(Modifier.width(6.dp))
                            Text("Panic Quarantine External Plugins", color = hub.error)
                        }
                    }
                }
            }

            // 2b. Mesh Federation & Zero-Trust Policy Engine
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Federation & Policy Governance", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onOpenMesh, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text("Mesh (${state.meshPeers.size})")
                            }
                            OutlinedButton(onClick = onOpenPolicies, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text("Policies (${state.policies.count { it.enabled }})")
                            }
                        }
                        Button(
                            onClick = onOpenPerfLab,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_open_perf_lab"),
                        ) {
                            Text("Performance & Resilience Lab")
                        }
                        Button(
                            onClick = onOpenAiGovernance,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_open_ai_gov"),
                        ) {
                            Text("AI Governance & Integration Engine")
                        }
                        SettingToggleRow(
                            title = "AI Autonomous Watchdog",
                            subtitle = "Auto-recalibrate on Z-score latency anomalies.",
                            checked = state.settings.aiAutonomousWatchdog,
                            onCheckedChange = onToggleAiWatchdog,
                        )
                        SettingToggleRow(
                            title = "JSON Schema Validation Gate",
                            subtitle = "Validate tool arguments locally before dispatch.",
                            checked = state.settings.schemaValidationEnabled,
                            onCheckedChange = onToggleSchemaValidation,
                        )
                        SettingToggleRow(
                            title = "SSRF Private-IP Shield",
                            subtitle = "Block metadata & link-local relay targets.",
                            checked = state.settings.ssrfShieldEnabled,
                            onCheckedChange = onToggleSsrfShield,
                        )
                        SettingToggleRow(
                            title = "Hedged Speculative Failover",
                            subtitle = "Race failover mesh peer when primary stalls.",
                            checked = state.settings.hedgedFailoverEnabled,
                            onCheckedChange = onToggleHedgedFailover,
                        )
                    }
                }
            }

            // 3. Appearance
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Theme Mode", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemePreference.entries.forEach { pref ->
                                FilterChip(
                                    selected = state.settings.themePreference == pref,
                                    onClick = { onSetTheme(pref) },
                                    label = { Text(pref.name.lowercase().replaceFirstChar { it.uppercase() }) },
                                )
                            }
                        }
                    }
                }
            }

            // 4. Config Import / Export & Signed Audit Bundle
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Portability & Compliance Audit", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Export/import plugins and routing rules as JSON, or save an HMAC-SHA256 signed redacted audit bundle.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onExportConfig, modifier = Modifier.weight(1f).height(48.dp)) {
                                Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Export")
                            }
                            OutlinedButton(onClick = onImportConfig, modifier = Modifier.weight(1f).height(48.dp)) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import")
                            }
                        }
                        OutlinedButton(onClick = onExportSignedAudit, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export Signed Audit Bundle")
                        }
                        OutlinedButton(onClick = onExportSignedWorkspace, modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_signed_workspace")) {
                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export Signed Workspace Bundle")
                        }
                        OutlinedButton(onClick = onExportOtlp, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export OpenTelemetry Traces (OTLP)")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onEncryptedBackup, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text("Encrypted Backup")
                            }
                            OutlinedButton(onClick = onEncryptedRestore, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text("Restore Backup")
                            }
                        }
                    }
                }
            }

            // 5. Integration Snippets
            item {
                val desktopSnippet = HubConfigPortability.buildDesktopMcpServersSnippet(
                    state.settings.serverPort,
                    state.settings.bootstrapToken,
                )
                CodeBlockView(
                    title = "DESKTOP CLIENT mcpServers CONFIG",
                    code = desktopSnippet,
                    onCopy = { onCopyText(desktopSnippet, "mcpServers snippet") },
                )
            }
            item {
                val deepLinkGuide = """
                    # Register external app manifest
                    mcphub://register?manifestUrl=https://app.example.com/mcp-plugin.json

                    # Invoke a tool via deep link
                    mcphub://call?tool=hub_core.echo&args={"message":"hi"}

                    # Run a configured routing rule
                    mcphub://route?id=route_telemetry_snapshot
                """.trimIndent()
                CodeBlockView(
                    title = "ANDROID DEEP LINK & INTENT PROTOCOL",
                    code = deepLinkGuide,
                    onCopy = { onCopyText(deepLinkGuide, "Deep link guide") },
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(
                        "Replay protection (X-Hub-Nonce + X-Hub-Timestamp) and sliding-window rate limits protect /mcp.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, hub.border),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth().testTag("about_privacy_card"),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "About, Privacy & Compliance · v${com.example.BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "• Local Storage: Plugins, routing rules, policies, KV entries, and logs are stored locally on-device and excluded from Android Auto Backup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "• Optional AI Governance: Hub metadata and anonymized connection metrics are sent via Firebase AI Logic only when you run AI Analysis, Chat, or Studio builders.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "• Transport Security: HTTPS is enforced for all external hosts; cleartext HTTP is restricted strictly to loopback addresses (localhost / 127.0.0.1).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "• Foreground Gateway: When enabled, uses Android dataSync foreground service solely to keep your local loopback /mcp endpoint responsive.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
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
