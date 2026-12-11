package com.example.runtime.compat

import androidx.compose.ui.graphics.ImageBitmap
import com.example.runtime.binary.BinaryInspection
import com.example.runtime.binary.BinaryKind
import com.example.runtime.binary.CpuArchitecture
import com.example.runtime.host.HostProcessRunner
import com.example.runtime.vm.SyscallTraceEvent
import com.example.runtime.vm.UserspaceElfVm
import java.io.File

enum class BackendKind(val displayName: String, val badge: String) {
  USERSPACE_ELF_VM("Userspace ELF VM", "ELF64 VM"),
  ANDROID_KERNEL_HOST("Android Kernel Host", "POSIX HOST"),
  WINE_BRIDGE("Wine Compatibility Bridge", "WINE LAYER"),
}

data class WinePrefixConfig(
  val windowsVersion: String = "Windows 10",
  val wineArch: String = "win64",
  val graphicsBackend: String = "Vulkan (Turnip / Zink)",
  val cpuTranslator: String = "Box64 (x86_64 -> ARM64)",
  val dllOverrides: String = "mscoree=d;mshtml=d;ucrtbase=n,b",
  val esyncEnabled: Boolean = true,
  val virtualDesktopRes: String = "1280x720",
)

data class UnifiedExecutionResult(
  val executableName: String,
  val backend: BackendKind,
  val exitCode: Int,
  val stdout: String,
  val stderr: String,
  val durationMs: Long,
  val instructionsExecuted: Long = 0L,
  val syscallTrace: List<SyscallTraceEvent> = emptyList(),
  val wroteToFramebuffer: Boolean = false,
  val framebufferBitmap: ImageBitmap? = null,
  val loadedLibraries: List<String> = emptyList(),
)

data class CompatibilityModuleStatus(
  val id: String,
  val name: String,
  val subtitle: String,
  val stateLabel: String,
  val isActive: Boolean,
  val supportedFormats: List<String>,
  val details: String,
)

/**
 * Pluggable interface for external Wine / Box64 / PRoot runtime adapters.
 * Future Wine APK extensions or bundled native libraries implement this interface.
 */
interface WineExecutionProvider {
  val providerName: String
  fun isAvailable(): Boolean
  suspend fun executePeBinary(
    binaryBytes: ByteArray,
    inspection: BinaryInspection,
    winePrefixDir: File,
    config: WinePrefixConfig,
    args: List<String>,
  ): UnifiedExecutionResult
}

