package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.RootFsEntry
import com.example.runtime.binary.BinaryInspection
import com.example.ui.theme.MonoTerminalStyle

private val quickDirs = listOf("/", "/usr/bin", "/home/user", "/etc", "/wine_prefix")

@Composable
fun RootFsScreen(
  currentPath: String,
  entries: List<RootFsEntry>,
  previewPath: String?,
  previewContent: String?,
  previewInspection: BinaryInspection?,
  onNavigatePath: (String) -> Unit,
  onNavigateUp: () -> Unit,
  onOpenEntry: (RootFsEntry) -> Unit,
  onClosePreview: () -> Unit,
  onCreateScript: (String, String) -> Unit,
  onDeleteEntry: (RootFsEntry) -> Unit,
  onRunVirtualFile: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showNewDialog by remember { mutableStateOf(false) }

  if (showNewDialog) {
    NewScriptDialog(
      onDismiss = { showNewDialog = false },
      onCreate = { name, body ->
        showNewDialog = false
        onCreateScript(name, body)
      },
    )
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isWide = maxWidth >= 760.dp

    if (isWide) {
      Row(modifier = Modifier.fillMaxSize()) {
        RootFsListPane(
          currentPath = currentPath,
          entries = entries,
          onNavigatePath = onNavigatePath,
          onNavigateUp = onNavigateUp,
          onOpenEntry = onOpenEntry,
          onNewScript = { showNewDialog = true },
          onDeleteEntry = onDeleteEntry,
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        HorizontalDivider(
          modifier = Modifier.fillMaxHeight().width(1.dp),
          color = MaterialTheme.colorScheme.outlineVariant,
        )
        Column(modifier = Modifier.weight(1f).fillMaxHeight().padding(16.dp)) {
          if (previewPath != null && previewContent != null) {
            FilePreviewPane(
              path = previewPath,
              content = previewContent,
              inspection = previewInspection,
              showBack = false,
              onBack = onClosePreview,
              onRun = { onRunVirtualFile(previewPath) },
            )
          } else {
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.fillMaxSize(),
            ) {
              Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text("Select a file in Virtual RootFS", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                  text = "Inspect config files, shell scripts, ELF binaries, or Wine prefix contents.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    } else {
      if (previewPath != null && previewContent != null) {
        BackHandler { onClosePreview() }
        FilePreviewPane(
          path = previewPath,
          content = previewContent,
          inspection = previewInspection,
          showBack = true,
          onBack = onClosePreview,
          onRun = { onRunVirtualFile(previewPath) },
          modifier = Modifier.fillMaxSize().padding(16.dp),
        )
      } else {
        RootFsListPane(
          currentPath = currentPath,
          entries = entries,
          onNavigatePath = onNavigatePath,
          onNavigateUp = onNavigateUp,
          onOpenEntry = onOpenEntry,
          onNewScript = { showNewDialog = true },
          onDeleteEntry = onDeleteEntry,
          modifier = Modifier.fillMaxSize(),
        )
      }
    }
  }
}

@Composable
private fun RootFsListPane(
  currentPath: String,
  entries: List<RootFsEntry>,
  onNavigatePath: (String) -> Unit,
  onNavigateUp: () -> Unit,
  onOpenEntry: (RootFsEntry) -> Unit,
  onNewScript: () -> Unit,
  onDeleteEntry: (RootFsEntry) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
        IconButton(
          onClick = onNavigateUp,
          enabled = currentPath != "/",
          modifier = Modifier.minimumInteractiveComponentSize().testTag("rootfs_up_button"),
        ) {
          Icon(Icons.Default.ArrowUpward, contentDescription = "Parent directory")
        }
        Column {
          Text("Virtual RootFS", style = MaterialTheme.typography.titleLarge)
          Text(
            text = currentPath,
            style = MonoTerminalStyle,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
      Button(
        onClick = onNewScript,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("new_script_button"),
      ) {
        Icon(Icons.Default.Add, contentDescription = null)
        Spacer(Modifier.width(4.dp))
        Text("New Script")
      }
    }

    LazyRow(
      contentPadding = PaddingValues(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(quickDirs) { dir ->
        AssistChip(
          onClick = { onNavigatePath(dir) },
          label = { Text(dir, style = MaterialTheme.typography.labelSmall) },
        )
      }
    }

    LazyColumn(
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      items(entries, key = { it.virtualPath }) { entry ->
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier =
            Modifier.fillMaxWidth()
              .clickable { onOpenEntry(entry) }
              .testTag("rootfs_entry_${entry.name}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = if (entry.isDirectory) Icons.Default.Folder else Icons.Default.Description,
              contentDescription = if (entry.isDirectory) "Directory" else "File",
              tint =
                if (entry.isDirectory) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val sizeLabel =
                if (entry.isDirectory) "${entry.sizeBytes} items" else "${entry.sizeBytes} bytes"
              Text(
                text = "${entry.permissions}  •  $sizeLabel",
                style = MonoTerminalStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (!entry.isDirectory) {
              IconButton(
                onClick = { onDeleteEntry(entry) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(
                  imageVector = Icons.Default.DeleteOutline,
                  contentDescription = "Delete ${entry.name}",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun FilePreviewPane(
  path: String,
  content: String,
  inspection: BinaryInspection?,
  showBack: Boolean,
  onBack: () -> Unit,
  onRun: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
        if (showBack) {
          IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to files")
          }
        }
        Column {
          Text(path.substringAfterLast('/'), style = MaterialTheme.typography.titleLarge)
          Text(path, style = MonoTerminalStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      val isExecutable =
        path.endsWith(".sh") ||
          path.endsWith(".elf") ||
          path.endsWith(".exe") ||
          (inspection?.kind?.label?.startsWith("ELF") == true)
      if (isExecutable) {
        Button(
          onClick = onRun,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("run_preview_file_button"),
        ) {
          Icon(Icons.Default.PlayArrow, contentDescription = null)
          Spacer(Modifier.width(4.dp))
          Text("Run")
        }
      }
    }

    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.weight(1f).fillMaxWidth(),
    ) {
      Text(
        text = content,
        style = MonoTerminalStyle,
        modifier = Modifier.padding(14.dp).verticalScroll(rememberScrollState()),
      )
    }
  }
}

@Composable
private fun NewScriptDialog(
  onDismiss: () -> Unit,
  onCreate: (String, String) -> Unit,
) {
  var name by remember { mutableStateOf("custom_tool.sh") }
  var body by
    remember {
      mutableStateOf("#!/system/bin/sh\necho \"Running custom POSIX script inside LinExec!\"\nuname -a\n")
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Create Script / File") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Filename") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("new_script_name_input"),
        )
        OutlinedTextField(
          value = body,
          onValueChange = { body = it },
          label = { Text("Contents") },
          minLines = 4,
          textStyle = MonoTerminalStyle,
          modifier = Modifier.fillMaxWidth().testTag("new_script_body_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onCreate(name, body) },
        modifier = Modifier.testTag("confirm_create_script_button"),
      ) {
        Text("Create")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
