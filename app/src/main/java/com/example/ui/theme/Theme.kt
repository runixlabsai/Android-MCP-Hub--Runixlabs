package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class HubSemanticColors(
    val live: Color,
    val liveContainer: Color,
    val warn: Color,
    val warnContainer: Color,
    val bridge: Color,
    val bridgeContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val border: Color,
    val borderSubtle: Color,
    val codeBackground: Color,
)

private val DarkSemanticColors = HubSemanticColors(
    live = EmeraldLive,
    liveContainer = EmeraldContainerDark,
    warn = AmberWarn,
    warnContainer = AmberContainerDark,
    bridge = VioletBridge,
    bridgeContainer = VioletContainerDark,
    error = CoralError,
    errorContainer = CoralContainerDark,
    border = SlateBorder,
    borderSubtle = SlateBorderSubtle,
    codeBackground = Color(0xFF070B12),
)

private val LightSemanticColors = HubSemanticColors(
    live = EmeraldDark,
    liveContainer = Color(0xFFD1FAE5),
    warn = AmberDark,
    warnContainer = Color(0xFFFEF3C7),
    bridge = VioletDark,
    bridgeContainer = Color(0xFFEDE9FE),
    error = CoralDark,
    errorContainer = Color(0xFFFFE4E6),
    border = LightBorder,
    borderSubtle = Color(0xFFE2E8F0),
    codeBackground = Color(0xFF0F172A),
)

val LocalHubColors = staticCompositionLocalOf { DarkSemanticColors }

private val DarkColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = OnCyanDark,
    primaryContainer = CyanContainerDark,
    onPrimaryContainer = CyanBright,
    secondary = VioletBridge,
    onSecondary = Color(0xFF1E1338),
    secondaryContainer = VioletContainerDark,
    onSecondaryContainer = Color(0xFFDDD6FE),
    tertiary = EmeraldLive,
    onTertiary = Color(0xFF04261B),
    tertiaryContainer = EmeraldContainerDark,
    onTertiaryContainer = Color(0xFFA7F3D0),
    error = CoralError,
    onError = Color(0xFF3A0613),
    errorContainer = CoralContainerDark,
    onErrorContainer = Color(0xFFFECDD3),
    background = ObsidianCanvas,
    onBackground = InkPrimary,
    surface = SlateSurface,
    onSurface = InkPrimary,
    surfaceVariant = SlateSurfaceHigh,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = Color(0xFF0F1522),
    surfaceContainer = SlateSurface,
    surfaceContainerHigh = SlateSurfaceHigh,
    surfaceContainerHighest = SlateSurfaceHighest,
    outline = SlateBorder,
    outlineVariant = SlateBorderSubtle,
)

private val LightColorScheme = lightColorScheme(
    primary = CyanDeep,
    onPrimary = Color.White,
    primaryContainer = CyanContainerLight,
    onPrimaryContainer = Color(0xFF083344),
    secondary = VioletDark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = Color(0xFF2E1065),
    tertiary = EmeraldDark,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    error = CoralDark,
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF881337),
    background = LightCanvas,
    onBackground = LightInkPrimary,
    surface = LightSurface,
    onSurface = LightInkPrimary,
    surfaceVariant = LightSurfaceHigh,
    onSurfaceVariant = LightInkSecondary,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurfaceHigh,
    surfaceContainerHighest = LightSurfaceHighest,
    outline = LightBorder,
    outlineVariant = Color(0xFFE2E8F0),
)

val McpShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

enum class ThemePreference { DARK, LIGHT, SYSTEM }

@Composable
fun McpHubTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semantic = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalHubColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = McpTypography,
            shapes = McpShapes,
            content = content,
        )
    }
}
