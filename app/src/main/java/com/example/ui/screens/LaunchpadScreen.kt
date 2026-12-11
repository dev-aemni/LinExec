package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Window
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.SoftwareProfileEntity
import com.example.runtime.binary.BinaryInspection
import com.example.runtime.compat.WinePrefixConfig
import com.example.runtime.x11.X11DisplayConfig
import com.example.runtime.x11.X11WindowKind
import com.example.ui.theme.LocalLinExecColors
import com.example.ui.theme.MonoTerminalStyle
import com.example.ui.theme.NeuSurface

private enum class SoftwareFilter(val label: String) {
  ALL("All"),
  GUI("X11 / GUI"),
  ELF("ELF64"),
  SCRIPTS("POSIX"),
  WINE("Windows PE"),
}

@Composable
fun LaunchpadScreen(
  profiles: List<SoftwareProfileEntity>,
  selectedProfile: SoftwareProfileEntity?,
  selectedInspection: BinaryInspection?,
  x11Config: X11DisplayConfig,
  wineConfig: WinePrefixConfig,
  hostAbi: String,
  hostKernelRelease: String,
  isRunning: Boolean,
  onImportClick: () -> Unit,
  onImportFolderClick: () -> Unit,
  onOpenX11Desktop: () -> Unit,
  onOpenContainer: (X11WindowKind) -> Unit,
  onCycleResolution: () -> Unit,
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
        SoftwareFilter.GUI -> profiles.filter { it.name.startsWith("x11_") || it.formatLabel.startsWith("PE") }
        SoftwareFilter.ELF -> profiles.filter { it.formatLabel.startsWith("ELF") }
        SoftwareFilter.SCRIPTS -> profiles.filter { it.formatLabel.contains("Script") }
        SoftwareFilter.WINE -> profiles.filter { it.formatLabel.startsWith("PE") }
      }
    }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isWide = maxWidth >= 760.dp

    if (isWide) {
      Row(modifier = Modifier.fillMaxSize()) {
        WorkstationLauncherPane(
          profiles = filteredProfiles,
          selectedProfile = selectedProfile,
          filter = filter,
          onFilterChange = { filter = it },
          x11Config = x11Config,
          wineConfig = wineConfig,
          hostAbi = hostAbi,
          hostKernelRelease = hostKernelRelease,
          onImportClick = onImportClick,
          onImportFolderClick = onImportFolderClick,
          onOpenX11Desktop = onOpenX11Desktop,
          onOpenContainer = onOpenContainer,
          onCycleResolution = onCycleResolution,
          onSelectProfile = onSelectProfile,
          onRunProfile = onRunProfile,
          modifier = Modifier.weight(1.08f).fillMaxHeight(),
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
        WorkstationLauncherPane(
          profiles = filteredProfiles,
          selectedProfile = selectedProfile,
          filter = filter,
          onFilterChange = { filter = it },
          x11Config = x11Config,
          wineConfig = wineConfig,
          hostAbi = hostAbi,
          hostKernelRelease = hostKernelRelease,
          onImportClick = onImportClick,
          onImportFolderClick = onImportFolderClick,
          onOpenX11Desktop = onOpenX11Desktop,
          onOpenContainer = onOpenContainer,
          onCycleResolution = onCycleResolution,
          onSelectProfile = onSelectProfile,
          onRunProfile = onRunProfile,
          modifier = Modifier.fillMaxSize(),
        )
      }
    }
  }
}

