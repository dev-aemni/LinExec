package com.example.runtime.vm

import com.example.runtime.binary.CpuArchitecture
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

sealed class DynamicLinkResult {
  data class Success(
    val entryPoint: Long,
    val maxMappedEnd: Long,
    val loadedLibraries: List<String>,
  ) : DynamicLinkResult()

  data class MissingDependencies(
    val missingLibs: List<String>,
    val searchedPaths: List<String>,
    val interpreter: String?,
  ) : DynamicLinkResult()
}

private data class ElfDynamicInfo(
  val neededLibs: List<String> = emptyList(),
  val strTabAddr: Long = 0L,
  val strTabSize: Long = 0L,
  val symTabAddr: Long = 0L,
  val relaAddr: Long = 0L,
  val relaSize: Long = 0L,
  val relaEntSize: Long = 24L,
  val jmpRelAddr: Long = 0L,
  val jmpRelSize: Long = 0L,
  val runPaths: List<String> = emptyList(),
)

private data class MappedElfObject(
  val name: String,
  val loadBias: Long,
  val dynamicInfo: ElfDynamicInfo,
)

/**
 * Userspace ELF64 dynamic linker for x86-64 and AArch64 binaries.
 * Maps PT_LOAD segments for both main executables (ET_EXEC / PIE ET_DYN)
 * and DT_NEEDED shared libraries (.so), resolves global symbols across .dynsym,
 * and applies RELATIVE, ABS64, GLOB_DAT, and JUMP_SLOT relocations in VirtualMemory.
 */
object UserspaceDynamicLinker {

  private const val PT_LOAD = 1
  private const val PT_DYNAMIC = 2
  private const val PT_INTERP = 3

  private const val DT_NULL = 0L
  private const val DT_NEEDED = 1L
  private const val DT_PLTRELSZ = 2L
  private const val DT_STRTAB = 5L
  private const val DT_SYMTAB = 6L
  private const val DT_RELA = 7L
  private const val DT_RELASZ = 8L
  private const val DT_RELAENT = 9L
  private const val DT_STRSZ = 10L
  private const val DT_RPATH = 15L
  private const val DT_JMPREL = 23L
  private const val DT_RUNPATH = 29L

  private const val R_X86_64_64 = 1
  private const val R_X86_64_GLOB_DAT = 6
  private const val R_X86_64_JUMP_SLOT = 7
  private const val R_X86_64_RELATIVE = 8

  private const val R_AARCH64_ABS64 = 257
  private const val R_AARCH64_GLOB_DAT = 1025
  private const val R_AARCH64_JUMP_SLOT = 1026
  private const val R_AARCH64_RELATIVE = 1027

