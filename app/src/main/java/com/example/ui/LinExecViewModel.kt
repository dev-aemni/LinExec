package com.example.ui

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LinExecRepository
import com.example.data.RootFsEntry
import com.example.data.RootFsManager
import com.example.data.db.ExecutionHistoryEntity
import com.example.data.db.LinExecDatabase
import com.example.data.db.SoftwareProfileEntity
import com.example.runtime.binary.BinaryInspection
import com.example.runtime.compat.BackendKind
import com.example.runtime.compat.CompatibilityModuleStatus
import com.example.runtime.compat.WinePrefixConfig
import com.example.runtime.vm.SyscallTraceEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
  LAUNCHPAD("Software"),
  CONSOLE("Console"),
  ROOTFS("RootFS"),
  MODULES("Modules"),
}

data class ConsoleOutputBlock(
  val id: Long,
  val title: String,
  val backendBadge: String,
  val exitCode: Int,
  val durationMs: Long,
  val instructionsExecuted: Long,
  val stdout: String,
  val stderr: String,
  val syscallTrace: List<SyscallTraceEvent> = emptyList(),
)

data class LinExecUiState(
  val activeTab: AppTab = AppTab.LAUNCHPAD,
  val isRunning: Boolean = false,
  val selectedProfile: SoftwareProfileEntity? = null,
  val selectedInspection: BinaryInspection? = null,
  val straceEnabled: Boolean = true,
  val consoleBlocks: List<ConsoleOutputBlock> = emptyList(),
  val commandInput: String = "",
  val currentRootFsPath: String = "/home/user",
  val rootFsEntries: List<RootFsEntry> = emptyList(),
  val previewFilePath: String? = null,
  val previewFileContent: String? = null,
  val previewBinaryInspection: BinaryInspection? = null,
  val statusBannerMessage: String? = null,
  val hostAbi: String = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a",
  val hostKernelRelease: String = System.getProperty("os.version") ?: "Linux",
)

class LinExecViewModel(application: Application) : AndroidViewModel(application) {

  private val rootFs = RootFsManager(application)
  private val dao = LinExecDatabase.getInstance(application).linExecDao()
  private val repository = LinExecRepository(dao, rootFs)