@Composable
private fun WorkstationLauncherPane(
  profiles: List<SoftwareProfileEntity>,
  selectedProfile: SoftwareProfileEntity?,
  filter: SoftwareFilter,
  onFilterChange: (SoftwareFilter) -> Unit,
  x11Config: X11DisplayConfig,
  wineConfig: WinePrefixConfig,
  hostAbi: String,
  hostKernelRelease: String,
  onImportClick: () -> Unit,
  onImportFolderClick: () -> Unit,
  onOpenX11Desktop: () -> Unit,
  onOpenContainer: (X11WindowKind) -> Unit,
  onCycleResolution: () -> Unit,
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
      WorkstationHeader(
        hostAbi = hostAbi,
        hostKernelRelease = hostKernelRelease,
        onImportClick = onImportClick,
        onImportFolderClick = onImportFolderClick,
        onOpenX11Desktop = onOpenX11Desktop,
      )
    }

    item {
      Text(
        text = "CONTAINERS",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
      )
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        ContainerCard(
          title = "Linux X11",
          subtitle = "${x11Config.width}×${x11Config.height} • ELF64 VM",
          actionLabel = "Launch",
          icon = Icons.Default.DesktopWindows,
          secondaryChip = "Change Res",
          onSecondaryClick = onCycleResolution,
          onLaunch = { onOpenContainer(X11WindowKind.XTERM) },
          testTag = "container_linux_x11",
          modifier = Modifier.weight(1f),
        )
        ContainerCard(
          title = "Wine Prefix",
          subtitle = "${wineConfig.windowsVersion} • ${wineConfig.wineArch}",
          actionLabel = "Open",
          icon = Icons.Default.Window,
          secondaryChip = wineConfig.graphicsBackend.substringBefore(" "),
          onSecondaryClick = { onOpenContainer(X11WindowKind.WINE_CONTAINER) },
          onLaunch = { onOpenContainer(X11WindowKind.WINE_CONTAINER) },
          testTag = "container_wine_prefix",
          modifier = Modifier.weight(1f),
        )
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "INSTALLED APPLICATIONS",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "${profiles.size} binaries",
          style = MonoTerminalStyle.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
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
        NeuSurface(cornerRadius = 12.dp, isInset = true, modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier.padding(24.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Default.Code,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(30.dp),
            )
            Text(
              text = "No matching executables",
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = "Import an ELF64 binary, POSIX script, or Windows .exe from storage.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    } else {
      items(profiles, key = { it.id }) { profile ->
        WorkstationAppRow(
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
private fun WorkstationHeader(
  hostAbi: String,
  hostKernelRelease: String,
  onImportClick: () -> Unit,
  onImportFolderClick: () -> Unit,
  onOpenX11Desktop: () -> Unit,
) {
  NeuSurface(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "LinExec Workstation",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Userspace ELF64 / POSIX & Wine Runtime",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Text(
        text = "ABI: $hostAbi  •  Kernel: $hostKernelRelease",
        style = MonoTerminalStyle.copy(fontSize = 11.sp),
        color = MaterialTheme.colorScheme.primary,
      )

      Button(
        onClick = onOpenX11Desktop,
        modifier =
          Modifier.fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("open_x11_desktop_button"),
      ) {
        Icon(Icons.Default.DesktopWindows, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Open X11 Display")
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
          onClick = onImportClick,
          modifier =
            Modifier.weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("import_binary_button"),
        ) {
          Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Import File")
        }
        OutlinedButton(
          onClick = onImportFolderClick,
          modifier =
            Modifier.weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("import_folder_button"),
        ) {
          Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Import Folder")
        }
      }
    }
  }
}

@Composable
private fun ContainerCard(
  title: String,
  subtitle: String,
  actionLabel: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  secondaryChip: String,
  onSecondaryClick: () -> Unit,
  onLaunch: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalLinExecColors.current
  NeuSurface(
    cornerRadius = 12.dp,
    onClick = onLaunch,
    modifier = modifier.testTag(testTag),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier.size(34.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(semantic.neuInset)
              .border(1.dp, semantic.terminalBorder, RoundedCornerShape(8.dp)),
        ) {
          Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
        }

        Box(
          modifier =
            Modifier.clip(RoundedCornerShape(6.dp))
              .background(semantic.neuInset)
              .border(1.dp, semantic.terminalBorder, RoundedCornerShape(6.dp))
              .clickable(onClick = onSecondaryClick)
              .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
          Text(
            text = secondaryChip,
            style = MonoTerminalStyle.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MonoTerminalStyle.copy(fontSize = 10.5.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier.fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(semantic.neuElevated)
            .border(1.dp, semantic.terminalBorder, RoundedCornerShape(6.dp))
            .clickable(onClick = onLaunch),
      ) {
        Text(
          text = actionLabel,
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}

@Composable
private fun WorkstationAppRow(
  profile: SoftwareProfileEntity,
  isSelected: Boolean,
  onClick: () -> Unit,
  onRunClick: () -> Unit,
) {
  val semantic = LocalLinExecColors.current
  val isPe = profile.formatLabel.startsWith("PE")
  val isScript = profile.formatLabel.contains("Script")
  val leadingIcon =
    when {
      isPe -> Icons.Default.Window
      isScript -> Icons.Default.Terminal
      profile.name.startsWith("x11_") -> Icons.Default.DesktopWindows
      else -> Icons.Default.Memory
    }

  NeuSurface(
    cornerRadius = 12.dp,
    isSelected = isSelected,
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().testTag("software_card_${profile.name}"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier.size(42.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(semantic.neuInset)
            .border(1.dp, semantic.terminalBorder, RoundedCornerShape(8.dp)),
      ) {
        Icon(
          imageVector = leadingIcon,
          contentDescription = profile.formatLabel,
          tint = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.size(20.dp),
        )
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = profile.name,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${profile.formatLabel} • ${profile.archLabel}",
          style = MonoTerminalStyle.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = profile.description,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier.size(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(semantic.neuInset)
            .border(1.dp, semantic.terminalBorder, RoundedCornerShape(8.dp)),
      ) {
        IconButton(
          onClick = onRunClick,
          modifier =
            Modifier.fillMaxSize()
              .minimumInteractiveComponentSize()
              .testTag("run_profile_${profile.name}"),
        ) {
          Icon(
            imageVector = Icons.Default.PlayArrow,
            contentDescription = "Launch ${profile.name}",
            tint = MaterialTheme.colorScheme.primary,
          )
        }
      }
    }
  }
}
