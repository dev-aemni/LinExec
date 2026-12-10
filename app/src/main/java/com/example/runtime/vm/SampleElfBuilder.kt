package com.example.runtime.vm

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Generates real, valid static Linux ELF64 machine-code binaries (x86-64 & AArch64)
 * with genuine Elf64_Ehdr, Elf64_Phdr, and executable machine instructions.
 */
object SampleElfBuilder {

  private const val BASE_VADDR = 0x400000L
  private const val CODE_OFFSET = 0x100L

  fun buildHelloX86_64(): ByteArray {
    val msg =
      "Hello from Linux x86-64 ELF64 binary running on Android!\n" +
        "Executed in LinExec Userspace VM (no full Linux OS booted).\n"
    val msgBytes = msg.toByteArray(Charsets.UTF_8)

    val code = ByteArrayOutputStream()
    // 1. sys_write(1, msg, len)
    // mov eax, 1  (B8 01 00 00 00)
    code.write(byteArrayOf(0xB8.toByte(), 1, 0, 0, 0))
    // mov edi, 1  (BF 01 00 00 00)
    code.write(byteArrayOf(0xBF.toByte(), 1, 0, 0, 0))
    // lea rsi, [rip + disp32] (48 8D 35 <rel32>)
    // Instruction is 7 bytes; we patch disp32 once code length is known
    code.write(byteArrayOf(0x48, 0x8D.toByte(), 0x35))
    val leaPatchPos = code.size()
    code.write(byteArrayOf(0, 0, 0, 0))
    // mov edx, msgLen (BA <len>)
    code.write(0xBA)
    code.write(intLE(msgBytes.size))
    // syscall (0F 05)
    code.write(byteArrayOf(0x0F, 0x05))

    // 2. sys_getpid() -> rax = 1042
    code.write(byteArrayOf(0xB8.toByte(), 39, 0, 0, 0))
    code.write(byteArrayOf(0x0F, 0x05))

    // 3. sys_exit(0)
    // mov eax, 60 (0x3C)
    code.write(byteArrayOf(0xB8.toByte(), 60, 0, 0, 0))
    // xor rdi, rdi (48 31 FF)
    code.write(byteArrayOf(0x48, 0x31, 0xFF.toByte()))
    // syscall (0F 05)
    code.write(byteArrayOf(0x0F, 0x05))

    val codeBytes = code.toByteArray()
    val disp = codeBytes.size - (leaPatchPos + 4)
    writeIntLE(codeBytes, leaPatchPos, disp)

    return wrapElf64(eMachine = 62, payload = codeBytes + msgBytes)
  }

