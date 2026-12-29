package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PluginEntity
import com.example.data.model.ConnectionStatus
import com.example.data.model.TrafficDirection
import com.example.data.model.TransportType
import com.example.data.model.TrustStatus
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun StatusPill(
    label: String,
    color: Color,
    containerColor: Color,
    showDot: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(color),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun TransportBadge(transportRaw: String, modifier: Modifier = Modifier) {
    val hub = LocalHubColors.current
    val transport = runCatching { TransportType.valueOf(transportRaw) }.getOrDefault(TransportType.STREAMABLE_HTTP)
    val (fg, bg) = when (transport) {
        TransportType.LOCAL_BUILTIN -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        TransportType.STREAMABLE_HTTP -> hub.live to hub.liveContainer
        TransportType.HTTP_SSE -> hub.warn to hub.warnContainer
        TransportType.WEBSOCKET -> hub.bridge to hub.bridgeContainer
        TransportType.REST_ADAPTER -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.surfaceContainerHighest
        TransportType.ANDROID_INTENT -> hub.bridge to hub.bridgeContainer
    }
    StatusPill(
        label = transport.badge,
        color = fg,
        containerColor = bg,
        showDot = false,
        modifier = modifier,
    )
}

@Composable
fun TrustBadge(trustRaw: String, modifier: Modifier = Modifier) {
    val hub = LocalHubColors.current
    val trust = runCatching { TrustStatus.valueOf(trustRaw) }.getOrDefault(TrustStatus.PENDING_REVIEW)
    val (fg, bg, icon) = when (trust) {
        TrustStatus.TRUSTED -> Triple(hub.live, hub.liveContainer, Icons.Rounded.VerifiedUser)
        TrustStatus.PENDING_REVIEW -> Triple(hub.warn, hub.warnContainer, Icons.Rounded.GppMaybe)
        TrustStatus.QUARANTINED -> Triple(hub.warn, hub.warnContainer, Icons.Rounded.WarningAmber)
        TrustStatus.REVOKED -> Triple(hub.error, hub.errorContainer, Icons.Rounded.GppBad)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = stringResource(R.string.cd_security_badge),
                tint = fg,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = trust.label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun DirectionBadge(directionRaw: String) {
    val hub = LocalHubColors.current
    val dir = runCatching { TrafficDirection.valueOf(directionRaw) }.getOrDefault(TrafficDirection.INTERNAL)
    val (fg, bg) = when (dir) {
        TrafficDirection.INBOUND -> hub.live to hub.liveContainer
        TrafficDirection.OUTBOUND -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        TrafficDirection.ROUTE -> hub.bridge to hub.bridgeContainer
        TrafficDirection.INTERNAL -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceContainerHighest
    }
    StatusPill(label = dir.label, color = fg, containerColor = bg, showDot = false)
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 12.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
fun CodeBlockView(
    title: String,
    code: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hub = LocalHubColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(hub.codeBackground)
            .border(1.dp, hub.borderSubtle, RoundedCornerShape(12.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.04f))
                .padding(start = 12.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onCopy) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.cd_copy_payload),
                    tint = Color(0xFF67E8F9),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Text(
            text = code,
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFE2E8F0),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

@Composable
fun HealthGaugeArc(
    score: Int,
    statusLabel: String,
    size: Dp = 108.dp,
) {
    val hub = LocalHubColors.current
    val animatedSweep by animateFloatAsState(
        targetValue = (score.coerceIn(0, 100) / 100f) * 260f,
        animationSpec = tween(durationMillis = 550),
        label = "health_sweep",
    )
    val gaugeColor = when {
        score >= 88 -> hub.live
        score >= 65 -> hub.warn
        else -> hub.error
    }
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size),
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            val strokeWidth = 10.dp.toPx()
            val arcSize = Size(this.size.width, this.size.height)
            drawArc(
                color = trackColor,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = Offset.Zero,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            drawArc(
                color = gaugeColor,
                startAngle = 140f,
                sweepAngle = animatedSweep,
                useCenter = false,
                topLeft = Offset.Zero,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$score",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = gaugeColor,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun HubTopologyCanvas(
    plugins: List<PluginEntity>,
    serverRunning: Boolean,
    modifier: Modifier = Modifier,
) {
    val hub = LocalHubColors.current
    val primary = MaterialTheme.colorScheme.primary
    val borderSubtle = hub.borderSubtle
    val live = hub.live
    val warn = hub.warn
    val err = hub.error
    val bridge = hub.bridge
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHighest

    val transition = rememberInfiniteTransition(label = "topology_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_t",
    )

    val visibleNodes = plugins.take(8)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, borderSubtle, RoundedCornerShape(16.dp)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val rx = (size.width * 0.36f).coerceAtLeast(60f)
            val ry = (size.height * 0.34f).coerceAtLeast(45f)

            // Subtle architectural orbit rings
            drawCircle(
                color = borderSubtle.copy(alpha = 0.7f),
                radius = minOf(rx, ry) * 0.95f,
                center = center,
                style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))),
            )
            drawCircle(
                color = primary.copy(alpha = if (serverRunning) 0.14f else 0.05f),
                radius = 40.dp.toPx() + (pulse * 12.dp.toPx()),
                center = center,
            )

            // Draw spoke edges and animated data packet pulses
            visibleNodes.forEachIndexed { idx, plugin ->
                val angle = (2.0 * PI * idx / visibleNodes.size.coerceAtLeast(1)) - (PI / 2.0)
                val nodeOffset = Offset(
                    x = center.x + (cos(angle) * rx).toFloat(),
                    y = center.y + (sin(angle) * ry).toFloat(),
                )
                val isTrusted = plugin.trustStatus == TrustStatus.TRUSTED.name
                val isErr = plugin.connectionStatus == ConnectionStatus.ERROR.name
                val isPending = plugin.trustStatus == TrustStatus.PENDING_REVIEW.name
                val lineColor = when {
                    isErr -> err
                    isPending -> warn
                    plugin.transport == TransportType.ANDROID_INTENT.name -> bridge
                    plugin.connectionStatus == ConnectionStatus.CONNECTED.name && isTrusted -> live
                    isTrusted -> primary
                    else -> borderSubtle
                }

                drawLine(
                    color = lineColor.copy(alpha = 0.45f),
                    start = center,
                    end = nodeOffset,
                    strokeWidth = 2.dp.toPx(),
                )

                if (serverRunning && isTrusted && !isErr) {
                    val t = (pulse + idx * 0.17f) % 1f
                    val packetPos = Offset(
                        x = nodeOffset.x + (center.x - nodeOffset.x) * t,
                        y = nodeOffset.y + (center.y - nodeOffset.y) * t,
                    )
                    drawCircle(color = lineColor, radius = 3.5.dp.toPx(), center = packetPos)
                }

                // Satellite node circle
                drawCircle(color = surfaceHigh, radius = 14.dp.toPx(), center = nodeOffset)
                drawCircle(
                    color = lineColor,
                    radius = 14.dp.toPx(),
                    center = nodeOffset,
                    style = Stroke(width = 2.dp.toPx()),
                )
                drawCircle(color = lineColor, radius = 4.5.dp.toPx(), center = nodeOffset)
            }

            // Central MCP Master Core hexagon-styled hub circle
            drawCircle(
                color = if (serverRunning) primary.copy(alpha = 0.25f) else surfaceHigh,
                radius = 28.dp.toPx(),
                center = center,
            )
            drawCircle(
                color = if (serverRunning) primary else warn,
                radius = 22.dp.toPx(),
                center = center,
                style = Stroke(width = 2.5.dp.toPx()),
            )
            drawCircle(
                color = if (serverRunning) live else warn,
                radius = 7.dp.toPx(),
                center = center,
            )
        }

        // Crisp center label
        Text(
            text = if (serverRunning) "HUB CORE" else "STANDBY",
            style = MaterialTheme.typography.labelSmall,
            color = if (serverRunning) primary else warn,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
        )
    }
}

fun prettyJson(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "{}"
    return runCatching {
        when {
            trimmed.startsWith("{") -> JSONObject(trimmed).toString(2)
            trimmed.startsWith("[") -> JSONArray(trimmed).toString(2)
            else -> trimmed
        }
    }.getOrDefault(trimmed)
}

fun formatUptime(seconds: Long): String {
    if (seconds <= 0L) return "0s"
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return when {
        h > 0 -> "${h}h ${m}m"
        m > 0 -> "${m}m ${s}s"
        else -> "${s}s"
    }
}

fun formatRelativeTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "never"
    val diffSec = ((System.currentTimeMillis() - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 5 -> "just now"
        diffSec < 60 -> "${diffSec}s ago"
        diffSec < 3600 -> "${diffSec / 60}m ago"
        diffSec < 86400 -> "${diffSec / 3600}h ago"
        else -> "${diffSec / 86400}d ago"
    }
}
