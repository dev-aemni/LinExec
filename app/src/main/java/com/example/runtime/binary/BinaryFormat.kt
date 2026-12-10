package com.example.runtime.binary

enum class BinaryKind(val label: String) {
  ELF64("ELF64"),
  ELF32("ELF32"),
  PE32("PE32 (Win32)"),
  PE32_PLUS("PE32+ (Win64)"),
  SHELL_SCRIPT("POSIX Script"),
  UNKNOWN("Unknown Binary"),
}

enum class CpuArchitecture(val label: String, val abiTag: String) {
  X86_64("x86-64", "x86_64"),
  AARCH64("ARM64 / AArch64", "arm64-v8a"),
  ARM32("ARMv7", "armeabi-v7a"),
  X86("x86 (i386)", "x86"),
  RISCV64("RISC-V 64", "riscv64"),
  SCRIPT("Portable POSIX", "noarch"),
  UNKNOWN("Unknown", "unknown"),
}

data class ElfProgramSegment(
  val type: String,
  val flags: String,
  val offset: Long,
  val virtualAddress: Long,
  val fileSize: Long,
  val memorySize: Long,
)

data class ElfSectionInfo(
  val name: String,
  val type: String,
  val address: Long,
  val offset: Long,
  val size: Long,
)

data class PeImportDll(
  val dllName: String,
  val wineSupportStatus: String,
)

data class BinaryInspection(
  val fileName: String,
  val fileSizeBytes: Long,
  val kind: BinaryKind,
  val architecture: CpuArchitecture,
  val elfType: String = "",
  val entryPoint: Long = 0L,
  val isLittleEndian: Boolean = true,
  val interpreter: String? = null,
  val neededLibraries: List<String> = emptyList(),
  val segments: List<ElfProgramSegment> = emptyList(),
  val sections: List<ElfSectionInfo> = emptyList(),
  val peSubsystem: String? = null,
  val peImports: List<PeImportDll> = emptyList(),
  val sha256Short: String = "",
  val isRunnableDirectlyInVm: Boolean = false,
  val recommendedBackend: String = "",
  val compatibilityNotes: List<String> = emptyList(),
)
