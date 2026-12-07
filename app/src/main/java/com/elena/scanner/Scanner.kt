package com.elena.scanner

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

@Suppress("DEPRECATION")
object Scanner {

    // ---------- permissions ----------

    fun hasUsageAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun hasStorageAccess(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    // ---------- device ----------

    fun deviceInfo(ctx: Context, userApps: Int, systemApps: Int): DeviceInfo {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)

        val sf = StatFs(Environment.getDataDirectory().path)
        val storageTotal = sf.totalBytes
        val storageFree = sf.availableBytes

        val bi = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = (bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val level = bi?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bi?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val plugged = (bi?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1

        val pmgr = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        val thermal = if (Build.VERSION.SDK_INT >= 29) pmgr.currentThermalStatus else -1

        val now = System.currentTimeMillis()
        val up = SystemClock.elapsedRealtime()

        return DeviceInfo(
            model = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE}",
            sdk = Build.VERSION.SDK_INT,
            bootTimeMs = now - up,
            uptimeMs = up,
            ramTotal = mi.totalMem,
            ramAvail = mi.availMem,
            lowMemory = mi.lowMemory,
            storageTotal = storageTotal,
            storageFree = storageFree,
            batteryTempC = temp,
            batteryPct = pct,
            charging = plugged,
            thermalStatus = thermal,
            thermalZones = readThermalZones(),
            userApps = userApps,
            systemApps = systemApps
        )
    }

    private fun readThermalZones(): List<Pair<String, Float>> {
        val out = ArrayList<Pair<String, Float>>()
        try {
            val base = File("/sys/class/thermal")
            val zones = base.listFiles { f -> f.name.startsWith("thermal_zone") } ?: return out
            for (z in zones.sortedBy { it.name }) {
                try {
                    val type = File(z, "type").readText().trim()
                    val raw = File(z, "temp").readText().trim().toFloat()
                    val c = if (raw > 1000f) raw / 1000f else raw
                    if (c in 1f..150f) out.add(type to c)
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    // ---------- apps ----------

    private fun pkgInfo(pm: PackageManager, pkg: String, flags: Int): PackageInfo? = try {
        if (Build.VERSION.SDK_INT >= 33) pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
        else pm.getPackageInfo(pkg, flags)
    } catch (_: Throwable) {
        null
    }

    fun isBootBlocked(pm: PackageManager, pkg: String, classes: List<String>): Boolean {
        if (classes.isEmpty()) return false
        return classes.all {
            try {
                val s = pm.getComponentEnabledSetting(android.content.ComponentName(pkg, it))
                s == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                    s == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
            } catch (_: Throwable) {
                false
            }
        }
    }

    fun cacheTotal(ctx: Context): Long {
        var sum = 0L
        try {
            val pm = ctx.packageManager
            val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
            val list = if (Build.VERSION.SDK_INT >= 33) pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
            else pm.getInstalledPackages(0)
            for (p in list) {
                try {
                    sum += ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, p.packageName, Process.myUserHandle()).cacheBytes
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
        return sum
    }

    private fun bootReceiverPackages(pm: PackageManager): Map<String, Set<String>> {
        val out = HashMap<String, MutableSet<String>>()
        val actions = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON"
        )
        for (a in actions) {
            try {
                val fl = PackageManager.MATCH_DISABLED_COMPONENTS
                val list = if (Build.VERSION.SDK_INT >= 33)
                    pm.queryBroadcastReceivers(Intent(a), PackageManager.ResolveInfoFlags.of(fl.toLong()))
                else pm.queryBroadcastReceivers(Intent(a), fl)
                list.forEach { out.getOrPut(it.activityInfo.packageName) { HashSet() }.add(it.activityInfo.name) }
            } catch (_: Throwable) {
            }
        }
        return out
    }

    fun scanApps(ctx: Context): Pair<List<AppRow>, DeviceInfo> {
        val pm = ctx.packageManager
        val now = System.currentTimeMillis()
        val bootTime = now - SystemClock.elapsedRealtime()
        val usage = hasUsageAccess(ctx)

        val installed: List<PackageInfo> = try {
            if (Build.VERSION.SDK_INT >= 33) pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
            else pm.getInstalledPackages(0)
        } catch (_: Throwable) {
            emptyList()
        }

        val bootPkgs = bootReceiverPackages(pm)
        val powerMgr = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager

        val a11y = HashSet<String>()
        try {
            val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            s?.split(":")?.forEach { c -> c.substringBefore("/").takeIf { it.isNotBlank() }?.let { a11y.add(it) } }
        } catch (_: Throwable) {
        }
        val listeners: Set<String> = try {
            NotificationManagerCompat.getEnabledListenerPackages(ctx)
        } catch (_: Throwable) {
            emptySet()
        }

        // usage events (24h) + boot window
        val fsMs = HashMap<String, Long>()
        val fsCount = HashMap<String, Int>()
        val fsOpen = HashMap<String, Long>()
        val actMs = HashMap<String, Long>()
        val actOpen = HashMap<String, Long>()
        val bootWindow = HashSet<String>()
        val lastUsed = HashMap<String, Long>()
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        if (usage) {
            try {
                val start = now - 24L * 3600_000L
                val ev = usm.queryEvents(minOf(start, bootTime - 60_000L).coerceAtLeast(now - 6L * 24 * 3600_000L), now)
                val e = UsageEvents.Event()
                val bootEnd = bootTime + 10 * 60_000L
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e)
                    val p = e.packageName ?: continue
                    val t = e.timeStamp
                    val inDay = t >= start
                    when (e.eventType) {
                        1 -> { // activity resumed
                            if (inDay) actOpen[p] = t
                            if (t in bootTime..bootEnd) bootWindow.add(p)
                        }
                        2 -> { // activity paused
                            val s = actOpen.remove(p)
                            if (s != null && inDay) actMs[p] = (actMs[p] ?: 0L) + (t - s)
                        }
                        19 -> { // foreground service start
                            if (inDay) {
                                fsOpen[p] = t
                                fsCount[p] = (fsCount[p] ?: 0) + 1
                            }
                            if (t in bootTime..bootEnd) bootWindow.add(p)
                        }
                        20 -> { // foreground service stop
                            val s = fsOpen.remove(p)
                            if (s != null && inDay) fsMs[p] = (fsMs[p] ?: 0L) + (t - s)
                        }
                    }
                }
                for ((p, s) in fsOpen) fsMs[p] = (fsMs[p] ?: 0L) + (now - s)
            } catch (_: Throwable) {
            }
            try {
                val list = usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 120L * 24 * 3600_000L, now)
                list?.forEach { u -> lastUsed[u.packageName] = maxOf(lastUsed[u.packageName] ?: 0L, u.lastTimeUsed) }
            } catch (_: Throwable) {
            }
        }

        val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
        val rows = ArrayList<AppRow>()
        var userCount = 0
        var sysCount = 0

        for (base in installed) {
            val pkg = base.packageName
            if (pkg == ctx.packageName) continue
            val full = pkgInfo(pm, pkg, PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS) ?: base
            val ai = full.applicationInfo ?: base.applicationInfo ?: continue
            val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            if (isSys) sysCount++ else userCount++

            val label = try {
                pm.getApplicationLabel(ai).toString()
            } catch (_: Throwable) {
                pkg
            }
            val classes = bootPkgs[pkg]?.toList() ?: emptyList()
            val bootBlocked = isBootBlocked(pm, pkg, classes)
            val boot = classes.isNotEmpty() && !bootBlocked
            val unrestricted = try {
                powerMgr.isIgnoringBatteryOptimizations(pkg)
            } catch (_: Throwable) {
                false
            }
            val svc = full.services?.size ?: 0
            val rec = full.receivers?.size ?: 0
            val fgMs = fsMs[pkg] ?: 0L
            val fgN = fsCount[pkg] ?: 0
            val fgNow = fsOpen.containsKey(pkg)

            var cache = 0L
            var data = 0L
            var appB = 0L
            if (usage) {
                try {
                    val st = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, Process.myUserHandle())
                    cache = st.cacheBytes
                    data = st.dataBytes
                    appB = st.appBytes
                } catch (_: Throwable) {
                }
            }

            // score
            var score = 0
            val reasons = ArrayList<String>()
            if (boot) {
                score += if (isSys) 8 else 22
                reasons.add("Registered to start at boot")
            }
            if (pkg in bootWindow) {
                score += 25
                reasons.add("Was active in the first 10 min after boot")
            }
            if (unrestricted && !isSys) {
                score += 18
                reasons.add("Battery optimisation is OFF (free to run in background)")
            }
            if (fgNow) {
                score += 25
                reasons.add("Foreground service running right now")
            }
            if (fgMs >= 6 * 3600_000L) {
                score += 25; reasons.add("Foreground service ran ${fmtDuration(fgMs)} in last 24h")
            } else if (fgMs >= 3600_000L) {
                score += 15; reasons.add("Foreground service ran ${fmtDuration(fgMs)} in last 24h")
            } else if (fgMs > 0) {
                score += 5; reasons.add("Foreground service ran ${fmtDuration(fgMs)} in last 24h")
            }
            if (fgN >= 10) {
                score += 10; reasons.add("Restarted its foreground service $fgN times in 24h")
            }
            if (pkg in a11y) {
                score += 10; reasons.add("Accessibility service enabled")
            }
            if (pkg in listeners) {
                score += 8; reasons.add("Notification listener enabled")
            }
            if (svc >= 10) {
                score += 6; reasons.add("Declares $svc services")
            }
            if (rec >= 15) {
                score += 4; reasons.add("Declares $rec broadcast receivers")
            }
            if (isSys) score = score * 6 / 10

            rows.add(
                AppRow(
                    pkg = pkg, label = label, isSystem = isSys, bootReceiver = classes.isNotEmpty(), bootClasses = classes, bootBlocked = bootBlocked,
                    startedAfterBoot = pkg in bootWindow, unrestricted = unrestricted,
                    accessibility = pkg in a11y, notifListener = pkg in listeners,
                    serviceCount = svc, receiverCount = rec,
                    fgServiceMs24h = fgMs, fgServiceStarts24h = fgN, fgServiceRunningNow = fgNow,
                    fgUsedMs24h = actMs[pkg] ?: 0L, lastUsedMs = lastUsed[pkg] ?: 0L,
                    cacheBytes = cache, dataBytes = data, appBytes = appB,
                    score = score, reasons = reasons
                )
            )
        }
        rows.sortByDescending { it.score }
        return rows to deviceInfo(ctx, userCount, sysCount)
    }

    // ---------- junk files ----------

    private val junkExt = setOf(
        "tmp", "temp", "log", "bak", "old", "cache", "dmp", "crdownload", "part", "thumbdata3", "thumbdata4"
    )
    private val junkDirNames = setOf(
        ".thumbnails", "thumbnails", "lost.dir", ".cache", "cache", "temp", "tmp", ".trash", ".trashed"
    )

    fun scanJunk(
        timeLimitMs: Long = 4 * 60_000L,
        onProgress: (files: Long, path: String) -> Unit,
        isCancelled: () -> Boolean = { false }
    ): JunkResult {
        val t0 = System.currentTimeMillis()
        val root = Environment.getExternalStorageDirectory()
        val large = ArrayList<FileItem>()
        val junk = ArrayList<FileItem>()
        val junkDirs = ArrayList<FileItem>()
        val apks = ArrayList<FileItem>()
        val sizeMap = HashMap<Long, MutableList<FileItem>>()
        val folders = ArrayList<FileItem>()
        var count = 0L
        var total = 0L
        var junkBytes = 0L
        var empty = 0
        var timedOut = false
        val rootDepth = root.absolutePath.count { it == '/' }

        fun walk(dir: File): Long {
            if (isCancelled()) return 0
            if (System.currentTimeMillis() - t0 > timeLimitMs) {
                timedOut = true
                return 0
            }
            val children = try {
                dir.listFiles()
            } catch (_: Throwable) {
                null
            } ?: return 0
            if (children.isEmpty() && dir != root) empty++
            var sum = 0L
            for (f in children) {
                if (timedOut || isCancelled()) break
                try {
                    if (f.isDirectory) {
                        if (java.nio.file.Files.isSymbolicLink(f.toPath())) continue
                        val s = walk(f)
                        sum += s
                        val depth = f.absolutePath.count { it == '/' } - rootDepth
                        if (depth <= 2 && s > 20L * 1024 * 1024) folders.add(FileItem(f.absolutePath, s, f.lastModified()))
                        if (f.name.lowercase() in junkDirNames && s > 512L * 1024)
                            junkDirs.add(FileItem(f.absolutePath, s, f.lastModified()))
                    } else {
                        val len = f.length()
                        sum += len
                        total += len
                        count++
                        if (count % 400L == 0L) onProgress(count, f.parent ?: "")
                        val item = FileItem(f.absolutePath, len, f.lastModified())
                        val ext = f.name.substringAfterLast('.', "").lowercase()
                        if (len >= 50L * 1024 * 1024) large.add(item)
                        if (ext in junkExt && len > 0) {
                            junk.add(item); junkBytes += len
                        }
                        if (ext == "apk" || ext == "xapk" || ext == "apks") apks.add(item)
                        if (len >= 2L * 1024 * 1024) sizeMap.getOrPut(len) { ArrayList() }.add(item)
                    }
                } catch (_: Throwable) {
                }
            }
            return sum
        }

        walk(root)

        // duplicates: same size + same head/tail hash
        val dupGroups = ArrayList<List<FileItem>>()
        var waste = 0L
        if (!timedOut) {
            val cands = sizeMap.values.filter { it.size >= 2 }.sortedByDescending { it[0].size }.take(300)
            for (g in cands) {
                if (isCancelled()) break
                val byHash = HashMap<String, MutableList<FileItem>>()
                for (fi in g) {
                    val h = quickHash(File(fi.path)) ?: continue
                    byHash.getOrPut(h) { ArrayList() }.add(fi)
                }
                for (hg in byHash.values) {
                    if (hg.size >= 2) {
                        dupGroups.add(hg)
                        waste += hg[0].size * (hg.size - 1)
                    }
                }
            }
        }

        return JunkResult(
            scannedFiles = count,
            scannedBytes = total,
            large = large.sortedByDescending { it.size }.take(40),
            junkFiles = junk.sortedByDescending { it.size }.take(60),
            junkFilesBytes = junkBytes,
            junkDirs = junkDirs.sortedByDescending { it.size }.take(30),
            apkLeft = apks.sortedByDescending { it.size }.take(40),
            dupGroups = dupGroups.sortedByDescending { it[0].size * it.size }.take(40),
            dupWaste = waste,
            emptyDirs = empty,
            topFolders = folders.sortedByDescending { it.size }.take(25),
            durationMs = System.currentTimeMillis() - t0,
            timedOut = timedOut
        )
    }

    private fun quickHash(f: File): String? = try {
        val md = MessageDigest.getInstance("MD5")
        RandomAccessFile(f, "r").use { r ->
            val len = r.length()
            val buf = ByteArray(256 * 1024)
            var n = r.read(buf)
            if (n > 0) md.update(buf, 0, n)
            if (len > buf.size * 2L) {
                r.seek(len - buf.size)
                n = r.read(buf)
                if (n > 0) md.update(buf, 0, n)
            }
            md.update(len.toString().toByteArray())
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (_: Throwable) {
        null
    }
}