  fun linkAndMap(
    mainName: String,
    mainBytes: ByteArray,
    arch: CpuArchitecture,
    memory: VirtualMemory,
    rootFsDir: File,
    execDir: File? = null,
  ): DynamicLinkResult {
    val mainBuf = ByteBuffer.wrap(mainBytes).order(ByteOrder.LITTLE_ENDIAN)
    val mainType = mainBuf.getShort(16).toInt() and 0xFFFF
    val rawEntry = mainBuf.getLong(24)

    val mainMinVaddr = findMinLoadVaddr(mainBytes, mainBuf)
    val mainBias = if (mainType == 3) 0x0000_0040_0000L - mainMinVaddr else 0L
    val mainMaxEnd = mapPtLoadSegments(mainBytes, mainBuf, mainBias, memory)
    val interpreter = readInterpreter(mainBytes, mainBuf)
    val mainDyn = readDynamicInfo(mainBytes, mainBuf, mainBias, memory)

    val mappedObjects = mutableListOf<MappedElfObject>()
    mappedObjects.add(MappedElfObject(mainName, mainBias, mainDyn))

    val loadedLibNames = linkedSetOf<String>()
    val pendingLibs = ArrayDeque<String>()
    mainDyn.neededLibs.forEach { pendingLibs.add(it) }

    val baseSearchDirs = buildSearchDirs(rootFsDir, execDir, mainDyn.runPaths)
    val missingLibs = linkedSetOf<String>()
    var nextSoBase = 0x0000_7F00_0000_0000L
    var globalMaxEnd = maxOf(0x400000L, mainMaxEnd)

    while (pendingLibs.isNotEmpty()) {
      val libName = pendingLibs.removeFirst()
      if (libName in loadedLibNames) continue

      val libFile = findLibraryFile(libName, baseSearchDirs)
      if (libFile == null) {
        missingLibs.add(libName)
        continue
      }

      val libBytes = libFile.readBytes()
      if (!isValidElf64ForArch(libBytes, arch)) {
        missingLibs.add("$libName (ABI mismatch)")
        continue
      }

      val libBuf = ByteBuffer.wrap(libBytes).order(ByteOrder.LITTLE_ENDIAN)
      val minLibVaddr = findMinLoadVaddr(libBytes, libBuf)
      val libBias = nextSoBase - minLibVaddr
      val libEnd = mapPtLoadSegments(libBytes, libBuf, libBias, memory)
      nextSoBase = align64K(libEnd + 0x10000L)
      globalMaxEnd = maxOf(globalMaxEnd, libEnd)

      val libDyn = readDynamicInfo(libBytes, libBuf, libBias, memory)
      mappedObjects.add(MappedElfObject(libName, libBias, libDyn))
      loadedLibNames.add(libName)
      libDyn.neededLibs.forEach { dep ->
        if (dep !in loadedLibNames) pendingLibs.add(dep)
      }
    }

    if (missingLibs.isNotEmpty()) {
      return DynamicLinkResult.MissingDependencies(
        missingLibs = missingLibs.toList(),
        searchedPaths = baseSearchDirs.map { toVirtualDisplayPath(it, rootFsDir) },
        interpreter = interpreter,
      )
    }

    // Export all defined global/weak symbols from mapped shared objects and main executable
    val globalSymbols = HashMap<String, Long>()
    for (obj in mappedObjects.asReversed()) {
      exportDefinedSymbols(obj.loadBias, obj.dynamicInfo, memory, globalSymbols)
    }

    // Apply all .rela.dyn and .rela.plt relocations
    for (obj in mappedObjects) {
      applyRelocations(
        obj = obj,
        arch = arch,
        memory = memory,
        globalSymbols = globalSymbols,
      )
    }

    return DynamicLinkResult.Success(
      entryPoint = rawEntry + mainBias,
      maxMappedEnd = globalMaxEnd,
      loadedLibraries = loadedLibNames.toList(),
    )
  }

  private fun findMinLoadVaddr(bytes: ByteArray, buf: ByteBuffer): Long {
    val phOff = buf.getLong(32)
    val phEntSize = buf.getShort(54).toInt() and 0xFFFF
    val phNum = buf.getShort(56).toInt() and 0xFFFF
    var minVaddr = Long.MAX_VALUE
    for (i in 0 until phNum) {
      val base = (phOff + i.toLong() * phEntSize).toInt()
      if (base < 0 || base + phEntSize > bytes.size) break
      if (buf.getInt(base) == PT_LOAD) {
        val vaddr = buf.getLong(base + 16)
        if (vaddr < minVaddr) minVaddr = vaddr
      }
    }
    return if (minVaddr == Long.MAX_VALUE) 0L else minVaddr
  }

  private fun mapPtLoadSegments(
    bytes: ByteArray,
    buf: ByteBuffer,
    loadBias: Long,
    memory: VirtualMemory,
  ): Long {
    val phOff = buf.getLong(32)
    val phEntSize = buf.getShort(54).toInt() and 0xFFFF
    val phNum = buf.getShort(56).toInt() and 0xFFFF
    var maxEnd = 0L
    for (i in 0 until phNum) {
      val base = (phOff + i.toLong() * phEntSize).toInt()
      if (base < 0 || base + phEntSize > bytes.size) break
      if (buf.getInt(base) == PT_LOAD) {
        val pOffset = buf.getLong(base + 8)
        val pVaddr = buf.getLong(base + 16) + loadBias
        val pFileSz = buf.getLong(base + 32)
        val pMemSz = buf.getLong(base + 40)
        val endOffset = minOf(bytes.size, (pOffset + pFileSz).toInt())
        val segBytes =
          if (pOffset >= 0 && pOffset.toInt() <= endOffset) {
            bytes.copyOfRange(pOffset.toInt(), endOffset)
          } else {
            ByteArray(0)
          }
        memory.mapSegment(pVaddr, segBytes, pMemSz)
        maxEnd = maxOf(maxEnd, pVaddr + pMemSz)
      }
    }
    return maxEnd
  }

