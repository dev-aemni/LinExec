package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Window
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.SoftwareProfileEntity
import com.example.runtime.binary.BinaryInspection
import com.example.runtime.binary.BinaryKind
import com.example.ui.theme.LocalLinExecColors
import com.example.ui.theme.MonoTerminalStyle

private enum class SoftwareFilter(val label: String) {
  ALL("All"),
  ELF("ELF Binaries"),
  SCRIPTS("POSIX Scripts"),
  WINE("PE / .exe"),
}

@Composable
fun LaunchpadScreen(
  profiles: List<SoftwareProfileEntity>,
  selectedProfile: SoftwareProfileEntity?,
  selectedInspection: BinaryInspection?,
  hostAbi: String,
  hostKernelRelease: String,
  isRunning: Boolean,
  onImportClick: () -> Unit,
  onSelectProfile: (SoftwareProfileEntity?) -> Unit,
  onRunProfile: (SoftwareProfileEntity) -> Unit,
  onSaveConfig: (SoftwareProfileEntity, String, String) -> Unit,
  onDeleteProfile: (SoftwareProfileEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  var filter by remember { mutableStateOf(SoftwareFilter.ALL) }
  val filteredProfiles =
    remember(profiles, filter) {
      when (filter) {
        SoftwareFilter.ALL -> profiles
        SoftwareFilter.ELF -> profiles.filter { it.formatLabel.startsWith("ELF") }
        SoftwareFilter.SCRIPTS -> profiles.filter { it.formatLabel.contains("Script") }
        SoftwareFilter.WINE -> profiles.filter { it.formatLabel.startsWith("PE") }
      }
    }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isWide = maxWidth >= 760.dp

    if (isWide) {
      Row(modifier = Modifier.fillMaxSize()) {
        SoftwareListPane(
          profiles = filteredProfiles,
          selectedProfile = selectedProfile,
          filter = filter,
          onFilterChange = { filter = it },
          hostAbi = hostAbi,
          hostKernelRelease = hostKernelRelease,
          onImportClick = onImportClick,
          onSelectProfile = onSelectProfile,
          onRunProfile = onRunProfile,
          modifier = Modifier.weight(1.05f).fillMaxHeight(),
        )
        HorizontalDivider(
          modifier = Modifier.fillMaxHeight().width(1.dp),
          color = MaterialTheme.colorScheme.outlineVariant,
        )
        Box(modifier = Modifier.weight(1f).fillMaxHeight().padding(16.dp)) {
          if (selectedProfile != null && selectedInspection != null) {
            BinaryInspectorDetail(
              profile = selectedProfile,
              inspection = selectedInspection,
              isRunning = isRunning,
              showBackButton = false,
              onBack = { onSelectProfile(null) },
              onRun = { onRunProfile(selectedProfile) },
              onSaveConfig = { args, env -> onSaveConfig(selectedProfile, args, env) },
              onDelete = { onDeleteProfile(selectedProfile) },
            )
          } else {
            EmptyInspectorPlaceholder()
          }
        }
      }
    } else {
      if (selectedProfile != null && selectedInspection != null) {
        BackHandler { onSelectProfile(null) }
        BinaryInspectorDetail(
          profile = selectedProfile,
          inspection = selectedInspection,
          isRunning = isRunning,
          showBackButton = true,
          onBack = { onSelectProfile(null) },
          onRun = { onRunProfile(selectedProfile) },
          onSaveConfig = { args, env -> onSaveConfig(selectedProfile, args, env) },
          onDelete = { onDeleteProfile(selectedProfile) },
          modifier = Modifier.fillMaxSize().padding(16.dp),
        )
      } else {
        SoftwareListPane(
          profiles = filteredProfiles,
          selectedProfile = selectedProfile,
          filter = filter,
          onFilterChange = { filter = it },
          hostAbi = hostAbi,
          hostKernelRelease = hostKernelRelease,
          onImportClick = onImportClick,
          onSelectProfile = onSelectProfile,
          onRunProfile = onRunProfile,
          modifier = Modifier.fillMaxSize(),
        )
      }
    }
  }
}

