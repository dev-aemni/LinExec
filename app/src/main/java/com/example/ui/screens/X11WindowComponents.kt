package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Window
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RootFsEntry
import com.example.data.db.SoftwareProfileEntity
import com.example.runtime.x11.X11Window
import com.example.runtime.x11.X11WindowKind
import com.example.ui.theme.LocalLinExecColors
import com.example.ui.theme.MonoTerminalStyle
import com.example.ui.theme.NeuSurface

@Composable
fun X11DesktopShortcut(
  label: String,
  icon: ImageVector,
  onClick: () -> Unit,
) {
  val semantic = LocalLinExecColors.current
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier =
      Modifier.width(72.dp)
        .clip(RoundedCornerShape(6.dp))
        .clickable(onClick = onClick)
        .padding(vertical = 5.dp, horizontal = 4.dp)
        .testTag("desktop_icon_$label"),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier =
        Modifier.size(38.dp)
          .clip(RoundedCornerShape(6.dp))
          .background(semantic.neuRaised.copy(alpha = 0.85f))
          .border(1.dp, semantic.terminalBorder, RoundedCornerShape(6.dp)),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(20.dp),
      )
    }
    Spacer(Modifier.height(4.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun X11WindowFrame(
  window: X11Window,
  isFocused: Boolean,
  xtermInputBuffer: String,
  fileManagerPath: String,
  fileManagerEntries: List<RootFsEntry>,
  scaleX: Float,
  scaleY: Float,
  onFocus: () -> Unit,
  onDragMove: (Float, Float) -> Unit,
  onMinimize: () -> Unit,
  onMaximize: () -> Unit,
  onClose: () -> Unit,
  onFileManagerEntryClick: (RootFsEntry) -> Unit,
  onFileManagerUp: () -> Unit,
  onSaveXPad: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalLinExecColors.current
  val borderColor =
    if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    else semantic.terminalBorder
  val titleBg = if (isFocused) semantic.neuElevated else semantic.neuRaised

  Column(
    modifier =
      modifier
        .clip(RoundedCornerShape(4.dp))
        .background(semantic.neuInset)
        .border(1.dp, borderColor, RoundedCornerShape(4.dp))
        .clickable(onClick = onFocus),
  ) {
    // Crisp native workstation titlebar
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .height(30.dp)
          .background(titleBg)
          .pointerInput(window.id, scaleX, scaleY) {
            detectDragGestures(
              onDragStart = { onFocus() },
            ) { change, drag ->
              change.consume()
              onDragMove(drag.x / scaleX, drag.y / scaleY)
            }
          }
          .padding(start = 10.dp, end = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = window.title,
        style = MonoTerminalStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
        color =
          if (isFocused) MaterialTheme.colorScheme.onSurface
          else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        WindowCaptionButton(
          icon = Icons.Default.Minimize,
          desc = "Minimize ${window.title}",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          onClick = onMinimize,
        )
        WindowCaptionButton(
          icon = Icons.Default.CropSquare,
          desc = "Maximize ${window.title}",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          onClick = onMaximize,
        )
        WindowCaptionButton(
          icon = Icons.Default.Close,
          desc = "Close ${window.title}",
          tint = MaterialTheme.colorScheme.error,
          onClick = onClose,
        )
      }
    }

    HorizontalDivider(thickness = 1.dp, color = semantic.terminalBorder)

    // Window client area
    Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
      when (window.kind) {
        X11WindowKind.FRAMEBUFFER_APP -> {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxSize()) {
            if (window.fbBitmap != null) {
              Image(
                bitmap = window.fbBitmap,
                contentDescription = "ELF64 /dev/fb0 framebuffer output",
                contentScale = ContentScale.Fit,
                modifier =
                  Modifier.weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.Black),
              )
            }
            Text(
              text = window.statusText + " • " + window.textLines.joinToString(" "),
              style = MonoTerminalStyle.copy(fontSize = 10.sp),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        X11WindowKind.XTERM -> {
          Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            window.textLines.forEach { line ->
              Text(
                text = line,
                style = MonoTerminalStyle.copy(fontSize = 11.sp, lineHeight = 15.sp),
                color = semantic.terminalStdout,
              )
            }
            if (isFocused) {
              Text(
                text = "linexec@x11:~$ ${xtermInputBuffer}▌",
                style = MonoTerminalStyle.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
        X11WindowKind.FILE_MANAGER -> {
          Column(modifier = Modifier.fillMaxSize()) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier =
                  Modifier.size(26.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(semantic.neuRaised)
                    .border(1.dp, semantic.terminalBorder, RoundedCornerShape(4.dp))
                    .clickable(onClick = onFileManagerUp),
              ) {
                Icon(
                  Icons.Default.ArrowUpward,
                  contentDescription = "Parent folder",
                  tint = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(14.dp),
                )
              }
              Text(
                text = fileManagerPath,
                style = MonoTerminalStyle.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
            HorizontalDivider(thickness = 1.dp, color = semantic.terminalBorder)
            LazyColumn(
              modifier = Modifier.weight(1f).padding(top = 4.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              items(fileManagerEntries, key = { it.virtualPath }) { entry ->
                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .clip(RoundedCornerShape(3.dp))
                      .clickable { onFileManagerEntryClick(entry) }
                      .padding(horizontal = 6.dp, vertical = 5.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = if (entry.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                    contentDescription = null,
                    tint =
                      if (entry.isDirectory) MaterialTheme.colorScheme.secondary
                      else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                  )
                  Text(
                    text = entry.name,
                    style = MonoTerminalStyle.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = if (entry.isDirectory) "<DIR>" else "${entry.sizeBytes}B",
                    style = MonoTerminalStyle.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
        X11WindowKind.TEXT_EDITOR -> {
          Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = window.statusText,
                style = MonoTerminalStyle.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Box(
                modifier =
                  Modifier.clip(RoundedCornerShape(4.dp))
                    .background(semantic.neuElevated)
                    .border(1.dp, semantic.terminalBorder, RoundedCornerShape(4.dp))
                    .clickable(onClick = onSaveXPad),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(
                    Icons.Default.Save,
                    contentDescription = "Save",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(12.dp),
                  )
                  Text(
                    "Save (Ctrl+S)",
                    style = MonoTerminalStyle.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }
              }
            }
            HorizontalDivider(thickness = 1.dp, color = semantic.terminalBorder)
            Text(
              text = window.editorContent + if (isFocused) "▌" else "",
              style = MonoTerminalStyle.copy(fontSize = 11.sp),
              color = semantic.terminalStdout,
              modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            )
          }
        }
        X11WindowKind.WINE_CONTAINER -> {
          Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Box(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(4.dp))
                  .background(semantic.neuRaised)
                  .border(1.dp, semantic.terminalBorder, RoundedCornerShape(4.dp))
                  .padding(8.dp),
            ) {
              Text(
                text = "Wine Compatibility Prefix Environment",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
            window.textLines.forEach { line ->
              Text(
                text = line,
                style = MonoTerminalStyle.copy(fontSize = 11.sp),
                color = semantic.terminalStdout,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun WindowCaptionButton(
  icon: ImageVector,
  desc: String,
  tint: Color,
  onClick: () -> Unit,
) {
  val semantic = LocalLinExecColors.current
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier.size(width = 26.dp, height = 22.dp)
        .clip(RoundedCornerShape(3.dp))
        .background(semantic.neuInset.copy(alpha = 0.55f))
        .clickable(onClick = onClick),
  ) {
    Icon(icon, contentDescription = desc, tint = tint, modifier = Modifier.size(13.dp))
  }
}

@Composable
fun X11Taskbar(
  windows: List<X11Window>,
  focusedWindowId: Long?,
  resolutionLabel: String,
  onStartClick: () -> Unit,
  onTaskClick: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalLinExecColors.current
  Column(modifier = modifier.fillMaxWidth().background(semantic.neuBase)) {
    HorizontalDivider(thickness = 1.dp, color = semantic.terminalBorder)
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .height(35.dp)
          .padding(horizontal = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Surface(
        color = semantic.neuElevated,
        shape = RoundedCornerShape(4.dp),
        modifier =
          Modifier.border(1.dp, semantic.terminalBorder, RoundedCornerShape(4.dp))
            .clickable(onClick = onStartClick)
            .testTag("x11_start_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            Icons.Default.Apps,
            contentDescription = "Applications Menu",
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(13.dp),
          )
          Text(
            "Applications",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      Row(
        modifier = Modifier.weight(1f),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        windows.take(4).forEach { win ->
          val active = win.id == focusedWindowId && !win.isMinimized
          Box(
            modifier =
              Modifier.weight(1f, fill = false)
                .clip(RoundedCornerShape(4.dp))
                .background(if (active) semantic.neuElevated else semantic.neuRaised)
                .border(
                  width = 1.dp,
                  color =
                    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                    else semantic.terminalBorder,
                  shape = RoundedCornerShape(4.dp),
                )
                .clickable { onTaskClick(win.id) },
          ) {
            Text(
              text = win.title,
              style = MonoTerminalStyle.copy(fontSize = 10.sp),
              color =
                if (active) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }
      }

      Text(
        text = resolutionLabel,
        style = MonoTerminalStyle.copy(fontSize = 10.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(end = 4.dp),
      )
    }
  }
}

@Composable
fun X11StartMenuOverlay(
  profiles: List<SoftwareProfileEntity>,
  onOpenBuiltInApp: (X11WindowKind) -> Unit,
  onRunProfile: (SoftwareProfileEntity) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalLinExecColors.current
  NeuSurface(
    cornerRadius = 8.dp,
    modifier = modifier.width(240.dp),
  ) {
    Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = "SYSTEM APPLICATIONS",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      )
      StartMenuItem("XTerm Terminal", Icons.Default.Terminal) { onOpenBuiltInApp(X11WindowKind.XTERM) }
      StartMenuItem("XFE File Explorer", Icons.Default.Folder) { onOpenBuiltInApp(X11WindowKind.FILE_MANAGER) }
      StartMenuItem("XPad Text Editor", Icons.Default.EditNote) { onOpenBuiltInApp(X11WindowKind.TEXT_EDITOR) }
      StartMenuItem("Wine Prefix Container", Icons.Default.Window) { onOpenBuiltInApp(X11WindowKind.WINE_CONTAINER) }
      HorizontalDivider(
        modifier = Modifier.padding(vertical = 4.dp),
        color = semantic.terminalBorder,
      )
      profiles.take(4).forEach { p ->
        StartMenuItem(p.name, Icons.Default.Code) { onRunProfile(p) }
      }
      HorizontalDivider(
        modifier = Modifier.padding(vertical = 2.dp),
        color = semantic.terminalBorder,
      )
      Text(
        text = "Dismiss",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onDismiss).padding(horizontal = 8.dp, vertical = 6.dp),
      )
    }
  }
}

@Composable
fun X11ContextMenuOverlay(
  onOpenTerm: () -> Unit,
  onOpenFiles: () -> Unit,
  onOpenWine: () -> Unit,
  onToggleHud: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalLinExecColors.current
  NeuSurface(cornerRadius = 8.dp, modifier = modifier.width(196.dp)) {
    Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      StartMenuItem("Open Terminal", Icons.Default.Terminal, onOpenTerm)
      StartMenuItem("File Explorer", Icons.Default.Folder, onOpenFiles)
      StartMenuItem("Wine Container", Icons.Default.Window, onOpenWine)
      StartMenuItem("Toggle Telemetry HUD", Icons.Default.Apps, onToggleHud)
      HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), color = semantic.terminalBorder)
      Text(
        text = "Close",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onDismiss).padding(horizontal = 8.dp, vertical = 6.dp),
      )
    }
  }
}

@Composable
private fun StartMenuItem(
  label: String,
  icon: ImageVector,
  onClick: () -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(4.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
