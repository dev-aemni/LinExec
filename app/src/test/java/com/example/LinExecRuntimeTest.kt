package com.example

import com.example.runtime.binary.BinaryInspector
import com.example.runtime.binary.BinaryKind
import com.example.runtime.binary.CpuArchitecture
import com.example.runtime.vm.SampleElfBuilder
import com.example.runtime.vm.UserspaceElfVm
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinExecRuntimeTest {

  @Test
  fun executesHelloX86_64ElfBinaryInUserspaceVm() {
    val rootFs = Files.createTempDirectory("linexec_test_1").toFile()
    val elf = SampleElfBuilder.buildHelloX86_64()
    val inspection = BinaryInspector.inspect("hello_x86_64.elf", elf)

    assertEquals(BinaryKind.ELF64, inspection.kind)
    assertEquals(CpuArchitecture.X86_64, inspection.architecture)
    assertTrue(inspection.isRunnableDirectlyInVm)

    val result = UserspaceElfVm().execute(elf, rootFs)
    assertFalse(result.terminatedByFault)
    assertEquals(0, result.exitCode)
    assertTrue(result.stdout.contains("Hello from Linux x86-64 ELF64 binary"))
    assertEquals(listOf("write", "getpid", "exit"), result.syscallTrace.map { it.name })
  }

  @Test
  fun executesFibonacciX86_64ElfBinaryCorrectly() {
    val rootFs = Files.createTempDirectory("linexec_test_2").toFile()
    val elf = SampleElfBuilder.buildFibonacciX86_64()
    val result = UserspaceElfVm().execute(elf, rootFs)

    assertFalse(result.terminatedByFault)
    assertEquals(0, result.exitCode)
    val lines = result.stdout.lines().filter { it.isNotBlank() }
    assertTrue(lines.contains("0"))
    assertTrue(lines.contains("1"))
    assertTrue(lines.contains("5"))
    assertTrue(lines.contains("55"))
  }

  @Test
  fun executesSysInfoArm64ElfBinaryAndUnameSyscall() {
    val rootFs = Files.createTempDirectory("linexec_test_3").toFile()
    val elf = SampleElfBuilder.buildSysInfoArm64()
    val inspection = BinaryInspector.inspect("sysinfo_arm64.elf", elf)

    assertEquals(BinaryKind.ELF64, inspection.kind)
    assertEquals(CpuArchitecture.AARCH64, inspection.architecture)

    val result = UserspaceElfVm().execute(elf, rootFs)
    assertFalse(result.terminatedByFault)
    assertEquals(0, result.exitCode)
    assertTrue(result.stdout.contains("Kernel: Linux"))
    assertTrue(result.stdout.contains("Release: 6.6.0-linexec-userspace"))
    assertTrue(result.syscallTrace.any { it.name == "uname" })
  }

  @Test
  fun executesHeapProbeArm64ElfBinaryWithBrkAllocation() {
    val rootFs = Files.createTempDirectory("linexec_test_4").toFile()
    val elf = SampleElfBuilder.buildHeapProbeArm64()
    val result = UserspaceElfVm().execute(elf, rootFs)

    assertFalse("VM faulted: ${result.stderr}", result.terminatedByFault)
    assertEquals(0, result.exitCode)
    assertTrue(result.stdout.contains("HEAP_OK"))
    assertTrue(result.stdout.endsWith("OK\n"))
    assertEquals(2, result.syscallTrace.count { it.name == "brk" })
  }

  @Test
  fun parsesPe32PlusWindowsExecutableForWineBridge() {
    // Construct minimal valid PE32+ (Win64 AMD64 Console) binary header
    val bytes = ByteArray(512)
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    bytes[0] = 'M'.code.toByte()
    bytes[1] = 'Z'.code.toByte()
    buf.putInt(0x3C, 0x80) // e_lfanew
    bytes[0x80] = 'P'.code.toByte()
    bytes[0x81] = 'E'.code.toByte()
    buf.putShort(0x84, 0x8664.toShort()) // AMD64
    buf.putShort(0x86, 0) // 0 sections
    buf.putShort(0x94, 0xF0.toShort()) // optional header size
    val optBase = 0x98
    buf.putShort(optBase, 0x020B.toShort()) // PE32+
    buf.putInt(optBase + 16, 0x1000) // entry RVA
    buf.putShort(optBase + 68, 3.toShort()) // CUI console subsystem

    val info = BinaryInspector.inspect("notepad_cli.exe", bytes)
    assertEquals(BinaryKind.PE32_PLUS, info.kind)
    assertEquals(CpuArchitecture.X86_64, info.architecture)
    assertEquals("Windows CUI (Console)", info.peSubsystem)
    assertEquals("Wine Bridge (Modular)", info.recommendedBackend)
  }

  @Test
  fun executesGraphicalX11CanvasX86_64ElfIntoFramebuffer() {
    val rootFs = Files.createTempDirectory("linexec_test_fb_x86").toFile()
    val elf = SampleElfBuilder.buildX11CanvasX86_64()
    val result = UserspaceElfVm().execute(elf, rootFs)

    assertFalse("VM faulted: ${result.stderr}", result.terminatedByFault)
    assertEquals(0, result.exitCode)
    assertTrue(result.wroteToFramebuffer)
    assertTrue(result.syscallTrace.any { it.name == "openat" && it.argsSummary.contains("/dev/fb0") })
    assertTrue(result.syscallTrace.any { it.name == "ioctl" && it.argsSummary.contains("FB_FILL_RECT") })
  }

  @Test
  fun executesGraphicalX11MeterArm64ElfIntoFramebuffer() {
    val rootFs = Files.createTempDirectory("linexec_test_fb_arm").toFile()
    val elf = SampleElfBuilder.buildX11MeterArm64()
    val result = UserspaceElfVm().execute(elf, rootFs)

    assertFalse("VM faulted: ${result.stderr}", result.terminatedByFault)
    assertEquals(0, result.exitCode)
    assertTrue(result.wroteToFramebuffer)
    assertTrue(result.syscallTrace.any { it.name == "openat" && it.argsSummary.contains("/dev/fb0") })
    assertTrue(result.syscallTrace.any { it.name == "ioctl" && it.argsSummary.contains("FB_FILL_RECT") })
  }

  @Test
  fun linksAndExecutesDynamicElf64WithSharedLibraryInExecFolder() {
    val rootFs = Files.createTempDirectory("linexec_test_dyn_ok").toFile()
    val appDir = java.io.File(rootFs, "home/user/apps/my_app").apply { mkdirs() }
    val libBytes = buildHelperSharedLibX86_64()
    val appBytes = buildDynamicCallerX86_64()
    java.io.File(appDir, "libhelper.so").writeBytes(libBytes)

    val result =
      UserspaceElfVm().execute(
        elfBytes = appBytes,
        rootFsDir = rootFs,
        execDir = appDir,
        executableName = "dyn_caller",
      )

    assertFalse("VM faulted: ${result.stderr}", result.terminatedByFault)
    assertEquals(0, result.exitCode)
    assertEquals(listOf("libhelper.so"), result.loadedLibraries)
    assertTrue("Expected SO_LINK_OK stdout, got: ${result.stdout}", result.stdout.contains("SO_LINK_OK"))
  }

  @Test
  fun reportsExactMissingSharedLibraryWhenFolderLacksDependency() {
    val rootFs = Files.createTempDirectory("linexec_test_dyn_missing").toFile()
    val appDir = java.io.File(rootFs, "home/user/apps/incomplete").apply { mkdirs() }
    val appBytes = buildDynamicCallerX86_64()

    val result =
      UserspaceElfVm().execute(
        elfBytes = appBytes,
        rootFsDir = rootFs,
        execDir = appDir,
        executableName = "dyn_caller",
      )

    assertTrue(result.terminatedByFault)
    assertEquals(127, result.exitCode)
    assertTrue(result.stderr.contains("libhelper.so"))
    assertTrue(result.stderr.contains("Import Folder"))
  }

  private fun buildHelperSharedLibX86_64(): ByteArray {
    val total = 0x400
    val bytes = ByteArray(total)
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    // ELF64 ET_DYN (e_type=3, e_machine=62)
    bytes[0] = 0x7F
    bytes[1] = 'E'.code.toByte()
    bytes[2] = 'L'.code.toByte()
    bytes[3] = 'F'.code.toByte()
    bytes[4] = 2 // ELF64
    bytes[5] = 1 // LE
    bytes[6] = 1
    buf.putShort(16, 3.toShort()) // ET_DYN
    buf.putShort(18, 62.toShort()) // EM_X86_64
    buf.putInt(20, 1)
    buf.putLong(24, 0x100L)
    buf.putLong(32, 64L) // e_phoff
    buf.putShort(52, 64.toShort())
    buf.putShort(54, 56.toShort())
    buf.putShort(56, 2.toShort()) // 2 phdrs

    // Phdr 0: PT_LOAD
    buf.putInt(64, 1)
    buf.putInt(68, 7) // RWX
    buf.putLong(72, 0L)
    buf.putLong(80, 0L)
    buf.putLong(88, 0L)
    buf.putLong(96, total.toLong())
    buf.putLong(104, total.toLong())
    buf.putLong(112, 0x1000L)

    // Phdr 1: PT_DYNAMIC at 0x200
    buf.putInt(120, 2)
    buf.putInt(124, 6)
    buf.putLong(128, 0x200L)
    buf.putLong(136, 0x200L)
    buf.putLong(144, 0x200L)
    buf.putLong(152, 0x40L)
    buf.putLong(160, 0x40L)
    buf.putLong(168, 8L)

    // Code at 0x100: helper_greet() -> sys_write(1, "SO_LINK_OK\n", 11); ret
    val code =
      byteArrayOf(
        0xB8.toByte(), 0x01, 0x00, 0x00, 0x00, // mov eax, 1
        0xBF.toByte(), 0x01, 0x00, 0x00, 0x00, // mov edi, 1
        0x48, 0x8D.toByte(), 0x35, 0x2F, 0x00, 0x00, 0x00, // lea rsi, [rip + 0x2f] -> 0x140
        0xBA.toByte(), 0x0B, 0x00, 0x00, 0x00, // mov edx, 11
        0x0F, 0x05, // syscall
        0xC3.toByte(), // ret
      )
    System.arraycopy(code, 0, bytes, 0x100, code.size)
    val msg = "SO_LINK_OK\n\u0000".toByteArray(Charsets.UTF_8)
    System.arraycopy(msg, 0, bytes, 0x140, msg.size)

    // .dynamic at 0x200
    buf.putLong(0x200, 5L); buf.putLong(0x208, 0x280L) // DT_STRTAB
    buf.putLong(0x210, 10L); buf.putLong(0x218, 0x20L) // DT_STRSZ
    buf.putLong(0x220, 6L); buf.putLong(0x228, 0x2A0L) // DT_SYMTAB
    buf.putLong(0x230, 0L); buf.putLong(0x238, 0L) // DT_NULL

    // .dynstr at 0x280
    val dynstr = "\u0000helper_greet\u0000".toByteArray(Charsets.UTF_8)
    System.arraycopy(dynstr, 0, bytes, 0x280, dynstr.size)

    // .dynsym[1] at 0x2A0 + 24
    val sym1 = 0x2A0 + 24
    buf.putInt(sym1, 1) // st_name = "helper_greet"
    bytes[sym1 + 4] = 0x12 // STB_GLOBAL | STT_FUNC
    buf.putShort(sym1 + 6, 1.toShort()) // st_shndx
    buf.putLong(sym1 + 8, 0x100L) // st_value
    buf.putLong(sym1 + 16, 32L)
    return bytes
  }

  private fun buildDynamicCallerX86_64(): ByteArray {
    val total = 0x500
    val bytes = ByteArray(total)
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    bytes[0] = 0x7F
    bytes[1] = 'E'.code.toByte()
    bytes[2] = 'L'.code.toByte()
    bytes[3] = 'F'.code.toByte()
    bytes[4] = 2
    bytes[5] = 1
    bytes[6] = 1
    buf.putShort(16, 3.toShort()) // ET_DYN (PIE)
    buf.putShort(18, 62.toShort()) // EM_X86_64
    buf.putInt(20, 1)
    buf.putLong(24, 0x100L)
    buf.putLong(32, 64L)
    buf.putShort(52, 64.toShort())
    buf.putShort(54, 56.toShort())
    buf.putShort(56, 3.toShort()) // PT_LOAD, PT_INTERP, PT_DYNAMIC

    // Phdr 0: PT_LOAD
    buf.putInt(64, 1); buf.putInt(68, 7)
    buf.putLong(72, 0L); buf.putLong(80, 0L); buf.putLong(88, 0L)
    buf.putLong(96, total.toLong()); buf.putLong(104, total.toLong()); buf.putLong(112, 0x1000L)

    // Phdr 1: PT_INTERP at 0x180
    buf.putInt(120, 3); buf.putInt(124, 4)
    buf.putLong(128, 0x180L); buf.putLong(136, 0x180L); buf.putLong(144, 0x180L)
    buf.putLong(152, 28L); buf.putLong(160, 28L); buf.putLong(168, 1L)

    // Phdr 2: PT_DYNAMIC at 0x200
    buf.putInt(176, 2); buf.putInt(180, 6)
    buf.putLong(184, 0x200L); buf.putLong(192, 0x200L); buf.putLong(200, 0x200L)
    buf.putLong(208, 0x70L); buf.putLong(216, 0x70L); buf.putLong(224, 8L)

    // Code at 0x100: call plt(0x120); mov eax,60; mov edi,0; syscall
    val code =
      byteArrayOf(
        0xE8.toByte(), 0x1B, 0x00, 0x00, 0x00, // call 0x120
        0xB8.toByte(), 0x3C, 0x00, 0x00, 0x00, // mov eax, 60
        0xBF.toByte(), 0x00, 0x00, 0x00, 0x00, // mov edi, 0
        0x0F, 0x05, // syscall
      )
    System.arraycopy(code, 0, bytes, 0x100, code.size)

    // PLT stub at 0x120: jmp qword ptr [rip + 0x1DA] -> GOT at 0x300
    val plt = byteArrayOf(0xFF.toByte(), 0x25, 0xDA.toByte(), 0x01, 0x00, 0x00)
    System.arraycopy(plt, 0, bytes, 0x120, plt.size)

    val interp = "/lib64/ld-linux-x86-64.so.2\u0000".toByteArray(Charsets.UTF_8)
    System.arraycopy(interp, 0, bytes, 0x180, interp.size)

    // .dynamic at 0x200
    buf.putLong(0x200, 1L); buf.putLong(0x208, 1L) // DT_NEEDED -> "libhelper.so"
    buf.putLong(0x210, 5L); buf.putLong(0x218, 0x280L) // DT_STRTAB
    buf.putLong(0x220, 10L); buf.putLong(0x228, 0x30L) // DT_STRSZ
    buf.putLong(0x230, 6L); buf.putLong(0x238, 0x2B0L) // DT_SYMTAB
    buf.putLong(0x240, 23L); buf.putLong(0x248, 0x2E0L) // DT_JMPREL
    buf.putLong(0x250, 2L); buf.putLong(0x258, 24L) // DT_PLTRELSZ
    buf.putLong(0x260, 0L); buf.putLong(0x268, 0L) // DT_NULL

    // .dynstr at 0x280
    val dynstr = "\u0000libhelper.so\u0000helper_greet\u0000".toByteArray(Charsets.UTF_8)
    System.arraycopy(dynstr, 0, bytes, 0x280, dynstr.size)

    // .dynsym[1] at 0x2B0 + 24 (UNDEF "helper_greet" at +14)
    val sym1 = 0x2B0 + 24
    buf.putInt(sym1, 14)
    bytes[sym1 + 4] = 0x12

    // .rela.plt[0] at 0x2E0 -> GOT 0x300, sym=1, type=7 (R_X86_64_JUMP_SLOT)
    buf.putLong(0x2E0, 0x300L)
    buf.putLong(0x2E8, (1L shl 32) or 7L)
    buf.putLong(0x2F0, 0L)
    return bytes
  }
}