@Composable
private fun SoftwareListPane(
  profiles: List<SoftwareProfileEntity>,
  selectedProfile: SoftwareProfileEntity?,
  filter: SoftwareFilter,
  onFilterChange: (SoftwareFilter) -> Unit,
  hostAbi: String,
  hostKernelRelease: String,
  onImportClick: () -> Unit,
  onSelectProfile: (SoftwareProfileEntity?) -> Unit,
  onRunProfile: (SoftwareProfileEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier,
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      RuntimeHeroBanner(
        hostAbi = hostAbi,
        hostKernelRelease = hostKernelRelease,
        onImportClick = onImportClick,
      )
    }

    item {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(SoftwareFilter.entries) { entry ->
          FilterChip(
            selected = filter == entry,
            onClick = { onFilterChange(entry) },
            label = { Text(entry.label) },
            modifier = Modifier.testTag("filter_chip_${entry.name.lowercase()}"),
          )
        }
      }
    }

    if (profiles.isEmpty()) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(24.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Default.Code,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(36.dp),
            )
            Text(
              text = "No executables match this filter",
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = "Import a Linux ELF binary, POSIX .sh script, or Windows .exe to inspect and launch.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    } else {
      items(profiles, key = { it.id }) { profile ->
        SoftwareProfileCard(
          profile = profile,
          isSelected = selectedProfile?.id == profile.id,
          onClick = { onSelectProfile(profile) },
          onRunClick = { onRunProfile(profile) },
        )
      }
    }
  }
}

@Composable
private fun RuntimeHeroBanner(
  hostAbi: String,
  hostKernelRelease: String,
  onImportClick: () -> Unit,
) {
  Card(
    shape = MaterialTheme.shapes.large,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Box(modifier = Modifier.fillMaxWidth()) {
      Image(
        painter = painterResource(id = R.drawable.img_runtime_banner),
        contentDescription = "LinExec userspace runtime architecture banner",
        contentScale = ContentScale.Crop,
        modifier = Modifier.matchParentSize(),
      )
      Box(
        modifier =
          Modifier.matchParentSize()
            .background(
              Brush.horizontalGradient(
                colors =
                  listOf(
                    MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                    MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                  )
              )
            )
      )
      Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = "USERSPACE RUNTIME",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = "WINE READY",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onTertiaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }

        Text(
          text = "Linux Software Runner",
          style = MaterialTheme.typography.headlineMedium,
          color = Color.White,
        )
        Text(
          text = "Runs Linux ELF64 executables & POSIX tools directly via syscall translation — no full Linux OS image required.",
          style = MaterialTheme.typography.bodyMedium,
          color = Color.White.copy(alpha = 0.82f),
        )
        Text(
          text = "Host ABI: $hostAbi  •  Kernel: $hostKernelRelease",
          style = MonoTerminalStyle,
          color = MaterialTheme.colorScheme.primary,
        )
        Button(
          onClick = onImportClick,
          modifier = Modifier.testTag("import_binary_button").minimumInteractiveComponentSize(),
        ) {
          Icon(imageVector = Icons.Default.Add, contentDescription = null)
          Spacer(Modifier.width(8.dp))
          Text("Import ELF / .exe / .sh")
        }
      }
    }
  }
}

