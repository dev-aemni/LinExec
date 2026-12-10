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
      terminalBg = ObsidianBg,
      terminalBorder = HairlineOutline,
      terminalStdout = InkLight,
      terminalStderr = SignalRose,
      terminalPrompt = PhosphorEmerald,
      elfBadgeBg = DeepCyanContainer,
      elfBadgeText = IceOnCyanContainer,
      wineBadgeBg = DeepAmberContainer,
      wineBadgeText = WarmOnAmberContainer,
      hostBadgeBg = DeepEmeraldContainer,
      hostBadgeText = MintOnEmeraldContainer,
    )
  }

private val DarkColorScheme =
  darkColorScheme(
    primary = PhosphorEmerald,
    onPrimary = ObsidianBg,
    primaryContainer = DeepEmeraldContainer,
    onPrimaryContainer = MintOnEmeraldContainer,
    secondary = ElectricCyan,
    onSecondary = ObsidianBg,
    secondaryContainer = DeepCyanContainer,
    onSecondaryContainer = IceOnCyanContainer,
    tertiary = WineAmber,
    onTertiary = ObsidianBg,
    tertiaryContainer = DeepAmberContainer,
    onTertiaryContainer = WarmOnAmberContainer,
    error = SignalRose,
    onError = ObsidianBg,
    errorContainer = DeepRoseContainer,
    onErrorContainer = InkLight,
    background = ObsidianBg,
    onBackground = InkLight,
    surface = CarbonSurface,
    onSurface = InkLight,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = MutedSlateText,
    outline = HairlineOutline,
    outlineVariant = HairlineOutline,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = ForestEmerald,
    onPrimary = CrispWhite,
    primaryContainer = LightEmeraldContainer,
    onPrimaryContainer = DarkOnEmeraldContainer,
    secondary = CobaltCyan,
    onSecondary = CrispWhite,
    secondaryContainer = LightCyanContainer,
    onSecondaryContainer = DarkOnCyanContainer,
    tertiary = OchreAmber,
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
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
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
        terminalBg = ObsidianBg,
        terminalBorder = HairlineOutline,
        terminalStdout = InkLight,
        terminalStderr = SignalRose,
        terminalPrompt = PhosphorEmerald,
        elfBadgeBg = DeepCyanContainer,
        elfBadgeText = IceOnCyanContainer,
        wineBadgeBg = DeepAmberContainer,
        wineBadgeText = WarmOnAmberContainer,
        hostBadgeBg = DeepEmeraldContainer,
        hostBadgeText = MintOnEmeraldContainer,
      )
    } else {
      LinExecSemanticColors(
        terminalBg = ObsidianBg,
        terminalBorder = LightOutline,
        terminalStdout = InkLight,
        terminalStderr = SignalRose,
        terminalPrompt = PhosphorEmerald,
        elfBadgeBg = LightCyanContainer,
        elfBadgeText = DarkOnCyanContainer,
        wineBadgeBg = LightAmberContainer,
        wineBadgeText = DarkOnAmberContainer,
        hostBadgeBg = LightEmeraldContainer,
        hostBadgeText = DarkOnEmeraldContainer,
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