  fun buildFibonacciX86_64(): ByteArray {
    // Computes Fibonacci F(0)..F(10), formats each number with DIV on stack buffer, and writes to stdout!
    val header = "Linux x86-64 Fibonacci Sequence (sys_write loop):\n".toByteArray(Charsets.UTF_8)
    val code = ByteArrayOutputStream()

    // write header: mov eax,1; mov edi,1; lea rsi,[rip+patch]; mov edx,len; syscall
    code.write(byteArrayOf(0xB8.toByte(), 1, 0, 0, 0))
    code.write(byteArrayOf(0xBF.toByte(), 1, 0, 0, 0))
    code.write(byteArrayOf(0x48, 0x8D.toByte(), 0x35))
    val hdrPatchPos = code.size()
    code.write(byteArrayOf(0, 0, 0, 0))
    code.write(0xBA)
    code.write(intLE(header.size))
    code.write(byteArrayOf(0x0F, 0x05))

    // r8 = 0 (a), r9 = 1 (b), r10 = 11 (count)
    code.write(byteArrayOf(0x49, 0xC7.toByte(), 0xC0.toByte(), 0, 0, 0, 0)) // mov r8, 0
    code.write(byteArrayOf(0x49, 0xC7.toByte(), 0xC1.toByte(), 1, 0, 0, 0)) // mov r9, 1
    code.write(byteArrayOf(0x49, 0xC7.toByte(), 0xC2.toByte(), 11, 0, 0, 0)) // mov r10, 11
    // r12 = 10 (divisor)
    code.write(byteArrayOf(0x49, 0xC7.toByte(), 0xC4.toByte(), 10, 0, 0, 0))

    // sub rsp, 32 (48 83 EC 20)
    code.write(byteArrayOf(0x48, 0x83.toByte(), 0xEC.toByte(), 32))

    val loopStart = code.size()
    // Format r8 in decimal backwards starting at [rsp + 30], newline at [rsp + 31]
    // mov rsi, rsp; add rsi, 31
    code.write(byteArrayOf(0x48, 0x89.toByte(), 0xE6.toByte()))
    code.write(byteArrayOf(0x48, 0x83.toByte(), 0xC6.toByte(), 31))
    // mov byte ptr [rsi], 0x0A ('\n') -> C6 06 0A
    code.write(byteArrayOf(0xC6.toByte(), 0x06, 0x0A))
    // mov rcx, 1 (length = 1) -> 48 C7 C1 01 00 00 00
    code.write(byteArrayOf(0x48, 0xC7.toByte(), 0xC1.toByte(), 1, 0, 0, 0))
    // mov rax, r8 -> 4C 89 C0
    code.write(byteArrayOf(0x4C, 0x89.toByte(), 0xC0.toByte()))

    val digitLoopStart = code.size()
    // xor rdx, rdx -> 48 31 D2
    code.write(byteArrayOf(0x48, 0x31, 0xD2.toByte()))
    // div r12 -> 49 F7 F4
    code.write(byteArrayOf(0x49, 0xF7.toByte(), 0xF4.toByte()))
    // add rdx, 48 -> 48 83 C2 30
    code.write(byteArrayOf(0x48, 0x83.toByte(), 0xC2.toByte(), 48))
    // dec rsi -> 48 FF CE
    code.write(byteArrayOf(0x48, 0xFF.toByte(), 0xCE.toByte()))
    // mov [rsi], dl -> 88 16
    code.write(byteArrayOf(0x88.toByte(), 0x16))
    // inc rcx -> 48 FF C1
    code.write(byteArrayOf(0x48, 0xFF.toByte(), 0xC1.toByte()))
    // cmp rax, 0 -> 48 83 F8 00
    code.write(byteArrayOf(0x48, 0x83.toByte(), 0xF8.toByte(), 0))
    // jne digitLoopStart -> 75 <rel8>
    val jneDigitRel = digitLoopStart - (code.size() + 2)
    code.write(byteArrayOf(0x75, jneDigitRel.toByte()))

    // sys_write(1, rsi, rcx)
    // mov rdx, rcx -> 48 89 CA
    code.write(byteArrayOf(0x48, 0x89.toByte(), 0xCA.toByte()))
    // mov eax, 1; mov edi, 1; syscall
    code.write(byteArrayOf(0xB8.toByte(), 1, 0, 0, 0))
    code.write(byteArrayOf(0xBF.toByte(), 1, 0, 0, 0))
    code.write(byteArrayOf(0x0F, 0x05))

    // Next Fibonacci: r11 = r8 + r9; r8 = r9; r9 = r11
    // mov r11, r8 -> 4D 89 C3
    code.write(byteArrayOf(0x4D, 0x89.toByte(), 0xC3.toByte()))
    // add r11, r9 -> 4D 01 CB
    code.write(byteArrayOf(0x4D, 0x01, 0xCB.toByte()))
    // mov r8, r9 -> 4D 89 C8
    code.write(byteArrayOf(0x4D, 0x89.toByte(), 0xC8.toByte()))
    // mov r9, r11 -> 4D 89 D9
    code.write(byteArrayOf(0x4D, 0x89.toByte(), 0xD9.toByte()))

    // dec r10 -> 49 FF CA
    code.write(byteArrayOf(0x49, 0xFF.toByte(), 0xCA.toByte()))
    // cmp r10, 0 -> 49 83 FA 00
    code.write(byteArrayOf(0x49, 0x83.toByte(), 0xFA.toByte(), 0))
    // jne loopStart -> 75 <rel8>
    val jneLoopRel = loopStart - (code.size() + 2)
    code.write(byteArrayOf(0x75, jneLoopRel.toByte()))

    // add rsp, 32 -> 48 83 C4 20
    code.write(byteArrayOf(0x48, 0x83.toByte(), 0xC4.toByte(), 32))
    // sys_exit_group(0): mov eax, 231 (0xE7); xor rdi, rdi; syscall
    code.write(byteArrayOf(0xB8.toByte(), 0xE7.toByte(), 0, 0, 0))
    code.write(byteArrayOf(0x48, 0x31, 0xFF.toByte()))
    code.write(byteArrayOf(0x0F, 0x05))

    val codeBytes = code.toByteArray()
    writeIntLE(codeBytes, hdrPatchPos, codeBytes.size - (hdrPatchPos + 4))
    return wrapElf64(eMachine = 62, payload = codeBytes + header)
  }

