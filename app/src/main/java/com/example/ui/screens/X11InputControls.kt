package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.runtime.x11.PointerInputMode
import com.example.runtime.x11.X11DisplayConfig
import com.example.runtime.x11.X11KeyEvent
import com.example.ui.theme.LocalLinExecColors
import com.example.ui.theme.MonoTerminalStyle
import com.example.ui.theme.NeuSurface

@Composable
fun X11TopControlBar(
  config: X11DisplayConfig,
  keyboardPanelOpen: Boolean,
  softImeActive: Boolean,
  onTogglePointerMode: () -> Unit,
  onToggleKeyboardPanel: () -> Unit,
  onToggleSoftIme: () -> Unit,
  onToggleHud: () -> Unit,
  onCycleResolution: () -> Unit,
  onToggleFullscreen: () -> Unit,
  onLeftClick: () -> Unit,
  onRightClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  NeuSurface(
    cornerRadius = 10.dp,
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 8.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      WorkstationBarButton(
        label = config.pointerMode.label,
        icon =
          if (config.pointerMode == PointerInputMode.TRACKPAD) Icons.Default.Mouse
          else Icons.Default.TouchApp,
        active = true,
        onClick = onTogglePointerMode,
        testTag = "x11_pointer_mode_btn",
      )

      WorkstationBarButton(
        label = "LMB",
        active = false,
        onClick = onLeftClick,
        testTag = "x11_lmb_btn",
      )

      WorkstationBarButton(
        label = "RMB",
        active = false,
        onClick = onRightClick,
        testTag = "x11_rmb_btn",
      )

      WorkstationBarButton(
        label = "Keys",
        icon = Icons.Default.Keyboard,
        active = keyboardPanelOpen,
        onClick = onToggleKeyboardPanel,
        testTag = "x11_pc_keys_btn",
      )

      WorkstationBarButton(
        label = "IME",
        active = softImeActive,
        onClick = onToggleSoftIme,
        testTag = "x11_ime_btn",
      )

      WorkstationBarButton(
        label = "${config.width}×${config.height}",
        icon = Icons.Default.AspectRatio,
        active = false,
        onClick = onCycleResolution,
        testTag = "x11_resolution_btn",
      )

      WorkstationBarButton(
        label = "HUD",
        active = config.showHudOverlay,
        onClick = onToggleHud,
        testTag = "x11_hud_btn",
      )

      WorkstationBarButton(
        label = if (config.fullscreen) "Restore" else "Full",
        icon = if (config.fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
        active = config.fullscreen,
        onClick = onToggleFullscreen,
        testTag = "x11_fullscreen_btn",
      )
    }
  }
}

