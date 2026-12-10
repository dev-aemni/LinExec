package com.example.runtime.host

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class HostExecutionResult(
  val command: String,
  val exitCode: Int,
  val stdout: String,
  val stderr: String,
  val durationMs: Long,
)

class HostProcessRunner {

  suspend fun runCommand(
    command: String,
    rootFsDir: File,
    workingDirVirtual: String = "/home/user",
    extraEnv: Map<String, String> = emptyMap(),
    timeoutSeconds: Long = 10L,
  ): HostExecutionResult =
    withContext(Dispatchers.IO) {
      val startMs = System.currentTimeMillis()
      val cleanRel = workingDirVirtual.trimStart('/').ifEmpty { "home/user" }
      val cwd = File(rootFsDir, cleanRel).apply { mkdirs() }
      val tmpDir = File(rootFsDir, "tmp").apply { mkdirs() }
      val homeDir = File(rootFsDir, "home/user").apply { mkdirs() }
      val binDir = File(rootFsDir, "bin").apply { mkdirs() }
      val winePrefix = File(rootFsDir, "wine_prefix").apply { mkdirs() }

      val shellPath = if (File("/system/bin/sh").exists()) "/system/bin/sh" else "/bin/sh"
      val pb = ProcessBuilder(shellPath, "-c", command)
      pb.directory(cwd)

      val env = pb.environment()
      env["HOME"] = homeDir.absolutePath
      env["TMPDIR"] = tmpDir.absolutePath
      env["PREFIX"] = File(rootFsDir, "usr").absolutePath
      env["LINEXEC_ROOTFS"] = rootFsDir.absolutePath
      env["WINEPREFIX"] = winePrefix.absolutePath
      env["TERM"] = "xterm-256color"
      env["LANG"] = "en_US.UTF-8"
      val sysPath = env["PATH"] ?: "/system/bin:/system/xbin:/bin:/usr/bin"
      env["PATH"] = "${binDir.absolutePath}:${File(rootFsDir, "usr/bin").absolutePath}:$sysPath"
      extraEnv.forEach { (k, v) -> env[k] = v }

      return@withContext try {
        val process = pb.start()
        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
          process.destroyForcibly()
          HostExecutionResult(
            command = command,
            exitCode = 124,
            stdout = process.inputStream.bufferedReader().readText(),
            stderr = "linexec: command timed out after ${timeoutSeconds}s\n",
            durationMs = System.currentTimeMillis() - startMs,
          )
        } else {
          val out = process.inputStream.bufferedReader().readText()
          val err = process.errorStream.bufferedReader().readText()
          HostExecutionResult(
            command = command,
            exitCode = process.exitValue(),
            stdout = out,
            stderr = err,
            durationMs = System.currentTimeMillis() - startMs,
          )
        }
      } catch (t: Throwable) {
        HostExecutionResult(
          command = command,
          exitCode = 127,
          stdout = "",
          stderr = "linexec: host exec error: ${t.message ?: t.javaClass.simpleName}\n",
          durationMs = System.currentTimeMillis() - startMs,
        )
      }
    }
}