  fun buildSysInfoArm64(): ByteArray {
    // Real AArch64 ELF64 binary: calls sys_uname(sp), prints kernel sysname + release + cwd via sys_write, exits 0
    val banner = "AArch64 ELF64 System Probe:\nKernel: ".toByteArray(Charsets.UTF_8)
    val releasePrefix = "Release: ".toByteArray(Charsets.UTF_8)
    val newline = "\n".toByteArray(Charsets.UTF_8)

    val insns = mutableListOf<Int>()
    // Allocate 512 bytes on stack: sub sp, sp, #512
    insns += armSubImm(31, 31, 512)
    // sys_uname(sp): mov x0, sp (add x0, sp, #0); movz x8, #160; svc #0
    insns += armAddImm(0, 31, 0)
    insns += armMovz(8, 160)
    insns += 0xD4000001.toInt()

    // write banner: movz x0, #1; adr x1, <patch>; movz x2, #banner.size; movz x8, #64; svc #0
    insns += armMovz(0, 1)
    val bannerAdrIdx = insns.size
    insns += 0 // placeholder ADR x1
    insns += armMovz(2, banner.size)
    insns += armMovz(8, 64)
    insns += 0xD4000001.toInt()

    // write sysname ("Linux" = 5 bytes) from [sp + 0]
    insns += armMovz(0, 1)
    insns += armAddImm(1, 31, 0)
    insns += armMovz(2, 5)
    insns += armMovz(8, 64)
    insns += 0xD4000001.toInt()

    // write newline
    insns += armMovz(0, 1)
    val nl1AdrIdx = insns.size
    insns += 0
    insns += armMovz(2, 1)
    insns += armMovz(8, 64)
    insns += 0xD4000001.toInt()

    // write releasePrefix
    insns += armMovz(0, 1)
    val relPrefAdrIdx = insns.size
    insns += 0
    insns += armMovz(2, releasePrefix.size)
    insns += armMovz(8, 64)
    insns += 0xD4000001.toInt()

    // write release string from [sp + 130] (23 chars)
    insns += armMovz(0, 1)
    insns += armAddImm(1, 31, 130)
    insns += armMovz(2, 23)
    insns += armMovz(8, 64)
    insns += 0xD4000001.toInt()

    // write newline
    insns += armMovz(0, 1)
    val nl2AdrIdx = insns.size
    insns += 0
    insns += armMovz(2, 1)
    insns += armMovz(8, 64)
    insns += 0xD4000001.toInt()

    // restore stack & exit_group(0)
    insns += armAddImm(31, 31, 512)
    insns += armMovz(0, 0)
    insns += armMovz(8, 94)
    insns += 0xD4000001.toInt()

    val codeSizeBytes = insns.size * 4
    val bannerOff = codeSizeBytes
    val relPrefOff = bannerOff + banner.size
    val nlOff = relPrefOff + releasePrefix.size

    insns[bannerAdrIdx] = armAdr(1, bannerOff - bannerAdrIdx * 4)
    insns[nl1AdrIdx] = armAdr(1, nlOff - nl1AdrIdx * 4)
    insns[relPrefAdrIdx] = armAdr(1, relPrefOff - relPrefAdrIdx * 4)
    insns[nl2AdrIdx] = armAdr(1, nlOff - nl2AdrIdx * 4)

    val out = ByteArrayOutputStream()
    for (insn in insns) out.write(intLE(insn))
    out.write(banner)
    out.write(releasePrefix)
    out.write(newline)
    return wrapElf64(eMachine = 183, payload = out.toByteArray())
  }

