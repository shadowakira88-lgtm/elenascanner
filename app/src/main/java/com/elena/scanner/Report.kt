package com.elena.scanner

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Report {

    fun findings(d: DeviceInfo?, apps: List<AppRow>, junk: JunkResult?): List<Finding> {
        val out = ArrayList<Finding>()
        if (d != null) {
            val freePct = d.storageFree * 100.0 / d.storageTotal.coerceAtLeast(1)
            if (freePct < 5) out.add(Finding(Severity.HIGH, "Storage almost full",
                "Only ${fmtBytes(d.storageFree)} free (${"%.0f".format(freePct)}%). A nearly full phone is a very common cause of slow boot and slow apps."))
            else if (freePct < 12) out.add(Finding(Severity.WARN, "Storage is getting low",
                "${fmtBytes(d.storageFree)} free (${"%.0f".format(freePct)}%). Keep at least 15% free for smooth startup."))

            val ramPct = d.ramAvail * 100.0 / d.ramTotal.coerceAtLeast(1)
            if (d.lowMemory) out.add(Finding(Severity.HIGH, "System reports low memory",
                "Free RAM ${fmtBytes(d.ramAvail)} of ${fmtBytes(d.ramTotal)}. Too many apps are holding memory."))
            else if (ramPct < 15) out.add(Finding(Severity.WARN, "Little free RAM",
                "Free RAM ${fmtBytes(d.ramAvail)} of ${fmtBytes(d.ramTotal)} (${"%.0f".format(ramPct)}%)."))
            if (d.ramTotal < 3L * 1024 * 1024 * 1024) out.add(Finding(Severity.INFO, "Low-RAM device",
                "Only ${fmtBytes(d.ramTotal)} RAM in total, so every autostart app hurts more."))

            if (d.batteryTempC >= 43f) out.add(Finding(Severity.HIGH, "Battery is hot",
                "${d.batteryTempC} °C right now. Something is working hard or the phone is charging under load."))
            else if (d.batteryTempC >= 38f) out.add(Finding(Severity.WARN, "Battery is warm",
                "${d.batteryTempC} °C right now."))
            if (d.thermalStatus >= 2) out.add(Finding(Severity.HIGH, "System thermal throttling",
                "Android thermal status: ${thermalName(d.thermalStatus)}. The CPU is being slowed down because of heat."))

            if (d.uptimeMs > 14L * 24 * 3600_000L) out.add(Finding(Severity.INFO, "Not restarted for a long time",
                "Uptime ${fmtDuration(d.uptimeMs)}."))
        }

        val userApps = apps.filter { !it.isSystem }
        val boot = userApps.count { it.bootReceiver && !it.bootBlocked }
        if (boot >= 15) out.add(Finding(Severity.HIGH, "Many apps start at boot",
            "$boot user apps register to start when the phone boots. This is a common cause of slow startup."))
        else if (boot >= 8) out.add(Finding(Severity.WARN, "Quite a few apps start at boot",
            "$boot user apps register to start when the phone boots."))

        val bootActive = userApps.filter { it.startedAfterBoot }
        if (bootActive.isNotEmpty()) out.add(Finding(Severity.WARN, "Apps that woke up right after boot",
            bootActive.take(8).joinToString(", ") { it.label } + if (bootActive.size > 8) " (+${bootActive.size - 8} more)" else ""))

        val fgNow = userApps.filter { it.fgServiceRunningNow }
        if (fgNow.isNotEmpty()) out.add(Finding(Severity.HIGH, "Foreground services running now",
            fgNow.joinToString(", ") { it.label } + ". These keep working even when you close the app."))

        val heavyFg = userApps.filter { it.fgServiceMs24h >= 3600_000L && !it.fgServiceRunningNow }
        if (heavyFg.isNotEmpty()) out.add(Finding(Severity.WARN, "Long background service time (24h)",
            heavyFg.take(8).joinToString(", ") { "${it.label} (${fmtDuration(it.fgServiceMs24h)})" }))

        val unr = userApps.filter { it.unrestricted }
        if (unr.size >= 5) out.add(Finding(Severity.WARN, "Many apps exempt from battery optimisation",
            "${unr.size} apps can run in the background freely: " + unr.take(8).joinToString(", ") { it.label }))

        val a11 = userApps.filter { it.accessibility }
        if (a11.isNotEmpty()) out.add(Finding(Severity.INFO, "Accessibility services enabled",
            a11.joinToString(", ") { it.label } + ". These stay alive all the time."))

        val cacheTotal = apps.sumOf { it.cacheBytes }
        if (cacheTotal > 2L * 1024 * 1024 * 1024) out.add(Finding(Severity.WARN, "Large app caches",
            "All apps together hold ${fmtBytes(cacheTotal)} of cache."))

        if (junk != null) {
            if (junk.junkFilesBytes + junk.junkDirs.sumOf { it.size } > 500L * 1024 * 1024)
                out.add(Finding(Severity.WARN, "Junk files on shared storage",
                    "${fmtBytes(junk.junkFilesBytes)} in temp/log/backup files plus ${fmtBytes(junk.junkDirs.sumOf { it.size })} in cache/thumbnail folders."))
            if (junk.dupWaste > 200L * 1024 * 1024) out.add(Finding(Severity.WARN, "Duplicate files",
                "About ${fmtBytes(junk.dupWaste)} wasted by likely duplicates."))
            if (junk.apkLeft.sumOf { it.size } > 200L * 1024 * 1024) out.add(Finding(Severity.INFO, "Leftover installer files",
                "${junk.apkLeft.size} APK files take ${fmtBytes(junk.apkLeft.sumOf { it.size })}."))
            if (junk.large.isNotEmpty()) out.add(Finding(Severity.INFO, "Very large files",
                "${junk.large.size} files over 50 MB, biggest: ${fmtBytes(junk.large[0].size)}."))
        }

        if (out.isEmpty()) out.add(Finding(Severity.INFO, "Nothing obviously wrong", "No major problem found by the quick checks."))
        out.sortByDescending { it.severity.ordinal }
        return out
    }

    fun thermalName(s: Int) = when (s) {
        0 -> "None"; 1 -> "Light"; 2 -> "Moderate"; 3 -> "Severe"
        4 -> "Critical"; 5 -> "Emergency"; 6 -> "Shutdown"; else -> "Unknown"
    }

    fun build(
        d: DeviceInfo?,
        apps: List<AppRow>,
        junk: JunkResult?,
        hasUsage: Boolean,
        hasStorage: Boolean
    ): String {
        val sb = StringBuilder()
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        sb.appendLine("ELENASCANNER REPORT")
        sb.appendLine("App version: ${BuildConfig.VERSION_NAME}   Generated: ${df.format(Date())}")
        sb.appendLine()
        sb.appendLine("Elena, please read this report from my phone. Tell me (1) why startup is slow, (2) why the phone gets hot with apps closed, (3) which junk I can safely delete, and which apps to disable or uninstall.")
        sb.appendLine()
        if (!hasUsage) sb.appendLine("NOTE: Usage Access NOT granted -> background/boot activity and app sizes are missing.")
        if (!hasStorage) sb.appendLine("NOTE: All-files access NOT granted -> junk file scan is missing.")

        if (d != null) {
            sb.appendLine("== DEVICE ==")
            sb.appendLine("Model: ${d.model} | ${d.androidVersion} (SDK ${d.sdk})")
            sb.appendLine("Last boot: ${df.format(Date(d.bootTimeMs))} (uptime ${fmtDuration(d.uptimeMs)})")
            sb.appendLine("RAM: ${fmtBytes(d.ramAvail)} free of ${fmtBytes(d.ramTotal)}${if (d.lowMemory) " [LOW MEMORY]" else ""}")
            sb.appendLine("Storage: ${fmtBytes(d.storageFree)} free of ${fmtBytes(d.storageTotal)}")
            sb.appendLine("Battery: ${d.batteryPct}% ${if (d.charging) "(charging)" else ""} temp ${d.batteryTempC} C | Thermal status: ${thermalName(d.thermalStatus)}")
            if (d.thermalZones.isNotEmpty())
                sb.appendLine("Thermal zones: " + d.thermalZones.joinToString(", ") { "${it.first}=${"%.1f".format(it.second)}C" })
            sb.appendLine("Apps installed: ${d.userApps} user, ${d.systemApps} system")
            sb.appendLine()
        }

        sb.appendLine("== FINDINGS ==")
        for (f in findings(d, apps, junk)) sb.appendLine("[${f.severity}] ${f.title}: ${f.detail}")
        sb.appendLine()

        val user = apps.filter { !it.isSystem }
        sb.appendLine("== TOP SUSPECT APPS (startup + background + heat), user apps ==")
        user.filter { it.score > 0 }.take(30).forEach { a ->
            sb.appendLine("- ${a.label} [${a.pkg}] score ${a.score}")
            sb.appendLine("    " + a.reasons.joinToString("; "))
        }
        sb.appendLine()

        sb.appendLine("== ALL USER APPS THAT START AT BOOT (${user.count { it.bootReceiver && !it.bootBlocked }}) ==")
        sb.appendLine(user.filter { it.bootReceiver && !it.bootBlocked }.joinToString(", ") { it.label })
        sb.appendLine()

        val sysSus = apps.filter { it.isSystem && it.score >= 25 }.take(10)
        if (sysSus.isNotEmpty()) {
            sb.appendLine("== SYSTEM APPS WITH HIGH ACTIVITY ==")
            sysSus.forEach { sb.appendLine("- ${it.label} [${it.pkg}] score ${it.score}: ${it.reasons.joinToString("; ")}") }
            sb.appendLine()
        }

        if (hasUsage) {
            sb.appendLine("== BIGGEST APP CACHES ==")
            apps.sortedByDescending { it.cacheBytes }.take(15).forEach {
                sb.appendLine("- ${it.label}: cache ${fmtBytes(it.cacheBytes)}, data ${fmtBytes(it.dataBytes)}, app ${fmtBytes(it.appBytes)}")
            }
            sb.appendLine()
            sb.appendLine("== BIGGEST APPS (total) ==")
            apps.sortedByDescending { it.totalBytes }.take(15).forEach {
                sb.appendLine("- ${it.label}: ${fmtBytes(it.totalBytes)}")
            }
            sb.appendLine()
            val cutoff = System.currentTimeMillis() - 60L * 24 * 3600_000L
            val unused = user.filter { it.lastUsedMs in 1..cutoff || (it.lastUsedMs == 0L && it.totalBytes > 50L * 1024 * 1024) }
                .sortedByDescending { it.totalBytes }.take(20)
            if (unused.isNotEmpty()) {
                sb.appendLine("== APPS NOT USED FOR 60+ DAYS (uninstall candidates) ==")
                unused.forEach { sb.appendLine("- ${it.label}: ${fmtBytes(it.totalBytes)}") }
                sb.appendLine()
            }
        }

        if (junk != null) {
            sb.appendLine("== JUNK / STORAGE SCAN ==")
            sb.appendLine("Scanned ${junk.scannedFiles} files (${fmtBytes(junk.scannedBytes)}) in ${junk.durationMs / 1000}s${if (junk.timedOut) " [TIME LIMIT HIT, partial]" else ""}")
            sb.appendLine("Temp/log/backup files: ${fmtBytes(junk.junkFilesBytes)} | Empty folders: ${junk.emptyDirs} | Likely duplicate waste: ${fmtBytes(junk.dupWaste)}")
            sb.appendLine()
            sb.appendLine("Biggest folders:")
            junk.topFolders.forEach { sb.appendLine("- ${it.path}  ${fmtBytes(it.size)}") }
            sb.appendLine()
            sb.appendLine("Cache / thumbnail / temp folders:")
            junk.junkDirs.forEach { sb.appendLine("- ${it.path}  ${fmtBytes(it.size)}") }
            sb.appendLine()
            sb.appendLine("Largest files:")
            junk.large.forEach { sb.appendLine("- ${it.path}  ${fmtBytes(it.size)}") }
            sb.appendLine()
            sb.appendLine("Junk-type files (tmp/log/bak/...):")
            junk.junkFiles.take(30).forEach { sb.appendLine("- ${it.path}  ${fmtBytes(it.size)}") }
            sb.appendLine()
            sb.appendLine("Leftover APK installers:")
            junk.apkLeft.take(20).forEach { sb.appendLine("- ${it.path}  ${fmtBytes(it.size)}") }
            sb.appendLine()
            sb.appendLine("Likely duplicates:")
            junk.dupGroups.take(15).forEach { g ->
                sb.appendLine("- ${fmtBytes(g[0].size)} x ${g.size}:")
                g.forEach { sb.appendLine("    ${it.path}") }
            }
        }
        return sb.toString()
    }
}
