package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.SoftwareProfileEntity
import com.example.runtime.binary.BinaryInspection
import com.example.runtime.binary.BinaryKind
import com.example.ui.theme.LocalLinExecColors
import com.example.ui.theme.MonoTerminalStyle
import com.example.ui.theme.NeuSurface

@Composable
fun BinaryInspectorDetail(
  profile: SoftwareProfileEntity,
  inspection: BinaryInspection,
  isRunning: Boolean,
  showBackButton: Boolean,
  onBack: () -> Unit,
  onRun: () -> Unit,
  onSaveConfig: (String, String) -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalLinExecColors.current
  var argsText by remember(profile.id) { mutableStateOf(profile.arguments) }
  var envText by remember(profile.id) { mutableStateOf(profile.envVars) }

  Column(
    modifier = modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
        if (showBackButton) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("inspector_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back to launcher",
            )
          }
        }
        Column {
          Text(
            text = profile.name,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = profile.virtualPath,
            style = MonoTerminalStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      if (!profile.isBuiltIn) {
        IconButton(
          onClick = onDelete,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("delete_profile_button"),
        ) {
          Icon(
            imageVector = Icons.Default.DeleteOutline,
            contentDescription = "Delete executable",
            tint = MaterialTheme.colorScheme.error,
          )
        }
      }
    }

    NeuSurface(cornerRadius = 12.dp, modifier = Modifier.fillMaxWidth()) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Binary Header Inspection", style = MaterialTheme.typography.titleMedium)
        HorizontalDivider(color = semantic.terminalBorder, modifier = Modifier.padding(vertical = 2.dp))
        InspectorRow("Format", inspection.kind.label)
        InspectorRow("Architecture", inspection.architecture.label)
        InspectorRow("Backend", inspection.recommendedBackend)
        if (inspection.elfType.isNotBlank()) InspectorRow("Type / Subsystem", inspection.elfType)
        if (inspection.entryPoint != 0L) {
          InspectorRow("Entry Point", "0x${inspection.entryPoint.toString(16)}")
        }
        if (inspection.interpreter != null) {
          InspectorRow("PT_INTERP", inspection.interpreter)
        }
        InspectorRow("Size / SHA-256", "${inspection.fileSizeBytes} B • ${inspection.sha256Short}")
      }
    }

    if (inspection.compatibilityNotes.isNotEmpty()) {
      NeuSurface(cornerRadius = 12.dp, isInset = true, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Runtime Notes", style = MaterialTheme.typography.labelLarge)
          inspection.compatibilityNotes.forEach { note ->
            Text(
              text = "• $note",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    if (inspection.segments.isNotEmpty()) {
      NeuSurface(cornerRadius = 12.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("ELF Program Segments (${inspection.segments.size})", style = MaterialTheme.typography.titleMedium)
          inspection.segments.take(8).forEach { seg ->
            Text(
              text = "${seg.type} [${seg.flags}] vaddr=0x${seg.virtualAddress.toString(16)} mem=${seg.memorySize}B",
              style = MonoTerminalStyle,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    if (inspection.neededLibraries.isNotEmpty()) {
      NeuSurface(cornerRadius = 12.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Shared Libraries (DT_NEEDED)", style = MaterialTheme.typography.titleMedium)
          inspection.neededLibraries.forEach { lib ->
            Text("• $lib", style = MonoTerminalStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    }

    if (inspection.peImports.isNotEmpty()) {
      NeuSurface(cornerRadius = 12.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Windows PE DLL Imports (Wine)", style = MaterialTheme.typography.titleMedium)
          inspection.peImports.take(12).forEach { imp ->
            Text(
              text = "${imp.dllName} -> ${imp.wineSupportStatus}",
              style = MonoTerminalStyle,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    OutlinedTextField(
      value = argsText,
      onValueChange = { argsText = it },
      label = { Text("Command-line arguments (argv)") },
      placeholder = { Text("--help --verbose") },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().testTag("profile_args_input"),
    )

    OutlinedTextField(
      value = envText,
      onValueChange = { envText = it },
      label = { Text("Environment variables (KEY=VALUE)") },
      minLines = 2,
      maxLines = 4,
      modifier = Modifier.fillMaxWidth().testTag("profile_env_input"),
    )

    Row(
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      OutlinedButton(
        onClick = { onSaveConfig(argsText, envText) },
        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("save_profile_config_button"),
      ) {
        Icon(Icons.Default.Save, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text("Save")
      }
      Button(
        onClick = onRun,
        enabled = !isRunning,
        modifier = Modifier.weight(1.3f).minimumInteractiveComponentSize().testTag("run_selected_binary_button"),
      ) {
        Icon(Icons.Default.DesktopWindows, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        val label =
          when (inspection.kind) {
            BinaryKind.PE32, BinaryKind.PE32_PLUS -> "Launch in Wine"
            else -> "Launch in X11"
          }
        Text(label, fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

@Composable
private fun InspectorRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MonoTerminalStyle,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
fun EmptyInspectorPlaceholder() {
  NeuSurface(cornerRadius = 12.dp, isInset = true, modifier = Modifier.fillMaxSize()) {
    Column(
      modifier = Modifier.fillMaxSize().padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = Icons.Default.Memory,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(36.dp),
      )
      Spacer(Modifier.height(10.dp))
      Text("Binary & Container Inspector", style = MaterialTheme.typography.titleMedium)
      Spacer(Modifier.height(4.dp))
      Text(
        text = "Select an executable to inspect ELF/PE headers, segment mappings, dependencies, and launch parameters.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
