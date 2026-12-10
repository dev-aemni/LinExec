package com.example.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Soft Neumorphism Black extruded card surface with subtle directional sheen,
 * dark ambient drop shadow, and cool top-left bevel highlight.
 */
@Composable
fun NeuSurface(
  modifier: Modifier = Modifier,
  cornerRadius: Dp = 14.dp,
  isSelected: Boolean = false,
  isInset: Boolean = false,
  accentColor: Color? = null,
  onClick: (() -> Unit)? = null,
  content: @Composable BoxScope.() -> Unit,
) {
  val semantic = LocalLinExecColors.current
  val shape = RoundedCornerShape(cornerRadius)

  val bgBrush =
    if (isInset) {
      Brush.linearGradient(
        colors = listOf(semantic.neuInset, semantic.neuBase),
        start = Offset(0f, 0f),
        end = Offset(600f, 600f),
      )
    } else if (isSelected) {
      Brush.linearGradient(
        colors = listOf(semantic.neuElevated, semantic.neuRaised),
        start = Offset(0f, 0f),
        end = Offset(700f, 700f),
      )
    } else {
      Brush.linearGradient(
        colors = listOf(semantic.neuElevated.copy(alpha = 0.72f), semantic.neuRaised),
        start = Offset(0f, 0f),
        end = Offset(700f, 700f),
      )
    }

  val borderBrush =
    when {
      isSelected && accentColor != null ->
        Brush.linearGradient(listOf(accentColor.copy(alpha = 0.85f), accentColor.copy(alpha = 0.35f)))
      isSelected ->
        Brush.linearGradient(
          listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f),
          )
        )
      isInset ->
        Brush.linearGradient(
          colors = listOf(semantic.neuShadow, semantic.neuHighlight),
          start = Offset(0f, 0f),
          end = Offset(500f, 500f),
        )
      else ->
        Brush.linearGradient(
          colors = listOf(semantic.neuHighlight, semantic.neuShadow),
          start = Offset(0f, 0f),
          end = Offset(500f, 500f),
        )
    }

  val shadowMod =
    if (!isInset) {
      Modifier.drawBehind {
        val rad = cornerRadius.toPx()
        // Soft bottom-right dark neumorphic shadow
        drawRoundRect(
          color = Color.Black.copy(alpha = 0.48f),
          topLeft = Offset(5.dp.toPx(), 6.dp.toPx()),
          size = Size(size.width, size.height),
          cornerRadius = CornerRadius(rad, rad),
        )
        // Subtle top-left cool rim glow
        drawRoundRect(
          color = Color.White.copy(alpha = 0.04f),
          topLeft = Offset((-2).dp.toPx(), (-2).dp.toPx()),
          size = Size(size.width, size.height),
          cornerRadius = CornerRadius(rad, rad),
        )
      }
    } else {
      Modifier
    }

  val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

  Box(
    modifier =
      modifier
        .then(shadowMod)
        .clip(shape)
        .background(bgBrush, shape)
        .border(width = if (isSelected) 1.5.dp else 1.dp, brush = borderBrush, shape = shape)
        .then(clickMod),
    content = content,
  )
}
