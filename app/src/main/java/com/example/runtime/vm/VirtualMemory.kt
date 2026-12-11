package com.example.runtime.vm

import java.nio.ByteBuffer
import java.nio.ByteOrder

class VirtualMemory {
  private val pageSize = 4096L
  private val pages = HashMap<Long, ByteArray>()

  var programBreak: Long = 0x0060_0000L
    private set

  private var nextMmapAddress: Long = 0x0000_7000_0000_0000L

  fun initProgramBreak(minBreak: Long) {
    val aligned = ((minBreak + pageSize - 1) / pageSize) * pageSize
    if (aligned > programBreak) {
      programBreak = aligned
    }
  }

  fun setProgramBreak(newBreak: Long): Long {
    if (newBreak <= 0L) return programBreak
    if (newBreak in programBreak..(programBreak + 16L * 1024L * 1024L)) {
      programBreak = newBreak
    }
    return programBreak
  }

  fun allocAnonymous(sizeBytes: Long): Long {
    val safeSize = sizeBytes.coerceIn(pageSize, 64L * 1024L * 1024L)
    val alignedSize = ((safeSize + pageSize - 1) / pageSize) * pageSize
    val addr = nextMmapAddress
    nextMmapAddress += alignedSize + pageSize
    return addr
  }

  fun unmapRange(addr: Long, sizeBytes: Long) {
    if (sizeBytes <= 0L) return
    val startPage = Math.floorDiv(addr, pageSize) * pageSize
    val endAddr = addr + sizeBytes
    var cur = startPage
    while (cur < endAddr) {
      pages.remove(cur)
      cur += pageSize
    }
  }

  fun mapSegment(vaddr: Long, data: ByteArray, memorySize: Long) {
    for (i in data.indices) {
      writeByte(vaddr + i.toLong(), data[i])
    }
    for (i in data.size.toLong() until memorySize) {
      writeByte(vaddr + i, 0)
    }
  }

  private fun getOrCreatePage(pageBase: Long): ByteArray =
    pages.getOrPut(pageBase) { ByteArray(pageSize.toInt()) }

  fun readByte(addr: Long): Byte {
    val pageBase = Math.floorDiv(addr, pageSize) * pageSize
    val offset = Math.floorMod(addr, pageSize).toInt()
    val page = pages[pageBase] ?: return 0
    return page[offset]
  }

  fun writeByte(addr: Long, value: Byte) {
    val pageBase = Math.floorDiv(addr, pageSize) * pageSize
    val offset = Math.floorMod(addr, pageSize).toInt()
    getOrCreatePage(pageBase)[offset] = value
  }

  fun readBytes(addr: Long, count: Int): ByteArray {
    val out = ByteArray(count.coerceAtLeast(0))
    for (i in out.indices) {
      out[i] = readByte(addr + i)
    }
    return out
  }

  fun writeBytes(addr: Long, data: ByteArray) {
    for (i in data.indices) {
      writeByte(addr + i, data[i])
    }
  }

  fun readShortLE(addr: Long): Short {
    val b = readBytes(addr, 2)
    return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).short
  }

  fun readIntLE(addr: Long): Int {
    val b = readBytes(addr, 4)
    return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int
  }

  fun readLongLE(addr: Long): Long {
    val b = readBytes(addr, 8)
    return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).long
  }

  fun writeShortLE(addr: Long, value: Short) {
    val b = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(value).array()
    writeBytes(addr, b)
  }

  fun writeIntLE(addr: Long, value: Int) {
    val b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
    writeBytes(addr, b)
  }

  fun writeLongLE(addr: Long, value: Long) {
    val b = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array()
    writeBytes(addr, b)
  }

  fun readCString(addr: Long, maxLen: Int = 4096): String {
    val bytes = mutableListOf<Byte>()
    for (i in 0 until maxLen) {
      val b = readByte(addr + i)
      if (b == 0.toByte()) break
      bytes.add(b)
    }
    return bytes.toByteArray().toString(Charsets.UTF_8)
  }

  fun writeCString(addr: Long, text: String, maxBytes: Int = Int.MAX_VALUE) {
    val raw = text.toByteArray(Charsets.UTF_8)
    val len = minOf(raw.size, maxBytes - 1)
    for (i in 0 until len) {
      writeByte(addr + i, raw[i])
    }
    if (maxBytes > 0) {
      writeByte(addr + len, 0)
    }
  }
}
