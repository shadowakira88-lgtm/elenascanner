package com.elena.scanner

data class DeviceInfo(
    val model: String,
    val androidVersion: String,
    val sdk: Int,
    val bootTimeMs: Long,
    val uptimeMs: Long,
    val ramTotal: Long,
    val ramAvail: Long,
    val lowMemory: Boolean,
    val storageTotal: Long,
    val storageFree: Long,
    val batteryTempC: Float,
    val batteryPct: Int,
    val charging: Boolean,
    val thermalStatus: Int, // -1 unknown, 0..6
    val thermalZones: List<Pair<String, Float>>,
    val userApps: Int,
    val systemApps: Int
)

data class AppRow(
    val pkg: String,
    val label: String,
    val isSystem: Boolean,
    val bootReceiver: Boolean,
    val bootClasses: List<String>,
    val bootBlocked: Boolean,
    val startedAfterBoot: Boolean,
    val unrestricted: Boolean,
    val accessibility: Boolean,
    val notifListener: Boolean,
    val serviceCount: Int,
    val receiverCount: Int,
    val fgServiceMs24h: Long,
    val fgServiceStarts24h: Int,
    val fgServiceRunningNow: Boolean,
    val fgUsedMs24h: Long,
    val lastUsedMs: Long,
    val cacheBytes: Long,
    val dataBytes: Long,
    val appBytes: Long,
    val score: Int,
    val reasons: List<String>
) {
    val totalBytes: Long get() = cacheBytes + dataBytes + appBytes
}

data class FileItem(val path: String, val size: Long, val modified: Long)

data class JunkResult(
    val scannedFiles: Long,
    val scannedBytes: Long,
    val large: List<FileItem>,
    val junkFiles: List<FileItem>,
    val junkFilesBytes: Long,
    val junkDirs: List<FileItem>,
    val apkLeft: List<FileItem>,
    val dupGroups: List<List<FileItem>>,
    val dupWaste: Long,
    val emptyDirs: Int,
    val topFolders: List<FileItem>,
    val durationMs: Long,
    val timedOut: Boolean
)

enum class Severity { INFO, WARN, HIGH }

data class Finding(val severity: Severity, val title: String, val detail: String)

fun fmtBytes(b: Long): String {
    if (b < 1024) return "$b B"
    val kb = b / 1024.0
    if (kb < 1024) return String.format("%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(if (mb >= 100) "%.0f MB" else "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(if (gb >= 100) "%.0f GB" else if (gb >= 10) "%.1f GB" else "%.2f GB", gb)
}

fun fmtDuration(ms: Long): String {
    val m = ms / 60000
    if (m < 60) return "${m} min"
    val h = m / 60
    if (h < 48) return "${h}h ${m % 60}m"
    return "${h / 24}d ${h % 24}h"
}
