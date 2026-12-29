package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.model.RouteStep
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalHubColors
import kotlin.math.roundToInt

/**
 * Interactive pan/zoom/draggable node-graph flow canvas displaying a routing rule's
 * trigger, sequential steps, conditional branches, and parallel fan-out groups.
 */
@Composable
fun VisualFlowCanvas(
    triggerLabel: String,
    steps: List<RouteStep>,
    driftedTools: Set<String>,
    onNodeTap: (RouteStep) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hub = LocalHubColors.current
    val primary = MaterialTheme.colorScheme.primary
    var scale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { androidx.compose.runtime.mutableStateOf(Offset.Zero) }

    // Node positions in canvas coordinates (px-independent logical offsets)
    val nodePositions = remember(steps.map { it.id }) {
        mutableStateMapOf<String, Offset>().apply {
            put("trigger", Offset(30f, 110f))
            steps.forEachIndexed { idx, step ->
                val x = 230f + idx * 210f
                val y = if (step.parallelGroup > 0) 40f + ((idx % 2) * 140f) else 110f
                put(step.id, Offset(x, y))
            }
        }
    }

    val transition = rememberInfiniteTransition(label = "flow_anim")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "flow_t",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(290.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, hub.border, RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(0.6f, 1.8f)
                    panOffset += pan
                }
            },
    ) {
        // Inner transformed canvas for edges & draggable cards
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = panOffset.x,
                    translationY = panOffset.y,
                ),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Draw subtle engineering dot grid
                val gridStep = 40f
                var gx = -400f
                while (gx < 1800f) {
                    var gy = -200f
                    while (gy < 800f) {
                        drawCircle(color = hub.borderSubtle.copy(alpha = 0.45f), radius = 1.5f, center = Offset(gx, gy))
                        gy += gridStep
                    }
                    gx += gridStep
                }

                // Draw Bezier edges between consecutive nodes
                val triggerPos = (nodePositions["trigger"] ?: Offset(30f, 110f)) + Offset(130f, 36f)
                steps.forEachIndexed { idx, step ->
                    val end = (nodePositions[step.id] ?: Offset(240f, 110f)) + Offset(0f, 36f)
                    val start = if (idx == 0) {
                        triggerPos
                    } else if (step.parallelGroup > 0 && steps[idx - 1].parallelGroup == step.parallelGroup) {
                        // Connect fan-out siblings to the preceding node before the group
                        val beforeIdx = (idx - 2).coerceAtLeast(-1)
                        if (beforeIdx < 0) triggerPos
                        else (nodePositions[steps[beforeIdx].id] ?: Offset.Zero) + Offset(150f, 36f)
                    } else {
                        (nodePositions[steps[idx - 1].id] ?: Offset.Zero) + Offset(150f, 36f)
                    }

                    val edgeColor = when {
                        driftedTools.contains("${step.targetPluginId}.${step.targetToolName}") -> hub.warn
                        step.conditionContains.isNotBlank() -> hub.bridge
                        step.parallelGroup > 0 -> hub.live
                        else -> primary
                    }
                    val midX = (start.x + end.x) / 2f
                    val path = Path().apply {
                        moveTo(start.x, start.y)
                        cubicTo(midX, start.y, midX, end.y, end.x, end.y)
                    }
                    drawPath(
                        path = path,
                        color = edgeColor.copy(alpha = 0.7f),
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = if (step.conditionContains.isNotBlank()) PathEffect.dashPathEffect(floatArrayOf(10f, 6f)) else null,
                        ),
                    )
                    // Animated packet along cubic approximation
                    val t = (pulse + idx * 0.25f) % 1f
                    val px = start.x + (end.x - start.x) * t
                    val py = start.y + (end.y - start.y) * t
                    drawCircle(color = edgeColor, radius = 4.dp.toPx(), center = Offset(px, py))
                }
            }

            // Trigger Node (draggable)
            val trigPos = nodePositions["trigger"] ?: Offset(30f, 110f)
            Surface(
                color = hub.bridgeContainer,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, hub.bridge),
                modifier = Modifier
                    .offset { IntOffset(trigPos.x.roundToInt(), trigPos.y.roundToInt()) }
                    .width(130.dp)
                    .pointerInput("trigger") {
                        detectDragGestures { change, drag ->
                            change.consume()
                            nodePositions["trigger"] = (nodePositions["trigger"] ?: Offset.Zero) + drag
                        }
                    },
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("TRIGGER", style = MaterialTheme.typography.labelSmall, color = hub.bridge, fontWeight = FontWeight.Bold)
                    Text(triggerLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // Step Nodes (draggable + tappable)
            steps.forEachIndexed { idx, step ->
                val pos = nodePositions[step.id] ?: Offset(230f + idx * 210f, 110f)
                val fullRef = "${step.targetPluginId}.${step.targetToolName}"
                val drifted = driftedTools.contains(fullRef)
                val borderColor = when {
                    drifted -> hub.warn
                    step.conditionContains.isNotBlank() -> hub.bridge
                    step.parallelGroup > 0 -> hub.live
                    else -> primary
                }
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, borderColor),
                    modifier = Modifier
                        .offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
                        .width(150.dp)
                        .pointerInput(step.id) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                nodePositions[step.id] = (nodePositions[step.id] ?: Offset.Zero) + drag
                            }
                        }
                        .clickable { onNodeTap(step) },
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("STEP ${idx + 1}", style = MaterialTheme.typography.labelSmall, color = borderColor, fontWeight = FontWeight.Bold)
                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (drifted) hub.warn else hub.live))
                        }
                        Text(
                            text = step.targetToolName,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = buildString {
                            if (step.conditionContains.isNotBlank()) append("IF ")
                            if (step.parallelGroup > 0) append("∥G${step.parallelGroup} ")
                            if (step.maxRetries > 0) append("↻${step.maxRetries}")
                            if (isEmpty()) append(step.targetPluginId)
                        }
                        Text(meta, style = MaterialTheme.typography.labelSmall, color = if (drifted) hub.warn else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }

        // Controls overlay
        Row(
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Drag · Pinch · Tap node",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 4.dp),
            )
            IconButton(
                onClick = {
                    scale = 1f
                    panOffset = Offset.Zero
                },
            ) {
                Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Reset flow view", tint = primary, modifier = Modifier.size(20.dp))
            }
        }
    }
}
