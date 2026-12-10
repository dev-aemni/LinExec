package com.example.runtime.vm

import androidx.compose.ui.graphics.ImageBitmap
import com.example.runtime.binary.CpuArchitecture
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class VmExecutionResult(
  val exitCode: Int,
  val stdout: String,
  val stderr: String,
  val instructionsExecuted: Long,
  val durationMs: Long,
  val syscallTrace: List<SyscallTraceEvent>,
  val architecture: CpuArchitecture,
  val terminatedByFault: Boolean = false,
  val wroteToFramebuffer: Boolean = false,
  val framebufferBitmap: ImageBitmap? = null,
)

class UserspaceElfVm {

  companion object {
    private const val MAX_INSTRUCTIONS = 250_000L
    private const val STACK_TOP = 0x7FFF_FFFF_0000L
  }

  fun execute(
    elfBytes: ByteArray,
    rootFsDir: File,
    args: List<String> = emptyList(),
    stdinText: String = "",
  ): VmExecutionResult {
    val startMs = System.currentTimeMillis()
    if (elfBytes.size < 64 ||
      elfBytes[0] != 0x7F.toByte() ||
      elfBytes[1] != 'E'.code.toByte() ||
      elfBytes[2] != 'L'.code.toByte() ||
      elfBytes[3] != 'F'.code.toByte()
    ) {
      return VmExecutionResult(
        exitCode = 127,
        stdout = "",
        stderr = "execve: invalid ELF64 magic header\n",
        instructionsExecuted = 0,
        durationMs = 0,
        syscallTrace = emptyList(),
        architecture = CpuArchitecture.UNKNOWN,
        terminatedByFault = true,
      )
    }

    val eiClass = elfBytes[4].toInt() and 0xFF
    val eiData = elfBytes[5].toInt() and 0xFF
    if (eiClass != 2 || eiData != 1) {
      return VmExecutionResult(
        exitCode = 126,
        stdout = "",
        stderr = "execve: Userspace VM requires little-endian ELF64 binary.\n",
        instructionsExecuted = 0,
        durationMs = 0,
        syscallTrace = emptyList(),
        architecture = CpuArchitecture.UNKNOWN,
        terminatedByFault = true,
      )
    }

    val buf = ByteBuffer.wrap(elfBytes).order(ByteOrder.LITTLE_ENDIAN)
    val eMachine = buf.getShort(18).toInt() and 0xFFFF
    val arch =
      when (eMachine) {
        62 -> CpuArchitecture.X86_64
        183 -> CpuArchitecture.AARCH64
        else -> {
          return VmExecutionResult(
            exitCode = 126,
            stdout = "",
            stderr = "execve: unsupported ELF machine id $eMachine (supported: x86-64, AArch64)\n",
            instructionsExecuted = 0,
            durationMs = 0,
            syscallTrace = emptyList(),
            architecture = CpuArchitecture.UNKNOWN,
            terminatedByFault = true,
          )
        }
      }

    val entryPoint = buf.getLong(24)
    val phOff = buf.getLong(32)
    val phEntSize = buf.getShort(54).toInt() and 0xFFFF
    val phNum = buf.getShort(56).toInt() and 0xFFFF

    val memory = VirtualMemory()
    var maxMappedEnd = 0x400000L

    for (i in 0 until phNum) {
      val base = (phOff + i.toLong() * phEntSize).toInt()
      if (base < 0 || base + phEntSize > elfBytes.size) break
      val pType = buf.getInt(base)
      if (pType == 1) { // PT_LOAD
        val pOffset = buf.getLong(base + 8)
        val pVaddr = buf.getLong(base + 16)
        val pFileSz = buf.getLong(base + 32)
        val pMemSz = buf.getLong(base + 40)
        val endOffset = minOf(elfBytes.size, (pOffset + pFileSz).toInt())
        val segBytes =
          if (pOffset >= 0 && pOffset.toInt() <= endOffset) {
            elfBytes.copyOfRange(pOffset.toInt(), endOffset)
          } else {
            ByteArray(0)
          }
        memory.mapSegment(pVaddr, segBytes, pMemSz)
        maxMappedEnd = maxOf(maxMappedEnd, pVaddr + pMemSz)
      } else if (pType == 3) { // PT_INTERP
        return VmExecutionResult(
          exitCode = 126,
          stdout = "",
          stderr =
            "ld-linux: dynamically linked ELF requires external interpreter/glibc libraries in /usr/lib.\n" +
              "Run a static ELF64 binary or inspect PT_INTERP / DT_NEEDED dependencies in Binary Inspector.\n",
          instructionsExecuted = 0,
          durationMs = System.currentTimeMillis() - startMs,
          syscallTrace = emptyList(),
          architecture = arch,
          terminatedByFault = true,
        )
      }
    }

    memory.initProgramBreak(maxMappedEnd + 0x1000L)
    val syscalls = LinuxSyscallBridge(memory, arch, rootFsDir)

    // Setup stack with argc & argv strings
    var sp = STACK_TOP - 256L
    val argvPtrs = mutableListOf<Long>()
    val allArgs = listOf("linexec-proc") + args
    var strCursor = STACK_TOP - 4096L
    for (arg in allArgs) {
      memory.writeCString(strCursor, arg)
      argvPtrs.add(strCursor)
      strCursor += arg.toByteArray(Charsets.UTF_8).size + 1L
    }
    memory.writeLongLE(sp, allArgs.size.toLong())
    var ptrOff = sp + 8L
    for (p in argvPtrs) {
      memory.writeLongLE(ptrOff, p)
      ptrOff += 8L
    }
    memory.writeLongLE(ptrOff, 0L) // argv null terminator
    memory.writeLongLE(ptrOff + 8L, 0L) // envp null terminator

    return when (arch) {
      CpuArchitecture.X86_64 -> runX86_64(entryPoint, sp, memory, syscalls, startMs)
      CpuArchitecture.AARCH64 -> runAarch64(entryPoint, sp, memory, syscalls, startMs)
      else -> throw IllegalStateException()
    }
  }

