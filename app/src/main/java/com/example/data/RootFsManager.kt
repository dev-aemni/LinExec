package com.example.data

import android.content.Context
import com.example.runtime.vm.SampleElfBuilder
import java.io.File

data class RootFsEntry(
  val name: String,
  val virtualPath: String,
  val isDirectory: Boolean,
  val sizeBytes: Long,
  val permissions: String,
  val lastModified: Long,
)

class RootFsManager(context: Context) {

  val rootDir: File = File(context.filesDir, "rootfs")

  fun ensureInitialized() {
    val dirs =
      listOf(
        "bin",
        "etc",
        "home/user",
        "home/user/projects",
        "tmp",
        "usr/bin",
        "usr/lib",
        "wine_prefix/drive_c/windows/system32",
        "wine_prefix/drive_c/Program Files",
      )
    dirs.forEach { File(rootDir, it).mkdirs() }

    writeIfMissing(
      "etc/os-release",
      """
      NAME="LinExec Runtime Layer"
      VERSION="1.0 (Android Userspace)"
      ID=linexec
      PRETTY_NAME="LinExec Lightweight Linux Software Environment"
      HOME_URL="https://linexec.local/"
      """.trimIndent() + "\n",
    )

    writeIfMissing(
      "etc/hosts",
      """
      127.0.0.1 localhost linexec-android
      ::1       localhost ip6-localhost
      """.trimIndent() + "\n",
    )

    writeIfMissing(
      "etc/ld.so.conf",
      "/usr/lib\n/lib64\n/system/lib64\n",
    )

    writeIfMissing(
      "wine_prefix/README_WINE.txt",
      """
      LinExec Modular Wine Prefix (WINEPREFIX)
      Drop Win32/Win64 .exe files or attach a Wine+Box64 execution provider in Modules.
      """.trimIndent() + "\n",
    )

    writeIfMissing(
      "home/user/sys_check.sh",
      """
      #!/system/bin/sh
      echo "=== LinExec Host Kernel Probe ==="
      echo "Kernel : $(uname -s -r -m)"
      echo "User   : $(id)"
      echo "Home   : ${'$'}HOME"
      echo "Prefix : ${'$'}PREFIX"
      echo "Wine   : ${'$'}WINEPREFIX"
      echo "Shell  : /system/bin/sh (POSIX direct host)"
      """.trimIndent() + "\n",
    )

    writeIfMissing(
      "home/user/env_dump.sh",
      """
      #!/system/bin/sh
      echo "Active Environment Variables:"
      env | sort
      """.trimIndent() + "\n",
    )

    writeBytesIfMissing("usr/bin/hello_x86_64.elf", SampleElfBuilder.buildHelloX86_64())
    writeBytesIfMissing("usr/bin/fib_x86_64.elf", SampleElfBuilder.buildFibonacciX86_64())
    writeBytesIfMissing("usr/bin/sysinfo_arm64.elf", SampleElfBuilder.buildSysInfoArm64())
    writeBytesIfMissing("usr/bin/heap_arm64.elf", SampleElfBuilder.buildHeapProbeArm64())
    writeBytesIfMissing("usr/bin/x11_canvas_x86_64.elf", SampleElfBuilder.buildX11CanvasX86_64())
    writeBytesIfMissing("usr/bin/x11_meter_arm64.elf", SampleElfBuilder.buildX11MeterArm64())
  }

  fun listDirectory(virtualPath: String): List<RootFsEntry> {
    val cleanRel = virtualPath.trimStart('/')
    val dir = if (cleanRel.isEmpty()) rootDir else File(rootDir, cleanRel)
    if (!dir.exists() || !dir.isDirectory) return emptyList()

    val prefix = if (virtualPath == "/") "" else virtualPath.trimEnd('/')
    return (dir.listFiles() ?: emptyArray())
      .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
      .map { f ->
        val isExec = f.name.endsWith(".elf") || f.name.endsWith(".sh") || f.name.endsWith(".exe")
        RootFsEntry(
          name = f.name,
          virtualPath = "$prefix/${f.name}",
          isDirectory = f.isDirectory,
          sizeBytes = if (f.isDirectory) (f.listFiles()?.size?.toLong() ?: 0L) else f.length(),
          permissions =
            when {
              f.isDirectory -> "drwxr-xr-x"
              isExec -> "-rwxr-xr-x"
              else -> "-rw-r--r--"
            },
          lastModified = f.lastModified(),
        )
      }
  }

  fun resolveVirtualFile(virtualPath: String): File {
    val cleanRel = virtualPath.trimStart('/')
    return File(rootDir, cleanRel)
  }

  fun readFileBytes(virtualPath: String): ByteArray {
    val file = resolveVirtualFile(virtualPath)
    return if (file.exists() && file.isFile) file.readBytes() else ByteArray(0)
  }

  fun writeTextFile(virtualPath: String, content: String): File {
    val file = resolveVirtualFile(virtualPath)
    file.parentFile?.mkdirs()
    file.writeText(content)
    return file
  }

  fun writeBinaryFile(virtualPath: String, bytes: ByteArray): File {
    val file = resolveVirtualFile(virtualPath)
    file.parentFile?.mkdirs()
    file.writeBytes(bytes)
    return file
  }

  fun deleteEntry(virtualPath: String): Boolean {
    val file = resolveVirtualFile(virtualPath)
    if (!file.exists() || file == rootDir) return false
    return file.deleteRecursively()
  }

  private fun writeIfMissing(relPath: String, content: String) {
    val f = File(rootDir, relPath)
    if (!f.exists()) {
      f.parentFile?.mkdirs()
      f.writeText(content)
    }
  }

  private fun writeBytesIfMissing(relPath: String, bytes: ByteArray) {
    val f = File(rootDir, relPath)
    if (!f.exists()) {
      f.parentFile?.mkdirs()
      f.writeBytes(bytes)
    }
  }
}