class CompatibilityRuntimeManager(
  private val elfVm: UserspaceElfVm = UserspaceElfVm(),
  private val hostRunner: HostProcessRunner = HostProcessRunner(),
) {

  private var registeredWineProvider: WineExecutionProvider? = null

  fun registerWineProvider(provider: WineExecutionProvider) {
    registeredWineProvider = provider
  }

  fun hasExternalWineProvider(): Boolean = registeredWineProvider?.isAvailable() == true

  fun getModulesOverview(wineConfig: WinePrefixConfig): List<CompatibilityModuleStatus> =
    listOf(
      CompatibilityModuleStatus(
        id = "elf_vm",
        name = "Userspace ELF64 CPU & Loader",
        subtitle = "x86-64 & AArch64 static binary interpreter",
        stateLabel = "ACTIVE",
        isActive = true,
        supportedFormats = listOf("ELF64 (x86-64)", "ELF64 (ARM64)"),
        details =
          "Loads PT_LOAD segments into virtual 4KB-paged memory and executes machine code in userspace without booting a Linux OS.",
      ),
      CompatibilityModuleStatus(
        id = "syscall_bridge",
        name = "POSIX Linux Syscall Bridge",
        subtitle = "Syscall translation + live strace capture",
        stateLabel = "ACTIVE",
        isActive = true,
        supportedFormats = listOf("write", "read", "openat", "uname", "brk", "getcwd", "exit"),
        details =
          "Translates Linux ABI syscalls (x86-64 syscall & ARM64 svc #0) to Android-hosted virtual rootfs paths and I/O streams.",
      ),
      CompatibilityModuleStatus(
        id = "android_host",
        name = "Android Kernel POSIX Host",
        subtitle = "Direct /system/bin/sh & Toybox pipeline runner",
        stateLabel = "ACTIVE",
        isActive = true,
        supportedFormats = listOf(".sh scripts", "POSIX CLI", "Bionic binaries"),
        details =
          "Executes Linux shell pipelines and POSIX utilities directly on Android's underlying Linux kernel inside an isolated home directory.",
      ),
      CompatibilityModuleStatus(
        id = "wine_bridge",
        name = "Wine Win32 / Win64 Bridge",
        subtitle = "${wineConfig.cpuTranslator} • ${wineConfig.windowsVersion}",
        stateLabel = if (hasExternalWineProvider()) "ACTIVE" else "MODULAR READY",
        isActive = hasExternalWineProvider(),
        supportedFormats = listOf("PE32 (.exe)", "PE32+ (.exe)", "DLL Overrides"),
        details =
          "Parses Windows PE headers & DLL import tables, manages WINEPREFIX (${wineConfig.wineArch}), and exposes WineExecutionProvider for Box64 + Wine binary dispatch.",
      ),
    )

  suspend fun executeBinary(
    name: String,
    bytes: ByteArray,
    inspection: BinaryInspection,
    rootFsDir: File,
    wineConfig: WinePrefixConfig,
    args: List<String> = emptyList(),
    extraEnv: Map<String, String> = emptyMap(),
    execDir: File? = null,
  ): UnifiedExecutionResult {
    return when (inspection.kind) {
      BinaryKind.ELF64, BinaryKind.ELF32 -> {
        val vmResult =
          elfVm.execute(
            elfBytes = bytes,
            rootFsDir = rootFsDir,
            args = args,
            execDir = execDir,
            executableName = name,
          )
        UnifiedExecutionResult(
          executableName = name,
          backend = BackendKind.USERSPACE_ELF_VM,
          exitCode = vmResult.exitCode,
          stdout = vmResult.stdout,
          stderr = vmResult.stderr,
          durationMs = vmResult.durationMs,
          instructionsExecuted = vmResult.instructionsExecuted,
          syscallTrace = vmResult.syscallTrace,
          wroteToFramebuffer = vmResult.wroteToFramebuffer,
          framebufferBitmap = vmResult.framebufferBitmap,
          loadedLibraries = vmResult.loadedLibraries,
        )
      }
      BinaryKind.SHELL_SCRIPT -> {
        val scriptFile = File(rootFsDir, "tmp/run_${System.currentTimeMillis()}.sh")
        scriptFile.parentFile?.mkdirs()
        scriptFile.writeBytes(bytes)
        val argStr = args.joinToString(" ") { "'${it.replace("'", "'\\''")}'" }
        val res =
          hostRunner.runCommand(
            command = "/system/bin/sh '${scriptFile.absolutePath}' $argStr",
            rootFsDir = rootFsDir,
            extraEnv = extraEnv,
          )
        scriptFile.delete()
        UnifiedExecutionResult(
          executableName = name,
          backend = BackendKind.ANDROID_KERNEL_HOST,
          exitCode = res.exitCode,
          stdout = res.stdout,
          stderr = res.stderr,
          durationMs = res.durationMs,
        )
      }
      BinaryKind.PE32, BinaryKind.PE32_PLUS -> {
        val provider = registeredWineProvider
        val winePrefix = File(rootFsDir, "wine_prefix").apply { mkdirs() }
        if (provider != null && provider.isAvailable()) {
          provider.executePeBinary(bytes, inspection, winePrefix, wineConfig, args)
        } else {
          buildWineDiagnosticResult(name, inspection, wineConfig, winePrefix)
        }
      }
      BinaryKind.UNKNOWN -> {
        UnifiedExecutionResult(
          executableName = name,
          backend = BackendKind.USERSPACE_ELF_VM,
          exitCode = 126,
          stdout = "",
          stderr = "linexec: cannot execute '$name': unrecognized binary format.\n",
          durationMs = 1L,
        )
      }
    }
  }

  private fun buildWineDiagnosticResult(
    name: String,
    inspection: BinaryInspection,
    config: WinePrefixConfig,
    winePrefix: File,
  ): UnifiedExecutionResult {
    val stdout = buildString {
      appendLine("wine-bridge: PE executable pre-flight inspection succeeded")
      appendLine("  Target Binary : $name (${inspection.kind.label}, ${inspection.architecture.label})")
      appendLine("  Subsystem     : ${inspection.peSubsystem ?: "Unknown"}")
      appendLine("  Entry RVA     : 0x${inspection.entryPoint.toString(16)}")
      appendLine("  WINEPREFIX    : ${winePrefix.absolutePath}")
      appendLine("  Windows Ver   : ${config.windowsVersion} (${config.wineArch})")
      appendLine("  Translator    : ${if (inspection.architecture == CpuArchitecture.AARCH64) "Native ARM64EC" else config.cpuTranslator}")
      appendLine("  Graphics      : ${config.graphicsBackend}")
      appendLine("  DLL Overrides : ${config.dllOverrides}")
      if (inspection.peImports.isNotEmpty()) {
        appendLine("  Imported DLLs :")
        inspection.peImports.forEach { imp ->
          appendLine("    - ${imp.dllName} [${imp.wineSupportStatus}]")
        }
      }
    }
    val stderr =
      "wine-bridge: no WineExecutionProvider runtime binary attached yet.\n" +
        "Attach a Box64+Wine provider in Compatibility Modules to launch Win32/Win64 .exe payloads.\n"
    return UnifiedExecutionResult(
      executableName = name,
      backend = BackendKind.WINE_BRIDGE,
      exitCode = 2,
      stdout = stdout,
      stderr = stderr,
      durationMs = 4L,
    )
  }
}
