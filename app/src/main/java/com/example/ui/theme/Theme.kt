package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val BaatCheetDarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color(0xFF042119),
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = EmeraldOnContainerDark,
    secondary = ReadTickBlue,
    onSecondary = ObsidianBackground,
    secondaryContainer = SlateHighlight,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = LockAmber,
    onTertiary = ObsidianBackground,
    tertiaryContainer = LockAmberContainer,
    onTertiaryContainer = LockAmber,
    background = ObsidianBackground,
    onBackground = TextPrimaryDark,
    surface = SlateSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateElevated,
    surfaceContainerHigh = SlateHighlight,
    surfaceContainerHighest = Color(0xFF34454F),
    outline = Color(0xFF3B4A54),
    outlineVariant = DividerDark,
    error = CallRed,
    onError = Color.White
)

private val BaatCheetLightColorScheme = lightColorScheme(
    primary = TealLightPrimary,
    onPrimary = Color.White,
    primaryContainer = OutgoingBubbleLight,
    onPrimaryContainer = TextPrimaryLight,
    secondary = EmeraldPrimary,
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = TextPrimaryLight,
    tertiary = Color(0xFF9C6D00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFF3CC),
    onTertiaryContainer = Color(0xFF5D4000),
    background = LightBackground,
    onBackground = TextPrimaryLight,
    surface = LightBackground,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = LightBackground,
    surfaceContainerLow = Color(0xFFF7F8FA),
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFE9EDEF),
    surfaceContainerHighest = Color(0xFFDCE1E5),
    outline = Color(0xFFB5C0C6),
    outlineVariant = DividerLight,
    error = Color(0xFFD32F2F),
    onError = Color.White
)

private val BaatCheetShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun BaatCheetTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) BaatCheetDarkColorScheme else BaatCheetLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        androidx.compose.runtime.LaunchedEffect(darkTheme) {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = BaatCheetTypography,
        shapes = BaatCheetShapes,
        content = content
    )
}
