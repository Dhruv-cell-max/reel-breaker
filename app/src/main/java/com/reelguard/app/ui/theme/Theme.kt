package com.reelguard.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.reelguard.app.data.ThemeMode

// All text/background pairs below meet WCAG AA contrast.
private val Light = lightColorScheme(
    primary = Color(0xFF0F5E59),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDEBE5),
    onPrimaryContainer = Color(0xFF00201D),
    secondary = Color(0xFF45615D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE9E6),
    onSecondaryContainer = Color(0xFF05201C),
    background = Color(0xFFF6F8F7),
    onBackground = Color(0xFF171D1C),
    surface = Color(0xFFF6F8F7),
    onSurface = Color(0xFF171D1C),
    surfaceVariant = Color(0xFFE3EAE8),
    onSurfaceVariant = Color(0xFF3F4947),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEEF3F1),
    surfaceContainerHighest = Color(0xFFE6ECEA),
    outline = Color(0xFF6F7977),
    outlineVariant = Color(0xFFCBD3D1),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7FE0CF),
    onPrimary = Color(0xFF003732),
    primaryContainer = Color(0xFF12504B),
    onPrimaryContainer = Color(0xFFC3F5EA),
    secondary = Color(0xFFB1CCC6),
    onSecondary = Color(0xFF1C3531),
    secondaryContainer = Color(0xFF2B403C),
    onSecondaryContainer = Color(0xFFCDE8E2),
    background = Color(0xFF0E1514),
    onBackground = Color(0xFFDFE4E2),
    surface = Color(0xFF0E1514),
    onSurface = Color(0xFFDFE4E2),
    surfaceVariant = Color(0xFF26302E),
    onSurfaceVariant = Color(0xFFBEC9C6),
    surfaceContainerLowest = Color(0xFF0A100F),
    surfaceContainerLow = Color(0xFF151D1C),
    surfaceContainer = Color(0xFF182120),
    surfaceContainerHigh = Color(0xFF222B2A),
    surfaceContainerHighest = Color(0xFF2D3635),
    outline = Color(0xFF899391),
    outlineVariant = Color(0xFF3A4543),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

@Immutable
data class StatusColors(val good: Color, val caution: Color, val stop: Color)

private val LightStatus = StatusColors(good = Color(0xFF0F766E), caution = Color(0xFF8A5A00), stop = Color(0xFFA63A2B))
private val DarkStatus = StatusColors(good = Color(0xFF7FE0CF), caution = Color(0xFFFFC46B), stop = Color(0xFFFFB4A6))

val LocalStatusColors = staticCompositionLocalOf { LightStatus }

private val AppTypography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontWeight = FontWeight.Light, letterSpacing = (-1).sp),
        displayMedium = displayMedium.copy(fontWeight = FontWeight.Light, letterSpacing = (-0.5).sp),
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Spacing scale used everywhere. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp
    val xxl = 48.dp
}

fun ThemeMode.isDark(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun ReelGuardTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    dark: Boolean = mode.isDark(isSystemInDarkTheme()),
    content: @Composable () -> Unit,
) {
    val colors: ColorScheme = if (dark) Dark else Light
    CompositionLocalProvider(LocalStatusColors provides if (dark) DarkStatus else LightStatus) {
        MaterialTheme(colorScheme = colors, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