  private fun readInterpreter(bytes: ByteArray, buf: ByteBuffer): String? {
    val phOff = buf.getLong(32)
    val phEntSize = buf.getShort(54).toInt() and 0xFFFF
    val phNum = buf.getShort(56).toInt() and 0xFFFF
    for (i in 0 until phNum) {
      val base = (phOff + i.toLong() * phEntSize).toInt()
      if (base < 0 || base + phEntSize > bytes.size) break
      if (buf.getInt(base) == PT_INTERP) {
        val pOffset = buf.getLong(base + 8).toInt()
        val pFileSz = buf.getLong(base + 32).toInt()
        if (pOffset >= 0 && pFileSz > 0 && pOffset + pFileSz <= bytes.size) {
          return bytes
            .copyOfRange(pOffset, pOffset + pFileSz)
            .takeWhile { it != 0.toByte() }
            .toByteArray()
            .toString(Charsets.UTF_8)
        }
      }
    }
    return null
  }

  private fun readDynamicInfo(
    bytes: ByteArray,
    buf: ByteBuffer,
    loadBias: Long,
    memory: VirtualMemory,
  ): ElfDynamicInfo {
    val phOff = buf.getLong(32)
    val phEntSize = buf.getShort(54).toInt() and 0xFFFF
    val phNum = buf.getShort(56).toInt() and 0xFFFF
    var dynVaddr = -1L
    var dynSize = 0L
    for (i in 0 until phNum) {
      val base = (phOff + i.toLong() * phEntSize).toInt()
      if (base < 0 || base + phEntSize > bytes.size) break
      if (buf.getInt(base) == PT_DYNAMIC) {
        dynVaddr = buf.getLong(base + 16) + loadBias
        dynSize = buf.getLong(base + 40)
        break
      }
    }
    if (dynVaddr < 0 || dynSize <= 0L) return ElfDynamicInfo()

    val neededOffsets = mutableListOf<Long>()
    val runPathOffsets = mutableListOf<Long>()
    var strTabAddr = 0L
    var strTabSize = 0L
    var symTabAddr = 0L
    var relaAddr = 0L
    var relaSize = 0L
    var relaEnt = 24L
    var jmpRelAddr = 0L
    var jmpRelSize = 0L

    var pos = dynVaddr
    val end = dynVaddr + dynSize
    while (pos + 16L <= end) {
      val tag = memory.readLongLE(pos)
      val valPtr = memory.readLongLE(pos + 8L)
      if (tag == DT_NULL) break
      when (tag) {
        DT_NEEDED -> neededOffsets.add(valPtr)
        DT_STRTAB -> strTabAddr = valPtr + loadBias
        DT_STRSZ -> strTabSize = valPtr
        DT_SYMTAB -> symTabAddr = valPtr + loadBias
        DT_RELA -> relaAddr = valPtr + loadBias
        DT_RELASZ -> relaSize = valPtr
        DT_RELAENT -> if (valPtr > 0L) relaEnt = valPtr
        DT_JMPREL -> jmpRelAddr = valPtr + loadBias
        DT_PLTRELSZ -> jmpRelSize = valPtr
        DT_RPATH, DT_RUNPATH -> runPathOffsets.add(valPtr)
      }
      pos += 16L
    }

    val needed =
      if (strTabAddr != 0L) {
        neededOffsets.mapNotNull { off ->
          memory.readCString(strTabAddr + off).takeIf { it.isNotEmpty() }
        }
      } else {
        emptyList()
      }

    val runPaths =
      if (strTabAddr != 0L) {
        runPathOffsets.flatMap { off ->
          memory.readCString(strTabAddr + off).split(':').filter { it.isNotBlank() }
        }
      } else {
        emptyList()
      }

    return ElfDynamicInfo(
      neededLibs = needed,
      strTabAddr = strTabAddr,
      strTabSize = strTabSize,
      symTabAddr = symTabAddr,
      relaAddr = relaAddr,
      relaSize = relaSize,
      relaEntSize = relaEnt,
      jmpRelAddr = jmpRelAddr,
      jmpRelSize = jmpRelSize,
      runPaths = runPaths,
    )
  }

