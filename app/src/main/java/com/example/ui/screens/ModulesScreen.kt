package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Window
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.example.runtime.compat.CompatibilityModuleStatus
import com.example.runtime.compat.WinePrefixConfig
import com.example.ui.theme.LocalLinExecColors
import com.example.ui.theme.MonoTerminalStyle

private val winVersions = listOf("Windows 11", "Windows 10", "Windows 7")
private val wineArches = listOf("win64", "win32")
private val graphicsBackends = listOf("Vulkan (Turnip / Zink)", "OpenGL (VirGL)", "Software")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModulesScreen(
  modules: List<CompatibilityModuleStatus>,
  wineConfig: WinePrefixConfig,
  onSaveWineConfig: (WinePrefixConfig) -> Unit,
  modifier: Modifier = Modifier,
) {
  var draft by remember(wineConfig) { mutableStateOf(wineConfig) }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Compatibility Architecture", style = MaterialTheme.typography.titleLarge)
        Text(
          text = "Modular execution backends enabling Linux ELF binaries now and Wine Win32/Win64 .exe support.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    items(modules, key = { it.id }) { mod ->
      val semantic = LocalLinExecColors.current
      val badgeBg = if (mod.isActive) semantic.hostBadgeBg else semantic.wineBadgeBg
      val badgeFg = if (mod.isActive) semantic.hostBadgeText else semantic.wineBadgeText

      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("module_card_${mod.id}"),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.weight(1f),
            ) {
              Icon(
                imageVector = if (mod.id == "wine_bridge") Icons.Default.Window else Icons.Default.Layers,
                contentDescription = null,
                tint = badgeFg,
              )
              Column {
                Text(mod.name, style = MaterialTheme.typography.titleMedium)
                Text(
                  mod.subtitle,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Surface(color = badgeBg, shape = RoundedCornerShape(6.dp)) {
              Text(
                text = mod.stateLabel,
                style = MaterialTheme.typography.labelSmall,
                color = badgeFg,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }

          Text(mod.details, style = MaterialTheme.typography.bodyMedium)

          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            mod.supportedFormats.forEach { tag ->
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(6.dp),
              ) {
                Text(
                  text = tag,
                  style = MonoTerminalStyle,
                  color = MaterialTheme.colorScheme.secondary,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }
          }
        }
      }
    }

    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(
            text = "Wine Prefix & Box64 Configuration",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.tertiary,
          )
          Text(
            text = "Configure WINEPREFIX parameters and DLL overrides used by the pluggable WineExecutionProvider for .exe binaries.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Text("Windows Target Version", style = MaterialTheme.typography.labelLarge)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            winVersions.forEach { ver ->
              FilterChip(
                selected = draft.windowsVersion == ver,
                onClick = { draft = draft.copy(windowsVersion = ver) },
                label = { Text(ver) },
              )
            }
          }

          Text("Wine Architecture (WINEARCH)", style = MaterialTheme.typography.labelLarge)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            wineArches.forEach { arch ->
              FilterChip(
                selected = draft.wineArch == arch,
                onClick = { draft = draft.copy(wineArch = arch) },
                label = { Text(arch) },
              )
            }
          }

          Text("Graphics Translation Layer", style = MaterialTheme.typography.labelLarge)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            graphicsBackends.forEach { gfx ->
              FilterChip(
                selected = draft.graphicsBackend == gfx,
                onClick = { draft = draft.copy(graphicsBackend = gfx) },
                label = { Text(gfx) },
              )
            }
          }

          OutlinedTextField(
            value = draft.dllOverrides,
            onValueChange = { draft = draft.copy(dllOverrides = it) },
            label = { Text("WINEDLLOVERRIDES") },
            textStyle = MonoTerminalStyle,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("wine_dll_overrides_input"),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Enable Wine ESync", style = MaterialTheme.typography.labelLarge)
              Text(
                "Eventfd-based synchronization for multi-threaded Win32 apps",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = draft.esyncEnabled,
              onCheckedChange = { draft = draft.copy(esyncEnabled = it) },
              modifier = Modifier.testTag("wine_esync_switch"),
            )
          }

          Button(
            onClick = { onSaveWineConfig(draft) },
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("save_wine_config_button"),
          ) {
            Icon(Icons.Default.Save, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Save Wine Layer Configuration")
          }
        }
      }
    }
  }
}
