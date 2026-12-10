package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ui.ConsoleOutputBlock
import com.example.ui.theme.LocalLinExecColors
import com.example.ui.theme.MonoTerminalStyle

private val quickCommands =
  listOf(
    "uname -a",
    "id",
    "ls -la /",
    "cat ../etc/os-release",
    "hello_x86_64.elf",
    "fib_x86_64.elf",
    "sysinfo_arm64.elf",
    "env | head -n 12",
  )

@Composable
fun ConsoleScreen(
  blocks: List<ConsoleOutputBlock>,
  commandInput: String,
  straceEnabled: Boolean,
  isRunning: Boolean,
  onCommandInputChange: (String) -> Unit,
  onExecuteCommand: (String) -> Unit,
  onToggleStrace: () -> Unit,
  onClearConsole: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  LaunchedEffect(blocks.size) {
    if (blocks.isNotEmpty()) {
      listState.animateScrollToItem(blocks.lastIndex)
    }
  }

  Column(modifier = modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column {
        Text("Execution Console", style = MaterialTheme.typography.titleLarge)
        Text(
          text = "Isolated POSIX Shell + Userspace ELF Syscall Trace",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
          selected = straceEnabled,
          onClick = onToggleStrace,
          leadingIcon = { Icon(Icons.Default.BugReport, contentDescription = null) },
          label = { Text("strace") },
          modifier = Modifier.testTag("toggle_strace_chip"),
        )
        IconButton(
          onClick = onClearConsole,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_console_button"),
        ) {
          Icon(Icons.Default.DeleteSweep, contentDescription = "Clear console output")
        }
      }
    }

    if (isRunning) {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    LazyRow(
      contentPadding = PaddingValues(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(quickCommands) { cmd ->
        AssistChip(
          onClick = { onExecuteCommand(cmd) },
          label = { Text(cmd, style = MaterialTheme.typography.labelSmall) },
          modifier = Modifier.testTag("quick_cmd_${cmd.take(10)}"),
        )
      }
    }

    LazyColumn(
      state = listState,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (blocks.isEmpty()) {
        item {
          Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Console cleared. Tap a quick command chip or enter any POSIX command or ELF binary name below.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(16.dp),
            )
          }
        }
      } else {
        items(blocks, key = { it.id }) { block ->
          TerminalBlockCard(block = block, showStrace = straceEnabled)
        }
      }
    }

    Surface(
      tonalElevation = 4.dp,
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = commandInput,
          onValueChange = onCommandInputChange,
          placeholder = { Text("linexec:~/ $ uname -a", style = MonoTerminalStyle) },
          singleLine = true,
          textStyle = MonoTerminalStyle,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
          keyboardActions = KeyboardActions(onSend = { onExecuteCommand(commandInput) }),
          modifier = Modifier.weight(1f).testTag("console_command_input"),
        )
        FilledIconButton(
          onClick = { onExecuteCommand(commandInput) },
          enabled = !isRunning && commandInput.isNotBlank(),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("console_send_button"),
        ) {
          Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Execute command")
        }
      }
    }
  }
}

@Composable
private fun TerminalBlockCard(
  block: ConsoleOutputBlock,
  showStrace: Boolean,
) {
  val semantic = LocalLinExecColors.current
  var traceExpanded by remember(block.id) { mutableStateOf(false) }

  Card(
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = semantic.terminalBg),
    border = BorderStroke(1.dp, semantic.terminalBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "$ ${block.title}",
          style = MonoTerminalStyle,
          color = semantic.terminalPrompt,
          modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(4.dp)) {
            Text(
              text = block.backendBadge,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
          val exitBg =
            if (block.exitCode == 0) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.errorContainer
          val exitFg =
            if (block.exitCode == 0) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onErrorContainer
          Surface(color = exitBg, shape = RoundedCornerShape(4.dp)) {
            Text(
              text = "EXIT ${block.exitCode}",
              style = MaterialTheme.typography.labelSmall,
              color = exitFg,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
      }

      if (block.stdout.isNotEmpty()) {
        Text(
          text = block.stdout.trimEnd('\n'),
          style = MonoTerminalStyle,
          color = semantic.terminalStdout,
        )
      }

      if (block.stderr.isNotEmpty()) {
        Text(
          text = block.stderr.trimEnd('\n'),
          style = MonoTerminalStyle,
          color = semantic.terminalStderr,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val meta =
          if (block.instructionsExecuted > 0) {
            "${block.durationMs} ms • ${block.instructionsExecuted} insns • ${block.syscallTrace.size} syscalls"
          } else {
            "${block.durationMs} ms"
          }
        Text(
          text = meta,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      if (showStrace && block.syscallTrace.isNotEmpty()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
              .clickable { traceExpanded = !traceExpanded }
              .padding(horizontal = 8.dp, vertical = 6.dp)
              .testTag("strace_toggle_${block.id}"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "strace (${block.syscallTrace.size} Linux syscalls)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
          )
          Icon(
            imageVector = if (traceExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = "Toggle syscall trace",
            tint = MaterialTheme.colorScheme.secondary,
          )
        }
        AnimatedVisibility(visible = traceExpanded) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            block.syscallTrace.forEach { ev ->
              Text(
                text = "#${ev.seq} ${ev.name}(${ev.argsSummary}) = ${ev.returnValue}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}