  private fun runX86_64(
    entry: Long,
    initialRsp: Long,
    mem: VirtualMemory,
    sys: LinuxSyscallBridge,
    startMs: Long,
  ): VmExecutionResult {
    // Registers: 0=rax,1=rcx,2=rdx,3=rbx,4=rsp,5=rbp,6=rsi,7=rdi,8..15=r8..r15
    val regs = LongArray(16)
    regs[4] = initialRsp
    var rip = entry
    var zf = false
    var sf = false
    var cf = false
    var steps = 0L
    var faultMsg: String? = null

    fun setFlags(res: Long, carry: Boolean = false) {
      zf = res == 0L
      sf = res < 0L
      cf = carry
    }

    while (!sys.exited && steps < MAX_INSTRUCTIONS) {
      steps++
      var rex = 0
      var op = mem.readByte(rip).toInt() and 0xFF
      rip++
      if (op in 0x40..0x4F) {
        rex = op
        op = mem.readByte(rip).toInt() and 0xFF
        rip++
      }
      val rexW = (rex and 0x08) != 0
      val rexR = if ((rex and 0x04) != 0) 8 else 0
      val rexB = if ((rex and 0x01) != 0) 8 else 0

      when (op) {
        0x90 -> Unit // NOP
        in 0x50..0x57 -> { // PUSH reg
          val r = (op - 0x50) + rexB
          regs[4] -= 8L
          mem.writeLongLE(regs[4], regs[r])
        }
        in 0x58..0x5F -> { // POP reg
          val r = (op - 0x58) + rexB
          regs[r] = mem.readLongLE(regs[4])
          regs[4] += 8L
        }
        in 0xB8..0xBF -> { // MOV reg, imm32/imm64
          val r = (op - 0xB8) + rexB
          if (rexW) {
            regs[r] = mem.readLongLE(rip)
            rip += 8
          } else {
            regs[r] = mem.readIntLE(rip).toLong() and 0xFFFF_FFFFL
            rip += 4
          }
        }
        0xC7 -> { // MOV r/m, imm32 (modrm /0)
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val rm = (modrm and 7) + rexB
          if (mod == 3) {
            val imm = mem.readIntLE(rip).toLong()
            rip += 4
            regs[rm] = if (rexW) imm else (imm and 0xFFFF_FFFFL)
          } else {
            val addr = decodeMemAddress(mod, rm, mem, regs, rip).also { rip = it.second }.first
            val imm = mem.readIntLE(rip)
            rip += 4
            if (rexW) mem.writeLongLE(addr, imm.toLong()) else mem.writeIntLE(addr, imm)
          }
        }
        0xC6 -> { // MOV r/m8, imm8
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val rm = (modrm and 7) + rexB
          if (mod == 3) {
            val imm = mem.readByte(rip)
            rip++
            regs[rm] = (regs[rm] and -256L) or (imm.toLong() and 0xFFL)
          } else {
            val addr = decodeMemAddress(mod, rm, mem, regs, rip).also { rip = it.second }.first
            val imm = mem.readByte(rip)
            rip++
            mem.writeByte(addr, imm)
          }
        }
        0x88 -> { // MOV r/m8, r8
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val reg = ((modrm ushr 3) and 7) + rexR
          val rm = (modrm and 7) + rexB
          val byteVal = (regs[reg] and 0xFFL).toByte()
          if (mod == 3) {
            regs[rm] = (regs[rm] and -256L) or (byteVal.toLong() and 0xFFL)
          } else {
            val addr = decodeMemAddress(mod, rm, mem, regs, rip).also { rip = it.second }.first
            mem.writeByte(addr, byteVal)
          }
        }
        0x8A -> { // MOV r8, r/m8
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val reg = ((modrm ushr 3) and 7) + rexR
          val rm = (modrm and 7) + rexB
          val v =
            if (mod == 3) (regs[rm] and 0xFFL)
            else {
              val addr = decodeMemAddress(mod, rm, mem, regs, rip).also { rip = it.second }.first
              mem.readByte(addr).toLong() and 0xFFL
            }
          regs[reg] = (regs[reg] and -256L) or v
        }
        0x89 -> { // MOV r/m, r
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val reg = ((modrm ushr 3) and 7) + rexR
          val rm = (modrm and 7) + rexB
          if (mod == 3) {
            regs[rm] = if (rexW) regs[reg] else (regs[reg] and 0xFFFF_FFFFL)
          } else {
            val addr = decodeMemAddress(mod, rm, mem, regs, rip).also { rip = it.second }.first
            if (rexW) mem.writeLongLE(addr, regs[reg]) else mem.writeIntLE(addr, regs[reg].toInt())
          }
        }
        0x8B -> { // MOV r, r/m
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val reg = ((modrm ushr 3) and 7) + rexR
          val rm = (modrm and 7) + rexB
          if (mod == 3) {
            regs[reg] = if (rexW) regs[rm] else (regs[rm] and 0xFFFF_FFFFL)
          } else {
            val addr = decodeMemAddress(mod, rm, mem, regs, rip).also { rip = it.second }.first
            regs[reg] = if (rexW) mem.readLongLE(addr) else (mem.readIntLE(addr).toLong() and 0xFFFF_FFFFL)
          }
        }
        0x8D -> { // LEA r, m
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val reg = ((modrm ushr 3) and 7) + rexR
          val rm = (modrm and 7) + rexB
          val (addr, nextRip) = decodeMemAddress(mod, rm, mem, regs, rip)
          rip = nextRip
          regs[reg] = addr
        }
        0x01 -> { // ADD r/m, r
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val reg = ((modrm ushr 3) and 7) + rexR
          val rm = (modrm and 7) + rexB
          if (mod == 3) {
            val res = regs[rm] + regs[reg]
            regs[rm] = if (rexW) res else (res and 0xFFFF_FFFFL)
            setFlags(regs[rm])
          }
        }
        0x29 -> { // SUB r/m, r
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val reg = ((modrm ushr 3) and 7) + rexR
          val rm = (modrm and 7) + rexB
          if (mod == 3) {
            val res = regs[rm] - regs[reg]
            val carry = regs[rm].toULong() < regs[reg].toULong()
            regs[rm] = if (rexW) res else (res and 0xFFFF_FFFFL)
            setFlags(regs[rm], carry)
          }
        }
        0x31 -> { // XOR r/m, r
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val reg = ((modrm ushr 3) and 7) + rexR
          val rm = (modrm and 7) + rexB
          if (mod == 3) {
            val res = regs[rm] xor regs[reg]
            regs[rm] = if (rexW) res else (res and 0xFFFF_FFFFL)
            setFlags(regs[rm])
          }
        }
        0x39 -> { // CMP r/m, r
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val reg = ((modrm ushr 3) and 7) + rexR
          val rm = (modrm and 7) + rexB
          if (mod == 3) {
            val res = regs[rm] - regs[reg]
            setFlags(res, regs[rm].toULong() < regs[reg].toULong())
          }
        }
        0x83 -> { // Group 1 r/m, imm8
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val mod = (modrm ushr 6) and 3
          val subOp = (modrm ushr 3) and 7
          val rm = (modrm and 7) + rexB
          if (mod == 3) {
            val imm = mem.readByte(rip).toLong()
            rip++
            when (subOp) {
              0 -> {
                regs[rm] = regs[rm] + imm
                setFlags(regs[rm])
              }
              4 -> {
                regs[rm] = regs[rm] and imm
                setFlags(regs[rm])
              }
              5 -> {
                val carry = regs[rm].toULong() < imm.toULong()
                regs[rm] = regs[rm] - imm
                setFlags(regs[rm], carry)
              }
              7 -> {
                val res = regs[rm] - imm
                setFlags(res, regs[rm].toULong() < imm.toULong())
              }
            }
          }
        }
        0xF7 -> { // Group 3 (DIV r/m64)
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val subOp = (modrm ushr 3) and 7
          val rm = (modrm and 7) + rexB
          if (subOp == 6) {
            val divisor = regs[rm].toULong()
            if (divisor == 0UL) {
              faultMsg = "SIGFPE: division by zero at 0x${(rip - 2).toString(16)}"
              break
            }
            val dividend = regs[0].toULong()
            regs[0] = (dividend / divisor).toLong()
            regs[2] = (dividend % divisor).toLong()
          }
        }
        0xFF -> { // INC / DEC
          val modrm = mem.readByte(rip).toInt() and 0xFF
          rip++
          val subOp = (modrm ushr 3) and 7
          val rm = (modrm and 7) + rexB
          if (subOp == 0) {
            regs[rm]++
            setFlags(regs[rm])
          } else if (subOp == 1) {
            regs[rm]--
            setFlags(regs[rm])
          }
        }
        0xEB -> { // JMP rel8
          val rel = mem.readByte(rip).toLong()
          rip = rip + 1 + rel
        }
        0xE9 -> { // JMP rel32
          val rel = mem.readIntLE(rip).toLong()
          rip = rip + 4 + rel
        }
        0x74 -> {
          val rel = mem.readByte(rip).toLong()
          rip++
          if (zf) rip += rel
        }
        0x75 -> {
          val rel = mem.readByte(rip).toLong()
          rip++
          if (!zf) rip += rel
        }
        0x7C -> {
          val rel = mem.readByte(rip).toLong()
          rip++
          if (sf) rip += rel
        }
        0x7D -> {
          val rel = mem.readByte(rip).toLong()
          rip++
          if (!sf) rip += rel
        }
        0x7E -> {
          val rel = mem.readByte(rip).toLong()
          rip++
          if (zf || sf) rip += rel
        }
        0x7F -> {
          val rel = mem.readByte(rip).toLong()
          rip++
          if (!zf && !sf) rip += rel
        }
        0xE8 -> { // CALL rel32
          val rel = mem.readIntLE(rip).toLong()
          val retAddr = rip + 4
          regs[4] -= 8L
          mem.writeLongLE(regs[4], retAddr)
          rip = retAddr + rel
        }
        0xC3 -> { // RET
          rip = mem.readLongLE(regs[4])
          regs[4] += 8L
        }
        0x0F -> {
          val op2 = mem.readByte(rip).toInt() and 0xFF
          rip++
          if (op2 == 0x05) { // SYSCALL
            val ret = sys.handleSyscall(regs[0], regs[7], regs[6], regs[2], regs[10])
            regs[0] = ret
          } else {
            faultMsg = "SIGILL: unsupported 0x0F 0x${op2.toString(16)} at 0x${(rip - 2).toString(16)}"
            break
          }
        }
        0xCC -> {
          faultMsg = "SIGTRAP: int3 at 0x${(rip - 1).toString(16)}"
          break
        }
        else -> {
          faultMsg =
            "SIGILL: unsupported x86-64 opcode 0x${op.toString(16)} at 0x${(rip - 1).toString(16)}"
          break
        }
      }
    }

    val stderrOut = buildString {
      append(sys.stderr)
      if (faultMsg != null) appendLine(faultMsg)
      else if (!sys.exited && steps >= MAX_INSTRUCTIONS) {
        appendLine("SIGXCPU: instruction budget ($MAX_INSTRUCTIONS) exceeded")
      }
    }
    return VmExecutionResult(
      exitCode = if (faultMsg != null) 132 else sys.exitCode,
      stdout = sys.stdout,
      stderr = stderrOut,
      instructionsExecuted = steps,
      durationMs = System.currentTimeMillis() - startMs,
      syscallTrace = sys.syscallTrace,
      architecture = CpuArchitecture.X86_64,
      terminatedByFault = faultMsg != null,
      wroteToFramebuffer = sys.wroteToFramebuffer,
      framebufferBitmap = if (sys.wroteToFramebuffer) sys.framebuffer.toImageBitmap() else null,
    )
  }

