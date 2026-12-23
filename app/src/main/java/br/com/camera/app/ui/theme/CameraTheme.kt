package br.com.camera.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object CameraColors {
    val Obsidian = Color(0xFF090B0E)
    val SurfaceDark = Color(0xFF12161D)
    val SurfaceElevated = Color(0xFF1A202B)
    val GlassPill = Color(0xB80E1218)
    val GlassBorder = Color(0x28FFFFFF)

    val Amber = Color(0xFFF5B041)
    val AmberSoft = Color(0x33F5B041)
    val Emerald = Color(0xFF2ED573)
    val EmeraldSoft = Color(0x2E2ED573)
    val Cyan = Color(0xFF38BDF8)
    val CyanSoft = Color(0x2E38BDF8)
    val Danger = Color(0xFFFF5F56)

    val TextPrimary = Color(0xFFF4F6F9)
    val TextSecondary = Color(0xFFA7B0BE)
    val TextMuted = Color(0xFF6B7485)
}

private val DarkPalette = darkColorScheme(
    primary = CameraColors.Amber,
    onPrimary = Color(0xFF1A1200),
    secondary = CameraColors.Emerald,
    onSecondary = Color(0xFF042110),
    tertiary = CameraColors.Cyan,
    background = CameraColors.Obsidian,
    onBackground = CameraColors.TextPrimary,
    surface = CameraColors.SurfaceDark,
    onSurface = CameraColors.TextPrimary,
    surfaceVariant = CameraColors.SurfaceElevated,
    onSurfaceVariant = CameraColors.TextSecondary,
    error = CameraColors.Danger
)

@Composable
fun CameraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        content = content
    )
}
