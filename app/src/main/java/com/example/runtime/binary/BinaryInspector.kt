package com.example.runtime.binary

import java.security.MessageDigest

object BinaryInspector {

  fun inspect(fileName: String, bytes: ByteArray): BinaryInspection {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val shaShort = digest.take(6).joinToString("") { "%02x".format(it) }

    return when {
      ElfParser.isElf(bytes) -> ElfParser.parse(fileName, bytes, shaShort)
      PeParser.isPe(bytes) -> PeParser.parse(fileName, bytes, shaShort)
      isShellScript(fileName, bytes) -> {
        BinaryInspection(
          fileName = fileName,
          fileSizeBytes = bytes.size.toLong(),
          kind = BinaryKind.SHELL_SCRIPT,
          architecture = CpuArchitecture.SCRIPT,
          elfType = "POSIX Shell Script",
          sha256Short = shaShort,
          isRunnableDirectlyInVm = false,
          recommendedBackend = "Android Kernel Host",
          compatibilityNotes =
            listOf("Executable POSIX shell script executed directly via Android /system/bin/sh."),
        )
      }
      else -> {
        BinaryInspection(
          fileName = fileName,
          fileSizeBytes = bytes.size.toLong(),
          kind = BinaryKind.UNKNOWN,
          architecture = CpuArchitecture.UNKNOWN,
          sha256Short = shaShort,
          recommendedBackend = "Inspect Only",
          compatibilityNotes =
            listOf("Unrecognized executable header. Expected ELF (0x7F ELF), PE (MZ), or #! script."),
        )
      }
    }
  }

  private fun isShellScript(fileName: String, bytes: ByteArray): Boolean {
    if (fileName.endsWith(".sh", ignoreCase = true)) return true
    if (bytes.size >= 2 && bytes[0] == '#'.code.toByte() && bytes[1] == '!'.code.toByte()) return true
    return false
  }
}