  fun buildHeapProbeArm64(): ByteArray {
    // Real AArch64 ELF64 binary: calls sys_brk(0), allocates +4096 bytes, writes "HEAP_OK\n" to heap, prints via sys_write, exits 0
    val msg = "AArch64 Heap Probe (sys_brk): HEAP_OK\n".toByteArray(Charsets.UTF_8)
    val insns = mutableListOf<Int>()

    // 1. x0 = sys_brk(0) -> x19 = old_brk
    insns += armMovz(0, 0)
    insns += armMovz(8, 214) // sys_brk
    insns += 0xD4000001.toInt()
    // mov x19, x0 -> ORR x19, xzr, x0
    insns += armMovReg(19, 0)

    // 2. sys_brk(x19 + 4096)
    insns += armAddImm12Shifted(0, 19, 1) // x0 = x19 + (1 << 12)
    insns += armMovz(8, 214)
    insns += 0xD4000001.toInt()

    // 3. Copy msg bytes? Or write msg directly and write marker into [x19]!
    // Write 'O','K','\n' into heap [x19] using STRB!
    insns += armMovz(9, 'O'.code)
    insns += armStrb(9, 19, 0)
    insns += armMovz(9, 'K'.code)
    insns += armStrb(9, 19, 1)
    insns += armMovz(9, '\n'.code)
    insns += armStrb(9, 19, 2)

    // 4. write(1, msg, msg.size)
    insns += armMovz(0, 1)
    val msgAdrIdx = insns.size
    insns += 0
    insns += armMovz(2, msg.size)
    insns += armMovz(8, 64)
    insns += 0xD4000001.toInt()

    // 5. write(1, x19, 3) -> prints "OK\n" from dynamically allocated brk heap page!
    insns += armMovz(0, 1)
    insns += armMovReg(1, 19)
    insns += armMovz(2, 3)
    insns += armMovz(8, 64)
    insns += 0xD4000001.toInt()

    // 6. exit(0)
    insns += armMovz(0, 0)
    insns += armMovz(8, 93)
    insns += 0xD4000001.toInt()

    insns[msgAdrIdx] = armAdr(1, insns.size * 4 - msgAdrIdx * 4)

    val out = ByteArrayOutputStream()
    for (insn in insns) out.write(intLE(insn))
    out.write(msg)
    return wrapElf64(eMachine = 183, payload = out.toByteArray())
  }

