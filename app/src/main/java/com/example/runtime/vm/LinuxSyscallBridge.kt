package com.example.runtime.vm

import com.example.runtime.binary.CpuArchitecture
import com.example.runtime.x11.VirtualFramebuffer
import java.io.File

data class SyscallTraceEvent(
  val seq: Int,
  val name: String,
  val number: Long,
  val argsSummary: String,
  val returnValue: Long,
)

class LinuxSyscallBridge(
  private val memory: VirtualMemory,
  private val arch: CpuArchitecture,
  private val rootFsDir: File,
  private val virtualCwd: String = "/home/user",
  private val stdinText: String = "",
  val framebuffer: VirtualFramebuffer = VirtualFramebuffer(),
) {
  private val stdoutBuilder = StringBuilder()
  private val stderrBuilder = StringBuilder()
  private val traces = mutableListOf<SyscallTraceEvent>()
  private val openFds = mutableMapOf<Int, Pair<File, Int>>() // fd -> (File, offset)
  private var fbFd: Int? = null
  private var hasFramebufferOutput: Boolean = false
  private var nextFd = 3
  private var stdinOffset = 0
  private var seqCounter = 0

  var exited: Boolean = false
    private set

  var exitCode: Int = 0
    private set

  val stdout: String
    get() = stdoutBuilder.toString()

  val stderr: String
    get() = stderrBuilder.toString()

  val syscallTrace: List<SyscallTraceEvent>
    get() = traces.toList()

  val wroteToFramebuffer: Boolean
    get() = hasFramebufferOutput

  fun handleSyscall(
    sysNum: Long,
    arg0: Long,
    arg1: Long,
    arg2: Long,
    arg3: Long,
  ): Long {
    val (name, ret, summary) =
      when (arch) {
        CpuArchitecture.X86_64 -> dispatchX86_64(sysNum, arg0, arg1, arg2, arg3)
        CpuArchitecture.AARCH64 -> dispatchAarch64(sysNum, arg0, arg1, arg2, arg3)
        else -> Triple("sys_$sysNum", -38L, "unsupported arch")
      }
    seqCounter++
    traces.add(
      SyscallTraceEvent(
        seq = seqCounter,
        name = name,
        number = sysNum,
        argsSummary = summary,
        returnValue = ret,
      )
    )
    return ret
  }

  private fun dispatchX86_64(
    num: Long,
    a0: Long,
    a1: Long,
    a2: Long,
    a3: Long,
  ): Triple<String, Long, String> =
    when (num) {
      0L -> sysRead(a0.toInt(), a1, a2.toInt())
      1L -> sysWrite(a0.toInt(), a1, a2.toInt())
      3L -> sysClose(a0.toInt())
      5L -> sysFstat(a0.toInt(), a1)
      9L -> sysMmap(a0, a1, a2, a3)
      10L -> Triple("mprotect", 0L, "addr=0x${a0.toString(16)}, len=$a1")
      11L -> sysMunmap(a0, a1)
      12L -> sysBrk(a0)
      16L -> sysIoctl(a0.toInt(), a1, a2)
      39L -> Triple("getpid", 1042L, "")
      60L -> sysExit(a0.toInt(), "exit")
      63L -> sysUname(a0, "x86_64")
      79L -> sysGetcwd(a0, a1.toInt())
      102L -> Triple("getuid", 1000L, "")
      107L -> Triple("geteuid", 1000L, "")
      158L -> Triple("arch_prctl", 0L, "code=0x${a0.toString(16)}, addr=0x${a1.toString(16)}")
      218L -> Triple("set_tid_address", 1042L, "tidptr=0x${a0.toString(16)}")
      228L -> sysClockGettime(a0.toInt(), a1)
      231L -> sysExit(a0.toInt(), "exit_group")
      257L -> sysOpenAt(a0.toInt(), a1, a2.toInt())
      262L -> sysNewfstatat(a0.toInt(), a1, a2)
      else -> Triple("syscall_$num", -38L, "a0=0x${a0.toString(16)}, a1=0x${a1.toString(16)}")
    }

  private fun dispatchAarch64(
    num: Long,
    a0: Long,
    a1: Long,
    a2: Long,
    a3: Long,
  ): Triple<String, Long, String> =
    when (num) {
      17L -> sysGetcwd(a0, a1.toInt())
      29L -> sysIoctl(a0.toInt(), a1, a2)
      56L -> sysOpenAt(a0.toInt(), a1, a2.toInt())
      57L -> sysClose(a0.toInt())
      63L -> sysRead(a0.toInt(), a1, a2.toInt())
      64L -> sysWrite(a0.toInt(), a1, a2.toInt())
      79L -> sysNewfstatat(a0.toInt(), a1, a2)
      80L -> sysFstat(a0.toInt(), a1)
      93L -> sysExit(a0.toInt(), "exit")
      94L -> sysExit(a0.toInt(), "exit_group")
      96L -> Triple("set_tid_address", 1042L, "tidptr=0x${a0.toString(16)}")
      113L -> sysClockGettime(a0.toInt(), a1)
      160L -> sysUname(a0, "aarch64")
      172L -> Triple("getpid", 1042L, "")
      174L -> Triple("getuid", 1000L, "")
      175L -> Triple("geteuid", 1000L, "")
      214L -> sysBrk(a0)
      215L -> sysMunmap(a0, a1)
      222L -> sysMmap(a0, a1, a2, a3)
      226L -> Triple("mprotect", 0L, "addr=0x${a0.toString(16)}, len=$a1")
      else -> Triple("syscall_$num", -38L, "x0=0x${a0.toString(16)}, x1=0x${a1.toString(16)}")
    }

  private fun sysWrite(fd: Int, bufAddr: Long, count: Int): Triple<String, Long, String> {
    val safeCount = count.coerceIn(0, 524288)
    val data = memory.readBytes(bufAddr, safeCount)
    if (fbFd != null && fd == fbFd) {
      val written = framebuffer.writeArgbBytes(data)
      hasFramebufferOutput = true
      return Triple("write", written.toLong(), "fd=$fd (/dev/fb0), bytes=$written")
    }
    val text = data.toString(Charsets.UTF_8)
    return when (fd) {
      1 -> {
        stdoutBuilder.append(text)
        Triple("write", safeCount.toLong(), "fd=1, len=$safeCount")
      }
      2 -> {
        stderrBuilder.append(text)
        Triple("write", safeCount.toLong(), "fd=2, len=$safeCount")
      }
      else -> {
        val entry = openFds[fd]
        if (entry != null) {
          entry.first.appendBytes(data)
          Triple("write", safeCount.toLong(), "fd=$fd, len=$safeCount")
        } else {
          Triple("write", -9L, "fd=$fd (EBADF)")
        }
      }
    }
  }

  private fun sysIoctl(fd: Int, request: Long, argPtr: Long): Triple<String, Long, String> {
    if (fbFd != null && fd == fbFd) {
      // FBIOGET_VSCREENINFO (0x4600): write xres, yres, bits_per_pixel
      if (request == 0x4600L) {
        memory.writeIntLE(argPtr + 0, framebuffer.width)
        memory.writeIntLE(argPtr + 4, framebuffer.height)
        memory.writeIntLE(argPtr + 24, 32)
        return Triple("ioctl", 0L, "fd=$fd, FBIOGET_VSCREENINFO(${framebuffer.width}x${framebuffer.height})")
      }
      // Custom draw-rect fast ioctl (0x46F0): struct { int x, y, w, h, argb }
      if (request == 0x46F0L) {
        val rx = memory.readIntLE(argPtr + 0)
        val ry = memory.readIntLE(argPtr + 4)
        val rw = memory.readIntLE(argPtr + 8)
        val rh = memory.readIntLE(argPtr + 12)
        val argb = memory.readIntLE(argPtr + 16)
        for (py in ry until (ry + rh)) {
          for (px in rx until (rx + rw)) {
            framebuffer.setPixel(px, py, argb)
          }
        }
        hasFramebufferOutput = true
        return Triple("ioctl", 0L, "fd=$fd, FB_FILL_RECT($rx,$ry,${rw}x${rh})")
      }
    }
    return Triple("ioctl", -25L, "fd=$fd, req=0x${request.toString(16)}")
  }

  private fun sysRead(fd: Int, bufAddr: Long, count: Int): Triple<String, Long, String> {
    val safeCount = count.coerceIn(0, 65536)
    if (fd == 0) {
      val stdinBytes = stdinText.toByteArray(Charsets.UTF_8)
      val remaining = (stdinBytes.size - stdinOffset).coerceAtLeast(0)
      val toCopy = minOf(safeCount, remaining)
      if (toCopy > 0) {
        memory.writeBytes(bufAddr, stdinBytes.copyOfRange(stdinOffset, stdinOffset + toCopy))
        stdinOffset += toCopy
      }
      return Triple("read", toCopy.toLong(), "fd=0, count=$safeCount")
    }
    val entry = openFds[fd] ?: return Triple("read", -9L, "fd=$fd (EBADF)")
    val fileBytes = if (entry.first.exists()) entry.first.readBytes() else ByteArray(0)
    val off = entry.second
    val remaining = (fileBytes.size - off).coerceAtLeast(0)
    val toCopy = minOf(safeCount, remaining)
    if (toCopy > 0) {
      memory.writeBytes(bufAddr, fileBytes.copyOfRange(off, off + toCopy))
      openFds[fd] = entry.first to (off + toCopy)
    }
    return Triple("read", toCopy.toLong(), "fd=$fd, count=$safeCount")
  }

  private fun sysOpenAt(dirfd: Int, pathAddr: Long, flags: Int): Triple<String, Long, String> {
    val rawPath = memory.readCString(pathAddr)
    if (rawPath == "/dev/fb0") {
      val fd = nextFd++
      fbFd = fd
      framebuffer.seek(0)
      return Triple("openat", fd.toLong(), "path=\"/dev/fb0\"")
    }
    val cleanRel = rawPath.trimStart('/')
    val hostFile = File(rootFsDir, cleanRel)
    val isCreate = (flags and 0x40) != 0
    if (!hostFile.exists() && !isCreate) {
      return Triple("openat", -2L, "path=\"$rawPath\" (ENOENT)")
    }
    if (isCreate && !hostFile.exists()) {
      hostFile.parentFile?.mkdirs()
      hostFile.createNewFile()
    }
    val fd = nextFd++
    openFds[fd] = hostFile to 0
    return Triple("openat", fd.toLong(), "dirfd=$dirfd, path=\"$rawPath\"")
  }

  private fun sysClose(fd: Int): Triple<String, Long, String> {
    if (fbFd == fd) {
      fbFd = null
      return Triple("close", 0L, "fd=$fd (/dev/fb0)")
    }
    return if (openFds.remove(fd) != null) {
      Triple("close", 0L, "fd=$fd")
    } else {
      Triple("close", -9L, "fd=$fd (EBADF)")
    }
  }

  private fun sysUname(bufAddr: Long, machine: String): Triple<String, Long, String> {
    // struct utsname has 6 fields of 65 bytes each (sysname, nodename, release, version, machine, domainname)
    memory.writeCString(bufAddr + 0, "Linux", 65)
    memory.writeCString(bufAddr + 65, "linexec-android", 65)
    memory.writeCString(bufAddr + 130, "6.6.0-linexec-userspace", 65)
    memory.writeCString(bufAddr + 195, "#1 SMP PREEMPT Android-Bridge", 65)
    memory.writeCString(bufAddr + 260, machine, 65)
    memory.writeCString(bufAddr + 325, "localdomain", 65)
    return Triple("uname", 0L, "buf=0x${bufAddr.toString(16)}")
  }

  private fun sysGetcwd(bufAddr: Long, size: Int): Triple<String, Long, String> {
    val bytes = (virtualCwd + "\u0000").toByteArray(Charsets.UTF_8)
    if (size < bytes.size) {
      return Triple("getcwd", -34L, "ERANGE")
    }
    memory.writeBytes(bufAddr, bytes)
    return Triple("getcwd", bufAddr, "\"$virtualCwd\"")
  }

  private fun sysMmap(addrHint: Long, length: Long, prot: Long, flags: Long): Triple<String, Long, String> {
    val mapped =
      if (addrHint != 0L && (flags and 0x10L) != 0L) {
        addrHint
      } else {
        memory.allocAnonymous(length)
      }
    return Triple("mmap", mapped, "len=$length, prot=0x${prot.toString(16)}")
  }

  private fun sysMunmap(addr: Long, length: Long): Triple<String, Long, String> {
    memory.unmapRange(addr, length)
    return Triple("munmap", 0L, "addr=0x${addr.toString(16)}, len=$length")
  }

  private fun sysFstat(fd: Int, statBufAddr: Long): Triple<String, Long, String> {
    if (fd in 0..2) {
      memory.writeIntLE(statBufAddr + 24, 0x2190) // S_IFCHR
      return Triple("fstat", 0L, "fd=$fd (tty)")
    }
    val entry = openFds[fd] ?: return Triple("fstat", -9L, "fd=$fd (EBADF)")
    val sz = if (entry.first.exists()) entry.first.length() else 0L
    memory.writeIntLE(statBufAddr + 24, 0x81ED) // S_IFREG | 0755
    memory.writeLongLE(statBufAddr + 48, sz)
    return Triple("fstat", 0L, "fd=$fd, size=$sz")
  }

  private fun sysNewfstatat(dirfd: Int, pathAddr: Long, statBufAddr: Long): Triple<String, Long, String> {
    val rawPath = memory.readCString(pathAddr)
    val hostFile = File(rootFsDir, rawPath.trimStart('/'))
    if (!hostFile.exists()) {
      return Triple("newfstatat", -2L, "path=\"$rawPath\" (ENOENT)")
    }
    val mode = if (hostFile.isDirectory) 0x41ED else 0x81ED
    memory.writeIntLE(statBufAddr + 24, mode)
    memory.writeLongLE(statBufAddr + 48, hostFile.length())
    return Triple("newfstatat", 0L, "dirfd=$dirfd, path=\"$rawPath\"")
  }

  private fun sysBrk(addr: Long): Triple<String, Long, String> {
    val updated = memory.setProgramBreak(addr)
    return Triple("brk", updated, "addr=0x${addr.toString(16)}")
  }

  private fun sysClockGettime(clkId: Int, tpAddr: Long): Triple<String, Long, String> {
    val nowMs = System.currentTimeMillis()
    val sec = nowMs / 1000L
    val nsec = (nowMs % 1000L) * 1_000_000L
    memory.writeLongLE(tpAddr, sec)
    memory.writeLongLE(tpAddr + 8, nsec)
    return Triple("clock_gettime", 0L, "clk=$clkId")
  }

  private fun sysExit(code: Int, name: String): Triple<String, Long, String> {
    exited = true
    exitCode = code
    return Triple(name, code.toLong(), "status=$code")
  }
}
