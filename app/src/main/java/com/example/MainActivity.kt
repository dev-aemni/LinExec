package com.example

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppTab
import com.example.ui.LinExecViewModel
import com.example.ui.screens.LaunchpadScreen
import com.example.ui.screens.ModulesScreen
import com.example.ui.screens.RootFsScreen
import com.example.ui.screens.X11DesktopScreen
import com.example.ui.theme.LinExecTheme
import com.example.ui.theme.LocalLinExecColors

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      LinExecTheme(darkTheme = true) {
        LinExecApp()
      }
    }
  }
}

@Composable
fun LinExecApp(viewModel: LinExecViewModel = viewModel()) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val profiles by viewModel.profiles.collectAsStateWithLifecycle()
  val wineConfig by viewModel.wineConfig.collectAsStateWithLifecycle()
  val modules by viewModel.modules.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val context = LocalContext.current
  val semantic = LocalLinExecColors.current

  LaunchedEffect(uiState.statusBannerMessage) {
    val msg = uiState.statusBannerMessage
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatusMessage()
    }
  }

  val importLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) {
        val fileName = resolveDisplayName(context, uri)
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        if (bytes != null) {
          viewModel.importExternalBinary(fileName, bytes)
        }
      }
    }

  val importFolderLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri: Uri? ->
      if (treeUri != null) {
        viewModel.importExternalFolder(treeUri)
      }
    }

  val isFullscreenX11 = uiState.activeTab == AppTab.X11_DISPLAY && uiState.x11Config.fullscreen
  if (isFullscreenX11) {
    BackHandler { viewModel.toggleX11Fullscreen() }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize().background(semantic.neuBase)) {
    val useNavRail = maxWidth >= 600.dp

    Scaffold(
      modifier = Modifier.fillMaxSize(),
      containerColor = semantic.neuBase,
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      bottomBar = {
        if (!useNavRail && !isFullscreenX11) {
          NavigationBar(
            containerColor = semantic.neuRaised,
            contentColor = semantic.terminalStdout,
          ) {
            AppTab.entries.forEach { tab ->
              val selected = uiState.activeTab == tab
              NavigationBarItem(
                selected = selected,
                onClick = { viewModel.selectTab(tab) },
                icon = {
                  Icon(
                    imageVector = tabIcon(tab, selected),
                    contentDescription = tab.label,
                  )
                },
                label = { Text(tab.label) },
                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useNavRail && !isFullscreenX11) {
          NavigationRail(
            containerColor = semantic.neuRaised,
            contentColor = semantic.terminalStdout,
          ) {
            AppTab.entries.forEach { tab ->
              val selected = uiState.activeTab == tab
              NavigationRailItem(
                selected = selected,
                onClick = { viewModel.selectTab(tab) },
                icon = {
                  Icon(
                    imageVector = tabIcon(tab, selected),
                    contentDescription = tab.label,
                  )
                },
                label = { Text(tab.label) },
                modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}"),
              )
            }
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
          when (uiState.activeTab) {
            AppTab.LAUNCHPAD ->
              LaunchpadScreen(
                profiles = profiles,
                selectedProfile = uiState.selectedProfile,
                selectedInspection = uiState.selectedInspection,
                x11Config = uiState.x11Config,
                wineConfig = wineConfig,
                hostAbi = uiState.hostAbi,
                hostKernelRelease = uiState.hostKernelRelease,
                isRunning = uiState.isRunning,
                onImportClick = { importLauncher.launch(arrayOf("*/*")) },
                onImportFolderClick = { importFolderLauncher.launch(null) },
                onOpenX11Desktop = { viewModel.selectTab(AppTab.X11_DISPLAY) },
                onOpenContainer = viewModel::openX11Container,
                onCycleResolution = {
                  val next =
                    when (uiState.x11Config.width) {
                      1280 -> 1024 to 768
                      1024 -> 1600 to 900
                      else -> 1280 to 720
                    }
                  viewModel.setX11Resolution(next.first, next.second)
                },
                onSelectProfile = viewModel::selectProfile,
                onRunProfile = viewModel::runProfileInX11,
                onSaveConfig = viewModel::updateProfileArgsAndEnv,
                onDeleteProfile = viewModel::deleteProfile,
              )
            AppTab.X11_DISPLAY ->
              X11DesktopScreen(
                config = uiState.x11Config,
                windows = uiState.x11Windows,
                focusedWindowId = uiState.focusedWindowId,
                cursorX = uiState.cursorX,
                cursorY = uiState.cursorY,
                isHardwareMouseActive = uiState.isHardwareMouseActive,
                xtermInputBuffer = uiState.xtermInputBuffer,
                startMenuOpen = uiState.x11StartMenuOpen,
                contextMenuPos = uiState.x11ContextMenuPos,
                keyboardOpen = uiState.x11KeyboardOpen,
                softImeActive = uiState.x11SoftImeActive,
                ctrlLocked = uiState.ctrlLocked,
                altLocked = uiState.altLocked,
                shiftLocked = uiState.shiftLocked,
                fileManagerPath = uiState.x11FileManagerPath,
                fileManagerEntries = uiState.x11FileManagerEntries,
                profiles = profiles,
                onMoveCursorBy = viewModel::moveCursorBy,
                onSetCursorPosition = viewModel::setCursorPosition,
                onSetCursorPressed = viewModel::setCursorPressed,
                onSetHardwareMouseActive = viewModel::setHardwareMouseActive,
                onSetResolution = viewModel::setX11Resolution,
                onTogglePointerMode = viewModel::togglePointerMode,
                onToggleKeyboardPanel = viewModel::toggleX11KeyboardPanel,
                onToggleSoftIme = viewModel::toggleX11SoftIme,
                onToggleHud = viewModel::toggleHudOverlay,
                onToggleFullscreen = viewModel::toggleX11Fullscreen,
                onToggleCtrl = viewModel::toggleCtrl,
                onToggleAlt = viewModel::toggleAlt,
                onToggleShift = viewModel::toggleShift,
                onSendKey = viewModel::handleX11KeyEvent,
                onFocusWindow = viewModel::focusWindow,
                onMoveWindow = viewModel::moveWindow,
                onToggleMinimize = viewModel::toggleMinimizeWindow,
                onToggleMaximize = viewModel::toggleMaximizeWindow,
                onCloseWindow = viewModel::closeWindow,
                onCycleWindow = viewModel::cycleFocusedWindow,
                onCloseFocusedWindow = viewModel::closeFocusedWindow,
                onScrollWheel = viewModel::scrollFocusedWindow,
                onToggleStartMenu = viewModel::toggleStartMenu,
                onOpenContextMenu = viewModel::openContextMenuAtCursor,
                onDismissOverlays = viewModel::dismissX11Overlays,
                onOpenBuiltInApp = viewModel::openBuiltInX11App,
                onRunProfile = viewModel::runProfileInX11,
                onFileManagerEntryClick = viewModel::onX11FileManagerEntryClick,
                onFileManagerUp = viewModel::navigateX11FileManagerUp,
                onSaveXPad = viewModel::saveXPadWindow,
              )
            AppTab.ROOTFS ->
              RootFsScreen(
                currentPath = uiState.currentRootFsPath,
                entries = uiState.rootFsEntries,
                previewPath = uiState.previewFilePath,
                previewContent = uiState.previewFileContent,
                previewInspection = uiState.previewBinaryInspection,
                onNavigatePath = viewModel::navigateRootFs,
                onNavigateUp = viewModel::navigateRootFsUp,
                onOpenEntry = viewModel::openRootFsEntry,
                onClosePreview = viewModel::closeFilePreview,
                onCreateScript = viewModel::createScriptOrFile,
                onDeleteEntry = viewModel::deleteRootFsEntry,
                onRunVirtualFile = viewModel::runVirtualScriptOrFile,
              )
            AppTab.MODULES ->
              ModulesScreen(
                modules = modules,
                wineConfig = wineConfig,
                onSaveWineConfig = viewModel::saveWineConfig,
              )
          }
        }
      }
    }
  }
}

private fun tabIcon(tab: AppTab, selected: Boolean) =
  when (tab) {
    AppTab.LAUNCHPAD -> if (selected) Icons.Filled.Apps else Icons.Outlined.Apps
    AppTab.X11_DISPLAY -> if (selected) Icons.Filled.DesktopWindows else Icons.Outlined.DesktopWindows
    AppTab.ROOTFS -> if (selected) Icons.Filled.Folder else Icons.Outlined.Folder
    AppTab.MODULES -> if (selected) Icons.Filled.Layers else Icons.Outlined.Layers
  }

private fun resolveDisplayName(context: android.content.Context, uri: Uri): String {
  context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
    if (cursor.moveToFirst() && nameIdx >= 0) {
      return cursor.getString(nameIdx) ?: "imported_binary"
    }
  }
  return uri.lastPathSegment?.substringAfterLast('/') ?: "imported_binary"
}
