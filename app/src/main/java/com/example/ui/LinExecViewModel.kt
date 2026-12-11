package com.example.ui

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LinExecRepository
import com.example.data.RootFsEntry
import com.example.data.RootFsManager
import com.example.data.SafFolderImporter
import com.example.data.db.ExecutionHistoryEntity
import com.example.data.db.LinExecDatabase
import com.example.data.db.SoftwareProfileEntity
import com.example.runtime.binary.BinaryInspection
import com.example.runtime.binary.BinaryKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.runtime.compat.BackendKind
import com.example.runtime.compat.CompatibilityModuleStatus
import com.example.runtime.compat.WinePrefixConfig
import com.example.runtime.vm.SyscallTraceEvent
import com.example.runtime.x11.PointerInputMode
import com.example.runtime.x11.X11DisplayConfig
import com.example.runtime.x11.X11KeyEvent
import com.example.runtime.x11.X11Window
import com.example.runtime.x11.X11WindowKind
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
  X11_DISPLAY("X11 Display"),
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
  // X11 Display & Winlator-style desktop state
  val x11Config: X11DisplayConfig = X11DisplayConfig(),
  val x11Windows: List<X11Window> = emptyList(),
  val focusedWindowId: Long? = null,
  val cursorX: Float = 640f,
  val cursorY: Float = 360f,
  val cursorPressed: Boolean = false,
  val isHardwareMouseActive: Boolean = false,
  val xtermInputBuffer: String = "",
  val xtermHistory: List<String> = emptyList(),
  val xtermHistoryIndex: Int = -1,
  val x11StartMenuOpen: Boolean = false,
  val x11ContextMenuPos: Pair<Float, Float>? = null,
  val x11KeyboardOpen: Boolean = false,
  val x11SoftImeActive: Boolean = false,
  val ctrlLocked: Boolean = false,
  val altLocked: Boolean = false,
  val shiftLocked: Boolean = false,
  val x11FileManagerEntries: List<RootFsEntry> = emptyList(),
  val x11FileManagerPath: String = "/usr/bin",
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
  private var windowSeq = 1L
  private var zCounter = 10

  init {
    viewModelScope.launch {
      repository.initializeEnvironment()
      refreshRootFs(_uiState.value.currentRootFsPath)
      val x11Files = repository.listRootFs("/usr/bin")
      val initialXterm =
        X11Window(
          id = windowSeq++,
          title = "xterm — linexec@android",
          kind = X11WindowKind.XTERM,
          x = 90f,
          y = 56f,
          width = 760f,
          height = 460f,
          zOrder = zCounter++,
          textLines =
            listOf(
              "LinExec X11 Session (1280x720) • ${Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"}",
              "Type POSIX commands or ELF binary names (e.g. x11_canvas_x86_64.elf, uname -a).",
            ),
          statusText = "PID 1042 • POSIX/ELF64",
        )
      _uiState.update {
        it.copy(
          x11Windows = listOf(initialXterm),
          focusedWindowId = initialXterm.id,
          x11FileManagerEntries = x11Files,
        )
      }
    }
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

  fun importExternalFolder(treeUri: Uri) {
    viewModelScope.launch {
      val (folderResult, executables) =
        withContext(Dispatchers.IO) {
          val copied = SafFolderImporter.copyTreeToRootFs(getApplication(), treeUri, rootFs)
          val profilesAdded = repository.importFolderFiles(copied)
          copied to profilesAdded
        }
      val firstExec = executables.firstOrNull()
      val firstInspect = firstExec?.let { repository.inspectProfile(it) }
      _uiState.update {
        it.copy(
          selectedProfile = firstExec ?: it.selectedProfile,
          selectedInspection = firstInspect ?: it.selectedInspection,
          statusBannerMessage =
            "Imported '${folderResult.folderName}' (${folderResult.totalFilesCopied} files, " +
              "${folderResult.sharedLibsCount} .so libs, ${executables.size} executables)",
        )
      }
      refreshRootFs(folderResult.virtualRootPath)
    }
  }

  fun runProfileInX11(profile: SoftwareProfileEntity) {
    viewModelScope.launch {
      _uiState.update { it.copy(isRunning = true) }
      val inspection = repository.inspectProfile(profile)
      val result = repository.executeProfile(profile, wineConfig.value)

      val newWindow =
        when {
          inspection.kind == BinaryKind.PE32 || inspection.kind == BinaryKind.PE32_PLUS -> {
            val lines =
              buildList {
                add("Wine Container: ${wineConfig.value.windowsVersion} (${wineConfig.value.wineArch})")
                add("Translator: ${wineConfig.value.cpuTranslator} • ${wineConfig.value.graphicsBackend}")
                addAll(result.stdout.lines().filter { it.isNotBlank() })
                if (result.stderr.isNotBlank()) addAll(result.stderr.lines().filter { it.isNotBlank() })
              }
            X11Window(
              id = windowSeq++,
              title = "Wine — ${profile.name}",
              kind = X11WindowKind.WINE_CONTAINER,
              x = 130f + ((windowSeq % 4) * 28f),
              y = 48f + ((windowSeq % 4) * 24f),
              width = 820f,
              height = 500f,
              zOrder = zCounter++,
              textLines = lines,
              statusText = "${inspection.kind.label} • ${inspection.architecture.label}",
            )
          }
          result.wroteToFramebuffer && result.framebufferBitmap != null -> {
            X11Window(
              id = windowSeq++,
              title = "${profile.name} — X11 /dev/fb0",
              kind = X11WindowKind.FRAMEBUFFER_APP,
              x = 160f + ((windowSeq % 4) * 26f),
              y = 44f + ((windowSeq % 4) * 22f),
              width = 720f,
              height = 490f,
              zOrder = zCounter++,
              fbWidth = 320,
              fbHeight = 200,
              fbBitmap = result.framebufferBitmap,
              textLines = result.stdout.lines().filter { it.isNotBlank() },
              statusText =
                "EXIT ${result.exitCode} • ${result.instructionsExecuted} insns • ${result.syscallTrace.size} syscalls",
            )
          }
          else -> {
            val outputLines =
              buildList {
                add("$ ./${profile.name.substringAfterLast('/')} ${profile.arguments}".trim())
                if (result.loadedLibraries.isNotEmpty()) {
                  add("ld-linux: linked ${result.loadedLibraries.joinToString(", ")}")
                }
                if (result.stdout.isNotBlank()) addAll(result.stdout.trimEnd('\n').lines())
                if (result.stderr.isNotBlank()) addAll(result.stderr.trimEnd('\n').lines())
                if (result.syscallTrace.isNotEmpty() && _uiState.value.straceEnabled) {
                  add("── strace (${result.syscallTrace.size} syscalls) ──")
                  result.syscallTrace.take(8).forEach { ev ->
                    add("  #${ev.seq} ${ev.name}(${ev.argsSummary}) = ${ev.returnValue}")
                  }
                }
                add("[Process exited with code ${result.exitCode} in ${result.durationMs}ms]")
              }
            X11Window(
              id = windowSeq++,
              title = "${profile.name} — xterm",
              kind = X11WindowKind.XTERM,
              x = 100f + ((windowSeq % 4) * 28f),
              y = 52f + ((windowSeq % 4) * 24f),
              width = 780f,
              height = 470f,
              zOrder = zCounter++,
              textLines = outputLines,
              statusText = "${result.backend.badge} • EXIT ${result.exitCode}",
            )
          }
        }

      _uiState.update { state ->
        state.copy(
          isRunning = false,
          activeTab = AppTab.X11_DISPLAY,
          x11Windows = state.x11Windows + newWindow,
          focusedWindowId = newWindow.id,
          x11StartMenuOpen = false,
          x11ContextMenuPos = null,
        )
      }
    }
  }

  // --- X11 Desktop Window Manager & Input Actions ---

  fun moveCursorBy(dx: Float, dy: Float) {
    _uiState.update { state ->
      val speed = state.x11Config.cursorSpeed
      val maxW = state.x11Config.width.toFloat()
      val maxH = state.x11Config.height.toFloat()
      state.copy(
        cursorX = (state.cursorX + dx * speed).coerceIn(0f, maxW),
        cursorY = (state.cursorY + dy * speed).coerceIn(0f, maxH),
      )
    }
  }

  fun setCursorPosition(x: Float, y: Float) {
    _uiState.update { state ->
      state.copy(
        cursorX = x.coerceIn(0f, state.x11Config.width.toFloat()),
        cursorY = y.coerceIn(0f, state.x11Config.height.toFloat()),
      )
    }
  }

  fun setCursorPressed(pressed: Boolean) {
    _uiState.update { it.copy(cursorPressed = pressed) }
  }

  fun setHardwareMouseActive(active: Boolean) {
    _uiState.update { state ->
      if (state.isHardwareMouseActive == active) state
      else state.copy(isHardwareMouseActive = active)
    }
  }

  fun setX11Resolution(width: Int, height: Int) {
    _uiState.update { state ->
      state.copy(
        x11Config = state.x11Config.copy(width = width, height = height),
        cursorX = state.cursorX.coerceIn(0f, width.toFloat()),
        cursorY = state.cursorY.coerceIn(0f, height.toFloat()),
      )
    }
  }

  fun openX11Container(kind: X11WindowKind) {
    val existing = _uiState.value.x11Windows.firstOrNull { it.kind == kind }
    if (existing != null) {
      focusWindow(existing.id)
      _uiState.update { it.copy(activeTab = AppTab.X11_DISPLAY) }
    } else {
      openBuiltInX11App(kind)
      _uiState.update { it.copy(activeTab = AppTab.X11_DISPLAY) }
    }
  }

  fun togglePointerMode() {
    _uiState.update { state ->
      val next =
        if (state.x11Config.pointerMode == PointerInputMode.TRACKPAD) PointerInputMode.DIRECT_TOUCH
        else PointerInputMode.TRACKPAD
      state.copy(x11Config = state.x11Config.copy(pointerMode = next))
    }
  }

  fun toggleHudOverlay() {
    _uiState.update { state ->
      state.copy(x11Config = state.x11Config.copy(showHudOverlay = !state.x11Config.showHudOverlay))
    }
  }

  fun toggleX11Fullscreen() {
    _uiState.update { state ->
      state.copy(x11Config = state.x11Config.copy(fullscreen = !state.x11Config.fullscreen))
    }
  }

  fun toggleX11KeyboardPanel() {
    _uiState.update { it.copy(x11KeyboardOpen = !it.x11KeyboardOpen) }
  }

  fun toggleX11SoftIme() {
    _uiState.update { it.copy(x11SoftImeActive = !it.x11SoftImeActive) }
  }

  fun toggleCtrl() {
    _uiState.update { it.copy(ctrlLocked = !it.ctrlLocked) }
  }

  fun toggleAlt() {
    _uiState.update { it.copy(altLocked = !it.altLocked) }
  }

  fun toggleShift() {
    _uiState.update { it.copy(shiftLocked = !it.shiftLocked) }
  }

  fun toggleStartMenu() {
    _uiState.update { it.copy(x11StartMenuOpen = !it.x11StartMenuOpen, x11ContextMenuPos = null) }
  }

  fun openContextMenuAtCursor() {
    _uiState.update {
      it.copy(
        x11ContextMenuPos = it.cursorX to it.cursorY,
        x11StartMenuOpen = false,
      )
    }
  }

  fun dismissX11Overlays() {
    _uiState.update { it.copy(x11StartMenuOpen = false, x11ContextMenuPos = null) }
  }

  fun focusWindow(windowId: Long) {
    _uiState.update { state ->
      val updated =
        state.x11Windows.map { win ->
          if (win.id == windowId) win.copy(isMinimized = false, zOrder = zCounter++) else win
        }
      state.copy(x11Windows = updated, focusedWindowId = windowId, x11StartMenuOpen = false)
    }
  }

  fun moveWindow(windowId: Long, dx: Float, dy: Float) {
    _uiState.update { state ->
      val maxW = state.x11Config.width.toFloat()
      val maxH = state.x11Config.height.toFloat() - 44f
      val updated =
        state.x11Windows.map { win ->
          if (win.id == windowId && !win.isMaximized) {
            win.copy(
              x = (win.x + dx).coerceIn(0f, (maxW - 120f).coerceAtLeast(0f)),
              y = (win.y + dy).coerceIn(0f, (maxH - 60f).coerceAtLeast(0f)),
            )
          } else {
            win
          }
        }
      state.copy(x11Windows = updated)
    }
  }

  fun toggleMinimizeWindow(windowId: Long) {
    _uiState.update { state ->
      val updated =
        state.x11Windows.map { win ->
          if (win.id == windowId) win.copy(isMinimized = !win.isMinimized) else win
        }
      val nextFocus = updated.filter { !it.isMinimized }.maxByOrNull { it.zOrder }?.id
      state.copy(x11Windows = updated, focusedWindowId = nextFocus)
    }
  }

  fun toggleMaximizeWindow(windowId: Long) {
    _uiState.update { state ->
      val updated =
        state.x11Windows.map { win ->
          if (win.id == windowId) win.copy(isMaximized = !win.isMaximized, zOrder = zCounter++)
          else win
        }
      state.copy(x11Windows = updated, focusedWindowId = windowId)
    }
  }

  fun closeWindow(windowId: Long) {
    _uiState.update { state ->
      val remaining = state.x11Windows.filterNot { it.id == windowId }
      val nextFocus = remaining.filter { !it.isMinimized }.maxByOrNull { it.zOrder }?.id
      state.copy(x11Windows = remaining, focusedWindowId = nextFocus)
    }
  }

  fun closeFocusedWindow() {
    _uiState.value.focusedWindowId?.let { closeWindow(it) }
  }

  fun cycleFocusedWindow() {
    val visible = _uiState.value.x11Windows.filter { !it.isMinimized }
    if (visible.isEmpty()) return
    val currentIdx = visible.indexOfFirst { it.id == _uiState.value.focusedWindowId }
    val next = visible[(currentIdx + 1) % visible.size]
    focusWindow(next.id)
  }

  fun openBuiltInX11App(kind: X11WindowKind) {
    val win =
      when (kind) {
        X11WindowKind.XTERM ->
          X11Window(
            id = windowSeq++,
            title = "xterm — linexec@android",
            kind = X11WindowKind.XTERM,
            x = 80f + ((windowSeq % 4) * 24f),
            y = 48f + ((windowSeq % 4) * 20f),
            width = 760f,
            height = 460f,
            zOrder = zCounter++,
            textLines = listOf("LinExec X11 Terminal Ready.", "Try: uname -a, ls -la, or fib_x86_64.elf"),
            statusText = "POSIX / ELF64",
          )
        X11WindowKind.FILE_MANAGER -> {
          val path = _uiState.value.x11FileManagerPath
          _uiState.update { it.copy(x11FileManagerEntries = repository.listRootFs(path)) }
          X11Window(
            id = windowSeq++,
            title = "XFE File Explorer — $path",
            kind = X11WindowKind.FILE_MANAGER,
            x = 140f + ((windowSeq % 4) * 24f),
            y = 60f + ((windowSeq % 4) * 20f),
            width = 720f,
            height = 480f,
            zOrder = zCounter++,
            currentDir = path,
            statusText = "Virtual RootFS",
          )
        }
        X11WindowKind.TEXT_EDITOR ->
          X11Window(
            id = windowSeq++,
            title = "XPad — /home/user/scratch.sh",
            kind = X11WindowKind.TEXT_EDITOR,
            x = 180f + ((windowSeq % 4) * 24f),
            y = 54f + ((windowSeq % 4) * 20f),
            width = 700f,
            height = 460f,
            zOrder = zCounter++,
            editorContent =
              repository.readVirtualTextFile("/home/user/scratch.sh").ifBlank {
                "#!/system/bin/sh\necho \"Hello from XPad on LinExec X11!\"\nuname -a\n"
              },
            statusText = "UTF-8 • POSIX LF",
          )
        X11WindowKind.WINE_CONTAINER ->
          X11Window(
            id = windowSeq++,
            title = "Wine Desktop Prefix (${wineConfig.value.wineArch})",
            kind = X11WindowKind.WINE_CONTAINER,
            x = 120f,
            y = 46f,
            width = 820f,
            height = 500f,
            zOrder = zCounter++,
            textLines =
              listOf(
                "WINEPREFIX: /wine_prefix (${wineConfig.value.windowsVersion})",
                "CPU Layer : ${wineConfig.value.cpuTranslator}",
                "Graphics  : ${wineConfig.value.graphicsBackend}",
                "Overrides : ${wineConfig.value.dllOverrides}",
                "Status    : Modular WineExecutionProvider hook ready. Import any .exe to inspect PE32/PE32+.",
              ),
            statusText = "Wine Modular Ready",
          )
        X11WindowKind.FRAMEBUFFER_APP -> return
      }

    _uiState.update {
      it.copy(
        x11Windows = it.x11Windows + win,
        focusedWindowId = win.id,
        x11StartMenuOpen = false,
        x11ContextMenuPos = null,
      )
    }
  }

  fun onX11FileManagerEntryClick(entry: RootFsEntry) {
    if (entry.isDirectory) {
      val list = repository.listRootFs(entry.virtualPath)
      _uiState.update { state ->
        val updated =
          state.x11Windows.map { win ->
            if (win.kind == X11WindowKind.FILE_MANAGER && win.id == state.focusedWindowId) {
              win.copy(
                title = "XFE File Explorer — ${entry.virtualPath}",
                currentDir = entry.virtualPath,
              )
            } else {
              win
            }
          }
        state.copy(
          x11FileManagerPath = entry.virtualPath,
          x11FileManagerEntries = list,
          x11Windows = updated,
        )
      }
      return
    }
    val existing = profiles.value.firstOrNull { it.virtualPath == entry.virtualPath }
    if (existing != null) {
      runProfileInX11(existing)
    } else if (entry.name.endsWith(".sh") || entry.name.endsWith(".elf") || entry.name.endsWith(".exe")) {
      runVirtualScriptOrFile(entry.virtualPath)
    } else {
      val content = repository.readVirtualTextFile(entry.virtualPath)
      val editor =
        X11Window(
          id = windowSeq++,
          title = "XPad — ${entry.virtualPath}",
          kind = X11WindowKind.TEXT_EDITOR,
          x = 180f,
          y = 64f,
          width = 700f,
          height = 460f,
          zOrder = zCounter++,
          editorContent = content,
          statusText = "${entry.sizeBytes} bytes",
        )
      _uiState.update {
        it.copy(x11Windows = it.x11Windows + editor, focusedWindowId = editor.id)
      }
    }
  }

  fun navigateX11FileManagerUp() {
    val cur = _uiState.value.x11FileManagerPath
    if (cur == "/" || cur.isEmpty()) return
    val parent = cur.substringBeforeLast('/', "").ifEmpty { "/" }
    val list = repository.listRootFs(parent)
    _uiState.update { state ->
      val updated =
        state.x11Windows.map { win ->
          if (win.kind == X11WindowKind.FILE_MANAGER && win.id == state.focusedWindowId) {
            win.copy(title = "XFE File Explorer — $parent", currentDir = parent)
          } else {
            win
          }
        }
      state.copy(x11FileManagerPath = parent, x11FileManagerEntries = list, x11Windows = updated)
    }
  }

  fun saveXPadWindow(windowId: Long) {
    val win = _uiState.value.x11Windows.firstOrNull { it.id == windowId } ?: return
    val targetPath =
      if (win.title.contains("/")) win.title.substringAfter("— ").trim()
      else "/home/user/scratch.sh"
    viewModelScope.launch {
      repository.writeVirtualTextFile(targetPath, win.editorContent)
      refreshRootFs(_uiState.value.currentRootFsPath)
      _uiState.update { it.copy(statusBannerMessage = "Saved $targetPath") }
    }
  }

  fun handleX11KeyEvent(rawEvent: X11KeyEvent) {
    val state = _uiState.value
    val effectiveCtrl = rawEvent.ctrl || state.ctrlLocked
    val effectiveAlt = rawEvent.alt || state.altLocked
    val effectiveShift = rawEvent.shift || state.shiftLocked
    val focused = state.x11Windows.firstOrNull { it.id == state.focusedWindowId }

    // Clear one-shot sticky modifiers after keystroke
    _uiState.update { it.copy(ctrlLocked = false, altLocked = false, shiftLocked = false) }

    if (effectiveAlt && rawEvent.keyLabel == "Tab") {
      cycleFocusedWindow()
      return
    }
    if (effectiveAlt && rawEvent.keyLabel == "F4" && focused != null) {
      closeWindow(focused.id)
      return
    }
    if (focused == null) return

    when (focused.kind) {
      X11WindowKind.XTERM -> handleXTermKey(focused, rawEvent, effectiveCtrl, effectiveShift)
      X11WindowKind.TEXT_EDITOR -> handleXPadKey(focused, rawEvent, effectiveCtrl, effectiveShift)
      X11WindowKind.FILE_MANAGER -> {
        if (rawEvent.keyLabel == "Backspace") navigateX11FileManagerUp()
      }
      else -> Unit
    }
  }

  private fun handleXTermKey(
    win: X11Window,
    ev: X11KeyEvent,
    ctrl: Boolean,
    shift: Boolean,
  ) {
    val buf = _uiState.value.xtermInputBuffer
    when {
      ctrl && ev.charCode?.lowercaseChar() == 'c' -> {
        appendXTermLines(win.id, listOf("$ $buf^C"))
        _uiState.update { it.copy(xtermInputBuffer = "") }
      }
      ctrl && ev.charCode?.lowercaseChar() == 'l' -> {
        _uiState.update { state ->
          state.copy(
            x11Windows =
              state.x11Windows.map { if (it.id == win.id) it.copy(textLines = emptyList()) else it }
          )
        }
      }
      ev.keyLabel == "Backspace" -> {
        if (buf.isNotEmpty()) {
          _uiState.update { it.copy(xtermInputBuffer = buf.dropLast(1)) }
        }
      }
      ev.keyLabel == "Enter" -> {
        val cmd = buf.trim()
        _uiState.update { it.copy(xtermInputBuffer = "", xtermHistoryIndex = -1) }
        executeCommandInXTerm(win.id, cmd)
      }
      ev.keyLabel == "Up" -> {
        val hist = _uiState.value.xtermHistory
        if (hist.isNotEmpty()) {
          val nextIdx =
            if (_uiState.value.xtermHistoryIndex < 0) hist.lastIndex
            else (_uiState.value.xtermHistoryIndex - 1).coerceAtLeast(0)
          _uiState.update {
            it.copy(xtermHistoryIndex = nextIdx, xtermInputBuffer = hist[nextIdx])
          }
        }
      }
      ev.keyLabel == "Down" -> {
        val hist = _uiState.value.xtermHistory
        val curIdx = _uiState.value.xtermHistoryIndex
        if (curIdx >= 0) {
          if (curIdx + 1 < hist.size) {
            _uiState.update {
              it.copy(xtermHistoryIndex = curIdx + 1, xtermInputBuffer = hist[curIdx + 1])
            }
          } else {
            _uiState.update { it.copy(xtermHistoryIndex = -1, xtermInputBuffer = "") }
          }
        }
      }
      ev.charCode != null -> {
        val ch = if (shift) ev.charCode.uppercaseChar() else ev.charCode
        _uiState.update { it.copy(xtermInputBuffer = buf + ch) }
      }
    }
  }

  private fun handleXPadKey(
    win: X11Window,
    ev: X11KeyEvent,
    ctrl: Boolean,
    shift: Boolean,
  ) {
    if (ctrl && ev.charCode?.lowercaseChar() == 's') {
      saveXPadWindow(win.id)
      return
    }
    val nextText =
      when {
        ev.keyLabel == "Backspace" -> win.editorContent.dropLast(1)
        ev.keyLabel == "Enter" -> win.editorContent + "\n"
        ev.keyLabel == "Tab" -> win.editorContent + "  "
        ev.charCode != null -> {
          val ch = if (shift) ev.charCode.uppercaseChar() else ev.charCode
          win.editorContent + ch
        }
        else -> return
      }
    _uiState.update { state ->
      state.copy(
        x11Windows =
          state.x11Windows.map { if (it.id == win.id) it.copy(editorContent = nextText) else it }
      )
    }
  }

  fun executeCommandInXTerm(windowId: Long, rawCommand: String) {
    val cmd = rawCommand.trim()
    if (cmd.isEmpty()) {
      appendXTermLines(windowId, listOf("$ "))
      return
    }
    _uiState.update { it.copy(xtermHistory = it.xtermHistory + cmd) }

    val matchedProfile =
      profiles.value.firstOrNull {
        cmd == it.name || cmd == "./${it.name}" || cmd == it.virtualPath
      }
    if (matchedProfile != null) {
      runProfileInX11(matchedProfile)
      return
    }

    viewModelScope.launch {
      _uiState.update { it.copy(isRunning = true) }
      val res = repository.runShellCommand(cmd, "/home/user")
      val outLines =
        buildList {
          add("$ $cmd")
          if (res.stdout.isNotBlank()) addAll(res.stdout.trimEnd('\n').lines())
          if (res.stderr.isNotBlank()) addAll(res.stderr.trimEnd('\n').lines())
        }
      appendXTermLines(windowId, outLines)
      _uiState.update { it.copy(isRunning = false) }
      refreshRootFs(_uiState.value.currentRootFsPath)
    }
  }

  private fun appendXTermLines(windowId: Long, newLines: List<String>) {
    _uiState.update { state ->
      val updated =
        state.x11Windows.map { win ->
          if (win.id == windowId) {
            win.copy(textLines = (win.textLines + newLines).takeLast(120))
          } else {
            win
          }
        }
      state.copy(x11Windows = updated)
    }
  }

  fun scrollFocusedWindow(delta: Int) {
    // Scroll signal for X11 mouse wheel & PgUp/PgDn
    val focused = _uiState.value.x11Windows.firstOrNull { it.id == _uiState.value.focusedWindowId }
      ?: return
    if (focused.kind == X11WindowKind.XTERM && delta < 0) {
      handleXTermKey(focused, X11KeyEvent("Up", isSpecial = true), ctrl = false, shift = false)
    } else if (focused.kind == X11WindowKind.XTERM && delta > 0) {
      handleXTermKey(focused, X11KeyEvent("Down", isSpecial = true), ctrl = false, shift = false)
    }
  }

  // --- RootFS & Wine Config ---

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
        runProfileInX11(existing)
      } else {
        val bytes = rootFs.readFileBytes(virtualPath)
        val profile = repository.importBinary(fileName, bytes)
        closeFilePreview()
        runProfileInX11(profile)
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
