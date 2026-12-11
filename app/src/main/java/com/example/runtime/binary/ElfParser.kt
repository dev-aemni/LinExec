package com.example.runtime.binary

import java.nio.ByteBuffer
import java.nio.ByteOrder

object ElfParser {

  private const val PT_LOAD = 1
  private const val PT_DYNAMIC = 2
  private const val PT_INTERP = 3
  private const val PT_NOTE = 4
  private const val PT_PHDR = 6
  private const val PT_TLS = 7
  private const val PT_GNU_STACK = 0x6474E551
  private const val PT_GNU_RELRO = 0x6474E552

  private const val DT_NULL = 0L
  private const val DT_NEEDED = 1L
  private const val DT_STRTAB = 5L
  private const val DT_STRSZ = 10L

  fun isElf(bytes: ByteArray): Boolean =
    bytes.size >= 16 &&
      bytes[0] == 0x7F.toByte() &&
      bytes[1] == 'E'.code.toByte() &&
      bytes[2] == 'L'.code.toByte() &&
      bytes[3] == 'F'.code.toByte()

  fun parse(fileName: String, bytes: ByteArray, sha256Short: String): BinaryInspection {
    if (!isElf(bytes)) {
      return BinaryInspection(
        fileName = fileName,
        fileSizeBytes = bytes.size.toLong(),
        kind = BinaryKind.UNKNOWN,
        architecture = CpuArchitecture.UNKNOWN,
        sha256Short = sha256Short,
        compatibilityNotes = listOf("Not a valid ELF binary (missing 0x7F ELF header)."),
      )
    }

    val eiClass = bytes[4].toInt() and 0xFF
    val eiData = bytes[5].toInt() and 0xFF
    val is64Bit = eiClass == 2
    val isLittleEndian = eiData != 2
    val order = if (isLittleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
    val buf = ByteBuffer.wrap(bytes).order(order)

    val minHeaderSize = if (is64Bit) 64 else 52
    if (bytes.size < minHeaderSize) {
      return BinaryInspection(
        fileName = fileName,
        fileSizeBytes = bytes.size.toLong(),
        kind = if (is64Bit) BinaryKind.ELF64 else BinaryKind.ELF32,
        architecture = CpuArchitecture.UNKNOWN,
        isLittleEndian = isLittleEndian,
        sha256Short = sha256Short,
        compatibilityNotes = listOf("Truncated ELF header (${bytes.size} bytes)."),
      )
    }

    val eType = buf.getShort(16).toInt() and 0xFFFF
    val eMachine = buf.getShort(18).toInt() and 0xFFFF
    val arch = mapMachine(eMachine)
    val elfTypeName =
      when (eType) {
        1 -> "ET_REL (Relocatable)"
        2 -> "ET_EXEC (Static/Executable)"
        3 -> "ET_DYN (PIE / Shared Object)"
        4 -> "ET_CORE (Core Dump)"
        else -> "Unknown (0x${eType.toString(16)})"
      }

    val entryPoint: Long
    val phOff: Long
    val shOff: Long
    val phEntSize: Int
    val phNum: Int
    val shEntSize: Int
    val shNum: Int
    val shStrNdx: Int

    if (is64Bit) {
      entryPoint = buf.getLong(24)
      phOff = buf.getLong(32)
      shOff = buf.getLong(40)
      phEntSize = buf.getShort(54).toInt() and 0xFFFF
      phNum = buf.getShort(56).toInt() and 0xFFFF
      shEntSize = buf.getShort(58).toInt() and 0xFFFF
      shNum = buf.getShort(60).toInt() and 0xFFFF
      shStrNdx = buf.getShort(62).toInt() and 0xFFFF
    } else {
      entryPoint = (buf.getInt(24).toLong()) and 0xFFFFFFFFL
      phOff = (buf.getInt(28).toLong()) and 0xFFFFFFFFL
      shOff = (buf.getInt(32).toLong()) and 0xFFFFFFFFL
      phEntSize = buf.getShort(42).toInt() and 0xFFFF
      phNum = buf.getShort(44).toInt() and 0xFFFF
      shEntSize = buf.getShort(46).toInt() and 0xFFFF
      shNum = buf.getShort(48).toInt() and 0xFFFF
      shStrNdx = buf.getShort(50).toInt() and 0xFFFF
    }

    val segments = mutableListOf<ElfProgramSegment>()
    var interpreter: String? = null
    var dynamicOffset = -1L
    var dynamicSize = 0L

    if (phOff > 0 && phEntSize > 0) {
      for (i in 0 until phNum) {
        val base = phOff + i.toLong() * phEntSize
        if (base < 0 || base + phEntSize > bytes.size) break
        val idx = base.toInt()
        val pType = buf.getInt(idx)
        val pFlags: Int
        val pOffset: Long
        val pVaddr: Long
        val pFileSz: Long
        val pMemSz: Long

        if (is64Bit) {
          pFlags = buf.getInt(idx + 4)
          pOffset = buf.getLong(idx + 8)
          pVaddr = buf.getLong(idx + 16)
          pFileSz = buf.getLong(idx + 32)
          pMemSz = buf.getLong(idx + 40)
        } else {
          pOffset = buf.getInt(idx + 4).toLong() and 0xFFFFFFFFL
          pVaddr = buf.getInt(idx + 8).toLong() and 0xFFFFFFFFL
          pFileSz = buf.getInt(idx + 16).toLong() and 0xFFFFFFFFL
          pMemSz = buf.getInt(idx + 20).toLong() and 0xFFFFFFFFL
          pFlags = buf.getInt(idx + 24)
        }

        segments.add(
          ElfProgramSegment(
            type = mapPhType(pType),
            flags = formatFlags(pFlags),
            offset = pOffset,
            virtualAddress = pVaddr,
            fileSize = pFileSz,
            memorySize = pMemSz,
          )
        )

        if (pType == PT_INTERP && pOffset >= 0 && pFileSz > 0 && pOffset + pFileSz <= bytes.size) {
          interpreter =
            bytes
              .copyOfRange(pOffset.toInt(), (pOffset + pFileSz).toInt())
              .takeWhile { it != 0.toByte() }
              .toByteArray()
              .toString(Charsets.UTF_8)
        } else if (pType == PT_DYNAMIC) {
          dynamicOffset = pOffset
          dynamicSize = pFileSz
        }
      }
    }

    val sections = parseSections(bytes, buf, is64Bit, shOff, shEntSize, shNum, shStrNdx)
    val neededLibs =
      extractNeededLibraries(
        bytes = bytes,
        buf = buf,
        is64Bit = is64Bit,
        dynamicOffset = dynamicOffset,
        dynamicSize = dynamicSize,
        segments = segments,
        sections = sections,
      )

    val isSupportedArch64 =
      is64Bit &&
        isLittleEndian &&
        (arch == CpuArchitecture.X86_64 || arch == CpuArchitecture.AARCH64) &&
        segments.any { it.type == "PT_LOAD" }
    val isStaticVmSupported = isSupportedArch64 && interpreter == null && neededLibs.isEmpty()
    val isDynamicVmCandidate = isSupportedArch64 && (interpreter != null || neededLibs.isNotEmpty())

    val notes = buildList {
      when {
        isStaticVmSupported ->
          add("Static ${arch.label} ELF64 ready for Userspace Syscall VM execution.")
        isDynamicVmCandidate -> {
          add(
            "Dynamic ${arch.label} ELF64 (${neededLibs.size} shared lib deps). " +
              "Userspace linker resolves .so files from the app's imported folder or /usr/lib."
          )
          if (interpreter != null) add("PT_INTERP: $interpreter")
          if (neededLibs.isNotEmpty()) add("DT_NEEDED: ${neededLibs.joinToString(", ")}")
        }
        else -> {
          if (arch != CpuArchitecture.X86_64 && arch != CpuArchitecture.AARCH64) {
            add("Userspace CPU translator currently targets x86-64 and AArch64 ELF64.")
          }
          if (neededLibs.isNotEmpty()) {
            add("Requires shared libraries: ${neededLibs.joinToString(", ")}")
          }
        }
      }
    }

    val backend =
      when {
        isStaticVmSupported -> "Userspace ELF VM"
        isDynamicVmCandidate -> "Userspace ELF VM (Dynamic)"
        interpreter?.contains("bionic") == true || interpreter?.contains("linker") == true ->
          "Android Kernel Host"
        else -> "Userspace ELF VM (Inspect)"
      }

    return BinaryInspection(
      fileName = fileName,
      fileSizeBytes = bytes.size.toLong(),
      kind = if (is64Bit) BinaryKind.ELF64 else BinaryKind.ELF32,
      architecture = arch,
      elfType = elfTypeName,
      entryPoint = entryPoint,
      isLittleEndian = isLittleEndian,
      interpreter = interpreter,
      neededLibraries = neededLibs,
      segments = segments,
      sections = sections,
      sha256Short = sha256Short,
      isRunnableDirectlyInVm = isStaticVmSupported,
      recommendedBackend = backend,
      compatibilityNotes = notes,
    )
  }

  private fun parseSections(
    bytes: ByteArray,
    buf: ByteBuffer,
    is64Bit: Boolean,
    shOff: Long,
    shEntSize: Int,
    shNum: Int,
    shStrNdx: Int,
  ): List<ElfSectionInfo> {
    if (shOff <= 0 || shEntSize <= 0 || shNum <= 0) return emptyList()

    var strTableOffset = -1L
    var strTableSize = 0L
    if (shStrNdx in 0 until shNum) {
      val strHdrBase = shOff + shStrNdx.toLong() * shEntSize
      if (strHdrBase >= 0 && strHdrBase + shEntSize <= bytes.size) {
        val idx = strHdrBase.toInt()
        if (is64Bit) {
          strTableOffset = buf.getLong(idx + 24)
          strTableSize = buf.getLong(idx + 32)
        } else {
          strTableOffset = buf.getInt(idx + 16).toLong() and 0xFFFFFFFFL
          strTableSize = buf.getInt(idx + 20).toLong() and 0xFFFFFFFFL
        }
      }
    }

    val list = mutableListOf<ElfSectionInfo>()
    for (i in 0 until shNum) {
      val base = shOff + i.toLong() * shEntSize
      if (base < 0 || base + shEntSize > bytes.size) break
      val idx = base.toInt()
      val nameOff = buf.getInt(idx)
      val shType = buf.getInt(idx + 4)
      val shAddr: Long
      val shOffset: Long
      val shSize: Long
      if (is64Bit) {
        shAddr = buf.getLong(idx + 16)
        shOffset = buf.getLong(idx + 24)
        shSize = buf.getLong(idx + 32)
      } else {
        shAddr = buf.getInt(idx + 12).toLong() and 0xFFFFFFFFL
        shOffset = buf.getInt(idx + 16).toLong() and 0xFFFFFFFFL
        shSize = buf.getInt(idx + 20).toLong() and 0xFFFFFFFFL
      }

      val name =
        if (strTableOffset >= 0 && nameOff >= 0 && strTableOffset + nameOff < bytes.size) {
          readCString(bytes, (strTableOffset + nameOff).toInt(), (strTableOffset + strTableSize).toInt())
        } else {
          ""
        }

      list.add(
        ElfSectionInfo(
          name = name.ifEmpty { "section_$i" },
          type = mapShType(shType),
          address = shAddr,
          offset = shOffset,
          size = shSize,
        )
      )
    }
    return list
  }

  private fun extractNeededLibraries(
    bytes: ByteArray,
    buf: ByteBuffer,
    is64Bit: Boolean,
    dynamicOffset: Long,
    dynamicSize: Long,
    segments: List<ElfProgramSegment>,
    sections: List<ElfSectionInfo>,
  ): List<String> {
    if (dynamicOffset < 0 || dynamicSize <= 0 || dynamicOffset + dynamicSize > bytes.size) {
      return emptyList()
    }

    val entrySize = if (is64Bit) 16 else 8
    val neededOffsets = mutableListOf<Long>()
    var strTabVaddr = -1L
    var strTabSize = 0L

    var pos = dynamicOffset
    while (pos + entrySize <= dynamicOffset + dynamicSize) {
      val tag: Long
      val value: Long
      if (is64Bit) {
        tag = buf.getLong(pos.toInt())
        value = buf.getLong(pos.toInt() + 8)
      } else {
        tag = buf.getInt(pos.toInt()).toLong() and 0xFFFFFFFFL
        value = buf.getInt(pos.toInt() + 4).toLong() and 0xFFFFFFFFL
      }
      if (tag == DT_NULL) break
      when (tag) {
        DT_NEEDED -> neededOffsets.add(value)
        DT_STRTAB -> strTabVaddr = value
        DT_STRSZ -> strTabSize = value
      }
      pos += entrySize
    }

    if (neededOffsets.isEmpty()) return emptyList()

    // Locate .dynstr either by vaddr->file offset or by section name
    var strFileOffset = -1L
    if (strTabVaddr >= 0) {
      val seg =
        segments.firstOrNull {
          it.type == "PT_LOAD" &&
            strTabVaddr >= it.virtualAddress &&
            strTabVaddr < it.virtualAddress + it.fileSize
        }
      if (seg != null) {
        strFileOffset = seg.offset + (strTabVaddr - seg.virtualAddress)
      }
    }
    if (strFileOffset < 0) {
      val dynstr = sections.firstOrNull { it.name == ".dynstr" }
      if (dynstr != null) {
        strFileOffset = dynstr.offset
        strTabSize = dynstr.size
      }
    }
    if (strFileOffset < 0 || strFileOffset >= bytes.size) return emptyList()

    val maxEnd =
      if (strTabSize > 0) minOf(bytes.size.toLong(), strFileOffset + strTabSize).toInt()
      else bytes.size

    return neededOffsets.mapNotNull { off ->
      val start = (strFileOffset + off).toInt()
      if (start in 0 until maxEnd) {
        readCString(bytes, start, maxEnd).takeIf { it.isNotEmpty() }
      } else {
        null
      }
    }
  }

  private fun readCString(bytes: ByteArray, start: Int, limit: Int): String {
    if (start < 0 || start >= bytes.size) return ""
    val end = minOf(limit, bytes.size)
    var i = start
    while (i < end && bytes[i] != 0.toByte()) i++
    return bytes.copyOfRange(start, i).toString(Charsets.UTF_8)
  }

  private fun mapMachine(eMachine: Int): CpuArchitecture =
    when (eMachine) {
      62 -> CpuArchitecture.X86_64
      183 -> CpuArchitecture.AARCH64
      40 -> CpuArchitecture.ARM32
      3 -> CpuArchitecture.X86
      243 -> CpuArchitecture.RISCV64
      else -> CpuArchitecture.UNKNOWN
    }

  private fun mapPhType(type: Int): String =
    when (type) {
      PT_LOAD -> "PT_LOAD"
      PT_DYNAMIC -> "PT_DYNAMIC"
      PT_INTERP -> "PT_INTERP"
      PT_NOTE -> "PT_NOTE"
      PT_PHDR -> "PT_PHDR"
      PT_TLS -> "PT_TLS"
      PT_GNU_STACK -> "PT_GNU_STACK"
      PT_GNU_RELRO -> "PT_GNU_RELRO"
      else -> "0x${type.toUInt().toString(16)}"
    }

  private fun mapShType(type: Int): String =
    when (type) {
      1 -> "PROGBITS"
      2 -> "SYMTAB"
      3 -> "STRTAB"
      6 -> "DYNAMIC"
      8 -> "NOBITS"
      11 -> "DYNSYM"
      else -> "0x${type.toUInt().toString(16)}"
    }

  private fun formatFlags(flags: Int): String =
    buildString {
      append(if ((flags and 4) != 0) 'R' else '-')
      append(if ((flags and 2) != 0) 'W' else '-')
      append(if ((flags and 1) != 0) 'X' else '-')
    }
}
