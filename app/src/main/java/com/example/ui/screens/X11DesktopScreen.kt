package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Window
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RootFsEntry
import com.example.data.db.SoftwareProfileEntity
import com.example.runtime.x11.PointerInputMode
import com.example.runtime.x11.X11DisplayConfig
import com.example.runtime.x11.X11KeyEvent
import com.example.runtime.x11.X11Window
import com.example.runtime.x11.X11WindowKind
import com.example.ui.theme.LocalLinExecColors
import com.example.ui.theme.MonoTerminalStyle
import com.example.ui.theme.NeuSurface
import kotlin.math.roundToInt

@Composable
fun X11DesktopScreen(
  config: X11DisplayConfig,
  windows: List<X11Window>,
  focusedWindowId: Long?,
  cursorX: Float,
  cursorY: Float,
  isHardwareMouseActive: Boolean,
  xtermInputBuffer: String,
  startMenuOpen: Boolean,
  contextMenuPos: Pair<Float, Float>?,
  keyboardOpen: Boolean,
  softImeActive: Boolean,
  ctrlLocked: Boolean,
  altLocked: Boolean,
  shiftLocked: Boolean,
  fileManagerPath: String,
  fileManagerEntries: List<RootFsEntry>,
  profiles: List<SoftwareProfileEntity>,
  onMoveCursorBy: (Float, Float) -> Unit,
  onSetCursorPosition: (Float, Float) -> Unit,
  onSetCursorPressed: (Boolean) -> Unit,
  onSetHardwareMouseActive: (Boolean) -> Unit,
  onSetResolution: (Int, Int) -> Unit,
  onTogglePointerMode: () -> Unit,
  onToggleKeyboardPanel: () -> Unit,
  onToggleSoftIme: () -> Unit,
  onToggleHud: () -> Unit,
  onToggleFullscreen: () -> Unit,
  onToggleCtrl: () -> Unit,
  onToggleAlt: () -> Unit,
  onToggleShift: () -> Unit,
  onSendKey: (X11KeyEvent) -> Unit,
  onFocusWindow: (Long) -> Unit,
  onMoveWindow: (Long, Float, Float) -> Unit,
  onToggleMinimize: (Long) -> Unit,
  onToggleMaximize: (Long) -> Unit,
  onCloseWindow: (Long) -> Unit,
  onCycleWindow: () -> Unit,
  onCloseFocusedWindow: () -> Unit,
  onScrollWheel: (Int) -> Unit,
  onToggleStartMenu: () -> Unit,
  onOpenContextMenu: () -> Unit,
  onDismissOverlays: () -> Unit,
  onOpenBuiltInApp: (X11WindowKind) -> Unit,
  onRunProfile: (SoftwareProfileEntity) -> Unit,
  onFileManagerEntryClick: (RootFsEntry) -> Unit,
  onFileManagerUp: () -> Unit,
  onSaveXPad: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalLinExecColors.current

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .padding(horizontal = if (config.fullscreen) 4.dp else 10.dp, vertical = 6.dp)
        .onPreviewKeyEvent { keyEvent ->
          if (keyEvent.type == KeyEventType.KeyDown) {
            val mapped = mapHardwareKeyEvent(keyEvent)
            if (mapped != null) {
              onSendKey(mapped)
              true
            } else {
              false
            }
          } else {
            false
          }
        },
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    X11TopControlBar(
      config = config,
      keyboardPanelOpen = keyboardOpen,
      softImeActive = softImeActive,
      onTogglePointerMode = onTogglePointerMode,
      onToggleKeyboardPanel = onToggleKeyboardPanel,
      onToggleSoftIme = onToggleSoftIme,
      onToggleHud = onToggleHud,
      onCycleResolution = {
        val next =
          when (config.width) {
            1280 -> 1024 to 768
            1024 -> 1600 to 900
            else -> 1280 to 720
          }
        onSetResolution(next.first, next.second)
      },
      onToggleFullscreen = onToggleFullscreen,
      onLeftClick = {
        onSetCursorPressed(true)
        hitTestX11Click(
          x = cursorX,
          y = cursorY,
          config = config,
          windows = windows,
          onFocusWindow = onFocusWindow,
          onToggleStartMenu = onToggleStartMenu,
          onDismissOverlays = onDismissOverlays,
        )
        onSetCursorPressed(false)
      },
      onRightClick = onOpenContextMenu,
    )

    // Soft-Neumorphic Recessed X11 Compositor Viewport
    NeuSurface(
      cornerRadius = 10.dp,
      isInset = true,
      modifier = Modifier.weight(1f).fillMaxWidth().testTag("x11_display_viewport"),
    ) {
      BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(2.dp)) {
        val density = LocalDensity.current
        val pxW = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val pxH = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
        val scaleX = pxW / config.width.toFloat()
        val scaleY = pxH / config.height.toFloat()

        Box(
          modifier =
            Modifier.fillMaxSize()
              .clip(RoundedCornerShape(8.dp))
              .background(semantic.neuInset)
              .pointerHoverIcon(PointerIcon.Default)
              .pointerInput(config.pointerMode, scaleX, scaleY) {
                // Authentic OTG / USB Mouse hover, click, right-click, wheel & touch detection
                awaitPointerEventScope {
                  while (true) {
                    val event = awaitPointerEvent()
                    val first = event.changes.firstOrNull()
                    val pos = first?.position
                    val isMouse = first?.type == PointerType.Mouse
                    when (event.type) {
                      PointerEventType.Move -> {
                        if (isMouse) {
                          onSetHardwareMouseActive(true)
                          if (pos != null) {
                            onSetCursorPosition(pos.x / scaleX, pos.y / scaleY)
                          }
                        } else if (pos != null && first?.pressed == false) {
                          onSetCursorPosition(pos.x / scaleX, pos.y / scaleY)
                        }
                      }
                      PointerEventType.Press -> {
                        onSetHardwareMouseActive(isMouse)
                        if (pos != null && event.buttons.isSecondaryPressed) {
                          onSetCursorPosition(pos.x / scaleX, pos.y / scaleY)
                          onOpenContextMenu()
                        } else if (event.changes.size >= 2) {
                          onOpenContextMenu()
                        }
                      }
                      PointerEventType.Scroll -> {
                        val dy = first?.scrollDelta?.y ?: 0f
                        if (dy != 0f) onScrollWheel(if (dy > 0) 1 else -1)
                      }
                      else -> Unit
                    }
                  }
                }
              }
              .pointerInput(config.pointerMode, scaleX, scaleY) {
                detectTapGestures(
                  onTap = { tap ->
                    val vx = tap.x / scaleX
                    val vy = tap.y / scaleY
                    if (config.pointerMode == PointerInputMode.DIRECT_TOUCH || isHardwareMouseActive) {
                      onSetCursorPosition(vx, vy)
                      hitTestX11Click(
                        x = vx,
                        y = vy,
                        config = config,
                        windows = windows,
                        onFocusWindow = onFocusWindow,
                        onToggleStartMenu = onToggleStartMenu,
                        onDismissOverlays = onDismissOverlays,
                      )
                    } else {
                      hitTestX11Click(
                        x = cursorX,
                        y = cursorY,
                        config = config,
                        windows = windows,
                        onFocusWindow = onFocusWindow,
                        onToggleStartMenu = onToggleStartMenu,
                        onDismissOverlays = onDismissOverlays,
                      )
                    }
                  },
                  onLongPress = { lp ->
                    if (config.pointerMode == PointerInputMode.DIRECT_TOUCH) {
                      onSetCursorPosition(lp.x / scaleX, lp.y / scaleY)
                    }
                    onOpenContextMenu()
                  },
                )
              }
              .pointerInput(config.pointerMode, scaleX, scaleY) {
                detectDragGestures(
                  onDragStart = { start ->
                    onSetCursorPressed(true)
                    if (config.pointerMode == PointerInputMode.DIRECT_TOUCH) {
                      onSetCursorPosition(start.x / scaleX, start.y / scaleY)
                    }
                  },
                  onDragEnd = { onSetCursorPressed(false) },
                  onDragCancel = { onSetCursorPressed(false) },
                ) { change, dragAmount ->
                  change.consume()
                  val isMouse = change.type == PointerType.Mouse
                  onSetHardwareMouseActive(isMouse)
                  if (!isMouse && config.pointerMode == PointerInputMode.TRACKPAD) {
                    onMoveCursorBy(dragAmount.x / scaleX, dragAmount.y / scaleY)
                  } else {
                    onSetCursorPosition(
                      change.position.x / scaleX,
                      change.position.y / scaleY,
                    )
                  }
                }
              }
        ) {
          // Desktop Shortcuts
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            X11DesktopShortcut("XTerm", Icons.Default.Terminal) {
              onOpenBuiltInApp(X11WindowKind.XTERM)
            }
            X11DesktopShortcut("Files", Icons.Default.Folder) {
              onOpenBuiltInApp(X11WindowKind.FILE_MANAGER)
            }
            X11DesktopShortcut("XPad", Icons.Default.EditNote) {
              onOpenBuiltInApp(X11WindowKind.TEXT_EDITOR)
            }
            X11DesktopShortcut("Wine C:\\", Icons.Default.Window) {
              onOpenBuiltInApp(X11WindowKind.WINE_CONTAINER)
            }
          }

          // Composited X11 Windows sorted by zOrder
          val visibleWindows =
            remember(windows) { windows.filter { !it.isMinimized }.sortedBy { it.zOrder } }
          visibleWindows.forEach { win ->
            val winX = if (win.isMaximized) 0f else win.x
            val winY = if (win.isMaximized) 0f else win.y
            val winW = if (win.isMaximized) config.width.toFloat() else win.width
            val winH = if (win.isMaximized) (config.height - 40).toFloat() else win.height

            val dispX = (winX * scaleX).roundToInt()
            val dispY = (winY * scaleY).roundToInt()
            val dispW = with(density) { (winW * scaleX).toDp().coerceAtLeast(180.dp) }
            val dispH = with(density) { (winH * scaleY).toDp().coerceAtLeast(130.dp) }

            X11WindowFrame(
              window = win,
              isFocused = win.id == focusedWindowId,
              xtermInputBuffer = xtermInputBuffer,
              fileManagerPath = fileManagerPath,
              fileManagerEntries = fileManagerEntries,
              scaleX = scaleX,
              scaleY = scaleY,
              onFocus = { onFocusWindow(win.id) },
              onDragMove = { dx, dy -> onMoveWindow(win.id, dx, dy) },
              onMinimize = { onToggleMinimize(win.id) },
              onMaximize = { onToggleMaximize(win.id) },
              onClose = { onCloseWindow(win.id) },
              onFileManagerEntryClick = onFileManagerEntryClick,
              onFileManagerUp = onFileManagerUp,
              onSaveXPad = { onSaveXPad(win.id) },
              modifier =
                Modifier.offset { IntOffset(dispX, dispY) }
                  .size(width = dispW, height = dispH),
            )
          }

          // Workstation Telemetry HUD (top-right)
          if (config.showHudOverlay) {
            val ptrLabel = if (isHardwareMouseActive) "OTG Mouse" else config.pointerMode.label
            Box(
              modifier =
                Modifier.align(Alignment.TopEnd)
                  .padding(8.dp)
                  .clip(RoundedCornerShape(4.dp))
                  .background(semantic.neuBase.copy(alpha = 0.85f))
                  .border(1.dp, semantic.terminalBorder, RoundedCornerShape(4.dp))
                  .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
              Text(
                text = "X11 ${config.width}x${config.height} • $ptrLabel • ${cursorX.toInt()},${cursorY.toInt()}",
                style = MonoTerminalStyle.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          // Applications Menu Popup
          if (startMenuOpen) {
            X11StartMenuOverlay(
              profiles = profiles,
              onOpenBuiltInApp = onOpenBuiltInApp,
              onRunProfile = onRunProfile,
              onDismiss = onDismissOverlays,
              modifier = Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 42.dp),
            )
          }

          // Right-click Context Menu
          if (contextMenuPos != null) {
            val cmx = (contextMenuPos.first * scaleX).roundToInt().coerceIn(0, (pxW - 220f).toInt().coerceAtLeast(0))
            val cmy = (contextMenuPos.second * scaleY).roundToInt().coerceIn(0, (pxH - 220f).toInt().coerceAtLeast(0))
            X11ContextMenuOverlay(
              onOpenTerm = { onOpenBuiltInApp(X11WindowKind.XTERM) },
              onOpenFiles = { onOpenBuiltInApp(X11WindowKind.FILE_MANAGER) },
              onOpenWine = { onOpenBuiltInApp(X11WindowKind.WINE_CONTAINER) },
              onToggleHud = {
                onToggleHud()
                onDismissOverlays()
              },
              onDismiss = onDismissOverlays,
              modifier = Modifier.offset { IntOffset(cmx, cmy) },
            )
          }

          // Bottom X11 Panel
          X11Taskbar(
            windows = windows,
            focusedWindowId = focusedWindowId,
            resolutionLabel = "${config.width}×${config.height}",
            onStartClick = onToggleStartMenu,
            onTaskClick = onFocusWindow,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
          )

          // Pure Authentic PC / OTG Arrow Cursor (hidden automatically when Android OTG PointerType.Mouse is active)
          if (!isHardwareMouseActive) {
            Canvas(modifier = Modifier.fillMaxSize()) {
              val cx = cursorX * scaleX
              val cy = cursorY * scaleY
              val s = 1.05.dp.toPx()

              fun buildLeftPtrPath(ox: Float, oy: Float): Path =
                Path().apply {
                  moveTo(ox, oy)
                  lineTo(ox, oy + 16.0f * s)
                  lineTo(ox + 3.8f * s, oy + 12.4f * s)
                  lineTo(ox + 6.8f * s, oy + 18.8f * s)
                  lineTo(ox + 8.8f * s, oy + 17.9f * s)
                  lineTo(ox + 5.8f * s, oy + 11.6f * s)
                  lineTo(ox + 11.4f * s, oy + 11.6f * s)
                  close()
                }

              val shadowPath = buildLeftPtrPath(cx + 1.0.dp.toPx(), cy + 1.4.dp.toPx())
              drawPath(shadowPath, color = Color.Black.copy(alpha = 0.38f))

              val cursorPath = buildLeftPtrPath(cx, cy)
              drawPath(cursorPath, color = Color.White)
              drawPath(
                path = cursorPath,
                color = Color.Black,
                style =
                  Stroke(
                    width = 1.15.dp.toPx(),
                    cap = StrokeCap.Butt,
                    join = StrokeJoin.Miter,
                  ),
              )
            }
          }
        }
      }
    }

    X11KeyboardAndNavDock(
      visible = keyboardOpen,
      softImeActive = softImeActive,
      ctrlActive = ctrlLocked,
      altActive = altLocked,
      shiftActive = shiftLocked,
      onToggleCtrl = onToggleCtrl,
      onToggleAlt = onToggleAlt,
      onToggleShift = onToggleShift,
      onSendKey = onSendKey,
      onCycleWindow = onCycleWindow,
      onCloseFocusedWindow = onCloseFocusedWindow,
      onScrollWheel = onScrollWheel,
    )
  }
}

