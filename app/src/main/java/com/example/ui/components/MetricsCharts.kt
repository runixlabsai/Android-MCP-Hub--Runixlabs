package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.TrafficLogEntity
import com.example.protocol.QrPairingHelper
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors

data class LatencyPercentiles(
    val p50: Long,
    val p95: Long,
    val p99: Long,
    val series: List<Pair<Long, Boolean>>,
)

fun computeLatencyPercentiles(logs: List<TrafficLogEntity>): LatencyPercentiles {
    if (logs.isEmpty()) return LatencyPercentiles(0L, 0L, 0L, emptyList())
    val sorted = logs.map { it.durationMs }.sorted()
    fun pct(p: Double): Long {
        val idx = ((sorted.size - 1) * p).toInt().coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }
    val series = logs.take(24).reversed().map { it.durationMs to it.success }
    return LatencyPercentiles(pct(0.50), pct(0.95), pct(0.99), series)
}

@Composable
fun LatencyMetricsCard(
    logs: List<TrafficLogEntity>,
    modifier: Modifier = Modifier,
) {
    val hub = LocalHubColors.current
    val primary = MaterialTheme.colorScheme.primary
    val metrics = remember(logs) { computeLatencyPercentiles(logs) }

    Card(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, hub.border),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Latency & Throughput", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Rolling last ${metrics.series.size} frames",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PercentileBadge("p50", "${metrics.p50}ms", hub.live)
                    PercentileBadge("p95", "${metrics.p95}ms", hub.warn)
                    PercentileBadge("p99", "${metrics.p99}ms", if (metrics.p99 > 1000) hub.error else primary)
                }
            }

            if (metrics.series.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(92.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Waiting for message frames…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    val maxVal = (metrics.series.maxOfOrNull { it.first } ?: 10L).coerceAtLeast(10L).toFloat()
                    val count = metrics.series.size
                    val slotW = size.width / count.coerceAtLeast(1)
                    val barW = (slotW * 0.56f).coerceIn(4f, 18f)

                    // Subtle baseline grid
                    drawLine(
                        color = hub.borderSubtle,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                    drawLine(
                        color = hub.borderSubtle.copy(alpha = 0.5f),
                        start = Offset(0f, size.height * 0.5f),
                        end = Offset(size.width, size.height * 0.5f),
                        strokeWidth = 1.dp.toPx(),
                    )

                    val sparkPath = Path()
                    metrics.series.forEachIndexed { idx, (latMs, ok) ->
                        val norm = (latMs.toFloat() / maxVal).coerceIn(0.08f, 1f)
                        val barH = norm * size.height
                        val x = idx * slotW + (slotW - barW) / 2f
                        val y = size.height - barH
                        drawRoundRect(
                            color = (if (ok) primary else hub.error).copy(alpha = 0.45f),
                            topLeft = Offset(x, y),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(4f, 4f),
                        )
                        val cx = x + barW / 2f
                        if (idx == 0) sparkPath.moveTo(cx, y)
                        else sparkPath.lineTo(cx, y)
                    }
                    if (count > 1) {
                        drawPath(
                            path = sparkPath,
                            color = hub.live,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PercentileBadge(label: String, value: String, color: Color) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        Text(value, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun QrPairingDialog(
    port: Int,
    bootstrapToken: String,
    workspaceId: String,
    onDismiss: () -> Unit,
    onCopyPayload: (String, String) -> Unit,
) {
    val payload = remember(port, bootstrapToken, workspaceId) {
        QrPairingHelper.buildPairingPayload(port, bootstrapToken, workspaceId)
    }
    val qrBitmap = remember(payload) {
        QrPairingHelper.generateQrBitmap(payload, 520)?.asImageBitmap()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Instant QR Pairing") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (qrBitmap != null) {
                    Box(
                        modifier = Modifier
                            .size(210.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .padding(10.dp),
                    ) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = "Android-MCP-Hub--Runixlabs pairing QR code",
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Text(
                    "Scan from a companion CLI or mobile tool to pair with workspace '$workspaceId' on port $port. Expires in 10 min.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CodeBlockView(
                    title = "PAIRING PAYLOAD JSON",
                    code = prettyJson(payload),
                    onCopy = { onCopyPayload(payload, "Pairing payload") },
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        },
    )
}