  private fun exportDefinedSymbols(
    loadBias: Long,
    dyn: ElfDynamicInfo,
    memory: VirtualMemory,
    outSymbols: MutableMap<String, Long>,
  ) {
    if (dyn.symTabAddr == 0L || dyn.strTabAddr == 0L) return
    // Determine safe upper bound for .dynsym before .dynstr or 2048 symbols
    val maxEntries =
      if (dyn.strTabAddr > dyn.symTabAddr) {
        ((dyn.strTabAddr - dyn.symTabAddr) / 24L).toInt().coerceIn(0, 4096)
      } else {
        1024
      }
    for (idx in 1 until maxEntries) {
      val symAddr = dyn.symTabAddr + idx * 24L
      val stName = memory.readIntLE(symAddr).toLong() and 0xFFFF_FFFFL
      val stInfo = memory.readByte(symAddr + 4L).toInt() and 0xFF
      val stShndx = memory.readShortLE(symAddr + 6L).toInt() and 0xFFFF
      val stValue = memory.readLongLE(symAddr + 8L)
      val bind = stInfo ushr 4
      if (stShndx == 0 || stValue == 0L) continue
      if (bind != 1 && bind != 2) continue // STB_GLOBAL or STB_WEAK
      if (dyn.strTabSize > 0L && stName >= dyn.strTabSize) continue
      val name = memory.readCString(dyn.strTabAddr + stName)
      if (name.isNotEmpty() && (bind == 1 || name !in outSymbols)) {
        outSymbols[name] = loadBias + stValue
      }
    }
  }

  private fun applyRelocations(
    obj: MappedElfObject,
    arch: CpuArchitecture,
    memory: VirtualMemory,
    globalSymbols: Map<String, Long>,
  ) {
    val dyn = obj.dynamicInfo
    if (dyn.relaAddr != 0L && dyn.relaSize > 0L) {
      applyRelaTable(
        tableAddr = dyn.relaAddr,
        tableSize = dyn.relaSize,
        entSize = dyn.relaEntSize,
        obj = obj,
        arch = arch,
        memory = memory,
        globalSymbols = globalSymbols,
      )
    }
    if (dyn.jmpRelAddr != 0L && dyn.jmpRelSize > 0L) {
      applyRelaTable(
        tableAddr = dyn.jmpRelAddr,
        tableSize = dyn.jmpRelSize,
        entSize = 24L,
        obj = obj,
        arch = arch,
        memory = memory,
        globalSymbols = globalSymbols,
      )
    }
  }

