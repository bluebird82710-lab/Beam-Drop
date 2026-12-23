package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class BeamDropSemanticColors(
    val verified: Color,
    val verifiedContainer: Color,
    val onVerifiedContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val subtleBorder: Color,
    val cardElevated: Color
)

private val DarkSemanticColors = BeamDropSemanticColors(
    verified = EmeraldVerified,
    verifiedContainer = EmeraldContainer,
    onVerifiedContainer = OnEmeraldContainer,
    warning = AmberWarning,
    warningContainer = AmberContainer,
    onWarningContainer = OnAmberContainer,
    subtleBorder = SlateOutlineSoft,
    cardElevated = SlateSurfaceHigh
)

private val LightSemanticColors = BeamDropSemanticColors(
    verified = EmeraldLight,
    verifiedContainer = EmeraldContainerLight,
    onVerifiedContainer = EmeraldLight,
    warning = AmberLight,
    warningContainer = AmberContainerLight,
    onWarningContainer = AmberLight,
    subtleBorder = LightOutlineSoft,
    cardElevated = LightSurfaceHigh
)

val LocalBeamDropColors = staticCompositionLocalOf { DarkSemanticColors }

private val DarkColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = OnCyanPrimary,
    primaryContainer = CyanContainer,
    onPrimaryContainer = OnCyanContainer,
    secondary = IndigoSecondary,
    onSecondary = OnIndigoSecondary,
    secondaryContainer = IndigoContainer,
    onSecondaryContainer = OnIndigoContainer,
    tertiary = EmeraldVerified,
    onTertiary = OnCyanPrimary,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = OnEmeraldContainer,
    error = CoralError,
    onError = Color(0xFF3E0A0A),
    errorContainer = CoralContainer,
    onErrorContainer = OnCoralContainer,
    background = ObsidianCanvas,
    onBackground = DarkTextPrimary,
    surface = ObsidianCanvas,
    onSurface = DarkTextPrimary,
    surfaceVariant = SlateSurface,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = Color(0xFF0F161E),
    surfaceContainer = SlateSurface,
    surfaceContainerHigh = SlateSurfaceHigh,
    surfaceContainerHighest = SlateSurfaceHighest,
    outline = SlateOutline,
    outlineVariant = SlateOutlineSoft
)

private val LightColorScheme = lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = OnTealContainerLight,
    secondary = IndigoSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = IndigoContainerLight,
    onSecondaryContainer = OnIndigoContainerLight,
    tertiary = EmeraldLight,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldContainerLight,
    onTertiaryContainer = EmeraldLight,
    error = Color(0xFFC92A2A),
    onError = Color.White,
    errorContainer = Color(0xFFFFE3E3),
    onErrorContainer = Color(0xFF6B0F0F),
    background = AlabasterCanvas,
    onBackground = LightTextPrimary,
    surface = AlabasterCanvas,
    onSurface = LightTextPrimary,
    surfaceVariant = WhiteSurface,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = WhiteSurface,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = WhiteSurface,
    surfaceContainerHigh = LightSurfaceHigh,
    surfaceContainerHighest = LightSurfaceHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineSoft
)

val BeamDropShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalBeamDropColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = BeamDropShapes,
            content = content
        )
    }
}
