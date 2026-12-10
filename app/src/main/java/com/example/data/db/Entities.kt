package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "software_profiles")
data class SoftwareProfileEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val name: String,
  val description: String,
  val virtualPath: String,
  val formatLabel: String,
  val archLabel: String,
  val backendName: String,
  val arguments: String = "",
  val envVars: String = "TERM=xterm-256color",
  val isBuiltIn: Boolean = false,
  val sizeBytes: Long = 0L,
  val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "execution_history")
data class ExecutionHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val executableName: String,
  val backendLabel: String,
  val exitCode: Int,
  val durationMs: Long,
  val instructionsExecuted: Long,
  val stdoutSnippet: String,
  val timestamp: Long = System.currentTimeMillis(),
)

@Entity(tableName = "wine_settings")
data class WineSettingsEntity(
  @PrimaryKey val id: Int = 1,
  val windowsVersion: String = "Windows 10",
  val wineArch: String = "win64",
  val graphicsBackend: String = "Vulkan (Turnip / Zink)",
  val cpuTranslator: String = "Box64 (x86_64 -> ARM64)",
  val dllOverrides: String = "mscoree=d;mshtml=d;ucrtbase=n,b",
  val esyncEnabled: Boolean = true,
  val virtualDesktopRes: String = "1280x720",
)
