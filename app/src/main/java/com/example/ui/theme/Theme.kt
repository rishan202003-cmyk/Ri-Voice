package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val RiDarkColorScheme = darkColorScheme(
    primary = CyanAccent,
    onPrimary = OnCyan,
    primaryContainer = CyanMuted,
    onPrimaryContainer = CyanAccent,
    secondary = GoldAccent,
    onSecondary = OnGold,
    secondaryContainer = GoldMuted,
    onSecondaryContainer = GoldAccent,
    tertiary = EmeraldOk,
    onTertiary = OnCyan,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateSurfaceHigh,
    surfaceContainerHigh = SlateSurfaceHigher,
    outline = HairlineBorder,
    outlineVariant = HairlineBorder,
    error = RoseWarn,
    errorContainer = RoseMuted,
    onErrorContainer = RoseWarn
)

private val RiShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RiVoiceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RiDarkColorScheme,
        typography = Typography,
        shapes = RiShapes,
        content = content
    )
}