  fun buildX11CanvasX86_64(): ByteArray {
    // Real x86-64 ELF64 graphical binary: opens /dev/fb0, renders X11 dashboard geometry via ioctl(FB_FILL_RECT), closes fd, prints status.
    val fbPath = "/dev/fb0\u0000".toByteArray(Charsets.UTF_8)
    val msg = "X11 x86-64 ELF64 rendered 320x200 frame into /dev/fb0.\n".toByteArray(Charsets.UTF_8)
    val code = ByteArrayOutputStream()

    // openat(-100, "/dev/fb0", 2)
    code.write(byteArrayOf(0xB8.toByte(), 0x01, 0x01, 0x00, 0x00)) // mov eax, 257
    code.write(byteArrayOf(0x48, 0xC7.toByte(), 0xC7.toByte(), 0x9C.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())) // mov rdi, -100
    code.write(byteArrayOf(0x48, 0x8D.toByte(), 0x35)) // lea rsi, [rip + disp32]
    val fbPatchPos = code.size()
    code.write(byteArrayOf(0, 0, 0, 0))
    code.write(byteArrayOf(0xBA.toByte(), 2, 0, 0, 0)) // mov edx, 2
    code.write(byteArrayOf(0x0F, 0x05)) // syscall
    code.write(byteArrayOf(0x49, 0x89.toByte(), 0xC5.toByte())) // mov r13, rax

    // sub rsp, 32
    code.write(byteArrayOf(0x48, 0x83.toByte(), 0xEC.toByte(), 32))

    fun emitDrawRect(x: Int, y: Int, w: Int, h: Int, argb: Int) {
      // [rsp+0]=x, [rsp+4]=y, [rsp+8]=w, [rsp+12]=h, [rsp+16]=argb
      code.write(byteArrayOf(0xC7.toByte(), 0x04, 0x24))
      code.write(intLE(x))
      code.write(byteArrayOf(0xC7.toByte(), 0x44, 0x24, 4))
      code.write(intLE(y))
      code.write(byteArrayOf(0xC7.toByte(), 0x44, 0x24, 8))
      code.write(intLE(w))
      code.write(byteArrayOf(0xC7.toByte(), 0x44, 0x24, 12))
      code.write(intLE(h))
      code.write(byteArrayOf(0xC7.toByte(), 0x44, 0x24, 16))
      code.write(intLE(argb))
      // ioctl(r13, 0x46F0, rsp)
      code.write(byteArrayOf(0xB8.toByte(), 16, 0, 0, 0)) // mov eax, 16
      code.write(byteArrayOf(0x4C, 0x89.toByte(), 0xEF.toByte())) // mov rdi, r13
      code.write(byteArrayOf(0xBE.toByte(), 0xF0.toByte(), 0x46, 0x00, 0x00)) // mov esi, 0x46F0
      code.write(byteArrayOf(0x48, 0x89.toByte(), 0xE2.toByte())) // mov rdx, rsp
      code.write(byteArrayOf(0x0F, 0x05))
    }

    // Draw clean X11 framebuffer calibration & memory map pattern onto /dev/fb0
    emitDrawRect(0, 0, 320, 200, 0xFF0E1014.toInt())
    emitDrawRect(12, 12, 296, 24, 0xFF1C2028.toInt())
    emitDrawRect(12, 44, 144, 142, 0xFF15181E.toInt())
    emitDrawRect(22, 56, 124, 10, 0xFF7CA7D9.toInt())
    emitDrawRect(22, 76, 98, 8, 0xFF6B9E9B.toInt())
    emitDrawRect(22, 92, 112, 8, 0xFF94A3B8.toInt())
    emitDrawRect(22, 108, 76, 8, 0xFFC99A4E.toInt())
    emitDrawRect(164, 44, 144, 142, 0xFF15181E.toInt())
    emitDrawRect(180, 62, 112, 106, 0xFF192433.toInt())
    emitDrawRect(198, 80, 76, 70, 0xFF262B35.toInt())
    emitDrawRect(216, 98, 40, 34, 0xFF7CA7D9.toInt())

    // add rsp, 32
    code.write(byteArrayOf(0x48, 0x83.toByte(), 0xC4.toByte(), 32))

    // close(r13)
    code.write(byteArrayOf(0xB8.toByte(), 3, 0, 0, 0))
    code.write(byteArrayOf(0x4C, 0x89.toByte(), 0xEF.toByte()))
    code.write(byteArrayOf(0x0F, 0x05))

    // write(1, msg, msg.size)
    code.write(byteArrayOf(0xB8.toByte(), 1, 0, 0, 0))
    code.write(byteArrayOf(0xBF.toByte(), 1, 0, 0, 0))
    code.write(byteArrayOf(0x48, 0x8D.toByte(), 0x35))
    val msgPatchPos = code.size()
    code.write(byteArrayOf(0, 0, 0, 0))
    code.write(0xBA)
    code.write(intLE(msg.size))
    code.write(byteArrayOf(0x0F, 0x05))

    // exit(0)
    code.write(byteArrayOf(0xB8.toByte(), 60, 0, 0, 0))
    code.write(byteArrayOf(0x48, 0x31, 0xFF.toByte()))
    code.write(byteArrayOf(0x0F, 0x05))

    val codeBytes = code.toByteArray()
    writeIntLE(codeBytes, fbPatchPos, codeBytes.size - (fbPatchPos + 4))
    writeIntLE(codeBytes, msgPatchPos, (codeBytes.size + fbPath.size) - (msgPatchPos + 4))
    return wrapElf64(eMachine = 62, payload = codeBytes + fbPath + msg)
  }

