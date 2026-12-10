package com.example.runtime.binary

import java.nio.ByteBuffer
import java.nio.ByteOrder

object PeParser {

  private const val IMAGE_FILE_MACHINE_I386 = 0x014C
  private const val IMAGE_FILE_MACHINE_AMD64 = 0x8664
  private const val IMAGE_FILE_MACHINE_ARM64 = 0xAA64
  private const val IMAGE_FILE_MACHINE_ARMNT = 0x01C4

  private val builtInWineDlls =
    setOf(
      "kernel32.dll",
      "ntdll.dll",
      "user32.dll",
      "gdi32.dll",
      "advapi32.dll",
      "msvcrt.dll",
      "ucrtbase.dll",
      "shell32.dll",
      "ole32.dll",
      "ws2_32.dll",
      "vcruntime140.dll",
    )

  fun isPe(bytes: ByteArray): Boolean {
    if (bytes.size < 0x40) return false
    if (bytes[0] != 'M'.code.toByte() || bytes[1] != 'Z'.code.toByte()) return false
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val peOffset = buf.getInt(0x3C)
    if (peOffset < 0 || peOffset + 24 > bytes.size) return false
    return bytes[peOffset] == 'P'.code.toByte() &&
      bytes[peOffset + 1] == 'E'.code.toByte() &&
      bytes[peOffset + 2] == 0.toByte() &&
      bytes[peOffset + 3] == 0.toByte()
  }

  fun parse(fileName: String, bytes: ByteArray, sha256Short: String): BinaryInspection {
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val peOffset = buf.getInt(0x3C)
    val coffBase = peOffset + 4
    val machine = buf.getShort(coffBase).toInt() and 0xFFFF
    val numSections = buf.getShort(coffBase + 2).toInt() and 0xFFFF
    val optHeaderSize = buf.getShort(coffBase + 16).toInt() and 0xFFFF
    val optBase = coffBase + 20

    val arch =
      when (machine) {
        IMAGE_FILE_MACHINE_AMD64 -> CpuArchitecture.X86_64
        IMAGE_FILE_MACHINE_I386 -> CpuArchitecture.X86
        IMAGE_FILE_MACHINE_ARM64 -> CpuArchitecture.AARCH64
        IMAGE_FILE_MACHINE_ARMNT -> CpuArchitecture.ARM32
        else -> CpuArchitecture.UNKNOWN
      }

    var isPe64 = false
    var entryPoint = 0L
    var subsystem = "Unknown"
    var importRva = 0L

    if (optHeaderSize >= 96 && optBase + optHeaderSize <= bytes.size) {
      val magic = buf.getShort(optBase).toInt() and 0xFFFF
      isPe64 = magic == 0x020B
      entryPoint = buf.getInt(optBase + 16).toLong() and 0xFFFFFFFFL
      val subVal = buf.getShort(optBase + 68).toInt() and 0xFFFF
      subsystem =
        when (subVal) {
          1 -> "Native"
          2 -> "Windows GUI (Win32)"
          3 -> "Windows CUI (Console)"
          else -> "Subsystem #$subVal"
        }
      val dataDirOffset = if (isPe64) optBase + 112 else optBase + 96
      if (dataDirOffset + 16 <= bytes.size) {
        importRva = buf.getInt(dataDirOffset + 8).toLong() and 0xFFFFFFFFL
      }
    }

    val sectionsBase = optBase + optHeaderSize
    val sectionMaps = mutableListOf<Triple<Long, Long, Long>>() // vaddr, vsize, rawPtr
    val sectionInfos = mutableListOf<ElfSectionInfo>()
    for (i in 0 until numSections) {
      val sBase = sectionsBase + i * 40
      if (sBase + 40 > bytes.size) break
      val name =
        bytes.copyOfRange(sBase, sBase + 8).takeWhile { it != 0.toByte() }.toByteArray().toString(Charsets.UTF_8)
      val vsize = buf.getInt(sBase + 8).toLong() and 0xFFFFFFFFL
      val vaddr = buf.getInt(sBase + 12).toLong() and 0xFFFFFFFFL
      val rawSize = buf.getInt(sBase + 16).toLong() and 0xFFFFFFFFL
      val rawPtr = buf.getInt(sBase + 20).toLong() and 0xFFFFFFFFL
      sectionMaps.add(Triple(vaddr, maxOf(vsize, rawSize), rawPtr))
      sectionInfos.add(
        ElfSectionInfo(
          name = name.ifEmpty { "sec_$i" },
          type = "PE_SECTION",
          address = vaddr,
          offset = rawPtr,
          size = rawSize,
        )
      )
    }

    val imports = extractImportedDlls(bytes, buf, importRva, sectionMaps)
    val notes = buildList {
      add("Windows ${if (isPe64) "PE32+" else "PE32"} executable targeting ${arch.label} ($subsystem).")
      if (arch == CpuArchitecture.X86_64 || arch == CpuArchitecture.X86) {
        add("Requires Wine Bridge + Box64/Box86 CPU translation module to execute on Android ARM64.")
      } else {
        add("ARM64 PE binary compatible with Wine ARM64EC syscall layer.")
      }
    }

    return BinaryInspection(
      fileName = fileName,
      fileSizeBytes = bytes.size.toLong(),
      kind = if (isPe64) BinaryKind.PE32_PLUS else BinaryKind.PE32,
      architecture = arch,
      elfType = subsystem,
      entryPoint = entryPoint,
      isLittleEndian = true,
      sections = sectionInfos,
      peSubsystem = subsystem,
      peImports = imports,
      sha256Short = sha256Short,
      isRunnableDirectlyInVm = false,
      recommendedBackend = "Wine Bridge (Modular)",
      compatibilityNotes = notes,
    )
  }

  private fun rvaToFileOffset(rva: Long, sections: List<Triple<Long, Long, Long>>): Int? {
    for ((vaddr, vsize, rawPtr) in sections) {
      if (rva >= vaddr && rva < vaddr + vsize) {
        return (rawPtr + (rva - vaddr)).toInt()
      }
    }
    return null
  }

  private fun extractImportedDlls(
    bytes: ByteArray,
    buf: ByteBuffer,
    importRva: Long,
    sections: List<Triple<Long, Long, Long>>,
  ): List<PeImportDll> {
    if (importRva <= 0) return emptyList()
    var descOffset = rvaToFileOffset(importRva, sections) ?: return emptyList()
    val dlls = mutableListOf<PeImportDll>()
    var count = 0
    while (descOffset + 20 <= bytes.size && count < 64) {
      val nameRva = buf.getInt(descOffset + 12).toLong() and 0xFFFFFFFFL
      val firstThunk = buf.getInt(descOffset + 16).toLong() and 0xFFFFFFFFL
      if (nameRva == 0L && firstThunk == 0L) break
      val nameOff = rvaToFileOffset(nameRva, sections)
      if (nameOff != null && nameOff in 0 until bytes.size) {
        var end = nameOff
        while (end < bytes.size && bytes[end] != 0.toByte()) end++
        val dllName = bytes.copyOfRange(nameOff, end).toString(Charsets.UTF_8)
        if (dllName.isNotBlank()) {
          val status =
            if (dllName.lowercase() in builtInWineDlls) "Wine Builtin Ready"
            else "External / Native Override"
          dlls.add(PeImportDll(dllName = dllName, wineSupportStatus = status))
        }
      }
      descOffset += 20
      count++
    }
    return dlls
  }
}