  private fun applyRelaTable(
    tableAddr: Long,
    tableSize: Long,
    entSize: Long,
    obj: MappedElfObject,
    arch: CpuArchitecture,
    memory: VirtualMemory,
    globalSymbols: Map<String, Long>,
  ) {
    val step = entSize.coerceAtLeast(24L)
    var pos = tableAddr
    val end = tableAddr + tableSize
    while (pos + 24L <= end) {
      val rOffset = memory.readLongLE(pos) + obj.loadBias
      val rInfo = memory.readLongLE(pos + 8L)
      val rAddend = memory.readLongLE(pos + 16L)
      val symIdx = (rInfo ushr 32).toInt()
      val rType = (rInfo and 0xFFFF_FFFFL).toInt()

      when {
        (arch == CpuArchitecture.X86_64 && rType == R_X86_64_RELATIVE) ||
          (arch == CpuArchitecture.AARCH64 && rType == R_AARCH64_RELATIVE) -> {
          memory.writeLongLE(rOffset, obj.loadBias + rAddend)
        }
        (arch == CpuArchitecture.X86_64 &&
          (rType == R_X86_64_64 || rType == R_X86_64_GLOB_DAT || rType == R_X86_64_JUMP_SLOT)) ||
          (arch == CpuArchitecture.AARCH64 &&
            (rType == R_AARCH64_ABS64 || rType == R_AARCH64_GLOB_DAT || rType == R_AARCH64_JUMP_SLOT)) -> {
          val symName = readSymName(obj.dynamicInfo, symIdx, memory)
          val resolved = globalSymbols[symName]
          if (resolved != null) {
            val value =
              if (rType == R_X86_64_64 ||
                arch == CpuArchitecture.AARCH64
              ) {
                resolved + rAddend
              } else {
                resolved
              }
            memory.writeLongLE(rOffset, value)
          }
        }
      }
      pos += step
    }
  }

  private fun readSymName(dyn: ElfDynamicInfo, symIdx: Int, memory: VirtualMemory): String {
    if (symIdx <= 0 || dyn.symTabAddr == 0L || dyn.strTabAddr == 0L) return ""
    val stName = memory.readIntLE(dyn.symTabAddr + symIdx * 24L).toLong() and 0xFFFF_FFFFL
    return memory.readCString(dyn.strTabAddr + stName)
  }

  private fun buildSearchDirs(
    rootFsDir: File,
    execDir: File?,
    runPaths: List<String>,
  ): List<File> {
    val dirs = linkedSetOf<File>()
    if (execDir != null) {
      dirs.add(execDir)
      dirs.add(File(execDir, "lib"))
      dirs.add(File(execDir, "lib64"))
    }
    for (rp in runPaths) {
      val resolved =
        if (rp.startsWith("\$ORIGIN") && execDir != null) {
          File(execDir, rp.removePrefix("\$ORIGIN").trimStart('/'))
        } else {
          File(rootFsDir, rp.trimStart('/'))
        }
      dirs.add(resolved)
    }
    dirs.add(File(rootFsDir, "usr/lib"))
    dirs.add(File(rootFsDir, "usr/lib64"))
    dirs.add(File(rootFsDir, "lib"))
    dirs.add(File(rootFsDir, "lib64"))
    return dirs.toList()
  }

  private fun findLibraryFile(libName: String, searchDirs: List<File>): File? {
    for (dir in searchDirs) {
      val candidate = File(dir, libName)
      if (candidate.exists() && candidate.isFile) return candidate
    }
    return null
  }

  private fun isValidElf64ForArch(bytes: ByteArray, expectedArch: CpuArchitecture): Boolean {
    if (bytes.size < 64) return false
    if (bytes[0] != 0x7F.toByte() ||
      bytes[1] != 'E'.code.toByte() ||
      bytes[2] != 'L'.code.toByte() ||
      bytes[3] != 'F'.code.toByte()
    ) {
      return false
    }
    if ((bytes[4].toInt() and 0xFF) != 2 || (bytes[5].toInt() and 0xFF) != 1) return false
    val eMachine = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getShort(18).toInt() and 0xFFFF
    return when (expectedArch) {
      CpuArchitecture.X86_64 -> eMachine == 62
      CpuArchitecture.AARCH64 -> eMachine == 183
      else -> false
    }
  }

  private fun align64K(value: Long): Long = ((value + 0xFFFFL) / 0x10000L) * 0x10000L

  private fun toVirtualDisplayPath(file: File, rootFsDir: File): String {
    val rootPath = rootFsDir.absolutePath.trimEnd('/')
    val abs = file.absolutePath
    return if (abs.startsWith(rootPath)) {
      abs.removePrefix(rootPath).ifEmpty { "/" }
    } else {
      abs
    }
  }
}