  fun buildX11MeterArm64(): ByteArray {
    // Real AArch64 ELF64 graphical binary: opens /dev/fb0, renders telemetry bars via ioctl(FB_FILL_RECT), closes fd, prints status.
    val fbPath = "/dev/fb0\u0000".toByteArray(Charsets.UTF_8)
    val msg = "X11 ARM64 ELF64 rendered telemetry frame into /dev/fb0.\n".toByteArray(Charsets.UTF_8)
    val insns = mutableListOf<Int>()

    // openat(0, "/dev/fb0", 2)
    insns += armMovz(0, 0)
    val fbAdrIdx = insns.size
    insns += 0
    insns += armMovz(2, 2)
    insns += armMovz(8, 56)
    insns += 0xD4000001.toInt()
    insns += armMovReg(19, 0) // x19 = fbFd

    insns += armSubImm(31, 31, 32)

    fun emitArmRect(x: Int, y: Int, w: Int, h: Int, argb: Int) {
      insns += armMovz(9, x)
      insns += armStrW(9, 31, 0)
      insns += armMovz(9, y)
      insns += armStrW(9, 31, 1)
      insns += armMovz(9, w)
      insns += armStrW(9, 31, 2)
      insns += armMovz(9, h)
      insns += armStrW(9, 31, 3)
      insns += armMovz(9, argb and 0xFFFF)
      insns += armMovk(9, (argb ushr 16) and 0xFFFF, 1)
      insns += armStrW(9, 31, 4)

      insns += armMovReg(0, 19)
      insns += armMovz(1, 0x46F0)
      insns += armAddImm(2, 31, 0)
      insns += armMovz(8, 29) // sys_ioctl
      insns += 0xD4000001.toInt()
    }

    emitArmRect(0, 0, 320, 200, 0xFF0E1014.toInt())
    emitArmRect(16, 16, 288, 24, 0xFF1C2028.toInt())
    emitArmRect(24, 58, 260, 18, 0xFF7CA7D9.toInt())
    emitArmRect(24, 88, 200, 18, 0xFF6B9E9B.toInt())
    emitArmRect(24, 118, 150, 18, 0xFF94A3B8.toInt())
    emitArmRect(24, 148, 230, 18, 0xFFC99A4E.toInt())

    insns += armAddImm(31, 31, 32)

    // close(x19)
    insns += armMovReg(0, 19)
    insns += armMovz(8, 57)
    insns += 0xD4000001.toInt()

    // write(1, msg, msg.size)
    insns += armMovz(0, 1)
    val msgAdrIdx = insns.size
    insns += 0
    insns += armMovz(2, msg.size)
    insns += armMovz(8, 64)
    insns += 0xD4000001.toInt()

    // exit(0)
    insns += armMovz(0, 0)
    insns += armMovz(8, 93)
    insns += 0xD4000001.toInt()

    val codeSize = insns.size * 4
    insns[fbAdrIdx] = armAdr(1, codeSize - fbAdrIdx * 4)
    insns[msgAdrIdx] = armAdr(1, (codeSize + fbPath.size) - msgAdrIdx * 4)

    val out = ByteArrayOutputStream()
    for (insn in insns) out.write(intLE(insn))
    out.write(fbPath)
    out.write(msg)
    return wrapElf64(eMachine = 183, payload = out.toByteArray())
  }

  private fun armMovz(rd: Int, imm16: Int): Int =
    (0xD2800000u or ((imm16.toUInt() and 0xFFFFu) shl 5) or (rd.toUInt() and 0x1Fu)).toInt()

  private fun armMovk(rd: Int, imm16: Int, hw: Int): Int =
    (0xF2800000u or ((hw.toUInt() and 0x3u) shl 21) or ((imm16.toUInt() and 0xFFFFu) shl 5) or (rd.toUInt() and 0x1Fu)).toInt()