  val profiles: StateFlow<List<SoftwareProfileEntity>> =
    repository.profiles.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val history: StateFlow<List<ExecutionHistoryEntity>> =
    repository.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val wineConfig: StateFlow<WinePrefixConfig> =
    repository.wineConfig.stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(5000),
      WinePrefixConfig(),
    )

  val modules: StateFlow<List<CompatibilityModuleStatus>> =
    wineConfig
      .map { repository.getModulesOverview(it) }
      .stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        repository.getModulesOverview(WinePrefixConfig()),
      )

  private val _uiState = MutableStateFlow(LinExecUiState())
  val uiState: StateFlow<LinExecUiState> = _uiState.asStateFlow()

  private var blockSeq = 1L

  init {
    viewModelScope.launch {
      repository.initializeEnvironment()
      refreshRootFs(_uiState.value.currentRootFsPath)
      appendWelcomeConsole()
    }
  }

  private fun appendWelcomeConsole() {
    val welcome =
      ConsoleOutputBlock(
        id = blockSeq++,
        title = "linexec-init --check-env",
        backendBadge = "USERSPACE READY",
        exitCode = 0,
        durationMs = 2,
        instructionsExecuted = 0,
        stdout =
          "LinExec Userspace Linux Software Runtime v1.0\n" +
            "Host Kernel : Linux ${System.getProperty("os.version") ?: ""} (${Build.SUPPORTED_ABIS.joinToString()})\n" +
            "ELF VM      : x86-64 & AArch64 static ELF64 + syscall bridge active\n" +
            "Host POSIX  : /system/bin/sh isolated rootfs sandbox active\n" +
            "Wine Bridge : Modular PE32/PE32+ layer ready for Box64/Wine provider\n",
        stderr = "",
      )
    _uiState.update { it.copy(consoleBlocks = listOf(welcome)) }
  }

  fun selectTab(tab: AppTab) {
    _uiState.update { it.copy(activeTab = tab) }
  }

  fun selectProfile(profile: SoftwareProfileEntity?) {
    if (profile == null) {
      _uiState.update { it.copy(selectedProfile = null, selectedInspection = null) }
      return
    }
    viewModelScope.launch {
      val inspection = repository.inspectProfile(profile)
      _uiState.update { it.copy(selectedProfile = profile, selectedInspection = inspection) }
    }
  }

  fun updateProfileArgsAndEnv(profile: SoftwareProfileEntity, args: String, envVars: String) {
    viewModelScope.launch {
      val updated = profile.copy(arguments = args, envVars = envVars)
      repository.updateProfileConfig(updated)
      _uiState.update {
        it.copy(
          selectedProfile = updated,
          statusBannerMessage = "Saved launch configuration for ${profile.name}",
        )
      }
    }
  }

  fun deleteProfile(profile: SoftwareProfileEntity) {
    viewModelScope.launch {
      repository.deleteProfile(profile)
      _uiState.update {
        it.copy(
          selectedProfile = if (it.selectedProfile?.id == profile.id) null else it.selectedProfile,
          selectedInspection =
            if (it.selectedProfile?.id == profile.id) null else it.selectedInspection,
          statusBannerMessage = "Removed ${profile.name}",
        )
      }
      refreshRootFs(_uiState.value.currentRootFsPath)
    }
  }

  fun importExternalBinary(fileName: String, bytes: ByteArray) {
    viewModelScope.launch {
      val imported = repository.importBinary(fileName, bytes)
      val inspection = repository.inspectProfile(imported)
      _uiState.update {
        it.copy(
          selectedProfile = imported,
          selectedInspection = inspection,
          statusBannerMessage = "Imported ${imported.name} (${imported.formatLabel})",
        )
      }
      refreshRootFs(_uiState.value.currentRootFsPath)
    }
  }

  fun runProfile(profile: SoftwareProfileEntity, switchToConsole: Boolean = true) {
    viewModelScope.launch {
      _uiState.update { it.copy(isRunning = true) }
      val result = repository.executeProfile(profile, wineConfig.value)
      val block =
        ConsoleOutputBlock(
          id = blockSeq++,
          title =
            buildString {
              append("./${profile.name}")
              if (profile.arguments.isNotBlank()) append(" ${profile.arguments}")
            },
          backendBadge = result.backend.badge,
          exitCode = result.exitCode,
          durationMs = result.durationMs,
          instructionsExecuted = result.instructionsExecuted,
          stdout = result.stdout,
          stderr = result.stderr,
          syscallTrace = result.syscallTrace,
        )
      _uiState.update { state ->
        state.copy(
          isRunning = false,
          activeTab = if (switchToConsole) AppTab.CONSOLE else state.activeTab,
          consoleBlocks = state.consoleBlocks + block,
        )
      }
    }
  }

  fun onCommandInputChange(value: String) {
    _uiState.update { it.copy(commandInput = value) }
  }

  fun runShellCommand(rawCommand: String = _uiState.value.commandInput) {
    val cmd = rawCommand.trim()
    if (cmd.isEmpty()) return
    viewModelScope.launch {
      _uiState.update { it.copy(isRunning = true, commandInput = "") }
      // Check if user invoked one of the bundled ELF binaries by name or path
      val matchedProfile =
        profiles.value.firstOrNull {
          cmd == it.name || cmd == "./${it.name}" || cmd == it.virtualPath
        }
      if (matchedProfile != null && matchedProfile.formatLabel.startsWith("ELF")) {
        runProfile(matchedProfile, switchToConsole = false)
        return@launch
      }

      val res = repository.runShellCommand(cmd, "/home/user")
      val block =
        ConsoleOutputBlock(
          id = blockSeq++,
          title = cmd,
          backendBadge = BackendKind.ANDROID_KERNEL_HOST.badge,
          exitCode = res.exitCode,
          durationMs = res.durationMs,
          instructionsExecuted = 0L,
          stdout = res.stdout,
          stderr = res.stderr,
        )
      _uiState.update {
        it.copy(
          isRunning = false,
          consoleBlocks = it.consoleBlocks + block,
        )
      }
      refreshRootFs(_uiState.value.currentRootFsPath)
    }
  }

  fun toggleStrace() {
    _uiState.update { it.copy(straceEnabled = !it.straceEnabled) }
  }

  fun clearConsole() {
    _uiState.update { it.copy(consoleBlocks = emptyList()) }
  }

  fun navigateRootFs(path: String) {
    refreshRootFs(path)
  }

  fun navigateRootFsUp() {
    val current = _uiState.value.currentRootFsPath
    if (current == "/" || current.isEmpty()) return
    val parent = current.substringBeforeLast('/', "").ifEmpty { "/" }
    refreshRootFs(parent)
  }

  fun openRootFsEntry(entry: RootFsEntry) {
    if (entry.isDirectory) {
      refreshRootFs(entry.virtualPath)
      return
    }
    viewModelScope.launch {
      val inspection = repository.inspectVirtualFile(entry.virtualPath)
      val isBinary =
        entry.name.endsWith(".elf") ||
          entry.name.endsWith(".exe") ||
          inspection.kind.label.startsWith("ELF") ||
          inspection.kind.label.startsWith("PE")
      val text =
        if (isBinary) {
          "[Binary payload: ${entry.sizeBytes} bytes, SHA-256 prefix ${inspection.sha256Short}]"
        } else {
          repository.readVirtualTextFile(entry.virtualPath)
        }
      _uiState.update {
        it.copy(
          previewFilePath = entry.virtualPath,
          previewFileContent = text,
          previewBinaryInspection = inspection,
        )
      }
    }
  }

  fun closeFilePreview() {
    _uiState.update {
      it.copy(previewFilePath = null, previewFileContent = null, previewBinaryInspection = null)
    }
  }

  fun createScriptOrFile(fileName: String, content: String) {
    val cleanName = fileName.trim().replace("/", "_")
    if (cleanName.isEmpty()) return
    val baseDir = _uiState.value.currentRootFsPath.trimEnd('/')
    val vPath = "$baseDir/$cleanName"
    viewModelScope.launch {
      repository.writeVirtualTextFile(vPath, content)
      if (cleanName.endsWith(".sh")) {
        repository.importBinary(cleanName, content.toByteArray(Charsets.UTF_8))
      }
      refreshRootFs(_uiState.value.currentRootFsPath)
      _uiState.update { it.copy(statusBannerMessage = "Created $vPath") }
    }
  }

  fun deleteRootFsEntry(entry: RootFsEntry) {
    viewModelScope.launch {
      repository.deleteVirtualEntry(entry.virtualPath)
      refreshRootFs(_uiState.value.currentRootFsPath)
      _uiState.update { it.copy(statusBannerMessage = "Deleted ${entry.name}") }
    }
  }

  fun runVirtualScriptOrFile(virtualPath: String) {
    viewModelScope.launch {
      val fileName = virtualPath.substringAfterLast('/')
      val existing = profiles.value.firstOrNull { it.virtualPath == virtualPath }
      if (existing != null) {
        closeFilePreview()
        runProfile(existing, switchToConsole = true)
      } else {
        val bytes = rootFs.readFileBytes(virtualPath)
        val profile = repository.importBinary(fileName, bytes)
        closeFilePreview()
        runProfile(profile, switchToConsole = true)
      }
    }
  }

  fun saveWineConfig(config: WinePrefixConfig) {
    viewModelScope.launch {
      repository.saveWineConfig(config)
      _uiState.update { it.copy(statusBannerMessage = "Updated Wine Compatibility configuration") }
    }
  }

  fun clearStatusMessage() {
    _uiState.update { it.copy(statusBannerMessage = null) }
  }

  private fun refreshRootFs(path: String) {
    val normalized = if (path.isEmpty()) "/" else path
    val entries = repository.listRootFs(normalized)
    _uiState.update {
      it.copy(
        currentRootFsPath = normalized,
        rootFsEntries = entries,
      )
    }
  }
}
