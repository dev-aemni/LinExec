package com.example.data

import com.example.data.db.ExecutionHistoryEntity
import com.example.data.db.LinExecDao
import com.example.data.db.SoftwareProfileEntity
import com.example.data.db.WineSettingsEntity
import com.example.runtime.binary.BinaryInspection
import com.example.runtime.binary.BinaryInspector
import com.example.runtime.compat.BackendKind
import com.example.runtime.compat.CompatibilityRuntimeManager
import com.example.runtime.compat.UnifiedExecutionResult
import com.example.runtime.compat.WinePrefixConfig
import com.example.runtime.host.HostExecutionResult
import com.example.runtime.host.HostProcessRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class LinExecRepository(
  private val dao: LinExecDao,
  private val rootFs: RootFsManager,
  private val runtimeManager: CompatibilityRuntimeManager = CompatibilityRuntimeManager(),
  private val hostRunner: HostProcessRunner = HostProcessRunner(),
) {

  val profiles: Flow<List<SoftwareProfileEntity>> = dao.observeProfiles()
  val history: Flow<List<ExecutionHistoryEntity>> = dao.observeHistory()
  val wineConfig: Flow<WinePrefixConfig> =
    dao.observeWineSettings().map { entity ->
      entity?.let {
        WinePrefixConfig(
          windowsVersion = it.windowsVersion,
          wineArch = it.wineArch,
          graphicsBackend = it.graphicsBackend,
          cpuTranslator = it.cpuTranslator,
          dllOverrides = it.dllOverrides,
          esyncEnabled = it.esyncEnabled,
          virtualDesktopRes = it.virtualDesktopRes,
        )
      } ?: WinePrefixConfig()
    }

  suspend fun initializeEnvironment() =
    withContext(Dispatchers.IO) {
      rootFs.ensureInitialized()
      val builtIns =
        listOf(
          Triple(
            "x11_canvas_x86_64.elf",
            "/usr/bin/x11_canvas_x86_64.elf",
            "Graphical x86-64 ELF64 app opening /dev/fb0 to render an X11 compositor window.",
          ),
          Triple(
            "x11_meter_arm64.elf",
            "/usr/bin/x11_meter_arm64.elf",
            "Graphical AArch64 ELF64 telemetry bar visualizer drawing directly to /dev/fb0.",
          ),
          Triple(
            "hello_x86_64.elf",
            "/usr/bin/hello_x86_64.elf",
            "Static Linux x86-64 ELF64 binary invoking sys_write, sys_getpid, and sys_exit.",
          ),
          Triple(
            "fib_x86_64.elf",
            "/usr/bin/fib_x86_64.elf",
            "Real x86-64 machine-code Fibonacci generator with integer-to-ASCII division loop.",
          ),
          Triple(
            "sysinfo_arm64.elf",
            "/usr/bin/sysinfo_arm64.elf",
            "Static AArch64 ELF64 binary calling sys_uname and printing Linux kernel metadata.",
          ),
          Triple(
            "heap_arm64.elf",
            "/usr/bin/heap_arm64.elf",
            "Static AArch64 ELF64 probing dynamic virtual heap allocation via sys_brk.",
          ),
          Triple(
            "sys_check.sh",
            "/home/user/sys_check.sh",
            "POSIX shell probe querying Android's Linux kernel, user ID, and WINEPREFIX paths.",
          ),
          Triple(
            "env_dump.sh",
            "/home/user/env_dump.sh",
            "Lists active POSIX runtime environment variables inside the isolated workspace.",
          ),
        )
      val existingNames = dao.getProfileNames().toSet()
      for ((name, vPath, desc) in builtIns) {
        if (name !in existingNames) {
          val bytes = rootFs.readFileBytes(vPath)
          val info = BinaryInspector.inspect(name, bytes)
          dao.insertProfile(
            SoftwareProfileEntity(
              name = name,
              description = desc,
              virtualPath = vPath,
              formatLabel = info.kind.label,
              archLabel = info.architecture.label,
              backendName = info.recommendedBackend,
              isBuiltIn = true,
              sizeBytes = bytes.size.toLong(),
            )
          )
        }
      }
      if (dao.countProfiles() <= builtIns.size) {
        dao.upsertWineSettings(WineSettingsEntity())
      }
    }

  suspend fun importBinary(fileName: String, bytes: ByteArray): SoftwareProfileEntity =
    withContext(Dispatchers.IO) {
      val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
      val inspection = BinaryInspector.inspect(safeName, bytes)
      val targetFolder =
        when (inspection.kind) {
          com.example.runtime.binary.BinaryKind.PE32,
          com.example.runtime.binary.BinaryKind.PE32_PLUS -> "/wine_prefix/drive_c/Program Files"
          com.example.runtime.binary.BinaryKind.SHELL_SCRIPT -> "/home/user"
          else -> "/usr/bin"
        }
      val vPath = "$targetFolder/$safeName"
      rootFs.writeBinaryFile(vPath, bytes)
      val entity =
        SoftwareProfileEntity(
          name = safeName,
          description = inspection.compatibilityNotes.firstOrNull() ?: "Imported executable",
          virtualPath = vPath,
          formatLabel = inspection.kind.label,
          archLabel = inspection.architecture.label,
          backendName = inspection.recommendedBackend,
          isBuiltIn = false,
          sizeBytes = bytes.size.toLong(),
        )
      val id = dao.insertProfile(entity)
      entity.copy(id = id)
    }

  suspend fun importFolderFiles(folderResult: ImportedFolderResult): List<SoftwareProfileEntity> =
    withContext(Dispatchers.IO) {
      val importedExecutables = mutableListOf<SoftwareProfileEntity>()
      for (item in folderResult.files) {
        val isSharedLib =
          item.name.endsWith(".so", ignoreCase = true) || item.name.contains(".so.")
        if (isSharedLib) continue

        val inspection = BinaryInspector.inspect(item.name, item.bytes)
        val isRunnable =
          inspection.kind == com.example.runtime.binary.BinaryKind.ELF64 ||
            inspection.kind == com.example.runtime.binary.BinaryKind.ELF32 ||
            inspection.kind == com.example.runtime.binary.BinaryKind.PE32 ||
            inspection.kind == com.example.runtime.binary.BinaryKind.PE32_PLUS ||
            inspection.kind == com.example.runtime.binary.BinaryKind.SHELL_SCRIPT
        if (!isRunnable) continue

        val entity =
          SoftwareProfileEntity(
            name = "${folderResult.folderName}/${item.name}",
            description =
              "Folder import (${folderResult.sharedLibsCount} .so libs) • " +
                (inspection.compatibilityNotes.firstOrNull() ?: item.virtualPath),
            virtualPath = item.virtualPath,
            formatLabel = inspection.kind.label,
            archLabel = inspection.architecture.label,
            backendName = inspection.recommendedBackend,
            isBuiltIn = false,
            sizeBytes = item.bytes.size.toLong(),
          )
        val id = dao.insertProfile(entity)
        importedExecutables.add(entity.copy(id = id))
      }
      importedExecutables
    }

  suspend fun inspectProfile(profile: SoftwareProfileEntity): BinaryInspection =
    withContext(Dispatchers.IO) {
      val bytes = rootFs.readFileBytes(profile.virtualPath)
      BinaryInspector.inspect(profile.name, bytes)
    }

  suspend fun inspectVirtualFile(virtualPath: String): BinaryInspection =
    withContext(Dispatchers.IO) {
      val file = rootFs.resolveVirtualFile(virtualPath)
      val bytes = if (file.exists() && file.isFile) file.readBytes() else ByteArray(0)
      BinaryInspector.inspect(file.name, bytes)
    }

  suspend fun executeProfile(
    profile: SoftwareProfileEntity,
    wineConfig: WinePrefixConfig,
  ): UnifiedExecutionResult =
    withContext(Dispatchers.IO) {
      val bytes = rootFs.readFileBytes(profile.virtualPath)
      val inspection = BinaryInspector.inspect(profile.name, bytes)
      val args = profile.arguments.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
      val extraEnv =
        profile.envVars
          .lines()
          .mapNotNull { line ->
            val idx = line.indexOf('=')
            if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
          }
          .toMap()

      val execDir = rootFs.resolveVirtualFile(profile.virtualPath).parentFile
      val result =
        runtimeManager.executeBinary(
          name = profile.name.substringAfterLast('/'),
          bytes = bytes,
          inspection = inspection,
          rootFsDir = rootFs.rootDir,
          wineConfig = wineConfig,
          args = args,
          extraEnv = extraEnv,
          execDir = execDir,
        )

      dao.insertHistory(
        ExecutionHistoryEntity(
          executableName = profile.name,
          backendLabel = result.backend.badge,
          exitCode = result.exitCode,
          durationMs = result.durationMs,
          instructionsExecuted = result.instructionsExecuted,
          stdoutSnippet = (result.stdout.ifBlank { result.stderr }).take(180),
        )
      )
      result
    }

  suspend fun runShellCommand(
    command: String,
    workingDirVirtual: String = "/home/user",
  ): HostExecutionResult {
    val result = hostRunner.runCommand(command, rootFs.rootDir, workingDirVirtual)
    dao.insertHistory(
      ExecutionHistoryEntity(
        executableName = command.take(48),
        backendLabel = BackendKind.ANDROID_KERNEL_HOST.badge,
        exitCode = result.exitCode,
        durationMs = result.durationMs,
        instructionsExecuted = 0L,
        stdoutSnippet = (result.stdout.ifBlank { result.stderr }).take(180),
      )
    )
    return result
  }

  suspend fun updateProfileConfig(profile: SoftwareProfileEntity) = dao.updateProfile(profile)

  suspend fun deleteProfile(profile: SoftwareProfileEntity) {
    if (!profile.isBuiltIn) {
      rootFs.deleteEntry(profile.virtualPath)
      dao.deleteProfileById(profile.id)
    }
  }

  suspend fun saveWineConfig(config: WinePrefixConfig) {
    dao.upsertWineSettings(
      WineSettingsEntity(
        id = 1,
        windowsVersion = config.windowsVersion,
        wineArch = config.wineArch,
        graphicsBackend = config.graphicsBackend,
        cpuTranslator = config.cpuTranslator,
        dllOverrides = config.dllOverrides,
        esyncEnabled = config.esyncEnabled,
        virtualDesktopRes = config.virtualDesktopRes,
      )
    )
  }

  suspend fun clearHistory() = dao.clearHistory()

  fun listRootFs(virtualPath: String) = rootFs.listDirectory(virtualPath)

  fun readVirtualTextFile(virtualPath: String): String {
    val bytes = rootFs.readFileBytes(virtualPath)
    return if (bytes.size > 32768) {
      bytes.copyOf(32768).toString(Charsets.UTF_8) + "\n... [truncated]"
    } else {
      bytes.toString(Charsets.UTF_8)
    }
  }

  fun writeVirtualTextFile(virtualPath: String, content: String) =
    rootFs.writeTextFile(virtualPath, content)

  fun deleteVirtualEntry(virtualPath: String) = rootFs.deleteEntry(virtualPath)

  fun getModulesOverview(wineConfig: WinePrefixConfig) =
    runtimeManager.getModulesOverview(wineConfig)
}