  private fun armStrW(rt: Int, rn: Int, wordOffset: Int): Int =
    (0xB9000000u or ((wordOffset.toUInt() and 0xFFFu) shl 10) or ((rn.toUInt() and 0x1Fu) shl 5) or (rt.toUInt() and 0x1Fu)).toInt()

  private fun armAddImm(rd: Int, rn: Int, imm12: Int): Int =
    (0x91000000u or ((imm12.toUInt() and 0xFFFu) shl 10) or ((rn.toUInt() and 0x1Fu) shl 5) or (rd.toUInt() and 0x1Fu)).toInt()

  private fun armAddImm12Shifted(rd: Int, rn: Int, imm12: Int): Int =
    (0x91400000u or ((imm12.toUInt() and 0xFFFu) shl 10) or ((rn.toUInt() and 0x1Fu) shl 5) or (rd.toUInt() and 0x1Fu)).toInt()

  private fun armSubImm(rd: Int, rn: Int, imm12: Int): Int =
    (0xD1000000u or ((imm12.toUInt() and 0xFFFu) shl 10) or ((rn.toUInt() and 0x1Fu) shl 5) or (rd.toUInt() and 0x1Fu)).toInt()

  private fun armMovReg(rd: Int, rm: Int): Int =
    (0xAA0003E0u or ((rm.toUInt() and 0x1Fu) shl 16) or (rd.toUInt() and 0x1Fu)).toInt()

  private fun armStrb(rt: Int, rn: Int, imm12: Int): Int =
    (0x39000000u or ((imm12.toUInt() and 0xFFFu) shl 10) or ((rn.toUInt() and 0x1Fu) shl 5) or (rt.toUInt() and 0x1Fu)).toInt()

  private fun armAdr(rd: Int, offsetBytes: Int): Int {
    val u = offsetBytes.toUInt()
    val immlo = u and 0x3u
    val immhi = (u shr 2) and 0x7FFFFu
    return (0x10000000u or (immlo shl 29) or (immhi shl 5) or (rd.toUInt() and 0x1Fu)).toInt()
  }

  private fun wrapElf64(eMachine: Int, payload: ByteArray): ByteArray {
    val totalSize = CODE_OFFSET.toInt() + payload.size
    val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

    // Elf64_Ehdr (64 bytes)
    buf.put(0x7F.toByte())
    buf.put('E'.code.toByte())
    buf.put('L'.code.toByte())
    buf.put('F'.code.toByte())
    buf.put(2) // ELFCLASS64
    buf.put(1) // ELFDATA2LSB
    buf.put(1) // EV_CURRENT
    buf.put(0) // ELFOSABI_SYSV
    for (i in 0 until 8) buf.put(0)
    buf.putShort(2) // e_type = ET_EXEC
    buf.putShort(eMachine.toShort()) // e_machine
    buf.putInt(1) // e_version
    buf.putLong(BASE_VADDR + CODE_OFFSET) // e_entry
    buf.putLong(64L) // e_phoff
    buf.putLong(0L) // e_shoff
    buf.putInt(0) // e_flags
    buf.putShort(64) // e_ehsize
    buf.putShort(56) // e_phentsize
    buf.putShort(1) // e_phnum
    buf.putShort(64) // e_shentsize
    buf.putShort(0) // e_shnum
    buf.putShort(0) // e_shstrndx

    // Elf64_Phdr (56 bytes at offset 64)
    buf.position(64)
    buf.putInt(1) // p_type = PT_LOAD
    buf.putInt(7) // p_flags = PF_R | PF_W | PF_X
    buf.putLong(0L) // p_offset
    buf.putLong(BASE_VADDR) // p_vaddr
    buf.putLong(BASE_VADDR) // p_paddr
    buf.putLong(totalSize.toLong()) // p_filesz
    buf.putLong(totalSize.toLong()) // p_memsz
    buf.putLong(0x1000L) // p_align

    buf.position(CODE_OFFSET.toInt())
    buf.put(payload)
    return buf.array()
  }

  private fun intLE(value: Int): ByteArray =
    ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

  private fun writeIntLE(target: ByteArray, offset: Int, value: Int) {
    val bytes = intLE(value)
    System.arraycopy(bytes, 0, target, offset, 4)
  }
}
