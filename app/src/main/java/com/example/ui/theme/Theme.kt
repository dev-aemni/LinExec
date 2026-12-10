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
data class LinExecSemanticColors(
  val neuBase: Color,
  val neuRaised: Color,
  val neuElevated: Color,
  val neuInset: Color,
  val neuHighlight: Color,
  val neuShadow: Color,
  val terminalBg: Color,
  val terminalBorder: Color,
  val terminalStdout: Color,
  val terminalStderr: Color,
  val terminalPrompt: Color,
  val elfBadgeBg: Color,
  val elfBadgeText: Color,
  val wineBadgeBg: Color,
  val wineBadgeText: Color,
  val hostBadgeBg: Color,
  val hostBadgeText: Color,
)

val LocalLinExecColors =
  staticCompositionLocalOf {
    LinExecSemanticColors(
      neuBase = NeuBaseBg,
      neuRaised = NeuSurfaceRaised,
      neuElevated = NeuSurfaceElevated,
      neuInset = NeuSurfaceInset,
      neuHighlight = NeuHighlightEdge,
      neuShadow = NeuShadowEdge,
      terminalBg = NeuSurfaceInset,
      terminalBorder = NeuSubtleOutline,
      terminalStdout = InkLight,
      terminalStderr = MutedCrimson,
      terminalPrompt = SteelAccent,
      elfBadgeBg = DeepSteelContainer,
      elfBadgeText = SilverOnSteel,
      wineBadgeBg = DeepAmberContainer,
      wineBadgeText = WarmOnAmberContainer,
      hostBadgeBg = DeepTealContainer,
      hostBadgeText = MistOnTeal,
    )
  }

private val DarkColorScheme =
  darkColorScheme(
    primary = SteelAccent,
    onPrimary = NeuBaseBg,
    primaryContainer = DeepSteelContainer,
    onPrimaryContainer = SilverOnSteel,
    secondary = SlateTealAccent,
    onSecondary = NeuBaseBg,
    secondaryContainer = DeepTealContainer,
    onSecondaryContainer = MistOnTeal,
    tertiary = MutedAmberAccent,
    onTertiary = NeuBaseBg,
    tertiaryContainer = DeepAmberContainer,
    onTertiaryContainer = WarmOnAmberContainer,
    error = MutedCrimson,
    onError = NeuBaseBg,
    errorContainer = DeepRoseContainer,
    onErrorContainer = InkLight,
    background = NeuBaseBg,
    onBackground = InkLight,
    surface = NeuSurfaceRaised,
    onSurface = InkLight,
    surfaceVariant = NeuSurfaceElevated,
    onSurfaceVariant = MutedSlateText,
    outline = NeuSubtleOutline,
    outlineVariant = NeuSubtleOutline,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = LightSteelAccent,
    onPrimary = CrispWhite,
    primaryContainer = LightSteelContainer,
    onPrimaryContainer = DarkOnSteelContainer,
    secondary = LightTealAccent,
    onSecondary = CrispWhite,
    secondaryContainer = LightTealContainer,
    onSecondaryContainer = DarkOnTealContainer,
    tertiary = LightAmberAccent,
    onTertiary = CrispWhite,
    tertiaryContainer = LightAmberContainer,
    onTertiaryContainer = DarkOnAmberContainer,
    error = CrimsonError,
    onError = CrispWhite,
    background = PaperBg,
    onBackground = InkDark,
    surface = CrispWhite,
    onSurface = InkDark,
    surfaceVariant = SoftSlateSurface,
    onSurfaceVariant = MutedDarkText,
    outline = LightOutline,
    outlineVariant = LightOutline,
  )

private val AppShapes =
  Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
  )

@Composable
fun LinExecTheme(
  darkTheme: Boolean = true,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  val semanticColors =
    if (darkTheme) {
      LinExecSemanticColors(
        neuBase = NeuBaseBg,
        neuRaised = NeuSurfaceRaised,
        neuElevated = NeuSurfaceElevated,
        neuInset = NeuSurfaceInset,
        neuHighlight = NeuHighlightEdge,
        neuShadow = NeuShadowEdge,
        terminalBg = NeuSurfaceInset,
        terminalBorder = NeuSubtleOutline,
        terminalStdout = InkLight,
        terminalStderr = MutedCrimson,
        terminalPrompt = SteelAccent,
        elfBadgeBg = DeepSteelContainer,
        elfBadgeText = SilverOnSteel,
        wineBadgeBg = DeepAmberContainer,
        wineBadgeText = WarmOnAmberContainer,
        hostBadgeBg = DeepTealContainer,
        hostBadgeText = MistOnTeal,
      )
    } else {
      LinExecSemanticColors(
        neuBase = PaperBg,
        neuRaised = CrispWhite,
        neuElevated = SoftSlateSurface,
        neuInset = SoftSlateSurface,
        neuHighlight = Color.White,
        neuShadow = LightOutline,
        terminalBg = NeuSurfaceInset,
        terminalBorder = LightOutline,
        terminalStdout = InkLight,
        terminalStderr = MutedCrimson,
        terminalPrompt = SteelAccent,
        elfBadgeBg = LightSteelContainer,
        elfBadgeText = DarkOnSteelContainer,
        wineBadgeBg = LightAmberContainer,
        wineBadgeText = DarkOnAmberContainer,
        hostBadgeBg = LightTealContainer,
        hostBadgeText = DarkOnTealContainer,
      )
    }

  CompositionLocalProvider(LocalLinExecColors provides semanticColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = AppTypography,
      shapes = AppShapes,
      content = content,
    )
  }
}