@Composable
private fun SoftwareProfileCard(
  profile: SoftwareProfileEntity,
  isSelected: Boolean,
  onClick: () -> Unit,
  onRunClick: () -> Unit,
) {
  val semantic = LocalLinExecColors.current
  val isPe = profile.formatLabel.startsWith("PE")
  val isScript = profile.formatLabel.contains("Script")
  val badgeBg =
    when {
      isPe -> semantic.wineBadgeBg
      isScript -> semantic.hostBadgeBg
      else -> semantic.elfBadgeBg
    }
  val badgeFg =
    when {
      isPe -> semantic.wineBadgeText
      isScript -> semantic.hostBadgeText
      else -> semantic.elfBadgeText
    }
  val leadingIcon =
    when {
      isPe -> Icons.Default.Window
      isScript -> Icons.Default.Terminal
      else -> Icons.Default.Memory
    }

  Card(
    shape = MaterialTheme.shapes.medium,
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (isSelected) MaterialTheme.colorScheme.surfaceVariant
          else MaterialTheme.colorScheme.surface
      ),
    border =
      BorderStroke(
        width = if (isSelected) 1.5.dp else 1.dp,
        color =
          if (isSelected) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.outlineVariant,
      ),
    modifier =
      Modifier.fillMaxWidth()
        .clip(MaterialTheme.shapes.medium)
        .clickable(onClick = onClick)
        .testTag("software_card_${profile.name}"),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Surface(
        color = badgeBg,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.size(44.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = leadingIcon,
            contentDescription = profile.formatLabel,
            tint = badgeFg,
          )
        }
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = profile.name,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = profile.description,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FormatPill(text = profile.formatLabel, bg = badgeBg, fg = badgeFg)
          FormatPill(
            text = profile.archLabel,
            bg = MaterialTheme.colorScheme.surfaceVariant,
            fg = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      IconButton(
        onClick = onRunClick,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("run_profile_${profile.name}"),
      ) {
        Icon(
          imageVector = Icons.Default.PlayArrow,
          contentDescription = "Run ${profile.name}",
          tint = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}

@Composable
private fun FormatPill(text: String, bg: Color, fg: Color) {
  Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = fg,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
    )
  }
}

@Composable
private fun BinaryInspectorDetail(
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
              contentDescription = "Back to executables list",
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

    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Binary Header Inspection", style = MaterialTheme.typography.titleMedium)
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
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Compatibility Notes", style = MaterialTheme.typography.labelLarge)
          inspection.compatibilityNotes.forEach { note ->
            Text("• $note", style = MaterialTheme.typography.bodyMedium)
          }
        }
      }
    }

    if (inspection.segments.isNotEmpty()) {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("ELF Program Segments (${inspection.segments.size})", style = MaterialTheme.typography.titleMedium)
          inspection.segments.take(8).forEach { seg ->
            Text(
              text = "${seg.type} [${seg.flags}] vaddr=0x${seg.virtualAddress.toString(16)} mem=${seg.memorySize}B",
              style = MonoTerminalStyle,
              color = MaterialTheme.colorScheme.secondary,
            )
          }
        }
      }
    }

    if (inspection.neededLibraries.isNotEmpty()) {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Dynamic Library Dependencies (DT_NEEDED)", style = MaterialTheme.typography.titleMedium)
          inspection.neededLibraries.forEach { lib ->
            Text("• $lib", style = MonoTerminalStyle, color = MaterialTheme.colorScheme.tertiary)
          }
        }
      }
    }

    if (inspection.peImports.isNotEmpty()) {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Windows PE DLL Imports (Wine Mapping)", style = MaterialTheme.typography.titleMedium)
          inspection.peImports.take(12).forEach { imp ->
            Text(
              text = "${imp.dllName} -> ${imp.wineSupportStatus}",
              style = MonoTerminalStyle,
              color = MaterialTheme.colorScheme.tertiary,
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
      label = { Text("Environment variables (KEY=VALUE per line)") },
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
        Text("Save Config")
      }
      Button(
        onClick = onRun,
        enabled = !isRunning,
        modifier = Modifier.weight(1.2f).minimumInteractiveComponentSize().testTag("run_selected_binary_button"),
      ) {
        Icon(Icons.Default.PlayArrow, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        val label =
          when (inspection.kind) {
            BinaryKind.PE32, BinaryKind.PE32_PLUS -> "Inspect in Wine"
            else -> "Run Executable"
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
private fun EmptyInspectorPlaceholder() {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxSize(),
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = Icons.Default.Memory,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(48.dp),
      )
      Spacer(Modifier.height(12.dp))
      Text("Select an executable to inspect", style = MaterialTheme.typography.titleMedium)
      Spacer(Modifier.height(6.dp))
      Text(
        text = "View ELF/PE headers, segment mappings, DLL/library dependencies, and configure argv/environment variables.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
