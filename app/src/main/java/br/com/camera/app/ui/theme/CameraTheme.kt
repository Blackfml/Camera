package br.com.camera.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

object CameraShapes {
    val Pill = RoundedCornerShape(50)
    val Card = RoundedCornerShape(18.dp)
    val Control = RoundedCornerShape(12.dp)
    val Small = RoundedCornerShape(8.dp)
}

private val CameraMaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

private val CameraTypography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 15.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 10.sp, letterSpacing = 0.4.sp)
)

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
        shapes = CameraMaterialShapes,
        typography = CameraTypography,
        content = content
    )
}
