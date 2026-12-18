package com.autoroid.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Refined Obsidian Dark & Titanium-Emerald Palette
val CyberCyan = Color(0xFF2DD4BF)      // Soft refined teal accent
val ElectricBlue = Color(0xFF38BDF8)   // Clean sky-slate secondary
val NeonGreen = Color(0xFF10B981)      // Precision emerald accent
val NeonPurple = Color(0xFFA78BFA)     // Muted lavender accent
val NeonRed = Color(0xFFEF4444)        // Crisp crimson alert
val AmberWarn = Color(0xFFF59E0B)      // Refined warm amber

val DeepBackground = Color(0xFF07090D) // True OLED obsidian base
val DarkSurface = Color(0xFF0E1218)    // Elevated matte slate
val CardSurface = Color(0xFF131820)    // Clean obsidian card surface
val CardBorder = Color(0xFF212936)     // Subtle titanium hairline border
val GlassSurface = Color(0xD910151D)   // Translucent obsidian glass
val GlassBorder = Color(0x3334D399)    // Delicate emerald-titanium sheen
val GlassCardBorder = Color(0x2E10B981)

val TextPrimary = Color(0xFFF8FAFC)    // Crisp titanium white
val TextSecondary = Color(0xFF94A3B8)  // Balanced slate grey
val TextMuted = Color(0xFF64748B)      // Subtle muted label

// Refined Gradients
val CyberCyanGradient = Brush.horizontalGradient(
    listOf(NeonGreen, CyberCyan)
)

val NeonGreenGradient = Brush.horizontalGradient(
    listOf(Color(0xFF059669), NeonGreen)
)

val PurpleCyanGradient = Brush.horizontalGradient(
    listOf(ElectricBlue, CyberCyan)
)

val CardGlassGradient = Brush.verticalGradient(
    listOf(Color(0xFF161C26), Color(0xFF10151C))
)

val FloatingBarGradient = Brush.verticalGradient(
    listOf(Color(0xF0151B24), Color(0xFA0C1017))
)

private val DarkColorScheme = darkColorScheme(
    primary = CyberCyan,
    onPrimary = Color(0xFF041311),
    secondary = NeonGreen,
    onSecondary = Color(0xFF041311),
    tertiary = ElectricBlue,
    onTertiary = Color(0xFF04101A),
    error = NeonRed,
    onError = Color.White,
    background = DeepBackground,
    onBackground = TextPrimary,
    surface = DarkSurface,
    onSurface = TextPrimary,
    surfaceVariant = CardSurface,
    onSurfaceVariant = TextSecondary,
    outline = CardBorder
)

@Composable
fun AutoroidTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}