private fun hitTestX11Click(
  x: Float,
  y: Float,
  config: X11DisplayConfig,
  windows: List<X11Window>,
  onFocusWindow: (Long) -> Unit,
  onToggleStartMenu: () -> Unit,
  onDismissOverlays: () -> Unit,
) {
  if (y >= config.height - 42f && x <= 128f) {
    onToggleStartMenu()
    return
  }
  val hit =
    windows
      .filter { !it.isMinimized }
      .sortedByDescending { it.zOrder }
      .firstOrNull { w ->
        val wx = if (w.isMaximized) 0f else w.x
        val wy = if (w.isMaximized) 0f else w.y
        val ww = if (w.isMaximized) config.width.toFloat() else w.width
        val wh = if (w.isMaximized) config.height.toFloat() - 40f else w.height
        x in wx..(wx + ww) && y in wy..(wy + wh)
      }
  if (hit != null) {
    onFocusWindow(hit.id)
  } else {
    onDismissOverlays()
  }
}

private fun mapHardwareKeyEvent(event: androidx.compose.ui.input.key.KeyEvent): X11KeyEvent? {
  val ctrl = event.isCtrlPressed
  val alt = event.isAltPressed
  val shift = event.isShiftPressed
  return when (event.key) {
    Key.Enter, Key.NumPadEnter -> X11KeyEvent("Enter", isSpecial = true, ctrl = ctrl, alt = alt, shift = shift)
    Key.Backspace -> X11KeyEvent("Backspace", isSpecial = true, ctrl = ctrl, alt = alt, shift = shift)
    Key.Escape -> X11KeyEvent("Esc", isSpecial = true, ctrl = ctrl, alt = alt, shift = shift)
    Key.Tab -> X11KeyEvent("Tab", isSpecial = true, ctrl = ctrl, alt = alt, shift = shift)
    Key.DirectionUp -> X11KeyEvent("Up", isSpecial = true, ctrl = ctrl, alt = alt, shift = shift)
    Key.DirectionDown -> X11KeyEvent("Down", isSpecial = true, ctrl = ctrl, alt = alt, shift = shift)
    Key.DirectionLeft -> X11KeyEvent("Left", isSpecial = true, ctrl = ctrl, alt = alt, shift = shift)
    Key.DirectionRight -> X11KeyEvent("Right", isSpecial = true, ctrl = ctrl, alt = alt, shift = shift)
    Key.F4 -> X11KeyEvent("F4", isSpecial = true, ctrl = ctrl, alt = alt, shift = shift)
    else -> {
      val unicode = event.nativeKeyEvent.unicodeChar
      if (unicode > 0) {
        val ch = unicode.toChar()
        X11KeyEvent(ch.toString(), charCode = ch, ctrl = ctrl, alt = alt, shift = shift)
      } else {
        null
      }
    }
  }
}
