package hu.leicar4.bt.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class LeicaPalette(
    val bgRoot: Color,
    val bgSurface: Color,
    val bgElevated: Color,
    val bgDial: Color,
    val borderSubtle: Color,
    val borderBrass: Color,
    val leicaRed: Color,
    val ledRed: Color,
    val brass: Color,
    val emerald: Color,
    val sky: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color
)

val ClassicLeicaPalette = LeicaPalette(
    bgRoot = Color(0xFF100F0E),       // Matte vulcanite black
    bgSurface = Color(0xFF1A1816),    // Machined gunmetal card
    bgElevated = Color(0xFF25221E),   // Raised metal control
    bgDial = Color(0xFF131110),       // Deep engraved dial slot
    borderSubtle = Color(0xFF3A342E), // Soft bronze hairline
    borderBrass = Color(0xFF736452),  // Machined brass/titanium rim
    leicaRed = Color(0xFFC81D25),     // Classic Leica badge red
    ledRed = Color(0xFFFF3B2F),       // Viewfinder 7-seg LED red
    brass = Color(0xFFE0A82E),        // Warm engraved yellow/brass
    emerald = Color(0xFF22A06B),      // Meter OK green
    sky = Color(0xFF60A5FA),          // Info accent
    textPrimary = Color(0xFFF2EDE2),  // Engraved warm cream
    textSecondary = Color(0xFFA89F91),// Muted warm silver
    textMuted = Color(0xFF70685D)     // Subtle engraving
)

val NightRedPalette = LeicaPalette(
    bgRoot = Color(0xFF0A0203),
    bgSurface = Color(0xFF160507),
    bgElevated = Color(0xFF24090C),
    bgDial = Color(0xFF0F0304),
    borderSubtle = Color(0xFF471217),
    borderBrass = Color(0xFF7A1C24),
    leicaRed = Color(0xFFB31921),
    ledRed = Color(0xFFFF3B2F),
    brass = Color(0xFFD94A38),
    emerald = Color(0xFFD9534F),
    sky = Color(0xFFC84B4B),
    textPrimary = Color(0xFFE8A0A0),
    textSecondary = Color(0xFFA66060),
    textMuted = Color(0xFF6E3A3A)
)

val LocalLeicaPalette = staticCompositionLocalOf { ClassicLeicaPalette }

@Composable
fun LeicaR4Theme(
    nightMode: Boolean,
    content: @Composable () -> Unit
) {
    val palette = if (nightMode) NightRedPalette else ClassicLeicaPalette
    val colorScheme = darkColorScheme(
        primary = palette.leicaRed,
        onPrimary = Color.White,
        secondary = palette.brass,
        onSecondary = Color(0xFF100F0E),
        background = palette.bgRoot,
        onBackground = palette.textPrimary,
        surface = palette.bgSurface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.bgElevated,
        onSurfaceVariant = palette.textSecondary,
        outline = palette.borderSubtle
    )

    CompositionLocalProvider(LocalLeicaPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
