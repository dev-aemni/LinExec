package com.example.runtime.x11

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class X11WindowKind {
  FRAMEBUFFER_APP,
  XTERM,
  FILE_MANAGER,
  TEXT_EDITOR,
  WINE_CONTAINER,
}

data class X11Window(
  val id: Long,
  val title: String,
  val kind: X11WindowKind,
  val x: Float,
  val y: Float,
  val width: Float,
  val height: Float,
  val isMinimized: Boolean = false,
  val isMaximized: Boolean = false,
  val zOrder: Int = 1,
  val textLines: List<String> = emptyList(),
  val editorContent: String = "",
  val currentDir: String = "/usr/bin",
  val fbWidth: Int = 320,
  val fbHeight: Int = 200,
  val fbBitmap: ImageBitmap? = null,
  val statusText: String = "",
)

data class X11KeyEvent(
  val keyLabel: String,
  val charCode: Char? = null,
  val ctrl: Boolean = false,
  val alt: Boolean = false,
  val shift: Boolean = false,
  val isSpecial: Boolean = false,
)

enum class PointerInputMode(val label: String) {
  TRACKPAD("Trackpad"),
  DIRECT_TOUCH("Touch"),
}

data class X11DisplayConfig(
  val width: Int = 1280,
  val height: Int = 720,
  val pointerMode: PointerInputMode = PointerInputMode.TRACKPAD,
  val cursorSpeed: Float = 1.35f,
  val showHudOverlay: Boolean = true,
  val fullscreen: Boolean = false,
)

/**
 * Software ARGB_8888 virtual framebuffer (/dev/fb0) backed by an Android Bitmap
 * that Linux ELF64 GUI apps can open, ioctl-query, and write pixels into.
 */
class VirtualFramebuffer(
  val width: Int = 320,
  val height: Int = 200,
) {
  private val pixels = IntArray(width * height) { 0xFF0D1117.toInt() }
  private var writeCursorPixels = 0

  fun clear(argb: Int = 0xFF0D1117.toInt()) {
    pixels.fill(argb)
    writeCursorPixels = 0
  }

  fun seek(byteOffset: Int) {
    writeCursorPixels = (byteOffset / 4).coerceIn(0, pixels.size)
  }

  fun writeArgbBytes(data: ByteArray): Int {
    val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
    var written = 0
    while (buf.remaining() >= 4 && writeCursorPixels < pixels.size) {
      val bgraOrArgb = buf.int
      pixels[writeCursorPixels++] = bgraOrArgb or (0xFF shl 24)
      written += 4
    }
    return written
  }

  fun setPixel(x: Int, y: Int, argb: Int) {
    if (x in 0 until width && y in 0 until height) {
      pixels[y * width + x] = argb
    }
  }

  fun toImageBitmap(): ImageBitmap? =
    try {
      val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
      bmp.setPixels(pixels, 0, width, 0, 0, width, height)
      bmp.asImageBitmap()
    } catch (_: Throwable) {
      null
    }
}
