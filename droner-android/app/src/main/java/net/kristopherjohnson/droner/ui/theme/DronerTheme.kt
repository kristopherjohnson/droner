package net.kristopherjohnson.droner.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object DronerColors {
    val Background = Color(0xFF0E0E13)
    val Surface = Color(0xFF1B1B22)
    val SurfaceElevated = Color(0xFF25252F)
    val AccidentalKey = Color(0xFF13131A)
    val Accent = Color(0xFFE0994D)
    val AccentGlow = Color(0xFFF2AD5C)
    val StopRed = Color(0xFFD15752)
    val Border = Color.White.copy(alpha = 0.08f)
    val SecondaryText = Color.White.copy(alpha = 0.62f)
}

private val DronerDarkColorScheme = darkColorScheme(
    primary = DronerColors.Accent,
    onPrimary = Color.Black,
    secondary = DronerColors.AccentGlow,
    background = DronerColors.Background,
    onBackground = Color.White,
    surface = DronerColors.Surface,
    onSurface = Color.White,
    surfaceVariant = DronerColors.SurfaceElevated,
    onSurfaceVariant = DronerColors.SecondaryText,
    error = DronerColors.StopRed
)

@Composable
fun DronerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DronerDarkColorScheme,
        content = content
    )
}