  private fun decodeMemAddress(
    mod: Int,
    rm: Int,
    mem: VirtualMemory,
    regs: LongArray,
    ripAfterModRm: Long,
  ): Pair<Long, Long> {
    var cursor = ripAfterModRm
    val rawRm = rm and 7
    if (mod == 0 && rawRm == 5) {
      val disp32 = mem.readIntLE(cursor).toLong()
      cursor += 4
      return (cursor + disp32) to cursor
    }
    val baseAddr =
      if (rawRm == 4) {
        // SIB byte present
        val sib = mem.readByte(cursor).toInt() and 0xFF
        cursor++
        val baseReg = (sib and 7) + (rm and 8)
        regs[baseReg]
      } else {
        regs[rm]
      }
    return when (mod) {
      0 -> baseAddr to cursor
      1 -> {
        val disp8 = mem.readByte(cursor).toLong()
        cursor++
        (baseAddr + disp8) to cursor
      }
      2 -> {
        val disp32 = mem.readIntLE(cursor).toLong()
        cursor += 4
        (baseAddr + disp32) to cursor
      }
      else -> baseAddr to cursor
    }
  }

  private fun runAarch64(
    entry: Long,
    initialSp: Long,
    mem: VirtualMemory,
    sys: LinuxSyscallBridge,
    startMs: Long,
  ): VmExecutionResult {
    // x0..x30, x31 is SP/XZR depending on instruction
    val x = LongArray(32)
    x[31] = initialSp
    var pc = entry
    var flagZ = false
    var flagN = false
    var flagC = false
    var steps = 0L
    var faultMsg: String? = null

    fun signExtend(value: Long, bits: Int): Long {
      val shift = 64 - bits
      return (value shl shift) shr shift
    }

    while (!sys.exited && steps < MAX_INSTRUCTIONS) {
      steps++
      val insn = mem.readIntLE(pc)
      val nextPc = pc + 4L
      val u = insn.toUInt()

      when {
        u == 0xD503201Fu -> { // NOP
          pc = nextPc
        }
        (u and 0xFFE0001Fu) == 0xD4000001u -> { // SVC #0
          val ret = sys.handleSyscall(x[8], x[0], x[1], x[2], x[3])
          x[0] = ret
          pc = nextPc
        }
        u == 0xD65F03C0u -> { // RET
          pc = x[30]
        }
        (u and 0x9F000000u) == 0x10000000u -> { // ADR Xd, label
          val rd = (u and 0x1Fu).toInt()
          val immlo = ((u shr 29) and 0x3u).toLong()
          val immhi = ((u shr 5) and 0x7FFFFu).toLong()
          val imm21 = signExtend((immhi shl 2) or immlo, 21)
          if (rd != 31) x[rd] = pc + imm21
          pc = nextPc
        }
        (u and 0x7F800000u) == 0x52800000u -> { // MOVZ (32/64)
          val rd = (u and 0x1Fu).toInt()
          val imm16 = ((u shr 5) and 0xFFFFu).toLong()
          val hw = ((u shr 21) and 0x3u).toInt() * 16
          if (rd != 31) x[rd] = imm16 shl hw
          pc = nextPc
        }
        (u and 0x7F800000u) == 0x72800000u -> { // MOVK (32/64)
          val rd = (u and 0x1Fu).toInt()
          val imm16 = ((u shr 5) and 0xFFFFu).toLong()
          val hw = ((u shr 21) and 0x3u).toInt() * 16
          if (rd != 31) {
            val mask = (0xFFFFL shl hw).inv()
            x[rd] = (x[rd] and mask) or (imm16 shl hw)
          }
          pc = nextPc
        }
        (u and 0x7F800000u) == 0x11000000u -> { // ADD imm (32/64)
          val sf = (u and 0x80000000u) != 0u
          val rd = (u and 0x1Fu).toInt()
          val rn = ((u shr 5) and 0x1Fu).toInt()
          val imm12 = ((u shr 10) and 0xFFFu).toLong()
          val sh = if (((u shr 22) and 1u) != 0u) 12 else 0
          val res = x[rn] + (imm12 shl sh)
          x[rd] = if (sf) res else (res and 0xFFFF_FFFFL)
          pc = nextPc
        }
        (u and 0x7F800000u) == 0x51000000u -> { // SUB imm
          val sf = (u and 0x80000000u) != 0u
          val rd = (u and 0x1Fu).toInt()
          val rn = ((u shr 5) and 0x1Fu).toInt()
          val imm12 = ((u shr 10) and 0xFFFu).toLong()
          val sh = if (((u shr 22) and 1u) != 0u) 12 else 0
          val res = x[rn] - (imm12 shl sh)
          x[rd] = if (sf) res else (res and 0xFFFF_FFFFL)
          pc = nextPc
        }
        (u and 0x7F800000u) == 0x71000000u -> { // SUBS / CMP imm
          val rd = (u and 0x1Fu).toInt()
          val rn = ((u shr 5) and 0x1Fu).toInt()
          val imm12 = ((u shr 10) and 0xFFFu).toLong()
          val res = x[rn] - imm12
          flagZ = res == 0L
          flagN = res < 0L
          flagC = x[rn].toULong() >= imm12.toULong()
          if (rd != 31) x[rd] = res
          pc = nextPc
        }
        (u and 0x7FE0FFE0u) == 0x2A0003E0u -> { // MOV reg (ORR Xd, XZR, Xm)
          val sf = (u and 0x80000000u) != 0u
          val rd = (u and 0x1Fu).toInt()
          val rm = ((u shr 16) and 0x1Fu).toInt()
          val v = if (rm == 31) 0L else x[rm]
          if (rd != 31) x[rd] = if (sf) v else (v and 0xFFFF_FFFFL)
          pc = nextPc
        }
        (u and 0xFFC00000u) == 0xF9000000u -> { // STR Xt, [Xn, #imm12*8]
          val rt = (u and 0x1Fu).toInt()
          val rn = ((u shr 5) and 0x1Fu).toInt()
          val imm12 = ((u shr 10) and 0xFFFu).toLong() * 8L
          mem.writeLongLE(x[rn] + imm12, if (rt == 31) 0L else x[rt])
          pc = nextPc
        }
        (u and 0xFFC00000u) == 0xF9400000u -> { // LDR Xt, [Xn, #imm12*8]
          val rt = (u and 0x1Fu).toInt()
          val rn = ((u shr 5) and 0x1Fu).toInt()
          val imm12 = ((u shr 10) and 0xFFFu).toLong() * 8L
          if (rt != 31) x[rt] = mem.readLongLE(x[rn] + imm12)
          pc = nextPc
        }
        (u and 0xFFC00000u) == 0xB9000000u -> { // STR Wt, [Xn, #imm12*4]
          val rt = (u and 0x1Fu).toInt()
          val rn = ((u shr 5) and 0x1Fu).toInt()
          val imm12 = ((u shr 10) and 0xFFFu).toLong() * 4L
          mem.writeIntLE(x[rn] + imm12, if (rt == 31) 0 else x[rt].toInt())
          pc = nextPc
        }
        (u and 0xFFC00000u) == 0x39000000u -> { // STRB Wt, [Xn, #imm12]
          val rt = (u and 0x1Fu).toInt()
          val rn = ((u shr 5) and 0x1Fu).toInt()
          val imm12 = ((u shr 10) and 0xFFFu).toLong()
          mem.writeByte(x[rn] + imm12, if (rt == 31) 0 else (x[rt] and 0xFFL).toByte())
          pc = nextPc
        }
        (u and 0xFFC00000u) == 0x39400000u -> { // LDRB Wt, [Xn, #imm12]
          val rt = (u and 0x1Fu).toInt()
          val rn = ((u shr 5) and 0x1Fu).toInt()
          val imm12 = ((u shr 10) and 0xFFFu).toLong()
          if (rt != 31) x[rt] = mem.readByte(x[rn] + imm12).toLong() and 0xFFL
          pc = nextPc
        }
        (u and 0xFC000000u) == 0x14000000u -> { // B label
          val imm26 = signExtend((u and 0x03FF_FFFFu).toLong(), 26)
          pc += (imm26 shl 2)
        }
        (u and 0xFC000000u) == 0x94000000u -> { // BL label
          val imm26 = signExtend((u and 0x03FF_FFFFu).toLong(), 26)
          x[30] = nextPc
          pc += (imm26 shl 2)
        }
        (u and 0xFF000010u) == 0x54000000u -> { // B.cond
          val cond = (u and 0xFu).toInt()
          val imm19 = signExtend(((u shr 5) and 0x7FFFFu).toLong(), 19)
          val take =
            when (cond) {
              0 -> flagZ // EQ
              1 -> !flagZ // NE
              10 -> !flagN // GE
              11 -> flagN // LT
              12 -> !flagZ && !flagN // GT
              13 -> flagZ || flagN // LE
              else -> false
            }
          pc = if (take) pc + (imm19 shl 2) else nextPc
        }
        (u and 0x7E000000u) == 0x34000000u -> { // CBZ / CBNZ
          val rt = (u and 0x1Fu).toInt()
          val isNz = ((u shr 24) and 1u) != 0u
          val imm19 = signExtend(((u shr 5) and 0x7FFFFu).toLong(), 19)
          val v = if (rt == 31) 0L else x[rt]
          val take = if (isNz) v != 0L else v == 0L
          pc = if (take) pc + (imm19 shl 2) else nextPc
        }
        else -> {
          faultMsg =
            "SIGILL: unsupported AArch64 instruction 0x${u.toString(16).padStart(8, '0')} at 0x${pc.toString(16)}"
          break
        }
      }
    }

    val stderrOut = buildString {
      append(sys.stderr)
      if (faultMsg != null) appendLine(faultMsg)
      else if (!sys.exited && steps >= MAX_INSTRUCTIONS) {
        appendLine("SIGXCPU: instruction budget ($MAX_INSTRUCTIONS) exceeded")
      }
    }
    return VmExecutionResult(
      exitCode = if (faultMsg != null) 132 else sys.exitCode,
      stdout = sys.stdout,
      stderr = stderrOut,
      instructionsExecuted = steps,
      durationMs = System.currentTimeMillis() - startMs,
      syscallTrace = sys.syscallTrace,
      architecture = CpuArchitecture.AARCH64,
      terminatedByFault = faultMsg != null,
      wroteToFramebuffer = sys.wroteToFramebuffer,
      framebufferBitmap = if (sys.wroteToFramebuffer) sys.framebuffer.toImageBitmap() else null,
    )
  }
}
