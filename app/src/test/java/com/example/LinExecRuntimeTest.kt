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
}