@Composable
fun X11KeyboardAndNavDock(
  visible: Boolean,
  softImeActive: Boolean,
  ctrlActive: Boolean,
  altActive: Boolean,
  shiftActive: Boolean,
  onToggleCtrl: () -> Unit,
  onToggleAlt: () -> Unit,
  onToggleShift: () -> Unit,
  onSendKey: (X11KeyEvent) -> Unit,
  onCycleWindow: () -> Unit,
  onCloseFocusedWindow: () -> Unit,
  onScrollWheel: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val focusRequester = remember { FocusRequester() }
  val keyboardController = LocalSoftwareKeyboardController.current
  var imeBuffer by remember { mutableStateOf("") }

  LaunchedEffect(softImeActive) {
    if (softImeActive) {
      focusRequester.requestFocus()
      keyboardController?.show()
    } else {
      keyboardController?.hide()
    }
  }

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (softImeActive) {
      NeuSurface(cornerRadius = 8.dp, isInset = true, modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text("stdin >", style = MonoTerminalStyle, color = MaterialTheme.colorScheme.primary)
          BasicTextField(
            value = imeBuffer,
            onValueChange = { next ->
              if (next.length > imeBuffer.length) {
                val added = next.substring(imeBuffer.length)
                added.forEach { ch ->
                  if (ch == '\n') {
                    onSendKey(X11KeyEvent("Enter", isSpecial = true))
                  } else {
                    onSendKey(
                      X11KeyEvent(
                        ch.toString(),
                        charCode = ch,
                        ctrl = ctrlActive,
                        alt = altActive,
                        shift = shiftActive,
                      )
                    )
                  }
                }
              } else if (next.length < imeBuffer.length) {
                onSendKey(X11KeyEvent("Backspace", isSpecial = true))
              }
              imeBuffer = next.takeLast(64)
            },
            textStyle = MonoTerminalStyle.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions =
              KeyboardActions(
                onSend = {
                  onSendKey(X11KeyEvent("Enter", isSpecial = true))
                  imeBuffer = ""
                }
              ),
            modifier =
              Modifier.weight(1f)
                .focusRequester(focusRequester)
                .testTag("x11_soft_ime_input"),
          )
          PhysicalKeyCap(
            label = "Enter",
            onClick = {
              onSendKey(X11KeyEvent("Enter", isSpecial = true))
              imeBuffer = ""
            },
          )
        }
      }
    }

    AnimatedVisibility(visible = visible) {
      NeuSurface(cornerRadius = 10.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            PhysicalKeyCap("Esc") { onSendKey(X11KeyEvent("Esc", isSpecial = true)) }
            PhysicalKeyCap("Tab") { onSendKey(X11KeyEvent("Tab", isSpecial = true)) }
            PhysicalKeyCap("Alt+Tab") { onCycleWindow() }
            PhysicalKeyCap("Alt+F4") { onCloseFocusedWindow() }
            (1..12).forEach { fn ->
              PhysicalKeyCap("F$fn") { onSendKey(X11KeyEvent("F$fn", isSpecial = true)) }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            PhysicalKeyCap("Ctrl", active = ctrlActive, onClick = onToggleCtrl)
            PhysicalKeyCap("Alt", active = altActive, onClick = onToggleAlt)
            PhysicalKeyCap("Shift", active = shiftActive, onClick = onToggleShift)
            PhysicalKeyCap("Home") { onSendKey(X11KeyEvent("Home", isSpecial = true)) }
            PhysicalKeyCap("End") { onSendKey(X11KeyEvent("End", isSpecial = true)) }
            PhysicalKeyCap("PgUp") { onScrollWheel(-1) }
            PhysicalKeyCap("PgDn") { onScrollWheel(1) }
            PhysicalKeyCap("Del") { onSendKey(X11KeyEvent("Del", isSpecial = true)) }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
              PhysicalIconKeyCap(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDesc = "Arrow Left",
                onClick = { onSendKey(X11KeyEvent("Left", isSpecial = true)) },
              )
              PhysicalIconKeyCap(
                icon = Icons.Default.KeyboardArrowUp,
                contentDesc = "Arrow Up",
                onClick = { onSendKey(X11KeyEvent("Up", isSpecial = true)) },
              )
              PhysicalIconKeyCap(
                icon = Icons.Default.KeyboardArrowDown,
                contentDesc = "Arrow Down",
                onClick = { onSendKey(X11KeyEvent("Down", isSpecial = true)) },
              )
              PhysicalIconKeyCap(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDesc = "Arrow Right",
                onClick = { onSendKey(X11KeyEvent("Right", isSpecial = true)) },
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
              PhysicalKeyCap("Ctrl+C") {
                onSendKey(X11KeyEvent("c", charCode = 'c', ctrl = true))
              }
              PhysicalKeyCap("Bksp") { onSendKey(X11KeyEvent("Backspace", isSpecial = true)) }
              PhysicalIconKeyCap(
                icon = Icons.AutoMirrored.Filled.KeyboardReturn,
                contentDesc = "Enter",
                isPrimary = true,
                onClick = { onSendKey(X11KeyEvent("Enter", isSpecial = true)) },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun WorkstationBarButton(
  label: String,
  active: Boolean,
  onClick: () -> Unit,
  testTag: String,
  icon: ImageVector? = null,
) {
  val semantic = LocalLinExecColors.current
  val shape = RoundedCornerShape(6.dp)
  val bg = if (active) semantic.neuElevated else semantic.neuInset
  val borderColor =
    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    else semantic.terminalBorder

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier.minimumInteractiveComponentSize()
        .clip(shape)
        .background(bg)
        .border(1.dp, borderColor, shape)
        .clickable(onClick = onClick)
        .testTag(testTag)
        .padding(horizontal = 10.dp, vertical = 6.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = label,
          tint =
            if (active) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(14.dp),
        )
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color =
          if (active) MaterialTheme.colorScheme.onSurface
          else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun PhysicalKeyCap(
  label: String,
  active: Boolean = false,
  onClick: () -> Unit,
) {
  val semantic = LocalLinExecColors.current
  val shape = RoundedCornerShape(6.dp)
  val bg = if (active) MaterialTheme.colorScheme.primaryContainer else semantic.neuElevated
  val borderColor =
    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
    else semantic.terminalBorder

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier.height(38.dp)
        .clip(shape)
        .background(bg)
        .border(1.dp, borderColor, shape)
        .clickable(onClick = onClick)
        .testTag("keycap_${label.lowercase()}")
        .padding(horizontal = 11.dp),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color =
        if (active) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
private fun PhysicalIconKeyCap(
  icon: ImageVector,
  contentDesc: String,
  isPrimary: Boolean = false,
  onClick: () -> Unit,
) {
  val semantic = LocalLinExecColors.current
  val shape = RoundedCornerShape(6.dp)
  val bg = if (isPrimary) MaterialTheme.colorScheme.primaryContainer else semantic.neuElevated
  val borderColor =
    if (isPrimary) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
    else semantic.terminalBorder

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier.size(width = 44.dp, height = 38.dp)
        .clip(shape)
        .background(bg)
        .border(1.dp, borderColor, shape)
        .clickable(onClick = onClick),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDesc,
      tint =
        if (isPrimary) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.size(18.dp),
    )
  }
}
